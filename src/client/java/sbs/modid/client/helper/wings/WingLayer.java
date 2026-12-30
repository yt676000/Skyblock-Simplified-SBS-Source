/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.helper.visual.transparency.OwnPlayerTransparency;

/** Hangs the wings on the player's body and the particles around it, for the render states {@link CyberWings} gave some to. */
public final class WingLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    /** Plain white: every colour comes from the vertices. */
    static final Identifier TEXTURE = SkyblockSimplifiedSBS.id("textures/wings/white.png");
    static final Identifier PARTICLES = SkyblockSimplifiedSBS.id("textures/wings/particles.png");

    public WingLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state,
                       float yRot, float xRot) {
        WingRig rig = ((WingWearer) state).sbs$wings();
        if (rig == null || state.isInvisible) {
            return;
        }
        if (rig.trail) {
            LightTrails.submitModel(pose, collector);
        }
        if (rig.footprints) {
            Footprints.submitModel(state.walkAnimationPos, pose, collector);
        }
        // While the player is faded the type below is swapped for its translucent twin, but the
        // collector cannot reach into custom geometry, so the fade goes into the colours here.
        int alpha = OwnPlayerTransparency.scope ? OwnPlayerTransparency.scopeAlpha : OwnPlayerTransparency.OPAQUE;
        float opacity = ((WingWearer) state).sbs$wingOpacity();
        boolean faded = opacity < 1;
        int wingAlpha = WingFade.alpha(opacity, alpha);
        if (rig.particles.count() > 0) {
            collector.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(PARTICLES),
                    (at, out) -> FeatherRenderer.drawParticles(rig, !faded, true, alpha, at, out));
            if (faded && wingAlpha > 0) {
                collector.submitCustomGeometry(pose, WingFade.culled(PARTICLES),
                        (at, out) -> FeatherRenderer.drawParticles(rig, true, false, wingAlpha, at, out));
            }
        }
        rig.pieces.submit(pose, collector, getParentModel(), light, alpha, wingAlpha, faded);
        WingStyle style = rig.style;
        if (style == null || style.model() != null || wingAlpha == 0) {
            return;
        }
        pose.pushPose();
        getParentModel().body.translateAndRotate(pose);
        if (style == WingStyle.CYBER) {
            collector.submitCustomGeometry(pose, faded ? WingFade.culled(TEXTURE) : RenderTypes.entitySolid(TEXTURE),
                    (at, out) -> WingRenderer.draw(rig, light, wingAlpha, at, out));
        } else if (style == WingStyle.VANILLA_DRAGON) {
            Identifier skin = rig.settings.originalColors ? VanillaDragonTint.ORIGINAL : VanillaDragonTint.id();
            collector.submitCustomGeometry(pose,
                    faded ? WingFade.bothSides(skin) : RenderTypes.entityCutout(skin),
                    (at, out) -> VanillaDragonWings.draw(rig, light, wingAlpha, at, out));
        } else if (style == WingStyle.DRAGON) {
            Identifier skin = rig.settings.originalColors ? style.texture() : style.tintTexture();
            collector.submitCustomGeometry(pose,
                    faded ? WingFade.bothSides(skin) : RenderTypes.entityCutout(skin),
                    (at, out) -> DragonRenderer.draw(rig, light, wingAlpha, at, out));
            if (rig.settings.glossySkin) {
                collector.submitCustomGeometry(pose,
                        faded ? RenderTypes.eyes(TEXTURE) : RenderTypes.entityTranslucent(TEXTURE),
                        (at, out) -> DragonRenderer.drawShine(rig, light, wingAlpha, at, out));
            }
        } else {
            FeatherWings feathers = style.feathers();
            collector.submitCustomGeometry(pose, faded ? WingFade.culled(style.texture()) : RenderTypes.entityCutoutCull(style.texture()),
                    (at, out) -> FeatherRenderer.drawWings(feathers, rig, false, light, wingAlpha, at, out));
            if (!rig.settings.originalColors) {
                collector.submitCustomGeometry(pose, faded ? WingFade.culled(style.tintTexture()) : RenderTypes.entityCutoutCull(style.tintTexture()),
                        (at, out) -> FeatherRenderer.drawWings(feathers, rig, true, light, wingAlpha, at, out));
            }
        }
        pose.popPose();
    }
}
