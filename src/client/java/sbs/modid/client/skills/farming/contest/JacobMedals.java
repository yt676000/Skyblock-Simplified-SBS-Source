/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.farming.contest;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.core.util.NumberDisplay;
import sbs.modid.client.economy.itemvalue.ItemAppraisal;
import sbs.modid.client.helper.texture.logic.SkyblockItemModels;
import sbs.modid.client.skills.farming.contest.MedalText.Cost;
import sbs.modid.client.skills.farming.contest.MedalText.Medal;
import sbs.modid.client.skills.farming.model.FarmingText;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Jacob medal helper: what each offer in Anita's shop is worth per medal it costs, and how many of
 * the best one your medals buy.
 *
 * <p>Two read-only menu readers, both {@code ESTIMATED} in wording (see {@link MedalText}):
 * <ul>
 *   <li><b>Anita's shop</b> - the menu titled {@code Anita} (title CONFIRMED in
 *       {@code docs/skyblock-ui/menus.md}, NPC shops). Each offer's {@code Cost} block is read, the
 *       item priced by its SkyBlock id at the sell side of {@link ItemAppraisal} (what you could get
 *       for it), Jacob's Tickets and coins in the cost taken off at their own price.</li>
 *   <li><b>The medal count</b> - any menu whose title names Jacob; the first lines that read like
 *       {@code Gold medals: 3} are taken as the inventory.</li>
 * </ul>
 * An item with no price (soulbound upgrades, account perks) is listed as "no market price", never
 * given a value. Nothing is clicked or bought.
 */
public final class JacobMedals implements ProfileScopedStore {

    private static final JacobMedals INSTANCE = new JacobMedals();

    private static final int SCHEMA_VERSION = 1;
    private static final String TICKET_ID = "JACOBS_TICKET";

