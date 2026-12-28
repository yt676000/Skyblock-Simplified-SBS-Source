/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.hunting.marsh.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.tick.Island;
import sbs.modid.client.core.util.SeenMemory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Finds the Hideonleafs of Moonglade Marsh the player can see.
 *
 * <p>A Hideonleaf is a shulker without a name and with 1024 health (three of them in one entity
 * capture, 2026-12-28). It carries no nametag, so the Critter Finder cannot see it.
 *
 * <p>Only one the player has a clear line to is reported. Once seen it stays reported for the seconds
 * the player chose, also behind a wall, until it is caught.
 */
public final class HideonleafTracker {

    /** The health all captured ones had; an ordinary shulker has 30. */
    private static final float MAX_HEALTH = 1024f;
    private static final int SCAN_INTERVAL_TICKS = 5;
    /** How far from its middle the sides of a shulker are tried, just inside its shell. */
    private static final double SIDE = 0.45;

    /** One to draw. {@code remembered} means it was in sight a moment ago and is not now. */
    public record Sighting(AABB box, boolean remembered) {
    }

    /** Whether a point can be seen from the player's eye. */
    interface Line {
        boolean clearTo(Vec3 point);
    }

    private static final HideonleafTracker INSTANCE = new HideonleafTracker();

    private final SeenMemory<BlockPos, AABB> seen = new SeenMemory<>();
    private List<Sighting> sightings = List.of();
    private int ticks;

    private HideonleafTracker() {
    }

    public static HideonleafTracker getInstance() {
        return INSTANCE;
    }

    /** What to draw this frame. Never null. */
    public List<Sighting> sightings() {
        return sightings;
    }

    public void onClientTick() {
        SBSConfig.MarshCritterSettings cfg = ConfigManager.getInstance().get().marshCritters;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (!cfg.hideonleaf || player == null || level == null
                || !SkyBlockLocation.onIsland(Island.MOONGLADE_MARSH.displayName)) {
            onWorldChange();
            return;
        }
        if (++ticks < SCAN_INTERVAL_TICKS) {
            return;
        }
        ticks = 0;
        long now = System.currentTimeMillis();
        Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        List<Sighting> out = new ArrayList<>();
        Set<BlockPos> there = new HashSet<>();
        for (Shulker shulker : level.getEntitiesOfClass(Shulker.class,
                player.getBoundingBox().inflate(cfg.hideonleafRange), HideonleafTracker::isHideonleaf)) {
            BlockPos at = shulker.blockPosition().immutable();
            AABB box = shulker.getBoundingBox();
            there.add(at);
            if (visible(box, point -> clear(level, player, eye, point))) {
                seen.see(at, box, now);
                out.add(new Sighting(box, false));
            }
        }
        seen.forgetIf(at -> !there.contains(at) && SeenMemory.nearEnoughToKnow(at, player.position()));
        for (AABB box : seen.outOfSight(now, cfg.hideonleafRememberSeconds * 1000L)) {
            out.add(new Sighting(box, true));
        }
        sightings = List.copyOf(out);
    }

    /** Off the marsh, a new world or the switch: positions of the old place mean nothing. */
    public void onWorldChange() {
        ticks = 0;
        seen.clear();
        sightings = List.of();
    }

    private static boolean isHideonleaf(Shulker shulker) {
        return shulker.isAlive() && isHideonleaf(shulker.hasCustomName(), shulker.getMaxHealth());
    }

    /** Pure. */
    static boolean isHideonleaf(boolean named, float maxHealth) {
        return !named && maxHealth == MAX_HEALTH;
    }

    /** Whether the middle of the box or one of its sides can be seen; leaves often cover part of it. */
    static boolean visible(AABB box, Line line) {
        Vec3 c = box.getCenter();
        return line.clearTo(c)
                || line.clearTo(c.add(0, SIDE, 0)) || line.clearTo(c.add(0, -SIDE, 0))
                || line.clearTo(c.add(SIDE, 0, 0)) || line.clearTo(c.add(-SIDE, 0, 0))
                || line.clearTo(c.add(0, 0, SIDE)) || line.clearTo(c.add(0, 0, -SIDE));
    }

    static boolean clear(ClientLevel level, LocalPlayer player, Vec3 eye, Vec3 target) {
        return level.clip(new ClipContext(eye, target, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                player)).getType() != HitResult.Type.BLOCK;
    }
}
