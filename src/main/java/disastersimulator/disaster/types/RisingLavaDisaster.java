package disastersimulator.disaster.types;

import disastersimulator.disaster.Disaster;
import disastersimulator.disaster.DisasterContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.server.world.ServerWorld;

/**
 * Rising Lava:
 *  - Find the lowest surface height inside the current world border.
 *  - Place a full lava layer at that height immediately.
 *  - Then, every 3 seconds (60 ticks), rise by 1 block, for a total of 25 layers.
 */
public final class RisingLavaDisaster {

    private RisingLavaDisaster() {}

    public static Disaster create() {
        class State {
            boolean initialized = false;
            int minX, maxX, minZ, maxZ;
            int baseY;               // starting Y (lowest surface)
            int stepsDone = 0;       // how many layers already placed
            int maxSteps = 25;       // total layers to place (inclusive of first)
            int tickInterval = 60;   // 3 seconds at 20 tps
            int ticksUntilRise = 0;  // countdown between layers
        }

        final State s = new State();

        return Disaster.of(
                "Rising Lava",
                "Lava starts at the lowest surface inside the border, rising 1 block every 3s for 25 blocks.",
                // startFunction
                (DisasterContext ctx) -> {
                    ServerWorld world = ctx.world();
                    WorldBorder border = world.getWorldBorder();

                    // Compute integer bounds from the current border.
                    int half = (int)Math.floor(border.getSize() / 2.0);
                    int cx = (int)Math.floor(border.getCenterX());
                    int cz = (int)Math.floor(border.getCenterZ());
                    s.minX = cx - half;
                    s.maxX = cx + half;
                    s.minZ = cz - half;
                    s.maxZ = cz + half;

                    // Scan for lowest surface (heightmap) inside the bounds.
                    int minSurface = Integer.MAX_VALUE;
                    for (int x = s.minX; x <= s.maxX; x++) {
                        for (int z = s.minZ; z <= s.maxZ; z++) {
                            // Keep chunks hot while scanning
                            world.getChunk(x >> 4, z >> 4);
                            int y = world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
                            if (y < minSurface) minSurface = y;
                        }
                    }

                    s.baseY = minSurface;
                    s.ticksUntilRise = 0;
                    s.stepsDone = 0;
                    s.initialized = true;

                    // Place the initial layer immediately.
                    placeLayer(world, s.minX, s.maxX, s.minZ, s.maxZ, s.baseY);
                    s.stepsDone = 1;
                    s.ticksUntilRise = s.tickInterval;
                },
                // heartbeatFunction
                (DisasterContext ctx) -> {
                    if (!s.initialized) return;
                    if (s.stepsDone >= s.maxSteps) return;

                    s.ticksUntilRise--;
                    if (s.ticksUntilRise > 0) return;

                    // Next level up
                    ServerWorld world = ctx.world();
                    int y = s.baseY + s.stepsDone;
                    placeLayer(world, s.minX, s.maxX, s.minZ, s.maxZ, y);

                    s.stepsDone++;
                    s.ticksUntilRise = s.tickInterval;
                }
        );
    }

    /**
     * Places a solid layer of lava at Y across the [minX..maxX]×[minZ..maxZ] rectangle.
     * Only replaces non-opaque blocks (air/fluids/plants, etc.) to avoid tunneling through solid terrain.
     */
    private static void placeLayer(ServerWorld world, int minX, int maxX, int minZ, int maxZ, int y) {
        BlockState lava = Blocks.LAVA.getDefaultState();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                // keep chunks loaded while we work this column
                world.getChunk(x >> 4, z >> 4);

                BlockPos pos = new BlockPos(x, y, z);
                // Replace only if the current block isn't a solid full cube
                if (!world.getBlockState(pos).isOpaqueFullCube()) {
                    world.setBlockState(pos, lava, 3);
                }
            }
        }
    }
}
