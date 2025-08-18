package disastersimulator;

import disastersimulator.command.DsCommands;
import disastersimulator.game.GameManager;
import disastersimulator.gear.ModItems;
import disastersimulator.net.Net;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DisasterSimulator implements ModInitializer {
    public static final String MOD_ID = "disastersimulator";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("[{}] initializing…", MOD_ID);

        // Register typed custom payloads before any handlers are registered
        Net.registerPayloadTypes();

        ModItems.init();

        // Register /begin_game and /ds begin
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                DsCommands.register(dispatcher)
        );

        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldP, newP, alive) -> {
            GameManager.resetAndKit(newP);
        });

        // Auto-start the game once the server is fully started.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            LOGGER.info("[{}] SERVER_STARTED → auto starting game…", MOD_ID);
            GameManager.autoStartIfNeeded(server);
        });

        // Per-tick scheduler (handles 2-minute intervals & death→spectator enforcement)
        ServerTickEvents.END_SERVER_TICK.register(GameManager::onServerTick);

        // If a player joins after the game started, move them into the arena and UI.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            GameManager.handlePlayerJoin(server, handler.getPlayer());
        });

        LOGGER.info("[{}] commands and lifecycle hooks registered.", MOD_ID);
    }
}
