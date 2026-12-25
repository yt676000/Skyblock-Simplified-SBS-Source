/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which step of buying the open Auction House menu is, and whether the page's one action button may
 * be pressed. Pure: slot names and lore in, an answer out.
 *
 * <p>Legitimacy: a {@link View} names at most one slot, and {@link Gate} lets one press through per
 * step of one container. Nothing here presses anything, and a press is never kept for later.
 */
public final class FlipDeskFlow {

    /** What the open menu is. */
    public enum Step {
        /** Not a menu this page knows: the original stays visible. */
        UNKNOWN,
        /** A known menu whose buttons have not arrived yet. */
        LOADING,
        /** A new auction nobody can buy yet ("Can buy in: 19s"); the menu counts down by itself. */
        TOO_EARLY,
        /** {@code BIN Auction View} of an auction that can be bought. */
        BUY,
        /** {@code Confirm Purchase}. */
        CONFIRM,
        /** The Auction House's front page; the button leads to the bought items. */
        PURCHASES,
        /** {@code Your Bids}, with something bought to open. */
        BOUGHT_ITEM,
        /** {@code BIN Auction View} of a bought item that can be collected. */
        COLLECT,
        /** A known menu with nothing to press: sold, expired, too expensive, nothing to collect. */
        BLOCKED,
        /** A selling menu with one slot to press ({@link FlipDeskSell}); the note is the button's label. */
        SELL,
        /** {@code Confirm BIN Auction}; the cost is the fee. */
        SELL_CONFIRM,
        /** The player's own auction, which its slot cancels at once. */
        CANCEL,
        /** A selling menu that waits for something set on the page; the note says what. */
        SELL_BLOCKED
    }

    /**
     * One reading of the menu.
     *
     * @param slot the slot the button stands for, or -1
     * @param item the item the menu is about, as the menu names it, or empty
     * @param cost the coins the menu asks for, or -1 when it does not say
     * @param note why nothing can be pressed, or empty
     */
    public record View(Step step, int slot, String item, long cost, String note) {
        public static final View UNKNOWN = new View(Step.UNKNOWN, -1, "", -1, "");
        static final View LOADING = new View(Step.LOADING, -1, "", -1, "");
    }

    /** The open menu's own slots (not the player's inventory). Names and lore without colours. */
    public interface Slots {
        int size();

        /** The slot's item name; empty for an empty slot. */
        String name(int slot);

        List<String> lore(int slot);
    }

    private static final Pattern COINS = Pattern.compile("([0-9][0-9,]*)(?:\\.[0-9]+)? coins?");

    private static final String NOTHING = "Nothing to collect";

    private static final int VIEW_ITEM = 13;
    private static final int VIEW_BUTTON = 31;
    private static final int VIEW_GO_BACK = 49;
    /** The Buy button moves here in the player's own auction, where 31 is empty. */
    private static final int VIEW_OWN_BUTTON = 29;
    private static final int CONFIRM_BUTTON = 11;
    private static final int CONFIRM_CANCEL = 15;
    private static final int HOUSE_BIDS = 13;
    private static final int HOUSE_CLOSE = 31;
    private static final int BIDS_FIRST = 10;
    private static final int BIDS_LAST = 16;
    private static final int BIDS_GO_BACK = 22;

    private FlipDeskFlow() {
    }

    /** Reads the open menu. Never null. */
    public static View read(String title, Slots slots) {
        String t = title == null ? "" : title.trim();
        return switch (t) {
            case "BIN Auction View" -> slots.size() > VIEW_GO_BACK ? auctionView(slots) : View.UNKNOWN;
            case "Confirm Purchase" -> slots.size() > CONFIRM_CANCEL ? confirm(slots) : View.UNKNOWN;
            case "Auction House", "Co-op Auction House" -> slots.size() > HOUSE_CLOSE ? house(slots) : View.UNKNOWN;
            case "Your Bids" -> slots.size() > BIDS_GO_BACK ? bids(slots) : View.UNKNOWN;
            default -> View.UNKNOWN;
        };
    }

    private static View auctionView(Slots slots) {
        String button = slots.name(VIEW_BUTTON).trim();
        List<String> lore = slots.lore(VIEW_BUTTON);
        String item = slots.name(VIEW_ITEM).trim();
        if (has(slots.lore(VIEW_OWN_BUTTON), "This is your own auction!")) {
            return View.UNKNOWN; // managing your own auction stays with the original menu
        }
        String buyableIn = after(slots.lore(VIEW_ITEM), "Can buy in: ");
        if (!buyableIn.isEmpty()) {
            return new View(Step.TOO_EARLY, -1, item, -1, "Can buy in " + buyableIn);
        }
        if (button.equals("Buy Item Right Now") && has(lore, "Click to purchase!")) {
            return new View(Step.BUY, VIEW_BUTTON, item, coins(lore, "Price: "), "");
        }
        if (button.equals("Collect Auction") && has(lore, "Click to pick up item!")) {
            return new View(Step.COLLECT, VIEW_BUTTON, item, -1, "");
        }
        // A status is the auction's end, whatever else has arrived or stays missing.
        if (slots.name(VIEW_GO_BACK).isBlank() && after(slots.lore(VIEW_ITEM), "Status: ").isEmpty()) {
            return View.LOADING;
        }
        return new View(Step.BLOCKED, -1, item, -1, reason(slots, button, lore));
    }

