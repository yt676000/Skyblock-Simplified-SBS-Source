/*
 * SPDX-License-Identifier: GPL-3.0-or-later WITH additional permission
 * Copyright (c) 2026 CodeCreative GbR
 *
 * This file is part of SkyBlock Simplified. See the LICENSE file in the
 * project root for license terms and the Minecraft linking exception.
 */

package sbs.modid.client.helper.wings.ui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import sbs.modid.client.core.config.ConfigManager;
import sbs.modid.client.core.config.SBSConfig;
import sbs.modid.client.core.render.OverlayColor;
import sbs.modid.client.helper.cape.CapeModule;
import sbs.modid.client.helper.wings.WingTrial;
import sbs.modid.client.helper.wings.CyberWings;
import sbs.modid.client.helper.wings.ArmorKind;
import sbs.modid.client.helper.wings.ArmorSettings;
import sbs.modid.client.helper.wings.AuraSettings;
import sbs.modid.client.helper.wings.AuraShape;
import sbs.modid.client.helper.wings.PaletteSettings;
import sbs.modid.client.helper.wings.FootprintKind;
import sbs.modid.client.helper.wings.FootprintSettings;
import sbs.modid.client.helper.wings.TrailKind;
import sbs.modid.client.helper.wings.TrailSettings;
import sbs.modid.client.helper.wings.WardrobePictures;
import sbs.modid.client.helper.wings.WingPalette;
import sbs.modid.client.helper.wings.WingSettings;
import sbs.modid.client.helper.wings.WingStyle;
import sbs.modid.client.helper.wings.WornKind;
import sbs.modid.client.helper.wings.WornSettings;
import sbs.modid.client.ui.component.SciFiButton;
import sbs.modid.client.ui.component.SciFiRangeSlider;
import sbs.modid.client.ui.component.SciFiSegmentedSwitch;
import sbs.modid.client.ui.component.SciFiTabButton;
import sbs.modid.client.ui.component.SciFiToggleButton;
import sbs.modid.client.ui.render.DevNotice;
import sbs.modid.client.ui.render.RowText;
import sbs.modid.client.ui.render.SciFiRender;
import sbs.modid.client.ui.theme.ThemeColorPickerScreen;
import sbs.modid.client.ui.settings.SettingRow;
import sbs.modid.client.ui.settings.SettingRowList;
import sbs.modid.client.ui.theme.SBSTheme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * {@code /sbs wardrobe}: pick what your player wears on the back, see it on a turnable model, and set
 * it up while watching.
 *
 * <p><b>Layout.</b> On the left the kinds of things, each with a switch of its own, because all can be worn at once. In
 * the middle a picture of everything the chosen kind offers; a click puts it on. On the right the model, and the
 * settings of what is worn below it. Every size comes from the window. Where the switches do not fit beside their
 * names, each kind's settings start with its switch instead. Where not even the three columns fit (1280x720 on GUI
 * scale 4 is 320x180), pictures and settings take turns beside the model.
 *
 * <p>Settings are saved as they change, so there is nothing to confirm on the way out.
 */
public final class WardrobeScreen extends Screen {

    private static final int PREFERRED_W = 860;
    private static final int PREFERRED_H = 480;
    private static final int GAP = 6;
    /** What the three columns need; with less, pictures and settings take turns. */
    private static final int COLUMNS_CONTENT = 400;
    private static final int COLUMNS_HEIGHT = 150;
    /** The pictures get at least this much before anything beside them is made comfortable. */
    private static final int GRID_MIN_W = 180;
    /** An ON/OFF switch without a name. */
    private static final int SWITCH_W = 42;
    private static final int TAB_PADDING = 14;
    private static final int RIGHT_MAX_W = 270;
    /** Share of the right column's height the model gets. */
    private static final float MODEL_SHARE = 0.45f;
    private static final String TURN_LABEL = "Turn around";
    private static final List<String> PANES = List.of("Items", "Settings");

    /** The kinds of things. */
    private enum Tab {
        WINGS("Wings"), CAPE("SBS Cape"), AURA("Aura"), TRAIL("Light Trail"), FOOTPRINTS("Footprints"),
        ARMOR("Armour"), BACK("Back"), TAIL("Tail"), HEAD("Head");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    /** Stays as it was until the game is closed. */
    private static Tab tab = Tab.WINGS;
    /** Which of the {@link #PANES} is open where only one fits. */
    private static boolean settingsOpen;

    private static final List<String> MOTIONS = motionLabels();

    private final Screen parent;
    private final WardrobePreview preview = new WardrobePreview();
    private final SettingRowList.WidgetSink widgets = new SettingRowList.WidgetSink() {
        @Override
        public void add(AbstractWidget widget) {
            addRenderableWidget(widget);
        }

        @Override
        public void remove(AbstractWidget widget) {
            removeWidget(widget);
        }
    };
    private final SettingRowList rowList = new SettingRowList(widgets);
    private final WardrobeGrid grid = new WardrobeGrid(widgets, WardrobeScreen::wears, this::wear);

    private static final String PROTOTYPE_BADGE = "PROTOTYPE";
    /** Always shown: says that the cosmetics are a work in progress, and asks for feedback. */
    private static final Component PROTOTYPE_NOTE = Component.literal(DevNotice.WARNING
            + "Work in progress: cosmetics may change or be removed. "
            + "Help us shape the wardrobe and leave a comment on CurseForge!");
    private List<FormattedCharSequence> prototypeNote = List.of();

    private boolean turning;
    /** There is room for a switch beside every name. */
    private boolean switches;
    /** Pictures and settings take turns. */
    private boolean compact;
    /** The reset button has been pressed once; the second press resets. */
    private boolean pendingReset;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int innerX;
    private int contentW;
    private int dividerY;
    private int previewX;
    private int previewY;
    private int previewW;
    private int previewH;

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Wardrobe"));
        this.parent = parent;
    }

    private static List<String> motionLabels() {
        List<String> labels = new ArrayList<>();
        for (WardrobePreview.Motion motion : WardrobePreview.Motion.values()) {
            labels.add(motion.label());
        }
        return List.copyOf(labels);
    }

    private static SBSConfig.WardrobeSettings cfg() {
        return ConfigManager.getInstance().get().wardrobe;
    }

    private static WingSettings wings() {
        return cfg().wings;
    }

    private static AuraSettings aura() {
        return cfg().aura;
    }

