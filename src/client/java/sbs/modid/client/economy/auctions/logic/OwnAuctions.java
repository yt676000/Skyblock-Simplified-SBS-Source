/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.economy.auctions.logic;

import com.google.gson.JsonParseException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.ScreenAccess;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.config.SBSFiles;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.ahflipprofit.logic.AhFlipChat;
import sbs.modid.client.economy.auctions.logic.FlipDeskSell.Own;
import sbs.modid.client.economy.auctions.logic.OwnAuctionTimes.Item;
import sbs.modid.client.economy.auctions.logic.OwnAuctionTimes.Live;
import sbs.modid.client.ui.render.MenuFrame;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The player's auctions as "Manage Auctions" last showed them, per account and profile, so the flip
 * page can list them with no menu open. Read whenever that menu is open, on the page or not.
 *
 * <p>Profile-store rules as in {@code EquipmentStore}: nothing is kept while the profile is unknown,
 * and a file that could not be read is never overwritten. Client thread only, except {@link #crawled}.
 */
public final class OwnAuctions implements ProfileScopedStore {

    private static final OwnAuctions INSTANCE = new OwnAuctions();
    private static final String FILE = "own_auctions.json";
    private static final int SCHEMA_VERSION = 1;

    /** The file, as Gson sees it. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        long readAt;
        List<Item> items = new ArrayList<>();
    }

    private Data data = new Data();
    private boolean loaded;
    private boolean unreadable;
    private final Map<Item, ItemStack> stacks = new IdentityHashMap<>();
    private AbstractContainerScreen<?> lastScreen;
    private int lastState = -1;

    /** This player's listings in the last complete pass over the public auction list. */
    private volatile List<Live> live = List.of();
    private List<Live> matched = List.of();

    private OwnAuctions() {
        ProfileContext.getInstance().register(this);
    }

    public static OwnAuctions getInstance() {
        return INSTANCE;
    }

    /** Called by the auction crawl, on its own thread. */
    public void crawled(List<Live> mine) {
        live = List.copyOf(mine);
    }

    /** Client tick: reads Manage Auctions again whenever the server changed it. */
    public void tick() {
        if (!(ScreenAccess.current() instanceof AbstractContainerScreen<?> screen)) {
            lastScreen = null;
            return;
        }
        int state = screen.getMenu().getStateId();
        if (screen == lastScreen && state == lastState || !ready()) {
            return;
        }
        lastScreen = screen;
        lastState = state;
        String title = MenuFrame.of(screen).title();
        if (title == null || !title.trim().equals("Manage Auctions")) {
            return;
        }
        MenuSlots slots = new MenuSlots(screen.getMenu());
        if (FlipDeskSell.managing(title, slots).step() == FlipDeskFlow.Step.LOADING) {
            return;
        }
        long now = System.currentTimeMillis();
        List<Live> known = new ArrayList<>();
        for (Item old : data.items) {
            if (old.endsAt > 0 && old.slack == 0) {
                known.add(new Live(old.name, old.price, old.endsAt));
            }
        }
        List<Item> items = new ArrayList<>();
        stacks.clear();
        for (Own own : FlipDeskSell.rows(title, slots)) {
            Item item = new Item();
            item.name = own.name();
            item.detail = own.detail();
            item.price = OwnAuctionsValue.listingValue(slots.lore(own.slot()));
            OwnAuctionTimes.read(item, own.endsIn(), now);
            ItemStack stack = screen.getMenu().getSlot(own.slot()).getItem().copy();
            item.stack = encode(stack);
            stacks.put(item, stack);
            items.add(item);
        }
        OwnAuctionTimes.match(items, known);
        OwnAuctionTimes.match(items, live);
        data.items = items;
        data.readAt = now;
        save();
    }

    /** A listing that started, or one that was claimed or taken down, between two looks at the menu. */
    public void onChat(AhFlipChat.Event event) {
        if (!ready()) {
            return;
        }
        switch (event) {
            case AhFlipChat.Listed e -> {
                Item item = new Item();
                item.name = e.name();
                item.price = e.price();
                item.detail = NumberDisplay.format(e.price()) + " coins";
                data.items.add(item);
                save();
            }
            case AhFlipChat.Unlisted e -> remove(e.name());
            case AhFlipChat.Collected e -> remove(e.name());
            case null, default -> { }
        }
    }

    private void remove(String name) {
        String key = AhFlipChat.key(name);
        for (Item item : data.items) {
            if (AhFlipChat.key(item.name).equals(key)) {
                data.items.remove(item);
                stacks.remove(item);
                save();
                return;
            }
        }
    }

    /** What is known, in the menu's order. Read only. */
    public List<Item> items() {
        if (!ready()) {
            return List.of();
        }
        List<Live> now = live;
        if (now != matched) {
            matched = now;
            if (OwnAuctionTimes.match(data.items, now)) {
                save();
            }
        }
        return data.items;
    }

    /** When Manage Auctions was last read, or 0. */
    public long readAt() {
        return ready() ? data.readAt : 0;
    }

    /** The listing's item as the menu showed it; empty when it never did. Shared, never mutate. */
    public ItemStack stack(Item item) {
        return item.stack.isEmpty() || Minecraft.getInstance().level == null ? ItemStack.EMPTY
                : stacks.computeIfAbsent(item, i -> decode(i.stack));
    }

    private boolean ready() {
        if (!loaded) {
            reloadProfile();
        }
        return loaded && ProfileContext.getInstance().known();
    }

    private static ItemStack decode(String snbt) {
        try {
            var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            return ItemStack.OPTIONAL_CODEC.parse(ops, TagParser.parseCompoundFully(snbt)).result()
                    .orElse(ItemStack.EMPTY);
        } catch (Exception e) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][OwnAuctions] a saved item could not be read: {}", e.toString());
            return ItemStack.EMPTY;
        }
    }

    private static String encode(ItemStack stack) {
        if (stack.isEmpty() || Minecraft.getInstance().level == null) {
            return "";
        }
        var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        return ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).result().map(Object::toString).orElse("");
    }

    @Override
    public void reloadProfile() {
        data = new Data();
        stacks.clear();
        matched = List.of();
        lastScreen = null;
        unreadable = false;
        loaded = false;
        if (!ProfileContext.getInstance().known()) {
            return;
        }
        Path path = ProfileContext.getInstance().file(FILE);
        try {
            if (Files.isRegularFile(path)) {
                Data read = SBSFiles.GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), Data.class);
                if (read != null) {
                    unreadable = read.schemaVersion > SCHEMA_VERSION; // a newer client's: use it, never overwrite it
                    data = read;
                    data.items = read.items == null ? new ArrayList<>() : new ArrayList<>(read.items);
                    data.items.removeIf(i -> i == null || i.name == null || i.detail == null || i.stack == null);
                }
            }
            loaded = true;
        } catch (JsonParseException corrupt) {
            unreadable = true;
            loaded = true;
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][OwnAuctions] {} is unreadable ({}) - left as it is", FILE,
                    corrupt.toString());
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][OwnAuctions] could not read {} yet ({})", FILE, e.toString());
        }
    }

    @Override
    public void flushProfile() {
        save();
    }

    private void save() {
        if (!loaded || unreadable || !ProfileContext.getInstance().known()) {
            return;
        }
        try {
            Path path = ProfileContext.getInstance().file(FILE);
            Files.createDirectories(path.getParent());
            data.schemaVersion = SCHEMA_VERSION;
            Files.writeString(path, SBSFiles.GSON.toJson(data), StandardCharsets.UTF_8);
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][OwnAuctions] could not write {}: {}", FILE, e.toString());
        }
    }
}
