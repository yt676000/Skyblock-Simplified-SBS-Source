/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.pathfinding;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Vector4f;
import sbs.modid.client.core.render.FrameCamera;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.dev.DevMode;
import sbs.modid.client.core.perf.Perf;
import sbs.modid.client.core.render.WorldRender;

import java.util.List;
import java.util.Set;

/**
 * Draws the pathfinding module's waypoints and the route to the nearest one.
 *
 * <p>The route is rendered as a glowing energy conduit with a pulse travelling toward the target
 * (see {@link SciFiPathStyle}); waypoints get a pulsing marker box and a vertical beam so they are
 * findable from a distance and read as a target rather than a debug box.
 *
 * <p>Both layers are independently toggleable, and both are dev-mode gated while the module is being
 * tested – with dev mode off nothing here draws.
 *
 * <p>Rendering goes through {@link WorldRender}, which projects world points to the screen by hand
 * (26.2 has no line-box world renderer – see that class), so colour and line width are ours to set.
 */
public final class PathRenderer {

    /** Line width of the path core, in pixels. */
    private static final int PATH_WIDTH = 2;

    /** How far above the block centre the path line is drawn, so it sits on the floor. */
    static final double PATH_Y_OFFSET = 0.12;

    /** Hint texts, built once rather than per hint per frame. */
    private static final Component SNEAK_HINT = Component.literal("Sneak");
    private static final Component PAD_HINT = Component.literal("Step on the jump pad");

    // Projection scratch, render thread only. The route path holds LINE_* across a call into the pad
    // arc, which is why the arc has its own buffers.
    private static final Vector4f LINE_PREVIOUS = new Vector4f();
    private static final Vector4f LINE_CURRENT = new Vector4f();
    private static final Vector4f ARC_PREVIOUS = new Vector4f();
    private static final Vector4f ARC_CURRENT = new Vector4f();
    private static final int[] SEGMENT = new int[4];
    private static final int[] ARC_SEGMENT = new int[4];
    private static final int[] POINT_PREVIOUS = new int[2];
    private static final int[] POINT_CURRENT = new int[2];

    /**
     * Waypoints further than this are drawn without their label, to avoid text spam. The marker
     * itself is only distance-culled when its publisher asked for it through
     * {@link Waypoint#maxDistance} - by default it draws at any range.
     *
     * <p>An objective marker gets a much longer leash: with remembered terrain it can legitimately
     * sit a thousand blocks out on another island of the same map, and at that range the label -
     * the name and the distance - is the entire information. There is only ever one of them, so it
     * cannot become the spam this limit exists to prevent.
     *
     * <p>A ping gets the same leash for the same reason. It is placed by hand at up to the ping
     * range - hundreds of blocks - and the distance on its label is most of what it is for, so
     * clipping the label at 96 would hide it exactly when it says the most. Their number is capped
     * by the setting that caps the pings themselves, so a handful is the worst case.
     */
    private static final double LABEL_RANGE = 96.0;
    private static final double LONG_LABEL_RANGE = 2_048.0;

    private static double labelRange(Waypoint waypoint, int mines) {
        if (mines > 0 && !waypoint.isObjective() && !waypoint.isPing()) {
            return mines;
        }
        return waypoint.isObjective() || waypoint.isPing() || waypoint.nametag || waypoint.farMarker
                ? LONG_LABEL_RANGE : LABEL_RANGE;
    }

    /** The player's waypoint range while they are in the Dwarven Mines, else 0. */
    private static int dwarvenRange() {
        var mining = ConfigManager.getInstance().get().miningHelpers;
        return mining.enabled && sbs.modid.client.core.location.SkyBlockLocation.onIsland("Dwarven Mines")
                ? mining.dwarvenWaypointRange : 0;
    }

    /** The waypoint beam: how tall, and how many slices its fade is built from. */
    private static final double BEAM_HEIGHT = 3.0;
    private static final int BEAM_SLICES = 6;

    /**
     * A nametag label: the block's top edge, the pixels it floats above that, and how dark its plate
     * is. The gap is in pixels because a gap in blocks shrinks with distance and with the field of
     * view, which slid the name down over the block it belongs to.
     */
    private static final double NAMETAG_HEIGHT = 1.05;
    private static final int NAMETAG_GAP = 4;
    private static final int NAMETAG_PLATE_ALPHA = 110;

