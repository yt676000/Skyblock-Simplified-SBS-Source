/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.item.MenuFiller;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.auctions.logic.AuctionViewInfo;
import sbs.modid.client.economy.auctions.logic.AuctionViewInfo.Info;
import sbs.modid.client.economy.auctions.logic.AuctionViewInfo.Kind;
import sbs.modid.client.economy.auctions.logic.AuctionViewInfo.Versus;
import sbs.modid.client.economy.itemvalue.ItemAppraisal;
import sbs.modid.client.economy.prices.ItemPriceKey;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

/**
 * Fills the empty cells of Hypixel's single-auction menu ("BIN Auction View" / "Auction View")
 * with what the lore says about the listing.
 *
 * <p>The menu is a 6-row chest using three slots: the item (13), the buy/bid button (31) and close
 * (49); every other cell is a blank filler pane. Each info card covers a run of cells in one row
 * and is drawn only when all of them are empty or filler, so a menu variant that puts something
 * there keeps it visible.
 *
 * <p><b>Drawn at the TAIL of {@code extractSlots}</b>, after the items and the hover highlight, as
 * one opaque panel per card: drawn at the HEAD (with the reskin panel) the filler pane icons and
 * the slot highlight went over the text and washed it out. Draw-only - no input is taken, so the
 * three real slots stay clickable; the vanilla tooltip is suppressed only over cards actually
 * painted ({@link #coversForTooltip}), where it would describe an invisible filler pane.
 *
 * <p>Layout, rows 0-5: item name in its rarity colour | seller, buyer | est. value + price vs LBIN |
 * LBIN, price | bids and next bid (auction) or instant-buy note (BIN) | type, time left or status. All cards are one
 * line, centred vertically, scaled down to fit (never below {@link #MIN_SCALE}), then ellipsised.
 */
public final class AuctionViewPanel {

    private static final int ITEM_SLOT = 13;
    private static final int BUTTON_SLOT = 31;
    private static final int GREEN = 0xFF55FF55;
    private static final int GOLD = 0xFFFFAA00;
    private static final float MIN_SCALE = 0.6f;
    private static final int PAD = 4;

    /** Appraisal is cached per item stack instance: the menu keeps the same stack while open. */
    private static ItemStack cachedStack;
    private static long cachedValue = -1;
    private static boolean cachedValuePartial;
    private static long cachedLbin = -1;
    private static String cachedName = "";
    private static int cachedNameColor = 0xFFFFFFFF;

    /** Cards painted this frame, absolute screen coords {x, y, w, h}; read by the tooltip check. */
    private static final List<int[]> painted = new ArrayList<>();
    private static AbstractContainerScreen<?> paintedFor;

    private AuctionViewPanel() {
    }

