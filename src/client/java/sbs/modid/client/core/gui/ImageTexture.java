/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.gui;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * A texture made at runtime. Minecraft 26.4 asks the provider for the pixels again after every resource
 * reload, so they are kept here on the heap and copied into a new native image each time.
 */
public final class ImageTexture extends TextureProvider2d {

    private final int width;
    private final int height;
    private final int[] argb;

    private ImageTexture(NativeImage image) {
        this.width = image.getWidth();
        this.height = image.getHeight();
        this.argb = image.getPixels();
    }

    /** Puts {@code image} under {@code id}, in place of what was there, and closes it. */
    public static void register(Identifier id, NativeImage image) {
        try (image) {
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ImageTexture(image));
        }
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) {
        NativeImage image = new NativeImage(width, height, false);
        for (int i = 0; i < argb.length; i++) {
            image.setPixel(i % width, i / width, argb[i]);
        }
        return new TextureContents(image, null);
    }
}
