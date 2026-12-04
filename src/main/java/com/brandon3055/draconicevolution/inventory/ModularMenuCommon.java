package com.brandon3055.draconicevolution.inventory;

import com.brandon3055.draconicevolution.api.capability.DECapabilities;
import com.brandon3055.draconicevolution.api.capability.ModuleHost;
import com.brandon3055.draconicevolution.api.capability.PropertyProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Created by brandon3055 on 12/11/2024
 */
public interface ModularMenuCommon {

    List<Slot> getSlots();
    
    /**
     * Before a module/config menu opens: give every fresh (unset) or duplicate modular item the player carries its own
     * id, then sync the inventory so the client already has those ids when it builds the menu.
     */
    static void assignIdentities(net.minecraft.server.level.ServerPlayer player) {
        com.brandon3055.draconicevolution.api.capability.IdentityProvider.resolveDuplicateIdentities(
                ConfigurableItemMenu.getPlayerInventory(player.getInventory()), player.registryAccess());
        player.inventoryMenu.broadcastChanges();
    }

    default Stream<ItemStack> getInventoryStacks() {
        return getSlots().stream()
                .map(Slot::getItem)
                .filter(stack -> !stack.isEmpty());
    }
    
    static Stream<ModuleHost> getProviders(Stream<ItemStack> stacks, HolderLookup.Provider provider) {
        return stacks
                .map(DECapabilities::getHost)
                .filter(Objects::nonNull);
    }

    default PropertyProvider findProvider(UUID identity, HolderLookup.Provider access) {
        return getProviders(getInventoryStacks(), access)
                .filter(provider -> provider.getIdentity().equals(identity))
                .findFirst()
                .orElse(null);
    }

    static Stream<ModuleHost> getHosts(Stream<ItemStack> stacks, HolderLookup.Provider provider) {
        return stacks
                .map(DECapabilities::getHost)
                .filter(Objects::nonNull);
    }

    default ModuleHost findHost(UUID identity, HolderLookup.Provider access) {
        return getHosts(getInventoryStacks(), access)
                .filter(provider -> provider.getIdentity().equals(identity))
                .findFirst()
                .orElse(null);
    }

    default UUID getIdentity(ItemStack stack, HolderLookup.Provider access) {
        try (PropertyProvider provider = DECapabilities.getHost(stack)) {
            if (!stack.isEmpty() && provider != null) {
                return provider.getIdentity();
            }
        }
        return null;
    }
}
