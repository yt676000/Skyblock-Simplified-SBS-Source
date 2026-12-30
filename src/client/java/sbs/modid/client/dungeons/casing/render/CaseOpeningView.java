/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.render;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.item.Rarity;
import sbs.modid.client.dungeons.casing.model.CaseItem;
import sbs.modid.client.dungeons.chest.DungeonChestOverlay;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Draws reward chests as slot machines and answers the buttons: SPIN while the reels idle, Close in the
 * same place once all have stopped, and a small X in the corner the whole time. One machine in the
 * middle for a chest opened in the dungeon, a board of all six tiers for a run at Croesus, where a click
 * on one machine spins only that one.
 *
 * <p>Shared by the settings preview, which is a screen of its own, and by the cover over Hypixel's
 * menu, which must stay open underneath. None of the buttons reaches the server.
 */
public final class CaseOpeningView {

    /**
     * One item in the chest.
     *
     * @param count how many of it
     * @param stack the item as the menu shows it, or {@code null} to look {@code item}'s id up
     */
    public record Prize(CaseItem item, int count, ItemStack stack, String name) {
    }

    /**
     * One chest.
     *
     * @param tier     {@code WOOD} ... {@code BEDROCK}
     * @param missing  why there is no such chest, or {@code null} when there is
     * @param reels    {@code null} for a missing chest
     * @param best     the index of the prize the effects are for
     * @param level    how loud they are, 1 to 5
     * @param value    what the best prize sells for, or {@code null}
     * @param valuable the ids this chest <b>can</b> hold that would be a big win; says nothing about this one
     * @param profit   what the contents sell for minus the cost
     * @param complete whether every item had a price
     */
    public record Machine(String tier, String title, String missing, SlotMachine reels, List<Prize> prizes,
                          int best, int level, Long value, Set<String> valuable, long profit, boolean complete) {

        public static Machine missing(String tier, String title, String why) {
            return new Machine(tier, title, why, null, List.of(), -1, 0, null, Set.of(), 0, true);
        }

        /** Costs more than it holds, and nothing in it is worth a show. Not said while a price is missing. */
        boolean lost() {
            return reels != null && complete && profit < 0 && level < WinEffects.BIG;
        }

        private long sinceFinished(long now) {
            return reels == null ? -1 : reels.sinceFinished(now);
        }
    }

    /** The board on a canvas of 1360 x 860, scaled to the window. */
    private enum Place {
        WOOD(40, 445, 390, 250, 0xFFD9A066, "oak_planks", "oak_log_top", false),
        GOLD(930, 445, 390, 250, 0xFFFFD24B, "gold_block", "raw_gold_block", true),
        DIAMOND(40, 90, 390, 250, 0xFF6FF0E8, "diamond_block", "diamond_ore", true),
        EMERALD(930, 90, 390, 250, 0xFF3BE070, "emerald_block", "emerald_ore", true),
        OBSIDIAN(525, 445, 310, 250, 0xFFB48CFF, "obsidian", "crying_obsidian", false),
        BEDROCK(470, 15, 420, 415, 0xFFE8E8F4, "bedrock", "netherite_block", true);

        private final int x;
        private final int y;
        private final int w;
        private final int h;
        private final int color;
        private final MachineFrame.Material material;

