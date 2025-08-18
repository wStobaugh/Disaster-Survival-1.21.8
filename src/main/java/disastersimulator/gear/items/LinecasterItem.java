package disastersimulator.gear.items;

import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

public class LinecasterItem extends Item {
    private static final double MAX_DIST = 16.0;

    public LinecasterItem(Settings settings) { super(settings); }

    @Override
    public ActionResult use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient) return ActionResult.SUCCESS;

        // If it's already “broken” (no charges left), fail
        if (stack.getDamage() >= stack.getMaxDamage()) return ActionResult.FAIL;

        // Raycast for an anchor point
        Vec3d start = user.getCameraPosVec(1.0F);
        Vec3d dir   = user.getRotationVec(1.0F);
        Vec3d end   = start.add(dir.x * MAX_DIST, dir.y * MAX_DIST, dir.z * MAX_DIST);

        BlockHitResult hit = world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, user));
        Vec3d target = (hit.getType() == HitResult.Type.MISS) ? end : hit.getPos();

        // Pull the player toward the target
        Vec3d pull = target.subtract(user.getPos()).normalize().multiply(1.6);
        user.addVelocity(pull.x, Math.max(pull.y, 0.2), pull.z);
        user.velocityModified = true;
        user.fallDistance = 0f;

        ((ServerWorld) world).playSound(null, user.getBlockPos(), SoundEvents.ENTITY_FISHING_BOBBER_THROW,
                SoundCategory.PLAYERS, 0.8F, 1.2F);

        // Consume one “charge” via durability; item disappears on last use
        // damage(int amount, ServerWorld world, @Nullable ServerPlayerEntity player, Consumer<Item> breakCallback)
        // brokenItem MUST be passed into sendEquipmentBreakStatuss
        stack.damage(
                1,
                (ServerWorld) world,
                (ServerPlayerEntity) user,
                brokenItem -> user.sendEquipmentBreakStatus(brokenItem,
                        hand == Hand.MAIN_HAND ? net.minecraft.entity.EquipmentSlot.MAINHAND
                                : net.minecraft.entity.EquipmentSlot.OFFHAND)
        );

        // Add cooldown to item
        // user.getItemCooldownManager().set(this, 10);
        return ActionResult.SUCCESS;
    }
}
