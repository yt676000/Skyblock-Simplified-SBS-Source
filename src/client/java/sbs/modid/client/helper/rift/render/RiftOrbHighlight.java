/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.rift.render;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.helper.rift.logic.RiftOrbs;
import sbs.modid.client.helper.rift.logic.RiftState;

/** A box around every Rift orb in plain sight. Never through a wall, and there is no setting for it. */
public final class RiftOrbHighlight {

    private static final double HALF = 0.45;
    private static final int COLOR = 0xFFD78CFF;

    private RiftOrbHighlight() {
    }

    public static void render(GuiGraphicsExtractor g) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ConfigManager.getInstance().get().riftTime.highlightOrbs || minecraft.player == null
                || minecraft.level == null || !RiftState.getInstance().inRift()) {
            return;
        }
        Vec3 eye = minecraft.gameRenderer.mainCamera().position();
        Matrix4fc viewProjection = FrameCamera.viewProjection();
        for (Vec3 orb : RiftOrbs.getInstance().centres(System.currentTimeMillis())) {
            if (minecraft.level.clip(new ClipContext(eye, orb, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
                    minecraft.player)).getType() == HitResult.Type.MISS) {
                WorldRender.boxEdges(g, viewProjection, eye, orb.x - HALF, orb.y - HALF, orb.z - HALF,
                        orb.x + HALF, orb.y + HALF, orb.z + HALF, COLOR, 2);
            }
        }
    }
}
