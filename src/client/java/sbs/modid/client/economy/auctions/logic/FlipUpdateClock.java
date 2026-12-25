/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import sbs.modid.client.economy.localflips.logic.LocalFlipFinder;

import java.util.concurrent.atomic.AtomicLong;

/**
 * When the auction data behind the flips was last renewed, and when the next renewal is due.
 *
 * <p>Hypixel stamps its auction data exactly once a minute and hands it out about ten seconds later
 * (measured 2026-12-23). The flip server may send that stamp and often does not, so it is also taken
 * from the mod's own reads of the public auction data, and asked for there when the page is open and
 * none is recent. A renewal is counted from the clock before the stamp confirming it is here.
 */
public final class FlipUpdateClock {

    static final long PERIOD_MS = 60_000L;
    /** From Hypixel's stamp to the data being out. */
    static final long ARRIVAL_MS = 10_000L;
    /** One period, the arrival and one question to the server: without a newer stamp by then, it is late. */
    static final long LATE_MS = PERIOD_MS + ARRIVAL_MS + 40_000L;

    /** The line was drawn within this time, so somebody is looking at it. */
    private static final long SHOWN_MS = 3_000L;

    private static final AtomicLong PUBLIC_STAMP = new AtomicLong(-1);
    private static volatile long shownAt;

    private FlipUpdateClock() {
    }

    /** The stamp of public auction data just read; any thread. */
    public static void seen(long stamp) {
        PUBLIC_STAMP.accumulateAndGet(stamp, Math::max);
    }

    /** Whether the line is on screen and needs a newer stamp than any source has given; any thread. */
    public static boolean needsStamp(long now) {
        return now - shownAt < SHOWN_MS && now - newest() > PERIOD_MS + ARRIVAL_MS;
    }

    /** The line for the flip page. */
    public static String line(long now, boolean brief) {
        shownAt = now;
        return text(newest(), now, brief);
    }

    private static long newest() {
        return Math.max(PUBLIC_STAMP.get(), Math.max(LocalFlipFinder.getInstance().apiLastUpdatedMs(),
                AhFlipClient.getInstance().apiLastUpdatedMs()));
    }

    static String text(long dataAt, long now, boolean brief) {
        if (dataAt <= 0) {
            return brief ? "Last update unknown" : "Last update unknown, asking Hypixel";
        }
        long age = Math.max(0, now - dataAt);
        if (age > LATE_MS) {
            String old = age < 600_000L ? age / 1000 + "s" : age / 60_000L + " min";
            return brief ? "Update late, last " + old : "Update is late, last one " + old + " ago";
        }
        // From the clamped age: with this PC's clock behind Hypixel's, the wait must not grow.
        long next = ARRIVAL_MS + PERIOD_MS - age;
        if (next <= 0) {
            next += PERIOD_MS;
        }
        long in = Math.max(1, (next + 999) / 1000);
        long last = Math.max(0, PERIOD_MS / 1000 - in);
        return brief ? "Last " + last + "s, next " + in + "s"
                : "Last update " + last + "s ago, next expected in " + in + "s";
    }
}