    /**
     * The beam of a {@link Waypoint#farMarker}: tall enough to stand above the Hub's hills and trees
     * from the far side of the island, like a beacon. More slices so the fade stays smooth over it.
     */
    private static final double FAR_BEAM_HEIGHT = 120.0;
    private static final int FAR_BEAM_SLICES = 24;

    /** One full breath of the waypoint marker. */
    private static final long MARKER_PERIOD_MS = 1_800L;

    /**
     * Below this alpha factor a marker is skipped outright rather than drawn at an alpha that rounds
     * to nothing - which is what makes a near-fade actually stop costing anything once it has faded.
     */
    private static final double MIN_VISIBLE_SCALE = 0.01;

    /** Covers the active marker's widest bloom shell (0.04 + 0.05 breath + 0.05 shell). */
    private static final double CULL_GROW = 0.15;

    /**
     * GUI pixels a marker may sit past the screen edge and still be kept: half of a label far
     * wider than any waypoint name, so a label whose anchor is just off screen still shows its end.
     */
    private static final float LABEL_CULL_MARGIN = 256f;

    private static final float[] LABEL_POINT = new float[2];
    private static final float[] BEAM_PREVIOUS = new float[2];
    private static final float[] BEAM_CURRENT = new float[2];

    private PathRenderer() {
    }

    private static SBSConfig.PathfindingSettings cfg() {
        return ConfigManager.getInstance().get().pathfinding;
    }

