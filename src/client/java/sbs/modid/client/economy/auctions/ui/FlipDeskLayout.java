/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

/**
 * Where the AH Flip Screen's panels go, from the viewport alone. Wide: chat, flips and figures side
 * by side. Narrow (a small window or a big GUI scale): the chat moves under the flips. Pure.
 *
 * @param nav    the switch between the page's uses: a large centred row of its own, or in a small
 *               window at normal size in the header
 * @param navScale how much larger than normal {@code nav} is drawn
 * @param money  the room for the box with purse and bank, beside {@code nav}; no width where they do not fit
 *               there and share the header's line instead
 * @param action the one button that opens, buys, confirms and collects; it depends on nothing but
 *               the viewport, so it is in the same spot at every step
 */
public record FlipDeskLayout(Rect header, Rect close, Rect nav, int navScale, Rect money, Rect chat, Rect card, Rect action, Rect list,
                             Rect stats, Rect recent) {

    /** A rectangle in GUI pixels. */
    public record Rect(int x, int y, int w, int h) {
        public boolean contains(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }

        public int right() {
            return x + w;
        }

        public int bottom() {
            return y + h;
        }
    }

    /**
     * The selling panel's parts: three rows of inputs, and the inventory as 9 by 4 cells.
     */
    public record Sell(Rect panel, Rect fields, Rect grid, int cell) {
    }

    static final int GAP = 4;
    static final int FIELD_ROW = 17;
    private static final int FIELDS_H = FIELD_ROW * 3;
    private static final int CELL = 18;
    private static final int STACKED_H = FIELDS_H + CELL * 4 + 12;
    static final int HEADER_H = 16;
    static final int PAD = 5;
    private static final int WIDE_FROM = 520;
    /** Room for a ten-digit purse and for both bank figures in their box. */
    private static final int MONEY_MIN_W = 125;
    private static final int ACTION_H = 26;
    private static final int LINE = 10;

    /** @param navW the width of the page switch at normal size */
    public static FlipDeskLayout of(int width, int height, int navW) {
        int left = GAP;
        int innerW = Math.max(3, width - GAP * 2);
        Rect header = new Rect(left, GAP, innerW, HEADER_H);
        Rect close = new Rect(left + innerW - HEADER_H, GAP, HEADER_H, HEADER_H);
        // Below this height the list, the chat or the selling panel would pay for the larger row.
        int scale = height >= 260 && navW * 2 <= innerW ? 2 : 1;
        Rect nav = scale == 1 ? new Rect(close.x() - GAP - navW, GAP, navW, HEADER_H)
                : new Rect((width - navW * scale) / 2, GAP * 2 + HEADER_H, navW * scale, HEADER_H * scale);
        int top = nav.bottom() + GAP;
        int bodyH = Math.max(2, height - top - GAP);
        // Three text lines and the button; on a very low window the button keeps its height longest.
        int cardH = Math.min(bodyH, PAD * 2 + LINE * 4 + 2 + ACTION_H);

        boolean wide = width >= WIDE_FROM;
        int rightW = wide ? innerW * 28 / 100 : innerW * 36 / 100;
        int rightX = left + innerW - rightW;
        int statsH = wide ? Math.max(bodyH * 45 / 100, Math.min(bodyH, cardH)) : bodyH * 55 / 100;
        int moneyX = Math.max(nav.right() + GAP, rightX);
        int moneyW = left + innerW - moneyX;
        Rect money = new Rect(moneyX, nav.y(), scale > 1 && moneyW >= MONEY_MIN_W ? moneyW : 0, nav.h());
        Rect stats = new Rect(rightX, top, rightW, statsH);
        Rect recent = new Rect(rightX, top + statsH + GAP, rightW, Math.max(0, bodyH - statsH - GAP));

        Rect chat;
        int mainX;
        int mainW;
        int mainH;
        if (wide) {
            int chatW = innerW * 29 / 100;
            chat = new Rect(left, top, chatW, bodyH);
            mainX = left + chatW + GAP;
            mainW = rightX - GAP - mainX;
            mainH = bodyH;
        } else {
            mainX = left;
            mainW = rightX - GAP - left;
            int chatH = Math.max(0, (bodyH - cardH - GAP) / 2);
            mainH = bodyH - chatH - GAP;
            chat = new Rect(left, top + mainH + GAP, mainW, chatH);
        }
        Rect card = new Rect(mainX, top, mainW, Math.min(cardH, mainH));
        int actionH = Math.min(ACTION_H, Math.max(0, card.h() - PAD * 2));
        Rect action = new Rect(mainX + PAD, card.bottom() - PAD - actionH, Math.max(0, mainW - PAD * 2), actionH);
        Rect list = new Rect(mainX, card.bottom() + GAP, mainW, Math.max(0, mainH - card.h() - GAP));
        return new FlipDeskLayout(header, close, nav, scale, money, chat, card, action, list, stats, recent);
    }

    /** The height of the chat's channel buttons and of its text field; larger where the messages can spare it. */
    public int chatRowH() {
        return chat.h() >= 200 ? 22 : 14;
    }

    /** The chat's text field, over the block's whole width. */
    public Rect chatField() {
        int h = chatRowH();
        return new Rect(chat.x() + PAD, chat.bottom() - PAD - h, Math.max(0, chat.w() - PAD * 2), h);
    }

    /**
     * The same page while listing an item. With room the selling panel takes the list's place; in a
     * low or narrow window it takes the full width under the card, and chat and figures step aside.
     * The card and its button stay where they are.
     */
    public FlipDeskLayout selling() {
        if (list.w() >= CELL * 9 + PAD * 2 && list.h() >= STACKED_H) {
            return this;
        }
        int top = card.bottom() + GAP;
        Rect none = new Rect(header.x(), top, 0, 0);
        Rect panel = new Rect(header.x(), top, header.w(), Math.max(0, recent.bottom() - top));
        return new FlipDeskLayout(header, close, nav, navScale, money, none, card, action, panel, none,
                new Rect(recent.x(), card.y(), recent.w(), card.h()));
    }

    /** The parts of the selling panel, for a layout from {@link #selling()}. */
    public Sell sell() {
        if (list.h() >= STACKED_H) {
            Rect fields = new Rect(list.x() + PAD, list.y() + 4, list.w() - PAD * 2, FIELDS_H);
            // As wide as the panel, as far as its height allows for four rows.
            int cell = Math.max(CELL, Math.min(fields.w() / 9, (list.bottom() - PAD - fields.bottom() - 4) / 4));
            return new Sell(list, fields, new Rect(fields.x() + (fields.w() - cell * 9) / 2, fields.bottom() + 4,
                    cell * 9, cell * 4), cell);
        }
        int cell = Math.max(16, Math.min(CELL, (list.h() - 4) / 4));
        Rect grid = new Rect(list.right() - PAD - cell * 9, list.y() + 2, cell * 9, cell * 4);
        return new Sell(list, new Rect(list.x() + PAD, list.y() + 4, grid.x() - 6 - list.x() - PAD, FIELDS_H), grid, cell);
    }
}
