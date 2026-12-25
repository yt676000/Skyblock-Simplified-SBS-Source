/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.framewarp;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDL_Event;
import org.lwjgl.sdl.SDL_MouseMotionEvent;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;

/**
 * Frame Warp - experimental, stage 1 (camera rotation only). Offered on the Performance page,
 * default off.
 *
 * <p>The world image of a frame is rendered with the camera angle fixed when the frame was
 * extracted. Mouse movement that arrives while the CPU is still building that frame only reaches
 * the screen one frame later. Just before the held item and the GUI are drawn, this polls the
 * window once more, takes the cursor movement that has not been applied to the player yet, and
 * re-aims the finished world image by that angle in a single full-screen pass. Hand, crosshair and
 * HUD are drawn afterwards and stay where they are.
 *
 * <p>Nothing here changes the player's rotation: the pending movement is still applied by vanilla
 * on the next frame exactly as before, so the warp is purely what the player sees and gives no
 * gameplay advantage (AGENTS.md, "The mod never plays the game for the player").
 *
 * <p>Gated on {@code dev.frameWarp} (the field kept its old section so saved settings carry over);
 * off costs one boolean check per
 * frame. On: one texture copy and one full-screen draw per frame, no allocation after the first
 * frame at a given size.
 *
 * <p>Known stage-1 limits: no overscan (the image edge is stretched while turning), entity glow
 * outlines are composited after the warp and so do not move with it, smooth camera and spyglass
 * are skipped.
 */
public final class FrameWarp {

    private static final Identifier SHADER =
            Identifier.fromNamespaceAndPath(SkyblockSimplifiedSBS.MOD_ID, "core/frame_warp");

