/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.ui.wizard.pages;

import net.minecraft.resources.Identifier;
import sbs.modid.SkyblockSimplifiedSBS;
import sbs.modid.client.helper.wings.ui.WardrobeScreen;
import sbs.modid.client.ui.wizard.PageElement;
import sbs.modid.client.ui.wizard.WizardMode;
import sbs.modid.client.ui.wizard.WizardPage;

import java.util.List;

/** An invitation to the wardrobe, which nothing else in the mod points at. Last page of the setup. */
public final class WardrobePage implements WizardPage {

    private static final Identifier PICTURE = Identifier.fromNamespaceAndPath(
            SkyblockSimplifiedSBS.MOD_ID, "textures/gui/wardrobe_intro.png");

    @Override
    public String id() {
        return "wardrobe_intro";
    }

    @Override
    public String title() {
        return "New: Wardrobe";
    }

    @Override
    public WizardMode mode() {
        return WizardMode.ONBOARDING;
    }

    @Override
    public String introducedIn() {
        return "1.0.0";
    }

    @Override
    public int order() {
        return 900;
    }

    @Override
    public boolean announced() {
        return true;
    }

    @Override
    public List<PageElement> content() {
        return List.of(
                new PageElement.Image(PICTURE, 240, 80),
                new PageElement.Text("Try on wings, armour, an aura and the SBS cape. Prototypes, free to try "
                        + "for now, and only you see them. Open it any time with /sbs wardrobe."),
                new PageElement.Open("Open Wardrobe", () -> new WardrobeScreen(null)));
    }
}