    private static FootprintSettings footprints() {
        return cfg().footprints;
    }

    private static TrailSettings trail() {
        return cfg().trail;
    }

    private static WornSettings piece(WornKind.Slot slot) {
        return switch (slot) {
            case BACK -> cfg().back;
            case TAIL -> cfg().tail;
            case HEAD -> cfg().head;
        };
    }

    private static ArmorSettings armor() {
        return cfg().armor;
    }

    private static void save() {
        ConfigManager.getInstance().save();
    }

    @Override
    protected void init() {
        int margin = Math.min(SBSTheme.SCREEN_MARGIN, Math.max(4, Math.min(this.width, this.height) / 24));
        panelW = Math.min(Math.max(1, this.width - margin * 2), PREFERRED_W);
        panelH = Math.min(Math.max(1, this.height - margin * 2), PREFERRED_H);
        panelX = (this.width - panelW) / 2;
        panelY = (this.height - panelH) / 2;
        int pad = Math.min(SBSTheme.PANEL_PADDING, Math.max(4, panelW / 30));
        innerX = panelX + pad;
        contentW = Math.max(1, panelW - pad * 2);
        dividerY = panelY + Math.min(SBSTheme.HEADER_HEIGHT, this.font.lineHeight + 10);

        // Backdrop first: registered after the widgets it would be a lid, not a background.
        addRenderableOnly(new PanelRenderable());

        prototypeNote = this.font.split(PROTOTYPE_NOTE, contentW);
        int top = dividerY + GAP + prototypeNote.size() * (this.font.lineHeight + 1) + GAP / 2;
        int bottom = panelY + panelH - pad;
        int rowH = SBSTheme.SEARCH_HEIGHT;
        int tabW = 0;
        for (Tab each : Tab.values()) {
            tabW = Math.max(tabW, this.font.width(each.label) + TAB_PADDING);
        }
        int motionW = SciFiSegmentedSwitch.widthFor(MOTIONS);
        compact = contentW < COLUMNS_CONTENT || bottom - top < COLUMNS_HEIGHT;
        int rightW = Math.clamp(contentW / 3, motionW, Math.max(motionW, RIGHT_MAX_W));
        switches = !compact && contentW - tabW - SWITCH_W - rightW - 2 * GAP >= GRID_MIN_W;
        addTabs(top, bottom, tabW);

        int left = innerX + tabW + (switches ? SWITCH_W : 0) + GAP;
        int free = Math.max(1, innerX + contentW - left);
        if (compact) {
            initCompact(left, top, free, bottom, rowH);
        } else {
            int rightX = innerX + contentW - rightW;
            grid.setBounds(left, top, Math.max(1, rightX - GAP - left), bottom);
            int modelH = Math.max(1, Math.round((bottom - top - rowH - 2 * GAP) * MODEL_SHARE));
            placeModel(rightX, top, rightW, modelH);
            int motionY = top + modelH + GAP;
            addMotionRow(rightX, motionY, rightW, rowH);
            rowList.setBounds(rightX, motionY + rowH + GAP, rightW, Math.max(motionY + rowH + GAP + 1, bottom));
        }
        rowList.setRightGutter(0);   // no favourite stars on this screen
        showItems();
        rebuildRows();
    }

    /** The model on the right, on its left the pictures or the settings, below both what the model does. */
    private void initCompact(int left, int top, int free, int bottom, int rowH) {
        int paneW = Math.max(1, Math.max(SciFiSegmentedSwitch.widthFor(PANES), free * 11 / 20));
        int motionY = bottom - rowH;
        addRenderableWidget(new SciFiSegmentedSwitch(left, top, paneW, rowH, PANES, () -> settingsOpen ? 1 : 0, index -> {
            settingsOpen = index == 1;
            showItems();
            rebuildRows();
        }));
        int paneTop = top + rowH + GAP;
        int paneBottom = Math.max(paneTop + 1, motionY - GAP);
        grid.setBounds(left, paneTop, paneW, paneBottom);
        rowList.setBounds(left, paneTop, paneW, paneBottom);
        placeModel(left + paneW + GAP, top, Math.max(1, free - paneW - GAP), Math.max(1, paneBottom - top));
        addMotionRow(left, motionY, free, rowH);
    }

    private void placeModel(int x, int y, int w, int h) {
        previewX = x;
        previewY = y;
        previewW = w;
        previewH = h;
    }

    /** What the model does, and the button that turns it: beside that where it fits, else in the model's corner. */
    private void addMotionRow(int x, int y, int w, int h) {
        int motionW = SciFiSegmentedSwitch.widthFor(MOTIONS);
        int turnW = this.font.width(TURN_LABEL) + 12;
        boolean fits = motionW + GAP + turnW <= w;
        addRenderableWidget(new SciFiSegmentedSwitch(x, y, fits ? motionW : Math.min(w, RIGHT_MAX_W), h, MOTIONS,
                () -> preview.motion().ordinal(),
                index -> preview.setMotion(WardrobePreview.Motion.values()[index])));
        int cornerW = Math.min(turnW, previewW - 4);
        addRenderableWidget(new SciFiButton(fits ? x + w - turnW : previewX + previewW - cornerW - 2, fits ? y : previewY + 2,
                fits ? turnW : cornerW, fits ? h : h - 4,
                Component.literal(RowText.fit(this.font, TURN_LABEL, (fits ? turnW : cornerW) - 4)), preview::turnAround));
    }

    // ------------------------------------------------------------------ what is worn

    /** The names on the left, one below the other, each with its switch where there is room. */
    private void addTabs(int top, int bottom, int tabW) {
        int step = Math.min(SBSTheme.ENTRY_HEIGHT + SBSTheme.ENTRY_SPACING,
                (bottom - top + SBSTheme.ENTRY_SPACING) / Tab.values().length);
        int h = Math.max(1, Math.min(SBSTheme.ENTRY_HEIGHT, step - 2));
        for (Tab each : Tab.values()) {
            int y = top + each.ordinal() * step;
            addRenderableWidget(new SciFiTabButton(innerX, y, tabW, h, Component.literal(each.label),
                    () -> tab == each, () -> show(each)));
            if (switches) {
                // Too narrow to draw its name, which is right beside it, but it is still read out.
                addRenderableWidget(new SciFiToggleButton(innerX + tabW, y, SWITCH_W, h, Component.literal(each.label),
                        () -> worn(each), () -> toggleWorn(each)));
            }
        }
    }

