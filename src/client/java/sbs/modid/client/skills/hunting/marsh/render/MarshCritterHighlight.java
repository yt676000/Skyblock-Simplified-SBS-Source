/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.hunting.marsh.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.skills.hunting.marsh.logic.HideonleafTracker;
import sbs.modid.client.skills.hunting.marsh.logic.InvisibugTracker;

/** Marsh Critters: a box, a name and an optional line for what the trackers found. Display only. */
public final class MarshCritterHighlight {

    public static final int DEFAULT_HIDEONLEAF_COLOR = 0x7CFF6B;

    public static final int DEFAULT_INVISIBUG_COLOR = 0xFFE14D;

    /** One out of sight is drawn thinner and half transparent. */
    private static final int REMEMBERED_ALPHA = 0x90000000;
    /** Render-thread-only scratch for world-to-screen projection. */
    private static final int[] SCREEN = new int[2];

    private MarshCritterHighlight() {
    }

    /** Called from the HUD world-render pass once per frame. The trackers' lists are empty when off. */
    public static void render(GuiGraphicsExtractor g) {
        SBSConfig.MarshCritterSettings cfg = ConfigManager.getInstance().get().marshCritters;
        for (HideonleafTracker.Sighting sighting : HideonleafTracker.getInstance().sightings()) {
            draw(g, sighting.box(), "Hideonleaf", rgb(cfg.hideonleafColorHex, DEFAULT_HIDEONLEAF_COLOR),
                    sighting.remembered(), cfg);
        }
        for (AABB box : InvisibugTracker.getInstance().sightings()) {
            draw(g, box, "Invisibug", rgb(cfg.invisibugColorHex, DEFAULT_INVISIBUG_COLOR), false, cfg);
        }
    }

    private static void draw(GuiGraphicsExtractor g, AABB box, String name, int rgb, boolean remembered,
                             SBSConfig.MarshCritterSettings cfg) {
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        Matrix4fc viewProjection = FrameCamera.viewProjection();
        int color = rgb | (remembered ? REMEMBERED_ALPHA : 0xFF000000);
        WorldRender.boxEdges(g, viewProjection, camera, box.minX, box.minY, box.minZ,
                box.maxX, box.maxY, box.maxZ, color, remembered ? 1 : 3);
        if (cfg.showTracer) {
            WorldRender.tracerToBox(g, viewProjection, camera, box, color, remembered ? 1 : 2);
        }
        Vec3 centre = box.getCenter();
        if (cfg.showLabel && WorldRender.project(viewProjection, camera.x, camera.y, camera.z,
                centre.x, box.maxY + 0.4, centre.z, g.guiWidth(), g.guiHeight(), SCREEN)) {
            g.centeredText(minecraft.font, Component.literal(name), SCREEN[0], SCREEN[1], color);
        }
    }

    private static int rgb(String hex, int fallback) {
        Integer parsed = OverlayColor.parseHex(hex);
        return (parsed == null ? fallback : parsed) & 0xFFFFFF;
    }
}
