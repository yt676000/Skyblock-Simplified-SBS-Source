/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sbs.modid.client.helper.visual.transparency.OwnPlayerAlpha;
import sbs.modid.client.helper.visual.transparency.OwnPlayerTransparency;

/**
 * An entity in a menu that looks at a point. Minecraft had this method until 26.3; in 26.4 its own one
 * always follows the cursor and moves the model by its eye height, so SBS keeps the earlier behaviour.
 */
public final class GuiEntity {

    private GuiEntity() {
    }

    /** Draws {@code entity} in the box, body and head turned towards {@code lookX, lookY}. */
    public static void extractEntityInInventoryFollowsMouse(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1,
                                                            int size, float offsetY, float lookX, float lookY,
                                                            LivingEntity entity) {
        float yaw = (float) Math.atan(((x0 + x1) / 2.0F - lookX) / 40.0F) * 20.0F;
        float pitch = (float) Math.atan(((y0 + y1) / 2.0F - lookY) / 40.0F) * 20.0F;
        Quaternionf camera = new Quaternionf().rotateX((float) Math.toRadians(pitch));
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(camera);
        EntityRenderState state = state(entity);
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 180.0F + yaw;
            living.yRot = yaw;
            living.xRot = living.pose == Pose.FALL_FLYING ? 0.0F : -pitch;
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.scale = 1.0F;
        }
        Vector3f translation = new Vector3f(0.0F, state.boundingBoxHeight / 2.0F + offsetY, 0.0F);
        g.entity(state, size, translation, rotation, camera, x0, y0, x1, y1);
    }

    private static EntityRenderState state(LivingEntity entity) {
        EntityRenderer<? super LivingEntity, ?> renderer =
                Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        EntityRenderState state = renderer.createRenderState(entity, 1.0F);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof OwnPlayerAlpha tagged) {
            tagged.sbs$setOwnAlpha(OwnPlayerTransparency.OPAQUE);   // as InventoryPaperdollOpaqueMixin does for vanilla's
        }
        return state;
    }
}
