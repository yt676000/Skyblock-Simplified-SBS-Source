/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.combat.diana.model.BurrowRecord;
import sbs.modid.client.combat.diana.model.HubWarp;
import sbs.modid.client.core.command.SBSCommands;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.helper.warp.WarpAvailability;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.Locale;

/**
 * Which Hub warp lands nearest the next guess, whether it is worth taking - and, on the player's own
 * key, taking it.
 *
 * <h2>Why the key sends the warp</h2>
 *
 * <p>This class first shipped naming the warp and never sending it, on the reasoning that picking
 * the optimal warp every time is a rate improvement (see {@code SPEC_DIANA.md} section 8, which keeps
 * that argument). The maintainer asked for the key on 2026-12-01, after the label alone turned out not
 * to work in practice: the suggested warp changes with every guess, so a fixed command keybind - the
 * arrangement the label pointed at - cannot follow it. Recorded here as the judgement, not as a
 * precedent:
 *
 * <ul>
 *   <li><b>One press, one command.</b> The player decides when to warp; the mod only fills in which
 *       of seven warps they would have typed. Nothing fires on a tick, a guess or a timer.</li>
 *   <li><b>Never retried.</b> A refused or rate-limited warp is reported and dropped; the next
 *       attempt is the player's next press. The shared warp cooldown holds presses that come too
 *       fast rather than queueing them.</li>
 *   <li><b>Off by default.</b> The key is unbound until the player binds it, and every warp can be
 *       switched off on its own.</li>
 * </ul>
 *
 * <p>It does not meet <i>restores, never progresses</i> - a faster trip to the next burrow is a
 * progress convenience, the same one {@code MapNavigation} already gives for a clicked map spot. That
 * is the honest description, and it is the maintainer's call, made knowingly.
 *
 * <h2>Nearest is not the same as best</h2>
 *
 * <ul>
 *   <li>the two high warps are compared without their Y, because fifty blocks of drop is free and
 *       counting it makes them look further away than they are;</li>
 *   <li>a warp that is slow to walk out of loses to one slightly further out in the open, because
 *       the distance that matters is time and not blocks;</li>
 *   <li>a warp the player switched off, or one Hypixel has refused on this profile, is never
 *       considered.</li>
 * </ul>
 *
 * <h2>And sometimes the answer is "don't"</h2>
 *
 * <p>A warp that saves less than a short walk is not worth the loading screen. When nothing beats
 * walking, {@link #bestFor} returns {@code null}: the marker carries no suggestion and the key says
 * so instead of warping.
 *
 * <h2>Learning where the warps land</h2>
 *
 * <p>The built-in arrival points are unverified. After the key sends a warp, the first settled
 * position more than {@link #LANDED_MIN_JUMP} blocks from where the key was pressed, inside the
 * Hub and within {@link #LANDING_WINDOW_MS}, is recorded as that warp's arrival and used from then on.
 * Only warps this class sent are learned - a {@code /warp} the player typed is not watched. The
 * pending landing lapses on its own after that window, so it never outlives a server hop.
 */
public final class WarpSuggestion {

    /** How much closer a warp must land than the player already is before it is worth taking. */
    private static final double WORTH_IT_MARGIN = 40.0;

    /** How much further an easy-exit warp may be and still beat an awkward one. */
    private static final double AWKWARD_PENALTY = 60.0;

    /** The scoreboard island name the key works on. */
    private static final String HUB = "Hub";

    /** Flood-cap bucket for the key's replies. */
    private static final String CHAT_FEATURE = "Diana Warp";

    /** How long after sending a warp a teleport still counts as that warp landing. */
    private static final long LANDING_WINDOW_MS = 8_000L;

    /** How far from where the key was pressed the player must be for the jump to be the warp. */
    private static final double LANDED_MIN_JUMP = 30.0;

    /** Two consecutive ticks closer than this mean the arrival position has settled. */
    private static final double SETTLED_SQR = 0.25;

    /** A learned point further than this from the Hub's centre is a mis-read, never an arrival. */
    private static final double HUB_RADIUS = 400.0;

    /** The warp the key sent and is waiting to see land; {@code null} when nothing is pending. */
    private static HubWarp pending;
    private static long pendingAt;
    private static Vec3 pendingFrom;
    private static Vec3 lastTickPos;