    private static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(SkyblockSimplifiedSBS.MOD_ID, "pipeline/frame_warp"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(SHADER)
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("FrameWarpInfo", UniformType.UNIFORM_BUFFER)
                    .build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();

    /** 4 x vec4 in std140. */
    private static final int UBO_SIZE = 64;
    /** Below this (degrees) the warp is skipped - nothing visible would change. */
    private static final double MIN_ANGLE = 1.0e-3;
    /** One frame never warps further than this; a larger jump is a teleport or a lost focus. */
    private static final double MAX_ANGLE = 30.0;

    private static TextureTarget copy;
    private static MappableRingBuffer ubo;
    private static boolean failed;

    // Reused every frame: no allocation on the render path.
    private static final Matrix3f OLD_INV = new Matrix3f();
    private static final Matrix3f NEW = new Matrix3f();

    /** Last warp angle in degrees, for the developer readout (yaw, pitch). */
    public static volatile float lastYaw;
    public static volatile float lastPitch;

    private FrameWarp() {
    }

    public static boolean enabled() {
        return ConfigManager.getInstance().get().dev.frameWarp;
    }

    /**
     * Called from {@code GameRenderer.renderLevel} after the world and before the held item.
     * Render thread only.
     */
    public static void apply(Minecraft mc, RenderTarget main, CameraRenderState camera) {
        if (failed || !enabled()) {
            return;
        }
        if (mc.player == null || mc.gui.screen() != null || !mc.isWindowActive()
                || !mc.options.getCameraType().isFirstPerson() || mc.options.smoothCamera
                || mc.player.isScoping()) {
            return;
        }
        if (!mc.mouseHandler.isMouseGrabbed()) {
            return;
        }
        try {
            warp(mc, main, camera);
        } catch (RuntimeException e) {
            // A prototype must never take the game down: switch off for this session and say why.
            failed = true;
            SkyblockSimplifiedSBS.LOGGER.error("[SBS][FrameWarp] Disabled for this session after an error", e);
        }
    }

    private static void warp(Minecraft mc, RenderTarget main, CameraRenderState camera) {
        // Look at input that arrived while this frame was being built without taking it: the motion
        // events stay queued, vanilla applies them on the next frame, and their sum is exactly what
        // that frame will turn by. Reading them out here would move the player.
        SDLEvents.SDL_PumpEvents();
        int queued = SDLEvents.SDL_PeepEvents(MOTION, SDLEvents.SDL_PEEKEVENT,
                SDLEvents.SDL_EVENT_MOUSE_MOTION, SDLEvents.SDL_EVENT_MOUSE_MOTION);
        double dxPixels = 0;
        double dyPixels = 0;
        for (int i = 0; i < queued; i++) {
            long event = MOTION.address(i);
            dxPixels += SDL_MouseMotionEvent.nxrel(event);
            dyPixels += SDL_MouseMotionEvent.nyrel(event);
        }

        // Same scaling as MouseHandler.turnPlayer + Entity.turn (0.15 degrees per unit).
        double ss = mc.options.sensitivity().get() * 0.6 + 0.2;
        double sens = ss * ss * ss * 8.0;
        double yaw = dxPixels * sens * 0.15;
        double pitch = dyPixels * sens * 0.15;
        if (mc.options.invertMouseX().get()) {
            yaw = -yaw;
        }
        if (mc.options.invertMouseY().get()) {
            pitch = -pitch;
        }
        float oldPitch = camera.xRot;
        float newPitch = (float) Math.max(-90.0, Math.min(90.0, oldPitch + pitch));
        pitch = newPitch - oldPitch;
        lastYaw = (float) yaw;
        lastPitch = (float) pitch;
        if ((Math.abs(yaw) < MIN_ANGLE && Math.abs(pitch) < MIN_ANGLE)
                || Math.abs(yaw) > MAX_ANGLE || Math.abs(pitch) > MAX_ANGLE) {
            return;
        }

        // Camera orientation is RotY(pi - yRot) * RotX(-xRot); pi cancels in old^-1 * new.
        float oldYawRad = (float) Math.toRadians(camera.yRot);
        float newYawRad = (float) Math.toRadians(camera.yRot + yaw);
        OLD_INV.rotationYXZ(-oldYawRad, (float) -Math.toRadians(oldPitch), 0f).transpose();
        NEW.rotationYXZ(-newYawRad, (float) -Math.toRadians(newPitch), 0f);
        OLD_INV.mul(NEW); // new-camera ray -> old-camera ray

        Matrix4f proj = camera.projectionMatrix;
        float tanX = 1.0f / proj.m00();
        float tanY = 1.0f / proj.m11();

        ensureResources(main);
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        GpuTexture src = main.getColorTexture();
        encoder.copyTextureToTexture(src, copy.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);

        try (GpuBufferSlice.MappedView view = ubo.currentBuffer().map(false, true)) {
            Std140Builder.intoBuffer(view.data())
                    .putVec4(tanX, tanY, 0f, 0f)
                    .putVec4(OLD_INV.m00(), OLD_INV.m01(), OLD_INV.m02(), 0f)
                    .putVec4(OLD_INV.m10(), OLD_INV.m11(), OLD_INV.m12(), 0f)
                    .putVec4(OLD_INV.m20(), OLD_INV.m21(), OLD_INV.m22(), 0f);
        }

        try (RenderPass pass = encoder.createRenderPass(() -> "SBS Frame Warp", main.getColorTextureView(),
                Optional.empty(), null, OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("FrameWarpInfo", ubo.currentBuffer());
            pass.setUniform("InSampler", copy.getColorTextureView(),
                    RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.draw(3, 1, 0, 0);
        }
        ubo.rotate();
    }

    /** Room for one frame of motion events, even from an 8 kHz mouse at 40 FPS. Never freed. */
    private static final SDL_Event.Buffer MOTION = SDL_Event.calloc(256);

    private static void ensureResources(RenderTarget main) {
        if (ubo == null) {
            ubo = new MappableRingBuffer(() -> "SBS Frame Warp Info",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, UBO_SIZE);
        }
        GpuFormat format = main.getColorTexture().getFormat();
        if (copy == null) {
            copy = new TextureTarget("SBS Frame Warp Copy", main.width, main.height, format, null);
        } else if (copy.width != main.width || copy.height != main.height) {
            copy.resize(main.width, main.height);
        }
    }

    /** Re-arms after an error once the developer toggles the setting again. */
    public static void resetFailure() {
        failed = false;
    }
}
