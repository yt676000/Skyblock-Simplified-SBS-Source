/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.data.VersionedDataStore;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.helper.relics.model.SpiderRelic;
import sbs.modid.client.helper.relics.model.SpiderRelicData;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.List;

/**
 * Where the 28 relics of the Spider's Den are, and which one the player just clicked.
 *
 * <p>The chat line of a find is not documented and in no log we have, so a relic is found when the
 * player clicks it: the block at its place, a head right beside it in case the wiki is a block off, or
 * an entity standing there. A wrong mark is taken back on the settings page.
 */
public final class SpiderRelics {

    public static final String ISLAND = "Spider's Den";
    /** How close the relic marked by hand has to be, in blocks. */
    public static final int MARK_RADIUS = 6;
    /** How far a clicked head or entity may be from the listed place. */
    private static final double CLICK_RADIUS = 1.8;

    private static final VersionedDataStore<SpiderRelicData> STORE = new VersionedDataStore<>("SpiderRelics",
            "/assets/" + SkyblockSimplifiedSBS.MOD_ID + "/relics/spiders_den.json",
            SBSFiles.root().resolve("data").resolve("spider_relics.json"), null, SpiderRelicData.class, 1);

    private SpiderRelics() {
    }

    public static void load() {
        STORE.load();
    }

    public static List<SpiderRelic> all() {
        SpiderRelicData data = STORE.get();
        return data == null ? List.of() : data.relics;
    }

    private static SBSConfig.SpiderRelicSettings cfg() {
        return ConfigManager.getInstance().get().spiderRelics;
    }

    /** Whether the feature is on and the player is where the relics are. */
    public static boolean active() {
        return cfg().enabled && ISLAND.equals(SkyBlockLocation.island());
    }

    /** Fed by the interaction mixins: a block the player right-clicked. */
    public static void onBlockClicked(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!cfg().enabled || minecraft.level == null || !active()) {
            return;
        }
        boolean head = minecraft.level.getBlockState(pos).getBlock() instanceof AbstractSkullBlock;
        found(SpiderRelicData.nearest(all(), Vec3.atCenterOf(pos), head ? CLICK_RADIUS : 0.1));
    }

    /** Fed by the interaction mixins: an entity the player right-clicked. */
    public static void onEntityClicked(Entity entity) {
        if (cfg().enabled && !(entity instanceof Player) && active()) {
            found(SpiderRelicData.nearest(all(), entity.position().add(0, 0.5, 0), CLICK_RADIUS));
        }
    }

    private static void found(SpiderRelic relic) {
        if (relic != null && SpiderRelicStore.getInstance().set(relic.number, true)) {
            say("Relic " + relic.number + " is marked as found, " + SpiderRelicStore.getInstance().count()
                    + " of " + all().size() + ".");
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][SpiderRelics] clicked relic {}", relic.number);
        }
    }

    /** Flips the record of the nearest relic in reach, by hand. */
    public static void toggleNearest() {
        Player player = Minecraft.getInstance().player;
        SpiderRelic relic = player == null || !ISLAND.equals(SkyBlockLocation.island()) ? null
                : SpiderRelicData.nearest(all(), player.position(), MARK_RADIUS);
        if (relic == null) {
            say("No relic within " + MARK_RADIUS + " blocks.");
            return;
        }
        SpiderRelicStore store = SpiderRelicStore.getInstance();
        boolean found = !store.isFound(relic.number);
        store.set(relic.number, found);
        say("Relic " + relic.number + (found ? " is marked as found." : " is marked as not found."));
    }

    private static void say(String text) {
        SBSChat.send(Component.literal(" " + text).withColor(SBSChat.WHITE));
    }
}
