/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.foraging.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.mixin.AbstractContainerScreenAccessor;
import sbs.modid.client.core.sound.SoundListeners;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.skills.SkillIslands;
import sbs.modid.client.skills.foraging.model.BeaconMenu;
import sbs.modid.client.skills.foraging.model.BeaconPanel;
import sbs.modid.client.ui.hud.render.HudCard;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Beacon Tuning (Foraging): shows the beat to match beside the player's own in the "Tune Frequency" menu
 * and says which dial to turn.
 *
 * <p>{@link BeaconMenu} reads the menu, {@link BeaconBeat} measures the speed and the pitch of the beat to
 * match, {@link BeaconAdvice} compares the two. This class feeds them on the tick and draws the result: a
 * card beside the menu and a ring on each dial.
 *
 * <p><b>Read-only, like every menu helper here.</b> It never clicks.
 */
public final class BeaconTuning {

    private static final Pattern NON_LETTERS = Pattern.compile("[^a-z]");

    /** What both beats are played with. */
    private static final String BEAT_SOUND = "block.note_block.bass";

    /** Bright ring: this dial still has to be turned. */
    private static final int COLOR_TODO = 0xFF55FF55;
    /** Quiet ring: this dial is right. */
    private static final int COLOR_DONE = 0x8055CCFF;

    private static final int PAD = 6;
    private static final int GAP_TO_CONTAINER = 6;
    private static final int COLUMN_GAP = 10;

    private static final BeaconTuning INSTANCE = new BeaconTuning();

    private final BeaconBeat beat = new BeaconBeat();
    private final SoundListeners.Listener listener = this::onSound;
    private Object lastScreen;
    private BeaconMenu menu;
    private List<BeaconAdvice.Row> rows = List.of();

    private BeaconTuning() {
    }

    public static BeaconTuning getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.BeaconTuningSettings cfg() {
        return ConfigManager.getInstance().get().beaconTuning;
    }

