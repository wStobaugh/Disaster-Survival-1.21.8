package disastersimulator.util;

import disastersimulator.DisasterSimulator;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BiomeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.border.WorldBorder;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** World/arena helpers extracted from GameManager to keep it lean. */
public final class WorldUtils {
    private WorldUtils() {}

    /**
     * Chooses a random non-ocean anchor, sets a square border centered there, and teleports players safely inside.
     * Returns the final safe anchor used.
     */
    public static BlockPos setupArenaAndTeleportPlayers(
            ServerWorld world,
            int attempts,
            int minRadius,
            int maxRadius,
            int borderSizeBlocks,
            List<ServerPlayerEntity> players
    ) {
        // Pick a random, non-ocean location
        BlockPos anchor = pickRandomNonOcean(world, attempts, minRadius, maxRadius);
        if (anchor == null) {
            // Fallback to (near) world spawn if nothing was found
            BlockPos spawn = world.getSpawnPos();
            DisasterSimulator.LOGGER.warn("[{}] Failed to find non-ocean after {} attempts. Falling back to spawn {}.",
                    DisasterSimulator.MOD_ID, attempts, spawn);
            anchor = findSafeTeleport(world, spawn.getX(), spawn.getZ());
            if (anchor == null) {
                // Ultimate fallback: top at spawn XZ
                int yTop = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, spawn.getX(), spawn.getZ());
                anchor = new BlockPos(spawn.getX(), yTop + 1, spawn.getZ());
            }
        }

        // Force-load the anchor chunk to reduce TP hiccup
        ChunkPos chunkPos = new ChunkPos(anchor);
        world.getChunk(chunkPos.x, chunkPos.z);

        // Set world border (square, size is full width in blocks)
        WorldBorder border = world.getWorldBorder();
        border.setCenter(anchor.getX() + 0.5, anchor.getZ() + 0.5);
        border.setSize(borderSizeBlocks);

        // Teleport all provided players there (keeping yaw/pitch)
        for (ServerPlayerEntity p : players) {
            float yaw = p.getYaw();
            float pitch = p.getPitch();
            BlockPos safe = findSafeTeleport(world, anchor.getX(), anchor.getZ());
            if (safe == null) {
                safe = anchor;
            }
            p.teleport(
                    world,
                    safe.getX() + 0.5,
                    safe.getY(),
                    safe.getZ() + 0.5,
                    Set.of(),           // no relative-movement flags
                    yaw,
                    pitch,
                    false               // don't reset camera
            );
        }

        return anchor;
    }

    /** Try to find a safe standing spot at/near the column (x,z). */
    public static BlockPos findSafeTeleport(ServerWorld world, int x, int z) {
        int top = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);

        for (int dy = 0; dy < 20; dy++) {
            int y = top - dy;
            if (y <= world.getBottomY() + 2) break;

            BlockPos feet = new BlockPos(x, y, z);
            BlockPos head = feet.up();
            BlockPos below = feet.down();

            boolean spaceClear = world.isAir(feet) && world.isAir(head)
                    && world.getFluidState(feet).isEmpty() && world.getFluidState(head).isEmpty();
            boolean groundSolid = world.getBlockState(below).blocksMovement()
                    && world.getFluidState(below).isEmpty();

            if (spaceClear && groundSolid) {
                return feet;
            }
        }

        return new BlockPos(x, Math.max(top + 1, world.getBottomY() + 5), z);
    }

    /** Returns a safe position in a random non-ocean biome within the given radius range, or null if none found. */
    public static BlockPos pickRandomNonOcean(ServerWorld world, int attempts, int minRadius, int maxRadius) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int i = 0; i < attempts; i++) {
            double theta = rng.nextDouble(0, Math.PI * 2);
            int r = rng.nextInt(minRadius, maxRadius + 1);
            int x = (int) Math.round(Math.cos(theta) * r);
            int z = (int) Math.round(Math.sin(theta) * r);

            // Snap to chunk center-ish
            ChunkPos cp = new ChunkPos(x >> 4, z >> 4);
            int cx = cp.getCenterX();
            int cz = cp.getCenterZ();

            // Evaluate biome at top surface
            int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, cx, cz);
            BlockPos testPos = new BlockPos(cx, Math.max(topY, world.getBottomY()) + 1, cz);

            if (isOceanBiome(world, testPos)) {
                continue; // try again
            }

            BlockPos safe = findSafeTeleport(world, cx, cz);
            if (safe != null) {
                return safe;
            }
        }
        return null;
    }

    /** True if biome at pos is tagged as an ocean variant. */
    public static boolean isOceanBiome(ServerWorld world, BlockPos pos) {
        RegistryEntry<Biome> entry = world.getBiome(pos);
        return entry.isIn(BiomeTags.IS_OCEAN);
    }
}
