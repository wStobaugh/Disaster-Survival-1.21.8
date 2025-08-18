package disastersimulator.disaster;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

/** Runtime context passed into disaster start/heartbeat functions. */
public final class DisasterContext {
    private final MinecraftServer server;
    private final ServerWorld world;
    private final BlockPos anchor;

    private DisasterContext(MinecraftServer server, ServerWorld world, BlockPos anchor) {
        this.server = server;
        this.world = world;
        this.anchor = anchor;
    }

    public static DisasterContext of(MinecraftServer server, ServerWorld world, BlockPos anchor) {
        return new DisasterContext(server, world, anchor);
    }

    public MinecraftServer server() { return server; }
    public ServerWorld world() { return world; }
    public BlockPos anchor() { return anchor; }

    /** Players eligible (alive & not spectators) right now. */
    public List<ServerPlayerEntity> eligiblePlayers() {
        List<ServerPlayerEntity> out = new ArrayList<>();
        for (ServerPlayerEntity p : server.getPlayerManager().getPlayerList()) {
            GameMode gm = p.interactionManager.getGameMode();
            boolean aliveMode = (gm == GameMode.SURVIVAL || gm == GameMode.ADVENTURE);
            if (aliveMode && !p.isSpectator() && !p.isDead() && p.getHealth() > 0.0F) {
                out.add(p);
            }
        }
        return out;
    }

    /** All players currently online. */
    public List<ServerPlayerEntity> allPlayers() {
        return server.getPlayerManager().getPlayerList();
    }
}
