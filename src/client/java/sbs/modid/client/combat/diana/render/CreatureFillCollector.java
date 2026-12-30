/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;

import java.util.List;

/**
 * Wraps the collector a rare Diana creature's render state submits into, so its whole model - body,
 * armour, worn head, every layer, since all of them end in {@code submitModel} - is painted in one
 * colour.
 *
 * <p>Two parts do it. The overlay is set to vanilla's strongest white flash (the creeper's), which
 * turns the texture three-quarters white in the entity shader; the tint colour then multiplies that
 * white into the chosen colour. A quarter of the texture stays visible, so the shape and the
 * lighting still read. The enchant glint of armour is part of its render type since Minecraft 26.3
 * and stays visible over the fill. Held items, name tags, text and shadows pass through untouched.
 *
 * <p>Same shape as the Own Player Transparency collector: one instance per collector order, reused
 * every frame on the render thread, so the wrapper allocates nothing while it is on.
 */
public final class CreatureFillCollector implements SubmitNodeCollector {

    private static final CreatureFillCollector ROOT = new CreatureFillCollector();
    private static final java.util.Map<Integer, Ordered> ORDERS = new java.util.HashMap<>();

    /** The creeper's strongest white flash on the overlay texture, without the red hurt tint. */
    private static final int FILL_OVERLAY = OverlayTexture.pack(OverlayTexture.u(1.0F), OverlayTexture.v(false));

    private SubmitNodeCollector delegate;
    private int fill;

    private CreatureFillCollector() {
    }

    /** The shared wrapper around {@code delegate}, painting in {@code argb}. */
    public static SubmitNodeCollector wrap(SubmitNodeCollector delegate, int argb) {
        ROOT.delegate = delegate;
        ROOT.fill = argb;
        return ROOT;
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        Ordered wrapper = ORDERS.computeIfAbsent(order, k -> new Ordered());
        wrapper.delegate = delegate.order(order);
        wrapper.fill = fill;
        return wrapper;
    }

    /** The colour a piece is drawn with: the fill's RGB, the piece's own alpha. */
    static int paint(int color, int fill) {
        return (color & 0xFF000000) | (fill & 0x00FFFFFF);
    }

    static <S> void model(OrderedSubmitNodeCollector to, int fill, Model<? super S> model, S state, PoseStack pose,
                          RenderType renderType, int light, int overlay, int color, UvMapping uv,
                          int outline) {
        to.submitModel(model, state, pose, renderType, light, FILL_OVERLAY, paint(color, fill), uv, outline);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType renderType, int light,
                                int overlay, int color, UvMapping uv, int outline) {
        model(delegate, fill, model, state, pose, renderType, light, overlay, color, uv, outline);
    }

