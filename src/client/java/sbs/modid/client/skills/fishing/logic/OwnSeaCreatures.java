/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 SkyBlock Simplified GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.skills.fishing.logic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.combat.diana.logic.MythMobTracker;
import sbs.modid.client.combat.mobhighlight.logic.MobHighlightTracker;
import sbs.modid.client.core.alert.Alerts;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.skills.fishing.model.FishingData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The sea creatures the local player has out right now: what the Sea Creature Cap Warning counts
 * and what the Sea Creature Health Bars draw.
 *
 * <p><b>Ownership</b> comes from the spawn sentence, which Hypixel sends only to the fisher who
 * hooked the creature (see {@link SeaCreatureAnnouncer}). The sentence opens a short binding window;
 * inside it, the first nametag stand carrying that creature's name that <i>appears</i> near where
 * the local bobber last was is bound to it. Stands already there when the sentence arrived are
 * excluded, so a neighbour's creature of the same kind is not adopted. A Double Hook line just
 * before the sentence allows two bindings.
 *
 * <p>A bound creature is dropped when its stand leaves the world (death, despawn, or out of render
 * range) or its nametag reads zero health. Leaving render range therefore under-counts; it never
 * over-counts, which is the safe direction for a cap warning that is a reminder, not a gate.
 *
 * <p>Everything here is world-bound and cleared by {@link #reset} on a world change.
 */
public final class OwnSeaCreatures {

    private static final OwnSeaCreatures INSTANCE = new OwnSeaCreatures();

    /** A chat line with a {@code "<sender>: "} prefix is somebody talking, never server flavour. */
    private static final Pattern PLAYER_CHAT = Pattern.compile("^(?:\\[[^]]*]\\s*)?[A-Za-z0-9_]{1,16}\\s*:\\s");

    /** How long after the spawn sentence a nametag may still be bound to it. */
    private static final long BIND_WINDOW_MS = 3_000L;
    /** How long a Double Hook line stays valid for the next spawn sentence. */
    private static final long DOUBLE_HOOK_MS = 3_000L;
    /** How far from the bobber's last position a new nametag counts as ours (blocks). */
    private static final double BIND_RADIUS = 8.0;
    /** Health refresh and liveness check cadence, in ticks. */
    private static final int REFRESH_TICKS = 5;

    /** One creature of ours: its nametag stand, name, spawn time and last read health. */
    public static final class Creature {
        final int standId;
        public final String name;
        public final long spawnedAt;
        public double health = -1;
        public double maxHealth = -1;

        Creature(int standId, String name, long spawnedAt) {
            this.standId = standId;
            this.name = name;
            this.spawnedAt = spawnedAt;
        }
    }

    /** A spawn sentence still waiting for its nametag. */
    private record Pending(String creature, long at) {
    }

    private final List<Creature> creatures = new ArrayList<>();
    private final List<Pending> pending = new ArrayList<>();
    private final Set<Integer> excludedStands = new HashSet<>();
    private Vec3 lastHookPos;
    private long doubleHookAt;
    private int tickCounter;
    private boolean capWarned;

    private OwnSeaCreatures() {
    }

    public static OwnSeaCreatures getInstance() {
        return INSTANCE;
    }

    private static SBSConfig.FishingSettings cfg() {
        return ConfigManager.getInstance().get().fishing;
    }

    /** Whether either consumer is switched on; nothing is tracked otherwise. */
    public static boolean on() {
        SBSConfig.FishingSettings cfg = cfg();
        return cfg.enabled && (cfg.seaCreatureCapWarning || cfg.seaCreatureHealthBars);
    }

    /** A read-only view of the creatures currently out, oldest first. */
    public List<Creature> creatures() {
        return creatures;
    }

    /** Whether the tick has anything to follow beyond the fishing gate. */
    public boolean needsTick() {
        return !creatures.isEmpty() || !pending.isEmpty();
    }

    // ------------------------------------------------------------------ chat

    /** Called for every colour-stripped chat line. Never modifies the line. */
    public void onChat(String message) {
        if (!on() || message == null || message.isEmpty() || PLAYER_CHAT.matcher(message).find()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (FishingData.isDoubleHook(message)) {
            doubleHookAt = now;
            return;
        }
        String creature = FishingData.seaCreatureFor(message);
        if (creature == null) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            // Stands already near the bobber belong to someone else or are already bound.
            for (ArmorStand stand : standsNearHook(level)) {
                if (!isBound(stand.getId())) {
                    excludedStands.add(stand.getId());
                }
            }
        }
        pending.add(new Pending(creature, now));
        if (now - doubleHookAt <= DOUBLE_HOOK_MS && FishingData.canBeDoubleHooked(creature)) {
            pending.add(new Pending(creature, now));
        }
        doubleHookAt = 0;
    }

    // ------------------------------------------------------------------ tick

    public void onClientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            reset();
            return;
        }
        if (!on()) {
            if (!creatures.isEmpty() || !pending.isEmpty()) {
                reset();
            }
            return;
        }
        FishingHook hook = player.fishing;
        if (hook != null) {
            lastHookPos = hook.position();
        }
        bindPending(level);
        if (++tickCounter % REFRESH_TICKS == 0) {
            refresh(level);
            checkCap();
        }
    }

    private void bindPending(ClientLevel level) {
        if (pending.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        pending.removeIf(p -> now - p.at() > BIND_WINDOW_MS);
        if (pending.isEmpty()) {
            return;
        }
        for (ArmorStand stand : standsNearHook(level)) {
            int id = stand.getId();
            if (excludedStands.contains(id) || isBound(id)) {
                continue;
            }
            String name = nameOf(stand);
            if (name == null) {
                continue;
            }
            String canonical = FishingData.canonicalSeaCreature(name);
            for (Iterator<Pending> it = pending.iterator(); it.hasNext(); ) {
                Pending p = it.next();
                if (p.creature().equalsIgnoreCase(canonical == null ? name : canonical)) {
                    Creature c = new Creature(id, p.creature(), p.at());
                    readHealth(stand, c);
                    creatures.add(c);
                    it.remove();
                    break;
                }
            }
            if (pending.isEmpty()) {
                return;
            }
        }
    }

    private void refresh(ClientLevel level) {
        for (Iterator<Creature> it = creatures.iterator(); it.hasNext(); ) {
            Creature c = it.next();
            Entity entity = level.getEntity(c.standId);
            if (!(entity instanceof ArmorStand stand) || entity.isRemoved()) {
                it.remove();
                continue;
            }
            readHealth(stand, c);
            if (c.maxHealth > 0 && c.health <= 0) {
                it.remove();
            }
        }
        if (excludedStands.size() > 256) {
            excludedStands.clear();
        }
    }

    /** Fires the cap alert once on reaching the cap; re-arms once the count drops below it. */
    private void checkCap() {
        SBSConfig.FishingSettings cfg = cfg();
        int cap = Math.max(1, cfg.seaCreatureCap);
        int count = creatures.size();
        if (count >= cap) {
            if (!capWarned && cfg.seaCreatureCapWarning) {
                capWarned = true;
                SkyblockSimplifiedSBS.LOGGER.info("[SBS][Fishing] sea creature cap reached: {}/{}", count, cap);
                Alerts.send(Alerts.Alert.of("Sea Creature Cap",
                                count + "/" + cap + " sea creatures out - kill some before casting again."),
                        cfg.seaCreatureCapChannels);
            }
        } else {
            capWarned = false;
        }
    }

    // ------------------------------------------------------------------ helpers

    private boolean isBound(int standId) {
        for (Creature c : creatures) {
            if (c.standId == standId) {
                return true;
            }
        }
        return false;
    }

    private List<ArmorStand> standsNearHook(ClientLevel level) {
        Vec3 at = lastHookPos;
        if (at == null) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return List.of();
            }
            at = player.position();
        }
        AABB box = new AABB(at, at).inflate(BIND_RADIUS, BIND_RADIUS + 2.0, BIND_RADIUS);
        return level.getEntitiesOfClass(ArmorStand.class, box, ArmorStand::hasCustomName);
    }

    private static String nameOf(ArmorStand stand) {
        Component custom = stand.getCustomName();
        String name = MobHighlightTracker.mobNameInNametag(custom == null ? null : custom.getString());
        return name == null || name.isEmpty() || name.contains("!!!") ? null : name.trim();
    }

    private static void readHealth(ArmorStand stand, Creature c) {
        Component custom = stand.getCustomName();
        if (custom == null) {
            return;
        }
        double[] hp = MythMobTracker.parseHealth(custom.getString());
        if (hp != null) {
            c.health = hp[0];
            c.maxHealth = hp[1];
        }
    }

    /** "1:05" - time since the creature spawned. */
    public static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** Clears everything world-bound. */
    public void reset() {
        creatures.clear();
        pending.clear();
        excludedStands.clear();
        lastHookPos = null;
        doubleHookAt = 0;
        capWarned = false;
    }

    public void onWorldChange() {
        reset();
    }
}
