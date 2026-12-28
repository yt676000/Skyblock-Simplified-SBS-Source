/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.core.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.helper.etherwarp.EtherWarp;
import sbs.modid.client.helper.etherwarp.InstantLanding;

import java.util.LinkedList;
import java.util.List;

/**
 * Instant Teleport Camera (Developer page): a right click with an Aspect puts the first-person camera
 * at the predicted landing at once, instead of when the server's teleport arrives.
 *
 * <p><b>Only the picture.</b> Nothing is sent and nothing is held back: the player, movement, hitbox and
 * crosshair stay where the server has them until its position packet lands. If none comes - no mana, a
 * blocked area - the camera returns after {@link #WAIT_MS}. Developer-only by the maintainer's
 * decision of 2026-12-27, because Hypixel's mod rules do not name it.
 *
 * <p><b>Moving at the same time.</b> The server ignores what the player walks between the click and its
 * packet, so they will stand at the bare landing when it arrives. The camera therefore starts short of the
 * landing by the distance they walk in that time ({@link #delay}, measured on the last hops) and keeps
 * walking: it reaches the landing together with the packet, at walking speed all the way. The blocks at the
 * landing stop it as they would stop the player. What the estimate missed evens out over
 * {@link #SETTLE_MS}.
 *
 * <p>Clicks faster than the ping are predicted one from the other, and each arriving hop settles the
 * oldest, so a chain does not jump back in between. Client thread only.
 */
public final class InstantCamera {

    /** How long a click may go unanswered before the camera goes back. */
    static final long WAIT_MS = 600L;

    /** How long the rest of the walked distance takes to disappear after the landing. */
    static final long SETTLE_MS = 300L;

    /** A gap wider than this is a wrong or refused prediction: cut to the real view, do not fly there. */
    private static final double MAX_SETTLE = 3.0;

    /** Longest wait the camera is held short for; a slower answer is an outlier. */
    private static final double MAX_DELAY_MS = 400.0;

    /**
     * One unanswered click: where the eyes should end up, where they were then, how far short of the goal
     * the camera starts, and when that was.
     */
    private record Hop(Vec3 eye, Vec3 from, Vec3 lead, long clickedAt) {
    }

    /** How far a player standing with their eyes at {@code eye} gets when they walk {@code walked}. */
    interface Walk {
        Vec3 from(Vec3 eye, Vec3 walked);
    }

    private static final InstantCamera INSTANCE = new InstantCamera();

    private final LinkedList<Hop> pending = new LinkedList<>();

    /** The player's own eyes and the camera as of the last frame. */
    private Vec3 lastEye;
    private Vec3 lastShown;

    private Vec3 settleOffset;
    private long settleSince;

    /** Average time from a click to the server's packet in milliseconds; negative before the first one. */
    private double delay = -1;

    InstantCamera() {
    }

    public static InstantCamera getInstance() {
        return INSTANCE;
    }

    public static boolean on() {
        return DevMode.ACTIVE && ConfigManager.getInstance().get().dev.instantCamera;
    }

    /** The player clicked with an Aspect that will teleport. */
    public void onClick() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!on() || player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        // The server has not seen the walk since the last click, so a chain goes on from its bare landing.
        Hop last = expired(now) ? null : pending.peekLast();
        Vec3 start = last != null ? last.eye() : player.getEyePosition(1.0F);
        InstantLanding.Cell cell = EtherWarp.resolveInstant(start, 1.0F);
        if (cell != null) {
            Vec3 perTick = player.position().subtract(player.xo, player.yo, player.zo);
            clicked(new Vec3(cell.x() + 0.5, cell.y() + player.getEyeHeight(), cell.z() + 0.5),
                    lastEye != null ? lastEye : player.getEyePosition(1.0F),
                    perTick.scale(expectedDelay(player) / 50.0), now);
        }
    }

    private double expectedDelay(LocalPlayer player) {
        if (delay >= 0) {
            return delay;
        }
        var info = player.connection.getPlayerInfo(player.getUUID());
        return Math.clamp(info == null ? 0 : info.getLatency(), 0, MAX_DELAY_MS);
    }

    double delay() {
        return delay;
    }

    void clicked(Vec3 eye, Vec3 from, Vec3 lead, long now) {
        pending.addLast(new Hop(eye, from, lead, now));
        settleOffset = null;
    }

    /** The server moved the player: a hop answers the oldest click, anything else voids them all. */
    public void onServerMove(boolean hop) {
        LocalPlayer player = Minecraft.getInstance().player;
        onServerMove(hop, player == null ? null : player.getEyePosition(1.0F), System.currentTimeMillis());
    }

    void onServerMove(boolean hop, Vec3 eye, long now) {
        if (pending.isEmpty()) {
            return;
        }
        if (!hop || eye == null || lastEye == null) {
            pending.clear();
            return;
        }
        double took = Math.min(now - pending.pollFirst().clickedAt(), MAX_DELAY_MS);
        delay = delay < 0 ? took : delay + (took - delay) * 0.3;
        if (pending.isEmpty()) {
            settleOffset = lastShown == null ? null : lastShown.subtract(eye);
            settleSince = now;
        } else {
            // The jump is not walking: the clicks still open are measured from the new spot.
            Vec3 jump = eye.subtract(lastEye);
            pending.replaceAll(open -> new Hop(open.eye(), open.from().add(jump), open.lead(), open.clickedAt()));
        }
        lastEye = eye;
    }

    /** Where the camera belongs this frame, or {@code null} for the player's own {@code eye}. */
    public Vec3 cameraPosition(Vec3 eye) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (!on() || player == null) {
            pending.clear();
            settleOffset = null;
            lastEye = null;
            return null;
        }
        return camera(System.currentTimeMillis(), eye, (at, walked) -> {
            Vec3 feet = at.subtract(0, player.getEyeHeight(), 0);
            return Entity.collideBoundingBox(player, walked,
                    player.getDimensions(player.getPose()).makeBoundingBox(feet), player.level(), List.of());
        });
    }

    Vec3 camera(long now, Vec3 eye, Walk walk) {
        lastEye = eye;
        lastShown = null;
        if (!expired(now)) {
            Hop last = pending.peekLast();
            lastShown = last.eye().add(walk.from(last.eye(), eye.subtract(last.from()).subtract(last.lead())));
        } else if (settleOffset != null) {
            double left = settling(now - settleSince);
            if (left <= 0 || settleOffset.length() > MAX_SETTLE) {
                settleOffset = null;
            } else {
                lastShown = eye.add(settleOffset.scale(left));
            }
        }
        return lastShown;
    }

    /** The landing is through and the camera is only waiting for the player to catch up. */
    public boolean settling() {
        return settleOffset != null;
    }

    /** What is left of the gap: 1 at the landing, 0 at the end, soft at both. */
    static double settling(long elapsedMs) {
        double t = Math.clamp(elapsedMs / (double) SETTLE_MS, 0.0, 1.0);
        return 1.0 - t * t * (3.0 - 2.0 * t);
    }

    /** One unanswered click breaks the chain built on it, so the oldest decides for all. */
    private boolean expired(long now) {
        Hop oldest = pending.peekFirst();
        if (oldest != null && now - oldest.clickedAt() > WAIT_MS) {
            pending.clear();
        }
        return pending.isEmpty();
    }
}
