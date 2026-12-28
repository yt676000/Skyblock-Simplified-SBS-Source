/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.logic;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import sbs.modid.SkyblockSimplifiedSBS;

import java.util.function.Predicate;

/**
 * The block effects ({@link BlockShading}) for players whose chunks are drawn by another mod's renderer.
 *
 * <p>{@code EndBlockShadeFabricMixin} sits in the renderer Fabric API brings along. A mod that brings its
 * own switches that one off, and the effects did nothing without a word. Every such renderer has to take
 * the quads from the block models, so there the models themselves apply the effects, through Fabric's
 * public interface and without a hook into the other mod. Light and biome colour are multiplied on
 * afterwards, which gives the same product.
 *
 * <p>Only with such a mod: with Fabric's own renderer both would run and shade every quad twice.
 */
public final class ShadedBlockModels {

    /** What a mod declares in its metadata when it brings a renderer; Fabric's own steps back on it. */
    private static final String BRINGS_RENDERER = "fabric-renderer-api-v1:contains_renderer";

    private ShadedBlockModels() {
    }

    /** Client init, before the first models load. */
    public static void register() {
        boolean otherRenderer = FabricLoader.getInstance().getAllMods().stream()
                .anyMatch(mod -> mod.getMetadata().containsCustomValue(BRINGS_RENDERER));
        SkyblockSimplifiedSBS.LOGGER.info("[SBS][Visuals] block effects run in {}",
                otherRenderer ? "the block models (another mod draws the chunks)" : "the chunk renderer");
        if (otherRenderer) {
            ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake()
                    .register((model, bake) -> new Shaded(model)));
        }
    }

    private static final class Shaded extends WrapperBlockStateModel {

        private Shaded(BlockStateModel wrapped) {
            super(wrapped);
        }

        @Override
        public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
                              RandomSource random, Predicate<Direction> cullTest) {
            if (!BlockShading.active()) {
                super.emitQuads(emitter, level, pos, state, random, cullTest);
                return;
            }
            emitter.pushTransform(quad -> {
                BlockShading.shade(state, level, pos, quad);
                return true;
            });
            try {
                super.emitQuads(emitter, level, pos, state, random, cullTest);
            } finally {
                emitter.popTransform();
            }
        }

        /** No shared geometry while an effect is on: the key would not know about the colour. */
        @Override
        public Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state,
                                        RandomSource random) {
            return BlockShading.active() ? null : super.createGeometryKey(level, pos, state, random);
        }
    }
}
