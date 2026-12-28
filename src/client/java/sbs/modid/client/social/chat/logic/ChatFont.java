/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */
package sbs.modid.client.social.chat.logic;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.util.PlainText;
import sbs.modid.client.ui.font.FontSlot;
import sbs.modid.client.ui.font.SbsFonts;

/** Which chat lines are drawn in the Chat Font: every message, or only the ones SBS wrote. */
public final class ChatFont {

    private ChatFont() {
    }

    /** {@code message} in the Chat Font, or the same object when it keeps the game's. */
    public static GuiMessage styled(GuiMessage message) {
        if (message == null || SbsFonts.isGameFont(FontSlot.CHAT_OVERLAY) || !covers(message)) {
            return message;
        }
        Component content = SbsFonts.apply(FontSlot.CHAT_OVERLAY, message.content());
        return new GuiMessage(message.addedTime(), content, message.signature(), message.source(), message.tag());
    }

    private static boolean covers(GuiMessage message) {
        return ConfigManager.getInstance().get().fonts.chatAllMessages
                || SBSChat.isOwnLine(
                        BetterChat.withoutDisplayPrefix(PlainText.strip(message.content().getString())));
    }

    /** Draws the messages already in the chat again after the font or its scope changed. */
    public static void refresh() {
        ChatComponent chat = ChatAccess.get();
        if (chat != null) {
            chat.rescaleChat();
        }
    }
}
