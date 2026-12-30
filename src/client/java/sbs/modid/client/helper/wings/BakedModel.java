/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.google.gson.Gson;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;

/**
 * One cosmetic as it lies in the jar: points that hang on bones, how every bone lies in each {@link State} and each step
 * of a wing beat, and the coloured faces between the points. Written by {@code scripts/cosmetics/wardrobe/bakelib.py},
 * which holds the format's description. Immutable; {@link BakedRig} moves it and {@link BakedRenderer} draws it.
 *
 * <p>Units are model pixels: x sideways, y to the wearer's front, z up from the feet.
 */
final class BakedModel {

    /** The poses in the file, in its order. BEAT and BACK are only ever used as a difference to IDLE. */
    enum State { IDLE, WALK, SPRINT, SNEAK, RISE, FALL, BEAT, BACK }

    static final int STATES = State.values().length;
    /** Turn w x y z, place x y z, size. */
    static final int BONE_VALUES = 8;
    /** Red, green, blue, share of the wearer's colour, its place in the palette, alpha, pulse, the pulse's delay. */
    static final int PAINT_VALUES = 8;
    private static final int MATRIX = 12;
    private static final float MAX_DEPTH = 5;

    /** The file's own description of itself; the names are the script's. */
    static final class Header {
        int points;
        float scale;
        int bones;
        int phases;
        float reach;
        int paints;
        float period;
        int[] harmonics = {};
        float morphScale;
        Loop[] loops = {};
        Pulse[] pulses = {};
        Layer[] layers = {};
        /** The colours it was designed in, as 0xRRGGBB. */
        int[] palette = {0xFFFFFF};
        /** Those of the left side, where it was designed with two. */
        int[] paletteLeft;
        /** Whether the designed colours run. */
        boolean run = true;
        /** Beats per second in each state; null = as wings do. */
        float[] rates;
        /** Loudness of every channel over the time of a loop, right side first. */
        float[][][] levels;
        float levelSeconds;
        /** {@code null} for everything without a steam engine. */
        SteamEngine.Parts engine;
    }

    /** Something that moves by itself, before the bones take it along. */
    static final class Loop {
        String kind;
        float[] center;
        float[] axis;
        /** Turns per second. */
        float speed;
        /** Swings this far to both sides, in radians, instead of turning. */
        float swing;
        float seconds;
        int steps;
        transient float[] frames;
    }

    /** How a light comes and goes: base + amp * wave^power, the loudness of a channel above the delay, or how solid a puff is. */
    static final class Pulse {
        float base;
        float amp;
        int power;
        float speed;
        String clock;
        int channel;
        float sharp;
    }

    static final class Layer {
        String kind;
        boolean glow;
        boolean flat;
        boolean mirror;
        /** 1 = right side only, -1 = left side only, 0 = as {@link #mirror} says. */
        int only;
        String texture;
        String tint;
        float scroll;
        /** How visible it is in each state; null = always. A solid light cannot get fainter, so it gets darker. */
        float[] states;
        /** "glow": only seen at the outline; "fade": only seen away from it. */
        String rim;
        boolean smooth;
        /** The light of the piece on the back, which the wearer can set apart from the rest. */
        boolean core;
        /** "ribbon": a line of some width that always shows its broad side; "dot": a square that faces the viewer. */
        String face;
        int quads;
        boolean uv;
        boolean sized;
        float[] uvBox;
        transient char[] corners;
        transient char[] paint;
        transient float[] uvs;
        /** Of every ribbon the width at its start and at its end. */
        transient float[] sizes;
        transient Identifier textureId;
        transient Identifier tintId;

        boolean clear() {
            return "clear".equals(kind);
        }

        boolean additive() {
            return "add".equals(kind);
        }
    }

    final Header head;
    final float[] rest;
    final byte[] bone;
    final float[] weight;
    final byte[] loopOf;
    final float[] morph;
    /** bone, then state, then phase, then {@link #BONE_VALUES}; the place is that of the bone's joint, see {@link #joints}. */
    final float[] poses;
    /** The same without phases: the middle of every state's beat. */
    final float[] still;
    final BakedJoints joints;
    final byte[] paints;
    /** Only used for wings; {@code null} for a model that was not loaded by its name. */
    WingSkeleton skeleton;
    /** What it was loaded by, empty if by nothing. */
    String file = "";
    /** How far its middle reaches out behind the wearer's back, in pixels. */
    final float depth;

