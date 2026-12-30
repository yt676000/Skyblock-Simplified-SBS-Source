/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.recipe.ui;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.economy.crafthelper.logic.CraftHelper;
import sbs.modid.client.economy.crafthelper.logic.CraftPins;
import sbs.modid.client.economy.crafthelper.ui.CraftTreePanel;
import sbs.modid.client.economy.pricehistory.ui.PriceHistoryScreen;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.component.SciFiButton;
import sbs.modid.client.ui.theme.SBSTheme;
import sbs.modid.client.economy.recipe.model.ItemFilter;
import sbs.modid.client.economy.recipe.model.ItemRef;
import sbs.modid.client.economy.recipe.logic.MarketSearch;
import sbs.modid.client.economy.recipe.logic.NpcShopRecipes;
import sbs.modid.client.economy.recipe.logic.RecipeLookup;
import sbs.modid.client.economy.recipe.logic.RecipePricing;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.recipe.logic.RecipeRegistry;
import sbs.modid.client.economy.recipe.logic.RepoRecipeKinds;
import sbs.modid.client.economy.recipe.model.SbsRecipe;
import sbs.modid.client.economy.recipe.logic.SearchHighlightState;
import sbs.modid.client.core.util.MathEval;
import sbs.modid.client.economy.recipe.logic.SupercraftHelper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * The Recipe Viewer: SBS-styled item search plus recipe display.
 *
 * <p>Two modes inside one panel: a scrollable search-result list (icon + name + id) under a row of
 * {@link ItemFilter} category buttons – weapons, armor, equipment, mobs &amp; NPCs, ... – which
 * narrow the list and, with an empty search box, turn it into a browsable category listing; and –
 * once an item is clicked – a detail view showing the 3x3 recipe layout, the result, aggregated
 * ingredient amounts, acquisition methods, and Prev/Next switching when multiple recipes exist. The
 * filter row belongs to the list mode only, so the detail view keeps its full height. Clicking an
 * ingredient in the grid jumps to <i>its</i> recipes. All drawing reuses
 * {@link SciFiRender}/{@link SBSTheme}; data comes from the cached {@link RecipeRegistry} so every
 * interaction is a map lookup.
 *
 * <p><b>Search Highlight Mode</b>: double-clicking the search bar toggles it; while on, matching
 * items in any open container are highlighted by the existing container-highlight render pass.
 * Closing this screen always disables it.
 */
public final class RecipeViewerScreen extends Screen {

    private static final int ROW_HEIGHT = 20;
    private static final int CELL = 20;
    private static final int RESULT_LIMIT = 100;
    private static final String SEARCH_HINT = "Search items & recipes... (double-click: highlight mode)";
    /**
     * Cap for a category browse. Higher than {@link #RESULT_LIMIT} because "show me all armor" is
     * meant to be a complete list to scroll through, not a top-N answer to a query.
     */
    private static final int BROWSE_LIMIT = 400;

    /** The filter buttons, laid out as {@link #FILTER_COLUMNS} per row above the result list. */
    private static final ItemFilter[] FILTERS = ItemFilter.values();
    private static final int FILTER_COLUMNS = 4;
    private static final int CHIP_HEIGHT = 13;
    private static final int CHIP_GAP = 2;

    private final RecipeRegistry registry = RecipeRegistry.getInstance();

    private String query;
    private ItemFilter filter = ItemFilter.ALL;
    private List<ItemRef> results = new ArrayList<>();
    private int scrollOffset;

    private ItemRef selected;
    private List<SbsRecipe> recipes = List.of();
    /** The "Obtain via" line for {@link #obtainFor}, rebuilt on a new item and at most once a second. */
    private String obtainFor;
    private String obtainLine;
    private long obtainAt;
    private int recipeIndex;

    private EditBox searchBox;

    // Cached layout.
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int dividerY;
    private int innerX;
    private int contentWidth;
    private int searchY;
    private int filterTop;
    private int listTop;
    /** Detail-view content top – the filter row is list-mode only, so the detail starts higher. */
    private int detailTop;
    private int listBottom;
    private int backY;
    // Detail-mode manual buttons (hit-tested, not widgets).
    private int navY;
    private int supercraftY;

    /** Where the viewer was opened from – decides where the final "Back" step returns to. */
    private enum Origin {
        /** Opened from the SBS module overlay → Back returns to the module screen. */
        MODULE,
        /** Opened from the inventory overlay (panel / search bar / R key) → Back reopens the inventory. */
        INVENTORY
    }

    /** One step of in-viewer navigation history (a previously viewed recipe state). */
    private record DetailState(ItemRef selected, List<SbsRecipe> recipes, int recipeIndex, boolean treeView) {
    }

    /** Stack-based one-step-back history: pushed whenever a sub-item is opened from a recipe. */
    private final Deque<DetailState> history = new ArrayDeque<>();

    private final Origin origin;

    /** Pre-selected item (from the side panel / R key); applied on init, surviving resizes. */
    private ItemRef pendingSelect;
    private boolean pendingUsages;

    /** The item whose uses the result list shows, or {@code null} while it shows a search. */
    private ItemRef usesOf;

    /**
     * The icon/row under the mouse in the last rendered frame: the price-history hotkey and the
     * Middle Click market search act on it.
     */
    private ItemRef priceKeyHovered;

    // Price table (detail mode): column width, scroll, its area, and the amounts a click copies.
    private static final int PRICE_COL_W = 50;
    private static final long COPIED_FLASH_MS = 1200L;
    private int priceScroll;
    private int priceTop;
    private int priceBottom;

    /** A copyable amount's click box in the last rendered frame, and the text it puts on the clipboard. */
    private record CopyTarget(int x0, int y0, int x1, int y1, String text) {
    }

    private final List<CopyTarget> copyTargets = new ArrayList<>();
    /** The place line of the shop offer drawn last frame; its text is the NPC's name. */
    private CopyTarget npcLink;
    private String copiedText;
    private long copiedAt;
    private int copiedX;
    private int copiedY;

    // Craft Helper: the Recipe / Tree switch, the favourite star and the tree itself (detail mode).
    private static final String[] VIEW_LABELS = {"Recipe", "Tree"};
    private static final int STAR_ON = 0xFFFFD64D;
    private boolean treeView;
    private int viewSwitchW;
    private final CraftTreePanel treePanel = new CraftTreePanel(CraftTreePanel.Action.HUD_TOGGLE, this::openFromTree);

    private static boolean craftHelperOn() {
        return CraftHelper.cfg().enabled;
    }

    private int starX() {
        return innerX + contentWidth - 9;
    }

    private int viewSwitchX() {
        return starX() - 6 - viewSwitchW;
    }

