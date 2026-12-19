/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.farming.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.ProfileContext;
import sbs.modid.client.core.config.ProfileJsonFile;
import sbs.modid.client.core.config.ProfileScopedStore;
import sbs.modid.client.skills.farming.model.CropType;
import sbs.modid.client.skills.farming.model.FarmingItems;
import sbs.modid.client.skills.farming.model.FarmingText;
import sbs.modid.client.skills.farming.render.FarmingFortuneDisplay;
import sbs.modid.client.skills.garden.logic.FarmingTracker;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Farming fortune guide: where your farming fortune comes from, part by part, and which part is
 * missing.
 *
 * <p>What is read, and how sure it is:
 * <ul>
 *   <li><b>Total</b> - the tab list's {@code Farming Fortune} stat ({@link FarmingTracker}), the
 *       general fortune including the held tool.</li>
 *   <li><b>Tool</b> - the held farming tool's lore, general and crop-specific, through
 *       {@link FarmingFortuneDisplay#read}.</li>
 *   <li><b>Armour</b> - the {@code Farming Fortune} line of each worn piece's lore.</li>
 *   <li><b>Everything else</b> (pet, equipment, upgrades, Garden and Anita bonuses) - not readable
 *       one by one from what the client sees, so it is shown as the remainder of the total. A
 *       breakdown is taken from any menu item named {@code ... Farming Fortune} whose lore lists
 *       {@code Source: +N} lines - {@code ESTIMATED}, no such menu has been captured, so it is logged
 *       under {@code [SBS][Fortune]} when found.</li>
 * </ul>
 * "Worth getting next" is advice from those parts only: an armour slot with no fortune, a tool with
 * no crop fortune. Ranking upgrades by fortune per coin needs verified per-source maximums and is
 * listed as not done in the spec.
 */
public final class FortuneGuide implements ProfileScopedStore {

    private static final FortuneGuide INSTANCE = new FortuneGuide();

    private static final int SCHEMA_VERSION = 1;

    /** "Farming Fortune: +30" on an armour piece. */
    private static final Pattern FARMING_FORTUNE = Pattern.compile("(?i)farming fortune:?\\s*\\+?\\s*([\\d,.]+)");
    /** "Base Stats: +100", "Pet: +56.4" - one source line of a menu breakdown. */
    private static final Pattern SOURCE_LINE = Pattern.compile("^([A-Za-z][A-Za-z '&-]{1,40}):?\\s+\\+([\\d,.]+)$");

    /** The file, as Gson sees it. Field names are the file format. */
    static final class Data {
        int schemaVersion = SCHEMA_VERSION;
        Map<String, Double> breakdown = new LinkedHashMap<>();
        long breakdownReadAt;
    }

    private final ProfileJsonFile<Data> file = new ProfileJsonFile<>("fortune-guide.json", "Fortune",
            Data.class, Data::new, d -> d.schemaVersion, SCHEMA_VERSION);

    private AbstractContainerScreen<?> lastScreen;
    private int lastState = -1;

    private FortuneGuide() {
        ProfileContext.getInstance().register(this);
    }

    public static FortuneGuide getInstance() {
        return INSTANCE;
    }

    private static boolean enabled() {
        return ConfigManager.getInstance().get().gardenHelpers.fortuneGuide;
    }

    // ------------------------------------------------------------------ menu breakdown

    /** Client tick while a container is open: looks for a farming fortune breakdown when it changes. */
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
        var menu = screen.getMenu();
        int containerSlots = Math.max(0, menu.slots.size() - 36);
        for (int i = 0; i < containerSlots; i++) {
            ItemStack stack = menu.getSlot(i).getItem();
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            String name = FarmingText.strip(stack.getHoverName().getString()).trim();
            if (!name.toLowerCase(Locale.ROOT).endsWith("farming fortune")) {
                continue;
            }
            Map<String, Double> read = parseBreakdown(FarmingText.lore(stack));
            if (read.size() >= 2) {
                store(read);
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Fortune] breakdown read from '{}' slot {}: {}", name, i, read);
                return;
            }
        }
    }

    /** {@code Source: +N} lines of one item's colour-stripped lore, in order. */
    static Map<String, Double> parseBreakdown(List<String> lore) {
        Map<String, Double> out = new LinkedHashMap<>();
        for (String raw : lore) {
            Matcher m = SOURCE_LINE.matcher(raw == null ? "" : raw.trim());
            if (m.matches()) {
                double value = FarmingText.parseNumber(m.group(2));
                if (value >= 0) {
                    out.merge(m.group(1).trim(), value, Double::sum);
                }
            }
        }
        return out;
    }

    private void store(Map<String, Double> read) {
        Data data = data();
        if (data == null) {
            return;
        }
        data.breakdown = new LinkedHashMap<>(read);
        data.breakdownReadAt = System.currentTimeMillis();
        file.save();
    }

    // ------------------------------------------------------------------ the guide

    /** One worn piece's farming fortune; {@code -1} for an empty slot. */
    static double pieceFortune(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return -1;
        }
        double total = 0;
        for (String line : FarmingText.lore(stack)) {
            Matcher m = FARMING_FORTUNE.matcher(line.trim());
            if (m.find()) {
                double value = FarmingText.parseNumber(m.group(1));
                if (value > 0) {
                    total += value;
                }
            }
        }
        return total;
    }

    /** The {@code /sbs fortune} answer. */
    public synchronized void printToChat() {
        if (!enabled()) {
            SBSChat.send("§7Farming Fortune Guide is off (Garden Helpers settings).");
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        double total = FarmingTracker.getInstance().fortuneValue();
        ItemStack held = player.getMainHandItem();
        boolean tool = FarmingItems.isFarmingTool(held);
        FarmingFortuneDisplay.ToolFortune toolFortune = tool ? FarmingFortuneDisplay.read(held) : null;

        SBSChat.send("§bFarming fortune guide");
        SBSChat.send(total >= 0 ? "  §7Total (tab) §6☘" + FarmingText.shortNumber(total)
                : "  §7Total: §cunknown §7- turn on the Stats tab widget (/widgets) with Farming Fortune.");

        double toolGeneral = 0;
        List<String> advice = new ArrayList<>();
        if (toolFortune == null) {
            SBSChat.send("  §7Tool: §fhold your farming tool and run this again");
        } else {
            toolGeneral = Math.max(0, toolFortune.general());
            CropType crop = toolFortune.crop();
            String cropName = crop == null ? "crop" : crop.name().charAt(0) + crop.name().substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
            SBSChat.send("  §7Tool §f" + FarmingText.strip(held.getHoverName().getString()) + " §6☘"
                    + FarmingText.shortNumber(toolGeneral)
                    + (toolFortune.cropSpecific() > 0 ? " §7+ §6" + FarmingText.shortNumber(toolFortune.cropSpecific())
                    + " §7" + cropName + " only" : ""));
            if (toolFortune.cropSpecific() <= 0) {
                advice.add("your tool has no " + cropName + "-only fortune - a crop-specific tool or its upgrades add it");
            }
        }

        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] names = {"Helmet", "Chestplate", "Leggings", "Boots"};
        double armour = 0;
        StringBuilder pieces = new StringBuilder();
        for (int i = 0; i < slots.length; i++) {
            double value = pieceFortune(player.getItemBySlot(slots[i]));
            if (value < 0) {
                advice.add("nothing worn as " + names[i].toLowerCase(Locale.ROOT));
                pieces.append(" §8").append(names[i]).append(" -");
                continue;
            }
            if (value == 0) {
                advice.add("your " + names[i].toLowerCase(Locale.ROOT) + " has no farming fortune");
            }
            armour += value;
            pieces.append(" §7").append(names[i]).append(" §6").append(FarmingText.shortNumber(value));
        }
        SBSChat.send("  §7Armour §6☘" + FarmingText.shortNumber(armour) + pieces);

        if (total >= 0) {
            double rest = total - toolGeneral - armour;
            SBSChat.send("  §7Pet, equipment, upgrades and the rest §6☘" + FarmingText.shortNumber(Math.max(0, rest))
                    + " §8(total minus tool and armour)"
                    + (rest < 0 ? " §c- tab and lore disagree, the tab may not have refreshed" : ""));
        }

        Data data = data();
        if (data != null && !data.breakdown.isEmpty()) {
            StringBuilder line = new StringBuilder("  §7Breakdown (menu, "
                    + FarmingText.duration(System.currentTimeMillis() - data.breakdownReadAt) + " ago):");
            for (var entry : data.breakdown.entrySet()) {
                line.append(" §f").append(entry.getKey()).append(" §6").append(FarmingText.shortNumber(entry.getValue()));
            }
            SBSChat.send(line.toString());
        }

        if (advice.isEmpty()) {
            SBSChat.send("  §aNo empty part found in tool and armour.");
        } else {
            SBSChat.send("  §eWorth looking at:");
            for (String a : advice) {
                SBSChat.send("   §7- " + a);
            }
        }
    }

    // ------------------------------------------------------------------ profile

    private Data data() {
        Data data = file.get();
        if (data != null && data.breakdown == null) {
            data.breakdown = new LinkedHashMap<>();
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
