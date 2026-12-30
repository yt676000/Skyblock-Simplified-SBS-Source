/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.helper.wings;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import sbs.modid.SkyblockSimplifiedSBS;

/**
 * The ender dragon's texture in light grey, to be coloured: the skin in the upper half, the bones in the lower one. Made
 * from the texture the game has loaded, resource packs included, so nothing of Mojang's is in our jar.
 */
final class VanillaDragonTint extends ReloadableTexture {

    static final Identifier ORIGINAL = Identifier.withDefaultNamespace("textures/entity/enderdragon/dragon.png");
    private static final Identifier ID = SkyblockSimplifiedSBS.id("wings/vanilla_dragon_tint");

    /** Brightness of the average pixel of skin and of bone; the brighter ones need room above it. */
    private static final float AVERAGE = 0.8f;
    /** Below 1 the painted differences are softer: those of the nearly black skin are large beside its brightness. */
    private static final float CONTRAST = 0.6f;
    private static final int VISIBLE = 26;

    private static boolean registered;   // render thread only

    private VanillaDragonTint() {
        super(ID);
    }

    /** Made the first time someone colours the wings. */
    static Identifier id() {
        if (!registered) {
            registered = true;
            Minecraft.getInstance().getTextureManager().registerAndLoad(ID, new VanillaDragonTint());
        }
        return ID;
    }

    @Override
    public TextureContents loadContents(ResourceManager resources) throws IOException {
        try (TextureContents dragon = TextureContents.load(resources, ORIGINAL)) {
            int width = dragon.image().getWidth();
            int height = dragon.image().getHeight();
            int[] pixels = split(dragon.image().getPixels(), width, height);
            NativeImage image = new NativeImage(width, height * 2, false);
            for (int i = 0; i < pixels.length; i++) {
                image.setPixel(i % width, i / width, pixels[i]);
            }
            return new TextureContents(image, dragon.metadata());
        }
    }

    /** ARGB in, twice as many ARGB out: the skin, and below it the bones. What is neither stays empty. */
    static int[] split(int[] dragon, int width, int height) {
        // On the skin's two squares thin bones are painted, much brighter than the skin. Halfway in between is the border.
        int darkest = 255;
        int brightest = 0;
        for (int i = 0; i < dragon.length; i++) {
            if (dragon[i] >>> 24 >= VISIBLE && onSkin(i, width, height)) {
                darkest = Math.min(darkest, brightness(dragon[i]));
                brightest = Math.max(brightest, brightness(dragon[i]));
            }
        }
        int border = (darkest + brightest) / 2;
        long[] sum = new long[2];
        int[] count = new int[2];
        int[] field = new int[dragon.length];
        for (int i = 0; i < dragon.length; i++) {
            boolean skin = onSkin(i, width, height);
            field[i] = dragon[i] >>> 24 < VISIBLE || !skin && !onBone(i, width, height) ? -1
                    : skin && brightness(dragon[i]) <= border ? 0 : 1;
            if (field[i] >= 0) {
                sum[field[i]] += brightness(dragon[i]);
                count[field[i]]++;
            }
        }
        int[] out = new int[dragon.length * 2];
        for (int i = 0; i < dragon.length; i++) {
            if (field[i] >= 0) {
                float average = Math.max(1, sum[field[i]] / (float) count[field[i]]);
                int grey = Math.min(255, Math.round(255 * AVERAGE * (float) Math.pow(brightness(dragon[i]) / average, CONTRAST)));
                out[field[i] * dragon.length + i] = 0xFF000000 | grey * 0x010101;
            }
        }
        return out;
    }

    private static int brightness(int argb) {
        return ((argb >> 16 & 0xFF) + (argb >> 8 & 0xFF) + (argb & 0xFF)) / 3;
    }

    /** The squares of the two halves of the wing, below each other at the left edge. */
    private static boolean onSkin(int i, int width, int height) {
        return in(i, width, height, 0, 88, 56, 200);
    }

    /** The unfolded boxes of their bones. */
    private static boolean onBone(int i, int width, int height) {
        return in(i, width, height, 112, 88, 240, 104) || in(i, width, height, 112, 136, 232, 144);
    }

    /** In the pixels of the game's own texture, which is 256 wide and high. */
    private static boolean in(int i, int width, int height, int left, int top, int right, int bottom) {
        int x = i % width * 256 / width;
        int y = i / width * 256 / height;
        return x >= left && x < right && y >= top && y < bottom;
    }
}
