/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.core.keybind;

import com.mojang.blaze3d.platform.InputConstants;

/**
 * The key-code space every SBS keybind is stored in, and the bridge to the one the game uses.
 *
 * <p>Up to 26.2 the game ran on GLFW and a stored bind was simply {@code KeyEvent.key()}. Since 26.3
 * it runs on SDL, whose keyboard codes, mouse button numbers and modifier bits are all different -
 * Escape went from 256 to 41, the left mouse button from 0 to 1. The numbers in a player's config,
 * in shared configs and in exported keybinds are ids and must not move, so SBS keeps the GLFW
 * numbers and translates at the edge: {@link Keys#code}, {@link Keys#button} and
 * {@link Keys#modifiers} on the way in, {@link #toSdl} on the way out. Nothing outside this package
 * may compare a raw {@code KeyEvent.key()} or {@code MouseButtonEvent.button()} with anything.
 *
 * <p>Both code spaces name a <i>position</i> on a US board, so the translation is exact on every
 * keyboard layout.
 */
public final class Glfw {

    public static final int GLFW_PRESS = 1;

    public static final int GLFW_MOD_SHIFT = 1;
    public static final int GLFW_MOD_CONTROL = 2;
    public static final int GLFW_MOD_ALT = 4;
    public static final int GLFW_MOD_SUPER = 8;

    public static final int GLFW_MOUSE_BUTTON_LEFT = 0;
    public static final int GLFW_MOUSE_BUTTON_RIGHT = 1;
    public static final int GLFW_MOUSE_BUTTON_MIDDLE = 2;
    public static final int GLFW_MOUSE_BUTTON_LAST = 7;

    public static final int GLFW_KEY_SPACE = 32;
    public static final int GLFW_KEY_APOSTROPHE = 39;
    public static final int GLFW_KEY_COMMA = 44;
    public static final int GLFW_KEY_MINUS = 45;
    public static final int GLFW_KEY_PERIOD = 46;
    public static final int GLFW_KEY_SLASH = 47;
    public static final int GLFW_KEY_0 = 48;
    public static final int GLFW_KEY_1 = 49;
    public static final int GLFW_KEY_SEMICOLON = 59;
    public static final int GLFW_KEY_EQUAL = 61;
    public static final int GLFW_KEY_A = 65;
    public static final int GLFW_KEY_LEFT_BRACKET = 91;
    public static final int GLFW_KEY_BACKSLASH = 92;
    public static final int GLFW_KEY_RIGHT_BRACKET = 93;
    public static final int GLFW_KEY_GRAVE_ACCENT = 96;
    public static final int GLFW_KEY_WORLD_1 = 161;
    public static final int GLFW_KEY_WORLD_2 = 162;
    public static final int GLFW_KEY_ESCAPE = 256;
    public static final int GLFW_KEY_ENTER = 257;
    public static final int GLFW_KEY_TAB = 258;
    public static final int GLFW_KEY_BACKSPACE = 259;
    public static final int GLFW_KEY_INSERT = 260;
    public static final int GLFW_KEY_DELETE = 261;
    public static final int GLFW_KEY_RIGHT = 262;
    public static final int GLFW_KEY_LEFT = 263;
    public static final int GLFW_KEY_DOWN = 264;
    public static final int GLFW_KEY_UP = 265;
    public static final int GLFW_KEY_PAGE_UP = 266;
    public static final int GLFW_KEY_PAGE_DOWN = 267;
    public static final int GLFW_KEY_HOME = 268;
    public static final int GLFW_KEY_END = 269;
    public static final int GLFW_KEY_CAPS_LOCK = 280;
    public static final int GLFW_KEY_SCROLL_LOCK = 281;
    public static final int GLFW_KEY_NUM_LOCK = 282;
    public static final int GLFW_KEY_PRINT_SCREEN = 283;
    public static final int GLFW_KEY_PAUSE = 284;
    public static final int GLFW_KEY_F1 = 290;
    public static final int GLFW_KEY_KP_0 = 320;
    public static final int GLFW_KEY_KP_1 = 321;
    public static final int GLFW_KEY_KP_2 = 322;
    public static final int GLFW_KEY_KP_3 = 323;
    public static final int GLFW_KEY_KP_4 = 324;
    public static final int GLFW_KEY_KP_5 = 325;
    public static final int GLFW_KEY_KP_6 = 326;
    public static final int GLFW_KEY_KP_7 = 327;
    public static final int GLFW_KEY_KP_8 = 328;
    public static final int GLFW_KEY_KP_9 = 329;
    public static final int GLFW_KEY_KP_DECIMAL = 330;
    public static final int GLFW_KEY_KP_DIVIDE = 331;
    public static final int GLFW_KEY_KP_MULTIPLY = 332;
    public static final int GLFW_KEY_KP_SUBTRACT = 333;
    public static final int GLFW_KEY_KP_ADD = 334;
    public static final int GLFW_KEY_KP_ENTER = 335;
    public static final int GLFW_KEY_KP_EQUAL = 336;
    public static final int GLFW_KEY_LEFT_SHIFT = 340;
    public static final int GLFW_KEY_LEFT_CONTROL = 341;
    public static final int GLFW_KEY_LEFT_ALT = 342;
    public static final int GLFW_KEY_LEFT_SUPER = 343;
    public static final int GLFW_KEY_RIGHT_SHIFT = 344;
    public static final int GLFW_KEY_RIGHT_CONTROL = 345;
    public static final int GLFW_KEY_RIGHT_ALT = 346;
    public static final int GLFW_KEY_RIGHT_SUPER = 347;
    public static final int GLFW_KEY_MENU = 348;

