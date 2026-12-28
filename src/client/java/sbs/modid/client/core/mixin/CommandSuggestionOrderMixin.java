/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.mixin;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sbs.modid.client.core.command.ShortCommands;

import java.util.List;

/** Lists the server's own commands before the built-in short forms such as {@code /golemforge}. */
@Mixin(CommandSuggestions.class)
public class CommandSuggestionOrderMixin {

    @Inject(method = "sortSuggestions", at = @At("RETURN"))
    private void skyblockSimplified$realCommandsFirst(Suggestions suggestions,
                                                     CallbackInfoReturnable<List<Suggestion>> cir) {
        ShortCommands.realCommandsFirst(cir.getReturnValue());
    }
}
