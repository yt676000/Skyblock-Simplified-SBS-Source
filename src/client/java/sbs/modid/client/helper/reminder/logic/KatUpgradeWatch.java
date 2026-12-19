/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.reminder.logic;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.economy.forge.logic.ForgeSlotParser;
import sbs.modid.client.skills.farming.model.FarmingText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Kat upgrade reminder: remembers when Kat finishes upgrading this profile's pet and pings once it
 * is done, then again every repeat interval until her menu shows the pet collected.
 *
 * <p>The finish time is read from her menu ({@code Pet Sitter}, see {@code docs/skyblock-ui/menus.md})
 * whenever it is open: any slot whose lore carries a countdown ({@code Time Remaining: 2d 4h}, or a
 * line that is only a duration) is the pet being upgraded. The countdown wording is {@code ESTIMATED}
 * - only the empty menu has been captured - so the shared countdown reader {@link ForgeSlotParser}
 * is used, which is tolerant by design, and every slot's lore is logged under {@code [SBS][Kat]} on
 * the first read of each opened menu. A menu with no countdown and no ready line clears the entry:
 * the pet was collected, or nothing was ever left with her.
 */
public final class KatUpgradeWatch implements ProfileScopedStore {

    private static final KatUpgradeWatch INSTANCE = new KatUpgradeWatch();

    private static final int SCHEMA_VERSION = 1;

    /** The file, as Gson sees it. Field names are the file format. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        /** When the upgrade finishes, epoch millis; 0 = nothing with Kat. */
        long readyAt;
        String pet;
    }

    private final ProfileJsonFile<Data> file = new ProfileJsonFile<>("kat-upgrade.json", "Kat",
            Data.class, Data::new, d -> d.schemaVersion, SCHEMA_VERSION);

    private AbstractContainerScreen<?> lastScreen;
    private int lastState = -1;
    private boolean loggedThisMenu;
    /** When the reminder last went out, for the repeat; in memory only. */
    private long lastPingAt;

    private KatUpgradeWatch() {
        ProfileContext.getInstance().register(this);
    }

    public static KatUpgradeWatch getInstance() {
        return INSTANCE;
    }

    private static boolean enabled() {
        var cfg = ConfigManager.getInstance().get().reminders;
        return cfg.enabled && cfg.katUpgrade;
    }

    /** Kat's menu by its title: {@code Pet Sitter}, or anything naming Kat. */
    static boolean isKatMenu(String title) {
        String lower = FarmingText.strip(title == null ? "" : title).trim().toLowerCase(Locale.ROOT);
        return lower.equals("pet sitter") || lower.equals("kat") || lower.startsWith("kat ");
    }

    // ------------------------------------------------------------------ reading her menu

    /** Client tick while a container is open: reads Kat's menu whenever its contents change. */
    public synchronized void tick() {
        if (!enabled()) {
            return;
        }
        if (!(GuiStateManager.getInstance().getCurrentScreen() instanceof AbstractContainerScreen<?> screen)) {
            lastScreen = null;
            return;
        }
        int state = screen.getMenu().getStateId();
        if (screen == lastScreen && state == lastState) {
            return;
        }
        if (screen != lastScreen) {
            loggedThisMenu = false;
        }
        lastScreen = screen;
        lastState = state;
        if (!isKatMenu(screen.getTitle().getString())) {
            return;
        }
        read(screen.getMenu());
    }

    private void read(AbstractContainerMenu menu) {
        Data data = file.get();
        if (data == null) {
            return;
        }
        long now = System.currentTimeMillis();
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        boolean any = false;
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            any = true;
            String name = FarmingText.strip(stack.getHoverName().getString()).trim();
            List<String> lore = lore(stack);
            if (!loggedThisMenu) {
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Kat] slot {} '{}' lore {}", i, name, lore);
            }
            ForgeSlotParser.Reading reading = ForgeSlotParser.read(lore);
            if (reading.state() == ForgeSlotParser.State.RUNNING) {
                remember(data, now + reading.remainingMs(), name);
                loggedThisMenu = true;
                return;
            }
            if (reading.state() == ForgeSlotParser.State.READY && !isInstruction(name)) {
                remember(data, Math.min(now, data.readyAt > 0 ? data.readyAt : now), name);
                loggedThisMenu = true;
                return;
            }
        }
        loggedThisMenu = true;
        if (any && data.readyAt > 0) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Kat] menu shows no upgrade - reminder for '{}' cleared", data.pet);
            data.readyAt = 0;
            data.pet = null;
            lastPingAt = 0;
            file.save();
        }
    }

    /** The {@code Pet Sitter} instruction item and the close button never carry a pet. */
    private static boolean isInstruction(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("pet sitter") || lower.equals("close");
    }

    private void remember(Data data, long readyAt, String pet) {
        // The countdown is shown to the minute at best: a jitter below that is not a change.
        if (Math.abs(data.readyAt - readyAt) < 60_000L && pet.equals(data.pet)) {
            return;
        }
        data.readyAt = readyAt;
        data.pet = pet;
        lastPingAt = 0;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Kat] '{}' ready in {}", pet,
                FarmingText.duration(Math.max(0, readyAt - System.currentTimeMillis())));
        file.save();
    }

    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>(lore.lines().size());
        for (Component line : lore.lines()) {
            out.add(FarmingText.strip(line.getString()));
        }
        return out;
    }

    // ------------------------------------------------------------------ the reminder

    /**
     * From the Reminders tick: the reminder text when it is due now ({@code null} otherwise). Due
     * once the finish time has passed, then again every {@code repeatMs} ({@code 0} = once).
     */
    synchronized String due(long now, long repeatMs) {
        if (!enabled()) {
            return null;
        }
        Data data = file.get();
        if (data == null || data.readyAt <= 0 || now < data.readyAt) {
            return null;
        }
        if (lastPingAt > 0 && (repeatMs <= 0 || now - lastPingAt < repeatMs)) {
            return null;
        }
        lastPingAt = now;
        return data.pet == null || data.pet.isEmpty() ? "your pet" : data.pet;
    }

    /** What the settings row says: when the pet is ready, or that nothing is tracked. */
    public synchronized String status() {
        Data data = file.get();
        if (data == null || data.readyAt <= 0) {
            return "nothing tracked - open Kat's menu";
        }
        long left = data.readyAt - System.currentTimeMillis();
        String pet = data.pet == null ? "pet" : data.pet;
        return left <= 0 ? pet + " is ready" : pet + " in " + FarmingText.duration(left);
    }

    /** Forgets the tracked upgrade (the settings button). */
    public synchronized void clear() {
        Data data = file.get();
        if (data != null) {
            data.readyAt = 0;
            data.pet = null;
            lastPingAt = 0;
            file.save();
        }
    }

    // ------------------------------------------------------------------ profile

    @Override
    public synchronized void reloadProfile() {
        lastPingAt = 0;
        file.reload();
    }

    @Override
    public synchronized void flushProfile() {
        file.save();
    }
}
