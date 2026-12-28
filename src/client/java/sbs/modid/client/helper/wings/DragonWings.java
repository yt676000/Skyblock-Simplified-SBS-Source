/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.google.gson.Gson;
import sbs.modid.SkyblockSimplifiedSBS;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * Shape of the dragon wings, written by {@code scripts/cosmetics/make_dragon.py}. Only the right wing is
 * stored, the left one is its mirror image. {@link DragonPose} says where everything is in the current frame.
 */
final class DragonWings {

    /** Values per corner in the file and in {@link Part#corners}: place along the bone, up, front, u, v. */
    static final int STRIDE = 5;
    private static final float[] UNITS = {10000, 1000, 1000, 8192, 8192};

    /**
     * Skin between two bones.
     *
     * @param uv     its piece of the texture: u at the first bone, v at the joint, u at the second, v at the free edge
     * @param fields per quad, row by row, a bit for each of the tint texture's four fields that has paint for it
     */
    record Skin(float[] uv, int[] fields) {}

    /**
     * The scales, horns and the core of one bone.
     *
     * @param segments per corner, the straight piece of the bone it hangs on; its place in {@code corners} is a
     *                 share of that piece, outside 0..1 for what stands out beyond the bone's ends
     * @param fields   as in {@link Skin}
     */
    record Part(DragonPose.Line bone, int[] segments, float[] corners, int[] fields) {
        int quads() {
            return fields.length;
        }
    }

    private record Document(List<Skin> skins, List<Group> bones) {}

    private record Group(String bone, int[][] quads) {}

    private static DragonWings loaded;   // render thread only

    final List<Skin> skins;
    final List<Part> parts;
    /** The most quads any part has. */
    final int largest;

    private DragonWings(Document document) {
        skins = List.copyOf(document.skins);
        parts = document.bones.stream().map(DragonWings::unpack).toList();
        largest = parts.stream().mapToInt(Part::quads).max().orElse(0);
    }

    /** Read from the jar the first time someone wears them. */
    static DragonWings get() {
        if (loaded == null) {
            String path = "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/wings/dragon.json";
            try (Reader reader = new InputStreamReader(
                    Objects.requireNonNull(DragonWings.class.getResourceAsStream(path), path), StandardCharsets.UTF_8)) {
                loaded = new DragonWings(new Gson().fromJson(reader, Document.class));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return loaded;
    }

    private static Part unpack(Group group) {
        int count = group.quads.length;
        float[] corners = new float[count * 4 * STRIDE];
        int[] segments = new int[count * 4];
        int[] fields = new int[count];
        for (int q = 0; q < count; q++) {
            for (int i = 0; i < 4 * STRIDE; i++) {
                corners[q * 4 * STRIDE + i] = group.quads[q][i] / UNITS[i % STRIDE];
            }
            for (int corner = q * 4; corner < q * 4 + 4; corner++) {
                float place = corners[corner * STRIDE] * DragonPose.STEPS;
                segments[corner] = Math.clamp((int) place, 0, DragonPose.STEPS - 1);
                corners[corner * STRIDE] = place - segments[corner];
            }
            fields[q] = group.quads[q][4 * STRIDE];
        }
        return new Part(DragonPose.Line.of(group.bone), segments, corners, fields);
    }
}
