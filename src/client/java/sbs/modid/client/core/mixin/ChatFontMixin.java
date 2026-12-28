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
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import sbs.modid.client.social.chat.logic.ChatFont;

import java.util.List;

/**
 * The Chat Font, put on where vanilla wraps a stored message into the lines it draws. The stored
 * message is untouched, so copying, filters and the compactor read what they always read, and
 * re-wrapping the history shows a changed font on old lines too. Wrapping the styled text also keeps
 * the line breaks right for the font's own letter widths.
 */
@Mixin(ChatComponent.class)
public abstract class ChatFontMixin {

    @WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"))
    private List<FormattedCharSequence> skyblockSimplified$chatFont(GuiMessage message, Font font, int width,
                                                                   Operation<List<FormattedCharSequence>> original) {
        return original.call(ChatFont.styled(message), font, width);
    }
}
