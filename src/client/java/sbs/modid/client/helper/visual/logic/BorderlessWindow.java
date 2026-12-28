/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.visual.logic;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.system.MemoryStack;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;

import java.nio.IntBuffer;

/**
 * Borderless window mode (Visuals): strips the window decorations and stretches the window over the
 * monitor it is on – alt-tab friendly "fullscreen" without the exclusive-fullscreen mode switch.
 *
 * <p>Pure SDL: window border off + position/size set to the monitor bounds; turning it off
 * restores the decorations and the exact windowed rectangle from before. Skipped entirely while the
 * game is in real fullscreen (F11) – the two modes would fight over the window. Applied on toggle
 * and once at startup (deferred to the client thread, after the window exists).
 *
 * <h2>Why the window is one pixel too tall on Windows</h2>
 * An undecorated window sized <i>exactly</i> to a monitor is what Windows looks for when it decides
 * a program is running fullscreen, and it then manages it like one: pressing the Windows key, or
 * anything else that takes the foreground, minimises the game instead of just leaving it behind the
 * Start menu. Making the window a single pixel taller than the monitor fails that test, so Windows
 * treats it as the ordinary window it is – and the extra row of pixels sits below the bottom edge of
 * the screen, where nothing is visible anyway.
 *
 * <h2>Why a maximized window is restored first</h2>
 * SDL does not move or resize a maximized window: the request is kept until the window leaves that
 * state. The border goes and nothing else happens, so the player sees a window without a title bar
 * that still stops at the taskbar. {@link #leaveMaximized} takes the window out of it before any
 * geometry is set, and switching borderless off maximizes it again.
 *
 * <p>Because "the window changed size on its own" can also come from the desktop environment (a
 * resolution or DPI change, a monitor waking up), {@link #onClientTick} re-asserts the rectangle
 * whenever it drifts. It deliberately does <b>not</b> un-minimise the window: a minimised game is
 * something the player may well have asked for.
 */
public final class BorderlessWindow {

    /** Windows is the only platform with the fullscreen-detection behaviour described above. */
    private static final boolean WINDOWS =
            System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");

    private static boolean applied;
    private static int restoreX;
    private static int restoreY;
    private static int restoreW;
    private static int restoreH;
    /** Whether the window was maximized when borderless took it over. */
    private static boolean restoreMaximized;

    /** The rectangle borderless mode last asked for – what {@link #onClientTick} holds the window to. */
    private static int targetX;
    private static int targetY;
    private static int targetW;
    private static int targetH;

    private BorderlessWindow() {
    }

    /** Applies the persisted toggle once at startup (no-op when off). */
    public static void init() {
        if (ConfigManager.getInstance().get().visuals.borderlessWindow) {
            Minecraft.getInstance().execute(() -> apply(true));
        }
    }

    /** Settings-row toggle handler: flips the config and applies it immediately. */
    public static void toggle() {
        var visuals = ConfigManager.getInstance().get().visuals;
        visuals.borderlessWindow = !visuals.borderlessWindow;
        ConfigManager.getInstance().save();
        apply(visuals.borderlessWindow);
    }

    /** Puts the window into (or out of) borderless mode. Client thread only. */
    public static void apply(boolean on) {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            Window window = minecraft.getWindow();
            if (window == null || fullscreen(window)) {
                return; // real fullscreen owns the window - the toggle applies after leaving it
            }
            long handle = window.handle();
            if (on && !applied) {
                restoreX = window.getX();
                restoreY = window.getY();
                restoreW = window.getWidth();
                restoreH = window.getHeight();
                Monitor monitor = window.findBestMonitor();
                if (monitor == null) {
                    return;
                }
                restoreMaximized = leaveMaximized(handle);
                if (restoreMaximized) {
                    readRestoreRectangle(handle);
                }
                targetX = monitor.x();
                targetY = monitor.y();
                targetW = monitor.w();
                // The overhanging pixel that keeps Windows from managing this as a fullscreen app.
                targetH = monitor.h() + (WINDOWS ? 1 : 0);
                SDLVideo.SDL_SetWindowBordered(handle, false);
                SDLVideo.SDL_SetWindowPosition(handle, targetX, targetY);
                SDLVideo.SDL_SetWindowSize(handle, targetW, targetH);
                applied = true;
            } else if (!on && applied) {
                SDLVideo.SDL_SetWindowBordered(handle, true);
                SDLVideo.SDL_SetWindowPosition(handle, restoreX, restoreY);
                SDLVideo.SDL_SetWindowSize(handle, Math.max(320, restoreW), Math.max(240, restoreH));
                if (restoreMaximized) {
                    SDLVideo.SDL_MaximizeWindow(handle);
                }
                applied = false;
                // The decorations are back, so there is a title bar to paint again - and the frame
                // Windows just rebuilt is not guaranteed to have kept our caption colours.
                WindowTitleBar.refresh();
            }
        } catch (Throwable t) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS] borderless window toggle failed", t);
        }
    }

    /**
     * Holds the window to the borderless rectangle: if something outside the game resized or moved
     * it, put it back. A <b>minimised</b> window is left alone – its reported geometry is meaningless
     * while iconified, and forcing it back up would override the player closing it to the taskbar.
     */
    public static void onClientTick() {
        if (!applied || !ConfigManager.getInstance().get().visuals.borderlessWindow) {
            return;
        }
        try {
            Window window = Minecraft.getInstance().getWindow();
            if (window == null || fullscreen(window)) {
                return;
            }
            long handle = window.handle();
            if (window.isIconified()) {
                return;
            }
            if (window.getX() == targetX && window.getY() == targetY
                    && window.getWidth() == targetW && window.getHeight() == targetH) {
                return;
            }
            leaveMaximized(handle);
            SDLVideo.SDL_SetWindowPosition(handle, targetX, targetY);
            SDLVideo.SDL_SetWindowSize(handle, targetW, targetH);
        } catch (Throwable t) {
            SkyblockSimplifiedSBS.LOGGER.warn("[SBS] borderless window re-apply failed", t);
        }
    }

    /**
     * Takes the window out of the maximized state, in which SDL holds back every size and position
     * request. Waits for the window system, so the caller's next call acts on a normal window.
     *
     * @return whether the window was maximized
     */
    private static boolean leaveMaximized(long handle) {
        if ((SDLVideo.SDL_GetWindowFlags(handle) & SDLVideo.SDL_WINDOW_MAXIMIZED) == 0) {
            return false;
        }
        SDLVideo.SDL_RestoreWindow(handle);
        SDLVideo.SDL_SyncWindow(handle);
        return true;
    }

    /** The normal rectangle a just un-maximized window went back to. Read from SDL: the game's own
     * copy is only updated once the window events are processed. */
    private static void readRestoreRectangle(long handle) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer a = stack.mallocInt(1);
            IntBuffer b = stack.mallocInt(1);
            if (SDLVideo.SDL_GetWindowPosition(handle, a, b)) {
                restoreX = a.get(0);
                restoreY = b.get(0);
            }
            if (SDLVideo.SDL_GetWindowSize(handle, a, b)) {
                restoreW = a.get(0);
                restoreH = b.get(0);
            }
        }
    }

    /** Whether the game itself holds the window in fullscreen, exclusive or its own borderless one. */
    private static boolean fullscreen(Window window) {
        return Minecraft.getInstance().options.fullscreen().get() || window.isExclusiveFullscreen();
    }
}
