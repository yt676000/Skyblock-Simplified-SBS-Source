/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Flip;

import java.util.List;

/** The AH Flip Screen's figures and chart points, from the finished flips. Pure. */
public final class FlipDeskStats {

    /** Below this much session time a rate per hour says nothing. */
    static final long MIN_RATE_MS = 5 * 60_000L;
    private static final long HOUR_MS = 3_600_000L;

    private FlipDeskStats() {
    }

    /** Session profit per hour, or {@code Long.MIN_VALUE} while the session is too short to say. */
    public static long perHour(long sessionProfit, long sessionStart, long now) {
        long elapsed = now - sessionStart;
        return elapsed < MIN_RATE_MS ? Long.MIN_VALUE : Math.round((double) sessionProfit * HOUR_MS / elapsed);
    }

    /** Profit in each of the last {@code hours} hours, oldest first; the last bar ends now. */
    public static long[] hourly(List<Flip> flips, long now, int hours) {
        long[] bars = new long[hours];
        for (Flip flip : flips) {
            long age = now - flip.soldAt;
            if (age >= 0 && age < hours * HOUR_MS) {
                bars[hours - 1 - (int) (age / HOUR_MS)] += flip.profit();
            }
        }
        return bars;
    }

    /**
     * Running profit after each flip sold at or after {@code from}, starting at {@code before}, the
     * profit made ahead of it. One point more than flips; at most {@code max} points, evenly picked
     * and always ending on the last.
     */
    public static long[] running(List<Flip> flips, long from, long before, int max) {
        int count = 0;
        for (Flip flip : flips) {
            if (flip.soldAt >= from) {
                count++;
            }
        }
        long[] all = new long[count + 1];
        all[0] = before;
        int i = 0;
        for (Flip flip : flips) {
            if (flip.soldAt >= from) {
                all[i + 1] = all[i] + flip.profit();
                i++;
            }
        }
        if (all.length <= max || max < 2) {
            return all;
        }
        long[] picked = new long[max];
        for (int p = 0; p < max; p++) {
            picked[p] = all[(int) ((long) p * (all.length - 1) / (max - 1))];
        }
        return picked;
    }

    /** Profit of the kept flips alone; the all-time total minus this is where the chart starts. */
    public static long sum(List<Flip> flips) {
        long sum = 0;
        for (Flip flip : flips) {
            sum += flip.profit();
        }
        return sum;
    }
}
