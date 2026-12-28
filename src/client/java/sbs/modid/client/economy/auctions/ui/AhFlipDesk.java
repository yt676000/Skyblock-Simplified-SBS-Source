/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.ui;

import sbs.modid.client.core.gui.GuiMouse;
import sbs.modid.client.core.keybind.Keys;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import sbs.modid.client.core.keybind.Glfw;
import sbs.modid.client.core.api.ScreenAccess;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipLedger;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipProfitTracker;
import sbs.modid.client.economy.ahflipprofit.model.AhFlipProfitData;
import sbs.modid.client.economy.auctions.logic.AhFlipClient;
import sbs.modid.client.economy.auctions.logic.AhFlipFeed;
import sbs.modid.client.economy.auctions.logic.FlipDeskChat;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlips;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlips.Prices;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlips.Row;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlips.Tier;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlow;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlow.Step;
import sbs.modid.client.economy.auctions.logic.FlipDeskFlow.View;
import sbs.modid.client.economy.auctions.logic.FlipDeskPurchases;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell.Own;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell.Wish;
import sbs.modid.client.economy.auctions.logic.FlipDeskStats;
import sbs.modid.client.economy.auctions.logic.FlipUpdateClock;
import sbs.modid.client.economy.auctions.logic.MenuSlots;
import sbs.modid.client.economy.auctions.logic.OwnAuctionTimes;
import sbs.modid.client.economy.auctions.logic.OwnAuctions;
import sbs.modid.client.economy.auctions.ui.FlipDeskLayout.Rect;
import sbs.modid.client.economy.localflips.logic.FlipText;
import sbs.modid.client.economy.localflips.logic.LocalFlipFinder;
import sbs.modid.client.helper.storage.StoragePageCard;
import sbs.modid.client.helper.visual.render.ChromaBorder;
import sbs.modid.client.social.chat.logic.SBSChat;
import sbs.modid.client.social.chat.model.ChatTab;
import sbs.modid.client.social.chat.model.SendChannel;
import sbs.modid.client.ui.component.SciFiScrollbar;
import sbs.modid.client.ui.component.SciFiSegmentedSwitch;
import sbs.modid.client.ui.component.SciFiTextField;
import sbs.modid.client.ui.render.MenuFrame;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.helper.scoreboard.TabInfoTracker;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The AH Flip Screen: a full-window page for flipping, with the flips best first, the session's
 * chat, the profit figures and what was bought. It is drawn by {@link AhFlipScreen} while no menu
 * is open, and over the Auction House's own menus while one is, so nothing on it moves between the
 * steps of a purchase. A menu it does not know is left as it is.
 *
 * <p><b>It never invents a click.</b> The action button stands for one thing at a time: one
 * {@code /viewauction} or {@code /ah}, or one left click on the slot {@link FlipDeskFlow} named in
 * the open menu. One press by the player sends at most that one thing; {@link FlipDeskFlow.Gate}
 * drops presses that come before the next menu has settled instead of keeping them. Buy and Confirm
 * are refused when the menu's price is not the price on the card. Selling works the same way: the
 * item, price and time set in {@link FlipDeskSellPanel} are only a wish, and each press takes the
 * menus one step towards it. A row of the player's own auctions is one click on that auction.
 * Every other click on the page stays in the client, because the menu underneath is hidden.
 *
 * <p>Text is measured and joined in {@link #tick} or when the window size changes, not per frame.
 * Client thread only.
 */
public final class AhFlipDesk {

    private static final AhFlipDesk INSTANCE = new AhFlipDesk();

    private static final int LINE = 10;
    private static final int ROW_H = 24;
    /** An item icon and its gap, left of a row's text. */
    private static final int ICON_W = 20;
    private static final String MANAGE = "Manage Auctions";
    private static final int FOOTER_H = 14;
    private static final int RECENT_H = 34;
    private static final int REFRESH_TICKS = 5;
    private static final int CHART_HOURS = 12;
    private static final int MAX_POINTS = 60;
    /** How long an unanswered command keeps the button waiting. */
    private static final long COMMAND_WAIT_MS = 3_000L;
    private static final List<Tier> TIERS = List.of(Tier.values());
    private static final long STATUS_MS = 8_000L;
    private static final int DONE_MAX = 500;
    private static final List<String> CHART_TABS = List.of("Per hour", "Session", "Total");
    /** For panels too narrow for the full words. */
    private static final List<String> CHART_TABS_SHORT = List.of("/h", "Ses", "All");
    private static final String TITLE = "AH Flip Screen";
    private static final String ORIGINAL = "Original menu";
    private static final String COPY_HINT = "Click a price to copy it";
    private static final String USE_HINT = "Click to sell for this price";
    private static final List<String> MODES = List.of("Flips", "Collect", "Sell", "My auctions");
    private static final List<String> MODES_SHORT = List.of("Flips", "Collect", "Sell", "Mine");
    /** How long the chat may take to answer an opened flip. */
    private static final long NOT_FOUND_MS = 10_000L;
    /** A sign belongs to the page only this soon after the press that asked for it. */
    private static final long SIGN_MS = 10_000L;
    /** Cancelling takes two presses, this far apart: the second must not be a double click. */
    private static final long ARM_MIN_MS = 500L;
    private static final long ARM_MAX_MS = 5_000L;
    private static final int RECENT_TOP = 22;

    /** What the page is used for; the order is the header switch's. */
    private enum Mode {
        FLIPS, COLLECT, SELL, AUCTIONS;

        boolean selling() {
            return this == SELL || this == AUCTIONS;
        }
    }

    /** What a press on the action button would do right now. */
    private record Action(String label, boolean enabled, int color) {
    }

    /** A flip, or with {@code row} null one of the player's own auctions in the open menu. */
    private record ListLine(Row row, String own, ItemStack icon, String name, String profit, int profitW, String detail) {
    }

    /** One selling price on the card. */
    private record TierBox(String label, String price, long value) {
    }

    private record RecentLine(ItemStack icon, String name, String paid, long paidValue, String target, long targetValue) {
    }

    private record ChatLine(FormattedCharSequence text) {
    }

    private record Figure(String label, String value, int valueW, int color) {
    }

    private boolean open;
    private int ticks;

    // Data, refreshed in tick()
    private List<Row> rows = List.of();
    private long purse = -1;
    private String selectedId;
    private String openedId;
    private String openedName = "";
    private long openedAt;
    private final Set<String> done = new HashSet<>();
    private final FlipDeskPurchases purchases = new FlipDeskPurchases();
    /** The last purchase, in the header in place of the purse. */
    private String status = "";
    private int statusColor;
    private long statusUntil;
    private Mode mode = Mode.FLIPS;
    private final FlipDeskSellPanel sell = new FlipDeskSellPanel();
    /** The price the last "List for" press sent to the confirm menu. */
    private long listedPrice;
    private long armedAt = Long.MIN_VALUE;
    private int armedContainer = Integer.MIN_VALUE;
    private long sellPressAt = Long.MIN_VALUE;
    private Screen coveredSign;
    private long commandAt = Long.MIN_VALUE;

    // The open menu
    private final FlipDeskFlow.Gate gate = new FlipDeskFlow.Gate();
    private AbstractContainerScreen<?> readScreen;
    private int readContainer = Integer.MIN_VALUE;
    private int readState = -1;
    private View view;
    private int originalFor = Integer.MIN_VALUE;

    // Drawn text, rebuilt on change
    private FlipDeskLayout layout;
    private int layoutW = -1;
    private int layoutH = -1;
    private boolean textStale = true;
    private Row active;
    /** A status, or purse and bank where they have no place of their own; else empty. */
    private String headerText = "";
    /** The card's item by its name, until the open menu or the inventory has the real one. */
    private ItemStack cardIcon = ItemStack.EMPTY;
    private String purseText = "";
    /** When the flips' data was renewed and is due again; empty while unknown. */
    private String updateText = "";
    private String bankText = "";
    private int headerColor = SBSTheme.TEXT;
    private String headerFit = "";
    private int headerWidth = -1;
    private String cardName = "";
    private String cardPrice = "";
    private String cardProfit = "";
    private String cardExtra = "";
    private int cardProfitColor;
    private int cardProfitX;
    private int cardExtraX;
    private List<TierBox> cardTiers = List.of();
    private String empty = "";
    private Action action = new Action("", false, SBSTheme.TEXT_MUTED);
    private List<ListLine> listLines = List.of();
    private List<RecentLine> recentLines = List.of();
    private String recentEmpty = "";
    private List<Figure> figures = List.of();
    private long[] chart = new long[0];
    private int chartTab;
    private List<ChatLine> chatLines = List.of();
    private int chatRevision = -1;
    private int chatTab;
    private SciFiSegmentedSwitch modeSwitch;
    private SciFiSegmentedSwitch chatSwitch;
    private SciFiSegmentedSwitch chartSwitch;
    private SciFiSegmentedSwitch tierSwitch;
    /** Which selling price the bought items show. */
    private int tier;
    private SciFiTextField chatField;
    private String draft = "";

    private int listScroll;
    private int recentScroll;
    /** Lines up from the newest; 0 follows the chat. */
    private int chatScroll;
    private final SciFiScrollbar listBar = new SciFiScrollbar();
    private final SciFiScrollbar recentBar = new SciFiScrollbar();
    private final SciFiScrollbar chatBar = new SciFiScrollbar();

    private ItemStack tooltipStack;
    private List<Component> tooltip = List.of();

    private AhFlipDesk() {
    }

    public static AhFlipDesk getInstance() {
        return INSTANCE;
    }

    // ------------------------------------------------------------------ opening and closing

    /** Opens the page, or closes it when it is up. */
    public void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    public void open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        open = true;
        ticks = 0;
        mode = Mode.FLIPS;
        layout = null;
        coveredSign = null;
        selectedId = null;
        openedId = null;
        commandAt = Long.MIN_VALUE;
        originalFor = Integer.MIN_VALUE;
        view = null;
        refresh();
        if (!(ScreenAccess.current() instanceof AbstractContainerScreen<?>)) {
            mc.setScreenAndShow(new AhFlipScreen());
        }
    }

    /** X or Escape: closes the page and the server's menu under it. */
    public void close() {
        open = false;
        if (chatField != null) {
            chatField.setFocused(false);
        }
        sell.blur();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && ScreenAccess.current() instanceof AbstractContainerScreen<?>) {
            mc.player.closeContainer();
        } else {
            mc.setScreenAndShow(null);
        }
    }

    public boolean isOpen() {
        return open;
    }

    /** The server closed a menu (after a buy, after collecting): the page takes the screen back. */
    public void onServerClosed() {
        if (open && ScreenAccess.current() == null) {
            if (view != null) { // a menu was up; a late close must not forget the flip just asked for
                openedId = null;
                if (mode.selling()) { // a sign or the next menu follows; do not offer /ah in between
                    commandAt = System.currentTimeMillis() - COMMAND_WAIT_MS + 1_000L;
                }
            }
            view = null;
            Minecraft.getInstance().setScreenAndShow(new AhFlipScreen());
            textStale = true;
        }
    }

    /** Whether the page is drawn over this menu right now; its slots are hidden and take no input. */
    public boolean covers(AbstractContainerScreen<?> screen) {
        if (!open || screen == null || screen.getMenu().containerId == originalFor) {
            return false;
        }
        return read(screen).step() != Step.UNKNOWN;
    }

    private View read(AbstractContainerScreen<?> screen) {
        AbstractContainerMenu menu = screen.getMenu();
        if (view == null || screen != readScreen || menu.containerId != readContainer
                || menu.getStateId() != readState) {
            readScreen = screen;
            readContainer = menu.containerId;
            readState = menu.getStateId();
            // Only menus of a purchase started here: one the player opened otherwise stays theirs.
            View before = view;
            view = readMenu(screen, new MenuSlots(menu));
            gate.see(menu.containerId, view, System.currentTimeMillis());
            commandAt = Long.MIN_VALUE;
            textStale |= !view.equals(before);
        }
        return view;
    }

    private View readMenu(AbstractContainerScreen<?> screen, MenuSlots slots) {
        String title = MenuFrame.of(screen).title();
        return switch (mode) {
            case FLIPS -> openedId == null ? View.UNKNOWN : FlipDeskFlow.read(title, slots);
            case COLLECT -> FlipDeskFlow.read(title, slots);
            case SELL -> FlipDeskSell.listing(title, slots, sell.wish(screen));
            case AUCTIONS -> FlipDeskSell.managing(title, slots);
        };
    }

    /** Whether this sign is one the page asked for by a press; the page then stays drawn over it. */
    public boolean coversSign(AbstractSignEditScreen screen) {
        if (!open || mode != Mode.SELL) {
            return false;
        }
        if (screen != coveredSign && System.currentTimeMillis() - sellPressAt < SIGN_MS
                && FlipDeskSell.sign(((FlipDeskSign) screen).sbs$signLines()) != null) {
            coveredSign = screen;
        }
        return screen == coveredSign;
    }

    private AbstractSignEditScreen sign() {
        return ScreenAccess.current() instanceof AbstractSignEditScreen s && coversSign(s) ? s : null;
    }

    /** The covered sign as a step: the press sends it with the value set on the page. */
    private View readSign(AbstractSignEditScreen screen) {
        boolean price = FlipDeskSell.sign(((FlipDeskSign) screen).sbs$signLines()) == FlipDeskSell.Sign.PRICE;
        Wish wish = sell.wish(null);
        long value = price ? wish.price() : wish.hours();
        View now = value <= 0 ? new View(Step.SELL_BLOCKED, -1, "", -1, price ? "Enter a price" : "Enter the hours")
                : new View(Step.SELL, -1, "", value, "Confirm " + (price ? "price " + NumberDisplay.format(value)
                        : value + " hours"));
        gate.see(-1 - (System.identityHashCode(screen) >>> 1), now, System.currentTimeMillis());
        return now;
    }

    /** The server's own slots of a menu, without the player inventory behind them. */

    // ------------------------------------------------------------------ data

    /** Client tick; next to nothing while the page is closed. */
    public void tick() {
        settle(purchases.expired(System.currentTimeMillis()));
        if (!open) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Screen screen = ScreenAccess.current();
        if (mc.player == null || !(screen instanceof AhFlipScreen)
                && !(screen instanceof AbstractContainerScreen<?>) && sign() == null) {
            open = false; // the player left it, or the world changed
            view = null;
            readScreen = null;
            coveredSign = null;
            return;
        }
        if (mode == Mode.FLIPS && openedId != null && view != null && view.step() == Step.BLOCKED
                && view.note().startsWith("Sold") && !done.contains(openedId)) {
            gone(openedId); // the card stays until the player moves on
        }
        if (screen instanceof AbstractContainerScreen<?> container && container == readScreen) {
            readState = Integer.MIN_VALUE; // slots can change without a new state id; read again on the next look
        }
        if (ticks-- <= 0) {
            ticks = REFRESH_TICKS - 1;
            refresh();
            textStale = true;
        }
    }

    private void refresh() {
        purse = FlipDeskFlips.purse();
        rows = FlipDeskFlips.collect(purse, done, System.currentTimeMillis());
    }

    /** The card's flip: the opened or picked one while it exists, else the best. */
    private Row pickActive() {
        String wanted = selectedId;
        if (wanted != null) {
            for (Row row : rows) {
                if (row.id().equals(wanted)) {
                    return row;
                }
            }
            // Gone from the list while its menu is open: keep the card, the price check needs it.
            if (active != null && active.id().equals(wanted) && container() != null) {
                return active;
            }
            selectedId = null;
        }
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static AbstractContainerScreen<?> container() {
        return ScreenAccess.current() instanceof AbstractContainerScreen<?> c ? c : null;
    }

    private View currentView() {
        AbstractContainerScreen<?> container = container();
        if (container != null) {
            return read(container);
        }
        AbstractSignEditScreen sign = sign();
        return sign == null ? null : readSign(sign);
    }

    // ------------------------------------------------------------------ text

    private void layoutFor(int w, int h) {
        if (layout != null && w == layoutW && h == layoutH) {
            return;
        }
        layoutW = w;
        layoutH = h;
        List<String> modes = SciFiSegmentedSwitch.widthFor(MODES) <= w / 2 ? MODES : MODES_SHORT;
        layout = FlipDeskLayout.of(w, h, SciFiSegmentedSwitch.widthFor(modes));
        // At the origin and at normal size; drawing and clicks are moved and scaled to layout.nav().
        modeSwitch = new SciFiSegmentedSwitch(0, 0, layout.nav().h() / layout.navScale(), modes,
                () -> mode.ordinal(), this::pickMode);
        if (mode == Mode.SELL) {
            layout = layout.selling();
            sell.layout(layout.sell());
        }
        Rect chat = layout.chat();
        List<String> names = new ArrayList<>();
        for (ChatTab tab : FlipDeskChat.TABS) {
            names.add(tab.label());
        }
        int room = chat.w() - FlipDeskLayout.PAD * 2;
        if (SciFiSegmentedSwitch.widthFor(names) > room) {
            names.set(1, "Pub");
        }
        if (SciFiSegmentedSwitch.widthFor(names) > room) {
            names.replaceAll(name -> name.substring(0, 1)); // All Public Guild Co-op Party: all distinct
            names.set(4, "Pa");
            names.set(1, "Pu");
        }
        chatSwitch = new SciFiSegmentedSwitch(chat.x() + FlipDeskLayout.PAD, chat.y() + FlipDeskLayout.PAD, room,
                layout.chatRowH(), names, () -> chatTab, this::pickChatTab);
        boolean focused = chatField != null && chatField.isFocused();
        Rect field = layout.chatField();
        chatField = SciFiTextField.forRow(field.x(), field.y(), field.w(), field.h(), "Chat", "Write a message", 240, () -> draft, text -> draft = text);
        chatField.setFocused(focused);
        hintChannel();
        Rect stats = layout.stats();
        int statsRoom = stats.w() - FlipDeskLayout.PAD * 2;
        chartSwitch = new SciFiSegmentedSwitch(stats.x() + FlipDeskLayout.PAD, stats.y() + FlipDeskLayout.PAD, 14,
                SciFiSegmentedSwitch.widthFor(CHART_TABS) <= statsRoom ? CHART_TABS : CHART_TABS_SHORT,
                () -> chartTab, index -> {
                    chartTab = index;
                    textStale = true;
                });
        Rect recent = layout.recent();
        int recentRoom = recent.w() - FlipDeskLayout.PAD * 2;
        List<String> tierNames = new ArrayList<>();
        for (Tier each : TIERS) {
            tierNames.add(each.label());
        }
        if (SciFiSegmentedSwitch.widthFor(tierNames) > recentRoom) {
            tierNames.replaceAll(name -> name.substring(0, 1));
        }
        tierSwitch = new SciFiSegmentedSwitch(recent.x() + FlipDeskLayout.PAD, recent.y() + FlipDeskLayout.PAD, 14,
                tierNames, () -> tier, index -> {
                    tier = index;
                    textStale = true;
                });
        chatRevision = -1;
        textStale = true;
    }

    /** Another use of the page. The open menu belongs to the old one, so it is closed. */
    private void pickMode(int index) {
        Mode to = Mode.values()[index];
        if (to == mode || sign() != null) { // a sign has to be answered first
            return;
        }
        mode = to;
        sell.blur();
        listScroll = 0;
        layout = null;
        textStale = true;
        leaveMenu(container());
        LocalPlayer player = Minecraft.getInstance().player;
        long now = System.currentTimeMillis();
        if (to == Mode.AUCTIONS && player != null && !commandWaiting(now)) {
            openNext(player, now); // this click's one command: the first step to a fresh list
        }
    }

    private void pickChatTab(int index) {
        chatTab = index;
        chatScroll = 0;
        chatRevision = -1;
        textStale = true;
        hintChannel();
    }

    /** The command the shown tab puts in front of a typed line. */
    private String channelCommand() {
        String command = SendChannel.from(FlipDeskChat.TABS.get(chatTab)).command();
        // Named even for public chat: a bare line goes wherever the player last pointed /chat.
        return command == null ? "ac" : command;
    }

    private void hintChannel() {
        chatField.setHint(Component.literal("/" + channelCommand()));
    }

    private void buildText() {
        if (!textStale) {
            return;
        }
        textStale = false;
        Font font = Minecraft.getInstance().font;
        long now = System.currentTimeMillis();
        active = pickActive();
        View menu = currentView();
        boolean showStatus = now < statusUntil;
        headerColor = showStatus ? statusColor : SBSTheme.TEXT;
        purseText = purse < 0 ? "Purse: ?" : "Purse: " + NumberDisplay.format(purse);
        String bank = TabInfoTracker.getInstance().value(TabInfoTracker.Row.BANK);
        bankText = bank == null ? "" : "Bank: " + bank;
        Rect money = layout.money();
        headerText = showStatus ? status : money.w() > 0 ? "" : bankText.isEmpty() ? purseText : purseText + "  " + bankText;
        if (money.w() > 0) {
            purseText = fit(font, purseText, money.w() - FlipDeskLayout.PAD * 2);
            bankText = fit(font, bankText, money.w() - FlipDeskLayout.PAD * 2);
        }
        headerWidth = -1;
        buildCard(font, menu);
        action = decide(menu, now);
        int updateRoom = layout.list().w() - FlipDeskLayout.PAD * 2;
        updateText = FlipDeskFlips.anySource() ? FlipUpdateClock.line(now, false) : "";
        if (font.width(updateText) > updateRoom) {
            updateText = fit(font, FlipUpdateClock.line(now, true), updateRoom);
        }
        buildList(font);
        buildStats(font, now);
        buildRecent(font);
        buildChat(font);
    }

    private void buildCard(Font font, View menu) {
        int room = layout.card().w() - FlipDeskLayout.PAD * 2 - 20;
        cardName = "";
        cardPrice = "";
        cardProfit = "";
        cardExtra = "";
        cardTiers = List.of();
        cardIcon = ItemStack.EMPTY;
        empty = "";
        String menuItem = menu == null ? "" : menu.item();
        if (mode.selling()) {
            buildSellCard(font, menuItem, room);
            return;
        }
        if (mode == Mode.COLLECT || menu != null && isCollecting(menu.step())) {
            cardName = fit(font, menuItem.isEmpty() ? "Collect bought items" : menuItem, room);
            cardPrice = fit(font, "From the Auction House into your inventory", room);
            return;
        }
        if (active == null) {
            empty = fit(font, FlipDeskFlips.anySource() ? "No flips right now"
                    : "Turn on AH Flip Alerts or the Flip Finder", room + 20);
            return;
        }
        cardName = fit(font, menuItem.isEmpty() ? active.name() : menuItem, room);
        cardIcon = FlipDeskIcons.of(active.name());
        cardPrice = fit(font, FlipText.coins(active.price()), room);
        cardProfitX = font.width(cardPrice) + 6;
        cardProfit = fit(font, "+" + FlipText.coins(active.profit()), room - cardProfitX);
        cardProfitColor = SBSTheme.TOGGLE_ON;
        cardExtraX = cardProfitX + font.width(cardProfit) + 6;
        cardExtra = fit(font, !active.affordable() ? "Not enough coins"
                : active.safety() >= 0 ? active.safety() + " % sure" : "", room - cardExtraX);
        buildTiers(font, active.sell());
    }

    /** What is being listed: its price against what it cost, and the fee once the menu names it. */
    private void buildSellCard(Font font, String menuItem, int room) {
        if (mode == Mode.AUCTIONS) {
            cardName = fit(font, menuItem.isEmpty() ? "My auctions" : menuItem, room);
            long readAt = OwnAuctions.getInstance().readAt();
            AbstractContainerScreen<?> menu = container();
            boolean current = menu != null && MenuFrame.of(menu).title().trim().equals(MANAGE);
            cardPrice = fit(font, current || readAt <= 0 ? "Click an auction in the list to open it"
                    : "Updated " + FlipText.ago((System.currentTimeMillis() - readAt) / 1000) + " ago", room);
            return;
        }
        sell.markBought(container(), name -> lotOf(name) != null);
        boolean changed = sell.itemIs(menuItem);
        AhFlipProfitData.Lot lot = lotOf(sell.item());
        Prices prices = lot == null ? null : purchases.pricesFor(lot);
        if (changed && prices != null) {
            sell.setPrice(prices.of(TIERS.get(tier)));
        }
        cardIcon = sell.item().isEmpty() ? ItemStack.EMPTY : FlipDeskIcons.of(sell.item());
        cardName = fit(font, sell.item().isEmpty() ? "Pick an item to sell" : sell.item(), room);
        long price = sell.price();
        cardPrice = fit(font, price > 0 ? NumberDisplay.format(price) + " coins" : "No price yet", room);
        cardProfitX = font.width(cardPrice) + 6;
        if (price > 0 && lot != null) {
            cardProfit = fit(font, signed(price - lot.cost), room - cardProfitX);
            cardProfitColor = price >= lot.cost ? SBSTheme.TOGGLE_ON : SBSTheme.WARN;
        }
        cardExtraX = cardProfitX + font.width(cardProfit) + 6;
        AbstractContainerScreen<?> container = container();
        long fee = container != null && MenuFrame.of(container).title().trim().equals("Create BIN Auction")
                ? FlipDeskSell.createFee(new MenuSlots(container.getMenu())) : -1;
        cardExtra = fee < 0 ? "" : fit(font, "Fee " + FlipText.coins(fee), room - cardExtraX);
        if (prices != null) {
            buildTiers(font, prices);
        }
    }

    /** The newest held purchase of this name, or null. */
    private static AhFlipProfitData.Lot lotOf(String name) {
        String key = AhFlipChat.key(name);
        List<AhFlipProfitData.Lot> lots = AhFlipProfitTracker.getInstance().ledger().data().open;
        for (int i = lots.size() - 1; i >= 0 && !key.isEmpty(); i--) {
            if (AhFlipChat.key(lots.get(i).name).equals(key)) {
                return lots.get(i);
            }
        }
        return null;
    }

    private void buildTiers(Font font, Prices prices) {
        List<TierBox> tiers = new ArrayList<>(TIERS.size());
        for (Tier each : TIERS) {
            long value = prices.of(each);
            double hours = prices.hours(each);
            String label = each.label() + (value > 0 && !Double.isNaN(hours) ? " " + FlipText.hours(hours) : "");
            if (font.width(label) > tierWidth() - 4) {
                label = each.label(); // the name matters more than the time when both do not fit
            }
            tiers.add(new TierBox(fit(font, label, tierWidth() - 4),
                    value > 0 ? fit(font, FlipText.coins(value), tierWidth() - 4) : "-", value));
        }
        cardTiers = tiers;
    }

    private int tierWidth() {
        return (layout.card().w() - FlipDeskLayout.PAD * 2) / TIERS.size();
    }

    private int tierTop() {
        return layout.card().y() + FlipDeskLayout.PAD + LINE * 2;
    }

    /** The selling price on the card under the cursor, or -1. */
    private int tierAt(double mx, double my) {
        int x = layout.card().x() + FlipDeskLayout.PAD;
        if (cardTiers.isEmpty() || mx < x || my < tierTop() || my >= tierTop() + LINE * 2) {
            return -1;
        }
        int index = ((int) mx - x) / tierWidth();
        return index < cardTiers.size() && cardTiers.get(index).value() > 0 ? index : -1;
    }

    private static boolean isCollecting(Step step) {
        return step == Step.PURCHASES || step == Step.BOUGHT_ITEM || step == Step.COLLECT;
    }

    /** What the action button says and whether it works. The press itself asks this again. */
    private Action decide(View menu, long now) {
        int go = SBSTheme.TOGGLE_ON;
        int off = SBSTheme.TEXT_MUTED;
        if (menu == null || menu.step() == Step.UNKNOWN) {
            if (commandWaiting(now)) {
                return new Action("Opening...", false, off);
            }
            if (mode != Mode.FLIPS) {
                return new Action("Open Auction House", true, SBSTheme.ACCENT);
            }
            return active == null ? new Action("Open", false, off) : new Action("Open", true, SBSTheme.ACCENT);
        }
        boolean ready = gate.mayPress(now);
        return switch (menu.step()) {
            case BUY, CONFIRM -> {
                String problem = priceProblem(menu);
                if (problem != null) {
                    yield new Action(problem, false, SBSTheme.WARN);
                }
                yield new Action((menu.step() == Step.BUY ? "Buy  " : "Confirm  ") + FlipText.coins(menu.cost()),
                        ready, menu.step() == Step.BUY ? go : SBSTheme.BAZAAR_MATCHED_FRAME);
            }
            case PURCHASES -> new Action("Open bought items", ready, SBSTheme.ACCENT);
            case BOUGHT_ITEM -> new Action("Open item", ready, SBSTheme.ACCENT);
            case COLLECT -> new Action("Collect", ready, go);
            case TOO_EARLY -> new Action(menu.note(), false, SBSTheme.BAZAAR_MATCHED_FRAME);
            case BLOCKED -> new Action(menu.note() + (backOnly() ? "" : " - next flip"), ready, SBSTheme.WARN);
            case SELL -> new Action(fitAction(menu.note()), ready, SBSTheme.ACCENT);
            case SELL_CONFIRM -> new Action(fitAction((listedPrice > 0 ? "Confirm " + NumberDisplay.format(listedPrice)
                    + ", fee " : "Confirm, fee ") + FlipText.coins(menu.cost())), ready, SBSTheme.BAZAAR_MATCHED_FRAME);
            case CANCEL -> armed(now) ? new Action("Press again to cancel it", now - armedAt >= ARM_MIN_MS && ready,
                    SBSTheme.WARN) : new Action(menu.note(), ready, SBSTheme.WARN);
            case SELL_BLOCKED -> new Action(fitAction(menu.note()), false, off);
            default -> new Action("Loading...", false, off);
        };
    }

    private boolean armed(long now) {
        return armedAt != Long.MIN_VALUE && now - armedAt < ARM_MAX_MS && armedContainer == readContainer;
    }

    private String fitAction(String label) {
        return fit(Minecraft.getInstance().font, label, layout.action().w() - 6);
    }

    /** A blocked menu that is not the opened flip: leaving it skips no flip. */
    private boolean backOnly() {
        return mode != Mode.FLIPS || openedId == null;
    }

    /** Why this menu must not be bought from, or null. The card and the menu have to agree. */
    private String priceProblem(View menu) {
        if (active == null || openedId == null || !openedId.equals(active.id())) {
            return "Not the flip on the card";
        }
        if (menu.cost() < 0) {
            return "Price not readable";
        }
        return menu.cost() == active.price() ? null : "Price changed: " + FlipText.coins(menu.cost());
    }

    private boolean commandWaiting(long now) {
        return commandAt != Long.MIN_VALUE && now - commandAt < COMMAND_WAIT_MS;
    }

    private void buildList(Font font) {
        int room = layout.list().w() - FlipDeskLayout.PAD * 2 - SciFiScrollbar.WIDTH - 4 - ICON_W;
        if (mode.selling()) {
            listLines = ownLines(font, room);
            return;
        }
        List<ListLine> lines = new ArrayList<>(rows.size());
        for (Row row : rows) {
            String profit = "+" + FlipText.coins(row.profit());
            int profitW = font.width(profit);
            String detail = FlipText.coins(row.price())
                    + (row.sell().fast() > 0 ? " -> " + FlipText.coins(row.sell().fast()) : "")
                    + (row.safety() >= 0 ? "  " + row.safety() + " %" : "")
                    + (row.affordable() ? "" : "  not enough coins");
            lines.add(new ListLine(row, null, FlipDeskIcons.of(row.name()), fit(font, row.name(), room - profitW - 6), profit, profitW,
                    fit(font, detail, room)));
        }
        listLines = lines;
    }

    /** The player's auctions as last read, whether or not their menu is open right now. */
    private List<ListLine> ownLines(Font font, int room) {
        if (mode != Mode.AUCTIONS) {
            return List.of();
        }
        List<ListLine> lines = new ArrayList<>();
        AbstractContainerScreen<?> container = container();
        String title = container == null ? "" : MenuFrame.of(container).title();
        if (container != null && !title.trim().equals(MANAGE)) {
            for (Own own : FlipDeskSell.rows(title, new MenuSlots(container.getMenu()))) {
                lines.add(new ListLine(null, own.name(), ItemStack.EMPTY, fit(font, own.name(), room), "", 0,
                        fit(font, own.detail(), room)));
            }
        }
        long now = System.currentTimeMillis();
        for (OwnAuctionTimes.Item item : OwnAuctions.getInstance().items()) {
            ItemStack icon = OwnAuctions.getInstance().stack(item);
            String time = OwnAuctionTimes.text(item, now);
            lines.add(new ListLine(null, item.name, icon.isEmpty() ? FlipDeskIcons.of(item.name) : icon,
                    fit(font, item.name, room), "", 0,
                    fit(font, time.isEmpty() ? item.detail : item.detail + "  " + time, room)));
        }
        return lines;
    }

    private void buildStats(Font font, long now) {
        AhFlipLedger ledger = AhFlipProfitTracker.getInstance().ledger();
        AhFlipLedger.Session session = ledger.session();
        AhFlipProfitData data = ledger.data();
        long perHour = FlipDeskStats.perHour(session.profit(), ledger.sessionStart(), now);
        List<Figure> out = new ArrayList<>();
        out.add(figure(font, "Per hour", perHour == Long.MIN_VALUE ? "-" : signed(perHour), perHour));
        out.add(figure(font, "Session (" + session.flips() + ")", signed(session.profit()), session.profit()));
        out.add(figure(font, "Total (" + data.allTimeFlips + ")", signed(data.allTimeProfit), data.allTimeProfit));
        out.add(figure(font, "Held (" + data.open.size() + ")", FlipText.coins(ledger.heldCost()), 0));
        figures = out;
        chart = switch (chartTab) {
            case 0 -> FlipDeskStats.hourly(data.flips, now, CHART_HOURS);
            case 1 -> FlipDeskStats.running(data.flips, ledger.sessionStart(), 0, MAX_POINTS);
            default -> FlipDeskStats.running(data.flips, Long.MIN_VALUE,
                    data.allTimeProfit - FlipDeskStats.sum(data.flips), MAX_POINTS);
        };
    }

    private Figure figure(Font font, String label, String value, long sign) {
        int room = layout.stats().w() - FlipDeskLayout.PAD * 2;
        int valueW = font.width(value);
        int color = sign == 0 || sign == Long.MIN_VALUE ? SBSTheme.TEXT : sign > 0 ? SBSTheme.TOGGLE_ON : SBSTheme.WARN;
        return new Figure(fit(font, label, room - valueW - 4), value, valueW, color);
    }

    private static String signed(long value) {
        return (value > 0 ? "+" : "") + FlipText.coins(value);
    }

    private void buildRecent(Font font) {
        int room = layout.recent().w() - FlipDeskLayout.PAD * 2 - SciFiScrollbar.WIDTH - 4 - ICON_W;
        recentEmpty = fit(font, ConfigManager.getInstance().get().ahFlipProfit.enabled
                ? "Nothing bought yet" : "Turn on AH Flip Profit", room);
        List<AhFlipProfitData.Lot> lots = AhFlipProfitTracker.getInstance().ledger().data().open;
        List<RecentLine> lines = new ArrayList<>(lots.size());
        for (int i = lots.size() - 1; i >= 0; i--) {
            AhFlipProfitData.Lot lot = lots.get(i);
            Prices sell = purchases.pricesFor(lot);
            long target = sell == null ? -1 : sell.of(TIERS.get(tier));
            lines.add(new RecentLine(FlipDeskIcons.of(lot.name), fit(font, lot.count > 1 ? lot.count + "x " + lot.name : lot.name, room),
                    fit(font, "Paid " + NumberDisplay.format(lot.cost), room), lot.cost,
                    target > 0 ? fit(font, "Sell " + NumberDisplay.format(target), room)
                            : sell == null ? "" : fit(font, "No " + TIERS.get(tier).label().toLowerCase(Locale.ROOT)
                                    + " price", room), target));
        }
        recentLines = lines;
    }

    private void buildChat(Font font) {
        FlipDeskChat chat = FlipDeskChat.getInstance();
        if (chat.revision() == chatRevision) {
            return;
        }
        int before = chatLines.size();
        boolean sameView = chatRevision >= 0;
        chatRevision = chat.revision();
        int room = Math.max(10, layout.chat().w() - FlipDeskLayout.PAD * 2 - SciFiScrollbar.WIDTH - 4);
        List<ChatLine> lines = new ArrayList<>();
        for (FlipDeskChat.Entry entry : chat.on(FlipDeskChat.TABS.get(chatTab))) {
            for (FormattedCharSequence line : font.split(entry.content(), room)) {
                lines.add(new ChatLine(line));
            }
        }
        chatLines = lines;
        if (sameView && chatScroll > 0) {
            chatScroll = Math.max(0, chatScroll + lines.size() - before); // stay on what is being read
        }
    }

    private static String fit(Font font, String text, int width) {
        if (width <= 0) {
            return "";
        }
        if (font.width(text) <= width) {
            return text;
        }
        int dots = font.width("...");
        return width <= dots ? "" : font.plainSubstrByWidth(text, width - dots) + "...";
    }

    // ------------------------------------------------------------------ render

    /** Draws the page; {@code screen} is the menu it covers, or null on its own screen. */
    public void render(AbstractContainerScreen<?> screen, GuiGraphicsExtractor g, int mouseX, int mouseY) {
        layoutFor(g.guiWidth(), g.guiHeight());
        if (screen != null) {
            read(screen);
        }
        buildText();
        // The button wakes up between two ticks as well, or its short wait would feel longer.
        action = action.enabled() ? action : decide(currentView(), System.currentTimeMillis());
        Font font = Minecraft.getInstance().font;
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), SBSTheme.PANEL_BASE | 0xFF000000);
        drawHeader(g, font, screen != null, mouseX, mouseY);
        drawChat(g, font, mouseX, mouseY);
        drawCard(g, font, screen, mouseX, mouseY);
        if (mode == Mode.SELL) {
            panel(g, layout.list());
            sell.draw(g, font, screen, mouseX, mouseY);
        } else {
            drawList(g, font, mouseX, mouseY);
        }
        drawStats(g, font, mouseX, mouseY);
        drawRecent(g, font, mouseX, mouseY);
        drawTooltip(g, font, screen, mouseX, mouseY);
    }

    private static void panel(GuiGraphicsExtractor g, Rect r) {
        SciFiRender.roundedRectWithBorder(g, r.x(), r.y(), r.w(), r.h(), SBSTheme.PANEL_CORNER,
                SBSTheme.CARD_BG, SBSTheme.CARD_BORDER);
    }

    private static void button(GuiGraphicsExtractor g, Font font, Rect r, String label, int color, boolean enabled,
                               boolean hover) {
        SciFiRender.roundedRectWithBorder(g, r.x(), r.y(), r.w(), r.h(), SBSTheme.CORNER_RADIUS,
                !enabled ? SBSTheme.CARD_BG_DISABLED : hover ? SBSTheme.CARD_BG_HOVER : SBSTheme.SEARCH_FILL,
                enabled ? color : SBSTheme.CARD_BORDER);
        g.centeredText(font, label, r.x() + r.w() / 2, r.y() + (r.h() - font.lineHeight) / 2 + 1, color);
    }

    /** Where the header's own space ends: at the page switch when that is in the header, else at the X. */
    private int headerRight() {
        return layout.navScale() == 1 ? layout.nav().x() : layout.close().x();
    }

    private void drawNav(GuiGraphicsExtractor g, int mx, int my) {
        Rect nav = layout.nav();
        int scale = layout.navScale();
        g.pose().pushMatrix();
        g.pose().translate(nav.x(), nav.y());
        g.pose().scale(scale, scale);
        GuiMouse.draw(modeSwitch, g, Math.floorDiv(mx - nav.x(), scale), Math.floorDiv(my - nav.y(), scale));
        g.pose().popMatrix();
    }

    private boolean clickNav(MouseButtonEvent event, boolean doubled) {
        return modeSwitch.mouseClicked(scaled(event, layout.nav(), layout.navScale()), doubled);
    }

    /** The field's text is only one line high; a click anywhere in its box counts as on that line. */
    private MouseButtonEvent clickInField(MouseButtonEvent event) {
        return new MouseButtonEvent(event.x(), chatField.getY() + chatField.getHeight() / 2.0, event.buttonInfo());
    }

    /** The click as a widget sees it that sits at the origin and is drawn enlarged at {@code at}. */
    private static MouseButtonEvent scaled(MouseButtonEvent event, Rect at, int scale) {
        return new MouseButtonEvent((event.x() - at.x()) / scale, (event.y() - at.y()) / scale, event.buttonInfo());
    }

    private Rect originalButton() {
        int w = Minecraft.getInstance().font.width(ORIGINAL) + 10;
        return new Rect(headerRight() - FlipDeskLayout.GAP - w, layout.close().y(), w, layout.close().h());
    }

    private void drawHeader(GuiGraphicsExtractor g, Font font, boolean overMenu, int mx, int my) {
        Rect h = layout.header();
        int y = h.y() + (h.h() - font.lineHeight) / 2 + 1;
        int right = overMenu ? originalButton().x() : headerRight();
        int x = h.x() + 2;
        Rect money = layout.money();
        int titleScale = money.w() > 0 ? 2 : 1;
        int titleW = font.width(TITLE) * titleScale;
        // A status that does not fit beside the title takes its place for the seconds it shows.
        if (x + titleW < right && (titleScale == 1 || x + titleW + 14 + font.width(headerText) <= right)) {
            g.pose().pushMatrix();
            g.pose().translate(x, titleScale == 1 ? y : h.y() + 1);
            g.pose().scale(titleScale, titleScale);
            g.text(font, TITLE, 0, 0, SBSTheme.ACCENT, false);
            g.pose().popMatrix();
            x += titleW + 10;
        }
        if (money.w() > 0) {
            // Only as wide as its longer line, flush with the page's right edge.
            int w = Math.max(font.width(purseText), font.width(bankText)) + FlipDeskLayout.PAD * 2;
            Rect box = new Rect(money.right() - w, money.y(), w, money.h());
            panel(g, box);
            int lines = bankText.isEmpty() ? 1 : 2;
            int textY = box.y() + (box.h() - LINE * lines) / 2 + 1;
            g.text(font, purseText, box.x() + FlipDeskLayout.PAD, textY, SBSTheme.TEXT, false);
            g.text(font, bankText, box.x() + FlipDeskLayout.PAD, textY + LINE, SBSTheme.TEXT, false);
        }
        g.text(font, headerWidth == right - x ? headerFit : fitHeader(font, right - x), x, y, headerColor, false);
        drawNav(g, mx, my);
        if (overMenu) {
            Rect original = originalButton();
            button(g, font, original, ORIGINAL, SBSTheme.TEXT_MUTED, true, original.contains(mx, my));
        }
        Rect close = layout.close();
        button(g, font, close, "X", SBSTheme.WARN, true, close.contains(mx, my));
    }

    private String fitHeader(Font font, int room) {
        headerWidth = room;
        headerFit = fit(font, headerText, room - 4);
        return headerFit;
    }

    private void drawCard(GuiGraphicsExtractor g, Font font, AbstractContainerScreen<?> screen, int mx, int my) {
        Rect c = layout.card();
        panel(g, c);
        int x = c.x() + FlipDeskLayout.PAD;
        int y = c.y() + FlipDeskLayout.PAD;
        if (!empty.isEmpty()) {
            g.text(font, empty, x, y, SBSTheme.TEXT_MUTED, false);
        } else {
            ItemStack stack = shownItem(screen);
            if (stack.isEmpty()) {
                stack = cardIcon;
            }
            if (!stack.isEmpty()) {
                StoragePageCard.drawRarity(g, stack, x, y);
                g.item(stack, x, y);
            }
            int tx = x + 20;
            g.text(font, cardName, tx, y, SBSTheme.TEXT, false);
            g.text(font, cardPrice, tx, y + LINE, SBSTheme.TEXT_MUTED, false);
            g.text(font, cardProfit, tx + cardProfitX, y + LINE, cardProfitColor, false);
            g.text(font, cardExtra, tx + cardExtraX, y + LINE,
                    mode == Mode.FLIPS && active != null && !active.affordable() ? SBSTheme.WARN : SBSTheme.TEXT_MUTED, false);
            int hover = tierAt(mx, my);
            for (int i = 0; i < cardTiers.size(); i++) {
                TierBox each = cardTiers.get(i);
                int bx = x + i * tierWidth();
                g.text(font, each.label(), bx, tierTop() + 1, SBSTheme.TEXT_MUTED, false);
                g.text(font, each.price(), bx, tierTop() + 1 + LINE, hover == i ? SBSTheme.ACCENT
                        : each.value() > 0 ? SBSTheme.TEXT : SBSTheme.TEXT_MUTED, false);
            }
        }
        Rect a = layout.action();
        button(g, font, a, action.label(), action.color(), action.enabled(), a.contains(mx, my));
        if (active != null && mode == Mode.FLIPS && !rows.isEmpty() && rows.get(0) == active) {
            ChromaBorder.drawInside(g, c.x(), c.y(), c.w(), c.h());
        }
    }

    /** The item the open auction shows, or an empty stack. */
    private ItemStack shownItem(AbstractContainerScreen<?> screen) {
        if (mode == Mode.SELL && !sell.pickedStack().isEmpty()) {
            return sell.pickedStack();
        }
        if (screen == null || view == null || screen.getMenu().slots.size() <= 13) {
            return ItemStack.EMPTY;
        }
        return switch (view.step()) {
            case BUY, COLLECT, BLOCKED, TOO_EARLY -> view.item().isEmpty() ? ItemStack.EMPTY : screen.getMenu().getSlot(13).getItem();
            case SELL, SELL_BLOCKED, CANCEL -> view.item().isEmpty() ? ItemStack.EMPTY : screen.getMenu().getSlot(13).getItem();
            case CONFIRM -> screen.getMenu().getSlot(13).getItem();
            case BOUGHT_ITEM -> screen.getMenu().getSlot(view.slot()).getItem();
            default -> ItemStack.EMPTY;
        };
    }

    /** Whether the line about the next update is under the flips: not where it would cost the second row. */
    private boolean listFooter() {
        return mode == Mode.FLIPS && !updateText.isEmpty() && layout.list().h() >= 6 + ROW_H * 2 + FOOTER_H;
    }

    private int listRows() {
        return Math.max(1, (layout.list().h() - 6 - (listFooter() ? FOOTER_H : 0)) / ROW_H);
    }

    private void drawList(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Rect r = layout.list();
        if (r.h() < ROW_H) {
            return;
        }
        panel(g, r);
        int top = r.y() + 3;
        int height = r.h() - 6 - (listFooter() ? FOOTER_H : 0);
        int visible = listRows();
        listBar.set(r.right() - SciFiScrollbar.WIDTH - 3, top, height, listLines.size(), visible);
        listScroll = clamp(listScroll, listBar.maxScroll());
        int x = r.x() + FlipDeskLayout.PAD;
        int rowW = r.w() - FlipDeskLayout.PAD - SciFiScrollbar.WIDTH - 6;
        for (int i = 0; i < visible && i + listScroll < listLines.size(); i++) {
            ListLine line = listLines.get(i + listScroll);
            int y = top + i * ROW_H;
            boolean chosen = line.row() != null && active != null && active.id().equals(line.row().id());
            boolean hover = mx >= r.x() && mx < x + rowW && my >= y && my < y + ROW_H - 2;
            if (chosen || hover) {
                SciFiRender.roundedRect(g, r.x() + 2, y, rowW + FlipDeskLayout.PAD - 2, ROW_H - 2, 3,
                        chosen ? SBSTheme.ACCENT_SOFT : SBSTheme.CARD_BG_HOVER);
            }
            boolean ok = line.row() == null || line.row().affordable();
            if (!line.icon().isEmpty()) {
                StoragePageCard.drawRarity(g, line.icon(), x, y + 3);
                g.item(line.icon(), x, y + 3);
            }
            g.text(font, line.name(), x + ICON_W, y + 2, ok ? SBSTheme.TEXT : SBSTheme.TEXT_MUTED, false);
            g.text(font, line.profit(), x + rowW - 4 - line.profitW(), y + 2,
                    ok ? SBSTheme.TOGGLE_ON : SBSTheme.TEXT_MUTED, false);
            g.text(font, line.detail(), x + ICON_W, y + 2 + LINE, SBSTheme.TEXT_MUTED, false);
        }
        listBar.render(g, listScroll, mx, my);
        if (listFooter()) {
            g.text(font, updateText, x, r.bottom() - FlipDeskLayout.PAD - font.lineHeight + 1, SBSTheme.TEXT_MUTED, false);
        }
    }

    private void drawStats(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Rect r = layout.stats();
        if (r.h() <= 0) {
            return;
        }
        panel(g, r);
        GuiMouse.draw(chartSwitch, g, mx, my);
        int x = r.x() + FlipDeskLayout.PAD;
        int right = r.right() - FlipDeskLayout.PAD;
        int y = r.y() + FlipDeskLayout.PAD + 18;
        for (Figure figure : figures) {
            if (y + LINE > r.bottom()) {
                return;
            }
            g.text(font, figure.label(), x, y, SBSTheme.TEXT_MUTED, false);
            g.text(font, figure.value(), right - figure.valueW(), y, figure.color(), false);
            y += LINE;
        }
        y += 3;
        int h = r.bottom() - FlipDeskLayout.PAD - y;
        if (h >= 12) {
            drawChart(g, x, y, right - x, h, chartTab != 0);
        }
    }

    /** Bars per hour, or the running profit as a filled curve; both around a zero line. */
    private void drawChart(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean curve) {
        g.fill(x, y, x + w, y + h, SBSTheme.SLOT_BG);
        long max = 0;
        long min = 0;
        for (long value : chart) {
            max = Math.max(max, value);
            min = Math.min(min, value);
        }
        double span = Math.max(1, (double) max - min);
        int zero = y + (int) Math.round(max / span * (h - 1));
        int n = chart.length;
        if (curve) {
            for (int px = 0; px < w && n > 1; px++) {
                double at = (double) px * (n - 1) / Math.max(1, w - 1);
                int i = Math.min(n - 2, (int) at);
                bar(g, x + px, 1, zero, chart[i] + (chart[i + 1] - chart[i]) * (at - i), span, h);
            }
        } else {
            for (int i = 0; i < n; i++) {
                int from = x + i * w / n;
                bar(g, from, Math.max(1, (i + 1) * w / n - i * w / n - 1), zero, chart[i], span, h);
            }
        }
        g.fill(x, zero, x + w, zero + 1, SBSTheme.TEXT_MUTED);
    }

    private static void bar(GuiGraphicsExtractor g, int x, int w, int zero, double value, double span, int h) {
        int size = (int) Math.round(Math.abs(value) / span * (h - 1));
        if (size > 0) {
            g.fill(x, value > 0 ? zero - size : zero, x + w, value > 0 ? zero : zero + size,
                    value > 0 ? SBSTheme.TOGGLE_ON : SBSTheme.WARN);
        }
    }

    private void drawRecent(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Rect r = layout.recent();
        if (r.h() < RECENT_TOP + RECENT_H) {
            return;
        }
        panel(g, r);
        GuiMouse.draw(tierSwitch, g, mx, my);
        int x = r.x() + FlipDeskLayout.PAD;
        int top = r.y() + RECENT_TOP;
        if (recentLines.isEmpty()) {
            g.text(font, recentEmpty, x, top + 1, SBSTheme.TEXT_MUTED, false);
            return;
        }
        int visible = recentVisible();
        recentBar.set(r.right() - SciFiScrollbar.WIDTH - 3, top, r.h() - RECENT_TOP - 4, recentLines.size(), visible);
        recentScroll = clamp(recentScroll, recentBar.maxScroll());
        int hover = recentPriceAt(mx, my);
        for (int i = 0; i < visible && i + recentScroll < recentLines.size(); i++) {
            RecentLine line = recentLines.get(i + recentScroll);
            int y = top + i * RECENT_H;
            if (!line.icon().isEmpty()) {
                StoragePageCard.drawRarity(g, line.icon(), x, y + 7);
                g.item(line.icon(), x, y + 7);
            }
            g.text(font, line.name(), x + ICON_W, y + 1, SBSTheme.TEXT, false);
            g.text(font, line.paid(), x + ICON_W, y + 1 + LINE, hover == i * 2 ? SBSTheme.ACCENT : SBSTheme.TEXT_MUTED, false);
            g.text(font, line.target(), x + ICON_W, y + 1 + LINE * 2, hover == i * 2 + 1 ? SBSTheme.ACCENT
                    : line.targetValue() <= 0 ? SBSTheme.TEXT_MUTED : SBSTheme.TOGGLE_ON, false);
        }
        recentBar.render(g, recentScroll, mx, my);
        if (hover >= 0) {
            box(g, font, List.of(Component.literal(COPY_HINT)), mx, my);
        }
    }

    private int recentVisible() {
        return Math.max(1, (layout.recent().h() - RECENT_TOP - 4) / RECENT_H);
    }

    /** Which price line is under the cursor: row on screen times two, plus one for the sell price; or -1. */
    private int recentPriceAt(double mx, double my) {
        Rect r = layout.recent();
        if (!r.contains(mx, my) || mx >= r.right() - SciFiScrollbar.WIDTH - 6 || my < r.y() + RECENT_TOP
                || r.h() < RECENT_TOP + RECENT_H) {
            return -1;
        }
        int dy = (int) my - r.y() - RECENT_TOP;
        int row = dy / RECENT_H;
        int line = (dy % RECENT_H - 1) / LINE;
        if (dy < 0 || row >= recentVisible() || row + recentScroll >= recentLines.size() || line < 1 || line > 2) {
            return -1;
        }
        return line == 2 && recentLines.get(row + recentScroll).targetValue() <= 0 ? -1 : row * 2 + line - 1;
    }

    private int chatTop() {
        return layout.chat().y() + FlipDeskLayout.PAD + layout.chatRowH() + 4;
    }

    private int chatVisible() {
        return Math.max(0, (layout.chatField().y() - 4 - chatTop()) / LINE);
    }

    private void drawChat(GuiGraphicsExtractor g, Font font, int mx, int my) {
        Rect r = layout.chat();
        if (r.h() < 50) {
            return;
        }
        panel(g, r);
        GuiMouse.draw(chatSwitch, g, mx, my);
        int visible = chatVisible();
        int top = chatTop();
        chatBar.set(r.right() - SciFiScrollbar.WIDTH - 3, top, visible * LINE, chatLines.size(), visible);
        int max = chatBar.maxScroll();
        chatScroll = clamp(chatScroll, max);
        int first = max - chatScroll;
        int x = r.x() + FlipDeskLayout.PAD;
        for (int i = 0; i < visible && first + i < chatLines.size(); i++) {
            g.text(font, chatLines.get(first + i).text(), x, top + i * LINE, 0xFFFFFFFF, false);
        }
        chatBar.render(g, first, mx, my);
        GuiMouse.draw(chatField, g, mx, my);
    }

    /** The open auction's item, in full, while the cursor is on its icon. */
    private void drawTooltip(GuiGraphicsExtractor g, Font font, AbstractContainerScreen<?> screen, int mx, int my) {
        if (tierAt(mx, my) >= 0) {
            box(g, font, List.of(Component.literal(mode == Mode.SELL ? USE_HINT : COPY_HINT)), mx, my);
            return;
        }
        Rect c = layout.card();
        int x = c.x() + FlipDeskLayout.PAD;
        int y = c.y() + FlipDeskLayout.PAD;
        ItemStack stack = mx >= x && mx < x + 16 && my >= y && my < y + 16 ? shownItem(screen)
                : mode == Mode.SELL ? sell.hovered(screen, mx, my) : ItemStack.EMPTY;
        if (stack.isEmpty()) {
            tooltipStack = null;
            return;
        }
        if (stack != tooltipStack) {
            tooltipStack = stack;
            tooltip = Screen.getTooltipFromItem(Minecraft.getInstance(), stack);
        }
        box(g, font, tooltip, mx, my);
    }

    /** A plain text box next to the cursor, pushed back inside the window. */
    private static void box(GuiGraphicsExtractor g, Font font, List<Component> lines, int mx, int my) {
        int w = 0;
        for (Component line : lines) {
            w = Math.max(w, font.width(line));
        }
        int h = lines.size() * LINE;
        int x = Math.max(4, Math.min(mx + 10, g.guiWidth() - w - 6));
        int y = Math.max(4, Math.min(my + 8, g.guiHeight() - h - 6));
        g.fill(x - 4, y - 4, x + w + 4, y + h + 3, SBSTheme.CARD_BORDER | 0xFF000000);
        g.fill(x - 3, y - 3, x + w + 3, y + h + 2, SBSTheme.PANEL_BASE | 0xFF000000);
        for (int i = 0; i < lines.size(); i++) {
            g.text(font, lines.get(i), x, y + i * LINE, 0xFFFFFFFF, false);
        }
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    // ------------------------------------------------------------------ input

    /** Any click on the page. {@code screen} is the menu it covers, or null on its own screen. */
    public void click(AbstractContainerScreen<?> screen, MouseButtonEvent event, boolean doubled) {
        if (layout == null || Keys.button(event) != 0) {
            return;
        }
        double mx = event.x();
        double my = event.y();
        boolean chatShown = layout.chat().h() >= 50;
        boolean onField = chatShown && mx >= layout.chat().x() && mx < layout.chat().right()
                && my >= layout.chatField().y() && my < layout.chat().bottom();
        chatField.setFocused(onField);
        sell.blur();
        if (layout.close().contains(mx, my)) {
            close();
        } else if (clickNav(event, doubled)) {
            return;
        } else if (screen != null && originalButton().contains(mx, my)) {
            originalFor = screen.getMenu().containerId;
        } else if (layout.action().contains(mx, my)) {
            press(screen);
        } else if (onField) {
            chatField.mouseClicked(clickInField(event), doubled);
        } else if (chatShown && (chatSwitch.mouseClicked(event, doubled)
                || chatBar.handleClick(mx, my, chatBar.maxScroll() - chatScroll, this::showChatFrom))) {
            return;
        } else if (mode == Mode.SELL && sell.click(screen, event, doubled)) {
            readState = Integer.MIN_VALUE; // the next step follows from what is set
            textStale = true;
        } else if (layout.stats().h() > 0 && chartSwitch.mouseClicked(event, doubled)
                || mode != Mode.SELL && listBar.handleClick(mx, my, listScroll, value -> listScroll = value)
                || recentBar.handleClick(mx, my, recentScroll, value -> recentScroll = value)) {
            return;
        } else if (layout.recent().h() >= RECENT_TOP + RECENT_H && tierSwitch.mouseClicked(event, doubled)) {
            return;
        } else if (tierAt(mx, my) >= 0) {
            long value = cardTiers.get(tierAt(mx, my)).value();
            if (mode == Mode.SELL) {
                sell.setPrice(value);
                readState = Integer.MIN_VALUE;
                textStale = true;
            } else {
                copy(value);
            }
        } else if (recentPriceAt(mx, my) >= 0) {
            copyPrice(recentPriceAt(mx, my));
        } else {
            pickRow(screen, mx, my);
        }
    }

    private void showChatFrom(int first) {
        chatScroll = chatBar.maxScroll() - first;
    }

    private void copyPrice(int hit) {
        RecentLine line = recentLines.get(hit / 2 + recentScroll);
        copy(hit % 2 == 0 ? line.paidValue() : line.targetValue());
    }

    private static void copy(long value) {
        Minecraft.getInstance().keyboardHandler.setClipboard(Long.toString(value));
        SBSChat.send("Copied " + NumberDisplay.format(value));
    }

    private void pickRow(AbstractContainerScreen<?> screen, double mx, double my) {
        Rect r = layout.list();
        if (mode == Mode.SELL || !r.contains(mx, my) || r.h() < ROW_H) {
            return;
        }
        int index = ((int) my - r.y() - 3) / ROW_H;
        if (index >= listRows() || index + listScroll >= listLines.size()) {
            return;
        }
        ListLine line = listLines.get(index + listScroll);
        if (line.own() != null) {
            int nth = 0;
            for (int i = 0; i < index + listScroll; i++) {
                nth += line.own().equals(listLines.get(i).own()) ? 1 : 0;
            }
            openOwn(screen, line.own(), nth);
            return;
        }
        Row row = line.row();
        mode = Mode.FLIPS;
        textStale = true;
        // Also when the open menu belongs to another flip or to collecting: the click has to get out.
        if (active == null || !active.id().equals(row.id()) || !row.id().equals(openedId)) {
            selectedId = row.id();
            leaveMenu(screen);
        }
    }

    /**
     * A row of the player's auctions: one left click on its slot, if the open menu shows it. The row may
     * be older than the menu, so it is looked up by name; {@code nth} tells rows of one name apart. With
     * no menu open the click opens the Auction House, like the button.
     */
    private void openOwn(AbstractContainerScreen<?> screen, String name, int nth) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (mc.player == null || mc.gameMode == null) {
            return;
        }
        if (screen == null) {
            if (!commandWaiting(now)) {
                openNext(mc.player, now);
                textStale = true;
            }
            return;
        }
        readState = Integer.MIN_VALUE;
        read(screen);
        int slot = -1;
        for (Own each : FlipDeskSell.rows(MenuFrame.of(screen).title(), new MenuSlots(screen.getMenu()))) {
            if (each.name().equals(name) && nth-- == 0) {
                slot = each.slot();
            }
        }
        if (slot >= 0 && gate.mayPress(now)) {
            gate.pressed(now);
            textStale = true;
            mc.gameMode.handleContainerInput(screen.getMenu().containerId, slot, 0, ContainerInput.PICKUP, mc.player);
        }
    }

    /**
     * The action button: at most one command or one slot click. The menu is read again here, so a
     * press acts on what the menu is now and not on what was last drawn.
     */
    private void press(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) {
            return;
        }
        long now = System.currentTimeMillis();
        readState = Integer.MIN_VALUE;
        View menu = currentView();
        if (!decide(menu, now).enabled()) {
            return;
        }
        textStale = true;
        if (menu == null || menu.step() == Step.UNKNOWN) {
            openNext(player, now);
            return;
        }
        AbstractSignEditScreen sign = sign();
        if (sign != null) {
            // The sign sends its lines when it goes away; the page's screen takes its place at once.
            gate.pressed(now);
            commandAt = now;
            ((FlipDeskSign) sign).sbs$writeFirstLine(Long.toString(menu.cost()));
            mc.setScreenAndShow(new AhFlipScreen());
            coveredSign = null;
            return;
        }
        if (menu.step() == Step.CANCEL && !armed(now)) {
            armedAt = now; // this menu cancels on one click, so the page asks first
            armedContainer = readContainer;
            return;
        }
        if (menu.step() == Step.BLOCKED) {
            if (!backOnly() && active != null) {
                finish(active.id());
            }
            mode = Mode.FLIPS;
            leaveMenu(screen);
            return;
        }
        gate.pressed(now);
        if (menu.step() == Step.CONFIRM && active != null) {
            // Out of the list, but not bought: that is for the chat to say.
            purchases.pressed(active.id(), active.name(), active.price(), active.sell(), now);
            finish(active.id());
            say("Buying " + active.name() + "...", SBSTheme.TEXT, now);
        }
        if (menu.step() == Step.SELL) {
            sellPressAt = now;
            listedPrice = menu.cost();
            if (menu.slot() >= screen.getMenu().slots.size() - 36) {
                sell.unpick(); // it goes into the menu now
            } else if (menu.note().equals(FlipDeskSell.LISTED)) {
                sell.forget();
            }
        }
        armedAt = Long.MIN_VALUE;
        mc.gameMode.handleContainerInput(screen.getMenu().containerId, menu.slot(), 0, ContainerInput.PICKUP, player);
    }

    private void openNext(LocalPlayer player, long now) {
        if (mode != Mode.FLIPS) {
            player.connection.sendCommand("ah");
            commandAt = now;
        } else if (active != null && AhFlipClient.viewAuction(active.id())) {
            selectedId = active.id();
            openedId = active.id();
            openedAt = now;
            openedName = active.name();
            commandAt = now;
        }
    }

    /** The server's word on a purchase: bought, or the coins came back. */
    public void onChat(String plain) {
        long now = System.currentTimeMillis();
        settle(purchases.onChat(plain, now));
        OwnAuctions.getInstance().onChat(plain == null ? null : AhFlipChat.parse(plain));
        if (!open || plain == null) {
            return;
        }
        if (plain.strip().equals(FlipDeskPurchases.NOT_FOUND)) {
            if (openedId != null && view == null && now - openedAt < NOT_FOUND_MS) {
                say("Already sold: " + openedName, SBSTheme.WARN, now);
                gone(openedId);
                openedId = null;
                selectedId = null;
                commandAt = Long.MIN_VALUE;
            }
        } else if (mode.selling()) {
            switch (AhFlipChat.parse(plain)) {
                case AhFlipChat.Listed e -> say("Listed " + e.name() + " for " + NumberDisplay.format(e.price()),
                        SBSTheme.TOGGLE_ON, now);
                case AhFlipChat.Unlisted e -> say("Taken down: " + e.name(), SBSTheme.TEXT, now);
                case AhFlipChat.Collected e -> say("Claimed " + NumberDisplay.format(e.amount()) + " for " + e.name(),
                        SBSTheme.TOGGLE_ON, now);
                case null, default -> { }
            }
        }
    }

    /** Sold: out of this list, the flip cards and the Flip Finder. */
    private void gone(String id) {
        finish(id);
        LocalFlipFinder.getInstance().hide(id);
        AhFlipFeed.getInstance().dismiss(id);
    }

    private void settle(FlipDeskPurchases.Outcome outcome) {
        if (outcome == null) {
            return;
        }
        long now = System.currentTimeMillis();
        String name = outcome.attempt().name();
        switch (outcome.result()) {
            case BOUGHT -> {
                gone(outcome.attempt().id());
                say("Bought " + name, SBSTheme.TOGGLE_ON, now);
            }
            case REFUNDED -> {
                gone(outcome.attempt().id());
                say("Not bought, coins refunded: " + name, SBSTheme.WARN, now);
            }
            case NO_ANSWER -> {
                done.remove(outcome.attempt().id()); // may still be for sale
                say("Not bought: " + name, SBSTheme.WARN, now);
            }
        }
        ticks = 0;
    }

    private void say(String text, int color, long now) {
        status = text;
        statusColor = color;
        statusUntil = now + STATUS_MS;
        textStale = true;
    }

    /** Bought or passed over: it leaves the list, and the next best takes the card. */
    private void finish(String id) {
        if (done.size() >= DONE_MAX) {
            done.clear();
        }
        done.add(id);
        ticks = 0;
    }

    /** Closes the server's menu under the page while the page stays on screen. */
    private void leaveMenu(AbstractContainerScreen<?> screen) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (screen == null || player == null) {
            return;
        }
        int containerId = screen.getMenu().containerId;
        // The page's screen first: going through "no screen" would grab and centre the mouse.
        Minecraft.getInstance().setScreenAndShow(new AhFlipScreen());
        player.connection.send(new ServerboundContainerClosePacket(containerId));
        player.containerMenu = player.inventoryMenu;
        view = null;
        readScreen = null;
        openedId = null;
    }

    public void drag(MouseButtonEvent event) {
        if (layout == null || listBar.handleDrag(event.y(), value -> listScroll = value)
                || recentBar.handleDrag(event.y(), value -> recentScroll = value)) {
            return;
        }
        chatBar.handleDrag(event.y(), this::showChatFrom);
    }

    public void release() {
        listBar.release();
        recentBar.release();
        chatBar.release();
    }

    public void scroll(double mx, double my, double amount) {
        if (layout == null || amount == 0) {
            return;
        }
        int step = amount > 0 ? 1 : -1;
        if (layout.list().contains(mx, my)) {
            listScroll = clamp(listScroll - step, listBar.maxScroll());
        } else if (layout.recent().contains(mx, my)) {
            recentScroll = clamp(recentScroll - step, recentBar.maxScroll());
        } else if (layout.chat().contains(mx, my)) {
            chatScroll = clamp(chatScroll + step * 3, chatBar.maxScroll());
        }
    }

    /** A key on the page. Always taken over a menu, whose own keys would act on hidden slots. */
    public boolean key(KeyEvent event) {
        SciFiTextField selling = mode == Mode.SELL ? sell.focused() : null;
        if (selling != null) {
            int code = Keys.code(event);
            if (code == Glfw.GLFW_KEY_ESCAPE || code == Glfw.GLFW_KEY_ENTER || code == Glfw.GLFW_KEY_KP_ENTER) {
                sell.blur();
            } else {
                selling.keyPressed(event);
            }
            readState = Integer.MIN_VALUE;
            textStale = true;
            return true;
        }
        boolean typing = chatField != null && chatField.isFocused();
        if (Keys.code(event) == Glfw.GLFW_KEY_ESCAPE) {
            if (typing) {
                chatField.setFocused(false);
            } else {
                close();
            }
        } else if (typing && (Keys.code(event) == Glfw.GLFW_KEY_ENTER || Keys.code(event) == Glfw.GLFW_KEY_KP_ENTER)) {
            sendChat();
        } else if (typing) {
            chatField.keyPressed(event);
        }
        return true;
    }

    /** Read by {@code TextInput}: whether typed characters would land here. */
    public boolean typing() {
        return open && (mode == Mode.SELL && sell.focused() != null || chatField != null && chatField.isFocused());
    }

    public boolean typed(CharacterEvent event) {
        SciFiTextField selling = mode == Mode.SELL ? sell.focused() : null;
        if (selling != null) {
            readState = Integer.MIN_VALUE;
            textStale = true;
            return selling.charTyped(event);
        }
        return chatField != null && chatField.isFocused() && chatField.charTyped(event);
    }

    /**
     * Sends the typed line to the shown tab's channel, one message per Enter. All and Public both mean
     * public chat; a line that is already a command goes out as typed.
     */
    private void sendChat() {
        LocalPlayer player = Minecraft.getInstance().player;
        String line = draft.strip();
        if (player == null || line.isEmpty()) {
            return;
        }
        player.connection.sendCommand(line.startsWith("/") ? line.substring(1) : channelCommand() + " " + line);
        chatField.setValue("");
    }
}
