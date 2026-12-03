/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.chat;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;

/**
 * When the client last sent a command, whoever sent it.
 *
 * <p>Hypixel refuses a command that follows the previous one too closely with "Command Failed: This
 * command is on cooldown! Try again in about a second!". That refusal is only a chat line, so a
 * feature that sends one message and never retries simply loses it. The case that made this
 * necessary: another client mod posts a rare Diana spawn to party chat the instant the dig line
 * arrives, and ours, sent a few ticks later, was refused every time.
 *
 * <p>The fix is to wait rather than to retry. A feature that wants to speak asks {@link #quietFor}
 * and, while the answer is no, simply has not sent yet; the one message it does send still goes
 * out once. Every command counts here - the player's own, another mod's, ours - because the
 * server's cooldown does not care who typed it.
 *
 * <p>Fed from {@code FreecamPacketGuardMixin}, which already sits on the one method every outgoing
 * packet passes. Observation only: one {@code instanceof} per packet, nothing is changed or held.
 */
public final class OutgoingCommands {

    private static volatile long lastSentAt;

    private OutgoingCommands() {
    }

    /** Called for every packet the client actually sends. */
    public static void record(Packet<?> packet) {
        if (packet instanceof ServerboundChatCommandPacket
                || packet instanceof ServerboundChatCommandSignedPacket) {
            lastSentAt = System.currentTimeMillis();
        }
    }

    /** Whether no command has gone out in the last {@code ms} milliseconds. */
    public static boolean quietFor(long ms) {
        return quietFor(ms, lastSentAt, System.currentTimeMillis());
    }

    /** The test itself, with the clock passed in. {@code lastSentAt == 0} means none yet. */
    static boolean quietFor(long ms, long lastSentAt, long now) {
        return lastSentAt == 0 || now - lastSentAt >= ms;
    }
}
