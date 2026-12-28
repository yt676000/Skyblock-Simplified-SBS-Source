/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.HypixelLocationApi;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.tick.Island;
import sbs.modid.client.core.util.SeenMemory;
import sbs.modid.client.skills.mining.logic.EffectiveBlockScanner;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds the Ender Nodes of The End the player can see, for {@code EnderNodeHighlight} to tint.
 *
 * <p>An Ender Node is an end stone or obsidian block that Hypixel swaps for purple terracotta
 * (community wiki, "Ender Nodes", read 2026-12-27; not checked in game yet). The block is all there is
 * to go by, so purple terracotta that is only scenery would be tinted as well.
 *
 * <p><b>Visible blocks only.</b> A node counts while one of its faces touches air and the straight line
 * from the eye to that face is free, tested every tick - the rule of {@link EffectiveBlockScanner},
 * with its functions. A node behind a wall is reported only if the player saw it in the last seconds
 * ({@code enderNodeRememberSeconds}). Nothing here aims or selects.
 */
public final class EnderNodeScanner {

    /**
     * Chunk columns indexed per tick. Asking a column costs one palette question per section; blocks are
     * read only in the few sections that hold purple terracotta at all.
     */
    private static final int COLUMNS_PER_TICK = 64;
    /** Chunks around the player looked through when the feature starts; later ones announce themselves. */
    private static final int SEED_CHUNKS = 16;
    /**
     * Blocks the lines of sight may cross per tick. The island's 36 nodes fit in it even with three
     * faces each at the far corner of the range; with more, the rest is tested on the next tick and keeps
     * its last answer until then. Measured cost: docs/features/ender-node-highlight.md.
     */
    private static final int MAX_STEPS = 42_000;
    /**
     * Ticks a new world is indexed before anything is shown. Right after a warp the tab list can still
     * name the island the player left, and the Hub has purple terracotta too.
     */
    static final int SETTLE_TICKS = 40;
    /** The island has 36 nodes at most; more than this is scenery. */
    private static final int MAX_NODES = 512;
    public static final int MIN_RADIUS = 8;
    public static final int MAX_RADIUS = 128;

    private static final Block NODE = Blocks.DYED_TERRACOTTA.pick(DyeColor.PURPLE);

    /**
     * A node and its visible faces, as a mask indexed like {@code Direction}. No faces means it was in
     * sight a moment ago and is remembered.
     */
    public record Node(long pos, int faces) {
    }

    private static final EnderNodeScanner INSTANCE = new EnderNodeScanner();

    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    /** Every purple terracotta block in the loaded chunks, kept up to date by the level's own events. */
    private final Set<Long> nodes = new LinkedHashSet<>();
    private final Set<Long> pendingChunks = new LinkedHashSet<>();
    /** The last answer per node in range, and the order they are asked in: longest unasked first. */
    private final Map<Long, Integer> faces = new LinkedHashMap<>();
    private final SeenMemory<Long, Long> seen = new SeenMemory<>();
    private List<Node> visible = List.of();
    private ClientLevel level;
    private int steps;
    private int loggedCount;
    private int ticksHere;

    private EnderNodeScanner() {
    }

    public static EnderNodeScanner getInstance() {
        return INSTANCE;
    }

    /** The nodes to tint this frame. Never null. */
    public List<Node> visible() {
        return visible;
    }

    public static boolean isNode(Block block) {
        return block == NODE;
    }

    /**
     * Whether the player is on The End. The tab list has to say so, and Hypixel's location event, which
     * arrives with the server switch, must not name another island. Pure.
     */
    static boolean onTheEnd(boolean tabSaysEnd, String apiIsland) {
        return tabSaysEnd && (apiIsland.isEmpty() || Island.END.displayName.equals(apiIsland));
    }

