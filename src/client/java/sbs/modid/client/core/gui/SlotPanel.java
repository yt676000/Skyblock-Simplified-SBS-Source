/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */


package sbs.modid.client.core.gui;

/**
 * A container screen that knows whether an opaque panel was painted under its slots this frame.
 *
 * <p>Up to 26.3 vanilla drew the back half of the hover highlight before the slots, so the panel hid
 * it and only the faint front half showed. Since 26.4 each slot draws both halves itself, on top of
 * the panel, and the hovered slot would come out nearly white.
 */
public interface SlotPanel {

    boolean skyblockSimplified$panelUnderSlots();
}
