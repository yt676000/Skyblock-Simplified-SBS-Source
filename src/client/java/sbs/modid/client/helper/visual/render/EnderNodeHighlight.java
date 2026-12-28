/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.helper.visual.logic.EnderNodeScanner;
import sbs.modid.client.skills.mining.render.EffectiveBlockHighlight;

import java.util.List;

/**
 * Ender Node Highlight: tints and outlines the visible faces of the nodes {@link EnderNodeScanner}
 * found. A node that was in sight a moment ago keeps a thin, untinted outline. Display only.
 */
public final class EnderNodeHighlight {

    /** RGB used while the config value is empty or unreadable. */
    public static final int DEFAULT_COLOR = 0xFF55FF;

    private static final int TINT = 0x55000000;
    private static final int REMEMBERED_ALPHA = 0x90000000;

    private EnderNodeHighlight() {
    }

    /** Called from the HUD world-render pass once per frame. The scanner's list is empty when off. */
    public static void render(GuiGraphicsExtractor g) {
        List<EnderNodeScanner.Node> nodes = EnderNodeScanner.getInstance().visible();
        if (nodes.isEmpty()) {
            return;
        }
        Integer parsed = OverlayColor.parseHex(ConfigManager.getInstance().get().visuals.enderNodeColorHex);
        int colour = ((parsed == null ? DEFAULT_COLOR : parsed) & 0xFFFFFF) | TINT;
        Vec3 camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
        Matrix4fc viewProjection = FrameCamera.viewProjection();
        for (int i = 0; i < nodes.size(); i++) {
            EnderNodeScanner.Node node = nodes.get(i);
            if (node.faces() == 0) {
                int x = BlockPos.getX(node.pos());
                int y = BlockPos.getY(node.pos());
                int z = BlockPos.getZ(node.pos());
                WorldRender.boxEdges(g, viewProjection, camera, x, y, z, x + 1, y + 1, z + 1,
                        colour & 0xFFFFFF | REMEMBERED_ALPHA, 1);
                continue;
            }
            for (int face = 0; face < 6; face++) {
                if ((node.faces() & (1 << face)) != 0) {
                    EffectiveBlockHighlight.drawFace(g, viewProjection, camera, BlockPos.getX(node.pos()),
                            BlockPos.getY(node.pos()), BlockPos.getZ(node.pos()), face, colour, true);
                }
            }
        }
    }
}
