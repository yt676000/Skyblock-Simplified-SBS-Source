/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.render;

/**
 * The fill colour carried on an entity render state ({@code EntityRenderStateMixin}): the state has
 * no entity identity at submit time, so the decision made during extraction travels with it.
 * 0 = drawn as it is.
 */
public interface CreatureFillState {

    int sbs$creatureFill();

    void sbs$setCreatureFill(int argb);
}
