/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.puzzle.logic;

import sbs.modid.client.dungeons.puzzle.model.WaterGrid;
import sbs.modid.client.dungeons.puzzle.model.WaterPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds lever settings and lever times that send one run of water to every wanted gate and to no
 * other. Pure and deterministic; takes up to a few seconds, so it runs on a worker.
 *
 * <p>Fewest levers thrown under time first, then the earliest finish, then the fewest levers to set
 * beforehand. A plan is only returned when it also works with its levers thrown {@link #SLACK} ticks
 * early or late, because a person throws them.
 */
public final class WaterPlanner {

    /** Lever times are tried on this grid. */
    private static final int GRID = 10;
    /** Room between two levers, and between the start and the first: they stand up to 10 blocks apart. */
    static final int MIN_GAP = 40;
    static final int LIMIT = 500;
    static final int SLACK = 10;
    /** How long after the last gate the water must still leave the other gates alone. */
    static final int AFTER = 60;
    private static final int MAX_FLIPS = 3;
    private static final int MAX_NODES = 60_000;

    private WaterPlanner() {
    }

    private record Node(WaterSim sim, int atStart, List<WaterPlan.Step> steps) {
    }

    /**
     * @param wanted      gate colours to reach, as a mask
     * @param toggledNow  groups already switched since capture, to count the levers set beforehand
     * @return the best plan, or {@code null} when none was found
     */
    public static WaterPlan plan(WaterGrid grid, int wanted, int toggledNow) {
        if (grid.source() < 0 || wanted == 0) {
            return null;
        }
        List<Node> layer = new ArrayList<>();
        for (int mask = 0; mask < 1 << WaterGrid.GROUPS; mask++) {
            if (grid.open(grid.source(), mask)) {
                WaterSim sim = new WaterSim(grid, mask);
                sim.start();
                layer.add(new Node(sim, mask, List.of()));
            }
        }
        Set<WaterSim.Key> seen = new HashSet<>();
        for (int flips = 0; flips <= MAX_FLIPS; flips++) {
            List<WaterPlan> found = new ArrayList<>();
            List<Node> next = new ArrayList<>();
            for (Node node : layer) {
                expand(node, wanted, flips < MAX_FLIPS, seen, next, found);
            }
            found.sort(Comparator.comparingInt(WaterPlan::doneTick)
                    .thenComparingInt(p -> Integer.bitCount(p.toggledAtStart() ^ toggledNow)));
            for (WaterPlan plan : found) {
                if (tolerant(grid, plan, wanted)) {
                    return plan;
                }
            }
            layer = next;
        }
        return null;
    }

    private static void expand(Node node, int wanted, boolean more, Set<WaterSim.Key> seen, List<Node> next,
                               List<WaterPlan> found) {
        WaterSim sim = node.sim();
        int from = sim.time();
        for (int tick = from; tick <= LIMIT; tick += GRID) {
            sim.runTo(tick);
            if ((sim.hit() & ~wanted) != 0 || sim.hitAgain() != 0) {
                return;
            }
            if (sim.hit() == wanted) {
                found.add(new WaterPlan(node.atStart(), node.steps(), tick));
                return;
            }
            if (more && tick >= from + MIN_GAP && next.size() < MAX_NODES) {
                for (int group = 0; group < WaterGrid.GROUPS; group++) {
                    WaterSim flipped = new WaterSim(sim);
                    flipped.toggle(group);
                    if (seen.add(flipped.key())) {
                        List<WaterPlan.Step> steps = new ArrayList<>(node.steps());
                        steps.add(new WaterPlan.Step(tick, group));
                        next.add(new Node(flipped, node.atStart(), List.copyOf(steps)));
                    }
                }
            }
            if (sim.settled() && tick >= from + MIN_GAP) {
                return;
            }
        }
    }

    /** Whether the plan holds with each lever, and all of them together, early or late by the slack. */
    private static boolean tolerant(WaterGrid grid, WaterPlan plan, int wanted) {
        int n = plan.steps().size();
        for (int who = -1; who < n; who++) {
            for (int shift = -SLACK; shift <= SLACK; shift += SLACK) {
                WaterSim sim = new WaterSim(grid, plan.toggledAtStart());
                sim.start();
                for (int i = 0; i < n; i++) {
                    WaterPlan.Step step = plan.steps().get(i);
                    sim.runTo(step.tick() + (who < 0 || who == i ? shift : 0));
                    sim.toggle(step.group());
                }
                if (!finishes(sim, wanted)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether the water, left alone from here, reaches exactly the wanted gates, once each. */
    static boolean finishes(WaterSim sim, int wanted) {
        while (sim.hit() != wanted) {
            if ((sim.hit() & ~wanted) != 0 || sim.hitAgain() != 0 || sim.settled() || sim.time() > 2 * LIMIT) {
                return false;
            }
            sim.runTo(sim.time() + WaterSim.DELAY);
        }
        sim.runTo(sim.time() + AFTER);
        return sim.hit() == wanted && sim.hitAgain() == 0;
    }

    /** Whether the remaining steps still work from the water as it is now. */
    static boolean stillWorks(WaterSim now, List<WaterPlan.Step> remaining, int wanted) {
        WaterSim sim = new WaterSim(now);
        for (WaterPlan.Step step : remaining) {
            sim.runTo(Math.max(sim.time(), step.tick()));
            sim.toggle(step.group());
        }
        return finishes(sim, wanted);
    }
}