    private static boolean worn(Tab which) {
        return switch (which) {
            case WINGS -> wings().enabled;
            case CAPE -> cfg().sbsCape;
            case AURA -> aura().enabled;
            case TRAIL -> trail().enabled;
            case FOOTPRINTS -> footprints().enabled;
            case ARMOR -> armor().enabled;
            case BACK -> cfg().back.enabled;
            case TAIL -> cfg().tail.enabled;
            case HEAD -> cfg().head.enabled;
        };
    }

    /** What is put on opens its page, since setting it up is the likely next step. */
    private void toggleWorn(Tab which) {
        boolean on = !worn(which);
        setWorn(which, on);
        save();
        if (on) {
            show(which);
        } else {
            rebuildRows();
        }
    }

    private static void setWorn(Tab which, boolean on) {
        switch (which) {
            case WINGS -> wings().enabled = on;
            case CAPE -> cfg().sbsCape = on;
            case AURA -> aura().enabled = on;
            case TRAIL -> trail().enabled = on;
            case FOOTPRINTS -> footprints().enabled = on;
            case ARMOR -> armor().enabled = on;
            case BACK -> cfg().back.enabled = on;
            case TAIL -> cfg().tail.enabled = on;
            case HEAD -> cfg().head.enabled = on;
        }
    }

    private void show(Tab which) {
        if (tab != which) {
            tab = which;
            if ((which == Tab.TRAIL || which == Tab.FOOTPRINTS) && preview.motion() == WardrobePreview.Motion.IDLE) {
                preview.setMotion(WardrobePreview.Motion.WALK);   // standing still leaves no light
            }
            pendingReset = false;
            rowList.setScroll(0);
            showItems();
        }
        rebuildRows();
    }

    // ------------------------------------------------------------------ pictures

    private void showItems() {
        if (compact && settingsOpen) {
            grid.clear();
        } else {
            grid.show(items(tab), chosen(tab));
        }
    }

    private static List<WardrobeGrid.Item> items(Tab which) {
        return switch (which) {
            case WINGS -> tiles(WingStyle.values(), WingStyle::label, WardrobeScreen::about);
            case CAPE -> List.of(new WardrobeGrid.Item(WardrobePictures.Single.SBS_CAPE, "SBS Cape", null));
            case AURA -> tiles(AuraShape.values(), AuraShape::label, shape -> null);
            case TRAIL -> tiles(TrailKind.values(), TrailKind::label, TrailKind::description);
            case FOOTPRINTS -> tiles(FootprintKind.values(), FootprintKind::label, FootprintKind::description);
            case ARMOR -> tiles(ArmorKind.values(), ArmorKind::label, kind -> switch (kind) {
                case AURORA -> "Glowing plates. It has no helmet.";
                case DRAGON -> "Black and red scales with a horned helmet and a tail.";
                case MECHA -> "Dark metal with gears and glowing panels. Goes with the Mecha wings.";
                case MECHA_BLADES -> "Light steel shaped like blades, with thin lines of light.";
            });
            case BACK -> tiles(WornKind.of(WornKind.Slot.BACK), WornKind::label, kind -> null);
            case TAIL -> tiles(WornKind.of(WornKind.Slot.TAIL), WornKind::label, kind -> null);
            case HEAD -> tiles(WornKind.of(WornKind.Slot.HEAD), WornKind::label, kind -> null);
        };
    }

    private static String about(WingStyle style) {
        return switch (style) {
            case CYBER -> "Glowing blades in any colour.";
            case BLAZE -> "Dark feathers with blue flames and chains.";
            case FROST -> "Ice feathers that lose snowflakes.";
            case AURORA -> "Finely painted feathers with thorns and crystals.";
            case DRAGON -> "Black scales, and skin that stretches and folds.";
            case VANILLA_DRAGON -> "The wings of Minecraft's own Ender Dragon.";
            default -> null;
        };
    }

    private static <E extends Enum<E>> List<WardrobeGrid.Item> tiles(E[] values, Function<E, String> label,
                                                                     Function<E, String> about) {
        return Arrays.stream(values).map(value -> new WardrobeGrid.Item(value, label.apply(value), about.apply(value)))
                .toList();
    }

    /** What the kind is set to, worn or not. */
    private static Enum<?> chosen(Tab which) {
        return switch (which) {
            case WINGS -> wings().style();
            case CAPE -> WardrobePictures.Single.SBS_CAPE;
            case AURA -> aura().shape();
            case TRAIL -> trail().kind();
            case FOOTPRINTS -> footprints().kind();
            case ARMOR -> armor().kind();
            case BACK -> cfg().back.kind(WornKind.Slot.BACK);
            case TAIL -> cfg().tail.kind(WornKind.Slot.TAIL);
            case HEAD -> cfg().head.kind(WornKind.Slot.HEAD);
        };
    }

    /** Only for what is on the open page. */
    private static boolean wears(Enum<?> item) {
        return worn(tab) && chosen(tab) == item;
    }

    private void wear(Enum<?> item) {
        switch (item) {
            case WingStyle style -> wings().style = style;
            case AuraShape shape -> aura().shape = shape;
            case TrailKind kind -> trail().kind = kind;
            case FootprintKind kind -> footprints().kind = kind;
            case ArmorKind kind -> armor().kind = kind;
            case WornKind kind -> piece(kind.slot()).kind = kind;
            default -> {
                // The cape has only one design.
            }
        }
        setWorn(tab, true);
        pendingReset = false;
        save();
        rebuildRows();   // everything has its own options
    }

    // ------------------------------------------------------------------ rows

    private void rebuildRows() {
        if (compact && !settingsOpen) {
            rowList.rebuild(List.of());
            return;
        }
        List<SettingRow> rows = new ArrayList<>();
        if (!switches) {
            rows.add(SettingRow.toggle("Worn", () -> worn(tab), () -> toggleWorn(tab))
                    .describe("Puts it on or takes it off. Only you see it."));
        }
        if (tab == Tab.CAPE) {
            rows.add(CapeModule.hideRow());
        } else if (!worn(tab)) {
            rows.add(SettingRow.label("Pick one to set it up."));
        } else {
            rows.addAll(switch (tab) {
                case WINGS -> wingRows();
                case AURA -> auraRows();
                case TRAIL -> trailRows();
                case FOOTPRINTS -> footprintRows();
                case ARMOR -> armorRows();
                case BACK -> pieceRows(WornKind.Slot.BACK);
                case TAIL -> pieceRows(WornKind.Slot.TAIL);
                case HEAD -> pieceRows(WornKind.Slot.HEAD);
                case CAPE -> List.<SettingRow>of();
            });
        }
        rowList.rebuild(rows);
    }

