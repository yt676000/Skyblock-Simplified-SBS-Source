/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sbs.modid.client.helper.loadouts.PreviewEntities;
import sbs.modid.client.helper.wings.CyberWings;
import sbs.modid.client.helper.wings.WingAnimator;
import sbs.modid.client.helper.wings.WingTrial;
import sbs.modid.client.helper.wings.WingWearer;
import sbs.modid.client.helper.wings.WornArmor;

/**
 * The turnable model in the wardrobe: your skin and armour, acting out one {@link Motion}.
 *
 * <p>The same never-ticked {@link RemotePlayer} the Loadouts preview uses. Vanilla's inventory helper
 * only lets a model glance at the cursor, so this builds the render state itself and sets the body's
 * rotation, which is what allows looking at the back.
 */
final class WardrobePreview {

    /** What the model acts out. The names are the buttons in the screen. */
    enum Motion {
        IDLE("Idle"), WALK("Walk"), SPRINT("Sprint"), SNEAK("Sneak"), JUMP("Jump");

        private final String label;

        Motion(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }

    private static final EquipmentSlot[] ARMOR =
            {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Blocks that must fit the box: the spread wings, whose tips stand well above the head. */
    private static final float VIEW_WIDTH = 4.8f;
    private static final float VIEW_HEIGHT = 3.1f;
    /** Height above the feet that the box is centred on. */
    private static final float VIEW_CENTRE = 1.35f;
    /** The same without wings, so that everything else can be seen from closer. */
    private static final float PLAIN_WIDTH = 2.2f;
    private static final float PLAIN_HEIGHT = 2.8f;
    private static final float PLAIN_CENTRE = 1.1f;
    /** For the footprints: the ground behind the model has to be seen, and from above. */
    private static final float GROUND_WIDTH = 3.6f;
    private static final float GROUND_HEIGHT = 3.3f;
    private static final float GROUND_CENTRE = 0.3f;
    private static final float GROUND_PITCH = -30;
    /** What the view closes in on: the middle of the back, or the head while something for it is chosen. */
    private static final float BACK_FOCUS = 1.1f;
    private static final float HEAD_FOCUS = 1.65f;
    /** At this zoom the view has arrived there. */
    private static final float FOCUS_ZOOM = 1.4f;
    private static final float WALK_SPEED = 0.86f;
    private static final float TICKS_PER_SECOND = 20;
    /** Longer frames (alt-tab) are cut to this, so the model does not leap. */
    private static final float MAX_STEP = 0.1f;
    /** Behind and slightly to the side: wings are looked at from the back. */
    private static final float START_YAW = 25;
    /** Negative looks down on the model, positive up at it. */
    private static final float START_PITCH = -8;
    private static final float MAX_PITCH = 60;

    private RemotePlayer player;
    private Motion motion = Motion.IDLE;
    private float yaw = START_YAW;
    private float pitch = START_PITCH;
    private float zoom = 1;
    private boolean onHead;
    private boolean atGround;
    private float seconds;
    private float jumpSeconds;
    private float walkPosition;
    private long lastFrame;

    Motion motion() {
        return motion;
    }

    void setMotion(Motion motion) {
        this.motion = motion;
        this.jumpSeconds = 0;
        CyberWings.TRIAL.stop();
    }

    /** What the model does right now: it stands still under a test. */
    private Motion acted() {
        return CyberWings.TRIAL.active() ? Motion.IDLE : motion;
    }

    /** Turns the model like a ball under the hand: the side facing the viewer follows the mouse. */
    void drag(double dx, double dy) {
        yaw = (yaw - (float) dx * 1.2f) % 360;
        pitch = Math.clamp(pitch - (float) dy * 0.8f, -MAX_PITCH, MAX_PITCH);
    }

    void zoom(double steps) {
        zoom = Math.clamp(zoom + (float) steps * 0.1f, 0.6f, 2.5f);
    }

    /** Whether zooming closes in on the head instead of the back. */
    void lookAtHead(boolean head) {
        onHead = head;
    }

    /** Whether the ground around the feet is shown. Whoever has tilted the model keeps that view. */
    void lookAtGround(boolean ground) {
        if (ground != atGround && pitch == (ground ? START_PITCH : GROUND_PITCH)) {
            pitch = ground ? GROUND_PITCH : START_PITCH;
        }
        atGround = ground;
    }

    /** For everyone without a mouse to drag with. */
    void turnAround() {
        yaw = (yaw + 180) % 360;
    }

    /** Draws the model into the box; {@code false} when there is no world to take a player from. */
    boolean draw(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
        Minecraft minecraft = Minecraft.getInstance();
        AbstractClientPlayer self = minecraft.player;
        if (self == null || minecraft.level == null) {
            player = null;
            return false;
        }
        if (player == null || player.level() != minecraft.level) {
            player = new RemotePlayer(minecraft.level, self.getGameProfile());
            player.setId(PreviewEntities.WARDROBE_PLAYER_ID);
            player.setSilent(true);
        }
        dress(self);

        long now = System.nanoTime();
        float step = lastFrame == 0 ? 0 : Math.min((now - lastFrame) / 1_000_000_000f, MAX_STEP);
        lastFrame = now;
        seconds += step;
        float height = act(step);

        EntityRenderState extracted = minecraft.getEntityRenderDispatcher().getRenderer(player)
                .createRenderState(player, 1.0F);
        if (!(extracted instanceof AvatarRenderState state)) {
            return false;
        }
        Motion motion = acted();
        boolean moving = motion == Motion.WALK || motion == Motion.SPRINT;
        state.walkAnimationPos = walkPosition;
        state.walkAnimationSpeed = motion == Motion.SPRINT ? 1 : moving ? WALK_SPEED : 0;
        state.ageInTicks = seconds * TICKS_PER_SECOND;
        state.bodyRot = yaw;
        state.yRot = 0;
        state.xRot = 0;
        state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        if (state instanceof WingWearer wearer) {
            CyberWings.showInMenu(wearer);
        }
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        state.nameTag = null;
        state.shadowPieces.clear();
        // The second skin layer is a switch of the account, which a fresh entity does not know.
        state.showHat = self.isModelPartShown(PlayerModelPart.HAT);
        state.showJacket = self.isModelPartShown(PlayerModelPart.JACKET);
        state.showLeftPants = self.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        state.showRightPants = self.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
        state.showLeftSleeve = self.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        state.showRightSleeve = self.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        WornArmor.hideSkinLayers(state);
        state.showCape |= self.isModelPartShown(PlayerModelPart.CAPE);

        boolean wings = CyberWings.reachesFar();
        float scale = Math.min((x2 - x1) / (wings ? VIEW_WIDTH : atGround ? GROUND_WIDTH : PLAIN_WIDTH),
                (y2 - y1) / (atGround ? GROUND_HEIGHT : wings ? VIEW_HEIGHT : PLAIN_HEIGHT)) * zoom;
        float closer = smooth(Math.clamp((zoom - 1) / (FOCUS_ZOOM - 1), 0, 1));
        float whole = atGround ? GROUND_CENTRE : wings ? VIEW_CENTRE : PLAIN_CENTRE;
        // The model tilts around its feet, so what the view closes in on comes down with it.
        float focus = atGround ? GROUND_CENTRE : (onHead ? HEAD_FOCUS : BACK_FOCUS) * (float) Math.cos(Math.toRadians(pitch));
        float centre = whole + (focus - whole) * closer;
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI)
                .rotateX((float) Math.toRadians(pitch));
        g.entity(state, scale, new Vector3f(0, centre - height, 0), rotation, null, x1, y1, x2, y2);
        return true;
    }

