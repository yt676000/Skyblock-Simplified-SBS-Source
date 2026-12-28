/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;

/**
 * Turns what the wardrobe's renderers write into a small still picture, without the graphics card. It takes the place of
 * a vertex buffer: the render thread writes one cosmetic into it, after that a worker calls {@link #picture}.
 *
 * <p>The pose the renderers get ends in the picture's own axes: x to the right, y down, z to the viewer.
 */
final class PictureCanvas implements VertexConsumer {

    /** How a face is drawn; each stands for the render type the game uses for it. */
    enum Kind {
        /** Lit, only the front of a face, never see-through whatever its colour says. */
        SOLID,
        /** Lit, only the front of a face, with holes where the texture has them. */
        CUTOUT,
        /** Lit, both sides. */
        SHEET,
        /** Lit and see-through. */
        CLEAR,
        /** See-through and shining by itself. */
        GLOW,
        /** Light that is added to what is behind it. */
        LIGHT;

        private boolean opaque() {
            return this == SOLID || this == CUTOUT || this == SHEET;
        }

        private boolean culled() {
            return this == SOLID || this == CUTOUT;
        }

        /** Below this alpha nothing is drawn. */
        private float threshold() {
            return switch (this) {
                case SOLID -> 0;
                case GLOW, LIGHT -> 1 / 255f;
                default -> 0.1f;
            };
        }
    }

    /** Pixels as 0xAARRGGBB. */
    record Texture(int width, int height, int[] pixels) {
        /** Repeats beyond its edges, as the game's do. */
        private int at(float u, float v) {
            int x = Math.floorMod((int) Math.floor(u * width), width);
            int y = Math.floorMod((int) Math.floor(v * height), height);
            return pixels[y * width + x];
        }
    }

    private record Run(Identifier texture, Kind kind, int firstQuad) {}

    /** x, y, z, u, v and the normal. */
    private static final int STRIDE = 8;
    private static final int QUAD = 4 * STRIDE;
    /** Every pixel of the picture is the mean of this many squared. */
    private static final int SAMPLES = 2;
    /** Share of the picture that stays free at each edge. */
    private static final float MARGIN = 0.05f;
    private static final float AMBIENT = 0.4f;
    private static final float DIFFUSE = 0.6f;
    /** Two lights from above, one behind the viewer and one opposite, much like the game's in a menu. */
    private static final float[][] LIGHTS = {{0.16f, -0.81f, 0.57f}, {-0.16f, -0.81f, -0.57f}};

    private final List<Run> runs = new ArrayList<>();
    private float[] vertices = new float[1 << 14];
    private int[] colors = new int[vertices.length / STRIDE];
    private int count;
    private boolean framed;
    private float left = Float.POSITIVE_INFINITY;
    private float top = Float.POSITIVE_INFINITY;
    private float right = Float.NEGATIVE_INFINITY;
    private float bottom = Float.NEGATIVE_INFINITY;

    // Only while the picture is made.
    private int edge;
    private float[] red;
    private float[] green;
    private float[] blue;
    private float[] cover;
    private float[] depth;

    /** What follows is drawn like this. @param texture {@code null} for plain white */
    void paint(Identifier texture, Kind kind) {
        runs.add(new Run(texture, kind, count / 4));
    }

