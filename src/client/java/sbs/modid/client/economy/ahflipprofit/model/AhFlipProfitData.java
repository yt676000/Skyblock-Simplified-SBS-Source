/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit.model;

import java.util.ArrayList;
import java.util.List;

/**
 * The AH Flip Profit Tracker's per-profile file, {@code ah_flip_profit.json}. Holds only the
 * player's own buys, listings and sales: item names and coin amounts, never another player's name.
 */
public final class AhFlipProfitData {

    public static final int SCHEMA_VERSION = 1;

    public int schemaVersion = SCHEMA_VERSION;
    /** Items bought and not yet sold, oldest first. */
    public List<Lot> open = new ArrayList<>();
    /** The player's live listings, oldest first; one is consumed by a sale, expiry or cancel. */
    public List<Listing> listings = new ArrayList<>();
    /**
     * Lots taken out of {@link #open} because their listing was gone from Manage Auctions (sold or
     * claimed unseen, taken back). Kept a while, oldest first, capped: a later sale line still finds
     * its cost here, and a listing seen live again puts the lot back.
     */
    public List<Lot> dropped = new ArrayList<>();
    /** Finished flips, oldest first, capped; the all-time figures below are not. */
    public List<Flip> flips = new ArrayList<>();
    public long allTimeProfit;
    public int allTimeFlips;
    /** The most profitable single flip ever booked; empty name until one is (or backfilled from {@link #flips}). */
    public long allTimeBestProfit;
    public String allTimeBestName = "";
    /** Sales nothing bought matched (bought before the tracker, on another profile, or reforged). */
    public int untrackedSales;
    public long untrackedRevenue;

    /** One bought item (or stack) still held. */
    public static final class Lot {
        public String name = "";
        public String key = "";
        public int count = 1;
        /** What was paid for the {@link #count} items. */
        public long cost;
        /** Listing fees already lost on this lot by listings that expired or were cancelled. */
        public long fees;
        public long boughtAt;
        /** Bought by winning a bid rather than as a BIN. */
        public boolean bid;
        /** When it was moved to {@link #dropped}; 0 while held. */
        public long droppedAt;
    }

    /** One of the player's listings. */
    public static final class Listing {
        public String key = "";
        public long price;
        public long at;
    }

    /** One finished flip. */
    public static final class Flip {
        public String name = "";
        public int count = 1;
        public long cost;
        /** Listing fees: lost on earlier listings plus the selling listing's fee. */
        public long fees;
        /** Coins collected, after the claim tax. */
        public long revenue;
        public long boughtAt;
        public long soldAt;
        /** The selling listing's fee was estimated from the sale price, no listing line was seen. */
        public boolean feeEstimated;

        public long profit() {
            return revenue - cost - fees;
        }
    }
}