    /** Bottom of the tree area: above Supercraft when it shows, else above the nav row. */
    private int treeBottom() {
        return (sbs$canSupercraft() ? supercraftY : navY) - 4;
    }

    /** Opened from the SBS module overlay. */
    public RecipeViewerScreen() {
        super(Component.literal("Recipe Viewer"));
        this.query = "";
        this.origin = Origin.MODULE;
    }

    /** Opens the viewer pre-seeded with a query (used by the R-key lookup on hovered items). */
    public RecipeViewerScreen(String initialQuery) {
        super(Component.literal("Recipe Viewer"));
        this.query = initialQuery == null ? "" : initialQuery;
        this.origin = Origin.INVENTORY;
    }

    /** Opens the viewer directly on an item's recipes (or its usages via right-click). */
    public RecipeViewerScreen(ItemRef item, boolean usages) {
        super(Component.literal("Recipe Viewer"));
        this.query = item != null ? item.name : "";
        this.origin = Origin.INVENTORY;
        this.pendingSelect = item;
        this.pendingUsages = usages;
    }

    /** Swallows the R-key lookup's own 'r', which arrives here after the key press opened us. */
    private final RecipeLookup.CharSwallow hotkeyChar = new RecipeLookup.CharSwallow();

    /**
     * Opened by the R-key lookup directly on {@code item}: the search box starts empty and the
     * hotkey's character ({@code hotkeyChar}) is not typed into it.
     */
    public static RecipeViewerScreen forHotkey(ItemRef item, boolean usages, char hotkeyChar) {
        RecipeViewerScreen screen = new RecipeViewerScreen(item, usages);
        screen.query = "";
        screen.hotkeyChar.arm(hotkeyChar);
        return screen;
    }

    /**
     * Opened by the usage key: the result list holds everything {@code item} can be made into. Typing
     * or picking a category turns it back into the normal search.
     */
    public static RecipeViewerScreen forUses(ItemRef item, char hotkeyChar) {
        RecipeViewerScreen screen = new RecipeViewerScreen("");
        screen.usesOf = item;
        screen.hotkeyChar.arm(hotkeyChar);
        return screen;
    }

