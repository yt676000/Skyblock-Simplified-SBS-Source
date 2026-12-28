/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.puzzle.model;

import java.util.Arrays;
import java.util.List;

/**
 * The Water Board as plain data: the one vertical plane water runs through, read once from the world
 * and then only simulated. No Minecraft type appears here, so flow and planner are testable without a
 * game.
 *
 * <p>The board is two blocks thick. Each lever moves its material between the water plane and the
 * plane behind it, so one lever opens some cells and closes others at the same time: a material block
 * in the water plane is a {@linkplain #GROUP_BASE plug}, one behind it is a {@linkplain #BACK_BASE
 * retracted} block that comes forward. Both are relative to the lever states at capture.
 *
 * @param width       cells along the board
 * @param height      cells up, row 0 lowest
 * @param cells       {@code [x + width * y]}
 * @param outletColor colour index per cell, or -1; wetting such a cell reaches that gate
 * @param source      the cell the water starts from, or -1
 */
public record WaterGrid(int width, int height, byte[] cells, byte[] outletColor, int source) {

    public static final byte OPEN = 0;
    public static final byte SOLID = 1;
    /** {@code GROUP_BASE + k}: closed until lever group k is toggled. */
    public static final byte GROUP_BASE = 2;
    /** {@code BACK_BASE + k}: open until lever group k is toggled. */
    public static final byte BACK_BASE = 8;
    public static final int GROUPS = 6;

    public WaterGrid {
        if (cells.length != width * height || outletColor.length != cells.length) {
            throw new IllegalArgumentException("cells " + cells.length + " != " + width * height);
        }
    }

    public int index(int x, int y) {
        return x + width * y;
    }

    /** Whether water can stand in the cell once the groups in {@code toggled} have been switched. */
    public boolean open(int cell, int toggled) {
        byte c = cells[cell];
        if (c < GROUP_BASE) {
            return c == OPEN;
        }
        boolean plug = c < BACK_BASE;
        int group = plug ? c - GROUP_BASE : c - BACK_BASE;
        return (toggled >> group & 1) != 0 == plug;
    }

    /**
     * Joins the two layers of a board into its water plane. The water plane is the layer where every
     * material block of the other layer has an open cell in front of it; held for all 16 retracted
     * blocks of the 2026-12-28 capture, and for none the other way round.
     *
     * @param layers two layers of equal size holding {@link #OPEN}, {@link #SOLID} or a plug code
     * @return the water plane's cells and its layer number, or {@code null} when not exactly one
     *     layer fits
     */
    public static Plane join(byte[][] layers) {
        Plane found = null;
        for (int front = 0; front < layers.length; front++) {
            byte[] cells = layers[front].clone();
            byte[] back = layers[1 - front];
            boolean fits = true;
            for (int i = 0; i < cells.length && fits; i++) {
                if (back[i] >= GROUP_BASE) {
                    fits = cells[i] == OPEN;
                    cells[i] = (byte) (back[i] - GROUP_BASE + BACK_BASE);
                }
            }
            if (fits) {
                if (found != null) {
                    return null;
                }
                found = new Plane(front, cells);
            }
        }
        return found;
    }

    /** The water plane: which layer it is, and its cells. */
    public record Plane(int layer, byte[] cells) {
    }

    /** Every cell water could ever get to from {@code source} with any lever setting. */
    public static boolean[] reachable(int width, byte[] cells, int source) {
        boolean[] seen = new boolean[cells.length];
        int[] queue = new int[cells.length];
        int tail = 0;
        if (source >= 0 && cells[source] != SOLID) {
            seen[source] = true;
            queue[tail++] = source;
        }
        for (int head = 0; head < tail; head++) {
            int cell = queue[head];
            int x = cell % width;
            int[] next = {x > 0 ? cell - 1 : -1, x < width - 1 ? cell + 1 : -1, cell - width};
            for (int n : next) {
                if (n >= 0 && !seen[n] && cells[n] != SOLID) {
                    seen[n] = true;
                    queue[tail++] = n;
                }
            }
        }
        return seen;
    }

    /** Parses one layer drawn as text, top row first: {@code #} solid, {@code .} open, 0-5 a material. */
    public static byte[] parseLayer(List<String> rowsTopFirst) {
        int width = rowsTopFirst.get(0).length();
        int height = rowsTopFirst.size();
        byte[] cells = new byte[width * height];
        for (int row = 0; row < height; row++) {
            String line = rowsTopFirst.get(row);
            if (line.length() != width) {
                throw new IllegalArgumentException("ragged row " + row);
            }
            for (int x = 0; x < width; x++) {
                char c = line.charAt(x);
                if (c != '#' && c != '.' && (c < '0' || c > '5')) {
                    throw new IllegalArgumentException("unknown cell '" + c + "'");
                }
                cells[x + width * (height - 1 - row)] =
                        c == '#' ? SOLID : c == '.' ? OPEN : (byte) (GROUP_BASE + c - '0');
            }
        }
        return cells;
    }

    /** One layer as text in the {@link #parseLayer} alphabet, rows joined by {@code /}, for the log. */
    public static String dumpLayer(int width, byte[] cells) {
        StringBuilder out = new StringBuilder();
        for (int y = cells.length / width - 1; y >= 0; y--) {
            for (int x = 0; x < width; x++) {
                byte c = cells[x + width * y];
                out.append(c == OPEN ? '.' : c == SOLID ? '#' : (char) ('0' + c - GROUP_BASE));
            }
            out.append(y == 0 ? "" : "/");
        }
        return out.toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof WaterGrid g && width == g.width && height == g.height && source == g.source
                && Arrays.equals(cells, g.cells) && Arrays.equals(outletColor, g.outletColor);
    }

    @Override
    public int hashCode() {
        return 31 * Arrays.hashCode(cells) + source;
    }
}
