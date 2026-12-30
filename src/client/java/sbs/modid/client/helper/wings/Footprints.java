/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.tick.Island;
import sbs.modid.client.core.tick.TickContext;
import sbs.modid.client.core.tick.TickContexts;

/**
 * The footprints your own player leaves, and those of the model in the wardrobe. Nobody else leaves any, because the choice
 * exists only on this computer. Prints are placed once per game tick; a frame only draws those that are there. Terrain and
 * entities hide them. Render thread only.
 */
public final class Footprints {

    static final Identifier TEXTURE = SkyblockSimplifiedSBS.id("textures/wings/footprints.png");

    private static final FootprintTrail OWN = new FootprintTrail();
    /** On the model's own axes: it walks on the spot, so its prints move away from it instead. */
    private static final FootprintTrail MODEL = new FootprintTrail();
    private static final FootprintTrail.Ground MODEL_GROUND = new FlatGround();
    /** Handed in with their place in the order: the glow leaves no depth, so whatever is drawn after it lies over it. */
    private static final FootprintRenderer.Pass[] PASSES = FootprintRenderer.Pass.values();
    /** The game swings the legs by so many radians per unit of the walk animation; half a turn is one step. */
    private static final double STEPS_PER_WALK = 0.6662 / Math.PI;
    /** The walk animation runs on by four units per block. */
    private static final double BLOCKS_PER_WALK = 0.25;
    private static final double SECONDS_PER_TICK = 0.05;
    private static final float SECONDS_PER_LOOP = 3;
    private static final int[] COLORS = new int[WingPalette.MAX_CUSTOM_COLORS];
    /** From the prints' axes (y up, z to the front, blocks) to the wearer's (x to the right, y front, z up, pixels). */
    private static final Matrix4f WEARER_FROM_MODEL = new Matrix4f(-16, 0, 0, 0, 0, 0, 16, 0, 0, 16, 0, 0, 0, 0, 0, 1);

    /** The world {@link #OWN} belongs to. */
    private static WeakReference<ClientLevel> level = new WeakReference<>(null);
    private static double modelWay;
    private static float modelWalk;
    private static long lastModel;
    private static float chroma;
    private static long lastChroma;

    private Footprints() {
    }

    private static FootprintSettings settings() {
        return ConfigManager.getInstance().get().wardrobe.footprints;
    }

    /** Whether footprints are switched on. */
    public static boolean enabled() {
        return settings().enabled;
    }

    /** Once per game tick, with a player in a world. */
    public static void tick() {
        TickContext context = TickContexts.current();
        FootprintSettings settings = settings();
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (level.get() != minecraft.level) {
            level = new WeakReference<>(minecraft.level);
            OWN.clear();
        }
        if (!settings.enabled || player == null || minecraft.level == null
                || settings.hideInDungeons && (context.inCatacombs() || context.on(Island.KUUDRAS_HOLLOW))) {
            OWN.clear();
            return;
        }
        if (minecraft.isPaused()) {
            return;
        }
        boolean none = player.isInvisible() || player.isSpectator() || player.isPassenger() || player.isInWater()
                || player.isInLava() || player.isSwimming() || player.isVisuallyCrawling() || player.isFallFlying()
                || player.getAbilities().flying;
        OWN.move(player.getX(), player.getY(), player.getZ(), player.yBodyRot, player.walkAnimation.position() * STEPS_PER_WALK,
                player.onGround(), none, SECONDS_PER_TICK / settings.seconds(), new WorldGround(minecraft.level));
    }

