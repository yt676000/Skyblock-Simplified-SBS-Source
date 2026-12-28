/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.dev;

import net.minecraft.network.chat.Component;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.social.chat.logic.SBSChat;

/**
 * The fence around every capture probe: a diagnostic must never be what ends the game.
 *
 * <p>The probes run inside vanilla's sound, packet and command paths, where nothing above them
 * catches. {@code /sbs soundprobe arm} crashed the client that way on the first sound in range. A
 * probe that throws is disarmed instead - it would throw again on the next event - with the stack
 * trace in the log and one chat line. What it had recorded is kept, so {@code off} still writes it.
 */
final class ProbeGuard {

    private ProbeGuard() {
    }

    /** Runs {@code body}; if it throws, runs {@code disarm} and reports it. Never throws. */
    static void run(String probe, Runnable disarm, Runnable body) {
        try {
            body.run();
        } catch (RuntimeException | LinkageError | StackOverflowError thrown) {
            disarm.run();
            SkyblockSimplifiedSBS.LOGGER.error("[SBS][Probe] The {} failed and was disarmed", probe, thrown);
            try {
                SBSChat.send(Component.literal(" §cThe " + probe + " failed and was switched off - see the log."));
            } catch (RuntimeException | LinkageError ignored) {
                // The log line above already says it; a chat that cannot be written to changes nothing.
            }
        }
    }
}