    @Override
    public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                           int[] tints, ItemQuads quads, ItemStackRenderState.FoilType foil) {
        delegate.submitItem(pose, context, light, overlay, outline, tints, quads, foil);
    }

    // ------------------------------------------------------------------ passed through

    @Override
    public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
        delegate.submitShadow(pose, radius, pieces);
    }

    @Override
    public void submitNameTag(PoseStack pose, Vec3 pos, int y, Component text, boolean seeThrough, int light,
                              CameraRenderState camera) {
        delegate.submitNameTag(pose, pos, y, text, seeThrough, light, camera);
    }

    @Override
    public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
                           Font.DisplayMode mode, int light, int color, int background, int outline) {
        delegate.submitText(pose, x, y, text, shadow, mode, light, color, background, outline);
    }

    @Override
    public void submitTextBackground(PoseStack pose, float x0, float y0, float x1, float y1, int color,
                                     Font.DisplayMode mode, int light) {
        delegate.submitTextBackground(pose, x0, y0, x1, y1, color, mode, light);
    }

    @Override
    public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack pose, RenderType renderType,
                                           int light, int overlay, int color,
                                           ModelFeatureRenderer.CrumblingOverlay crumbling) {
        delegate.submitCrumblingOverlay(model, state, pose, renderType, light, overlay, color, crumbling);
    }

    @Override
    public void submitFlame(PoseStack pose, EntityRenderState state, Quaternionf rotation) {
        delegate.submitFlame(pose, state, rotation);
    }

    @Override
    public void submitLeash(PoseStack pose, EntityRenderState.LeashState leash) {
        delegate.submitLeash(pose, leash);
    }

    @Override
    public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state, int light) {
        delegate.submitMovingBlock(pose, state, light);
    }

    @Override
    public void submitBlockModel(PoseStack pose, RenderType renderType, List<BlockStateModelPart> parts, int[] tints,
                                 int light, int overlay, int outline) {
        delegate.submitBlockModel(pose, renderType, parts, tints, light, overlay, outline);
    }

    @Override
    public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, int progress, boolean flag) {
        delegate.submitBreakingBlockModel(pose, parts, progress, flag);
    }

    @Override
    public void submitShapeOutline(PoseStack pose, VoxelShape shape, RenderType renderType, int color, float width,
                                   boolean flag) {
        delegate.submitShapeOutline(pose, shape, renderType, color, width, flag);
    }

    @Override
    public void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer) {
        delegate.submitCustomGeometry(pose, renderType, renderer);
    }

    @Override
    public void submitQuadParticleGroup(QuadParticleRenderState state) {
        delegate.submitQuadParticleGroup(state);
    }

    @Override
    public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean flag) {
        delegate.submitGizmoPrimitives(group, camera, flag);
    }

    @Override
    public <T extends net.minecraft.client.renderer.feature.submit.SubmitNode> void submitCustom(
            net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhase<T> phase, T node) {
        delegate.submitCustom(phase, node);
    }


    /** The same fill for one collector order (layers may submit into {@code order(n)}). */
    private static final class Ordered implements OrderedSubmitNodeCollector {

        private OrderedSubmitNodeCollector delegate;
        private int fill;

        @Override
        public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType renderType, int light,
                                    int overlay, int color, UvMapping uv, int outline) {
            model(delegate, fill, model, state, pose, renderType, light, overlay, color, uv, outline);
        }

        @Override
        public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline,
                               int[] tints, ItemQuads quads, ItemStackRenderState.FoilType foil) {
            delegate.submitItem(pose, context, light, overlay, outline, tints, quads, foil);
        }

        @Override
        public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
            delegate.submitShadow(pose, radius, pieces);
        }

        @Override
        public void submitNameTag(PoseStack pose, Vec3 pos, int y, Component text, boolean seeThrough, int light,
                                  CameraRenderState camera) {
            delegate.submitNameTag(pose, pos, y, text, seeThrough, light, camera);
        }

        @Override
        public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow,
                               Font.DisplayMode mode, int light, int color, int background, int outline) {
            delegate.submitText(pose, x, y, text, shadow, mode, light, color, background, outline);
        }

        @Override
        public void submitTextBackground(PoseStack pose, float x0, float y0, float x1, float y1, int color,
                                         Font.DisplayMode mode, int light) {
            delegate.submitTextBackground(pose, x0, y0, x1, y1, color, mode, light);
        }

        @Override
        public <S> void submitCrumblingOverlay(Model<? super S> model, S state, PoseStack pose, RenderType renderType,
                                               int light, int overlay, int color,
                                               ModelFeatureRenderer.CrumblingOverlay crumbling) {
            delegate.submitCrumblingOverlay(model, state, pose, renderType, light, overlay, color, crumbling);
        }

        @Override
        public void submitFlame(PoseStack pose, EntityRenderState state, Quaternionf rotation) {
            delegate.submitFlame(pose, state, rotation);
        }

        @Override
        public void submitLeash(PoseStack pose, EntityRenderState.LeashState leash) {
            delegate.submitLeash(pose, leash);
        }

        @Override
        public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state, int light) {
            delegate.submitMovingBlock(pose, state, light);
        }

        @Override
        public void submitBlockModel(PoseStack pose, RenderType renderType, List<BlockStateModelPart> parts, int[] tints,
                                     int light, int overlay, int outline) {
            delegate.submitBlockModel(pose, renderType, parts, tints, light, overlay, outline);
        }

        @Override
        public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, int progress, boolean flag) {
            delegate.submitBreakingBlockModel(pose, parts, progress, flag);
        }

        @Override
        public void submitShapeOutline(PoseStack pose, VoxelShape shape, RenderType renderType, int color, float width,
                                       boolean flag) {
            delegate.submitShapeOutline(pose, shape, renderType, color, width, flag);
        }

        @Override
        public void submitCustomGeometry(PoseStack pose, RenderType renderType, CustomGeometryRenderer renderer) {
            delegate.submitCustomGeometry(pose, renderType, renderer);
        }

        @Override
        public void submitQuadParticleGroup(QuadParticleRenderState state) {
            delegate.submitQuadParticleGroup(state);
        }

        @Override
        public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean flag) {
            delegate.submitGizmoPrimitives(group, camera, flag);
        }

        @Override
        public <T extends net.minecraft.client.renderer.feature.submit.SubmitNode> void submitCustom(
                net.fabricmc.fabric.api.client.rendering.v1.SubmitRenderPhase<T> phase, T node) {
            delegate.submitCustom(phase, node);
        }

    }
}
