/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.google.gson.Gson;
import net.minecraft.world.entity.EquipmentSlot;
import sbs.modid.SkyblockSimplifiedSBS;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Shape of an {@link ArmorKind}. Aurora is written by {@code scripts/cosmetics/make_armor.py}, unpacked into flat arrays
 * so that drawing it only walks through them. Positions are in the space of the player model at rest: blocks,
 * origin at the neck, y down, z to the back.
 */
final class ArmorMesh {

    /** What a part of the armour hangs on. Loin and hips are the skirt: they follow the body and, partly, the legs. */
    enum Bone {
        HEAD, BODY, LOIN, RIGHT_HIP, LEFT_HIP, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG
    }

    /** Values per corner in {@link Part#corners}: x, y, z, u, v. */
    static final int STRIDE = 5;

    /**
     * All quads on one bone that are drawn in one go.
     *
     * @param slot    the piece of armour it belongs to
     * @param metal   lit by the world
     * @param tinted  takes the chosen colours
     * @param hang    point a chain swings around, {@code null} for everything else
     * @param corners {@link #STRIDE} values for each of the 4 corners of each quad
     * @param hue     per corner, where in the run of colours it is, in 1/256 of the loop
     * @param shade   per quad, 0..256: how much light its direction gets
     * @param fields  per quad, a bit for each of the tint texture's four fields that has paint for it
     */
    record Part(Bone bone, EquipmentSlot slot, boolean metal, boolean tinted, float[] hang, float[] corners, int[] hue, int[] shade, int[] fields) {
        int quads() {
            return shade.length;
        }
    }

    private record Document(List<Group> parts) {}

    private record Group(String bone, String slot, boolean metal, Boolean tint, boolean mirror, float[] hang, int[][] quads) {}

    private static final float PIXEL = 1 / 16f;
    private static final float NECK = 24;
    private static final float HUNDREDTH = 0.01f;
    private static final float TEXTURE_UNITS = 2048;
    private static final float HUE_PER_PIXEL = 256 * 0.022f;

    final List<Part> parts;

    private ArmorMesh(Document document) {
        List<Part> all = new ArrayList<>();
        for (Group group : document.parts) {
            all.add(unpack(group, false));
            if (group.mirror) {
                all.add(unpack(group, true));
            }
        }
        parts = List.copyOf(all);
    }

    static ArmorMesh load(ArmorKind kind) {
        String path = "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/armor/" + kind.file + ".json";
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(ArmorMesh.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
            return new ArmorMesh(new Gson().fromJson(reader, Document.class));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The file has x to the wearer's right, y to the front and z up from the feet, for the right side. */
    private static Part unpack(Group group, boolean left) {
        float side = left ? 1 : -1;
        float[] hang = group.hang == null ? null : new float[] {
                side * group.hang[0] * PIXEL, (NECK - group.hang[2]) * PIXEL, -group.hang[1] * PIXEL};
        int count = group.quads.length;
        float[] corners = new float[count * 4 * STRIDE];
        int[] hue = new int[count * 4];
        int[] shade = new int[count];
        int[] fields = new int[count];
        for (int q = 0; q < count; q++) {
            int[] quad = group.quads[q];
            for (int corner = 0; corner < 4; corner++) {
                // The mirror image has its corners the other way round, so that it still faces out.
                int from = (left ? 3 - corner : corner) * STRIDE;
                int to = (q * 4 + corner) * STRIDE;
                corners[to] = side * quad[from] * HUNDREDTH * PIXEL + (hang == null ? 0 : hang[0]);
                corners[to + 1] = hang == null ? (NECK - quad[from + 2] * HUNDREDTH) * PIXEL
                        : hang[1] - quad[from + 2] * HUNDREDTH * PIXEL;
                corners[to + 2] = -quad[from + 1] * HUNDREDTH * PIXEL + (hang == null ? 0 : hang[2]);
                corners[to + 3] = quad[from + 3] / TEXTURE_UNITS;
                corners[to + 4] = quad[from + 4] / TEXTURE_UNITS;
                hue[q * 4 + corner] = Math.round((Math.abs(corners[to]) + corners[to + 1]) / PIXEL * HUE_PER_PIXEL);
            }
            shade[q] = shade(corners, q * 4 * STRIDE);
            fields[q] = quad[4 * STRIDE];
        }
        EquipmentSlot slot = group.slot == null ? EquipmentSlot.CHEST : switch (group.slot) {
            case "helmet" -> EquipmentSlot.HEAD;
            case "leggings" -> EquipmentSlot.LEGS;
            case "boots" -> EquipmentSlot.FEET;
            default -> EquipmentSlot.CHEST;
        };
        boolean tinted = group.tint == null ? !group.metal : group.tint;
        return new Part(bone(group.bone, left), slot, group.metal, tinted, hang, corners, hue, shade, fields);
    }

    private static Bone bone(String name, boolean left) {
        return switch (name) {
            case "head" -> Bone.HEAD;
            case "body" -> Bone.BODY;
            case "loin" -> Bone.LOIN;
            case "hip" -> left ? Bone.LEFT_HIP : Bone.RIGHT_HIP;
            case "arm" -> left ? Bone.LEFT_ARM : Bone.RIGHT_ARM;
            case "leg" -> left ? Bone.LEFT_LEG : Bone.RIGHT_LEG;
            default -> throw new IllegalArgumentException(name);
        };
    }

    /** Lit parts ignore the world's light, so without this their edges would vanish. Light from above and in front. */
    private static int shade(float[] c, int at) {
        float ax = c[at + 2 * STRIDE] - c[at];
        float ay = c[at + 2 * STRIDE + 1] - c[at + 1];
        float az = c[at + 2 * STRIDE + 2] - c[at + 2];
        float bx = c[at + 3 * STRIDE] - c[at + STRIDE];
        float by = c[at + 3 * STRIDE + 1] - c[at + STRIDE + 1];
        float bz = c[at + 3 * STRIDE + 2] - c[at + STRIDE + 2];
        float nx = ay * bz - az * by;
        float ny = az * bx - ax * bz;
        float nz = ax * by - ay * bx;
        float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float facing = length < 1e-9f ? 0 : (-0.8f * ny - 0.6f * nz) / length;
        return Math.round(256 * (0.82f + 0.18f * facing));
    }
}
