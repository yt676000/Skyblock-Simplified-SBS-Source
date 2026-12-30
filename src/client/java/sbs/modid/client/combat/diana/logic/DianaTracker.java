/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.tracker.TrackerStore;
import sbs.modid.client.core.util.SackBreakdown;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * What this session's ritual has produced: burrows dug, creatures spawned, loot found, and the two
 * "how long since" counters everybody actually watches.
 *
 * <h2>Session here, lifetime in the shared store</h2>
 *
 * <p>The numbers on the card are this session's, held here and thrown away with the client. The
 * lifetime tallies go to {@code core/tracker/TrackerStore} like every other tracker in the mod, so
 * they survive, get flushed on a world change with everybody else's, and do not need a second
 * persistence path invented for one feature.
 *
 * <h2>The "since" counters and why they read the way they do</h2>
 *
 * <p>"Mobs since an Inquisitor" is the number the event is actually played for, and it is a counter
 * that resets rather than an average. Presenting it as a rate would be worse than useless: the drop
 * is memoryless, so an average tells the player nothing about the next one, while the raw count is
 * at least an honest statement of what has happened.
 *
 * <h2>What is counted, and what is guessed</h2>
 *
 * <p>Everything here comes off chat lines whose wording Hypixel owns. A reworded line stops being
 * counted; it never gets counted as the wrong thing, because the classifier only ever promotes a
 * line it recognised. A total that stops moving is a visible failure, which is the failure mode
 * worth having.
 *
 * <h2>Loot profit</h2>
 *
 * <p>The Diana Profit card needs counts it can read back, per profile, which the write-only shared
 * store cannot give. So the loot ledgers ({@link DianaLootLedger}) are held here too - one for the
 * session, one for the profile's all time in {@value #LOOT_FILE} - fed by the same burrow and creature
 * calls as the tallies above, plus {@link #onLoot} for what was paid out. The lifetime tallies keep
 * going to the shared store as before.
 */
public final class DianaTracker implements ProfileScopedStore {

    private static final DianaTracker INSTANCE = new DianaTracker();

    /** The tracker name every lifetime tally here is filed under. */
    private static final String TRACKER = "diana";

    private long burrows;
    private long creatures;
    private long treasures;

    /** Creature name -> how many this session. Display order is discovery order. */
    private final Map<String, long[]> perCreature = new LinkedHashMap<>();

    /** Loot name -> how many this session. */
    private final Map<String, long[]> perTreasure = new LinkedHashMap<>();

    private long mobsSinceInquisitor;
    private long mobsSinceKing;

    /** The last rare creature a burrow of the player's own spawned, or {@code null}. */
    private volatile MythCreature lastRareSpawn;

    /** When {@link #lastRareSpawn} was announced by chat. */
    private volatile long lastRareSpawnAt;

    /**
     * How long after the chat line a creature still counts as the one it named.
     *
     * <p>The nametag stand does not exist at the instant the message arrives, and it takes a moment
     * to be named after that, so the window has to cover the gap between "you dug it" and "the
     * client can see it". Generous rather than tight: the cost of being late is a spawn that is not
     * shared, and the cost of being early is nothing, because a creature has to be sighted as well.
     */
    private static final long OWN_SPAWN_MS = 15_000L;
    private static final Pattern NON_KEY_CHARS = Pattern.compile("[^A-Z0-9_]");

    /** When this session's counting started, so the card can say what "session" means. */
    private long startedAt = System.currentTimeMillis();

    /** Bumped on every change the Diana cards show; they rebuild their rows when it moves. */
    private int version;

    private static final String LOOT_FILE = "diana_loot.json";

    /** The all-time ledger is written at most this often while digging; a flush writes it at once. */
    private static final long SAVE_EVERY_MS = 30_000L;

    private volatile DianaLootLedger lootSession = new DianaLootLedger();
    private volatile DianaLootLedger lootAllTime = new DianaLootLedger();
    private volatile boolean lootLoaded;
    private boolean lootDirty;
    private long lootSavedAt;

    /** Bumped on every change the Diana Profit card shows. */
    private volatile int lootVersion;

    private DianaTracker() {
        ProfileContext.getInstance().register(this);
    }

    public static DianaTracker getInstance() {
        return INSTANCE;
    }

    private static boolean on() {
        var cfg = ConfigManager.getInstance().get().diana;
        return cfg.enabled && cfg.tracker;
    }

    private static boolean lootOn() {
        var cfg = ConfigManager.getInstance().get().diana;
        return cfg.enabled && cfg.lootProfit;
    }

    /** A burrow was dug out. */
    public void onBurrowDug() {
        if (lootOn()) {
            long now = System.currentTimeMillis();
            ensureLootLoaded();
            lootSession.burrow(now);
            lootAllTime.burrow(now);
            lootChanged();
        }
        DianaStats.getInstance().onBurrowDug();
        if (!on()) {
            return;
        }
        burrows++;
        version++;
        TrackerStore.record(TRACKER, "BURROWS", 1);
    }

    /** Moves whenever a count the Diana cards show changes. */
    public int version() {
        return version;
    }

    /**
     * A burrow spawned a creature.
     *
     * <p>The name arrives as whatever the sentence said, so it is tidied for display and matched
     * loosely against the four rare ones. A name that matches none of them is still counted - it is
     * a mythological creature either way, and the tally is what tells us the name table is short.
     */
    public void onCreatureSpawned(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return;
        }
        String name = MythCreature.stripVariantPrefix(rawName.trim());

        // Recorded before the counting gate, and deliberately: "a burrow I dug just spawned this"
        // is the only evidence anywhere that a creature is the player's own, and the party
        // announcement needs it whether or not they also asked for the tallies. Tying the two
        // together would mean switching the tracker off silently stops the sharing working.
        MythCreature spawned = MythMobTracker.creatureFor(name);
        if (spawned != null) {
            lastRareSpawn = spawned;
            lastRareSpawnAt = System.currentTimeMillis();
        }

        if (lootOn()) {
            long now = System.currentTimeMillis();
            ensureLootLoaded();
            lootSession.mob(now);
            lootAllTime.mob(now);
            lootChanged();
        }
        DianaStats.getInstance().onOwnSpawn(name);
        if (!on()) {
            return;
        }
        creatures++;
        version++;
        mobsSinceInquisitor++;
        mobsSinceKing++;
        perCreature.computeIfAbsent(name, k -> new long[1])[0]++;
        TrackerStore.record(TRACKER, "CREATURES", 1);
        TrackerStore.record(TRACKER, key(name), 1);

        MythCreature rare = MythMobTracker.creatureFor(name);
        if (rare == MythCreature.INQUISITOR) {
            DianaDebug.getInstance().note("inquisitor after " + mobsSinceInquisitor + " creature(s)");
            mobsSinceInquisitor = 0;
        } else if (rare == MythCreature.KING) {
            mobsSinceKing = 0;
        } else if (rare == null) {
            DianaDebug.getInstance().onUnknownCreature(name);
        }
    }

    /** A burrow paid out. */
    public void onTreasure(String rawName) {
        if (!on() || rawName == null || rawName.isBlank()) {
            return;
        }
        String name = rawName.trim();
        treasures++;
        version++;
        perTreasure.computeIfAbsent(name, k -> new long[1])[0]++;
        TrackerStore.record(TRACKER, "TREASURES", 1);
        TrackerStore.record(TRACKER, key(name), 1);
    }

    /** A payout read off chat by {@link DianaLoot}. */
    public void onLoot(DianaLoot.Loot loot) {
        if (loot == null || !lootOn()) {
            return;
        }
        long now = System.currentTimeMillis();
        ensureLootLoaded();
        lootSession.loot(loot, now);
        lootAllTime.loot(loot, now);
        lootChanged();
    }

    /**
     * A "[Sacks]" message: books the creature drops that have no chat line of their own (see
     * {@link DianaLoot#sackGain}). Only in the Hub and only while the player is at the ritual - a
     * burrow, creature or drop within the last {@link DianaLootLedger#IDLE_MS} - so a claw bought or
     * moved some other way while the tracker is idle is not counted as loot.
     */
    public void onSacks(Component message) {
        if (message == null || !lootOn() || !SkyBlockLocation.onIsland("Hub")) {
            return;
        }
        long now = System.currentTimeMillis();
        long last = lootSession.lastActivityAt;
        if (last <= 0L || now - last > DianaLootLedger.IDLE_MS) {
            return;
        }
        boolean booked = false;
        for (Map.Entry<String, Long> gain : SackBreakdown.gains(message).entrySet()) {
            DianaLoot.Loot loot = DianaLoot.sackGain(gain.getKey(), gain.getValue());
            if (loot != null) {
                ensureLootLoaded();
                lootSession.loot(loot, now);
                lootAllTime.loot(loot, now);
                booked = true;
            }
        }
        if (booked) {
            lootChanged();
        }
    }

    public long burrows() {
        return burrows;
    }

    public long creatures() {
        return creatures;
    }

    public long treasures() {
        return treasures;
    }

    public long mobsSinceInquisitor() {
        return mobsSinceInquisitor;
    }

    public long mobsSinceKing() {
        return mobsSinceKing;
    }

    /**
     * Whether a burrow the player dug has just spawned {@code creature}.
     *
     * <p>Chat is the only thing that ever says so - Hypixel sends the "you dug up a …" line to the
     * digger and to nobody else - which makes this the one available proof that a creature on screen
     * is the player's own rather than somebody else's forty blocks away.
     */
    public boolean justSpawned(MythCreature creature) {
        return creature != null && creature == lastRareSpawn
                && System.currentTimeMillis() - lastRareSpawnAt <= OWN_SPAWN_MS;
    }

    public long startedAt() {
        return startedAt;
    }

    /** Creature name to session count, in discovery order. */
    public Map<String, Long> creatureCounts() {
        return snapshot(perCreature);
    }

    /** Loot name to session count, in discovery order. */
    public Map<String, Long> treasureCounts() {
        return snapshot(perTreasure);
    }

    /** The session counters and the last own rare spawn, for the guard's error report. */
    public JsonObject snapshot() {
        JsonObject out = new JsonObject();
        out.addProperty("burrows", burrows);
        out.addProperty("creatures", creatures);
        out.addProperty("treasures", treasures);
        out.addProperty("mobsSinceInquisitor", mobsSinceInquisitor);
        out.addProperty("mobsSinceKing", mobsSinceKing);
        out.addProperty("lastRareSpawn", String.valueOf(lastRareSpawn));
        out.addProperty("lastRareSpawnAt", lastRareSpawnAt);
        out.addProperty("startedAt", startedAt);
        JsonObject perCreatureJson = new JsonObject();
        creatureCounts().forEach(perCreatureJson::addProperty);
        out.add("perCreature", perCreatureJson);
        JsonObject perTreasureJson = new JsonObject();
        treasureCounts().forEach(perTreasureJson::addProperty);
        out.add("perTreasure", perTreasureJson);
        return out;
    }

    private static Map<String, Long> snapshot(Map<String, long[]> source) {
        Map<String, Long> out = new LinkedHashMap<>();
        source.forEach((name, count) -> out.put(name, count[0]));
        return out;
    }

    /**
     * Starts the session over.
     *
     * <p>Not called on a world change, deliberately. A session is the player's stint at the event,
     * and hopping lobbies is part of doing it - a counter that reset every hop would answer a
     * question nobody is asking. The lifetime tallies are flushed on the hop by the shared store;
     * these are not the same numbers.
     */
    public void resetSession() {
        burrows = 0;
        creatures = 0;
        treasures = 0;
        perCreature.clear();
        perTreasure.clear();
        mobsSinceInquisitor = 0;
        mobsSinceKing = 0;
        startedAt = System.currentTimeMillis();
        version++;
        DianaStats.getInstance().resetSession();
    }

    // ------------------------------------------------------------------
    // Loot ledgers
    // ------------------------------------------------------------------

    /** Moves whenever a number the Diana Profit card shows changes. */
    public int lootVersion() {
        return lootVersion;
    }

    public DianaLootLedger lootSession() {
        return lootSession;
    }

    public DianaLootLedger lootAllTime() {
        ensureLootLoaded();
        return lootAllTime;
    }

    /** Starts the loot session over; the all-time ledger is kept. */
    public void resetLootSession() {
        lootSession = new DianaLootLedger();
        lootVersion++;
    }

    /** Clears this profile's all-time loot ledger, and the session with it. */
    public void resetLootAllTime() {
        ensureLootLoaded();
        lootAllTime = new DianaLootLedger();
        lootSession = new DianaLootLedger();
        lootVersion++;
        lootDirty = true;
        saveLoot();
    }

    private void lootChanged() {
        lootVersion++;
        lootDirty = true;
        if (System.currentTimeMillis() - lootSavedAt >= SAVE_EVERY_MS) {
            saveLoot();
        }
    }

    private Path lootFile() {
        return ProfileContext.getInstance().file(LOOT_FILE);
    }

    private void ensureLootLoaded() {
        if (!lootLoaded) {
            reloadProfile();
        }
    }

    @Override
    public synchronized void reloadProfile() {
        DianaLootLedger read = new DianaLootLedger();
        try {
            Path path = lootFile();
            if (Files.isRegularFile(path)) {
                try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                    DianaLootLedger parsed = SBSFiles.GSON.fromJson(reader, DianaLootLedger.class);
                    if (parsed != null) {
                        read = parsed;
                    }
                }
            }
        } catch (Exception e) {
            // A corrupt file is logged, not fatal; it stays on disk and memory starts empty.
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Diana] could not read {} ({})", LOOT_FILE, e.toString());
        }
        lootAllTime = read;
        lootSession = new DianaLootLedger();
        lootLoaded = true;
        lootDirty = false;
        lootVersion++;
    }

    @Override
    public void flushProfile() {
        if (lootLoaded && lootDirty) {
            saveLoot();
        }
    }

    /** Serialised here, written on the IO thread - one ordered writer, so two writes cannot reorder. */
    private synchronized void saveLoot() {
        if (!lootLoaded || !ProfileContext.getInstance().known()) {
            return;
        }
        Path path = lootFile();
        String json = SBSFiles.GSON.toJson(lootAllTime);
        lootDirty = false;
        lootSavedAt = System.currentTimeMillis();
        SbsExecutors.io().execute(() -> {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, json, StandardCharsets.UTF_8);
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Diana] could not write {} ({})", LOOT_FILE, e.toString());
            }
        });
    }

    /** "COINS", "GRIFFIN_FEATHER" - the shape the shared tracker store keys on. */
    private static String key(String name) {
        return NON_KEY_CHARS.matcher(name.toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_'))
                .replaceAll("");
    }
}
