/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.quiver;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.audio.SbsAudio;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.ui.hud.render.ArrowDisplayHud;

/**
 * Low Quiver Warning: one alert when the arrows left drop below the player's threshold.
 *
 * <p>The count comes from Hypixel's slot-9 arrow display ({@link ArrowDisplayHud#remaining}), which
 * exists only while a bow is held - so the warning can only fire then, and an unknown count (bow
 * put away) neither fires nor re-arms. It fires on the reading below the threshold and re-arms
 * once a reading is back at or above it (a refill), so a quiver sitting at 40 arrows warns once,
 * not every tick.
 */
public final class LowQuiverWarning {

    private static final LowQuiverWarning INSTANCE = new LowQuiverWarning();
    /** The hotbar lore scan is cheap, but there is no reason to do it twenty times a second. */
    private static final int SCAN_EVERY_TICKS = 10;

    public static LowQuiverWarning getInstance() {
        return INSTANCE;
    }

    private boolean armed = true;
    private int ticks;

    public void tick(Minecraft mc) {
        if (++ticks < SCAN_EVERY_TICKS || mc.player == null) {
            return;
        }
        ticks = 0;
        SBSConfig.HypixelGuiSettings cfg = ConfigManager.getInstance().get().hypixelGui;
        if (!cfg.lowQuiverWarning) {
            armed = true;
            return;
        }
        Integer left = ArrowDisplayHud.remaining(mc.player);
        if (observe(left, cfg.lowQuiverThreshold)) {
            Alerts.send(new Alerts.Alert("Quiver low", left + " arrows left in your quiver",
                    SbsAudio.Tone.CHIME, null), cfg.lowQuiverChannels);
        }
    }

    /** One reading; {@code true} when it should warn. {@code null} is "count not visible". */
    boolean observe(Integer left, int threshold) {
        if (left == null) {
            return false;
        }
        if (left >= threshold) {
            armed = true;
            return false;
        }
        if (armed) {
            armed = false;
            return true;
        }
        return false;
    }
}
