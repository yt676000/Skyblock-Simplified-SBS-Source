/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.render;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.item.MenuFiller;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.core.tick.TickContexts;
import sbs.modid.client.core.render.CachedModel;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.dungeons.terminal.TerminalType;
import sbs.modid.client.helper.abiphone.AbiphoneOverlay;
import sbs.modid.client.helper.bingo.logic.BingoCardParser;
import sbs.modid.client.helper.experiment.logic.ExperimentationTable;
import sbs.modid.client.helper.experiment.logic.HarpHelper;
import sbs.modid.client.helper.skyblockmenu.ui.MenuButtonDecorator;
import sbs.modid.client.skills.foraging.logic.BeaconTuning;
import sbs.modid.client.ui.render.MenuFrame;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.List;

/**
 * Restyle Menu Panes (shipped as "Gradient Filler Panes"): the blank glass panes that pad a SkyBlock
 * menu are drawn as one smooth colour surface - a light-to-dark wash of the pane's own dye, a
 * travelling rainbow, or one flat colour - instead of the glass texture, or are not drawn at all.
 *
 * <p>Gradient and Chroma are display only: the slot, its item and every click on it are untouched.
 * Color and Hidden also make the pane unreachable: nothing shows that a slot is there, and
 * {@link #blocks} keeps the mouse off it: no highlight, no tooltip, no click. Drawing and blocking
 * ask the same question ({@link #hiddenPane}), so a pane that is still drawn is never dead and a
 * hidden one never reacts.
 *
 * <p><b>The slot goes with the pane.</b> A surface laid over a slot's frame lets the frame show
 * through, and a flat patch in "the menu's colour" is still a patch on a panel that is itself a
 * gradient or see-through. So a restyled pane has no slot under it: {@link #chestTexture} leaves the
 * slot out of the menu's texture, {@link #prepare} does it for the few menus that are no chest, and the SBS panel and the phone ask
 * {@link #leavesOutCell} before they draw a cell. Hidden is then simply nothing.
 *
 * <p><b>What is never restyled.</b> Only {@link MenuFiller filler} qualifies - a pane with a name or
 * lore is a status cell (on/off toggles, Bazaar order states) and keeps its texture. On top of
 * that, whole menus whose panes <i>are</i> the content are skipped, each through the screen test
 * of the feature that reads them, never a second list of titles: the dungeon terminals
 * ({@link TerminalType#classify}), the Experimentation Table and its games
 * ({@link ExperimentationTable#isExperimentScreen}), Melody's Harp ({@link HarpHelper#songOf}),
 * the beacon tuning puzzle ({@link BeaconTuning#isBeaconMenu}) and the Bingo card
 * ({@link BingoCardParser#TITLE_KEY}). Those tests run once per menu - the decision is cached on
 * the {@link MenuFrame} - so a frame pays one identity compare for it.
 *
 * <p><b>One surface, not tiles.</b> Each filler slot fills its whole 18 px cell, so neighbouring
 * fillers meet without a seam, and the colour is a function of the cell's position on a diagonal
 * across the menu rather than of the slot: the wash darkens from the top-left corner to the
 * bottom-right one, and the rainbow is one sweep across the whole menu.
 *
 * <p><b>Chroma only over one-colour filler.</b> A menu whose filler comes in several dyes is drawn
 * in Gradient mode even when Chroma is chosen, so colours that may carry meaning in a menu we do not
 * know keep their hue. Read once per menu state ({@code getStateId}) and cached with the title test. A cell is drawn as
 * vertical gradient strips, three in Gradient and nine in Chroma, so the diagonal stays continuous
 * across a cell's own width.
 *
 * <p><b>Cost.</b> HOT (per slot per frame). Steady state reads three config fields per frame, one
 * cached int per slot ({@link MenuFiller#fillerDye}) and draws three fills per filler (nine in Chroma, none when hidden); the per-dye
 * colours are rebuilt only when the opacity setting changes. No allocation.
 *
 * <p>Render thread only.
 */
public final class GradientPanes {

