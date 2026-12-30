/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.logic;

import sbs.modid.client.core.audio.SbsSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig.BetterChatSettings;
import sbs.modid.client.core.mixin.ChatComponentAccessor;
import sbs.modid.client.core.util.ChatDisplayRewrites;
import sbs.modid.client.social.chat.model.ChatSpamPreset;
import sbs.modid.client.social.chat.model.SpamFilterMode;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Better Chat: filters, compacts, timestamps and highlights the vanilla chat.
 *
 * <p><b>Ordering.</b> This runs from a mixin on {@link ChatComponent}'s private message-add funnel,
 * which the public entry methods call <b>after</b> the SBS chat parsers (fishing, collection, slayer,
 * party, quests, prices, …) have already read the ORIGINAL line at those public methods. So every
 * tracker still sees the untouched message; Better Chat only decides what is finally displayed –
 * hiding a "you caught X" line here never stops it being counted.
 *
 * <p>The transforms (timestamp / highlight) cancel the original add and re-insert a styled copy
 * through the same private funnel behind a {@link #reentrant} guard, so the re-add is displayed once
 * and is not re-parsed or re-transformed. The compactor rides the same path: it deletes the earlier
 * copy from the accessor's message list and lets the incoming one be added carrying the count, so a
 * repeat reappears at the bottom of the chat rather than silently ticking a number further up.
 *
 * <p><b>It also carries the other features' display rewrites</b> ({@link ChatDisplayRewrites}:
 * Text Editor, Streamer Mode redaction, Number Format, SBS badge), whether or not Better Chat itself
 * is switched on. They used to hook the public add methods and so reached the parsers - the ordering
 * between two injectors at one instruction is not Mixin's to promise. Running them from here makes
 * "parsers first, display second" a property of the call chain instead.
 */
public final class BetterChat {

    private static final BetterChat INSTANCE = new BetterChat();

    private static final DateTimeFormatter TIME_24H = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TIME_12H = DateTimeFormatter.ofPattern("h:mma", Locale.US);

    /**
     * How far back the compactor looks for an earlier copy of an incoming message. Repeats worth
     * stacking hardly ever arrive back-to-back – a boss telling you to switch attunement is separated
     * by damage lines, ability lines and everyone else's chatter – so "is this the line right above?"
     * misses nearly all of them. Bounded so an identical message from much earlier in the session is
     * left where it is instead of being dragged back down to the bottom of the chat.
     */
    private static final int COMPACT_LOOKBACK = 30;

    /** The {@code (xN)} suffix the compactor writes, and the pattern that reads it back off a line. */
    private static final java.util.regex.Pattern COUNT_SUFFIX =
            java.util.regex.Pattern.compile("^(.*) \\(x(\\d+)\\)$",
                    java.util.regex.Pattern.DOTALL);   // Hypixel sends whole boxes as one message with line breaks

    /**
     * What {@link #highlight} and {@link #applyTimestamp} put in front of a stored line, as it reads
     * once stripped: {@code "> "} and then {@code "[14:05] "} or {@code "[2:05pm] "}.
     */
    private static final java.util.regex.Pattern DISPLAY_PREFIX =
            java.util.regex.Pattern.compile("^(?:> )?(?:\\[\\d{1,2}:\\d{2}(?:am|pm)?] )?");

    /** True while re-adding a transformed message, so it passes straight through untouched. */
    private volatile boolean reentrant;

    /** The previewed chat was scrolled and has to go back to the newest line afterwards. */
    private boolean previewScrolled;
    private double previewRest;

    /** A framed announcement was just hidden, so the empty line that closes it goes too. */
    private boolean hideClosingBlank;

    /** Whether the line now at the funnel is Better Chat's own re-added copy. */
    public boolean reemitting() {
        return reentrant;
    }

    private BetterChat() {
    }

    public static BetterChat getInstance() {
        return INSTANCE;
    }

    private static BetterChatSettings cfg() {
        return ConfigManager.getInstance().get().betterChat;
    }

