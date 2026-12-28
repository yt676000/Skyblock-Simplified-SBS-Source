/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.reminder.logic;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.skills.farming.model.FarmingText;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Kat upgrade reminder: remembers when Kat finishes upgrading this profile's pet and pings once it
 * is done, then again every repeat interval until the pet is collected.
 *
 * <p>Everything comes from what she says in chat, quoted from play logs: {@code Come back in 1 hour
 * 58 minutes 48 seconds to pick it up!} when a pet is handed over, {@code You can pick it up in 45
 * minutes 58 seconds.} when she is asked about it, and {@code I was able to upgrade your pet ...}
 * when it is collected. Her menu is deliberately not read: it is the hand-over menu, and the pets in
 * it carry ability cooldowns that a countdown reader could take for the upgrade's.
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

    /** The pet she named last; its time follows in the next line. */
    private String spokenPet;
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

    // ------------------------------------------------------------------ what she says

    private static final Pattern PET = Pattern.compile(
            "^\\[NPC] Kat: (?:I'll get your (.+) upgraded to .+ in no time!|I'm currently taking care of your (.+)!)$");
    private static final Pattern TIME_LEFT = Pattern.compile(
            "^\\[NPC] Kat: (?:Come back in (.+) to pick it up!|You can pick it up in (.+)\\.)$");
    private static final Pattern COLLECTED = Pattern.compile(
            "^\\[NPC] Kat: I was able to upgrade your pet .+$");
    private static final Pattern DURATION_PART = Pattern.compile("(\\d+) (day|hour|minute|second)s?");

    /** One line of hers, as far as the reminder cares. */
    sealed interface Said {
        record Pet(String name) implements Said {
        }

        record TimeLeft(long ms) implements Said {
        }

        record Collected() implements Said {
        }
    }

    /**
     * What a colour-stripped chat line says about the upgrade, or {@code null}. Anchored on her
     * prefix: players quote her lines in public chat.
     */
    static Said parse(String line) {
        Matcher pet = PET.matcher(line);
        if (pet.matches()) {
            return new Said.Pet(pet.group(1) != null ? pet.group(1) : pet.group(2));
        }
        Matcher time = TIME_LEFT.matcher(line);
        if (time.matches()) {
            long ms = durationMs(time.group(1) != null ? time.group(1) : time.group(2));
            return ms > 0 ? new Said.TimeLeft(ms) : null;
        }
        return COLLECTED.matcher(line).matches() ? new Said.Collected() : null;
    }

    private static long durationMs(String text) {
        long ms = 0;
        Matcher part = DURATION_PART.matcher(text);
        while (part.find()) {
            long unit = switch (part.group(2)) {
                case "day" -> 86_400_000L;
                case "hour" -> 3_600_000L;
                case "minute" -> 60_000L;
                default -> 1_000L;
            };
            ms += Long.parseLong(part.group(1)) * unit;
        }
        return ms;
    }

    /** Every chat line that mentions Kat. */
    public synchronized void onChat(String text) {
        if (text == null || !enabled()) {
            return;
        }
        Said said = parse(FarmingText.strip(text).trim());
        if (said == null) {
            return;
        }
        Data data = file.get();
        if (data == null) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Kat] profile not known yet - '{}' not stored", text);
            return;
        }
        switch (said) {
            case Said.Pet pet -> spokenPet = pet.name();
            case Said.TimeLeft left -> remember(data, System.currentTimeMillis() + left.ms());
            case Said.Collected ignored -> clear();
        }
    }

    private void remember(Data data, long readyAt) {
        data.readyAt = readyAt;
        data.pet = spokenPet == null ? data.pet : spokenPet;
        lastPingAt = 0;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Kat] '{}' ready in {}", data.pet,
                FarmingText.duration(readyAt - System.currentTimeMillis()));
        file.save();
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
            return "nothing tracked - talk to Kat";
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
            spokenPet = null;
            lastPingAt = 0;
            file.save();
        }
    }

    // ------------------------------------------------------------------ profile

    @Override
    public synchronized void reloadProfile() {
        lastPingAt = 0;
        spokenPet = null;
        file.reload();
    }

    @Override
    public synchronized void flushProfile() {
        file.save();
    }
}