    /** What a key without a GLFW code reads as, exactly like GLFW's own {@code GLFW_KEY_UNKNOWN}. */
    public static final int GLFW_KEY_UNKNOWN = -1;

    /** GLFW code, SDL scancode - pairs. */
    private static final int[] PAIRS = {
            GLFW_KEY_SPACE, InputConstants.KEY_SPACE,
            GLFW_KEY_APOSTROPHE, InputConstants.KEY_APOSTROPHE,
            GLFW_KEY_COMMA, InputConstants.KEY_COMMA,
            GLFW_KEY_MINUS, InputConstants.KEY_MINUS,
            GLFW_KEY_PERIOD, InputConstants.KEY_PERIOD,
            GLFW_KEY_SLASH, InputConstants.KEY_SLASH,
            GLFW_KEY_0, InputConstants.KEY_0,
            GLFW_KEY_SEMICOLON, InputConstants.KEY_SEMICOLON,
            GLFW_KEY_EQUAL, InputConstants.KEY_EQUALS,
            GLFW_KEY_LEFT_BRACKET, InputConstants.KEY_LBRACKET,
            GLFW_KEY_BACKSLASH, InputConstants.KEY_BACKSLASH,
            GLFW_KEY_RIGHT_BRACKET, InputConstants.KEY_RBRACKET,
            GLFW_KEY_GRAVE_ACCENT, InputConstants.KEY_GRAVE,
            GLFW_KEY_WORLD_1, 50,   // SDL_SCANCODE_NONUSHASH
            GLFW_KEY_WORLD_2, 100,   // SDL_SCANCODE_NONUSBACKSLASH
            GLFW_KEY_ESCAPE, InputConstants.KEY_ESCAPE,
            GLFW_KEY_ENTER, InputConstants.KEY_RETURN,
            GLFW_KEY_TAB, InputConstants.KEY_TAB,
            GLFW_KEY_BACKSPACE, InputConstants.KEY_BACKSPACE,
            GLFW_KEY_INSERT, InputConstants.KEY_INSERT,
            GLFW_KEY_DELETE, InputConstants.KEY_DELETE,
            GLFW_KEY_RIGHT, InputConstants.KEY_RIGHT,
            GLFW_KEY_LEFT, InputConstants.KEY_LEFT,
            GLFW_KEY_DOWN, InputConstants.KEY_DOWN,
            GLFW_KEY_UP, InputConstants.KEY_UP,
            GLFW_KEY_PAGE_UP, InputConstants.KEY_PAGEUP,
            GLFW_KEY_PAGE_DOWN, InputConstants.KEY_PAGEDOWN,
            GLFW_KEY_HOME, InputConstants.KEY_HOME,
            GLFW_KEY_END, InputConstants.KEY_END,
            GLFW_KEY_CAPS_LOCK, InputConstants.KEY_CAPSLOCK,
            GLFW_KEY_SCROLL_LOCK, InputConstants.KEY_SCROLLLOCK,
            GLFW_KEY_NUM_LOCK, InputConstants.KEY_NUMLOCK,
            GLFW_KEY_PRINT_SCREEN, InputConstants.KEY_PRINTSCREEN,
            GLFW_KEY_PAUSE, InputConstants.KEY_PAUSE,
            GLFW_KEY_KP_0, InputConstants.KEY_NUMPAD0,
            GLFW_KEY_KP_DECIMAL, 99,   // SDL_SCANCODE_KP_PERIOD
            GLFW_KEY_KP_DIVIDE, 84,   // SDL_SCANCODE_KP_DIVIDE
            GLFW_KEY_KP_MULTIPLY, InputConstants.KEY_MULTIPLY,
            GLFW_KEY_KP_SUBTRACT, 86,   // SDL_SCANCODE_KP_MINUS
            GLFW_KEY_KP_ADD, InputConstants.KEY_ADD,
            GLFW_KEY_KP_ENTER, InputConstants.KEY_NUMPADENTER,
            GLFW_KEY_KP_EQUAL, InputConstants.KEY_NUMPADEQUALS,
            GLFW_KEY_LEFT_SHIFT, InputConstants.KEY_LSHIFT,
            GLFW_KEY_LEFT_CONTROL, InputConstants.KEY_LCONTROL,
            GLFW_KEY_LEFT_ALT, InputConstants.KEY_LALT,
            GLFW_KEY_LEFT_SUPER, InputConstants.KEY_LGUI,
            GLFW_KEY_RIGHT_SHIFT, InputConstants.KEY_RSHIFT,
            GLFW_KEY_RIGHT_CONTROL, InputConstants.KEY_RCONTROL,
            GLFW_KEY_RIGHT_ALT, InputConstants.KEY_RALT,
            GLFW_KEY_RIGHT_SUPER, InputConstants.KEY_RGUI,
            GLFW_KEY_MENU, 101,   // SDL_SCANCODE_APPLICATION
    };