    /** Moves the chosen motion on and returns how high above the ground the model is, in blocks. */
    private float act(float step) {
        CyberWings.TRIAL.advance(System.nanoTime());
        if (CyberWings.TRIAL.active()) {
            player.setPose(Pose.STANDING);
            CyberWings.setWardrobeInput(CyberWings.TRIAL.input(0, false, false));
            return CyberWings.TRIAL.height(CyberWings.wardrobeBob());
        }
        player.setPose(motion == Motion.SNEAK ? Pose.CROUCHING : Pose.STANDING);
        float speed = motion == Motion.SPRINT ? 1 : motion == Motion.WALK ? WALK_SPEED : 0;
        walkPosition = (walkPosition + speed * TICKS_PER_SECOND * step) % 10_000;

        float height = 0;
        float vertical = 0;
        boolean onGround = true;
        boolean landing = false;
        if (motion == Motion.JUMP) {
            jumpSeconds = (jumpSeconds + step) % WingTrial.JUMP_CYCLE_SECONDS;
            float t = jumpSeconds / WingTrial.JUMP_AIR_SECONDS;
            if (t < 1) {
                height = WingTrial.jumpHeight(t);
                vertical = WingTrial.jumpSpeed(t);
                onGround = false;
                landing = t > WingTrial.JUMP_CATCH;
            }
        }
        CyberWings.setWardrobeInput(new WingAnimator.Input(speed, motion == Motion.SPRINT,
                motion == Motion.SNEAK, onGround, vertical, false, landing));
        return height;
    }

    private static float smooth(float t) {
        return t * t * (3 - 2 * t);
    }

    /** Your armour, by reference and only when it changed. An elytra is left off: it hides the wings. */
    private void dress(AbstractClientPlayer self) {
        for (EquipmentSlot slot : ARMOR) {
            ItemStack worn = self.getItemBySlot(slot);
            if (worn.is(Items.ELYTRA)) {
                worn = ItemStack.EMPTY;
            }
            if (player.getItemBySlot(slot) != worn) {
                player.setItemSlot(slot, worn);
            }
        }
    }
}
