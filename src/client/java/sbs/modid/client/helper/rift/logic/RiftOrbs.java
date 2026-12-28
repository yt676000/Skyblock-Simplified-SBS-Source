/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.rift.logic;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;

import java.util.ArrayList;
import java.util.List;

/**
 * The floating orbs of the Rift that give rift time and motes.
 *
 * <p>An orb is no entity. Hypixel's wiki says it looks like purple witch particles, the community wiki
 * that orbs are particles, stand at least 20 blocks apart, number at most 100 and vanish on touch (both
 * read 2026-12-27). So a place where witch particles keep arriving is taken for one, and it is gone when
 * they stop. Not checked in game: anything else that gives off witch particles in one spot would be
 * marked as well, so the first one of a visit is logged with what arrived.
 */
public final class RiftOrbs {

    private static final RiftOrbs INSTANCE = new RiftOrbs();

    /** Read once per particle packet. */
    public static volatile boolean LISTENING;

    /** Particles this close to an orb's centre belong to it. Orbs are 20 blocks apart. */
    private static final double SAME_ORB = 2.0;
    /** One burst is no orb; a hovering one keeps sending. */
    private static final int MIN_PACKETS = 3;
    private static final long MIN_AGE_MS = 400;
    /** An orb without news this long was touched, or is out of sight. */
    private static final long GONE_MS = 2_000;
    private static final int MAX_ORBS = 100;

    private static final class Orb {
        double x;
        double y;
        double z;
        int packets;
        long since;
        long last;
    }

    private final List<Orb> orbs = new ArrayList<>();
    private boolean logged;

    RiftOrbs() {
    }

    public static RiftOrbs getInstance() {
        return INSTANCE;
    }

    /** Ticks in the Rift only. */
    public void tick() {
        LISTENING = ConfigManager.getInstance().get().riftTime.highlightOrbs;
        if (!LISTENING) {
            orbs.clear();
        }
    }

    public void onWorldChange() {
        LISTENING = false;
        orbs.clear();
        logged = false;
    }

    public void onParticlePacket(ClientboundLevelParticlesPacket packet) {
        if (packet.getParticle().getType() != ParticleTypes.WITCH) {
            return;
        }
        long now = System.currentTimeMillis();
        add(packet.getX(), packet.getY(), packet.getZ(), now);
        if (!logged && !centres(now).isEmpty()) {
            logged = true;
            Vec3 at = centres(now).getFirst();
            SkyblockSimplifiedSBS.LOGGER.info(
                    "[SBS][RiftOrb] first orb at {} {} {}; packet count={} speed={} spread={} {} {}",
                    Math.round(at.x), Math.round(at.y), Math.round(at.z), packet.getCount(),
                    packet.getMaxSpeed(), packet.getXDist(), packet.getYDist(), packet.getZDist());
        }
    }

    void add(double x, double y, double z, long now) {
        orbs.removeIf(orb -> now - orb.last > GONE_MS);
        for (Orb orb : orbs) {
            double dx = x - orb.x;
            double dy = y - orb.y;
            double dz = z - orb.z;
            if (dx * dx + dy * dy + dz * dz <= SAME_ORB * SAME_ORB) {
                orb.packets++;
                // The middle of what arrived, following slowly in case the orb drifts.
                double weight = 1.0 / Math.min(orb.packets, 20);
                orb.x += dx * weight;
                orb.y += dy * weight;
                orb.z += dz * weight;
                orb.last = now;
                return;
            }
        }
        if (orbs.size() < MAX_ORBS) {
            Orb orb = new Orb();
            orb.x = x;
            orb.y = y;
            orb.z = z;
            orb.packets = 1;
            orb.since = now;
            orb.last = now;
            orbs.add(orb);
        }
    }

    /** The middle of every orb there is right now. */
    public List<Vec3> centres(long now) {
        List<Vec3> out = new ArrayList<>();
        for (Orb orb : orbs) {
            if (now - orb.last <= GONE_MS && orb.packets >= MIN_PACKETS && orb.last - orb.since >= MIN_AGE_MS) {
                out.add(new Vec3(orb.x, orb.y, orb.z));
            }
        }
        return out;
    }
}
