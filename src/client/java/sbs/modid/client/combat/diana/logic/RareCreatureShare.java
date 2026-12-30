/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.audio.SbsAudio;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.core.util.ChatTag;
import sbs.modid.client.core.util.PlainText;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Telling the party where a rare creature is, and believing them when they tell you.
 *
 * <h2>The wire format is a convention, not a game message</h2>
 *
 * <p>Coordinates followed by a creature's name is a shape several clients agree on, and it is the
 * one thing in this whole feature that is not a fact about Hypixel. That has two consequences worth
 * stating: it can change without anything in the game changing, and a line that fails to parse is
 * somebody typing rather than the server rewording. Both mean the parser should be forgiving about
 * separators and strict about nothing else.
 *
 * <p>The mod already owns both halves of this shape elsewhere - {@code social/sendcoords/SendCoords}
 * writes it and {@code social/chat/logic/ChatWaypoints} reads it into generic markers. This class
 * exists for the part those cannot do: attaching a <i>creature</i> to the coordinates, so the marker
 * is coloured, named, alerted on and expires like a creature rather than like a pin.
 *
 * <h2>Sending is opt-in, receiving is not</h2>
 *
 * <p>Receiving is passive - somebody else chose to speak, and turning their message into a marker
 * costs nobody anything. Sending puts words in the player's mouth in front of other people, so it is
 * off until they switch it on, and it fires once per creature. The carry counter's party line set
 * that precedent and this follows it exactly.
 *
 * <h2>Guild chat is excluded</h2>
 *
 * <p>Deliberately. A guild is hundreds of people across every island, and a creature marker is only
 * meaningful to someone standing in the same Hub. Party and coop are the channels where the
 * coordinates mean something.
 */
public final class RareCreatureShare {

    private static final RareCreatureShare INSTANCE = new RareCreatureShare();

    /**
     * A chat line carrying coordinates and, optionally, something after them.
     *
     * <p>Separators are deliberately loose: people and clients write {@code x: 1, y: 2, z: 3},
     * {@code x:1 y:2 z:3} and every mixture of the two. A client's tag may stand in front of the
     * coordinates - {@code [SBS] x: …} is what this mod itself posts, and before the tag was allowed
     * no SBS player could read another's share.
     */
    private static final Pattern SHARED = Pattern.compile(
            "(?i)^(?<who>[^:]{1,64}?)\\s*:\\s*(?:\\[[A-Za-z]{2,12}]\\s*)?x:\\s*(?<x>-?\\d+)[ ,]+"
                    + "y:\\s*(?<y>-?\\d+)[ ,]+z:\\s*(?<z>-?\\d+)\\s*(?<tail>.*)$");
    private static final Pattern NON_NAME_CHARS = Pattern.compile("[^A-Za-z0-9_]");

    /**
     * Hypixel's death line for any player in the lobby: "☠ rt606 was killed by Empyrean Sphinx.",
     * "☠ wwzw died.", "☠ LFGothGirls burned to death." (all captured 2026-12). Anchored on the skull
     * at the very start and refusing a colon, which is what keeps a player's chat message that merely
     * contains the glyph ("[259] ☠ [MVP+] Someone: go work") out.
     */
    private static final Pattern DEATH = Pattern.compile("^☠\\s*(?<name>[A-Za-z0-9_]{1,16})\\s+[^:]+$");

    /** Someone saying in chat that a creature is dead: "Inquisitor dead!", "inq killed". */
    private static final Pattern CALLED_DEAD = Pattern.compile(
            "(?i)^(?<who>[^:]{1,64}?)\\s*:\\s*(?:\\[[A-Za-z]{2,12}]\\s*)?(?<tail>.+)$");
    private static final Pattern DEAD_WORD = Pattern.compile("(?i)\\b(?:dead|killed|died)\\b");
    private static final Pattern NON_WORD = Pattern.compile("[^a-z ]+");

    /** Channel prefixes we refuse: a guild is not standing in this Hub. */
    private static final String[] EXCLUDED_CHANNELS = {"guild >", "g >", "officer >", "o >"};

    private RareCreatureShare() {
    }

