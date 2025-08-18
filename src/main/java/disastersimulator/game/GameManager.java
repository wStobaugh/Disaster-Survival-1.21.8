package disastersimulator.game;

import disastersimulator.DisasterSimulator;
import disastersimulator.disaster.DisasterContext;
import disastersimulator.disaster.DisasterRuntime;
import disastersimulator.gear.ModItems;
import disastersimulator.util.TempBlockManager;
import disastersimulator.util.WorldUtils;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.border.WorldBorder;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class GameManager {

    // 10x10 chunks -> 160 blocks diameter (your file currently uses 5*16; keeping your configured value)
    private static final int BORDER_SIZE_BLOCKS = 5 * 16;
    private static final int MAX_ATTEMPTS = 200;       // Tries to find non-ocean
    private static final int MIN_RADIUS = 2_000;       // Keep it away from spawn a bit
    private static final int MAX_RADIUS = 20_000;      // "Random part of the world"

    // Selection cadence
    private static final int TICKS_PER_SELECTION = 2 * 60 * 20; // every 2 minutes (20 tps)
    private static int ticksUntilNextPick = -1;                 // -1 = paused/unarmed

    // Round state
    private static volatile boolean started = false;
    private static volatile BlockPos anchorPos = null;

    // One-time tracking & current chooser’s options
    private static final Set<String> USED_ONE_TIME = new java.util.concurrent.ConcurrentSkipListSet<>();
    private static final java.util.Map<java.util.UUID, java.util.List<String>> OPEN_OPTIONS = new java.util.concurrent.ConcurrentHashMap<>();

    // UI: boss bars at the top of the screen
    private static final ServerBossBar ANNOUNCEMENT_BAR =
            new ServerBossBar(Text.literal(""), BossBar.Color.BLUE, BossBar.Style.NOTCHED_10);
    private static final ServerBossBar CHOOSER_BAR =
            new ServerBossBar(Text.literal(""), BossBar.Color.YELLOW, BossBar.Style.NOTCHED_10);

    private static ServerPlayerEntity currentChooser = null;

    private GameManager() {}

    /** Called by lifecycle hook: start once when server starts. */
    public static synchronized void autoStartIfNeeded(MinecraftServer server) {
        if (!started) {
            begin_game(server);
        }
    }

    public static BlockPos getAnchorPos() {
        return anchorPos;
    }

    /** Per-tick scheduler: selection timer + death→spectator enforcement + disaster heartbeat + first-player kickoff. */
    public static void onServerTick(MinecraftServer server) {
        if (!started) return;

        // handle expiring temporary blocks (e.g., Bubble Shelter)
        TempBlockManager.tick(server);

        // Enforce "dead players must wait until next round" by switching them to spectator.
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            GameMode gm = p.interactionManager.getGameMode();
            if ((gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE)
                    && (p.isDead() || p.getHealth() <= 0.0F)) {
                p.clearStatusEffects();
                p.changeGameMode(GameMode.SPECTATOR);
            }
        }

        // Drive current disaster heartbeat (if any)
        if (anchorPos != null) {
            ServerWorld world = server.getOverworld();
            if (world != null) {
                DisasterRuntime.heartbeat(DisasterContext.of(server, world, anchorPos));
            }
        }

        // If timer is paused (no eligible players when round started),
        // kick off selection as soon as at least one eligible player exists.
        if (ticksUntilNextPick < 0 && currentChooser == null && hasEligiblePlayers(server)) {
            selectNextChooser(server);
            return;
        }

        // Drive the 2-minute selection cadence
        if (ticksUntilNextPick >= 0) {
            ticksUntilNextPick--;

            // Update a simple countdown feel on the announcement bar
            float pct = ticksUntilNextPick <= 0 ? 0F
                    : Math.max(0F, Math.min(1F, ticksUntilNextPick / (float) TICKS_PER_SELECTION));
            ANNOUNCEMENT_BAR.setPercent(pct);

            if (ticksUntilNextPick <= 0) {
                selectNextChooser(server);
            }
        }
    }

    public static void resetAndKit(ServerPlayerEntity p) {
        // wipe inventory (main + armor + offhand) and effects
        p.getInventory().clear();
        p.clearStatusEffects();

        // restore stats
        p.setHealth(p.getMaxHealth());
        p.getHungerManager().setFoodLevel(20);
        p.getHungerManager().setSaturationLevel(5.0F);

        // give fresh kit
        ModItems.giveRandomLoadout(p, 3);
    }

    /** Called when a player joins after the game has started. */
    public static void handlePlayerJoin(MinecraftServer server, ServerPlayerEntity player) {
        if (!started || anchorPos == null) return;
        ServerWorld world = server.getOverworld();
        if (world == null) return;

        // Ensure anchor chunk is loaded
        world.getChunk(new ChunkPos(anchorPos).x, new ChunkPos(anchorPos).z);

        // TP the joining player to the arena
        float yaw = player.getYaw();
        float pitch = player.getPitch();
        BlockPos safe = WorldUtils.findSafeTeleport(world, anchorPos.getX(), anchorPos.getZ());
        if (safe == null) safe = anchorPos;

        player.teleport(
                world,
                safe.getX() + 0.5,
                safe.getY(),
                safe.getZ() + 0.5,
                java.util.Set.of(),
                yaw,
                pitch,
                false
        );

        // Clear the player's kit
        resetAndKit(player);

        // Add bars
        ANNOUNCEMENT_BAR.addPlayer(player);
        if (currentChooser != null && currentChooser.getUuid().equals(player.getUuid())) {
            CHOOSER_BAR.addPlayer(player);
        }

        // If we're in "new round, waiting for first player" state, revive the joiner
        // immediately, then schedule a next-tick revive for ALL spectators once the
        // player is fully registered in the player list.
        boolean waitingForFirstPlayer = (ticksUntilNextPick < 0 && currentChooser == null);
        if (waitingForFirstPlayer) {
            // Make sure this joining player is alive & playing right away
            if (player.isSpectator() || player.interactionManager.getGameMode() == net.minecraft.world.GameMode.SPECTATOR) {
                player.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
            }

            resetAndKit((ServerPlayerEntity) player);

            // Defer the "revive ALL spectators" pass to the next tick, so the joiner
            // is guaranteed to be present in the PlayerManager list.
            server.execute(() -> {
                for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
                    if (p.isSpectator() || p.interactionManager.getGameMode() == net.minecraft.world.GameMode.SPECTATOR) {
                        p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
                    }
                    p.setHealth(p.getMaxHealth());
                    p.getHungerManager().setFoodLevel(20);
                    p.getHungerManager().setSaturationLevel(5.0F);
                }

                // Start the chooser flow now that we have active participants.
                ticksUntilNextPick = 0;
                selectNextChooser(server);
                DisasterSimulator.LOGGER.info("Round reset: revived spectators after first join.");
            });
            return;
        }

        // If timer paused for any reason and this player is eligible, kick off selection next tick.
        if (ticksUntilNextPick < 0 && currentChooser == null && isEligible(player)) {
            server.execute(() -> {
                ticksUntilNextPick = 0;
                selectNextChooser(server);
            });
        }
    }


    /**
     * begin_game:
     *  - choose and set up arena (non-ocean, border, teleports),
     *  - prepare selection UI and WAIT for first eligible player before picking.
     * Idempotent: does nothing if already started.
     */
    public static synchronized void begin_game(MinecraftServer server) {
        if (started) {
            DisasterSimulator.LOGGER.info("[{}] begin_game() called but already started at {}.", DisasterSimulator.MOD_ID, anchorPos);
            return;
        }

        ServerWorld world = server.getOverworld();
        if (world == null) {
            DisasterSimulator.LOGGER.error("[{}] Overworld is null; cannot begin game.", DisasterSimulator.MOD_ID);
            return;
        }

        // 1–4) Choose anchor, set border, and teleport all players (moved to WorldUtils)
        List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList();
        BlockPos anchor = WorldUtils.setupArenaAndTeleportPlayers(
                world, MAX_ATTEMPTS, MIN_RADIUS, MAX_RADIUS, BORDER_SIZE_BLOCKS, players
        );

        // Border is already set in setupArena..., but ensure center/size if needed
        WorldBorder border = world.getWorldBorder();
        border.setCenter(anchor.getX() + 0.5, anchor.getZ() + 0.5);
        border.setSize(BORDER_SIZE_BLOCKS);

        // 5) Prepare boss bars and pause the timer until someone eligible is present
        ANNOUNCEMENT_BAR.setVisible(true);
        CHOOSER_BAR.setVisible(true);
        ensureAnnouncementBarMembership(server);
        ANNOUNCEMENT_BAR.setName(Text.literal("Waiting for players..."));
        ANNOUNCEMENT_BAR.setPercent(1.0F);

        currentChooser = null; // nobody yet
        anchorPos = anchor;
        started = true;

        // Reset round memory
        USED_ONE_TIME.clear();
        OPEN_OPTIONS.clear();

        // NEW: As soon as there's at least one online player, convert all spectators back to players for the new round.
        if (!players.isEmpty()) {
            for (ServerPlayerEntity p : players) {
                if (p.isSpectator() || p.interactionManager.getGameMode() == net.minecraft.world.GameMode.SPECTATOR) {
                    p.changeGameMode(net.minecraft.world.GameMode.SURVIVAL);
                }
                // Fresh round: make sure they're actually "alive"
                p.setHealth(p.getMaxHealth());
                p.getHungerManager().setFoodLevel(20);
                p.getHungerManager().setSaturationLevel(5.0F);

                // Clear any items from inventory
                resetAndKit(p);
            }
        }

        // Pause timer; will start on first eligible player join (or immediately if already present)
        ticksUntilNextPick = hasEligiblePlayers(server) ? 0 : -1;
        if (ticksUntilNextPick == 0) {
            selectNextChooser(server);
        }

        DisasterSimulator.LOGGER.info("[{}] Game begun at {} (border {}×{} blocks).",
                DisasterSimulator.MOD_ID, anchor, BORDER_SIZE_BLOCKS, BORDER_SIZE_BLOCKS);
    }

    private static void onClientPickCard(ServerPlayerEntity picker, String id) {
        if (currentChooser == null || !picker.getUuid().equals(currentChooser.getUuid())) return;
        var offered = OPEN_OPTIONS.getOrDefault(picker.getUuid(), java.util.List.of());
        if (!offered.contains(id)) return;

        var world = picker.getWorld();
        var server = picker.getServer();

        // Close chooser UI
        CHOOSER_BAR.clearPlayers();
        currentChooser = null;
        OPEN_OPTIONS.remove(picker.getUuid());

        // Start the disaster
        var card = disastersimulator.disaster.DisasterRegistry.get(id);
        if (card == null) return;

        disastersimulator.disaster.DisasterRuntime.start(
                card.factory.get(),
                disastersimulator.disaster.DisasterContext.of(server, world, anchorPos)
        );

        // Remember one-time picks
        if (card.oneTime) USED_ONE_TIME.add(card.id);

        // Big announcement to everyone (client overlay) + bossbar line
        String title = "[" + card.name + "]";
        String sub = card.description;
        disastersimulator.net.Net.s2cAnnounce(server.getPlayerManager().getPlayerList(), title, sub);
        ANNOUNCEMENT_BAR.setName(net.minecraft.text.Text.literal(card.name + " — " + card.description));
        ensureAnnouncementBarMembership(server);
        ANNOUNCEMENT_BAR.setPercent(1.0F);
    }


    static {
        disastersimulator.net.Net.c2sRegisterPickHandler(GameManager::onClientPickCard);
    }


    // --- Selection & UI helpers ---

    private static void selectNextChooser(MinecraftServer server) {
        // Gather eligible players (alive = not spectator; survival/adventure)
        List<ServerPlayerEntity> eligible = new ArrayList<>();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (isEligible(p)) eligible.add(p);
        }

        if (eligible.isEmpty()) {
            // Pause and show a clearer message instead of starting a 2-minute countdown to nothing.
            ANNOUNCEMENT_BAR.setName(Text.literal("Waiting for players to become eligible..."));
            CHOOSER_BAR.setName(Text.literal(""));
            CHOOSER_BAR.clearPlayers();
            currentChooser = null;
            ticksUntilNextPick = -1;   // pause until someone becomes eligible
            ANNOUNCEMENT_BAR.setPercent(1.0F);
            return;
        }

        // Pick random chooser
        ServerPlayerEntity chosen = eligible.get(ThreadLocalRandom.current().nextInt(eligible.size()));
        String name = chosen.getName().getString();

        // Global announcement
        ANNOUNCEMENT_BAR.setName(Text.literal(name + " is selecting the next disaster..."));
        ensureAnnouncementBarMembership(server);
        ANNOUNCEMENT_BAR.setPercent(1.0F);

        // Chooser-only bar
        CHOOSER_BAR.setName(Text.literal("Choose the next disaster"));
        CHOOSER_BAR.clearPlayers();
        CHOOSER_BAR.addPlayer(chosen);

        currentChooser = chosen;
        ticksUntilNextPick = TICKS_PER_SELECTION;

        // Build 3 random options (filter out one-timers already used)
        var rng = java.util.concurrent.ThreadLocalRandom.current();
        var options = disastersimulator.disaster.DisasterRegistry.pickOptions(USED_ONE_TIME, 3, rng);

        // Remember which IDs this player is allowed to pick
        java.util.List<String> ids = new java.util.ArrayList<>();
        java.util.List<disastersimulator.net.Net.CardWire> wires = new java.util.ArrayList<>();
        for (var c : options) {
            ids.add(c.id);
            wires.add(new disastersimulator.net.Net.CardWire(c.id, c.name, c.description, c.texture));
        }
        OPEN_OPTIONS.put(chosen.getUuid(), ids);

        // Send the UI to the chosen player
        disastersimulator.net.Net.s2cOpenCards(chosen, wires);
    }

    private static boolean isEligible(ServerPlayerEntity p) {
        GameMode gm = p.interactionManager.getGameMode();
        boolean aliveMode = (gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE);
        return aliveMode && !p.isSpectator() && !p.isDead() && p.getHealth() > 0.0F;
    }

    private static boolean hasEligiblePlayers(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            if (isEligible(p)) return true;
        }
        return false;
    }

    private static void ensureAnnouncementBarMembership(MinecraftServer server) {
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            ANNOUNCEMENT_BAR.addPlayer(p);
        }
    }
}
