/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.social.chat.command;

import java.util.Collection;

/**
 * Who in the party may use which {@code !command}. Only the groups that change the party itself can
 * be limited; the ones that merely answer in chat stay open to everyone.
 */
public final class PartyCommandAccess {

    /** A limitable group. The id is the config value and must never change. */
    public enum Group {
        WARP("warp", "!warp"),
        ALLINV("allinv", "!allinv"),
        TRANSFER("transfer", "!transfer"),
        PROMOTE("promote", "!promote"),
        KICK("kick", "!kick"),
        INVITE("invite", "!invite"),
        QUEUE("queue", "!f1-!t5");

        public final String id;
        /** The command as the settings row names it. */
        public final String command;

        Group(String id, String command) {
            this.id = id;
            this.command = command;
        }
    }

    private PartyCommandAccess() {
    }

    /** The group a typed command (without the {@code !}, lower case) belongs to, or {@code null}. */
    public static Group groupOf(String name) {
        return switch (name) {
            case "warp", "w" -> Group.WARP;
            case "allinv", "allinvite" -> Group.ALLINV;
            case "transfer", "ptme", "pt" -> Group.TRANSFER;
            case "promote", "demote" -> Group.PROMOTE;
            case "kick", "k", "kickoffline", "ko" -> Group.KICK;
            case "invite", "inv", "reinv", "reinvite" -> Group.INVITE;
            default -> name.matches("[fmt][0-7]") ? Group.QUEUE : null;
        };
    }

    /**
     * Whether {@code sender} may use {@code name}: always for a group that is not limited and for
     * yourself, otherwise only when the sender is on the trusted list or {@code bestFriend}: a
     * known best friend, while those are trusted.
     */
    public static boolean allowed(Collection<String> trustedOnly, String trustedNames, boolean bestFriend,
                                  String name, String sender, boolean self) {
        Group group = groupOf(name);
        return self || group == null || trustedOnly == null || !trustedOnly.contains(group.id)
                || bestFriend || trusted(trustedNames, sender);
    }

    private static boolean trusted(String trustedNames, String sender) {
        if (trustedNames == null) {
            return false;
        }
        for (String name : trustedNames.split("[,\\s]+")) {
            if (!name.isEmpty() && name.equalsIgnoreCase(sender)) {
                return true;
            }
        }
        return false;
    }
}