    public static final int MODE_GRADIENT = 0;
    public static final int MODE_CHROMA = 1;
    /** Nothing is drawn, neither pane nor slot, and the place does not react to the mouse. */
    public static final int MODE_HIDDEN = 2;
    /** Like Hidden, with the cell filled in one flat colour. */
    public static final int MODE_COLOR = 3;

    /** The 18 px slot cell: the 16 px item plus the 1 px border on each side. */
    private static final int CELL = 18;
    /** The grey of vanilla's container texture between the slots. */
    private static final int VANILLA_MENU = 0xFFC6C6C6;
    /** Chest texture: height above the first slot row, width left of the first slot column. */
    private static final int CHEST_TOP = 17;
    private static final int CHEST_LEFT = 7;
    private static final int CHEST_COLUMNS = 9;
    /**
     * The clean strip of the chest half that stands in for a pane's slot: texture rows 10 to 15, under
     * the top border and above the first slots. Not the strip beside "Inventory": packs exist whose
     * chest half has another colour than the inventory half.
     */
    private static final int BLANK_V = 10;
    private static final int BLANK_H = CELL / 3;
    /** Strip width in Gradient, where a step is a shade nobody sees. */
    private static final int STRIP = 6;
    /** Strip width in Chroma: at 6 px each step is 8 degrees of hue and the rainbow looks jagged. */
    private static final int STRIP_CHROMA = 2;

    /**
     * Length of the diagonal one full wash (or one full rainbow) spans: a nine-wide, six-row chest,
     * {@code 9 * 18 + 6 * 18}. Shorter menus show part of the sweep, which is what keeps the colour
     * of a given corner the same from menu to menu.
     */
    private static final float SPAN = 270.0f;

    /**
     * Stock colours of the sixteen dyes plus plain glass, packed RGB, in {@link MenuFiller#dyeOf}
     * order. Chosen to read as the pane they replace, not taken from any texture.
     */
    private static final int[] DYE_RGB = {
            0xF2F2F2, 0xF07A1A, 0xC34FC0, 0x4FB4E6, 0xF5D53A, 0x7CCB2C, 0xF08CB0, 0x4A4F55,
            0x9A9A94, 0x1C9AA0, 0x8A3AC0, 0x3446B0, 0x7A5030, 0x5C7A1E, 0xB8302A, 0x1C1C22,
            0xC8DCE6};

    // render thread only
    private static final int[] LIGHT = new int[DYE_RGB.length];
    private static final int[] DARK = new int[DYE_RGB.length];
    private static int builtOpacity = -1;

    private static MenuFrame decidedFor;
    private static boolean decidedAllowed;

    /**
     * Whether every filler pane of the decided menu shares one dye, and the menu state it was
     * read at. Chroma is only allowed then: where filler comes in several colours, the colours may
     * mean something in a menu no feature here knows, and a rainbow would erase that.
     */
    private static boolean decidedSingleDye;
    private static int decidedStateId = Integer.MIN_VALUE;
    private static MenuFrame decidedDyesFor;

    /** The mode this frame draws in, or {@code -1} for nothing; set by {@link #begin}. */
    private static int frameMode = -1;
    private static int frameAlpha;
    /** The flat colour of a Color cell this frame, opaque ARGB. */
    private static int frameColor;
    /** The menu {@link #frameMode} was decided for; another menu's slots are not this one's to block. */
    private static MenuFrame frameFor;

    /** The parsed {@code gradientPanesHiddenHex}, or {@code -1} while it is unset. */
    private static final CachedModel<Integer, Integer> HIDDEN_RGB =
            new CachedModel<>("gradient_panes_hidden_color", revision -> {
                Integer rgb = OverlayColor.parseHex(
                        ConfigManager.getInstance().get().itemOverlay.gradientPanesHiddenHex);
                return rgb == null ? -1 : rgb;
            });

    private GradientPanes() {
    }

