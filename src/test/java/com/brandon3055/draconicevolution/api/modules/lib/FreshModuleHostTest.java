package com.brandon3055.draconicevolution.api.modules.lib;

import com.brandon3055.brandonscore.api.TechLevel;
import com.brandon3055.brandonscore.api.power.IOPStorage;
import com.brandon3055.brandonscore.utils.EnergyUtils;
import com.brandon3055.draconicevolution.api.capability.DECapabilities;
import com.brandon3055.draconicevolution.api.capability.ModuleHost;
import com.brandon3055.draconicevolution.api.capability.PropertyProvider;
import com.brandon3055.draconicevolution.api.config.ConfigProperty;
import com.brandon3055.draconicevolution.api.config.DecimalProperty;
import com.brandon3055.draconicevolution.api.crafting.IFusionInjector;
import com.brandon3055.draconicevolution.api.crafting.IFusionInventory;
import com.brandon3055.draconicevolution.init.DEContent;
import com.brandon3055.draconicevolution.init.DEModules;
import com.brandon3055.draconicevolution.init.ItemData;
import com.brandon3055.draconicevolution.items.equipment.IModularItem;
import com.brandon3055.draconicevolution.items.equipment.IModularTieredItem;
import com.brandon3055.draconicevolution.items.tools.DraconiumCapacitor;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DA #609: a freshly crafted modular item (Wyvern, Draconic and Chaotic tools, the chestpiece, capacitors) must carry
 * no item data after the usual touches, so two fresh items match exactly (AE2 uses one as a fusion catalyst only if it
 * matches the pattern's stack). Used items must still save everything, and items saved by older builds load unchanged.
 */
class FreshModuleHostTest {

    private static List<Item> modularItems() {
        List<Item> items = new ArrayList<>();
        DEContent.ITEMS.getEntries().forEach(holder -> {
            if (holder.get() instanceof IModularItem) items.add(holder.get());
        });
        return items;
    }

    @BeforeAll
    static void bindItems() {
        // NeoForge unit tests start without a world or its datapack-provided item defaults.
        modularItems().forEach(item -> item.builtInRegistryHolder().bindComponents(DataComponents.COMMON_ITEM_COMPONENTS));
    }

    /** The touches a fresh item gets before anyone uses it: a host look-up, an energy look-up and a few ticks. */
    private static String touch(ItemStack stack) {
        if (!stack.getComponentsPatch().isEmpty()) return "new " + stack.getComponentsPatch();
        try (ModuleHost host = DECapabilities.getHost(stack)) {
            assertNotNull(host, stack.getItem() + " has a module host");
            host.getModuleEntities();
        }
        if (!stack.getComponentsPatch().isEmpty()) return "host look-up " + stack.getComponentsPatch();
        IOPStorage energy = EnergyUtils.getStorage(stack);
        if (energy != null) {
            energy.getOPStored();
            energy.getMaxOPStored();
        }
        if (!stack.getComponentsPatch().isEmpty()) return "energy look-up " + stack.getComponentsPatch();
        IModularItem item = (IModularItem) stack.getItem();
        // A capacitor's tick needs a living entity (it charges the holder's items); an empty one changes nothing.
        if (item instanceof DraconiumCapacitor) return null;
        for (EquipmentSlot slot : new EquipmentSlot[]{null, EquipmentSlot.MAINHAND, EquipmentSlot.CHEST}) {
            // The same calls ModularArmorEventHandler makes every tick for a modular item in a player's inventory.
            try (ModuleHost host = DECapabilities.getHost(stack)) {
                item.handleTick(host, stack, null, slot, false);
            }
        }
        if (!stack.getComponentsPatch().isEmpty()) return "tick " + stack.getComponentsPatch();
        return null;
    }

    @Test
    void freshItemsCarryNoData() {
        List<Item> items = modularItems();
        assertTrue(items.size() >= 20, "only " + items.size() + " modular items found");
        Map<String, String> bad = new LinkedHashMap<>();
        for (Item item : items) {
            String step = touch(new ItemStack(item));
            if (step != null) bad.put(item.toString(), step);
        }
        assertTrue(bad.isEmpty(), bad.size() + " of " + items.size() + " fresh items carry data: " + bad);
    }

    @Test
    void freshFusionUpgradeCarriesNoData() {
        Map<String, String> bad = new LinkedHashMap<>();
        List<List<Item>> lines = List.of(
                List.of(DEContent.PICKAXE_WYVERN.get(), DEContent.PICKAXE_DRACONIC.get(), DEContent.PICKAXE_CHAOTIC.get()),
                List.of(DEContent.SWORD_WYVERN.get(), DEContent.SWORD_DRACONIC.get(), DEContent.SWORD_CHAOTIC.get()),
                List.of(DEContent.BOW_WYVERN.get(), DEContent.BOW_DRACONIC.get(), DEContent.BOW_CHAOTIC.get()),
                List.of(DEContent.STAFF_DRACONIC.get(), DEContent.STAFF_CHAOTIC.get()),
                List.of(DEContent.CHESTPIECE_WYVERN.get(), DEContent.CHESTPIECE_DRACONIC.get(), DEContent.CHESTPIECE_CHAOTIC.get()));
        for (List<Item> line : lines) {
            for (int i = 0; i + 1 < line.size(); i++) {
                ItemStack catalyst = new ItemStack(line.get(i));
                touch(catalyst);
                ItemStack result = new ItemStack(line.get(i + 1));
                // What FusionRecipe.assemble does with the result of an upgrade recipe.
                ((IModularItem) result.getItem()).transferIngredientData(result, new CatalystOnly(catalyst), null);
                if (!result.getComponentsPatch().isEmpty()) {
                    bad.put(result.getItem().toString(), "fusion " + result.getComponentsPatch());
                    continue;
                }
                String step = touch(result);
                if (step != null) bad.put(result.getItem().toString(), step);
            }
        }
        assertTrue(bad.isEmpty(), "fresh upgrades carry data: " + bad);
    }

    @Test
    void usedItemsKeepTheirData() {
        // A changed setting is saved and reads back.
        ItemStack pick = new ItemStack(DEContent.PICKAXE_WYVERN.get());
        touch(pick);
        try (ModuleHost host = DECapabilities.getHost(pick)) {
            DecimalProperty speed = ((PropertyProvider) host).getDecimal("mining_speed");
            speed.setValue(0.5);
            speed.onValueChanged(pick);
        }
        assertTrue(pick.has(ItemData.CONFIG_PROPERTIES.get()), "a changed setting is saved");
        try (ModuleHost host = DECapabilities.getHost(pick)) {
            assertEquals(0.5, ((PropertyProvider) host).getDecimal("mining_speed").getValue(), 1e-9);
        }

        // An identity, once given, is saved.
        ItemStack sword = new ItemStack(DEContent.SWORD_DRACONIC.get());
        try (ModuleHost host = DECapabilities.getHost(sword)) {
            ((ModuleHostImpl) host).regenIdentity();
        }
        assertTrue(sword.has(ItemData.PROVIDER_IDENTITY.get()), "an identity is saved");

        // An installed module is saved, and a fusion upgrade carries it over.
        ItemStack chest = new ItemStack(DEContent.CHESTPIECE_WYVERN.get());
        try (ModuleHost host = DECapabilities.getHost(chest)) {
            host.addModule(DEModules.WYVERN_ENERGY.get().createEntity(), new StackModuleContext(chest, null, EquipmentSlot.CHEST));
        }
        assertEquals(1, chest.getOrDefault(ItemData.MODULE_ENTITIES.get(), List.of()).size(), "the module is saved");
        ItemStack upgraded = new ItemStack(DEContent.CHESTPIECE_DRACONIC.get());
        ((IModularItem) upgraded.getItem()).transferIngredientData(upgraded, new CatalystOnly(chest), null);
        assertEquals(1, upgraded.getOrDefault(ItemData.MODULE_ENTITIES.get(), List.of()).size(), "the upgrade keeps the module");

        // Removing the last module still saves the empty list (the item is no longer fresh).
        try (ModuleHost host = DECapabilities.getHost(upgraded)) {
            host.removeModule(host.getModuleEntities().getFirst(), new StackModuleContext(upgraded, null, EquipmentSlot.CHEST));
        }
        assertEquals(List.of(), upgraded.get(ItemData.MODULE_ENTITIES.get()), "an emptied host saves its empty module list");

        // A charged tool works out and saves its dig speed and attributes on its tick, as before.
        ItemStack charged = new ItemStack(DEContent.PICKAXE_DRACONIC.get());
        try (ModuleHost host = DECapabilities.getHost(charged)) {
            host.addModule(DEModules.WYVERN_ENERGY.get().createEntity(), new StackModuleContext(charged, null, EquipmentSlot.MAINHAND));
            host.addModule(DEModules.WYVERN_SPEED.get().createEntity(), new StackModuleContext(charged, null, EquipmentSlot.MAINHAND));
        }
        assertTrue(EnergyUtils.getStorage(charged).receiveOP(1_000_000L, false) > 0, "the pickaxe takes a charge");
        try (ModuleHost host = DECapabilities.getHost(charged)) {
            ((IModularItem) charged.getItem()).handleTick(host, charged, null, EquipmentSlot.MAINHAND, false);
        }
        assertTrue(charged.get(ItemData.DESTROY_SPEED_DATA.get()).multiplier() > 0, "a charged pickaxe saves its dig speed");
        assertTrue(charged.has(ItemData.ATTRIBUTE_DATA.get()), "and its attributes (a speed module)");
    }

    @Test
    void freshToolsWorkAsBefore() {
        // A tool with no tick data reads the same as an uncharged tool on default settings that has ticked.
        for (Item item : modularItems()) {
            if (!(item instanceof IModularTieredItem tool)) continue;
            ItemStack fresh = new ItemStack(item);
            ItemStack ticked = new ItemStack(item);
            ticked.set(ItemData.ATTRIBUTE_DATA.get(), tool.baseAttributes());
            ticked.set(ItemData.DESTROY_SPEED_DATA.get(), IModularItem.DestroySpeedData.UNCHARGED);
            assertEquals(tool.getDefaultAttributeModifiers(ticked), tool.getDefaultAttributeModifiers(fresh), item + " attributes");
            assertEquals(tool.getDestroySpeed(ticked, Blocks.STONE.defaultBlockState()), tool.getDestroySpeed(fresh, Blocks.STONE.defaultBlockState()), item + " dig speed");
        }
        // And the tick of a fresh, uncharged tool works out exactly those values.
        ItemStack sword = new ItemStack(DEContent.SWORD_CHAOTIC.get());
        sword.set(ItemData.ATTRIBUTE_DATA.get(), new IModularTieredItem.AttributeData(-99, -99));
        try (ModuleHost host = DECapabilities.getHost(sword)) {
            ((IModularItem) sword.getItem()).handleTick(host, sword, null, EquipmentSlot.MAINHAND, false);
        }
        assertEquals(((IModularTieredItem) sword.getItem()).baseAttributes(), sword.get(ItemData.ATTRIBUTE_DATA.get()));
        ItemStack pick = new ItemStack(DEContent.PICKAXE_WYVERN.get());
        pick.set(ItemData.DESTROY_SPEED_DATA.get(), new IModularItem.DestroySpeedData(-1F, -1F, -1F));
        try (ModuleHost host = DECapabilities.getHost(pick)) {
            ((IModularItem) pick.getItem()).handleTick(host, pick, null, EquipmentSlot.MAINHAND, false);
        }
        assertEquals(IModularItem.DestroySpeedData.UNCHARGED, pick.get(ItemData.DESTROY_SPEED_DATA.get()));
    }

    @Test
    void itemsSavedByOlderBuildsLoadUnchanged() {
        // Older builds wrote an empty module list and the default settings onto every item they touched.
        ItemStack old = new ItemStack(DEContent.PICKAXE_CHAOTIC.get());
        List<ConfigProperty> defaults;
        try (ModuleHost host = DECapabilities.getHost(old)) {
            defaults = ((PropertyProvider) host).getProperties().stream().map(ConfigProperty::copy).toList();
        }
        assertFalse(defaults.isEmpty(), "the pickaxe has settings");
        old.set(ItemData.MODULE_ENTITIES.get(), List.of());
        old.set(ItemData.CONFIG_PROPERTIES.get(), defaults);
        var before = old.getComponentsPatch();
        try (ModuleHost host = DECapabilities.getHost(old)) {
            host.getModuleEntities();
        }
        assertEquals(before, old.getComponentsPatch(), "an old item keeps its saved data");
    }

    /** A Fusion Crafting Core's inventory with only a catalyst in it. */
    private record CatalystOnly(ItemStack catalyst) implements IFusionInventory {
        @Override public HolderLookup.Provider registryAccess() { return null; }
        @Override public ItemStack getCatalystStack() { return catalyst; }
        @Override public ItemStack getOutputStack() { return ItemStack.EMPTY; }
        @Override public void setCatalystStack(ItemStack stack) {}
        @Override public void setOutputStack(ItemStack stack) {}
        @Override public List<IFusionInjector> getInjectors() { return List.of(); }
        @Override public TechLevel getMinimumTier() { return TechLevel.CHAOTIC; }
        @Override public ItemStack getItem(int index) { return index == 0 ? catalyst : ItemStack.EMPTY; }
        @Override public int size() { return 1; }
    }
}
