/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit.logic;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.BidPlaced;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.ClaimedWon;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.Collected;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.Event;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.Listed;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.Purchased;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.SoldGross;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat.Unlisted;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Flip;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Listing;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Lot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * The AH Flip Profit Tracker's books. Pure: time is passed in, so every rule is unit tested.
 *
 * <p><b>Buying.</b> A BIN purchase opens a {@link Lot} at the price paid. A won bid has no purchase
 * line: the claim line for an item the player bid on, with no BIN purchase of it just before, opens a
 * lot at the player's last bid on it.
 *
 * <p><b>Selling.</b> The collect line closes the oldest open lot with the same {@link AhFlipChat#key}
 * (first in, first out); a partial stack takes its share of the lot's cost. Revenue is the coins
 * collected, which already has the 1% claim tax taken off (3,352,020 sold, 3,318,500 collected).
 * The listing fee comes from the matching listing line; without one it is estimated from the gross
 * sale price, or from the collected amount, and the flip is marked estimated. A listing that expires
 * or is cancelled loses its fee, which is charged to the item's open lot.
 *
 * <p>The listing fee table is a {@code WIKI} figure, not confirmed in game: 1% below 10M, 2% below
 * 100M, 2.5% above. The duration fee is not counted.
 */
public final class AhFlipLedger {

    /** Finished flips kept in the file; older ones fall off, the all-time totals keep them. */
    static final int MAX_FLIPS = 2_000;
    /** Open lots and listings kept; a list this long is stale and the oldest are dropped. */
    static final int MAX_OPEN = 500;
    /** Dropped lots kept for a late sale line; past this the oldest go. */
    static final int MAX_DROPPED = 50;
    /** A claim this soon after a BIN purchase of the same item is that purchase's claim. */
    static final long CLAIM_AFTER_PURCHASE_MS = 60_000L;
    /** A gross sale price is remembered this long for the collect line that follows it. */
    static final long GROSS_MEMORY_MS = 14L * 24 * 3_600_000L;

    private static final Gson GSON = new GsonBuilder().create();

    private AhFlipProfitData data = new AhFlipProfitData();
    private boolean readOnly;
    private long sessionStart;
    private int revision;

    /** Not stored: the player's last bid per item, and when each item was last bought as a BIN. */
    private final Map<String, Long> lastBid = new HashMap<>();
    private final Map<String, Long> lastPurchaseAt = new HashMap<>();
    /** Not stored: gross sale prices seen in "[Auction] ... bought" lines, per key, oldest first. */
    private final Map<String, List<long[]>> gross = new HashMap<>();

    public AhFlipLedger(long now) {
        sessionStart = now;
    }

    public AhFlipProfitData data() {
        return data;
    }

    public boolean readOnly() {
        return readOnly;
    }

    public long sessionStart() {
        return sessionStart;
    }

    /** Bumped on every change; the card rebuilds when it moves. */
    public int revision() {
        return revision;
    }

    /** Books one event. Returns the flip it finished, or {@code null}. */
    public Flip apply(Event event, long now) {
        Flip done = null;
        switch (event) {
            case Purchased p -> {
                openLot(p.name(), p.count(), p.price(), false, now);
                lastPurchaseAt.put(AhFlipChat.key(p.name()), now);
            }
            case BidPlaced b -> lastBid.put(AhFlipChat.key(b.name()), b.amount());
            case ClaimedWon c -> {
                String key = AhFlipChat.key(c.name());
                Long boughtAt = lastPurchaseAt.get(key);
                Long bid = lastBid.get(key);
                if ((boughtAt == null || now - boughtAt > CLAIM_AFTER_PURCHASE_MS) && bid != null) {
                    openLot(c.name(), 1, bid, true, now);
                    lastBid.remove(key);
                }
            }
            case Listed l -> {
                Listing listing = new Listing();
                listing.key = AhFlipChat.key(l.name());
                listing.price = l.price();
                listing.at = now;
                data.listings.add(listing);
                trim(data.listings);
            }
            case SoldGross s -> {
                List<long[]> list = gross.computeIfAbsent(AhFlipChat.key(s.name()), k -> new ArrayList<>());
                list.add(new long[] {s.price(), now});
            }
            case Unlisted u -> {
                String key = AhFlipChat.key(u.name());
                Listing listing = takeListing(key);
                Lot lot = firstLot(key);
                if (listing != null && lot != null) {
                    lot.fees += listingFee(listing.price);
                }
            }
            case Collected c -> done = sell(c, now);
        }
        revision++;
        return done;
    }

    private void openLot(String name, int count, long price, boolean bid, long now) {
        Lot lot = new Lot();
        lot.name = name;
        lot.key = AhFlipChat.key(name);
        lot.count = Math.max(1, count);
        lot.cost = price;
        lot.boughtAt = now;
        lot.bid = bid;
        data.open.add(lot);
        trim(data.open);
    }

    private Flip sell(Collected c, long now) {
        String key = AhFlipChat.key(c.name());
        Listing listing = takeListing(key);
        Long grossPrice = takeGross(key, now);
        long fee;
        boolean estimated = false;
        if (listing != null) {
            fee = listingFee(listing.price);
        } else {
            long basis = grossPrice != null ? grossPrice : grossFromCollected(c.amount());
            fee = listingFee(basis);
            estimated = true;
        }
        Lot lot = firstLot(key);
        if (lot == null) {
            data.untrackedSales++;
            data.untrackedRevenue += c.amount();
            return null;
        }
        int sold = Math.min(lot.count, Math.max(1, c.count()));
        Flip flip = new Flip();
        flip.name = c.name();
        flip.count = sold;
        flip.boughtAt = lot.boughtAt;
        flip.soldAt = now;
        flip.revenue = c.amount();
        flip.feeEstimated = estimated;
        if (sold >= lot.count) {
            flip.cost = lot.cost;
            flip.fees = lot.fees + fee;
            data.open.remove(lot);
        } else {
            long costShare = lot.cost * sold / lot.count;
            long feeShare = lot.fees * sold / lot.count;
            flip.cost = costShare;
            flip.fees = feeShare + fee;
            lot.cost -= costShare;
            lot.fees -= feeShare;
            lot.count -= sold;
        }
        data.flips.add(flip);
        while (data.flips.size() > MAX_FLIPS) {
            data.flips.remove(0);
        }
        data.allTimeProfit += flip.profit();
        data.allTimeFlips++;
        if (data.allTimeBestName == null || data.allTimeBestName.isEmpty()
                || flip.profit() > data.allTimeBestProfit) {
            data.allTimeBestProfit = flip.profit();
            data.allTimeBestName = flip.name;
        }
        return flip;
    }

    /** The oldest held lot of an item; a dropped one comes back when none is held (sold unseen). */
    private Lot firstLot(String key) {
        for (Lot lot : data.open) {
            if (lot.key.equals(key)) {
                return lot;
            }
        }
        for (Iterator<Lot> it = data.dropped.iterator(); it.hasNext(); ) {
            Lot lot = it.next();
            if (lot.key.equals(key)) {
                it.remove();
                lot.droppedAt = 0;
                data.open.add(lot);
                return lot;
            }
        }
        return null;
    }

    /**
     * Squares the books with the listings Manage Auctions shows ({@code live}: one key per listing).
     * A lot that was listed but whose listing is gone moves to {@link AhFlipProfitData#dropped}; a
     * lot never listed stays held (still in the inventory). A dropped lot whose item is live again
     * is put back, so a half-loaded menu cannot lose anything for good.
     *
     * @return true when anything moved
     */
    public boolean reconcile(List<String> live, long now) {
        Map<String, Integer> liveCount = new HashMap<>();
        for (String key : live) {
            liveCount.merge(key, 1, Integer::sum);
        }
        boolean changed = false;
        // Stale listings: more recorded than live. The newest recorded ones are the live ones, so
        // the oldest go - in age order, which keeps the dropped list oldest first.
        Map<String, Integer> keep = new HashMap<>(liveCount);
        List<String> stale = new ArrayList<>();
        for (int i = data.listings.size() - 1; i >= 0; i--) {
            String key = data.listings.get(i).key;
            int left = keep.getOrDefault(key, 0);
            if (left > 0) {
                keep.put(key, left - 1);
            } else {
                stale.add(0, key);
            }
        }
        for (String key : stale) {
            takeListing(key);
            Lot lot = heldLot(key);
            if (lot != null) {
                data.open.remove(lot);
                lot.droppedAt = now;
                data.dropped.add(lot);
                changed = true;
            }
        }
        // Live listings the books lost: bring their dropped lot back.
        Map<String, Integer> heldCount = new HashMap<>();
        for (Lot lot : data.open) {
            heldCount.merge(lot.key, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : liveCount.entrySet()) {
            int missing = e.getValue() - heldCount.getOrDefault(e.getKey(), 0);
            for (int i = 0; i < missing; i++) {
                Lot lot = lastDropped(e.getKey());
                if (lot == null) {
                    break;
                }
                data.dropped.remove(lot);
                lot.droppedAt = 0;
                data.open.add(lot);
                Listing listing = new Listing();
                listing.key = lot.key;
                listing.at = now;
                data.listings.add(listing);
                changed = true;
            }
        }
        while (data.dropped.size() > MAX_DROPPED) {
            data.dropped.remove(0);
        }
        if (changed) {
            revision++;
        }
        return changed;
    }

    private Lot heldLot(String key) {
        for (Lot lot : data.open) {
            if (lot.key.equals(key)) {
                return lot;
            }
        }
        return null;
    }

    private Lot lastDropped(String key) {
        for (int i = data.dropped.size() - 1; i >= 0; i--) {
            if (data.dropped.get(i).key.equals(key)) {
                return data.dropped.get(i);
            }
        }
        return null;
    }

    private Listing takeListing(String key) {
        for (Iterator<Listing> it = data.listings.iterator(); it.hasNext(); ) {
            Listing listing = it.next();
            if (listing.key.equals(key)) {
                it.remove();
                return listing;
            }
        }
        return null;
    }

    private Long takeGross(String key, long now) {
        List<long[]> list = gross.get(key);
        if (list == null) {
            return null;
        }
        list.removeIf(e -> now - e[1] > GROSS_MEMORY_MS);
        if (list.isEmpty()) {
            gross.remove(key);
            return null;
        }
        return list.remove(0)[0];
    }

    private static <T> void trim(List<T> list) {
        while (list.size() > MAX_OPEN) {
            list.remove(0);
        }
    }

    /** The listing fee for a BIN at {@code price} (WIKI figure, duration fee not included). */
    public static long listingFee(long price) {
        if (price <= 0) {
            return 0;
        }
        if (price < 10_000_000L) {
            return price / 100;
        }
        if (price < 100_000_000L) {
            return price * 2 / 100;
        }
        return price * 25 / 1000;
    }

    /** The gross price back from a collected amount: above 1M the 1% claim tax was taken off. */
    static long grossFromCollected(long collected) {
        long gross = Math.round(collected / 0.99);
        return gross > 1_000_000L ? gross : collected;
    }

    // ------------------------------------------------------------------ session and resets

    /** Session figures: flips sold since the session started. */
    public record Session(long profit, int flips, long revenue, long bestProfit, String bestName) {
        public long perFlip() {
            return flips == 0 ? 0 : profit / flips;
        }
    }

    /**
     * The best flip ever, backfilled from the kept flip history for data saved before the
     * all-time best was recorded. {@code null} when no flip was ever booked.
     */
    public record Best(String name, long profit) {
    }

    public Best allTimeBest() {
        if (data.allTimeBestName == null || data.allTimeBestName.isEmpty()) {
            for (AhFlipProfitData.Flip flip : data.flips) {
                if (data.allTimeBestName == null || data.allTimeBestName.isEmpty()
                        || flip.profit() > data.allTimeBestProfit) {
                    data.allTimeBestProfit = flip.profit();
                    data.allTimeBestName = flip.name;
                }
            }
        }
        if (data.allTimeBestName == null || data.allTimeBestName.isEmpty()) {
            return null;
        }
        return new Best(data.allTimeBestName, data.allTimeBestProfit);
    }

    public Session session() {
        long profit = 0;
        long revenue = 0;
        int count = 0;
        long best = Long.MIN_VALUE;
        String bestName = "";
        for (Flip flip : data.flips) {
            if (flip.soldAt < sessionStart) {
                continue;
            }
            count++;
            profit += flip.profit();
            revenue += flip.revenue;
            if (flip.profit() > best) {
                best = flip.profit();
                bestName = flip.name;
            }
        }
        return new Session(profit, count, revenue, count == 0 ? 0 : best, bestName);
    }

    /** Coins tied up in items bought and not yet sold. */
    public long heldCost() {
        long sum = 0;
        for (Lot lot : data.open) {
            sum += lot.cost;
        }
        return sum;
    }

    public void resetSession(long now) {
        sessionStart = now;
        revision++;
    }

    /** Forgets the open buys and listings; finished flips and totals stay. */
    public void clearOpen() {
        data.open.clear();
        data.listings.clear();
        lastBid.clear();
        gross.clear();
        revision++;
    }

    public void resetAll() {
        data = new AhFlipProfitData();
        lastBid.clear();
        lastPurchaseAt.clear();
        gross.clear();
        revision++;
    }

    // ------------------------------------------------------------------ persistence

    public String toJson() {
        return GSON.toJson(data);
    }

    /** Loads a stored file; returns why it was not used, or {@code null}. Null/blank starts empty. */
    public String load(String json) {
        readOnly = false;
        data = new AhFlipProfitData();
        lastBid.clear();
        lastPurchaseAt.clear();
        gross.clear();
        revision++;
        if (json == null || json.isBlank()) {
            return null;
        }
        AhFlipProfitData parsed;
        try {
            parsed = GSON.fromJson(json, AhFlipProfitData.class);
        } catch (JsonParseException e) {
            return "unreadable: " + e.getMessage();
        }
        if (parsed == null) {
            return null;
        }
        if (parsed.schemaVersion > AhFlipProfitData.SCHEMA_VERSION) {
            readOnly = true;
            return "written by a newer build (schema " + parsed.schemaVersion + ")";
        }
        if (parsed.open == null) {
            parsed.open = new ArrayList<>();
        }
        if (parsed.listings == null) {
            parsed.listings = new ArrayList<>();
        }
        if (parsed.flips == null) {
            parsed.flips = new ArrayList<>();
        }
        if (parsed.dropped == null) {
            parsed.dropped = new ArrayList<>();
        }
        parsed.dropped.removeIf(l -> l == null || l.key == null);
        parsed.open.removeIf(l -> l == null || l.key == null);
        parsed.listings.removeIf(l -> l == null || l.key == null);
        parsed.flips.removeIf(f -> f == null);
        parsed.schemaVersion = AhFlipProfitData.SCHEMA_VERSION;
        data = parsed;
        return null;
    }
}