    /** Opened by the R-key lookup as a text search for {@code query}, without typing the hotkey. */
    public static RecipeViewerScreen forHotkey(String query, char hotkeyChar) {
        RecipeViewerScreen screen = new RecipeViewerScreen(query);
        screen.hotkeyChar.arm(hotkeyChar);
        return screen;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (hotkeyChar.swallow(event.codepoint())) {
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    protected void init() {
        panelW = clamp(this.width - SBSTheme.SCREEN_MARGIN * 2, SBSTheme.PANEL_MIN_WIDTH, SBSTheme.PANEL_MAX_WIDTH);
        panelH = clamp(this.height - SBSTheme.SCREEN_MARGIN * 2, SBSTheme.PANEL_MIN_HEIGHT, SBSTheme.PANEL_MAX_HEIGHT);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        dividerY = panelY + SBSTheme.HEADER_HEIGHT;
        innerX = panelX + SBSTheme.PANEL_PADDING;
        contentWidth = panelW - SBSTheme.PANEL_PADDING * 2;

        searchY = dividerY + SBSTheme.GAP_AFTER_HEADER;
        backY = panelY + panelH - SBSTheme.PANEL_PADDING - SBSTheme.SEARCH_HEIGHT;
        detailTop = searchY + SBSTheme.SEARCH_HEIGHT + SBSTheme.GAP_AFTER_SEARCH;
        filterTop = searchY + SBSTheme.SEARCH_HEIGHT + 4;
        listTop = filterTop + filterRows() * (CHIP_HEIGHT + CHIP_GAP) + SBSTheme.GAP_AFTER_SEARCH;
        listBottom = backY - SBSTheme.GAP_AFTER_SEARCH;
        navY = listBottom - SBSTheme.SEARCH_HEIGHT;
        supercraftY = navY - SBSTheme.SEARCH_HEIGHT - 4;

        addRenderableOnly(new PanelRenderable());
        viewSwitchW = sbs.modid.client.ui.render.ChipSwitch.width(this.font, VIEW_LABELS);

        int textHeight = this.font.lineHeight;
        int editY = searchY + (SBSTheme.SEARCH_HEIGHT - textHeight) / 2;
        searchBox = new EditBox(this.font, innerX + 13, editY, contentWidth - 17, textHeight,
                Component.literal("Search"));
        searchBox.setBordered(false);
        searchBox.setMaxLength(128);
        searchBox.setTextColor(SBSTheme.TEXT);
        searchBox.setHint(Component.literal(SEARCH_HINT));
        searchBox.setValue(query);
        searchBox.setResponder(this::onSearchChanged);
        addRenderableWidget(searchBox);

        addRenderableWidget(new SciFiButton(innerX, backY, contentWidth, SBSTheme.SEARCH_HEIGHT,
                Component.literal("Back"), this::onBack));

        setInitialFocus(searchBox);
        ItemRef uses = usesOf;   // a resize runs init again, and a search clears it
        onSearchChanged(query);
        if (uses != null) {
            showUses(uses);
        }

        // Direct open from the side panel / R key: jump straight to the item's recipes or usages.
        if (pendingSelect != null) {
            this.selected = pendingSelect;
            this.recipes = pendingUsages
                    ? registry.viewUsagesFor(pendingSelect.lookupId())
                    : registry.viewRecipesFor(pendingSelect.lookupId());
            this.recipeIndex = 0;
        }
        petLevelSlider = null;   // init cleared every widget
        petSliderFor = null;
        syncPetControls();
    }

    // ------------------------------------------------------------------
    // Search / selection
    // ------------------------------------------------------------------

    private void showUses(ItemRef item) {
        this.usesOf = item;
        this.results = registry.craftableFrom(item.lookupId());
        this.scrollOffset = 0;
        searchBox.setHint(Component.literal(this.font.plainSubstrByWidth(
                "Made with " + item.name + ": " + results.size() + " - type to search", contentWidth - 17)));
    }

    private void onSearchChanged(String value) {
        this.query = value;
        SearchHighlightState.getInstance().setQuery(value);
        refreshResults();
        this.selected = null; // typing returns to the result list
        syncPetControls();
        this.history.clear(); // a new search starts a fresh navigation history
    }

    /** Re-runs the query through the active filter (a filter alone is a valid, blank-query browse). */
    private void refreshResults() {
        if (usesOf != null) {
            usesOf = null;
            searchBox.setHint(Component.literal(SEARCH_HINT));
        }
        this.results = filter == ItemFilter.ALL
                ? registry.search(query, RESULT_LIMIT)
                : registry.browse(query, filter, BROWSE_LIMIT);
        this.scrollOffset = 0;
    }

    /** Clicking the active filter again clears it, so one button is always enough to get back. */
    private void selectFilter(ItemFilter picked) {
        this.filter = this.filter == picked ? ItemFilter.ALL : picked;
        refreshResults();
        this.selected = null; // a changed filter means the result list, not a stale detail view
        syncPetControls();
        this.history.clear();
    }

    private static int filterRows() {
        return (FILTERS.length + FILTER_COLUMNS - 1) / FILTER_COLUMNS;
    }

    /** Left edge of chip {@code index}; the columns divide {@link #contentWidth} exactly. */
    private int chipX(int index) {
        return innerX + (index % FILTER_COLUMNS) * contentWidth / FILTER_COLUMNS;
    }

    private int chipWidth(int index) {
        int column = index % FILTER_COLUMNS;
        return (column + 1) * contentWidth / FILTER_COLUMNS - column * contentWidth / FILTER_COLUMNS - CHIP_GAP;
    }

    private int chipY(int index) {
        return filterTop + (index / FILTER_COLUMNS) * (CHIP_HEIGHT + CHIP_GAP);
    }

    // ------------------------------------------------------------------ pet controls

    /** The level slider, present only while a pet's detail view is open. */
    private sbs.modid.client.ui.component.SciFiRangeSlider petLevelSlider;
    /** Which pet the slider was built for (its range is that pet's max level). */
    private String petSliderFor;

    /** The pet key of the open detail view, or {@code null} when it is not a pet. */
    private String selectedPet() {
        String id = selected == null ? null : selected.lookupId();
        return id != null && sbs.modid.client.economy.recipe.logic.SkyBlockRepoRecipeProvider.isPetKey(id) ? id : null;
    }

    private int petChipsY() {
        return detailTop + this.font.lineHeight + 8;
    }

    private int petSliderY() {
        return petChipsY() + sbs.modid.client.ui.render.ChipSwitch.HEIGHT + 4;
    }

    /**
     * Adds, rebuilds or removes the level slider so it matches the open detail view. Called wherever
     * the selection changes - never from the render pass, which is iterating the widget list.
     */
    private void syncPetControls() {
        String pet = selectedPet();
        if (java.util.Objects.equals(pet, petSliderFor) && (pet == null) == (petLevelSlider == null)) {
            return;
        }
        if (petLevelSlider != null) {
            removeWidget(petLevelSlider);
            petLevelSlider = null;
        }
        petSliderFor = pet;
        if (pet == null) {
            return;
        }
        int max = sbs.modid.client.economy.recipe.logic.PetData.maxLevel(pet);
        int level = sbs.modid.client.economy.recipe.logic.PetData.chosen(pet).level();
        petLevelSlider = new sbs.modid.client.ui.component.SciFiRangeSlider(innerX, petSliderY(), contentWidth,
                SBSTheme.SEARCH_HEIGHT, Component.literal("Level"), 1, max, level, "",
                value -> sbs.modid.client.economy.recipe.logic.PetData.choose(pet,
                        sbs.modid.client.economy.recipe.logic.PetData.chosen(pet).rarity(), value));
        addRenderableWidget(petLevelSlider);
    }

    /** Rarity chip labels for the pet: full names when they fit the panel, short ones otherwise. */
    private String[] rarityLabels(java.util.List<Integer> rarities) {
        String[] full = new String[rarities.size()];
        String[] shortNames = new String[rarities.size()];
        for (int i = 0; i < rarities.size(); i++) {
            String name = sbs.modid.client.economy.recipe.logic.PetLore.RARITIES[rarities.get(i)];
            full[i] = name.charAt(0) + name.substring(1).toLowerCase(java.util.Locale.ROOT);
            shortNames[i] = full[i].length() > 4 ? full[i].substring(0, 3) : full[i];
        }
        return sbs.modid.client.ui.render.ChipSwitch.width(this.font, full) <= contentWidth ? full : shortNames;
    }

    /** An item clicked in the tree: its recipe, with the tree one step back. */
    private void openFromTree(ItemRef ref) {
        if (selected == null || !selected.lookupId().equalsIgnoreCase(ref.lookupId())) {
            select(ref);
        }
        treeView = false;
    }

    private void select(ItemRef ref) {
        // Navigating into a sub-item from an open recipe pushes the current view onto the history
        // stack, so "Back" returns exactly one step, never to the very start.
        if (this.selected != null) {
            history.push(new DetailState(this.selected, this.recipes, this.recipeIndex, this.treeView));
        }
        this.selected = ref;
        syncPetControls();
        this.recipes = registry.viewRecipesFor(ref.lookupId());
        this.recipeIndex = 0;
        this.priceScroll = 0;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom - listTop) / ROW_HEIGHT);
    }

