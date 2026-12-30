/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.audio.SbsAudio;
import sbs.modid.client.core.chat.OutgoingCommands;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.entity.EntityIndex;
import sbs.modid.client.core.entity.EntityKind;
import sbs.modid.client.core.entity.Tracked;
import sbs.modid.client.core.location.SkyBlockLocation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rare mythological creatures near the player: what they are, how much health is left, and
 * whether anybody has put a shuriken on them.
 *
 * <h2>How a creature is found</h2>
 *
 * <p>These are vanilla entities wearing a floating armour-stand nametag, exactly as every other
 * SkyBlock mob is, so the nametag is the identity. A stand counts when its stripped name contains
 * one of the four watched creature names - or the player's override for one.
 *
 * <p><b>This is deliberately narrower than "every mythological mob".</b> A reference implementation
 * identifies the whole family by a private-use glyph Hypixel prefixes onto their names, which would
 * also catch the common ones and would work for creatures this build has never heard of. We do not
 * key on it, because a private-use glyph is exactly what a resource pack or a font change moves, and
 * an unverified glyph would make the whole feature silently dark rather than partially. The
 * narrowing is recorded in the feature's {@code Not done yet}; one capture promotes it.
 *
 * <h2>The one-second confirmation window, and what it does not cover</h2>
 *
 * <p>A stand's custom name is usually not set at the instant it loads. So a newly seen stand with
 * <b>no name at all</b> is parked and re-read for a second, and dropped if nothing arrives. Without
 * that window almost nothing is detected; without the timeout, every armour stand in the Hub is kept
 * for ever.
 *
 * <p><b>A stand that has a name which does not match is a different case, and is never dropped.</b>
 * Hypixel rewrites these names constantly - the health changes on every hit - and a creature's stand
 * can carry something else entirely for its first moments. Blacklisting on one non-matching read is
 * what made Inquisitors undetectable: a single early tick lost the entity for the rest of the visit,
 * and every feature downstream of detection went with it. Named stands are simply re-read every
 * tick, which is what the general mob highlighter does and costs a string comparison.
 *
 * <h2>Reading a nametag</h2>
 *
 * <p>Health comes out of the {@code current/max} portion with its {@code K} and {@code M} suffixes.
 * A star glyph means a shuriken has been applied - the warning is its <i>absence</i>. King Minos has
 * a phase counted in hits rather than health, which is a different reading from the same tag and is
 * why the health field can legitimately be missing on a live creature.
 */
public final class MythMobTracker {

    private static final MythMobTracker INSTANCE = new MythMobTracker();

    /** How long a freshly loaded stand is given to reveal a name. */
    private static final long CONFIRM_MS = 1_000L;

    /** How long a creature stays in the list after its stand was last read successfully. */
    private static final long PERSIST_MS = 4_000L;

    /** "1.5M/1.5M" or "430K/1.2M" or "12000/12000". */
    private static final Pattern HEALTH = Pattern.compile(
            "([0-9][0-9.,]*)\\s*([KkMmBb]?)\\s*/\\s*([0-9][0-9.,]*)\\s*([KkMmBb]?)");

    /** King Minos counts a phase in hits. */
    private static final Pattern HITS = Pattern.compile("(?i)(\\d+)\\s+hits?");

    /** Applied-shuriken marker. Its absence is what the warning is about. */
    private static final char STAR = '✯';

    /** One creature currently on screen. */
    public record Sighting(MythCreature creature, String label, BlockPos pos,
                           double health, double maxHealth, Integer hits, boolean starred,
                           long seenAt, String sharedBy) {

        /** Whether this came from another player's message rather than from our own eyes. */
        public boolean shared() {
            return sharedBy != null && !sharedBy.isBlank();
        }
    }

    /** Entity id -> when it was first seen, for stands whose name has not arrived yet. */
    private final Map<Integer, Long> unconfirmed = new HashMap<>();

    /**
     * Entity ids that never produced a name, so they are not re-parked every tick for ever.
     *
     * <p><b>Only that case.</b> A stand whose name simply does not match a watched creature is not
     * in here and is re-read on every tick: these names change constantly, and dismissing on one
     * non-matching read loses the entity permanently. That was the bug behind "Inquisitors are not
     * highlighted and not shared" - detection never happened, so nothing downstream of it could.
     */
    private final it.unimi.dsi.fastutil.ints.IntOpenHashSet dismissed = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();

