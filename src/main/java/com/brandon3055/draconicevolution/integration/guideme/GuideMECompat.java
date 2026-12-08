package com.brandon3055.draconicevolution.integration.guideme;

import com.brandon3055.draconicevolution.DraconicEvolution;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.lang.reflect.Method;

/**
 * The in-game guide is GuideME only (DA #83): guide {@code draconicevolution:guide} from
 * {@code guideme_guides/guide.json} + {@code guides/draconicevolution/guide/}. GuideME is optional and this build has
 * no GuideME jar to compile against, so it is reached by reflection ({@code guideme.GuidesCommon.openGuide}); when it is
 * missing or the call fails the player gets a chat message instead.
 */
public final class GuideMECompat {
    private GuideMECompat() {}

    public static final String MODID = "guideme";
    public static final Identifier GUIDE = Identifier.fromNamespaceAndPath(DraconicEvolution.MODID, "guide");

    /** The old Patchouli guide book (players may still hold one): item patchouli:guide_book with patchouli:book = our guide. */
    private static final Identifier PATCHOULI_BOOK_ITEM = Identifier.fromNamespaceAndPath("patchouli", "guide_book");
    private static final Identifier PATCHOULI_BOOK_COMPONENT = Identifier.fromNamespaceAndPath("patchouli", "book");

    public static boolean isLoaded() {
        return ModList.get().isLoaded(MODID);
    }

    public static Component missingMessage() {
        return Component.literal("The Draconic Evolution Guide needs the GuideME mod, which is not installed.").withStyle(ChatFormatting.GOLD);
    }

    /** Opens the guide for this player, or tells them in chat why it can't. Call on the server. */
    public static boolean open(ServerPlayer player) {
        if (isLoaded() && openGuide(player)) return true;
        player.sendSystemMessage(missingMessage());
        return false;
    }

    private static boolean openGuide(ServerPlayer player) {
        try {
            Class<?> common = Class.forName("guideme.GuidesCommon");
            for (Method m : common.getMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (m.getName().equals("openGuide") && t.length == 2 && t[0].isAssignableFrom(ServerPlayer.class) && t[1] == Identifier.class) {
                    m.invoke(null, player, GUIDE);
                    return true;
                }
            }
            DraconicEvolution.LOGGER.warn("GuideME is loaded but GuidesCommon.openGuide(Player, Identifier) was not found");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            DraconicEvolution.LOGGER.warn("Could not open the GuideME guide {}", GUIDE, e);
        }
        return false;
    }

    /** Old Patchouli guide books (their Patchouli pages are gone) open the GuideME guide instead. */
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!isOldGuideBook(event.getItemStack())) return;
        if (event.getEntity() instanceof ServerPlayer player) open(player);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    static boolean isOldGuideBook(ItemStack stack) {
        if (stack.isEmpty() || !PATCHOULI_BOOK_ITEM.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()))) return false;
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(PATCHOULI_BOOK_COMPONENT);
        if (type == null) return false;
        Object book = stack.get(type);
        return book != null && GUIDE.toString().equals(book.toString());
    }
}
