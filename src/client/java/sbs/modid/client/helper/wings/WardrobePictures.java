/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.async.SbsExecutors;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.helper.cape.CapeModule;

/**
 * The still pictures on the tiles of the wardrobe, one for each thing it offers, in the colours it was designed in.
 *
 * <p>Each is made once, from the same shapes and textures the game draws, and kept until the game closes. So a page full
 * of tiles costs no more per frame than a page full of icons. The files are read and the pixels worked out on a worker;
 * only posing the shape needs the render thread. One is made at a time. Render thread only.
 */
public final class WardrobePictures {

    /** What has only one design and so no list of its own. */
    public enum Single { SBS_CAPE }

    /** What a worker reads from the jar. {@code shape} is {@code null} where the wearer's own copy is used. */
    record Source(Object shape, Map<Identifier, PictureCanvas.Texture> textures) {}

    private static final class Entry {
        /** {@code null} until there is one. */
        private Identifier texture;
        private int size;
    }

    /** From which side it is looked at, in degrees; 0 is from behind. */
    private record View(float yaw, float pitch) {}

    private static final int MAX_SIZE = 256;
    /** Large enough for the renderers to know that they draw for a menu. */
    private static final float PIXELS_PER_BLOCK = 16;
    private static final int FIGURE = 0xFF46536A;
    private static final WingAnimator.Input STANDING = new WingAnimator.Input(0, false, false, true, 0);
    /** Until the wings have opened, and until there are as many particles as there will be. */
    private static final int STEPS = 60;
    private static final long STEP_NANOS = 50_000_000;
    /** Of the cape's sheet, the side that is seen from behind. */
    private static final float[] CAPE_UV = {1 / 64f, 1 / 32f, 11 / 64f, 17 / 32f};

    private static final Map<Enum<?>, Entry> ENTRIES = new HashMap<>();
    private static boolean busy;

    private WardrobePictures() {
    }

    /**
     * The picture of {@code item}, with its colours multiplied by their alpha, or {@code null} while there is none. Asking
     * for one starts making it.
     *
     * @param size its width and height in real pixels; until one of this size is ready, the old one is returned
     */
    public static Identifier get(Enum<?> item, int size) {
        Entry entry = ENTRIES.get(item);
        int wanted = Math.clamp(size, 1, MAX_SIZE);
        if (!busy && (entry == null || entry.size != wanted)) {
            if (entry == null) {
                entry = new Entry();
                ENTRIES.put(item, entry);
            }
            make(item, entry, wanted);
        }
        return entry == null ? null : entry.texture;
    }

    private static void make(Enum<?> item, Entry entry, int size) {
        busy = true;
        // Also after a failure: it would fail again in the next frame.
        entry.size = size;
        CompletableFuture.supplyAsync(() -> read(item), SbsExecutors.worker())
                .thenCompose(source -> CompletableFuture.supplyAsync(() -> pose(item, source), Minecraft.getInstance())
                        .thenApplyAsync(canvas -> canvas.picture(size, source.textures), SbsExecutors.worker()))
                .whenCompleteAsync((pixels, error) -> {
                    busy = false;
                    if (error == null) {
                        entry.texture = upload(item, pixels, size);
                    } else {
                        SkyblockSimplifiedSBS.LOGGER.error("[SBS][Wardrobe] no picture of {}, its tile shows only the name",
                                item, error);
                    }
                }, Minecraft.getInstance());
    }

    private static Identifier upload(Enum<?> item, int[] pixels, int size) {
        NativeImage image = new NativeImage(size, size, false);
        for (int i = 0; i < pixels.length; i++) {
            image.setPixel(i % size, i / size, pixels[i]);
        }
        Identifier id = SkyblockSimplifiedSBS.id("wardrobe_tile/"
                + (item.getDeclaringClass().getSimpleName() + "/" + item.name()).toLowerCase(Locale.ROOT));
        var textures = Minecraft.getInstance().getTextureManager();
        textures.release(id);   // closes the one of another size
        textures.register(id, new DynamicTexture(id::toString, image));
        return id;
    }

    // ------------------------------------------------------------------ on a worker