    /** Named stands looked at on the last tick, for the readout. */
    private volatile int scanned;

    /** Named stands looked at on the last tick that matched a watched creature. */
    private volatile int matched;

    /** Entity ids already alerted on, so one creature produces one low-health alert. */
    private final Set<Integer> alerted = new HashSet<>();

    /** Entity ids already announced, so one creature produces one party message. */
    private final Set<Integer> announced = new HashSet<>();

    /** Entity id -> when it was first matched, so another player's spawn gets its grace period. */
    private final Map<Integer, Long> firstMatched = new HashMap<>();

    /** Entity ids already decided on for the spotted alert, so one creature alerts at most once. */
    private final Set<Integer> spotted = new HashSet<>();

    /** A shared sighting -> since when the player has stood at it with no such creature in view. */
    private final Map<Sighting, Long> emptySince = new HashMap<>();

    /**
     * A shared sighting -> where its creature was last seen alive by our own client.
     *
     * <p>Only filled once the creature has actually been in view near the posted spot. From then on
     * the marker follows the creature, and the creature vanishing from close range means it died -
     * which is a much shorter wait over a much wider radius than "nothing was ever here".
     */
    private final Map<Sighting, BlockPos> lastLive = new HashMap<>();

    /**
     * How long a creature is in view before the spotted alert decides. Your own spawn's chat line
     * ("You dug out a Minos Inquisitor!") and a party member's share arrive in this time, and either
     * one means the alert is not needed.
     */
    static final long SPOT_GRACE_MS = 1_000L;

    /** Standing this close to a shared creature's spot with nothing there means it is gone. */
    private static final double EMPTY_RADIUS = 8.0;

    /** How long the spot has to stay empty: the stand's name can take a second to arrive. */
    private static final long EMPTY_MS = 2_000L;

    /** A live creature this close to a shared spot is that creature, moved since it was posted. */
    private static final double MOVED_BLOCKS = 16.0;

    /**
     * Within this distance of where a shared creature was last seen alive, its stand is certainly
     * loaded - so its absence means it died (or despawned with its owner), not that it is out of
     * range. Kept well inside the entity tracking distance Hypixel uses for armour stands.
     */
    private static final double GONE_RADIUS = 24.0;

    /**
     * How long a creature that was seen alive has to stay absent before its marker goes. Short,
     * because the stand is removed the moment the creature dies; long enough to ride out one tick
     * where the stand's name is being rewritten.
     */
    private static final long GONE_MS = 750L;

    /**
     * How long no command may have gone out before an announcement is sent.
     *
     * <p>Hypixel refuses a command that follows another within about a second ("This command is on
     * cooldown"), and the refusal is only a chat line. Waiting for a quiet moment is what keeps the
     * single message from being lost; a second attempt after a refusal would be a retry, which the
     * mod never does.
     */
    static final long COMMAND_GAP_MS = 1_500L;

    /**
     * How long another player's creature is watched before it is announced.
     *
     * <p>Whoever dug it is usually in a party of their own and posts it at once. This gives their
     * message time to arrive, so a party both players share hears about it once rather than twice.
     */
    static final long OTHERS_GRACE_MS = 3_000L;

    /** Two reports of one creature within this distance are the same creature. */
    private static final double SAME_CREATURE_BLOCKS = 10.0;

    /** What is on screen right now, rebuilt each tick. Copy-on-write: the render pass reads it. */
    private final List<Sighting> sightings = new CopyOnWriteArrayList<>();

    /**
     * The latest own sighting of each rare creature, kept after it leaves view, for
     * {@link #recentlyNear}. One per kind: the newest one wins, which is the one a loot share
     * line a moment later is about. Client thread only.
     */
    private final Map<MythCreature, Sighting> lastSeen = new java.util.EnumMap<>(MythCreature.class);

    /** Sightings from other players' messages, which have no entity to re-read. */
    private final List<Sighting> shared = new CopyOnWriteArrayList<>();

    /**
     * Bumped whenever the own sightings may have changed - every tick a creature is in view, since
     * health moves on every hit. The creature card rebuilds its rows when it moves.
     */
    private volatile int version;

    private MythMobTracker() {
    }