        Place(int x, int y, int w, int h, int color, String side, String corner, boolean glint) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.color = color;
            this.material = MachineFrame.Material.of(side, corner, color, glint);
        }
    }

    private static final double CANVAS_W = 1360;
    private static final double CANVAS_H = 860;
    /** The middle of the SPIN button on that canvas. */
    private static final double BUTTON_CY = 768;

    /** Height of the reel window in items, at most. A cylinder shows less than a flat strip would. */
    private static final double ROWS = 3.3;
    private static final double MIN_ROWS = 1.9;
    /** An essence reel's width compared with an item reel's. */
    private static final double ESSENCE_WIDTH = 0.8;
    /** The payline. */
    private static final int LINE_COLOR = 0xFF8A1E;
    private static final long PRESS_MS = 140;
    private static final int MAX_CELL = 40;
    private static final int LINE = 10;
    private static final int BUTTON_W = 104;
    private static final int BUTTON_H = 26;
    private static final int X_SIZE = 16;
    private static final int GOLD = 0xFFFFD24B;
    private static final int GAIN = 0xFF7BF09B;
    private static final int LOSS = 0xFFFF8A8A;
    private static final MachineFrame.Material MISSING =
            MachineFrame.Material.of("stone", "stone", 0xFF3A3A44, false);
    private static final int MISSING_TINT = 0xFF5A5A62;
    private static final int PLATE = 12;
    /** Frame thickness of the single machine; the board's follows the window. */
    private static final int FRAME = 12;
    /**
     * Amounts that roll by on an essence reel, by tier: Undead from and to, Wither from and to. An
     * estimate around the F1, F3 and M5 amounts known, fixed per tier so that it tells nothing.
     */
    private static final Map<String, int[]> AMOUNTS = Map.of(
            "WOOD", new int[]{8, 35, 8, 35}, "GOLD", new int[]{10, 45, 10, 45},
            "DIAMOND", new int[]{15, 65, 10, 60}, "EMERALD", new int[]{20, 80, 15, 75},
            "OBSIDIAN", new int[]{30, 110, 25, 110}, "BEDROCK", new int[]{40, 130, 40, 140});

    private final List<Machine> machines;
    private final boolean board;
    // Where everything was drawn last, for the click that follows.
    private final int[][] areas;
    /** When the player clicked the big reveal away; it does not come back for wins before that. */
    private long revealClosedAt;
    private long pressedAt;
    /** Where the item of a near miss was drawn last. */
    private double missX;
    private double missY;
    private int missCell;
    private boolean teaseSkipped;
    private int teaseHeard;
    private final Map<String, String> bookLabels = new HashMap<>();
    /** Reels that have made their stop sound, and notes played for the win. */
    private int stopsHeard;
    private int notesHeard;
    private int buttonX;
    private int buttonY;
    private int cornerX;
    private int cornerY;

    /** @param board all six tiers in their places; otherwise the one machine, in the middle */
    public CaseOpeningView(List<Machine> machines, boolean board) {
        this.machines = List.copyOf(machines);
        this.board = board;
        this.areas = new int[machines.size()][4];
    }

    /** A click on the picture. Returns {@code true} when it closes the animation. */
    public boolean click(double mx, double my, long now) {
        if (inside(mx, my, cornerX, cornerY, X_SIZE, X_SIZE)) {
            return true;
        }
        if (inside(mx, my, buttonX, buttonY, BUTTON_W, BUTTON_H)) {
            if (finished(now)) {
                return true;
            }
            pressedAt = now;
            for (Machine machine : machines) {
                spin(machine, now);
            }
            return false;
        }
        if (revealed(now) != null) {
            revealClosedAt = now;
            return false;
        }
        teaseSkipped |= machines.stream().anyMatch(m -> m.reels() != null && m.reels().spinning()
                && m.reels().nearReel() >= 0 && m.reels().sinceMissed(now) >= -NearMissTease.BUILD_MS);
        for (int i = 0; board && i < areas.length; i++) {
            if (inside(mx, my, areas[i][0], areas[i][1], areas[i][2], areas[i][3])) {
                spin(machines.get(i), now);
            }
        }
        return false;
    }

    private static void spin(Machine machine, long now) {
        if (machine.reels() != null) {
            machine.reels().spin(now);
        }
    }

    private boolean finished(long now) {
        for (Machine machine : machines) {
            if (machine.reels() != null && machine.sinceFinished(now) < 0) {
                return false;
            }
        }
        return true;
    }

    private static int effects() {
        return ConfigManager.getInstance().get().caseOpening.effects;
    }

    private static int level(Machine machine) {
        if (machine.lost()) {
            return 0;
        }
        return effects() > 0 ? machine.level()
                : Math.min(machine.level(), 2);
    }

    /** The loudest machine that has stopped, or {@code null}. */
    private Machine loudest(long now) {
        Machine out = null;
        for (Machine machine : machines) {
            if (machine.sinceFinished(now) >= 0 && (out == null || level(machine) > level(out))) {
                out = machine;
            }
        }
        return out;
    }

    /** The machine whose best item has its big entrance right now, or {@code null}. */
    private Machine revealed(long now) {
        Machine out = null;
        for (Machine machine : machines) {
            long since = machine.sinceFinished(now);
            if (since >= 0 && since < JackpotReveal.SHOW_MS && now - since > revealClosedAt
                    && level(machine) >= WinEffects.BIG && (out == null || worth(machine) > worth(out))) {
                out = machine;
            }
        }
        return out;
    }

    private static long worth(Machine machine) {
        return machine.value() == null ? 0 : machine.value();
    }

    private void sounds(long now) {
        int stops = 0;
        for (Machine machine : machines) {
            for (int reel = 0; machine.reels() != null && reel < machine.reels().reels(); reel++) {
                stops += machine.reels().stopped(reel, now) ? 1 : 0;
            }
        }
        // Several reels stopping in the same frame are one sound.
        if (stops > stopsHeard) {
            WinEffects.stopSound();
        }
        stopsHeard = stops;
        Machine win = finished(now) ? loudest(now) : null;
        if (win != null && level(win) == 0) {
            if (notesHeard < WinEffects.lostNotesDue(sinceAllFinished(now))) {
                WinEffects.lostNote(notesHeard++);
            }
        } else if (win != null && notesHeard < WinEffects.notesDue(level(win), sinceAllFinished(now))) {
            WinEffects.note(level(win), notesHeard++);
        }
    }

    private long sinceAllFinished(long now) {
        long since = Long.MAX_VALUE;
        for (Machine machine : machines) {
            if (machine.reels() != null) {
                since = Math.min(since, machine.sinceFinished(now));
            }
        }
        return since;
    }

    private boolean allSpinning() {
        for (Machine machine : machines) {
            if (machine.reels() != null && !machine.reels().spinning()) {
                return false;
            }
        }
        return true;
    }

    private static boolean inside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Draws the current state over the whole viewport. The menu behind is not drawn, the world is. */
    public void render(GuiGraphicsExtractor g, Font font, int w, int h, int mouseX, int mouseY, long now) {
        JackpotLight.warmUp(g);
        g.fillGradient(0, 0, w, h, 0xB0140A24, 0xC805050C);
        for (int i = 0; i < 26; i++) {
            double life = (now % 1_000_000 / 2_600.0 + Fx.random(i, 50)) % 1.0;
            double size = h * 0.05 * Math.sin(life * Math.PI);
            Fx.sprite(g, Fx.STAR, w * Fx.random(i, 51), h * (Fx.random(i, 52) - 0.06 * life), size, size, 0,
                    0xB090FF, 0.7);
        }
        sounds(now);
        Machine loudest = loudest(now);
        long loudSince = loudest == null ? -1 : loudest.sinceFinished(now);
        int loud = loudest == null ? 0 : level(loudest);
        g.pose().pushMatrix();
        int shake = effects() > 1 ? loud : 0;
        g.pose().translate(WinEffects.shake(shake, loudSince, 0), WinEffects.shake(shake, loudSince, 1));
        buttonX = (w - BUTTON_W) / 2;
        int below = 0;
        if (board) {
            double scale = Math.min(w / CANVAS_W, h / CANVAS_H);
            int left = (int) ((w - CANVAS_W * scale) / 2);
            int up = (int) ((h - CANVAS_H * scale) / 2);
            for (int i = 0; i < machines.size(); i++) {
                Place place = Place.valueOf(machines.get(i).tier());
                areas[i] = new int[]{left + (int) (place.x * scale), up + (int) (place.y * scale),
                        (int) (place.w * scale), (int) (place.h * scale)};
            }
            buttonY = up + (int) (BUTTON_CY * scale) - BUTTON_H / 2;
            cornerX = w - X_SIZE - 6;
            cornerY = 6;
        } else {
            int listH = machines.getFirst().prizes().size() * LINE + 4;
            int panelW = Math.min(250, w - 8);
            int panelH = Math.min(h - 4, PLATE + 6 + (int) (2.8 * MAX_CELL) + listH + 16 + BUTTON_H + FRAME + 4);
            int px = (w - panelW) / 2;
            int py = (h - panelH) / 2;
            below = listH + BUTTON_H + FRAME;
            areas[0] = new int[]{px, py, panelW, panelH};
            buttonY = py + panelH - BUTTON_H - FRAME - 2;
            cornerX = px + panelW - X_SIZE + 4;
            cornerY = Math.max(1, py - 4);
        }
        int thick = board ? Math.max(7, areas[0][2] / 14) : FRAME;
        drawMachines(g, font, below, thick, w, now);
        g.pose().popMatrix();
        tease(g, w, h, now);
        Machine reveal = revealed(now);
        if (reveal != null) {
            Prize prize = reveal.prizes().get(reveal.best());
            long since = reveal.sinceFinished(now);
            JackpotReveal.render(g, font, w, h, level(reveal), icon(prize), prize.name(),
                    opaque(prize.item().rarity()), reveal.value(), effects() > 1,
                    new int[]{buttonY, buttonY + BUTTON_H}, since);
        }
        // Stays pressed in while the reels turn.
        double pressed = Math.clamp((now - pressedAt) / (double) PRESS_MS, 0, 1);
        if (finished(now)) {
            drawButton(g, font, "CLOSE", 0x36D65C, 0, mouseX, mouseY, now);
        } else {
            drawButton(g, font, "SPIN", 0xFF4A12, allSpinning() ? pressed : 0, mouseX, mouseY, now);
        }
        drawCorner(g, mouseX, mouseY);
        for (int i = 0; board && reveal == null && i < areas.length; i++) {
            if (machines.get(i).sinceFinished(now) >= 0
                    && inside(mouseX, mouseY, areas[i][0], areas[i][1], areas[i][2], areas[i][3])) {
                drawContents(g, font, machines.get(i), mouseX, mouseY, w, h);
            }
        }
    }

    /** The big win that fizzles out, on a near miss. */
    private void tease(GuiGraphicsExtractor g, int w, int h, long now) {
        for (Machine machine : machines) {
            SlotMachine reels = machine.reels();
            if (reels == null || reels.nearReel() < 0 || !reels.spinning() || effects() == 0 || teaseSkipped) {
                continue;
            }
            long since = reels.sinceMissed(now);
            if (teaseHeard < NearMissTease.soundsDue(since)) {
                NearMissTease.sound(teaseHeard++, reels.nearBig());
            }
            // Not before the item has come round the drum.
            if (missCell > 0) {
                NearMissTease.render(g, w, h, missX, missY, missCell, CaseIcons.of(reels.missed().id()),
                        reels.nearBig(), since);
            }
        }
    }

    /** The machines with the effects of the finished ones behind, around and above them. */
    private void drawMachines(GuiGraphicsExtractor g, Font font, int below, int thick, int screenW, long now) {
        for (int i = 0; i < machines.size(); i++) {
            Machine machine = machines.get(i);
            long since = machine.sinceFinished(now);
            if (since >= 0) {
                int[] area = areas[i];
                WinEffects.behind(g, level(machine), rgb(machine), area[0] + area[2] / 2, area[1] + area[3] / 2,
                        board ? area[2] : screenW / 2, since);
            }
        }
        for (int i = 0; i < machines.size(); i++) {
            Machine machine = machines.get(i);
            int[] area = areas[i];
            long since = machine.sinceFinished(now);
            if (since >= 0) {
                WinEffects.frame(g, level(machine), rgb(machine), area[0], area[1], area[2], area[3], since);
            }
            drawMachine(g, font, machine, area[0], area[1], area[2], area[3], below, thick, now);
        }
        for (int i = 0; i < machines.size(); i++) {
            Machine machine = machines.get(i);
            long since = machine.sinceFinished(now);
            if (since >= 0) {
                WinEffects.burst(g, level(machine), rgb(machine), areas[i][0] + areas[i][2] / 2,
                        areas[i][1] + areas[i][3] / 2 - below / 2, since);
            }
        }
    }

    private static int rgb(Machine machine) {
        return machine.prizes().get(machine.best()).item().rarity().color() & 0xFFFFFF;
    }

    /**
     * One machine: name, reels, profit.
     *
     * @param below room kept free under the reels for the single machine's item list and button, else 0
     */
    private void drawMachine(GuiGraphicsExtractor g, Font font, Machine machine, int x, int y, int w, int h,
                             int below, int thick, long now) {
        boolean there = machine.reels() != null;
        long won = machine.sinceFinished(now);
        Place place = Place.valueOf(machine.tier());
        int lights = !there ? 0 : won >= 0 ? machine.lost() ? 4 : 3 : machine.reels().spinning() ? 2 : 1;
        MachineFrame.draw(g, there ? place.material : MISSING, x, y, w, h, thick, there ? 0xFFFFFFFF : MISSING_TINT,
                lights, won, now);
        plate(g, font, machine.title(), x + w / 2, y, there ? place.color : 0xFF8A8A94);
        if (!there) {
            g.centeredText(font, machine.missing(), x + w / 2, y + h / 2 - 4, 0xFF8A8A94);
            return;
        }
        SlotMachine reels = machine.reels();
        int count = reels.reels();
        int top = y + Math.max(thick, PLATE) + 2;
        int areaH = h - below - Math.max(thick, PLATE) - PLATE - 4;
                int inner = w - thick * 2 - 6;
        int gap = 2;
        double units = 0;
        for (Prize prize : machine.prizes()) {
            units += essence(prize.item()) ? ESSENCE_WIDTH : 1;
        }
        double unit = Math.min((inner - gap * (count - 1)) / units, MAX_CELL * 1.45);
        int cell = Math.max(6, (int) Math.min(MAX_CELL, Math.min(areaH / MIN_ROWS, unit * 0.92)));
        int windowH = (int) Math.min(areaH, cell * ROWS);
        int reelX = x + (int) (w - unit * units - gap * (count - 1)) / 2;
        int reelY = top + (areaH - windowH) / 2;
        int total = (int) (unit * units) + gap * (count - 1);
        g.fill(reelX - 2, reelY - 2, reelX + total + 2, reelY + windowH + 2, 0xFF050508);
        outline(g, reelX - 2, reelY - 2, total + 4, windowH + 4, 0xFF8A8A98);
        for (int reel = 0; reel < count; reel++) {
            Prize prize = machine.prizes().get(reel);
            int reelW = (int) (unit * (essence(prize.item()) ? ESSENCE_WIDTH : 1));
            drawReel(g, font, machine, reel, reelX, reelY, reelW, windowH, cell, now);
            reelX += reelW + gap;
            if (below > 0 && reels.stopped(reel, now)) {
                g.centeredText(font, prize.name(), x + w / 2, top + areaH + 2 + reel * LINE,
                        opaque(prize.item().rarity()));
            }
        }
        drawPayline(g, x, w, thick, reelY + windowH / 2.0, cell + 4, won, reels.spinning(),
                machine.lost() && won >= 0 ? Math.min(1, won / (double) WinEffects.LOST_MS) : 0, now);
        int profitY = below > 0 ? y + h - BUTTON_H - FRAME - 14 : y + h - PLATE;
        plate(g, font, won >= 0
                        ? "Profit " + DungeonChestOverlay.profitText(machine.profit(), machine.complete()) : "???",
                x + w / 2, profitY, won < 0 ? 0xFFB0B0C0 : machine.profit() >= 0 ? GAIN : LOSS);
    }

    /** A name plate: dark, with a line in the text's colour above and below. */
    private static void plate(GuiGraphicsExtractor g, Font font, String text, int cx, int y, int color) {
        int half = font.width(text) / 2 + 6;
        Fx.sprite(g, Fx.GLOW, cx, y + PLATE / 2.0, half * 3.4, PLATE * 4, 0, color, 0.55);
        g.fill(cx - half, y, cx + half, y + PLATE, 0xFF0C0C14);
        g.fill(cx - half, y, cx + half, y + 1, color);
        g.fill(cx - half, y + PLATE - 1, cx + half, y + PLATE, color);
        g.centeredText(font, text, cx, y + 2, color);
    }

    /** The item names of a stopped machine on the board, beside the mouse. */
    private static void drawContents(GuiGraphicsExtractor g, Font font, Machine machine, int mouseX, int mouseY,
                                     int w, int h) {
        int width = 0;
        for (Prize prize : machine.prizes()) {
            width = Math.max(width, font.width(prize.name()));
        }
        int height = machine.prizes().size() * LINE + 6;
        int x = Math.clamp(mouseX + 8, 2, Math.max(2, w - width - 10));
        int y = Math.clamp(mouseY + 8, 2, Math.max(2, h - height - 2));
        g.fill(x, y, x + width + 8, y + height, 0xFF101018);
        outline(g, x, y, width + 8, height, Place.valueOf(machine.tier()).color);
        for (int i = 0; i < machine.prizes().size(); i++) {
            Prize prize = machine.prizes().get(i);
            g.text(font, prize.name(), x + 4, y + 4 + i * LINE, opaque(prize.item().rarity()), true);
        }
    }

    /**
     * One roll: a light drum with the items printed on it, turning around a lying axis. Items get flatter
     * towards the top and the bottom, and smear while it is fast. An essence reel is darker and plain. Gold where a chest like this can hold
     * something valuable, on every item reel alike, as the menu has no fixed place for it.
     */
    private void drawReel(GuiGraphicsExtractor g, Font font, Machine machine, int reel, int x, int y, int w, int h,
                          int cell, long now) {
        SlotMachine reels = machine.reels();
        boolean plain = essence(machine.prizes().get(reel).item());
        boolean gold = !plain && !machine.valuable().isEmpty();
        g.fill(x, y, x + w, y + h, plain ? 0xFF5B5670 : gold ? 0xFFFFE9AE : 0xFFEDE6DA);
        double position = reels.position(reel, now);
        double blur = Math.clamp((position - reels.position(reel, now - 16)) * 2.2, 0, 1);
        double step = 2.0 * cell / h;
        int middle = (int) Math.round(position);
        double cx = x + w / 2.0;
        double cy = y + h / 2.0;
        g.enableScissor(x, y, x + w, y + h);
        for (int i = middle - 2; i <= middle + 2; i++) {
            double angle = (position - i) * step;
            if (Math.abs(angle) >= Math.PI / 2) {
                continue;
            }
            CaseItem item = reels.cell(reel, i);
            Prize prize = machine.prizes().get(reel);
            boolean result = reels.isResult(reel, i);
            double itemY = cy + Math.sin(angle) * h / 2;
            double squash = Math.cos(angle);
            boolean valuable = machine.valuable().contains(item.id());
            int rgb = item.rarity().color() & 0xFFFFFF;
            // The printed patch the item sits on.
            int half = (int) (cell * 0.5 * squash);
            g.fill(x, (int) itemY - half, x + w, (int) itemY + half, (valuable ? 0x70 : 0x38) << 24
                    | (valuable ? 0xFFB000 : rgb));
            if (reels.isMissed(reel, i)) {
                missX = cx;
                missY = itemY;
                missCell = cell;
            }
            boolean best = result && !machine.lost() && reel == machine.best() && machine.sinceFinished(now) >= 0;
            if (best) {
                Fx.sprite(g, Fx.STAR, cx, itemY, cell * 2.6, cell * 2.6, now % 100_000 / 900.0, 0xFFC040, 1);
            }
            if (plain) {
                drawEssence(g, font, icon(prize), result ? prize.count() : amount(machine.tier(), item.id(), i), cx,
                        itemY, w, cell, squash, blur);
                continue;
            }
            double size = cell * (bookLabel(item.id()).isEmpty() ? 0.98 : 0.76);
            drawIcon(g, result ? icon(prize) : CaseIcons.of(item.id()), cx, itemY, size * (1 - 0.12 * blur),
                    size * squash * (1 + 0.9 * blur));
            if (blur > 0.1) {
                Fx.sprite(g, Fx.STREAK, cx, itemY, cell * 2.4, w * 0.9, Math.PI / 2, rgb, 0.55 * blur);
            }
            if (squash > 0.6 && blur < 0.5) {
                drawLabel(g, font, bookLabel(item.id()), cx, itemY + cell * 0.36 * squash, w - 2, cell);
            }
        }
        if (reels.stopped(reel, now)) {
            // Only the payline counts: what is beside it steps back, a near miss least of all.
            int veil = reels.nearMiss(reel) ? 0x60000000 : 0x90000000;
            g.fill(x, y, x + w, (int) cy - cell / 2 - 3, veil);
            g.fill(x, (int) cy + cell / 2 + 3, x + w, y + h, veil);
        }
        drawDrum(g, x, y, w, h, blur, gold ? 0xFFFFC23A : 0xFF9A9AA8, now);
        g.disableScissor();
    }

    /** An essence with its amount in front of it, or over its lower left corner where a reel is too narrow. */
    private static void drawEssence(GuiGraphicsExtractor g, Font font, ItemStack head, int amount, double cx, double cy,
                                    int w, int cell, double squash, double blur) {
        String label = amount + "x";
        double beside = (w * 0.5 - 2) / font.width("100x");
        boolean fits = beside >= 0.8;
        double size = Math.min(cell * 0.8, fits ? w * 0.5 : w * 0.86);
        drawIcon(g, head, fits ? cx + w * 0.24 : cx, cy, size * (1 - 0.12 * blur), size * squash * (1 + 0.9 * blur));
        double scale = fits ? Math.min(beside, cell / 20.0) : Math.min(Math.max(0.67, cell / 32.0), (w - 2.0) / font.width(label));
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) (cx - w * 0.5 + 1.5), (float) (fits ? cy : cy + size * 0.32 * squash));
        pose.scale((float) scale, (float) (scale * squash));
        g.text(font, label, 0, -4, blur > 0.5 ? 0x90FFFFFF : 0xFFFFFFFF, true);
        pose.popMatrix();
    }

    /** The cylinder's shading, its rims, and light sliding over it while it turns. */
    private static void drawDrum(GuiGraphicsExtractor g, int x, int y, int w, int h, double blur, int rim, long now) {
        if (blur > 0.1) {
            for (int i = 0; i < 4; i++) {
                double at = (now % 100_000 / 90.0 + i * 0.25) % 1.0;
                Fx.sprite(g, Fx.STREAK, x + w / 2.0, y + h * at, w * 1.5, h * 0.12, 0, 0xFFFFFF, 0.35 * blur);
            }
        }
        Fx.sprite(g, Fx.DRUM, x + w / 2.0, y + h / 2.0, w, h, 0, 0xFFFFFF, 1);
        g.fill(x, y, x + 1, y + h, rim);
        g.fill(x + w - 1, y, x + w, y + h, rim);
        g.fillGradient(x, y, x + 1, y + h / 3, 0xC0000000, 0);
        g.fillGradient(x + w - 1, y, x + w, y + h / 3, 0xC0000000, 0);
    }

    /** The winning row: one glowing band across the whole machine, over the frame on both sides. */
    private static void drawPayline(GuiGraphicsExtractor g, int x, int w, int thick, double cy, int height, long won,
                                    boolean spinning, double lost, long now) {
        int color = fade(LINE_COLOR, 0x5A5A62, lost);
        double pulse = 0.75 + (0.25 - 0.25 * lost) * Math.sin(now % 100_000 / (won >= 0 ? 90.0 : spinning ? 60.0 : 260.0));
        double cx = x + w / 2.0;
        int top = (int) Math.round(cy - height / 2.0);
        int bottom = top + height;
        int left = x + 2;
        int right = x + w - 2;
        g.fill(left, top, right, bottom, (int) (0x50 * pulse) << 24 | color);
        for (int edge : new int[]{top, bottom}) {
            Fx.sprite(g, Fx.STREAK, cx, edge, w * 1.12, 16, 0, color, pulse * (1 - lost));
            g.fill(left, edge - 1, right, edge + 1, 0xFF000000 | color);
            Fx.sprite(g, Fx.STREAK, cx, edge, w * 1.05, 4, 0, 0xFFF0C0, pulse * (1 - lost));
        }
        // Pointers on the frame.
        int pointer = 0xFF000000 | fade(0xFFB347, 0x5A5A62, lost);
        int size = Math.max(3, thick * 2 / 3);
        for (int i = 0; i < size; i++) {
            int reach = size - i;
            g.fill(left + i, (int) cy - reach, left + i + 1, (int) cy + reach, pointer);
            g.fill(right - i - 1, (int) cy - reach, right - i, (int) cy + reach, pointer);
        }
        if (won >= 0 && won < 900 && lost == 0) {
            // A flash of light runs along it.
            Fx.sprite(g, Fx.STAR, x + w * (won / 900.0), cy, height * 3, height * 3, 0, 0xFFE0A0, 1);
        }
    }

    private static int fade(int from, int to, double share) {
        int out = 0;
        for (int shift = 0; shift <= 16; shift += 8) {
            int a = from >> shift & 255;
            out |= (int) (a + ((to >> shift & 255) - a) * share) << shift;
        }
        return out;
    }

    public static boolean essence(CaseItem item) {
        return item.id().startsWith("ESSENCE_");
    }

    /** An amount for a passing essence cell. */
    static int amount(String tier, String id, int cell) {
        int[] range = AMOUNTS.get(tier);
        int from = id.equals("ESSENCE_UNDEAD") ? 0 : 2;
        return range[from] + Math.floorMod(cell * 37 + 11, range[from + 1] - range[from] + 1);
    }

    /** What tells one enchanted book from another: "Wisdom 1", "IQ 6"; empty for any other item. */
    private String bookLabel(String id) {
        return bookLabels.computeIfAbsent(id, CaseOpeningView::shortBook);
    }

    static String shortBook(String id) {
        int split = id.indexOf(';');
        if (split < 0 || id.startsWith("ATTRIBUTE_SHARD") || pet(id)) {
            return "";
        }
        String[] words = id.substring(0, split).replaceFirst("^ULTIMATE_", "").split("_");
        StringBuilder label = new StringBuilder();
        for (String word : words) {
            label.append(word.charAt(0));
        }
        if (words.length == 1) {
            label.append(words[0].substring(1, Math.min(6, words[0].length())).toLowerCase(java.util.Locale.ROOT));
        }
        return label + " " + id.substring(split + 1);
    }

    private static void drawLabel(GuiGraphicsExtractor g, Font font, String label, double cx, double cy, int room,
                                  int cell) {
        if (label.isEmpty()) {
            return;
        }
        float scale = Math.min(cell / 48.0f, room / (float) font.width(label));
        if (scale < 0.35f) {
            return;
        }
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) cx, (float) cy);
        pose.scale(scale, scale);
        int half = font.width(label) / 2;
        g.fill(-half - 2, -5, half + 2, 5, 0xB0180C28);
        g.text(font, label, -half, -4, 0xFFFFFFFF, true);
        pose.popMatrix();
    }

    static void drawIcon(GuiGraphicsExtractor g, ItemStack stack, double cx, double cy, double w, double h) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) cx, (float) cy);
        pose.scale((float) (w / 16), (float) (h / 16));
        g.item(stack, -8, -8);
        pose.popMatrix();
    }

    /** A lit cap in a gold socket. {@code pressed} from 0 to 1. */
    private void drawButton(GuiGraphicsExtractor g, Font font, String label, int rgb, double pressed, int mouseX,
                            int mouseY, long now) {
        boolean hovered = inside(mouseX, mouseY, buttonX, buttonY, BUTTON_W, BUTTON_H);
        double pulse = 0.5 + 0.5 * Math.sin(now % 100_000 / 260.0);
        double cx = buttonX + BUTTON_W / 2.0;
        double cy = buttonY + BUTTON_H / 2.0;
        double light = (1 - 0.6 * pressed) * (hovered ? 1 : 0.55 + 0.45 * pulse);
        Fx.sprite(g, Fx.GLOW, cx, cy, BUTTON_W * 2.1, BUTTON_H * 4.6, 0, rgb, light);
        // Socket, the cap's side, the cap.
        Fx.sprite(g, Fx.BUTTON, cx, cy + 1, BUTTON_W + 4, BUTTON_H + 6, 0, 0xFFC247, 1);
        Fx.sprite(g, Fx.BUTTON, cx, cy + 1, BUTTON_W - 2, BUTTON_H, 0, 0x2A1408, 1);
        double lift = 3.5 * (1 - pressed);
        int dark = (rgb >> 17 & 0x7F) << 16 | (rgb >> 9 & 0x7F) << 8 | rgb >> 1 & 0x7F;
        Fx.sprite(g, Fx.BUTTON, cx, cy + 2, BUTTON_W - 6, BUTTON_H - 4, 0, dark, 1);
        Fx.sprite(g, Fx.BUTTON, cx, cy + 1 - lift, BUTTON_W - 6, BUTTON_H - 5, 0, pressed > 0.5 ? dark : rgb, 1);
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) cx, (float) (cy + 1 - lift));
        pose.scale(1.5f, 1.5f);
        g.text(font, label, -font.width(label) / 2, -4, pressed > 0.5 ? 0xFFC0B0A8 : 0xFFFFFFFF, true);
        pose.popMatrix();
        if (pressed == 0) {
            double at = now % 1_800 / 700.0;
            if (at < 1) {
                Fx.sprite(g, Fx.STAR, buttonX + BUTTON_W * (0.1 + 0.8 * at), cy - lift - BUTTON_H * 0.28, 26, 26, at,
                        0xFFFFFF, Math.sin(at * Math.PI));
            }
        }
    }

    /** The small way out: a white X in a white box. */
    private void drawCorner(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        boolean hovered = inside(mouseX, mouseY, cornerX, cornerY, X_SIZE, X_SIZE);
        g.fill(cornerX, cornerY, cornerX + X_SIZE, cornerY + X_SIZE, hovered ? 0x60FFFFFF : 0x90000000);
        outline(g, cornerX, cornerY, X_SIZE, X_SIZE, 0xFFFFFFFF);
        for (int i = 4; i < X_SIZE - 4; i++) {
            g.fill(cornerX + i, cornerY + i, cornerX + i + 1, cornerY + i + 1, 0xFFFFFFFF);
            g.fill(cornerX + i, cornerY + X_SIZE - 1 - i, cornerX + i + 1, cornerY + X_SIZE - i, 0xFFFFFFFF);
        }
    }

    static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static int opaque(Rarity rarity) {
        return 0xFF000000 | rarity.color();
    }

    private static ItemStack icon(Prize prize) {
        return prize.stack() != null ? prize.stack() : CaseIcons.of(prize.item().id());
    }

    /** The one pet in the chests. */
    static boolean pet(String id) {
        return id.startsWith("SPIRIT;");
    }
}
