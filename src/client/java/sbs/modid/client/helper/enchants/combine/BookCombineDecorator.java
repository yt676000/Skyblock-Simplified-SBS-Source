/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.enchants.combine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.item.SkyblockItem;
import sbs.modid.client.core.item.StackCache;
import sbs.modid.client.core.mixin.AbstractContainerScreenAccessor;
import sbs.modid.client.economy.prices.BazaarPriceCache;
import sbs.modid.client.economy.recipe.logic.EnchantmentRecipeProvider;
import sbs.modid.client.helper.enchants.EnchantNames;
import sbs.modid.client.helper.enchants.combine.BookPairs.Book;
import sbs.modid.client.ui.render.MenuFrame;
import sbs.modid.client.ui.render.RenderTier;
import sbs.modid.client.ui.render.SlotDecorations;
import sbs.modid.client.ui.render.SlotDecorator;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Enchanted Book Helper: outlines the books that combine with each other, in your inventory and in
 * Hypixel's Anvil menu, one colour per kind. Hovering one, or putting one in the anvil, frames its
 * partners in white, and the tooltip names the result.
 *
 * <p>It only shows. Moving the books and paying for the combine stay the player's clicks.
 *
 * <p>The groups are worked out a few times a second at most; a frame only looks up the group of the
 * books that are in the slots. Render thread only.
 */
public final class BookCombineDecorator implements SlotDecorator {

    /** Title of Hypixel's anvil menu, as {@link MenuFrame#normalised()} gives it. */
    private static final String ANVIL_TITLE = "anvil";

    private static final long REFRESH_MS = 150;
    private static final int PARTNER_FRAME = 0xFFFFFFFF;
    private static final int PARTNER_FILL = 0x55FFFFFF;
    private static final int FILL_ALPHA = 0x40000000;
    private static final int[] COLORS = {
            0xFF55FF55, 0xFF55FFFF, 0xFFFFAA00, 0xFFFF55FF, 0xFFFFFF55, 0xFF5C8CFF, 0xFFFF6B6B,
    };

    /** Highest tier looked for in the Bazaar's product ids. */
    private static final int HIGHEST_TIER = 10;

    /** The one enchant of a single-enchant book; null for everything else. */
    private static final StackCache<Book> BOOKS =
            new StackCache<>(256, BookCombineDecorator::read, DataComponents.CUSTOM_DATA);

    /** A group as drawn: its colour, whether its partner lies in the anvil, and its tooltip line. */
    private record Shown(int color, boolean inAnvil, List<Component> tooltip) {
    }

    /** The menu {@link #shown} was worked out for; weak, so a closed one is not kept alive. */
    private static WeakReference<AbstractContainerMenu> readMenu = new WeakReference<>(null);
    private static long refreshedAt;
    private static Map<Book, Shown> shown = Map.of();

    /** ServiceLoader needs a public no-arg constructor. */
    public BookCombineDecorator() {
    }

    @Override
    public String id() {
        return "book_combine";
    }

    /** Above the item labels (50), below search highlights and protection markers. */
    @Override
    public int order() {
        return 120;
    }

    @Override
    public RenderTier tier(MenuFrame frame) {
        return RenderTier.when(isBookScreen(frame));
    }

    private static boolean isBookScreen(MenuFrame frame) {
        return frame.screen() instanceof InventoryScreen || ANVIL_TITLE.equals(frame.normalised());
    }

    @Override
    public void decorate(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!ConfigManager.getInstance().get().itemOverlay.bookCombineHelper || !isBookScreen(MenuFrame.of(screen))) {
            shown = Map.of();
            readMenu.clear();
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        long now = System.currentTimeMillis();
        if (readMenu.get() != menu || now - refreshedAt >= REFRESH_MS) {
            readMenu = new WeakReference<>(menu);
            refreshedAt = now;
            refresh(menu);
        }
        if (shown.isEmpty()) {
            return;
        }
        Slot hoveredSlot = ((AbstractContainerScreenAccessor) screen).skyblockSimplified$hoveredSlot();
        Book hovered = hoveredSlot == null ? null : book(hoveredSlot.getItem());
        for (Slot slot : menu.slots) {
            Book book = slot.container instanceof Inventory ? book(slot.getItem()) : null;
            Shown group = book == null ? null : shown.get(book);
            if (group == null) {
                continue;
            }
            if (group.inAnvil() || (book.equals(hovered) && slot != hoveredSlot)) {
                SlotDecorations.box(g, slot, PARTNER_FILL, PARTNER_FRAME);
            } else {
                SlotDecorations.box(g, slot, (group.color() & 0xFFFFFF) | FILL_ALPHA, group.color());
            }
        }
    }

    /** The line for a book that combines with another one on the open screen, else empty. */
    public static List<Component> tooltip(ItemStack stack) {
        if (shown.isEmpty()) {
            return List.of();
        }
        Book book = book(stack);
        Shown group = book == null ? null : shown.get(book);
        return group == null ? List.of() : group.tooltip();
    }

    private static void refresh(AbstractContainerMenu open) {
        List<Book> carried = new ArrayList<>();
        List<Book> inMenu = new ArrayList<>();
        for (Slot slot : open.slots) {
            Book book = book(slot.getItem());
            if (book != null) {
                (slot.container instanceof Inventory ? carried : inMenu).add(book);
            }
        }
        if (carried.isEmpty()) {
            shown = Map.of();
            return;
        }
        Map<Book, Shown> next = new HashMap<>();
        int index = 0;
        for (BookPairs.Group group : BookPairs.find(carried, inMenu, BookCombineDecorator::knownMax)) {
            next.put(group.book(), new Shown(COLORS[index++ % COLORS.length], group.inAnvil(),
                    List.of(line(group))));
        }
        shown = next;
    }

    private static Component line(BookPairs.Group group) {
        String result = EnchantNames.displayName(group.book().enchant()) + " " + group.resultTier();
        return Component.literal("§7Two of these make §a" + result + "§7 in an anvil"
                + (group.count() > 1 ? " §8(you have " + group.count() + ")" : ""));
    }

    /**
     * The highest tier an enchant has: from the enchant list, or from the Bazaar's products while that
     * list has not loaded. 0 when neither knows it, and then the book is not marked.
     */
    private static int knownMax(String enchant) {
        int max = EnchantmentRecipeProvider.maxLevelOf(enchant);
        if (max > 0) {
            return max;
        }
        String prefix = "ENCHANTMENT_" + enchant.toUpperCase(Locale.ROOT) + "_";
        var products = BazaarPriceCache.getInstance().ids();
        for (int tier = HIGHEST_TIER; tier > 0; tier--) {
            if (products.contains(prefix + tier)) {
                return tier;
            }
        }
        return 0;
    }

    private static Book book(ItemStack stack) {
        return stack == null || stack.isEmpty() ? null : BOOKS.get(stack);
    }

    private static Book read(ItemStack stack) {
        if (!"ENCHANTED_BOOK".equals(SkyblockItem.id(stack))) {
            return null;
        }
        CompoundTag enchants = SkyblockItem.extraAttributes(stack).getCompoundOrEmpty("enchantments");
        if (enchants.keySet().size() != 1) {
            return null;   // a book with several enchants has no single partner
        }
        String key = enchants.keySet().iterator().next();
        int tier = enchants.getIntOr(key, 0);
        return tier > 0 ? new Book(key.toLowerCase(Locale.ROOT), tier) : null;
    }
}
