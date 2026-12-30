/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.logic;

import sbs.modid.client.dungeons.splits.model.SplitPlan;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * One run's clock: takes chat lines with their time and knows when each section ended. Pure, so the
 * tests can replay a run.
 */
public final class SplitRun {

    /** The summary at the end of a run, won or lost. */
    private static final Pattern SUMMARY = Pattern.compile("^\\s*Team Score: \\d+");
    /** Only in the summary of a won run (seen on F3). */
    private static final Pattern DEFEATED = Pattern.compile("^\\s*☠ Defeated .+ in \\d");

    private static final long UNKNOWN = -1L;

    private final SplitPlan plan;
    private final long startMs;
    /** When each section ended, counted from the start of the run; {@link #UNKNOWN} until then or if missed. */
    private final long[] ends;
    private int current;
    private long finishedMs = UNKNOWN;
    private boolean won;

    public SplitRun(SplitPlan plan, long startMs) {
        this.plan = plan;
        this.startMs = startMs;
        this.ends = new long[plan.sections().size()];
        Arrays.fill(ends, UNKNOWN);
    }

    /** @return whether the line changed anything */
    public boolean accept(String line, long nowMs) {
        if (won) {
            return false;
        }
        boolean defeated = DEFEATED.matcher(line).find()
                || (plan.end() != null && plan.end().matcher(line).find());
        if (defeated || SUMMARY.matcher(line).find()) {
            if (!finished()) {
                finishedMs = nowMs - startMs;
                if (current == ends.length - 1) {
                    ends[current] = finishedMs;
                }
            }
            won = defeated;
            return true;
        }
        if (finished()) {
            return false;
        }
        int next = plan.startedBy(line, current);
        if (next < 0) {
            return false;
        }
        // Skipped sections stay unknown: which part of the time was theirs cannot be told.
        ends[next - 1] = nowMs - startMs;
        current = next;
        return true;
    }

    public SplitPlan plan() {
        return plan;
    }

    public int current() {
        return current;
    }

    public boolean finished() {
        return finishedMs != UNKNOWN;
    }

    public long totalMs(long nowMs) {
        return finished() ? finishedMs : nowMs - startMs;
    }

    /** Run time at which a section ended, or -1. */
    public long endMs(int section) {
        return ends[section];
    }

    /** How long a finished section took, or -1 when its start or end was not seen. */
    public long durationMs(int section) {
        long from = section == 0 ? 0 : ends[section - 1];
        return from == UNKNOWN || ends[section] == UNKNOWN ? UNKNOWN : ends[section] - from;
    }

    /** How long the running section has taken so far. */
    public long currentMs(long nowMs) {
        return totalMs(nowMs) - (current == 0 ? 0 : ends[current - 1]);
    }

    /** The section times by id if the run was won and every section was seen, else {@code null}. */
    public Map<String, Long> result() {
        if (!won) {
            return null;
        }
        Map<String, Long> times = new LinkedHashMap<>();
        for (int i = 0; i < ends.length; i++) {
            long duration = durationMs(i);
            if (duration == UNKNOWN) {
                return null;
            }
            times.put(plan.sections().get(i).id(), duration);
        }
        return times;
    }
}
