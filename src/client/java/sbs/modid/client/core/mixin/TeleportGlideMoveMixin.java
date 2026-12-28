/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.helper.etherwarp.TeleportGlide;

/**
 * Tells {@link TeleportGlide} where the player was before and after a position packet. Read-only: the
 * packet, the new position and the confirmation sent back are vanilla's. The handler starts on the
 * network thread and is redirected, so the first pass is skipped.
 */
@Mixin(ClientPacketListener.class)
public abstract class TeleportGlideMoveMixin {

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void skyblockSimplified$beforeTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) {
            TeleportGlide.beforeMove();
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void skyblockSimplified$afterTeleport(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        TeleportGlide.afterMove();
    }
}
