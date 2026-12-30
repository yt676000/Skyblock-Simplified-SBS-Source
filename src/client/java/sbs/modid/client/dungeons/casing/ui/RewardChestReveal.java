/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.item.Rarity;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.dungeons.casing.logic.PoolMatch;
import sbs.modid.client.dungeons.casing.logic.RevealPick;
import sbs.modid.client.dungeons.casing.logic.RewardChestPoolStore;
import sbs.modid.client.dungeons.casing.model.CaseItem;
import sbs.modid.client.dungeons.casing.render.CaseOpeningView;
import sbs.modid.client.dungeons.casing.render.SlotMachine;
import sbs.modid.client.dungeons.casing.render.WinEffects;
import sbs.modid.client.dungeons.chest.DungeonChestValue;
import sbs.modid.client.dungeons.profit.logic.DungeonProfitTracker;
import sbs.modid.client.dungeons.run.logic.DungeonStateManager;
import sbs.modid.client.economy.prices.BazaarPriceCache;
import sbs.modid.client.economy.prices.LbinCache;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;
import sbs.modid.client.ui.render.MenuFrame;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Plays the case opening over a dungeon reward chest the first time its menu is opened, and over a
 * whole run's chests at Croesus.
 *
 * <p><b>Why on the menu and not on the purchase.</b> Hypixel lists a chest's contents before it is
 * bought, and a run page at Croesus lists those of every chest, so the menu is the last moment the
 * result is still unknown. The menu stays open underneath and nothing is sent: this covers it until the
 * player closes the cover.
 *
 * <p><b>Input.</b> The buy button is hidden behind the cover, so every click, scroll and key is
 * swallowed while it is up - one that fell through could buy the chest. Only Escape still reaches the
 * menu and closes it. Closing the cover shows the normal menu; buying stays the player's own click.
 *
 * <p>The floor comes from the scoreboard inside a run and from the run page's title at Croesus.
 * Without a floor and tier that have a known pool nothing is played.
 */
public final class RewardChestReveal {

    private static final RewardChestReveal INSTANCE = new RewardChestReveal();

    /** Chest tiers from the cheapest; {@code CaseOpeningSettings.fromTier} is an index into them. */
    public static final List<String> TIERS = List.of("WOOD", "GOLD", "DIAMOND", "EMERALD", "OBSIDIAN", "BEDROCK");
    /** Near misses up to this chance get the full build-up: the handle, the dyes and the like. */
    private static final double RARE_MISS = 0.01;
    private static final String OPEN_ITEM = "Open Reward Chest";
    /** The loot previews' row (recorded F1 menus, 2026-10-04: slots 11 to 15). */
    private static final int PREVIEW_FROM = 9;
    private static final int PREVIEW_TO = 17;
    /**
     * Clicks swallowed after the cover has gone. Its Close button can lie over "Open Reward Chest", so
     * the second half of a double click would otherwise buy the chest.
     */
    private static final long CLICK_GUARD_MS = 600L;

    // Render thread only.
    private AbstractContainerMenu activeMenu;
    private CaseOpeningView view;
    /** The chests the cover shows, marked played when it closes. */
    private final Set<String> activeKeys = new HashSet<>();
    private AbstractContainerScreen<?> closedOn;
    private long closedAt;
    private AbstractContainerMenu checkedMenu;
    private int checkedState;
    private AbstractContainerScreen<?> titleScreen;
    /** The tier the open menu is titled with, or {@code null} for any other menu. */
    private String tier;
    /** Whether the open menu is a Croesus run page. */
    private boolean runPage;
    /** The floor of the Croesus run page seen last in this world, or {@code null}. */
    private String pageFloor;
    private ClientLevel level;
    /** Chests whose cover was closed in this world, so looking into one again shows it at once. */
    private final Set<String> played = new HashSet<>();

    private RewardChestReveal() {
    }

    public static RewardChestReveal getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.CaseOpeningSettings cfg() {
        return ConfigManager.getInstance().get().caseOpening;
    }

