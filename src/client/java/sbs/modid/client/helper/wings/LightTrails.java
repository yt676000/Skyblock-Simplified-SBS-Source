/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;

/**
 * The light trail behind your own player, and behind the model in the wardrobe. Nobody else has one, because the choice
 * exists only on this computer. It is drawn from places your player really was; it says nothing about anyone else.
 *
 * <p>The one in the world is no layer of the player: it stays where it was made, and it is there in first person too, where
 * the game does not draw your player. Terrain and entities hide it. Render thread only.
 */
public final class LightTrails {

    private static final LightTrail OWN = new LightTrail();
    /** On the model's own axes: it walks on the spot, so its trail moves away from it instead. */
    private static final LightTrail MODEL = new LightTrail();
    private static final float WALK_BLOCKS = 4.3f;
    private static final float SPRINT_BLOCKS = 5.6f;
    private static final float SECONDS_PER_LOOP = 3;
    private static final int[] COLORS = new int[WingPalette.MAX_CUSTOM_COLORS];
    /** From the trail's axes (x sideways, y up, z to the front, blocks) to the wearer's (x, y front, z up, pixels). */
    private static final Matrix4f WEARER_FROM_MODEL = new Matrix4f(16, 0, 0, 0, 0, 0, 16, 0, 0, 16, 0, 0, 0, 0, 0, 1);

    /** The world {@link #OWN} belongs to. */
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);
    private static double modelWay;
    private static long lastModel;
    private static float chroma;
    private static long lastChroma;

    private LightTrails() {
    }

    private static TrailSettings settings() {
        return ConfigManager.getInstance().get().wardrobe.trail;
    }

    /** Whether the light trail is switched on. */
    public static boolean enabled() {
        return settings().enabled;
    }

    /** Runs once per frame, after the entities; the origin of {@code pose} is the camera, its axes are the world's. */
    public static void submitWorld(PoseStack pose, CameraRenderState camera, SubmitNodeCollector collector) {
        TrailSettings settings = settings();
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!settings.enabled || player == null || minecraft.level == null) {
            OWN.clear();
            return;
        }
        if (level.get() != minecraft.level) {
            level = new WeakReference<>(minecraft.level);
            OWN.clear();
        }
        long nanos = System.nanoTime();
        double now = nanos / 1e9;
        if (player.isInvisible() || player.isSpectator()) {
            OWN.rest(now, settings.seconds());
        } else {
            float partialTick = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
            Vec3 at = player.getPosition(partialTick);
            OWN.move(at.x, at.y, at.z, Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot), now, settings.seconds());
        }
        if (OWN.count() < 2 || minecraft.options.getCameraType().isFirstPerson() && !settings.firstPerson) {
            return;
        }
        TrailRenderer.Look look = look(settings, nanos, 255);
        Vec3 eye = camera.pos;
        collector.submitCustomGeometry(pose, RenderTypes.eyes(WingLayer.TEXTURE), (at, out) ->
                TrailRenderer.draw(OWN, look, eye.x, eye.y, eye.z, new Matrix4f(at.pose()), at, false, out));
    }

    /** Moves the trail of the wardrobe's model on. */
    static void moveModel(WingAnimator.Input input, long nanos) {
        float seconds = lastModel == 0 ? 0 : Math.clamp((nanos - lastModel) / 1e9f, 0, 0.1f);
        lastModel = nanos;
        modelWay += seconds * input.walkSpeed() * (input.sprinting() ? SPRINT_BLOCKS : WALK_BLOCKS);
        MODEL.move(0, 0, modelWay, 0, nanos / 1e9, settings().seconds());
    }

    /** @param pose the model's, before that of its body */
    static void submitModel(PoseStack pose, SubmitNodeCollector collector) {
        if (MODEL.count() < 2) {
            return;
        }
        TrailRenderer.Look look = look(settings(), System.nanoTime(), 255);
        collector.submitCustomGeometry(pose, RenderTypes.eyes(WingLayer.TEXTURE), (at, out) ->
                TrailRenderer.draw(MODEL, look, 0, 0, modelWay, modelSpace(at), at, true, out));
    }

    static Matrix4f modelSpace(PoseStack.Pose pose) {
        return WingRenderer.wearerSpace(new Matrix4f(), pose).mul(WEARER_FROM_MODEL);
    }

    private static TrailRenderer.Look look(TrailSettings settings, long nanos, int alpha) {
        SBSConfig.WardrobeSettings wardrobe = ConfigManager.getInstance().get().wardrobe;
        float seconds = lastChroma == 0 ? 0 : Math.clamp((nanos - lastChroma) / 1e9f, 0, 0.1f);
        lastChroma = nanos;
        chroma = (chroma + (settings.reversed ? -seconds : seconds) / SECONDS_PER_LOOP * settings.chromaSpeedPercent / 100f) % 1;
        int count = settings.palette().fill(settings, COLORS);
        return new TrailRenderer.Look(settings, COLORS, count, ColorSync.chroma(wardrobe, chroma, nanos), nanos / 1e9, alpha);
    }
}