    /** The menu's own words for why it cannot be bought: the item's status, else the button. */
    private static String reason(Slots slots, String button, List<String> buttonLore) {
        for (String line : slots.lore(VIEW_ITEM)) {
            if (line.trim().startsWith("Status: ")) {
                return line.trim().substring(8);
            }
        }
        for (int i = buttonLore.size() - 1; i >= 0; i--) {
            String line = buttonLore.get(i).trim();
            if (!line.isEmpty()) {
                return line;
            }
        }
        return button.isEmpty() ? "Not for sale" : button;
    }

    private static View confirm(Slots slots) {
        List<String> lore = slots.lore(CONFIRM_BUTTON);
        if (slots.name(CONFIRM_BUTTON).trim().equals("Confirm Purchase") && has(lore, "Click to confirm!")) {
            return new View(Step.CONFIRM, CONFIRM_BUTTON, after(lore, "Purchasing: "), coins(lore, "Cost: "), "");
        }
        return slots.name(CONFIRM_CANCEL).isBlank() ? View.LOADING : View.UNKNOWN;
    }

    private static View house(Slots slots) {
        // Without anything bought the button still reads "Manage Bids"; one click turns it into
        // "View Bids" in place.
        if (has(slots.lore(HOUSE_BIDS), "You don't have any outstanding bids.")) {
            return new View(Step.BLOCKED, -1, "", -1, NOTHING);
        }
        if (slots.name(HOUSE_BIDS).trim().equals("Manage Bids")) {
            return has(slots.lore(HOUSE_BIDS), "Loading...") ? View.LOADING
                    : new View(Step.PURCHASES, HOUSE_BIDS, "", -1, "");
        }
        return slots.name(HOUSE_CLOSE).isBlank() ? View.LOADING : View.UNKNOWN;
    }

    private static View bids(Slots slots) {
        for (int slot = BIDS_FIRST; slot <= BIDS_LAST; slot++) {
            List<String> lore = slots.lore(slot);
            if (has(lore, "Status: Sold!") && has(lore, "Click to inspect!")) {
                return new View(Step.BOUGHT_ITEM, slot, slots.name(slot).trim(), -1, "");
            }
        }
        return slots.name(BIDS_GO_BACK).isBlank() ? View.LOADING
                : new View(Step.BLOCKED, -1, "", -1, NOTHING);
    }

    private static boolean has(List<String> lore, String text) {
        for (String line : lore) {
            if (line.trim().equals(text)) {
                return true;
            }
        }
        return false;
    }

    private static String after(List<String> lore, String label) {
        for (String line : lore) {
            if (line.trim().startsWith(label)) {
                return line.trim().substring(label.length()).trim();
            }
        }
        return "";
    }

    private static long coins(List<String> lore, String label) {
        Matcher m = COINS.matcher(after(lore, label));
        if (!m.find()) {
            return -1;
        }
        try {
            return Long.parseLong(m.group(1).replace(",", ""));
        } catch (NumberFormatException tooLong) {
            return -1;
        }
    }

    /**
     * Holds the button back until a press can only mean what it says: the step has been on screen
     * for {@value #SETTLE_MS} ms, and this step of this container was not already pressed. A double
     * click therefore cannot run from Buy into Confirm. A press the server never answered frees the
     * button after {@value #RETRY_MS} ms, for the player to press again.
     */
    public static final class Gate {

        static final long SETTLE_MS = 250L;
        static final long RETRY_MS = 3_000L;

        private int container = Integer.MIN_VALUE;
        private View view = View.UNKNOWN;
        private long since;
        private long pressedAt = Long.MIN_VALUE;

        /** The menu as it is now; a change of container or of what the button does starts the wait. */
        public void see(int containerId, View now, long nowMs) {
            if (containerId != container || now.step() != view.step() || now.slot() != view.slot()
                    || now.cost() != view.cost()) {
                container = containerId;
                since = nowMs;
                pressedAt = Long.MIN_VALUE;
            }
            view = now;
        }

        public boolean mayPress(long nowMs) {
            return nowMs - since >= SETTLE_MS && !waiting(nowMs);
        }

        /** Whether a press is out and unanswered. */
        public boolean waiting(long nowMs) {
            return pressedAt != Long.MIN_VALUE && nowMs - pressedAt < RETRY_MS;
        }

        public void pressed(long nowMs) {
            pressedAt = nowMs;
        }
    }
}
