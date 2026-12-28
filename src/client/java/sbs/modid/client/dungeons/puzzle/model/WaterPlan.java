/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.puzzle.model;

import java.util.List;

/**
 * One way to open every closed gate with a single start of the water.
 *
 * @param toggledAtStart lever groups to switch before the water starts, as a mask relative to capture
 * @param steps          levers to throw while it flows, in order
 * @param doneTick       ticks after the start when the last gate is reached
 */
public record WaterPlan(int toggledAtStart, List<Step> steps, int doneTick) {

    /** Throw lever {@code group} this many ticks after the water started. */
    public record Step(int tick, int group) {
    }
}
