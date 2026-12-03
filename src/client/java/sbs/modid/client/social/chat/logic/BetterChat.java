/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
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
            java.util.regex.Pattern.compile("^(.*) \\(x(\\d+)\\)$");

    /**
     * What {@link #highlight} and {@link #applyTimestamp} put in front of a stored line, as it reads
     * once stripped: {@code "> "} and then {@code "[14:05] "} or {@code "[2:05pm] "}.
     */
    private static final java.util.regex.Pattern DISPLAY_PREFIX =
            java.util.regex.Pattern.compile("^(?:> )?(?:\\[\\d{1,2}:\\d{2}(?:am|pm)?] )?");

    /** True while re-adding a transformed message, so it passes straight through untouched. */
    private volatile boolean reentrant;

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
        return cfg.enabled && cfg.hideWhenUnfocused && !chat.isChatFocused();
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

        // 1. The display rewrites (text rules, redaction, number format, SBS badge). They run here,
        //    below the parsers, and NOT as their own hooks on the public add methods - see
        //    ChatDisplayRewrites for what that cost. Unconditional: they are separate features and
        //    do not answer to the Better Chat switch, which is why this sits above the cfg check.
        Component display = ChatDisplayRewrites.apply(content);

        BetterChatSettings cfg = cfg();
        boolean mention = false;
        if (cfg.enabled) {
            // Everything below reads the line as it will be SHOWN, which is what a filter or a
            // mention rule is written against.
            String text = strip(display.getString());

            // 2. Filters – hide outright. Parsers already ran, so hiding costs no tracking.
            //    A spam preset set to Compact is not hidden but forced through the compactor below.
            SpamFilterMode spam = spamMode(text, cfg);
            if (spam == SpamFilterMode.HIDE || isFiltered(text, cfg)) {
                return true;
            }

            // 3. Compactor – an earlier copy of this line is removed and this one carries its count.
            int repeats = cfg.compactor || spam == SpamFilterMode.COMPACT ? takeEarlierCopy(chat, text) : 0;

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
     * Removes the most recent earlier copy of {@code text} from the chat and returns how many repeats
     * it already stood for ({@code 0} = there was none, so nothing was removed). The caller re-adds
     * the incoming message carrying {@code that + 1}, which is what makes a repeat <i>resurface</i> at
     * the bottom of the chat instead of quietly ticking a counter somewhere further up: a line telling
     * you to act is worthless if you cannot see that it fired again.
     *
     * <p>The chat's own message list is the state – nothing is cached here, so the counter can never
     * drift out of step with what is on screen (a filtered or hidden message in between is simply not
     * in the list to be found).
     */
    private int takeEarlierCopy(ChatComponent chat, String text) {
        if (!compactable(text)) {
            return 0;
        }
        ChatComponentAccessor access = (ChatComponentAccessor) chat;
        List<GuiMessage> all = access.skyblockSimplified$allMessages();
        int window = Math.min(all.size(), COMPACT_LOOKBACK);
        for (int i = 0; i < window; i++) {
            String existing = strip(all.get(i).content().getString());
            java.util.regex.Matcher counted = COUNT_SUFFIX.matcher(existing);
            int repeats = 1;
            if (counted.matches()) {
                existing = counted.group(1);
                repeats = parseCount(counted.group(2));
            }
            if (isCopyOf(existing, text)) {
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
        return stored.equals(incoming) || DISPLAY_PREFIX.matcher(stored).replaceFirst("").equals(incoming);
    }

    private static int parseCount(String raw) {
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------ filters

    /**
     * The mode of the spam preset that recognises {@code text}, counting the line when it acts. Free
     * while every preset is off: no pattern runs then.
     */
    private static SpamFilterMode spamMode(String text, BetterChatSettings cfg) {
        if (cfg.spamFilters == null
                || !cfg.spamFilters.containsValue(SpamFilterMode.HIDE)
                && !cfg.spamFilters.containsValue(SpamFilterMode.COMPACT)) {
            return SpamFilterMode.OFF;
        }
        ChatSpamPreset preset = ChatSpamPreset.match(text);
        if (preset == null) {
            return SpamFilterMode.OFF;
        }
        SpamFilterMode mode = cfg.spamMode(preset);
        if (mode != SpamFilterMode.OFF) {
            preset.countHidden();
        }
        return mode;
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
