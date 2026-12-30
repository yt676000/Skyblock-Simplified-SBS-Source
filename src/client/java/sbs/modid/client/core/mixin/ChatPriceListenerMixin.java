/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.chat.ChatEntry;

/**
 * Feeds every chat line the client displays to {@code ChatDispatch}, which hands it to each chat
 * parser behind that parser's island gate and prefilter (the Bazaar price cache among them).
 *
 * <p>Hooks all three {@link ChatComponent} entry points – server system, client system and player
 * messages – so it fires no matter which channel Hypixel sends "[Bazaar] … Setup!" through (the
 * earlier single-channel hook missed it). Read-only: it never cancels or alters the message. A line
 * another mod cancels here and adds again through the private funnel is read at the funnel instead
 * ({@code BetterChatMixin}, via {@link ChatEntry}).
 *
 * <p>As a side effect each hook registers the live {@link ChatComponent} instance in
 * {@code ChatAccess} – the version-independent chat handle used by the chat-copy feature (the
 * {@code Gui} accessor for it moved between 26.1.2 and 26.2).
 */
@Mixin(ChatComponent.class)
public class ChatPriceListenerMixin {

    @Inject(method = "addServerSystemMessage", at = @At("HEAD"))
    private void skyblockSimplified$serverSystem(Component message, CallbackInfo ci) {
        skyblockSimplified$capture(message, true);
    }

    @Inject(method = "addClientSystemMessage", at = @At("HEAD"))
    private void skyblockSimplified$clientSystem(Component message, CallbackInfo ci) {
        skyblockSimplified$capture(message, false);
    }

    @Inject(method = "addPlayerMessage", at = @At("HEAD"))
    private void skyblockSimplified$player(Component message, MessageSignature signature, GuiMessageTag tag,
                                           CallbackInfo ci) {
        skyblockSimplified$capture(message, false);
    }

    private void skyblockSimplified$capture(Component message, boolean server) {
        // Remembers what it read, so the private funnel does not read the same line again; a line
        // another mod re-adds straight through the funnel is read there instead. See ChatEntry.
        ChatEntry.atPublicEntry((ChatComponent) (Object) this, message, server);
    }
}