    private List<SettingRow> wingRows() {
        List<SettingRow> rows = new ArrayList<>();
        if (wings().style() == WingStyle.CYBER) {
            addCyberRows(rows);
        } else {
            rows.add(SettingRow.toggle("Original colours", () -> wings().originalColors, () -> {
                wings().originalColors = !wings().originalColors;
                save();
                rebuildRows();
            }).describe("The colours the wings were painted in. Switch it off to colour them yourself: "
                    + "palettes, your own mix or one static colour. Default: on."));
            if (!wings().originalColors) {
                rows.addAll(paletteRows(wings(), "RGB", 100));
                if (wings().style() == WingStyle.VANILLA_DRAGON) {
                    addBoneRows(rows);
                }
            }
        }
        if (wings().style() == WingStyle.DRAGON) {
            rows.add(SettingRow.segmented("Skin", List.of("Glossy", "Matte"), () -> wings().glossySkin ? 0 : 1, index -> {
                wings().glossySkin = index == 0;
                save();
            }).describe("Glossy: light glides over the skin between the bones as it moves. Matte: no shine. "
                    + "Default: Glossy."));
        }
        if (wings().style().shedsParticles()) {
            rows.add(toggle("Show wing particles", () -> wings().showParticles,
                    () -> wings().showParticles = !wings().showParticles,
                    "Flames, snowflakes or, from the Spellbook, magic letters that come off the wings. Default: on."));
            rows.add(slider("Wing particles", 0, 200, () -> wings().particlePercent,
                    value -> wings().particlePercent = value)
                    .describe("How many of them there are. 0 is none. Default: 100%.")
                    .disabledWhile(() -> !wings().showParticles, "The wing particles are switched off."));
        }
        if (wings().style().glows()) {
            rows.add(slider("Glow", 20, 100, () -> wings().glowPercent, value -> wings().glowPercent = value)
                    .describe("How bright the lit parts are. They glow in the dark either way. Default: 100%."));
        }
        if (wings().style().lightsCore()) {
            addCoreLightRows(rows);
        }
        addSyncRows(rows);
        addMovementRows(rows);
        return rows;
    }

    private void addCyberRows(List<SettingRow> rows) {
        rows.addAll(paletteRows(wings(), "RGB", 100));
        rows.add(toggle("Show the core", () -> wings().showCore, () -> wings().showCore = !wings().showCore,
                "The core on your back with its plate. Off leaves only the blades. Default: on."));
        addCoreColorRows(rows);
    }

    private void addCoreLightRows(List<SettingRow> rows) {
        rows.add(SettingRow.toggle("Separate core light", () -> wings().separateCoreLight, () -> {
            wings().separateCoreLight = !wings().separateCoreLight;
            save();
            rebuildRows();
        }).describe("Gives the light of the piece on your back its own colour and brightness. Off: it shines like the "
                + "wings. Default: off."));
        if (wings().separateCoreLight) {
            addCoreColorRows(rows);
            rows.add(slider("Core glow", 0, 100, () -> wings().coreLightPercent, value -> wings().coreLightPercent = value)
                    .describe("How bright the core is, whatever Glow says. 0 switches its light off. Default: 100%."));
        }
    }

    private void addCoreColorRows(List<SettingRow> rows) {
        rows.add(SettingRow.toggle("Core follows the colours", () -> wings().coreFollowsPalette, () -> {
            wings().coreFollowsPalette = !wings().coreFollowsPalette;
            save();
        }).describe("Lets the core on your back run through the same colours as the blades. Default: off."));
        rows.add(color("Core colour", () -> wings().coreColor, rgb -> wings().coreColor = rgb)
                .describe("The colour of the core while it does not follow the blades. Default: 1A9EFF.")
                .disabledWhile(() -> wings().coreFollowsPalette, "The core follows the colours of the blades."));
    }

    private void addBoneRows(List<SettingRow> rows) {
        rows.add(SettingRow.toggle("Colour bones too", () -> wings().bonesFollowPalette, () -> {
            wings().bonesFollowPalette = !wings().bonesFollowPalette;
            save();
        }).describe("Lets the bones run through the same colours as the skin. Default: off."));
        rows.add(color("Bone colour", () -> wings().boneColor, rgb -> wings().boneColor = rgb)
                .describe("The colour of the bones while they do not follow the skin. Default: 999999.")
                .disabledWhile(() -> wings().bonesFollowPalette, "The bones follow the colours of the skin."));
    }

