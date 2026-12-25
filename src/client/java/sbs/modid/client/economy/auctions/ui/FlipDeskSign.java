/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

/** A sign edit screen as {@link AhFlipDesk} needs it; every one implements it through a mixin. */
public interface FlipDeskSign {

    /** The sign's four lines; the lower ones say what the server asks for. */
    String[] sbs$signLines();

    /** Writes the first line, which the screen sends to the server when it goes away. */
    void sbs$writeFirstLine(String text);
}
