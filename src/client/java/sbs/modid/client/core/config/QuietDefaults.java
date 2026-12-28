/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */


package sbs.modid.client.core.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.List;

/**
 * The switches that shipped on until round 5 of the shipped defaults and ship off since.
 *
 * <p>Only a new player gets the quieter set. A config that exists keeps what it had: a switch it holds
 * is never touched, and one it does <b>not</b> hold - the feature is newer than the player's last
 * start, or the file was edited - used to take the initialiser, which was {@code true}. That is what
 * {@link #keepOldDefaults} writes in before the file is turned into a {@link SBSConfig}; afterwards a
 * missing key and a deliberate {@code false} look the same.
 *
 * <p>The list is history, not a live setting: do not add a switch here unless its initialiser changed
 * from {@code true} to {@code false}, and give a later change a round of its own.
 */
final class QuietDefaults {

    /** The round of {@code ConfigManager.SHIPPED_DEFAULTS} in which the initialisers changed. */
    static final int ROUND = 5;

    /** Section and field, as they are written in {@code config.json}. */
    static final List<String> SWITCHES = List.of(
            "dragonProfit.enabled",
            "sacrificeAltar.enabled",
            "fallenStar.enabled",
            "miningEvents.enabled",
            "experimentation.enabled",
            "miningHelpers.enabled",
            "dungeonProfit.enabled",
            "kuudraProfit.enabled",
            "ahFlipProfit.enabled",
            "pickobolus.enabled",
            "stashReminder.enabled",
            "fullInventory.enabled",
            "fairySouls.enabled",
            "pelt.enabled",
            "abiphone.enabled",
            "carry.enabled",
            "partyHighlight.enabled",
            "slayer.enabled",
            "bestiary.enabled",
            "partyOverlay.enabled",
            "essenceShop.enabled",
            "springBoots.enabled",
            "pestStatus.enabled",
            "sprayonator.enabled",
            "timers.enabled",
            "milestone.enabled",
            "buffs.enabled",
            "gardenPlots.enabled",
            "carryCounter.enabled",
            "reminders.enabled",
            "caseOpening.enabled",
            "fishing.enabled",
            "fishingShare.enabled",
            "sweep.enabled",
            "beaconTuning.enabled",
            "trapHighlight.enabled",
            "safari.enabled",
            "questGuide.enabled",
            "skillOverlay.enabled",
            "blood.enabled",
            "gyroHelper.enabled",
            "partyCommands.enabled",
            "museumHelper.enabled",
            "seymourColours.enabled",
            "mayorVote.enabled",
            "buildTools.enabled",
            "bazaar.sendChatInfo",
            "bazaar.copyCancelledAmount",
            "bazaar.orderHistoryPanel",
            "bazaar.manageOrdersHud",
            "bazaar.manageOrdersPanel",
            "forge.showFlips",
            "forge.timerCard",
            "forge.timerAlert",
            "hypixelGui.showActivePet",
            "hypixelGui.showCooldownHud",
            "hypixelGui.showRemainingArrows",
            "hypixelGui.lowQuiverWarning",
            "hypixelGui.showServerStats",
            "itemOverlay.containerValue",
            "visuals.hideDragonDeath",
            "visuals.endBlockGlow",
            "visuals.darkEndBlocks",
            "visuals.dimGhosts",
            "visuals.dimMistBlocks",
            "skyblockMenu.sbsWardrobe",
            "skyblockMenu.sbsWardrobeView",
            "dungeons.rewardChestGlow",
            "dungeons.princeAlert",
            "dungeons.arrowAlign",
            "dungeons.puzzleChecklist",
            "dungeons.architectDraftReminder",
            "dungeons.roomWaypoints",
            "dungeons.boxStarredMobs",
            "dungeons.m7RelicWaypoints",
            "dungeons.witherDoors",
            "dungeons.showTankRange",
            "hunting.sessionTracker",
            "hunting.boxValue",
            "inventoryOverlay.hudOverlay",
            "farming.contestCard",
            "farming.farmDrops",
            "farming.speedCard",
            "farming.cropMilestone",
            "farming.farmingFortune",
            "farming.hoeLevels",
            "farming.mousematHelper",
            "garden.gardenLevel",
            "garden.pestTimer",
            "garden.pestSpawnTitle",
            "garden.pestSpawnSound",
            "garden.pestPlotHighlight",
            "garden.pestHighlight",
            "gardenHelpers.visitorHighlight",
            "gardenHelpers.visitorBazaarButtons",
            "gardenHelpers.visitorShoppingList",
            "gardenHelpers.composterOverlay",
            "gardenHelpers.farmingTracker",
            "gardenHelpers.pestProfit",
            "gardenHelpers.farmingSession",
            "gardenHelpers.farmingNet",
            "gardenHelpers.visitorTimer");

    private QuietDefaults() {
    }

    /**
     * Writes the old {@code true} for every switch of {@link #SWITCHES} the file does not mention.
     *
     * @param root an existing config file, changed in place; one that is past {@link #ROUND} is left alone
     * @return how many switches were filled in
     */
    static int keepOldDefaults(JsonObject root) {
        if (adoptedRound(root) >= ROUND) {
            return 0;
        }
        int filled = 0;
        for (String path : SWITCHES) {
            int dot = path.indexOf('.');
            String section = path.substring(0, dot);
            String field = path.substring(dot + 1);
            if (!root.has(section)) {
                root.add(section, new JsonObject());
            }
            if (root.get(section) instanceof JsonObject values && !values.has(field)) {
                values.addProperty(field, true);
                filled++;
            }
        }
        return filled;
    }

    private static int adoptedRound(JsonObject root) {
        JsonElement round = root.get("defaultsAdopted");
        return round != null && round.isJsonPrimitive() && round.getAsJsonPrimitive().isNumber()
                ? round.getAsInt() : 0;
    }
}
