/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.puzzle.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.dungeons.puzzle.model.PuzzleHighlight;
import sbs.modid.client.dungeons.puzzle.model.PuzzleType;
import sbs.modid.client.dungeons.puzzle.model.WaterGrid;
import sbs.modid.client.dungeons.puzzle.model.WaterPlan;
import sbs.modid.client.dungeons.run.logic.DungeonRoomBorders;
import sbs.modid.client.dungeons.run.logic.DungeonRoomTracker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Water Board: which levers to set, when to start the water, and which levers to throw while it runs,
 * so that one start opens every closed gate. It only marks levers; the player throws them.
 *
 * <p>The room is read by block type inside {@link DungeonRoomTracker#borders()}, never from a table of
 * boards. The board becomes a {@link WaterGrid}, {@link WaterPlanner} looks for a plan on a worker, and
 * {@link WaterRun} follows the real water while it flows.
 *
 * <p><b>Confirmed by the 2026-12-28 capture:</b> the material next to a lever is the one it moves, the
 * water starts above the seventh lever in the top row, and the flow. <b>Not yet confirmed:</b> how a
 * closed gate looks and that each outlet has its gate's wool below it. Both are read by a rule that
 * must fit completely (five outlets, three closed gates on entry), otherwise nothing is drawn and the
 * log says why.
 *
 * <p>The room is scanned on entry and again each time the board has run dry; the scan is budgeted per
 * tick. In between only the levers are polled, and the board while water is on it.
 */
public final class WaterBoardSolver implements PuzzleStrategy {

    /** The lever-group materials, in the order of the {@link WaterGrid} group number. */
    private static final Block[] MATERIALS = {
            Blocks.GOLD_BLOCK, Blocks.EMERALD_BLOCK, Blocks.COAL_BLOCK,
            Blocks.DIAMOND_BLOCK, Blocks.QUARTZ_BLOCK, Blocks.TERRACOTTA};
    private static final List<String> MATERIAL_NAMES =
            List.of("gold", "emerald", "coal", "diamond", "quartz", "terracotta");
    /** The five gate colours. The room has grey wool as well, which is no gate. */
    private static final List<String> GATES = List.of("purple", "orange", "blue", "lime", "red");
    private static final int ALL_GATES = (1 << GATES.size()) - 1;
    /** Gates closed when nobody has touched the room. */
    private static final int CLOSED_AT_START = 3;

    private static final int SCAN_BUDGET = 4096;
    /** Scanned layers around the door-floor Y. */
    private static final int SCAN_BELOW = 20;
    private static final int SCAN_ABOVE = 20;
    private static final int POLL_INTERVAL = 5;
    private static final int SETTLE_TICKS = 40;
    /** Ticks a dry board is left alone before it is read again, so moving blocks have arrived. */
    private static final int REST_TICKS = 20;
    /** How close to a lever a material block is that lever's label. */
    private static final int LABEL_REACH = 2;
    /** The board is read this far past its outermost materials: its walls and outlets lie outside. */
    private static final int MARGIN = 1;
    private static final int MARGIN_BELOW = 4;
    private static final int MAX_WIDTH = 31;
    private static final int WATER_LEVER = -1;

    private record Placed(BlockPos pos, int kind) {
    }

    private DungeonRoomBorders.Borders scanBorders;
    private int scanCursor;
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();

    private final List<BlockPos> levers = new ArrayList<>();
    /** Every material block of the room; kind is the group. */
    private final List<Placed> materials = new ArrayList<>();
    /** Every block of gate-coloured wool; kind is the {@link #GATES} number. */
    private final List<Placed> wool = new ArrayList<>();
    /** Per lever its group, or {@link #WATER_LEVER}. */
    private int[] leverGroup = new int[0];
    private boolean[] powered = new boolean[0];
    private int waterLever = -1;

    // The board box in the world, and which of its two layers holds the water.
    private boolean alongX;
    private int minAlong;
    private int minY;
    private int planeAcross;

    /** The board, or {@code null} when the room could not be read completely. */
    private WaterGrid board;
    private int toggled;
    private int wanted;
    private WaterPlan plan;
    private WaterRun run;
    /** Set once the room showed exactly {@link #CLOSED_AT_START} closed gates; later scans see fewer. */
    private boolean gatesUnderstood;
    /** Raised with every scan and reset, so a plan computed for an older board is dropped. */
    private int generation;

    private int pollCountdown;
    private int dryTicks;
    private boolean sawWater;
    /** Ticks until the board is logged after a lever; -1 while nothing is pending. */
    private int settleCountdown = -1;
    private String pendingFlip;
    private boolean lostLogged;
    private List<PuzzleHighlight> shown = List.of();

    @Override
    public PuzzleType type() {
        return PuzzleType.WATER_BOARD;
    }

    @Override
    public void onTick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        DungeonRoomBorders.Borders borders = DungeonRoomTracker.getInstance().borders();
        if (level == null || borders == null) {
            return;
        }
        if (borders != scanBorders) {
            reset();
            scanBorders = borders;
        }
        if (scanCursor >= 0) {
            scanStep(level, borders);
            return;
        }
        if (run != null) {
            run.tick();
        }
        boolean active = run != null || waterOn();
        boolean poll = --pollCountdown <= 0;
        if (poll) {
            pollCountdown = POLL_INTERVAL;
        }
        if (poll || active) {
            pollLevers(level);
        }
        if (board != null) {
            followWater(level, poll);
        }
        if (settleCountdown > 0 && --settleCountdown == 0) {
            settleCountdown = -1;
            logBoard(level);
        }
        if (scanCursor < 0) {
            shown = build();
        }
    }

    // ------------------------------------------------------------------
    // Reading the room
    // ------------------------------------------------------------------

    private void scanStep(ClientLevel level, DungeonRoomBorders.Borders borders) {
        int bx = borders.min().getX();
        int bz = borders.min().getZ();
        int sizeX = borders.max().getX() - bx + 1;
        int columns = sizeX * (borders.max().getZ() - bz + 1);
        int floor = borders.min().getY();
        int budget = SCAN_BUDGET;
        while (scanCursor < columns && budget > 0) {
            int x = bx + scanCursor % sizeX;
            int z = bz + scanCursor / sizeX;
            scanCursor++;
            probe.set(x, floor, z);
            if (!borders.contains(probe)) {
                continue;
            }
            for (int y = floor - SCAN_BELOW; y <= floor + SCAN_ABOVE; y++) {
                probe.set(x, y, z);
                classify(level.getBlockState(probe));
            }
            budget -= SCAN_BELOW + SCAN_ABOVE + 1;
        }
        if (scanCursor >= columns) {
            scanCursor = -1;
            finishScan(level);
        }
    }

    private void classify(BlockState state) {
        if (state.is(Blocks.LEVER)) {
            levers.add(probe.immutable());
        } else if (state.is(BlockTags.WOOL)) {
            int gate = gate(state);
            if (gate >= 0) {
                wool.add(new Placed(probe.immutable(), gate));
            }
        } else {
            int group = material(state);
            if (group >= 0) {
                materials.add(new Placed(probe.immutable(), group));
            }
        }
    }

    private static int material(BlockState state) {
        for (int i = 0; i < MATERIALS.length; i++) {
            if (state.is(MATERIALS[i])) {
                return i;
            }
        }
        return -1;
    }

    /** The gate number of a wool block, from {@code "block.minecraft.purple_wool"}; -1 for no gate. */
    private static int gate(BlockState state) {
        String id = state.getBlock().getDescriptionId();
        String name = id.substring(id.lastIndexOf('.') + 1);
        return name.endsWith("_wool") ? GATES.indexOf(name.substring(0, name.length() - 5)) : -1;
    }

    private void finishScan(ClientLevel level) {
        powered = new boolean[levers.size()];
        for (int i = 0; i < powered.length; i++) {
            powered[i] = isPowered(level, levers.get(i));
        }
        String problem = readBoard(level);
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: levers={} powered={} wool={} -> {}",
                describeLevers(), Arrays.toString(powered), describeWool(level),
                problem == null ? "board read, closed gates " + gateNames(wanted) : "nothing shown: " + problem);
        if (problem != null) {
            board = null;
        } else if (wanted != 0) {
            requestPlan();
        }
    }

    /** Fills the board fields; returns what is missing, or {@code null} when everything was read. */
    private String readBoard(ClientLevel level) {
        String problem = matchLevers();
        if (problem != null) {
            return problem;
        }
        int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] max = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Placed block : materials) {
            if (leverNear(block.pos()) < 0) {
                int[] at = {block.pos().getX(), block.pos().getY(), block.pos().getZ()};
                for (int i = 0; i < 3; i++) {
                    min[i] = Math.min(min[i], at[i]);
                    max[i] = Math.max(max[i], at[i]);
                }
            }
        }
        if (min[0] > max[0]) {
            return "no board materials";
        }
        alongX = max[0] - min[0] >= max[2] - min[2];
        int along = alongX ? 0 : 2;
        int across = 2 - along;
        if (max[across] - min[across] != 1) {
            return "board is " + (max[across] - min[across] + 1) + " blocks thick, expected 2";
        }
        BlockPos water = levers.get(waterLever);
        int centre = alongX ? water.getX() : water.getZ();
        int half = Math.max(Math.abs(min[along] - centre), Math.abs(max[along] - centre)) + MARGIN;
        int width = 2 * half + 1;
        if (width > MAX_WIDTH) {
            return "board would be " + width + " blocks wide";
        }
        minAlong = centre - half;
        minY = min[1] - MARGIN_BELOW;
        int height = max[1] - minY + 1;
        byte[][] layers = new byte[2][width * height];
        boolean standing = false;
        for (int layer = 0; layer < 2; layer++) {
            planeAcross = min[across] + layer;
            for (int i = 0; i < layers[layer].length; i++) {
                BlockState state = level.getBlockState(cell(i, width));
                int group = material(state);
                boolean wet = state.is(Blocks.WATER);
                standing |= wet;
                layers[layer][i] = group >= 0 ? (byte) (WaterGrid.GROUP_BASE + group)
                        : state.isAir() || wet ? WaterGrid.OPEN : WaterGrid.SOLID;
            }
        }
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: box along {}={}.. y={}.. across={} width={} "
                        + "layer={} layer1={}", alongX ? "x" : "z", minAlong, minY, min[across], width,
                WaterGrid.dumpLayer(width, layers[0]), WaterGrid.dumpLayer(width, layers[1]));
        WaterGrid.Plane plane = WaterGrid.join(layers);
        if (plane == null) {
            return "cannot tell which layer the water runs in";
        }
        planeAcross = min[across] + plane.layer();
        int source = half + width * (height - 1);
        if (plane.cells()[source] == WaterGrid.SOLID) {
            return "no opening above the water lever";
        }
        byte[] outlets = new byte[width * height];
        int mapped = readOutlets(level, plane.cells(), width, source, outlets);
        if (mapped != ALL_GATES) {
            return "outlets found only for " + gateNames(mapped);
        }
        int closed = closedGates(level, min[across]);
        int count = Integer.bitCount(closed);
        gatesUnderstood |= count == CLOSED_AT_START;
        if (!gatesUnderstood || count > CLOSED_AT_START) {
            return "expected " + CLOSED_AT_START + " closed gates, read " + gateNames(closed);
        }
        toggled = 0;
        wanted = closed;
        board = new WaterGrid(width, height, plane.cells(), outlets, source);
        sawWater = standing || waterOn();
        return null;
    }

    /** Names each lever's group by the material block beside it; the one without is the water lever. */
    private String matchLevers() {
        leverGroup = new int[levers.size()];
        Arrays.fill(leverGroup, WATER_LEVER);
        waterLever = -1;
        for (Placed block : materials) {
            int lever = leverNear(block.pos());
            if (lever >= 0) {
                if (leverGroup[lever] != WATER_LEVER && leverGroup[lever] != block.kind()) {
                    return "lever " + levers.get(lever).toShortString() + " has two materials beside it";
                }
                leverGroup[lever] = block.kind();
            }
        }
        int groups = 0;
        for (int i = 0; i < leverGroup.length; i++) {
            if (leverGroup[i] != WATER_LEVER) {
                groups |= 1 << leverGroup[i];
            } else if (waterLever < 0) {
                waterLever = i;
            } else {
                return "two levers without a material";
            }
        }
        return levers.size() == MATERIALS.length + 1 && groups == (1 << MATERIALS.length) - 1 && waterLever >= 0
                ? null : "levers do not match the six materials";
    }

    private int leverNear(BlockPos pos) {
        for (int i = 0; i < levers.size(); i++) {
            BlockPos lever = levers.get(i);
            if (Math.abs(pos.getX() - lever.getX()) <= LABEL_REACH && Math.abs(pos.getY() - lever.getY()) <= LABEL_REACH
                    && Math.abs(pos.getZ() - lever.getZ()) <= LABEL_REACH) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Marks every cell where water comes to rest above gate-coloured wool. Returns the colours found.
     */
    private int readOutlets(ClientLevel level, byte[] cells, int width, int source, byte[] outlets) {
        Arrays.fill(outlets, (byte) -1);
        boolean[] reachable = WaterGrid.reachable(width, cells, source);
        int found = 0;
        for (int i = 0; i < cells.length; i++) {
            if (!reachable[i] || i >= width && cells[i - width] != WaterGrid.SOLID) {
                continue;
            }
            cell(i, width);
            for (int down = 0; down < SCAN_BELOW; down++) {
                BlockState state = level.getBlockState(probe.move(0, -1, 0));
                int gate = state.is(BlockTags.WOOL) ? gate(state) : -1;
                if (gate >= 0) {
                    outlets[i] = (byte) gate;
                    found |= 1 << gate;
                    break;
                }
            }
        }
        return found;
    }

    /**
     * The gates standing in the way: wool outside the board with air on two opposite sides. Wool that
     * is drawn back into the wall or floor has none. Unconfirmed, hence the count check by the caller.
     */
    private int closedGates(ClientLevel level, int boardAcross) {
        int closed = 0;
        for (Placed block : wool) {
            int across = alongX ? block.pos().getZ() : block.pos().getX();
            if ((across < boardAcross || across > boardAcross + 1) && standsFree(level, block.pos())) {
                closed |= 1 << block.kind();
            }
        }
        return closed;
    }

    private boolean standsFree(ClientLevel level, BlockPos pos) {
        return isAir(level, pos, Direction.NORTH) && isAir(level, pos, Direction.SOUTH)
                || isAir(level, pos, Direction.WEST) && isAir(level, pos, Direction.EAST);
    }

    private boolean isAir(ClientLevel level, BlockPos pos, Direction side) {
        return level.getBlockState(beside.setWithOffset(pos, side)).isAir();
    }

    /** Points {@link #probe} at a board cell. */
    private BlockPos cell(int index, int width) {
        int along = minAlong + index % width;
        int y = minY + index / width;
        return alongX ? probe.set(along, y, planeAcross) : probe.set(planeAcross, y, along);
    }

    // ------------------------------------------------------------------
    // Planning and following
    // ------------------------------------------------------------------

    private void requestPlan() {
        int asked = generation;
        WaterGrid grid = board;
        int gates = wanted;
        SbsExecutors.compute(() -> grid, g -> java.util.Optional.ofNullable(WaterPlanner.plan(g, gates, 0)),
                found -> {
                    if (asked != generation) {
                        return;
                    }
                    plan = found.orElse(null);
                    SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: plan for {}: {}", gateNames(gates),
                            plan == null ? "none found, nothing shown" : describePlan());
                }, Minecraft.getInstance());
    }

    private void pollLevers(ClientLevel level) {
        for (int i = 0; i < powered.length; i++) {
            boolean now = isPowered(level, levers.get(i));
            if (now == powered[i]) {
                continue;
            }
            powered[i] = now;
            int group = i < leverGroup.length ? leverGroup[i] : WATER_LEVER;
            pendingFlip = "lever " + levers.get(i).toShortString() + " (" + leverName(i) + ") -> " + (now ? "on" : "off");
            settleCountdown = SETTLE_TICKS;
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: {} at water tick {}", pendingFlip,
                    run == null ? "-" : run.now());
            if (group != WATER_LEVER) {
                toggled ^= 1 << group;
                if (run != null) {
                    run.flipped(group);
                }
            }
        }
    }

    /**
     * Starts the run when the source fills, compares it with the real water, and reads the room again
     * once the board is dry.
     */
    private void followWater(ClientLevel level, boolean poll) {
        boolean source = level.getBlockState(cell(board.source(), board.width())).is(Blocks.WATER);
        if (source && !sawWater) {
            sawWater = true;
            lostLogged = false;
            run = new WaterRun(board, toggled, plan, wanted);
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: water started");
        }
        if (!poll || !sawWater && !waterOn()) {
            return;
        }
        boolean[] wet = readWater(level);
        boolean any = false;
        for (boolean w : wet) {
            any |= w;
        }
        if (any && !sawWater) {
            // Water that did not begin at the source we worked out: wait for a dry board.
            sawWater = true;
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: water does not start above the lever, "
                    + "nothing shown: {}", waterMap(wet));
        }
        if (run != null && source && waterOn()) {
            run.observe(wet);
            if (run.lost() != null && !lostLogged) {
                lostLogged = true;
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: plan dropped at water tick {}: {} "
                        + "real={} simulated={}", run.now(), run.lost(), waterMap(wet), waterMap(run.simulated()));
            }
        }
        dryTicks = any || waterOn() ? 0 : dryTicks + POLL_INTERVAL;
        if (sawWater && dryTicks >= REST_TICKS) {
            rescan();
        }
    }

    private boolean[] readWater(ClientLevel level) {
        boolean[] wet = new boolean[board.cells().length];
        for (int i = 0; i < wet.length; i++) {
            wet[i] = level.getBlockState(cell(i, board.width())).is(Blocks.WATER);
        }
        return wet;
    }

    private boolean waterOn() {
        return waterLever >= 0 && waterLever < powered.length && powered[waterLever];
    }

    private static boolean isPowered(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.LEVER) && state.getValue(LeverBlock.POWERED);
    }

    // ------------------------------------------------------------------
    // Output
    // ------------------------------------------------------------------

    /** What to draw this tick; see {@link WaterRun} for when a running plan is dropped. */
    private List<PuzzleHighlight> build() {
        if (board == null || plan == null) {
            return List.of();
        }
        List<PuzzleHighlight> out = new ArrayList<>();
        if (run != null) {
            addTimed(out, run.remaining(), run.now());
            return out;
        }
        if (sawWater) {
            return List.of();
        }
        int flips = toggled ^ plan.toggledAtStart();
        if (flips != 0 && waterOn()) {
            return List.of();   // started too early; the run decides once the water is there
        }
        for (int group = 0; group < MATERIALS.length; group++) {
            if ((flips >> group & 1) != 0) {
                out.add(mark(leverOf(group), true, "Flip"));
            }
        }
        if (flips == 0) {
            if (!waterOn()) {
                out.add(mark(waterLever, true, "Start water"));
            }
            addTimed(out, plan.steps(), -1);
        }
        return out;
    }

    /** The timed levers in order: a countdown while the water runs, their time before it does. */
    private void addTimed(List<PuzzleHighlight> out, List<WaterPlan.Step> steps, int now) {
        int number = plan.steps().size() - steps.size();
        for (int i = 0; i < steps.size(); i++) {
            WaterPlan.Step step = steps.get(i);
            int left = step.tick() - Math.max(0, now);
            String when = now < 0 ? "after " + seconds(left) : left > 0 ? "in " + seconds(left) : "now";
            out.add(mark(leverOf(step.group()), now >= 0 && i == 0, (number + i + 1) + ". " + when));
        }
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.1fs", ticks / 20.0);
    }

    private int leverOf(int group) {
        for (int i = 0; i < leverGroup.length; i++) {
            if (leverGroup[i] == group) {
                return i;
            }
        }
        return waterLever;
    }

    private PuzzleHighlight mark(int lever, boolean strong, String label) {
        AABB box = new AABB(levers.get(lever));
        int color = PuzzleSettings.argb(PuzzleType.WATER_BOARD);
        return strong ? PuzzleHighlight.answer(box, color, label) : PuzzleHighlight.context(box, color, label);
    }

    @Override
    public List<PuzzleHighlight> highlights() {
        return shown;
    }

    // ------------------------------------------------------------------
    // Log
    // ------------------------------------------------------------------

    private void logBoard(ClientLevel level) {
        if (board != null) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Puzzle] waterboard: {} settled, powered={} water={}", pendingFlip,
                    Arrays.toString(powered), waterMap(readWater(level)));
        }
    }

    /** The water plane as wet ({@code ~}), open ({@code .}) and closed ({@code #}), top row first. */
    private String waterMap(boolean[] wet) {
        StringBuilder out = new StringBuilder();
        for (int y = board.height() - 1; y >= 0; y--) {
            for (int x = 0; x < board.width(); x++) {
                int i = board.index(x, y);
                out.append(wet[i] ? '~' : board.open(i, toggled) ? '.' : '#');
            }
            out.append(y == 0 ? "" : "/");
        }
        return out.toString();
    }

    private String leverName(int lever) {
        return lever >= leverGroup.length || leverGroup[lever] == WATER_LEVER ? "water"
                : MATERIAL_NAMES.get(leverGroup[lever]);
    }

    private String describeLevers() {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < levers.size(); i++) {
            out.append(i == 0 ? "" : "; ").append(leverName(i)).append(' ').append(levers.get(i).toShortString());
        }
        return out.append(']').toString();
    }

    /** Every gate-coloured wool block with its place, {@code *} when it stands free. */
    private String describeWool(ClientLevel level) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < Math.min(wool.size(), 150); i++) {
            Placed block = wool.get(i);
            out.append(i == 0 ? "" : "; ").append(GATES.get(block.kind())).append(' ')
                    .append(block.pos().toShortString()).append(standsFree(level, block.pos()) ? "*" : "");
        }
        return out.append("] (").append(wool.size()).append(')').toString();
    }

    private String describePlan() {
        StringBuilder out = new StringBuilder("switch first [");
        for (int group = 0; group < MATERIALS.length; group++) {
            if ((plan.toggledAtStart() >> group & 1) != 0) {
                out.append(' ').append(MATERIAL_NAMES.get(group));
            }
        }
        out.append(" ], start water");
        for (WaterPlan.Step step : plan.steps()) {
            out.append(", ").append(MATERIAL_NAMES.get(step.group())).append(" after ").append(seconds(step.tick()));
        }
        return out.append(", done after ").append(seconds(plan.doneTick())).toString();
    }

    private static List<String> gateNames(int mask) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < GATES.size(); i++) {
            if ((mask >> i & 1) != 0) {
                names.add(GATES.get(i));
            }
        }
        return names;
    }

    // ------------------------------------------------------------------
    // Reset
    // ------------------------------------------------------------------

    /** Reads the room afresh; what is known about the gates stays. */
    private void rescan() {
        generation++;
        scanCursor = 0;
        levers.clear();
        materials.clear();
        wool.clear();
        leverGroup = new int[0];
        powered = new boolean[0];
        waterLever = -1;
        board = null;
        toggled = 0;
        wanted = 0;
        plan = null;
        run = null;
        pollCountdown = 0;
        dryTicks = 0;
        sawWater = false;
        settleCountdown = -1;
        pendingFlip = null;
        lostLogged = false;
        shown = List.of();
    }

    @Override
    public void reset() {
        rescan();
        scanBorders = null;
        gatesUnderstood = false;
    }
}
