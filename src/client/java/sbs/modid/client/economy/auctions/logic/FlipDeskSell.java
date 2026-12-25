/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import sbs.modid.client.economy.auctions.logic.FlipDeskFlow.Slots;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlow.Step;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlow.View;
import sbs.modid.client.economy.localflips.logic.FlipText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Auction House's selling menus: which one slot takes the listing the player asked for one step
 * further, and what the player's own auctions menu holds. Pure, and it presses nothing: like
 * {@link FlipDeskFlow}, every answer names at most one slot for one press.
 *
 * <p>BIN auctions only. A menu or a line that was never recorded is {@link View#UNKNOWN}, so the
 * original menu shows.
 */
public final class FlipDeskSell {

    /** The durations the menu offers as buttons, in hours; any other goes through its sign. */
    public static final int[] PRESET_HOURS = {1, 6, 12, 24, 48};
    /** The label once an item is up; the press goes back to an empty create menu. */
    public static final String LISTED = "Listed - next item";
    public static final int MAX_HOURS = 14 * 24;

    private static final int PRESET_FIRST = 10;
    private static final int CUSTOM_SLOT = 16;
    private static final int DURATION_BACK = 31;
    private static final int ITEM = 13;
    private static final int CREATE = 29;
    private static final int PRICE = 31;
    private static final int DURATION = 33;
    private static final int SWITCH = 48;
    private static final int GO_BACK = 49;
    private static final int HOUSE_MANAGE = 15;
    private static final int HOUSE_CLOSE = 31;
    private static final int CONFIRM = 11;
    private static final int CONFIRM_CANCEL = 15;
    private static final int OWN_CANCEL = 33;

    private static final Pattern GROUPED = Pattern.compile("[0-9]{1,3}(?:[,.][0-9]{3})+");
    private static final Pattern NAMED_COINS = Pattern.compile("^Item price: ([0-9][0-9,]*) coins?$");
    private static final Pattern DURATION_PART = Pattern.compile("([0-9]+) (Day|Hour|Minute)s?");
    private static final Pattern FEE = Pattern.compile("^(?:Creation fee|Cost): ([0-9][0-9,]*) coins?$");

    /**
     * What the player set on the page.
     *
     * @param slot  the menu slot of the item picked in the inventory, or -1
     * @param item  its name
     * @param price coins, 0 while none is entered
     * @param hours 0 to keep what the menu has
     */
    public record Wish(int slot, String item, long price, int hours) {
    }

    /** What a sign the server opened asks for. */
    public enum Sign { PRICE, HOURS }

    /** One of the player's own auctions, or a button, in the open menu. */
    public record Own(int slot, String name, String detail, String endsIn) {
    }

    private FlipDeskSell() {
    }

    // ------------------------------------------------------------------ listing an item

    /** The next step of listing {@code wish} from the open menu. */
    public static View listing(String title, Slots slots, Wish wish) {
        return switch (title == null ? "" : title.trim()) {
            case "Auction House", "Co-op Auction House" -> slots.size() > HOUSE_CLOSE ? house(slots) : View.UNKNOWN;
            case "Manage Auctions" -> button(slots, "Create Auction", "New auction");
            case "Create Auction" -> slots.size() > GO_BACK ? bids(slots) : View.UNKNOWN;
            case "Create BIN Auction" -> slots.size() > GO_BACK ? create(slots, wish) : View.UNKNOWN;
            case "Auction Duration" -> slots.size() > DURATION_BACK ? duration(slots, wish) : View.UNKNOWN;
            case "Confirm BIN Auction" -> slots.size() > CONFIRM_CANCEL ? confirm(slots) : View.UNKNOWN;
            case "BIN Auction View" -> slots.size() > GO_BACK ? listed(slots) : View.UNKNOWN;
            default -> View.UNKNOWN;
        };
    }

    private static View house(Slots slots) {
        String name = slots.name(HOUSE_MANAGE).trim();
        if (name.equals("Create Auction")) {
            return sell(HOUSE_MANAGE, "", -1, "New auction");
        }
        if (name.equals("Manage Auctions")) {
            return sell(HOUSE_MANAGE, "", -1, "Open my auctions");
        }
        return name.isEmpty() || name.equals("Auctions Management") ? View.LOADING : View.UNKNOWN;
    }

    /** The form for auctions with bids; this page only lists BIN. */
    private static View bids(Slots slots) {
        if (slots.name(GO_BACK).isBlank()) {
            return View.LOADING;
        }
        return slots.name(SWITCH).trim().equals("Switch to BIN") ? sell(SWITCH, "", -1, "Switch to BIN") : View.UNKNOWN;
    }

    private static View create(Slots slots, Wish wish) {
        Matcher price = NAMED_COINS.matcher(slots.name(PRICE).trim());
        String time = slots.name(DURATION).trim();
        if (slots.name(GO_BACK).isBlank() || slots.name(ITEM).isBlank() || slots.name(CREATE).isBlank()
                || slots.name(PRICE).isBlank() || time.isEmpty()) {
            return View.LOADING;
        }
        if (!price.matches() || !time.startsWith("Duration: ")) {
            return View.UNKNOWN;
        }
        String item = itemIn(slots);
        if (item.isEmpty()) {
            return wish.slot() < 0 ? blocked("", "Pick an item below")
                    : sell(wish.slot(), wish.item(), -1, "Put in " + wish.item());
        }
        if (wish.slot() >= 0) {
            return sell(ITEM, item, -1, "Take back " + item);
        }
        if (wish.price() <= 0) {
            return blocked(item, "Enter a price");
        }
        if (number(price.group(1)) != wish.price()) {
            return sell(PRICE, item, wish.price(), "Set price " + full(wish.price()));
        }
        int minutes = minutes(time);
        // A duration this cannot read is shown as the menu words it instead of being set forever.
        if (wish.hours() > 0 && minutes >= 0 && minutes != wish.hours() * 60) {
            return sell(DURATION, item, wish.hours(), "Set time " + hours(wish.hours()));
        }
        long fee = fee(slots.lore(CREATE));
        if (fee < 0) {
            return View.LOADING;
        }
        return sell(CREATE, item, wish.price(), "List for " + full(wish.price()) + ", " + time.substring(10));
    }

    /** The item in the create menu, or empty. Its button is renamed, so the name is in the lore. */
    public static String itemIn(Slots slots) {
        if (!slots.name(ITEM).trim().startsWith("AUCTION FOR ITEM")) {
            return "";
        }
        for (String line : slots.lore(ITEM)) {
            if (!line.isBlank()) {
                return line.trim();
            }
        }
        return "";
    }

    /** The fee the create menu shows, or -1. */
    public static long createFee(Slots slots) {
        return slots.size() > GO_BACK ? fee(slots.lore(CREATE)) : -1;
    }

    private static View duration(Slots slots, Wish wish) {
        if (slots.name(DURATION_BACK).isBlank()) {
            return View.LOADING;
        }
        if (wish.hours() <= 0) {
            return blocked("", "Pick a time below");
        }
        for (int i = 0; i < PRESET_HOURS.length; i++) {
            if (PRESET_HOURS[i] == wish.hours()) {
                return minutes(slots.name(PRESET_FIRST + i)) == wish.hours() * 60
                        ? sell(PRESET_FIRST + i, "", wish.hours(), "Pick " + hours(wish.hours())) : View.UNKNOWN;
            }
        }
        return slots.name(CUSTOM_SLOT).trim().equals("Custom Duration")
                ? sell(CUSTOM_SLOT, "", wish.hours(), "Enter " + hours(wish.hours())) : View.UNKNOWN;
    }

    private static View confirm(Slots slots) {
        String item = after(slots.lore(CONFIRM), "Selling: ");
        long fee = fee(slots.lore(CONFIRM));
        if (slots.name(CONFIRM).trim().equals("Confirm BIN Auction") && fee >= 0
                && has(slots.lore(CONFIRM), "Click to confirm!")) {
            return new View(Step.SELL_CONFIRM, CONFIRM, item, fee, "Confirm, fee " + full(fee));
        }
        return slots.name(CONFIRM_CANCEL).isBlank() ? View.LOADING : View.UNKNOWN;
    }

    /** The new auction's own view, which the server opens after the confirm. */
    private static View listed(Slots slots) {
        if (slots.name(GO_BACK).isBlank() || slots.name(CREATE).isBlank()) {
            return View.LOADING;
        }
        return isOwn(slots) ? sell(GO_BACK, slots.name(ITEM).trim(), -1, LISTED) : View.UNKNOWN;
    }

    // ------------------------------------------------------------------ the player's own auctions

    /** The next step in looking after the player's auctions. */
    public static View managing(String title, Slots slots) {
        return switch (title == null ? "" : title.trim()) {
            case "Auction House", "Co-op Auction House" -> {
                View house = slots.size() > HOUSE_CLOSE ? house(slots) : View.UNKNOWN;
                yield house.note().equals("New auction") ? blocked("", "You have no auctions") : house;
            }
            case "Manage Auctions" -> claim(slots);
            case "BIN Auction View" -> slots.size() > GO_BACK ? own(slots) : View.UNKNOWN;
            default -> View.UNKNOWN;
        };
    }

    /** Own listings before the co-op's: claiming for others is theirs to do. */
    private static View claim(Slots slots) {
        if (find(slots, "Go Back") < 0) {
            return View.LOADING;
        }
        int mine = find(slots, "Claim Your Listings Only");
        int all = find(slots, "Claim All");
        return mine >= 0 ? sell(mine, "", -1, "Claim my ended auctions")
                : all >= 0 ? sell(all, "", -1, "Claim all ended auctions") : blocked("", "Nothing to claim");
    }

    private static View own(Slots slots) {
        if (slots.name(GO_BACK).isBlank()) {
            return View.LOADING;
        }
        if (!isOwn(slots)) {
            // An own auction that sold or ended was never recorded; the claim buttons cover those.
            return View.UNKNOWN;
        }
        String item = slots.name(ITEM).trim();
        return slots.name(OWN_CANCEL).trim().equals("Cancel Auction")
                && has(slots.lore(OWN_CANCEL), "Click to cancel auction!")
                ? new View(Step.CANCEL, OWN_CANCEL, item, -1, "Cancel this auction")
                : blocked(item, "Cannot be cancelled");
    }

    /** The rows of the page's list for the open menu: the auctions, or the way back from one. */
    public static List<Own> rows(String title, Slots slots) {
        String t = title == null ? "" : title.trim();
        List<Own> out = new ArrayList<>();
        if (t.equals("Manage Auctions")) {
            for (int slot = 0; slot < slots.size(); slot++) {
                List<String> lore = slots.lore(slot);
                if (has(lore, "Click to inspect!")) {
                    out.add(new Own(slot, slots.name(slot).trim(), detail(lore), after(lore, "Ends in: ")));
                }
            }
        } else if (t.equals("BIN Auction View") && slots.size() > GO_BACK && !slots.name(GO_BACK).isBlank()) {
            out.add(new Own(GO_BACK, "Back", String.join(" ", slots.lore(GO_BACK)).trim(), ""));
        }
        return out;
    }

    private static String detail(List<String> lore) {
        StringBuilder text = new StringBuilder();
        for (String label : List.of("Buy it now: ", "Starting bid: ", "Top bid: ", "Sold for: ", "Status: ")) {
            String value = after(lore, label);
            if (!value.isEmpty()) {
                text.append(text.isEmpty() ? "" : "  ").append(value);
            }
        }
        return text.toString();
    }

    // ------------------------------------------------------------------ signs and typed values

    /** What a sign asks for, by its own two lower lines; null for any other sign. */
    public static Sign sign(String[] lines) {
        if (lines == null || lines.length < 4 || lines[2] == null || lines[3] == null) {
            return null;
        }
        String asks = lines[2].trim() + " " + lines[3].trim();
        return asks.equals("Your auction starting bid") ? Sign.PRICE
                : asks.equals("Auction hours") ? Sign.HOURS : null;
    }

    /** A typed price: {@code 4.4m}, {@code 500k}, {@code 4399536}, {@code 4,399,536}; 0 if unreadable. */
    public static long price(String text) {
        String t = text == null ? "" : text.replace(" ", "");
        return FlipText.parseCoins(GROUPED.matcher(t).matches() ? t.replaceAll("[,.]", "") : t);
    }

    /** Typed hours, 1 to {@value #MAX_HOURS}; 0 for anything else. */
    public static int typedHours(String text) {
        String t = text == null ? "" : text.trim();
        if (!t.matches("[0-9]{1,3}")) {
            return 0;
        }
        int hours = Integer.parseInt(t);
        return hours <= MAX_HOURS ? hours : 0;
    }

    /** "Duration: 6 Hours" or "2 Days" in minutes, or -1. */
    static int minutes(String text) {
        Matcher m = DURATION_PART.matcher(text);
        int total = 0;
        boolean any = false;
        while (m.find()) {
            any = true;
            total += Integer.parseInt(m.group(1))
                    * (m.group(2).equals("Day") ? 1440 : m.group(2).equals("Hour") ? 60 : 1);
        }
        return any ? total : -1;
    }

    private static String hours(int hours) {
        return hours + (hours == 1 ? " hour" : " hours");
    }

    private static String full(long coins) {
        return String.format(Locale.ROOT, "%,d", coins);
    }

    // ------------------------------------------------------------------ helpers

    private static View sell(int slot, String item, long value, String label) {
        return new View(Step.SELL, slot, item, value, label);
    }

    private static View blocked(String item, String label) {
        return new View(Step.SELL_BLOCKED, -1, item, -1, label);
    }

    private static View button(Slots slots, String name, String label) {
        int slot = find(slots, name);
        return slot >= 0 ? sell(slot, "", -1, label) : find(slots, "Go Back") < 0 ? View.LOADING : View.UNKNOWN;
    }

    private static int find(Slots slots, String name) {
        for (int slot = 0; slot < slots.size(); slot++) {
            if (slots.name(slot).trim().equals(name)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean isOwn(Slots slots) {
        return has(slots.lore(CREATE), "This is your own auction!");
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

    private static long fee(List<String> lore) {
        for (String line : lore) {
            Matcher m = FEE.matcher(line.trim());
            if (m.matches()) {
                return number(m.group(1));
            }
        }
        return -1;
    }

    private static long number(String digits) {
        try {
            return Long.parseLong(digits.replace(",", ""));
        } catch (NumberFormatException tooLong) {
            return -1;
        }
    }
}
