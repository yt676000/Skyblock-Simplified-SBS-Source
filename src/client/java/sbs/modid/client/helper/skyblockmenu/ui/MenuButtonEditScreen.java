/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.skyblockmenu.ui;

import sbs.modid.client.core.keybind.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.helper.skyblockmenu.logic.MenuButtons;
import sbs.modid.client.helper.skyblockmenu.model.MenuButton;
import sbs.modid.client.ui.component.SciFiButton;
import sbs.modid.client.ui.render.RowText;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.screen.IconPickerScreen;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.List;

/**
 * The form for one SkyBlock Menu button: name, command, icon, slot and tooltip.
 *
 * <p>It edits a <b>draft</b> copy: Save writes it into the list (or adds it, for a new button),
 * Cancel and Escape drop it. Save stays unavailable while the command or the slot breaks a rule, and
 * the line above the buttons says which - in words, not only in red.
 *
 * <p>The fields only write the draft and recompute that line as the player types; nothing here
 * rebuilds the widgets from a text responder, so the field being typed in keeps its focus. Picking
 * an icon leaves the screen for {@link IconPickerScreen}; the draft is written first, and
 * {@link #init} re-seeds every field from it on the way back.
 */
public final class MenuButtonEditScreen extends Screen {

    private static final int PANEL_MAX_W = 360;
    private static final int PANEL_MAX_H = 200;
    private static final int FIELD_H = 16;
    private static final int ROW_STEP = 20;
    private static final int FOOT_H = 14;
    private static final String[] LABELS = {"Name", "Command", "Icon", "Slot", "Tooltip"};

    private final MenuButtonsScreen parent;
    /** The button being edited, or {@code null} for a new one. */
    private final MenuButton target;
    private final MenuButton draft;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int header;
    private int pad;
    private int fieldX;
    private int fieldW;
    private int rowsY;
    private int statusY;

    private EditBox nameBox;
    private EditBox commandBox;
    private EditBox iconBox;
    private EditBox slotBox;
    private EditBox tooltipBox;
    private SciFiButton saveButton;
    private boolean confirmDelete;
    private String problem;

    /** Drawn text, prepared in {@link #init} and {@link #recompute} - the draw only draws. */
    private static final Component[] LABEL_TEXT = labelText();
    private Component titleText = Component.empty();
    private Component whereText = Component.empty();
    private Component statusText = Component.empty();
    private String iconKey = MenuButtons.FALLBACK_ICON;

    private static Component[] labelText() {
        Component[] out = new Component[LABELS.length];
        for (int i = 0; i < LABELS.length; i++) {
            out[i] = Component.literal(LABELS[i]);
        }
        return out;
    }

    MenuButtonEditScreen(MenuButtonsScreen parent, MenuButton target, MenuButton draft) {
        super(Component.literal(target == null ? "New Button" : "Edit Button"));
        this.parent = parent;
        this.target = target;
        this.draft = draft;
    }

