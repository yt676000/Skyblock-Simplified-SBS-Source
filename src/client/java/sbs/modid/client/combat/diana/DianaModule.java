/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana;

import sbs.modid.client.combat.diana.logic.DianaHudLayout;
import sbs.modid.client.combat.diana.logic.DianaTracker;
import sbs.modid.client.combat.diana.logic.WarpSuggestion;
import sbs.modid.client.combat.diana.model.HubWarp;
import sbs.modid.client.combat.diana.model.LootPriceSource;
import sbs.modid.client.combat.diana.model.DianaHudLine.LegacySwitch;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.core.api.GuiStateManager;
import sbs.modid.client.core.alert.AlertChannelRows;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.module.ModuleGroup;
import sbs.modid.client.core.module.SbsModule;
import sbs.modid.client.ui.settings.SettingRow;

import java.util.ArrayList;
import java.util.List;

/**
 * Diana (Combat): the Mythological Ritual - burrows found, guesses fitted, chains counted, rare
 * creatures called out.
 *
 * <p>The runtime lives in {@code logic/} and {@code render/}; this class is the settings page and
 * nothing else. Self-registered via {@code META-INF/services/sbs.modid.client.core.module.SbsModule}.
 *
 * <h2>Ships off, and the page says why</h2>
 *
 * <p>Two independent reasons, and the player should meet both before switching it on. It paints the
 * world and can be made to write into party chat, which is a thing to opt into rather than to
 * discover. And <b>nothing behind it has been verified against this client</b>: every particle shape
 * it matches, the box it casts rays inside, the curve it extrapolates along and the four creature
 * names it watches for all came from a description of a different client generation. The page says
 * so, and the debug switch is what turns one session in game into a correction.
 *
 * <h2>What it deliberately will not do</h2>
 *
 * <p>Two of this feature's obvious conveniences were first left out on purpose - sending the
 * Sphinx's answer and taking the best warp - and both were later added on the maintainer's request,
 * each off by default and one command per player action. The reasoning for and against stays in
 * {@code SPEC_DIANA.md} section 8 and on {@code SphinxAnswers} and {@code WarpSuggestion}.
 */
public final class DianaModule implements SbsModule {

    /** ServiceLoader needs a public no-arg constructor. */
    public DianaModule() {
    }

    @Override
    public String id() {
        return "diana";
    }

    @Override
    public ModuleGroup group() {
        return ModuleGroup.COMBAT;
    }

    @Override
    public String displayName() {
        return "Diana";
    }

    @Override
    public String description() {
        return "Mythological Ritual: burrows, guesses, chains and rare creatures";
    }

