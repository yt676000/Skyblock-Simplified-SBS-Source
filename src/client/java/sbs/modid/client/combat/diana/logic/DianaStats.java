/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import net.minecraft.client.Minecraft;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.combat.diana.model.LootPriceSource;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.util.RareDropLine;
import sbs.modid.client.skills.fishing.logic.LootShareWindow;
import sbs.modid.client.skills.fishing.logic.ShardLines;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The counts behind the Diana party commands ({@code !since inq}, {@code !chim}, ...), per profile
 * and for the session.
 *
 * <h2>Why not the tracker or the profit ledger</h2>
 *
 * <p>{@link DianaTracker}'s tallies are session-only and its ledgers count only while "Loot profit" is
 * on; a party asking "!since chim" wants the profile's whole history, whenever the tracker runs. So
 * this keeps its own {@link DianaStatsData}, fed from the same places: {@link DianaTracker} for
 * burrows and own spawns, {@link BurrowChat} for every chat line.
 *
 * <h2>Lootshare</h2>
 *
 * <p>"LOOT SHARE You received loot for assisting ..." names neither the creature nor the item. A
 * creature drop inside {@link LootShareWindow}'s window after it is a lootshared drop. The creature
 * is the nearest rare one {@link MythMobTracker} saw near the player in the last few seconds, at most
 * one per {@link #LS_KILL_GAP_MS}. Both are inferences; see the feature spec.
 */
public final class DianaStats implements ProfileScopedStore {

    private static final DianaStats INSTANCE = new DianaStats();

    private static final String FILE = "diana_stats.json";

    /** The all-time file is written at most this often while digging; a flush writes it at once. */
    private static final long SAVE_EVERY_MS = 30_000L;

    /** How far from the player a lootshared creature may have been. */
    private static final double LS_KILL_RADIUS = 30.0;

    /** How long a creature that left view still counts as the one just killed. */
    private static final long LS_KILL_SEEN_MS = 3_000L;

    /** Two loot share lines this close together are one kill (the shard line follows the loot line). */
    private static final long LS_KILL_GAP_MS = 2_000L;

    /** The Diana creatures' attribute shards, by the name the shard lines use. */
    private static final Set<String> DIANA_SHARDS = Set.of("King Minos", "Sphinx", "Minotaur", "Cretan Bull");

    /** "WOW! [MVP+] Name found a Mythological Dye!" - announced to the lobby, so only our own counts. */
    private static final Pattern DYE = Pattern.compile(
            "^WOW! (?:\\[[^]]+] )?([A-Za-z0-9_]{1,16}) found an? Mythological Dye.*$");

    private final LootShareWindow lootShare = new LootShareWindow();
    private final ShardLines shardLines = new ShardLines();
    private long lastLsKillAt = -LS_KILL_GAP_MS;

    private volatile DianaStatsData session = new DianaStatsData();
    private volatile DianaStatsData allTime = new DianaStatsData();
    private volatile boolean loaded;
    private boolean dirty;
    private long savedAt;

    private DianaStats() {
        ProfileContext.getInstance().register(this);
    }

    public static DianaStats getInstance() {
        return INSTANCE;
    }

    /** Whether anything is counted - the Diana tracker's own switch. */
    public static boolean on() {
        var cfg = ConfigManager.getInstance().get().diana;
        return cfg.enabled && cfg.tracker;
    }

    // ------------------------------------------------------------------ events

    /** A burrow was dug. From {@link DianaTracker#onBurrowDug}. */
    public void onBurrowDug() {
        if (!on()) {
            return;
        }
        long now = System.currentTimeMillis();
        ensureLoaded();
        session.burrow(now);
        allTime.burrow(now);
        changed();
    }

    /** One of the player's own burrows spawned {@code name}. From {@link DianaTracker#onCreatureSpawned}. */
    public void onOwnSpawn(String name) {
        if (!on()) {
            return;
        }
        String mob = mobKey(name);
        long now = System.currentTimeMillis();
        ensureLoaded();
        session.ownSpawn(mob, now);
        allTime.ownSpawn(mob, now);
        changed();
    }

    /**
     * Every colour-stripped chat line {@link BurrowChat} reads, with the payout it parsed off it
     * (already limited to the Hub for creature drops), or {@code null}.
     */
    public void onChat(String text, DianaLoot.Loot loot) {
        if (!on() || text == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean hub = SkyBlockLocation.onIsland("Hub");
        if (loot != null) {
            onLoot(text, loot, now);
            return;
        }
        if (!hub) {
            return;
        }
        if (LootShareWindow.isLootShareLine(text)) {
            lootShare.open(now);
            onLootShare(now);
            return;
        }
        if (text.startsWith("LOOT SHARE") || text.startsWith("CHARM!")) {
            ShardLines.Booking booking = shardLines.onLine(text, now, true);
            if (booking != null && booking.amount() > 0 && DIANA_SHARDS.contains(booking.shardName())) {
                ensureLoaded();
                session.shards(booking.shardName(), booking.amount());
                allTime.shards(booking.shardName(), booking.amount());
                changed();
            }
            return;
        }
        if (text.startsWith("WOW! ")) {
            Matcher dye = DYE.matcher(text);
            if (dye.matches() && dye.group(1).equalsIgnoreCase(selfName())) {
                ensureLoaded();
                session.dye();
                allTime.dye();
                changed();
            }
        }
    }

    private void onLoot(String text, DianaLoot.Loot loot, long now) {
        boolean creatureDrop = loot.source() == DianaLoot.Source.MOB;
        boolean lootshared = creatureDrop && lootShare.covers(now);
        int magicFind = -1;
        if (creatureDrop) {
            RareDropLine.Drop drop = RareDropLine.parse(text);
            magicFind = drop == null ? -1 : drop.magicFind();
        }
        ensureLoaded();
        session.loot(loot, lootshared, magicFind, now);
        allTime.loot(loot, lootshared, magicFind, now);
        changed();
    }

    /** Books the creature a loot share line most likely paid for. */
    private void onLootShare(long now) {
        if (now - lastLsKillAt < LS_KILL_GAP_MS) {
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        MythCreature creature = MythMobTracker.getInstance()
                .recentlyNear(player.position(), LS_KILL_RADIUS, LS_KILL_SEEN_MS, now);
        if (creature == null) {
            DianaDebug.getInstance().note("loot share with no rare creature in view - kill not attributed");
            return;
        }
        lastLsKillAt = now;
        String mob = mobKey(creature.defaultName());
        ensureLoaded();
        session.lootsharedKill(mob);
        allTime.lootsharedKill(mob);
        changed();
    }

    // ------------------------------------------------------------------ reads

    public DianaStatsData session() {
        return session;
    }

    public DianaStatsData allTime() {
        ensureLoaded();
        return allTime;
    }

    /** {@code !profit}'s prices: the Diana Profit card's source, coin and cost-per-hour settings. */
    public static DianaPartyReplies.Pricing pricing() {
        var cfg = ConfigManager.getInstance().get().diana;
        LootPriceSource source = LootPriceSource.byName(cfg.lootPriceSource);
        boolean countCoins = cfg.lootCountCoins;
        long costPerHour = Math.max(0, cfg.lootCostPerHour);
        return new DianaPartyReplies.Pricing() {
            @Override
            public long profit(DianaLootLedger ledger) {
                return ledger.profit(id -> DianaLootPrices.price(id, source), countCoins, costPerHour);
            }

            @Override
            public String label() {
                return source.displayName();
            }
        };
    }

    /** Starts the session over; the profile's counts are kept. */
    public void resetSession() {
        session = new DianaStatsData();
    }

    /** Clears this profile's counts, since counters included, and the session with them. */
    public void resetAll() {
        ensureLoaded();
        allTime = new DianaStatsData();
        session = new DianaStatsData();
        dirty = true;
        save();
    }

    /**
     * The key a spawned creature is filed under. The rare four go through {@link MythCreature} so a
     * variant prefix or a renamed creature still lands on the same key; the rest by name.
     */
    static String mobKey(String rawName) {
        String name = MythCreature.stripVariantPrefix(rawName == null ? "" : rawName);
        MythCreature rare = MythMobTracker.creatureFor(name);
        return DianaLoot.key(rare != null ? rare.defaultName() : name.toUpperCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ persistence

    private void changed() {
        dirty = true;
        if (System.currentTimeMillis() - savedAt >= SAVE_EVERY_MS) {
            save();
        }
    }

    private void ensureLoaded() {
        if (!loaded) {
            reloadProfile();
        }
    }

    @Override
    public synchronized void reloadProfile() {
        DianaStatsData read = new DianaStatsData();
        try {
            Path path = ProfileContext.getInstance().file(FILE);
            if (Files.isRegularFile(path)) {
                try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    DianaStatsData parsed = SBSFiles.GSON.fromJson(reader, DianaStatsData.class);
                    if (parsed != null) {
                        read = parsed;
                    }
                }
            }
        } catch (Exception e) {
            // A corrupt file is logged, not fatal; it stays on disk and memory starts empty.
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Diana] could not read {} ({})", FILE, e.toString());
        }
        allTime = read;
        session = new DianaStatsData();
        loaded = true;
        dirty = false;
    }

    @Override
    public void flushProfile() {
        if (loaded && dirty) {
            save();
        }
    }

    /** Serialised here, written on the IO thread - one ordered writer, so two writes cannot reorder. */
    private synchronized void save() {
        if (!loaded || !ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(FILE);
        String json = SBSFiles.GSON.toJson(allTime);
        dirty = false;
        savedAt = System.currentTimeMillis();
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Diana] could not write {} ({})", FILE, e.toString());
            }
        });
    }

    private static String selfName() {
        var player = Minecraft.getInstance().player;
        return player == null ? "" : player.getGameProfile().name();
    }
}
