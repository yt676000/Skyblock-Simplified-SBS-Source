/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.helper.visual.transparency.OwnPlayerAlpha;
import sbs.modid.client.helper.visual.transparency.OwnPlayerTransparency;
import sbs.modid.client.helper.wings.CyberWings;
import sbs.modid.client.helper.wings.WingWearer;

/**
 * Own Player Transparency stays out of GUI models. Every entity drawn in a menu - the inventory
 * paperdoll (the real local player), every vanilla portrait - has its render state built
 * by this one private helper (verified on the 26.4 jar: {@code extractEntityInInventoryFollowsMouse}
 * calls it); the world-render tag set during extraction is cleared here, so the model is opaque.
 *
 * <p>Wings faded by their own option stay recognisable there for the same reason.
 */
@Mixin(EntityPortraitWidget.class)
public abstract class InventoryPaperdollOpaqueMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
            at = @At("RETURN"))
    private static void skyblockSimplified$opaqueInGui(Entity entity,
                                                       CallbackInfoReturnable<EntityRenderState> cir) {
        if (cir.getReturnValue() instanceof OwnPlayerAlpha tagged) {
            tagged.sbs$setOwnAlpha(OwnPlayerTransparency.OPAQUE);
        }
        if (cir.getReturnValue() instanceof WingWearer wearer) {
            CyberWings.showInMenu(wearer);
        }
    }
}