    @Override
    public int accentColor() {
        return 0xFFFFD65A;
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    public List<SettingRow> settings() {
        List<SettingRow> rows = new ArrayList<>();

        rows.add(SettingRow.toggle("Diana Toolkit", () -> cfg().enabled,
                        () -> { cfg().enabled = !cfg().enabled; save(); })
                .describe("Everything below, in the Hub, while Diana holds the perk as Mayor or "
                        + "Minister - or while Jerry has borrowed it and you are carrying a spade. "
                        + "Off everywhere else, so it costs nothing the rest of the year."));

        rows.add(SettingRow.label("§8Unverified against this client - see the Debug rows below."));

        // --- Burrow detection ---
        rows.add(SettingRow.label("§bBurrows"));

        rows.add(SettingRow.toggle("Detect Nearby Burrows", () -> cfg().detectBurrows,
                        () -> { cfg().detectBurrows = !cfg().detectBurrows; save(); })
                .describe("Reads the particles Hypixel draws over a burrow and remembers where it "
                        + "is and what kind it is. Everything else here is built on this."));

        rows.add(SettingRow.toggle("Burrow Waypoints", () -> cfg().burrowWaypoints,
                        () -> { cfg().burrowWaypoints = !cfg().burrowWaypoints; save(); })
                .describe("Marks each known burrow in the world with its distance."));

        rows.add(SettingRow.toggle("Burrow Pointer Line", () -> cfg().burrowTracer,
                        () -> { cfg().burrowTracer = !cfg().burrowTracer; save(); })
                        .anchor("burrow_tracer")
                .describe("Draws a line from your crosshair to the nearest burrow, in its marker's "
                        + "colour. While no burrow is known yet it points at the next guess "
                        + "instead. Hidden once you are standing on it."));

        rows.add(SettingRow.toggle("Show Burrow Kind", () -> cfg().showBurrowKind,
                        () -> { cfg().showBurrowKind = !cfg().showBurrowKind; save(); })
                .describe("Puts Start, Mob or Treasure on the marker instead of just \"Burrow\". A "
                        + "burrow whose kind particle has not arrived yet still reads \"Burrow\" - "
                        + "the label never guesses."));

        rows.add(SettingRow.color("Start Burrow Colour", () -> cfg().startColorHex, () -> 0xFF7FD9FF,
                        () -> openPicker("Start Burrow", () -> cfg().startColorHex,
                                hex -> cfg().startColorHex = hex))
                .describe("The head of a chain."));

        rows.add(SettingRow.color("Mob Burrow Colour", () -> cfg().mobColorHex, () -> 0xFFFF8A6B,
                        () -> openPicker("Mob Burrow", () -> cfg().mobColorHex,
                                hex -> cfg().mobColorHex = hex))
                .describe("Digging it spawns something that has to be dealt with."));

        rows.add(SettingRow.color("Treasure Burrow Colour", () -> cfg().treasureColorHex,
                        () -> 0xFFFFD65A,
                        () -> openPicker("Treasure Burrow", () -> cfg().treasureColorHex,
                                hex -> cfg().treasureColorHex = hex))
                .describe("Digging it pays out."));

        // --- Guesses ---
        rows.add(SettingRow.label("§bGuesses"));

        rows.add(SettingRow.toggle("Spade Guess", () -> cfg().spadeGuess,
                        () -> { cfg().spadeGuess = !cfg().spadeGuess; save(); })
                .describe("Fits the arc the spade's ability draws and marks where it lands. Every "
                        + "Echo's guess stays until you dig that burrow, so several chains show at "
                        + "once. While a spade guess is up, the arrow's guesses are hidden. Needs "
                        + "the particles to arrive, so Hypixel's own particle quality setting has "
                        + "to be high enough to send them."));

        rows.add(SettingRow.toggle("Arrow Guess", () -> cfg().arrowGuess,
                        () -> { cfg().arrowGuess = !cfg().arrowGuess; save(); })
                .describe("Fits the arrow drawn out of a burrow you just dug and casts it at the "
                        + "ground to find the next one. Only shown while there is no spade guess: "
                        + "the spade's arc lands on the burrow itself, the arrow often cannot be "
                        + "read and its candidates are mostly wrong."));

        rows.add(SettingRow.toggle("Show Alternative Guesses", () -> cfg().showAlternativeGuesses,
                        () -> { cfg().showAlternativeGuesses = !cfg().showAlternativeGuesses; save(); })
                .describe("An arrow cast down a long axis genuinely has several equally good "
                        + "answers. On, you see all of them and walk them in order. Off, you see "
                        + "the first and the rest step forward silently as it is ruled out."));

        rows.add(SettingRow.toggle("Label Alternatives", () -> cfg().labelAlternatives,
                        () -> { cfg().labelAlternatives = !cfg().labelAlternatives; save(); })
                .describe("Writes \"Possible\" on the runners-up rather than leaving them as faint "
                        + "unnamed markers."));

        rows.add(SettingRow.color("Guess Colour", () -> cfg().guessColorHex, () -> 0xFF9BE37F,
                        () -> openPicker("Guess", () -> cfg().guessColorHex,
                                hex -> cfg().guessColorHex = hex))
                .describe("Kept distinct from the burrow colours on purpose: a guess and a burrow "
                        + "must never look the same."));

        rows.add(SettingRow.toggle("Suggested Warp", () -> cfg().suggestWarp,
                        () -> { cfg().suggestWarp = !cfg().suggestWarp; save(); })
                .describe("Writes the Hub warp that lands nearest the guess under the marker, "
                        + "e.g. \"/warp da\". Updates as you walk; empty when walking is faster."));

        rows.add(SettingRow.toggle("Pathfind to Burrows", () -> cfg().pathfind,
                        () -> { cfg().pathfind = !cfg().pathfind; save(); })
                .describe("Draws a walking route to the nearest burrow, or to the spade guess once "
                        + "its trail has given away the exact block. Off, the markers stay and no "
                        + "route is drawn. Arrow guesses are never routed to - they are estimates."));

        rows.add(SettingRow.keybind("Diana Warp Key", () -> cfg().warpKey,
                        key -> { cfg().warpKey = key; save(); })
                .anchor("diana_warp_key", "warp_to_next_guess_key")
                .describe("One press sends /warp for the warp nearest the warp target below. "
                        + "Only in the Hub, one warp per press, never repeated; says so in chat "
                        + "when walking is faster or the warp is still cooling down. Unbound by "
                        + "default."));

        rows.add(SettingRow.segmented("Warp Target", List.of("Next Guess", "Nearest Marker"),
                        () -> cfg().warpToNearestMarker ? 1 : 0,
                        index -> { cfg().warpToNearestMarker = index == 1; save(); })
                .describe("Next Guess: the key warps toward the next guess only, never a burrow. "
                        + "Nearest Marker: toward whichever marker is closest to you, "
                        + "whatever it is - a start, mob or treasure burrow, or a guess."));

        rows.add(SettingRow.label("§8Hub warps the suggestion and the key may use:"));
        for (HubWarp warp : HubWarp.values()) {
            rows.add(SettingRow.toggle("Use /warp " + warp.command(),
                            () -> WarpSuggestion.enabled(warp),
                            () -> WarpSuggestion.toggle(warp))
                    .describe(warp.displayName() + ". Switch it off if it is not unlocked on this "
                            + "profile or you would rather not land there."));
        }

        rows.add(SettingRow.button("Forget Learned Warp Points", WarpSuggestion::forgetLearned)
                .describe("After the key warps you, the mod remembers where that warp really "
                        + "landed and uses that instead of its built-in guess. This forgets those "
                        + "points, e.g. after Hypixel moves a warp."));

        // --- Prompts ---
        rows.add(SettingRow.label("§bPrompts"));

        rows.add(SettingRow.toggle("Prompt When a Guess Fails", () -> cfg().promptOnGuessFailure,
                        () -> { cfg().promptOnGuessFailure = !cfg().promptOnGuessFailure; save(); })
                .describe("Says so when the arrow could not be read, so a silent screen is not "
                        + "mistaken for the toolkit still thinking."));

        rows.add(SettingRow.toggle("Prompt When a Chain Ends", () -> cfg().promptOnChainEnd,
                        () -> { cfg().promptOnChainEnd = !cfg().promptOnChainEnd; save(); })
                .describe("Only when there is genuinely nothing left nearby - a chain ending next "
                        + "to three other burrows is not worth announcing."));

        rows.add(SettingRow.rangeSlider("Nearby Means", 20, 300, () -> cfg().chainEndRadius,
                        v -> { cfg().chainEndRadius = v; save(); }, " blocks")
                .describe("How far a burrow or guess may be and still count as something to walk "
                        + "to, for the prompt above."));

        rows.addAll(AlertChannelRows.forAlert("diana_prompt", "the spade prompts",
                () -> cfg().promptChannels, mask -> { cfg().promptChannels = mask; save(); }));

        rows.add(SettingRow.toggle("Running Chains Card", () -> cardSwitch(LegacySwitch.CHAINS_CARD),
                        () -> flipCardSwitch(LegacySwitch.CHAINS_CARD))
                .describe("How many chains are running and how long the oldest has left. Counted "
                        + "from chat, so a client that joined mid-event counts low. Puts the "
                        + "Chains and Oldest lines on the cards or takes them off - arrange them "
                        + "under Diana: Appearance."));

        // --- Creatures ---
        rows.add(SettingRow.label("§bMythological creatures"));

        rows.add(SettingRow.label("§8These four names are in none of our data - see Debug."));

        rows.add(SettingRow.toggle("Creature Health Card", () -> cardSwitch(LegacySwitch.CREATURE_CARD),
                        () -> flipCardSwitch(LegacySwitch.CREATURE_CARD))
                .describe("Health of the rare creatures in sight, read off their nametags. The "
                        + "Creature Health line; arrange it under Diana: Appearance."));

        rows.add(SettingRow.rangeSlider("Low Health Alert", 0, 100, () -> cfg().lowHealthMillions,
                        v -> { cfg().lowHealthMillions = v; save(); }, "M")
                .describe("Alerts once when a rare creature drops below this much health. 0 is "
                        + "off."));

        rows.add(SettingRow.toggle("Missing Shuriken Warning", () -> cardSwitch(LegacySwitch.SHURIKEN),
                        () -> flipCardSwitch(LegacySwitch.SHURIKEN))
                .describe("Warns on the creature card while a rare creature in sight has no "
                        + "shuriken applied. The No Shuriken line; arrange it under Diana: "
                        + "Appearance. Off by default."));

        rows.addAll(AlertChannelRows.forAlert("diana_creature", "rare creature alerts",
                () -> cfg().creatureAlertChannels,
                mask -> { cfg().creatureAlertChannels = mask; save(); }));

        for (MythCreature creature : MythCreature.values()) {
            rows.add(SettingRow.toggle("Watch " + creature.defaultName(),
                            () -> cfg().watchedCreatures.contains(creature.name()),
                            () -> {
                                if (!cfg().watchedCreatures.remove(creature.name())) {
                                    cfg().watchedCreatures.add(creature.name());
                                }
                                save();
                            })
                    .describe("Alerts, markers and sharing for this one."));
        }

        for (MythCreature creature : MythCreature.values()) {
            rows.add(SettingRow.text(creature.defaultName() + " Name", creature.defaultName(), 48,
                            () -> cfg().creatureNames.getOrDefault(creature.name(), ""),
                            value -> {
                                if (value == null || value.isBlank()) {
                                    cfg().creatureNames.remove(creature.name());
                                } else {
                                    cfg().creatureNames.put(creature.name(), value.trim());
                                }
                                save();
                            })
                    .describe("What this creature's nametag actually says, if the default is "
                            + "wrong. Matched loosely, so the bare name is enough. Empty uses \""
                            + creature.defaultName() + "\"."));
        }

        rows.add(SettingRow.toggle("Box Rare Creatures",
                        sbs.modid.client.combat.diana.logic.CreatureHighlight::active,
                        () -> {
                            if (sbs.modid.client.combat.diana.logic.CreatureHighlight.active()) {
                                sbs.modid.client.combat.diana.logic.CreatureHighlight.disable();
                            } else {
                                sbs.modid.client.combat.diana.logic.CreatureHighlight.enable();
                            }
                            save();
                        })
                .describe("Draws a box around the watched creatures, through the Mob Highlight "
                        + "module rather than a second highlighter of its own - so they appear in "
                        + "that module's list and keep its colour and its line-of-sight rule. "
                        + "Switching this on also switches Mob Highlight on; switching it off "
                        + "removes only these four and leaves your other picks alone."));

        rows.add(SettingRow.toggle("Mark Creatures You Can See", () -> cfg().markVisibleCreatures,
                        () -> { cfg().markVisibleCreatures = !cfg().markVisibleCreatures; save(); })
                .describe("Marks a rare creature already on your screen. Only ones in plain sight: "
                        + "a marker on something behind a hill would be information you did not "
                        + "have, which is not what this mod is for."));

        rows.add(SettingRow.enumOptions("Creature Body",
                        () -> cfg().creatureBodyStyle == null
                                ? sbs.modid.client.combat.diana.model.CreatureBodyStyle.OFF
                                : cfg().creatureBodyStyle,
                        style -> { cfg().creatureBodyStyle = style; save(); },
                        sbs.modid.client.combat.diana.model.CreatureBodyStyle::displayName)
                .describe("How the rare creatures themselves are drawn. Outline: a glowing "
                        + "silhouette, only while the creature is in plain sight. Fill: the whole "
                        + "creature, armour included, painted in its colour; hidden behind walls "
                        + "like the creature itself. Outline + Fill: both. Default Outline."));

        for (sbs.modid.client.combat.diana.model.MythCreature creature
                : sbs.modid.client.combat.diana.model.MythCreature.values()) {
            String name = creature.defaultName();
            rows.add(SettingRow.color(name + " Colour", () -> bodyHex(creature), creature::color,
                            () -> openPicker(name, () -> bodyHex(creature),
                                    hex -> setBodyHex(creature, hex)))
                    .describe("Outline and fill colour for " + name + ". Cleared, it uses the "
                            + "creature's own colour."));
        }

        rows.add(SettingRow.toggle("Waypoint Shared Coordinates", () -> cfg().receiveSharedCreatures,
                        () -> { cfg().receiveSharedCreatures = !cfg().receiveSharedCreatures; save(); })
                .describe("Turns \"x: 12, y: 70, z: -40 | inq\" from your party into a marker "
                        + "with a beam, the creature's name, who posted it and the distance, plus "
                        + "an alert on the creature alert channels (title and sound by default). "
                        + "The marker goes once you stand at the spot and nothing is there. "
                        + "Party and coop only - a guild is not standing in this Hub."));

        rows.add(SettingRow.toggle("Alert Others' Creatures You See", () -> cfg().alertSpottedCreatures,
                        () -> { cfg().alertSpottedCreatures = !cfg().alertSpottedCreatures; save(); })
                .describe("An alert when a rare creature somebody else dug up comes into plain "
                        + "sight, naming it and how far away it is. Not for your own spawns and not "
                        + "for one your party already posted. Uses the creature alert channels."));

        rows.add(SettingRow.rangeSlider("Creature Marker Lasts", 10, 300,
                        () -> cfg().creatureMarkerSeconds,
                        v -> { cfg().creatureMarkerSeconds = v; save(); }, "s")
                .describe("How long a shared or spotted creature stays marked."));

        rows.add(SettingRow.toggle("Announce Spawns to Party", () -> cfg().announceSpawnsToParty,
                        () -> { cfg().announceSpawnsToParty = !cfg().announceSpawnsToParty; save(); })
                .describe("Posts your coordinates and the creature to party chat when one spawns. "
                        + "Off by default because it puts words in your mouth in front of other "
                        + "people. Once per creature, never repeated. Waits until no command has "
                        + "gone out for a moment, so it is not refused by the server's command "
                        + "cooldown when another message was just sent."));

        rows.add(SettingRow.toggle("Also Announce Other Players' Spawns",
                        () -> cfg().announceOthersSpawns,
                        () -> { cfg().announceOthersSpawns = !cfg().announceOthersSpawns; save(); })
                .describe("Off: only creatures your own burrows spawned are posted. On: rare "
                        + "creatures somebody else dug up nearby are posted too, at the creature's "
                        + "position. Skipped when your party was already told about that creature. "
                        + "Needs Announce Spawns to Party."));

        rows.add(SettingRow.text("Announce Format", "{creature}", 64,
                        () -> cfg().announceFormat,
                        v -> { cfg().announceFormat = v; save(); })
                .describe("What follows the coordinates. {creature} is replaced. The coordinates "
                        + "and the [SBS] tag are added around it."));

        // --- Trackers ---
        rows.add(SettingRow.label("§bTrackers"));

        rows.add(SettingRow.toggle("Burrow and Loot Tracker", () -> cfg().tracker,
                        () -> { cfg().tracker = !cfg().tracker; save(); })
                .describe("Counts burrows, creatures and loot. Lifetime totals go to the shared "
                        + "tracker store with everything else."));

        rows.add(SettingRow.toggle("Session Totals Card", () -> cardSwitch(LegacySwitch.SESSION_CARD),
                        () -> flipCardSwitch(LegacySwitch.SESSION_CARD))
                .describe("This session's counts on the Diana card, under the chains: burrows, "
                        + "creatures, treasures, mobs since an Inquisitor and the per-creature "
                        + "counts. Arrange them under Diana: Appearance. Off by default."));

        // --- Loot profit ---
        rows.add(SettingRow.label("§bLoot Profit"));

        rows.add(SettingRow.toggle("Diana Profit Card", () -> cfg().lootProfit,
                        () -> { cfg().lootProfit = !cfg().lootProfit; save(); })
                .describe("A card with what the event has paid you - Griffin Feathers, coins, Chimera, "
                        + "Minos Relic, Daedalus Stick and the other drops - with the profit per hour "
                        + "and per burrow and your best drops. Only your own drops count. Display "
                        + "only. /sbs diana profit lists every item. Default: on."));

        rows.add(SettingRow.segmented("Price Source", LootPriceSource.labels(),
                        () -> LootPriceSource.byName(cfg().lootPriceSource).ordinal(),
                        i -> {
                            LootPriceSource[] values = LootPriceSource.values();
                            cfg().lootPriceSource = values[Math.max(0, Math.min(values.length - 1, i))].name();
                            save();
                        })
                .describe("What a drop is valued at: the Bazaar sell offer, the Bazaar buy order "
                        + "(instant sell), or the lowest BIN. A drop the chosen market does not list "
                        + "is priced from the other one. Default: sell order."));

        rows.add(SettingRow.toggle("Count Coins", () -> cfg().lootCountCoins,
                        () -> { cfg().lootCountCoins = !cfg().lootCountCoins; save(); })
                .describe("Counts the coins burrows pay out towards the profit. Default: on."));

        rows.add(SettingRow.toggle("Show All-Time", () -> cfg().lootShowAllTime,
                        () -> { cfg().lootShowAllTime = !cfg().lootShowAllTime; save(); })
                .describe("Shows this profile's totals since tracking began instead of this "
                        + "session's. Default: off."));

        rows.add(SettingRow.intField("Custom Cost per Hour", 0, 1_000_000_000,
                        () -> cfg().lootCostPerHour,
                        v -> { cfg().lootCostPerHour = Math.max(0, v); save(); }, "coins")
                .describe("Coins per hour of digging taken off the profit, for whatever the event "
                        + "costs you. Default: 0."));

        rows.add(SettingRow.button("Reset Profit Session",
                        () -> DianaTracker.getInstance().resetLootSession())
                .describe("Starts the session's loot totals over. All-time totals are kept."));

        // --- Chat ---
        rows.add(SettingRow.label("§bChat"));

        rows.add(SettingRow.toggle("Mark the Sphinx's Answer", () -> cfg().sphinxAnswers,
                        () -> { cfg().sphinxAnswers = !cfg().sphinxAnswers; save(); })
                .describe("Prints which of the three answers is correct. Fifteen riddles are known; "
                        + "a reworded one is logged rather than guessed at."));

        rows.add(SettingRow.toggle("Click Anywhere to Answer", () -> cfg().sphinxClickToAnswer,
                        () -> { cfg().sphinxClickToAnswer = !cfg().sphinxClickToAnswer; save(); })
                .describe("A left-click anywhere - in the world, or anywhere in the open chat - "
                        + "gives the marked answer instead of you having to click the answer itself; "
                        + "that click does not also swing. Armed only for half a "
                        + "minute after a riddle is solved, once per riddle, and never retried. Off "
                        + "by default: this is the one place the mod turns a click you did not aim "
                        + "into a command. CTRL + click still copies a message."));

        rows.add(SettingRow.toggle("Hide Ritual Chatter", () -> cfg().hideRitualChatter,
                        () -> { cfg().hideRitualChatter = !cfg().hideRitualChatter; save(); })
                .describe("Hides the arrow hint, the ability cooldown line, \"Warping...\" and "
                        + "\"There are blocks in the way\". Only those four - anything this build "
                        + "does not fully recognise is passed through untouched."));

        // --- Debug ---
        rows.add(SettingRow.label("§bDebug"));

        rows.add(SettingRow.label("§8Nothing here has been seen working on this client."));

        rows.add(SettingRow.toggle("Log Unrecognised Signals", () -> cfg().debugLog,
                        () -> { cfg().debugLog = !cfg().debugLog; save(); })
                .describe("Logs every particle and chat line that nearly matched and was refused, "
                        + "under [SBS][Diana]. This is how the toolkit gets corrected: the shapes "
                        + "that show up here are what the game is really sending."));

        rows.add(SettingRow.label("§8/sbs diana - what it currently believes and why"));
        rows.add(SettingRow.label("§8/sbs diana clear - forget every burrow, guess and chain"));
        rows.add(SettingRow.label("§8/sbs particleprobe arm - a full capture to a file"));

        return rows;
    }

    /**
     * What one of the four old card switches shows now that the cards are arranged by line: on
     * while any line it used to control is placed on either card.
     *
     * <p>The rows keep their labels and ids, so favourites and search still land on them. They are
     * the quick "chains only" switches the page always had, written on top of the line layout.
     */
    static boolean cardSwitch(LegacySwitch which) {
        return DianaHudLayout.switchOn(DianaHudLayout.current(cfg()), which);
    }

    /** Takes the switch's lines off both cards, or puts them back where they belong. */
    static void flipCardSwitch(LegacySwitch which) {
        DianaHudLayout.Layout layout = DianaHudLayout.current(cfg());
        DianaHudLayout.write(cfg(), DianaHudLayout.withSwitch(layout, which,
                !DianaHudLayout.switchOn(layout, which)));
        save();
    }

    /**
     * Opens the shared colour picker on one of this module's four colours.
     *
     * <p>Four marker colours, one helper, because the picker takes a getter and a setter and the
     * only thing that differs between the rows is which field they name. Clearing the colour in the
     * picker hands the marker back to the global waypoint preset, which is what an empty hex means
     * everywhere else in the mod.
     */
    static String bodyHex(sbs.modid.client.combat.diana.model.MythCreature creature) {
        return sbs.modid.client.combat.diana.logic.CreatureBodies.hexFor(cfg(), creature);
    }

    static void setBodyHex(sbs.modid.client.combat.diana.model.MythCreature creature, String hex) {
        SBSConfig.DianaSettings cfg = cfg();
        switch (creature) {
            case INQUISITOR -> cfg.inquisitorBodyColorHex = hex;
            case KING -> cfg.kingBodyColorHex = hex;
            case SPHINX -> cfg.sphinxBodyColorHex = hex;
            case MANTICORE -> cfg.manticoreBodyColorHex = hex;
        }
    }

    static void openPicker(String label, java.util.function.Supplier<String> current,
                                   java.util.function.Consumer<String> setter) {
        net.minecraft.client.gui.screens.Screen previous =
                GuiStateManager.getInstance().getCurrentScreen();
        net.minecraft.client.Minecraft.getInstance().setScreenAndShow(
                new sbs.modid.client.ui.theme.ThemeColorPickerScreen(
                        "Diana  •  " + label, current.get(),
                        value -> {
                            setter.accept(value == null ? "" : value);
                            save();
                        }, previous));
    }
}
