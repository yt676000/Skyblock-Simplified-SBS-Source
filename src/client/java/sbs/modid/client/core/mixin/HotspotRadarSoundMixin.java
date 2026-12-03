/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.core.dev.PacketThreadCheck;
import sbs.modid.client.skills.fishing.logic.HotspotRadar;

/**
 * The sound packet, for the Hotspot Radar probe: whatever sound the radar plays in the 2 s after a
 * use is logged, since its signal is not captured yet. Injected at the same point as
 * {@code DianaEchoSoundMixin} - just after {@code PacketUtils.ensureRunningOnSameThread}, which only
 * the client-thread pass reaches.
 *
 * <p>Costs one static boolean read per sound packet outside that window; nothing is cancelled or
 * changed.
 */
@Mixin(ClientPacketListener.class)
public class HotspotRadarSoundMixin {

    @Inject(method = "handleSoundEvent", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread("
                    + "Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;"
                    + "Lnet/minecraft/network/PacketProcessor;)V",
            shift = At.Shift.AFTER))
    private void skyblockSimplified$hotspotRadarSound(ClientboundSoundPacket packet, CallbackInfo ci) {
        if (HotspotRadar.LISTENING) {
            PacketThreadCheck.check("HotspotRadarSoundMixin.hotspotRadarSound");
            HotspotRadar.getInstance().onSoundPacket(packet);
        }
    }
}
