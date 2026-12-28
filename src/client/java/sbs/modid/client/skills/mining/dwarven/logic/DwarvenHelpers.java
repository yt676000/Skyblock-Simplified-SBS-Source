/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.mining.dwarven.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig.MiningHelpersSettings;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.pathfinding.MarkerBox;
import sbs.modid.client.core.pathfinding.Waypoint;
import sbs.modid.client.core.pathfinding.WaypointStore;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.helper.map.logic.MapDatabase;
import sbs.modid.client.helper.map.model.IslandMap;
import sbs.modid.client.helper.map.model.MapLocation;
import sbs.modid.client.helper.npc.SkyblockNpcs;
import sbs.modid.client.skills.mining.logic.MiningTracker;
import sbs.modid.client.skills.mining.model.Commission;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dwarven Mines helpers around commissions: where to claim a finished one, where the Mithril
 * Gourmand wants his mithril from, and the answers to the Fetchur and Puzzler dailies.
 *
 * <p>Display only: it publishes markers and prints lines, nothing walks, clicks or sends a command.
 */
public final class DwarvenHelpers {

    private static final DwarvenHelpers INSTANCE = new DwarvenHelpers();

    private static final String DWARVEN_MINES = "Dwarven Mines";
    private static final long TICK_MS = 500L;
    /** The event runs ten minutes; past this its end line was missed. */
    private static final long GOURMAND_MS = 11L * 60_000L;
    /** An unbroken puzzle block stays marked this long. */
    private static final long PUZZLE_MS = 5L * 60_000L;
    private static final int SPOT_FADE = 8;
    private static final int MAX_DROP = 4;

    private final GourmandLines gourmandLines = new GourmandLines();
    private long lastTickAt;
    private SkyblockNpcs.Npc claimAt;
    private Waypoint claimMarker;
    private long gourmandUntil;
    private long puzzleUntil;
    private BlockPos puzzleBlock;
    private BlockState puzzleState;

    private DwarvenHelpers() {
    }

    public static DwarvenHelpers getInstance() {
        return INSTANCE;
    }

    private static MiningHelpersSettings cfg() {
        return ConfigManager.getInstance().get().miningHelpers;
    }

    // ------------------------------------------------------------------ chat

    public void onChat(String text) {
        MiningHelpersSettings cfg = cfg();
        if (!cfg.enabled || !SkyBlockLocation.onIsland(DWARVEN_MINES)) {
            return;
        }
        String plain = PlainText.strip(text);
        long now = System.currentTimeMillis();
        GourmandLines.Reading reading = gourmandLines.read(plain, now);
        if (reading.kind() == GourmandLines.Kind.ENDED) {
            clearGourmand();
        } else if (reading.kind() == GourmandLines.Kind.ZONE && cfg.gourmandArea) {
            markGourmand(reading.zone(), now);
        }
        if (cfg.fetchurSolver) {
            solveFetchur(plain);
        }
        if (cfg.puzzlerSolver) {
            solvePuzzler(plain, now);
        }
    }

