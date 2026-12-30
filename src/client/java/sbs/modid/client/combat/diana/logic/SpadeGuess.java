/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;
import sbs.modid.client.combat.diana.model.DianaParticleData;
import sbs.modid.client.combat.diana.model.GuessStage;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.helper.rift.model.Certainty;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Where the spade's Echo points: the trail's direction, and the distance its notes give away.
 *
 * <h2>The signal (captured 2026-10-04)</h2>
 *
 * <p>Echo (right click with the spade) draws a trail of points out from the player toward a burrow,
 * one point every two ticks. Each point is three particle packets - {@code dripping_lava} at speed
 * -0.5, which is the {@code SPADE_TRAIL} signature this collects, plus a firework and an enchant
 * packet - and one {@code block.note_block.harp} sound at the same place. The trail curves toward
 * the burrow as it goes and stops after at most about forty points, often long before reaching it.
 *
 * <h2>The curve (2026-12-01)</h2>
 *
 * <p>The trail is a cubic Bézier drawn at equal steps of {@code t}, from the player to the top of
 * the burrow block, with its third control point three blocks straight above the burrow. Fitting a
 * cubic per axis to the points seen so far and following it to where it stops moving sideways gives
 * the burrow's block itself: replayed over the capture below, every Echo lands on the block from
 * its eighth point, and within two blocks from its fifth - up to 240 blocks out. See
 * {@link #curveEnd}. The rule that follows is only the fallback for a trail the curve does not fit.
 *
 * <h2>The pitch rule</h2>
 *
 * <p>The harp's pitch starts near 0.5 and rises by a fixed step per point, and that step is
 * inversely proportional to how far the burrow is from the trail's first point:
 * {@code distance = scale / step + offset}, with both numbers in {@link DianaParticleData.EchoDistance}.
 *
 * <p>The direction is the trail's closing tangent, flattened: the trail bends toward the burrow and
 * is still bending when it stops, so its end points at the burrow and its start does not. The guess
 * is where that tangent, cast on from the latest point, is the note distance from the first point.
 * Replayed over the eleven Echoes of the capture whose burrow was then dug, the finished trail puts
 * the guess within about 2 blocks of it up to 200 blocks out, about 5 off at 240 and 12 off at 166 -
 * a 13-point trail. The chord from the first point to the latest, which this replaced, missed by up
 * to 6 at 200, 11 at 240 and 23 at 166: nearly all of that was direction, not distance. The first
 * few points curve and give a poor direction, so the guess appears after {@link #MIN_POINTS} points
 * and keeps moving onto the burrow as the trail grows.
 *
 * <p>This replaces a cubic fit and an extrapolation whose five constants came from another client's
 * description of the old spade ability; the same capture had the player marking its guesses wrong.
 *
 * <h2>The gates</h2>
 *
 * <p>Points and notes are only collected in a window after the ability fires, each point within a
 * few blocks of the previous one, each note within a few blocks of the trail. The Hub is full of
 * other players using the same ability, and their notes spliced into this trail would change the
 * step - which is the distance.
 */
public final class SpadeGuess {

    private static final SpadeGuess INSTANCE = new SpadeGuess();

    /** How long after the ability the trail still belongs to it. The longest captured ran 78 ticks. */
    private static final long WINDOW_MS = 5_000L;

    /**
     * Furthest a new trail point may be from the previous one and still be the same trail.
     *
     * <p>The trail speeds up along its curve: in the 2026-10-04 capture the largest step was already
     * 2.9 blocks on a 65-block Echo. This used to be 3.0, so a slightly faster trail lost one point
     * and then every later one (each is measured from the last point kept), and froze before it had
     * enough points for a guess - an Echo with a visible trail and no marker. A point of somebody
     * else's trail that slips in under this is still caught: it breaks the cubic fit, and their
     * notes fail the note radius.
     */
    private static final double MAX_STEP = 6.0;

    /** Below this, two points are the same point and add nothing. */
    private static final double MIN_STEP = 1.0E-4;

    /** Furthest a harp note may be from the latest trail point and still be this trail's. */
    private static final double NOTE_RADIUS = 3.0;

    /** Points and notes before a guess is shown. Fewer give a direction tens of degrees off. */
    static final int MIN_POINTS = 6;

    /** Past this the trail has been drawn and extra points are somebody else's. */
    private static final int MAX_POINTS = 64;

    /**
     * Trail steps the closing tangent is taken over. Replayed over the capture, spans of 2 to 8 all
     * land within a block of each other; short spans follow the curve's end more closely.
     */
    private static final int TANGENT_SPAN = 3;

    /** Below this the closing steps have no length to take a direction from. */
    private static final double MIN_TANGENT = 0.1;

    /** A step this small would put the burrow thousands of blocks away; it is not a reading. */
    private static final double MIN_PITCH_STEP = 1.0E-3;

    /**
     * A right click this soon after the last trail point does not start a new trail. The capture has
     * players clicking again while a trail is still being drawn ("This ability is on cooldown");
     * restarting there would make a mid-trail point the "first" one, and the distance is measured
     * from the first.
     */
    private static final long BUSY_MS = 250L;

    /** Ticks between estimates. A point arrives every two ticks. */
    private static final int FIT_EVERY_TICKS = 4;

    /** Fewest points a cubic is fitted to. Four always fit exactly and so prove nothing. */
    static final int CURVE_MIN_POINTS = 5;

    /** Furthest any point may sit from the fitted cubic. One trail leaves well under a thousandth. */
    private static final double CURVE_TOLERANCE = 0.05;

    /**
     * How slow, as a share of the fastest it was seen moving, the curve must get to count as stopped.
     * On six points of a long Echo the true end still reads about 0.05; one axis's stop alone
     * is far above this.
     */
    private static final double CURVE_STOP = 0.15;

    /** Past this index the "end" is a numerical accident; the longest captured curve ends at 127. */
    private static final double MAX_CURVE_INDEX = 1000.0;

    /** Further than the Hub is wide is not a burrow. */
    private static final double MAX_CURVE_DISTANCE = 450.0;

    /** Index step of the scan for where the curve stops; refined to well under it afterwards. */
    private static final double SCAN_STEP = 0.25;

    /** How far either side of the scan's best index the refinement looks. */
    private static final double SETTLE_SPAN = SCAN_STEP;

    /** How far up and down from the trail's start the ground under a guess is searched for. */
    private static final int GROUND_SEARCH_UP = 12;
    private static final int GROUND_SEARCH_DOWN = 30;

    /** Earlier guesses held at once; past this the oldest goes. Hypixel runs a few chains at a time. */
    static final int MAX_KEPT = 8;

    /**
     * Two guesses this close on the flat are one burrow: a second Echo at it, or a dig a block off
     * a pitch-rule guess. Real burrows are tens of blocks apart.
     */
    static final double SAME_BURROW_BLOCKS = 3.0;

    /**
     * How far above or below the block under the curve's end burrow ground may be and still be that
     * curve's burrow. The captured curves end exactly one block above it; further off, the end is not
     * on the ground at all and the curve is not the trail's.
     */
    private static final int CURVE_GROUND_SLACK = 2;

    /**
     * Furthest the trail's first point may be from the player's eyes when the ability fired. The
     * trail starts at the player; a first point further away is another player's Echo, and every
     * later point would follow that trail instead. Generous on purpose: the server's view of the
     * player lags the client's by a few ticks.
     */
    private static final double FIRST_POINT_RADIUS = 8.0;

    private final List<Vec3> trail = new ArrayList<>();

    /** Where the player's eyes were when the ability fired; {@code null} when that is not known. */
    private Vec3 abilityEye;

    /** The harp pitches belonging to {@link #trail}, in arrival order. */
    private final List<Double> notes = new ArrayList<>();

    /** The trail's size at the last estimate, so an unchanged trail is not re-estimated. */
    private int fittedSize;

    private int ticksSinceFit;

    /** When the ability was last used. Zero means "not collecting". */
    private long abilityAt;

    /** When the last trail point was kept. */
    private long lastPointAt;

    /** The live guess, or {@code null}. */
    private volatile BlockPos guess;

    private volatile long guessAt;

    /** The distance the notes gave for {@link #guess}, for the readout. */
    private volatile double guessDistance;

    /** Whether {@link #guess} is the trail curve's end rather than the pitch rule's estimate. */
    private volatile boolean guessExact;

    /** How many digs the player has already put into the current guess, carried on promotion. */
    private int guessDigs;

    /**
     * Earlier Echoes' guesses, oldest first. A new Echo used to replace the last guess, so a player
     * working several chains at once lost every burrow but the newest; each one now stays until it
     * is dug, seen as a real burrow, or {@link #MAX_KEPT} newer ones push it out. Copy-on-write:
     * written a few times a minute, read by the marker publisher every tick.
     */
    private final List<Kept> kept = new CopyOnWriteArrayList<>();

    private volatile GuessStage stage = GuessStage.IDLE;

    /**
     * Trail particles that arrived while nothing was collecting. A non-zero count with no guesses
     * means the trail arrives but the right click that should start collecting did not reach us.
     */
    private volatile long unclaimedTrail;

    /** What one estimate produced: where on the flat, and how far from the trail's start. */
    record Estimate(double x, double z, double distance, double step, double y) {

        /** Whether this came from the curve's end, which also knows the height; NaN otherwise. */
        boolean onCurve() {
            return !Double.isNaN(y);
        }
    }

    private SpadeGuess() {
    }

    public static SpadeGuess getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.DianaSettings cfg() {
        return ConfigManager.getInstance().get().diana;
    }

    /** The live guess, or {@code null} when there is none. */
    public BlockPos guess() {
        return guess;
    }

    /**
     * Whether the live guess is the end of the trail's own curve - the burrow's block, not an
     * estimate - and so a place the pathfinder may route to.
     */
    public boolean exact() {
        return guess != null && guessExact;
    }

    /** How sure anyone should be about {@link #guess}, given where its constants came from. */
    public Certainty certainty() {
        DianaParticleData data = DianaParticles.data();
        return data == null || data.echo == null ? Certainty.UNKNOWN : data.echo.resolvedCertainty();
    }

    /**
     * The player used the spade's ability. Starts a new trail rather than adding to the last one:
     * two trails read as one give a step, and therefore a distance, belonging to neither.
     */
    public void onAbilityUsed() {
        if (!cfg().enabled || !cfg().spadeGuess) {
            return;
        }
        if (collecting() && System.currentTimeMillis() - lastPointAt < BUSY_MS) {
            return;
        }
        // The last trail's guess still points at a burrow: it stays on the map until that is dug.
        BlockPos previous = guess;
        if (previous != null) {
            List<Kept> next = withKept(kept, new Kept(previous, guessExact), MAX_KEPT);
            kept.clear();
            kept.addAll(next);
        }
        guess = null;
        guessExact = false;
        guessDigs = 0;
        trail.clear();
        notes.clear();
        fittedSize = 0;
        abilityAt = System.currentTimeMillis();
        Minecraft minecraft = Minecraft.getInstance();
        abilityEye = minecraft == null || minecraft.player == null ? null : minecraft.player.getEyePosition();
        stage = GuessStage.COLLECTING;
        unclaimedTrail = 0L;
    }

    /** A guess from an earlier Echo, still waiting to be dug. */
    public record Kept(BlockPos pos, boolean exact) {
    }

    /** The earlier Echoes' guesses, oldest first. Read-only. */
    public List<Kept> kept() {
        return Collections.unmodifiableList(kept);
    }

    /** Whether any spade guess is on the map, live or kept. */
    public boolean any() {
        return guess != null || !kept.isEmpty();
    }

    /**
     * The guess to head for: the live one - the Echo just fired - else the kept one nearest the
     * player. {@code null} when there is none.
     */
    public BlockPos nearestGuess() {
        BlockPos live = guess;
        if (live != null) {
            return live;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vec3 at = minecraft == null || minecraft.player == null ? null : minecraft.player.position();
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Kept k : kept) {
            double distance = at == null ? 0.0 : at.distanceToSqr(Vec3.atCenterOf(k.pos()));
            if (best == null || distance < bestDistance) {
                best = k.pos();
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * {@code list} with {@code add} appended: any guess for the same burrow replaced, and the oldest
     * dropped past {@code max}. Pure.
     */
    static List<Kept> withKept(List<Kept> list, Kept add, int max) {
        List<Kept> out = new ArrayList<>(list.size() + 1);
        for (Kept k : list) {
            if (!sameBurrow(k.pos(), add.pos())) {
                out.add(k);
            }
        }
        out.add(add);
        while (out.size() > max) {
            out.remove(0);
        }
        return out;
    }

    /** {@code list} without the guesses for the burrow at {@code pos}. Pure. */
    static List<Kept> withoutBurrow(List<Kept> list, BlockPos pos) {
        List<Kept> out = new ArrayList<>(list.size());
        for (Kept k : list) {
            if (!sameBurrow(k.pos(), pos)) {
                out.add(k);
            }
        }
        return out;
    }

    /** Whether two blocks are one burrow: within {@link #SAME_BURROW_BLOCKS} on the flat. */
    static boolean sameBurrow(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz <= SAME_BURROW_BLOCKS * SAME_BURROW_BLOCKS;
    }

    private void dropKept(BlockPos pos) {
        if (kept.isEmpty()) {
            return;
        }
        List<Kept> next = withoutBurrow(kept, pos);
        if (next.size() != kept.size()) {
            kept.clear();
            kept.addAll(next);
        }
    }

    /** One point of the trail. */
    public void onTrailParticle(double x, double y, double z) {
        if (!cfg().enabled || !cfg().spadeGuess) {
            return;
        }
        if (!collecting()) {
            unclaimedTrail++;
            return;
        }
        Vec3 point = new Vec3(x, y, z);
        if (trail.isEmpty()) {
            if (!startsAtPlayer(point, abilityEye)) {
                return;
            }
        } else {
            double step = trail.get(trail.size() - 1).distanceTo(point);
            if (step > MAX_STEP || step < MIN_STEP) {
                return;
            }
        }
        if (trail.size() < MAX_POINTS) {
            trail.add(point);
            lastPointAt = System.currentTimeMillis();
        }
    }

    /**
     * One harp note, from the sound packet. Kept when it sits on this trail: within
     * {@link #NOTE_RADIUS} of the latest point, or - for the note that arrives in the same tick as
     * the first point, possibly before it - the very first note of an empty trail.
     */
    public void onEchoNote(double x, double y, double z, float pitch) {
        if (!cfg().enabled || !cfg().spadeGuess || !collecting() || notes.size() >= MAX_POINTS) {
            return;
        }
        if (trail.isEmpty()) {
            if (notes.isEmpty()) {
                notes.add((double) pitch);
            }
            return;
        }
        if (trail.get(trail.size() - 1).distanceTo(new Vec3(x, y, z)) <= NOTE_RADIUS) {
            notes.add((double) pitch);
        }
    }

    /**
     * Whether a point can be the first of the player's own trail: within {@link #FIRST_POINT_RADIUS}
     * of their eyes at the ability. An unknown eye position accepts it, as before this check.
     */
    static boolean startsAtPlayer(Vec3 point, Vec3 eye) {
        return eye == null || eye.distanceTo(point) <= FIRST_POINT_RADIUS;
    }

    private boolean collecting() {
        return abilityAt != 0L && System.currentTimeMillis() - abilityAt <= WINDOW_MS;
    }

    /** Once per tick: re-estimate when the trail has grown, every {@link #FIT_EVERY_TICKS} ticks. */
    public void onClientTick() {
        ticksSinceFit++;
        if (trail.size() == fittedSize || ticksSinceFit < FIT_EVERY_TICKS
                || !cfg().enabled || !cfg().spadeGuess) {
            return;
        }
        ticksSinceFit = 0;
        fittedSize = trail.size();
        BlockPos landing = locate();
        if (landing != null) {
            if (!landing.equals(guess)) {
                guessDigs = 0;
            }
            guess = landing;
            guessAt = System.currentTimeMillis();
            stage = GuessStage.READY;
            // An earlier Echo at this burrow: the live guess is the same place, drawn once.
            dropKept(landing);
            DianaDebug.getInstance().note("echo guess -> " + landing.getX() + " " + landing.getY() + " "
                    + landing.getZ() + " at " + Math.round(guessDistance) + " blocks from "
                    + trail.size() + " point(s), " + notes.size() + " note(s)");
        }
    }

    /** The estimate turned into a block: the ground at the estimated spot, inside the Hub. */
    private BlockPos locate() {
        DianaParticleData data = DianaParticles.data();
        if (data == null || data.echo == null) {
            stage(GuessStage.FIT_FAILED);
            return null;
        }
        if (trail.size() < MIN_POINTS) {
            stage(GuessStage.COLLECTING);
            return null;
        }
        // The curve needs no notes; the pitch rule, which only answers when the curve cannot, does.
        Estimate estimate = curveEnd(trail, notes);
        BlockPos landing = null;
        if (estimate != null) {
            landing = curveBlock(estimate, data);
            if (landing == null) {
                DianaDebug.getInstance().note("echo curve end " + Math.round(estimate.x()) + " "
                        + Math.round(estimate.y()) + " " + Math.round(estimate.z())
                        + " is not on burrow ground - not the trail's end (" + trail.size() + " point(s))");
                estimate = null;
            }
        }
        if (estimate == null) {
            if (notes.size() < MIN_POINTS) {
                stage(GuessStage.COLLECTING);
                return null;
            }
            estimate = pitchEstimate(trail, notes, data.echo.scale, data.echo.offset);
            if (estimate == null) {
                stage(pitchStep(notes) < MIN_PITCH_STEP ? GuessStage.NO_PITCH : GuessStage.FIT_FAILED);
                return null;
            }
            landing = ground(estimate.x(), estimate.z(), trail.get(0).y, data);
            if (landing == null) {
                stage(GuessStage.NO_GROUND);
                return null;
            }
        }
        guessDistance = estimate.distance();
        guessExact = estimate.onCurve();
        DianaParticleData.Bounds bounds = data.hubBounds;
        if (bounds != null && bounds.usable()
                && !bounds.contains(landing.getX(), landing.getY(), landing.getZ())) {
            stage(GuessStage.OUTSIDE_HUB);
            return null;
        }
        return landing;
    }

    /**
     * Where the burrow is on the flat, from the trail and its notes; {@code null} when the trail has
     * no direction or the notes do not rise. Pure, so the capture can be replayed against it.
     */
    static Estimate estimate(List<Vec3> trail, List<Double> notes, double scale, double offset) {
        Estimate end = curveEnd(trail, notes);
        return end != null ? end : pitchEstimate(trail, notes, scale, offset);
    }

    /**
     * The older rule, kept for a trail the curve cannot be fitted to: the closing tangent cast out to
     * the distance the notes give. Within about 2 blocks up to 200 out, 12 off at worst in the capture.
     */
    static Estimate pitchEstimate(List<Vec3> trail, List<Double> notes, double scale, double offset) {
        if (trail.size() < 2 || notes.size() < 2) {
            return null;
        }
        double step = pitchStep(notes);
        if (!(step >= MIN_PITCH_STEP)) {
            return null;
        }
        Vec3 first = trail.get(0);
        Vec3 last = trail.get(trail.size() - 1);
        double dx = last.x - first.x;
        double dz = last.z - first.z;
        double length = Math.hypot(dx, dz);
        if (length < 0.5) {
            return null;
        }
        double distance = scale / step + offset;
        double[] onTangent = alongTangent(trail, first, last, distance);
        if (onTangent != null) {
            return new Estimate(onTangent[0], onTangent[1], distance, step, Double.NaN);
        }
        return new Estimate(first.x + dx / length * distance, first.z + dz / length * distance,
                distance, step, Double.NaN);
    }

    /**
     * The burrow's block under the curve's end, or {@code null} when the curve does not end on the
     * ground. The end sits on top of the burrow, so the block is the one below it. When the chunk is
     * loaded and that block is not burrow ground, a block or two above or below is accepted; further
     * off, the curve ended in the air or inside a hill and is not the trail's own.
     *
     * <p>Air does not count here even though the data lists it: it is burrow ground only for a hole
     * the player just dug, and a fresh Echo does not point at a burrow that is already gone. Counting
     * it put the marker wherever a wrong curve end happened to float.
     */
    private static BlockPos curveBlock(Estimate estimate, DianaParticleData data) {
        BlockPos block = new BlockPos((int) Math.floor(estimate.x()), (int) Math.round(estimate.y()) - 1,
                (int) Math.floor(estimate.z()));
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft == null ? null : minecraft.level;
        if (level == null || !level.hasChunkAt(block)) {
            return block;
        }
        if (solidGround(level, block, data)) {
            return block;
        }
        for (int offset = 1; offset <= CURVE_GROUND_SLACK; offset++) {
            if (solidGround(level, block.above(offset), data)) {
                return block.above(offset);
            }
            if (solidGround(level, block.below(offset), data)) {
                return block.below(offset);
            }
        }
        return null;
    }

    /**
     * Whether a block is burrow ground the data allows, not counting air, with cover the data allows
     * on top. Without the cover check a grass block buried in a cliff, a block or two from a curve
     * end that ran into the rock, passed as the burrow and the marker sat inside the wall.
     */
    private static boolean solidGround(ClientLevel level, BlockPos pos, DianaParticleData data) {
        String block = blockId(level, pos);
        return !"minecraft:air".equals(block) && data.allowedGround(block)
                && data.allowedAbove(blockId(level, pos.above()));
    }

    // ------------------------------------------------------------------ the curve's end

    /**
     * Where the trail's curve ends, which is the burrow; {@code null} when the points are not one
     * cubic or the curve has no end ahead of them, which leaves the pitch rule to answer.
     *
     * <p>Each trail point is one more equal step of {@code t} along a cubic Bézier, so every
     * coordinate is a cubic polynomial in the point's index - fitted here by least squares, which on
     * one trail leaves no residual at all. The curve's third control point sits straight above its
     * last, so the curve comes down onto the burrow vertically: the burrow is where the horizontal
     * velocity reaches zero, at the first index past the points seen so far where both {@code x} and
     * {@code z} stop moving. That index does not have to be on the trail - a 200-block Echo draws 30
     * of its 105 points - because the polynomial carries on where the particles stop.
     */
    static Estimate curveEnd(List<Vec3> trail, List<Double> notes) {
        int n = trail.size();
        if (n < CURVE_MIN_POINTS) {
            return null;
        }
        double[] x = new double[n];
        double[] y = new double[n];
        double[] z = new double[n];
        for (int i = 0; i < n; i++) {
            Vec3 point = trail.get(i);
            x[i] = point.x;
            y[i] = point.y;
            z[i] = point.z;
        }
        double[] cx = cubicFit(x);
        double[] cy = cubicFit(y);
        double[] cz = cubicFit(z);
        if (cx == null || cy == null || cz == null
                || worstResidual(cx, x) > CURVE_TOLERANCE || worstResidual(cy, y) > CURVE_TOLERANCE
                || worstResidual(cz, z) > CURVE_TOLERANCE) {
            // Not one cubic: a point of somebody else's trail got in, or a step was dropped.
            return null;
        }
        // What "stopped" is measured against: the fastest the curve has been seen to move. Not its
        // start alone - a long Echo leaves the player at 0.07 blocks a step and speeds up from there.
        double from = n - 1;
        double seenSpeed = Math.max(horizontalSpeed(cx, cz, 0.0), horizontalSpeed(cx, cz, from));
        if (seenSpeed < MIN_TANGENT) {
            return null;
        }
        // Scanned rather than solved per axis: on a short trail the x and z roots land several
        // indices apart, and the stopping point is where the two together are slowest. A few
        // thousand quadratic evaluations, only on a tick the trail grew.
        double best = Double.NaN;
        double bestSpeed = Double.MAX_VALUE;
        for (double i = from; i <= MAX_CURVE_INDEX; i += SCAN_STEP) {
            double speed = horizontalSpeed(cx, cz, i);
            if (speed < bestSpeed) {
                bestSpeed = speed;
                best = i;
            }
        }
        if (!Double.isNaN(best)) {
            best = settle(cx, cz, best);
            bestSpeed = horizontalSpeed(cx, cz, best);
        }
        if (Double.isNaN(best) || bestSpeed > CURVE_STOP * seenSpeed) {
            return null;
        }
        // The curve comes down onto the burrow from three blocks straight above it, so at its real
        // end it is falling. A sideways stop where it is level or still climbing is a bend in a
        // trail that does not fit the model, not the burrow.
        if (velocity(cy, best) >= 0.0) {
            return null;
        }
        double endX = evaluate(cx, best);
        double endY = evaluate(cy, best);
        double endZ = evaluate(cz, best);
        Vec3 first = trail.get(0);
        double distance = Math.hypot(endX - first.x, endZ - first.z);
        if (distance > MAX_CURVE_DISTANCE) {
            return null;
        }
        return new Estimate(endX, endZ, distance, notes.size() >= 2 ? pitchStep(notes) : 0.0, endY);
    }

    /** {@code c0 + c1*i + c2*i^2 + c3*i^3} fitted to {@code values} by index; {@code null} if singular. */
    static double[] cubicFit(double[] values) {
        int n = values.length;
        double[][] m = new double[4][5];
        for (int i = 0; i < n; i++) {
            double[] powers = new double[7];
            powers[0] = 1.0;
            for (int p = 1; p < 7; p++) {
                powers[p] = powers[p - 1] * i;
            }
            for (int row = 0; row < 4; row++) {
                for (int col = 0; col < 4; col++) {
                    m[row][col] += powers[row + col];
                }
                m[row][4] += powers[row] * values[i];
            }
        }
        for (int col = 0; col < 4; col++) {
            int pivot = col;
            for (int row = col + 1; row < 4; row++) {
                if (Math.abs(m[row][col]) > Math.abs(m[pivot][col])) {
                    pivot = row;
                }
            }
            if (Math.abs(m[pivot][col]) < 1.0E-12) {
                return null;
            }
            double[] swap = m[col];
            m[col] = m[pivot];
            m[pivot] = swap;
            for (int row = 0; row < 4; row++) {
                if (row == col) {
                    continue;
                }
                double factor = m[row][col] / m[col][col];
                for (int k = col; k < 5; k++) {
                    m[row][k] -= factor * m[col][k];
                }
            }
        }
        double[] out = new double[4];
        for (int row = 0; row < 4; row++) {
            out[row] = m[row][4] / m[row][row];
        }
        return out;
    }

    static double evaluate(double[] c, double i) {
        return ((c[3] * i + c[2]) * i + c[1]) * i + c[0];
    }

    private static double worstResidual(double[] c, double[] values) {
        double worst = 0.0;
        for (int i = 0; i < values.length; i++) {
            worst = Math.max(worst, Math.abs(evaluate(c, i) - values[i]));
        }
        return worst;
    }

    private static double horizontalSpeed(double[] cx, double[] cz, double i) {
        return Math.hypot(velocity(cx, i), velocity(cz, i));
    }

    private static double velocity(double[] c, double i) {
        return c[1] + 2.0 * c[2] * i + 3.0 * c[3] * i * i;
    }

    /** The index near {@code guess} where the horizontal speed is least, by golden-section search. */
    private static double settle(double[] cx, double[] cz, double guess) {
        double lo = guess - SETTLE_SPAN;
        double hi = guess + SETTLE_SPAN;
        for (int i = 0; i < 40; i++) {
            double a = hi - (hi - lo) * 0.6180339887;
            double b = lo + (hi - lo) * 0.6180339887;
            if (horizontalSpeed(cx, cz, a) < horizontalSpeed(cx, cz, b)) {
                hi = b;
            } else {
                lo = a;
            }
        }
        return (lo + hi) / 2.0;
    }

    /**
     * The point on the trail's closing tangent that is {@code distance} from its first point, on the
     * flat; {@code null} when the tangent has no length or never reaches that distance ahead of the
     * trail, which leaves the chord to answer.
     *
     * <p>The tangent is the chord over the last {@link #TANGENT_SPAN} steps. It is cast from the
     * latest point and stopped where it crosses the circle of the note distance around the first
     * point: the distance is measured from there, the direction is not.
     */
    private static double[] alongTangent(List<Vec3> trail, Vec3 first, Vec3 last, double distance) {
        Vec3 from = trail.get(Math.max(0, trail.size() - 1 - TANGENT_SPAN));
        double ux = last.x - from.x;
        double uz = last.z - from.z;
        double length = Math.hypot(ux, uz);
        if (length < MIN_TANGENT) {
            return null;
        }
        ux /= length;
        uz /= length;
        // |last + t*u - first| = distance, solved for the root ahead of the latest point.
        double wx = last.x - first.x;
        double wz = last.z - first.z;
        double along = wx * ux + wz * uz;
        double discriminant = along * along - (wx * wx + wz * wz) + distance * distance;
        if (discriminant < 0.0) {
            return null;
        }
        double t = -along + Math.sqrt(discriminant);
        if (t < 0.0) {
            return null;
        }
        return new double[] {last.x + ux * t, last.z + uz * t};
    }

    /**
     * The per-note pitch step, as the least-squares slope of pitch against note index. The first
     * notes of a trail step unevenly; the slope uses all of them rather than the two ends.
     */
    static double pitchStep(List<Double> notes) {
        int n = notes.size();
        if (n < 2) {
            return 0.0;
        }
        double meanIndex = (n - 1) / 2.0;
        double meanPitch = 0.0;
        for (double pitch : notes) {
            meanPitch += pitch / n;
        }
        double covariance = 0.0;
        double variance = 0.0;
        for (int i = 0; i < n; i++) {
            covariance += (i - meanIndex) * (notes.get(i) - meanPitch);
            variance += (i - meanIndex) * (i - meanIndex);
        }
        return covariance / variance;
    }

    /**
     * The burrow's block at a spot: the highest block in the column, near the trail's height, that
     * the data allows as burrow ground with allowed cover on top. An unloaded chunk answers two below
     * the trail's start, which is where captured burrows sat; a loaded column with no such block
     * answers {@code null}, because a marker there would float in the air or sit inside rock.
     */
    private static BlockPos ground(double x, double z, double fromY, DianaParticleData data) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int start = (int) Math.floor(fromY);
        BlockPos fallback = new BlockPos(bx, start - 2, bz);
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft == null ? null : minecraft.level;
        if (level == null || !level.hasChunkAt(fallback)) {
            return fallback;
        }
        for (int y = start + GROUND_SEARCH_UP; y >= start - GROUND_SEARCH_DOWN; y--) {
            BlockPos pos = new BlockPos(bx, y, bz);
            String block = blockId(level, pos);
            if (!"minecraft:air".equals(block) && data.allowedGround(block)
                    && data.allowedAbove(blockId(level, pos.above()))) {
                return pos;
            }
        }
        return null;
    }

    private static String blockId(ClientLevel level, BlockPos pos) {
        return String.valueOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
    }

    /**
     * A real burrow, or a removal, has settled what is at this block.
     *
     * @return the dig count the guess had accumulated, so a promotion can carry it across; zero when
     *         this block was not the guess
     */
    public int onBlockResolved(BlockPos pos) {
        if (pos == null) {
            return 0;
        }
        dropKept(pos);
        BlockPos current = guess;
        if (current == null || !sameBurrow(current, pos)) {
            return 0;
        }
        int digs = guessDigs;
        guess = null;
        guessDigs = 0;
        return digs;
    }

    /** The player dug the block this guess points at. */
    public void onGuessDug() {
        guessDigs++;
    }

    /** Whether {@code pos} is the block this guess points at. */
    public boolean pointsAt(BlockPos pos) {
        BlockPos current = guess;
        return current != null && current.equals(pos);
    }

    /** World change, server hop, island change, or the player asking. */
    public void reset() {
        trail.clear();
        notes.clear();
        fittedSize = 0;
        abilityAt = 0L;
        abilityEye = null;
        lastPointAt = 0L;
        guess = null;
        guessAt = 0L;
        guessDistance = 0.0;
        guessExact = false;
        guessDigs = 0;
        kept.clear();
        stage = GuessStage.IDLE;
        unclaimedTrail = 0L;
    }

    /**
     * One line for the debug readout. Leads with the stage, and names the unclaimed-trail count
     * whenever there is one: no count and no guess means the trail never arrived; a count means the
     * right click did not reach us; a stage means the trail arrived and the estimate declined.
     */
    public String status() {
        if (!cfg().spadeGuess) {
            return "off";
        }
        StringBuilder out = new StringBuilder(128);
        BlockPos current = guess;
        if (current == null) {
            out.append(trail.isEmpty()
                    ? "no trail collected - use the spade's Echo"
                    : trail.size() + " trail point(s), " + notes.size() + " note(s): " + stage.explanation());
        } else {
            long age = (System.currentTimeMillis() - guessAt) / 1000L;
            out.append("guess at ").append(current.getX()).append(' ').append(current.getY())
                    .append(' ').append(current.getZ())
                    .append(", ").append(Math.round(guessDistance)).append(" blocks out (")
                    .append(age).append("s ago, ").append(certainty().displayName()).append(" rule)");
        }
        if (!kept.isEmpty()) {
            out.append("\n  ").append(kept.size()).append(" earlier guess(es) waiting to be dug");
        }
        if (unclaimedTrail > 0) {
            out.append("\n  ").append(unclaimedTrail)
                    .append(" trail particle(s) arrived with nothing collecting - the Echo")
                    .append(" right-click is not reaching us");
        }
        return out.toString();
    }

    /** How far the last attempt got, for the status readout and for tests. */
    public GuessStage stage() {
        return stage;
    }

    /** The trail, its notes and the current guess, for the guard's error report. */
    public JsonObject snapshot() {
        JsonObject out = new JsonObject();
        out.addProperty("stage", String.valueOf(stage));
        out.addProperty("abilityAt", abilityAt);
        out.add("trail", DianaSnapshot.points(trail));
        out.addProperty("notes", notes.toString());
        out.addProperty("guess", DianaSnapshot.pos(guess));
        out.addProperty("guessAt", guessAt);
        out.addProperty("guessDistance", DianaSnapshot.num(guessDistance));
        out.addProperty("guessDigs", guessDigs);
        out.addProperty("kept", kept.toString());
        out.addProperty("unclaimedTrail", unclaimedTrail);
        return out;
    }

    /** Records the stage, and logs it once per change while the debug switch is on. */
    private void stage(GuessStage next) {
        if (stage == next) {
            return;
        }
        stage = next;
        if (!next.working()) {
            DianaDebug.getInstance().note("echo guess stopped: " + next.explanation()
                    + " (" + trail.size() + " trail point(s), " + notes.size() + " note(s))");
        }
    }
}
