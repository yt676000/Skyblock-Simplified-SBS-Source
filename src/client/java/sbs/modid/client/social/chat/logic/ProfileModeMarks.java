/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.social.chat.logic;

import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.tab.TabWidgets;
import sbs.modid.client.core.util.StyledText;
import sbs.modid.client.helper.hideplayers.model.SkyBlockLevelText;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The profile-mode symbol (Ironman, Bingo, Stranded) behind a speaker's name in chat.
 *
 * <p>Hypixel shows it in the tab list only ({@code [250] Name ♔♲}); a chat line carries just the emblem
 * the player picked. So the modes are read off the tab rows, kept in memory by name, and never stored
 * or sent. Somebody who has not been in your lobby's tab list this session gets no symbol.
 *
 * <p>{@code ♲} and {@code Ⓑ} are {@code CONFIRMED} from the instance logs. {@code ☀} for Stranded is
 * {@code ESTIMATED}, and the same character is also an emblem anyone can buy. Public lines show the
 * picked emblem, so there a {@code ☀} that is missing from the line must be the mode; other channels
 * show no emblem, so Stranded is left out there rather than guessed.
 */
public final class ProfileModeMarks {

    /** The modes Hypixel marks, with the colour the symbol is drawn in. */
    public enum Mode {
        IRONMAN("♲", "§7"),
        BINGO("Ⓑ", "§9"),
        STRANDED("☀", "§a");

        final String symbol;
        final String colour;

        Mode(String symbol, String colour) {
            this.symbol = symbol;
            this.colour = colour;
        }
    }

    /**
     * The name in front of the first colon, behind nothing but tags: a clock time another feature put
     * there, level, channel, emblem, rank. The level can be missing, since Hypixel lets a player hide it.
     * Whether it is a player is decided by the tab list, so a loose shape does no harm. Not an NPC.
     */
    private static final Pattern SPEAKER = Pattern.compile(
            "^(?!\\[NPC])(?:(?:\\[[^\\]]{1,16}]|(?:Party|Guild|Officer|Co-op) >|From|To|\\d{1,2}:\\d{2}(?::\\d{2})?"
                    + "|[^\\s\\w\\[]{1,4}) ?)*+(?<![\\w])(\\w{1,16})(?: [^\\s\\w\\[:]{1,4})?(?: \\[[^\\]]{1,12}])?: ?");

    private static final Pattern LEVEL = Pattern.compile("\\[\\d{1,3}] ");

    /** Names kept at most; a long session walks past a lot of lobbies. */
    private static final int MAX_NAMES = 4_000;

    private static final Map<String, Mode> byName = new HashMap<>();
    private static int readRevision = -1;

    private ProfileModeMarks() {
    }

    /** {@code line} with the speaker's mode behind the name, or the same object. */
    public static Component decorate(Component line) {
        SBSConfig.BetterChatSettings cfg = ConfigManager.getInstance().get().betterChat;
        if (!cfg.enabled || !cfg.modeSymbols) {
            return line;
        }
        int revision = TabWidgets.revision();
        if (revision != readRevision) {
            readRevision = revision;
            learn(TabWidgets.lines(), byName);
        }
        return mark(line, byName, cfg.modeSymbolsNoSpace ? "" : " ");
    }

    /** Updates {@code modes} from the tab rows; a listed player without a symbol is forgotten. */
    static void learn(List<String> rows, Map<String, Mode> modes) {
        if (modes.size() > MAX_NAMES) {
            modes.clear();
        }
        for (String row : rows) {
            SkyBlockLevelText.Speaker player = SkyBlockLevelText.tabPlayer(row);
            if (player == null) {
                continue;
            }
            Mode mode = modeOf(row, player.name());
            String key = player.name().toLowerCase(Locale.ROOT);
            if (mode == null) {
                modes.remove(key);
            } else {
                modes.put(key, mode);
            }
        }
    }

    /** The mode symbol anywhere behind the name: an emblem may stand before it, a faction after it. */
    static Mode modeOf(String row, String name) {
        String behind = row.substring(row.indexOf(name) + name.length());
        for (Mode mode : Mode.values()) {
            if (behind.contains(mode.symbol)) {
                return mode;
            }
        }
        return null;
    }

    /** @param gap what stands between the name and the symbol: a space, or nothing */
    static Component mark(Component line, Map<String, Mode> modes, String gap) {
        if (modes.isEmpty()) {
            return line;
        }
        StyledText.Flat flat = StyledText.Flat.of(line);
        String plain = flat.plain();
        Matcher speaker = SPEAKER.matcher(plain);
        if (!speaker.find()) {
            return line;
        }
        Mode mode = modes.get(speaker.group(1).toLowerCase(Locale.ROOT));
        if (mode == null || mode == Mode.STRANDED
                && (!LEVEL.matcher(plain.substring(0, speaker.start(1))).find()
                        || plain.substring(0, speaker.end()).contains(mode.symbol))) {
            return line;
        }
        // A span replaces, so the name's last letter goes in again in front of the symbol.
        int end = speaker.end(1);
        return flat.rebuild(List.of(new StyledText.Span(end - 1, end,
                plain.charAt(end - 1) + gap + mode.colour + mode.symbol)));
    }
}