    /**
     * The once-per-frame entry, from the HEAD of {@code extractSlots} and before any reskin draws
     * there: decides the frame, then takes the slots of the restyled panes out of vanilla's texture.
     * A chest has had that done already, see {@link #chestTexture}.
     */
    public static void prepare(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g) {
        begin(screen);
        if (frameMode < 0 || screen instanceof ContainerScreen) {
            return;
        }
        List<Slot> slots = screen.getMenu().slots;
        for (int i = 0, n = slots.size(); i < n; i++) {
            Slot slot = slots.get(i);
            if (leavesOutCell(screen, slot)) {
                g.fill(slot.x - 1, slot.y - 1, slot.x - 1 + CELL, slot.y - 1 + CELL, VANILLA_MENU);
            }
        }
    }

    /** Draws one part of the chest texture; the texture position is the same as the place on the menu. */
    @FunctionalInterface
    public interface TexturePart {
        void draw(int x, int y, int u, int v, int width, int height);
    }

    /**
     * Draws the chest half of the menu texture, {@code width} by {@code height}, with a clean strip of
     * it where a restyled pane's slot would be. In one piece when the menu has no such slot.
     */
    public static void chestTexture(ContainerScreen screen, int width, int height, TexturePart part) {
        begin(screen);
        chestParts(frameMode < 0 ? 0L : leftOutCells(screen, (height - CHEST_TOP) / CELL), width, height, part);
    }

    /** {@link #chestTexture} from the cells to leave out: bit {@code row * 9 + column}. */
    static void chestParts(long out, int width, int height, TexturePart part) {
        int rows = (height - CHEST_TOP) / CELL;
        if (out == 0L) {
            part.draw(0, 0, 0, 0, width, height);
            return;
        }
        part.draw(0, 0, 0, 0, width, CHEST_TOP);
        int right = CHEST_LEFT + CHEST_COLUMNS * CELL;
        for (int row = 0; row < rows; row++) {
            int y = CHEST_TOP + row * CELL;
            part.draw(0, y, 0, y, CHEST_LEFT, CELL);
            part.draw(right, y, right, y, width - right, CELL);
            for (int from = 0; from < CHEST_COLUMNS; ) {
                boolean blank = isOut(out, row, from);
                int to = from + 1;
                while (to < CHEST_COLUMNS && isOut(out, row, to) == blank) {
                    to++;
                }
                int x = CHEST_LEFT + from * CELL;
                int runWidth = (to - from) * CELL;
                if (blank) {
                    for (int dy = 0; dy < CELL; dy += BLANK_H) {
                        part.draw(x, y + dy, x, BLANK_V, runWidth, BLANK_H);
                    }
                } else {
                    part.draw(x, y, x, y, runWidth, CELL);
                }
                from = to;
            }
        }
    }

    private static boolean isOut(long cells, int row, int column) {
        return (cells >>> row * CHEST_COLUMNS + column & 1L) != 0;
    }

    /** One bit per chest cell whose slot is left out, by the slot's place on the menu. */
    private static long leftOutCells(AbstractContainerScreen<?> screen, int rows) {
        long out = 0L;
        List<Slot> slots = screen.getMenu().slots;
        for (int i = 0, n = Math.min(slots.size(), rows * CHEST_COLUMNS); i < n; i++) {
            Slot slot = slots.get(i);
            boolean inPlace = slot.x - 1 == CHEST_LEFT + i % CHEST_COLUMNS * CELL
                    && slot.y - 1 == CHEST_TOP + i / CHEST_COLUMNS * CELL;
            if (inPlace && leavesOutCell(screen, slot)) {
                out |= 1L << i;
            }
        }
        return out;
    }

    /**
     * Whether a reskin draws no slot cell here, because the pane in it is restyled. A SkyBlock Menu
     * button with a clear background keeps its cell in the styles that draw a surface around it.
     */
    public static boolean leavesOutCell(AbstractContainerScreen<?> screen, Slot slot) {
        return frameMode >= 0 && !(slot.container instanceof Inventory)
                && MenuFiller.fillerDye(slot.getItem()) != MenuFiller.NOT_PANE
                && (hiding() || !MenuButtonDecorator.hidesPane(screen, slot));
    }