    public static RareCreatureShare getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    /**
     * One chat line. Never cancels: a message that turns into a marker is still a message the party
     * meant the player to read.
     */
    public void onChat(String rawText) {
        SBSConfig.DianaSettings cfg = cfg();
        if (!cfg.enabled || !cfg.receiveSharedCreatures || rawText == null) {
            return;
        }
        String text = PlainText.strip(rawText).trim();
        String died = deathOf(text);
        if (died != null) {
            // Their creature despawns with them, so its marker would point at nothing.
            MythMobTracker.getInstance().dropSharedBy(died);
            return;
        }
        Share share = parse(text);
        if (share == null) {
            Share call = deadCall(text);
            if (call != null) {
                MythMobTracker.getInstance().dropShared(call.sender(), creatureCalledIn(call.tail()));
            }
            return;
        }
        if (share.tail().isEmpty()) {
            // Not a share, or bare coordinates with no creature named. Somebody sharing a spot,
            // which ChatWaypoints already turns into a generic marker - not our business.
            return;
        }
        MythCreature creature = creatureNamedIn(share.tail());
        if (creature == null || !MythMobTracker.watched(creature)) {
            return;
        }
        if (!SkyBlockLocation.onIsland("Hub")) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player self = minecraft == null ? null : minecraft.player;
        if (self != null && share.sender().equalsIgnoreCase(self.getName().getString())) {
            // Your own spawn coming back from the party: you were there when it spawned.
            return;
        }
        if (!MythMobTracker.getInstance().addShared(creature, share.pos(), share.sender())) {
            // The same creature again - a second client of the same player, or a second player.
            return;
        }
        String from = share.sender().isEmpty() ? "shared in party" : "from " + share.sender();
        if (self != null) {
            long distance = Math.round(Math.sqrt(self.blockPosition().distSqr(share.pos())));
            from += "  •  " + distance + "m";
        }
        Alerts.send(new Alerts.Alert(creature.defaultName(), from, SbsAudio.Tone.ALARM, null),
                cfg.creatureAlertChannels);
    }

    /** A parsed share: who posted it, where, and what they wrote after the coordinates. */
    record Share(String sender, BlockPos pos, String tail) {
    }

