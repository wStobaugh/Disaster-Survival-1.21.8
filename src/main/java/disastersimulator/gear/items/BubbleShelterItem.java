package disastersimulator.gear.items;

import disastersimulator.util.TempBlockManager;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

public class BubbleShelterItem extends Item {
    private static final int RADIUS = 3;          // 6-block dome
    private static final int LIFETIME = 12 * 20;  // 12 seconds

    public BubbleShelterItem(Settings settings) { super(settings); }

    @Override
    public ActionResult use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient) return ActionResult.SUCCESS;

        ServerWorld sw = (ServerWorld) world;
        BlockPos center = user.getBlockPos().up();
        BlockState glass = Blocks.BLUE_STAINED_GLASS.getDefaultState();

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    double d = Math.sqrt(dx*dx + dy*dy + dz*dz);
                    if (d < RADIUS - 0.6 || d > RADIUS + 0.6) continue;

                    BlockPos p = center.add(dx, dy, dz);
                    if (sw.isAir(p) || (!sw.getBlockState(p).blocksMovement() && sw.getFluidState(p).isEmpty())) {
                        TempBlockManager.place(sw, p, glass, LIFETIME);
                    }
                }
            }
        }

        sw.playSound(null, center, SoundEvents.BLOCK_GLASS_PLACE, SoundCategory.BLOCKS, 1.0F, 0.9F);
        stack.decrement(1);
        return ActionResult.SUCCESS;
    }
}