    /** Whether the cover is up over this menu. Starts it when the menu is an unplayed chest. */
    public boolean isActive(AbstractContainerScreen<?> screen) {
        if (screen == null || !cfg().enabled) {
            activeMenu = null;
            return false;
        }
        readTitle(screen);
        if (tier == null && !runPage) {
            return false;
        }
        AbstractContainerMenu menu = screen.getMenu();
        if (menu == activeMenu) {
            return true;
        }
        // Once per content change: the listing arrives after the menu, and a reroll replaces it.
        if (menu != checkedMenu || menu.getStateId() != checkedState) {
            checkedMenu = menu;
            checkedState = menu.getStateId();
            if (runPage) {
                startBoard(menu);
            } else {
                startChest(menu);
            }
        }
        return menu == activeMenu;
    }

    /** The menu's tier or run-page floor, read once per screen. A new world forgets everything. */
    private void readTitle(AbstractContainerScreen<?> screen) {
        if (screen == titleScreen) {
            return;
        }
        titleScreen = screen;
        activeMenu = null;
        checkedMenu = null;
        if (level != Minecraft.getInstance().level) {
            level = Minecraft.getInstance().level;
            played.clear();
            pageFloor = null;
        }
        String title = MenuFrame.of(screen).normalised();
        String floor = DungeonProfitTracker.croesusPageFloor(title);
        runPage = floor != null;
        if (runPage) {
            pageFloor = floor;
        } else if (title.contains("croesus") || title.contains("catacombs")) {
            // The run list, or a run page this cannot read: the last run's floor no longer applies.
            pageFloor = null;
        }
        tier = tierOf(title);
    }

    /** {@code "obsidian"} or {@code "obsidian chest"} to {@code OBSIDIAN}; {@code null} for another menu. */
    static String tierOf(String normalisedTitle) {
        String name = normalisedTitle.endsWith(" chest")
                ? normalisedTitle.substring(0, normalisedTitle.length() - 6) : normalisedTitle;
        String upper = name.toUpperCase(Locale.ROOT);
        return TIERS.contains(upper) ? upper : null;
    }

    private String floor() {
        DungeonStateManager dungeon = DungeonStateManager.getInstance();
        return dungeon.onFloor() ? dungeon.floorLabel() : pageFloor;
    }

    private static String key(String tier, DungeonChestValue.Chest chest) {
        StringBuilder key = new StringBuilder(tier);
        for (DungeonChestValue.Loot item : chest.loot()) {
            key.append('|').append(item.name()).append('x').append(item.count());
        }
        return key.toString();
    }

