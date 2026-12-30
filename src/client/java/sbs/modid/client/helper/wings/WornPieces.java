/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import sbs.modid.client.core.config.SBSConfig;

/** What one wearer has on that is a {@link BakedModel}: a pair of wings, and one thing in every slot. Render thread only. */
final class WornPieces {

    /** The middle of the back, where wings and packs grow from. */
    private static final float BACK_Y = -2;
    private static final float BACK_Z = 18;
    private static final float TAIL_Z = 13.4f;
    private static final float NECK_Z = 24;
    /** The cyber wings' pack, and roughly the roots of the feathers. */
    private static final float WINGS_DEPTH = 3.7f;
    /** Shared by all wearers; each is read from the jar the first time someone puts it on. */
    private static final Map<WingStyle, BakedModel> WINGS = new EnumMap<>(WingStyle.class);
    private static final Map<WornKind, BakedModel> KINDS = new EnumMap<>(WornKind.class);

    static final String ARMOR_TAIL = "armor_tail";
    private static BakedModel armorTailModel;

    private WingStyle wingStyle;
    /** {@code null} for none, or for wings that are no baked model. */
    WornPiece wings;
    /** The Dragon Armour's own, {@code null} for none. */
    private WornPiece armorTail;
    private final Map<WornKind.Slot, WornKind> kinds = new EnumMap<>(WornKind.Slot.class);
    private final Map<WornKind.Slot, WornPiece> pieces = new EnumMap<>(WornKind.Slot.class);

    /**
     * @param style where the wearer has wings, else {@code null}
     * @param back  how far behind the wearer's middle the back ends with what is worn on it
     * @param pitch where the head looks, in degrees, up is positive
     */
    void update(WingAnimator.Input input, WingStyle style, SBSConfig.WardrobeSettings wardrobe, boolean backFree,
                float back, float pitch, float seconds) {
        WingSettings settings = wardrobe.wings;
        if (style == null || style.model() == null) {
            wings = null;
            wingStyle = null;
        } else {
            if (style != wingStyle) {
                wings = piece(WINGS.computeIfAbsent(style, key -> BakedModel.load(key.model())), null);
                wingStyle = style;
            }
            wings.rig.update(input, new BakedRig.Tuning(settings.idleAnimation, settings.walkAnimation,
                    settings.sprintAnimation, settings.sneakAnimation, settings.jumpAnimation, settings.speedPercent / 100f,
                    settings.strengthPercent / 100f, settings.fallSpeed() / 100f,
                    settings.fallSpeed() / 100f, settings.backAngle(), settings.sprintFold(), settings.rowingFlight,
                    settings.stopSpeed() / 100f, settings.engineBackInSprint), seconds);
            wings.colors(settings, settings.originalColors, step(input, settings, seconds), light(wings, settings.glowPercent));
            if (settings.separateCoreLight) {
                wings.core(settings.coreFollowsPalette ? -1 : settings.coreColor & 0xFFFFFF, light(wings, settings.coreLightPercent));
            }
            wings.place(settings.sizePercent / 100f, back - WingRenderer.BARE_BACK + settings.distance(), settings.height());
        }
        // Behind the middle of the wings, or the two would stand in each other.
        float depth = style == null ? 0 : wings == null ? WINGS_DEPTH : wings.rig.model.depth;
        wear(WornKind.Slot.BACK, backFree ? wardrobe.back : null, input, back - WingRenderer.BARE_BACK + depth, seconds);
        wear(WornKind.Slot.TAIL, wardrobe.tail, input, 0, seconds);
        wear(WornKind.Slot.HEAD, wardrobe.head, input, 0, seconds);
        wearArmorTail(wardrobe, input, seconds);
        WornPiece head = pieces.get(WornKind.Slot.HEAD);
        if (head != null) {
            head.look(kinds.get(WornKind.Slot.HEAD) == WornKind.HALO ? followed(pitch) - pitch : 0);
        }
    }

    /** Puts every part whose colours run on the shared clock, if the player chose it. */
    void syncColors(SBSConfig.WardrobeSettings wardrobe, long nowNanos) {
        syncColors(wings, wardrobe, nowNanos);
        syncColors(armorTail, wardrobe, nowNanos);
        for (WornPiece piece : pieces.values()) {
            syncColors(piece, wardrobe, nowNanos);
        }
    }

    private static void syncColors(WornPiece piece, SBSConfig.WardrobeSettings wardrobe, long nowNanos) {
        if (piece != null && piece.runs()) {
            piece.chroma = ColorSync.chroma(wardrobe, piece.chroma, nowNanos);
        }
    }

