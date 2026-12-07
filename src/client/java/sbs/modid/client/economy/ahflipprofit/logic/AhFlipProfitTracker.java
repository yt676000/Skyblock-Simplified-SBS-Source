/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.ahflipprofit.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSConfig.AhFlipProfitSettings;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.config.SaveThrottle;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData.Flip;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The AH Flip Profit Tracker's connection to the game: Auction House chat lines in, the profile's
 * {@code ah_flip_profit.json} written. The bookkeeping is {@link AhFlipLedger}; the line shapes are
 * {@link AhFlipChat}.
 *
 * <p>Read-only: it reads chat and never clicks, opens, bids or sends anything, and stores no other
 * player's name. Nothing in it is bound to a lobby (an auction sells and is collected anywhere), so a
 * world change only writes the file.
 */
public final class AhFlipProfitTracker implements ProfileScopedStore {

    private static final String FILE = "ah_flip_profit.json";

    private static AhFlipProfitTracker instance;

    private final AhFlipLedger ledger = new AhFlipLedger(System.currentTimeMillis());
    private final SaveThrottle throttle = new SaveThrottle();

    private AhFlipProfitTracker() {
        ProfileContext.getInstance().register(this);
    }

    public static synchronized AhFlipProfitTracker getInstance() {
        if (instance == null) {
            instance = new AhFlipProfitTracker();
        }
        return instance;
    }

    private static AhFlipProfitSettings cfg() {
        return ConfigManager.getInstance().get().ahFlipProfit;
    }

    public AhFlipLedger ledger() {
        return ledger;
    }

    /** A chat line that passed the prefilter ({@link AhFlipChat#LITERALS}). */
    public void onChat(String plain) {
        if (plain == null || !cfg().enabled || plain.startsWith("[SBS")) {
            return;
        }
        try {
            AhFlipChat.Event event = AhFlipChat.parse(plain);
            if (event == null) {
                return;
            }
            long now = System.currentTimeMillis();
            Flip flip = ledger.apply(event, now);
            if (flip != null) {
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][AhFlipProfit] sold {} cost={} fees={}{} revenue={} profit={}",
                        flip.name, flip.cost, flip.fees, flip.feeEstimated ? "~" : "", flip.revenue, flip.profit());
            } else {
                SkyblockSimplifiedSBS.LOGGER.debug("[SBS][AhFlipProfit] {}", event);
            }
            dirty(flip != null, now);
        } catch (RuntimeException e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][AhFlipProfit] chat line not processed: {}", plain, e);
        }
    }

    /**
     * Manage Auctions is open with {@code live} (one display name per listing). Ignored while the
     * menu shows none: an empty read is a menu still loading as often as no auctions.
     */
    public void onManageAuctions(List<String> live) {
        if (!cfg().enabled || live.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>(live.size());
        for (String name : live) {
            keys.add(AhFlipChat.key(name));
        }
        long now = System.currentTimeMillis();
        if (ledger.reconcile(keys, now)) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][AhFlipProfit] reconciled with Manage Auctions: {} live, {} held",
                    keys.size(), ledger.data().open.size());
            dirty(false, now);
        }
    }

    public void onClientTick() {
        long now = System.currentTimeMillis();
        if (throttle.pending(now)) {
            save(now);
        }
    }

    public void onWorldChange() {
        if (throttle.dirty()) {
            save(System.currentTimeMillis());
        }
    }

    public void resetSession() {
        ledger.resetSession(System.currentTimeMillis());
    }

    /** Forgets unsold buys and live listings; called from a settings button. */
    public void clearOpen() {
        ledger.clearOpen();
        save(System.currentTimeMillis());
    }

    /** History and totals of this profile; called after the player confirmed. */
    public void resetAll() {
        ledger.resetAll();
        save(System.currentTimeMillis());
    }

    private void dirty(boolean oneShot, long now) {
        if (throttle.request(oneShot, now)) {
            save(now);
        }
    }

    /** JSON built on the client thread, written on the ordered IO thread. */
    private void save(long now) {
        throttle.written(now);
        ProfileContext context = ProfileContext.getInstance();
        if (!context.known() || ledger.readOnly()) {
            return;
        }
        String json = ledger.toJson();
        Path path = context.file(FILE);
        SbsExecutors.io().execute(() -> {
            try {
                SBSFiles.ensureParent(path);
                Files.writeString(path, json);
            } catch (IOException e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][AhFlipProfit] could not write {}", path, e);
            }
        });
    }

    @Override
    public void flushProfile() {
        if (throttle.dirty()) {
            save(System.currentTimeMillis());
        }
    }

    @Override
    public void reloadProfile() {
        Path path = ProfileContext.getInstance().file(FILE);
        String json = null;
        try {
            if (Files.exists(path)) {
                json = Files.readString(path);
            }
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][AhFlipProfit] {} unreadable, starting empty", path, e);
        }
        String problem = ledger.load(json);
        if (problem != null) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][AhFlipProfit] {} not used: {}", path, problem);
        }
    }
}
