package disastersimulator.util;

import net.minecraft.block.BlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

public final class TempBlockManager {
    private TempBlockManager() {}

    private static final List<Entry> ENTRIES = new LinkedList<>();

    private record Entry(ServerWorld world, BlockPos pos, BlockState old, int ticksLeft) {}

    public static void place(ServerWorld world, BlockPos pos, BlockState newState, int lifetimeTicks) {
        BlockState old = world.getBlockState(pos);
        world.setBlockState(pos, newState, 3);
        ENTRIES.add(new Entry(world, pos.toImmutable(), old, lifetimeTicks));
    }

    /** Call once per tick (we’ll hook this from GameManager). */
    public static void tick(MinecraftServer server) {
        var it = ENTRIES.listIterator();
        while (it.hasNext()) {
            Entry e = it.next();
            int left = e.ticksLeft() - 1;

            if (left <= 0 || e.world().isAir(e.pos())) {
                // restore original block (be permissive)
                e.world().setBlockState(e.pos(), e.old(), 3);
                it.remove();
            } else {
                // replace the current entry in-place with decremented time
                it.set(new Entry(e.world(), e.pos(), e.old(), left));
            }
        }
    }

    public static void clearAll() { ENTRIES.clear(); }
}