    @Override
    protected void init() {
        int margin = Math.min(SBSTheme.SCREEN_MARGIN, Math.max(2, Math.min(this.width, this.height) / 24));
        panelW = Math.min(Math.max(1, this.width - margin * 2), PANEL_MAX_W);
        panelH = Math.min(Math.max(1, this.height - margin * 2), PANEL_MAX_H);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        boolean compact = panelH < 190;
        pad = compact ? 6 : SBSTheme.PANEL_PADDING;
        header = compact ? this.font.lineHeight + 8 : SBSTheme.HEADER_HEIGHT;

        int labelW = 0;
        for (String label : LABELS) {
            labelW = Math.max(labelW, this.font.width(label));
        }
        fieldX = panelX + pad + labelW + 8;
        fieldW = Math.max(20, panelX + panelW - pad - fieldX);
        int footY = panelY + panelH - pad - FOOT_H;
        statusY = footY - this.font.lineHeight - 4;
        int room = statusY - 4 - (panelY + header + 4);
        int step = Math.max(FIELD_H + 1, Math.min(ROW_STEP, room / LABELS.length));
        rowsY = panelY + header + 4 + Math.max(0, (room - step * LABELS.length) / 2);

        titleText = Component.literal(RowText.fit(this.font, (target == null ? "New Button" : "Edit Button")
                + (draft.isChocolate() ? " - Chocolate Factory, live tooltip" : ""), panelW - pad * 2));
        addRenderableOnly(new Backdrop(step));

        nameBox = field(fieldX, rowsY, fieldW, draft.label(), "Shown in the tooltip",
                MenuButtons.MAX_LABEL_LENGTH);
        commandBox = field(fieldX, rowsY + step, fieldW, draft.command(), "pets",
                MenuButtons.MAX_COMMAND_LENGTH + 1);

        int chooseW = this.font.width("Choose...") + 10;
        int iconFieldX = fieldX + FIELD_H + 4;
        int iconFieldW = Math.max(16, fieldW - FIELD_H - 4 - chooseW - 4);
        iconBox = field(iconFieldX, rowsY + step * 2, iconFieldW, draft.icon(), "Item id, e.g. BONE", 64);
        addRenderableWidget(new SciFiButton(fieldX + fieldW - chooseW, rowsY + step * 2, chooseW, FIELD_H,
                Component.literal("Choose..."), this::chooseIcon));

        slotBox = field(fieldX, rowsY + step * 3, Math.min(fieldW, this.font.width("00") + 18),
                draft.slot >= 0 ? String.valueOf(draft.slot) : "", "0-53", 2);
        tooltipBox = field(fieldX, rowsY + step * 4, fieldW, MenuButtons.joinTooltip(draft.tooltip()),
                "Line one | line two", MenuButtons.MAX_TOOLTIP_LINES * (MenuButtons.MAX_TOOLTIP_LINE_LENGTH + 3));

        int innerX = panelX + pad;
        int innerW = panelW - pad * 2;
        int third = (innerW - 8) / 3;
        if (target != null) {
            addRenderableWidget(new SciFiButton(innerX, footY, third, FOOT_H,
                    Component.literal(confirmDelete ? "Sure?" : "Delete"), this::delete));
        }
        addRenderableWidget(new SciFiButton(innerX + third + 4, footY, third, FOOT_H,
                Component.literal("Cancel"), this::onClose));
        saveButton = new SciFiButton(innerX + (third + 4) * 2, footY, innerW - (third + 4) * 2, FOOT_H,
                Component.literal("Save"), this::save);
        addRenderableWidget(saveButton);

        setInitialFocus(target == null ? commandBox : nameBox);
        recompute();
    }

    private EditBox field(int x, int y, int w, String value, String hint, int maxLength) {
        int textH = this.font.lineHeight;
        EditBox box = new EditBox(this.font, x + 4, y + (FIELD_H - textH) / 2 + 1, Math.max(1, w - 8), textH,
                Component.literal(hint));
        box.setBordered(false);
        box.setMaxLength(maxLength);
        box.setTextColor(SBSTheme.TEXT);
        box.setHint(Component.literal("§8" + hint));
        box.setValue(value == null ? "" : value);
        box.setResponder(text -> recompute());
        addRenderableWidget(box);
        return box;
    }

    /** Writes the fields into the draft. Never rebuilds anything. */
    private void syncDraft() {
        draft.label = nameBox.getValue();
        draft.command = commandBox.getValue();
        draft.icon = iconBox.getValue().trim();
        iconKey = MenuButtons.normaliseIcon(draft.icon);
        draft.slot = parseSlot(slotBox.getValue());
        draft.tooltip = MenuButtons.parseTooltip(tooltipBox.getValue());
    }

