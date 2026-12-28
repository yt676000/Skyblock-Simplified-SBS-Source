/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;

/**
 * How far your own player leans into its movement in {@link HoverMode}. It has weight: it leans further while it speeds up,
 * swings once to the other side when it stops, and then stands straight again.
 *
 * <p>The lean belongs to the world and not to the body, so turning around while moving does not swing it about. Like
 * hover mode it only says how the model is drawn. Render thread only.
 */
public final class HoverLean {

    /** Degrees at a high speed; at a normal one it is a little less. */
    private static final float WALK = 18;
    private static final float SPRINT = 29;
    /** Blocks per tick at which half of that is reached. */
    private static final float HALF_SPEED = 0.05f;
    /** Blocks per tick no player moves at: that was a teleport. */
    private static final float TELEPORT = 4;
    /** How strongly it leans against a change of speed, and how many seconds it takes to get used to the new one. */
    private static final float WEIGHT = 1.1f;
    private static final float SETTLE_SECONDS = 0.3f;
    private static final float MOST = 40;
    private static final float STIFFNESS = 10;
    /** Longer than it takes to settle, so a player that was out of view does not come back with an old lean. */
    private static final float MAX_STEP = 2;
    /** Blocks above the feet it turns around, the middle of the body. */
    private static final float PIVOT = 0.9f;

    /** On each render state of a player: its lean. */
    public interface Wearer {
        /** @param forward degrees towards where the body faces @param right degrees towards its right hand */
        void sbs$setLean(float forward, float right);

        float sbs$leanForward();

        float sbs$leanRight();
    }

    /** Render thread only. */
    private static final Quaternionf TURN = new Quaternionf();

    private final Hinge x = new Hinge(STIFFNESS);
    private final Hinge z = new Hinge(STIFFNESS);
    private float usedToX;
    private float usedToZ;
    private float rest;
    private long last;

    /** @param speedX blocks per tick the player really moved, eastwards @param speedZ southwards */
    void advance(double speedX, double speedZ, boolean sprinting, long nowNanos) {
        rest += last == 0 ? 0 : Math.clamp((nowNanos - last) / 1_000_000_000f, 0, MAX_STEP);
        last = nowNanos;
        float speed = (float) Math.sqrt(speedX * speedX + speedZ * speedZ);
        float perSpeed = speed > TELEPORT ? 0 : (sprinting ? SPRINT : WALK) / (speed + HALF_SPEED);
        float goalX = (float) speedX * perSpeed;
        float goalZ = (float) speedZ * perSpeed;
        for (; rest >= Hinge.STEP; rest -= Hinge.STEP) {
            usedToX += (goalX - usedToX) * Hinge.STEP / SETTLE_SECONDS;
            usedToZ += (goalZ - usedToZ) * Hinge.STEP / SETTLE_SECONDS;
            float toX = goalX + WEIGHT * (goalX - usedToX);
            float toZ = goalZ + WEIGHT * (goalZ - usedToZ);
            float shorten = Math.min(1, MOST / Math.max(MOST, (float) Math.sqrt(toX * toX + toZ * toZ)));
            x.step(toX * shorten);
            z.step(toZ * shorten);
        }
    }

    /** Degrees towards where a body with this yaw faces. */
    float forward(float bodyYaw) {
        double yaw = Math.toRadians(bodyYaw);
        return (float) (z.value() * Math.cos(yaw) - x.value() * Math.sin(yaw));
    }

    /** Degrees towards the right hand of a body with this yaw. */
    float right(float bodyYaw) {
        double yaw = Math.toRadians(bodyYaw);
        return (float) (-x.value() * Math.cos(yaw) - z.value() * Math.sin(yaw));
    }

    /** Leans a model that stands on the origin, faces north and has not been turned upside down yet. */
    public static void apply(PoseStack pose, float forward, float right) {
        float angle = (float) Math.sqrt(forward * forward + right * right);
        if (angle < 0.01f) {
            return;
        }
        TURN.rotationAxis((float) Math.toRadians(angle), -forward / angle, 0, -right / angle);
        pose.rotateAround(TURN, 0, PIVOT, 0);
    }
}
