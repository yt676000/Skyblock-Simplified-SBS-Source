/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.economy.localflips.logic.AlertGate;
import sbs.modid.client.economy.localflips.logic.LocalFlipFinder;
import sbs.modid.client.economy.localflips.model.LocalFlip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The AH Flip Screen's list: every buy-it-now flip from AH Flip Alerts and the Flip Finder, each
 * auction once, best first. Bid auctions are left out, their price is not what they will cost.
 * Client thread only.
 */
public final class FlipDeskFlips {

    /** How long the player is willing to wait for a buyer; each has its own selling price. */
    public enum Tier {
        FAST("Fast"), NORMAL("Normal"), PATIENT("Patient");

        private final String label;

        Tier(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The selling prices of a flip, -1 where the source sent none, and their hours, NaN where unknown. */
    public record Prices(long fast, double fastHours, long normal, double normalHours, long patient,
                         double patientHours) {

        public static Prices fastOnly(long fast) {
            return new Prices(fast, Double.NaN, -1, Double.NaN, -1, Double.NaN);
        }

        public long of(Tier tier) {
            return switch (tier) {
                case FAST -> fast;
                case NORMAL -> normal;
                case PATIENT -> patient;
            };
        }

        public double hours(Tier tier) {
            return switch (tier) {
                case FAST -> fastHours;
                case NORMAL -> normalHours;
                case PATIENT -> patientHours;
            };
        }
    }

    /**
     * One flip as the page shows it. {@code safety} is 0-100 or -1. {@code profit} is what the source
     * expects at the fast price.
     */
    public record Row(String id, String name, long price, Prices sell, long profit, int safety,
                      long receivedMs, boolean affordable) {
    }

    private FlipDeskFlips() {
    }

    /** Whether any source of flips is switched on. */
    public static boolean anySource() {
        return ConfigManager.getInstance().get().ahFlips.enabled || LocalFlipFinder.cfg().enabled;
    }

    /** The coins in the purse, or a negative number while the scoreboard does not show them. */
    public static long purse() {
        return BestAhFlip.readPurse();
    }

    /** The current list. {@code done} holds auctions the player already bought or skipped here. */
    public static List<Row> collect(long purse, Set<String> done, long now) {
        List<Row> rows = new ArrayList<>();
        LocalFlipFinder finder = LocalFlipFinder.getInstance();
        AhFlipFeed feed = AhFlipFeed.getInstance();
        SBSConfig.LocalFlipSettings window = LocalFlipFinder.cfg();
        // The finder's entries carry the confidence and the selling time, so they win a duplicate.
        if (window.enabled) {
            long minProfit = Math.max(1, Math.max(window.minProfit, window.filterMinProfit));
            for (LocalFlipFinder.Entry entry : finder.sofort()) {
                if (now - entry.receivedMs() <= LocalFlipFinder.SOFORT_LIFETIME_MS) {
                    add(rows, entry.flip(), entry.receivedMs(), minProfit, window.minSafety, purse, done);
                }
            }
            if (window.showList) {
                for (LocalFlip flip : finder.liste()) {
                    add(rows, flip, 0, minProfit, window.minSafety, purse, done);
                }
            }
        }
        if (ConfigManager.getInstance().get().ahFlips.enabled) {
            for (AhFlipFeed.Flip flip : feed.active()) {
                if (!finder.isGone(flip.auctionId()) && !finder.isHidden(flip.auctionId())
                        && !done.contains(flip.auctionId())) {
                    rows.add(new Row(flip.auctionId(), flip.displayName(), flip.price(),
                            Prices.fastOnly(flip.target()), flip.profit(), -1, flip.receivedMs(), affords(purse, flip.price())));
                }
            }
        }
        return rank(rows);
    }

    private static void add(List<Row> rows, LocalFlip flip, long receivedMs, long minProfit, int minSafety,
                            long purse, Set<String> done) {
        LocalFlipFinder finder = LocalFlipFinder.getInstance();
        if (flip.kind() == LocalFlip.Kind.GEBOT || !flip.has(flip.price()) || !flip.has(flip.netProfit())
                || !AlertGate.passes(flip, minProfit, minSafety) || done.contains(flip.auction())
                || finder.isGone(flip.auction()) || finder.isHidden(flip.auction())
                || AhFlipFeed.getInstance().isDismissed(flip.auction())) {
            return;
        }
        rows.add(new Row(flip.auction(), flip.displayName(), flip.price(),
                new Prices(orNone(flip, flip.target()), flip.sellTimeH(), orNone(flip, flip.priceNormal()),
                        flip.timeNormalH(), orNone(flip, flip.pricePatient()), flip.timePatientH()),
                flip.netProfit(), flip.safetyPct(), receivedMs, affords(purse, flip.price())));
    }

    private static long orNone(LocalFlip flip, long value) {
        return flip.has(value) ? value : -1;
    }

    /** An unknown purse hides nothing: the menu itself says when the coins do not reach. */
    static boolean affords(long purse, long price) {
        return purse < 0 || price <= purse;
    }

    /** Each auction once (the first wins), affordable first, then profit, then the newer find. */
    static List<Row> rank(List<Row> rows) {
        Set<String> seen = new HashSet<>();
        List<Row> out = new ArrayList<>(rows.size());
        for (Row row : rows) {
            if (seen.add(row.id())) {
                out.add(row);
            }
        }
        out.sort(Comparator.comparing((Row row) -> !row.affordable())
                .thenComparing(Comparator.comparingLong(Row::profit).reversed())
                .thenComparing(Comparator.comparingLong(Row::receivedMs).reversed())
                .thenComparing(Row::id));
        return List.copyOf(out);
    }
}