    /** Highest GLFW key code ({@code GLFW_KEY_MENU}). */
    private static final int LAST = 348;

    private static final int[] TO_SDL = new int[LAST + 1];
    private static final int[] FROM_SDL = new int[512];

    static {
        java.util.Arrays.fill(FROM_SDL, GLFW_KEY_UNKNOWN);
        for (int i = 0; i < 26; i++) {
            pair(GLFW_KEY_A + i, InputConstants.KEY_A + i);
        }
        for (int i = 0; i < 9; i++) {
            pair(GLFW_KEY_1 + i, InputConstants.KEY_1 + i);
            pair(GLFW_KEY_KP_1 + i, InputConstants.KEY_NUMPAD1 + i);
        }
        for (int i = 0; i < 12; i++) {
            pair(GLFW_KEY_F1 + i, InputConstants.KEY_F1 + i);
            pair(GLFW_KEY_F1 + 12 + i, InputConstants.KEY_F13 + i);
        }
        for (int i = 0; i < PAIRS.length; i += 2) {
            pair(PAIRS[i], PAIRS[i + 1]);
        }
    }

    private Glfw() {
    }

    private static void pair(int glfw, int sdl) {
        TO_SDL[glfw] = sdl;
        FROM_SDL[sdl] = glfw;
    }

    /** The SDL scancode behind a stored key code; {@code 0} (SDL's "unknown") when there is none. */
    public static int toSdl(int glfwKey) {
        return glfwKey > 0 && glfwKey <= LAST ? TO_SDL[glfwKey] : 0;
    }

    /** The stored code of the key labelled {@code letter} on the current layout, or the US position. */
    public static int ofLetter(char letter) {
        int code = fromSdl(org.lwjgl.sdl.SDLKeyboard.SDL_GetScancodeFromKey(Character.toLowerCase(letter), null));
        return code == GLFW_KEY_UNKNOWN ? GLFW_KEY_A + Character.toUpperCase(letter) - 'A' : code;
    }

    /** The stored key code for an SDL scancode, or {@link #GLFW_KEY_UNKNOWN}. */
    public static int fromSdl(int scancode) {
        return scancode > 0 && scancode < FROM_SDL.length ? FROM_SDL[scancode] : GLFW_KEY_UNKNOWN;
    }

    /** SDL counts left, middle, right from 1; GLFW counts left, right, middle from 0. */
    public static int buttonFromSdl(int button) {
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> GLFW_MOUSE_BUTTON_LEFT;
            case InputConstants.MOUSE_BUTTON_RIGHT -> GLFW_MOUSE_BUTTON_RIGHT;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> GLFW_MOUSE_BUTTON_MIDDLE;
            default -> button - 1;
        };
    }

    /** The inverse of {@link #buttonFromSdl}. */
    public static int buttonToSdl(int button) {
        return switch (button) {
            case GLFW_MOUSE_BUTTON_LEFT -> InputConstants.MOUSE_BUTTON_LEFT;
            case GLFW_MOUSE_BUTTON_RIGHT -> InputConstants.MOUSE_BUTTON_RIGHT;
            case GLFW_MOUSE_BUTTON_MIDDLE -> InputConstants.MOUSE_BUTTON_MIDDLE;
            default -> button + 1;
        };
    }

    /** SDL tells left and right modifier keys apart, GLFW does not. */
    public static int modifiersFromSdl(int modifiers) {
        int out = 0;
        if ((modifiers & InputConstants.MOD_SHIFT) != 0) {
            out |= GLFW_MOD_SHIFT;
        }
        if ((modifiers & InputConstants.MOD_CONTROL) != 0) {
            out |= GLFW_MOD_CONTROL;
        }
        if ((modifiers & InputConstants.MOD_ALT) != 0) {
            out |= GLFW_MOD_ALT;
        }
        if ((modifiers & InputConstants.MOD_SUPER) != 0) {
            out |= GLFW_MOD_SUPER;
        }
        return out;
    }
}