    /** A single chest's preview menu. */
    private void startChest(AbstractContainerMenu menu) {
        DungeonChestValue.Chest chest = null;
        List<ItemStack> previews = new ArrayList<>();
        for (int i = 0; i < menu.slots.size() - 36; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            String name = name(stack);
            if (name.equals(OPEN_ITEM)) {
                chest = DungeonChestValue.of(stack);
            } else if (i >= PREVIEW_FROM && i <= PREVIEW_TO && !name.isEmpty()) {
                previews.add(stack.copy());
            }
        }
        if (chest == null || chest.loot().isEmpty() || TIERS.indexOf(tier) < cfg().fromTier
                || played.contains(key(tier, chest))) {
            return;
        }
        String floor = floor();
        if (RewardChestPoolStore.pool(floor, tier).isEmpty()) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dungeon] case opening: no pool for {} on floor {}", tier, floor);
            return;
        }
        show(menu, List.of(machine(floor, tier, chest, previews)), false, List.of(key(tier, chest)));
    }

    /** A Croesus run page: every chest of the run, and the tiers it does not have greyed out. */
    private void startBoard(AbstractContainerMenu menu) {
        Map<String, DungeonChestValue.Chest> chests = new HashMap<>();
        Set<String> present = new HashSet<>();
        for (int i = 0; i < menu.slots.size() - 36; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            String chestTier = tierOf(name(stack).toLowerCase(Locale.ROOT));
            if (chestTier == null) {
                continue;
            }
            present.add(chestTier);
            DungeonChestValue.Chest chest = DungeonChestValue.of(stack);
            if (chest != null && !chest.loot().isEmpty()) {
                chests.put(chestTier, chest);
            }
        }
        boolean unseen = false;
        List<String> keys = new ArrayList<>();
        List<CaseOpeningView.Machine> machines = new ArrayList<>();
        for (String chestTier : TIERS) {
            DungeonChestValue.Chest chest = chests.get(chestTier);
            if (chest == null) {
                // There but without a listing: perhaps a chest that was opened already (not recorded).
                machines.add(present.contains(chestTier)
                        ? CaseOpeningView.Machine.missing(chestTier, title(chestTier), "No contents")
                        : missing(pageFloor, chestTier));
                continue;
            }
            CaseOpeningView.Machine machine = machine(pageFloor, chestTier, chest, List.of());
            String key = key(chestTier, chest);
            keys.add(key);
            if (played.contains(key)) {
                machine.reels().spin(0);   // already seen: stands on its result
            } else {
                unseen |= TIERS.indexOf(chestTier) >= cfg().fromTier;
            }
            machines.add(machine);
        }
        if (unseen) {
            show(menu, machines, true, keys);
        }
    }

    private void show(AbstractContainerMenu menu, List<CaseOpeningView.Machine> machines, boolean board,
                      List<String> keys) {
        nearMiss(floor(), machines, false);
        view = new CaseOpeningView(machines, board);
        activeKeys.clear();
        activeKeys.addAll(keys);
        activeMenu = menu;
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dungeon] case opening: {} chest(s) on {}", keys.size(), floor());
    }

    private static String name(ItemStack stack) {
        return stack.isEmpty() ? "" : PlainText.strip(stack.getHoverName().getString()).trim();
    }

    private static String title(String tier) {
        return tier.charAt(0) + tier.substring(1).toLowerCase(Locale.ROOT);
    }

    /** The greyed-out place of a chest the run does not have. */
    public static CaseOpeningView.Machine missing(String floor, String tier) {
        return CaseOpeningView.Machine.missing(tier, title(tier),
                RewardChestPoolStore.pool(floor, tier).isEmpty() ? "Not on this floor" : "Not reached");
    }

    /**
     * The slot machine of one chest.
     *
     * @param previews the menu's own items, in the order of the contents; when there is not one per line
     *                 the items are looked up in the pool by name
     */
    public static CaseOpeningView.Machine machine(String floor, String tier, DungeonChestValue.Chest chest,
                                                  List<ItemStack> previews) {
        List<CaseItem> pool = RewardChestPoolStore.pool(floor, tier);
        List<DungeonChestValue.Loot> loot = chest.loot();
        boolean matched = previews.size() == loot.size();
        List<CaseOpeningView.Prize> prizes = new ArrayList<>();
        List<RevealPick.Candidate> candidates = new ArrayList<>();
        // The last two places are always Undead and Wither Essence, everything else comes before them in no
        // fixed order (every chest recorded, F1 and F3). So an essence reel rolls its essence only.
        List<List<CaseItem>> fillers = new ArrayList<>();
        List<CaseItem> items = pool.stream().filter(i -> !CaseOpeningView.essence(i)).toList();
        for (int i = 0; i < loot.size(); i++) {
            DungeonChestValue.Loot line = loot.get(i);
            CaseItem item = PoolMatch.find(line.name(), pool);
            for (int k = 0; item == null && k < pool.size(); k++) {
                ItemStack icon = SkyBlockItemIcons.getInstance().iconShared(pool.get(k).id(), null, 1);
                if (name(icon).equals(line.name())) {
                    item = pool.get(k);   // pets and items whose id is not their name
                }
            }
            // An essence preview has no rarity line, only a pink name.
            boolean essence = item != null && CaseOpeningView.essence(item);
            Rarity shown = matched && !essence ? Rarity.detect(previews.get(i)) : null;
            if (item == null || shown != null) {
                item = new CaseItem(item == null ? line.name() : item.id(), shown);
            }
            fillers.add(essence ? List.of(item) : items);
            prizes.add(new CaseOpeningView.Prize(item, line.count(), matched ? previews.get(i) : null,
                    line.count() > 1 ? line.name() + " x" + line.count() : line.name()));
            candidates.add(new RevealPick.Candidate(line.name(), line.priced() ? line.total() : null, item.rarity()));
        }
        SlotMachine reels = new SlotMachine(fillers, prizes.stream().map(CaseOpeningView.Prize::item).toList(),
                cfg().spinMs, System.nanoTime(), System.currentTimeMillis());
        int best = RevealPick.best(candidates);
        return new CaseOpeningView.Machine(tier, title(tier), null, reels, prizes, best,
                prizes.get(best).item().id().startsWith("DYE_") ? WinEffects.MAX : WinEffects.level(candidates.get(best)),
                candidates.get(best).value(), valuable(pool), chest.profit(), chest.complete());
    }

    /** Something a chest could have held, for a near miss. */
    private record Miss(CaseOpeningView.Machine machine, CaseItem item, double chance) {
    }

    /**
     * Now and then one reel stops right beside something valuable the chest did not hold: the rarer the item,
     * the rarer the miss. One for all machines of a screen at most, and never when there is a real big win.
     *
     * @param always for the preview: the rarest one, for certain
     */
    public static void nearMiss(String floor, List<CaseOpeningView.Machine> machines, boolean always) {
        if (!cfg().nearMisses) {
            return;
        }
        // By item, so that six machines do not roll six times for the same one.
        Map<String, Miss> misses = new HashMap<>();
        for (CaseOpeningView.Machine machine : machines) {
            if (machine.level() >= WinEffects.BIG) {
                return;
            }
            if (machine.reels() == null || machine.reels().spinning()
                    || CaseOpeningView.essence(machine.reels().result(0))) {
                continue;
            }
            for (CaseItem item : missable(floor, machine)) {
                Miss miss = new Miss(machine, item,
                        RewardChestPoolStore.nearMissChance(floor, machine.tier(), item.id()));
                misses.merge(item.id(), miss, (a, b) -> b.chance() > a.chance() ? b : a);
            }
        }
        Random random = new Random();
        double scale = cfg().nearMissScale / 100.0;
        // The rarest is asked first, so a common one never takes its turn.
        misses.values().stream().sorted(Comparator.comparingDouble(Miss::chance))
                .filter(miss -> always || random.nextDouble() < miss.chance() * scale)
                .findFirst().ifPresent(miss -> {
                    SlotMachine reels = miss.machine().reels();
                    int reel = 0;
                    while (reel + 1 < reels.reels() && !CaseOpeningView.essence(reels.result(reel + 1))) {
                        reel++;
                    }
                    reels.nearMiss(reel, miss.item(), miss.chance() <= RARE_MISS, always || random.nextInt(4) != 0);
                });
    }

    /** What a chest can hold that would be a big win, without what it does hold. */
    private static List<CaseItem> missable(String floor, CaseOpeningView.Machine machine) {
        Set<String> inside = new HashSet<>();
        machine.prizes().forEach(prize -> inside.add(prize.item().id()));
        return RewardChestPoolStore.pool(floor, machine.tier()).stream()
                .filter(i -> machine.valuable().contains(i.id()) && !inside.contains(i.id())).toList();
    }

    private static Long price(CaseItem item) {
        var bazaar = BazaarPriceCache.getInstance().get(item.id().indexOf(';') < 0 ? item.id()
                : "ENCHANTMENT_" + item.id().replace(';', '_'));
        return bazaar != null && bazaar.sell() > 0 ? (Long) (long) bazaar.sell()
                : LbinCache.getInstance().getLbin(item.id());
    }

    /** The ids in a pool that would be a big win, whether or not one is in the chest. */
    private static Set<String> valuable(List<CaseItem> pool) {
        Set<String> out = new HashSet<>();
        for (CaseItem item : pool) {
            Long price = price(item);
            // Dyes count without a price too.
            if (item.id().startsWith("DYE_") || !CaseOpeningView.essence(item)
                    && WinEffects.level(new RevealPick.Candidate(item.id(), price, item.rarity())) >= WinEffects.BIG) {
                out.add(item.id());
            }
        }
        return out;
    }

    /** Draws the cover; called from the top layer while {@link #isActive}. */
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        view.render(g, Minecraft.getInstance().font, g.guiWidth(), g.guiHeight(), mouseX, mouseY,
                System.currentTimeMillis());
    }

    /** A click on the menu. Returns {@code true} when it must not reach it. */
    public boolean handleClick(AbstractContainerScreen<?> screen, double mx, double my) {
        long now = System.currentTimeMillis();
        if (!isActive(screen)) {
            return screen == closedOn && now - closedAt < CLICK_GUARD_MS;
        }
        if (view.click(mx, my, now)) {
            played.addAll(activeKeys);
            closedOn = screen;
            activeMenu = null;
            closedAt = now;
        }
        return true;
    }
}
