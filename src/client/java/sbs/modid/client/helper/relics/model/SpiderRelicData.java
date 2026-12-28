/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.relics.model;

import net.minecraft.world.phys.Vec3;
import sbs.modid.client.core.data.VersionedDocument;

import java.util.ArrayList;
import java.util.List;

/** The bundled relic list. */
public final class SpiderRelicData implements VersionedDocument {

    public int schemaVersion = 1;
    public int dataVersion;
    public List<SpiderRelic> relics = new ArrayList<>();

    @Override
    public int schemaVersion() {
        return schemaVersion;
    }

    @Override
    public int dataVersion() {
        return dataVersion;
    }

    @Override
    public boolean valid() {
        return relics != null && !relics.isEmpty();
    }

    /** The relic closest to a point within {@code radius} blocks, or {@code null}. Pure. */
    public static SpiderRelic nearest(List<SpiderRelic> relics, Vec3 point, double radius) {
        SpiderRelic best = null;
        double limit = radius * radius;
        for (SpiderRelic relic : relics) {
            double distance = relic.centre().distanceToSqr(point);
            if (distance <= limit) {
                limit = distance;
                best = relic;
            }
        }
        return best;
    }
}
