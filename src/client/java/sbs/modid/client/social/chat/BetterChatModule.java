/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.ui.settings.SettingRow;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.social.chat.model.ChatSpamPreset;
import sbs.modid.client.social.chat.model.ChestReward;
import sbs.modid.client.social.chat.model.SpamFilterMode;
import sbs.modid.client.social.chat.model.TreeGiftReward;

import java.util.ArrayList;
import java.util.List;

/**
 * Better Chat module (Party &amp; Chat): restyle, filter, compact and hide the vanilla chat. All of it
 * runs after the other SBS chat logic, so trackers keep seeing the original lines. Self-registered
 * via {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 */
public final class BetterChatModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public BetterChatModule() {
    }

    @Override
    public String id() {
        return "better_chat";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.PARTY_CHAT;
    }

    @Override
    public String displayName() {
        return "Better Chat";
    }

    @Override
    public String description() {
        return "Compact, timestamp, highlight, filter or hide your chat";
    }

    @Override
    public int accentColor() {
        return 0xFF7ED957;
    }

    private static SBSConfig.BetterChatSettings cfg() {
        return ConfigManager.getInstance().get().betterChat;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        List<SettingRow> rows = new ArrayList<>(List.of(
                SettingRow.toggle("Better Chat", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                        .describe("Chat quality-of-life: stack repeated messages, timestamps, "
                                + "mention highlights and spam filters. Everything here only "
                                + "changes what YOU see - the messages still reach every tracker."),
                SettingRow.label("Runs after all other chat logic, so trackers stay correct"),

                SettingRow.toggle("Compact Duplicates (xN)", () -> cfg().compactor,
                        () -> { cfg().compactor = !cfg().compactor; save(); })
                        .describe("A repeated message is shown once with a counter (x3) instead of "
                                + "filling the chat. It still stacks when other lines arrive in "
                                + "between - the repeat moves back down to the newest position "
                                + "with its count raised, so you can see it fired again."),
                SettingRow.toggle("Keep Repeated Messages", () -> cfg().keepRepeats,
                        () -> { cfg().keepRepeats = !cfg().keepRepeats; save(); })
                        .disabledWhile(() -> !cfg().enabled || !cfg().compactor,
                                "Needs Better Chat and Compact Duplicates")
                        .describe("Nothing is removed: every repeat stays where it is, and each new "
                                + "one only gets its number (x2, x3, ...) behind it. A spam filter "
                                + "set to Compact still stacks into one line. Default: off."),
                SettingRow.toggle("Compact Tree Gifts", () -> cfg().compactTreeGifts,
                        () -> { cfg().compactTreeGifts = !cfg().compactTreeGifts; save(); })
                        .disabledWhile(() -> !cfg().enabled, "Needs Better Chat")
                        .describe("The box after felling a tree becomes one line, for example \"Tree "
                                + "Gift: Fig Tree 100% (+5 rewards)\". Point at it with the chat open to "
                                + "see every reward. A gift with a line the mod does not know yet stays "
                                + "as it is. Default: off."),

                SettingRow.toggle("Compact Powder Chests", () -> cfg().compactPowderChests,
                        () -> { cfg().compactPowderChests = !cfg().compactPowderChests; save(); })
                        .disabledWhile(() -> !cfg().enabled, "Needs Better Chat")
                        .describe("The rewards of a treasure chest in the Crystal Hollows become one line, "
                                + "for example \"Chest Lockpicked (3 rewards) Gemstone Powder x1,361\". "
                                + "Point at it to see every reward; pick further down which ones are "
                                + "written out. A chest with a line the mod does not know stays as it "
                                + "is. Default: off."),

                SettingRow.toggle("Long Chat History", () -> cfg().longHistory,
                        () -> { cfg().longHistory = !cfg().longHistory; save(); })
                        .describe("Keeps up to 10,000 chat lines instead of Minecraft's 100, so you "
                                + "can scroll back through everything since you joined - across "
                                + "lobby and island switches. It is cleared when you leave the "
                                + "server or restart the game; nothing is saved to disk."),

                SettingRow.toggle("Profile Mode Symbols", () -> cfg().modeSymbols,
                        () -> { cfg().modeSymbols = !cfg().modeSymbols; save(); })
                        .disabledWhile(() -> !cfg().enabled, "Needs Better Chat")
                        .describe("Puts the symbol for Ironman, Bingo or Stranded "
                                + "behind a player's name in chat. It is read from the tab list, so only "
                                + "players who were in one of your lobbies since you started the game "
                                + "have one. Default: on."),
                SettingRow.toggle("No Space Before Symbol", () -> cfg().modeSymbolsNoSpace,
                        () -> { cfg().modeSymbolsNoSpace = !cfg().modeSymbolsNoSpace; save(); })
                        .disabledWhile(() -> !cfg().enabled || !cfg().modeSymbols,
                                "Needs Better Chat and Profile Mode Symbols")
                        .describe("Puts the Ironman, Bingo or Stranded symbol right behind the name, "
                                + "without a space between them. Applies to new lines. Default: off."),

                SettingRow.button("Rename Words...",
                        () -> net.minecraft.client.Minecraft.getInstance().setScreenAndShow(
                                new sbs.modid.client.ui.screen.TextEditorScreen(
                                        net.minecraft.client.Minecraft.getInstance().gui.screen())))
                        .describe("Your own word list: \"Enchanted Stone\" can read \"Estone\". It applies "
                                + "to chat, item names, tooltips and every other text on screen, also "
                                + "with Better Chat off. Only you see it; what you send stays as typed."),

                SettingRow.toggle("Mute Don Expresso", () -> cfg().muteDonExpresso,
                        () -> { cfg().muteDonExpresso = !cfg().muteDonExpresso; save(); })
                        .describe("Hides everything Don Expresso in the Dwarven Village shouts. Works "
                                + "with Better Chat off too. Default: on."),

                SettingRow.toggle("Timestamps", () -> cfg().timestamps,
                        () -> { cfg().timestamps = !cfg().timestamps; save(); })
                        .describe("Puts the clock time in front of every chat message."),
                SettingRow.toggle("24-Hour Time", () -> cfg().timestamps24h,
                        () -> { cfg().timestamps24h = !cfg().timestamps24h; save(); })
                        .describe("Timestamps as 21:30 instead of 9:30 PM."),

                SettingRow.toggle("Highlight Mentions", () -> cfg().highlightMentions,
                        () -> { cfg().highlightMentions = !cfg().highlightMentions; save(); })
                        .describe("Colors messages containing your name (or your extra words) so "
                                + "being spoken to stands out from the scroll."),
                SettingRow.text("Mention Words", "extra words, comma-separated", 128,
                        () -> cfg().mentionWords == null ? "" : cfg().mentionWords,
                        v -> { cfg().mentionWords = v == null ? "" : v; save(); })
                        .describe("Extra words that count as mentioning you, separated by commas "
                                + "- nicknames, your guild tag, an item you are selling."),
                SettingRow.soundToggle("Mention Sound", () -> cfg().mentionSound,
                        () -> { cfg().mentionSound = !cfg().mentionSound; save(); })
                        .describe("Plays a ping when a mention arrives."),

                SettingRow.toggle("Hide Chat (unfocused)", () -> cfg().hideWhenUnfocused,
                        () -> { cfg().hideWhenUnfocused = !cfg().hideWhenUnfocused; save(); })
                        .describe("Hides the chat completely while you are not typing in it - a "
                                + "clean screen, chat appears when you press T."),
                SettingRow.holdKeybind("Chat Preview Key", sbs.modid.client.social.chat.logic.BetterChat::previewKey,
                        key -> { cfg().previewKey = key; save(); })
                        .describe("Hold it in game to see the whole chat, older lines included, without "
                                + "opening it - you keep moving. Also shows a hidden chat. Needs Better "
                                + "Chat. Click the row, press a key; Esc unbinds. Default: Y."),
                SettingRow.toggle("Scroll In Preview", () -> cfg().previewScroll,
                        () -> { cfg().previewScroll = !cfg().previewScroll; save(); })
                        .disabledWhile(() -> !cfg().enabled || cfg().previewKey == 0,
                                "Needs Better Chat and a Chat Preview Key")
                        .describe("While you hold the preview key, the mouse wheel moves through older "
                                + "messages, with Shift one line at a time. Letting go returns to the "
                                + "newest line. Off: the wheel keeps switching your hotbar. Default: on."),
                SettingRow.halfStepSlider("Preview Lines per Scroll", 1, 40, () -> cfg().previewScrollHalfLines,
                        value -> { cfg().previewScrollHalfLines = value; save(); }, "")
                        .disabledWhile(() -> !cfg().enabled || !cfg().previewScroll,
                                "Needs Better Chat and Scroll In Preview")
                        .describe("How many lines one notch of the mouse wheel moves the previewed chat. "
                                + "0.5 is one line every second notch. Default: 3."),
                SettingRow.keybind("Hide Chat Key", () -> cfg().hideChatKey,
                        key -> { cfg().hideChatKey = key; save(); })
                        .describe("A key that hides and shows the chat on demand. Click the row, "
                                + "press a key; Esc unbinds.")));

        rows.add(SettingRow.label("Written out in the tree gift line (the hover always shows all):"));
        for (TreeGiftReward reward : TreeGiftReward.values()) {
            rows.add(treeGiftRow(reward));
        }
        rows.add(SettingRow.label("Written out in the powder chest line (the hover always shows all):"));
        for (ChestReward reward : ChestReward.values()) {
            rows.add(powderChestRow(reward));
        }
        rows.add(SettingRow.label("Chat Spam Filters (still counted by every tracker, just not shown):"));
        for (ChatSpamPreset preset : ChatSpamPreset.values()) {
            rows.add(spamFilterRow(preset));
        }
        rows.add(SettingRow.text("Hide Containing", "text, comma-separated", 256,
                        () -> cfg().hideContaining == null ? "" : cfg().hideContaining,
                        v -> { cfg().hideContaining = v == null ? "" : v; save(); })
                        .describe("Your own filters: any message containing one of these "
                                + "comma-separated texts is hidden. The messages still count for "
                                + "every tracker - they are only not drawn."));
        return rows;
    }

    /** Whether one reward is written out in the compact tree gift line. */
    private static SettingRow treeGiftRow(TreeGiftReward reward) {
        boolean other = reward == TreeGiftReward.OTHER;
        return SettingRow.toggle("Tree Gift: " + reward.label,
                        () -> cfg().treeGiftRewards != null && cfg().treeGiftRewards.contains(reward.id),
                        () -> {
                            if (cfg().treeGiftRewards == null) {
                                cfg().treeGiftRewards = new java.util.LinkedHashSet<>();
                            }
                            if (!cfg().treeGiftRewards.remove(reward.id)) {
                                cfg().treeGiftRewards.add(reward.id);
                            }
                            save();
                        })
                .anchor("tree_gift_" + reward.id)
                .disabledWhile(() -> !cfg().enabled || !cfg().compactTreeGifts,
                        "Needs Better Chat and Compact Tree Gifts")
                .describe(other
                        ? "Writes every reward that is not in this list into the line, rare ones "
                                + "included. Default: on."
                        : "Writes the " + reward.label + " of a gift into the line. Default: off.");
    }

    /** Whether one kind of reward is written out in the compact powder chest line. */
    private static SettingRow powderChestRow(ChestReward reward) {
        return SettingRow.toggle("Powder Chest: " + reward.label,
                        () -> cfg().powderChestRewards != null && cfg().powderChestRewards.contains(reward.id),
                        () -> {
                            if (cfg().powderChestRewards == null) {
                                cfg().powderChestRewards = new java.util.LinkedHashSet<>();
                            }
                            if (!cfg().powderChestRewards.remove(reward.id)) {
                                cfg().powderChestRewards.add(reward.id);
                            }
                            save();
                        })
                .anchor("powder_chest_" + reward.id)
                .disabledWhile(() -> !cfg().enabled || !cfg().compactPowderChests,
                        "Needs Better Chat and Compact Powder Chests")
                .describe(switch (reward) {
                    case OTHER -> "Writes every reward that is not in this list into the line, rare ones "
                            + "included. Default: on.";
                    case POWDER -> "Writes the powder of a chest into the line. Default: on.";
                    default -> "Writes the " + reward.label.toLowerCase(java.util.Locale.ROOT)
                            + " of a chest into the line. Default: off.";
                });
    }

    /**
     * Off / Hide / Compact for one preset. The label carries this session's count as of the page
     * opening - a number, never the lines themselves.
     */
    public static SettingRow spamFilterRow(ChatSpamPreset preset) {
        int hidden = preset.hiddenThisSession();
        String label = hidden > 0 ? preset.label + " (" + hidden + " this session)" : preset.label;
        SettingRow row = SettingRow.segmented(label, SpamFilterMode.LABELS,
                        () -> cfg().spamMode(preset).ordinal(),
                        index -> {
                            SpamFilterMode mode = SpamFilterMode.values()[index];
                            if (mode == SpamFilterMode.OFF) {
                                cfg().spamFilters.remove(preset.id);
                            } else {
                                cfg().spamFilters.put(preset.id, mode);
                            }
                            save();
                        })
                .describe(preset.description + " Hide removes it; Compact stacks repeats into one "
                        + "line with a counter. Trackers still read every line. Default: Off.")
                .anchor("spam_filter_" + preset.id, SettingRow.slug(preset.label));
        if (preset == ChatSpamPreset.ABILITY_DAMAGE) {
            // The Ability Damage page decides first: only what it leaves in chat ever gets here.
            row.disabledWhile(() -> ConfigManager.getInstance().get().abilityDamage.mode
                            != sbs.modid.client.combat.damage.model.AbilityDamageMode.CHAT,
                    "The Ability Damage page already takes these lines out of chat");
        }
        return row;
    }
}
