/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.dungeons.casing.render.CaseOpeningView;

/** The settings preview of the case opening. A real chest uses {@link RewardChestReveal} instead. */
public final class CaseOpeningScreen extends Screen {

    private final CaseOpeningView view;

    public CaseOpeningScreen(CaseOpeningView view) {
        super(Component.literal("Case Opening"));
        this.view = view;
    }

    /** The world stays visible, as over a real chest. */
    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (view.click(event.x(), event.y(), System.currentTimeMillis())) {
            onClose();
        }
        return true;
    }

    @Override
    protected void init() {
        addRenderableOnly((Renderable) g -> {
            int mouseX = (int) minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
            int mouseY = (int) minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
            view.render(g, font, width, height, mouseX, mouseY, System.currentTimeMillis());
        });
    }
}
