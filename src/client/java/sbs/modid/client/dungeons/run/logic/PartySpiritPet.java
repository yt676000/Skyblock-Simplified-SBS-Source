/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.dungeons.run.logic;

import net.minecraft.client.Minecraft;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.licence.privacy.ConsentManager;
import sbs.modid.client.core.licence.privacy.ConsentScope;
import sbs.modid.client.core.player.PlayerProfileApi;
import sbs.modid.client.dungeons.events.ChatPatternRegistry;
import sbs.modid.client.dungeons.run.model.DungeonBlessings;
import sbs.modid.client.dungeons.run.model.DungeonTeamClasses;
import sbs.modid.client.dungeons.run.model.FirstDeath;
import sbs.modid.client.social.playerviewer.logic.PvModel;

import java.util.Locale;

/**
 * Whether the party member who died first in this run owns a legendary Spirit pet, for the score card.
 *
 * <p>Asks through {@link PlayerProfileApi}, the Player Viewer's own route: same consent
 * ({@link ConsentScope#PROFILE_DATA}), same credential, same five-minute cache, no endpoint of its own.
 * At most one player is looked up per run, and only once somebody has died - never the whole party in
 * advance. Without the switch, the consent or an answer, nothing is known and the score card stays with
 * the player's own pet.
 */
public final class PartySpiritPet {

    private static final PartySpiritPet INSTANCE = new PartySpiritPet();

    /** Counts runs, so an answer that arrives after its run ended is dropped. */
    private volatile int run;
    private volatile FirstDeath.Victim victim = FirstDeath.Victim.UNKNOWN;
    private volatile Boolean spirit;
    private boolean decided;

    private PartySpiritPet() {
        ChatPatternRegistry registry = ChatPatternRegistry.getInstance();
        registry.register(DungeonBlessings.RUN_START, (matcher, raw) -> reset(), "party spirit pet: run start");
        registry.register(FirstDeath.line(), (matcher, raw) -> onDeath(matcher.group(1)),
                "party spirit pet: death");
    }

    public static PartySpiritPet getInstance() {
        return INSTANCE;
    }

    /** Whether the first death counts one point, given the player's own pet. Read once per frame. */
    public boolean reduced(boolean ownSpirit) {
        return spirit != null && enabled() ? FirstDeath.reduced(victim, ownSpirit, spirit) : ownSpirit;
    }

    /** World change: the death belongs to the run that was left. */
    public void onWorldChange() {
        reset();
    }

    private static boolean enabled() {
        return ConfigManager.getInstance().get().dungeons.spiritPetParty
                && ConsentManager.isGranted(ConsentScope.PROFILE_DATA);
    }

    private void reset() {
        run++;
        victim = FirstDeath.Victim.UNKNOWN;
        spirit = null;
        decided = false;
    }

    private void onDeath(String name) {
        Minecraft minecraft = Minecraft.getInstance();
        DungeonStateManager state = DungeonStateManager.getInstance();
        if (decided || !state.inDungeon() || minecraft.player == null) {
            return;
        }
        decided = true;
        // The tab still says 0 when the first death is written. Anything else - a run joined midway, a
        // counter not read yet - means an earlier death may have been missed.
        if (state.deaths() != 0) {
            return;
        }
        if (FirstDeath.isSelf(name, minecraft.player.getGameProfile().name())) {
            victim = FirstDeath.Victim.SELF;
            return;
        }
        if (!DungeonTeamClasses.runRoster().contains(name.toLowerCase(Locale.ROOT))) {
            return;
        }
        victim = FirstDeath.Victim.TEAMMATE;
        var cfg = ConfigManager.getInstance().get().dungeons;
        // Nothing is asked for a card that is not shown or a pet that already counts by hand.
        if (cfg.showScore && !cfg.spiritPetForScore && enabled()) {
            lookUp(name);
        }
    }

    private void lookUp(String name) {
        int asked = run;
        var connection = Minecraft.getInstance().getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(name);
        if (info == null) {
            return;   // the id comes from the tab list; no name lookup at Mojang for this
        }
        PlayerProfileApi api = PlayerProfileApi.getInstance();
        api.profiles(name, info.getProfile().id().toString(), list -> {
            if (list.value() == null || asked != run) {
                return;
            }
            PvModel.ProfileRef played = list.value().profiles().stream()
                    .filter(PvModel.ProfileRef::selected).findFirst().orElse(null);
            if (played == null) {
                return;
            }
            api.profile(list.value().uuid(), played, profile -> {
                Boolean answer = FirstDeath.ownsSpirit(profile.value());
                Minecraft.getInstance().execute(() -> {
                    if (asked == run) {
                        spirit = answer;
                        SkyblockSimplifiedSBS.LOGGER.debug("[SBS][Dungeon] First death's Spirit pet: {}", answer);
                    }
                });
            });
        });
    }
}