    private void addMovementRows(List<SettingRow> rows) {
        rows.add(slider("Size", 50, 150, () -> wings().sizePercent, value -> wings().sizePercent = value)
                .describe("Size of the wings. Default: 100%."));
        rows.add(slider("Opacity", 0, 100, () -> wings().opacityPercent, value -> wings().opacityPercent = value)
                .describe("How much of the wings you see, so large ones do not block your view: with their mount, their light "
                        + "and their flames. At 0% they are gone in the world; models in menus never fade below 25%. "
                        + "Default: 100%."));
        rows.add(SettingRow.rangeSlider("Height", -WingSettings.MAX_HEIGHT, WingSettings.MAX_HEIGHT,
                () -> wings().height(), pixels -> {
                    wings().height = pixels;
                    save();
                }, "").describe("Moves the wings up or down your back, in pixels of the player model. Default: 0."));
        rows.add(SettingRow.rangeSlider("Distance to the back", 0, WingSettings.MAX_DISTANCE,
                () -> wings().distance(), pixels -> {
                    wings().distance = pixels;
                    save();
                }, "").describe("Lets the wings stand off your back, in pixels of the player model. At 0 they lie "
                + "against it, or against the cape or armour you wear. Default: 0."));
        rows.add(SettingRow.rangeSlider("Angle to the back", WingSettings.MIN_BACK_ANGLE,
                WingSettings.MAX_BACK_ANGLE, () -> wings().backAngle(), degrees -> {
                    wings().backAngle = degrees;
                    save();
                }, "°").describe("How far the wings point backwards instead of straight to the side. While "
                + "your arms swing most wings lean back further, so the arms stay clear; the Cyber wings only fold "
                + "their metal arms. Default: 25°."));
        rows.add(SettingRow.rangeSlider("Sprint lean back", 0, WingSettings.MAX_SPRINT_FOLD,
                () -> wings().sprintFold(), degrees -> {
                    wings().sprintFold = degrees;
                    save();
                }, "°").describe("How much further the wings lean back while you sprint, on top of the angle to "
                + "the back. Default: 15°.")
                .disabledWhile(() -> !wings().sprintAnimation, "The sprint animation is off."));
        rows.add(slider("Movement speed", 0, 300, () -> wings().speedPercent,
                value -> wings().speedPercent = value)
                .describe("How fast the wings beat. 0 stops the beat, the poses stay. Default: 100%."));
        rows.add(slider("Movement strength", 0, 200, () -> wings().strengthPercent,
                value -> wings().strengthPercent = value)
                .describe("How far the wings swing with each beat. Default: 100%."));
        rows.add(toggle("Idle animation", () -> wings().idleAnimation,
                () -> wings().idleAnimation = !wings().idleAnimation,
                "A light beat while you stand still. In Hover mode, off holds the wings still while you do. Default: on."));
        rows.add(toggle("Walk animation", () -> wings().walkAnimation,
                () -> wings().walkAnimation = !wings().walkAnimation,
                "The beat gets faster and stronger while you walk. In Hover mode, off holds the wings still while you do. Default: on."));
        rows.add(toggle("Sprint animation", () -> wings().sprintAnimation,
                () -> wings().sprintAnimation = !wings().sprintAnimation,
                "The wings sweep back and beat fast while you sprint. In Hover mode, off holds them still while you do. Default: on."));
        if (wings().style().hasEngine()) {
            rows.add(toggle("Engine straight back in a sprint", () -> wings().engineBackInSprint,
                    () -> wings().engineBackInSprint = !wings().engineBackInSprint,
                    "While you sprint on the ground, the engine and its jet point straight back. In the air, in hover mode and "
                            + "while you walk they stay as they are without it. Off: at most 45°. Default: off."));
        }
        rows.add(toggle("Sneak animation", () -> wings().sneakAnimation,
                () -> wings().sneakAnimation = !wings().sneakAnimation,
                "The wings fold up while you sneak, the lit ones dim, and the Ender Dragon's crystal goes out. Default: on."));
        rows.add(toggle("Jump animation", () -> wings().jumpAnimation,
                () -> wings().jumpAnimation = !wings().jumpAnimation,
                "One strong beat when you jump, spread wings while you fall and a weaker beat to land. Default: on."));
        rows.add(SettingRow.toggle("Test jump", () -> CyberWings.TRIAL.on(WingTrial.Kind.JUMP),
                () -> CyberWings.TRIAL.toggle(WingTrial.Kind.JUMP))
                .describe("The model here jumps until you switch it off. Your own player in the game stays as it is.")
                .disabledWhile(() -> !wings().jumpAnimation, "The jump animation is off."));
        rows.add(SettingRow.toggle("Test flight", () -> CyberWings.TRIAL.on(WingTrial.Kind.FLIGHT),
                () -> CyberWings.TRIAL.toggle(WingTrial.Kind.FLIGHT))
                .describe("The model here takes off and flies until you switch it off. In the game the wings do it when you "
                        + "really fly."));
        rows.add(toggle("Hover mode", () -> wings().hoverMode, () -> wings().hoverMode = !wings().hoverMode,
                "Your own player floats a little above the ground with hanging legs instead of walking, and leans to "
                        + "where it moves. You see it in third person, others do not see it. It is only the picture: you move, jump and are hit as always. "
                        + "Default: off."));
        rows.add(SettingRow.segmented("Flight motion", List.of("Beat", "Row"), () -> wings().rowingFlight ? 1 : 0, index -> {
            wings().rowingFlight = index == 1;
            save();
        }).describe("Beat: the wings go up and down spread. Row: they stand slanted behind your back and row in small "
                + "strokes. Used while you fly, in hover mode and by Test flight. Default: Row."));
        rows.add(slider("Jump and fall speed", WingSettings.MIN_FALL_SPEED, WingSettings.MAX_FALL_SPEED,
                () -> wings().fallSpeed(), value -> wings().fallSpeedPercent = value)
                .describe("How fast the wings beat, spread and settle when you jump, fall and land. Lower is calmer. Default: 40%.")
                .disabledWhile(() -> !wings().jumpAnimation, "The jump animation is off."));
        rows.add(slider("Stop speed", WingSettings.MIN_STOP_SPEED, WingSettings.MAX_STOP_SPEED,
                () -> wings().stopSpeed(), value -> wings().stopSpeedPercent = value)
                .describe("How fast the wings come to rest when you stop sprinting or flying, also right after a jump. "
                        + "Default: 150%."));
        rows.add(SettingRow.button(pendingReset ? "Click again to reset the wings" : "Reset the wings",
                this::reset).describe("Puts every setting of the wings back to its default, your own "
                + "colours included. Asks for a second click first."));
    }

    private List<SettingRow> auraRows() {
        List<SettingRow> rows = new ArrayList<>();
        rows.addAll(paletteRows(aura(), "Sparkle", 0));
        rows.add(slider("Amount", 10, 200, () -> aura().amountPercent, value -> aura().amountPercent = value)
                .describe("How many particles float around you. Default: 100%."));
        rows.add(slider("Particle size", 50, 200, () -> aura().sizePercent, value -> aura().sizePercent = value)
                .describe("Size of the particles. Default: 100%."));
        rows.add(slider("Reach", 60, 200, () -> aura().radiusPercent, value -> aura().radiusPercent = value)
                .describe("How far out they float. 100% fills the 3x3 blocks around you. Default: 100%."));
        rows.add(SettingRow.rangeSlider("Height", -AuraSettings.MAX_HEIGHT, AuraSettings.MAX_HEIGHT,
                () -> aura().height, pixels -> {
                    aura().height = pixels;
                    save();
                }, "").describe("Moves the aura up or down, in pixels of the player model; 16 is about a block. "
                + "Default: 0."));
        rows.add(toggle("Circle the other way", () -> aura().circleReversed,
                () -> aura().circleReversed = !aura().circleReversed,
                "Turns round the direction in which the particles circle you. Default: off."));
        rows.add(slider("Speed", 0, 300, () -> aura().speedPercent, value -> aura().speedPercent = value)
                .describe("How fast they circle and rise. 0 lets them hang in the air. Default: 100%."));
        rows.add(SettingRow.button("Reset the aura", () -> {
            AuraSettings fresh = new AuraSettings();
            fresh.enabled = true;
            cfg().aura = fresh;
            save();
            rebuildRows();
        }).describe("Puts every setting of the aura back to its default, your own colours included."));
        return rows;
    }

