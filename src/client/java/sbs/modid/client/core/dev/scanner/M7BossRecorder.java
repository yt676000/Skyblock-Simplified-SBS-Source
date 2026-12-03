/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.dev.scanner;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.dungeons.events.DungeonEvents;
import sbs.modid.client.dungeons.floorseven.logic.DragonTracker;
import sbs.modid.client.dungeons.floorseven.logic.FloorSevenPhaseTimer;
import sbs.modid.client.dungeons.floorseven.logic.TerminalTracker;
import sbs.modid.client.dungeons.run.logic.DungeonStateManager;

/**
 * The M7 boss preset's run logic: auto start/stop of one {@link ScanPreset#M7_BOSS} session per
 * F7/M7 run, and the phase / sub-event marks written into whichever M7 session is running.
 *
 * <p>Nothing here hooks a tracker: it reads the state the floor-seven trackers already keep, once
 * per client tick, and diffs it against the last read. The decisions and the diff are pure
 * ({@link #decide}, {@link #marks}) so they are tested without a client.
 */
public final class M7BossRecorder {

    public enum Action { NONE, START, STOP }

    /**
     * What the floor-seven trackers say right now. {@code terminals} maps a kind label to
     * {@code done/total}; {@code dragons} holds {@code id:Kind} of every live dragon.
     */
    public record Snapshot(FloorSevenPhaseTimer.Phase phase, boolean finished,
                           Map<String, String> terminals, Set<String> dragons) {

        public static final Snapshot EMPTY = new Snapshot(null, false, Map.of(), Set.of());
    }

    private static Snapshot last = Snapshot.EMPTY;
    /** Set once a session was started for this run; cleared when the dungeon is left. */
    private static boolean recordedThisRun;
    private static int goldorSection;

    private M7BossRecorder() {
    }

    /** {@code F7} or {@code M7}; every other floor label (and none) is not floor seven. */
    public static boolean floorSeven(String floorLabel) {
        return "F7".equals(floorLabel) || "M7".equals(floorLabel);
    }

    /**
     * @param ownSession the running session is an M7 boss session (only those are auto-stopped)
     * @param phase      the phase timer's phase; non-null once "[BOSS] Maxor:" was seen
     */
    public static Action decide(boolean enabled, boolean inDungeon, String floorLabel, boolean bossPhase,
            FloorSevenPhaseTimer.Phase phase, boolean finished, boolean running, boolean ownSession,
            boolean recorded) {
        if (running) {
            return ownSession && (!inDungeon || finished) ? Action.STOP : Action.NONE;
        }
        if (enabled && !recorded && inDungeon && floorSeven(floorLabel) && bossPhase && phase != null && !finished) {
            return Action.START;
        }
        return Action.NONE;
    }

    /**
     * The mark texts between two snapshots, in a fixed order: phase, sub-events, end. Goldor gate
     * sections are counted by the terminal counter dropping back after it had climbed (the server
     * restarts the count per section); {@code section} is the section number before this diff.
     */
    public static List<String> marks(Snapshot before, Snapshot now, int section) {
        List<String> out = new ArrayList<>();
        if (now.phase() != null && now.phase() != before.phase()) {
            out.add("phase " + now.phase().name() + " (" + now.phase().speaker() + ")");
            if (now.phase() == FloorSevenPhaseTimer.Phase.GOLDOR) {
                out.add("goldor section 1");
            }
        }
        boolean newSection = false;
        List<String> counters = new ArrayList<>();
        for (Map.Entry<String, String> entry : now.terminals().entrySet()) {
            String old = before.terminals().get(entry.getKey());
            if (Objects.equals(old, entry.getValue())) {
                continue;
            }
            if (old != null && done(entry.getValue()) < done(old)) {
                newSection = true;
            }
            counters.add(entry.getKey().toLowerCase(java.util.Locale.ROOT) + " " + entry.getValue());
        }
        if (newSection && now.phase() == FloorSevenPhaseTimer.Phase.GOLDOR && before.phase() == now.phase()) {
            out.add("goldor section " + (section + 1));
        }
        out.addAll(counters);
        for (String dragon : now.dragons()) {
            if (!before.dragons().contains(dragon)) {
                out.add("dragon spawned " + dragon);
            }
        }
        for (String dragon : before.dragons()) {
            if (!now.dragons().contains(dragon)) {
                out.add("dragon gone " + dragon);
            }
        }
        if (now.finished() && !before.finished()) {
            out.add("run finished");
        }
        return out;
    }

    private static int done(String doneOfTotal) {
        try {
            return Integer.parseInt(doneOfTotal.substring(0, doneOfTotal.indexOf('/')));
        } catch (RuntimeException e) {
            return -1;
        }
    }

    // ------------------------------------------------------------------ runtime glue

    /** Client tick, from {@link ServerScanner#tick}, only while developer mode is on. */
    static void tick() {
        DungeonStateManager state = DungeonStateManager.getInstance();
        boolean inDungeon = state.inDungeon();
        if (!inDungeon) {
            recordedThisRun = false;
        }
        boolean enabled = ConfigManager.getInstance().get().dev.scannerAutoM7;
        boolean own = ServerScanner.isRunning() && ServerScanner.preset() == ScanPreset.M7_BOSS;
        if (!enabled && !own) {
            last = Snapshot.EMPTY;
            return;
        }
        FloorSevenPhaseTimer timer = FloorSevenPhaseTimer.getInstance();
        Action action = decide(enabled, inDungeon, state.floorLabel(), state.phase() == DungeonEvents.Phase.BOSS,
                timer.current(), timer.finished(), ServerScanner.isRunning(), own, recordedThisRun);
        if (action == Action.START) {
            recordedThisRun = true;
            last = Snapshot.EMPTY;
            goldorSection = 0;
            ServerScanner.startM7("auto: " + state.floorLabel() + " boss entered");
            own = ServerScanner.isRunning();
        }
        if (own) {
            Snapshot now = read(timer);
            for (String mark : marks(last, now, goldorSection)) {
                if (mark.startsWith("goldor section ")) {
                    goldorSection = Integer.parseInt(mark.substring("goldor section ".length()));
                }
                ServerScanner.autoMark(mark);
            }
            last = now;
        }
        if (action == Action.STOP) {
            ServerScanner.stopM7(inDungeon ? "M7 boss: run finished" : "M7 boss: left the dungeon");
            last = Snapshot.EMPTY;
        }
    }

    /** {@code /sbs scan m7}: a manual start counts as this run's session too. */
    static void startedManually() {
        recordedThisRun = true;
        last = Snapshot.EMPTY;
        goldorSection = 0;
    }

    private static Snapshot read(FloorSevenPhaseTimer timer) {
        Map<String, String> terminals = new LinkedHashMap<>();
        for (Map.Entry<TerminalTracker.Kind, TerminalTracker.Progress> entry
                : TerminalTracker.getInstance().counters()) {
            terminals.put(entry.getKey().label(), entry.getValue().done() + "/" + entry.getValue().total());
        }
        Set<String> dragons = new TreeSet<>();
        for (DragonTracker.Dragon dragon : DragonTracker.getInstance().dragons()) {
            dragons.add(dragon.id() + ":" + dragon.kind().label());
        }
        // The timer clears its phase on finish; keep the last one so "finished" is not read as a change.
        FloorSevenPhaseTimer.Phase phase = timer.current() != null ? timer.current() : last.phase();
        return new Snapshot(phase, timer.finished(), terminals, dragons);
    }
}
