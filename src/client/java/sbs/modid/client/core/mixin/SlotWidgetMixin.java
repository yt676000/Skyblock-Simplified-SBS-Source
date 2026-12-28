/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.gui.SlotPanel;
import sbs.modid.client.core.gui.SlotTint;
import sbs.modid.client.helper.skyblockmenu.ui.MenuButtonDecorator;
import sbs.modid.client.helper.visual.render.GradientPanes;

/**
 * One slot as it is drawn: the rarity tint goes under the item, a restyled pane takes the item's place.
 * Until 26.3 both hooked {@code AbstractContainerScreen.extractSlot}.
 */
@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin extends AbstractWidget {

    @Shadow
    @Final
    protected static Identifier SLOT_HIGHLIGHT_BACK_SPRITE;

    @Shadow
    @Final
    protected static Identifier SLOT_HIGHLIGHT_FRONT_SPRITE;

    @Shadow
    @Final
    private Slot slot;

    protected SlotWidgetMixin(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Shadow
    protected abstract void extractSlotHighlight(GuiGraphicsExtractor g, Identifier sprite);

    @Inject(method = "extractWidgetRenderState", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$drawSlot(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!slot.isActive()
                || !(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) {
            return;
        }
        boolean replaced;
        g.pose().pushMatrix();
        g.pose().translate(getX() + 1 - slot.x, getY() + 1 - slot.y);
        try {
            ((SlotTint) screen).skyblockSimplified$tintSlot(g, slot);
            // While hiding, a button with a clear background sits on the bare menu like everything else.
            replaced = !GradientPanes.hiding() && MenuButtonDecorator.hidesPane(screen, slot)
                    || GradientPanes.draw(g, slot);
        } finally {
            g.pose().popMatrix();
        }
        if (replaced) {
            if (!GradientPanes.blocks(screen, slot)) {
                extractSlotHighlight(g, SLOT_HIGHLIGHT_BACK_SPRITE);
                extractSlotHighlight(g, SLOT_HIGHLIGHT_FRONT_SPRITE);
            }
            ci.cancel();
        }
    }

    /** The half that belongs under the SBS panel, see {@link SlotPanel}. */
    @Inject(method = "extractSlotHighlight", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$noHighlightOverPanel(GuiGraphicsExtractor g, Identifier sprite, CallbackInfo ci) {
        if (sprite == SLOT_HIGHLIGHT_BACK_SPRITE
                && Minecraft.getInstance().gui.screen() instanceof SlotPanel panel
                && panel.skyblockSimplified$panelUnderSlots()) {
            ci.cancel();
        }
    }

    /** A hidden pane answers to nothing; slots behind an overlay are {@link ContainerTooltipSuppressMixin}. */
    @Inject(method = "extractTooltipForNextRenderPass", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$noHiddenPaneTooltip(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (isHovered() && Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen
                && GradientPanes.blocks(screen, slot)) {
            ci.cancel();
        }
    }
}