    private static void solveFetchur(String plain) {
        String riddle = FetchurRiddle.riddle(plain);
        if (riddle == null) {
            return;
        }
        String answer = FetchurRiddle.answer(riddle);
        if (answer == null) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Fetchur] unknown riddle '{}'", riddle);
            SBSChat.send(Component.literal(" §7Fetchur's riddle is not one of the known twelve."));
            return;
        }
        SBSChat.send(Component.literal(" §7Fetchur wants §a" + answer));
    }

    private void solvePuzzler(String plain, long now) {
        BlockPos block = PuzzlerArrows.solve(plain);
        ClientLevel level = Minecraft.getInstance().level;
        if (block == null || level == null) {
            return;
        }
        puzzleBlock = block;
        puzzleState = level.getBlockState(block);
        puzzleUntil = now + PUZZLE_MS;
        Waypoint marker = marker("Break this block", block, Waypoint.SOURCE_PUZZLER);
        WaypointStore.setTransient(Waypoint.SOURCE_PUZZLER, List.of(marker));
        SBSChat.send(Component.literal(" §7Puzzler: break the marked block."));
    }

    private void markGourmand(String zone, long now) {
        List<Waypoint> markers = new ArrayList<>(2);
        IslandMap map = MapDatabase.byId("dwarven_mines");
        MapLocation place = map == null ? null : placeOf(zone, map.locations);
        if (place != null) {
            Waypoint marker = marker("Tasty Mithril: " + place.name, place.commissionPos(),
                    Waypoint.SOURCE_GOURMAND);
            marker.fadeWithin = SPOT_FADE;
            markers.add(marker);
        } else {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Gourmand] no place known for zone '{}'", zone);
        }
        SkyblockNpcs.Npc don = SkyblockNpcs.find("Don Expresso");
        if (don != null) {
            markers.add(marker(don.name(), BlockPos.containing(don.x(), don.y(), don.z()),
                    Waypoint.SOURCE_GOURMAND));
        }
        gourmandUntil = now + GOURMAND_MS;
        WaypointStore.setTransient(Waypoint.SOURCE_GOURMAND, markers);
    }

    /** The map's place with exactly that name; a near miss would mark the wrong end of the island. */
    static MapLocation placeOf(String zone, List<MapLocation> places) {
        for (MapLocation place : places) {
            if (zone.equalsIgnoreCase(place.name)) {
                return place;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ tick

    public void onClientTick() {
        long now = System.currentTimeMillis();
        if (now - lastTickAt < TICK_MS) {
            return;
        }
        lastTickAt = now;
        Minecraft minecraft = Minecraft.getInstance();
        MiningHelpersSettings cfg = cfg();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (gourmandUntil > 0 && (now > gourmandUntil || !cfg.enabled || !cfg.gourmandArea)) {
            clearGourmand();
        }
        if (puzzleBlock != null && (now > puzzleUntil || !cfg.enabled || !cfg.puzzlerSolver
                || !minecraft.level.getBlockState(puzzleBlock).equals(puzzleState))) {
            clearPuzzle();
        }
        updateClaim(minecraft, cfg);
    }

    private void updateClaim(Minecraft minecraft, MiningHelpersSettings cfg) {
        int done = cfg.enabled && cfg.emissaryWaypoint ? finished() : 0;
        SkyblockNpcs.Npc npc = done == 0 ? null : ClaimSpots.nearest(SkyblockNpcs.all(),
                SkyBlockLocation.island(), minecraft.player.blockPosition(), claimAt);
        if (npc == null) {
            clearClaim();
            return;
        }
        if (npc != claimAt) {
            claimAt = npc;
            claimMarker = marker(npc.name(), BlockPos.containing(npc.x(), npc.y(), npc.z()),
                    Waypoint.SOURCE_EMISSARY);
            claimMarker.fadeWithin = SPOT_FADE;
            WaypointStore.setTransient(Waypoint.SOURCE_EMISSARY, List.of(claimMarker));
        }
        claimMarker.subLabel = done == 1 ? "§a1 commission to claim" : "§a" + done + " commissions to claim";
        claimMarker.boxDrop = airBelow(minecraft.level, claimMarker.pos());
    }

    private static int finished() {
        MiningTracker tracker = MiningTracker.getInstance();
        if (!tracker.commissionsFresh()) {
            return 0;
        }
        int done = 0;
        for (Commission commission : tracker.commissions()) {
            if (commission.done()) {
                done++;
            }
        }
        return done;
    }

    // ------------------------------------------------------------------ markers

    private static Waypoint marker(String name, BlockPos pos, String source) {
        Waypoint marker = new Waypoint(name, pos, WaypointStore.currentDimension(), source);
        marker.nametag = true;
        marker.beam = false;
        marker.box = MarkerBox.BOTH;
        marker.colorHex = "55FF55";
        marker.routable = false;
        return marker;
    }

    /** How far below {@code pos} the ground is: an NPC position is where it stands, not a block. */
    private static int airBelow(ClientLevel level, BlockPos pos) {
        if (!level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            return 0;
        }
        for (int drop = 0; drop <= MAX_DROP; drop++) {
            if (!level.getBlockState(pos.below(drop)).isAir()) {
                return drop;
            }
        }
        return 0;
    }

    private void clearClaim() {
        if (claimAt != null) {
            claimAt = null;
            claimMarker = null;
            WaypointStore.clearTransient(Waypoint.SOURCE_EMISSARY);
        }
    }

    private void clearGourmand() {
        if (gourmandUntil > 0) {
            gourmandUntil = 0;
            WaypointStore.clearTransient(Waypoint.SOURCE_GOURMAND);
        }
    }

    private void clearPuzzle() {
        if (puzzleBlock != null) {
            puzzleBlock = null;
            puzzleState = null;
            WaypointStore.clearTransient(Waypoint.SOURCE_PUZZLER);
        }
    }

    /** All of it belongs to the lobby being left. */
    public void onWorldChange() {
        gourmandLines.reset();
        clearClaim();
        clearGourmand();
        clearPuzzle();
    }
}
