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

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.item.ItemAnalysis;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.pathfinding.Waypoint;
import sbs.modid.client.core.pathfinding.WaypointStore;
import sbs.modid.client.core.perf.Perf;
import sbs.modid.client.core.perf.TierScheduler;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.skills.fishing.model.RadarRay;
import sbs.modid.client.skills.fishing.model.RadarSignature;

/**
 * Hotspot Radar Helper: turns radar uses into a hotspot waypoint, and marks every hotspot seen with
 * its buff. The game half - packets, the tick, the armor-stand scan and publishing; the rules live in
 * {@link RadarTrail}, {@link RayIntersect}, {@link RadarTarget} and {@link KnownHotspots}.
 *
 * <p><b>Display only.</b> Nothing here uses the radar, moves the player or casts: a use is noticed
 * when the player makes it, and the result is a line, a hint and a marker.
 *
 * <p>Paths: {@link #onItemUse} is COLD (per right click); the packet methods are WARM but run only
 * while {@link #LISTENING}, which is the 2 s after a use; {@link #onClientTick} is WARM and does
 * nothing but counters outside a use, the once-a-second scan and a republish on change. The render
 * pass reads {@link #model()} only.
 */
public final class HotspotRadar {

    /** SkyBlock id of the Hotspot Radar (repo item data). */
    public static final String RADAR_ID = "HOTSPOT_RADAR";

    /** Read by the packet mixins: true only in the window after a use. */
    public static volatile boolean LISTENING;

    private static final HotspotRadar INSTANCE = new HotspotRadar();

    /** The ability's cooldown; a click inside it cannot fire (ms). */
    private static final long COOLDOWN_MS = 2_000L;

    /** Ticks between armor-stand scans. */
    private static final int SCAN_EVERY_TICKS = 20;

    /** Horizontal reach of the scan (blocks). */
    private static final double SCAN_RADIUS = 64.0;

    /** A buff stand belongs to a label when within this many blocks of it horizontally. */
    private static final double BUFF_RADIUS = 1.0;

    /** And this far below it at most. */
    private static final double BUFF_BELOW = 3.0;

    /** Nametags this close to a new label are logged with it. */
    private static final double NEARBY_LOG_RADIUS = 3.0;

    /** How long after a use the hint stays without the radar in hand (ms). */
    private static final long HINT_MS = 15_000L;

    /** Length of the drawn ray (blocks). */
    private static final double LINE_LENGTH = 80.0;

    /** Arrowhead: length (blocks) and half-angle. */
    private static final double HEAD_LENGTH = 3.0;
    private static final double HEAD_ANGLE = Math.toRadians(25.0);

    /** Water surface search around the player's height. */
    private static final int WATER_UP = 8;
    private static final int WATER_DOWN = 24;

    static final Component HINT_AGAIN = Component.literal("Hotspot Radar: use it again from another spot");
    static final Component HINT_SIDEWAYS = Component.literal("Hotspot Radar: move further sideways and use it again");

    private final HotspotRadarProbe probe = new HotspotRadarProbe();
    private final RadarTarget target = new RadarTarget();
    private final KnownHotspots known = new KnownHotspots();
    private RadarTrail trail;

    private long useAt;
    private double useX;
    private double useY;
    private double useZ;
    private long lastAcceptedUse;
    private int scanCounter;
    private int publishedTarget = -1;
    private int publishedKnown = -1;
    private int publishedColor = -1;
    private boolean radarPublished;
    private boolean knownPublished;

    private volatile RenderModel model;

    /**
     * What the render pass draws: the ray (three segments, prebuilt) and the hint. Immutable, built on
     * the tick.
     */
    public record RenderModel(Vec3 from, Vec3 to, Vec3 headLeft, Vec3 headRight, int color,
                              Component hint, int hintWidth) {
    }

    private HotspotRadar() {
    }

    public static HotspotRadar getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.FishingSettings cfg() {
        return ConfigManager.getInstance().get().fishing;
    }

    /** Tick gate: anything of this feature switched on. */
    public static boolean on() {
        SBSConfig.FishingSettings fishing = cfg();
        return fishing.enabled && (fishing.hotspotRadar || fishing.showKnownHotspots);
    }

    private static boolean radarOn() {
        SBSConfig.FishingSettings fishing = cfg();
        return fishing.enabled && fishing.hotspotRadar;
    }

    /** The current drawing, or {@code null} when there is nothing to draw. */
    public RenderModel model() {
        return model;
    }

    // ---------------------------------------------------------------- use and packets