    /** One tail is enough: a chosen one takes the place of the armour's. */
    private void wearArmorTail(SBSConfig.WardrobeSettings wardrobe, WingAnimator.Input input, float seconds) {
        ArmorSettings armor = wardrobe.armor;
        if (!armor.hasTail() || wardrobe.tail.enabled) {
            armorTail = null;
            return;
        }
        if (armorTail == null) {
            if (armorTailModel == null) {
                armorTailModel = BakedModel.load(ARMOR_TAIL);
            }
            armorTail = piece(armorTailModel, WornKind.Slot.TAIL);
        }
        armorTail.rig.update(input, BakedRig.Tuning.DESIGNED, seconds);
        armorTail.colors(armor, armor.originalColors, step(input, armor, seconds), armor.glowPercent / 100f);
    }

    /** What is worn there now, {@code null} for nothing. @param slot {@code null} for wings */
    WornPiece piece(WornKind.Slot slot) {
        return slot == null ? wings : pieces.get(slot);
    }

    /** Hangs the model where it is worn. @param slot {@code null} for wings */
    static WornPiece piece(BakedModel model, WornKind.Slot slot) {
        return switch (slot) {
            case null -> new WornPiece(model, BACK_Y, BACK_Z);
            case BACK -> new WornPiece(model, BACK_Y, BACK_Z);
            case TAIL -> new WornPiece(model, BACK_Y, TAIL_Z);
            case HEAD -> new WornPiece(model, 0, NECK_Z);
        };
    }

    private void wear(WornKind.Slot slot, WornSettings settings, WingAnimator.Input input, float behind, float seconds) {
        if (settings == null || !settings.enabled) {
            pieces.remove(slot);
            kinds.remove(slot);
            return;
        }
        WornKind kind = settings.kind(slot);
        if (kinds.put(slot, kind) != kind) {
            BakedModel model = KINDS.computeIfAbsent(kind, key -> BakedModel.load(key.model));
            pieces.put(slot, piece(model, slot));
        }
        WornPiece piece = pieces.get(slot);
        BakedRig.Tuning designed = BakedRig.Tuning.DESIGNED;
        piece.rig.update(input, new BakedRig.Tuning(true, true, true, true, true, settings.speedPercent / 100f,
                settings.strengthPercent / 100f, designed.fallSpeed(), designed.jumpSpeed(),
                designed.backAngle(), designed.sprintFold()), seconds);
        piece.colors(settings, settings.originalColors, step(input, settings, seconds), light(piece, settings.glowPercent));
        piece.place(settings.sizePercent / 100f, behind + settings.distance(), settings.height());
    }

    private static float step(WingAnimator.Input input, PaletteSettings settings, float seconds) {
        float step = Math.min(seconds, 0.1f) * (1 + Math.clamp(input.walkSpeed(), 0, 1)) / 3 * settings.chromaSpeedPercent() / 100f;
        return settings.reversed() ? -step : step;
    }

    /** Sneaking dims it. */
    private static float light(WornPiece piece, int glowPercent) {
        return glowPercent / 100f * (1 - 0.4f * piece.rig.states[BakedModel.State.SNEAK.ordinal()]);
    }

    /**
     * How far a halo follows the head up and down, in degrees. It floats: it goes along a little and then ever less,
     * least of all upwards, where the back and the wings are.
     */
    static float followed(float pitch) {
        float free = pitch > 0 ? 6 : 25;
        float more = pitch > 0 ? 10 : 18;
        float beyond = Math.max(0, Math.abs(pitch) - free);
        return Math.copySign(Math.min(Math.abs(pitch), free) + more * (float) Math.tanh(beyond / more), pitch);
    }

    /** @param faded whether the wings have an opacity of their own, see {@link WingFade}, which is in {@code wingAlpha} */
    void submit(PoseStack pose, SubmitNodeCollector collector, PlayerModel model, int light, int alpha,
                int wingAlpha, boolean faded) {
        if (wings != null || pieces.containsKey(WornKind.Slot.BACK) || pieces.containsKey(WornKind.Slot.TAIL) || armorTail != null) {
            pose.pushPose();
            model.body.translateAndRotate(pose);
            if (wings != null && wingAlpha > 0) {
                BakedRenderer.submit(wings, pose, collector, light, wingAlpha, faded);
            }
            submit(WornKind.Slot.BACK, pose, collector, light, alpha);
            submit(WornKind.Slot.TAIL, pose, collector, light, alpha);
            if (armorTail != null) {
                BakedRenderer.submit(armorTail, pose, collector, light, alpha, false);
            }
            pose.popPose();
        }
        if (pieces.containsKey(WornKind.Slot.HEAD)) {
            pose.pushPose();
            model.head.translateAndRotate(pose);
            submit(WornKind.Slot.HEAD, pose, collector, light, alpha);
            pose.popPose();
        }
    }

    private void submit(WornKind.Slot slot, PoseStack pose, SubmitNodeCollector collector, int light, int alpha) {
        WornPiece piece = pieces.get(slot);
        if (piece != null) {
            BakedRenderer.submit(piece, pose, collector, light, alpha, false);
        }
    }
}