    /**
     * Indexes the chunks that arrived, then tests which nodes can be seen. The task also runs for a
     * moment after the player left The End, which is when the nodes are dropped.
     */
    public void onClientTick() {
        SBSConfig.VisualsSettings cfg = ConfigManager.getInstance().get().visuals;
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!cfg.enderNodes || player == null || minecraft.level == null
                || !onTheEnd(SkyBlockLocation.onIsland(Island.END.displayName),
                        HypixelLocationApi.currentIsland())) {
            clear();
            return;
        }
        if (level != minecraft.level) {
            clear();
            level = minecraft.level;
            seed(player.blockPosition());
        }
        index();
        if (++ticksHere <= SETTLE_TICKS) {
            return;
        }
        // A chunk the client holds but does not draw shows nothing, so its nodes are not in sight either.
        int radius = Math.min(Math.clamp(cfg.enderNodeRange, MIN_RADIUS, MAX_RADIUS),
                minecraft.options.getEffectiveRenderDistance() * 16);
        look(player.blockPosition(), radius, minecraft.gameRenderer.mainCamera().position());
        remember(player.blockPosition(), radius, cfg.enderNodeRememberSeconds * 1000L);
    }

    /** Leaving The End, a new world or the switch: positions of the old place mean nothing. */
    public void clear() {
        if (level == null) {
            return;
        }
        level = null;
        nodes.clear();
        pendingChunks.clear();
        faces.clear();
        seen.clear();
        visible = List.of();
        loggedCount = 0;
        ticksHere = 0;
    }

    /** What is loaded already will not announce itself any more. Nearest chunks first. */
    private void seed(BlockPos around) {
        int x = SectionPos.blockToSectionCoord(around.getX());
        int z = SectionPos.blockToSectionCoord(around.getZ());
        for (int ring = 0; ring <= SEED_CHUNKS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring && level.hasChunk(x + dx, z + dz)) {
                        pendingChunks.add(ChunkPos.pack(x + dx, z + dz));
                    }
                }
            }
        }
    }

    public void onChunkLoaded(ChunkPos pos) {
        if (level != null) {
            pendingChunks.add(pos.pack());
        }
    }

    public void onChunkUnloaded(ChunkPos pos) {
        if (level != null) {
            pendingChunks.remove(pos.pack());
            forget(pos.x(), pos.z());
        }
    }

    /** A block the server changed: a node that spawned or was mined counts from this tick on. */
    public void onBlockChanged(BlockPos pos, BlockState state) {
        if (level == null) {
            return;
        }
        if (!isNode(state.getBlock())) {
            nodes.remove(pos.asLong());
        } else if (nodes.size() < MAX_NODES) {
            nodes.add(pos.asLong());
        }
    }

    private void forget(int chunkX, int chunkZ) {
        nodes.removeIf(node -> SectionPos.blockToSectionCoord(BlockPos.getX(node)) == chunkX
                && SectionPos.blockToSectionCoord(BlockPos.getZ(node)) == chunkZ);
    }

    private void index() {
        Iterator<Long> chunks = pendingChunks.iterator();
        for (int i = 0; i < COLUMNS_PER_TICK && chunks.hasNext(); i++) {
            long key = chunks.next();
            chunks.remove();
            forget(ChunkPos.getX(key), ChunkPos.getZ(key));
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
            if (chunk != null) {
                indexColumn(chunk);
            }
        }
        if (pendingChunks.isEmpty() && nodes.size() > loggedCount) {
            loggedCount = nodes.size();
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][EnderNodes] {} purple terracotta block(s) loaded",
                    loggedCount);
        }
    }

    private void indexColumn(LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            if (section == null || section.hasOnlyAir()
                    || !section.getStates().maybeHas(state -> isNode(state.getBlock()))) {
                continue;
            }
            int baseY = SectionPos.sectionToBlockCoord(level.getMinSectionY() + s);
            for (int i = 0; i < 4096 && nodes.size() < MAX_NODES; i++) {
                int x = i & 15;
                int y = i >> 8;
                int z = i >> 4 & 15;
                if (isNode(section.getBlockState(x, y, z).getBlock())) {
                    nodes.add(BlockPos.asLong(chunk.getPos().getMinBlockX() + x, baseY + y,
                            chunk.getPos().getMinBlockZ() + z));
                }
            }
        }
    }

    /** Whether a block lies in the cube of the chosen range. Pure. */
    static boolean inRange(BlockPos centre, BlockPos pos, int radius) {
        return Math.abs(pos.getX() - centre.getX()) <= radius && Math.abs(pos.getY() - centre.getY()) <= radius
                && Math.abs(pos.getZ() - centre.getZ()) <= radius;
    }

    private void look(BlockPos player, int radius, Vec3 eye) {
        faces.keySet().removeIf(node -> !nodes.contains(node)
                || !inRange(player, cursor.set(node.longValue()), radius));
        steps = 0;
        // Nodes nobody has asked about yet come first, so a new one is not kept waiting.
        for (long node : nodes) {
            if (steps < MAX_STEPS && !faces.containsKey(node)
                    && inRange(player, cursor.set(node), radius)) {
                faces.put(node, test(node, eye));
            }
        }
        for (long node : List.copyOf(faces.keySet())) {
            if (steps >= MAX_STEPS) {
                break;
            }
            faces.remove(node);
            faces.put(node, test(node, eye));
        }
    }

    /** Publishes the nodes in sight, and those that were a moment ago. A mined node is gone at once. */
    private void remember(BlockPos player, int radius, long limitMs) {
        long now = System.currentTimeMillis();
        List<Node> out = new ArrayList<>();
        faces.forEach((node, mask) -> {
            if (mask != 0) {
                seen.see(node, node, now);
                out.add(new Node(node, mask));
            }
        });
        seen.forgetIf(node -> !nodes.contains(node));
        for (long node : seen.outOfSight(now, limitMs)) {
            if (inRange(player, cursor.set(node), radius)) {
                out.add(new Node(node, 0));
            }
        }
        visible = out;
    }

    private int test(long node, Vec3 eye) {
        return visibleFaces(eye.x, eye.y, eye.z, BlockPos.getX(node), BlockPos.getY(node), BlockPos.getZ(node),
                (x, y, z) -> level.getBlockState(cursor.set(x, y, z)).isAir(),
                (x, y, z) -> {
                    steps++;
                    return level.getBlockState(cursor.set(x, y, z)).canOcclude();
                });
    }

    /**
     * The faces of the block at (x, y, z) that touch air, look towards the eye and have a free line to
     * it. Zero means the player cannot see the block. Pure.
     */
    static int visibleFaces(double eyeX, double eyeY, double eyeZ, int x, int y, int z,
                            EffectiveBlockScanner.AirTest air, EffectiveBlockScanner.OpaqueTest opaque) {
        int exposed = EffectiveBlockScanner.exposedFaces(x, y, z, air);
        int out = 0;
        for (int f = 0; f < 6; f++) {
            if ((exposed & (1 << f)) == 0) {
                continue;
            }
            int nx = EffectiveBlockScanner.FACE_DX[f];
            int ny = EffectiveBlockScanner.FACE_DY[f];
            int nz = EffectiveBlockScanner.FACE_DZ[f];
            // The face's centre, nudged into the air in front of it.
            double fx = x + 0.5 + nx * 0.52;
            double fy = y + 0.5 + ny * 0.52;
            double fz = z + 0.5 + nz * 0.52;
            if ((eyeX - fx) * nx + (eyeY - fy) * ny + (eyeZ - fz) * nz > 0
                    && EffectiveBlockScanner.lineClear(eyeX, eyeY, eyeZ, fx, fy, fz, opaque)) {
                out |= 1 << f;
            }
        }
        return out;
    }
}
