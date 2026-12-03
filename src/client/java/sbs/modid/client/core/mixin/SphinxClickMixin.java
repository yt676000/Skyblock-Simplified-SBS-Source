/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.combat.diana.logic.DianaGuard;
import sbs.modid.client.combat.diana.logic.SphinxAnswers;
import sbs.modid.client.helper.build.logic.Freecam;

/**
 * Diana's Sphinx riddle: a left click in the world, with no screen open, gives the answer the solver
 * worked out - the in-world half of "click anywhere to answer" ({@code ChatCopyMixin} is the chat
 * half).
 *
 * <p>Armed only in the seconds after a riddle was solved and only when the player switched the
 * setting on; see {@code SphinxAnswers} for why it exists and how narrowly it is fenced. When it
 * fires, the attack is not started, so the click that answered does not also swing or hit a block.
 * Outside that window this is two reads per attack.
 */
@Mixin(Minecraft.class)
public abstract class SphinxClickMixin {

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void skyblockSimplified$sphinxWorldClick(CallbackInfoReturnable<Boolean> cir) {
        // Freecam owns every click while the camera is away. And an unarmed riddle - nearly every
        // attack - returns before the guard, so ordinary clicks do not fill its event ring.
        if (Freecam.active() || !SphinxAnswers.getInstance().armed()) {
            return;
        }
        if (DianaGuard.call(DianaGuard.Hook.SPHINX_CLICK, "world click",
                () -> SphinxAnswers.getInstance().onWorldClick(), false)) {
            cir.setReturnValue(false);
        }
    }
}
