/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.rngshare;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.social.rngshare.logic.RngPartyShare;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.List;

/**
 * RNG Party Share module (Party &amp; Chat): your own rare drops posted to party chat, with the Magic
 * Find they dropped at. The logic lives in {@link RngPartyShare}; this class only registers the
 * module and its rows. Self-registered via {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 */
public final class RngPartyShareModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public RngPartyShareModule() {
    }

    @Override
    public String id() {
        return "rng_party_share";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.PARTY_CHAT;
    }

    @Override
    public String displayName() {
        return "RNG Party Share";
    }

    @Override
    public String description() {
        return "Posts your own rare drops to party chat, with your Magic Find";
    }

    @Override
    public int accentColor() {
        return 0xFFD65CD6;
    }

    private static SBSConfig.RngPartyShareSettings cfg() {
        return ConfigManager.getInstance().get().rngPartyShare;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        return List.of(
                SettingRow.toggle("RNG Party Share", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                        .describe("When you get a rare drop, sends it to party chat for you, e.g. "
                                + "\"CRAZY RARE DROP! Judgement Core (+241 Magic Find)\". Only your own "
                                + "drops, and only while you are in a party."),
                SettingRow.label("Sends /pc <TIER> DROP! <item> (+<MF> Magic Find)"),
                SettingRow.enumOptions("Minimum Rarity", () -> cfg().minTier,
                        value -> { cfg().minTier = value; save(); }, RngPartyShare::tierLabel)
                        .describe("The least rare drop that is still posted. Rare < Very Rare < "
                                + "Crazy Rare < Insane < Pray to RNGesus. Click to cycle."),
                SettingRow.toggle("Include Magic Find", () -> cfg().includeMagicFind,
                        () -> { cfg().includeMagicFind = !cfg().includeMagicFind; save(); })
                        .describe("Adds the Magic Find the drop line showed, e.g. \"(+241 Magic "
                                + "Find)\". Left out when Hypixel's line has none."),
                SettingRow.label("A party SBS doesn't know yet counts after /pl"));
    }
}
