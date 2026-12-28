/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sbs.modid.client.helper.visual.transparency.OwnPlayerTransparency;

/** Puts the armour on the player's head, body, arms and legs, for the render states {@link WornArmor} gave it to. */
public final class ArmorLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    // Scratch object, render thread only.
    private static final Quaternionf TURN = new Quaternionf();

    public ArmorLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
        super(parent);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, AvatarRenderState state,
                       float yRot, float xRot) {
        ArmorRig rig = ((WingWearer) state).sbs$armor();
        if (rig == null) {
            return;
        }
        // While the player is faded the types below are swapped for their translucent twins, but the
        // collector cannot reach into custom geometry, so the fade goes into the colours here.
        int alpha = OwnPlayerTransparency.scope ? OwnPlayerTransparency.scopeAlpha : OwnPlayerTransparency.OPAQUE;
        Vector3f up = new Vector3f(0, -1, 0).mul(pose.last().normal()).normalize();
        PlayerModel model = getParentModel();
        for (ArmorMesh.Part part : rig.mesh.parts) {
            if (rig.kind == ArmorKind.DRAGON && !rig.settings.covers(part.slot())) {
                continue;
            }
            pose.pushPose();
            place(pose, part, model, state, rig);
            boolean tinted = part.tinted() && !rig.settings.originalColors;
            collector.submitCustomGeometry(pose, RenderTypes.entityCutoutCull(tinted ? rig.kind.tint : rig.kind.texture),
                    (at, out) -> ArmorRenderer.draw(part, rig, tinted, light, alpha, up, at, out));
            pose.popPose();
        }
    }

    /** Moves the pose to where the part's bone is now. The part itself is stored where it is at rest. */
    private static void place(PoseStack pose, ArmorMesh.Part part, PlayerModel model, AvatarRenderState state,
                              ArmorRig rig) {
        ModelPart bone = switch (part.bone()) {
            case HEAD -> model.head;
            case RIGHT_ARM -> model.rightArm;
            case LEFT_ARM -> model.leftArm;
            case RIGHT_LEG -> model.rightLeg;
            case LEFT_LEG -> model.leftLeg;
            case BODY, LOIN, RIGHT_HIP, LEFT_HIP -> model.body;
        };
        bone.translateAndRotate(pose);
        PartPose rest = bone.getInitialPose();
        pose.translate(-rest.x() / 16, -rest.y() / 16, -rest.z() / 16);

        float lean = model.body.xRot;
        float forward = 0;
        switch (part.bone()) {
            case LOIN -> {
                forward = ArmorSkirt.loin(-model.rightLeg.xRot, -model.leftLeg.xRot, lean);
                turnAround(pose, 0, ArmorSkirt.LOIN_Y, ArmorSkirt.LOIN_Z, -forward, 0);
            }
            case RIGHT_HIP -> {
                forward = ArmorSkirt.hip(-model.rightLeg.xRot, lean, state.isPassenger);
                turnAround(pose, -ArmorSkirt.HIP_X, ArmorSkirt.HIP_Y, 0, -forward,
                        ArmorSkirt.outwards(model.rightLeg.xRot));
            }
            case LEFT_HIP -> {
                forward = ArmorSkirt.hip(-model.leftLeg.xRot, lean, state.isPassenger);
                turnAround(pose, ArmorSkirt.HIP_X, ArmorSkirt.HIP_Y, 0, -forward,
                        -ArmorSkirt.outwards(model.leftLeg.xRot));
            }
            default -> {
            }
        }
        float[] hang = part.hang();
        if (hang != null) {
            turnAround(pose, hang[0], hang[1], hang[2], -ArmorSkirt.chain(forward, lean, rig.time + hang[0] * 9), 0);
        }
    }

    private static void turnAround(PoseStack pose, float x, float y, float z, float xRot, float zRot) {
        pose.translate(x, y, z);
        pose.mulPose(TURN.rotationX(xRot).rotateZ(zRot));
        pose.translate(-x, -y, -z);
    }
}