    /**
     * Stack-based one-step-back navigation:
     * <ol>
     *   <li>a previously viewed recipe on the history stack → restore it,</li>
     *   <li>otherwise an open detail view → back to the result list,</li>
     *   <li>otherwise leave the viewer toward where it was opened from: the SBS module overlay, or
     *       the player inventory (whose overlay search bar is the other entry point).</li>
     * </ol>
     */
    private void onBack() {
        if (!history.isEmpty()) {
            DetailState state = history.pop();
            this.selected = state.selected();
            syncPetControls();
            this.recipes = state.recipes();
            this.recipeIndex = state.recipeIndex();
            this.treeView = state.treeView();
            return;
        }
        if (selected != null) {
            selected = null;
            syncPetControls();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (origin == Origin.MODULE) {
            minecraft.setScreenAndShow(new RecipeViewerModuleScreen());
        } else {
            minecraft.setScreenAndShow(minecraft.player != null
                    ? new InventoryScreen(minecraft.player) : null);
        }
    }

    @Override
    public void removed() {
        // Closing the Recipe Viewer always disables Search Highlight Mode.
        SearchHighlightState.getInstance().setEnabled(false);
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------
    // Input
    // ------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        double mx = event.x();
        double my = event.y();
        sbs.modid.client.ui.component.SciFiRangeSlider.commitFocusedOnOutsideClick(this, mx, my);
        // An open Craft Helper recipe list takes the click first, wherever it lands.
        if (selected != null && treeView && treePanel.popupOpen()) {
            return treePanel.click(mx, my, Keys.button(event));
        }
        // Middle Click on any item icon or row: /bz for a Bazaar product, /ahsearch otherwise.
        if (Keys.button(event) == 2 && priceKeyHovered != null) {
            MarketSearch.run(priceKeyHovered);
            return true;
        }
        // Click on where a shop's NPC stands: close, show the way.
        CopyTarget link = npcLink;
        if (Keys.button(event) == 0 && selected != null && !treeView && link != null
                && mx >= link.x0() && mx < link.x1() && my >= link.y0() && my < link.y1()) {
            Minecraft.getInstance().setScreenAndShow(null);
            sbs.modid.client.helper.npc.NpcLocator.getInstance().show(link.text());
            return true;
        }
        // Click on an amount (count or price): onto the clipboard, as plain digits.
        if (Keys.button(event) == 0 && selected != null) {
            for (CopyTarget t : copyTargets) {
                if (mx >= t.x0() && mx < t.x1() && my >= t.y0() && my < t.y1()) {
                    Minecraft.getInstance().keyboardHandler.setClipboard(t.text());
                    copiedText = t.text();
                    copiedAt = System.currentTimeMillis();
                    copiedX = (int) mx;
                    copiedY = (int) my;
                    return true;
                }
            }
        }
        boolean handled = super.mouseClicked(event, doubled);

        // Double-click on the search bar toggles Search Highlight Mode.
        if (doubled && mx >= innerX && mx <= innerX + contentWidth
                && my >= searchY && my <= searchY + SBSTheme.SEARCH_HEIGHT) {
            SearchHighlightState state = SearchHighlightState.getInstance();
            state.setEnabled(!state.isEnabled());
            return true;
        }
        if (handled) {
            return true;
        }

        String pet = selectedPet();
        if (pet != null && Keys.button(event) == 0) {
            java.util.List<Integer> rarities = sbs.modid.client.economy.recipe.logic.PetData.raritiesOf(pet);
            int chip = sbs.modid.client.ui.render.ChipSwitch.hit(this.font, innerX, petChipsY(), mx, my,
                    rarityLabels(rarities));
            if (chip >= 0) {
                sbs.modid.client.economy.recipe.logic.PetData.choose(pet, rarities.get(chip),
                        sbs.modid.client.economy.recipe.logic.PetData.chosen(pet).level());
                return true;
            }
        }

        if (selected == null) {
            // Category filter row (drawn above the list, list mode only).
            for (int i = 0; i < FILTERS.length; i++) {
                int cx = chipX(i);
                int cy = chipY(i);
                if (mx >= cx && mx < cx + chipWidth(i) && my >= cy && my < cy + CHIP_HEIGHT) {
                    selectFilter(FILTERS[i]);
                    return true;
                }
            }
            // Result-list row click.
            if (mx >= innerX && mx <= innerX + contentWidth && my >= listTop && my <= listBottom) {
                int index = scrollOffset + (int) ((my - listTop) / ROW_HEIGHT);
                if (index >= 0 && index < results.size()) {
                    select(results.get(index));
                    return true;
                }
            }
            return false;
        }

        // Detail mode: Craft Helper star, Recipe / Tree switch, and the tree itself.
        if (craftHelperOn() && Keys.button(event) == 0 && my >= detailTop - 2 && my < detailTop + 11) {
            if (mx >= starX() - 2 && mx < starX() + 9) {
                CraftPins.getInstance().togglePin(selected.lookupId());
                return true;
            }
            int view = sbs.modid.client.ui.render.ChipSwitch.hit(this.font, viewSwitchX(), detailTop, mx, my,
                    VIEW_LABELS);
            if (view >= 0) {
                treeView = view == 1;
                treePanel.reset();
                return true;
            }
        }
        if (craftHelperOn() && treeView && my < treeBottom()
                && treePanel.click(mx, my, Keys.button(event))) {
            return true;
        }

        // Detail mode: Supercraft button (auto-craft via Hypixel's own menu).
        if (sbs$canSupercraft() && mx >= innerX && mx <= innerX + contentWidth
                && my >= supercraftY && my <= supercraftY + SBSTheme.SEARCH_HEIGHT) {
            SupercraftHelper.getInstance().request(selected.lookupId());
            // Close the overlay so the server-side recipe menu can open on top.
            Minecraft.getInstance().setScreenAndShow(null);
            return true;
        }

        // Detail mode: nav "buttons" and grid-cell navigation.
        if (my >= navY && my <= navY + SBSTheme.SEARCH_HEIGHT) {
            int third = contentWidth / 3;
            if (mx >= innerX && mx < innerX + third) {                    // < Prev
                if (recipes.size() > 1) {
                    recipeIndex = (recipeIndex - 1 + recipes.size()) % recipes.size();
                }
                return true;
            }
            if (mx >= innerX + third && mx < innerX + third * 2) {        // Results (clears history)
                selected = null;
                syncPetControls();
                history.clear();
                return true;
            }
            if (mx >= innerX + third * 2 && mx <= innerX + contentWidth) { // Next >
                if (recipes.size() > 1) {
                    recipeIndex = (recipeIndex + 1) % recipes.size();
                }
                return true;
            }
        }
        SbsRecipe recipe = currentRecipe();
        if (recipe != null && recipe.grid != null) {
            int gridX = innerX + 8;
            int gridY = detailTop + this.font.lineHeight + 8;
            for (int i = 0; i < 9; i++) {
                ItemRef cell = recipe.grid[i];
                if (cell == null) {
                    continue;
                }
                int cx = gridX + (i % 3) * CELL;
                int cy = gridY + (i / 3) * CELL;
                if (mx >= cx && mx <= cx + 18 && my >= cy && my <= cy + 18) {
                    select(cell); // jump to the ingredient's own recipes
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (selected == null && !results.isEmpty()) {
            int maxOffset = Math.max(0, results.size() - visibleRows());
            scrollOffset = clamp((int) (scrollOffset - Math.signum(scrollY)), 0, maxOffset);
            return true;
        }
        if (selected != null && treeView && craftHelperOn() && treePanel.scroll(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (selected != null && !treeView && mouseY >= priceTop - 12 && mouseY < priceBottom) {
            priceScroll = Math.max(0, priceScroll - (int) Math.signum(scrollY)); // clamped on render
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (selected != null && treeView && treePanel.drag(event.y())) {
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (treePanel.release()) {
            return true;
        }
        return super.mouseReleased(event);
    }

    /** The Item Price History hotkey: pressed over any item icon/row it opens that item's page. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        hotkeyChar.disarm(); // a new key press: the next character is the player's own
        if (sbs.modid.client.ui.component.SciFiRangeSlider.claimKey(this, event)) {
            return true;
        }
        if (Keys.code(event) == sbs.modid.client.core.keybind.Glfw.GLFW_KEY_ESCAPE && selected != null && treeView && treePanel.escape()) {
            return true;
        }
        int openKey = ConfigManager.getInstance().get().priceHistory.openKey;
        if (openKey != 0 && Keys.code(event) == openKey
                && (searchBox == null || !searchBox.isFocused())
                && priceKeyHovered != null) {
            Minecraft.getInstance().setScreenAndShow(new PriceHistoryScreen(
                    sbs.modid.client.economy.pricehistory.logic.PriceLookup.candidatesFor(priceKeyHovered)));
            return true;
        }
        return super.keyPressed(event);
    }

    private SbsRecipe currentRecipe() {
        return (recipes.isEmpty() || recipeIndex >= recipes.size()) ? null : recipes.get(recipeIndex);
    }

    /**
     * The enchant KEY of a grouped enchant-book result row, or {@code null} when grouping is off or the
     * row is not an enchant book – decides whether the hover shows the group tooltip or the item one.
     */
    private String groupTooltipKey(ItemRef ref) {
        if (ref == null
                || !ConfigManager.getInstance().get().recipeViewer.groupEnchants) {
            return null;
        }
        return sbs.modid.client.economy.recipe.logic.EnchantmentRecipeProvider.keyOf(ref.lookupId());
    }

    /** Supercraft needs a selected SkyBlock item with a crafting recipe on screen (not a drop, shop, ...). */
    private boolean sbs$canSupercraft() {
        SbsRecipe recipe = currentRecipe();
        return selected != null && selected.skyblockId != null && !selected.skyblockId.isEmpty()
                && recipe != null && !NpcShopRecipes.CATEGORY.equals(recipe.category)
                && !RepoRecipeKinds.isExtra(recipe.category);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    private final class PanelRenderable implements Renderable {

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            int mouseX = g.mouseX();
            int mouseY = g.mouseY();
            var font = RecipeViewerScreen.this.font;
            priceKeyHovered = null; // re-established below by whichever icon/row is hovered
            npcLink = null;
            copyTargets.clear();     // re-registered below by whichever amounts are drawn
            priceTop = 0;            // set again only while a price table is drawn
            priceBottom = 0;

            g.fill(0, 0, RecipeViewerScreen.this.width, RecipeViewerScreen.this.height, SBSTheme.BG_TINT);
            SciFiRender.glow(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_GLOW, 2);
            SciFiRender.roundedRect(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_BORDER);
            SciFiRender.roundedRectGradient(g, panelX + 1, panelY + 1, panelW - 2, panelH - 2,
                    SBSTheme.PANEL_CORNER - 1, SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);

            int titleY = panelY + (SBSTheme.HEADER_HEIGHT - font.lineHeight) / 2;
            g.centeredText(font, Component.literal("Recipe Viewer"), panelX + panelW / 2, titleY, SBSTheme.ACCENT_BRIGHT);
            int pad = SBSTheme.PANEL_PADDING;
            g.fill(panelX + pad, dividerY, panelX + panelW - pad, dividerY + 1, SBSTheme.ACCENT);
            g.fill(panelX + pad, dividerY, panelX + pad + 10, dividerY + 1, SBSTheme.ACCENT_BRIGHT);
            g.fill(panelX + panelW - pad - 10, dividerY, panelX + panelW - pad, dividerY + 1, SBSTheme.ACCENT_BRIGHT);

            // Search field background; the frame turns accent-green while highlight mode is on.
            boolean highlight = SearchHighlightState.getInstance().isEnabled();
            int searchBorder = highlight ? SBSTheme.TOGGLE_ON
                    : (searchBox != null && searchBox.isFocused() ? SBSTheme.ACCENT_BRIGHT : SBSTheme.CARD_BORDER);
            SciFiRender.roundedRectWithBorder(g, innerX, searchY, contentWidth, SBSTheme.SEARCH_HEIGHT,
                    SBSTheme.CORNER_RADIUS, SBSTheme.SEARCH_FILL, searchBorder);
            int iconX = innerX + 4;
            int iconY = searchY + (SBSTheme.SEARCH_HEIGHT - 5) / 2;
            g.outline(iconX, iconY, 5, 5, highlight ? SBSTheme.TOGGLE_ON : SBSTheme.ACCENT);
            g.fill(iconX + 4, iconY + 4, iconX + 6, iconY + 6, highlight ? SBSTheme.TOGGLE_ON : SBSTheme.ACCENT);

            if (selected == null) {
                drawFilters(g, mouseX, mouseY);
                drawResults(g, mouseX, mouseY);
            } else {
                drawDetail(g, mouseX, mouseY);
            }
            long since = System.currentTimeMillis() - copiedAt;
            if (copiedText != null && since < COPIED_FLASH_MS) {
                String msg = "Copied " + copiedText;
                int w = font.width(msg);
                int x = clamp(copiedX - w / 2, 2, RecipeViewerScreen.this.width - w - 2);
                g.fill(x - 2, copiedY - 12, x + w + 2, copiedY - 1, SBSTheme.CARD_BG);
                g.text(font, Component.literal(msg), x, copiedY - 10, SBSTheme.TOGGLE_ON);
            }
        }

        /** The category button row: the active one is accent-framed, the rest read as muted chips. */
        private void drawFilters(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            var font = RecipeViewerScreen.this.font;
            for (int i = 0; i < FILTERS.length; i++) {
                ItemFilter entry = FILTERS[i];
                int x = chipX(i);
                int y = chipY(i);
                int w = chipWidth(i);
                boolean active = entry == filter;
                boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + CHIP_HEIGHT;
                SciFiRender.roundedRectWithBorder(g, x, y, w, CHIP_HEIGHT, SBSTheme.CORNER_RADIUS,
                        active ? SBSTheme.CARD_BG_HOVER : SBSTheme.CARD_BG,
                        active ? SBSTheme.ACCENT : (hovered ? SBSTheme.ACCENT_SOFT : SBSTheme.CARD_BORDER));
                // The panel is narrow at small GUI scales - clip rather than spill over the border.
                String label = font.plainSubstrByWidth(entry.displayName(), w - 4, false);
                g.centeredText(font, Component.literal(label), x + w / 2,
                        y + (CHIP_HEIGHT - font.lineHeight) / 2,
                        active ? SBSTheme.ACCENT_BRIGHT : SBSTheme.TEXT_MUTED);
            }
        }

        /** Queues the real item tooltip for whatever icon is hovered (set inside the screen's own
         *  extract pass, i.e. before the deferred-tooltip flush – so it reliably renders). */
        private void hoverTooltip(GuiGraphicsExtractor g, sbs.modid.client.economy.recipe.model.ItemRef ref,
                                  int mouseX, int mouseY) {
            g.setTooltipForNextFrame(RecipeViewerScreen.this.font,
                    sbs.modid.client.economy.recipe.logic.RepoLoreCache.buildTooltip(ref.iconStack(), ref.lookupId()),
                    Optional.empty(), mouseX, mouseY,
                    sbs.modid.client.ui.theme.SBSTheme.tooltipStyle());
        }

        /**
         * Shows the search box's query as a sum when it is one – {@code 64*1.2m} → {@code = 76.8m}.
         * Handy right here, because working out "how much is a stack worth" is what you are doing
         * anyway while looking at a recipe.
         *
         * @return whether anything was drawn (i.e. the query really was maths)
         */
        private boolean drawMathResult(GuiGraphicsExtractor g, int y, boolean centered) {
            if (!MathEval.isExpression(query)) {
                return false;
            }
            Double value = MathEval.eval(query);
            if (value == null) {
                return false;
            }
            var font = RecipeViewerScreen.this.font;
            String text = "§7" + query.trim() + " §8= §b" + MathEval.format(value);
            if (centered) {
                g.centeredText(font, Component.literal(text), panelX + panelW / 2, y,
                        SBSTheme.ACCENT_BRIGHT);
            } else {
                g.text(font, Component.literal(text), innerX, y, SBSTheme.ACCENT_BRIGHT);
            }
            return true;
        }

        private void drawResults(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            var font = RecipeViewerScreen.this.font;
            if (results.isEmpty()) {
                // A maths query has no item matches, so its result IS the answer here.
                if (drawMathResult(g, listTop + 10, true)) {
                    return;
                }
                String hint;
                if (usesOf != null) {
                    hint = "Not used in any known recipe.";
                } else if (query != null && !query.isBlank()) {
                    hint = "No matching items found.";
                } else if (filter != ItemFilter.ALL) {
                    // Blank query + filter is a browse, so an empty list means the category itself
                    // is empty - most likely the catalogue has not been fetched yet.
                    hint = "No " + filter.displayName().toLowerCase(java.util.Locale.ROOT)
                            + " in the catalogue (yet).";
                } else {
                    hint = "Type to search, or pick a category above.";
                }
                g.centeredText(font, Component.literal(hint), panelX + panelW / 2,
                        listTop + 10, SBSTheme.TEXT_MUTED);
                return;
            }
            int rows = visibleRows();
            for (int row = 0; row < rows; row++) {
                int index = scrollOffset + row;
                if (index >= results.size()) {
                    break;
                }
                ItemRef ref = results.get(index);
                int y = listTop + row * ROW_HEIGHT;
                boolean hovered = mouseY >= y && mouseY < y + ROW_HEIGHT
                        && mouseX >= innerX && mouseX <= innerX + contentWidth;
                if (hovered) {
                    SciFiRender.roundedRect(g, innerX, y, contentWidth, ROW_HEIGHT - 2,
                            SBSTheme.CORNER_RADIUS, SBSTheme.CARD_BG_HOVER);
                    String groupKey = groupTooltipKey(ref);
                    if (groupKey != null) {
                        g.setTooltipForNextFrame(font,
                                sbs.modid.client.economy.recipe.logic.EnchantmentRecipeProvider.groupTooltip(groupKey),
                                Optional.empty(), mouseX, mouseY, SBSTheme.tooltipStyle());
                    } else {
                        hoverTooltip(g, ref, mouseX, mouseY);
                    }
                    priceKeyHovered = ref;
                }
                g.item(ref.displayStack(), innerX + 2, y + 1);
                int textY = y + (ROW_HEIGHT - font.lineHeight) / 2;
                String name = font.plainSubstrByWidth(ref.name, contentWidth - 30);
                g.text(font, Component.literal(name), innerX + 24, textY, SBSTheme.TEXT);
                // The name comes first: the id only gets what the name leaves, shortened or not at all.
                int idRight = innerX + contentWidth - 6;
                int room = idRight - (innerX + 24) - font.width(name) - 10;
                String id = ref.lookupId();
                if (font.width(id) > room) {
                    id = room < 40 ? "" : font.plainSubstrByWidth(id, room - font.width("...")) + "...";
                }
                g.text(font, Component.literal(id), idRight - font.width(id), textY, SBSTheme.TEXT_MUTED);
            }
            if (results.size() > rows) {
                String more = (scrollOffset + rows) + " / " + results.size();
                g.centeredText(font, Component.literal(more), panelX + panelW / 2,
                        listBottom + 2, SBSTheme.TEXT_MUTED);
            }
        }

        private void drawDetail(GuiGraphicsExtractor g, int mouseX, int mouseY) {
            var font = RecipeViewerScreen.this.font;
            int y = detailTop;

            g.item(selected.displayStack(), innerX, y - 2);
            g.text(font, Component.literal(selected.name), innerX + 22, y + 2, SBSTheme.ACCENT_BRIGHT);
            if (craftHelperOn()) {
                drawCraftControls(g, font, y, mouseX, mouseY);
            }
            y += font.lineHeight + 8;

            if (treeView && craftHelperOn()) {
                CraftHelper.Model model = CraftHelper.getInstance().model(selected.lookupId(),
                        CraftPins.getInstance().quantity(selected.lookupId()));
                treePanel.render(g, model, innerX, y, contentWidth, treeBottom() - y, mouseX, mouseY, true);
                drawFooter(g, font);
                return;
            }

            String pet = selectedPet();
            if (pet != null) {
                y = drawPetSection(g, pet, mouseX, mouseY);
            }
            SbsRecipe recipe = pet != null ? null : currentRecipe();
            if (pet != null) {
                // the pet section above replaces the recipe block
            } else if (recipe == null) {
                g.text(font, Component.literal("No recipe known for this item."),
                        innerX, y, SBSTheme.TEXT_MUTED);
                g.text(font, Component.literal("It may be obtained another way (see below)."),
                        innerX, y + font.lineHeight + 2, SBSTheme.TEXT_MUTED);
                y += (font.lineHeight + 2) * 2 + 6;
            } else {
                // 3x3 grid + arrow + result (each icon hover queues its real item tooltip).
                int gridX = innerX + 8;
                for (int i = 0; i < 9; i++) {
                    int cx = gridX + (i % 3) * CELL;
                    int cy = y + (i / 3) * CELL;
                    SciFiRender.roundedRectWithBorder(g, cx - 1, cy - 1, 18, 18,
                            SBSTheme.SLOT_CORNER, SBSTheme.CARD_BG, SBSTheme.CARD_BORDER);
                    ItemRef cell = recipe.grid != null ? recipe.grid[i] : null;
                    if (cell != null) {
                        ItemStack cellIcon = cell.displayStack();
                        g.item(cellIcon, cx, cy);
                        g.itemDecorations(font, cellIcon, cx, cy, cell.countText());
                        if (mouseX >= cx && mouseX < cx + 18 && mouseY >= cy && mouseY < cy + 18) {
                            hoverTooltip(g, cell, mouseX, mouseY);
                            priceKeyHovered = cell;
                        }
                    }
                }
                int arrowX = gridX + 3 * CELL + 10;
                int midY = y + CELL + 4;
                g.text(font, Component.literal("->"), arrowX, midY, SBSTheme.ACCENT);
                int resX = arrowX + 20;
                SciFiRender.roundedRectWithBorder(g, resX - 1, midY - 5, 18, 18,
                        SBSTheme.SLOT_CORNER, SBSTheme.CARD_BG, SBSTheme.ACCENT);
                ItemStack resultIcon = recipe.result.displayStack();
                g.item(resultIcon, resX, midY - 4);
                g.itemDecorations(font, resultIcon, resX, midY - 4);
                if (mouseX >= resX && mouseX < resX + 18 && mouseY >= midY - 4 && mouseY < midY + 14) {
                    hoverTooltip(g, recipe.result, mouseX, mouseY);
                    priceKeyHovered = recipe.result;
                }

                if (recipes.size() > 1) {
                    // Right of the result, so the price table below keeps every row it can get.
                    String counter = (recipeIndex + 1) + "/" + recipes.size();
                    g.text(font, Component.literal(counter), resX + 22, midY, SBSTheme.TEXT_MUTED);
                }
                if (!"Crafting".equals(recipe.category)) {
                    // Forge & co.: say where this grid is made, and for the forge how long it takes.
                    String kind = recipe.category + (recipe.source == null || recipe.source.isEmpty()
                            ? "" : " · " + recipe.source);
                    int kindX = resX + 22;
                    g.text(font, Component.literal(font.plainSubstrByWidth(kind, innerX + contentWidth - kindX)),
                            kindX, midY + font.lineHeight + 2, SBSTheme.HUD_MANA);
                    if (NpcShopRecipes.isShop(recipe)) {
                        int room = innerX + contentWidth - kindX;
                        int placeY = midY + (font.lineHeight + 2) * 2;
                        String place = font.plainSubstrByWidth(
                                NpcShopRecipes.place(recipe, s -> font.width(s) <= room), room);
                        boolean link = NpcShopRecipes.canLocate(recipe);
                        boolean over = link && mouseX >= kindX && mouseX < kindX + font.width(place)
                                && mouseY >= placeY - 1 && mouseY < placeY + font.lineHeight;
                        g.text(font, Component.literal(place), kindX, placeY,
                                over ? SBSTheme.ACCENT_BRIGHT : link ? SBSTheme.TEXT : SBSTheme.TEXT_MUTED);
                        if (link) {
                            npcLink = new CopyTarget(kindX, placeY - 1, kindX + font.width(place),
                                    placeY + font.lineHeight, recipe.source);
                        }
                    }
                }
                y = drawPriceTable(g, font, recipe, y + 3 * CELL + 4, mouseX, mouseY);
            }

            // Acquisition methods, rebuilt on a new item and at most once a second (market prices
            // decide the Bazaar / Auction House entries), never per frame.
            long now = System.currentTimeMillis();
            String obtainId = selected.lookupId();
            if (!obtainId.equals(obtainFor) || now - obtainAt > 1000L) {
                List<String> methods = registry.acquisitionMethods(obtainId);
                obtainLine = methods.isEmpty() ? null : "Obtain via: " + String.join(", ", methods);
                obtainFor = obtainId;
                obtainAt = now;
            }
            if (obtainLine != null && y + font.lineHeight <= (sbs$canSupercraft() ? supercraftY : navY)) {
                g.text(font, Component.literal(font.plainSubstrByWidth(obtainLine, contentWidth)),
                        innerX, y, SBSTheme.HUD_MANA);
            }
            drawFooter(g, font);
        }

        /**
         * The price table: header, the total for one craft, the result, then every ingredient, each
         * with its insta-buy and buy-order price. Rows that do not fit above the footer scroll with
         * the wheel. Every amount is a copy target ({@link #copyTargets}); hovering a row makes its
         * item the Middle Click / price-history target.
         */
        private int drawPriceTable(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, SbsRecipe recipe,
                                   int top, int mouseX, int mouseY) {
            RecipePricing.Table table = RecipePricing.of(recipe);
            int rowH = font.lineHeight + 2;
            int bottom = (sbs$canSupercraft() ? supercraftY : navY) - 3;
            int orderX = innerX + contentWidth;                // right edge of the buy-order column
            int instaX = orderX - PRICE_COL_W;                 // right edge of the insta-buy column
            int nameRight = instaX - PRICE_COL_W - 2;

            List<Object[]> rows = new ArrayList<>(); // {label, count or null, insta, order, item or null, colour, tag}
            rows.add(new Object[] {(NpcShopRecipes.CATEGORY.equals(recipe.category)
                    || RepoRecipeKinds.isExtra(recipe.category) ? "Total" : "Craft total")
                    + (table.complete() ? "" : " (partial)"), null,
                    table.totalInsta(), table.totalOrder(), null, SBSTheme.ACCENT_BRIGHT, ""});
            if (table.result() != null) {
                RecipePricing.Line r = table.result();
                rows.add(new Object[] {"= " + r.item().name, r.count(), r.insta(), r.order(), r.item(),
                        SBSTheme.HUD_MANA, tag(r)});
            }
            for (RecipePricing.Line line : table.ingredients()) {
                rows.add(new Object[] {line.item().name, line.count(), line.insta(), line.order(), line.item(),
                        SBSTheme.TEXT, tag(line)});
            }

            priceTop = top + rowH;
            priceBottom = bottom;
            int fit = Math.max(0, (bottom - priceTop) / rowH);
            priceScroll = clamp(priceScroll, 0, Math.max(0, rows.size() - fit));
            if (priceTop > bottom) {
                return top; // no room at all (tiny viewport): the hover tooltips still carry prices
            }
            g.text(font, Component.literal("Item"), innerX, top, SBSTheme.TEXT_MUTED);
            rightText(g, font, "Insta-buy", instaX, top, SBSTheme.TEXT_MUTED);
            rightText(g, font, "Buy order", orderX, top, SBSTheme.TEXT_MUTED);

            int y = priceTop;
            for (int i = priceScroll; i < rows.size() && y + rowH <= bottom + 2; i++) {
                Object[] row = rows.get(i);
                Integer count = (Integer) row[1];
                ItemRef item = (ItemRef) row[4];
                int colour = (Integer) row[5];
                if (item != null && mouseY >= y - 1 && mouseY < y + rowH - 1
                        && mouseX >= innerX && mouseX < orderX) {
                    priceKeyHovered = item;
                    g.fill(innerX - 2, y - 1, orderX + 2, y + rowH - 1, SBSTheme.CARD_BG);
                }
                int x = innerX;
                if (count != null) {
                    String amount = count + "x";
                    copyText(g, font, amount, String.valueOf(count), x, y, SBSTheme.ACCENT, mouseX, mouseY);
                    x += font.width(amount) + 3;
                }
                String label = (String) row[0];
                String tag = (String) row[6];
                int tagW = tag.isEmpty() ? 0 : font.width(tag) + 3;
                g.text(font, Component.literal(font.plainSubstrByWidth(label, Math.max(0, nameRight - x - tagW))),
                        x, y, colour);
                if (!tag.isEmpty()) {
                    rightText(g, font, tag, nameRight, y, SBSTheme.TEXT_MUTED);
                }
                priceCell(g, font, (Long) row[2], instaX, y, mouseX, mouseY);
                priceCell(g, font, (Long) row[3], orderX, y, mouseX, mouseY);
                y += rowH;
            }
            if (rows.size() > fit && fit > 0) {
                String more = (priceScroll + 1) + "-" + Math.min(rows.size(), priceScroll + fit) + "/" + rows.size();
                rightText(g, font, more, innerX + font.width("Item") + 4 + font.width(more), top, SBSTheme.TEXT_MUTED);
            }
            return y + 2;
        }

        /** The short "where this price came from" marker of a row (BZ / AH / NPC / Craft). */
        private static String tag(RecipePricing.Line line) {
            return line.source() == null ? "" : line.source().tag;
        }

        private void priceCell(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, Long value, int right,
                               int y, int mouseX, int mouseY) {
            if (value == null) {
                rightText(g, font, "?", right, y, SBSTheme.TEXT_MUTED);
                return;
            }
            String shown = NumberDisplay.format(value);
            copyText(g, font, shown, String.valueOf(value), right - font.width(shown), y, SBSTheme.TEXT,
                    mouseX, mouseY);
        }

        /** Draws a copyable amount, highlighted on hover, and registers its click box for this frame. */
        private void copyText(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, String shown, String copy,
                              int x, int y, int colour, int mouseX, int mouseY) {
            int w = font.width(shown);
            boolean hover = mouseX >= x - 1 && mouseX < x + w + 1 && mouseY >= y - 1 && mouseY < y + font.lineHeight;
            g.text(font, Component.literal(shown), x, y, hover ? SBSTheme.ACCENT_BRIGHT : colour);
            copyTargets.add(new CopyTarget(x - 1, y - 1, x + w + 1, y + font.lineHeight, copy));
        }

        private void rightText(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, String text, int right,
                               int y, int colour) {
            g.text(font, Component.literal(text), right - font.width(text), y, colour);
        }

        /**
         * Craft Helper controls on the detail title row: the Recipe / Tree switch and the favourite
         * star, right-aligned so they never sit on the item name's start.
         */
        private void drawCraftControls(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font, int y,
                                       int mouseX, int mouseY) {
            sbs.modid.client.ui.render.ChipSwitch.draw(g, font, viewSwitchX(), y, treeView ? 1 : 0,
                    mouseX, mouseY, VIEW_LABELS);
            boolean pinned = CraftPins.getInstance().isPinned(selected.lookupId());
            boolean hover = mouseX >= starX() - 2 && mouseX < starX() + 9 && mouseY >= y - 2 && mouseY < y + 11;
            g.text(font, Component.literal(pinned ? "★" : "☆"), starX(), y + 1,
                    pinned ? STAR_ON : (hover ? SBSTheme.ACCENT_BRIGHT : SBSTheme.TEXT_MUTED));
        }

        /** Supercraft and the navigation row, under both the recipe and the tree view. */
        private void drawFooter(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font) {
            // Supercraft button (auto-craft on Hypixel), accent-framed above the nav row.
            if (sbs$canSupercraft()) {
                SciFiRender.roundedRectWithBorder(g, innerX, supercraftY, contentWidth, SBSTheme.SEARCH_HEIGHT,
                        SBSTheme.CORNER_RADIUS, SBSTheme.CARD_BG, SBSTheme.ACCENT);
                g.centeredText(font, Component.literal("Supercraft"), panelX + panelW / 2,
                        supercraftY + (SBSTheme.SEARCH_HEIGHT - font.lineHeight) / 2, SBSTheme.ACCENT);
            }

            // Manual nav row: < Prev | Results | Next >.
            int third = contentWidth / 3;
            drawNavButton(g, innerX, third, "< Prev", recipes.size() > 1);
            drawNavButton(g, innerX + third, third, "Results", true);
            drawNavButton(g, innerX + third * 2, contentWidth - third * 2, "Next >", recipes.size() > 1);
        }

        /**
         * A pet's detail: rarity chips (only the rarities it exists in), the level slider (a widget,
         * placed by {@link #syncPetControls}), and the pet's tooltip at that rarity and level, clipped
         * above the buttons. Returns where the next block may start.
         */
        private int drawPetSection(GuiGraphicsExtractor g, String pet, int mouseX, int mouseY) {
            var font = RecipeViewerScreen.this.font;
            var data = sbs.modid.client.economy.recipe.logic.PetData.chosen(pet);
            java.util.List<Integer> rarities = sbs.modid.client.economy.recipe.logic.PetData.raritiesOf(pet);
            int lit = Math.max(0, rarities.indexOf(data.rarity()));
            sbs.modid.client.ui.render.ChipSwitch.draw(g, font, innerX, petChipsY(), lit, mouseX, mouseY,
                    rarityLabels(rarities));
            int y = petSliderY() + SBSTheme.SEARCH_HEIGHT + 6;
            int bottom = (sbs$canSupercraft() ? supercraftY : navY) - font.lineHeight - 4;
            for (String line : sbs.modid.client.economy.recipe.logic.PetData.tooltip(pet, data)) {
                if (y + font.lineHeight > bottom) {
                    break;
                }
                g.text(font, Component.literal(line), innerX, y, SBSTheme.TEXT);
                y += font.lineHeight + 1;
            }
            return y + 4;
        }

        private void drawNavButton(GuiGraphicsExtractor g, int x, int w, String label, boolean active) {
            var font = RecipeViewerScreen.this.font;
            SciFiRender.roundedRectWithBorder(g, x + 1, navY, w - 2, SBSTheme.SEARCH_HEIGHT,
                    SBSTheme.CORNER_RADIUS, active ? SBSTheme.CARD_BG : SBSTheme.CARD_BG_DISABLED,
                    SBSTheme.CARD_BORDER);
            g.centeredText(font, Component.literal(label), x + w / 2,
                    navY + (SBSTheme.SEARCH_HEIGHT - font.lineHeight) / 2,
                    active ? SBSTheme.TEXT : SBSTheme.TEXT_MUTED);
        }
    }
}