    /** Whether the vanilla tooltip at this point would sit over a card painted this frame. */
    public static boolean coversForTooltip(AbstractContainerScreen<?> screen, int mouseX, int mouseY) {
        if (screen != paintedFor) {
            return false;
        }
        for (int[] r : painted) {
            if (mouseX >= r[0] && mouseX < r[0] + r[2] && mouseY >= r[1] && mouseY < r[1] + r[3]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Draws the cards when {@code screen} is an auction view; does nothing otherwise. Slot-relative
     * space; {@code left}/{@code top} only record the painted rectangles in screen space.
     */
    public static void draw(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int left, int top) {
        painted.clear();
        paintedFor = null;
        String title = screen.getTitle().getString().replaceAll("§.", "");
        if (!AuctionViewInfo.isAuctionView(title)) {
            return;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu.slots.size() < 54) {
            return;
        }
        ItemStack item = menu.getSlot(ITEM_SLOT).getItem();
        ItemStack button = menu.getSlot(BUTTON_SLOT).getItem();
        if (item.isEmpty()) {
            return;
        }
        paintedFor = screen;
        Info info = AuctionViewInfo.parse(title, ItemPriceKey.lore(item), ItemPriceKey.lore(button));
        appraise(item);
        Ctx c = new Ctx(g, Minecraft.getInstance().font, menu, left, top);

        // Row 0, above the item: its name in the rarity colour (scaled, then ellipsised).
        c.card(0, 8, new Part(cachedName, cachedNameColor));
        String value = cachedValue > 0
                ? NumberDisplay.shorten(cachedValue) + (cachedValuePartial ? "+" : "") : "?";
        String lbin = cachedLbin > 0 ? NumberDisplay.shorten(cachedLbin) : "?";

        // Row 1, beside the item: seller and buyer / top bidder, rank prefix dropped.
        String seller = AuctionViewInfo.stripRank(info.seller());
        String buyer = AuctionViewInfo.stripRank(info.buyer());
        c.card(9, 12, new Part("Seller ", SBSTheme.TEXT_MUTED), new Part(seller != null ? seller : "?", SBSTheme.TEXT));
        String buyerLabel = info.kind() == Kind.BIN || info.status() != null ? "Buyer " : "Top bid ";
        c.card(14, 17, new Part(buyerLabel, SBSTheme.TEXT_MUTED),
                new Part(buyer != null ? buyer : "none yet", buyer != null ? SBSTheme.TEXT : SBSTheme.TEXT_MUTED));

        // Row 2: price against LBIN (BIN) or est. value (bid auction).
        boolean useLbin = cachedLbin > 0 && info.kind() == Kind.BIN;
        long reference = useLbin ? cachedLbin : cachedValue;
        String refName = useLbin ? "LBIN" : "est. value";
        Versus vs = AuctionViewInfo.versus(info.price(), reference);
        // Est. value leads this card: "Est. value X  LBIN Y" does not fit a 4-slot card at GUI
        // scale 4 (it ellipsised), so LBIN went beside the button and value came here.
        Part valuePart = new Part("Value ", SBSTheme.TEXT_MUTED);
        Part valueAmount = new Part(value + "  ·  ", SBSTheme.TEXT);
        switch (vs) {
            case AT -> c.card(18, 26, valuePart, valueAmount, new Part("At " + refName
                    + (useLbin && info.status() == null ? " (may be the lowest)" : ""), SBSTheme.TEXT));
            case BELOW, ABOVE -> {
                long diff = info.price() - reference;
                double pct = AuctionViewInfo.diffPercent(info.price(), reference);
                int color = vs == Versus.BELOW ? GREEN : SBSTheme.WARN;
                c.card(18, 26, valuePart, valueAmount, new Part(String.format(Locale.ROOT, "%.1f%% ", Math.abs(pct)), color),
                        new Part(vs == Versus.BELOW ? "below " : "above ", SBSTheme.TEXT_MUTED),
                        new Part(refName + " ", SBSTheme.TEXT_MUTED),
                        new Part("(" + (diff > 0 ? "+" : "") + NumberDisplay.shorten(diff) + ")", color));
            }
            default -> c.card(18, 26, valuePart, valueAmount, new Part("No price to compare yet", SBSTheme.TEXT_MUTED));
        }

        // Row 3, beside the button: LBIN left, price right - the two numbers to compare.
        c.card(27, 30, new Part("LBIN ", SBSTheme.TEXT_MUTED), new Part(lbin, SBSTheme.TEXT));
        if (info.price() >= 0) {
            c.card(32, 35, new Part(NumberDisplay.format(info.price()), GOLD));
        }

        // Row 4: bids and next minimum bid (auction), or the BIN note.
        if (info.kind() == Kind.AUCTION) {
            String bids = info.bids() < 0 ? "? bids" : info.bids() == 0 ? "No bids" : info.bids() + " bids";
            c.card(36, 39, new Part(bids, SBSTheme.TEXT));
            c.card(41, 44, new Part("Next ", SBSTheme.TEXT_MUTED),
                    new Part(info.nextBid() >= 0 ? NumberDisplay.format(info.nextBid()) : "?", GOLD));
        } else {
            c.card(36, 44, new Part(info.priceLabel() != null ? info.priceLabel() : "Buy it now", SBSTheme.TEXT_MUTED),
                    new Part("  -  instant purchase, no bidding", SBSTheme.TEXT_MUTED));
        }

        // Row 5, beside close: the auction type left, time left (or the final status) right.
        c.card(45, 48, new Part(info.kind() == Kind.BIN ? "BIN" : "Auction (bid)", SBSTheme.ACCENT));
        if (info.status() != null) {
            boolean sold = info.status().toLowerCase(Locale.ROOT).startsWith("sold");
            c.card(50, 53, new Part(info.status(), sold ? GREEN : SBSTheme.WARN));
        } else if (info.timeLeft() != null) {
            c.card(50, 53, new Part("Ends ", SBSTheme.TEXT_MUTED), new Part(info.timeLeft(), SBSTheme.TEXT));
        }
    }

    private static void appraise(ItemStack item) {
        if (item == cachedStack) {
            return;
        }
        cachedStack = item;
        cachedName = item.getHoverName().getString().replaceAll("§.", "").trim();
        sbs.modid.client.core.item.Rarity rarity = sbs.modid.client.core.item.Rarity.detect(item);
        cachedNameColor = rarity != null ? rarity.color() | 0xFF000000 : SBSTheme.TEXT;
        ItemAppraisal.Appraisal a = ItemAppraisal.of(item);
        cachedValue = a.pricedParts() > 0 ? a.total() : -1;
        cachedValuePartial = a.unpricedParts() > 0;
        Long lbin = ItemAppraisal.firstPrice(ItemPriceKey.keysFor(item), ItemAppraisal.Side.SELL);
        cachedLbin = lbin != null ? lbin * Math.max(1, item.getCount()) : -1;
    }

    private record Part(String text, int color) {
    }

    private record Ctx(GuiGraphicsExtractor g, Font font, AbstractContainerMenu menu, int left, int top) {

        /**
         * One opaque card over slots {@code first..last} of one row, its parts on a single line,
         * centred both ways. Scaled down to fit, ellipsised below {@link #MIN_SCALE}. Skipped when a
         * covered slot holds real content.
         */
        void card(int first, int last, Part... parts) {
            for (int i = first; i <= last; i++) {
                ItemStack stack = menu.getSlot(i).getItem();
                if (!stack.isEmpty() && !MenuFiller.isFiller(stack)) {
                    return;
                }
            }
            Slot a = menu.getSlot(first);
            Slot b = menu.getSlot(last);
            int x = a.x - 1;
            int y = a.y - 1;
            int w = b.x + 17 - x;
            int h = 18;
            // Opaque base first so neither the filler icons nor the cell seams show through.
            SciFiRender.roundedRect(g, x, y, w, h, SBSTheme.SLOT_CORNER, SBSTheme.CARD_BORDER | 0xFF000000);
            SciFiRender.roundedRect(g, x + 1, y + 1, w - 2, h - 2, SBSTheme.SLOT_CORNER - 1, SBSTheme.PANEL_BASE);
            SciFiRender.roundedRectGradient(g, x + 1, y + 1, w - 2, h - 2, SBSTheme.SLOT_CORNER - 1,
                    SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);
            painted.add(new int[] {left + x, top + y, w, h});

            int room = w - PAD * 2;
            int total = 0;
            for (Part p : parts) {
                total += font.width(p.text());
            }
            float scale = total <= room ? 1f : Math.max(MIN_SCALE, room / (float) total);
            int roomScaled = (int) (room / scale);
            float drawnW = Math.min(total, roomScaled) * scale;
            float tx = x + (w - drawnW) / 2f;
            float ty = y + (h - 8 * scale) / 2f;
            g.pose().pushMatrix();
            g.pose().translate(tx, ty);
            g.pose().scale(scale, scale);
            int cx = 0;
            for (Part p : parts) {
                int left2 = roomScaled - cx;
                if (left2 <= 0) {
                    break;
                }
                String t = p.text();
                if (font.width(t) > left2) {
                    t = font.plainSubstrByWidth(t, Math.max(0, left2 - font.width("..."))) + "...";
                }
                g.text(font, Component.literal(t), cx, 0, p.color(), false);
                cx += font.width(t);
            }
            g.pose().popMatrix();
        }
    }
}