    /** Its own copy of the large shapes: those of things nobody wears must not stay in memory. */
    static Source read(Enum<?> item) {
        Map<Identifier, PictureCanvas.Texture> textures = new HashMap<>();
        Object shape = null;
        String model = item instanceof WingStyle style ? style.model() : item instanceof WornKind kind ? kind.model : null;
        if (model != null) {
            BakedModel baked = BakedModel.load(model);
            for (BakedModel.Layer layer : baked.head.layers) {
                textures.computeIfAbsent(layer.textureId, WardrobePictures::texture);
            }
            shape = baked;
        } else if (item == WingStyle.VANILLA_DRAGON) {
            textures.put(VanillaDragonTint.ORIGINAL, texture(VanillaDragonTint.ORIGINAL));
        } else if (item instanceof WingStyle style && style.texture() != null) {
            textures.put(style.texture(), texture(style.texture()));
        } else if (item instanceof ArmorKind kind) {
            textures.put(kind.texture, texture(kind.texture));
            shape = ArmorMesh.load(kind);
        } else if (item instanceof FootprintKind) {
            textures.put(Footprints.TEXTURE, texture(Footprints.TEXTURE));
        } else if (item == Single.SBS_CAPE) {
            textures.put(CapeModule.TEXTURE, texture(CapeModule.TEXTURE));
        }
        if (item instanceof AuraShape || item instanceof WingStyle style && style.shedsParticles()) {
            textures.put(WingLayer.PARTICLES, texture(WingLayer.PARTICLES));
        }
        return new Source(shape, textures);
    }

