/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import java.util.ArrayList;
import java.util.List;

import sbs.modid.client.skills.fishing.model.RadarRay;

/**
 * The radar readings of the current search and what they add up to.
 *
 * <p>Each use adds a ray; the rays are solved with {@link RayIntersect}. When all of them do not agree -
 * the nearest hotspot can change between two uses if the player walked far, or one despawned - the
 * newest two are tried alone, then only the newest is kept. So a stale reading costs one extra use,
 * never a marker in the wrong place.
 *
 * <p>The search ends when a real {@code HOTSPOT} label shows up where the rays point (the known-hotspot
 * marker takes over), when its newest reading is older than {@link #RAY_MAX_AGE_MS}, or on
 * {@link #reset}.
 *
 * <p>Pure state, no game access; the caller passes the clock.
 */
public final class RadarTarget {

    /** Most rays kept; older ones are dropped first. */
    static final int MAX_RAYS = 4;

    /** A reading older than this no longer describes the same hotspot (ms). */
    static final long RAY_MAX_AGE_MS = 3 * 60_000L;

    /** A {@code HOTSPOT} label this close to the fix confirms it (blocks). */
    static final double CONFIRM_RADIUS = 20.0;

    /** A label within this angle in front of a lone ray is the hotspot it points at (degrees). */
    static final double CONFIRM_ANGLE_DEG = 10.0;

    /** Where the search stands, for the display. */
    public enum Status {
        /** No search. */
        IDLE,
        /** One ray: draw it, ask for a second use from elsewhere. */
        ONE_RAY,
        /** Rays too close to parallel (or crossing too far out): ask to move further sideways. */
        MOVE_SIDEWAYS,
        /** A point. */
        LOCATED
    }

    private final List<RadarRay> rays = new ArrayList<>();
    private Status status = Status.IDLE;
    private RayIntersect.Fix fix;
    private int revision;

    public Status status() {
        return status;
    }

    /** The current point, or {@code null} unless {@link Status#LOCATED}. */
    public RayIntersect.Fix fix() {
        return status == Status.LOCATED ? fix : null;
    }

    /** The newest ray, or {@code null}. */
    public RadarRay latest() {
        return rays.isEmpty() ? null : rays.get(rays.size() - 1);
    }

    /** The rays in use, oldest first. */
    public List<RadarRay> rays() {
        return List.copyOf(rays);
    }

    /** Bumped on every change, so the caller republishes only then. */
    public int revision() {
        return revision;
    }

    /** One new reading. */
    public void onRay(RadarRay ray, long now) {
        rays.removeIf(r -> now - r.at() > RAY_MAX_AGE_MS);
        rays.add(ray);
        while (rays.size() > MAX_RAYS) {
            rays.remove(0);
        }
        solve();
        revision++;
    }

    private void solve() {
        RayIntersect.Fix all = RayIntersect.solve(rays);
        if (all.ok()) {
            set(Status.LOCATED, all);
            return;
        }
        if (all.kind() == RayIntersect.Kind.ONE_RAY) {
            set(Status.ONE_RAY, null);
            return;
        }
        if (all.kind() == RayIntersect.Kind.PARALLEL || all.kind() == RayIntersect.Kind.TOO_FAR) {
            // Agreeing but not far enough apart: keep them all, the next use from elsewhere helps.
            set(Status.MOVE_SIDEWAYS, all);
            return;
        }
        // BEHIND or INCONSISTENT: an old reading points somewhere else.
        if (rays.size() > 2) {
            List<RadarRay> newest = new ArrayList<>(rays.subList(rays.size() - 2, rays.size()));
            RayIntersect.Fix two = RayIntersect.solve(newest);
            if (two.ok()) {
                rays.clear();
                rays.addAll(newest);
                set(Status.LOCATED, two);
                return;
            }
        }
        RadarRay newest = rays.get(rays.size() - 1);
        rays.clear();
        rays.add(newest);
        set(Status.ONE_RAY, null);
    }

    private void set(Status next, RayIntersect.Fix nextFix) {
        status = next;
        fix = nextFix;
    }

    /**
     * A {@code HOTSPOT} label at {@code (x, z)}. Ends the search when it is the one the rays lead to.
     *
     * @return true when the search ended
     */
    public boolean onHotspotSeen(double x, double z) {
        boolean explained = switch (status) {
            case LOCATED -> Math.hypot(x - fix.x(), z - fix.z()) <= CONFIRM_RADIUS;
            case ONE_RAY, MOVE_SIDEWAYS -> {
                RadarRay ray = latest();
                yield ray != null && ray.along(x, z) > 0 && ray.angleTo(x, z) <= CONFIRM_ANGLE_DEG;
            }
            case IDLE -> false;
        };
        if (explained) {
            reset();
        }
        return explained;
    }

    /**
     * Drops readings older than {@link #RAY_MAX_AGE_MS}; with none left the search is over.
     *
     * @return true when something changed
     */
    public boolean expire(long now) {
        if (status == Status.IDLE) {
            return false;
        }
        int before = rays.size();
        rays.removeIf(r -> now - r.at() > RAY_MAX_AGE_MS);
        if (rays.size() != before) {
            if (rays.isEmpty()) {
                reset();
            } else {
                solve();
                revision++;
            }
            return true;
        }
        return false;
    }

    public void reset() {
        boolean changed = status != Status.IDLE || !rays.isEmpty();
        rays.clear();
        status = Status.IDLE;
        fix = null;
        if (changed) {
            revision++;
        }
    }
}