    /** Called from the HUD render hook once per frame. */
    public static void render(GuiGraphicsExtractor g) {
        SBSConfig.PathfindingSettings cfg = cfg();
        // Cheapest possible early-out first: with no waypoints stored and no path computed there is
        // nothing to draw whatever the toggles say. It matters because the toggles are now on by
        // default for every player (the map module), and the checks below allocate - this keeps the
        // common "nothing armed" frame free of per-frame garbage.
        if (!WaypointStore.hasAny() && !PathfindingManager.getInstance().hasAnyPath()) {
            return;
        }
        if (!PathRouting.routingThisTick() && !PathRouting.drawingThisTick()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        Vec3 camPos = FrameCamera.position();
        Matrix4fc viewProjection = FrameCamera.viewProjection();

        Set<Waypoint> marked = Set.of();
        if (PathRouting.routingThisTick()) {
            drawPaths(g, viewProjection, camPos, cfg);
            marked = RouteMarkers.draw(g, viewProjection, camPos, cfg, minecraft.font);
        }
        if (PathRouting.drawingThisTick()) {
            drawWaypoints(g, viewProjection, camPos, cfg, minecraft.font, marked);
        }
    }

    /**
     * Draws an arbitrary world-space polyline in the exact same sci-fi conduit style as the
     * pathfinding route (layered glow + travelling pulse + direction chevrons). Public so other
     * modules with their own ordered points to connect - e.g. Secret Routes' walk trail - reuse this
     * one renderer instead of copying the path look. Points are drawn as given (lift them off the
     * floor beforehand if needed).
     */
    public static void drawWorldLine(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                     List<Vec3> points, int rgb, int width) {
        if (points.size() < 2) {
            return;
        }
        int gw = g.guiWidth();
        int gh = g.guiHeight();
        double phase = SciFiPathStyle.pulsePhase();
        int segments = points.size() - 1;
        int[] previous = POINT_PREVIOUS;
        int[] current = POINT_CURRENT;
        boolean previousOk = project(viewProjection, camPos, points.get(0), gw, gh, previous);
        for (int i = 1; i < points.size(); i++) {
            boolean currentOk = project(viewProjection, camPos, points.get(i), gw, gh, current);
            if (previousOk && currentOk) {
                double t = (double) (i - 1) / segments;
                SciFiPathStyle.segment(g, previous[0], previous[1], current[0], current[1],
                        t, phase, rgb, Math.max(1, width));
                if (SciFiPathStyle.isChevronAt(i)) {
                    SciFiPathStyle.chevron(g, previous[0], previous[1], current[0], current[1],
                            rgb, Math.max(1, width));
                }
            }
            int[] swap = previous;
            previous = current;
            current = swap;
            previousOk = currentOk;
        }
    }

    private static boolean project(Matrix4fc viewProjection, Vec3 camPos, Vec3 world, int gw, int gh,
                                   int[] out) {
        return WorldRender.project(viewProjection, camPos.x, camPos.y, camPos.z,
                world.x, world.y, world.z, gw, gh, out);
    }

    // ------------------------------------------------------------------
    // Route
    // ------------------------------------------------------------------

    /**
     * Every route, each in its source's colour. Secondaries first, lowest priority first, the primary
     * last so it lies on top where routes share a corridor. Each secondary is lifted a little higher
     * than the last and drawn dimmer and thinner, so two routes along the same blocks read as two
     * lines side by side instead of one line flickering between colours.
     */
    private static void drawPaths(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                  SBSConfig.PathfindingSettings cfg) {
        PathfindingManager manager = PathfindingManager.getInstance();
        List<Route> routes = manager.routes();
        Route primary = manager.primary();
        int rank = 0;
        for (int i = routes.size() - 1; i >= 0; i--) {
            Route route = routes.get(i);
            if (route == primary || route.paused() || route.path().size() < 2) {
                continue;
            }
            rank++;
            drawRoute(g, viewProjection, camPos, cfg, route, dim(routeRgb(cfg, route.source())),
                    PATH_WIDTH, SECONDARY_LIFT * rank, SECONDARY_CUBE_SCALE);
        }
        if (primary != null && primary.path().size() >= 2) {
            int rgb = routeRgb(cfg, primary.source());
            drawRoute(g, viewProjection, camPos, cfg, primary, primary.stale() ? dim(rgb) : rgb,
                    PATH_WIDTH + 1, 0.0, 1.0);
        }
    }

    /** One route, in whichever style is configured. */
    private static void drawRoute(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                  SBSConfig.PathfindingSettings cfg, Route route, int rgb, int width,
                                  double lift, double cubeScale) {
        List<BlockPos> path = route.path();
        // Line first, cubes on top: that way the cubes cover the line's corner joins rather than
        // being buried under them when both are on.
        if (cfg.pathStyle.drawsLine()) {
            drawLinePath(g, viewProjection, camPos, route, path, rgb, width, lift);
        }
        if (cfg.pathStyle.drawsCubes()) {
            drawCubePath(g, viewProjection, camPos, cfg, route, path, rgb, lift, cubeScale);
        }
        drawPadHints(g, viewProjection, camPos, Minecraft.getInstance().font, route, path, rgb, lift);
        drawSneakHints(g, viewProjection, camPos, Minecraft.getInstance().font, route, path, lift);
    }

    /**
     * "Sneak" over the first node of every run of sneak nodes - where the player has to crouch.
     * Sneaking also keeps them from walking off an edge; the route does not depend on that.
     */
    private static void drawSneakHints(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                       Font font, Route route, List<BlockPos> path, double lift) {
        if (route.sneakNodes().isEmpty()) {
            return;
        }
        double[] c = route.centres();
        byte[] flags = route.nodeFlags();
        int[] screen = POINT_CURRENT;
        for (int i = 0; i < path.size(); i++) {
            if (!sneak(flags, i) || (i > 0 && sneak(flags, i - 1))) {
                continue;
            }
            if (WorldRender.project(viewProjection, camPos.x, camPos.y, camPos.z,
                    c[i * 3], c[i * 3 + 1] + (1.2 + lift * 4), c[i * 3 + 2],
                    g.guiWidth(), g.guiHeight(), screen)) {
                g.centeredText(font, SNEAK_HINT, screen[0], screen[1],
                        SciFiPathStyle.argb(SciFiPathStyle.SNEAK_RGB, 255));
            }
        }
    }

    private static boolean sneak(byte[] flags, int i) {
        return (flags[i] & Route.NODE_SNEAK) != 0;
    }

    private static boolean hop(byte[] flags, int i) {
        return (flags[i] & Route.NODE_HOP) != 0;
    }

    private static boolean pad(byte[] flags, int i) {
        return (flags[i] & Route.NODE_PAD) != 0;
    }

    /** How much higher each further secondary route is drawn, in blocks. */
    private static final double SECONDARY_LIFT = 0.07;

    /** Secondary routes' cubes, relative to the primary's. */
    private static final double SECONDARY_CUBE_SCALE = 0.7;

    /**
     * A source's colour. The dev waypoints keep the old shared Path Color until the player picks one
     * for them, so the dev page's colour row still does what it says.
     */
    public static int routeRgb(SBSConfig.PathfindingSettings cfg, RouteSource source) {
        if (source == RouteSource.DEV && (cfg.routeColorHex == null
                || sbs.modid.client.core.render.OverlayColor.parseHex(
                        cfg.routeColorHex.get(source.id())) == null)) {
            return cfg.pathRgb();
        }
        return cfg.routeRgb(source);
    }

    /** A secondary's colour: the source's own, pulled a third of the way toward black. */
    static int dim(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int gr = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return ((r * 2 / 3) << 16) | ((gr * 2 / 3) << 8) | (b * 2 / 3);
    }

    /**
     * A trail of small glowing cubes with the pulse running through them.
     *
     * <p>Only every {@code cubeSpacing}-th node gets one: a cube per block is both visually noisy and
     * needlessly expensive, since each cube costs twelve projected edges.
     */
    private static void drawCubePath(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                     SBSConfig.PathfindingSettings cfg, Route route, List<BlockPos> path,
                                     int rgb, double lift, double cubeScale) {
        double phase = SciFiPathStyle.pulsePhase();
        double size = Math.max(0.05, cfg.cubeSize / 100.0 * cubeScale);
        int spacing = Math.max(1, cfg.cubeSpacing);
        int last = path.size() - 1;
        double[] c = route.centres();
        byte[] flags = route.nodeFlags();

        for (int i = 0; i < path.size(); i++) {
            // Always mark the final node, so the route visibly ends AT the waypoint rather than
            // wherever the spacing happened to land. Both ends of a teleport get the same treatment:
            // a jump the spacing skipped would leave the player with no cube to aim the ability from.
            if (i % spacing != 0 && i != last && !isHopEnd(flags, i)) {
                continue;
            }
            double t = (double) i / last;
            // Raised by the cube's own half-height so it sits ON the floor, not sunk into it.
            SciFiPathStyle.cube(g, viewProjection, camPos,
                    c[i * 3], c[i * 3 + 1] + size / 2.0 + lift, c[i * 3 + 2],
                    size, t, phase, sneak(flags, i) ? SciFiPathStyle.SNEAK_RGB : rgb);
        }
    }

    /**
     * The route as a layered, pulsing conduit with periodic direction chevrons.
     *
     * <p>Each node is transformed once, into clip space, and shared by the two segments it joins.
     * A segment with one end behind the camera is cut at the near plane rather than dropped, so a
     * route that runs past the player into view stays drawn while turning; one wholly beyond a side
     * of the screen is skipped before it costs a divide (see {@link WorldRender#projectSegment}).
     */
    private static void drawLinePath(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                     Route route, List<BlockPos> path, int rgb, int width, double lift) {
        int gw = g.guiWidth();
        int gh = g.guiHeight();
        double phase = SciFiPathStyle.pulsePhase();
        int segments = path.size() - 1;
        double[] c = route.centres();
        byte[] flags = route.nodeFlags();
        double camX = camPos.x;
        double camY = camPos.y;
        double camZ = camPos.z;
        int[] s = SEGMENT;

        Vector4f previous = LINE_PREVIOUS;
        Vector4f current = LINE_CURRENT;
        WorldRender.toClip(viewProjection, camX, camY, camZ, c[0], c[1] + lift, c[2], previous);
        for (int i = 1; i < path.size(); i++) {
            WorldRender.toClip(viewProjection, camX, camY, camZ,
                    c[i * 3], c[i * 3 + 1] + lift, c[i * 3 + 2], current);
            double t = (double) (i - 1) / segments;
            int state = WorldRender.projectSegment(previous, current, gw, gh, s);
            // A node the route teleports into is the far end of a jump, so the segment leading
            // into it is one the player never walks - see SciFiPathStyle.hop.
            if (pad(flags, i)) {
                // A jump pad's flight: an arc from the pad to the landing, never walked. The arc
                // rises off the straight segment, so it is culled per piece rather than by `state`.
                drawPadArc(g, viewProjection, camPos, c, i - 1, i, t, phase, rgb, width, lift);
            } else if (state == WorldRender.SEGMENT_CULLED) {
                // nothing of it is on screen
            } else if (hop(flags, i)) {
                SciFiPathStyle.hop(g, s[0], s[1], s[2], s[3], t, phase, rgb, width);
            } else if (sneak(flags, i) || sneak(flags, i - 1)) {
                // In, through or out of a 1.5-block gap: the player has to be crouched.
                SciFiPathStyle.segment(g, s[0], s[1], s[2], s[3], t, phase, SciFiPathStyle.SNEAK_RGB, width);
            } else {
                SciFiPathStyle.segment(g, s[0], s[1], s[2], s[3], t, phase, rgb, width);
            }
            // Only on a segment whose far end is the real node: on a near-clipped one that end is
            // wherever the screen clip cut it, and an arrowhead there would point at nothing.
            if (state == WorldRender.SEGMENT_FRONT && SciFiPathStyle.isChevronAt(i)) {
                SciFiPathStyle.chevron(g, s[0], s[1], s[2], s[3], rgb, width);
            }
            Vector4f swap = previous;
            previous = current;
            current = swap;
        }
    }

    /**
     * A jump pad's flight as a dashed parabola from the pad to the landing. The apex rises a quarter
     * of the flight's length (at least three blocks) - a picture of "you will be thrown", not a
     * prediction of the real trajectory, which the pad data does not record.
     *
     * @param c    the route's {@link Route#centres()}
     * @param from node index of the pad, {@code to} of the landing
     */
    private static void drawPadArc(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                   double[] c, int from, int to, double t, double phase, int rgb,
                                   int width, double lift) {
        double ax = c[from * 3];
        double ay = c[from * 3 + 1] + lift;
        double az = c[from * 3 + 2];
        double bx = c[to * 3];
        double by = c[to * 3 + 1] + lift;
        double bz = c[to * 3 + 2];
        double dx = bx - ax;
        double dy = by - ay;
        double dz = bz - az;
        double apex = Math.max(3.0, Math.sqrt(dx * dx + dy * dy + dz * dz) / 4.0);
        int gw = g.guiWidth();
        int gh = g.guiHeight();
        int[] s = ARC_SEGMENT;
        Vector4f previous = ARC_PREVIOUS;
        Vector4f current = ARC_CURRENT;
        WorldRender.toClip(viewProjection, camPos.x, camPos.y, camPos.z, ax, ay, az, previous);
        for (int k = 1; k <= PAD_ARC_STEPS; k++) {
            double u = (double) k / PAD_ARC_STEPS;
            WorldRender.toClip(viewProjection, camPos.x, camPos.y, camPos.z,
                    ax + u * (bx - ax), ay + u * (by - ay) + apex * 4 * u * (1 - u), az + u * (bz - az),
                    current);
            if (WorldRender.projectSegment(previous, current, gw, gh, s) != WorldRender.SEGMENT_CULLED) {
                SciFiPathStyle.hop(g, s[0], s[1], s[2], s[3], t, phase, rgb, width);
            }
            Vector4f swap = previous;
            previous = current;
            current = swap;
        }
    }

    /** "Step on the jump pad" over every pad the route uses. The player walks on; nothing is pressed. */
    private static void drawPadHints(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                     Font font, Route route, List<BlockPos> path, int rgb, double lift) {
        if (route.padNodes().isEmpty()) {
            return;
        }
        double[] c = route.centres();
        byte[] flags = route.nodeFlags();
        int[] screen = POINT_CURRENT;
        for (int i = 1; i < path.size(); i++) {
            if (!pad(flags, i)) {
                continue;
            }
            int at = (i - 1) * 3;
            if (WorldRender.project(viewProjection, camPos.x, camPos.y, camPos.z,
                    c[at], c[at + 1] + (1.6 + lift * 4), c[at + 2], g.guiWidth(), g.guiHeight(), screen)) {
                g.centeredText(font, PAD_HINT, screen[0], screen[1], SciFiPathStyle.argb(rgb, 255));
            }
        }
    }

    /** Points per pad arc: enough for a smooth curve, few enough to stay cheap per frame. */
    private static final int PAD_ARC_STEPS = 16;

    /** Whether node {@code i} is either end of a teleport hop. */
    private static boolean isHopEnd(byte[] flags, int i) {
        return hop(flags, i) || (i + 1 < flags.length && hop(flags, i + 1));
    }

    // ------------------------------------------------------------------
    // Waypoints
    // ------------------------------------------------------------------

    /** A pulsing marker and a light beam on every waypoint; the routed one is emphasised. */
    private static void drawWaypoints(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                      SBSConfig.PathfindingSettings cfg, Font font,
                                      Set<Waypoint> marked) {
        Waypoint routed = PathfindingManager.getInstance().target();
        // The global preset is the fallback, not the answer: a waypoint carrying its own colour wins,
        // so one publisher can draw two sets in two colours (honey trees against hives) without the
        // renderer knowing what either is. Resolved per waypoint rather than hoisted, which is the
        // whole change - it used to be one colour for every marker in the world.
        int preset = cfg.waypointRgb();
        double breath = breath();
        // Occlusion answers are reused for a few ticks per marker; see MarkerRenderCache.
        long tick = Minecraft.getInstance().level.getGameTime();

        // 0 outside the Dwarven Mines, where the player sets how far waypoints reach.
        int mines = dwarvenRange();

        for (Waypoint waypoint : PathRouting.visibleWaypoints()) {
            BlockPos pos = waypoint.boxDrop == 0 ? waypoint.pos() : waypoint.pos().below(waypoint.boxDrop);
            boolean active = waypoint == routed;
            int rgb = waypoint.rgb(preset);

            // Distance first, because it decides whether this marker is drawn at all: a set can cap
            // its own range, and a waypoint asking to fade near the player is invisible inside its
            // own fade radius. Finding either out before the occlusion ray means the ray is never
            // cast for a marker nobody can see. The two are independent - a capped set still fades
            // up close, and everything a waypoint says nothing about scales by 1.0 and is unchanged.
            double distance = camPos.distanceTo(centre(pos));
            if (waypoint.maxDistance > 0 && distance > waypoint.maxDistance) {
                continue;   // the publisher capped this set's range; out of range is not drawn at all
            }
            if (mines > 0 && distance > mines && (waypoint.isCommission() || waypoint.isDwarvenHelper())) {
                continue;
            }
            double alphaScale = waypoint.alphaScale(distance);
            if (alphaScale < MIN_VISIBLE_SCALE) {
                continue;
            }
            // Off screen is decided before the occlusion ray and the label: the box spans the bloom
            // shell, the beam and the label anchor, widened by how far a label can reach sideways.
            float labelScale = waypoint.labelSize == null ? 1.0f : waypoint.labelSize.scale();
            double beamTop = waypoint.beam && waypoint.farMarker ? FAR_BEAM_HEIGHT : BEAM_HEIGHT;
            boolean inView = WorldRender.boxInView(viewProjection, camPos.x, camPos.y, camPos.z,
                    pos.getX() - CULL_GROW, pos.getY() - CULL_GROW, pos.getZ() - CULL_GROW,
                    pos.getX() + 1 + CULL_GROW, pos.getY() + 1 + beamTop + 0.4, pos.getZ() + 1 + CULL_GROW,
                    g.guiWidth(), g.guiHeight(), LABEL_CULL_MARGIN * labelScale);
            Perf.countMarker(inView);
            if (!inView) {
                continue;
            }
            if (!waypoint.throughWalls
                    && MarkerRenderCache.of(waypoint).occluded(camPos, centre(pos).add(0, 0.5, 0), tick)) {
                continue;   // the caller asked for this one to hide behind terrain
            }
            // A null box from a hand-edited file is the default outline, never a marker with no box.
            MarkerBox box = waypoint.box == null ? MarkerBox.OUTLINE : waypoint.box;
            if (box.filled()) {
                fillMarker(g, viewProjection, camPos, pos, rgb, alphaScale);
            }
            if (box.outline()) {
                drawMarker(g, viewProjection, camPos, pos, rgb, active, breath, alphaScale);
            }
            if (waypoint.beam) {
                drawBeam(g, viewProjection, camPos, pos, rgb, active, alphaScale, waypoint.farMarker);
            }

            // A route's destination marker already carries this waypoint's name and distance;
            // a second label on the same spot would just be the same words twice. A nameless
            // waypoint is a box only - the second half of a marked double chest.
            boolean named = waypoint.name != null && !waypoint.name.isEmpty();
            if (named && distance <= labelRange(waypoint, mines) && (waypoint.nametag || !marked.contains(waypoint))) {
                drawLabel(g, viewProjection, camPos, font, waypoint, pos, rgb, active, distance,
                        alphaScale);
            }
        }
    }

    /**
     * An alpha scaled by a waypoint's opacity and near-fade, never below zero.
     *
     * <p>Rounded rather than truncated so a percentage round-trips to the alpha it came from - 52 %
     * of 255 is 132.6, and the requested value is 133.
     */
    private static int scaled(int alpha, double scale) {
        return Math.max(0, (int) Math.round(alpha * scale));
    }

    /** The marker box: a bloom shell plus a crisp core that breathes. */
    private static void drawMarker(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                   BlockPos pos, int rgb, boolean active, double breath,
                                   double alphaScale) {
        // The active waypoint breathes; the others sit still so the target stands out.
        double grow = active ? 0.04 + 0.05 * breath : 0.02;
        int coreAlpha = active ? (int) (170 + 85 * breath) : 130;

        box(g, viewProjection, camPos, pos, grow + 0.05,
                SciFiPathStyle.argb(rgb, scaled(40, alphaScale)), active ? 4 : 3);
        box(g, viewProjection, camPos, pos, grow,
                SciFiPathStyle.argb(rgb, scaled(coreAlpha, alphaScale)), active ? 2 : 1);
    }

    /**
     * The filled box: the block's projected silhouette at a low alpha. {@code fillBox} fills the
     * screen-space bounding rectangle, so this reads as a glow over the block rather than a cube -
     * the shape the HUD pipeline can draw, and why the outline stays available beside it.
     */
    private static void fillMarker(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                   BlockPos pos, int rgb, double alphaScale) {
        WorldRender.fillBox(g, viewProjection, camPos,
                pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1,
                SciFiPathStyle.argb(rgb, scaled(70, alphaScale)));
    }

    /** Draws a cube around a block, inflated by {@code grow} on every side. */
    private static void box(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                            BlockPos pos, double grow, int color, int width) {
        WorldRender.boxEdges(g, viewProjection, camPos,
                pos.getX() - grow, pos.getY() - grow, pos.getZ() - grow,
                pos.getX() + 1 + grow, pos.getY() + 1 + grow, pos.getZ() + 1 + grow,
                color, width);
    }

    /**
     * A vertical light beam above the waypoint, built from stacked slices whose alpha falls off with
     * height. That is what makes a waypoint findable across a room without hunting for a small box.
     * A {@link Waypoint#farMarker} gets a beacon instead - {@link #FAR_BEAM_HEIGHT} tall and starting
     * stronger - because across the island a faint three-block line is a few pixels nobody spots.
     */
    private static void drawBeam(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                 BlockPos pos, int rgb, boolean active, double alphaScale, boolean far) {
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        double baseY = pos.getY() + 1.0;
        int gw = g.guiWidth();
        int gh = g.guiHeight();
        int topAlpha = far ? (active ? 200 : 160) : (active ? 120 : 60);
        double height = far ? FAR_BEAM_HEIGHT : BEAM_HEIGHT;
        int slices = far ? FAR_BEAM_SLICES : BEAM_SLICES;

        float[] previous = BEAM_PREVIOUS;
        float[] current = BEAM_CURRENT;
        boolean previousOk = WorldRender.projectExact(viewProjection, camPos.x, camPos.y, camPos.z,
                x, baseY, z, gw, gh, previous);
        for (int i = 1; i <= slices; i++) {
            double y = baseY + height * i / slices;
            boolean currentOk = WorldRender.projectExact(viewProjection, camPos.x, camPos.y, camPos.z,
                    x, y, z, gw, gh, current);
            if (previousOk && currentOk) {
                int alpha = (int) (topAlpha * (1.0 - (double) i / slices));
                WorldRender.line(g, previous[0], previous[1], current[0], current[1],
                        SciFiPathStyle.argb(rgb, scaled(alpha, alphaScale)), active ? 3 : 2);
            }
            float[] swap = previous;
            previous = current;
            current = swap;
            previousOk = currentOk;
        }
    }

    /**
     * Moves the pose to a projected label point, on whole screen pixels rather than whole GUI pixels:
     * the label follows its block smoothly and the letters stay sharp.
     */
    static void moveToLabel(GuiGraphicsExtractor g, float[] screen) {
        float pixels = Minecraft.getInstance().getWindow().getGuiScale();
        g.pose().translate(Math.round(screen[0] * pixels) / pixels, Math.round(screen[1] * pixels) / pixels);
    }

    private static void drawLabel(GuiGraphicsExtractor g, Matrix4fc viewProjection, Vec3 camPos,
                                  Font font, Waypoint waypoint, BlockPos pos, int rgb,
                                  boolean active, double distance, double alphaScale) {
        float[] screen = LABEL_POINT;
        if (!WorldRender.projectExact(viewProjection, camPos.x, camPos.y, camPos.z,
                pos.getX() + 0.5, pos.getY() + (waypoint.nametag ? NAMETAG_HEIGHT : PATH_Y_OFFSET + BEAM_HEIGHT + 0.4), pos.getZ() + 0.5,
                g.guiWidth(), g.guiHeight(), screen)) {
            return;
        }
        PathfindingManager manager = PathfindingManager.getInstance();
        int state = MarkerRenderCache.STATE_PLAIN;
        if (active && manager.noRoute() && !manager.searching()) {
            // Another island with no known pad: no line at all, and the reason where the eye is.
            state = MarkerRenderCache.STATE_NO_ROUTE;
        } else if (active && !manager.reachedGoal() && !manager.searching()) {
            // Be honest when the route only gets close rather than all the way there.
            state = MarkerRenderCache.STATE_PARTIAL;
        }
        // Built only when the rounded distance, the name or the route state changes - not per frame.
        MarkerRenderCache cache = MarkerRenderCache.of(waypoint);
        Component label = cache.label(waypoint, (int) Math.round(distance), state);
        // The label size scales both lines about the projected anchor, so a larger label grows
        // upward and outward from the same point instead of drifting off the beam.
        float labelScale = waypoint.labelSize == null ? 1.0f : waypoint.labelSize.scale();
        g.pose().pushMatrix();
        moveToLabel(g, screen);
        if (labelScale != 1.0f) {
            g.pose().scale(labelScale);
        }
        String sub = waypoint.subLabel;
        boolean hasSub = sub != null && !sub.isEmpty();
        if (waypoint.nametag) {
            g.pose().translate(0, -(font.lineHeight * (hasSub ? 2 : 1) + NAMETAG_GAP));
        }
        if (waypoint.nametag) {
            int half = cache.labelWidth(font) / 2;
            g.fill(-half - 2, -2, half + 2, font.lineHeight,
                    SciFiPathStyle.argb(0x000000, scaled(NAMETAG_PLATE_ALPHA, alphaScale)));
        }
        g.centeredText(font, label, 0, 0,
                SciFiPathStyle.argb(waypoint.nametag ? 0xFFFFFF : rgb, scaled(255, alphaScale)));

        // A second line under the name, for state that belongs to the marker but is not its name.
        // Drawn at the same alpha so it fades with the marker, and in its own colour when it has
        // one - the honey timer's amber/green is the readout, not decoration.
        if (hasSub) {
            int subRgb = cache.subRgb(waypoint.subLabelColorHex, rgb);
            g.centeredText(font, cache.sub(sub), 0, font.lineHeight,
                    SciFiPathStyle.argb(subRgb, scaled(255, alphaScale)));
        }
        g.pose().popMatrix();
    }

    /**
     * Whether a solid block sits between the camera and {@code target} – the depth test this
     * renderer does not get for free.
     *
     * <p>The world overlay projects world points onto the HUD, so nothing here is ever hidden by
     * terrain on its own; a waypoint that asked not to be drawn through walls has to be tested by
     * hand. Only called for those, so the ray costs nothing for everything else.
     */
    static boolean occluded(Vec3 camPos, Vec3 target) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return false;
        }
        HitResult hit = minecraft.level.clip(new ClipContext(camPos, target,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, minecraft.player));
        return hit.getType() == HitResult.Type.BLOCK
                && hit.getLocation().distanceToSqr(camPos) < target.distanceToSqr(camPos) - 1.0;
    }

    /** A 0..1 triangle wave driving the marker pulse (long modulo first – see SciFiPathStyle). */
    private static double breath() {
        double t = (System.currentTimeMillis() % MARKER_PERIOD_MS) / (double) MARKER_PERIOD_MS;
        return t < 0.5 ? t * 2 : (1 - t) * 2;
    }

    /** The centre of a block, lifted slightly so a path line rests on the floor. */
    private static Vec3 centre(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + PATH_Y_OFFSET, pos.getZ() + 0.5);
    }
}
