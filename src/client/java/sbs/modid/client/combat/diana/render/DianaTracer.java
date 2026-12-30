/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.combat.diana.logic.BurrowStore;
import sbs.modid.client.combat.diana.logic.DianaMarkerStyles;
import sbs.modid.client.combat.diana.logic.WarpSuggestion;
import sbs.modid.client.combat.diana.model.BurrowRecord;
import sbs.modid.client.combat.diana.model.DianaMarker;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.render.WorldRender;

/**
 * A line from the crosshair to the nearest burrow, so the next dig is a direction and not a search
 * of the horizon for a marker.
 *
 * <p>The target is the nearest burrow whose kind is known - the same set the burrow markers draw -
 * in that marker's colour. With no burrow known yet the line points at the next guess instead,
 * because that is where the next burrow is; once the burrow itself shows up, the line moves to it.
 *
 * <p>Chosen on the client tick and only drawn per frame: the render pass reads two volatile fields
 * and projects one point.
 */
public final class DianaTracer {

    /** Inside this many blocks the target is at the player's feet and the line is only clutter. */
    private static final double HIDE_WITHIN = 4.0;

    private static final String HUB = "Hub";

    private static final int THICKNESS = 2;

    /** The point the line ends at, or {@code null} for no line. Written on tick, read in render. */
    private static volatile Vec3 target;

    private static volatile int argb;

    private DianaTracer() {
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    /** Once per client tick: picks the burrow (or guess) the line goes to. */
    public static void onClientTick() {
        SBSConfig.DianaSettings cfg = cfg();
        Player player = Minecraft.getInstance().player;
        if (!cfg.enabled || !cfg.burrowTracer || player == null || !SkyBlockLocation.onIsland(HUB)) {
            target = null;
            return;
        }
        Vec3 from = player.position();
        BurrowRecord nearest = null;
        double nearestSqr = Double.MAX_VALUE;
        if (cfg.detectBurrows && cfg.burrowWaypoints) {
            for (BurrowRecord record : BurrowStore.getInstance().classified()) {
                double sqr = from.distanceToSqr(Vec3.atCenterOf(record.pos));
                if (sqr < nearestSqr) {
                    nearestSqr = sqr;
                    nearest = record;
                }
            }
        }
        BlockPos pos;
        DianaMarker type;
        if (nearest != null) {
            pos = nearest.pos;
            type = switch (nearest.kind) {
                case START -> DianaMarker.START_BURROW;
                case MOB -> DianaMarker.MOB_BURROW;
                case TREASURE -> DianaMarker.TREASURE_BURROW;
            };
        } else {
            pos = WarpSuggestion.nextTarget();
            type = DianaMarker.GUESS;
        }
        if (pos == null || from.distanceTo(Vec3.atCenterOf(pos)) < HIDE_WITHIN) {
            target = null;
            return;
        }
        argb = 0xFF000000 | colour(cfg, type);
        target = Vec3.atCenterOf(pos);
    }

    /** The marker's own colour, else the global waypoint colour every unstyled marker uses. */
    private static int colour(SBSConfig.DianaSettings cfg, DianaMarker type) {
        Integer own = OverlayColor.parseHex(DianaMarkerStyles.colorHex(cfg, type, ""));
        return own != null ? own & 0xFFFFFF
                : ConfigManager.getInstance().get().pathfinding.waypointRgb() & 0xFFFFFF;
    }

    /** Once per frame, from the HUD world pass. */
    public static void render(GuiGraphicsExtractor g) {
        Vec3 end = target;
        if (end == null) {
            return;
        }
        WorldRender.tracer(g, FrameCamera.viewProjection(), FrameCamera.position(), end, argb, THICKNESS);
    }
}
