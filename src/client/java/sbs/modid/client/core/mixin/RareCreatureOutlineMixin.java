/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sbs.modid.client.combat.diana.logic.CreatureBodies;
import sbs.modid.client.combat.diana.render.CreatureFillState;

/**
 * Rare Diana creatures (Diana settings, "Creature Body"): the outline and the fill colour, decided
 * while the entity is extracted for rendering.
 *
 * <p>The outline is vanilla's glowing silhouette: any non-zero {@code outlineColor} puts the entity
 * into the outline pass, and nothing after the tail overwrites it (the same hook the starred dungeon
 * mobs use). It ignores depth, which is why {@code CreatureBodies} only lists bodies in plain sight.
 * The fill colour is written onto every state, zero included, because render states are reused
 * between entities; {@code RareCreatureFillMixin} reads it at submit.
 */
@Mixin(EntityRenderer.class)
public abstract class RareCreatureOutlineMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/entity/state/EntityRenderState;F)V",
            at = @At("TAIL"))
    private void skyblockSimplified$rareCreature(Entity entity, EntityRenderState state, float partialTick,
                                                 CallbackInfo ci) {
        CreatureBodies bodies = CreatureBodies.getInstance();
        int id = entity.getId();
        int outline = bodies.outlineColor(id);
        if (outline != 0) {
            state.outlineColor = outline;
        }
        ((CreatureFillState) state).sbs$setCreatureFill(bodies.fillColor(id));
    }
}