    /** The file, as Gson sees it. Field names are the file format. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        /** [bronze, silver, gold]; -1 = not read. */
        int[] medals = {-1, -1, -1};
        long medalsReadAt;
        List<Offer> shop = new ArrayList<>();
        long shopReadAt;
    }

    /** One shop offer as read. */
    static final class Offer {
        String name;
        String itemId;
        int bronze;
        int silver;
        int gold;
        int tickets;
        long coins;
    }

    /** One offer, priced; {@code perMedal} is {@code null} without a market price. */
    record Ranked(Offer offer, Medal medal, int medals, Double perMedal) {
    }

    private final ProfileJsonFile<Data> file = new ProfileJsonFile<>("jacob-medals.json", "Medals",
            Data.class, Data::new, d -> d.schemaVersion, SCHEMA_VERSION);

    private AbstractContainerScreen<?> lastScreen;
    private int lastState = -1;

    private JacobMedals() {
        ProfileContext.getInstance().register(this);
    }

    public static JacobMedals getInstance() {
        return INSTANCE;
    }

    private static boolean enabled() {
        return ConfigManager.getInstance().get().gardenHelpers.jacobMedals;
    }

    // ------------------------------------------------------------------ reading menus

    /** Client tick while a container is open: reads Anita's shop or a Jacob menu when it changes. */
    public synchronized void tick() {
        if (!enabled()) {
            return;
        }
        if (!(GuiStateManager.getInstance().getCurrentScreen() instanceof AbstractContainerScreen<?> screen)) {
            lastScreen = null;
            return;
        }
        int state = screen.getMenu().getStateId();
        if (screen == lastScreen && state == lastState) {
            return;
        }
        lastScreen = screen;
        lastState = state;
        String title = FarmingText.strip(screen.getTitle().getString()).trim().toLowerCase(Locale.ROOT);
        if (title.equals("anita")) {
            readShop(screen.getMenu());
        } else if (title.contains("jacob")) {
            readInventory(screen.getMenu(), title);
        }
    }

    private void readShop(AbstractContainerMenu menu) {
        Data data = data();
        if (data == null) {
            return;
        }
        List<Offer> shop = new ArrayList<>();
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            List<String> lore = lore(stack);
            Cost cost = MedalText.parseCost(lore);
            if (cost == Cost.NONE) {
                continue;
            }
            Offer offer = new Offer();
            offer.name = FarmingText.strip(stack.getHoverName().getString()).trim();
            offer.itemId = SkyblockItemModels.skyblockId(stack);
            offer.bronze = cost.bronze();
            offer.silver = cost.silver();
            offer.gold = cost.gold();
            offer.tickets = cost.tickets();
            offer.coins = cost.coins();
            shop.add(offer);
        }
        if (shop.isEmpty()) {
            SkyblockSimplifiedSBS.LOGGER.info("[SBS][Medals] Anita's menu had no offer with a medal cost - "
                    + "first slots' lore: {}", sampleLore(menu));
            return;
        }
        data.shop = shop;
        data.shopReadAt = System.currentTimeMillis();
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Medals] Anita's shop read: {} offers", shop.size());
        file.save();
    }

    private void readInventory(AbstractContainerMenu menu, String title) {
        Data data = data();
        if (data == null) {
            return;
        }
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int[] read = MedalText.parseInventory(lore(stack));
            if (read[0] >= 0 || read[1] >= 0 || read[2] >= 0) {
                for (int t = 0; t < 3; t++) {
                    data.medals[t] = Math.max(0, read[t]);
                }
                data.medalsReadAt = System.currentTimeMillis();
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Medals] medals read in '{}' slot {}: bronze {}, silver {}, gold {}",
                        title, i, data.medals[0], data.medals[1], data.medals[2]);
                file.save();
                return;
            }
        }
    }

    private static String sampleLore(AbstractContainerMenu menu) {
        List<String> out = new ArrayList<>();
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        for (int i = 0; i < containerSlots && out.size() < 2; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack != null && !stack.isEmpty() && !lore(stack).isEmpty()) {
                out.add(FarmingText.strip(stack.getHoverName().getString()) + " " + lore(stack));
            }
        }
        return out.toString();
    }

    private static List<String> lore(ItemStack stack) {
        var lore = stack.get(DataComponents.LORE);
        if (lore == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>(lore.lines().size());
        for (Component line : lore.lines()) {
            out.add(FarmingText.strip(line.getString()));
        }
        return out;
    }

    // ------------------------------------------------------------------ ranking

    /**
     * Every offer priced per medal of its most expensive tier, best first; unpriced offers last. The
     * item's sell value minus the tickets and coins it also costs, divided by the medals.
     */
    static List<Ranked> rank(List<Offer> shop, java.util.function.Function<String, Long> sellPrice) {
        Long ticket = sellPrice.apply(TICKET_ID);
        List<Ranked> out = new ArrayList<>();
        for (Offer offer : shop) {
            Medal medal = offer.gold > 0 ? Medal.GOLD : offer.silver > 0 ? Medal.SILVER : Medal.BRONZE;
            int medals = switch (medal) {
                case GOLD -> offer.gold;
                case SILVER -> offer.silver;
                case BRONZE -> offer.bronze;
            };
            Long value = offer.itemId == null ? null : sellPrice.apply(offer.itemId);
            Double perMedal = null;
            if (value != null && medals > 0 && (offer.tickets == 0 || ticket != null)) {
                double net = value - offer.coins - (double) offer.tickets * (ticket == null ? 0 : ticket);
                perMedal = net / medals;
            }
            out.add(new Ranked(offer, medal, medals, perMedal));
        }
        out.sort(Comparator.comparing((Ranked r) -> r.perMedal() == null)
                .thenComparing(r -> r.perMedal() == null ? 0 : -r.perMedal()));
        return out;
    }

    /** The {@code /sbs medals} answer. */
    public synchronized void printToChat() {
        if (!enabled()) {
            SBSChat.send("§7Jacob Medal Helper is off (Garden Helpers settings).");
            return;
        }
        Data data = data();
        if (data == null) {
            SBSChat.send("§7Your SkyBlock profile is not known yet - try again in a moment.");
            return;
        }
        long now = System.currentTimeMillis();
        SBSChat.send("§bJacob medals");
        if (data.medalsReadAt > 0) {
            SBSChat.send("  §6Gold " + data.medals[2] + "  §fSilver " + data.medals[1] + "  §cBronze "
                    + data.medals[0] + "  §8(read " + FarmingText.duration(now - data.medalsReadAt) + " ago)");
        } else {
            SBSChat.send("  §7Medal count not read yet - open Jacob's menu once.");
        }
        if (data.shop.isEmpty()) {
            SBSChat.send("  §7Anita's shop not read yet - open it once on the Garden.");
            return;
        }
        List<Ranked> ranked = rank(data.shop, id -> ItemAppraisal.price(id, ItemAppraisal.Side.SELL));
        for (Medal medal : new Medal[] {Medal.GOLD, Medal.SILVER, Medal.BRONZE}) {
            List<Ranked> tier = ranked.stream().filter(r -> r.medal() == medal).toList();
            if (tier.isEmpty()) {
                continue;
            }
            int have = data.medals[medal.ordinal()];
            Ranked best = tier.get(0);
            String tierName = medal.name().charAt(0) + medal.name().substring(1).toLowerCase(Locale.ROOT);
            SBSChat.send("  §e" + tierName + " medal offers" + (best.perMedal() != null && have > 0 && best.medals() > 0
                    ? " §7- your " + have + " buy " + (have / best.medals()) + "x " + best.offer().name : ""));
            int shown = 0;
            for (Ranked r : tier) {
                if (shown++ >= 5) {
                    break;
                }
                SBSChat.send(Component.literal("    " + r.offer().name + "  " + costText(r.offer()) + "  "
                                + (r.perMedal() == null ? "no market price"
                                : NumberDisplay.shorten(r.perMedal()) + " per medal"))
                        .withStyle(r.perMedal() == null ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
            }
        }
        SBSChat.send("  §8Shop read " + FarmingText.duration(now - data.shopReadAt) + " ago, valued at the "
                + "sell price - what you could get for the item.");
    }

    private static String costText(Offer o) {
        List<String> parts = new ArrayList<>();
        if (o.gold > 0) {
            parts.add(o.gold + " gold");
        }
        if (o.silver > 0) {
            parts.add(o.silver + " silver");
        }
        if (o.bronze > 0) {
            parts.add(o.bronze + " bronze");
        }
        if (o.tickets > 0) {
            parts.add(o.tickets + " tickets");
        }
        if (o.coins > 0) {
            parts.add(NumberDisplay.shorten((double) o.coins) + " coins");
        }
        return "(" + String.join(", ", parts) + ")";
    }

    // ------------------------------------------------------------------ profile

    private Data data() {
        Data data = file.get();
        if (data != null) {
            if (data.medals == null || data.medals.length != 3) {
                data.medals = new int[] {-1, -1, -1};
            }
            if (data.shop == null) {
                data.shop = new ArrayList<>();
            }
            data.shop.removeIf(o -> o == null || o.name == null);
        }
        return data;
    }

    @Override
    public synchronized void reloadProfile() {
        lastScreen = null;
        file.reload();
    }

    @Override
    public synchronized void flushProfile() {
        file.save();
    }
}