    private static int parseSlot(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Text responder: save the fields into the draft and work out whether Save may be pressed. */
    private void recompute() {
        if (nameBox == null || commandBox == null || iconBox == null || slotBox == null || tooltipBox == null) {
            return; // still in init()
        }
        syncDraft();
        String commandProblem = MenuButtons.commandProblem(draft.command);
        String slotProblem = MenuButtons.slotProblem(draft.slot, MenuButtonsScreen.buttons(), target);
        problem = commandProblem != null ? commandProblem : slotProblem;
        if (saveButton != null) {
            saveButton.active = problem == null;
        }
        // The two lines that follow the typing, built here rather than in the draw.
        int x = slotBox.getX() + slotBox.getWidth() + 10;
        whereText = Component.literal(RowText.fit(this.font, MenuButtons.isFreeSlot(draft.slot)
                ? "row " + (draft.slot / MenuButtons.COLUMNS + 1) + ", column "
                + (draft.slot % MenuButtons.COLUMNS + 1) : "", panelX + panelW - pad - x));
        String line;
        if (problem != null) {
            line = "Can't save: " + problem;
        } else {
            List<String> tip = draft.tooltip();
            line = "A click sends /" + MenuButtons.sanitiseCommand(draft.command)
                    + (tip.isEmpty() ? "" : "  -  " + tip.size() + " tooltip line(s)");
        }
        statusText = Component.literal(RowText.fit(this.font, line, panelW - pad * 2));
    }

    private void chooseIcon() {
        syncDraft();
        Minecraft.getInstance().setScreenAndShow(new IconPickerScreen(this, id -> draft.icon = id));
    }

    private void save() {
        recompute();
        if (problem != null) {
            return;
        }
        draft.command = MenuButtons.sanitiseCommand(draft.command);
        String label = draft.label().trim();
        draft.label = label.length() > MenuButtons.MAX_LABEL_LENGTH
                ? label.substring(0, MenuButtons.MAX_LABEL_LENGTH) : label;
        draft.icon = draft.icon().isBlank() ? "" : MenuButtons.normaliseIcon(draft.icon());
        MenuButton saved;
        if (target == null) {
            MenuButtonsScreen.buttons().add(draft);
            saved = draft;
        } else {
            target.setFrom(draft);
            saved = target;
        }
        ConfigManager.getInstance().save();
        parent.select(saved);
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    private void delete() {
        if (!confirmDelete) {
            confirmDelete = true;
            syncDraft();
            rebuildWidgets(); // a discrete button press, not a text responder
            return;
        }
        MenuButtonsScreen.buttons().remove(target);
        ConfigManager.getInstance().save();
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if ((Keys.code(event) == 257 || Keys.code(event) == 335) && saveButton != null && saveButton.active) {
            save(); // Enter or keypad Enter
            return true;
        }
        return super.keyPressed(event);
    }

    /** Cancel and Escape: the draft is dropped, the list is untouched. */
    @Override
    public void onClose() {
        Minecraft.getInstance().setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class Backdrop implements Renderable {

        private final int step;

        Backdrop(int step) {
            this.step = step;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            var font = MenuButtonEditScreen.this.font;
            g.fill(0, 0, MenuButtonEditScreen.this.width, MenuButtonEditScreen.this.height, SBSTheme.BG_TINT);
            SciFiRender.glow(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_GLOW, 2);
            SciFiRender.roundedRect(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER,
                    SBSTheme.PANEL_BORDER);
            SciFiRender.roundedRectGradient(g, panelX + 1, panelY + 1, panelW - 2, panelH - 2,
                    SBSTheme.PANEL_CORNER - 1, SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);
            int titleY = panelY + (header - font.lineHeight) / 2;
            g.text(font, titleText, panelX + pad, titleY, SBSTheme.ACCENT_BRIGHT);
            g.fill(panelX + pad, panelY + header, panelX + panelW - pad, panelY + header + 1, SBSTheme.ACCENT);

            for (int i = 0; i < LABELS.length; i++) {
                int y = rowsY + step * i;
                g.text(font, LABEL_TEXT[i], panelX + pad, y + (FIELD_H - font.lineHeight) / 2 + 1,
                        SBSTheme.TEXT_MUTED);
                EditBox box = i == 0 ? nameBox : i == 1 ? commandBox : i == 2 ? iconBox
                        : i == 3 ? slotBox : tooltipBox;
                if (box != null) {
                    SciFiRender.roundedRectWithBorder(g, box.getX() - 4, y, box.getWidth() + 8, FIELD_H,
                            SBSTheme.CORNER_RADIUS, SBSTheme.SEARCH_FILL,
                            box.isFocused() ? SBSTheme.ACCENT_BRIGHT : SBSTheme.CARD_BORDER);
                }
            }
            // Icon preview, left of the id field.
            int iconY = rowsY + step * 2;
            SciFiRender.roundedRectWithBorder(g, fieldX, iconY, FIELD_H, FIELD_H, SBSTheme.CORNER_RADIUS,
                    SBSTheme.CARD_BG, SBSTheme.CARD_BORDER);
            MenuButtonsScreen.drawItem(g, MenuButtonsScreen.icon(iconKey), fieldX + 1, iconY + 1, FIELD_H - 2);

            // Beside the slot field: where that slot is, or why it cannot be used.
            if (slotBox != null) {
                g.text(font, whereText, slotBox.getX() + slotBox.getWidth() + 10,
                        rowsY + step * 3 + (FIELD_H - font.lineHeight) / 2 + 1, SBSTheme.TEXT_MUTED);
            }
            g.text(font, statusText, panelX + pad, statusY, problem != null ? SBSTheme.WARN : SBSTheme.TEXT_MUTED);
        }
    }
}
