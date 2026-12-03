/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.rngshare.logic;

import net.minecraft.client.Minecraft;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.util.ChatTag;
import sbs.modid.client.core.util.RareDropLine;
import sbs.modid.client.social.party.logic.PartyTracker;

import java.util.Locale;

/**
 * Posts the player's own rare drops to party chat: "CRAZY RARE DROP! Judgement Core (+241 Magic
 * Find)".
 *
 * <p><b>Only the player's own drops.</b> {@link RareDropLine#parse} anchors at the line start, so a
 * line with a sender in front - somebody quoting a drop, including this feature's own message coming
 * back as "Party > ... : [SBS] CRAZY RARE DROP! ..." - never matches. That anchor is also what keeps
 * the feature from answering itself in a loop.
 *
 * <p><b>Only with a known party.</b> Without one Hypixel answers every {@code /pc} with an error line,
 * which on a solo grind would follow every drop. The roster is {@link PartyTracker}'s, built from chat
 * and kept across restarts for five minutes; a party it never saw form is only known after {@code /pl}.
 *
 * <p>Single-shot per drop line and never retried, like every other party announcement in the mod.
 */
public final class RngPartyShare {

    private static final RngPartyShare INSTANCE = new RngPartyShare();

    private RngPartyShare() {
    }

    public static RngPartyShare getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.RngPartyShareSettings cfg() {
        return ConfigManager.getInstance().get().rngPartyShare;
    }

    /** One colour-stripped chat line. */
    public void onChat(String plain) {
        SBSConfig.RngPartyShareSettings cfg = cfg();
        if (!cfg.enabled) {
            return;
        }
        RareDropLine.Drop drop = RareDropLine.parse(plain);
        if (drop == null || !qualifies(drop, cfg.minTier)) {
            return;
        }
        if (!PartyTracker.getInstance().hasParty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.connection == null) {
            return;
        }
        try {
            minecraft.player.connection.sendCommand("pc " + ChatTag.tag(message(drop, cfg.includeMagicFind)));
        } catch (RuntimeException e) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][RngPartyShare] not sent: {}", e.getMessage());
        }
    }

    /** Whether {@code drop} is at least {@code minTier}; a missing cut-off means CRAZY RARE. */
    static boolean qualifies(RareDropLine.Drop drop, RareDropLine.Tier minTier) {
        RareDropLine.Tier floor = minTier == null ? RareDropLine.Tier.CRAZY_RARE : minTier;
        return drop.tier().ordinal() >= floor.ordinal();
    }

    /**
     * The party line for {@code drop}, untagged: "CRAZY RARE DROP! 2x Judgement Core (+241 Magic Find)".
     * The Magic Find part is left out when switched off or when Hypixel's line carried none.
     */
    public static String message(RareDropLine.Drop drop, boolean withMagicFind) {
        StringBuilder out = new StringBuilder(64)
                .append(tierText(drop.tier())).append(" DROP! ");
        if (drop.count() > 1) {
            out.append(drop.count()).append("x ");
        }
        out.append(drop.item());
        if (withMagicFind && drop.magicFind() >= 0) {
            out.append(" (+").append(drop.magicFind()).append(" Magic Find)");
        }
        return out.toString();
    }

    /** Hypixel's own wording for a tier: {@code PRAY_TO_RNGESUS} -> "PRAY TO RNGESUS". */
    public static String tierText(RareDropLine.Tier tier) {
        return tier.name().replace('_', ' ');
    }

    /** A tier for the settings list: {@code CRAZY_RARE} -> "Crazy Rare". */
    public static String tierLabel(RareDropLine.Tier tier) {
        StringBuilder out = new StringBuilder();
        for (String word : tier.name().split("_")) {
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return tier == RareDropLine.Tier.PRAY_TO_RNGESUS ? "Pray to RNGesus" : out.toString();
    }
}
