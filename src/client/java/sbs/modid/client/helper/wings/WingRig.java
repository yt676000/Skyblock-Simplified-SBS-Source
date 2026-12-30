/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import sbs.modid.client.core.config.SBSConfig;

/**
 * Everything needed to draw one wearer's wings in the current frame: the pose of the blades and the
 * resolved colours. Reused every frame, so drawing allocates nothing. The particles around the wearer belong to it too. Render thread only.
 *
 * <p>There is one per place wings are worn, not one per render state: the same player is drawn in the
 * world and in the inventory in one frame, and both must show the same movement.
 */
public final class WingRig {

    /** After a longer pause (first person, menu closed) the old particles are gone. */
    private static final float PARTICLE_PAUSE = 0.5f;
    private static final float WALK_BLOCKS = 4.3f;
    private static final float SPRINT_BLOCKS = 5.6f;
    /** Few and slow, so that the glyphs do not hide what is in front of the wearer. */
    private static final float GLYPHS_PER_SECOND = 9;
    /** The texture of the layer they come off: the loose pages, without the binding, the stones and the book on the back. */
    private static final String PAGES = "wardrobe/pages";

    final WingAnimator animator = new WingAnimator();
    private long lastUpdate;
    private double lastX;
    private double lastY;
    private double lastZ;
    // Scratch objects, render thread only.
    private static final Matrix4f PLACE = new Matrix4f();
    private static final Vector3f POINT = new Vector3f();

    /** Whether the model in the wardrobe leaves its light trail; the one in the world is not drawn with the player. */
    boolean trail;
    /** The same for its footprints. */
    boolean footprints;
    /** The wings to draw, or {@code null} for none. */
    WingStyle style;
    WingSettings settings;
    /** See {@link WingRenderer#mounted}. */
    float back;
    final WornPieces pieces = new WornPieces();
    final BodyParticles particles = new BodyParticles();
    final int[] auraColors = new int[WingPalette.MAX_CUSTOM_COLORS];
    int auraColorCount = 1;
    /** 0..1, how far the aura's colours have run. */
    float auraChroma;

    final float[] sweep = new float[WingMesh.BLADES_PER_SIDE];
    final float[] angle = new float[WingMesh.BLADES_PER_SIDE];
    final int[] colors = new int[WingPalette.MAX_CUSTOM_COLORS];
    int colorCount;
    final int[] coreColors = new int[1];
    boolean coreFollowsPalette;
    float chroma;
    float light;
    float size;

    /**
     * Moves everything on to {@code nowNanos} and takes over the settings.
     *
     * @param style where the wearer has wings, else {@code null}
     * @param back  see {@link WingRenderer#mounted}
     * @param backFree whether the back has room for something, which an elytra takes
     * @param aura  {@code null} for none
     * @param state the wearer's
     * @param real  whether the state's position is real; the menu models walk on the spot
     */
    public void update(WingAnimator.Input input, WingStyle style, SBSConfig.WardrobeSettings wardrobe, boolean backFree, float back, AuraSettings aura,
                       AvatarRenderState state, boolean real, long nowNanos) {
        float seconds = lastUpdate == 0 ? 0 : (nowNanos - lastUpdate) / 1_000_000_000f;
        lastUpdate = nowNanos;
        this.style = style;
        WingSettings settings = wardrobe.wings;
        this.settings = settings;
        this.back = back;
        animator.update(input, settings, seconds);
        for (int i = 0; i < WingMesh.BLADES_PER_SIDE; i++) {
            sweep[i] = (float) Math.toRadians(animator.sweepDegrees(i, settings));
            angle[i] = (float) Math.toRadians(animator.angleDegrees(i, settings));
        }
        chroma = ColorSync.chroma(wardrobe, animator.chroma(), nowNanos);
        light = Math.clamp(animator.light(settings), 0, 1);
        size = settings.sizePercent / 100f;
        colorCount = settings.palette().fill(settings, colors);
        coreFollowsPalette = settings.coreFollowsPalette;
        coreColors[0] = settings.coreColor;
        pieces.update(input, style, wardrobe, backFree, back, -state.xRot, seconds);
        pieces.syncColors(wardrobe, nowNanos);
        updateParticles(input, aura, state, real, seconds);
    }

