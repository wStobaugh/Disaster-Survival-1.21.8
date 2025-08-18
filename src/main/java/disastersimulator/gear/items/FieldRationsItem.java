package disastersimulator.gear.items;

import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.world.World;

public class FieldRationsItem extends Item {
    public FieldRationsItem(Settings settings) {
        super(settings); // no FoodComponent needed, we handle everything in use()
    }

    @Override
    public ActionResult use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (world.isClient) return ActionResult.SUCCESS;

        user.getHungerManager().setFoodLevel(20);
        user.getHungerManager().setSaturationLevel(6.0f);
        user.addStatusEffect(new StatusEffectInstance(StatusEffects.REGENERATION, 8 * 20, 0, true, false, false));

        ((ServerWorld) world).playSound(null, user.getBlockPos(), SoundEvents.ITEM_HONEY_BOTTLE_DRINK.value(),
                SoundCategory.PLAYERS, 0.9F, 1.0F);
        stack.decrement(1);
        return ActionResult.SUCCESS;
    }
}
