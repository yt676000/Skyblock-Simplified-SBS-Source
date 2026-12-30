/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import org.joml.Vector3f;

import java.util.SplittableRandom;

/**
 * The particles around one wearer: what the wings shed and the aura. Positions are model pixels from the
 * wearer's feet along the world's axes, so a particle stays where it is when the wearer turns, and falls
 * behind when they walk. Not vanilla particles, because the menu previews have to show them too.
 * Render thread only.
 */
final class BodyParticles {

    /** Model pixels per block: players are drawn at 15/16 of the model's size. */
    static final float PIXELS_PER_BLOCK = 16 / 0.9375f;
    static final int CAPACITY = 320;
    /** Falling behind is limited to this speed, or a fast player would never see their own particles. */
    private static final float MAX_LAG = 8 * PIXELS_PER_BLOCK;
    /** Moved further than this in one step is a teleport, which the particles follow. */
    private static final float TELEPORT = 8 * PIXELS_PER_BLOCK;
    /** What the wings shed is carried along half way, or it would fly past the camera behind a runner. */
    private static final float WING_LAG = 0.45f;
    /** Aura particles are carried along for the most part. */
    private static final float AURA_LAG = 0.22f;
    /** Glyphs live long and are large: left further behind, they would reach the camera of a runner and fill the view. */
    private static final float GLYPH_LAG = 0.04f;

    /** The glyphs' cells in {@code textures/wings/particles.png}, its third row. */
    static final int FIRST_GLYPH = 16;
    static final int GLYPHS = 8;

    private final SplittableRandom random = new SplittableRandom();
    private final float[] x = new float[CAPACITY];
    private final float[] y = new float[CAPACITY];
    private final float[] z = new float[CAPACITY];
    private final float[] vx = new float[CAPACITY];
    private final float[] vy = new float[CAPACITY];
    private final float[] vz = new float[CAPACITY];
    private final float[] orbit = new float[CAPACITY];
    private final float[] spin = new float[CAPACITY];
    private final float[] age = new float[CAPACITY];
    private final float[] life = new float[CAPACITY];
    private final float[] size = new float[CAPACITY];
    final boolean[] aura = new boolean[CAPACITY];
    final float[] yaw = new float[CAPACITY];
    final float[] roll = new float[CAPACITY];
    final int[] cell = new int[CAPACITY];
    /** Of wing particles only; the aura's follow {@link #hue}. */
    final int[] color = new int[CAPACITY];
    /** Place of an aura particle in its palette, 0..1. */
    final float[] hue = new float[CAPACITY];
    private int count;
    private float sin;
    private float cos = 1;
    private float owedWings;
    private float owedAura;

    int count() {
        return count;
    }

    void clear() {
        count = 0;
    }

    /** Which way the wearer's body faces, as Minecraft's yaw. */
    void face(float bodyYaw) {
        sin = (float) Math.sin(Math.toRadians(bodyYaw));
        cos = (float) Math.cos(Math.toRadians(bodyYaw));
    }

    /** Ages and moves everything; {@code moved} is how far the wearer went, in pixels on the world's axes. */
    void step(float dt, float movedX, float movedY, float movedZ) {
        float distance = (float) Math.sqrt(movedX * movedX + movedY * movedY + movedZ * movedZ);
        float lag = distance == 0 || distance > TELEPORT ? 0 : Math.min(1, MAX_LAG * dt / distance);
        for (int i = count - 1; i >= 0; i--) {
            age[i] += dt;
            if (age[i] >= life[i]) {
                remove(i);
                continue;
            }
            float own = lag * (aura[i] ? AURA_LAG : cell[i] >= FIRST_GLYPH ? GLYPH_LAG : WING_LAG);
            float turn = orbit[i] * dt;
            float px = x[i];
            x[i] = px - z[i] * turn + vx[i] * dt - movedX * own;
            z[i] = z[i] + px * turn + vz[i] * dt - movedZ * own;
            y[i] += vy[i] * dt - movedY * own;
            roll[i] += spin[i] * dt;
        }
    }

    /** How many wing particles are due now, at {@code perSecond}. */
    int dueFromWings(float perSecond, float dt) {
        owedWings += perSecond * dt;
        int due = (int) owedWings;
        owedWings -= due;
        return due;
    }

    float random(float from, float to) {
        return from + (to - from) * (float) random.nextDouble();
    }

    int random(int bound) {
        return random.nextInt(bound);
    }

