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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.tick.Island;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the Invisibugs close to the player from the crit particles they fly in circles with, the only
 * thing of them the game shows. The invisible entity itself is not used.
 *
 * <p>Only within 5 to 10 blocks, with a clear line of sight, and nothing is remembered: decided by the
 * maintainer, because the server rules do not say whether marking a nearly invisible mob is fine.
 */
public final class InvisibugTracker {

    public static final int MIN_RANGE = 5;
    public static final int MAX_RANGE = 10;
    /** The bug flies 0.8 below its particles. */
    private static final double BELOW = 0.9;
    private static final double ABOVE = 0.2;
    private static final double HALF_WIDTH = 0.6;

    /** Read once per particle packet, so the cost while the feature is off is a static boolean read. */
    public static volatile boolean LISTENING;

    private static final InvisibugTracker INSTANCE = new InvisibugTracker();

    private final CritCircles circles = new CritCircles();
    private List<AABB> sightings = List.of();

    private InvisibugTracker() {
    }

    public static InvisibugTracker getInstance() {
        return INSTANCE;
    }

    /** What to draw this frame. Never null. */
    public List<AABB> sightings() {
        return sightings;
    }

    public void onParticlePacket(ClientboundLevelParticlesPacket packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        // Two blocks more than the range, so a circle is known by the time the player is near enough.
        double reach = MAX_RANGE + 2;
        if (player == null || packet.getCount() != 1 || packet.getParticle().getType() != ParticleTypes.CRIT
                || player.distanceToSqr(packet.getX(), packet.getY(), packet.getZ()) > reach * reach) {
            return;
        }
        circles.add(packet.getX(), packet.getY(), packet.getZ(), System.currentTimeMillis());
    }

    public void onClientTick() {
        SBSConfig.MarshCritterSettings cfg = ConfigManager.getInstance().get().marshCritters;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (!cfg.invisibug || player == null || level == null
                || !SkyBlockLocation.onIsland(Island.MOONGLADE_MARSH.displayName)) {
            onWorldChange();
            return;
        }
        LISTENING = true;
        int range = Math.clamp(cfg.invisibugRange, MIN_RANGE, MAX_RANGE);
        Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        List<AABB> out = new ArrayList<>();
        for (Vec3 centre : circles.centres(System.currentTimeMillis())) {
            if (player.distanceToSqr(centre) <= range * range
                    && HideonleafTracker.clear(level, player, eye, centre)) {
                out.add(box(centre));
            }
        }
        sightings = List.copyOf(out);
    }

    /** Off the marsh, a new world or the switch: nothing is listened to and nothing is kept. */
    public void onWorldChange() {
        LISTENING = false;
        circles.clear();
        sightings = List.of();
    }

    private static AABB box(Vec3 centre) {
        return new AABB(centre.x - HALF_WIDTH, centre.y - BELOW, centre.z - HALF_WIDTH,
                centre.x + HALF_WIDTH, centre.y + ABOVE, centre.z + HALF_WIDTH);
    }
}
