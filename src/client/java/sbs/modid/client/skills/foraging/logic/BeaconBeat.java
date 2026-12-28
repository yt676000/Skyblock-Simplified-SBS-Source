/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.foraging.logic;

import sbs.modid.client.skills.foraging.model.BeaconMenu;
import sbs.modid.client.skills.foraging.model.BeaconMenu.Pitch;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Measures the beat to match: its speed from the time between two steps of its pane, its pitch from the
 * sound that comes with each step.
 *
 * <p>Both beats, the target and the player's own, play the same sound, so a sound alone does not say whose
 * it is. One that comes with a step of the target pane is the target's, unless it has the player's own
 * pitch and another one came as well. Pure; the clock is passed in.
 */
final class BeaconBeat {

    /** How far a sound may be from the step it belongs to: a tick of ours and some network jitter. */
    static final long SOUND_WINDOW_MS = 150;
    private static final int KEPT_GAPS = 5;
    /** Half of what lies between two speeds is 250 ms; anything farther off is no speed. */
    private static final long SPEED_TOLERANCE_MS = 200;
    /** Steps in a row that have to agree on the pitch. */
    private static final int PITCH_VOTES = 2;

    private record Heard(Pitch pitch, long at) {
    }

    private final Deque<Long> gaps = new ArrayDeque<>();
    private final Deque<Heard> heard = new ArrayDeque<>();
    private final Deque<Long> openSteps = new ArrayDeque<>();
    private int lastStep = -1;
    private long lastStepAt;
    private Pitch candidate;
    private int votes;
    private Pitch pitch;

    void clear() {
        gaps.clear();
        heard.clear();
        openSteps.clear();
        lastStep = -1;
        candidate = null;
        votes = 0;
        pitch = null;
    }

    /** A note block bass was played at {@code value}. */
    void sound(float value, long now) {
        Pitch played = Pitch.of(value);
        if (played != null) {
            heard.add(new Heard(played, now));
        }
    }

    /** Called every tick with the step the target pane is on and the player's own pitch. */
    void tick(int step, Pitch own, long now) {
        if (step != lastStep) {
            if (lastStep >= 0) {
                // A skipped pane is a step we did not see, so the time since the last one says nothing.
                if (step == (lastStep + 1) % BeaconMenu.STEPS && lastStepAt > 0) {
                    gaps.add(now - lastStepAt);
                    if (gaps.size() > KEPT_GAPS) {
                        gaps.removeFirst();
                    }
                }
                lastStepAt = now;
                openSteps.add(now);
            }
            lastStep = step;
        }
        while (!openSteps.isEmpty() && now - openSteps.getFirst() > SOUND_WINDOW_MS) {
            vote(openSteps.removeFirst(), own);
        }
        heard.removeIf(sound -> now - sound.at > 4 * SOUND_WINDOW_MS);
    }

    private void vote(long stepAt, Pitch own) {
        Pitch found = null;
        for (Heard sound : heard) {
            if (Math.abs(sound.at - stepAt) <= SOUND_WINDOW_MS && (found == null || sound.pitch != own)) {
                found = sound.pitch;
            }
        }
        if (found == null) {
            return;
        }
        votes = found == candidate ? votes + 1 : 1;
        candidate = found;
        if (votes >= PITCH_VOTES) {
            pitch = found;
        }
    }

    /** The speed of the target as the dial counts it, 1 to 5, or null while it is not clear yet. */
    Integer speed() {
        if (gaps.isEmpty()) {
            return null;
        }
        List<Long> sorted = new ArrayList<>(gaps);
        sorted.sort(null);
        long gap = sorted.get(sorted.size() / 2);
        for (int speed = 1; speed <= 5; speed++) {
            if (Math.abs(stepMs(speed) - gap) <= SPEED_TOLERANCE_MS) {
                return speed;
            }
        }
        return null;
    }

    /** The pitch of the target, or null while it has not been heard often enough. */
    Pitch pitch() {
        return pitch;
    }

    /** Time per step. Measured: 750 ms at 5, 1750 at 3, 2260 at 2; the two others follow the same line. */
    static long stepMs(int speed) {
        return 3_250L - 500L * speed;
    }
}
