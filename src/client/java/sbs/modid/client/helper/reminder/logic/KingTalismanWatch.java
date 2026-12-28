/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.reminder.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.helper.inventory.logic.AccessoryIndex;
import sbs.modid.client.helper.timers.model.EventCalendar;
import sbs.modid.client.skills.farming.model.FarmingText;

import java.util.Locale;

/**
 * King Talisman reminder: seven kings take turns on the throne of the Royal Palace, one per SkyBlock
 * day, and speaking to each of them during his own day gives the talisman.
 *
 * <p>The game never shows which kings are still missing, so this keeps the tally. It needs neither
 * their names nor their order: seven kings on a fixed rotation means the same king is back every
 * seventh day, so a king is identified by his day number modulo seven.
 *
 * <p>A king counts as spoken to when his commissions menu opens in front of the throne. That menu's
 * title and the kings' chat lines are {@code UNVERIFIED} - no log has them - so everything an NPC
 * says at the throne is logged under {@code [SBS][King]}, and the settings page has a button that
 * books today's king by hand.
 */
public final class KingTalismanWatch implements ProfileScopedStore {

    private static final KingTalismanWatch INSTANCE = new KingTalismanWatch();

    private static final int SCHEMA_VERSION = 1;
    static final int KINGS = 7;
    static final int ALL_MET = (1 << KINGS) - 1;
    /** A SkyBlock day is 20 real minutes. */
    static final long DAY_MS = 20 * 60_000L;
    /** Too late to get to the palace: no ping for the rest of a day shorter than this. */
    private static final long MIN_LEFT_MS = 2 * 60_000L;

    private static final String TALISMAN = "KING_TALISMAN";
    /** The king's spot, from the NPC table. */
    private static final double THRONE_X = 129.5;
    private static final double THRONE_Y = 196;
    private static final double THRONE_Z = 196.5;
    private static final double THRONE_RADIUS_SQ = 8 * 8;

    /** The file, as Gson sees it. Field names are the file format. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        /** Bit n: the king of the days with number n modulo seven was spoken to. */
        int metMask;
    }

    private final ProfileJsonFile<Data> file = new ProfileJsonFile<>("king-talisman.json", "King",
            Data.class, Data::new, d -> d.schemaVersion, SCHEMA_VERSION);

    private AbstractContainerScreen<?> lastScreen;
    /** The day that was last announced; in memory only. */
    private long pingedDay = -1;

    private KingTalismanWatch() {
        ProfileContext.getInstance().register(this);
    }

    public static KingTalismanWatch getInstance() {
        return INSTANCE;
    }

    private static boolean enabled() {
        var cfg = ConfigManager.getInstance().get().reminders;
        return cfg.enabled && cfg.kingTalisman;
    }

    // ------------------------------------------------------------------ the rotation

    /** SkyBlock days since year one. */
    static long day(long nowMs) {
        return Math.floorDiv(nowMs - EventCalendar.YEAR_ONE_EPOCH_SECONDS * 1000L, DAY_MS);
    }

    static long leftToday(long nowMs) {
        return DAY_MS - Math.floorMod(nowMs - EventCalendar.YEAR_ONE_EPOCH_SECONDS * 1000L, DAY_MS);
    }

    static int bit(long day) {
        return 1 << (int) Math.floorMod(day, (long) KINGS);
    }

    /** Whether today's king is still missing and there is time left to reach him. */
    static boolean worthPinging(int metMask, long nowMs) {
        return (metMask & bit(day(nowMs))) == 0 && leftToday(nowMs) >= MIN_LEFT_MS;
    }

    // ------------------------------------------------------------------ noticing the visit

    /** Client tick while a container is open: the king's commissions menu books him. */
    public synchronized void tick() {
        if (!enabled()
                || !(GuiStateManager.getInstance().getCurrentScreen() instanceof AbstractContainerScreen<?> screen)
                || screen == lastScreen) {
            return;
        }
        lastScreen = screen;
        if (!atThrone()) {
            return;
        }
        String title = FarmingText.strip(screen.getTitle().getString()).trim();
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][King] menu at the throne: '{}'", title);
        if (title.toLowerCase(Locale.ROOT).contains("commission")) {
            markToday();
        }
    }

    /** Any NPC line: logged at the throne, so the real wording can be read from a log. */
    public void onChat(String text) {
        if (enabled() && atThrone()) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][King] chat at the throne: '{}'", text);
        }
    }

    private static boolean atThrone() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.distanceToSqr(THRONE_X, THRONE_Y, THRONE_Z) <= THRONE_RADIUS_SQ
                && "Dwarven Mines".equals(SkyBlockLocation.island());
    }

    /** Books today's king as spoken to. */
    public synchronized void markToday() {
        Data data = file.get();
        int bit = bit(day(System.currentTimeMillis()));
        if (data == null || (data.metMask & bit) != 0) {
            return;
        }
        data.metMask |= bit;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][King] today's king booked, {}/{}",
                Integer.bitCount(data.metMask), KINGS);
        file.save();
    }

    /** Starts the tally over (the settings button). */
    public synchronized void clear() {
        Data data = file.get();
        if (data != null) {
            data.metMask = 0;
            pingedDay = -1;
            file.save();
        }
    }

    // ------------------------------------------------------------------ the reminder

    /** From the Reminders tick: the reminder text, once per day of a missing king, else {@code null}. */
    synchronized String due(long now) {
        long today = day(now);
        if (!enabled() || today == pingedDay) {
            return null;
        }
        Data data = file.get();
        if (data == null || !worthPinging(data.metMask, now)) {
            return null;
        }
        pingedDay = today;
        if (owned()) {
            return null;
        }
        return "today's king still counts for the King Talisman (" + Integer.bitCount(data.metMask) + "/"
                + KINGS + "), he leaves in " + FarmingText.duration(leftToday(now));
    }

    private static boolean owned() {
        return AccessoryIndex.getInstance().owned().containsKey(TALISMAN);
    }

    /** What the settings row says. */
    public synchronized String status() {
        Data data = file.get();
        if (data == null) {
            return "waiting for your profile";
        }
        if (owned()) {
            return "you have the talisman";
        }
        if (data.metMask == ALL_MET) {
            return "all " + KINGS + " kings spoken to";
        }
        boolean today = (data.metMask & bit(day(System.currentTimeMillis()))) != 0;
        return Integer.bitCount(data.metMask) + "/" + KINGS + " kings, today's "
                + (today ? "is done" : "is missing");
    }

    // ------------------------------------------------------------------ profile

    @Override
    public synchronized void reloadProfile() {
        pingedDay = -1;
        file.reload();
    }

    @Override
    public synchronized void flushProfile() {
        file.save();
    }
}
