// ModItems.java
package disastersimulator.gear;

import disastersimulator.DisasterSimulator;
import disastersimulator.gear.items.BubbleShelterItem;
import disastersimulator.gear.items.FieldRationsItem;
import disastersimulator.gear.items.LinecasterItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

public final class ModItems {
    private ModItems() {}

    public static Item LINECASTER;
    public static Item BUBBLE_SHELTER;
    public static Item FIELD_RATIONS;

    private static final List<Item> LOADOUT_POOL = new ArrayList<>();

    public static void init() {
        LINECASTER = register("linecaster",
                s -> new LinecasterItem(s.maxDamage(3).maxCount(1)));
        BUBBLE_SHELTER = register("bubble_shelter",
                s -> new BubbleShelterItem(s.maxCount(1)));
        FIELD_RATIONS = register("field_rations",
                s -> new FieldRationsItem(s.maxCount(8)));

        registerToPool(LINECASTER);
        registerToPool(BUBBLE_SHELTER);
        registerToPool(FIELD_RATIONS);
    }

    /** Build an Item.Settings with a registry key, construct the item, then register by key. */
    private static Item register(String path, Function<Item.Settings, Item> factory) {
        Identifier id = Identifier.of(DisasterSimulator.MOD_ID, path);
        RegistryKey<Item> key = RegistryKey.of(RegistryKeys.ITEM, id);

        Item.Settings settings = new Item.Settings().registryKey(key);
        Item item = factory.apply(settings);

        return Registry.register(Registries.ITEM, key, item);
    }

    private static void registerToPool(Item item) {
        LOADOUT_POOL.add(item);
    }

    /** Give the player N unique random items from the pool. */
    public static void giveRandomLoadout(ServerPlayerEntity p, int count) {
        if (LOADOUT_POOL.isEmpty()) return;

        List<Item> bag = new ArrayList<>(LOADOUT_POOL);
        Collections.shuffle(bag);

        int given = 0;
        for (Item it : bag) {
            ItemStack stack = it.getDefaultStack();
            p.getInventory().offerOrDrop(stack);
            if (++given >= count) break;
        }
    }
}