    public static MythMobTracker getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    /** Moves whenever the own sightings may have changed. */
    public int version() {
        return version;
    }

    /** Everything worth drawing: what we can see, plus what somebody told us about. */
    public List<Sighting> sightings() {
        List<Sighting> out = new ArrayList<>(sightings);
        long ttl = cfg().creatureMarkerSeconds * 1000L;
        long now = System.currentTimeMillis();
        for (Sighting sighting : shared) {
            if (now - sighting.seenAt() <= ttl) {
                out.add(sighting);
            } else {
                shared.remove(sighting);
            }
        }
        return out;
    }

    /** The creature a name belongs to, honouring the player's overrides. {@code null} for none. */
    public static MythCreature creatureFor(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        SBSConfig.DianaSettings cfg = ConfigManager.getInstance().get().diana;
        for (MythCreature creature : MythCreature.values()) {
            if (creature.matches(name, cfg.creatureNames.get(creature.name()))) {
                return creature;
            }
        }
        return null;
    }

    /** Whether the player asked to be told about this creature. */
    public static boolean watched(MythCreature creature) {
        return creature != null
                && ConfigManager.getInstance().get().diana.watchedCreatures.contains(creature.name());
    }

    /**
     * Once per tick: re-read the stands, refresh the list, and fire what needs firing.
     *
     * <p>Collected on the tick rather than in render for the reason every other detector in this mod
     * does it: entity iteration twenty times a second at most, while the markers still follow the
     * creatures because the renderer samples their live positions.
     */
    public void onClientTick() {
        SBSConfig.DianaSettings cfg = cfg();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Player player = minecraft.player;
        if (!cfg.enabled || level == null || player == null || !SkyBlockLocation.onIsland("Hub")) {
            if (!sightings.isEmpty()) {
                sightings.clear();
                version++;
            }
            CreatureBodies.getInstance().clear();
            return;
        }

        long now = System.currentTimeMillis();
        List<Sighting> found = new ArrayList<>();
        scanned = 0;
        matched = 0;
        CreatureBodies bodies = CreatureBodies.getInstance();
        bodies.begin();

        // The stand bucket, with each name read and stripped once per change, not per tick.
        List<Tracked> stands = EntityIndex.bucket(EntityKind.ARMOR_STAND);
        for (int i = 0, n = stands.size(); i < n; i++) {
            Tracked tracked = stands.get(i);
            ArmorStand stand = (ArmorStand) tracked.entity;
            int id = stand.getId();
            if (dismissed.contains(id)) {
                continue;
            }
            String raw = tracked.raw();
            if (raw.isEmpty()) {
                // The name has not arrived yet. Park it, and give up on it after a second - the
                // difference between detecting these creatures and detecting none of them.
                Long since = unconfirmed.putIfAbsent(id, now);
                if (since != null && now - since > CONFIRM_MS) {
                    unconfirmed.remove(id);
                    dismissed.add(id);
                }
                continue;
            }
            unconfirmed.remove(id);
            scanned++;

            String name = tracked.plain();
            MythCreature creature = creatureFor(name);
            if (creature == null) {
                // Deliberately NOT dismissed. A stand whose name does not match right now is
                // re-read on the next tick, because Hypixel rewrites these names continuously - the
                // health changes on every hit, and a creature's stand can carry something else
                // entirely for the first moments of its life. Blacklisting on one non-matching read
                // is what made Inquisitors undetectable: a single early tick was enough to lose the
                // entity for the rest of the visit, and nothing downstream could ever see it.
                if (looksMythological(name)) {
                    DianaDebug.getInstance().onUnknownCreature(name);
                }
                continue;
            }
            if (!watched(creature)) {
                continue;
            }

            double[] health = parseHealth(name);
            if (health != null && health[1] > 0 && health[0] <= 0) {
                // Dead: the stand can outlive the creature by a moment, reading "0/…". No marker,
                // no alert, and a shared marker near it is dropped as gone on the same reading.
                continue;
            }
            Integer hits = parseHits(name);
            boolean starred = name.indexOf(STAR) >= 0;
            BlockPos pos = BlockPos.containing(stand.getX(), stand.getY(), stand.getZ());
            Sighting sighting = new Sighting(creature,
                    MythCreature.stripVariantPrefix(name), pos,
                    health == null ? -1 : health[0], health == null ? -1 : health[1],
                    hits, starred, now, null);
            found.add(sighting);
            matched++;
            long first = firstMatched.computeIfAbsent(id, k -> now);

            maybeAlert(cfg, id, sighting);
            maybeAnnounce(cfg, id, sighting, player, now - first);
            maybeSpotted(cfg, id, sighting, stand, player, now - first);
            bodies.add(cfg, level, player, stand, creature);
        }
        bodies.end(level);

        if (!found.isEmpty() || !sightings.isEmpty()) {
            version++;
        }
        sightings.clear();
        sightings.addAll(found);
        for (int i = 0, n = found.size(); i < n; i++) {
            Sighting sighting = found.get(i);
            lastSeen.put(sighting.creature(), sighting);
        }
        dropEmptyShared(player, found, now);
        prune(level, now);
    }

