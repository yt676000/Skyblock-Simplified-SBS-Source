/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.skills.fishing.logic.HotspotRadar;

/**
 * Hotspot Radar Helper drawing: the direction of the last radar reading as a line with an arrowhead,
 * and the hint asking for another reading. Only reads {@link HotspotRadar#model()}, which the tick
 * prepares - points, colour, text and its width. The located hotspot itself is a waypoint and is drawn
 * by the waypoint renderer.
 */
public final class HotspotRadarRender {

    private static final int THICKNESS = 2;

    private HotspotRadarRender() {
    }

    /** Called from the HUD world-render pass once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        HotspotRadar.RenderModel model = HotspotRadar.getInstance().model();
        if (model == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Matrix4fc vp = FrameCamera.viewProjection();
        Vec3 cam = mc.gameRenderer.mainCamera().position();
        int color = model.color();
        WorldRender.line3d(g, vp, cam, model.from(), model.to(), color, THICKNESS);
        WorldRender.line3d(g, vp, cam, model.to(), model.headLeft(), color, THICKNESS);
        WorldRender.line3d(g, vp, cam, model.to(), model.headRight(), color, THICKNESS);
        if (model.hint() != null) {
            g.text(mc.font, model.hint(), (g.guiWidth() - model.hintWidth()) / 2, g.guiHeight() / 2 + 14, color);
        }
    }
}