    /** A letter that comes off a page to its front or its back, floats up and fades, like those around an enchanting table. */
    private void shedGlyph(Vector3f at, int rgb) {
        // Mostly backwards, or the wings would hide most of them from the camera behind the wearer.
        float away = random(3) == 0 ? 1 : -1;
        int i = add(at.add(0, away * 2.5f, 0), random(1.8f, 3f));
        if (i < 0) {
            return;
        }
        float speed = away * random(1f, 3f);
        vx[i] = -sin * speed + random(-1f, 1f);
        vz[i] = cos * speed + random(-1f, 1f);
        vy[i] = random(4f, 7.5f);
        cell[i] = FIRST_GLYPH + random(GLYPHS);
        color[i] = rgb;
        size[i] = random(0.45f, 0.65f);
        spin[i] = random(-0.35f, 0.35f);
        roll[i] = random(-0.25f, 0.25f);
    }

    /** One particle off a wing; {@code at} is in the wearer's space, {@code painted} = in its own colours. */
    void shed(WingStyle.Shed shed, Vector3f at, boolean painted, int rgb) {
        if (shed == WingStyle.Shed.GLYPHS) {
            shedGlyph(at, rgb);
            return;
        }
        boolean flame = shed == WingStyle.Shed.FLAMES;
        int i = add(at, flame ? random(0.8f, 1.6f) : random(1.2f, 2.2f));
        if (i < 0) {
            return;
        }
        vx[i] = random(-2.2f, 2.2f);
        vz[i] = random(-2.2f, 2.2f);
        vy[i] = (flame ? 5.5f : -4.5f) + random(-1.2f, 1.2f);
        // Two flames painted blue and two teal, two grey ones to be coloured, three snowflakes.
        cell[i] = !flame ? 3 + random(3) : painted ? 8 + random(4) : 12 + random(2);
        color[i] = rgb;
        size[i] = 0.46f;
        spin[i] = flame ? 0 : random(-1.4f, 1.4f);
        roll[i] = random(-0.4f, 0.4f);
    }

    /** Keeps the aura filled up. */
    void feedAura(AuraSettings settings, int colors, float dt) {
        float wanted = 64 * settings.amountPercent / 100f;
        owedAura = Math.min(owedAura + wanted / 2 * dt, 4);
        AuraShape shape = settings.shape();
        for (; owedAura >= 1; owedAura--) {
            float angle = random(0, (float) (Math.PI * 2));
            // From just beside the arms out to the edge of 3x3 blocks.
            float radius = random(9.5f, 24) * settings.radiusPercent / 100f;
            Vector3f at = new Vector3f((float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius,
                    random(1.5f, 36) + settings.height());
            int i = add(at, random(1.4f, 2.6f));
            if (i < 0) {
                return;
            }
            float speed = settings.speedPercent / 100f;
            aura[i] = true;
            vy[i] = 2.6f * speed;
            orbit[i] = (settings.circleReversed ? -0.55f : 0.55f) * speed;
            spin[i] = 0.87f * speed;
            roll[i] = random(-0.5f, 0.5f);
            cell[i] = shape.cell(random(shape.cells()));
            // On a colour of the palette, not between two: standing still they stay pure.
            hue[i] = random(colors) / (float) colors;
            size[i] = random(0.36f, 0.62f) * settings.sizePercent / 100f;
        }
    }

    private int add(Vector3f at, float lifetime) {
        if (count == CAPACITY) {
            return -1;
        }
        int i = count++;
        x[i] = -cos * at.x - sin * at.y;
        z[i] = -sin * at.x + cos * at.y;
        y[i] = at.z;
        vx[i] = vz[i] = orbit[i] = age[i] = 0;
        life[i] = lifetime;
        aura[i] = false;
        yaw[i] = random(-0.7f, 0.7f);
        return i;
    }

    private void remove(int i) {
        int last = --count;
        for (float[] values : new float[][] {x, y, z, vx, vy, vz, orbit, spin, age, life, size, yaw, roll, hue}) {
            values[i] = values[last];
        }
        aura[i] = aura[last];
        cell[i] = cell[last];
        color[i] = color[last];
    }

    /** Where particle {@code i} is in the wearer's space (x sideways, y to the front, z up). */
    void position(int i, Vector3f out) {
        out.set(-cos * x[i] - sin * z[i], -sin * x[i] + cos * z[i], y[i]);
    }

    /** Half the width of the particle's 16 texel cell: it grows in, twinkles if it is the aura's, and fades. */
    float halfSize(int i) {
        float t = age[i] / life[i];
        float grow = aura[i]
                ? (float) (Math.pow(Math.sin(Math.PI * t), 0.7) * (0.82 + 0.18 * Math.sin(Math.PI * 6 * t)))
                : Math.min(1, t * 7) * (float) Math.pow(1 - t, 0.6);
        return size[i] * 8 * grow;
    }
}