    /** Setting, SkyBlock, and the cached per-menu exclusion test; the result is left in static fields. */
    private static void begin(AbstractContainerScreen<?> screen) {
        frameMode = -1;
        frameFor = null;
        SBSConfig.ItemOverlaySettings settings = ConfigManager.getInstance().get().itemOverlay;
        if (!settings.gradientPanes || !TickContexts.current().inSkyBlock()) {
            return;
        }
        MenuFrame frame = MenuFrame.of(screen);
        if (frame != decidedFor) {
            decidedFor = frame;
            decidedAllowed = !panesAreContent(frame);
        }
        if (!decidedAllowed) {
            return;
        }
        if (settings.gradientPanesMode == MODE_HIDDEN) {
            frameMode = MODE_HIDDEN;
            frameFor = frame;
            return;
        }
        if (settings.gradientPanesMode == MODE_COLOR) {
            frameMode = MODE_COLOR;
            frameFor = frame;
            int chosen = HIDDEN_RGB.get(ConfigManager.getInstance().revision());
            int phone = chosen >= 0 ? 0 : AbiphoneOverlay.getInstance().screenColor(screen);
            frameColor = 0xFF000000 | (chosen >= 0 ? chosen : phone != 0 ? phone : menuColor());
            return;
        }
        int opacity = settings.gradientPanesOpacity;
        if (opacity != builtOpacity) {
            rebuild(opacity);
        }
        frameAlpha = alpha(opacity);
        boolean chroma = settings.gradientPanesMode == MODE_CHROMA;
        if (chroma) {
            // Keyed on the state id as well as the frame: the menu's contents arrive after the
            // screen opens, and a page change refills the same screen. Rescanned only then.
            int stateId = screen.getMenu().getStateId();
            if (frame != decidedDyesFor || stateId != decidedStateId) {
                decidedDyesFor = frame;
                decidedStateId = stateId;
                decidedSingleDye = singleFillerDye(screen.getMenu().slots);
            }
            chroma = decidedSingleDye;
        }
        frameMode = chroma ? MODE_CHROMA : MODE_GRADIENT;
    }

    /**
     * Draws the slot as part of the gradient surface when it holds filler.
     *
     * @return whether it did - the caller then skips the pane's own item render
     */
    public static boolean draw(GuiGraphicsExtractor g, Slot slot) {
        int mode = frameMode;
        if (mode < 0 || slot.container instanceof Inventory) {
            return false;
        }
        int dye = MenuFiller.fillerDye(slot.getItem());
        if (dye == MenuFiller.NOT_PANE) {
            return false;
        }
        int x = slot.x - 1;
        int y = slot.y - 1;
        if (mode == MODE_HIDDEN) {
            return true;
        }
        if (mode == MODE_COLOR) {
            // The whole cell, border included: neighbouring cells touch, so no slot edge is left.
            g.fill(x, y, x + CELL, y + CELL, frameColor);
            return true;
        }
        int strip = mode == MODE_CHROMA ? STRIP_CHROMA : STRIP;
        for (int sx = x; sx < x + CELL; sx += strip) {
            float top = (sx + y) / SPAN;
            float bottom = (sx + y + CELL) / SPAN;
            int topColor;
            int bottomColor;
            if (mode == MODE_CHROMA) {
                int speed = Chroma.speed();
                topColor = withAlpha(Chroma.color(top, speed), frameAlpha);
                bottomColor = withAlpha(Chroma.color(bottom, speed), frameAlpha);
            } else {
                topColor = lerp(LIGHT[dye], DARK[dye], top);
                bottomColor = lerp(LIGHT[dye], DARK[dye], bottom);
            }
            g.fillGradient(sx, y, sx + strip, y + CELL, topColor, bottomColor);
        }
        return true;
    }

    /** Whether this frame's style takes the panes out of the menu (Hidden, Color). */
    public static boolean hiding() {
        return isHiding(frameMode);
    }

    private static boolean isHiding(int mode) {
        return mode == MODE_HIDDEN || mode == MODE_COLOR;
    }

