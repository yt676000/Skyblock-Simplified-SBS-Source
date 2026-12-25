/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.ui.theme.KeyedScreen;

/**
 * Hosts {@link AhFlipDesk} while no Auction House menu is open. When one is, the desk draws over
 * that menu's own screen instead, so the page stays put while the menus behind it change.
 */
public final class AhFlipScreen extends Screen implements KeyedScreen {

    public AhFlipScreen() {
        super(Component.literal("AH Flip Screen"));
    }

    @Override
    public String screenId() {
        return "ah_flip_screen";
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        // the desk fills the window itself
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        AhFlipDesk.getInstance().render(null, g, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        AhFlipDesk.getInstance().click(null, event, doubled);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        AhFlipDesk.getInstance().drag(event);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        AhFlipDesk.getInstance().release();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        AhFlipDesk.getInstance().scroll(mouseX, mouseY, scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return AhFlipDesk.getInstance().key(event) || super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        return AhFlipDesk.getInstance().typed(event) || super.charTyped(event);
    }

    @Override
    public void onClose() {
        AhFlipDesk.getInstance().close();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