    /** The Hide-Chat keybind (from {@code CommandKeyMixin}); flips the unfocused-hide toggle. */
    public void onKeyPressed(int key) {
        BetterChatSettings cfg = cfg();
        if (cfg.hideChatKey == 0 || key != cfg.hideChatKey) {
            return;
        }
        cfg.hideWhenUnfocused = !cfg.hideWhenUnfocused;
        ConfigManager.getInstance().save();
        var player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendOverlayMessage(Component.literal(cfg.hideWhenUnfocused
                    ? "§7Chat hidden (unfocused)" : "§aChat shown"));
        }
    }

    /** The Chat Preview Key as a real key code; the unset default is the key labelled Y. */
    public static int previewKey() {
        int key = cfg().previewKey;
        return key == -1 ? sbs.modid.client.core.keybind.Glfw.ofLetter('Y') : key;
    }

    /** Whether the Chat Preview Key is held in game, so the HUD shows the chat as if it were open. */
    public boolean previewing() {
        return cfg().enabled && cfg().previewKey != 0
                && sbs.modid.client.core.api.ScreenAccess.current() == null
                && sbs.modid.client.core.keybind.Keys.isDown(previewKey());
    }

    /** A wheel notch while the Chat Preview Key is held. Returns whether the wheel was used up here. */
    public boolean scrollPreview(double scrollY) {
        if (!cfg().previewScroll || !previewing()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        double step = minecraft.hasShiftDown() ? 1.0 : cfg().previewScrollHalfLines / 2.0;
        // The chat only moves by whole lines, so half a line waits for the next notch the same way.
        previewRest = (previewRest * scrollY < 0 ? 0 : previewRest) + Math.clamp(scrollY, -1.0, 1.0) * step;
        int lines = (int) previewRest;
        previewRest -= lines;
        minecraft.gui.hud.getChat().scrollChat(lines);
        previewScrolled = true;
        return true;
    }

    /** Once per frame: a preview that ended leaves the chat at its newest line again. */
    public void afterPreview(ChatComponent chat) {
        if (previewScrolled && !previewing()) {
            previewScrolled = false;
            previewRest = 0;
            chat.resetChatScroll();
        }
    }

    /**
     * Messages (and wrapped lines) kept while Long Chat History is on. Not unlimited on purpose: a
     * GUI-scale change, a window resize and a chat-tab switch re-wrap the whole history in one frame,
     * and a day-long session on a spammy island would otherwise grow without bound. Ten thousand
     * lines is hours of Hypixel chat and still re-wraps in a single short frame.
     */
    static final int LONG_HISTORY_LIMIT = 10_000;

    /**
     * The chat's history cap, replacing vanilla's literal {@code 100} (from {@code BetterChatMixin},
     * once per added message - a field read, nothing more).
     */
    public int historyLimit(int vanillaLimit) {
        BetterChatSettings cfg = cfg();
        return cfg.enabled && cfg.longHistory ? Math.max(vanillaLimit, LONG_HISTORY_LIMIT) : vanillaLimit;
    }

    /** Whether the chat render should be skipped this frame (hide-when-unfocused). */
    public boolean shouldHideRender(ChatComponent chat) {
        BetterChatSettings cfg = cfg();
        return cfg.enabled && cfg.hideWhenUnfocused && !chat.isChatFocused() && !previewing();
    }

    /**
     * Decides the fate of one incoming message at the display funnel. Returns {@code true} to CANCEL
     * the vanilla add (the message was hidden, compacted into the previous line, or replaced by a
     * re-added styled copy); {@code false} to let the original display unchanged.
     */
    public boolean onAddMessage(ChatComponent chat, Component content, Object sig, Object source, Object tag) {
        if (reentrant) {
            return false;   // our own re-added styled copy: display it as-is
        }
        if (content == null) {
            return false;
        }

        // 0. The Ability Damage module owns its own lines and is NOT part of Better Chat, so it gets
        //    to hide them whether or not the Better Chat master toggle is on. The tracker has already
        //    recorded the hit by now (it parses at the public add methods, this is the funnel), and it
        //    checks its own mode before touching the text, so this stays free while it is off.
        if (sbs.modid.client.combat.damage.logic.AbilityDamageTracker.getInstance().shouldHide(content.getString())) {
            return true;
        }

        // 0b. The Sweep card owns the per-chop foraging lines on the same terms, and for the same
        //     reason gets to hide them whether or not Better Chat is on. The tracker has already
        //     recorded the chop by now, and it only ever claims a line it fully parsed.
        if (sbs.modid.client.skills.foraging.logic.SweepTracker.getInstance()
                .shouldHide(content.getString())) {
            return true;
        }

        // 0b2. Case Opening: the RNG Meter lines that would name the drop before the reels stop.
        if (sbs.modid.client.dungeons.casing.logic.RngMeterLines.shouldHide(content.getString())) {
            return true;
        }

        // 0c. Diana's own chatter - the arrow hint, the ability cooldown, "Warping...". Same terms
        //     again: the toolkit has already read the line, it only claims four exact shapes, and it
        //     answers to its own switch rather than to Better Chat's.
        String dianaLine = content.getString();
        if (sbs.modid.client.combat.diana.logic.DianaGuard.call(sbs.modid.client.combat.diana.logic.DianaGuard.Hook.CHAT_HIDE, dianaLine,
                () -> sbs.modid.client.combat.diana.logic.BurrowChat.getInstance().shouldHide(dianaLine),
                false)) {
            return true;
        }

        // 0d. Hide Low-Level Players: a public line from a player below the chosen SkyBlock level.
        //     Its own switch, not Better Chat's; the parsers have already read the line.
        if (sbs.modid.client.helper.hideplayers.logic.PlayerLevels.shouldHideChat(content)) {
            return true;
        }

        // 0e. Streamer Mode's Hide Officer Chat. Its own switch, not Better Chat's; read before the
        //     display rewrites, so a redacted name cannot change which channel the line belongs to.
        var streamer = ConfigManager.getInstance().get().streamer;
        if (sbs.modid.client.social.chat.model.ChatChannel.hiddenForStream(
                streamer.enabled, streamer.hideOfficerChat, content.getString())) {
            return true;
        }

        // 0f. Mute Don Expresso. Its own switch, so it works with Better Chat off.
        String original = strip(content.getString());
        if (ConfigManager.getInstance().get().betterChat.muteDonExpresso && isDonExpresso(original)) {
            return true;
        }

        // 1. The display rewrites (text rules, redaction, number format, SBS badge). They run here,
        //    below the parsers, and NOT as their own hooks on the public add methods - see
        //    ChatDisplayRewrites for what that cost. Unconditional: they are separate features and
        //    do not answer to the Better Chat switch, which is why this sits above the cfg check.
        Component display = ChatDisplayRewrites.apply(content);

        BetterChatSettings cfg = cfg();
        boolean mention = false;
        if (cfg.enabled) {
            // Everything below reads the line as it will be SHOWN, which is what a filter or a
            // mention rule is written against. The spam presets are the exception: they know Hypixel's
            // wording, which the player's own word rules and the number format change.
            String text = strip(display.getString());

            // 2. Filters – hide outright. Parsers already ran, so hiding costs no tracking.
            //    A spam preset set to Compact is not hidden but forced through the compactor below.
            boolean closingBlank = hideClosingBlank && original.isBlank();
            hideClosingBlank = false;
            if (closingBlank) {
                return true;
            }
            ChatSpamPreset preset = spamPreset(original, cfg);
            SpamFilterMode spam = preset == null ? SpamFilterMode.OFF : cfg.spamMode(preset);
            if (spam != SpamFilterMode.OFF) {
                preset.countHidden();
            }
            if (spam == SpamFilterMode.HIDE && preset == ChatSpamPreset.FIRE_SALE) {
                // Hypixel sends an empty line before and after it; both would be left behind.
                removeNewestIfBlank(chat);
                hideClosingBlank = true;
            }
            if (spam == SpamFilterMode.HIDE || isFiltered(text, cfg)) {
                return true;
            }

            // 3. Compactor – an earlier copy of this line is removed and this one carries its count.
            //    With Keep Repeated Messages the copy stays and only the count is taken from it; a
            //    spam filter set to Compact asked for one line and still gets it.
            //    A tree gift is never stacked: two gifts read alike and hold different rewards.
            int repeats = 0;
            //    Nor is a chest's reward block, for the same reason.
            Component folded = TreeGiftLine.isBar(text) ? takeBox(chat, cfg) : null;
            if (folded != null) {
                display = folded;
            } else if (cfg.compactTreeGifts && (TreeGiftLine.isGiftText(text) || insideTreeGift(chat))
                    || cfg.compactPowderChests && (ChestRewardLine.isTitle(text) || insideChestBlock(chat))) {
                repeats = 0;
            } else if (spam == SpamFilterMode.COMPACT) {
                repeats = earlierCopies(chat, text, true);
            } else if (cfg.compactor) {
                repeats = earlierCopies(chat, text, !cfg.keepRepeats);
            }

            // 4. Style the copy for display (timestamp + mention highlight + the repeat counter).
            display = applyTimestamp(display, cfg);
            mention = cfg.highlightMentions && mentions(text, cfg);
            if (mention) {
                display = highlight(display);
            }
            if (repeats > 0) {
                display = display.copy().append(Component.literal(" §7(x" + (repeats + 1) + ")"));
            }
        }

        if (mention && cfg.mentionSound) {
            var player = Minecraft.getInstance().player;
            if (player != null) {
                SbsSounds.play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.7f, 1.8f);
            }
        }

        if (display != content) {
            reentrant = true;
            try {
                ((ChatComponentAccessor) chat).skyblockSimplified$addMessage(display,
                        (net.minecraft.network.chat.MessageSignature) sig,
                        (GuiMessageSource) source, (GuiMessageTag) tag);
            } finally {
                reentrant = false;
            }
            return true;   // original cancelled, styled copy added
        }
        return false;      // nothing to change – let the original through
    }

    // ------------------------------------------------------------------ compactor

    /**
     * Finds the most recent earlier copy of {@code text} in the chat and returns how many repeats it
     * already stood for ({@code 0} = there was none). With {@code remove} that copy is taken out;
     * without it every copy stays, and the newest one carries the highest count. The caller re-adds
     * the incoming message carrying {@code that + 1}, which is what makes a repeat <i>resurface</i> at
     * the bottom of the chat instead of quietly ticking a counter somewhere further up: a line telling
     * you to act is worthless if you cannot see that it fired again.
     *
     * <p>The chat's own message list is the state – nothing is cached here, so the counter can never
     * drift out of step with what is on screen (a filtered or hidden message in between is simply not
     * in the list to be found).
     */
    private int earlierCopies(ChatComponent chat, String text, boolean remove) {
        if (!compactable(text)) {
            return 0;
        }
        ChatComponentAccessor access = (ChatComponentAccessor) chat;
        List<GuiMessage> all = access.skyblockSimplified$allMessages();
        int window = Math.min(all.size(), COMPACT_LOOKBACK);
        for (int i = 0; i < window; i++) {
            String existing = strip(all.get(i).content().getString());
            int repeats = repeatsOf(existing, text);
            if (repeats > 0) {
                if (!remove) {
                    return repeats;
                }
                GuiMessage removed = all.remove(i);
                // Drop just that message's wrapped lines. refreshTrimmedMessages() would re-wrap the
                // entire history with the font on every repeat - free at vanilla's 100 lines, a
                // visible hitch with Long Chat History's thousands.
                access.skyblockSimplified$trimmedMessages().removeIf(line -> line.parent() == removed);
                return repeats;
            }
        }
        return 0;
    }

    private static boolean insideTreeGift(ChatComponent chat) {
        return TreeGiftLine.insideGift(newest(chat, TreeGiftLine.LONGEST_GIFT));
    }

    private static boolean insideChestBlock(ChatComponent chat) {
        return ChestRewardLine.insideBlock(newest(chat, ChestRewardLine.LONGEST_BLOCK));
    }

    /** The newest messages as stored, newest first. */
    private static List<Component> newest(ChatComponent chat, int count) {
        List<GuiMessage> all = ((ChatComponentAccessor) chat).skyblockSimplified$allMessages();
        return all.subList(0, Math.min(all.size(), count)).stream().map(GuiMessage::content).toList();
    }

    /**
     * At a closing bar: takes the tree gift or chest block above it out of the chat and returns the one
     * line that replaces it, or {@code null} when those messages are neither ({@link TreeGiftLine},
     * {@link ChestRewardLine}) or its switch is off. The trackers read every line before this funnel,
     * so they have seen the box as it was sent.
     */
    private static Component takeBox(ChatComponent chat, BetterChatSettings cfg) {
        ChatComponentAccessor access = (ChatComponentAccessor) chat;
        List<GuiMessage> all = access.skyblockSimplified$allMessages();
        TreeGiftLine.Folded box = cfg.compactTreeGifts
                ? TreeGiftLine.compact(newest(chat, TreeGiftLine.LONGEST_GIFT), cfg.treeGiftRewards) : null;
        if (box == null && cfg.compactPowderChests) {
            box = ChestRewardLine.compact(newest(chat, ChestRewardLine.LONGEST_BLOCK), cfg.powderChestRewards);
        }
        if (box == null) {
            return null;
        }
        List<GuiMessage> above = List.copyOf(all.subList(0, box.messages()));
        all.subList(0, box.messages()).clear();
        // By identity: two boxes can hold messages that are equal.
        access.skyblockSimplified$trimmedMessages().removeIf(wrapped -> {
            for (GuiMessage gone : above) {
                if (wrapped.parent() == gone) {
                    return true;
                }
            }
            return false;
        });
        return box.line();
    }

    /**
     * Whether a line may be stacked at all. A line with no letter or digit in it - Hypixel's blank
     * spacer lines, a row of {@code ▬} - is layout, not a message, and is never stacked.
     *
     * <p>2026-12-01: the comparison below used to be {@code existing.endsWith(text)}, and every
     * string ends with the empty string. So each blank spacer line Hypixel sends deleted <i>whatever
     * line was above it</i> and took its place as {@code (x2)}. The Sphinx riddle is framed by blank
     * lines, which is how the question and answer C vanished from the chat while the solver, which
     * reads before this funnel, still saw all three.
     *
     * <p>Public and static so the rule can be tested without a chat to compact.
     */
    public static boolean compactable(String text) {
        if (text == null) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetterOrDigit(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a line already in the chat (colour-stripped, {@code (xN)} removed) is an earlier copy
     * of the incoming one.
     *
     * <p>Equal, or equal once the prefixes this class puts in front of a stored line - the mention
     * marker, then the timestamp - are taken off. Not "ends with": that let an incoming {@code 7}
     * swallow {@code A) 7}, and an empty line swallow anything (see {@link #compactable}).
     */
    public static boolean isCopyOf(String stored, String incoming) {
        if (stored == null || !compactable(incoming)) {
            return false;
        }
        return stored.equals(incoming) || withoutDisplayPrefix(stored).equals(incoming);
    }

    /**
     * How many repeats a stored line stands for when it is an earlier copy of {@code incoming}: the
     * number behind it, 1 without one, and {@code 0} when it is a different message.
     */
    public static int repeatsOf(String stored, String incoming) {
        java.util.regex.Matcher counted = COUNT_SUFFIX.matcher(stored);
        if (counted.matches() && isCopyOf(counted.group(1), incoming)) {
            return parseCount(counted.group(2));
        }
        return isCopyOf(stored, incoming) ? 1 : 0;
    }

    /** A stored line without the mention marker and timestamp this class put in front of it. */
    static String withoutDisplayPrefix(String stored) {
        return DISPLAY_PREFIX.matcher(stored).replaceFirst("");
    }

    private static int parseCount(String raw) {
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------ filters

    /** The spam preset that recognises {@code text}. Free while every preset is off: no pattern runs then. */
    private static ChatSpamPreset spamPreset(String text, BetterChatSettings cfg) {
        if (cfg.spamFilters == null
                || !cfg.spamFilters.containsValue(SpamFilterMode.HIDE)
                && !cfg.spamFilters.containsValue(SpamFilterMode.COMPACT)) {
            return null;
        }
        return ChatSpamPreset.match(text);
    }

    /** {@code [NPC] Don Expresso: MY FATHER WILL HEAR ABOUT THIS} - his lines, not a player quoting them. */
    static boolean isDonExpresso(String plain) {
        return plain.startsWith("[NPC] Don Expresso: ");
    }

    private static void removeNewestIfBlank(ChatComponent chat) {
        ChatComponentAccessor access = (ChatComponentAccessor) chat;
        List<GuiMessage> all = access.skyblockSimplified$allMessages();
        if (!all.isEmpty() && strip(all.getFirst().content().getString()).isBlank()) {
            GuiMessage removed = all.removeFirst();
            access.skyblockSimplified$trimmedMessages().removeIf(line -> line.parent() == removed);
        }
    }

    /** The free-text "Hide Containing" list. */
    private static boolean isFiltered(String text, BetterChatSettings cfg) {
        String lower = text.toLowerCase(Locale.ROOT);
        if (cfg.hideContaining != null && !cfg.hideContaining.isBlank()) {
            for (String needle : cfg.hideContaining.split(",")) {
                String trimmed = needle.trim().toLowerCase(Locale.ROOT);
                if (!trimmed.isEmpty() && lower.contains(trimmed)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ transforms

    private static Component applyTimestamp(Component content, BetterChatSettings cfg) {
        if (!cfg.timestamps) {
            return content;
        }
        String stamp = LocalTime.now().format(cfg.timestamps24h ? TIME_24H : TIME_12H)
                .toLowerCase(Locale.ROOT);
        return Component.literal("§8[" + stamp + "] §r").append(content);
    }

    private static Component highlight(Component content) {
        return Component.literal("§e§l> §r").append(content);
    }

    private static boolean mentions(String text, BetterChatSettings cfg) {
        String lower = text.toLowerCase(Locale.ROOT);
        var player = Minecraft.getInstance().player;
        if (player != null) {
            String name = player.getGameProfile().name().toLowerCase(Locale.ROOT);
            // Ignore your own outgoing messages ("You: ..." / "name: ..." where you are the sender
            // is fine to highlight too, but the common case is being pinged by others).
            if (lower.contains(name)) {
                return true;
            }
        }
        if (cfg.mentionWords != null && !cfg.mentionWords.isBlank()) {
            for (String word : cfg.mentionWords.split(",")) {
                String trimmed = word.trim().toLowerCase(Locale.ROOT);
                if (!trimmed.isEmpty() && lower.contains(trimmed)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ helpers

    private static String strip(String text) {
        return sbs.modid.client.core.util.PlainText.strip(text);
    }
}
