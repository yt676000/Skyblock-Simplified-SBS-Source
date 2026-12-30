/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.logic;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.dungeons.events.ChatPatternRegistry;
import sbs.modid.client.dungeons.run.logic.DungeonStateManager;
import sbs.modid.client.dungeons.run.model.DungeonBlessings;
import sbs.modid.client.dungeons.splits.model.SplitPlan;
import sbs.modid.client.dungeons.splits.render.DungeonSplitsHud;

import java.util.Map;

/**
 * Follows the current dungeon run for the splits card: starts on Mort's map line, hands the chat to
 * {@link SplitRun} and keeps the fastest run.
 *
 * <p>The run ends with the world, not with {@code DungeonStateManager.inDungeon()}: on entering the
 * F3 boss room the sidebar lost its "The Catacombs" line for 24 seconds (recorded 2026-12-29), so
 * that flag drops in the middle of a run. The floor is therefore read once and kept.
 */
public final class DungeonSplits {

    private static final DungeonSplits INSTANCE = new DungeonSplits();

    /** Waiting for the floor: Mort has spoken, the sidebar has not named the floor yet. */
    private boolean starting;
    private long startMs;
    private SplitRun run;
    /** The run compared with, taken when this one started, so a new best does not replace it on the card. */
    private Map<String, Long> best;
    private boolean cardStale;

    private DungeonSplits() {
        ChatPatternRegistry registry = ChatPatternRegistry.getInstance();
        registry.register(DungeonBlessings.RUN_START, (matcher, raw) -> onRunStart(), "dungeon splits: run start");
        registry.register("^\\s*(?:\\[BOSS\\] |The BLOOD DOOR has|Team Score: |☠ Defeated ).*",
                matcher -> onLine(matcher.group()), "dungeon splits: section line");
    }

    public static DungeonSplits getInstance() {
        return INSTANCE;
    }

    /** The world is gone, and the run with it. */
    public void onWorldChange() {
        clear();
    }

    /** Called every client tick: names the floor once it is known and refreshes the card's figures. */
    public void onClientTick() {
        if (starting) {
            findFloor();
        }
        if (run == null || !ConfigManager.getInstance().get().dungeonSplits.enabled) {
            DungeonSplitsHud.clear();
            cardStale = true;
        } else if (cardStale || !run.finished()) {
            cardStale = false;
            DungeonSplitsHud.update(run, best, now());
        }
    }

    private void onRunStart() {
        clear();
        starting = true;
        startMs = now();
        findFloor();
    }

    private void onLine(String line) {
        if (run == null || !run.accept(line, now())) {
            return;
        }
        cardStale = true;
        Map<String, Long> result = run.result();
        if (result != null) {
            SplitBestStore.getInstance().offer(run.plan(), result);
        }
    }

    private void findFloor() {
        DungeonStateManager state = DungeonStateManager.getInstance();
        SplitPlan plan = SplitPlan.of(state.floorType(), state.floorNumber());
        if (plan == null) {
            return;
        }
        starting = false;
        run = new SplitRun(plan, startMs);
        best = SplitBestStore.getInstance().best(plan);
        cardStale = true;
    }

    private void clear() {
        starting = false;
        run = null;
        best = null;
        cardStale = true;
    }

    private static long now() {
        return System.nanoTime() / 1_000_000L;
    }
}