    /** A right click with {@code stack}, from {@code ItemUseMixin}. Nothing is cancelled. */
    public void onItemUse(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !radarOn()) {
            return;
        }
        if (!RADAR_ID.equals(ItemAnalysis.of(stack).id())) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastAcceptedUse < COOLDOWN_MS) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        lastAcceptedUse = now;
        useAt = now;
        useX = player.getX();
        useY = player.getY() + 1.0;
        useZ = player.getZ();
        trail = new RadarTrail(RadarSignature.DEFAULT.withType(cfg().hotspotRadarParticle));
        trail.start(useX, useY, useZ, now);
        probe.begin(now, player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
                String.valueOf(SkyBlockLocation.island()));
        LISTENING = true;
    }

    /** From {@code ParticleProbeMixin}, main thread, only while {@link #LISTENING}. */
    public void onParticlePacket(ClientboundLevelParticlesPacket packet) {
        RadarTrail current = trail;
        if (packet == null || current == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - useAt > RadarSignature.WINDOW_MS) {
            return;
        }
        double dist = distance(packet.getX(), packet.getY(), packet.getZ());
        if (dist > RadarSignature.REACH) {
            return;
        }
        String type = String.valueOf(BuiltInRegistries.PARTICLE_TYPE.getKey(packet.getParticle().getType()));
        probe.particle(now, type, packet.getCount(), packet.getMaxSpeed(), packet.getXDist(), packet.getYDist(),
                packet.getZDist(), packet.getX(), packet.getY(), packet.getZ(), dist);
        current.add(type, packet.getX(), packet.getY(), packet.getZ());
    }

    /** From {@code HotspotRadarSoundMixin}, main thread, only while {@link #LISTENING}. */
    public void onSoundPacket(ClientboundSoundPacket packet) {
        if (packet == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - useAt > RadarSignature.WINDOW_MS) {
            return;
        }
        double dist = distance(packet.getX(), packet.getY(), packet.getZ());
        if (dist > RadarSignature.REACH) {
            return;
        }
        probe.sound(now, String.valueOf(packet.getSound().value().location()), packet.getVolume(),
                packet.getPitch(), packet.getX(), packet.getY(), packet.getZ(), dist);
    }

    /** Every chat line; returns on one compare outside the window. */
    public void onChat(String plain) {
        if (!LISTENING) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - useAt <= RadarSignature.WINDOW_MS) {
            probe.chat(now, plain);
        }
    }

    /** Every action-bar update; returns on one compare outside the window. */
    public void onActionBar(String text) {
        if (!LISTENING) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - useAt <= RadarSignature.WINDOW_MS) {
            probe.actionBar(now, text);
        }
    }

    private double distance(double x, double y, double z) {
        double dx = x - useX;
        double dy = y - useY;
        double dz = z - useZ;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---------------------------------------------------------------- tick

    /** The island the hotspots were read on; a warp that keeps the player never fires a world change. */
    private String lastIsland;

    public void onClientTick() {
        if (!on()) {
            clearAll();
            return;
        }
        String island = sbs.modid.client.core.location.SkyBlockLocation.island();
        if (island != null && !island.isEmpty() && !island.equals(lastIsland)) {
            if (lastIsland != null) {
                onWorldChange();
            }
            lastIsland = island;
        }
        long now = System.currentTimeMillis();
        if (LISTENING && now - useAt > RadarSignature.WINDOW_MS) {
            finishUse(now);
        }
        if (++scanCounter >= SCAN_EVERY_TICKS) {
            scanCounter = 0;
            scan(now);
        }
        target.expire(now);
        publish();
        updateModel(now);
    }

    /** The window closed: fit the trail once and hand the ray to the target. */
    private void finishUse(long now) {
        LISTENING = false;
        RadarTrail current = trail;
        trail = null;
        if (current == null) {
            return;
        }
        RadarTrail.Fit fit = current.fit();
        String result;
        if (fit.ok()) {
            RadarRay ray = fit.ray();
            target.onRay(ray, now);
            RayIntersect.Fix fix = target.fix();
            result = String.format(java.util.Locale.ROOT, "ray from %.1f %.1f heading %.3f,%.3f (%s, %d pts, residual %.2f)"
                            + " -> %s%s", ray.x(), ray.z(), ray.ux(), ray.uz(), ray.type(), ray.points(),
                    ray.residual(), target.status(),
                    fix == null ? "" : String.format(java.util.Locale.ROOT, " at %.1f %.1f (spread %.1f deg)",
                            fix.x(), fix.z(), fix.spread()));
        } else {
            result = "none - " + fit.reason();
        }
        probe.end(now, current.describe(), current.dropped(), result);
    }

    /** Once a second: the {@code HOTSPOT} labels around the player and their buffs. */
    private void scan(long now) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            return;
        }
        boolean showKnown = cfg().showKnownHotspots;
        if (!showKnown && target.status() == RadarTarget.Status.IDLE) {
            return;
        }
        // Nothing is lost by a late scan: deferred while SBS is over its tick budget.
        if (!Perf.allowTick("fishing.hotspotRadar.scan", TierScheduler.Tier.BACKGROUND)) {
            return;
        }
        AABB box = player.getBoundingBox().inflate(SCAN_RADIUS, 24.0, SCAN_RADIUS);
        List<ArmorStand> named = level.getEntitiesOfClass(ArmorStand.class, box, ArmorStand::hasCustomName);
        List<KnownHotspots.Seen> seen = new ArrayList<>();
        for (ArmorStand stand : named) {
            Component name = stand.getCustomName();
            if (name == null || !HotspotParser.isHotspotLabel(PlainText.strip(name.getString()))) {
                continue;
            }
            seen.add(new KnownHotspots.Seen(stand.getBlockX(), stand.getBlockY(), stand.getBlockZ(),
                    buffBelow(stand, named)));
            target.onHotspotSeen(stand.getX(), stand.getZ());
        }
        if (!showKnown) {
            return;
        }
        known.onScan(seen, player.getX(), player.getZ(), now);
        for (KnownHotspots.Hotspot h : known.addedLastScan()) {
            HotspotRadarProbe.hotspotLabel(h.x(), h.y(), h.z(), h.buff(), nearby(h, named));
        }
    }

    /** The plain text of the buff stand just below {@code label}, or {@code null}. */
    private static String buffBelow(ArmorStand label, List<ArmorStand> named) {
        for (ArmorStand stand : named) {
            if (stand == label) {
                continue;
            }
            double dy = label.getY() - stand.getY();
            if (dy <= 0.0 || dy > BUFF_BELOW
                    || Math.hypot(stand.getX() - label.getX(), stand.getZ() - label.getZ()) > BUFF_RADIUS) {
                continue;
            }
            Component name = stand.getCustomName();
            if (name == null) {
                continue;
            }
            String plain = PlainText.strip(name.getString()).trim();
            if (HotspotParser.parseBuff(plain) != null) {
                return plain;
            }
        }
        return null;
    }

    private static String nearby(KnownHotspots.Hotspot h, List<ArmorStand> named) {
        StringBuilder out = new StringBuilder();
        for (ArmorStand stand : named) {
            double dx = stand.getX() - (h.x() + 0.5);
            double dz = stand.getZ() - (h.z() + 0.5);
            if (Math.hypot(dx, dz) > NEARBY_LOG_RADIUS || Math.abs(stand.getY() - h.y()) > NEARBY_LOG_RADIUS) {
                continue;
            }
            Component name = stand.getCustomName();
            if (name == null) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(" | ");
            }
            out.append(String.format(java.util.Locale.ROOT, "'%s'@%.1f", PlainText.strip(name.getString()),
                    stand.getY() - h.y()));
        }
        return out.toString();
    }

    // ---------------------------------------------------------------- publishing

    private void publish() {
        SBSConfig.FishingSettings fishing = cfg();
        int color = fishing.hotspotRadarColor == null ? OverlayColor.CYAN.rgb() : fishing.hotspotRadarColor.rgb();
        boolean colorChanged = color != publishedColor;
        publishedColor = color;

        RayIntersect.Fix fix = fishing.hotspotRadar ? target.fix() : null;
        if (fix == null) {
            if (radarPublished) {
                WaypointStore.clearTransient(Waypoint.SOURCE_HOTSPOT_RADAR);
                radarPublished = false;
                HotspotRadarProbe.note("radar waypoint cleared (" + target.status() + ")");
            }
            publishedTarget = -1;
        } else if (target.revision() != publishedTarget || colorChanged) {
            publishedTarget = target.revision();
            int bx = (int) Math.floor(fix.x());
            int bz = (int) Math.floor(fix.z());
            Waypoint waypoint = new Waypoint("Hotspot (radar)", new BlockPos(bx, waterY(bx, bz), bz),
                    WaypointStore.currentDimension(), Waypoint.SOURCE_HOTSPOT_RADAR);
            waypoint.routable = false;
            waypoint.colorHex = OverlayColor.toHex(color);
            waypoint.subLabel = target.rays().size() + " radar uses";
            WaypointStore.setTransient(Waypoint.SOURCE_HOTSPOT_RADAR, List.of(waypoint));
            radarPublished = true;
        }

        if (!fishing.showKnownHotspots) {
            if (knownPublished) {
                WaypointStore.clearTransient(Waypoint.SOURCE_FISHING_HOTSPOTS);
                knownPublished = false;
            }
            known.reset();
            publishedKnown = -1;
        } else if (known.revision() != publishedKnown || colorChanged) {
            publishedKnown = known.revision();
            List<Waypoint> out = new ArrayList<>();
            String dimension = WaypointStore.currentDimension();
            for (KnownHotspots.Hotspot h : known.all()) {
                Waypoint waypoint = new Waypoint("Hotspot", new BlockPos(h.x(), h.y(), h.z()), dimension,
                        Waypoint.SOURCE_FISHING_HOTSPOTS);
                waypoint.routable = false;
                waypoint.colorHex = OverlayColor.toHex(color);
                waypoint.subLabel = h.buff() == null ? "" : h.buff();
                out.add(waypoint);
            }
            WaypointStore.setTransient(Waypoint.SOURCE_FISHING_HOTSPOTS, out);
            knownPublished = !out.isEmpty();
        }
    }

    /**
     * The top water block in the column near the player's height, so the marker sits on the surface;
     * the player's feet when the column is unloaded or dry.
     */
    private static int waterY(int x, int z) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        int feet = player == null ? 64 : player.getBlockY();
        if (level == null) {
            return feet;
        }
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = feet + WATER_UP; y >= feet - WATER_DOWN; y--) {
            pos.set(x, y, z);
            if (level.getFluidState(pos).is(FluidTags.WATER)) {
                return y;
            }
        }
        return feet;
    }

    // ---------------------------------------------------------------- render model

    private void updateModel(long now) {
        if (!cfg().hotspotRadar) {
            model = null;
            return;
        }
        RadarTarget.Status status = target.status();
        RadarRay ray = target.latest();
        if (ray == null || (status != RadarTarget.Status.ONE_RAY && status != RadarTarget.Status.MOVE_SIDEWAYS)) {
            model = null;
            return;
        }
        RenderModel current = model;
        Component hint = status == RadarTarget.Status.ONE_RAY ? HINT_AGAIN : HINT_SIDEWAYS;
        boolean showHint = now - lastAcceptedUse < HINT_MS || holdingRadar();
        Component shown = showHint ? hint : null;
        int color = cfg().hotspotRadarColor == null ? OverlayColor.CYAN.argb() : cfg().hotspotRadarColor.argb();
        if (current != null && current.color() == color && current.hint() == shown
                && current.from().x == ray.x() && current.from().z == ray.z()
                && current.from().y == ray.y()) {
            return;
        }
        double tx = ray.x() + ray.ux() * LINE_LENGTH;
        double tz = ray.z() + ray.uz() * LINE_LENGTH;
        Vec3 from = new Vec3(ray.x(), ray.y(), ray.z());
        Vec3 to = new Vec3(tx, ray.y(), tz);
        Vec3 left = headPoint(tx, ray.y(), tz, ray.ux(), ray.uz(), HEAD_ANGLE);
        Vec3 right = headPoint(tx, ray.y(), tz, ray.ux(), ray.uz(), -HEAD_ANGLE);
        int width = shown == null ? 0 : Minecraft.getInstance().font.width(shown);
        model = new RenderModel(from, to, left, right, color, shown, width);
    }

    /** One arm of the arrowhead: back from the tip, rotated by {@code angle}. */
    private static Vec3 headPoint(double tx, double y, double tz, double ux, double uz, double angle) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        double bx = -(ux * cos - uz * sin);
        double bz = -(ux * sin + uz * cos);
        return new Vec3(tx + bx * HEAD_LENGTH, y, tz + bz * HEAD_LENGTH);
    }

    private static boolean holdingRadar() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && RADAR_ID.equals(ItemAnalysis.of(player.getMainHandItem()).id());
    }

    // ---------------------------------------------------------------- lifecycle

    private void clearAll() {
        if (LISTENING) {
            LISTENING = false;
        }
        trail = null;
        target.reset();
        known.reset();
        model = null;
        if (radarPublished) {
            WaypointStore.clearTransient(Waypoint.SOURCE_HOTSPOT_RADAR);
            radarPublished = false;
        }
        if (knownPublished) {
            WaypointStore.clearTransient(Waypoint.SOURCE_FISHING_HOTSPOTS);
            knownPublished = false;
        }
        publishedTarget = -1;
        publishedKnown = -1;
    }

    /** A new lobby has its own hotspots, and a reading from the last one points nowhere. */
    public void onWorldChange() {
        clearAll();
        scanCounter = 0;
        lastAcceptedUse = 0L;
    }
}