    private WarpSuggestion() {
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    // ------------------------------------------------------------------ choosing

    /**
     * The warp to take to reach {@code target}, or {@code null} when walking is as good or every
     * useful warp is switched off.
     *
     * @param target the guess being walked to
     */
    public static HubWarp bestFor(BlockPos target) {
        if (target == null) {
            return null;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        SBSConfig.DianaSettings cfg = cfg();
        Vec3 destination = Vec3.atCenterOf(target);
        double walking = player.position().distanceTo(destination);

        HubWarp best = null;
        double bestCost = Double.MAX_VALUE;
        for (HubWarp warp : HubWarp.values()) {
            if (!allowed(cfg, warp)) {
                continue;
            }
            double cost = cost(cfg, warp, destination);
            if (cost < bestCost) {
                bestCost = cost;
                best = warp;
            }
        }
        if (best == null || bestCost + WORTH_IT_MARGIN >= walking) {
            return null;
        }
        return best;
    }

    /**
     * How far the player would still have to travel after taking this warp, adjusted.
     *
     * <p>"Adjusted" is the whole content of this method: the raw distance is a poor proxy for time,
     * and the two corrections are what make it a usable one.
     */
    private static double cost(SBSConfig.DianaSettings cfg, HubWarp warp, Vec3 destination) {
        Vec3 arrival = arrival(cfg, warp);
        double distance = warp.elevated()
                ? Math.hypot(arrival.x - destination.x, arrival.z - destination.z)
                : arrival.distanceTo(destination);
        return warp.awkwardExit() ? distance + AWKWARD_PENALTY : distance;
    }

    /** Whether {@code warp} may be suggested: switched on, and not refused on this profile. */
    private static boolean allowed(SBSConfig.DianaSettings cfg, HubWarp warp) {
        if (cfg.disabledWarps != null && cfg.disabledWarps.contains(warp.name())) {
            return false;
        }
        return WarpAvailability.usable("warp " + warp.command());
    }

    /**
     * "da" - the command that goes on the marker, or {@code ""} when the label is off or walking
     * wins. The command rather than the display name, because "warp bazaar" is not a warp.
     */
    public static String labelFor(BlockPos target) {
        if (!cfg().suggestWarp) {
            return "";
        }
        HubWarp warp = bestFor(target);
        return warp == null ? "" : warp.command();
    }

    /**
     * The next point the key warps toward. By default the guess the map shows: a spade guess (the
     * live one, else the nearest kept one) whenever there is one, else the nearest arrow guess. With
     * {@link SBSConfig.DianaSettings#warpToNearestMarker} the nearest marker of any kind.
     * {@code null} when there is nothing to warp toward.
     */
    public static BlockPos nextTarget() {
        SBSConfig.DianaSettings cfg = cfg();
        if (cfg.warpToNearestMarker) {
            return nearestMarker(cfg);
        }
        if (cfg.spadeGuess) {
            BlockPos spade = SpadeGuess.getInstance().nearestGuess();
            if (spade != null) {
                return spade;
            }
        }
        return cfg.arrowGuess ? ArrowGuess.getInstance().nearestGuess() : null;
    }

    /**
     * The marker nearest the player, whatever it marks: a burrow whose kind is known (the same set
     * the burrow markers draw), every chain's live arrow guess, and the spade guess. Only kinds that
     * are switched on and therefore shown are considered - the key never warps toward something
     * the player cannot see.
     */
    private static BlockPos nearestMarker(SBSConfig.DianaSettings cfg) {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return null;
        }
        Vec3 from = player.position();
        BlockPos best = null;
        double bestSqr = Double.MAX_VALUE;
        if (cfg.detectBurrows && cfg.burrowWaypoints) {
            for (BurrowRecord record : BurrowStore.getInstance().classified()) {
                double sqr = from.distanceToSqr(Vec3.atCenterOf(record.pos));
                if (sqr < bestSqr) {
                    bestSqr = sqr;
                    best = record.pos;
                }
            }
        }
        if (cfg.arrowGuess) {
            for (GuessChain chain : ArrowGuess.getInstance().chains()) {
                BlockPos live = chain.current();
                if (live == null) {
                    continue;
                }
                double sqr = from.distanceToSqr(Vec3.atCenterOf(live));
                if (sqr < bestSqr) {
                    bestSqr = sqr;
                    best = live;
                }
            }
        }
        if (cfg.spadeGuess) {
            SpadeGuess spade = SpadeGuess.getInstance();
            BlockPos live = spade.guess();
            if (live != null && from.distanceToSqr(Vec3.atCenterOf(live)) < bestSqr) {
                bestSqr = from.distanceToSqr(Vec3.atCenterOf(live));
                best = live;
            }
            // Earlier Echoes' guesses are still on the map until dug, so they count too.
            for (SpadeGuess.Kept earlier : spade.kept()) {
                double sqr = from.distanceToSqr(Vec3.atCenterOf(earlier.pos()));
                if (sqr < bestSqr) {
                    bestSqr = sqr;
                    best = earlier.pos();
                }
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ switches

    /** Whether the player has this warp switched on. */
    public static boolean enabled(HubWarp warp) {
        SBSConfig.DianaSettings cfg = cfg();
        return cfg.disabledWarps == null || !cfg.disabledWarps.contains(warp.name());
    }

    /** Flips one warp on or off and saves. */
    public static void toggle(HubWarp warp) {
        SBSConfig.DianaSettings cfg = cfg();
        if (cfg.disabledWarps == null) {
            cfg.disabledWarps = new java.util.LinkedHashSet<>();
        }
        if (!cfg.disabledWarps.remove(warp.name())) {
            cfg.disabledWarps.add(warp.name());
        }
        ConfigManager.getInstance().save();
    }

    // ------------------------------------------------------------------ arrival points

    /** Where {@code warp} puts the player down: the learned point if there is one, else the table. */
    public static Vec3 arrival(HubWarp warp) {
        return arrival(cfg(), warp);
    }

    private static Vec3 arrival(SBSConfig.DianaSettings cfg, HubWarp warp) {
        Vec3 learned = learned(cfg, warp);
        return learned != null ? learned : warp.pos();
    }

    /** Whether the arrival point in use for {@code warp} was learned in game. */
    public static boolean learned(HubWarp warp) {
        return learned(cfg(), warp) != null;
    }

    private static Vec3 learned(SBSConfig.DianaSettings cfg, HubWarp warp) {
        if (cfg.learnedWarpArrivals == null) {
            return null;
        }
        String stored = cfg.learnedWarpArrivals.get(warp.name());
        if (stored == null) {
            return null;
        }
        int first = stored.indexOf(',');
        int second = first < 0 ? -1 : stored.indexOf(',', first + 1);
        if (second < 0) {
            return null;
        }
        try {
            return new Vec3(Double.parseDouble(stored.substring(0, first)),
                    Double.parseDouble(stored.substring(first + 1, second)),
                    Double.parseDouble(stored.substring(second + 1)));
        } catch (NumberFormatException e) {
            return null;   // hand-edited config; the table answers instead
        }
    }

    /** Forgets every learned arrival point, so the table answers again until the key relearns them. */
    public static void forgetLearned() {
        SBSConfig.DianaSettings cfg = cfg();
        if (cfg.learnedWarpArrivals != null) {
            cfg.learnedWarpArrivals.clear();
        }
        ConfigManager.getInstance().save();
    }

    // ------------------------------------------------------------------ the key

    /**
     * A fresh press of a bound key, in a world with no screen open (from {@code KeybindDispatch}).
     * One press sends at most one warp and is never retried.
     */
    public static void onKeyPressed(int keyCode) {
        SBSConfig.DianaSettings cfg = cfg();
        if (cfg.warpKey == 0 || keyCode != cfg.warpKey || !cfg.enabled) {
            return;
        }
        if (!SkyBlockLocation.onIsland(HUB)) {
            reply("§7The Diana warp key only works in the Hub.");
            return;
        }
        BlockPos target = nextTarget();
        if (target == null) {
            reply(cfg.warpToNearestMarker
                    ? "§7No marker to warp toward yet."
                    : "§7No guess to warp toward yet.");
            return;
        }
        HubWarp warp = bestFor(target);
        if (warp == null) {
            reply("§7Walking is faster than any enabled warp from here.");
            return;
        }
        long wait = WarpAvailability.cooldownRemaining();
        if (wait > 0) {
            reply(String.format(Locale.ROOT, "§7Warp cooling down - %.1fs.", wait / 1000.0));
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        WarpAvailability.noteWarpSent();
        pending = warp;
        pendingAt = System.currentTimeMillis();
        pendingFrom = player.position();
        lastTickPos = null;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Diana] warp key: /warp {} toward {}",
                warp.command(), target.toShortString());
        reply("§7Warping to §f" + warp.displayName() + "§7.");
        SBSCommands.run("/warp " + warp.command());
    }

    private static void reply(String text) {
        SBSChat.send(CHAT_FEATURE, Component.literal(" " + text));
    }

    /**
     * Once per client tick. Free unless the key has just sent a warp; then watches for the jump that
     * is the warp landing and records where it landed.
     */
    public static void onClientTick() {
        HubWarp warp = pending;
        if (warp == null) {
            return;
        }
        if (System.currentTimeMillis() - pendingAt > LANDING_WINDOW_MS) {
            pending = null;   // refused, rate-limited or never landed - nothing to learn, nothing retried
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null || !SkyBlockLocation.onIsland(HUB) || !player.onGround()) {
            // Off the Hub, mid-reload, or still falling from a high warp: nothing here is an arrival.
            lastTickPos = null;
            return;
        }
        Vec3 now = player.position();
        Vec3 previous = lastTickPos;
        lastTickPos = now;
        if (previous == null || now.distanceToSqr(previous) > SETTLED_SQR) {
            return;   // still moving, or the first tick after a reload - wait for it to settle
        }
        if (now.distanceTo(pendingFrom) < LANDED_MIN_JUMP) {
            return;
        }
        pending = null;
        if (Math.abs(now.x) > HUB_RADIUS || Math.abs(now.z) > HUB_RADIUS) {
            return;
        }
        SBSConfig.DianaSettings cfg = cfg();
        if (cfg.learnedWarpArrivals == null) {
            cfg.learnedWarpArrivals = new java.util.LinkedHashMap<>();
        }
        String value = String.format(Locale.ROOT, "%.1f,%.1f,%.1f", now.x, now.y, now.z);
        if (!value.equals(cfg.learnedWarpArrivals.put(warp.name(), value))) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Diana] learned /warp {} lands at {}",
                    warp.command(), value);
            ConfigManager.getInstance().save();
        }
    }
}
