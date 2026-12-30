/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.dungeons.splits.model;

import sbs.modid.client.dungeons.splits.logic.SplitBestStore;
import sbs.modid.client.dungeons.splits.logic.SplitRun;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** What the splits card says for a run at one moment, as plain text. */
public final class SplitRows {

    public enum State { DONE, RUNNING, AHEAD, TOTAL }

    public enum Tone { NONE, FASTER, SLOWER }

    /**
     * @param middle time won or lost against the best run; for the running section, its time so far
     * @param right  run time at the end of the section; for a running or coming one, its time in the best run
     */
    public record Row(State state, String name, String middle, Tone tone, String right) {
    }

    private SplitRows() {
    }

    /** @param best section times of the run to compare with, or {@code null} */
    public static List<Row> of(SplitRun run, Map<String, Long> best, long nowMs) {
        List<SplitPlan.Section> sections = run.plan().sections();
        List<Row> rows = new ArrayList<>(sections.size() + 1);
        for (int i = 0; i < sections.size(); i++) {
            SplitPlan.Section section = sections.get(i);
            Long target = best == null ? null : best.get(section.id());
            String targetText = target == null ? "" : time(target);
            if (i > run.current()) {
                rows.add(new Row(State.AHEAD, section.name(), "", Tone.NONE, targetText));
            } else if (i == run.current() && run.endMs(i) < 0) {
                rows.add(new Row(State.RUNNING, section.name(), time(run.currentMs(nowMs)), Tone.NONE, targetText));
            } else {
                long took = run.durationMs(i);
                long end = run.endMs(i);
                boolean compared = target != null && took >= 0;
                rows.add(new Row(State.DONE, section.name(), compared ? delta(took - target) : "",
                        compared ? tone(took - target) : Tone.NONE, end < 0 ? "?" : time(end)));
            }
        }
        long total = run.totalMs(nowMs);
        Map<String, Long> result = run.result();
        boolean compared = result != null && best != null;
        long difference = compared ? total - SplitBestStore.total(best) : 0;
        boolean record = result != null && (best == null || difference < 0);
        rows.add(new Row(State.TOTAL, record ? "New Best" : "Total", compared ? delta(difference) : "",
                compared ? tone(difference) : Tone.NONE, time(total)));
        return rows;
    }

    private static Tone tone(long ms) {
        return ms <= 0 ? Tone.FASTER : Tone.SLOWER;
    }

    /** {@code +21.17s} or {@code -2.67s}. */
    static String delta(long ms) {
        long abs = Math.abs(ms);
        return String.format(Locale.ROOT, "%s%d.%02ds", ms <= 0 ? "-" : "+", abs / 1000, abs / 10 % 100);
    }

    /** {@code 02:17.80}. */
    static String time(long ms) {
        long value = Math.max(0, ms);
        return String.format(Locale.ROOT, "%02d:%02d.%02d", value / 60_000, value / 1000 % 60, value / 10 % 100);
    }
}
