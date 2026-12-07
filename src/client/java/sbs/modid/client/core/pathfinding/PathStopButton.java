/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.pathfinding;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

/**
 * A "Stop Route" button in the top-left corner of the pause menu and every container screen, shown
 * only while a route is live. It ends every route at once ({@link PathfindingManager#stopAll}), so a
 * route that misbehaves no longer needs a restart to get rid of.
 */
public final class PathStopButton {

    private static final int MARGIN = 4;
    private static final int WIDTH = 80;
    private static final int HEIGHT = 16;

    private PathStopButton() {}

    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof PauseScreen) && !(screen instanceof AbstractContainerScreen<?>)) {
                return;
            }
            if (!PathfindingManager.getInstance().hasAnyRoute()) {
                return;
            }
            Button button = Button.builder(Component.literal("Stop Route"), b -> {
                PathfindingManager.getInstance().stopAll();
                b.visible = false;
            }).bounds(MARGIN, MARGIN, WIDTH, HEIGHT).build();
            Screens.getWidgets(screen).add(button);
        });
    }
}
