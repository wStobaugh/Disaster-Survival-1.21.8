package disastersimulator.disaster.types;


import disastersimulator.disaster.Disaster;
import disastersimulator.disaster.DisasterContext;
import net.minecraft.state.property.Properties;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CampfireBlock;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.border.WorldBorder;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Flash Freeze:
 *  - Constant wind sound like weather.
 *  - Blindness-esque whiteout (short, hidden refresh) + snow particles.
 *  - Thin snow occasionally accumulates on exposed ground.
 *  - Standing still away from heat (lava/fire/lit campfire) deals freeze damage.
 */
public final class FlashFreezeDisaster {
    private FlashFreezeDisaster() {}

    public static Disaster create() {
        class PlayerState {
            double lx, ly, lz;
            boolean hasLast = false;
            int idleTicks = 0;
            int damageCd = 0;
            int fogCd = 0;   // for optional AEC fog
            int windCd = 0;  // per-player wind loop cadence
            int blindCd = 0; // per-player blindness refresh
        }

        class State {
            // --- Bounds (for ground snow) ---
            int minX, maxX, minZ, maxZ;
            boolean initialized = false;

            // --- Water → ice sweeper ---
            int freezeColsPerTick = 96;   // tune for perf; higher = faster, more CPU
            int scanX, scanZ;             // cursor that walks the border rectangle

            // --- Optional volumetric fog (can keep off when using blindness) ---
            boolean useAEC = false;        // <- blindness is primary now
            int aecEvery = 10;             // ticks
            float aecRadius = 6.5f;
            int aecDuration = 30;

            // Particles around players (snowy flutter)
            int sprinkleEvery = 5;
            int sprinkleTick = 0;

            // Constant wind ambience
            int windEvery = 40;            // every 2s @ 20tps, per player
            float windVol = 0.55f;

            // Blindness-style whiteout
            boolean blindOn = true;
            int blindDurTicks = 200;      // 10s effect duration
            int blindTopUpAt = 60;        // refresh when ≤ 3s remain

            // Ground snow accumulation
            int groundSnowEvery = 20;      // once per second
            int groundSnowTick = 0;
            int groundSnowSamples = 160;   // random columns to try per pulse

            // Movement/heat rules
            double moveThresholdSq = 0.04;
            int idleBeforeCold = 20;
            int perPlayerDamageEvery = 10;
            float damageAmount = 1.0F;

            // Heat search
            int heatRadius = 6;
            int heatHalfHeight = 3;

            final Map<UUID, PlayerState> players = new HashMap<>();
        }

        final State s = new State();

        return Disaster.of(
                "Flash Freeze",
                "Whiteout blizzard—move or find heat or the cold will kill you.",
                // start
                (DisasterContext ctx) -> {
                    // Precompute border AABB for snowfall targeting
                    ServerWorld world = ctx.world();
                    WorldBorder border = world.getWorldBorder();
                    int half = (int)Math.floor(border.getSize() / 2.0);
                    int cx = (int)Math.floor(border.getCenterX());
                    int cz = (int)Math.floor(border.getCenterZ());
                    s.minX = cx - half; s.maxX = cx + half;
                    s.minZ = cz - half; s.maxZ = cz + half;
                    s.scanX = s.minX;
                    s.scanZ = s.minZ;
                    s.initialized = true;
                },
                // heartbeat
                (DisasterContext ctx) -> {
                    if (!s.initialized) return;
                    ServerWorld world = ctx.world();
                    ThreadLocalRandom rng = ThreadLocalRandom.current();

                    // --- Visuals + wind near all players ---
                    for (ServerPlayerEntity p : ctx.allPlayers()) {
                        PlayerState ps = s.players.computeIfAbsent(p.getUuid(), u -> new PlayerState());

                        // Optional volumetric fog ball (kept off by default)
                        if (s.useAEC) {
                            if (ps.fogCd > 0) ps.fogCd--;
                            if (ps.fogCd <= 0) {
                                spawnFogCloud(world, p.getX(), p.getY() + 1.2, p.getZ(),
                                        s.aecRadius, s.aecDuration);
                                ps.fogCd = s.aecEvery;
                            }
                        }

                        // Constant wind loop (weather category; subtle pitch drift)
                        if (ps.windCd > 0) ps.windCd--;
                        if (ps.windCd <= 0) {
                            float pitch = 0.9f + rng.nextFloat() * 0.2f;
                            BlockPos Pos = p.getBlockPos();

                            world.playSound(
                                    null, Pos.getX(), Pos.getY(), Pos.getZ(),
                                    // Long airy wind – close enough to “constant wind”
                                    SoundEvents.AMBIENT_SOUL_SAND_VALLEY_MOOD,
                                    SoundCategory.WEATHER,
                                    s.windVol, pitch
                            );
                            ps.windCd = s.windEvery;
                        }

                        // Blindness refresh (hidden, no HUD)
                        if (s.blindOn) {
                            var cur = p.getStatusEffect(StatusEffects.BLINDNESS);
                            if (cur == null || cur.getDuration() <= s.blindTopUpAt) {
                                p.addStatusEffect(new StatusEffectInstance(
                                        StatusEffects.BLINDNESS,
                                        s.blindDurTicks, 0,
                                        true,   // ambient (keeps it subtle)
                                        false,  // showParticles
                                        false   // showIcon
                                ));
                            }
                        }
                    }

                    // Snow flutter around players (adds motion in the whiteout)
                    s.sprinkleTick--;
                    if (s.sprinkleTick <= 0) {
                        for (ServerPlayerEntity p : ctx.allPlayers()) {
                            BlockPos pos = p.getBlockPos();
                            world.spawnParticles(
                                    ParticleTypes.SNOWFLAKE,
                                    pos.getX() + 0.5, pos.getY() + 2.2, pos.getZ() + 0.5,
                                    80, 4.0, 2.0, 4.0, 0.02
                            );
                        }
                        s.sprinkleTick = s.sprinkleEvery;
                    }

                    // --- Thin ground snow accumulation across the arena ---
                    s.groundSnowTick--;
                    if (s.groundSnowTick <= 0) {
                        for (int i = 0; i < s.groundSnowSamples; i++) {
                            int x = rng.nextInt(s.minX, s.maxX + 1);
                            int z = rng.nextInt(s.minZ, s.maxZ + 1);

                            world.getChunk(x >> 4, z >> 4); // keep chunk hot
                            int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                            BlockPos place = new BlockPos(x, topY, z);      // air (usually)
                            BlockPos surface = place.down();                 // solid (usually)

                            if (!world.isSkyVisible(place)) continue;        // only where sky can “snow”
                            if (!world.isAir(place)) continue;
                            BlockState snow = Blocks.SNOW.getDefaultState(); // 1 thin layer
                            if (!snow.canPlaceAt(world, place)) continue;    // respects plants/lava/etc.

                            // 1-in-3 chance to actually place, so it’s sparse
                            if (rng.nextInt(3) == 0) {
                                world.setBlockState(place, snow, 3);
                            }
                        }
                        s.groundSnowTick = s.groundSnowEvery;
                    }

                    // --- Freeze all water into ice across the arena (progressive sweep) ---
                    for (int i = 0; i < s.freezeColsPerTick; i++) {
                        freezeColumnToIce(world, s.scanX, s.scanZ);

                        // advance cursor across the rectangle
                        s.scanX++;
                        if (s.scanX > s.maxX) {
                            s.scanX = s.minX;
                            s.scanZ++;
                            if (s.scanZ > s.maxZ) s.scanZ = s.minZ;
                        }
                    }

                    // --- Cold damage logic for eligible players ---
                    for (ServerPlayerEntity p : ctx.eligiblePlayers()) {
                        PlayerState ps = s.players.computeIfAbsent(p.getUuid(), u -> new PlayerState());

                        // movement check
                        double x = p.getX(), y = p.getY(), z = p.getZ();
                        boolean moved;
                        if (!ps.hasLast) { moved = true; ps.hasLast = true; }
                        else {
                            double dx = x - ps.lx, dy = y - ps.ly, dz = z - ps.lz;
                            moved = (dx*dx + dy*dy + dz*dz) > s.moveThresholdSq;
                        }
                        ps.lx = x; ps.ly = y; ps.lz = z;

                        if (moved) { ps.idleTicks = 0; ps.damageCd = 0; continue; }
                        else { ps.idleTicks++; }

                        boolean nearHeat = isNearHeat(world, p.getBlockPos(), s.heatRadius, s.heatHalfHeight);

                        if (ps.idleTicks >= s.idleBeforeCold && !nearHeat) {
                            if (ps.damageCd > 0) ps.damageCd--;
                            else {
                                p.damage(world, world.getDamageSources().freeze(), s.damageAmount);
                                ps.damageCd = s.perPlayerDamageEvery;
                                BlockPos Pos = p.getBlockPos();

                                // This SHOULD NOT BE WIND_CHARGE_SHOOT
                                world.playSound(null, Pos.getX(), Pos.getY(), Pos.getZ(), SoundEvents.ENTITY_WIND_CHARGE_WIND_BURST,
                                        SoundCategory.WEATHER, 0.25F, 0.8F + world.random.nextFloat() * 0.4F);
                            }
                        }
                    }
                }
        );
    }