    private List<SettingRow> trailRows() {
        List<SettingRow> rows = new ArrayList<>(paletteRows(trail(), "RGB", 100));
        addSyncRows(rows);
        rows.add(SettingRow.rangeSlider("Stays for", TrailSettings.MIN_SECONDS, TrailSettings.MAX_SECONDS,
                () -> trail().seconds(), seconds -> {
                    trail().seconds = seconds;
                    save();
                }, " s").describe("How long the light stays where you were. It fades out over that time. Default: 3 s."));
        rows.add(slider("Width", 30, 300, () -> trail().widthPercent, value -> trail().widthPercent = value)
                .describe("How broad each strip of light is. Default: 100%."));
        if (trail().kind() != TrailKind.BAND) {
            rows.add(slider("Spread", 0, 500, () -> trail().spreadPercent, value -> trail().spreadPercent = value)
                    .describe("How far apart they are. Twin lines reach the tips of most wings at about 400%. Default: 100%."));
        }
        rows.add(SettingRow.rangeSlider("Height", -TrailSettings.MAX_HEIGHT, TrailSettings.MAX_HEIGHT,
                () -> trail().height(), pixels -> {
                    trail().height = pixels;
                    save();
                }, "").describe("Moves the light up or down, in pixels of the player model; 16 is about a block. "
                + "Default: 0."));
        rows.add(slider("Brightness", 10, 100, () -> trail().brightnessPercent, value -> trail().brightnessPercent = value)
                .describe("Lower lets you see more through it. Default: 100%."));
        rows.add(toggle("Show in first person", () -> trail().firstPerson, () -> trail().firstPerson = !trail().firstPerson,
                "You also see the light when you look back in first person. Off shows it in third person only. Default: on."));
        rows.add(SettingRow.button("Reset the light trail", () -> {
            TrailSettings fresh = new TrailSettings();
            fresh.enabled = true;
            fresh.kind = trail().kind();
            cfg().trail = fresh;
            save();
            rebuildRows();
        }).describe("Puts every setting of the light trail back to its default, your own colours included."));
        return rows;
    }

    private List<SettingRow> footprintRows() {
        List<SettingRow> rows = new ArrayList<>();
        rows.add(SettingRow.toggle("Original colours", () -> footprints().originalColors, () -> {
            footprints().originalColors = !footprints().originalColors;
            save();
            rebuildRows();
        }).describe("Orange flames, blue ice, pink blossoms. Switch it off to colour them yourself: "
                + "palettes, your own mix or one static colour. Default: on."));
        if (!footprints().originalColors) {
            rows.addAll(paletteRows(footprints(), "RGB", 100));
            addSyncRows(rows);
        }
        rows.add(slider("Stays for", FootprintSettings.MIN_DURATION, FootprintSettings.MAX_DURATION,
                () -> footprints().durationPercent, value -> footprints().durationPercent = value)
                .describe("How long a print lasts. 100% is 1.6 s for flames, 2.2 s for ice and 2.4 s for blossoms. "
                        + "At most nine lie there at once. Default: 100%."));
        rows.add(slider("Opacity", 10, 100, () -> footprints().opacityPercent, value -> footprints().opacityPercent = value)
                .describe("Lower lets you see more of the ground through them. Default: 100%."));
        rows.add(toggle("Show in first person", () -> footprints().firstPerson,
                () -> footprints().firstPerson = !footprints().firstPerson,
                "You also see them when you look down or back in first person. Off shows them in third person only. "
                        + "Default: on."));
        rows.add(toggle("Hide in dungeons", () -> footprints().hideInDungeons,
                () -> footprints().hideInDungeons = !footprints().hideInDungeons,
                "No prints in the Catacombs and in Kuudra's Hollow, so that nothing lies over what you have to step out of. "
                        + "Default: on."));
        rows.add(SettingRow.button("Reset the footprints", () -> {
            FootprintSettings fresh = new FootprintSettings();
            fresh.enabled = true;
            fresh.kind = footprints().kind();
            cfg().footprints = fresh;
            save();
            rebuildRows();
        }).describe("Puts every setting of the footprints back to its default, your own colours included."));
        return rows;
    }

    private List<SettingRow> armorRows() {
        List<SettingRow> rows = new ArrayList<>();
        ArmorKind kind = armor().kind();
        if (kind.inPieces()) {
            rows.add(toggle("Helmet", () -> armor().helmet, () -> armor().helmet = !armor().helmet,
                    (kind == ArmorKind.DRAGON ? "The dragon's skull with its horns." : "It covers your face.")
                            + " Off shows the helmet you wear. Default: on."));
            rows.add(toggle("Chestplate", () -> armor().chestplate, () -> armor().chestplate = !armor().chestplate,
                    "With sleeves and shoulder plates. Off shows the chestplate you wear. Default: on."));
            rows.add(toggle("Leggings", () -> armor().leggings, () -> armor().leggings = !armor().leggings,
                    "Off shows the leggings you wear. Default: on."));
            rows.add(toggle("Boots", () -> armor().boots, () -> armor().boots = !armor().boots,
                    "Off shows the boots you wear. Default: on."));
        }
        if (kind == ArmorKind.DRAGON) {
            rows.add(toggle("Armour tail", () -> armor().tail, () -> armor().tail = !armor().tail,
                    "Left out while you wear a tail from the Tail page. Default: on."));
        }
        rows.add(SettingRow.toggle("Original colours", () -> armor().originalColors, () -> {
            armor().originalColors = !armor().originalColors;
            save();
            rebuildRows();
        }).describe("The colours it was painted in. Switch it off to colour it yourself: "
                + "palettes, your own mix or one static colour. Default: on."));
        if (!armor().originalColors) {
            rows.addAll(paletteRows(armor(), "Aurora", 100));
        }
        addSyncRows(rows);
        rows.add(slider("Glow", 20, 100, () -> armor().glowPercent, value -> armor().glowPercent = value)
                .describe("How bright the lit parts are. Default: 100%."));
        if (!kind.inPieces()) {
            rows.add(toggle("Hide worn helmet", () -> armor().hideHelmet,
                () -> armor().hideHelmet = !armor().hideHelmet,
                "This armour has no helmet. On, your head is bare; off, the helmet you wear stays visible. "
                        + "Default: on."));
        }
        rows.add(SettingRow.button("Reset the armour", () -> {
            ArmorSettings fresh = new ArmorSettings();
            fresh.enabled = true;
            fresh.kind = armor().kind();
            cfg().armor = fresh;
            save();
            rebuildRows();
        }).describe("Puts every setting of the armour back to its default, your own colours included."));
        return rows;
    }

