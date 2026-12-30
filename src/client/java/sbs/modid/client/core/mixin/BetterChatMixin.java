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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.core.chat.ChatEntry;
import sbs.modid.client.social.chat.logic.BetterChat;

/**
 * The Better Chat display hook. Injects at the private message-add funnel of {@link ChatComponent},
 * which the public add methods call <b>after</b> the SBS chat parsers ran on the untouched line
 * ({@code ChatPriceListenerMixin} at their HEAD) – so filtering / compacting / restyling here can
 * never desync a tracker. Also skips the whole chat render when "hide when unfocused" is active, and
 * raises vanilla's 100-line history cap for "Long Chat History".
 */
@Mixin(ChatComponent.class)
public abstract class BetterChatMixin {

    @Inject(method = "addMessage", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$betterChat(Component content, MessageSignature signature,
                                               GuiMessageSource source, GuiMessageTag tag, CallbackInfo ci) {
        // First, in this one handler so the order is fixed: a line that skipped the public add
        // methods (another mod re-added it here) reaches the parsers before anything can hide it.
        ChatEntry.atFunnel((ChatComponent) (Object) this, content);
        if (BetterChat.getInstance().onAddMessage((ChatComponent) (Object) this,
                content, signature, source, tag)) {
            ci.cancel();
        }
    }

    /**
     * Long Chat History: vanilla trims both the message list and the wrapped-line list to a literal
     * {@code 100} after every add. Raising that constant is the whole feature - the lists are only
     * cleared by vanilla's own disconnect path, so the history lasts until you leave the server.
     */
    @ModifyConstant(method = {"addMessageToDisplayQueue", "addMessageToQueue"},
            constant = @Constant(intValue = 100))
    private int skyblockSimplified$historyLimit(int vanillaLimit) {
        return BetterChat.getInstance().historyLimit(vanillaLimit);
    }

    /** Chat Preview Key: the open chat's height while it is held. */
    @Inject(method = "getHeight()I", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$previewHeight(CallbackInfoReturnable<Integer> cir) {
        if (BetterChat.getInstance().previewing()) {
            cir.setReturnValue(ChatComponent.getHeight(Minecraft.getInstance().options.chatHeightFocused().get()));
        }
    }

    /** A new line must not move a scrolled preview on, as it does not move the open chat. */
    @WrapOperation(method = "addMessageToDisplayQueue", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;isChatFocused()Z"))
    private boolean skyblockSimplified$previewKeepsPlace(ChatComponent chat, Operation<Boolean> original) {
        return original.call(chat) || BetterChat.getInstance().previewing();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$hideChat(GuiGraphicsExtractor graphics, Font font, int tickCount,
                                             int mouseX, int mouseY, ChatComponent.DisplayMode displayMode,
                                             boolean focused, CallbackInfo ci) {
        if (BetterChat.getInstance().shouldHideRender((ChatComponent) (Object) this)) {
            ci.cancel();
        }
    }
}
