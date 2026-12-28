/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.floordrop.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Puts the parts of one floor drop together. On Galatea a drop is several displays beside each other,
 * three of them in the tester's report, and each one got a box of its own.
 *
 * <p>Pure, so it is tested without a game.
 */
public final class FloorDropGroups {

    /**
     * How far apart two parts of one drop may be when a block edge runs between them, in blocks. {@code ESTIMATED}: the real offsets were
     * never captured. Below one block on purpose, because the same part of two drops on neighbouring
     * blocks is exactly one block apart, so two drops never become one marker.
     */
    static final double MAX_SPREAD = 0.9;

    /** How far the centre may leave its block before the marker follows; more than an item bobs. */
    static final double STICK = 0.3;

    /** Lifts a drop lying exactly on a block's top edge into the block above it. */
    private static final double FLOOR_NUDGE = 0.05;

    private FloorDropGroups() {
    }

    /** One display, by entity id. */
    public record Part(int id, double x, double y, double z) {
        private BlockPos block() {
            return BlockPos.containing(x, y + FLOOR_NUDGE, z);
        }

        private double distance(Part other) {
            return Math.sqrt(Mth.square(x - other.x) + Mth.square(y - other.y) + Mth.square(z - other.z));
        }
    }

    /** The parts of one drop, and the block their centre lies in. */
    public record Group(List<Part> parts, BlockPos block) {
    }

    private record Pair(int a, int b, double distance, boolean sameBlock) {
    }

    /**
     * Parts in the same block belong together: a drop lies on a block of its own. After that, nearest
     * first, two groups join across a block edge only when every part of one is near every part of the
     * other, so neighbouring drops and rows of them stay apart.
     *
     * @param before the block each part was marked at last time, by entity id
     */
    public static List<Group> of(List<Part> parts, Map<Integer, BlockPos> before) {
        List<Pair> pairs = new ArrayList<>();
        List<List<Part>> groupOf = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            groupOf.add(new ArrayList<>(List.of(parts.get(i))));
            for (int j = 0; j < i; j++) {
                double distance = parts.get(i).distance(parts.get(j));
                boolean sameBlock = parts.get(i).block().equals(parts.get(j).block());
                if (sameBlock || distance <= MAX_SPREAD) {
                    pairs.add(new Pair(j, i, distance, sameBlock));
                }
            }
        }
        pairs.sort(Comparator.comparing(Pair::sameBlock).reversed().thenComparingDouble(Pair::distance));
        for (Pair pair : pairs) {
            List<Part> a = groupOf.get(pair.a());
            List<Part> b = groupOf.get(pair.b());
            if (a != b && (pair.sameBlock() || spread(a, b) <= MAX_SPREAD)) {
                a.addAll(b);
                groupOf.replaceAll(group -> group == b ? a : group);
            }
        }
        List<Group> out = new ArrayList<>();
        List<List<Part>> done = new ArrayList<>();
        for (List<Part> group : groupOf) {
            if (done.stream().noneMatch(other -> other == group)) {
                done.add(group);
                out.add(new Group(List.copyOf(group), block(group, before)));
            }
        }
        return out;
    }

    /** The largest distance between a part of one group and a part of the other. */
    static double spread(List<Part> a, List<Part> b) {
        double most = 0;
        for (Part one : a) {
            for (Part other : b) {
                most = Math.max(most, one.distance(other));
            }
        }
        return most;
    }

    private static BlockPos block(List<Part> group, Map<Integer, BlockPos> before) {
        double x = group.stream().mapToDouble(Part::x).average().orElseThrow();
        double y = group.stream().mapToDouble(Part::y).average().orElseThrow() + FLOOR_NUDGE;
        double z = group.stream().mapToDouble(Part::z).average().orElseThrow();
        for (Part part : group) {
            BlockPos last = before.get(part.id());
            if (last != null && holds(last.getX(), x) && holds(last.getY(), y) && holds(last.getZ(), z)) {
                return last;
            }
        }
        return BlockPos.containing(x, y, z);
    }

    private static boolean holds(int block, double centre) {
        return centre >= block - STICK && centre <= block + 1 + STICK;
    }
}