    private static void freezeColumnToIce(ServerWorld world, int x, int z) {
        // keep chunk warm while we scan
        world.getChunk(x >> 4, z >> 4);

        int topY = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
        int bottom = world.getBottomY();

        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int y = topY; y >= bottom; y--) {
            m.set(x, y, z);

            BlockState st = world.getBlockState(m);

            // Dry out waterlogged blocks (leave the block in place)
            if (st.contains(Properties.WATERLOGGED) && st.get(Properties.WATERLOGGED)) {
                world.setBlockState(m, st.with(Properties.WATERLOGGED, false), 3);
                continue;
            }

            // If there is water fluid here (source or flowing, including plants/kelp/bubble column),
            // replace the block with solid ICE.
            if (!st.getFluidState().isEmpty() && st.getFluidState().isIn(FluidTags.WATER)) {
                world.setBlockState(m, Blocks.ICE.getDefaultState(), 3);
            }
        }
    }


    // Optional volumetric fog (kept off by default in this version)
    private static void spawnFogCloud(ServerWorld world, double x, double y, double z,
                                      float radius, int durationTicks) {
        AreaEffectCloudEntity cloud = new AreaEffectCloudEntity(world, x, y, z);
        cloud.setParticleType(ParticleTypes.CLOUD);
        cloud.setRadius(radius);
        cloud.setRadiusOnUse(radius);
        cloud.setRadiusGrowth(0.0f);
        cloud.setWaitTime(0);
        cloud.setDuration(durationTicks);
        world.spawnEntity(cloud);
    }

    private static boolean isNearHeat(ServerWorld world, BlockPos center, int r, int h) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                for (int dy = -h; dy <= h; dy++) {
                    m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState st = world.getBlockState(m);

                    if (!st.getFluidState().isEmpty() && st.getFluidState().isIn(FluidTags.LAVA)) return true;
                    if (st.isOf(Blocks.FIRE) || st.isOf(Blocks.SOUL_FIRE)) return true;
                    if (st.isOf(Blocks.CAMPFIRE) && st.contains(CampfireBlock.LIT) && st.get(CampfireBlock.LIT)) return true;
                }
            }
        }
        return false;
    }
}
