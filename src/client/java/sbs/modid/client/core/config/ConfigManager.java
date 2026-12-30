/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.config;

import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.alert.AlertChannel;
import sbs.modid.client.core.alert.AlertChannels;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.util.NumberTextFormat;
import sbs.modid.client.helper.visual.model.WindowButtonStyle;
import sbs.modid.client.helper.visual.render.Chroma;
import sbs.modid.client.ui.hud.edit.logic.HudLayoutStore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads and saves {@link SBSConfig} to {@code .minecraft/config/}.
 *
 * <p>No Fabric API is used: the config directory is derived from Minecraft's own
 * {@link Minecraft#gameDirectory}. Loading is intentionally <b>lazy</b> – the file
 * is only read on first {@link #get()} (i.e. when the GUI is first opened), well
 * after {@code Minecraft.getInstance()} is fully available, which avoids any
 * early-initialization issues. Gson is bundled with Minecraft, so there is no
 * extra dependency.
 *
 * <p>Which file that is depends on the active {@link ConfigProfiles} profile: the base
 * {@code config.json} for Default, a {@code profiles/<name>.json} for a custom one. Everything else
 * in the mod is unaware of profiles because it reads through {@link #get()} every time – see
 * {@link #switchProfile}.
 */
public final class ConfigManager {

    private static ConfigManager instance;

    private SBSConfig config;

    /**
     * Bumped whenever the in-memory config may have changed: every save, load, reload, profile
     * switch and reset. Lets a reader cache something derived from the config and recompute it only
     * when this moves, instead of re-reading the settings per frame. Relies on the existing contract
     * that every mutation is followed by {@link #save()}.
     */
    private volatile int revision;

    /**
     * {@link #save()} only marks this; the write follows once a burst of changes (a slider drag)
     * has settled. The JSON and its target file are captured on the client thread, the write runs on
     * {@link SbsExecutors#io()}.
     */
    private final DebouncedSave<Pending> pending = new DebouncedSave<>(
            () -> new Pending(configPath(), SBSFiles.GSON.toJson(get())),
            p -> writeText(p.path(), p.json()),
            SbsExecutors.io());

    /** One serialized config, ready to write off-thread. */
    private record Pending(Path path, String json) {
    }

    private ConfigManager() {
    }

    public static ConfigManager getInstance() {
        if (instance == null) {
            instance = new ConfigManager();
        }
        return instance;
    }

    /** The in-memory config (loaded on first access). Mutate then call {@link #save()}. */
    public SBSConfig get() {
        if (config == null) {
            config = load();
            revision++;
        }
        return config;
    }

    /** See {@link #revision}; compare for change, never for order. */
    public int revision() {
        return revision;
    }

    /**
     * Drops the in-memory config so the next {@link #get()} reads the file again.
     *
     * <p>For the one caller that changes {@code config.json} behind this class's back: restoring a
     * backup. Everything else mutates the live object and calls {@link #save()}, and must keep doing
     * that - this is not a way to discard unsaved edits, it is how a file swapped underneath us gets
     * noticed.
     */
    public void reload() {
        // The file was replaced on purpose; a deferred write of the old settings must not undo that.
        pending.discard();
        config = null;
        revision++;
    }

    /** The file the active profile is stored in – the base config for Default, else its own file. */
    private Path configPath() {
        ConfigProfiles profiles = ConfigProfiles.getInstance();
        return profiles.fileFor(profiles.active());
    }

    /**
     * Switches to another config profile: the current one is written to <b>its own</b> file first,
     * then the pointer moves and the in-memory config is dropped so the next {@link #get()} loads the
     * new profile lazily. Saving before switching is the whole point – doing it the other way round
     * would flush the settings you were just editing into the profile you switched to.
     *
     * <p>Callers holding on to the {@link SBSConfig} instance would be left with the old profile's
     * object; nothing in the mod does (everything reads {@code ConfigManager.getInstance().get()}
     * on demand), and this is the reason it must stay that way.
     *
     * @return true when the active profile actually changed
     */
    public boolean switchProfile(String name) {
        ConfigProfiles profiles = ConfigProfiles.getInstance();
        String target = ConfigProfiles.isDefault(name) ? ConfigProfiles.DEFAULT : name;
        if (target.equals(profiles.active())) {
            return false;
        }
        if (config != null) {
            pending.discard();
            writeToDisk(config);
        }
        profiles.setActive(target);
        config = null;
        revision++;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Switched to config profile '{}'", target);
        return true;
    }

    private SBSConfig load() {
        Path path = configPath();
        try {
            if (Files.exists(path)) {
                SBSConfig loaded = readOrRecover(path);
                {
                    if (loaded != null) {
                        migrateHudLayout(loaded);
                        migrateLicenceToken(loaded);
                        migrateStoragePreview(loaded);
                        migrateWindowButtons(loaded);
                        migrateKeybindActions(loaded);
                        migrateHuntingKeys(loaded);
                        migrateGardenPlotHeight(loaded);
                        migrateBuffCards(loaded);
                        migrateDesktopNotifications(loaded);
                        migrateNumberFormats(loaded);
                        migrateFlipSourceToServer(loaded);
                        migrateScoreboardLayout(loaded);
                        migrateChromaSpeed(loaded);
                        migrateHighlightNames(loaded);
                        migrateDianaHud(loaded);
                        migrateChatSpamFilters(loaded);
                        migrateLocalFlips(loaded);
                        migrateSlotLockIndices(loaded);
                        migrateMenuButtons(loaded);
                        migrateHiddenPanes(loaded);
                        if (loaded.dungeons != null) {
                            sbs.modid.client.dungeons.puzzle.logic.PuzzleSettings.migrateSilverfish(loaded.dungeons);
                        }
                        // Last, and after the migrations: it may only turn something on once the
                        // field it is turning on has finished being upgraded.
                        adoptShippedDefaults(loaded);
                        // Self-heal: rewrite so newly added default fields (e.g. the dev keybinds) are
                        // persisted and the old inlined hudLayout is dropped from config.json.
                        writeToDisk(loaded);
                        return loaded;
                    }
                }
            }
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.error("[SBS] Failed to read config, using defaults", e);
        }
        SBSConfig fresh = new SBSConfig();
        migrateHudLayout(fresh);
        // Born with the shipped defaults - the field initialisers ARE them - so only record the
        // round. Running the rounds here would overwrite newer initialisers with older round
        // values (round 2 forces Keep Mouse Position on, which a fresh install now ships off).
        fresh.defaultsAdopted = SHIPPED_DEFAULTS;
        // Nothing to carry over in a new config; the old Chocolate fields only hold their defaults.
        fresh.skyblockMenuButtons.chocolateMigrated = true;
        writeToDisk(fresh);
        return fresh;
    }

    /** The newest round of shipped defaults; bump when a new one has to reach existing configs. */
    private static final int SHIPPED_DEFAULTS = 6;

    /**
     * Adopts the current shipped defaults into a config that predates them - once, ever.
     *
     * <p>The problem it solves: a changed Java initialiser only reaches a player with no
     * {@code config.json}, and {@link #load} re-persists every field on every load, so an existing
     * player can never pick one up. Without this, "on by default" means "on for nobody who already
     * plays the mod".
     *
     * <p>Round 1 (Custom Scoreboard + SBS Tab-List on, and the shipped scoreboard layout for anyone
     * who never arranged one). It runs at most once per config file and is <b>not</b> re-applied
     * afterwards, so switching either back off sticks.
     */
    private void adoptShippedDefaults(SBSConfig config) {
        if (config.defaultsAdopted >= SHIPPED_DEFAULTS) {
            return;
        }
        int adopted = config.defaultsAdopted;
        config.defaultsAdopted = SHIPPED_DEFAULTS;

        // Round 2: Keep Mouse Position on. Gated on its own round rather than on the method being
        // entered at all - a config already at round 1 must NOT have round 1 applied a second time,
        // which is what a plain bump would do, and it would switch the Custom Scoreboard and the
        // Tab-List back on for everyone who had deliberately turned them off.
        if (adopted < 2 && config.convenience != null) {
            config.convenience.keepMousePosition = true;
        }

        // Round 3: Looking At off. Its initialiser said "off by default" in the javadoc but shipped
        // true, so every existing config has it on without anyone having asked for it.
        if (adopted < 3 && config.lookingAt != null) {
            config.lookingAt.enabled = false;
        }

        // Round 4: rare-item drop protection refuses outright. "Press 3x to drop" shipped as the
        // default, so a protected item could still be thrown by mashing the drop key - players
        // asked for the safe setting to be the one they get.
        if (adopted < 4 && config.slotLock != null) {
            config.slotLock.rarityTriplePress = false;
        }

        // Round 5 (fewer features on for a new player) has nothing to do here: an existing config
        // keeps what it had, and QuietDefaults already saw to that while the file was read.

        // Round 6: Flight motion ships as Row.
        if (adopted < 6 && config.wardrobe != null && config.wardrobe.wings != null) {
            config.wardrobe.wings.adoptRowingDefault();
        }

        if (adopted >= 1) {
            return;
        }
        if (config.customScoreboard != null) {
            SBSConfig.CustomScoreboardSettings scoreboard = config.customScoreboard;
            scoreboard.enabled = true;
            // The five tab-fed rows the shipped layout is built around. Without them the layout
            // arrives half empty, which is not the panel that was designed.
            scoreboard.showRealTime = true;
            scoreboard.showBank = true;
            scoreboard.showInterest = true;
            scoreboard.showGems = true;
            scoreboard.showProfile = true;
            scoreboard.showSbLevel = true;
            // Only for a player who never arranged anything: an empty order is "never customised",
            // and handing them a curated panel is the point. A layout that exists is left alone.
            if (scoreboard.elementOrder == null || scoreboard.elementOrder.isEmpty()) {
                scoreboard.elementOrder =
                        sbs.modid.client.helper.scoreboard.ScoreboardLayout.round1Order();
                scoreboard.hiddenElements =
                        sbs.modid.client.helper.scoreboard.ScoreboardLayout.round1Hidden();
            }
        }
        if (config.tabList != null) {
            config.tabList.enabled = true;
        }
        SkyblockSimplifiedSBS.LOGGER.info(
                "[SBS] Adopted shipped defaults v{}: Custom Scoreboard + SBS Tab-List on",
                SHIPPED_DEFAULTS);
    }

    /**
     * Turns the four Diana card switches into the arranged line layout, once. An unarranged config
     * takes exactly the lines its switches drew, so nothing on screen moves; the switches are then
     * nulled. See {@code DianaHudLayout.migrate}.
     */
    private void migrateDianaHud(SBSConfig config) {
        if (config.diana != null) {
            sbs.modid.client.combat.diana.logic.DianaHudLayout.migrate(config.diana);
        }
    }

    /**
     * Upgrades the Custom Scoreboard's line order from the old text-derived keys to stable element
     * ids. What maps carries over; what does not is dropped and the player is told once, rather than
     * being handed a panel that came back quietly rearranged.
     */
    private void migrateScoreboardLayout(SBSConfig config) {
        if (config.customScoreboard != null) {
            sbs.modid.client.helper.scoreboard.ScoreboardLayoutMigration.migrate(config.customScoreboard);
        }
    }

    /**
     * Moves the HUD-editor layout out of the main config and into {@code gui/hud_layout.json}.
     * Any inline layout from an older config is adopted once, then the in-config field is nulled so
     * Gson stops writing it to {@code config.json} (null fields are omitted by default).
     */
    private void migrateHudLayout(SBSConfig config) {
        if (config.hypixelGui != null) {
            HudLayoutStore.getInstance().adoptLegacy(config.hypixelGui.hudLayout);
            config.hypixelGui.hudLayout = null;
        }
    }

    /**
     * Moves the licence token out of the config and into {@code license/token.json}, so it survives
     * a profile switch. Runs for <b>every</b> profile's config, not just the default one: whichever
     * config still carries a token hands it over, and the field is nulled afterwards so the next
     * write drops it. An existing token file always wins - a stale copy in some old profile must
     * never overwrite the one in use.
     */
    @SuppressWarnings("deprecation")
    private void migrateLicenceToken(SBSConfig config) {
        if (config.licence == null || config.licence.legacyToken == null) {
            return;
        }
        LicenceToken.getInstance().adoptLegacy(config.licence.legacyToken);
        config.licence.legacyToken = null;
    }

    /**
     * Moves Better Chat's three standalone spam booleans into the preset map under their old ids.
     * Only a {@code true} carries over - {@code false} is what a missing key means anyway - and the
     * boxed fields are nulled so the next write drops them from config.json.
     */
    /**
     * Gives configs written before the Local Flip Finder existed its block. Gson already fills an
     * absent block from the initialiser; this covers an explicit {@code null} (a hand-edited file),
     * and a missing {@code dev} group, so no reader ever has to null-check them.
     */
    /**
     * Slot Lock stored {@code Slot.index}, the position in whatever menu was open, instead of the
     * player-inventory index. Locks were almost always set in the inventory screen, so its layout is
     * the one undone: 36-44 hotbar to 0-8, 5-8 armor to 39-36, 45 offhand to 40, 9-35 unchanged.
     * Anything else came from another menu and cannot be traced back, so it is dropped.
     */
    static void migrateSlotLockIndices(SBSConfig config) {
        SBSConfig.SlotLockSettings lock = config.slotLock;
        if (lock == null || (lock.lockedSlots != null && lock.lockedSlotsFormat != null)) {
            return;
        }
        java.util.Set<Integer> converted = new java.util.LinkedHashSet<>();
        if (lock.lockedSlots != null) {
            for (Integer menu : lock.lockedSlots) {
                int inventory = slotLockInventoryIndex(menu == null ? -1 : menu);
                if (inventory >= 0) {
                    converted.add(inventory);
                }
            }
        }
        lock.lockedSlots = converted;
        lock.lockedSlotsFormat = 1;
    }

    /** The inventory index behind an inventory-screen menu index, or -1. */
    static int slotLockInventoryIndex(int menu) {
        if (menu >= 36 && menu <= 44) {
            return menu - 36;
        }
        if (menu >= 9 && menu <= 35) {
            return menu;
        }
        if (menu >= 5 && menu <= 8) {
            return 44 - menu;
        }
        return menu == 45 ? 40 : -1;
    }

    /**
     * Moves the old Chocolate Factory shortcut settings into the SkyBlock Menu button list, once per
     * config. A null list or settings block (hand-edited file) is restored to the defaults first, so
     * the readers never see null.
     */
    @SuppressWarnings("deprecation")
    static void migrateMenuButtons(SBSConfig config) {
        if (config.skyblockMenuButtons == null) {
            config.skyblockMenuButtons = new SBSConfig.SkyBlockMenuButtonsSettings();
        }
        SBSConfig.SkyBlockMenuButtonsSettings menu = config.skyblockMenuButtons;
        if (menu.buttons == null) {
            menu.buttons = sbs.modid.client.helper.skyblockmenu.logic.MenuButtons.defaults();
        }
        if (menu.chocolateMigrated) {
            return;
        }
        SBSConfig.ChocolateFactorySettings chocolate = config.chocolateFactory;
        if (chocolate != null && sbs.modid.client.helper.skyblockmenu.logic.MenuButtons.migrateChocolate(
                menu.buttons, chocolate.menuShortcut, chocolate.menuShortcutSlot)) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][MenuButtons] Carried the Chocolate Factory "
                    + "shortcut settings into the SkyBlock Menu buttons");
        }
        menu.chocolateMigrated = true;
    }

    /**
     * The Hidden pane style used to paint a flat area and is now nothing at all; the area became the
     * Color style. Whoever had picked a colour keeps it, once per config.
     */
    static void migrateHiddenPanes(SBSConfig config) {
        SBSConfig.ItemOverlaySettings overlay = config.itemOverlay;
        if (overlay == null || overlay.gradientPanesFormat != null) {
            return;
        }
        if (overlay.gradientPanesMode == sbs.modid.client.helper.visual.render.GradientPanes.MODE_HIDDEN
                && overlay.gradientPanesHiddenHex != null && !overlay.gradientPanesHiddenHex.isBlank()) {
            overlay.gradientPanesMode = sbs.modid.client.helper.visual.render.GradientPanes.MODE_COLOR;
        }
        overlay.gradientPanesFormat = 1;
    }

    static void migrateLocalFlips(SBSConfig config) {
        if (config.dev == null) {
            config.dev = new SBSConfig.DevSettings();
        }
        if (config.dev.localFlips == null) {
            config.dev.localFlips = new SBSConfig.LocalFlipSettings();
        }
        SBSConfig.LocalFlipSettings flips = config.dev.localFlips;
        if (flips.url == null || flips.url.isBlank()) {
            flips.url = new SBSConfig.LocalFlipSettings().url;
        }
        if (flips.token == null) {
            flips.token = "";
        }
    }

    @SuppressWarnings("deprecation")
    static void migrateChatSpamFilters(SBSConfig config) {
        SBSConfig.BetterChatSettings chat = config.betterChat;
        if (chat == null) {
            return;
        }
        if (chat.spamFilters == null) {
            chat.spamFilters = new java.util.LinkedHashMap<>();
        }
        adoptSpamFlag(chat, chat.hideCommandsTooFast, "commandsTooFast");
        adoptSpamFlag(chat, chat.hideNotEnoughMana, "notEnoughMana");
        adoptSpamFlag(chat, chat.hideBlocksInTheWay, "blocksInTheWay");
        chat.hideCommandsTooFast = null;
        chat.hideNotEnoughMana = null;
        chat.hideBlocksInTheWay = null;
    }

    private static void adoptSpamFlag(SBSConfig.BetterChatSettings chat, Boolean flag, String id) {
        if (Boolean.TRUE.equals(flag)) {
            chat.spamFilters.putIfAbsent(id, sbs.modid.client.social.chat.model.SpamFilterMode.HIDE);
        }
    }

    /**
     * Upgrades the old on/off Ender Chest preview flag to the three-way
     * {@link sbs.modid.client.helper.storage.StoragePreviewMode}. The boxed legacy field is only non-null when
     * an older config actually carried it, so a player who had the preview on keeps it on (rather
     * than being silently reset to the default), and it is nulled afterwards so the next write drops
     * it from config.json for good.
     */
    @SuppressWarnings("deprecation")
    private void migrateStoragePreview(SBSConfig config) {
        if (config.skyblockMenu == null || config.skyblockMenu.enderchestBackpackPreview == null) {
            return;
        }
        // Full UI is a value the legacy on/off flag could never express, so its presence means the
        // player already chose the new setting deliberately. Never let a stale boolean lingering
        // beside it downgrade Full UI back to Preview – just drop the boolean and keep the choice.
        if (!config.skyblockMenu.previewMode.indexes()) {
            config.skyblockMenu.previewMode = config.skyblockMenu.enderchestBackpackPreview
                    ? sbs.modid.client.helper.storage.StoragePreviewMode.PREVIEW
                    : sbs.modid.client.helper.storage.StoragePreviewMode.OFF;
        }
        config.skyblockMenu.enderchestBackpackPreview = null;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated enderchestBackpackPreview -> previewMode={}",
                config.skyblockMenu.previewMode);
    }

    /**
     * Upgrades the old white/black title-bar button flag to the three-way
     * {@link sbs.modid.client.helper.visual.model.WindowButtonStyle}.
     *
     * <p>The flag's default was "white", and its <b>only</b> reason to be off was a caption too pale
     * for white glyphs - which is exactly the judgement the new {@code AUTO} makes on its own, and
     * makes again every time the theme moves. So a config still sitting on the old default lands on
     * the new one, and an explicit "off" - a decision the player made about a light caption - is
     * kept as {@code BLACK} rather than handed to a mode that might disagree with them.
     */
    @SuppressWarnings("deprecation")
    private void migrateWindowButtons(SBSConfig config) {
        if (config.visuals == null || config.visuals.titleBarWhiteButtons == null) {
            return;
        }
        if (!config.visuals.titleBarWhiteButtons) {
            config.visuals.titleBarButtons = WindowButtonStyle.BLACK;
        }
        config.visuals.titleBarWhiteButtons = null;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated titleBarWhiteButtons -> titleBarButtons={}",
                config.visuals.titleBarButtons);
    }

    /**
     * Moves the infested-plot outline height onto its ground-anchored replacement.
     *
     * <p>The old height was measured from the player's feet, so the whole outline rode up and down
     * with every jump; it now grows from the Garden floor, and the sensible size for a wall you are
     * meant to spot from across the island is much taller than the old default. So a config still
     * sitting on that default is moved to the new one, while <b>a value the player actually chose is
     * carried over unchanged</b> - the point is to retire a default nobody picked, not to overwrite a
     * decision. Nulling the legacy field afterwards makes it a one-shot: a later return to 30 is a
     * choice and stays.
     */
    @SuppressWarnings("deprecation")
    private void migrateGardenPlotHeight(SBSConfig config) {
        if (config.garden == null || config.garden.pestPlotHeight == null) {
            return;
        }
        int legacy = config.garden.pestPlotHeight;
        if (legacy != LEGACY_PLOT_HEIGHT_DEFAULT) {
            config.garden.pestPlotWallHeight = Math.max(1, Math.min(256, legacy));
        }
        config.garden.pestPlotHeight = null;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated pestPlotHeight={} -> pestPlotWallHeight={}",
                legacy, config.garden.pestPlotWallHeight);
    }

    /** The outline height's default before it was anchored to the ground. */
    private static final int LEGACY_PLOT_HEIGHT_DEFAULT = 30;

    /**
     * Retires the God Potion / Booster Cookie HUD cards in favour of the Custom Scoreboard rows.
     *
     * <p>Unlike the other migrations this one deliberately does <b>not</b> carry the old value over.
     * Both cards were on by default and the scoreboard rows are on by default too, so keeping them
     * would show every existing player the same two timers twice - which is the one outcome moving
     * them into the sidebar was meant to avoid. The cards are still there in the Active Buffs module
     * for anyone who wants them back; nulling the legacy fields makes this a one-shot, so switching
     * one back on afterwards is a choice and stays.
     */
    /**
     * Points the sidebar's and chat's number formats at the mod-wide Shorten Numbers switch.
     *
     * <p>Both shipped with their own setting defaulting to "leave the server's text alone", which
     * meant turning Shorten Numbers on did nothing to the two surfaces carrying the most numbers in
     * the game. Changing the default only helps a fresh install - every config written before this
     * already has {@code SERVER} in it - so an existing one is carried over too.
     *
     * <p>One-shot, and only over the value the old default wrote: a player who deliberately chose
     * {@code Shortened} or {@code Full} keeps it, and anyone who picks {@code Server} after the
     * migration keeps that as well, because the marker is set either way.
     */
    @SuppressWarnings("deprecation")
    /**
     * One-time (2026-11-26): AH Flip Source "Local" used to be the client-side scan; it now means the
     * dev flip program on 127.0.0.1:3020, which normal players do not run. Every config is moved to
     * Server once; from then on Local is only what the player picks on the switch.
     */
    private void migrateFlipSourceToServer(SBSConfig config) {
        SBSConfig.AhFlipAlertSettings flips = config.ahFlips;
        if (flips == null || flips.flipSourceServerMigrated) {
            return;
        }
        if (flips.flipSource == null) {
            flips.flipSource = new SBSConfig.SourceChoice();
        }
        flips.flipSource.preferLocal = false;
        flips.flipSource.pinned = false;
        flips.flipSourceServerMigrated = true;
    }

    private void migrateNumberFormats(SBSConfig config) {
        if (Boolean.TRUE.equals(config.numberFormatsFollowGlobal)) {
            return;
        }
        config.numberFormatsFollowGlobal = Boolean.TRUE;
        boolean migrated = false;
        if (config.customScoreboard != null
                && config.customScoreboard.numberFormat == NumberTextFormat.SERVER) {
            config.customScoreboard.numberFormat = NumberTextFormat.AUTO;
            migrated = true;
        }
        if (config.chatOptions != null && config.chatOptions.numberFormat == NumberTextFormat.SERVER) {
            config.chatOptions.numberFormat = NumberTextFormat.AUTO;
            migrated = true;
        }
        if (migrated) {
            SkyblockSimplifiedSBS.LOGGER.info(
                    "[SBS] Number formats now follow the Shorten Numbers setting");
        }
    }

    /**
     * Folds the three per-effect chroma speeds into the single {@code theme.chromaSpeed}.
     *
     * <p>Takes the first one the player actually moved, in the order the settings page listed them,
     * rather than averaging or preferring a particular effect: whichever they last cared enough to
     * drag is the pace they wanted chroma to run at, and carrying one across is the only outcome
     * that cannot surprise them. All three at the old default means they never had an opinion, so
     * the new default stands.
     *
     * <p>Nulling the legacy fields makes this one-shot, so changing the master afterwards sticks.
     */
    /**
     * Carries every setting that used to be called "ESP" onto its "Highlight" name.
     *
     * <p>The rename was to the feature, not to what anyone chose: a player who switched the Pest
     * highlight on wants the Pest Highlight on. Gson keys off the field name, so without this the renamed
     * fields simply take their defaults and every one of these settings silently reverts - which for
     * the three that default to {@code true} means a feature quietly turning itself back on.
     *
     * <p>The legacy fields are boxed so {@code null} means "this config predates the rename" and
     * {@code false} means "the player turned it off". A primitive could not tell those apart, and
     * would migrate an unset key as a deliberate {@code false} over the new default.
     *
     * <p>Each is nulled after it is read, so this is a one-shot: a later change back is the player's
     * and is never overwritten on the next load.
     *
     * <p>Pinned favourites move too. They store {@code module:option} ids, and two module ids
     * changed with the rename - an unresolvable favourite is hidden rather than deleted, so without
     * this the pin would not error, it would just stop appearing, which is the harder thing to
     * notice.
     */
    @SuppressWarnings("deprecation")
    private void migrateHighlightNames(SBSConfig config) {
        int moved = 0;
        if (config.partyEsp != null) {
            config.partyHighlight = config.partyEsp;
            config.partyEsp = null;
            moved++;
        }
        SBSConfig.CarryCounterSettings carry = config.carryCounter;
        if (carry != null) {
            if (carry.espEnabled != null) {
                carry.highlightEnabled = carry.espEnabled;
                carry.espEnabled = null;
                moved++;
            }
            if (carry.espColor != null) {
                carry.highlightColor = carry.espColor;
                carry.espColor = null;
                moved++;
            }
            if (carry.espLabel != null) {
                carry.highlightLabel = carry.espLabel;
                carry.espLabel = null;
                moved++;
            }
            if (carry.espOwnedOnly != null) {
                carry.highlightOwnedOnly = carry.espOwnedOnly;
                carry.espOwnedOnly = null;
                moved++;
            }
            if (carry.espActiveBossOnly != null) {
                carry.highlightActiveBossOnly = carry.espActiveBossOnly;
                carry.espActiveBossOnly = null;
                moved++;
            }
            if (carry.espTracer != null) {
                carry.highlightTracer = carry.espTracer;
                carry.espTracer = null;
                moved++;
            }
        }
        SBSConfig.GardenSettings garden = config.garden;
        if (garden != null) {
            if (garden.pestEsp != null) {
                garden.pestHighlight = garden.pestEsp;
                garden.pestEsp = null;
                moved++;
            }
            if (garden.pestEspTracer != null) {
                garden.pestHighlightTracer = garden.pestEspTracer;
                garden.pestEspTracer = null;
                moved++;
            }
            if (garden.pestEspColor != null) {
                garden.pestHighlightColor = garden.pestEspColor;
                garden.pestEspColor = null;
                moved++;
            }
        }
        moved += migrateHighlightFavourites(config);
        if (moved > 0) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated {} ESP setting(s) to their Highlight names.",
                    moved);
        }
    }

    /** Repoints pinned favourites at the two module ids the rename changed. */
    private int migrateHighlightFavourites(SBSConfig config) {
        if (config.favorites == null || config.favorites.optionIds == null) {
            return 0;
        }
        int moved = 0;
        java.util.List<String> ids = config.favorites.optionIds;
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (id == null) {
                continue;
            }
            if (id.startsWith("party_esp:")) {
                ids.set(i, "party_highlight:" + id.substring("party_esp:".length()));
                moved++;
            } else if (id.startsWith("frozen_corpse_esp:")) {
                ids.set(i, "frozen_corpse_highlight:" + id.substring("frozen_corpse_esp:".length()));
                moved++;
            }
        }
        return moved;
    }

    @SuppressWarnings("deprecation")
    private void migrateChromaSpeed(SBSConfig config) {
        if (config.itemOverlay == null || config.theme == null) {
            return;
        }
        Integer[] legacy = {config.itemOverlay.chromaEnchantSpeed,
                config.itemOverlay.chromaUltimateSpeed, config.itemOverlay.chromaSkillSpeed};
        if (legacy[0] == null && legacy[1] == null && legacy[2] == null) {
            return;   // already migrated, or a config written after the change
        }
        for (Integer value : legacy) {
            if (value != null && value != LEGACY_CHROMA_SPEED_DEFAULT) {
                config.theme.chromaSpeed = Math.max(Chroma.MIN_SPEED,
                        Math.min(Chroma.MAX_SPEED, value));
                break;
            }
        }
        config.itemOverlay.chromaEnchantSpeed = null;
        config.itemOverlay.chromaUltimateSpeed = null;
        config.itemOverlay.chromaSkillSpeed = null;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated per-effect chroma speeds -> chromaSpeed={}",
                config.theme.chromaSpeed);
    }

    /** What all three per-effect chroma speeds defaulted to before they were folded into one. */
    private static final int LEGACY_CHROMA_SPEED_DEFAULT = 100;

    private void migrateBuffCards(SBSConfig config) {
        if (config.buffs == null
                || (config.buffs.showGodPotion == null && config.buffs.showCookieBuff == null)) {
            return;
        }
        config.buffs.showGodPotion = null;
        config.buffs.showCookieBuff = null;
        SkyblockSimplifiedSBS.LOGGER.info(
                "[SBS] Migrated buff timers from HUD cards to Custom Scoreboard rows");
    }

    /**
     * Carries the retired desktop-notification toggles onto the alert-channel system.
     *
     * <p>Each old toggle becomes <b>Title + Sound</b> - the in-game path those alerts already had.
     * Deliberately <i>not</i> the narrator: someone who switched on a desktop notification consented
     * to a popup, not to their computer speaking. Turning speech on for them during an update would
     * be a bigger behaviour change than the removal it is replacing, so the narrator stays opt-in
     * and the one-time notice below points at it.
     *
     * <p>The legacy fields are boxed, so this only fires for a config that actually carried them and
     * nulling them afterwards makes it a one-shot: a channel switched off later stays off.
     */
    @SuppressWarnings("deprecation")
    private void migrateDesktopNotifications(SBSConfig config) {
        boolean migrated = false;
        if (config.garden != null) {
            if (config.garden.pestSpawnNotification != null) {
                if (config.garden.pestSpawnNotification) {
                    config.garden.pestSpawnChannels |= AlertChannels.TITLE_AND_SOUND;
                    migrated = true;
                }
                config.garden.pestSpawnNotification = null;
            }
            if (config.garden.pestReadyNotification != null) {
                if (config.garden.pestReadyNotification) {
                    config.garden.pestReadyChannels |= AlertChannels.TITLE_AND_SOUND;
                    migrated = true;
                }
                config.garden.pestReadyNotification = null;
            }
        }
        if (config.reminders != null && config.reminders.systemNotification != null) {
            if (config.reminders.systemNotification) {
                // Reminders already always send a chat line, so the useful addition is the ping.
                config.reminders.extraChannels |= AlertChannel.SOUND.bit();
                migrated = true;
            }
            config.reminders.systemNotification = null;
        }
        if (migrated) {
            // Arms the one-time in-game notice: a setting that quietly changed shape needs to be
            // explained where the player will see it, not only in a log nobody reads.
            config.alerts.desktopRemovalNoticeShown = false;
            SkyblockSimplifiedSBS.LOGGER.info(
                    "[SBS] Migrated desktop notifications to alert channels (title + sound).");
        }
    }

    /**
     * Moves the Hunting/Fusion hotkeys from their old home in the Fishing settings into the new
     * Hunting module. The boxed legacy fields are only non-null when an older config carried them,
     * so a bound key survives the move; they are nulled afterwards so the next write drops them.
     */
    @SuppressWarnings("deprecation")
    private void migrateHuntingKeys(SBSConfig config) {
        if (config.fishing == null || config.hunting == null) {
            return;
        }
        boolean migrated = false;
        if (config.fishing.huntingKey != null) {
            config.hunting.huntingKey = config.fishing.huntingKey;
            config.fishing.huntingKey = null;
            migrated = true;
        }
        if (config.fishing.huntingCommand != null) {
            config.hunting.huntingCommand = config.fishing.huntingCommand;
            config.fishing.huntingCommand = null;
            migrated = true;
        }
        if (config.fishing.shardFusionKey != null) {
            config.hunting.shardFusionKey = config.fishing.shardFusionKey;
            config.fishing.shardFusionKey = null;
            migrated = true;
        }
        if (config.fishing.shardFusionCommand != null) {
            config.hunting.shardFusionCommand = config.fishing.shardFusionCommand;
            config.fishing.shardFusionCommand = null;
            migrated = true;
        }
        if (migrated) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS] Migrated hunting hotkeys fishing -> hunting");
        }
    }

    /**
     * Folds each keybind's old inline single action into its new {@code actions} list, so a player
     * who already had keybinds keeps every one of them working unchanged (the migrated step gets
     * delay 0, i.e. the same instant behaviour as before). The legacy fields are nulled afterwards
     * so the next write drops them from config.json for good.
     */
    private void migrateKeybindActions(SBSConfig config) {
        if (config.keybinds == null) {
            return;
        }
        int migrated = 0;
        for (var keybind : config.keybinds) {
            if (keybind != null && keybind.migrateLegacyAction()) {
                migrated++;
            }
        }
        if (migrated > 0) {
            SkyblockSimplifiedSBS.LOGGER.info(
                    "[SBS] Migrated {} keybind(s) to the delayed-action list", migrated);
        }
    }

    /**
     * Persists the current in-memory config to disk - debounced: the write happens
     * {@link DebouncedSave#DELAY_MS} after the last call, off the client thread, or at the next
     * {@link #flush()} (screen change, game stop), whichever comes first.
     */
    public void save() {
        revision++;
        get();
        lastSave = System.currentTimeMillis();
        pending.request(lastSave);
    }

    /** Client tick: writes a settled change, and every few minutes a backup. */
    public void tick() {
        long now = System.currentTimeMillis();
        pending.tick(now);
        maybeBackup(now);
    }

    /** Writes a pending change now, on this thread. */
    public void flush() {
        pending.flush();
    }

    /**
     * Throws away every setting in the active profile and writes a fresh default config.
     *
     * <p><b>Scope is exactly one file:</b> {@code config.json} of the profile you are on. Things that
     * deliberately live outside it are untouched - the licence token
     * ({@code license/token.json}, shared by every profile), the HUD layout
     * ({@code gui/hud_layout.json}), and the per-account/profile caches under {@code Accounts/}.
     * That split is the whole reason those files exist, and a reset that silently signed you out
     * would be a far worse surprise than one that left a saved layout behind.
     */
    public void resetToDefaults() {
        pending.discard();
        config = new SBSConfig();
        revision++;
        writeToDisk(config);
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Reset all settings in profile '{}' to defaults",
                ConfigProfiles.getInstance().active());
    }

    /**
     * Switches off every feature toggle in the config, and returns how many it turned off.
     *
     * <p>Every {@code boolean} in the settings tree goes {@code false} - not just the fields named
     * {@code enabled}, because only 53 of the 82 settings groups have one and a sweep of those alone
     * would leave whole modules (the HUD, Visuals, Item Overlay, Dungeons...) running while claiming
     * everything was off.
     *
     * <p><b>Narrowing flags are swept too, and that is safe:</b> a flag like "only my minibosses"
     * reads as "show more" when false, but the feature it narrows is itself now off, so nothing is
     * drawn either way. Turning them back on restores their own defaults through
     * {@link #resetToDefaults()}.
     *
     * <p>Two things are deliberately skipped. <b>Collections are never entered</b>: a saved keybind
     * or route is <i>data</i>, and it carries booleans of its own that have nothing to do with
     * feature switches - sweeping into a list would quietly corrupt what the player saved rather
     * than disable anything. <b>Boxed {@code Boolean} fields are never written</b>: those are the
     * legacy fields the migrations read, where {@code null} means "nothing to migrate" and writing
     * {@code false} would resurrect a dead key and re-run a migration against it.
     */
    public int disableAllFeatures() {
        SBSConfig target = get();
        int changed = 0;
        for (Field field : SBSConfig.class.getFields()) {
            Object group = readGroup(target, field);
            if (group != null) {
                changed += disableIn(group, true);
            }
        }
        revision++;
        writeToDisk(target);
        SkyblockSimplifiedSBS.LOGGER.info("[SBS] Disabled {} feature toggle(s)", changed);
        return changed;
    }

    /** The settings object held by a field, or {@code null} when the field is not one. */
    private static Object readGroup(Object owner, Field field) {
        if (Modifier.isStatic(field.getModifiers()) || !isSettingsType(field.getType())) {
            return null;
        }
        try {
            return field.get(owner);
        } catch (IllegalAccessException unreachable) {
            return null;
        }
    }

    /** A settings group is a class declared inside {@link SBSConfig} - never a list, map or enum. */
    private static boolean isSettingsType(Class<?> type) {
        return type.getEnclosingClass() == SBSConfig.class && !type.isEnum();
    }

    /**
     * Sets every primitive boolean on one settings object to {@code false}, descending one level into
     * nested settings objects. {@code recurse} stops it going deeper than that - the config is flat
     * inside a group, and an unbounded walk is how a sweep like this ends up inside saved data.
     */
    private static int disableIn(Object group, boolean recurse) {
        int changed = 0;
        for (Field field : group.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers())) {
                continue;
            }
            try {
                if (field.getType() == boolean.class) {
                    if (field.getBoolean(group)) {
                        field.setBoolean(group, false);
                        changed++;
                    }
                } else if (recurse && isSettingsType(field.getType())) {
                    Object nested = field.get(group);
                    if (nested != null) {
                        changed += disableIn(nested, false);
                    }
                }
            } catch (IllegalAccessException skip) {
                // A field the JVM will not let us touch is one we simply leave alone.
            }
        }
        return changed;
    }

    /**
     * Reads the config; when it is unreadable it is moved aside (never overwritten) and the newest
     * backup that parses is restored in its place. Null when neither works - defaults follow.
     */
    private SBSConfig readOrRecover(Path path) {
        try {
            SBSConfig cfg = parse(path);
            if (cfg != null) {
                return cfg;
            }
            throw new IOException("empty config");
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.error("[SBS] Failed to read config {}", path, e);
        }
        try {
            Path aside = ConfigBackups.quarantine(path, System.currentTimeMillis());
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS] Kept the unreadable config as {}", aside);
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.error("[SBS] Could not move the unreadable config aside", e);
        }
        for (Path backup : ConfigBackups.backupsNewestFirst(path)) {
            try {
                SBSConfig cfg = parse(backup);
                if (cfg != null) {
                    ConfigBackups.writeAtomic(path, Files.readString(backup));
                    SkyblockSimplifiedSBS.LOGGER.warn("[SBS] Restored config from backup {}", backup);
                    return cfg;
                }
            } catch (Exception e) {
                SkyblockSimplifiedSBS.LOGGER.error("[SBS] Backup {} is unreadable too", backup, e);
            }
        }
        return null;
    }

    /** Reads a config file; null when it is empty. Package-private for the migration tests. */
    static SBSConfig parse(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path)) {
            JsonElement root = SBSFiles.GSON.fromJson(reader, JsonElement.class);
            if (root instanceof JsonObject config) {
                int kept = QuietDefaults.keepOldDefaults(config);
                if (kept > 0) {
                    SkyblockSimplifiedSBS.LOGGER.info(
                            "[SBS] Kept {} switches on that a new install ships off", kept);
                }
            }
            return SBSFiles.GSON.fromJson(root, SBSConfig.class);
        }
    }

    private long lastBackup = System.currentTimeMillis();
    private volatile long lastSave;

    /** Called from {@link #tick()}: queues a backup behind any pending write on the one IO thread. */
    private void maybeBackup(long now) {
        if (config == null || !ConfigBackups.due(now, lastBackup, lastSave)) {
            return;
        }
        lastBackup = now;
        Path path = configPath();
        SbsExecutors.io().execute(() -> {
            try {
                ConfigBackups.backupNow(path);
            } catch (IOException e) {
                SkyblockSimplifiedSBS.LOGGER.warn("[SBS] Config backup failed", e);
            }
        });
    }

    private void writeToDisk(SBSConfig data) {
        writeText(configPath(), SBSFiles.GSON.toJson(data));
    }

    private void writeText(Path path, String json) {
        lastSave = System.currentTimeMillis();
        try {
            ConfigBackups.writeAtomic(path, json);
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.error("[SBS] Failed to write config", e);
        }
    }
}
