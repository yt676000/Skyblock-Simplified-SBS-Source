/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.storage;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.tick.TickContexts;
import sbs.modid.client.helper.rift.logic.RiftState;
import sbs.modid.client.ui.render.MenuFrame;

import java.util.Locale;

/**
 * Reopen Last Ender Chest Page: {@code /ec} without a page number goes out with the number of the page
 * that was open last. One command in, one command out - it is the command the player could have typed,
 * nothing is sent on its own and nothing is repeated.
 *
 * <p>The page counts for the profile it was seen on, and the Rift's own Ender Chest is kept apart from
 * the normal one: a page that does not exist there would only answer with an error. Not saved, so a new
 * session starts on page 1. Client thread only.
 */
public final class EnderChestPage {

    /** The last page seen, and where: profile plus Rift or not. */
    private static int page;
    private static String seenIn = "";

    private EnderChestPage() {
    }

    /** Notes the page while an Ender Chest is open; called once per client tick. */
    static void tick() {
        if (!(GuiStateManager.getInstance().getCurrentScreen() instanceof AbstractContainerScreen<?> screen)
                || !TickContexts.current().inSkyBlock()) {
            return;
        }
        StorageTitles.Match match = StorageTitles.classify(StorageIndex.strip(MenuFrame.of(screen).title()));
        if (match != null && match.kind() == StorageTitles.Kind.ENDER_CHEST) {
            page = match.number();
            seenIn = place();
        }
    }

    /** The command to send instead of {@code command} (without its slash), or the same one. */
    public static String rewrite(String command) {
        if (!ConfigManager.getInstance().get().storageSearch.reopenLastEnderChestPage
                || !TickContexts.current().inSkyBlock()) {
            return command;
        }
        return withPage(command, seenIn.equals(place()) ? page : 0);
    }

    /** {@code /ec} and {@code /enderchest} alone get the page; page 1 is what they open anyway. */
    static String withPage(String command, int page) {
        if (command == null || page <= 1) {
            return command;
        }
        String word = command.trim().toLowerCase(Locale.ROOT);
        return word.equals("ec") || word.equals("enderchest") ? "enderchest " + page : command;
    }

    private static String place() {
        ProfileContext profile = ProfileContext.getInstance();
        return profile.account() + "/" + profile.profile() + (RiftState.getInstance().inRift() ? "/rift" : "");
    }
}
