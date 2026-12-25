/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import net.minecraft.client.Minecraft;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.coinsperhour.logic.CoinLines;
import sbs.modid.client.economy.localflips.logic.AlertGate;
import sbs.modid.client.economy.localflips.logic.LocalFlipFinder;
import sbs.modid.client.economy.localflips.model.LocalFlip;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.ArrayList;
import java.util.List;

/**
 * The best incoming AH flip right now: the live find with the highest net profit, by default only
 * among those the purse covers. The popup cards and the Flip Finder window frame it, and the
 * "Open Best Flip Key" opens its auction - all three read the same answer.
 *
 * <p>Candidates are the finds the flip stream announced, from whichever of AH Flip Alerts and the
 * Flip Finder is on, after each one's own filters. Not candidates: flip-list entries, bid auctions
 * (their price is not what they will cost), and anything sold, expired, dismissed or hidden.
 *
 * <p>The purse is the sidebar's "Purse:" row; the bank is not counted, because the Auction House
 * takes coins from the purse. While that row cannot be read nothing counts as affordable.
 *
 * <p>Legitimacy: it points at an offer already on screen and opens it on a key press, one
 * {@code /viewauction} per press. It never buys, bids or clicks in the menu that opens.
 *
 * <p>Client thread only.
 */
public final class BestAhFlip {

    private static final BestAhFlip INSTANCE = new BestAhFlip();

    /** Ticks between two looks at the feeds and the purse. */
    private static final int REFRESH_TICKS = 5;
    private static final long PURSE_UNKNOWN = -1L;

    /** What the choice needs to know about one find. */
    record Candidate(String auctionId, String name, long price, long profit, long receivedMs) {
    }

    private Candidate best;
    private long purse = PURSE_UNKNOWN;
    private int ticks;

    private BestAhFlip() {
    }

    public static BestAhFlip getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.AhFlipAlertSettings cfg() {
        return ConfigManager.getInstance().get().ahFlips;
    }

    /** Whether anything uses the answer: a flip source is on, and the frame or the key wants it. */
    public static boolean wanted() {
        SBSConfig.AhFlipAlertSettings cfg = cfg();
        return (cfg.enabled || LocalFlipFinder.cfg().enabled) && (cfg.highlightBest || cfg.openBestKey != 0);
    }

    /** Client tick: looks again every {@value #REFRESH_TICKS} ticks, and forgets the answer when unwanted. */
    public void onClientTick() {
        if (!wanted()) {
            best = null;
            ticks = 0;
            return;
        }
        if (ticks-- > 0) {
            return;
        }
        ticks = REFRESH_TICKS - 1;
        refresh();
    }

    /** Whether this auction gets the frame. Called per card per frame: two reads and a compare. */
    public boolean highlights(String auctionId) {
        Candidate current = best;
        return current != null && cfg().highlightBest && current.auctionId().equals(auctionId);
    }

    /** The key: opens the framed flip's auction, or says why there is none. */
    public void openBest() {
        SBSConfig.AhFlipAlertSettings cfg = cfg();
        if (!cfg.enabled && !LocalFlipFinder.cfg().enabled) {
            SBSChat.send("Best flip: turn on AH Flip Alerts or the Flip Finder first.");
            return;
        }
        if (best == null) {
            refresh();
        }
        if (best == null) {
            SBSChat.send(!cfg.bestOnlyAffordable ? "Best flip: no incoming flip right now."
                    : purse == PURSE_UNKNOWN ? "Best flip: your purse is not on the scoreboard right now."
                    : "Best flip: no incoming flip you can afford right now.");
            return;
        }
        SBSChat.send("Best flip: " + best.name() + " for " + NumberDisplay.format(best.price())
                + ", +" + NumberDisplay.format(best.profit()));
        AhFlipClient.openAuction(best.auctionId());
    }

    private void refresh() {
        purse = readPurse();
        best = pick(candidates(System.currentTimeMillis()), purse, cfg().bestOnlyAffordable);
    }

    /**
     * The highest profit; the newer find on a tie. With {@code onlyAffordable}, a find costing more
     * than {@code purse} is passed over, and a negative (unknown) purse affords nothing.
     */
    static Candidate pick(List<Candidate> candidates, long purse, boolean onlyAffordable) {
        Candidate best = null;
        for (Candidate candidate : candidates) {
            if (onlyAffordable && candidate.price() > purse) {
                continue;
            }
            if (best == null || candidate.profit() > best.profit()
                    || candidate.profit() == best.profit() && candidate.receivedMs() > best.receivedMs()) {
                best = candidate;
            }
        }
        return best;
    }

    private static List<Candidate> candidates(long now) {
        List<Candidate> out = new ArrayList<>();
        AhFlipFeed feed = AhFlipFeed.getInstance();
        LocalFlipFinder finder = LocalFlipFinder.getInstance();
        if (cfg().enabled) {
            for (AhFlipFeed.Flip flip : feed.active()) {
                if (flip.incoming() && !finder.isGone(flip.auctionId()) && !finder.isHidden(flip.auctionId())) {
                    out.add(new Candidate(flip.auctionId(), flip.displayName(), flip.price(), flip.profit(),
                            flip.receivedMs()));
                }
            }
        }
        SBSConfig.LocalFlipSettings window = LocalFlipFinder.cfg();
        if (window.enabled) {
            long minProfit = Math.max(1, Math.max(window.minProfit, window.filterMinProfit));
            for (LocalFlipFinder.Entry entry : finder.sofort()) {
                LocalFlip flip = entry.flip();
                if (flip.kind() != LocalFlip.Kind.GEBOT && flip.has(flip.price())
                        && now - entry.receivedMs() <= LocalFlipFinder.SOFORT_LIFETIME_MS
                        && AlertGate.passes(flip, minProfit, window.minSafety)
                        && !finder.isGone(flip.auction()) && !finder.isHidden(flip.auction())
                        && !feed.isDismissed(flip.auction())) {
                    out.add(new Candidate(flip.auction(), flip.displayName(), flip.price(), flip.netProfit(),
                            entry.receivedMs()));
                }
            }
        }
        return out;
    }

    static long readPurse() {
        if (Minecraft.getInstance().player == null) {
            return PURSE_UNKNOWN;
        }
        for (String line : SkyBlockLocation.sidebarLines()) {
            long value = CoinLines.purse(line);
            if (value >= 0) {
                return value;
            }
        }
        return PURSE_UNKNOWN;
    }
}
