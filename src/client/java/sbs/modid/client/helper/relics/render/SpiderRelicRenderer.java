/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.helper.relics.logic.SpiderRelicStore;
import sbs.modid.client.helper.relics.logic.SpiderRelics;
import sbs.modid.client.helper.relics.model.SpiderRelic;

/** Marks the listed places of the Spider's Den relics, and the way in for the nearest one. */
public final class SpiderRelicRenderer {

    /** Render-thread-only scratch for world-to-screen projection. */
    private static final int[] SCREEN = new int[2];
    /** Only a relic this close gets its hint and its way in. */
    private static final double HINT_RANGE = 40;
    private static final double HALF = 0.4;
    private static final int FOUND = 0x59FFFFFF;
    private static final int ENTRANCE = 0xFFFFD75E;

    private SpiderRelicRenderer() {
    }

    public static void render(GuiGraphicsExtractor g) {
        SBSConfig.SpiderRelicSettings cfg = ConfigManager.getInstance().get().spiderRelics;
        Minecraft minecraft = Minecraft.getInstance();
        if (!cfg.enabled || minecraft.player == null || minecraft.level == null || !SpiderRelics.active()
                || !SpiderRelicStore.getInstance().ready()) {
            return;
        }
        Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        Matrix4fc viewProjection = FrameCamera.viewProjection();
        Integer custom = OverlayColor.parseHex(cfg.colorHex);
        int color = 0xFF000000 | (custom == null ? OverlayColor.CYAN.rgb() : custom);
        SpiderRelic nearest = null;
        double limit = HINT_RANGE * HINT_RANGE;
        for (SpiderRelic relic : SpiderRelics.all()) {
            boolean found = SpiderRelicStore.getInstance().isFound(relic.number);
            if (found && !cfg.showFound || !cfg.throughWalls && !clear(minecraft, eye, relic.centre())) {
                continue;
            }
            double distance = eye.distanceToSqr(relic.centre());
            if (!found && distance < limit) {
                limit = distance;
                nearest = relic;
            }
            box(g, viewProjection, eye, relic.centre(), found ? FOUND : color);
            text(g, minecraft, viewProjection, eye, relic.centre(), 0,
                    (found ? "§7" : "") + "Relic " + relic.number
                            + (cfg.showDistance ? " §7" + Math.round(Math.sqrt(distance)) + "m" : ""), color);
        }
        if (nearest == null || !cfg.showHints) {
            return;
        }
        text(g, minecraft, viewProjection, eye, nearest.centre(), 1, "§7" + nearest.hint, color);
        if (!nearest.needs.isEmpty()) {
            text(g, minecraft, viewProjection, eye, nearest.centre(), 2, "§6Needs " + nearest.needs, color);
        }
        if (nearest.hasEntrance()) {
            box(g, viewProjection, eye, nearest.entranceCentre(), ENTRANCE);
            text(g, minecraft, viewProjection, eye, nearest.entranceCentre(), 0,
                    "Way in to relic " + nearest.number, ENTRANCE);
        }
    }

    private static void box(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 eye, Vec3 at, int color) {
        WorldRender.boxEdges(g, viewProjection, eye, at.x - HALF, at.y - HALF, at.z - HALF,
                at.x + HALF, at.y + HALF, at.z + HALF, color, 2);
    }

    private static void text(GuiGraphicsExtractor g, Minecraft minecraft, Matrix4fc viewProjection, Vec3 eye,
                             Vec3 at, int row, String text, int color) {
        if (WorldRender.project(viewProjection, eye.x, eye.y, eye.z, at.x, at.y + 0.8, at.z, g.guiWidth(),
                g.guiHeight(), SCREEN)) {
            g.centeredText(minecraft.font, Component.literal(text), SCREEN[0],
                    SCREEN[1] + row * minecraft.font.lineHeight, color);
        }
    }

    private static boolean clear(Minecraft minecraft, Vec3 eye, Vec3 at) {
        HitResult hit = minecraft.level.clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, minecraft.player));
        return hit.getType() != HitResult.Type.BLOCK
                || hit.getLocation().distanceToSqr(eye) >= at.distanceToSqr(eye) - 1.0;
    }
}
