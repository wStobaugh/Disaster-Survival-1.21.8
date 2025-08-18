package disastersimulator.disaster.types;

import disastersimulator.disaster.Disaster;
import disastersimulator.disaster.DisasterContext;
import disastersimulator.disaster.DisasterRuntime;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.border.WorldBorder;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Giant Asteroid (surface scorch):
 *  - Picks a random point inside the current world border.
 *  - Spawns a single falling "meteor" (particles/sfx).
 *  - On impact: does a NON-destructive boom and converts
 *    the exposed surface within a radius into magma/lava.
 *  - One-shot: stops itself after impact so it can be called again.
 */
public final class GiantAsteroidDisaster {
    private GiantAsteroidDisaster() {}

    public static Disaster create() {
        class State {
            int minX, maxX, minZ, maxZ;

            // target / motion
            double tx, tz;       // impact center XZ
            int surfaceY;        // surface Y at center
            double y;            // meteor Y
            double vy = -3.8;    // fall speed
            boolean launched = false;
            boolean impacted = false;

            // visuals & paint radius
            int trailEvery = 1;
            int trailTick = 0;
            int scorchRadius = 16;         // surface radius to paint
        }
        final State s = new State();
        final Disaster[] self = new Disaster[1];

        Disaster d = Disaster.of(
                "Giant Asteroid",
                "A single massive rock scorches the surface into magma and lava.",
                // start
                (DisasterContext ctx) -> {
                    ServerWorld world = ctx.world();
                    WorldBorder border = world.getWorldBorder();

                    int half = (int)Math.floor(border.getSize() / 2.0);
                    int cx = (int)Math.floor(border.getCenterX());
                    int cz = (int)Math.floor(border.getCenterZ());
                    s.minX = cx - half; s.maxX = cx + half;
                    s.minZ = cz - half; s.maxZ = cz + half;

                    ThreadLocalRandom rng = ThreadLocalRandom.current();

                    int tx = rng.nextInt(s.minX + 4, s.maxX - 4);
                    int tz = rng.nextInt(s.minZ + 4, s.maxZ - 4);
                    world.getChunk(tx >> 4, tz >> 4);

                    int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, tx, tz);

                    s.tx = tx + 0.5;
                    s.tz = tz + 0.5;
                    s.surfaceY = topY;
                    s.y = topY + 80.0;
                    s.launched = true;

                    // incoming cue
                    world.playSound(null, s.tx, s.surfaceY + 50, s.tz,
                            SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.WEATHER, 0.9F, 0.5F);
                },
                // heartbeat
                (DisasterContext ctx) -> {
                    if (!s.launched || s.impacted) return;
                    ServerWorld world = ctx.world();

                    // fiery trail
                    if (s.trailTick-- <= 0) {
                        world.spawnParticles(ParticleTypes.FLAME, s.tx, s.y, s.tz, 80, 1.6, 1.6, 1.6, 0.02);
                        world.spawnParticles(ParticleTypes.LARGE_SMOKE, s.tx, s.y, s.tz, 30, 1.2, 1.2, 1.2, 0.01);
                        world.spawnParticles(ParticleTypes.WHITE_ASH, s.tx, s.y, s.tz, 25, 1.4, 1.4, 1.4, 0.005);
                        s.trailTick = s.trailEvery;
                    }

                    // descend
                    s.y += s.vy;

                    // impact
                    if (s.y <= s.surfaceY + 1) {
                        s.impacted = true;

                        // big non-destructive boom feel (particles + sound)
                        world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER, s.tx, s.surfaceY + 1, s.tz, 1, 0, 0, 0, 0);
                        world.playSound(null, s.tx, s.surfaceY + 1, s.tz,
                                SoundEvents.ENTITY_GENERIC_EXPLODE, SoundCategory.BLOCKS, 4.0F, 0.8F);

                        // scorch the surface ring into magma/lava
                        scorchSurfaceCircle(world, new BlockPos((int)Math.floor(s.tx), s.surfaceY, (int)Math.floor(s.tz)),
                                s.scorchRadius);

                        // lingering heat
                        world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, s.tx, s.surfaceY + 2, s.tz, 60, 3.0, 1.0, 3.0, 0.01);
                        world.spawnParticles(ParticleTypes.LAVA, s.tx, s.surfaceY + 2, s.tz, 120, 3.0, 0.5, 3.0, 0.0);
                        world.playSound(null, s.tx, s.surfaceY + 2, s.tz,
                                SoundEvents.BLOCK_LAVA_POP, SoundCategory.BLOCKS, 1.6F, 0.7F);

                        // one-shot
                        DisasterRuntime.stop(self[0]);
                    }
                }
        );

        self[0] = d;
        return d;
    }

    /**
     * Paints the TOPMOST exposed block in a circle into magma/lava.
     * - Keeps terrain silhouette (no digging).
     * - More lava near the center, more magma toward the rim.
     * - If lava is placed, tries to put magma right below it for a “hot crust”.
     */
    private static void scorchSurfaceCircle(ServerWorld world, BlockPos center, int radius) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        BlockPos.Mutable m = new BlockPos.Mutable();

        int minX = center.getX() - radius, maxX = center.getX() + radius;
        int minZ = center.getZ() - radius, maxZ = center.getZ() + radius;

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = x - center.getX();
                double dz = z - center.getZ();
                double r = Math.sqrt(dx*dx + dz*dz);
                if (r > radius) continue;

                world.getChunk(x >> 4, z >> 4);

                int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                int y = topY - 1; // actual surface block
                if (y <= world.getBottomY()) continue;

                m.set(x, y, z);
                BlockState current = world.getBlockState(m);
                if (current.isAir()) continue;

                // lava probability tapers from center (~60%) to rim (~20%)
                double t = r / Math.max(1.0, radius);
                double lavaChance = 0.60 * (1.0 - t) + 0.20 * t;

                if (rng.nextDouble() < lavaChance) {
                    // place lava on the surface
                    world.setBlockState(m, Blocks.LAVA.getDefaultState(), 3);

                    // try magma just under it so it still looks “hot” if it flows
                    BlockPos below = m.down();
                    if (below.getY() > world.getBottomY()) {
                        BlockState under = world.getBlockState(below);
                        if (!under.isAir()) {
                            world.setBlockState(below, Blocks.MAGMA_BLOCK.getDefaultState(), 3);
                        }
                    }
                } else {
                    // magma on the surface
                    world.setBlockState(m, Blocks.MAGMA_BLOCK.getDefaultState(), 3);
                }
            }
        }
    }
}
