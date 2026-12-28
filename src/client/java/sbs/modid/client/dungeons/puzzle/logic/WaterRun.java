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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * One run of the water against its plan: the simulated board kept in step with the real one, the
 * levers still to throw, and whether the plan can still be trusted. Pure.
 *
 * <p>Trust ends for the rest of the run as soon as the real water is somewhere the simulation does
 * not have it, or the levers thrown so far no longer lead to every wanted gate. From then on nothing
 * may be drawn: a lever thrown on a wrong countdown can close a gate again.
 */
public final class WaterRun {

    /** How far real and simulated water may be apart in time, in ticks, before they disagree. */
    private static final int BEHIND = 15;
    private static final int AHEAD = 10;
    /** Checks in a row that must disagree. */
    private static final int STRIKES = 2;

    private final WaterSim sim;
    private final int cells;
    private final int wanted;
    private final List<WaterPlan.Step> remaining;
    private final ArrayDeque<boolean[]> past = new ArrayDeque<>();
    private int now;
    private int strikes;
    private String lost;

    /** The water has just started, with these groups toggled since capture. */
    public WaterRun(WaterGrid grid, int toggled, WaterPlan plan, int wanted) {
        sim = new WaterSim(grid, toggled);
        cells = grid.cells().length;
        this.wanted = wanted;
        remaining = new ArrayList<>(plan == null ? List.of() : plan.steps());
        sim.start();
        past.add(wet(sim));
        if (plan == null) {
            lost = "no plan";
        } else {
            recheck("started with other levers than planned");
        }
    }

    /** One client tick later. */
    public void tick() {
        now++;
        sim.runTo(now);
        if (now % WaterSim.DELAY == 0) {
            past.addLast(wet(sim));
            if (past.size() > BEHIND / WaterSim.DELAY + 1) {
                past.removeFirst();
            }
            if (!remaining.isEmpty() && now > remaining.get(0).tick()) {
                recheck("lever too late");
            }
        }
    }

    /** A lever of this group was thrown now. */
    public void flipped(int group) {
        sim.toggle(group);
        if (!remaining.isEmpty() && remaining.get(0).group() == group) {
            remaining.remove(0);
        }
        recheck("lever outside its time");
    }

    /** Compares the real water, indexed like the grid's cells. */
    public void observe(boolean[] real) {
        List<boolean[]> window = new ArrayList<>(past);
        WaterSim ahead = new WaterSim(sim);
        for (int t = WaterSim.DELAY; t <= AHEAD; t += WaterSim.DELAY) {
            ahead.runTo(now + t);
            window.add(wet(ahead));
        }
        int wrong = 0;
        for (int i = 0; i < cells; i++) {
            boolean known = false;
            for (boolean[] at : window) {
                known |= at[i] == real[i];
            }
            wrong += known ? 0 : 1;
        }
        strikes = wrong == 0 ? 0 : strikes + 1;
        if (strikes >= STRIKES && lost == null) {
            lost = "the water runs differently in " + wrong + " cells";
        }
    }

    private void recheck(String reason) {
        if (lost == null && !WaterPlanner.stillWorks(sim, remaining, wanted)) {
            lost = reason;
        }
    }

    private boolean[] wet(WaterSim of) {
        boolean[] wet = new boolean[cells];
        for (int i = 0; i < cells; i++) {
            wet[i] = of.wet(i);
        }
        return wet;
    }

    public int now() {
        return now;
    }

    /** Why the plan is off, or {@code null} while it holds. */
    public String lost() {
        return lost;
    }

    /** Levers still to throw, next first; empty once the plan is off. */
    public List<WaterPlan.Step> remaining() {
        return lost == null ? remaining : List.of();
    }

    /** The simulated water right now, for the log. */
    public boolean[] simulated() {
        return wet(sim);
    }
}
