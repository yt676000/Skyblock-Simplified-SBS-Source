/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import sbs.modid.client.helper.wings.WardrobePictures;
import sbs.modid.client.ui.render.RowText;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.function.BooleanSupplier;

/** One thing to wear: its picture with its name below. What is worn has a bright frame and a bar at the bottom. */
final class WardrobeTile extends AbstractButton {

    private static final int INSET = 2;

    private final Enum<?> item;
    private final BooleanSupplier worn;
    private final Runnable wear;
    private final Component name;
    private final int pictureSize;
    private final int pictureX;
    /** Width of the picture in real pixels, so that it is as sharp as the screen. */
    private final int pixels;

    /** @param description shown while the mouse is on it, {@code null} for none */
    WardrobeTile(int x, int y, int width, int height, Enum<?> item, String label, String description,
                 BooleanSupplier worn, Runnable wear) {
        super(x, y, width, height, Component.literal(label));
        this.item = item;
        this.worn = worn;
        this.wear = wear;
        var font = Minecraft.getInstance().font;
        name = RowText.fit(font, Component.literal(label), width - 2 * INSET);
        pictureSize = Math.max(1, Math.min(width - 2 * INSET, height - nameHeight() - INSET));
        pictureX = x + (width - pictureSize) / 2;
        pixels = pictureSize * Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        boolean cut = font.width(label) > width - 2 * INSET;
        if (description != null || cut) {
            setTooltip(Tooltip.create(Component.literal(description == null ? label : label + ": " + description)));
        }
    }

    /** What the name takes at the bottom, with the bar. */
    static int nameHeight() {
        return Minecraft.getInstance().font.lineHeight + 5;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        wear.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean on = worn.getAsBoolean();
        boolean hovered = isHoveredOrFocused();
        SciFiRender.roundedRectWithBorder(g, getX(), getY(), getWidth(), getHeight(), SBSTheme.CORNER_RADIUS,
                hovered || on ? SBSTheme.CARD_BG_HOVER : SBSTheme.CARD_BG,
                on ? SBSTheme.ACCENT_BRIGHT : hovered ? SBSTheme.ACCENT : SBSTheme.CARD_BORDER);
        Identifier picture = WardrobePictures.get(item, pixels);
        if (picture != null) {
            g.blit(RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA, picture, pictureX, getY() + INSET, 0, 0,
                    pictureSize, pictureSize, 1, 1, 1, 1);
        }
        int bottom = getY() + getHeight();
        g.centeredText(Minecraft.getInstance().font, name, getX() + getWidth() / 2, bottom - nameHeight() + 1,
                on ? SBSTheme.ACCENT_BRIGHT : SBSTheme.TEXT);
        if (on) {
            g.fill(getX() + 3, bottom - 3, getX() + getWidth() - 3, bottom - 1, SBSTheme.ACCENT);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
