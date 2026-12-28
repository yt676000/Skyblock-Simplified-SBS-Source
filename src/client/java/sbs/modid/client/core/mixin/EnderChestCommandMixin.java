/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import sbs.modid.client.helper.storage.EnderChestPage;

/**
 * Reopen Last Ender Chest Page ({@link EnderChestPage}). On {@code sendCommand} because a typed command
 * and one on a key both pass it; the chat history keeps what was typed.
 */
@Mixin(ClientPacketListener.class)
public abstract class EnderChestCommandMixin {

    @ModifyVariable(method = "sendCommand", at = @At("HEAD"), argsOnly = true)
    private String skyblockSimplified$lastEnderChestPage(String command) {
        return EnderChestPage.rewrite(command);
    }
}
