/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.garden.logic;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.skills.farming.model.FarmingText;
import sbs.modid.client.skills.garden.logic.VisitorShoppingList.Offer;
import sbs.modid.client.skills.garden.logic.VisitorShoppingList.VisitorCost;
import sbs.modid.client.skills.garden.ui.VisitorShoppingHud;
import sbs.modid.client.social.chat.logic.SBSChat;
import sbs.modid.client.core.util.NumberDisplay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Garden visitor log: every visitor served or refused on this profile, with the copper each
 * paid and what the items they took cost on the Bazaar, plus how long since the last visitor with a
 * rare reward.
 *
 * <p><b>Served</b> is the {@code OFFER ACCEPTED with ...} chat line {@link VisitorOfferStore} already
 * reads; the offer it recorded from the visitor's menu is handed over before it is forgotten.
 * <b>Refused</b> is inferred: a visitor who leaves the tab's {@code Visitors:} widget without an
 * accept line in the seconds around it. That also counts a visitor who left any other way, so the
 * entry is stored as "left without being served" and shown as refused - {@code ESTIMATED}, no
 * refuse chat line has been captured. A visitor whose menu was never opened is still logged, with
 * no values.
 */
public final class VisitorLog implements ProfileScopedStore {

    private static final VisitorLog INSTANCE = new VisitorLog();

    private static final int SCHEMA_VERSION = 1;
    /** Oldest entries are dropped past this; the totals keep counting. */
    private static final int MAX_ENTRIES = 500;
    /** An accept line this close to a visitor leaving the tab means it left because it was served. */
    private static final long SERVED_GRACE_MS = 15_000L;

