/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.render;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;

import java.io.IOException;
import java.io.InputStream;

/**
 * The average colour of a texture as the loaded resource packs have it, for effects that must fit
 * the player's pack instead of vanilla's art. Reads and decodes the file: ask once per
 * {@link #revision}, never per frame.
 */
public final class PackTexture {

    /** Below this alpha a pixel is not part of what the texture shows. */
    private static final int MIN_ALPHA = 128;

    private static volatile int revision = 1;

    private PackTexture() {
    }

    /** Changes with every resource reload. */
    public static int revision() {
        return revision;
    }

    /** Called once a resource reload has finished. */
    public static void onReload() {
        revision++;
    }

    /** Average colour of a whole block texture ({@code end_stone}) as packed RGB, or {@code -1}. */
    public static int averageBlock(String name) {
        Identifier id = Identifier.withDefaultNamespace("textures/block/" + name + ".png");
        var resource = Minecraft.getInstance().getResourceManager().getResource(id);
        if (resource.isEmpty()) {
            return -1;
        }
        try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
            return average(image.getPixels());
        } catch (IOException e) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS][Pack] could not read {}: {}", id, e.toString());
            return -1;
        }
    }

    /** Average of the opaque ones among ARGB pixels as packed RGB, or {@code -1} when there are none. */
    static int average(int[] argb) {
        long red = 0;
        long green = 0;
        long blue = 0;
        int count = 0;
        for (int pixel : argb) {
            if (pixel >>> 24 < MIN_ALPHA) {
                continue;
            }
            red += pixel >> 16 & 0xFF;
            green += pixel >> 8 & 0xFF;
            blue += pixel & 0xFF;
            count++;
        }
        return count == 0 ? -1
                : (int) (red / count) << 16 | (int) (green / count) << 8 | (int) (blue / count);
    }
}