    private List<SettingRow> pieceRows(WornKind.Slot slot) {
        List<SettingRow> rows = new ArrayList<>();
        WornSettings piece = piece(slot);
        rows.add(SettingRow.toggle("Original colours", () -> piece.originalColors, () -> {
            piece.originalColors = !piece.originalColors;
            save();
            rebuildRows();
        }).describe("The colours it was designed in. Switch it off to colour it yourself. Default: on."));
        if (!piece.originalColors) {
            rows.addAll(paletteRows(piece, "RGB", 100));
        }
        addSyncRows(rows);
        if (slot != WornKind.Slot.TAIL) {
            rows.add(slider("Glow", 20, 100, () -> piece.glowPercent, value -> piece.glowPercent = value)
                    .describe("How bright the lit parts are. Default: 100%."));
        }
        rows.add(slider("Size", 50, 150, () -> piece.sizePercent, value -> piece.sizePercent = value)
                .describe("Default: 100%."));
        rows.add(SettingRow.rangeSlider("Height", -WornSettings.MAX_HEIGHT, WornSettings.MAX_HEIGHT, piece::height, pixels -> {
            piece.height = pixels;
            save();
        }, "").describe("Moves it up or down, in pixels of the player model. Default: 0."));
        if (slot == WornKind.Slot.BACK) {
            rows.add(SettingRow.rangeSlider("Distance to the back", 0, WornSettings.MAX_DISTANCE, piece::distance, pixels -> {
                piece.distance = pixels;
                save();
            }, "").describe("Lets it stand off your back, in pixels of the player model. Default: 0."));
        }
        rows.add(slider("Movement speed", 0, 300, () -> piece.speedPercent, value -> piece.speedPercent = value)
                .describe("How fast it moves by itself. Default: 100%."));
        rows.add(slider("Movement strength", 0, 200, () -> piece.strengthPercent, value -> piece.strengthPercent = value)
                .describe("How far it swings. Default: 100%."));
        rows.add(SettingRow.button(pendingReset ? "Click again to reset it" : "Reset it", () -> {
            if (pendingReset) {
                WornSettings fresh = new WornSettings();
                fresh.enabled = true;
                fresh.kind = piece.kind;
                switch (slot) {
                    case BACK -> cfg().back = fresh;
                    case TAIL -> cfg().tail = fresh;
                    case HEAD -> cfg().head = fresh;
                }
                save();
            }
            pendingReset = !pendingReset;
            rebuildRows();
        }).describe("Puts every setting of this page back to its default. Asks for a second click first."));
        return rows;
    }

    /** The colour options wings, aura and armour share. */
    private List<SettingRow> paletteRows(PaletteSettings colors, String defaultPalette, int defaultSpeed) {
        List<SettingRow> rows = new ArrayList<>();
        rows.add(SettingRow.enumOptions("Colours", colors::palette, palette -> {
            colors.setPalette(palette);
            save();
            rebuildRows();   // Custom and Static bring their own colour rows
        }, WingPalette::label).describe("Which colours it shows. Custom mixes your own, Static keeps one "
                + "colour that does not move. Default: " + defaultPalette + "."));
        if (colors.palette() == WingPalette.STATIC) {
            rows.add(color("Static colour", colors::staticColor, colors::setStaticColor)
                    .describe("The one colour of everything. Default: 19D3FF."));
        } else if (colors.palette() == WingPalette.CUSTOM) {
            addCustomColorRows(rows, colors);
        }
        if (cfg().syncColors && colors != aura()) {
            return rows;   // the shared speed and direction take their place
        }
        rows.add(slider("Chroma speed", 0, 300, colors::chromaSpeedPercent, colors::setChromaSpeedPercent)
                .describe("How fast the colours run. 0 lets them stand still. Default: " + defaultSpeed + "%.")
                .disabledWhile(() -> colors.palette() == WingPalette.STATIC, "A static colour does not run."));
        rows.add(toggle("Reverse colours", colors::reversed, () -> colors.setReversed(!colors.reversed()),
                "The colours run the other way. Default: off.")
                .disabledWhile(() -> colors.palette() == WingPalette.STATIC, "A static colour does not run."));
        return rows;
    }

    /** One setting for all parts, so it is on the page of each of them. */
    private void addSyncRows(List<SettingRow> rows) {
        rows.add(SettingRow.toggle("Colours in sync", () -> cfg().syncColors, () -> {
            cfg().syncColors = !cfg().syncColors;
            save();
            rebuildRows();
        }).describe("The moving colours of wings, armour, back, tail, head, light trail and footprints run together, at one speed and in one "
                + "direction. Pick the same colours for each part to make them match. The aura keeps its own. "
                + "Default: off."));
        if (cfg().syncColors) {
            rows.add(slider("Shared colour speed", 0, 300, () -> cfg().syncSpeedPercent,
                    value -> cfg().syncSpeedPercent = value)
                    .describe("How fast the colours of all parts run. 0 lets them stand still. Default: 100%."));
            rows.add(toggle("Reverse shared colours", () -> cfg().syncReversed,
                    () -> cfg().syncReversed = !cfg().syncReversed,
                    "The colours of all parts run the other way. Default: off."));
        }
    }

    private void addCustomColorRows(List<SettingRow> rows, PaletteSettings colors) {
        List<Integer> own = ownColors(colors);
        for (int i = 0; i < own.size(); i++) {
            int index = i;
            rows.add(color("Colour " + (i + 1), () -> index < own.size() ? own.get(index) : 0,
                    rgb -> own.set(index, rgb))
                    .describe("Runs into the next colour, and the last one into the first."));
        }
        if (own.size() < WingPalette.MAX_CUSTOM_COLORS) {
            rows.add(SettingRow.button("Add a colour", () -> {
                own.add(own.getLast());
                save();
                rebuildRows();
            }).describe("Adds one more colour to the mix, up to " + WingPalette.MAX_CUSTOM_COLORS + "."));
        }
        if (own.size() > 1) {
            rows.add(SettingRow.button("Remove colour " + own.size(), () -> {
                own.removeLast();
                save();
                rebuildRows();
            }).describe("Takes the last colour out of the mix."));
        }
    }

