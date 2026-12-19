/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.dailies.logic;

import net.minecraft.network.chat.Component;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.tab.TabWidgets;
import sbs.modid.client.core.tick.Island;
import sbs.modid.client.core.tick.TickContext;
import sbs.modid.client.core.tick.TickContexts;
import sbs.modid.client.dungeons.events.ChatPatternRegistry;
import sbs.modid.client.helper.bingo.logic.BingoProfile;
import sbs.modid.client.helper.bingo.logic.BingoStore;
import sbs.modid.client.helper.bingo.model.BingoCard;
import sbs.modid.client.helper.dailies.model.DailyState;
import sbs.modid.client.helper.dailies.model.DailyTask;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps today's checklist current and publishes the card's rows.
 *
 * <p>Sources, strongest first: the tab rows ({@link DailyTabParser}, re-read only when
 * {@link TabWidgets#revision()} moves), the island ({@link Island#RIFT} counts as today's Rift visit),
 * then chat ({@link DailyChatParser}, unverified). Bingo is not stored here: its open goals are counted
 * from {@link BingoStore}'s card on a Bingo profile.
 *
 * <p>WARM, at most once a second: everything the card draws is built here into {@link #rows()}, an
 * immutable list behind a volatile field; the HUD only draws it.
 */
public final class DailyChecklistTracker {

    /** One card row, display-ready. */
    public record Row(String label, String value, boolean done) {
    }

    private static final int TICKS_PER_REFRESH = 20;
    private static final Pattern CHAT = Pattern.compile(
            "^(?=\\[NPC] (?:Puzzler|Fetchur):|.*QUEST COMPLETE).*");

    private int ticks;
    private int tabRevision = Integer.MIN_VALUE;
    private final Set<String> loggedNearMiss = new HashSet<>();
    private volatile List<Row> rows;

    private static final DailyChecklistTracker INSTANCE = new DailyChecklistTracker();

    private DailyChecklistTracker() {
        ChatPatternRegistry.getInstance().register(CHAT, this::onChat, "dailies: completion");
    }

    public static DailyChecklistTracker getInstance() {
        return INSTANCE;
    }

    public static boolean on() {
        return cfg().enabled;
    }

    private static SBSConfig.DailyChecklistSettings cfg() {
        return ConfigManager.getInstance().get().dailyChecklist;
    }

    /**
     * The rows to draw: empty when every shown row is finished and hidden, null while the profile is
     * not known yet (nothing to draw). Any thread.
     */
    public List<Row> rows() {
        return rows;
    }

    // ------------------------------------------------------------------ tick

    /** Client tick, gated on SkyBlock and the toggle. */
    public void tick() {
        if (++ticks < TICKS_PER_REFRESH) {
            return;
        }
        ticks = 0;
        long now = System.currentTimeMillis();
        DailyState state = DailyChecklistStore.getInstance().state(DailyReset.dayKey(now));
        if (state == null) {
            rows = null;
            return;
        }
        boolean changed = false;
        int revision = TabWidgets.revision();
        if (revision != tabRevision) {
            tabRevision = revision;
            changed |= apply(state, DailyTabParser.parse(TabWidgets.lines()));
        }
        TickContext context = TickContexts.current();
        if (context != null && context.on(Island.RIFT)) {
            changed |= state.set(DailyTask.RIFT, true);
        }
        if (changed) {
            DailyChecklistStore.getInstance().save();
        }
        rows = build(state, cfg(), bingoOpen(now));
    }

    /** Applies a tab read to {@code state}; true when anything changed. Package-private for tests. */
    static boolean apply(DailyState state, DailyTabParser.Observation seen) {
        boolean changed = false;
        if (seen.puzzlerDone() != null) {
            changed |= state.set(DailyTask.PUZZLER, seen.puzzlerDone());
        }
        if (seen.fetchurDone() != null) {
            changed |= state.set(DailyTask.FETCHUR, seen.fetchurDone());
        }
        if (seen.crimsonDone() >= 0) {
            changed |= state.setCrimson(seen.crimsonDone());
        }
        return changed;
    }

    /** Open Bingo goals on this month's card, or -1 when there is no card to count. */
    private static int bingoOpen(long now) {
        if (!BingoProfile.getInstance().onBingo()) {
            return -1;
        }
        BingoCard card = BingoStore.getInstance().card();
        if (card == null || !card.current(now)) {
            return -1;
        }
        int open = 0;
        for (BingoCard.Goal goal : card.goals) {
            if (!goal.done && !goal.community) {
                open++;
            }
        }
        return open;
    }

    /** The card's rows for {@code state}. Package-private for tests. */
    static List<Row> build(DailyState state, SBSConfig.DailyChecklistSettings cfg, int bingoOpen) {
        List<Row> out = new ArrayList<>(5);
        if (cfg.showCrimson) {
            int done = Math.max(0, state.crimsonDone);
            String value = state.crimsonDone < 0 ? "?/" + DailyState.CRIMSON_TOTAL
                    : done + "/" + DailyState.CRIMSON_TOTAL;
            add(out, cfg, DailyTask.CRIMSON_QUESTS.label, value, state.done(DailyTask.CRIMSON_QUESTS));
        }
        if (cfg.showPuzzler) {
            addFlag(out, cfg, state, DailyTask.PUZZLER);
        }
        if (cfg.showFetchur) {
            addFlag(out, cfg, state, DailyTask.FETCHUR);
        }
        if (cfg.showRift) {
            addFlag(out, cfg, state, DailyTask.RIFT);
        }
        if (cfg.showBingo && bingoOpen >= 0) {
            add(out, cfg, DailyTask.BINGO.label, bingoOpen == 0 ? "done" : bingoOpen + " open", bingoOpen == 0);
        }
        return List.copyOf(out);
    }

    private static void addFlag(List<Row> out, SBSConfig.DailyChecklistSettings cfg, DailyState state,
                                DailyTask task) {
        boolean done = state.done(task);
        add(out, cfg, task.label, done ? "done" : "open", done);
    }

    private static void add(List<Row> out, SBSConfig.DailyChecklistSettings cfg, String label, String value,
                            boolean done) {
        if (!done || !cfg.hideDone) {
            out.add(new Row(label, value, done));
        }
    }

    // ------------------------------------------------------------------ chat

    private void onChat(Matcher matcher, Component raw) {
        if (!on()) {
            return;
        }
        String line = matcher.group();
        DailyTask task = DailyChatParser.match(line);
        if (task == null) {
            if (DailyChatParser.nearMiss(line) && loggedNearMiss.size() < 30 && loggedNearMiss.add(line)) {
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dailies] unmatched chat: {}", line);
            }
            return;
        }
        DailyState state = DailyChecklistStore.getInstance()
                .state(DailyReset.dayKey(System.currentTimeMillis()));
        if (state == null) {
            return;
        }
        boolean changed = task == DailyTask.CRIMSON_QUESTS
                ? state.setCrimson(Math.max(0, state.crimsonDone) + 1)
                : state.set(task, true);
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Dailies] {} done from chat (pattern unverified)", task);
        if (changed) {
            DailyChecklistStore.getInstance().save();
            ticks = TICKS_PER_REFRESH;   // rebuild the rows on the next tick
        }
    }
}