    private void updateParticles(WingAnimator.Input input, AuraSettings aura, AvatarRenderState state, boolean real,
                                 float seconds) {
        if (seconds > PARTICLE_PAUSE) {
            particles.clear();
        }
        float dt = Math.min(seconds, 0.1f);
        particles.face(state.bodyRot);
        if (real) {
            particles.step(dt, (float) (state.x - lastX) * BodyParticles.PIXELS_PER_BLOCK,
                    (float) (state.y - lastY) * BodyParticles.PIXELS_PER_BLOCK,
                    (float) (state.z - lastZ) * BodyParticles.PIXELS_PER_BLOCK);
            lastX = state.x;
            lastY = state.y;
            lastZ = state.z;
        } else {
            float forward = input.walkSpeed() * (input.sprinting() ? SPRINT_BLOCKS : WALK_BLOCKS)
                    * BodyParticles.PIXELS_PER_BLOCK * dt;
            double yaw = Math.toRadians(state.bodyRot);
            particles.step(dt, (float) -Math.sin(yaw) * forward, 0, (float) Math.cos(yaw) * forward);
        }
        if (aura != null) {
            auraColorCount = aura.palette().fill(aura, auraColors);
            auraChroma = (auraChroma + (aura.reversed ? -dt : dt) / 3 * aura.chromaSpeedPercent / 100f) % 1;
            particles.feedAura(aura, auraColorCount, dt);
        }
        if (style != null && style.shedsParticles() && settings.showParticles) {
            // Flames always burn and glyphs always rise; ice breaks off with the movement.
            float busy = Math.max(Math.clamp(input.walkSpeed(), 0, 1), input.onGround() ? 0 : 0.8f);
            float perSecond = switch (style.shed) {
                case FLAMES -> 26;
                case GLYPHS -> GLYPHS_PER_SECOND;
                default -> 9 + 26 * busy;
            };
            for (int due = particles.dueFromWings(perSecond * settings.particlePercent / 100f, dt); due > 0; due--) {
                if (style.shed == WingStyle.Shed.GLYPHS) {
                    shedGlyph(pieces.piece(null));
                } else {
                    shedOne();
                }
            }
        }
    }

    /** One glyph off a random place of the pages, in one of the colours of the ink. */
    private void shedGlyph(WornPiece book) {
        BakedModel.Layer pages = pages(book.rig.model);
        if (pages == null) {
            return;
        }
        float[] points = book.rig.points;
        int at = pages.corners[particles.random(pages.corners.length)] * 3;
        boolean left = particles.random(2) == 0;
        POINT.set(left ? -points[at] : points[at], points[at + 1], points[at + 2]);
        book.mounted(PLACE.identity()).transformPosition(POINT);
        int[] ink = left ? book.colorsLeft : book.colors;
        int inks = left ? book.colorCountLeft : book.colorCount;
        particles.shed(style.shed, POINT, settings.originalColors,
                WingPalette.sample(ink, inks, particles.random(0f, 1f) - book.chroma, 0.55f, 1));
    }

    private static BakedModel.Layer pages(BakedModel model) {
        for (BakedModel.Layer layer : model.head.layers) {
            if (PAGES.equals(layer.texture)) {
                return layer;
            }
        }
        return null;
    }

    private void shedOne() {
        FeatherWings feathers = style.feathers();
        FeatherWings.Piece feather = feathers.tips.get(particles.random(feathers.tips.size()));
        FeatherWings.shoulder(PLACE, particles.random(2) == 0 ? -1 : 1, animator);
        FeatherWings.place(PLACE, feather, animator, settings)
                .transformPosition(feather.tip() * particles.random(0.45f, 1), -0.8f, 0, POINT);
        WingRenderer.mounted(PLACE.identity(), style, back, size, settings).transformPosition(POINT);
        boolean painted = settings.originalColors;
        int color = painted ? style.shed == WingStyle.Shed.FLAMES ? 0xFFFFFF : 0xD2EEFF
                : WingPalette.sample(colors, colorCount, particles.random(0f, 1f) - chroma, 0.8f, 1);
        particles.shed(style.shed, POINT, painted, color);
    }
}