    /** The player's own colours, repaired if the config file was edited into something unusable. */
    private static List<Integer> ownColors(PaletteSettings colors) {
        List<Integer> own = colors.ownColors();
        if (own == null) {
            own = new ArrayList<>();
            colors.setOwnColors(own);
        }
        own.removeIf(color -> color == null);
        if (own.isEmpty()) {
            own.addAll(new WingSettings().customColors);
        }
        return own;
    }

    private void reset() {
        if (pendingReset) {
            WingSettings fresh = new WingSettings();
            fresh.enabled = wings().enabled;
            fresh.style = wings().style();
            cfg().wings = fresh;
            save();
        }
        pendingReset = !pendingReset;
        rebuildRows();
    }

    private static SettingRow slider(String label, int min, int max, IntSupplier value, IntConsumer setter) {
        return SettingRow.rangeSlider(label, min, max, value, picked -> {
            setter.accept(picked);
            save();
        }, "%");
    }

    private static SettingRow toggle(String label, java.util.function.BooleanSupplier state, Runnable flip,
                                     String description) {
        return SettingRow.toggle(label, state, () -> {
            flip.run();
            save();
        }).describe(description);
    }

    private SettingRow color(String label, IntSupplier rgb, IntConsumer setter) {
        return SettingRow.color(label, () -> OverlayColor.toHex(rgb.getAsInt()), rgb,
                () -> this.minecraft.setScreenAndShow(new ThemeColorPickerScreen(label,
                        OverlayColor.toHex(rgb.getAsInt()), hex -> {
                            Integer picked = OverlayColor.parseHex(hex);
                            if (picked != null) {
                                setter.accept(picked);
                                save();
                            }
                        }, this)));
    }

    // ------------------------------------------------------------------ input

    private boolean overPreview(double mouseX, double mouseY) {
        return mouseX >= previewX && mouseX < previewX + previewW
                && mouseY >= previewY && mouseY < previewY + previewH;
    }

    /** A number being typed into a slider row gets the keys first: Escape drops it, not the screen. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        return SciFiRangeSlider.claimKey(this, event) || super.keyPressed(event) || grid.keyPressed(event.key());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (rowList.mouseClicked(event, doubled) || grid.mouseClicked(event.x(), event.y()) || super.mouseClicked(event, doubled)) {
            return true;
        }
        turning = overPreview(event.x(), event.y());
        return turning;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (turning) {
            preview.drag(dragX, dragY);
            return true;
        }
        return rowList.mouseDragged(event.y()) || grid.mouseDragged(event.y()) || super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        turning = false;
        return rowList.mouseReleased() | grid.mouseReleased() || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (rowList.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || grid.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        if (overPreview(mouseX, mouseY)) {
            preview.zoom(scrollY);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        rowList.syncAvailability();
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        // After super: a rebuild appends its rows behind anything registered in init.
        grid.renderScrollbar(g, mouseX, mouseY);
        rowList.renderScrollbar(g, mouseX, mouseY);
        rowList.renderDropdownOverlay(g, mouseX, mouseY);
        rowList.renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreenAndShow(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ drawing

    private final class PanelRenderable implements Renderable {
        @Override
        public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            var font = WardrobeScreen.this.font;
            g.fill(0, 0, WardrobeScreen.this.width, WardrobeScreen.this.height, SBSTheme.BG_TINT);
            SciFiRender.glow(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER, SBSTheme.PANEL_GLOW, 2);
            SciFiRender.roundedRect(g, panelX, panelY, panelW, panelH, SBSTheme.PANEL_CORNER,
                    SBSTheme.PANEL_BORDER);
            SciFiRender.roundedRectGradient(g, panelX + 1, panelY + 1, panelW - 2, panelH - 2,
                    SBSTheme.PANEL_CORNER - 1, SBSTheme.PANEL_FILL_TOP, SBSTheme.PANEL_FILL_BOTTOM);
            int titleY = panelY + (dividerY - panelY - font.lineHeight) / 2;
            int titleW = font.width(WardrobeScreen.this.title);
            int badgeW = font.width(PROTOTYPE_BADGE) + 8;
            int titleX = panelX + (panelW - titleW - GAP - badgeW) / 2;
            g.text(font, WardrobeScreen.this.title, titleX, titleY, SBSTheme.ACCENT_BRIGHT);
            int badgeX = titleX + titleW + GAP;
            SciFiRender.roundedRectWithBorder(g, badgeX, titleY - 3, badgeW, font.lineHeight + 4,
                    SBSTheme.CORNER_RADIUS, SBSTheme.CARD_BG, SBSTheme.WARN);
            g.text(font, PROTOTYPE_BADGE, badgeX + 4, titleY, SBSTheme.WARN);
            g.fill(innerX, dividerY, innerX + contentW, dividerY + 1, SBSTheme.ACCENT);
            int noteY = dividerY + GAP;
            for (FormattedCharSequence line : prototypeNote) {
                g.centeredText(font, line, panelX + panelW / 2, noteY, SBSTheme.TEXT);
                noteY += font.lineHeight + 1;
            }

            SciFiRender.roundedRectWithBorder(g, previewX, previewY, previewW, previewH,
                    SBSTheme.CORNER_RADIUS, SBSTheme.CARD_BG, SBSTheme.CARD_BORDER);
            preview.lookAtHead(tab == Tab.HEAD);
            preview.lookAtGround(tab == Tab.FOOTPRINTS);
            boolean drawn = preview.draw(g, previewX + 1, previewY + 1, previewX + previewW - 1,
                    previewY + previewH - 1);
            // Room for a line of help only where it does not cost the model its space.
            String hint = drawn ? "Drag to turn, scroll to zoom" : "Join a world to see the preview";
            if (!drawn || previewH > 120) {
                g.centeredText(font, Component.literal(RowText.fit(font, hint, previewW - 8)),
                        previewX + previewW / 2, previewY + previewH - font.lineHeight - 4, SBSTheme.TEXT_MUTED);
            }
        }
    }
}
