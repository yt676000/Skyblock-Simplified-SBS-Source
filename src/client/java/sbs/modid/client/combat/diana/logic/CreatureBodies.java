/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.combat.diana.logic;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import sbs.modid.client.combat.diana.model.CreatureBodyStyle;
import sbs.modid.client.combat.diana.model.MythCreature;
import sbs.modid.client.combat.mobhighlight.logic.MobHighlightTracker;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.render.OverlayColor;

/**
 * Which entity is a rare creature's body, and the outline and fill colour it is drawn with.
 *
 * <p>{@link MythMobTracker} finds a creature by its nametag, which is an armour stand floating above
 * the body; the body itself is whatever living entity the Mob Highlighter's {@code mobBelow} finds
 * under that tag (Hypixel's player-model mobs are fake players and count, real players do not). The
 * pairing is kept per tag and only searched again when the body is gone, so the search runs once
 * per creature rather than once per tick.
 *
 * <p>Written by the client tick and read by the render mixins - both on the render thread, so the
 * two maps are swapped without locking: the tick fills the back pair and swaps it in only when it
 * differs, and a frame never sees a half-filled map.
 */
public final class CreatureBodies {

    private static final CreatureBodies INSTANCE = new CreatureBodies();

    /** A body further than this from its tag has walked off with somebody else's tag: search again. */
    private static final double MAX_TAG_DISTANCE = 6.0;

    /** Nametag entity id -> body entity id. */
    private final Int2IntOpenHashMap bodyOfTag = new Int2IntOpenHashMap();

    private Int2IntOpenHashMap outline = new Int2IntOpenHashMap();
    private Int2IntOpenHashMap fill = new Int2IntOpenHashMap();
    private Int2IntOpenHashMap nextOutline = new Int2IntOpenHashMap();
    private Int2IntOpenHashMap nextFill = new Int2IntOpenHashMap();

    private CreatureBodies() {
        bodyOfTag.defaultReturnValue(-1);
    }

    public static CreatureBodies getInstance() {
        return INSTANCE;
    }

    /** The tick is about to report this tick's creatures. */
    void begin() {
        nextOutline.clear();
        nextFill.clear();
    }

    /** One creature seen this tick, by its nametag. */
    void add(SBSConfig.DianaSettings cfg, ClientLevel level, Player player, ArmorStand tag, MythCreature creature) {
        CreatureBodyStyle style = cfg.creatureBodyStyle;
        if (style == null || style == CreatureBodyStyle.OFF) {
            return;
        }
        LivingEntity body = bodyOf(level, tag);
        if (body == null) {
            return;
        }
        int color = 0xFF000000 | colorFor(cfg, creature);
        if (style.fill()) {
            nextFill.put(body.getId(), color);
        }
        // Vanilla's outline is drawn through walls. Given only to a body in plain sight, re-checked
        // every tick, so a creature that walks behind a hill loses it at once.
        if (style.outline() && player.hasLineOfSight(body)) {
            nextOutline.put(body.getId(), color);
        }
    }

    /** This tick's creatures are all reported: publish them, and forget tags that are gone. */
    void end(ClientLevel level) {
        if (!nextOutline.equals(outline)) {
            Int2IntOpenHashMap swap = outline;
            outline = nextOutline;
            nextOutline = swap;
        }
        if (!nextFill.equals(fill)) {
            Int2IntOpenHashMap swap = fill;
            fill = nextFill;
            nextFill = swap;
        }
        if (!bodyOfTag.isEmpty()) {
            bodyOfTag.keySet().removeIf(id -> level.getEntity(id) == null);
        }
    }

    /** Nothing is drawn: off, out of the Hub, or a world change. */
    public void clear() {
        bodyOfTag.clear();
        outline.clear();
        fill.clear();
        nextOutline.clear();
        nextFill.clear();
    }

    /** The outline colour for an entity, or 0 for none. Render thread, once per entity per frame. */
    public int outlineColor(int entityId) {
        return outline.isEmpty() ? 0 : outline.get(entityId);
    }

    /** The fill colour for an entity, or 0 for none. Render thread, once per entity per frame. */
    public int fillColor(int entityId) {
        return fill.isEmpty() ? 0 : fill.get(entityId);
    }

    private LivingEntity bodyOf(ClientLevel level, ArmorStand tag) {
        int known = bodyOfTag.get(tag.getId());
        if (known >= 0) {
            Entity entity = level.getEntity(known);
            if (entity instanceof LivingEntity living && living.isAlive()
                    && living.distanceTo(tag) <= MAX_TAG_DISTANCE) {
                return living;
            }
            bodyOfTag.remove(tag.getId());
        }
        LivingEntity found = MobHighlightTracker.mobBelow(level, tag);
        if (found != null) {
            bodyOfTag.put(tag.getId(), found.getId());
        }
        return found;
    }

    /** The colour the player picked for a creature's body, else the creature's own. RRGGBB. */
    public static int colorFor(SBSConfig.DianaSettings cfg, MythCreature creature) {
        Integer picked = OverlayColor.parseHex(hexFor(cfg, creature));
        return picked != null ? picked : creature.color() & 0xFFFFFF;
    }

    /** The body colour field for one creature. Four flat fields so each is shareable on its own. */
    public static String hexFor(SBSConfig.DianaSettings cfg, MythCreature creature) {
        return switch (creature) {
            case INQUISITOR -> cfg.inquisitorBodyColorHex;
            case KING -> cfg.kingBodyColorHex;
            case SPHINX -> cfg.sphinxBodyColorHex;
            case MANTICORE -> cfg.manticoreBodyColorHex;
        };
    }
}