    /** Whether the picture has to be large enough for what follows. */
    void frame(boolean framed) {
        this.framed = framed;
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        addVertex(x, y, z, -1, 0.5f, 0.5f, 0, 0, 0, -1, 0);
        return this;
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx,
                          float ny, float nz) {
        if (count == colors.length) {
            vertices = Arrays.copyOf(vertices, vertices.length * 2);
            colors = Arrays.copyOf(colors, colors.length * 2);
        }
        int at = count * STRIDE;
        vertices[at] = x;
        vertices[at + 1] = y;
        vertices[at + 2] = z;
        vertices[at + 3] = u;
        vertices[at + 4] = v;
        vertices[at + 5] = nx;
        vertices[at + 6] = ny;
        vertices[at + 7] = nz;
        colors[count++] = color;
        if (framed) {
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
    }

    @Override
    public VertexConsumer setColor(int argb) {
        colors[count - 1] = argb;
        return this;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        return setColor(a << 24 | r << 16 | g << 8 | b);
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        vertices[(count - 1) * STRIDE + 3] = u;
        vertices[(count - 1) * STRIDE + 4] = v;
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        vertices[(count - 1) * STRIDE + 5] = x;
        vertices[(count - 1) * STRIDE + 6] = y;
        vertices[(count - 1) * STRIDE + 7] = z;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }

    /**
     * Draws everything that was written, once.
     *
     * @param size     width and height in pixels
     * @param textures all that {@link #paint} named
     * @return 0xAARRGGBB row by row, the colours already multiplied by their alpha: added light has a colour and no alpha
     */
    int[] picture(int size, Map<Identifier, Texture> textures) {
        edge = size * SAMPLES;
        red = new float[edge * edge];
        green = new float[edge * edge];
        blue = new float[edge * edge];
        cover = new float[edge * edge];
        depth = new float[edge * edge];
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        fit();

        int quads = count / 4;
        Run[] runOf = new Run[quads];
        List<Integer> clear = new ArrayList<>();
        for (int i = 0; i < runs.size(); i++) {
            Run run = runs.get(i);
            int end = i + 1 < runs.size() ? runs.get(i + 1).firstQuad : quads;
            for (int quad = run.firstQuad; quad < end; quad++) {
                runOf[quad] = run;
                if (run.kind.opaque()) {
                    quad(quad, run.kind, run.texture == null ? null : textures.get(run.texture));
                } else {
                    clear.add(quad);
                }
            }
        }
        // What is see-through comes last, the farthest first.
        float[] far = new float[quads];
        for (int quad : clear) {
            for (int corner = 0; corner < 4; corner++) {
                far[quad] += vertices[quad * QUAD + corner * STRIDE + 2];
            }
        }
        clear.sort((a, b) -> Float.compare(far[a], far[b]));
        for (int quad : clear) {
            Run run = runOf[quad];
            quad(quad, run.kind, run.texture == null ? null : textures.get(run.texture));
        }
        return reduced(size);
    }

    /** Moves everything so that what was {@link #frame framed} fills the picture. */
    private void fit() {
        float width = Math.max(right - left, 1e-3f);
        float height = Math.max(bottom - top, 1e-3f);
        float scale = edge * (1 - 2 * MARGIN) / Math.max(width, height);
        for (int i = 0; i < count; i++) {
            int at = i * STRIDE;
            vertices[at] = (vertices[at] - (left + right) / 2) * scale + edge / 2f;
            vertices[at + 1] = (vertices[at + 1] - (top + bottom) / 2) * scale + edge / 2f;
        }
    }

    private void quad(int quad, Kind kind, Texture texture) {
        int a = quad * QUAD;
        int b = a + STRIDE;
        int c = b + STRIDE;
        int d = c + STRIDE;
        float across = (vertices[c] - vertices[a]) * (vertices[d + 1] - vertices[b + 1])
                - (vertices[c + 1] - vertices[a + 1]) * (vertices[d] - vertices[b]);
        boolean front = across < 0;
        if (!front && kind.culled()) {
            return;
        }
        float facing = front ? 1 : -1;
        triangle(a, b, c, true, facing, kind, texture);
        triangle(a, c, d, false, facing, kind, texture);
    }

    /** @param withSeam whether the points on the side from a to b count; the two halves of a face share one side */
    private void triangle(int a, int b, int c, boolean withSeam, float facing, Kind kind, Texture texture) {
        float ax = vertices[a];
        float ay = vertices[a + 1];
        float bx = vertices[b];
        float by = vertices[b + 1];
        float cx = vertices[c];
        float cy = vertices[c + 1];
        float area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
        if (Math.abs(area) < 1e-6f) {
            return;
        }
        int fromX = Math.max(0, (int) Math.floor(Math.min(ax, Math.min(bx, cx))));
        int toX = Math.min(edge - 1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int fromY = Math.max(0, (int) Math.floor(Math.min(ay, Math.min(by, cy))));
        int toY = Math.min(edge - 1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
        boolean lit = kind != Kind.GLOW && kind != Kind.LIGHT;
        float threshold = kind.threshold();
        float lightA = lit ? shade(a, facing) : 1;
        float lightB = lit ? shade(b, facing) : 1;
        float lightC = lit ? shade(c, facing) : 1;
        int colorA = colors[a / STRIDE];
        int colorB = colors[b / STRIDE];
        int colorC = colors[c / STRIDE];
        for (int y = fromY; y <= toY; y++) {
            for (int x = fromX; x <= toX; x++) {
                float px = x + 0.5f;
                float py = y + 0.5f;
                float wb = ((px - ax) * (cy - ay) - (py - ay) * (cx - ax)) / area;
                float wc = ((bx - ax) * (py - ay) - (by - ay) * (px - ax)) / area;
                float wa = 1 - wb - wc;
                if (wa < 0 || wb < 0 || wc < 0 || wc == 0 && !withSeam) {
                    continue;
                }
                int at = y * edge + x;
                float z = wa * vertices[a + 2] + wb * vertices[b + 2] + wc * vertices[c + 2];
                if (z < depth[at]) {
                    continue;
                }
                int texel = texture == null ? -1 : texture.at(
                        wa * vertices[a + 3] + wb * vertices[b + 3] + wc * vertices[c + 3],
                        wa * vertices[a + 4] + wb * vertices[b + 4] + wc * vertices[c + 4]);
                float alpha = channel(colorA, colorB, colorC, wa, wb, wc, 24) * (texel >>> 24) / 255;
                if (alpha < threshold) {
                    continue;
                }
                float light = wa * lightA + wb * lightB + wc * lightC;
                blend(at, kind, alpha,
                        light * channel(colorA, colorB, colorC, wa, wb, wc, 16) * (texel >> 16 & 0xFF) / 255,
                        light * channel(colorA, colorB, colorC, wa, wb, wc, 8) * (texel >> 8 & 0xFF) / 255,
                        light * channel(colorA, colorB, colorC, wa, wb, wc, 0) * (texel & 0xFF) / 255);
                if (kind.opaque()) {
                    depth[at] = z;
                }
            }
        }
    }

    private void blend(int at, Kind kind, float alpha, float r, float g, float b) {
        float take = kind.opaque() ? 1 : alpha;
        float keep = kind == Kind.LIGHT ? 1 : 1 - take;
        red[at] = red[at] * keep + r * take;
        green[at] = green[at] * keep + g * take;
        blue[at] = blue[at] * keep + b * take;
        if (kind != Kind.LIGHT) {
            cover[at] = cover[at] * keep + take;
        }
    }

    /** 0..1, one channel of the corner colours at a point between them. */
    private static float channel(int a, int b, int c, float wa, float wb, float wc, int shift) {
        return (wa * (a >>> shift & 0xFF) + wb * (b >>> shift & 0xFF) + wc * (c >>> shift & 0xFF)) / 255;
    }

    private float shade(int vertex, float facing) {
        float x = vertices[vertex + 5] * facing;
        float y = vertices[vertex + 6] * facing;
        float z = vertices[vertex + 7] * facing;
        float sum = 0;
        for (float[] light : LIGHTS) {
            sum += Math.max(0, x * light[0] + y * light[1] + z * light[2]);
        }
        return Math.min(1, AMBIENT + DIFFUSE * sum);
    }

    private int[] reduced(int size) {
        int[] out = new int[size * size];
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                out[y * size + x] = mean(cover, x, y) << 24 | mean(red, x, y) << 16 | mean(green, x, y) << 8 | mean(blue, x, y);
            }
        }
        return out;
    }

    private int mean(float[] plane, int x, int y) {
        float sum = 0;
        for (int i = 0; i < SAMPLES * SAMPLES; i++) {
            sum += Math.min(1, plane[(y * SAMPLES + i / SAMPLES) * edge + x * SAMPLES + i % SAMPLES]);
        }
        return Math.round(sum / (SAMPLES * SAMPLES) * 255);
    }
}
