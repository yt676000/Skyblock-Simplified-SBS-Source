/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.ChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sbs.modid.client.social.chat.logic.BetterChat;

/**
 * Chat Preview Key: while it is held, the HUD draws the chat the way the chat screen does - nothing
 * faded out, at the focused height (see {@code BetterChatMixin}). The pointer is reported off screen,
 * because in game it rests in the middle and would open a tooltip there.
 */
@Mixin(Hud.class)
public abstract class ChatPreviewMixin {

    @WrapOperation(method = "extractChat", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V"))
    private void skyblockSimplified$previewChat(ChatComponent chat, GuiGraphicsExtractor graphics, Font font,
                                                int tickCount, int mouseX, int mouseY,
                                                ChatComponent.DisplayMode mode, boolean focused,
                                                Operation<Void> original) {
        BetterChat.getInstance().afterPreview(chat);
        if (BetterChat.getInstance().previewing()) {
            original.call(chat, graphics, font, tickCount, -1, -1, ChatComponent.DisplayMode.FOREGROUND, focused);
        } else {
            original.call(chat, graphics, font, tickCount, mouseX, mouseY, mode, focused);
        }
    }
}