    /** The file, as Gson sees it. Field names are the file format. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        List<Entry> entries = new ArrayList<>();
        Totals totals = new Totals();
        /** When a visitor with a rare reward was last seen (offer opened, served or refused); 0 = never. */
        long lastRareAt;
        String lastRareReward;
        String lastRareVisitor;
    }

    /** One visitor leaving. */
    static final class Entry {
        String visitor;
        boolean served;
        /** Copper paid; {@code -1} when the offer was never read. */
        int copper = -1;
        /** What the items cost at the Bazaar buy price; {@code -1} when unknown. */
        long itemCost = -1;
        boolean fullyPriced;
        String rareReward;
        long at;
    }

    /** Running totals; never trimmed with the entry list. */
    static final class Totals {
        int served;
        int refused;
        long copper;
        long itemCost;
        /** Served visitors whose cost is missing or partial, so the coin total is a lower bound. */
        int unpriced;
    }

    private final ProfileJsonFile<Data> file = new ProfileJsonFile<>("visitor-log.json", "Visitor",
            Data.class, Data::new, d -> d.schemaVersion, SCHEMA_VERSION);

    /** Visitor key -> when its accept line arrived. In memory only. */
    private final Map<String, Long> recentlyServed = new HashMap<>();

    private VisitorLog() {
        ProfileContext.getInstance().register(this);
    }

    public static VisitorLog getInstance() {
        return INSTANCE;
    }

    private static boolean enabled() {
        return ConfigManager.getInstance().get().gardenHelpers.visitorLog;
    }

    // ------------------------------------------------------------------ feeding

    /** The accept line, with the offer recorded from the menu ({@code null} when it was never opened). */
    public synchronized void onServed(String visitor, Offer offer) {
        if (!enabled()) {
            return;
        }
        recentlyServed.put(VisitorShoppingList.key(visitor), System.currentTimeMillis());
        Entry entry = entry(visitor, true, offer);
        if (offer != null && !offer.items().isEmpty()) {
            VisitorCost cost = VisitorShoppingList.visitorCosts(List.of(offer), VisitorShoppingHud::unitPrice).get(0);
            entry.itemCost = cost.cost();
            entry.fullyPriced = cost.fullyPriced();
        }
        append(entry);
    }

    /**
     * Visitors that were in the tab's widget on the last read and are not any more. Each one without
     * a recent accept line is logged as refused.
     */
    public synchronized void onLeftTab(List<String> left, Map<String, Offer> knownOffers) {
        if (!enabled() || left.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        recentlyServed.values().removeIf(at -> now - at > SERVED_GRACE_MS);
        for (String visitor : left) {
            String key = VisitorShoppingList.key(visitor);
            if (recentlyServed.remove(key) != null) {
                continue;
            }
            append(entry(visitor, false, knownOffers.get(key)));
        }
    }

    /** An offer was read from an open visitor menu: a rare reward there counts as "seen". */
    public synchronized void onOfferSeen(Offer offer) {
        if (!enabled() || offer == null || offer.rareReward() == null) {
            return;
        }
        Data data = data();
        if (data == null) {
            return;
        }
        data.lastRareAt = System.currentTimeMillis();
        data.lastRareReward = offer.rareReward();
        data.lastRareVisitor = offer.visitor();
        file.save();
    }

    private static Entry entry(String visitor, boolean served, Offer offer) {
        Entry entry = new Entry();
        entry.visitor = visitor;
        entry.served = served;
        entry.at = System.currentTimeMillis();
        if (offer != null) {
            entry.copper = offer.copper();
            entry.rareReward = offer.rareReward();
        }
        return entry;
    }

    private void append(Entry entry) {
        Data data = data();
        if (data == null) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Visitor] log: profile unknown, '{}' not recorded", entry.visitor);
            return;
        }
        data.entries.add(entry);
        while (data.entries.size() > MAX_ENTRIES) {
            data.entries.remove(0);
        }
        add(data.totals, entry);
        if (entry.rareReward != null) {
            data.lastRareAt = entry.at;
            data.lastRareReward = entry.rareReward;
            data.lastRareVisitor = entry.visitor;
        }
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Visitor] log: '{}' {} (copper {}, items {})", entry.visitor,
                entry.served ? "served" : "left without being served", entry.copper, entry.itemCost);
        file.save();
    }

    static void add(Totals totals, Entry entry) {
        if (!entry.served) {
            totals.refused++;
            return;
        }
        totals.served++;
        if (entry.copper > 0) {
            totals.copper += entry.copper;
        }
        if (entry.itemCost >= 0) {
            totals.itemCost += entry.itemCost;
        }
        if (entry.itemCost < 0 || !entry.fullyPriced) {
            totals.unpriced++;
        }
    }

    // ------------------------------------------------------------------ reads

    /** The summary in chat: totals, the last rare visitor, and the newest entries. */
    public synchronized void printToChat(int recent) {
        Data data = data();
        if (data == null) {
            SBSChat.send("§7Visitor log: your SkyBlock profile is not known yet - try again in a moment.");
            return;
        }
        if (!enabled()) {
            SBSChat.send("§7Visitor Log is off (Garden Helpers settings).");
            return;
        }
        Totals t = data.totals;
        SBSChat.send("§bVisitor log §8(this profile)");
        SBSChat.send("  §aServed " + t.served + "  §cRefused " + t.refused
                + "  §7Copper §6" + NumberDisplay.shorten((double) t.copper)
                + "  §7Items §e" + NumberDisplay.shorten((double) t.itemCost) + (t.unpriced > 0 ? "+" : "")
                + coinsPerCopper(t));
        long now = System.currentTimeMillis();
        SBSChat.send(data.lastRareAt <= 0
                ? "  §7No visitor with a rare reward seen yet."
                : "  §7Last rare reward §6" + data.lastRareReward + " §7(" + data.lastRareVisitor + ") §f"
                        + FarmingText.duration(now - data.lastRareAt) + " ago");
        int from = Math.max(0, data.entries.size() - recent);
        for (int i = data.entries.size() - 1; i >= from; i--) {
            Entry e = data.entries.get(i);
            SBSChat.send(Component.literal("  " + (e.served ? "Served " : "Refused ") + e.visitor + "  "
                            + (e.copper >= 0 ? e.copper + " copper" : "offer not read")
                            + (e.itemCost >= 0 ? ", " + NumberDisplay.shorten((double) e.itemCost)
                            + (e.fullyPriced ? "" : "+") + " coins" : "")
                            + (e.rareReward != null ? "  [" + e.rareReward + "]" : "")
                            + "  " + FarmingText.duration(now - e.at) + " ago")
                    .withStyle(e.rareReward != null ? ChatFormatting.GOLD
                            : e.served ? ChatFormatting.GRAY : ChatFormatting.DARK_GRAY));
        }
        if (data.entries.isEmpty()) {
            SBSChat.send("  §7Nothing logged yet - serve or refuse a visitor on the Garden.");
        }
    }

    static String coinsPerCopper(Totals t) {
        if (t.copper <= 0) {
            return "";
        }
        return "  §7(" + NumberDisplay.shorten((double) t.itemCost / t.copper) + (t.unpriced > 0 ? "+" : "")
                + "/copper)";
    }

    /** Drops every entry and total for this profile. */
    public synchronized void clear() {
        Data data = data();
        if (data != null) {
            data.entries.clear();
            data.totals = new Totals();
            data.lastRareAt = 0;
            data.lastRareReward = null;
            data.lastRareVisitor = null;
            file.save();
        }
    }

    // ------------------------------------------------------------------ profile

    /** The loaded file with its lists made safe to use; {@code null} while the profile is unknown. */
    private Data data() {
        Data data = file.get();
        if (data != null) {
            if (data.entries == null) {
                data.entries = new ArrayList<>();
            }
            data.entries.removeIf(e -> e == null || e.visitor == null);
            if (data.totals == null) {
                data.totals = new Totals();
            }
        }
        return data;
    }

    @Override
    public synchronized void reloadProfile() {
        recentlyServed.clear();
        file.reload();
    }

    @Override
    public synchronized void flushProfile() {
        file.save();
    }
}
