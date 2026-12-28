/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu.ui;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.command.SBSCommands;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.item.MenuFiller;
import sbs.modid.client.core.mixin.AbstractContainerScreenAccessor;
import sbs.modid.client.core.render.CachedModel;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.economy.recipe.logic.SkyBlockItemIcons;
import sbs.modid.client.helper.chocolate.logic.ChocolateStore;
import sbs.modid.client.helper.chocolate.logic.MenuShortcut;
import sbs.modid.client.helper.skyblockmenu.logic.MenuButtons;
import sbs.modid.client.helper.skyblockmenu.model.MenuButton;
import sbs.modid.client.ui.render.MenuFrame;
import sbs.modid.client.ui.render.RenderTier;
import sbs.modid.client.ui.render.SlotDecorations;
import sbs.modid.client.ui.render.SlotDecorator;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The player's shortcut buttons on free slots of Hypixel's {@code SkyBlock Menu}: an icon over a
 * filler pane, a tooltip, and one command when it is clicked.
 *
 * <p><b>Why a click that sends a command is allowed here.</b> The player presses the button; the mod
 * sends exactly the one command the player typed into the editor, at most once a second across all
 * buttons, and nothing else. It is the same thing as typing the command: no click is ever made for
 * the player, nothing repeats, nothing fires on its own, and nothing about it wins anything over
 * another player. The Equipment column's {@code /equipment} click is the precedent; the Chocolate
 * Factory button, the first of these, shipped on the same reasoning. The command goes through
 * {@link SBSCommands#run}, the path typed chat and the command keybinds use, after
 * {@link MenuButtons#sanitiseCommand} has refused anything that could read as a second command.
 *
 * <p><b>Drawn only over a filler pane.</b> Each button's slot is checked every frame:
 * if Hypixel puts a real item there, that button disappears, clicks reach the item as normal, and
 * the change is logged once per slot per session. Hiding a server button under ours would be the
 * worse failure.
 *
 * <p>Gated on the exact title first, so every other container pays one cached string compare. The
 * buttons' draw data is built once per config revision, never per frame.
 */
public final class MenuButtonDecorator implements SlotDecorator {

    /** How long after a click the next menu is still attributed to it, for the log line. */
    private static final long OPENED_LOG_WINDOW_MS = 5_000L;

    /** The slot fill that covers the pane, and the frames: the Chocolate brown, the SBS blue. */
    private static final int SLOT_FILL = 0xFF8B8B8B;
    private static final int FRAME_CHOCOLATE = 0xC0A9714B;
    private static final int FRAME_CUSTOM = 0xC03FB4FF;

    private static final MenuButtons.Cooldown COOLDOWN = new MenuButtons.Cooldown();

    /** One drawable button: everything the frame needs, computed when the config changes. */
    private record Prepared(int slot, String icon, String command, List<Component> tooltip,
                            boolean chocolate) {
    }

    /** The drawable buttons, keyed on the config revision; at most one per slot, first in the list wins. */
    private static final CachedModel<Integer, List<Prepared>> MODEL =
            new CachedModel<>("skyblock_menu_buttons", revision -> build());

    /** Slots whose "a real item took our slot" line has been written this session, as bits. */
    private static long occupiedLogged;

    /** The SkyBlock Menu that was clicked, until the log line about what opened next is written. */
    private static AbstractContainerScreen<?> clickedOn;
    private static long clickedAt;
    private static String clickedCommand;

    /** ServiceLoader needs a public no-arg constructor. */
    public MenuButtonDecorator() {
    }

    private static SBSConfig.SkyBlockMenuButtonsSettings cfg() {
        return ConfigManager.getInstance().get().skyblockMenuButtons;
    }

    @Override
    public String id() {
        return "skyblock_menu_buttons";
    }

    @Override
    public int order() {
        return 420; // icons on their own slots of their own menu; nothing else draws there
    }

    @Override
    public RenderTier tier(MenuFrame frame) {
        return RenderTier.when(isSkyBlockMenu(frame));
    }

    @Override
    public void decorate(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g,
                         int mouseX, int mouseY) {
        if (clickedOn != null) {
            reportWhatOpened(screen);
        }
        if (!cfg().enabled || !isSkyBlockMenu(MenuFrame.of(screen))) {
            return;
        }
        List<Prepared> buttons = MODEL.get(ConfigManager.getInstance().revision());
        if (buttons.isEmpty()) {
            return;
        }
        Slot hovered = ((AbstractContainerScreenAccessor) screen).skyblockSimplified$hoveredSlot();
        SkyBlockItemIcons icons = SkyBlockItemIcons.getInstance();
        for (int i = 0; i < buttons.size(); i++) {
            Prepared button = buttons.get(i);
            Slot slot = usableSlot(screen, button.slot());
            if (slot == null) {
                continue;
            }
            if (!cfg().clearBackground) {
                SlotDecorations.box(g, slot, SLOT_FILL, button.chocolate() ? FRAME_CHOCOLATE : FRAME_CUSTOM);
            }
            g.item(icons.iconShared(button.icon(), null, 1), slot.x, slot.y);
            if (hovered == slot) {
                // Set before vanilla queues the pane's own tooltip, which does not replace an existing one.
                g.setTooltipForNextFrame(Minecraft.getInstance().font, tooltipOf(button), Optional.empty(),
                        mouseX, mouseY, SBSTheme.tooltipStyle());
            }
        }
    }

    /**
     * Whether the filler pane on this slot is left out because a button with a clear background
     * covers it. Asked for every slot, so the setting is tested before anything else.
     */
    public static boolean hidesPane(AbstractContainerScreen<?> screen, Slot slot) {
        return cfg().clearBackground && hasButton(screen, slot);
    }

    /** Whether one of the player's own buttons sits on this slot right now. */
    public static boolean hasButton(AbstractContainerScreen<?> screen, Slot slot) {
        if (!cfg().enabled || !isSkyBlockMenu(MenuFrame.of(screen))) {
            return false;
        }
        List<Prepared> buttons = MODEL.get(ConfigManager.getInstance().revision());
        for (int i = 0; i < buttons.size(); i++) {
            if (usableSlot(screen, buttons.get(i).slot()) == slot) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sends a button's command when one was clicked. Every mouse button on a button is consumed, so
     * no click ever reaches the pane underneath; only the left button sends.
     *
     * @return whether the click was a button's
     */
    public static boolean handleClick(AbstractContainerScreen<?> screen, MouseButtonEvent event) {
        if (!cfg().enabled || !isSkyBlockMenu(MenuFrame.of(screen))) {
            return false;
        }
        AbstractContainerScreenAccessor access = (AbstractContainerScreenAccessor) screen;
        double x = event.x() - access.skyblockSimplified$leftPos();
        double y = event.y() - access.skyblockSimplified$topPos();
        for (Prepared button : MODEL.get(ConfigManager.getInstance().revision())) {
            Slot slot = usableSlot(screen, button.slot());
            if (slot == null || x < slot.x - 1 || x >= slot.x + 17 || y < slot.y - 1 || y >= slot.y + 17) {
                continue;
            }
            if (Keys.button(event) == 0 && Minecraft.getInstance().player != null
                    && COOLDOWN.tryFire(System.currentTimeMillis())) {
                SBSCommands.run("/" + button.command());
                clickedOn = screen;
                clickedAt = System.currentTimeMillis();
                clickedCommand = button.command();
            }
            return true;
        }
        return false;
    }

    /**
     * The menu slot at {@code index} when a button may be drawn on it right now, else {@code null}:
     * the slot exists, its contents have arrived, and it holds a filler pane.
     */
    private static Slot usableSlot(AbstractContainerScreen<?> screen, int index) {
        AbstractContainerMenu menu = screen.getMenu();
        if (index >= menu.slots.size()) {
            return null;
        }
        Slot slot = menu.getSlot(index);
        ItemStack stack = slot.getItem();
        if (stack.isEmpty()) {
            return null; // the menu's contents have not arrived yet
        }
        // MenuFiller caches its verdict per stack (StackCache), so asking every frame is a lookup.
        if (MenuFiller.isFiller(stack)) {
            return slot;
        }
        if ((occupiedLogged & (1L << index)) == 0) {
            occupiedLogged |= 1L << index;
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][MenuButtons] SkyBlock Menu slot {} holds '{}', "
                    + "not a filler pane - button hidden there", index,
                    PlainText.strip(stack.getHoverName().getString()));
        }
        return null;
    }

    /** The one screen test, asked by the tier, the draw and the click so they cannot disagree. */
    public static boolean isSkyBlockMenu(MenuFrame frame) {
        return frame != null && MenuButtons.TITLE.equals(frame.normalised());
    }

    /** The drawable buttons from the current config. Runs once per config revision. */
    private static List<Prepared> build() {
        SBSConfig.SkyBlockMenuButtonsSettings settings = cfg();
        List<MenuButton> all = settings.buttons == null ? List.of() : settings.buttons;
        List<Prepared> prepared = new ArrayList<>(all.size());
        boolean[] taken = new boolean[MenuButtons.MENU_SLOTS];
        for (MenuButton button : all) {
            if (button == null || !button.enabled || !MenuButtons.isFreeSlot(button.slot)
                    || taken[button.slot]) {
                continue;
            }
            String command = MenuButtons.sanitiseCommand(button.command());
            if (command.isEmpty()) {
                continue; // an empty or refused command is never drawn
            }
            taken[button.slot] = true;
            List<Component> tooltip = new ArrayList<>(button.tooltip().size() + 3);
            tooltip.add(Component.literal("§f" + MenuButtons.displayLabel(button)));
            for (String line : button.tooltip()) {
                if (line != null && !line.isBlank()) {
                    tooltip.add(Component.literal("§7" + line));
                }
            }
            tooltip.add(Component.empty());
            tooltip.add(Component.literal("§eClick: §f/" + command));
            prepared.add(new Prepared(button.slot, MenuButtons.normaliseIcon(button.icon()), command,
                    List.copyOf(tooltip), button.isChocolate()));
        }
        return List.copyOf(prepared);
    }

    /**
     * The hovered button's tooltip. The Chocolate Factory one is built on hover from the last factory
     * reading, as it always was - its age line moves, so it cannot be prepared once.
     */
    private static List<Component> tooltipOf(Prepared button) {
        if (!button.chocolate()) {
            return button.tooltip();
        }
        List<String> lines = MenuShortcut.tooltip(ChocolateStore.getInstance().snapshot(),
                ConfigManager.getInstance().get().chocolateFactory.enabled, System.currentTimeMillis(),
                NumberDisplay::format);
        List<Component> tip = new ArrayList<>(lines.size());
        for (String line : lines) {
            tip.add(Component.literal(line));
        }
        return tip;
    }

    /**
     * Logs the first menu that opens after a click, once. Which menu a command opens is not checked
     * in game for every command, and this line is what confirms it - or shows nothing changed.
     */
    private static void reportWhatOpened(AbstractContainerScreen<?> screen) {
        if (screen != clickedOn || screen.getMenu().containerId != clickedOn.getMenu().containerId) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][MenuButtons] /{} -> {}", clickedCommand,
                    PlainText.strip(MenuFrame.of(screen).title()));
            clickedOn = null;
        } else if (System.currentTimeMillis() - clickedAt > OPENED_LOG_WINDOW_MS) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][MenuButtons] /{} -> no new menu within {} s",
                    clickedCommand, OPENED_LOG_WINDOW_MS / 1000);
            clickedOn = null;
        }
    }
}