    private BakedModel(Header head, float[] rest, byte[] bone, float[] weight, byte[] loopOf, float[] morph, float[] poses, byte[] paints) {
        this.head = head;
        this.rest = rest;
        this.bone = bone;
        this.weight = weight;
        this.loopOf = loopOf;
        this.morph = morph;
        this.poses = poses;
        this.paints = paints;
        joints = new BakedJoints(head.bones, poses, rest, bone, weight);
        joints.moveInto(poses);
        float reach = 0;
        for (int i = 0; i < rest.length; i += 3) {
            if (Math.abs(rest[i]) < 3 && rest[i + 2] > 14 && rest[i + 2] < 23) {
                reach = Math.max(reach, -2 - rest[i + 1]);
            }
        }
        depth = Math.min(reach, MAX_DEPTH);
        still = new float[head.bones * STATES * BONE_VALUES];
        for (int i = 0; i < poses.length; i++) {
            int value = i % BONE_VALUES;
            int state = i / (BONE_VALUES * head.phases);
            still[state * BONE_VALUES + value] += poses[i] / head.phases;
        }
    }

    static BakedModel load(String file) {
        String path = "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/wardrobe/" + file + ".bin";
        try (InputStream in = BakedModel.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("missing " + path);
            }
            BakedModel model = read(in.readAllBytes());
            model.skeleton = new WingSkeleton(model, file);
            model.file = file;
            return model;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static BakedModel read(byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        Header head = new Gson().fromJson(new String(in.readNBytes(in.readInt()), StandardCharsets.UTF_8), Header.class);
        int points = head.points;
        float[] rest = turned(shorts(in, points * 3, 1 / head.scale), 3);
        byte[] bone = turned(in.readNBytes(points * 4), 4);
        byte[] rawWeight = turned(in.readNBytes(points * 4), 4);
        float[] weight = new float[points * 4];
        for (int i = 0; i < weight.length; i++) {
            weight[i] = (rawWeight[i] & 0xFF) / 255f;
        }
        byte[] loopOf = in.readNBytes(points);
        float[] morph = new float[head.harmonics.length * 2 * points * 3];
        byte[] rawMorph = in.readNBytes(morph.length);
        for (int i = 0; i < morph.length; i++) {
            morph[i] = rawMorph[i] * head.morphScale;
        }
        int frames = head.bones * STATES * head.phases;
        float[] poses = new float[frames * BONE_VALUES];
        for (int value = 0; value < BONE_VALUES; value++) {
            float unit = value < 4 ? 1 / 32767f : value < 7 ? 1 / head.reach : 1 / 4096f;
            for (int i = 0; i < frames; i++) {
                poses[i * BONE_VALUES + value] = in.readShort() * unit;
            }
        }
        for (Loop loop : head.loops) {
            loop.frames = new float[loop.steps * MATRIX];
            for (int i = 0; i < loop.frames.length; i++) {
                loop.frames[i] = in.readFloat();
            }
        }
        byte[] paints = turned(in.readNBytes(head.paints * PAINT_VALUES), PAINT_VALUES);
        for (Layer layer : head.layers) {
            int corners = layer.quads * 4;
            layer.corners = turned(chars(in, corners), 4);
            layer.paint = turned(chars(in, corners), 4);
            if (layer.uv) {
                char[] raw = turned(chars(in, corners * 2), 2);
                layer.uvs = new float[raw.length];
                for (int i = 0; i < raw.length; i++) {
                    layer.uvs[i] = layer.uvBox[i & 1] + raw[i] / 65535f * layer.uvBox[2 + (i & 1)];
                }
            }
            if (layer.sized) {
                layer.sizes = new float[layer.quads * 2];
                for (int i = 0; i < layer.sizes.length; i++) {
                    layer.sizes[i] = in.readChar() / 1024f;
                }
            }
            layer.textureId = texture(layer.texture == null ? "wings/white" : layer.texture);
            layer.tintId = layer.tint == null ? layer.textureId : texture(layer.tint);
        }
        if (in.read() != -1) {
            throw new IOException("more in the file than its header says");
        }
        return new BakedModel(head, rest, bone, weight, loopOf, morph, poses, paints);
    }

    private static Identifier texture(String name) {
        return SkyblockSimplifiedSBS.id("textures/" + name + ".png");
    }

    private static float[] shorts(DataInputStream in, int count, float unit) throws IOException {
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            out[i] = in.readShort() * unit;
        }
        return out;
    }

    private static char[] chars(DataInputStream in, int count) throws IOException {
        char[] out = new char[count];
        for (int i = 0; i < count; i++) {
            out[i] = in.readChar();
        }
        return out;
    }

    // The file keeps equal components together because that packs better; in memory a point's lie side by side.

    private static float[] turned(float[] in, int width) {
        float[] out = new float[in.length];
        int rows = in.length / width;
        for (int i = 0; i < in.length; i++) {
            out[i % rows * width + i / rows] = in[i];
        }
        return out;
    }

    private static byte[] turned(byte[] in, int width) {
        byte[] out = new byte[in.length];
        int rows = in.length / width;
        for (int i = 0; i < in.length; i++) {
            out[i % rows * width + i / rows] = in[i];
        }
        return out;
    }

    private static char[] turned(char[] in, int width) {
        char[] out = new char[in.length];
        int rows = in.length / width;
        for (int i = 0; i < in.length; i++) {
            out[i % rows * width + i / rows] = in[i];
        }
        return out;
    }
}
