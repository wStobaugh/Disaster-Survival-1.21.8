package disastersimulator.command;

import com.mojang.brigadier.CommandDispatcher;
import disastersimulator.disaster.DisasterContext;
import disastersimulator.disaster.DisasterRuntime;
import disastersimulator.disaster.types.RisingLavaDisaster;
import disastersimulator.disaster.types.AcidRainDisaster;
import disastersimulator.disaster.types.GiantAsteroidDisaster;
import disastersimulator.disaster.types.FlashFreezeDisaster;
import disastersimulator.game.GameManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;

public final class DsCommands {
    private DsCommands() {}

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        // /begin_game  (open to all so it works in SP with cheats off)
        dispatcher.register(CommandManager.literal("begin_game")
                .requires(src -> src.hasPermissionLevel(0))
                .executes(ctx -> {
                    MinecraftServer server = ctx.getSource().getServer();
                    GameManager.begin_game(server);
                    return 1;
                })
        );

        // /ds begin, /ds lava, /ds acid
        dispatcher.register(CommandManager.literal("ds")
                .requires(src -> src.hasPermissionLevel(0))
                .then(CommandManager.literal("begin")
                        .executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            GameManager.begin_game(server);
                            return 1;
                        })
                )
                .then(CommandManager.literal("lava")
                        .executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            ServerWorld world = server.getOverworld();
                            if (world == null || GameManager.getAnchorPos() == null) return 0;
                            DisasterRuntime.start(
                                    RisingLavaDisaster.create(),
                                    DisasterContext.of(server, world, GameManager.getAnchorPos())
                            );
                            return 1;
                        })
                )
                .then(CommandManager.literal("acid")
                        .executes(ctx -> {
                            MinecraftServer server = ctx.getSource().getServer();
                            ServerWorld world = server.getOverworld();
                            if (world == null || GameManager.getAnchorPos() == null) return 0;
                            DisasterRuntime.start(
                                    AcidRainDisaster.create(),
                                    DisasterContext.of(server, world, GameManager.getAnchorPos())
                            );
                            return 1;
                        })
                )
                .then(CommandManager.literal("freeze")
                        .executes(ctx -> {
                            var server = ctx.getSource().getServer();
                            var world = server.getOverworld();
                            if (world == null || GameManager.getAnchorPos() == null) return 0;
                            disastersimulator.disaster.DisasterRuntime.start(
                                    disastersimulator.disaster.types.FlashFreezeDisaster.create(),
                                    disastersimulator.disaster.DisasterContext.of(server, world, GameManager.getAnchorPos())
                            );
                            return 1;
                        })
                )

                .then(CommandManager.literal("asteroid")
                        .executes(ctx -> {
                            var server = ctx.getSource().getServer();
                            var world = server.getOverworld();
                            if (world == null || GameManager.getAnchorPos() == null) return 0;
                            DisasterRuntime.start(
                                    GiantAsteroidDisaster.create(),
                                    DisasterContext.of(server, world, GameManager.getAnchorPos())
                            );
                            return 1;
                        })
                )

        );

        // Top-level aliases: /lava and /acid
        dispatcher.register(CommandManager.literal("lava")
                .requires(src -> src.hasPermissionLevel(0))
                .executes(ctx -> {
                    MinecraftServer server = ctx.getSource().getServer();
                    ServerWorld world = server.getOverworld();
                    if (world == null || GameManager.getAnchorPos() == null) return 0;
                    DisasterRuntime.start(
                            RisingLavaDisaster.create(),
                            DisasterContext.of(server, world, GameManager.getAnchorPos())
                    );
                    return 1;
                })
        );

        dispatcher.register(CommandManager.literal("acid")
                .requires(src -> src.hasPermissionLevel(0))
                .executes(ctx -> {
                    MinecraftServer server = ctx.getSource().getServer();
                    ServerWorld world = server.getOverworld();
                    if (world == null || GameManager.getAnchorPos() == null) return 0;
                    DisasterRuntime.start(
                            AcidRainDisaster.create(),
                            DisasterContext.of(server, world, GameManager.getAnchorPos())
                    );
                    return 1;
                })
        );

        dispatcher.register(CommandManager.literal("freeze")
                .requires(src -> src.hasPermissionLevel(0))
                .executes(ctx -> {
                    var server = ctx.getSource().getServer();
                    var world = server.getOverworld();
                    if (world == null || GameManager.getAnchorPos() == null) return 0;
                    disastersimulator.disaster.DisasterRuntime.start(
                            disastersimulator.disaster.types.FlashFreezeDisaster.create(),
                            disastersimulator.disaster.DisasterContext.of(server, world, GameManager.getAnchorPos())
                    );
                    return 1;
                })
        );

        dispatcher.register(CommandManager.literal("asteroid")
                .requires(src -> src.hasPermissionLevel(0))
                .executes(ctx -> {
                    var server = ctx.getSource().getServer();
                    var world = server.getOverworld();
                    if (world == null || GameManager.getAnchorPos() == null) return 0;
                    DisasterRuntime.start(
                            GiantAsteroidDisaster.create(),
                            DisasterContext.of(server, world, GameManager.getAnchorPos())
                    );
                    return 1;
                })
        );

    }
}
