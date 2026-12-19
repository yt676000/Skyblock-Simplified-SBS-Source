/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.ui.hud.logic;

import sbs.modid.client.social.playerviewer.logic.PvTables;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Pet XP per hour for the active pet, and the time left to its next level and to level 100.
 *
 * <p>Fed one {@link PetTracker.PetState} reading per tick; works out the XP gained between two
 * readings (across a level-up too) and averages it over a sliding window. Pure maths with the clock
 * passed in, so every rule is unit-tested.
 *
 * <ul>
 *   <li>A different pet, a level jump of more than one, or XP going backwards on the same level is a
 *       re-baseline, never a gain: those are a pet swap or a corrected reading, not XP earned.</li>
 *   <li>No gain for {@link #IDLE_RESET_MS} clears the window, so a pause does not drag the rate down
 *       for the next ten minutes - the rate is "while you are levelling".</li>
 *   <li>Time to level 100 needs the pet's rarity, which no live source carries. It is inferred from
 *       the XP the current level needs: each rarity's table row differs by far more than Hypixel's
 *       shorthand rounding ("192.7k"), so a match within {@link #TIER_TOLERANCE} is unambiguous.</li>
 * </ul>
 */
public final class PetXpRate {

    static final long WINDOW_MS = 10 * 60_000L;
    static final long IDLE_RESET_MS = 5 * 60_000L;
    /** Below this much observed time a rate is noise, not a figure. */
    static final long MIN_SPAN_MS = 30_000L;
    static final double TIER_TOLERANCE = 0.03;
    private static final int[] TIER_OFFSETS = {0, 6, 11, 16, 20};

    private static final PetXpRate INSTANCE = new PetXpRate();

    public static PetXpRate getInstance() {
        return INSTANCE;
    }

    private record Gain(long at, double xp) {
    }

    private final ArrayDeque<Gain> gains = new ArrayDeque<>();
    private String pet;
    private int level = -1;
    private double cur = -1;
    private double needed = -1;
    private boolean max;
    /** When the current streak's baseline reading was taken. */
    private long since;
    /** When the last reading with figures was taken. */
    private long lastAt;

    /** The card's line, rebuilt at most once a second; {@link #version} moves when it changes. */
    private String line = "";
    private int version;
    private long lineAt;

    /** One reading of the live pet. */
    public synchronized void sample(PetTracker.PetState s, long now) {
        if (s == null || !s.hasPet()) {
            reset(null, now);
            return;
        }
        sample(s.name(), s.level(), s.xpCurrent(), s.xpNeeded(), s.maxLevel(), now);
        if (now - lineAt >= 1000) {
            lineAt = now;
            String next = text(now);
            if (!next.equals(line)) {
                line = next;
                version++;
            }
        }
    }

    synchronized void sample(String name, int lvl, double xp, double need, boolean maxLevel, long now) {
        if (!name.equals(pet)) {
            reset(name, now);
        }
        max = maxLevel;
        if (xp < 0 || need <= 0 || maxLevel) {
            return;   // no figures to measure against; keep the last baseline
        }
        double gain = 0;
        if (level >= 0 && cur >= 0) {
            if (lvl == level && xp > cur) {
                gain = xp - cur;
            } else if (lvl == level + 1) {
                gain = Math.max(0, needed - cur) + xp;
            }
        }
        if (level < 0 || cur < 0 || (gain == 0 && (lvl != level || xp < cur))) {
            since = now;   // first reading, or a correction: rebase without counting it
        }
        long prevAt = lastAt;
        lastAt = now;
        level = lvl;
        cur = xp;
        needed = need;
        if (gain > 0) {
            if (!gains.isEmpty() && now - gains.peekLast().at() > IDLE_RESET_MS) {
                gains.clear();
                since = prevAt;   // the streak restarts at the reading this gain is measured from
            }
            gains.addLast(new Gain(now, gain));
        }
    }

    private void reset(String name, long now) {
        pet = name;
        level = -1;
        cur = -1;
        needed = -1;
        max = false;
        gains.clear();
        since = now;
        lastAt = now;
    }

    /** XP per hour, or {@code -1} while there is not enough to say. */
    public synchronized double xpPerHour(long now) {
        while (!gains.isEmpty() && now - gains.peekFirst().at() > WINDOW_MS) {
            gains.removeFirst();
        }
        if (gains.isEmpty() || now - gains.peekLast().at() > IDLE_RESET_MS) {
            return -1;
        }
        long start = Math.max(since, now - WINDOW_MS);
        long span = now - start;
        if (span < MIN_SPAN_MS) {
            return -1;
        }
        double sum = 0;
        for (Gain g : gains) {
            sum += g.xp();
        }
        return sum / span * 3_600_000.0;
    }

    /** Milliseconds to the next level at the current rate, or {@code -1}. */
    public synchronized long msToNextLevel(long now) {
        double rate = xpPerHour(now);
        if (rate <= 0 || max || needed <= 0 || cur < 0) {
            return -1;
        }
        return (long) (Math.max(0, needed - cur) / rate * 3_600_000.0);
    }

    /** Milliseconds to level 100 at the current rate, or {@code -1} (already there, or rarity unknown). */
    public synchronized long msToLevel100(long now) {
        double rate = xpPerHour(now);
        double left = xpToLevel100(level, cur, needed);
        if (rate <= 0 || max || left < 0) {
            return -1;
        }
        return (long) (left / rate * 3_600_000.0);
    }

    /** XP still needed to reach level 100 from {@code lvl} with {@code xp}/{@code need}; {@code -1} unknown. */
    static double xpToLevel100(int lvl, double xp, double need) {
        if (lvl < 1 || lvl >= 100 || xp < 0 || need <= 0) {
            return -1;
        }
        int off = tierOffset(lvl, need);
        if (off < 0) {
            return -1;
        }
        long[] d = PvTables.PET_XP_DELTAS;
        double left = Math.max(0, need - xp);
        for (int l = lvl + 1; l < 100; l++) {
            int i = off + l - 1;
            left += i < d.length ? d[i] : d[d.length - 1];
        }
        return left;
    }

    /** The rarity offset whose row for {@code lvl} matches {@code need}, or {@code -1}. */
    static int tierOffset(int lvl, double need) {
        long[] d = PvTables.PET_XP_DELTAS;
        int best = -1;
        double bestDiff = Double.MAX_VALUE;
        for (int off : TIER_OFFSETS) {
            int i = off + lvl - 1;
            if (i < 0 || i >= d.length) {
                continue;
            }
            double diff = Math.abs(d[i] - need) / d[i];
            if (diff < bestDiff) {
                bestDiff = diff;
                best = off;
            }
        }
        return bestDiff <= TIER_TOLERANCE ? best : -1;
    }

    /** "12.3k XP/h · next 14m · Lvl 100 5h 2m", or empty while no rate is known. */
    synchronized String text(long now) {
        double rate = xpPerHour(now);
        if (rate <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(sbs.modid.client.core.util.NumberDisplay.format(Math.round(rate)))
                .append(" XP/h");
        long next = msToNextLevel(now);
        if (next >= 0) {
            sb.append("  Next ").append(duration(next));
        }
        long hundred = msToLevel100(now);
        if (hundred >= 0 && level < 99) {
            sb.append("  Lvl 100 ").append(duration(hundred));
        }
        return sb.toString();
    }

    public String line() {
        return line;
    }

    public int version() {
        return version;
    }

    /** "45s", "14m", "5h 2m", "3d 4h". */
    static String duration(long ms) {
        long s = ms / 1000;
        if (s < 60) {
            return s + "s";
        }
        long m = s / 60;
        if (m < 60) {
            return m + "m";
        }
        long h = m / 60;
        if (h < 48) {
            return String.format(Locale.ROOT, "%dh %dm", h, m % 60);
        }
        return String.format(Locale.ROOT, "%dd %dh", h / 24, h % 24);
    }
}
