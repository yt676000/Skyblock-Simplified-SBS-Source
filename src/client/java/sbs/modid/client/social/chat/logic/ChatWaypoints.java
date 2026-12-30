/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.logic;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.tab.TabWidgets;
import sbs.modid.client.helper.timers.ServerWorldTime;
import sbs.modid.client.ui.theme.SBSTheme;
import sbs.modid.client.core.render.WorldRender;
import sbs.modid.client.ui.font.SbsFonts;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns coordinates posted in chat into world waypoints: someone drops
 * {@code "x: 187, y: 120, z: -430"} (or plain {@code "187 120 -430"}) in party chat and the spot is
 * immediately boxed and beamed in the world, labelled with who sent it and how far away it is.
 *
 * <p><b>False positives are the whole design problem</b> – SkyBlock chat is full of numbers. Three
 * guards keep them out:
 * <ul>
 *   <li>Only lines with a <b>sender</b> ({@code "Name: message"}) are read at all, so Hypixel's own
 *       system spam ("You found 3 …") can never create a waypoint.</li>
 *   <li>The numbers must be a plausible position: Y inside the world's build range, X/Z inside the
 *       world border.</li>
 *   <li>An unlabelled triple must not be three single-digit numbers, which is what a tally
 *       ("gg 1 2 3") looks like and a coordinate never does.</li>
 * </ul>
 *
 * <p>Waypoints expire on their own (configurable minutes), disappear once the player has walked into
 * them, and are capped at {@link #MAX_WAYPOINTS} so a spammer cannot flood the screen.
 * {@code /sbs waypoint clear} removes them by hand.
 *
 * <h2>Bound to one server</h2>
 *
 * <p>Hypixel runs every island as many separate instances, and a coordinate is only worth walking
 * to on the instance it was posted from - the same x/y/z on another Hub is an empty field. So each
 * waypoint carries the instance it belongs to ({@code mini24CD}) and is drawn only while the player
 * is on that instance:
 * <ul>
 *   <li>A message that names a server - {@code /sendcoords} appends {@code [mini24CD]} - is bound to
 *       <b>that</b> server. If the player is somewhere else, the waypoint waits, hidden, and appears
 *       the moment they arrive there.</li>
 *   <li>A message that names none is bound to the server the player was on when it arrived.</li>
 *   <li>Leaving the server hides the waypoint; coming back shows it again while its lifetime lasts.
 *       The lifetime counts from when it was first <b>shown</b>, so the minutes spent warping over
 *       are not taken from it. One that is never shown gives up after {@link #PENDING_MAX_MS}.</li>
 * </ul>
 * The instance name is {@link ServerWorldTime#serverName()} - the "Server:" tab line, the only
 * place Hypixel names it. Where it cannot be read, a waypoint is left unbound and behaves as before.
 * "Bind Chat Waypoints to Server" switches all of this off.
 */
public final class ChatWaypoints {
    /** Render-thread-only scratch for world-to-screen projection. */
    private static final int[] SCREEN = new int[2];
    private static final int[] SCREEN_B = new int[2];

    private static final ChatWaypoints INSTANCE = new ChatWaypoints();

    /** Newest kept; older ones drop off the front when this is exceeded. */
    private static final int MAX_WAYPOINTS = 8;

    /** Removed once the player stands this close – the waypoint has served its purpose. */
    private static final double REACHED_DISTANCE = 4.0;

    /** How tall the beam above the marked block is drawn. */
    private static final int BEAM_HEIGHT = 24;

    /**
     * "x: 12, y: 45, z: -678" in every spelling people use: any of {@code : = } or nothing as the
     * separator, comma / semicolon / space between the axes.
     */
    private static final Pattern LABELLED = Pattern.compile(
            "(?i)\\bx\\s*[:=]?\\s*(-?\\d{1,8})\\s*[,;]?\\s+y\\s*[:=]?\\s*(-?\\d{1,4})\\s*[,;]?\\s+z\\s*[:=]?\\s*(-?\\d{1,8})");

    /**
     * A bare "187 120 -430" / "(187, 120, -430)" triple anywhere in the message, so the very common
     * "come to 187 120 -430" works too. The lookarounds keep it off numbers that are part of a longer
     * token, and {@link #validated} throws out triples that are all single digits.
     */
    private static final Pattern BARE = Pattern.compile(
            "(?<![\\w.:-])(-?\\d{1,8})\\s*[,;]?\\s+(-?\\d{1,4})\\s*[,;]?\\s+(-?\\d{1,8})(?![\\w.])");

    /** The IGN inside a chat prefix, once rank / guild-rank brackets are stripped. */
    private static final Pattern IGN = Pattern.compile("[A-Za-z0-9_]{2,16}");

    /** A § and whatever follows it. */
    private static final Pattern FORMATTING = Pattern.compile("§.");

    /** A bracketed rank / guild-rank tag. */
    private static final Pattern BRACKET_TAG = Pattern.compile("\\[[^\\]]*\\]");

    /**
     * A Hypixel instance name inside a chat body: {@code mini24CD}, {@code mega12A}. Only the long
     * "mini"/"mega" spellings - the tab list writes those, and the bare {@code m24CD} of the sidebar
     * is too easy to meet in ordinary text.
     */
    private static final Pattern SERVER_TAG = Pattern.compile(
            "(?i)(?<![A-Za-z0-9])((?:mini|mega)\\d{1,4}[A-Za-z]{1,3})(?![A-Za-z0-9])");

    /** A waypoint whose server the player never reaches is dropped after this long. */
    static final long PENDING_MAX_MS = 30 * 60_000L;

    /**
     * After a world change the tab list can still hold the previous instance's lines for a moment.
     * The name read then is not trusted until the tab has changed once - or, on a server whose tab
     * never changes, until this long has passed.
     */
    private static final long HOP_SETTLE_MS = 3_000L;

    /**
     * One shared coordinate.
     *
     * @param createdAt when the chat line arrived
     * @param server    the instance it belongs to, or {@code null} when unbound (drawn everywhere)
     * @param shownAt   when it was first drawn, {@code 0} while it is still waiting for its server;
     *                  the lifetime counts from here
     */
    public record Waypoint(BlockPos pos, String sender, long createdAt, String server, long shownAt) {

        Waypoint shown(long now) {
            return new Waypoint(pos, sender, createdAt, server, now);
        }
    }

    /** Newest last. Mutated on the chat thread, read on the render thread – hence the copy-on-write. */
    private volatile List<Waypoint> waypoints = List.of();

    // The current instance name, cached: ServerWorldTime walks every tab line with a regex, and the
    // answer only changes when the tab does. Client thread only, except the volatile result.
    private WeakReference<Level> serverLevel = new WeakReference<>(null);
    private long serverLevelSince;
    private int serverLevelRevision;
    private int serverRevision = Integer.MIN_VALUE;
    private volatile String currentServer;

    /**
     * The live waypoints, for anything that wants to draw the same coordinates somewhere else - the
     * Crystal Hollows map is the first.
     *
     * <p>A read accessor rather than an event: the parse rules here took several attempts to settle
     * (the sender colon, the Alex/Max/Fizz name trap, the Y range, refusing "1 2 3"), and a second
     * consumer subscribing to them is a second place they can be got wrong. The list is already
     * copy-on-write and already capped, so handing it out costs nothing and can be mutated by
     * nobody.
     *
     * <p>Only the waypoints of the server the player is on: one waiting for another instance is not
     * a place on this map. The server is the one the world pass last read, which runs every frame
     * while any waypoint exists.
     */
    public List<Waypoint> active() {
        List<Waypoint> current = waypoints;
        String here = currentServer;
        for (Waypoint waypoint : current) {
            if (!visibleOn(waypoint.server(), here)) {
                List<Waypoint> visible = new ArrayList<>(current.size());
                for (Waypoint candidate : current) {
                    if (visibleOn(candidate.server(), here)) {
                        visible.add(candidate);
                    }
                }
                return List.copyOf(visible);
            }
        }
        return current;
    }

    // ------------------------------------------------------------------
    // Server binding
    // ------------------------------------------------------------------

    /**
     * The instance a chat body names ({@code "x: 1, y: 2, z: 3 [mini24CD]"} → {@code mini24CD}), or
     * {@code null}. Pure.
     */
    public static String serverTagIn(String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        Matcher matcher = SERVER_TAG.matcher(body);
        return matcher.find() ? matcher.group(1) : null;
    }

    /**
     * Which server a new waypoint is bound to: the one its message names, else the one the player
     * is on, else none. {@code null} as well when binding is switched off. Pure.
     */
    static String bindTo(String named, String here, boolean bind) {
        if (!bind) {
            return null;
        }
        return named != null ? named : here;
    }

    /**
     * Whether a waypoint bound to {@code server} is drawn while the player is on {@code here}. An
     * unbound one is drawn everywhere; a bound one only on its own server, and not at all while
     * the current server is unknown - showing it on a guess is the bug this binding exists to fix.
     * Pure.
     */
    static boolean visibleOn(String server, String here) {
        return server == null || (here != null && server.equalsIgnoreCase(here));
    }

    /**
     * The instance the player is on now, or {@code null} while it cannot be told. Client thread;
     * re-reads the tab only when it changed.
     */
    private String readCurrentServer() {
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.isSameThread()) {
            return currentServer;
        }
        Level level = minecraft.level;
        if (level == null) {
            serverLevel = new WeakReference<>(null);
            currentServer = null;
            return null;
        }
        int revision = TabWidgets.revision();
        long now = System.currentTimeMillis();
        if (level != serverLevel.get()) {
            // A new world: whatever the tab says right now may still be the instance just left.
            serverLevel = new WeakReference<>(level);
            serverLevelSince = now;
            serverLevelRevision = revision;
            serverRevision = Integer.MIN_VALUE;
            currentServer = null;
        }
        boolean settled = revision != serverLevelRevision || now - serverLevelSince >= HOP_SETTLE_MS;
        if (!settled) {
            return null;
        }
        if (revision != serverRevision) {
            serverRevision = revision;
            currentServer = ServerWorldTime.serverName();
        }
        return currentServer;
    }

    private ChatWaypoints() {
    }

    public static ChatWaypoints getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.ChatOptionsSettings cfg() {
        return ConfigManager.getInstance().get().chatOptions;
    }

    // ------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------

    /** Called for every displayed chat line (from the shared chat listener). */
    public void onChat(String rawText) {
        if (!cfg().chatWaypoints || rawText == null || rawText.isEmpty()) {
            return;
        }
        // A sender is mandatory: "<prefix>: <body>". Hypixel's own messages have no such colon in a
        // player-name position, which is exactly what keeps system lines out.
        int colon = senderColon(rawText);
        if (colon < 0 || colon + 1 >= rawText.length()) {
            return;
        }
        String prefix = rawText.substring(0, colon);
        String body = rawText.substring(colon + 1).trim();
        if (body.isEmpty()) {
            return;
        }
        BlockPos pos = parseCoordinates(body);
        if (pos == null) {
            return;
        }
        String here = readCurrentServer();
        add(pos, senderOf(prefix), bindTo(serverTagIn(body), here, cfg().chatWaypointsBindServer), here);
    }

    /**
     * The index of the colon that separates the sender from the message, or {@code -1}. Two colons
     * are deliberately skipped: the {@code x:} / {@code y:} / {@code z:} of a labelled coordinate
     * (only when the letter stands alone – a player called <b>Alex</b> must still be recognised) and
     * the one inside a clock time ("see you at 20:30").
     */
    public static int senderColon(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) != ':') {
                continue;
            }
            char before = i > 0 ? Character.toLowerCase(text.charAt(i - 1)) : ' ';
            boolean standaloneAxis = (before == 'x' || before == 'y' || before == 'z')
                    && (i < 2 || !Character.isLetterOrDigit(text.charAt(i - 2)));
            if (standaloneAxis) {
                continue;
            }
            if (i > 0 && Character.isDigit(text.charAt(i - 1))
                    && i + 1 < text.length() && Character.isDigit(text.charAt(i + 1))) {
                continue;
            }
            return i;
        }
        return -1;
    }

    /** The position a chat body describes, or {@code null} when it holds no usable coordinate. */
    static BlockPos parseCoordinates(String body) {
        Matcher labelled = LABELLED.matcher(body);
        if (labelled.find()) {
            BlockPos hit = validated(labelled.group(1), labelled.group(2), labelled.group(3), false);
            if (hit != null) {
                return hit;
            }
        }
        Matcher bare = BARE.matcher(body);
        while (bare.find()) {
            BlockPos hit = validated(bare.group(1), bare.group(2), bare.group(3), true);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * Parses the triple and rejects anything that is not a position a player could stand at. An
     * <b>unlabelled</b> triple additionally has to look like coordinates rather than a tally: three
     * single-digit numbers ("gg 1 2 3") are never a position worth walking to.
     */
    private static BlockPos validated(String rawX, String rawY, String rawZ, boolean bare) {
        try {
            int x = Integer.parseInt(rawX);
            int y = Integer.parseInt(rawY);
            int z = Integer.parseInt(rawZ);
            if (y < -64 || y > 400 || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) {
                return null;
            }
            if (bare && Math.abs(x) < 10 && Math.abs(y) < 10 && Math.abs(z) < 10) {
                return null;
            }
            return new BlockPos(x, y, z);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The IGN out of a chat prefix: rank and guild-rank tags are dropped first
     * ("Guild > [VIP] Alex [Officer]" → "Alex"), then the last name-shaped token wins – which is the
     * player in every Hypixel channel format ("Party > [MVP+] Steve", "From [MVP++] Notch").
     */
    public static String senderOf(String prefix) {
        String stripped = BRACKET_TAG.matcher(FORMATTING.matcher(prefix).replaceAll("")).replaceAll("");
        Matcher matcher = IGN.matcher(stripped);
        String last = "";
        while (matcher.find()) {
            last = matcher.group();
        }
        return last.isEmpty() ? "Chat" : last;
    }

    /**
     * Adds (or refreshes) a waypoint and confirms it in chat. The same block on two different
     * servers is two different places, so only a waypoint at the same block <b>and</b> server is
     * replaced.
     */
    private void add(BlockPos pos, String sender, String server, String here) {
        long now = System.currentTimeMillis();
        boolean visible = visibleOn(server, here);
        List<Waypoint> updated = new ArrayList<>(waypoints.size() + 1);
        for (Waypoint existing : waypoints) {
            if (!(existing.pos().equals(pos) && sameServer(existing.server(), server))) {
                updated.add(existing);
            }
        }
        updated.add(new Waypoint(pos, sender, now, server, visible ? now : 0L));
        while (updated.size() > MAX_WAYPOINTS) {
            updated.remove(0);
        }
        waypoints = List.copyOf(updated);

        String coords = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        say(visible
                ? "§b[SBS] §7Waypoint from §b" + sender + "§7: §f" + coords + " §8(/sbs waypoint clear)"
                : "§b[SBS] §7Waypoint from §b" + sender + "§7 on §b" + server + "§7: §f" + coords
                        + " §7- shown once you are on that server §8(/sbs waypoint clear)");
    }

    private static boolean sameServer(String a, String b) {
        return a == null ? b == null : a.equalsIgnoreCase(b);
    }

    /**
     * A line to the player alone. Deferred: this runs inside the chat-add call or the world pass, and
     * pushing another line right then would modify the chat list while it is being appended to or
     * drawn.
     */
    private static void say(String text) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> {
            if (minecraft.player != null) {
                minecraft.player.sendSystemMessage(Component.literal(text));
            }
        });
    }

    // ------------------------------------------------------------------
    // Commands
    // ------------------------------------------------------------------

    /** {@code /sbs waypoint [clear|list]}; returns the client-side feedback lines. */
    public String handleCommand(String argument) {
        String action = argument == null ? "" : argument.trim().toLowerCase(Locale.ROOT);
        if (action.startsWith("clear") || action.startsWith("remove")) {
            int count = waypoints.size();
            waypoints = List.of();
            return "§b[SBS] §7Removed §b" + count + "§7 chat waypoint(s).";
        }
        List<Waypoint> current = waypoints;
        if (current.isEmpty()) {
            return "§b[SBS] §7No chat waypoints right now. Coordinates posted in chat create them"
                    + " while \"Chat Coordinate Waypoints\" is on.";
        }
        String here = currentServer;
        StringBuilder out = new StringBuilder("§b[SBS] §7Chat waypoints:");
        for (Waypoint waypoint : current) {
            out.append("\n§8 - §b").append(waypoint.sender()).append("§7: §f")
                    .append(waypoint.pos().getX()).append(' ').append(waypoint.pos().getY())
                    .append(' ').append(waypoint.pos().getZ());
            if (!visibleOn(waypoint.server(), here)) {
                out.append(waypoint.shownAt() == 0L ? " §8(waiting for " : " §8(on ")
                        .append(waypoint.server()).append(')');
            }
        }
        return out.toString();
    }

    // ------------------------------------------------------------------
    // World render (from HudMixin's world pass)
    // ------------------------------------------------------------------

    /**
     * Whether a waypoint's time is up. A shown one counts its lifetime from when it was first drawn
     * ({@code lifetimeMs == 0} keeps it); one still waiting for its server gives up after
     * {@link #PENDING_MAX_MS} whatever the lifetime says, because Hypixel closes instances and a
     * waypoint for one that is gone would otherwise wait forever. Pure.
     */
    static boolean expired(Waypoint waypoint, long now, long lifetimeMs) {
        if (waypoint.shownAt() == 0L) {
            return now - waypoint.createdAt() > PENDING_MAX_MS;
        }
        return lifetimeMs > 0 && now - waypoint.shownAt() > lifetimeMs;
    }

    private static boolean reached(Vec3 playerPos, Waypoint waypoint) {
        BlockPos pos = waypoint.pos();
        return playerPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)
                <= REACHED_DISTANCE * REACHED_DISTANCE;
    }

    public void render(GuiGraphicsExtractor g) {
        List<Waypoint> current = waypoints;
        if (!cfg().chatWaypoints || current.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        Vec3 playerPos = minecraft.player.position();
        long lifetimeMs = Math.max(0, cfg().chatWaypointMinutes) * 60_000L;
        long now = System.currentTimeMillis();

        String here = readCurrentServer();

        // Expiry, "walked into it" removal and a waiting waypoint reaching its server all happen
        // here: the render pass is the only place that reliably runs while the player moves. The
        // list is only rebuilt in a frame where one of them actually happened.
        boolean changed = false;
        for (Waypoint waypoint : current) {
            boolean visible = visibleOn(waypoint.server(), here);
            if (expired(waypoint, now, lifetimeMs) || (visible && waypoint.shownAt() == 0L)
                    || (visible && reached(playerPos, waypoint))) {
                changed = true;
                break;
            }
        }
        if (changed) {
            List<Waypoint> alive = new ArrayList<>(current.size());
            for (Waypoint waypoint : current) {
                boolean visible = visibleOn(waypoint.server(), here);
                if (visible && waypoint.shownAt() == 0L) {
                    waypoint = waypoint.shown(now);
                    say("§b[SBS] §7You are on §b" + waypoint.server() + "§7 - showing the waypoint from §b"
                            + waypoint.sender() + "§7: §f" + waypoint.pos().getX() + " "
                            + waypoint.pos().getY() + " " + waypoint.pos().getZ());
                }
                // "Reached" only counts on the waypoint's own server: standing on the same block of
                // another instance has not reached anything.
                if (!expired(waypoint, now, lifetimeMs) && !(visible && reached(playerPos, waypoint))) {
                    alive.add(waypoint);
                }
            }
            current = List.copyOf(alive);
            waypoints = current;
        }
        if (current.isEmpty()) {
            return;
        }

        Camera camera = minecraft.gameRenderer.mainCamera();
        Vec3 camPos = camera.position();
        Matrix4fc vp = FrameCamera.viewProjection();
        Font font = SbsFonts.chatOverlay();
        int gw = g.guiWidth();
        int gh = g.guiHeight();
        int color = SBSTheme.ACCENT;

        for (Waypoint waypoint : current) {
            if (!visibleOn(waypoint.server(), here)) {
                continue;   // waiting for, or left behind on, another server
            }
            BlockPos pos = waypoint.pos();
            WorldRender.boxEdges(g, vp, camPos, pos.getX(), pos.getY(), pos.getZ(),
                    pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, color, 2);
            // Beam: one line straight up, so the spot is findable from across the island.
            int[] bottom = SCREEN;
            int[] top = SCREEN_B;
            boolean bottomOk = WorldRender.project(vp, camPos.x, camPos.y, camPos.z,
                    pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, gw, gh, bottom);
            boolean topOk = WorldRender.project(vp, camPos.x, camPos.y, camPos.z,
                    pos.getX() + 0.5, pos.getY() + BEAM_HEIGHT, pos.getZ() + 0.5, gw, gh, top);
            if (bottomOk && topOk) {
                WorldRender.line(g, bottom[0], bottom[1], top[0], top[1], color, 2);
            }
            int[] labelAt = SCREEN;
            if (WorldRender.project(vp, camPos.x, camPos.y, camPos.z,
                    pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5, gw, gh, labelAt)) {
                int distance = (int) Math.round(playerPos.distanceTo(Vec3.atCenterOf(pos)));
                String label = waypoint.sender() + " §7" + distance + "m";
                g.text(font, Component.literal(label),
                        labelAt[0] - font.width(label) / 2, labelAt[1], color, true);
            }
        }
    }
}
