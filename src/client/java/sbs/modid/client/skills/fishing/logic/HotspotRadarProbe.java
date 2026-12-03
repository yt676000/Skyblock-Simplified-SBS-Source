/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.Locale;

import sbs.modid.SkyblockSimplifiedSBS;

/**
 * The evidence log for the Hotspot Radar: everything that arrives in the window after a use.
 *
 * <p>What the radar sends is not captured yet (see {@code RadarSignature}), so for
 * {@link #DETAILED_USES} uses per game session every particle packet near the player, every sound,
 * every chat line and every changed action-bar line in the window is written as
 * {@code [SBS][HotspotRadar] t=<ms since use> ...}. After that only the per-use summary is logged, so a
 * player who keeps the helper on does not fill the log. Each use is also capped at
 * {@link #MAX_LINES} detail lines.
 *
 * <p>Main thread only: every caller runs after the packet handler's thread hop or on the tick.
 */
public final class HotspotRadarProbe {

    private static final String TAG = "[SBS][HotspotRadar] ";

    /** Uses per game session that are logged in full. */
    static final int DETAILED_USES = 6;

    /** Detail lines per use. */
    static final int MAX_LINES = 160;

    private int uses;
    private boolean detailed;
    private int lines;
    private int suppressed;
    private long useAt;
    private String lastActionBar;

    /** A use started; logs where and how the player stood. */
    public void begin(long now, double x, double y, double z, float yaw, float pitch, String island) {
        uses++;
        detailed = uses <= DETAILED_USES;
        lines = 0;
        suppressed = 0;
        useAt = now;
        lastActionBar = null;
        SkyblockSimplifiedSBS.LOGGER.info(TAG + "t=0 use #{} at {} {} {} yaw={} pitch={} island={}{}",
                uses, fmt(x), fmt(y), fmt(z), fmt(yaw), fmt(pitch), island,
                detailed ? "" : " (detail log done for this session)");
    }

    public void particle(long now, String type, int count, double speed, double offX, double offY, double offZ,
                         double x, double y, double z, double dist) {
        if (take()) {
            SkyblockSimplifiedSBS.LOGGER.info(TAG + "t={} particle {} count={} speed={} off={},{},{} pos={} {} {} d={}",
                    now - useAt, type, count, fmt(speed), fmt(offX), fmt(offY), fmt(offZ),
                    fmt(x), fmt(y), fmt(z), fmt(dist));
        }
    }

    public void sound(long now, String id, float volume, float pitch, double x, double y, double z, double dist) {
        if (take()) {
            SkyblockSimplifiedSBS.LOGGER.info(TAG + "t={} sound {} vol={} pitch={} pos={} {} {} d={}",
                    now - useAt, id, fmt(volume), fmt(pitch), fmt(x), fmt(y), fmt(z), fmt(dist));
        }
    }

    public void chat(long now, String plain) {
        if (take()) {
            SkyblockSimplifiedSBS.LOGGER.info(TAG + "t={} chat '{}'", now - useAt, plain);
        }
    }

    /** Logged only when the text differs from the last one in this window. */
    public void actionBar(long now, String text) {
        if (text == null || text.equals(lastActionBar)) {
            return;
        }
        lastActionBar = text;
        if (take()) {
            SkyblockSimplifiedSBS.LOGGER.info(TAG + "t={} actionbar '{}'", now - useAt, text);
        }
    }

    /** The window closed: what was collected and what the fit made of it. */
    public void end(long now, String groups, int dropped, String fit) {
        SkyblockSimplifiedSBS.LOGGER.info(TAG + "t={} end: particles [{}] dropped={} suppressed={} fit: {}",
                now - useAt, groups, dropped, suppressed, fit);
    }

    /** Hotspot label seen for the first time in this lobby, with every nametag around it. */
    public static void hotspotLabel(int x, int y, int z, String buff, String nearby) {
        SkyblockSimplifiedSBS.LOGGER.info(TAG + "hotspot label at {} {} {} buff='{}' nearby=[{}]",
                x, y, z, buff == null ? "" : buff, nearby);
    }

    /** Whether the radar's own result line should be logged: a fix, a refusal, a clear. */
    public static void note(String message) {
        SkyblockSimplifiedSBS.LOGGER.info(TAG + "{}", message);
    }

    private boolean take() {
        if (!detailed) {
            return false;
        }
        if (lines >= MAX_LINES) {
            suppressed++;
            return false;
        }
        lines++;
        return true;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
