package disastersimulator.disaster.types;

import disastersimulator.disaster.Disaster;
import disastersimulator.disaster.DisasterContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.border.WorldBorder;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Acid Rain (green-only):
 *  - Disables vanilla weather visuals so no white rain shows.
 *  - Plays rain audio and renders heavy GREEN falling particles.
 *  - Hurts players exposed to the sky.
 *  - Randomly erodes exposed surface blocks (non-liquid).
 *
 * Notes:
 *  - We simulate the visuals with FALLING_DUST tinted via SLIME_BLOCK.
 *  - If you ever want true green vanilla rain streaks, that requires a client resource pack or mixin.
 */
public final class AcidRainDisaster {
    private AcidRainDisaster() {}

    public static Disaster create() {
        class State {
            boolean initialized = false;
            int minX, maxX, minZ, maxZ;

            // Damage
            int damageInterval = 20;            // once per second
            float damageAmount = 1.0F;          // 0.5 heart per pulse
            int tickDamage = 0;

            // Erosion
            int erosionInterval = 10;           // every 0.5s
            int erosionSamplesPerPulse = 128;   // random columns per pulse
            int tickErode = 0;

            // Visuals / audio
            int particleInterval = 2;           // green "rain" every 2 ticks
            int tickParticles = 0;
            int soundInterval = 40;             // reinforce rain sound every 2s
            int tickSound = 0;
        }
        final State s = new State();

        return Disaster.of(
                "Acid Rain",
                "Corrosive green rain hurts exposed players and eats away exposed surface blocks.",
                // start
                (DisasterContext ctx) -> {
                    ServerWorld world = ctx.world();
                    WorldBorder border = world.getWorldBorder();

                    // Derive integer AABB from border
                    int half = (int) Math.floor(border.getSize() / 2.0);
                    int cx = (int) Math.floor(border.getCenterX());
                    int cz = (int) Math.floor(border.getCenterZ());
                    s.minX = cx - half;
                    s.maxX = cx + half;
                    s.minZ = cz - half;
                    s.maxZ = cz + half;

                    // Ensure vanilla rain visuals are OFF so we only see green particles.
                    // (Keep it clear for ~10 minutes; we supply our own audio)
                    world.setWeather(12000, 0, false, false);

                    s.tickDamage = s.damageInterval;
                    s.tickErode  = s.erosionInterval;
                    s.tickParticles = s.particleInterval;
                    s.tickSound = s.soundInterval;
                    s.initialized = true;
                },
                // heartbeat
                (DisasterContext ctx) -> {
                    if (!s.initialized) return;
                    ServerWorld world = ctx.world();
                    ThreadLocalRandom rng = ThreadLocalRandom.current();

                    // --- Green "rain" particles (no vanilla white streaks) ---
                    s.tickParticles--;
                    if (s.tickParticles <= 0) {
                        // Use FALLING_DUST colored by SLIME_BLOCK → nice green with gravity
                        BlockStateParticleEffect greenDust =
                                new BlockStateParticleEffect(ParticleTypes.FALLING_DUST, Blocks.SLIME_BLOCK.getDefaultState());

                        ctx.allPlayers().forEach(p -> {
                            BlockPos pos = p.getBlockPos();
                            if (!world.isSkyVisible(pos.up(6))) return; // only spawn if sky visible

                            double baseX = pos.getX() + 0.5;
                            double baseY = pos.getY() + 10.0;  // above head so it "falls" past them
                            double baseZ = pos.getZ() + 0.5;

                            // Dense green "rain" column around the player
                            world.spawnParticles(
                                    greenDust,
                                    baseX, baseY, baseZ,
                                    140,                  // count
                                    7.0, 3.0, 7.0,        // spread
                                    0.10                  // initial speed
                            );
                        });
                        s.tickParticles = s.particleInterval;
                    }

                    // --- Rain audio (since vanilla weather is off) ---
                    s.tickSound--;
                    if (s.tickSound <= 0) {
                        ctx.allPlayers().forEach(p -> {
                            BlockPos head = p.getBlockPos().up();
                            if (world.isSkyVisible(head)) {
                                float pitch = 0.9F + rng.nextFloat() * 0.2F;
                                world.playSound(
                                        null, p.getBlockPos(),
                                        SoundEvents.WEATHER_RAIN,
                                        SoundCategory.WEATHER,
                                        0.8F, pitch
                                );
                            }
                        });
                        s.tickSound = s.soundInterval;
                    }

                    // --- Damage exposed players ---
                    s.tickDamage--;
                    if (s.tickDamage <= 0) {
                        for (ServerPlayerEntity p : ctx.eligiblePlayers()) {
                            BlockPos head = p.getBlockPos().up();
                            if (world.isSkyVisible(head)) {
                                p.damage(world, world.getDamageSources().magic(), s.damageAmount);
                            }
                        }
                        s.tickDamage = s.damageInterval;
                    }

                    // --- Erode exposed surface blocks ---
                    s.tickErode--;
                    if (s.tickErode <= 0) {
                        for (int i = 0; i < s.erosionSamplesPerPulse; i++) {
                            int x = rng.nextInt(s.minX, s.maxX + 1);
                            int z = rng.nextInt(s.minZ, s.maxZ + 1);

                            // Keep chunks warm
                            world.getChunk(x >> 4, z >> 4);

                            // Highest motion-blocking surface; the solid block (if any) is at y-1
                            int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                            int y = topY - 1;
                            if (y <= world.getBottomY()) continue;

                            BlockPos surface = new BlockPos(x, y, z);
                            // Must be exposed to sky so "rain" can hit it
                            if (!world.isSkyVisible(surface.up())) continue;

                            BlockState state = world.getBlockState(surface);
                            if (state.isAir()) continue;
                            // Skip liquids
                            if (!state.getFluidState().isEmpty()) continue;
                            // Avoid unbreakables/critical blocks
                            if (state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.END_PORTAL_FRAME)
                                    || state.isOf(Blocks.END_PORTAL) || state.isOf(Blocks.NETHER_PORTAL)) continue;

                            // ~50% chance to remove
                            if (rng.nextBoolean()) {
                                world.setBlockState(surface, Blocks.AIR.getDefaultState(), 3);
                            }
                        }
                        s.tickErode = s.erosionInterval;
                    }
                }
        );
    }
}