    private static PictureCanvas.Texture texture(Identifier id) {
        String path = "/assets/" + id.getNamespace() + "/" + id.getPath();
        try (InputStream in = WardrobePictures.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("missing " + path);
            }
            try (NativeImage image = NativeImage.read(in)) {
                return new PictureCanvas.Texture(image.getWidth(), image.getHeight(), image.getPixels());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------------ on the render thread

    static PictureCanvas pose(Enum<?> item, Source source) {
        PictureCanvas canvas = new PictureCanvas();
        View view = view(item);
        PoseStack pose = new PoseStack();
        pose.scale(-PIXELS_PER_BLOCK, PIXELS_PER_BLOCK, PIXELS_PER_BLOCK);
        pose.mulPose(new Quaternionf().rotateX((float) Math.toRadians(view.pitch)).rotateY((float) Math.toRadians(view.yaw)));
        PoseStack.Pose at = pose.last();
        figure(item, at, canvas);
        canvas.frame(true);
        switch (item) {
            case WingStyle style -> wings(style, source, at, canvas);
            case WornKind kind -> piece(WornPieces.piece((BakedModel) source.shape, kind.slot), at, canvas);
            case ArmorKind kind -> armor(kind, (ArmorMesh) source.shape, at, canvas);
            case AuraShape shape -> aura(shape, at, canvas);
            case TrailKind kind -> trail(kind, at, canvas);
            case FootprintKind kind -> footprints(kind, at, canvas);
            default -> cape(at, canvas);
        }
        return canvas;
    }

    private static View view(Enum<?> item) {
        return switch (item) {
            case WingStyle style -> new View(-14, 8);
            case WornKind kind when kind == WornKind.HALO -> new View(155, 24);
            case WornKind kind when kind.slot == WornKind.Slot.HEAD -> new View(155, 8);
            case WornKind kind when kind.slot == WornKind.Slot.TAIL -> new View(-50, 8);
            case ArmorKind kind -> new View(155, 8);
            case AuraShape shape -> new View(155, 8);
            case TrailKind kind -> new View(-60, 14);
            case FootprintKind kind -> new View(-50, 42);
            default -> new View(-30, 8);
        };
    }

    /** A plain figure, so that it is seen where the thing is worn. The picture always shows the part it hangs on. */
    private static void figure(Enum<?> item, PoseStack.Pose at, PictureCanvas canvas) {
        boolean head = item instanceof WornKind kind && kind.slot == WornKind.Slot.HEAD;
        boolean tail = item instanceof WornKind kind && kind.slot == WornKind.Slot.TAIL;
        boolean feet = item instanceof FootprintKind;
        boolean whole = item instanceof ArmorKind || item instanceof AuraShape || item instanceof TrailKind
                || feet || item == Single.SBS_CAPE;
        canvas.paint(null, PictureCanvas.Kind.SOLID);
        canvas.frame(!tail && !feet);
        box(at, canvas, -4, -8, -4, 8, 8, 8);
        canvas.frame(!head && !feet);
        box(at, canvas, -4, 0, -2, 8, 12, 4);
        box(at, canvas, -8, 0, -2, 4, 12, 4);
        box(at, canvas, 4, 0, -2, 4, 12, 4);
        canvas.frame(whole || tail);
        box(at, canvas, -4, 12, -2, 4, 12, 4);
        box(at, canvas, 0, 12, -2, 4, 12, 4);
    }

    /** In pixels of the player model, in the space of the body: y down from the neck, z to the back. */
    private static void box(PoseStack.Pose at, PictureCanvas canvas, float x, float y, float z, float w, float h, float d) {
        for (int axis = 0; axis < 3; axis++) {
            for (int side = 0; side < 2; side++) {
                Vector3f normal = new Vector3f().setComponent(axis, side * 2 - 1).mul(at.normal());
                for (int corner = 0; corner < 4; corner++) {
                    int turn = side == 0 ? 3 - corner : corner;
                    float first = turn == 1 || turn == 2 ? 1 : 0;
                    float second = turn >= 2 ? 1 : 0;
                    float[] share = {side, side, side};
                    share[(axis + 1) % 3] = first;
                    share[(axis + 2) % 3] = second;
                    Vector3f point = at.pose().transformPosition((x + w * share[0]) / 16, (y + h * share[1]) / 16,
                            (z + d * share[2]) / 16, new Vector3f());
                    canvas.addVertex(point.x, point.y, point.z, FIGURE, 0.5f, 0.5f, 0, LightCoordsUtil.FULL_BRIGHT,
                            normal.x, normal.y, normal.z);
                }
            }
        }
    }

    private static void piece(WornPiece piece, PoseStack.Pose at, PictureCanvas canvas) {
        piece.rig.update(STANDING, BakedRig.Tuning.DESIGNED, 0);
        piece.colors(new WornSettings(), true, 0, 1);
        BakedRenderer.picture(piece, at, canvas);
    }

    private static void wings(WingStyle style, Source source, PoseStack.Pose at, PictureCanvas canvas) {
        if (source.shape instanceof BakedModel model) {
            piece(WornPieces.piece(model, null), at, canvas);
            return;
        }
        WingRig rig = settled(new SBSConfig.WardrobeSettings(), style, null);
        if (style == WingStyle.CYBER) {
            canvas.paint(null, PictureCanvas.Kind.SOLID);
            WingRenderer.draw(rig, LightCoordsUtil.FULL_BRIGHT, 255, at, canvas);
        } else if (style == WingStyle.VANILLA_DRAGON) {
            canvas.paint(VanillaDragonTint.ORIGINAL, PictureCanvas.Kind.SHEET);
            VanillaDragonWings.draw(rig, LightCoordsUtil.FULL_BRIGHT, 255, at, canvas);
        } else if (style == WingStyle.DRAGON) {
            canvas.paint(style.texture(), PictureCanvas.Kind.SHEET);
            DragonRenderer.draw(rig, LightCoordsUtil.FULL_BRIGHT, 255, at, canvas);
            canvas.paint(null, PictureCanvas.Kind.CLEAR);
            DragonRenderer.drawShine(rig, LightCoordsUtil.FULL_BRIGHT, 255, at, canvas);
        } else {
            canvas.paint(style.texture(), PictureCanvas.Kind.CUTOUT);
            FeatherRenderer.drawWings(style.feathers(), rig, false, LightCoordsUtil.FULL_BRIGHT, 255, at, canvas);
            particles(rig, at, canvas);
        }
    }

    private static void aura(AuraShape shape, PoseStack.Pose at, PictureCanvas canvas) {
        AuraSettings aura = new AuraSettings();
        aura.shape = shape;
        particles(settled(new SBSConfig.WardrobeSettings(), null, aura), at, canvas);
    }

    /** Of someone who has just run a few blocks. */
    private static void trail(TrailKind kind, PoseStack.Pose at, PictureCanvas canvas) {
        TrailSettings settings = new TrailSettings();
        settings.kind = kind;
        LightTrail trail = new LightTrail();
        float blocks = 2.6f;
        for (float way = 0; way <= blocks; way += LightTrail.SPACING / 2) {
            trail.move(0, 0, way, 0, way / blocks * settings.seconds(), settings.seconds() + 1);
        }
        int[] colors = new int[WingPalette.MAX_CUSTOM_COLORS];
        TrailRenderer.Look look = new TrailRenderer.Look(settings, colors, settings.palette().fill(settings, colors), 0.3f,
                settings.seconds(), 255);
        canvas.paint(null, PictureCanvas.Kind.GLOW);
        TrailRenderer.draw(trail, look, 0, 0, blocks, LightTrails.modelSpace(at), at, true, canvas);
    }

    /** The last prints of someone who takes short steps, closer together than in the game so that they are drawn large. */
    private static void footprints(FootprintKind kind, PoseStack.Pose at, PictureCanvas canvas) {
        FootprintSettings settings = new FootprintSettings();
        settings.kind = kind;
        FootprintTrail trail = new FootprintTrail();
        FootprintTrail.Ground ground = new Footprints.FlatGround();
        double blocks = 0;
        for (double steps = 0.4; steps < 2.9; steps += 0.1) {
            blocks = steps * 0.45;
            trail.move(0, 0, blocks, 0, steps, true, false, 0.02, ground);
        }
        FootprintRenderer.Look look = new FootprintRenderer.Look(settings, new int[WingPalette.MAX_CUSTOM_COLORS], 1, 0, 0, 1, 1);
        for (FootprintRenderer.Pass pass : FootprintRenderer.Pass.values()) {
            if (!Footprints.needed(pass, look)) {
                continue;
            }
            boolean solid = pass == FootprintRenderer.Pass.SOLID;
            boolean glow = pass == FootprintRenderer.Pass.FLAT_GLOW || solid && FootprintRenderer.glows(kind);
            canvas.paint(solid ? null : Footprints.TEXTURE, glow ? PictureCanvas.Kind.GLOW : PictureCanvas.Kind.CLEAR);
            FootprintRenderer.draw(trail, pass, look, 0, 0, blocks, Footprints.modelSpace(at), at, true, canvas);
        }
    }

    /** Whatever flies about must not make the rest smaller. */
    private static void particles(WingRig rig, PoseStack.Pose at, PictureCanvas canvas) {
        canvas.frame(false);
        canvas.paint(WingLayer.PARTICLES, PictureCanvas.Kind.CUTOUT);
        FeatherRenderer.drawParticles(rig, true, true, 255, at, canvas);
    }

    /** As it is after standing for a while, with untouched settings. */
    private static WingRig settled(SBSConfig.WardrobeSettings designed, WingStyle style, AuraSettings aura) {
        WingRig rig = new WingRig();
        AvatarRenderState state = new AvatarRenderState();
        for (int step = 1; step <= STEPS; step++) {
            rig.update(STANDING, style, designed, true, WingRenderer.BARE_BACK, aura, state, false, step * STEP_NANOS);
        }
        return rig;
    }

    private static void armor(ArmorKind kind, ArmorMesh mesh, PoseStack.Pose at, PictureCanvas canvas) {
        ArmorSettings designed = new ArmorSettings();
        designed.kind = kind;
        ArmorRig rig = new ArmorRig(kind, mesh);
        rig.update(designed, 1);
        Vector3f up = new Vector3f(0, -1, 0).mul(at.normal()).normalize();
        canvas.paint(kind.texture, PictureCanvas.Kind.CUTOUT);
        for (ArmorMesh.Part part : List.copyOf(mesh.parts)) {
            ArmorRenderer.draw(part, rig, false, LightCoordsUtil.FULL_BRIGHT, 255, up, at, canvas);
        }
    }

    private static void cape(PoseStack.Pose at, PictureCanvas canvas) {
        canvas.paint(CapeModule.TEXTURE, PictureCanvas.Kind.SHEET);
        Vector3f normal = new Vector3f(0, 0, 1).mul(at.normal());
        // From behind: the wearer's left is on the left.
        float[][] corners = {{5, 0, 2.6f, CAPE_UV[0], CAPE_UV[1]}, {5, 16, 4.6f, CAPE_UV[0], CAPE_UV[3]},
                {-5, 16, 4.6f, CAPE_UV[2], CAPE_UV[3]}, {-5, 0, 2.6f, CAPE_UV[2], CAPE_UV[1]}};
        for (float[] corner : corners) {
            Vector3f point = at.pose().transformPosition(corner[0] / 16, corner[1] / 16, corner[2] / 16, new Vector3f());
            canvas.addVertex(point.x, point.y, point.z, -1, corner[3], corner[4], 0, LightCoordsUtil.FULL_BRIGHT,
                    normal.x, normal.y, normal.z);
        }
    }
}
