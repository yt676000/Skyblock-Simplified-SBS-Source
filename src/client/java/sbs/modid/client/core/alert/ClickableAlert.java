/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.alert;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import sbs.modid.client.social.chat.logic.SBSChat;

import java.util.Optional;

/**
 * An {@link Alerts.Alert} whose chat line carries a click that runs a command.
 *
 * <p>The plain chat channel prints text only, so a chat-parser alert that should be acted on (pick
 * up the stash, open the auction) sends its own clickable line in place of the chat channel and
 * hands every other channel to {@link Alerts#send}. Nothing runs until the player clicks.
 */
public final class ClickableAlert {

    private ClickableAlert() {
    }

    /**
     * Delivers {@code alert} on {@code mask}; the chat channel becomes a line that runs
     * {@code command} (with its leading '/') when clicked.
     */
    public static void send(String feature, Alerts.Alert alert, int mask, String command,
                            String clickLabel) {
        if (AlertChannels.has(mask, AlertChannel.CHAT)) {
            String detail = alert.detail() == null || alert.detail().isBlank()
                    ? alert.title() : alert.detail();
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft != null) {
                minecraft.execute(() -> SBSChat.send(feature,
                        Component.literal(" " + alert.title() + "  •  " + detail + " ")
                                .withColor(SBSChat.WHITE)
                                .append(Component.literal("[" + clickLabel + "]")
                                        .withStyle(Style.EMPTY.withColor(0x55FF55).withBold(true)
                                                .withClickEvent(new ClickEvent.RunCommand(command))
                                                .withHoverEvent(new HoverEvent.ShowText(
                                                        Component.literal(command)))))));
            }
        }
        Alerts.send(alert, mask & ~AlertChannel.CHAT.bit());
    }

    /** The run-command behind a click on {@code message}, with its leading '/', or {@code null}. */
    public static String runCommandIn(Component message) {
        if (message == null) {
            return null;
        }
        return message.visitUnbounded((style, part) -> {
            if (style.getClickEvent() instanceof ClickEvent.RunCommand run) {
                String command = run.command().strip();
                if (!command.isEmpty()) {
                    return Optional.of(command.startsWith("/") ? command : "/" + command);
                }
            }
            return Optional.<String>empty();
        }, Style.EMPTY).orElse(null);
    }
}
