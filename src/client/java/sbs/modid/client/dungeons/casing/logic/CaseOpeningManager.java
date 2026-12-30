/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.casing.logic;

import net.minecraft.client.Minecraft;
import sbs.modid.client.dungeons.casing.render.CaseOpeningView;
import sbs.modid.client.dungeons.casing.ui.CaseOpeningScreen;
import sbs.modid.client.dungeons.casing.ui.RewardChestReveal;
import sbs.modid.client.dungeons.chest.DungeonChestValue;
import sbs.modid.client.dungeons.chest.DungeonChestValue.Loot;

import java.util.ArrayList;
import java.util.List;

/** The settings preview. Real chests are handled by {@link RewardChestReveal}. */
public final class CaseOpeningManager {

    /** Every second preview is a run without a jackpot. */
    private static boolean poor = true;

    private CaseOpeningManager() {
    }

    /** Shows a made-up M7 run at Croesus without its Emerald chest, so the look can be judged anywhere. */
    public static void preview() {
        poor = !poor;
        List<CaseOpeningView.Machine> machines = new ArrayList<>();
        for (String tier : RewardChestReveal.TIERS) {
            List<Loot> loot = switch (tier) {
                case "BEDROCK" -> poor ? List.of(loot("Enchanted Book (Rejuvenate III)", 1, 90_000),
                        loot("Fuming Potato Book", 1, 1_100_000), loot("Undead Essence", 60, 900),
                        loot("Wither Essence", 90, 3_000)) : List.of(loot("Dark Claymore", 1, 150_000_000), loot("Recombobulator 3000", 1, 8_000_000),
                        loot("Undead Essence", 60, 900), loot("Wither Essence", 90, 3_000));
                case "OBSIDIAN" -> List.of(poor ? loot("Hot Potato Book", 1, 90_000)
                        : loot("Recombobulator 3000", 1, 8_000_000), loot("Undead Essence", 40, 900),
                        loot("Wither Essence", 60, 3_000));
                default -> List.of(loot("Enchanted Book (Rejuvenate I)", 1, 17_000), loot("Undead Essence", 20, 900),
                        loot("Wither Essence", 15, 3_000));
            };
            long cost = 1_000_000L * RewardChestReveal.TIERS.indexOf(tier);
            machines.add(tier.equals("EMERALD") ? RewardChestReveal.missing("M7", tier)
                    : RewardChestReveal.machine("M7", tier, new DungeonChestValue.Chest(loot, cost), List.of()));
        }
        if (poor) {
            RewardChestReveal.nearMiss("M7", machines, true);
        }
        Minecraft.getInstance().setScreenAndShow(new CaseOpeningScreen(new CaseOpeningView(machines, true)));
    }

    private static Loot loot(String name, int count, long price) {
        return new Loot(name, count, price, "preview");
    }
}
