/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import sbs.modid.client.combat.diana.model.DianaSince;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The counts the Diana party commands answer from: one profile's all time, or one session.
 *
 * <p>Plain fields, read and written by Gson as the profile's {@code diana_stats.json}. Every map has
 * an accessor that never returns {@code null}, because an older or hand-edited file may lack it.
 *
 * <h2>What is counted where</h2>
 *
 * <ul>
 *   <li>{@link #ledger}: burrows, own spawns, coins, every drop (own and lootshared) and the active
 *       time, under the profit ledger's own rules - so {@code !profit} prices exactly what the
 *       Diana Profit card would.</li>
 *   <li>{@link #mobs}: own spawns per creature key. {@link #mobsLs}: lootshared kills.</li>
 *   <li>{@link #dropsLs}: the part of {@link #ledger}'s item counts that came by lootshare. The own
 *       count is the difference.</li>
 *   <li>{@link #since}: every {@link DianaSince} counter by its constant name.</li>
 * </ul>
 */
public final class DianaStatsData {

    public DianaLootLedger ledger = new DianaLootLedger();
    public Map<String, Long> mobs = new LinkedHashMap<>();
    public Map<String, Long> mobsLs = new LinkedHashMap<>();
    public Map<String, Long> dropsLs = new LinkedHashMap<>();
    public Map<String, Long> shards = new LinkedHashMap<>();
    public Map<String, Long> since = new LinkedHashMap<>();
    /** Price id -> the highest Magic Find an own drop of it came with. */
    public Map<String, Integer> bestMagicFind = new LinkedHashMap<>();
    public long dyes;

    // ------------------------------------------------------------------ events

    public void burrow(long now) {
        ledger().burrow(now);
    }

    /**
     * One of the player's own burrows spawned {@code mob}. Every other "mobs since" counter goes up
     * by one; the creature's own goes to zero, so "mobs since Inquisitor" is 0 right after one.
     */
    public void ownSpawn(String mob, long now) {
        if (mob == null || mob.isEmpty()) {
            return;
        }
        ledger().mob(now);
        mobs().merge(mob, 1L, Long::sum);
        for (DianaSince counter : DianaSince.values()) {
            switch (counter.counts()) {
                case EVERY_MOB -> {
                    if (mob.equals(counter.mob())) {
                        since().put(counter.name(), 0L);
                    } else {
                        bump(counter);
                    }
                }
                case OWN_MOB -> {
                    if (mob.equals(counter.mob())) {
                        bump(counter);
                    }
                }
                case LOOTSHARED_MOB -> {
                }
            }
        }
    }

    /** The player helped kill somebody else's {@code mob} and was paid a share. */
    public void lootsharedKill(String mob) {
        if (mob == null || mob.isEmpty()) {
            return;
        }
        mobsLs().merge(mob, 1L, Long::sum);
        for (DianaSince counter : DianaSince.values()) {
            if (counter.counts() == DianaSince.Counts.LOOTSHARED_MOB && mob.equals(counter.mob())) {
                bump(counter);
            }
        }
    }

    /**
     * One payout. {@code lootshared} only means anything for a creature drop; {@code magicFind} is
     * the line's Magic Find, or a negative number when it carried none.
     */
    public void loot(DianaLoot.Loot loot, boolean lootshared, int magicFind, long now) {
        if (loot == null || loot.count() <= 0) {
            return;
        }
        ledger().loot(loot, now);
        if (loot.source() != DianaLoot.Source.MOB) {
            return;
        }
        if (lootshared) {
            dropsLs().merge(loot.id(), loot.count(), Long::sum);
        } else if (magicFind > 0) {
            bestMagicFind().merge(loot.id(), magicFind, Math::max);
        }
        for (DianaSince counter : DianaSince.values()) {
            if (loot.id().equals(counter.resetItem()) && counter.resetShare().accepts(lootshared)) {
                since().put(counter.name(), 0L);
            }
        }
    }

    public void shards(String name, long count) {
        if (name != null && !name.isEmpty() && count > 0) {
            shards().merge(name, count, Long::sum);
        }
    }

    public void dye() {
        dyes++;
    }

    // ------------------------------------------------------------------ reads

    public long since(DianaSince counter) {
        return since().getOrDefault(counter.name(), 0L);
    }

    public long mobs(String mob) {
        return mobs().getOrDefault(mob, 0L);
    }

    public long mobsLs(String mob) {
        return mobsLs().getOrDefault(mob, 0L);
    }

    /** Every drop of {@code id}, own and lootshared. */
    public long dropsTotal(String id) {
        return ledger().items().getOrDefault(id, 0L);
    }

    public long dropsLs(String id) {
        return dropsLs().getOrDefault(id, 0L);
    }

    /** The drops of {@code id} that were the player's own. */
    public long dropsOwn(String id) {
        return Math.max(0L, dropsTotal(id) - dropsLs(id));
    }

    public long shards(String name) {
        return shards().getOrDefault(name, 0L);
    }

    public int bestMagicFind(String id) {
        return bestMagicFind().getOrDefault(id, 0);
    }

    // ------------------------------------------------------------------ null-safe accessors

    public DianaLootLedger ledger() {
        if (ledger == null) {
            ledger = new DianaLootLedger();
        }
        return ledger;
    }

    private Map<String, Long> mobs() {
        if (mobs == null) {
            mobs = new LinkedHashMap<>();
        }
        return mobs;
    }

    private Map<String, Long> mobsLs() {
        if (mobsLs == null) {
            mobsLs = new LinkedHashMap<>();
        }
        return mobsLs;
    }

    private Map<String, Long> dropsLs() {
        if (dropsLs == null) {
            dropsLs = new LinkedHashMap<>();
        }
        return dropsLs;
    }

    private Map<String, Long> shards() {
        if (shards == null) {
            shards = new LinkedHashMap<>();
        }
        return shards;
    }

    private Map<String, Long> since() {
        if (since == null) {
            since = new LinkedHashMap<>();
        }
        return since;
    }

    private Map<String, Integer> bestMagicFind() {
        if (bestMagicFind == null) {
            bestMagicFind = new LinkedHashMap<>();
        }
        return bestMagicFind;
    }

    private void bump(DianaSince counter) {
        since().merge(counter.name(), 1L, Long::sum);
    }
}
