/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.etherwarp;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.dev.DevMode;
import sbs.modid.client.core.dev.InstantCamera;

/**
 * Smooth Teleport: after an Instant Transmission the first-person camera glides from the old spot to
 * the new one instead of jumping.
 *
 * <p><b>Only the picture.</b> The server moves the player and the client accepts that at once, as
 * always; the player entity, its packets, movement and what the crosshair hits are untouched. The
 * camera alone is held back by an offset that shrinks to nothing.
 *
 * <p><b>Never a view from somewhere new.</b> The held-back camera is clipped against blocks from the
 * player's real eyes, so it can neither sit inside a wall nor look past one - Hypixel's rules forbid a
 * changed perspective that shows more than the player would see.
 *
 * <p>A teleport counts only when it follows a click with an Aspect within {@link #CLICK_WINDOW_MS} and
 * is no longer than the item's reach. Warps, island changes and server corrections therefore still
 * jump, and so does an Ether Warp, whose distance would make the glide a flight.
 */
public final class TeleportGlide {

    public static final int MIN_MS = 50;
    public static final int MAX_MS = 300;

    /** A teleport later than this after the click was not caused by it. */
    private static final long CLICK_WINDOW_MS = 1500L;

    /** Slack on the reach: the landing is centred in its block and the player may have moved on. */
    private static final double RANGE_SLACK = 2.5;

    /** Shorter moves are corrections, not teleports. */
    private static final double MIN_DISTANCE = 1.0;

    /** Kept between the camera and a block it was clipped at. */
    private static final double WALL_GAP = 0.2;

    // Client thread only, all of it: clicks, handled packets and the camera run there.
    private static long clickAt;
    private static int clickRange;
    private static InstantLanding.Cell predicted;
    private static Vec3 before;
    private static Vec3 offset = Vec3.ZERO;
    private static long startedAt;
    private static boolean gliding;

    private TeleportGlide() {
    }

    private static SBSConfig.EtherWarpSettings cfg() {
        return ConfigManager.getInstance().get().etherWarp;
    }

    /** The player right-clicked with whatever is in {@code hand}. */
    public static void onUseItem(Player player, InteractionHand hand) {
        SBSConfig.EtherWarpSettings cfg = cfg();
        if (!cfg.smoothTeleport && !cfg.landingPreview && !InstantCamera.on()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        int range = EtherWarp.instantRange(stack);
        if (range <= 0 || player.isShiftKeyDown() && EtherWarp.isCapable(stack)) {
            return;
        }
        clickAt = System.currentTimeMillis();
        clickRange = range;
        if (hand == InteractionHand.MAIN_HAND) {
            InstantCamera.getInstance().onClick();
        }
        // DEV-ONLY: logs the predicted landing beside the real one, to verify InstantLanding
        predicted = DevMode.ACTIVE ? EtherWarp.resolveInstant(1.0F) : null;
    }

    /** Before the client applies a position packet. */
    public static void beforeMove() {
        LocalPlayer player = Minecraft.getInstance().player;
        before = player != null && clickAt != 0
                && System.currentTimeMillis() - clickAt <= CLICK_WINDOW_MS ? player.position() : null;
    }

    /** After the client applied it: the player is at the new spot. */
    public static void afterMove() {
        LocalPlayer player = Minecraft.getInstance().player;
        Vec3 from = before;
        before = null;
        if (from == null || player == null) {
            InstantCamera.getInstance().onServerMove(false);
            return;
        }
        Vec3 now = player.position();
        Vec3 jump = from.subtract(now);
        boolean hop = isHop(jump.length(), clickRange);
        InstantCamera.getInstance().onServerMove(hop);
        if (!hop) {
            gliding = false;
            return;
        }
        if (predicted != null) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Instant] range {} predicted {} landed {}",
                    clickRange, predicted, now);
            predicted = null;
        }
        if (cfg().smoothTeleport && !InstantCamera.on()) {
            long time = System.currentTimeMillis();
            // A second hop during a glide starts from where the camera is, not from where it was going.
            offset = currentOffset(time).add(jump);
            startedAt = time;
            gliding = true;
        }
    }

    static boolean isHop(double distance, int range) {
        return distance >= MIN_DISTANCE && distance <= range + RANGE_SLACK;
    }

    /** How much of the offset is left, 1 at the start and 0 at the end, slowing down on arrival. */
    static double remaining(long elapsedMs, int durationMs) {
        if (elapsedMs >= durationMs) {
            return 0.0;
        }
        double left = 1.0 - Math.max(0L, elapsedMs) / (double) durationMs;
        return left * left * left;
    }

    private static Vec3 currentOffset(long now) {
        if (!gliding) {
            return Vec3.ZERO;
        }
        int duration = Math.max(MIN_MS, Math.min(MAX_MS, cfg().glideMs));
        return offset.scale(remaining(now - startedAt, duration));
    }

    /** Where the first-person camera belongs this frame, or {@code null} to leave it alone. */
    public static Vec3 cameraPosition(Vec3 eye) {
        InstantCamera instant = InstantCamera.getInstance();
        Vec3 ahead = instant.cameraPosition(eye);
        if (ahead != null) {
            return instant.settling() ? clipped(eye, ahead) : ahead;
        }
        if (!gliding) {
            return null;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 left = currentOffset(System.currentTimeMillis());
        if (minecraft.level == null || minecraft.player == null || !cfg().smoothTeleport || left.lengthSqr() < 1.0E-4) {
            gliding = false;
            return null;
        }
        return clipped(eye, eye.add(left));
    }

    /** {@code wanted}, or the last free spot on the way there from the player's own eyes. */
    private static Vec3 clipped(Vec3 eye, Vec3 wanted) {
        Minecraft minecraft = Minecraft.getInstance();
        Level level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return null;
        }
        BlockHitResult hit = level.clip(new ClipContext(eye, wanted,
                ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, minecraft.player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return wanted;
        }
        double free = eye.distanceTo(hit.getLocation()) - WALL_GAP;
        return free <= 0 ? null : eye.add(wanted.subtract(eye).normalize().scale(free));
    }
}