    /**
     * One stripped chat line read as a share, or {@code null} when it is not one or comes from a
     * guild channel. The tail has the {@code |} separator removed and may be empty.
     */
    static Share parse(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String excluded : EXCLUDED_CHANNELS) {
            if (lower.startsWith(excluded)) {
                return null;
            }
        }
        Matcher matcher = SHARED.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        BlockPos pos;
        try {
            pos = new BlockPos(Integer.parseInt(matcher.group("x")),
                    Integer.parseInt(matcher.group("y")),
                    Integer.parseInt(matcher.group("z")));
        } catch (NumberFormatException e) {
            return null;
        }
        return new Share(senderOf(matcher.group("who")), pos,
                matcher.group("tail").replace("|", " ").trim());
    }

    /**
     * The player a death line is about, or {@code null} when it is not one or is about the player
     * themself ("☠ You were killed by …") - whose own creature marker goes with its entity anyway.
     */
    static String deathOf(String text) {
        if (text == null || text.isEmpty() || text.charAt(0) != '☠') {
            return null;
        }
        Matcher matcher = DEATH.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        String name = matcher.group("name");
        return "you".equalsIgnoreCase(name) ? null : name;
    }

    /**
     * A chat line in which somebody says a creature is dead, read as a share without a position:
     * the sender, and what is left of their words once the death word and punctuation are gone
     * ("Party > rt606: Inquisitor dead!" -> {@code rt606}, {@code "inquisitor"}). {@code null} for
     * anything else, including guild lines and lines that carry coordinates.
     */
    static Share deadCall(String text) {
        if (text == null || text.isEmpty() || !DEAD_WORD.matcher(text).find()) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        for (String excluded : EXCLUDED_CHANNELS) {
            if (lower.startsWith(excluded)) {
                return null;
            }
        }
        Matcher matcher = CALLED_DEAD.matcher(text);
        if (!matcher.matches()) {
            return null;
        }
        String tail = matcher.group("tail");
        if (!DEAD_WORD.matcher(tail).find() || tail.toLowerCase(Locale.ROOT).contains("x:")) {
            return null;
        }
        String words = DEAD_WORD.matcher(tail.toLowerCase(Locale.ROOT)).replaceAll(" ");
        words = NON_WORD.matcher(words).replaceAll(" ").trim().replaceAll("\\s+", " ");
        String sender = senderOf(matcher.group("who"));
        return sender.isEmpty() || words.isEmpty() ? null : new Share(sender, null, words);
    }

    /**
     * The creature named anywhere in a dead call, word by word and by pairs of words, so "inq is
     * dead" and "king minos killed" both read. {@code null} when none is named - a bare "dead" says
     * nothing about which marker, and the death line already covers the player dying.
     */
    private static MythCreature creatureCalledIn(String words) {
        String[] tokens = words.split(" ");
        for (int i = 0; i < tokens.length; i++) {
            MythCreature one = creatureNamedIn(tokens[i]);
            if (one != null) {
                return one;
            }
            if (i + 1 < tokens.length) {
                MythCreature two = creatureNamedIn(tokens[i] + " " + tokens[i + 1]);
                if (two != null) {
                    return two;
                }
            }
        }
        return null;
    }

    /**
     * The creature somebody named after their coordinates, or {@code null}.
     *
     * <p>Matched against the short forms as well as the full names, because "inq" is what people
     * type and a parser that insists on "Minos Inquisitor" reads almost nothing.
     */
    private static MythCreature creatureNamedIn(String tail) {
        SBSConfig.DianaSettings cfg = cfg();
        String cleaned = tail.trim().toLowerCase(Locale.ROOT);
        for (MythCreature creature : MythCreature.values()) {
            if (creature.namedBy(cleaned, cfg.creatureNames.get(creature.name()))) {
                return creature;
            }
        }
        return null;
    }

    /** The player name out of a channel-prefixed chat line, best effort. */
    private static String senderOf(String who) {
        String cleaned = who == null ? "" : who.trim();
        int arrow = cleaned.lastIndexOf('>');
        if (arrow >= 0 && arrow + 1 < cleaned.length()) {
            cleaned = cleaned.substring(arrow + 1).trim();
        }
        int space = cleaned.lastIndexOf(' ');
        if (space >= 0 && space + 1 < cleaned.length()) {
            // Ranks sit in front of the name: "[MVP+] Someone" -> "Someone".
            cleaned = cleaned.substring(space + 1);
        }
        return NON_NAME_CHARS.matcher(cleaned).replaceAll("");
    }

    /**
     * Posts a creature's position to party chat.
     *
     * <p>For the player's own spawn the position is the player's: they are standing on the burrow,
     * and the y value is the block under their feet rather than their eye position, which is what
     * makes the marker land on the ground for whoever reads it. Somebody else's creature can be
     * forty blocks away, so there the position is the creature's nametag instead.
     *
     * <p>Single-shot per creature, only ever after the player switched this on, and only once
     * {@code MythMobTracker} has waited out the server's command cooldown - this method is never
     * called a second time for the same creature.
     */
    public void announce(MythMobTracker.Sighting sighting, Player player, boolean own) {
        SBSConfig.DianaSettings cfg = cfg();
        if (!cfg.enabled || !cfg.announceSpawnsToParty || sighting == null || player == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.connection == null) {
            return;
        }
        String note = cfg.announceFormat == null || cfg.announceFormat.isBlank()
                ? sighting.creature().defaultName()
                : cfg.announceFormat.replace("{creature}", sighting.creature().defaultName());
        long x = own ? Math.round(player.getX()) : sighting.pos().getX();
        long y = own ? Math.round(player.getY()) - 1 : sighting.pos().getY();
        long z = own ? Math.round(player.getZ()) : sighting.pos().getZ();
        String message = String.format(Locale.ROOT, "x: %d, y: %d, z: %d | %s", x, y, z, note.trim());
        try {
            minecraft.player.connection.sendCommand("pc " + ChatTag.tag(message));
        } catch (RuntimeException e) {
            // Not connected, or the server refused it. An announcement is best-effort and never
            // retried: a retry loop is a bot however small each step is.
            DianaDebug.getInstance().note("party announcement not sent: " + e.getMessage());
        }
    }
}