    /** Runs once per frame, after the entities; the origin of {@code pose} is the camera, its axes are the world's. */
    public static void submitWorld(PoseStack pose, CameraRenderState camera, SubmitNodeCollector collector) {
        Minecraft minecraft = Minecraft.getInstance();
        if (OWN.prints().isEmpty() || level.get() != minecraft.level
                || minecraft.options.getCameraType().isFirstPerson() && !settings().firstPerson) {
            return;
        }
        FootprintRenderer.Look look = look(settings(), System.nanoTime(),
                minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        Vec3 eye = camera.pos;
        for (FootprintRenderer.Pass pass : PASSES) {
            if (needed(pass, look)) {
                collector.order(pass.ordinal()).submitCustomGeometry(pose, type(pass, look),
                        (at, out) -> FootprintRenderer.draw(OWN, pass, look, eye.x, eye.y, eye.z, new Matrix4f(at.pose()), at,
                                false, out));
            }
        }
    }

    /**
     * Moves the wardrobe's model on.
     *
     * @param walk its walk animation: the prints are placed by its legs
     */
    private static void moveModel(float walk, long nanos) {
        double seconds = lastModel == 0 ? 0 : Math.clamp((nanos - lastModel) / 1e9, 0, 0.1);
        lastModel = nanos;
        float walked = walk - modelWalk;
        modelWalk = walk;
        if (walked < 0 || walked > 4) {
            // Another model, or the wardrobe was closed meanwhile.
            MODEL.clear();
            walked = 0;
        }
        modelWay += walked * BLOCKS_PER_WALK;
        MODEL.move(0, 0, modelWay, 0, walk * STEPS_PER_WALK, true, false, seconds / settings().seconds(), MODEL_GROUND);
    }

    /**
     * @param walk the model's walk animation, as it is drawn now
     * @param pose the model's, before that of its body
     */
    static void submitModel(float walk, PoseStack pose, SubmitNodeCollector collector) {
        moveModel(walk, System.nanoTime());
        if (MODEL.prints().isEmpty()) {
            return;
        }
        FootprintRenderer.Look look = look(settings(), System.nanoTime(), 1);
        for (FootprintRenderer.Pass pass : PASSES) {
            if (needed(pass, look)) {
                collector.order(pass.ordinal()).submitCustomGeometry(pose, type(pass, look),
                        (at, out) -> FootprintRenderer.draw(MODEL, pass, look, 0, 0, modelWay, modelSpace(at), at, true, out));
            }
        }
    }

    static Matrix4f modelSpace(PoseStack.Pose pose) {
        return WingRenderer.wearerSpace(new Matrix4f(), pose).mul(WEARER_FROM_MODEL);
    }

    /** Whether a kind has something for this pass. */
    static boolean needed(FootprintRenderer.Pass pass, FootprintRenderer.Look look) {
        return pass != FootprintRenderer.Pass.FLAT_GLOW || FootprintRenderer.glows(look.settings().kind());
    }

    private static RenderType type(FootprintRenderer.Pass pass, FootprintRenderer.Look look) {
        return switch (pass) {
            case FLAT_LIT -> RenderTypes.entityTranslucent(TEXTURE);
            case FLAT_GLOW -> RenderTypes.eyes(TEXTURE);
            case SOLID -> FootprintRenderer.glows(look.settings().kind()) ? RenderTypes.eyes(WingLayer.TEXTURE)
                    : RenderTypes.entityTranslucent(WingLayer.TEXTURE);
        };
    }

    private static FootprintRenderer.Look look(FootprintSettings settings, long nanos, float partial) {
        SBSConfig.WardrobeSettings wardrobe = ConfigManager.getInstance().get().wardrobe;
        float seconds = lastChroma == 0 ? 0 : Math.clamp((nanos - lastChroma) / 1e9f, 0, 0.1f);
        lastChroma = nanos;
        chroma = (chroma + (settings.reversed ? -seconds : seconds) / SECONDS_PER_LOOP * settings.chromaSpeedPercent / 100f) % 1;
        int count = settings.palette().fill(settings, COLORS);
        return new FootprintRenderer.Look(settings, COLORS, count, ColorSync.chroma(wardrobe, chroma, nanos),
                (float) (nanos / 1e9 % 1000), partial, Math.clamp(settings.opacityPercent, 0, 100) / 100f);
    }

    /** The blocks as they are seen: a player sinks into soul sand and snow, a print lies on top. */
    private record WorldGround(ClientLevel level) implements FootprintTrail.Ground {
        @Override
        public FootprintGround.Place find(double x, double y, double z, double forwardX, double forwardZ) {
            List<FootprintGround.Box> boxes = new ArrayList<>();
            double reach = FootprintGround.REACH;
            for (BlockPos at : BlockPos.betweenClosed(Mth.floor(x - reach), Mth.floor(y - FootprintGround.STEP) - 1,
                    Mth.floor(z - reach), Mth.floor(x + reach), Mth.floor(y + FootprintGround.STEP + 0.125),
                    Mth.floor(z + reach))) {
                BlockState state = level.getBlockState(at);
                if (state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE
                        || !state.is(Blocks.SNOW) && state.getCollisionShape(level, at).isEmpty()) {
                    continue;
                }
                for (AABB box : state.getShape(level, at).toAabbs()) {
                    boxes.add(new FootprintGround.Box(at.getX() + box.minX, at.getX() + box.maxX, at.getY() + box.minY,
                            at.getY() + box.maxY, at.getZ() + box.minZ, at.getZ() + box.maxZ));
                }
            }
            return FootprintGround.find(boxes, x, y, z, forwardX, forwardZ);
        }

        @Override
        public int light(double x, double y, double z) {
            return LightCoordsUtil.getLightCoords(level, BlockPos.containing(x, y + 0.1, z));
        }

        @Override
        public Object block(double x, double y, double z) {
            return level.getBlockState(BlockPos.containing(x, y - 0.01, z));
        }
    }

    /** Without end, at height 0 and fully lit. */
    static final class FlatGround implements FootprintTrail.Ground {
        private static final List<FootprintGround.Box> GROUND =
                List.of(new FootprintGround.Box(-1e9, 1e9, -1, 0, -1e9, 1e9));

        @Override
        public FootprintGround.Place find(double x, double y, double z, double forwardX, double forwardZ) {
            return FootprintGround.find(GROUND, x, y, z, forwardX, forwardZ);
        }

        @Override
        public int light(double x, double y, double z) {
            return LightCoordsUtil.FULL_BRIGHT;
        }

        @Override
        public Object block(double x, double y, double z) {
            return GROUND;
        }
    }
}