    public void tick(Minecraft minecraft) {
        Screen screen = GuiStateManager.getInstance().getCurrentScreen();
        if (!cfg().enabled || !(screen instanceof AbstractContainerScreen<?> container)
                || !isBeaconMenu(titleOf(screen)) || !SkillIslands.foragingAllowed()) {
            clear();
            return;
        }
        if (screen != lastScreen) {
            clear();
            lastScreen = screen;
            SoundListeners.add(listener);
        }
        BeaconMenu now = BeaconMenu.read(panels(container.getMenu()));
        menu = menu == null ? now : now.orElse(menu);
        if (!menu.isTuning()) {
            return;
        }
        beat.tick(menu.target().step(), menu.pitch(), System.currentTimeMillis());
        List<BeaconAdvice.Row> advice = BeaconAdvice.rows(menu, beat.speed(), beat.pitch());
        if (!advice.equals(rows)) {
            rows = advice;
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Beacon] {}", describe());
        }
    }

    /** Both beats play this at the player. Runs once per sound while the menu is open: compare and return. */
    private void onSound(SoundInstance sound) {
        if (sound.getIdentifier() != null && BEAT_SOUND.equals(sound.getIdentifier().getPath())) {
            beat.sound(sound.getPitch(), System.currentTimeMillis());
        }
    }

    private void clear() {
        if (lastScreen == null) {
            return;
        }
        SoundListeners.remove(listener);
        lastScreen = null;
        menu = null;
        rows = List.of();
        beat.clear();
    }

    /** Why nothing is on screen, in one line, for {@code /sbs beacon}. */
    public String status() {
        if (!cfg().enabled) {
            return "switched off in the settings";
        }
        Screen screen = GuiStateManager.getInstance().getCurrentScreen();
        if (!(screen instanceof AbstractContainerScreen<?>)) {
            return "no menu open - open Tune Frequency at a beacon";
        }
        if (!SkillIslands.foragingAllowed()) {
            return SkyBlockLocation.describe() + " is not a foraging island - switch \"Only on Galatea\" off "
                    + "to read the menu anyway";
        }
        return rows.isEmpty() ? "the open menu \"" + titleOf(screen) + "\" is not the tuning menu" : describe();
    }

    private String describe() {
        StringBuilder out = new StringBuilder();
        for (BeaconAdvice.Row row : rows) {
            out.append(out.isEmpty() ? "" : ", ").append(row.name()).append(' ').append(row.target())
                    .append(" (yours ").append(row.own()).append(')');
        }
        return out.toString();
    }

    /**
     * The menu's own slots as plain text. Everything Minecraft-shaped ends here, so the reading of
     * them can be tested without a game.
     */
    private static List<BeaconPanel> panels(AbstractContainerMenu menu) {
        int upper = upperSlots(menu);
        List<BeaconPanel> panels = new ArrayList<>(upper);
        for (int i = 0; i < upper; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            panels.add(new BeaconPanel(i, stack.getHoverName().getString(), idPath(stack),
                    stack.hasFoil(), lore(stack)));
        }
        return panels;
    }

    /**
     * The words a beacon menu's title is built from.
     *
     * <p><b>{@code signal} is here because its absence was a confirmed bug.</b> The Signal Enhancer
     * variant is titled "Upgrade Signal Strength", which contains none of the other three words.
     */
    private static final String[] TITLE_WORDS = {
            "beacon", "tuning", "frequency", "signal"};

    /**
     * Whether the title names a beacon menu. Kept broad - the beacon's own name, plus the words the
     * minigame is built on - because the island gate is what makes it safe to be broad, and a title
     * we fail to recognise is a helper that silently does nothing.
     */
    public static boolean isBeaconMenu(String title) {
        String norm = NON_LETTERS.matcher(title.toLowerCase(Locale.ROOT)).replaceAll("");
        for (String word : TITLE_WORDS) {
            if (norm.contains(word)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Render (from OverlayRenderMixin)
    // ------------------------------------------------------------------

    public void render(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!cfg().enabled || rows.isEmpty() || screen != lastScreen) {
            return;
        }
        AbstractContainerScreenAccessor bounds = (AbstractContainerScreenAccessor) screen;
        int left = bounds.skyblockSimplified$leftPos();
        int top = bounds.skyblockSimplified$topPos();
        Font font = Minecraft.getInstance().font;
        for (BeaconAdvice.Row row : rows) {
            if (row.state() == BeaconAdvice.State.UNKNOWN
                    || row.state() == BeaconAdvice.State.MATCHES && !cfg().markMatching) {
                continue;
            }
            Slot slot = screen.getMenu().getSlot(row.dial());
            int x = left + slot.x;
            int y = top + slot.y;
            if (row.state() == BeaconAdvice.State.MATCHES) {
                thinOutline(g, x, y, COLOR_DONE);
            } else {
                outline(g, x, y, COLOR_TODO);
            }
        }
        card(g, font, left, top, bounds.skyblockSimplified$imageWidth());
    }

    /** Target and own value side by side, and under them what to do. */
    private void card(GuiGraphicsExtractor g, Font font, int menuLeft, int menuTop, int menuWidth) {
        List<String> todo = new ArrayList<>();
        int names = 0;
        int targets = font.width("Target");
        int owns = font.width("Yours");
        for (BeaconAdvice.Row row : rows) {
            names = Math.max(names, font.width(row.name()));
            targets = Math.max(targets, font.width(row.target()));
            owns = Math.max(owns, font.width(own(row)));
            if (row.todo() != null) {
                todo.add(row.name() + ": " + row.todo());
            }
        }
        if (BeaconAdvice.allMatch(rows)) {
            todo.add("Everything matches.");
            if (menu.target().step() != menu.own().step()) {
                todo.add("Not done yet? Pause until both");
                todo.add("panes are on the same spot.");
            }
        }
        int content = Math.max(font.width("Beacon Tuning"), names + targets + owns + 2 * COLUMN_GAP);
        for (String line : todo) {
            content = Math.max(content, font.width(line));
        }
        int width = content + 2 * PAD;
        int lineH = font.lineHeight + 2;
        int height = 2 * PAD + lineH * (2 + rows.size() + todo.size()) + (todo.isEmpty() ? 0 : 3);
        int x = menuLeft - width - GAP_TO_CONTAINER;
        if (x < 2) {
            x = menuLeft + menuWidth + GAP_TO_CONTAINER;
        }
        HudCard.draw(g, x, menuTop, width, height);

        int nameX = x + PAD;
        int targetX = nameX + names + COLUMN_GAP;
        int ownX = targetX + targets + COLUMN_GAP;
        int y = menuTop + PAD;
        g.text(font, Component.literal("Beacon Tuning"), nameX, y, SBSTheme.ACCENT_BRIGHT);
        y += lineH;
        g.text(font, Component.literal("Target"), targetX, y, SBSTheme.TEXT_MUTED);
        g.text(font, Component.literal("Yours"), ownX, y, SBSTheme.TEXT_MUTED);
        y += lineH;
        for (BeaconAdvice.Row row : rows) {
            g.text(font, Component.literal(row.name()), nameX, y, SBSTheme.TEXT_MUTED);
            g.text(font, Component.literal(row.target()), targetX, y,
                    row.state() == BeaconAdvice.State.UNKNOWN ? SBSTheme.TEXT_MUTED : SBSTheme.TEXT);
            g.text(font, Component.literal(own(row)), ownX, y, SBSTheme.TEXT);
            y += lineH;
        }
        y += 3;
        for (String line : todo) {
            g.text(font, Component.literal(line), nameX, y, SBSTheme.TEXT);
            y += lineH;
        }
    }

    /** The own value; a check mark and not a colour says that it is right. */
    private static String own(BeaconAdvice.Row row) {
        return row.state() == BeaconAdvice.State.MATCHES ? row.own() + " ✔" : row.own();
    }

    /** Slots belonging to the menu itself: everything above the 36 player-inventory slots. */
    private static int upperSlots(AbstractContainerMenu menu) {
        return Math.max(0, menu.getItems().size() - 36);
    }

    private static String titleOf(Screen screen) {
        return screen == null || screen.getTitle() == null ? ""
                : PlainText.strip(screen.getTitle().getString()).trim();
    }

    private static String idPath(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
    }

    /** The stack's lore lines; {@link BeaconPanel} strips their colour codes as it takes them. */
    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return List.of();
        }
        List<String> lines = new ArrayList<>(lore.lines().size());
        for (var line : lore.lines()) {
            lines.add(line.getString());
        }
        return lines;
    }

    /** 2px accent outline hugging a 16px slot (same as the terminal and experiment helpers). */
    private static void outline(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x - 1, y - 1, x + 17, y + 1, color);
        g.fill(x - 1, y + 15, x + 17, y + 17, color);
        g.fill(x - 1, y - 1, x + 1, y + 17, color);
        g.fill(x + 15, y - 1, x + 17, y + 17, color);
    }

    /** The same ring at 1px, for a dial that is right. */
    private static void thinOutline(GuiGraphicsExtractor g, int x, int y, int color) {
        g.fill(x, y, x + 16, y + 1, color);
        g.fill(x, y + 15, x + 16, y + 16, color);
        g.fill(x, y, x + 1, y + 16, color);
        g.fill(x + 15, y, x + 16, y + 16, color);
    }
}
