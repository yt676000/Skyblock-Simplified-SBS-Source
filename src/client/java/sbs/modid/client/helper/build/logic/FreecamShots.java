/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.build.logic;

import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.location.SkyBlockLocation;
import sbs.modid.client.helper.build.model.CameraShot;

import java.util.Locale;
import java.util.Map;

/**
 * {@code /sbs freecam save | tp | list | delete}: named camera placements for matching takes. Only the
 * freecam camera moves; the player stays put and nothing is sent.
 */
public final class FreecamShots {

    private FreecamShots() {
    }

    private static Map<String, CameraShot> shots() {
        return ConfigManager.getInstance().get().cinematicCamera.shots;
    }

    /** Runs what follows {@code /sbs freecam}; {@code false} when it is not one of these. */
    public static boolean run(String arguments) {
        String[] parts = arguments.trim().split("\\s+", 2);
        String rest = parts.length > 1 ? parts[1] : "";
        switch (parts[0].toLowerCase(Locale.ROOT)) {
            case "save" -> save(CameraShot.name(rest));
            case "tp" -> teleport(rest);
            case "list" -> list();
            case "delete" -> delete(CameraShot.name(rest));
            default -> {
                return false;
            }
        }
        return true;
    }

    private static void save(String name) {
        if (!Freecam.active()) {
            BuildChat.warn("Start freecam first - this saves where the camera is");
            return;
        }
        CameraShot shot = Freecam.shot(SkyBlockLocation.island());
        shots().put(name, shot);
        ConfigManager.getInstance().save();
        BuildChat.info("Camera position \"" + name + "\" saved: " + shot.coordinates());
        BuildChat.hint("/sbs freecam tp " + name + " puts the camera back exactly there");
    }

    private static void teleport(String typed) {
        CameraShot shot = CameraShot.parse(typed, Freecam.viewYaw(), Freecam.viewPitch());
        if (shot == null) {
            String name = CameraShot.name(typed);
            shot = shots().get(name);
            if (shot == null) {
                BuildChat.warn("No camera position \"" + name + "\"");
                BuildChat.hint("/sbs freecam save [name], or /sbs freecam tp <x> <y> <z> [yaw pitch]");
                return;
            }
            if (!shot.fits(SkyBlockLocation.island())) {
                BuildChat.warn("\"" + name + "\" was saved on another island: " + shot.island);
                return;
            }
        }
        Freecam.place(shot);
    }

    private static void list() {
        if (shots().isEmpty()) {
            BuildChat.info("No camera positions saved - /sbs freecam save [name]");
            return;
        }
        shots().forEach((name, shot) -> BuildChat.info(name + ": " + shot.coordinates()
                + (shot.island == null || shot.island.isEmpty() ? "" : " (" + shot.island + ")")));
    }

    private static void delete(String name) {
        if (shots().remove(name) == null) {
            BuildChat.warn("No camera position \"" + name + "\"");
            return;
        }
        ConfigManager.getInstance().save();
        BuildChat.info("Camera position \"" + name + "\" deleted");
    }
}