    /**
     * The rare creature seen nearest {@code at}, within {@code radius} blocks and the last
     * {@code withinMs}, or {@code null}. Reaches back past the current tick on purpose: a creature
     * that has just died is no longer in {@link #sightings}, and that is the one a loot share line
     * is about.
     */
    public MythCreature recentlyNear(Vec3 at, double radius, long withinMs, long now) {
        MythCreature best = null;
        double bestDistance = radius;
        for (Sighting sighting : lastSeen.values()) {
            if (now - sighting.seenAt() > withinMs) {
                continue;
            }
            double distance = Vec3.atCenterOf(sighting.pos()).distanceTo(at);
            if (distance <= bestDistance) {
                best = sighting.creature();
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * Tells the player about a rare creature somebody else dug up that they can see, once.
     *
     * <p>Not for your own spawn - you were digging it - and not for one the party already posted,
     * which alerted when the message came. Only once the creature is in plain sight, for the reason
     * creature markers are: an alert about something behind a hill is information the player did
     * not have.
     */
    private void maybeSpotted(SBSConfig.DianaSettings cfg, int id, Sighting sighting, ArmorStand stand,
                              Player player, long matchedForMs) {
        if (!cfg.alertSpottedCreatures || spotted.contains(id) || matchedForMs < SPOT_GRACE_MS) {
            return;
        }
        boolean own = DianaTracker.getInstance().justSpawned(sighting.creature());
        boolean partyKnows = sharedNear(sighting.creature(), sighting.pos());
        if (own || partyKnows) {
            spotted.add(id);
            return;
        }
        if (!player.hasLineOfSight(stand)) {
            // Looked at again next tick: it may walk into view.
            return;
        }
        spotted.add(id);
        long distance = Math.round(player.distanceTo(stand));
        Alerts.send(new Alerts.Alert(sighting.label(), "spotted  •  " + distance + "m",
                SbsAudio.Tone.ALARM, null), cfg.creatureAlertChannels);
    }

    /**
     * Drops a shared creature's marker once its creature is evidently gone.
     *
     * <ul>
     *   <li><b>Seen alive, then gone.</b> Once our own client has had the creature in view, the
     *       marker remembers where it last stood. When it is missing from there for
     *       {@link #GONE_MS} while the player is within {@link #GONE_RADIUS} - close enough that
     *       its stand would certainly be loaded - it died, and the marker goes at once.</li>
     *   <li><b>Never seen.</b> The player has stood at the posted spot for {@link #EMPTY_MS} with no
     *       such creature in view: it was killed before they arrived, or it was never there.</li>
     * </ul>
     *
     * <p>Without this the marker stays for its whole lifetime and sends the next player to an empty
     * field. The chat side ({@link #dropSharedBy}, {@link #dropShared}) covers the deaths that
     * happen out of sight.
     */
    private void dropEmptyShared(Player player, List<Sighting> seen, long now) {
        if (shared.isEmpty()) {
            emptySince.clear();
            lastLive.clear();
            return;
        }
        Vec3 at = player.position();
        for (Sighting posted : shared) {
            BlockPos anchor = lastLive.getOrDefault(posted, posted.pos());
            Sighting live = liveNear(posted.creature(), anchor, seen);
            if (live != null) {
                lastLive.put(posted, live.pos());
                emptySince.remove(posted);
                continue;
            }
            boolean wasAlive = lastLive.containsKey(posted);
            double radius = wasAlive ? GONE_RADIUS : EMPTY_RADIUS;
            if (at.distanceTo(Vec3.atCenterOf(anchor)) > radius) {
                emptySince.remove(posted);
                continue;
            }
            long since = emptySince.computeIfAbsent(posted, k -> now);
            if (now - since >= (wasAlive ? GONE_MS : EMPTY_MS)) {
                removeShared(posted, wasAlive
                        ? "gone from " + anchor.toShortString() + " (killed)"
                        : "not found at " + anchor.toShortString());
            }
        }
        emptySince.keySet().retainAll(shared);
        lastLive.keySet().retainAll(shared);
    }

    /** The live creature of this kind standing near {@code anchor}, or {@code null}. */
    private static Sighting liveNear(MythCreature creature, BlockPos anchor, List<Sighting> seen) {
        Vec3 centre = Vec3.atCenterOf(anchor);
        for (Sighting live : seen) {
            if (live.creature() == creature && Vec3.atCenterOf(live.pos()).distanceTo(centre) <= MOVED_BLOCKS) {
                return live;
            }
        }
        return null;
    }

    private void removeShared(Sighting posted, String why) {
        if (shared.remove(posted)) {
            emptySince.remove(posted);
            lastLive.remove(posted);
            version++;
            DianaDebug.getInstance().note("shared " + posted.creature() + " from " + posted.sharedBy()
                    + " " + why + " - marker dropped");
        }
    }

    /**
     * Drops every creature this player shared: they died, and a mythological creature despawns with
     * the player who dug it up.
     *
     * @return how many markers went
     */
    public int dropSharedBy(String player) {
        int dropped = 0;
        if (player == null || player.isBlank()) {
            return dropped;
        }
        for (Sighting posted : shared) {
            if (player.equalsIgnoreCase(posted.sharedBy())) {
                removeShared(posted, "died");
                dropped++;
            }
        }
        return dropped;
    }

    /**
     * Drops the creature of this kind a player shared, because they said in chat that it is dead.
     * Only their own share: somebody else calling "inq dead" says nothing about this player's one.
     *
     * @return how many markers went
     */
    public int dropShared(String player, MythCreature creature) {
        int dropped = 0;
        if (player == null || player.isBlank() || creature == null) {
            return dropped;
        }
        for (Sighting posted : shared) {
            if (posted.creature() == creature && player.equalsIgnoreCase(posted.sharedBy())) {
                removeShared(posted, "called dead");
                dropped++;
            }
        }
        return dropped;
    }

    /**
     * A nametag that carries a health readout but names no creature we know.
     *
     * <p>Worth a log line and nothing else. This is how the four hypothesised names get corrected
     * from one session in game instead of from a release.
     */
    private static boolean looksMythological(String name) {
        return HEALTH.matcher(name).find() && name.toLowerCase(Locale.ROOT).contains("minos");
    }

    /** Fires the low-health alert at most once per creature. */
    private void maybeAlert(SBSConfig.DianaSettings cfg, int id, Sighting sighting) {
        if (cfg.lowHealthMillions <= 0 || sighting.health() < 0 || alerted.contains(id)) {
            return;
        }
        double threshold = cfg.lowHealthMillions * 1_000_000.0;
        if (sighting.health() > threshold) {
            return;
        }
        alerted.add(id);
        Alerts.send(new Alerts.Alert(sighting.label() + " is low",
                format(sighting.health()) + " health left",
                SbsAudio.Tone.ALARM, null), cfg.creatureAlertChannels);
    }

    /**
     * Posts the spawn to party chat, at most once per creature.
     *
     * <p>Off by default and opt-in, because this is the mod speaking to other people unprompted.
     * Single-shot per creature for the same reason every announcement in this mod is: a feature that
     * repeats is one the party mutes.
     *
     * <p>By default only <b>yours</b> - a burrow you dug spawned it, which chat states and nothing
     * else does. Without that test this fires on the first sighting of any Inquisitor, including one
     * somebody else dug up forty blocks away, and turns one person's party into a relay for every
     * spawn in the lobby. {@code announceOthersSpawns} is the player choosing exactly that relay;
     * see {@link #shouldAnnounce} for the conditions it still has to meet.
     *
     * <p>A tick on which the answer is "not yet" sends nothing and marks nothing, so the creature is
     * looked at again on the next tick. That is waiting, not retrying: the message is sent once.
     */
    private void maybeAnnounce(SBSConfig.DianaSettings cfg, int id, Sighting sighting, Player player,
                               long matchedForMs) {
        if (!cfg.announceSpawnsToParty || announced.contains(id)) {
            return;
        }
        boolean own = DianaTracker.getInstance().justSpawned(sighting.creature());
        boolean partyKnows = !own && sharedNear(sighting.creature(), sighting.pos());
        if (!shouldAnnounce(own, cfg.announceOthersSpawns, partyKnows, matchedForMs,
                OutgoingCommands.quietFor(COMMAND_GAP_MS))) {
            return;
        }
        announced.add(id);
        RareCreatureShare.getInstance().announce(sighting, player, own);
    }

    /**
     * Whether a sighted creature is announced on this tick.
     *
     * <ul>
     *   <li>Nothing goes out while a command was sent in the last {@link #COMMAND_GAP_MS} - the
     *       server would refuse it, and a refused announcement is a lost one.</li>
     *   <li>Your own spawn goes out as soon as that allows.</li>
     *   <li>Somebody else's only when the player opted in, the party has not already been told
     *       about it, and it has been in view for {@link #OTHERS_GRACE_MS}, so the digger's own
     *       message has had time to arrive first.</li>
     * </ul>
     */
    static boolean shouldAnnounce(boolean own, boolean othersAllowed, boolean partyKnows,
                                  long matchedForMs, boolean commandsQuiet) {
        if (!commandsQuiet) {
            return false;
        }
        if (own) {
            return true;
        }
        return othersAllowed && !partyKnows && matchedForMs >= OTHERS_GRACE_MS;
    }

    /** Whether somebody already posted this creature at about this position. */
    private boolean sharedNear(MythCreature creature, BlockPos pos) {
        for (Sighting existing : shared) {
            if (existing.creature() == creature
                    && Vec3.atCenterOf(existing.pos()).distanceTo(Vec3.atCenterOf(pos)) <= SAME_CREATURE_BLOCKS) {
                return true;
            }
        }
        return false;
    }

    /** Drops entities that have gone, and the bookkeeping sets with them. */
    private void prune(ClientLevel level, long now) {
        unconfirmed.entrySet().removeIf(e -> now - e.getValue() > CONFIRM_MS * 4
                || level.getEntity(e.getKey()) == null);
        dismissed.removeIf(id -> level.getEntity(id) == null);
        alerted.removeIf(id -> level.getEntity(id) == null);
        announced.removeIf(id -> level.getEntity(id) == null);
        firstMatched.keySet().removeIf(id -> level.getEntity(id) == null);
        spotted.removeIf(id -> level.getEntity(id) == null);
    }

    /**
     * A creature somebody else found, from their coordinates in party chat.
     *
     * @return whether it is new; {@code false} for a creature already shared at about that spot
     */
    public boolean addShared(MythCreature creature, BlockPos pos, String sender) {
        if (creature == null || pos == null) {
            return false;
        }
        if (sharedNear(creature, pos)) {
            // The same creature, shared twice. Ten blocks because two people standing either
            // side of one Inquisitor report positions that far apart.
            return false;
        }
        shared.add(new Sighting(creature, creature.defaultName(), pos,
                -1, -1, null, false, System.currentTimeMillis(), sender));
        return true;
    }

    /** World change, server hop, island change, or the player asking. */
    public void reset() {
        unconfirmed.clear();
        dismissed.clear();
        alerted.clear();
        announced.clear();
        firstMatched.clear();
        spotted.clear();
        emptySince.clear();
        lastLive.clear();
        sightings.clear();
        shared.clear();
        lastSeen.clear();
        CreatureBodies.getInstance().clear();
        version++;
    }

    /**
     * The stand bookkeeping and every sighting, own and shared, for the guard's error report. Copies
     * of the id sets are taken first: the tick writes them, and this must not trip over that write.
     */
    public JsonObject snapshot() {
        JsonObject out = new JsonObject();
        out.addProperty("scanned", scanned);
        out.addProperty("matched", matched);
        out.addProperty("unconfirmed", new ArrayList<>(unconfirmed.keySet()).toString());
        out.addProperty("dismissed", new HashSet<>(dismissed).size());
        out.addProperty("alerted", new ArrayList<>(alerted).toString());
        out.addProperty("announced", new ArrayList<>(announced).toString());
        out.add("sightings", sightingsJson(sightings));
        out.add("shared", sightingsJson(shared));
        return out;
    }

    private static JsonArray sightingsJson(List<Sighting> list) {
        JsonArray out = new JsonArray();
        for (Sighting sighting : list) {
            if (out.size() >= DianaSnapshot.MAX_ENTRIES) {
                break;
            }
            JsonObject s = new JsonObject();
            s.addProperty("creature", String.valueOf(sighting.creature()));
            s.addProperty("label", sighting.label());
            s.addProperty("pos", DianaSnapshot.pos(sighting.pos()));
            s.addProperty("health", DianaSnapshot.num(sighting.health()));
            s.addProperty("maxHealth", DianaSnapshot.num(sighting.maxHealth()));
            s.addProperty("hits", sighting.hits());
            s.addProperty("starred", sighting.starred());
            s.addProperty("seenAt", sighting.seenAt());
            s.addProperty("sharedBy", sighting.sharedBy());
            out.add(s);
        }
        return out;
    }

    /**
     * One line for the debug readout.
     *
     * <p>Leads with the scan counts when there is nothing to report, because "no watched creature in
     * sight" on its own cannot distinguish a quiet Hub from a detector that is looking at three
     * hundred nametags and recognising none of them. The four names it matches are unverified, so
     * that second case is the likely one and it needs to be visible.
     */
    public String status() {
        List<Sighting> all = sightings();
        if (all.isEmpty()) {
            return "no watched creature in sight - " + scanned + " named stand(s) read this tick, "
                    + matched + " matched; highlight: " + CreatureHighlight.status();
        }
        StringBuilder out = new StringBuilder(96);
        out.append(all.size()).append(" sighting(s)");
        out.append(" - highlight: ").append(CreatureHighlight.status());
        for (Sighting sighting : all) {
            out.append("\n  ").append(sighting.label());
            if (sighting.hits() != null) {
                out.append(" - ").append(sighting.hits()).append(" hits");
            } else if (sighting.health() >= 0) {
                out.append(" - ").append(format(sighting.health()));
            }
            if (sighting.shared()) {
                out.append(" (from ").append(sighting.sharedBy()).append(')');
            }
        }
        return out.toString();
    }

    // ------------------------------------------------------------------
    // Nametag reading
    // ------------------------------------------------------------------

    /**
     * {@code {current, max}}, or {@code null} when the tag carries no health.
     *
     * <p>Public and static because it is a pure function of one nametag, which is what lets the
     * shapes Hypixel actually writes be tested without a client - the same reason
     * {@code DianaEvent.evaluate} is shaped that way. Nothing about these tags has been verified
     * against the live game, so the reading is worth pinning down where it can be.
     */
    public static double[] parseHealth(String name) {
        Matcher matcher = HEALTH.matcher(name);
        if (!matcher.find()) {
            return null;
        }
        Double current = scaled(matcher.group(1), matcher.group(2));
        Double max = scaled(matcher.group(3), matcher.group(4));
        return current == null || max == null ? null : new double[] {current, max};
    }

    /** The hit count on a King Minos tag, or {@code null}. Public and static for the reason above. */
    public static Integer parseHits(String name) {
        Matcher matcher = HITS.matcher(name);
        if (!matcher.find()) {
            return null;
        }
        try {
            return Integer.valueOf(matcher.group(1));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Double scaled(String digits, String suffix) {
        try {
            double value = Double.parseDouble(digits.replace(",", ""));
            return switch (suffix == null ? "" : suffix.toUpperCase(Locale.ROOT)) {
                case "K" -> value * 1_000.0;
                case "M" -> value * 1_000_000.0;
                case "B" -> value * 1_000_000_000.0;
                default -> value;
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** "1.5M", "430K", "9200" - the way the number is read in game. */
    public static String format(double health) {
        if (health >= 1_000_000.0) {
            return String.format(Locale.ROOT, "%.1fM", health / 1_000_000.0);
        }
        if (health >= 1_000.0) {
            return String.format(Locale.ROOT, "%.0fK", health / 1_000.0);
        }
        return String.format(Locale.ROOT, "%.0f", health);
    }
}