    /**
     * Whether the mouse must not reach this slot: it holds a pane this frame's style took out
     * of this very menu. Before a new menu's first frame nothing is blocked. A slot carrying one of the
     * player's own SkyBlock Menu buttons is not empty to the eye and stays reachable.
     */
    public static boolean blocks(AbstractContainerScreen<?> screen, Slot slot) {
        return hiding() && frameFor == MenuFrame.of(screen)
                && hiddenPane(frameMode, slot.container instanceof Inventory,
                        MenuFiller.fillerDye(slot.getItem()))
                && !MenuButtonDecorator.hasButton(screen, slot);
    }

    /** The blocking rule from its parts: a hiding style, a slot of the menu itself, and filler in it. */
    static boolean hiddenPane(int mode, boolean playerInventory, int fillerDye) {
        return isHiding(mode) && !playerInventory && fillerDye != MenuFiller.NOT_PANE;
    }

    /** The background of a menu as it is drawn now: the SBS panel, or vanilla's grey without it. */
    public static int menuColor() {
        return ConfigManager.getInstance().get().minecraftOverlay.enabled
                ? 0xFF000000 | mix(SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM, 0.5f)
                : VANILLA_MENU;
    }

    /**
     * Whether the open menu is one whose panes carry the information, asked of each owning
     * feature's own screen test.
     */
    static boolean panesAreContent(MenuFrame frame) {
        String raw = frame.title();
        return TerminalType.classify(raw) != TerminalType.NONE
                || ExperimentationTable.isExperimentScreen(raw)
                || HarpHelper.songOf(PlainText.strip(raw).trim()) != null
                || BeaconTuning.isBeaconMenu(raw)
                || frame.titleContains(BingoCardParser.TITLE_KEY);
    }

    /** {@link #addDye} result once two different dyes have been seen. */
    static final int MIXED = -2;

    /** Whether every filler pane among the menu's own slots carries the same dye. */
    static boolean singleFillerDye(List<Slot> slots) {
        int seen = MenuFiller.NOT_PANE;
        for (int i = 0, n = slots.size(); i < n && seen != MIXED; i++) {
            Slot slot = slots.get(i);
            if (!(slot.container instanceof Inventory)) {
                seen = addDye(seen, MenuFiller.fillerDye(slot.getItem()));
            }
        }
        return seen != MIXED;
    }

    /**
     * One step of the one-colour scan: {@code seen} is {@link MenuFiller#NOT_PANE} before any
     * filler, then the first filler's dye, then {@link #MIXED} for good once a second dye shows
     * up. A {@code dye} of {@code NOT_PANE} (not filler) leaves it as it is.
     */
    static int addDye(int seen, int dye) {
        if (dye == MenuFiller.NOT_PANE || seen == MIXED) {
            return seen;
        }
        if (seen == MenuFiller.NOT_PANE) {
            return dye;
        }
        return seen == dye ? seen : MIXED;
    }

    private static void rebuild(int opacity) {
        int a = alpha(opacity);
        for (int i = 0; i < DYE_RGB.length; i++) {
            LIGHT[i] = withAlpha(mix(DYE_RGB[i], 0xFFFFFF, 0.30f), a);
            DARK[i] = withAlpha(mix(DYE_RGB[i], 0x000000, 0.45f), a);
        }
        builtOpacity = opacity;
    }

    private static int alpha(int opacityPercent) {
        int pct = Math.max(0, Math.min(100, opacityPercent));
        return Math.round(pct * 2.55f);
    }

    private static int withAlpha(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    /** Channel-wise blend of two packed RGB colours, {@code t = 0} giving {@code from}. */
    static int mix(int from, int to, float t) {
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int gr = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (r << 16) | (gr << 8) | b;
    }

    /** {@link #mix} for two ARGB colours that share one alpha, {@code t} clamped to {@code [0,1]}. */
    private static int lerp(int from, int to, float t) {
        float clamped = t < 0.0f ? 0.0f : Math.min(1.0f, t);
        return (from & 0xFF000000) | mix(from, to, clamped);
    }
}
