package net.sprocketgames.clockwork.core.client.gui;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.sprocketgames.clockwork.core.golem.GolemRoster;
import net.sprocketgames.clockwork.core.townhall.TownHallOptions;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.sprocketgames.clockwork.core.ClockworkCore;
import net.sprocketgames.clockwork.core.CoreContent;
import net.sprocketgames.clockwork.core.golem.MechanicalTrait;
import net.sprocketgames.clockwork.core.golem.MiniatureGolem;
import net.sprocketgames.clockwork.core.golem.ProfessionSkill;
import net.sprocketgames.clockwork.core.menu.DetailsMenu;
import net.sprocketgames.clockwork.core.townhall.TownHallAdvancement;
import org.jspecify.annotations.Nullable;

@EventBusSubscriber(modid = ClockworkCore.MOD_ID, value = Dist.CLIENT)
public final class DetailsScreen extends RenameHeaderScreen<DetailsMenu> {
    private static final int SKILL_ROW_HEIGHT = 27;
    private static final int SKILL_TOP_PADDING = 24;
    private static final int SKILL_RIGHT_PADDING = 8;
    private static final int SKILL_LABEL_PADDING = 9;
    private static final int SKILL_LABEL_GAP = 4;
    private static final int SKILL_METER_WIDTH = 100;
    private static final int SKILL_SCROLL_WIDTH = 9;
    private static final int SKILL_SCROLL_INSET = 6;
    private static final int SKILL_SCROLL_GAP = 5;
    private static final int PROFILE_WIDTH = 368;
    private static final int SKILLS_WIDTH = 189;
    private static final int STATUS_WIDTH = 149;
    private static final int MIN_SKILLS_WIDTH = 136;
    private static final int PANEL_INSETS = 30;
    private static final int PROFILE_ROW_HEIGHT = 21;
    private static final int PROFILE_HEADING_HEIGHT = 16;
    private static final int PROFILE_TEXT_GAP = 7;
    private static final int STATUS_TEAL = 0xff3c655a;
    private static final int PANEL_TEAL = 0xffa1cabb;
    private static final int TRADE_PRICE_GOLD = 0xffffca7a;
    private static final int PROFILE_DIVIDER_GAP = 8;
    private static final int MAINTENANCE_HEIGHT = 69;
    private static final int PROFILE_PANEL_GAP = 5;
    private static final int CARGO_HEIGHT = 36;
    private static final int INVENTORY_HEIGHT = 89;
    private static final int BOTTOM_PADDING = 9;
    private static final int ROUTE_WARNING_RED = 0xff942720;
    private static final int CHECK_ROW_HEIGHT = 13;
    private static final int CHECK_SCROLL_WIDTH = 6;
    private static final int UPGRADE_HEADING_HEIGHT = 16;
    private static final int STABILITY_GAP = 8;
    private static final int STABILITY_X = 98;
    private static final int STABILITY_WIDTH = 100;
    private static final int ROSTER_ROW_HEIGHT = 25;
    private static final int ROSTER_FIRST_Y = 47;
    private static final int ROSTER_FOOTER_HEIGHT = 29;
    private boolean rosterOpen;
    private int rosterPage;
    private List<List<FormattedCharSequence>> lines = List.of();
    private List<ProfessionSkill> skills = List.of();
    private List<Component> body = List.of();
    private int panelWidth;
    private int panelHeight;
    private int skillsWidth;
    private int skillTop;
    private int visibleSkills;
    private int firstSkill;
    private @Nullable SkillScrollbar skillScrollbar;
    private double skillScrollGrab = -1;
    private int upgradeTop;
    private int firstCheck;
    private int visibleChecks;
    private double checkScrollGrab = -1;
    private int maintenanceTop;
    private int contentBottom;
    private int cargoTop;
    private boolean maintenanceUnderSkills;
    private int statusBottom;
    private int skillsBottom;
    private int profileBodyHeight;
    private int layoutWarningHeight;
    private int inventoryX;
    private boolean wideOptions;
    private int mainWidth;
    private java.util.Optional<TownHallOptions.View> shownOptions = java.util.Optional.empty();

    private DetailsScreen(DetailsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.skills().isEmpty() ? 228 : PROFILE_WIDTH, 136);
    }

    @SubscribeEvent
    public static void register(RegisterMenuScreensEvent event) {
        event.register(CoreContent.DETAILS_MENU.get(), DetailsScreen::new);
    }

    @SubscribeEvent
    public static void registerPayloads(RegisterClientPayloadHandlersEvent event) {
        event.register(TownHallOptions.Update.TYPE, (packet, context) -> {
            if (context.player().containerMenu instanceof DetailsMenu menu && menu.containerId == packet.menuId()) {
                menu.acceptHallOptions(packet.options());
            }
        });
    }

    @Override
    protected void init() {
        shownOptions = menu.hallOptions();
        boolean showOptions = !rosterOpen && shownOptions.isPresent();
        wideOptions = showOptions && height >= 207 && width >= 320;
        boolean golem = menu.kind() == DetailsMenu.Kind.GOLEM;
        var locale = Locale.forLanguageTag(minecraft.getLanguageManager().getSelected().replace('_', '-'));
        var alphabetic = Comparator.comparing((ProfessionSkill skill) -> skill.name().getString(), Collator.getInstance(locale))
                .thenComparing(ProfessionSkill::id);
        skills = menu.skills().stream().sorted(alphabetic).toList();
        int skillCount = skills.size();
        int desiredStatusWidth = golem ? traitPanelWidth() : STATUS_WIDTH;
        if (skillCount > 0) {
            int labelWidth = skills.stream().mapToInt(skill -> font.width(skill.name())).max().orElse(0);
            int desiredSkillsWidth = Math.max(SKILLS_WIDTH,
                    labelWidth + SKILL_LABEL_PADDING + SKILL_LABEL_GAP + SKILL_METER_WIDTH + SKILL_RIGHT_PADDING);
            panelWidth = Math.min(width - 8, desiredStatusWidth + PANEL_INSETS + desiredSkillsWidth);
            int availableWidth = panelWidth - PANEL_INSETS;
            int statusWidth = Math.min(desiredStatusWidth, availableWidth - MIN_SKILLS_WIDTH);
            skillsWidth = Math.min(desiredSkillsWidth, availableWidth - statusWidth);
        } else {
            int desiredWidth = golem ? Math.max(imageWidth, desiredStatusWidth + 24)
                    : wideOptions ? 386 : showOptions ? 270 : imageWidth;
            panelWidth = Math.min(width - 8, desiredWidth);
        }
        mainWidth = panelWidth - (wideOptions ? 140 : 0);
        int lineWidth = infoWidth() - 18;
        body = golem ? profileBody(menu.lines()) : menu.lines();
        var wrapped = new ArrayList<List<FormattedCharSequence>>();
        for (int index = 0; index < body.size(); index++) {
            var line = body.get(index);
            wrapped.add(font.split(styleDetailLine(line, index), lineWidth));
        }
        lines = List.copyOf(wrapped);
        int textGap = golem ? PROFILE_TEXT_GAP : 5;
        int bodyHeight = lines.stream().mapToInt(row -> row.size() * 10 + textGap).sum();
        profileBodyHeight = bodyHeight;
        int desiredHeight = 52 + PROFILE_HEADING_HEIGHT + bodyHeight;
        int cargoHeight = menu.cargoSlots() == 0 ? 0 : CARGO_HEIGHT;
        int inventoryHeight = menu.hasPlayerSlots() ? INVENTORY_HEIGHT : 0;
        upgradeTop = 0;
        maintenanceUnderSkills = false;
        layoutWarningHeight = golem ? warningHeight() : 0;
        if (golem) {
            int profileHeight = 48 + PROFILE_HEADING_HEIGHT + layoutWarningHeight + bodyHeight + PROFILE_DIVIDER_GAP
                    + PROFILE_PANEL_GAP + MAINTENANCE_HEIGHT + BOTTOM_PADDING + cargoHeight;
            maintenanceUnderSkills = inventoryHeight > 0 && skillCount > 0 && profileHeight + inventoryHeight > height - 10;
            int skillsHeight = 39 + SKILL_TOP_PADDING + skillCount * SKILL_ROW_HEIGHT + 1 + BOTTOM_PADDING;
            desiredHeight = Math.max(profileHeight, skillsHeight);
        } else if (menu.kind() == DetailsMenu.Kind.TOWN_HALL) {
            int upgradeHeight = 8 + UPGRADE_HEADING_HEIGHT + CHECK_ROW_HEIGHT * menu.checklist().size() + STABILITY_GAP + 18;
            upgradeTop = 53 + PROFILE_HEADING_HEIGHT + bodyHeight;
            desiredHeight = upgradeTop + upgradeHeight + BOTTOM_PADDING;
        }
        int optionsHeight = showOptions && !wideOptions ? 61 : 0;
        if (wideOptions) desiredHeight = Math.max(158 + BOTTOM_PADDING, desiredHeight);
        if (menu.roster().isPresent()) {
            desiredHeight = rosterOpen ? 210 : desiredHeight + ROSTER_FOOTER_HEIGHT;
        }
        desiredHeight += optionsHeight;
        panelHeight = Math.min(height - 10, Math.max(112, desiredHeight) + inventoryHeight);
        contentBottom = panelHeight - BOTTOM_PADDING - inventoryHeight
                - (menu.roster().isPresent() ? ROSTER_FOOTER_HEIGHT : 0) - optionsHeight;
        int checkSpace = contentBottom - upgradeRowsTop() - STABILITY_GAP - 15;
        visibleChecks = Math.clamp(checkSpace / CHECK_ROW_HEIGHT, 0, menu.checklist().size());
        firstCheck = Math.clamp(firstCheck, 0, menu.checklist().size() - visibleChecks);
        checkScrollGrab = -1;
        maintenanceTop = contentBottom - MAINTENANCE_HEIGHT;
        statusBottom = maintenanceUnderSkills ? contentBottom : maintenanceTop - PROFILE_PANEL_GAP;
        skillsBottom = maintenanceUnderSkills ? maintenanceTop - PROFILE_PANEL_GAP : contentBottom;
        skillTop = 39;
        visibleSkills = Math.clamp((skillsBottom - skillTop - SKILL_TOP_PADDING) / SKILL_ROW_HEIGHT, 0, skillCount);
        int hiddenSkills = skillCount - visibleSkills;
        firstSkill = Math.clamp(firstSkill, 0, hiddenSkills);
        skillScrollbar = null;
        skillScrollGrab = -1;
        if (visibleSkills > 0 && hiddenSkills > 0) {
            int trackHeight = (visibleSkills - 1) * SKILL_ROW_HEIGHT + 20;
            int thumbHeight = Math.max(11, trackHeight * visibleSkills / skillCount);
            skillScrollbar = new SkillScrollbar(panelWidth - 12 - SKILL_SCROLL_INSET - SKILL_SCROLL_WIDTH,
                    skillTop + SKILL_TOP_PADDING, trackHeight, thumbHeight, hiddenSkills);
        }
        super.init();
        leftPos = (width - panelWidth) / 2;
        topPos = (height - panelHeight) / 2;
        inventoryX = (panelWidth - 9 * 18) / 2 + 1;
        cargoTop = cargoY();
        menu.positionSlots(21, cargoTop + 14, inventoryX, contentBottom + 10);
        if (menu.roster().isPresent()) {
            addRosterButtons();
        }
        if (showOptions) addHallButtons(shownOptions.orElseThrow());
        addGuideControl(leftPos + 8, topPos + 8, panelWidth - 16,
                golem ? GuideTopic.PROFILES : GuideTopic.TOWN_HALL);
        if (menu.canRenameGolem()) {
            addRenameControls(leftPos + 8, topPos + 8, panelWidth - 16, Component.translatable("clockwork_core.golem.rename"),
                    Component.translatable("clockwork_core.golem.rename_restricted"), menu.canRenameGolem(), this::profileName);
        }
    }

    private void addHallButtons(TownHallOptions.View view) {
        if (wideOptions) {
            for (int index = 0; index < view.choices().size(); index++) {
                addHallButton(view, index, mainWidth + 1, hallButtonY(index), 118);
            }
        } else {
            int half = (panelWidth - 46) / 2;
            addHallButton(view, 0, panelWidth - 79, contentBottom + 7, 61);
            addHallButton(view, 1, 19, contentBottom + 38, half);
            addHallButton(view, 2, panelWidth - 19 - half, contentBottom + 38, half);
        }
    }

    private int hallButtonY(int index) {
        return index == 0 ? 63 : contentBottom - 27 - (2 - index) * 34;
    }

    private void addHallButton(TownHallOptions.View view, int index, int x, int y, int width) {
        var choice = view.choices().get(index);
        var button = addRenderableWidget(new ClockworkButton(leftPos + x, topPos + y, width, choice.label(), clicked -> {
            if (minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, DetailsMenu.hallButton(index, view));
            }
        }));
        button.active = choice.allowed();
        button.setTooltip(Tooltip.create(choice.help()));
    }

    private void addRosterButtons() {
        int y = topPos + panelHeight - BOTTOM_PADDING - 20;
        var toggle = Component.translatable(rosterOpen ? "gui.back" : "clockwork_core.town_hall.roster.button");
        int buttonWidth = Math.max(68, font.width(toggle) + 14);
        int buttonX = rosterOpen ? 12 : panelWidth - 12 - buttonWidth;
        addRenderableWidget(new ClockworkButton(leftPos + buttonX, y, buttonWidth, toggle, button -> {
            rosterOpen = !rosterOpen;
            rosterPage = 0;
            rebuildWidgets();
        }));
        if (rosterOpen) {
            rosterPage = Math.clamp(rosterPage, 0, Math.max(0, rosterPageCount() - 1));
            addLocateButtons();
        }
        if (rosterOpen && rosterPageCount() > 1) {
            var previous = addRenderableWidget(new ClockworkButton(leftPos + panelWidth - 56, y, 20,
                    Component.literal("<"), button -> changeRosterPage(-1)));
            previous.active = rosterPage > 0;
            var next = addRenderableWidget(new ClockworkButton(leftPos + panelWidth - 32, y, 20,
                    Component.literal(">"), button -> changeRosterPage(1)));
            next.active = rosterPage + 1 < rosterPageCount();
        } else {
            rosterPage = 0;
        }
    }

    private void addLocateButtons() {
        var rows = menu.roster().orElseThrow();
        int count = rosterRowsPerPage();
        int start = rosterPage * count;
        for (int index = start; index < Math.min(start + count, rows.size()); index++) {
            var row = rows.get(index);
            if (row.status().getString().isEmpty()) continue;
            int y = ROSTER_FIRST_Y + (index - start) * ROSTER_ROW_HEIGHT;
            int selection = index;
            var locate = addRenderableWidget(new ClockworkButton(leftPos + 12 + infoWidth() - 29, topPos + y,
                    20, 18, Component.literal("+"), button ->
                    ClientPacketDistributor.sendToServer(new GolemRoster.Locate(menu.containerId, selection))));
            locate.active = row.locateId().isPresent();
            locate.setTooltip(Tooltip.create(Component.translatable(locate.active
                    ? "clockwork_core.town_hall.roster.locate" : "clockwork_core.town_hall.roster.locate_unavailable")));
        }
    }

    private void changeRosterPage(int step) {
        rosterPage += step;
        rebuildWidgets();
    }

    private int rosterRowsPerPage() {
        return Math.max(1, (contentBottom - ROSTER_FIRST_Y) / ROSTER_ROW_HEIGHT);
    }

    private int rosterPageCount() {
        return Math.ceilDiv(menu.roster().orElseThrow().size(), rosterRowsPerPage());
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (!shownOptions.equals(menu.hallOptions())) {
            rebuildWidgets();
        }
        if (menu.kind() == DetailsMenu.Kind.GOLEM && menu.getCarried().isEmpty() && !isQuickCrafting
                && layoutWarningHeight != warningHeight()) {
            rebuildWidgets();
        }
    }

    private int traitPanelWidth() {
        int width = STATUS_WIDTH;
        for (var trait : MechanicalTrait.values()) {
            int labelWidth = font.width(Component.translatable("clockwork_core.golem.trait.label", trait.label()));
            width = Math.max(width, labelWidth + 18);
        }
        return width;
    }

    private int warningHeight() {
        var worker = profileGolem();
        var warning = worker == null ? null : worker.workWarning().orElse(null);
        return warning == null ? 0 : Math.min(2, font.split(warning, infoWidth() - 18).size()) * 10 + PROFILE_TEXT_GAP;
    }

    private int cargoY() {
        if (menu.cargoSlots() == 0) return statusBottom;
        int afterFacts = 48 + PROFILE_HEADING_HEIGHT + profileBodyHeight + PROFILE_DIVIDER_GAP + layoutWarningHeight;
        return Math.min(afterFacts, statusBottom - CARGO_HEIGHT);
    }

    private Component profileName() {
        if (menu.statuePos() != null && minecraft.level != null && minecraft.level.getBlockEntity(menu.statuePos())
                instanceof net.sprocketgames.clockwork.core.golem.MiniatureStatueData statue) return statue.profileName();
        var entity = profileGolem();
        return entity == null ? title : entity.getDisplayName();
    }

    private @Nullable MiniatureGolem profileGolem() {
        return minecraft.level != null && minecraft.level.getEntity(menu.golemEntityId()) instanceof MiniatureGolem golem ? golem : null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        ClockworkUi.slice(graphics, "9slice_main_32", leftPos, topPos, panelWidth, panelHeight);
        if (menu.kind() == DetailsMenu.Kind.GOLEM) {
            extractRenameHeader(graphics, profileName(), "icon_golem_16",
                    leftPos + 8, topPos + 8, panelWidth - 16);
        } else {
            var header = rosterOpen ? Component.translatable("clockwork_core.town_hall.roster.button") : title;
            ClockworkUi.header(graphics, font, header, "icon_bell_16", leftPos + 8, topPos + 8, panelWidth - 16, 18);
        }
        if (rosterOpen) {
            ClockworkUi.slice(graphics, "9slice_inset_24", leftPos + 12, topPos + 39, infoWidth(), contentBottom - 39);
            return;
        }
        boolean golem = menu.kind() == DetailsMenu.Kind.GOLEM;
        int infoBottom = golem ? statusBottom : upgradeTop > 0 ? upgradeTop - 5 : contentBottom;
        ClockworkUi.slice(graphics, "9slice_inset_24", leftPos + 12, topPos + 39, infoWidth(), infoBottom - 39);
        if (golem) {
            ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + (maintenanceUnderSkills ? skillsX() : 12),
                    topPos + maintenanceTop, maintenanceUnderSkills ? skillsWidth : infoWidth(), MAINTENANCE_HEIGHT);
        }
        if (!skills.isEmpty()) {
            ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + skillsX(), topPos + skillTop,
                    skillsWidth, skillsBottom - skillTop);
        }
        if (menu.hasPlayerSlots()) {
            ClockworkUi.playerInventoryFrame(graphics, leftPos + inventoryX, topPos + contentBottom + 10);
        }
        if (menu.cargoSlots() > 0) ClockworkUi.slots(graphics, menu.slots, leftPos, topPos);
        if (shownOptions.isPresent()) {
            int x = wideOptions ? mainWidth - 5 : 12;
            int y = wideOptions ? 39 : contentBottom + 4;
            ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + x, topPos + y,
                    panelWidth - x - 12, wideOptions ? contentBottom - 39 : 57);
        }
        if (upgradeTop > 0) {
            ClockworkUi.slice(graphics, "9slice_dark_24", leftPos + 12, topPos + upgradeTop, mainWidth - 24,
                    contentBottom - upgradeTop);
        }
    }

    private int infoWidth() {
        return skills.isEmpty() ? mainWidth - 24 : skillsX() - 18;
    }

    private int skillsX() {
        return panelWidth - 12 - skillsWidth;
    }

    private static List<Component> profileBody(List<Component> lines) {
        if (lines.isEmpty()) return lines;
        String first = lines.getFirst().getString();
        int breakAt = first.indexOf('\n');
        if (breakAt < 0) return lines;

        var body = new ArrayList<>(lines);
        body.set(0, Component.literal(first.substring(0, breakAt)));
        body.add(1, Component.literal(first.substring(breakAt + 1).stripLeading()));
        return List.copyOf(body);
    }

    private static Component styleDetailLine(Component line, int index) {
        if (index == 0) {
            return line.copy().withStyle(ChatFormatting.BOLD);
        }
        if (line.getContents() instanceof TranslatableContents translation
                && translation.getArgs().length == 1 && translation.getArgs()[0] instanceof Component value) {
            return Component.translatable(translation.getKey(), value.copy().withStyle(style -> style.withColor(ClockworkUi.INK & 0xffffff)));
        }
        return line;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (rosterOpen) {
            extractRoster(graphics, mouseX, mouseY);
            return;
        }
        shownOptions.ifPresent(view -> extractHallOptions(graphics, view));
        boolean golem = menu.kind() == DetailsMenu.Kind.GOLEM;
        var worker = golem ? profileGolem() : null;
        var warning = worker == null ? null : worker.workWarning().orElse(null);
        int bottom = golem ? cargoTop - 4 : upgradeTop > 0 ? upgradeTop - 9 : contentBottom - 2;
        int y = 48;
        String heading = golem ? "clockwork_core.golem.profile_status" : "clockwork_core.town_hall.colony_status";
        ClockworkUi.label(graphics, font, Component.translatable(heading).withStyle(ChatFormatting.BOLD),
                21, y, infoWidth() - 18, STATUS_TEAL, false);
        y += PROFILE_HEADING_HEIGHT;
        if (warning != null) {
            int warningTop = y;
            var warningLines = font.split(warning, infoWidth() - 18);
            for (int index = 0; index < Math.min(2, warningLines.size()); index++) {
                graphics.text(font, warningLines.get(index), 21, y, ROUTE_WARNING_RED, false);
                y += 10;
            }
            if (mouseX >= leftPos + 21 && mouseX < leftPos + infoWidth() + 3
                    && mouseY >= topPos + warningTop && mouseY < topPos + y) {
                graphics.setTooltipForNextFrame(font, warning, mouseX, mouseY);
            }
            y += PROFILE_TEXT_GAP;
        }
        // The living and frozen profiles both end with oxidation and trait.
        int factsStart = golem ? Math.max(0, lines.size() - 2) : 0;
        int factsHeight = golem ? lines.subList(factsStart, lines.size()).stream().mapToInt(row -> row.size() * 10 + PROFILE_TEXT_GAP).sum() : 0;
        int statusBottom = Math.min(bottom, Math.max(y + 8, bottom - factsHeight - PROFILE_DIVIDER_GAP));
        for (int i = 0; i < lines.size(); i++) {
            if (golem && i == factsStart && y + PROFILE_DIVIDER_GAP + 8 <= bottom) {
                graphics.fill(20, y, 12 + infoWidth() - 8, y + 1, 0xffaa8d72);
                y += PROFILE_DIVIDER_GAP;
            }
            int rowTop = y;
            int limit = i < factsStart ? statusBottom : bottom;
            boolean trait = i == lines.size() - 1 && !menu.traitTooltip().isEmpty();
            var row = lines.get(i);
            int shown = 0;
            for (var line : row) {
                if (y + 8 > limit) break;
                graphics.text(font, line, 21, y, i == 0 && shown == 0 ? ClockworkUi.INK : ClockworkUi.SECONDARY_INK, false);
                if (trait && mouseX >= leftPos + 21 && mouseX < leftPos + 21 + font.width(line)
                        && mouseY >= topPos + y && mouseY < topPos + y + 10) {
                    var tooltip = menu.traitTooltip().stream().flatMap(text -> font.split(text, 210).stream()).toList();
                    graphics.setTooltipForNextFrame(tooltip, mouseX, mouseY);
                }
                shown++;
                y += 10;
            }
            if (i < factsStart && shown < row.size() && mouseX >= leftPos + 21 && mouseX < leftPos + infoWidth() + 3
                    && mouseY >= topPos + rowTop && mouseY < topPos + y) {
                graphics.setTooltipForNextFrame(font, body.get(i), mouseX, mouseY);
            }
            if (shown > 0) y += golem ? PROFILE_TEXT_GAP : 5;
        }
        if (golem) {
            if (menu.cargoSlots() > 0) extractCargo(graphics, mouseX, mouseY);
            extractMaintenance(graphics, mouseX, mouseY);
            if (!skills.isEmpty()) {
                extractSkills(graphics, mouseX - leftPos, mouseY - topPos);
            }
        } else if (upgradeTop > 0) {
            extractUpgrade(graphics, mouseX, mouseY);
        }
    }

    private void extractRoster(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var rows = menu.roster().orElseThrow();
        int textWidth = infoWidth() - 44;
        if (rows.isEmpty()) {
            ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.town_hall.roster.empty"),
                    21, ROSTER_FIRST_Y, textWidth, ClockworkUi.SECONDARY_INK, false);
            return;
        }
        int count = rosterRowsPerPage();
        int start = rosterPage * count;
        for (int index = start; index < Math.min(start + count, rows.size()); index++) {
            var row = rows.get(index);
            int y = ROSTER_FIRST_Y + (index - start) * ROSTER_ROW_HEIGHT;
            ClockworkUi.label(graphics, font, row.name().copy().withStyle(ChatFormatting.BOLD),
                    21, y, textWidth, ClockworkUi.INK, false);
            ClockworkUi.label(graphics, font, row.status(), 21, y + 11, textWidth, ClockworkUi.SECONDARY_INK, false);
            if (mouseX >= leftPos + 21 && mouseX < leftPos + 21 + textWidth
                    && mouseY >= topPos + y && mouseY < topPos + y + 20) {
                graphics.setTooltipForNextFrame(List.of(row.name().getVisualOrderText(), row.status().getVisualOrderText()), mouseX, mouseY);
            }
        }
        if (rosterPageCount() > 1) {
            var page = Component.translatable("clockwork_core.town_hall.roster.page", rosterPage + 1, rosterPageCount());
            ClockworkUi.label(graphics, font, page, panelWidth - 60 - font.width(page),
                    panelHeight - BOTTOM_PADDING - 14, font.width(page), ClockworkUi.TEXT);
        }
    }

    private void extractCargo(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.fill(20, cargoTop, 12 + infoWidth() - 8, cargoTop + 1, 0xffaa8d72);
        var count = Component.translatable("clockwork_core.golem.cargo_count", menu.cargoCount(), menu.cargoCapacity());
        int countWidth = font.width(count);
        int countX = 12 + infoWidth() - 9 - countWidth;
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.golem.cargo").withStyle(ChatFormatting.BOLD),
                21, cargoTop + 4, countX - 24, STATUS_TEAL, false);
        ClockworkUi.label(graphics, font, count, countX, cargoTop + 4, countWidth, ClockworkUi.SECONDARY_INK, false);
        if (!menu.cargoEditable() && mouseX >= leftPos + 21 && mouseX < leftPos + countX - 3
                && mouseY >= topPos + cargoTop + 3 && mouseY < topPos + cargoTop + 13) {
            graphics.setTooltipForNextFrame(font, Component.translatable("clockwork_core.golem.cargo_read_only"), mouseX, mouseY);
        }
    }

    private void extractMaintenance(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int x = maintenanceUnderSkills ? skillsX() + 8 : 20;
        int width = (maintenanceUnderSkills ? skillsWidth : infoWidth()) - 16;
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.golem.profile_maintenance").withStyle(ChatFormatting.BOLD),
                x, maintenanceTop + 8, width, PANEL_TEAL, false);
        int meterTop = maintenanceTop + 22;
        var state = menu.maintenance();
        String conditionKey = state.condition() == 0 ? "condition_stopped"
                : state.needsGears() ? "condition_needs_gears" : "condition";
        maintenanceMeter(graphics, mouseX, mouseY, x, width, meterTop, "condition_label", state.condition(),
                Component.translatable("clockwork_core.golem." + conditionKey, state.condition()));
        maintenanceMeter(graphics, mouseX, mouseY, x, width, meterTop + PROFILE_ROW_HEIGHT, "lubrication_label", state.lubrication(),
                Component.translatable("clockwork_core.golem.lubrication", state.lubrication(), state.speed()));
    }

    private void maintenanceMeter(GuiGraphicsExtractor graphics, int mouseX, int mouseY, int x, int meterWidth, int y,
                                  String label, int percent, Component tooltip) {
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.golem." + label),
                x, y, meterWidth, ClockworkUi.TEXT, false);
        ClockworkUi.maintenanceMeter(graphics, x, y + 10, meterWidth, percent);
        if (mouseX >= leftPos + x && mouseX < leftPos + x + meterWidth
                && mouseY >= topPos + y && mouseY < topPos + y + 20) {
            graphics.setTooltipForNextFrame(font, tooltip, mouseX, mouseY);
        }
    }

    private void extractHallOptions(GuiGraphicsExtractor graphics, TownHallOptions.View view) {
        if (wideOptions) {
            ClockworkUi.label(graphics, font, view.balance(), mainWidth + 3, 49, 114, PANEL_TEAL, false);
            for (int index = 1; index < view.choices().size(); index++) {
                extractExpansionQuote(graphics, view.choices().get(index), mainWidth + 1, hallButtonY(index) - 11, 118);
            }
        } else {
            int half = (panelWidth - 46) / 2;
            ClockworkUi.label(graphics, font, view.balance(), 19, contentBottom + 13, panelWidth - 104, PANEL_TEAL, false);
            extractExpansionQuote(graphics, view.choices().get(1), 19, contentBottom + 28, half);
            extractExpansionQuote(graphics, view.choices().get(2), panelWidth - 19 - half, contentBottom + 28, half);
        }
    }

    private void extractExpansionQuote(GuiGraphicsExtractor graphics, TownHallOptions.Choice choice, int x, int y, int width) {
        int priceWidth = Math.min(width - 8, font.width(choice.price()));
        if (priceWidth > 0) {
            ClockworkUi.label(graphics, font, choice.price(), x + width - priceWidth - 2, y, priceWidth, TRADE_PRICE_GOLD, false);
        }
        ClockworkUi.label(graphics, font, choice.preview(), x + 2, y, width - priceWidth - 8, ClockworkUi.TEXT, false);
    }

    private void extractUpgrade(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        var checklist = menu.checklist();
        var progress = menu.checklistState();
        int y = upgradeTop + 8;
        int bottom = contentBottom - 5;
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.town_hall.upgrade_title").withStyle(ChatFormatting.BOLD),
                21, y, mainWidth - 42, PANEL_TEAL, false);
        y = upgradeRowsTop();
        if (checklist.isEmpty()) {
            var message = Component.translatable(menu.hallMaxed()
                    ? "clockwork_core.town_hall.fully_upgraded" : "clockwork_core.town_hall.upgrade_requires_colonies");
            int meterX = Math.max(STABILITY_X, 21 + font.width(message) + 8);
            ClockworkUi.label(graphics, font, message, 21, y + 1, mainWidth - 42, ClockworkUi.TEXT, false);
            if (menu.hallMaxed()) {
                int meterWidth = Math.clamp(mainWidth - meterX - 20, 8, STABILITY_WIDTH);
                ClockworkUi.experienceMeter(graphics, meterX, y, meterWidth, 1);
            }
            return;
        }
        boolean scrollable = visibleChecks < checklist.size();
        int labelWidth = mainWidth - (scrollable ? 69 : 60);
        for (int index = firstCheck; index < firstCheck + visibleChecks; index++) {
            boolean met = progress.met(index);
            var label = checklist.get(index);
            ClockworkUi.sprite(graphics, met ? "checkbox_checked_12" : "checkbox_empty_12", 21, y - 2);
            ClockworkUi.label(graphics, font, label, 37, y, labelWidth, met ? ClockworkUi.TEXT : ClockworkUi.MUTED, false);
            if (mouseX >= leftPos + 21 && mouseX < leftPos + 37 + labelWidth
                    && mouseY >= topPos + y - 2 && mouseY < topPos + y - 2 + CHECK_ROW_HEIGHT
                    && label.getContents() instanceof TranslatableContents translated) {
                var help = translated.getKey() + ".help";
                if (I18n.exists(help)) {
                    graphics.setTooltipForNextFrame(font.split(Component.translatable(help, translated.getArgs()), 210), mouseX, mouseY);
                }
            }
            y += CHECK_ROW_HEIGHT;
        }
        if (scrollable && visibleChecks > 0) {
            int trackTop = upgradeRowsTop() - 2;
            int trackHeight = visibleChecks * CHECK_ROW_HEIGHT;
            int thumb = checkThumbHeight();
            int thumbY = trackTop + (trackHeight - thumb) * firstCheck / (checklist.size() - visibleChecks);
            int x = mainWidth - 25;
            graphics.fill(x, trackTop, x + CHECK_SCROLL_WIDTH, trackTop + trackHeight, ClockworkUi.SECONDARY_INK);
            ClockworkUi.scrollThumb(graphics, x, thumbY, CHECK_SCROLL_WIDTH, thumb,
                    acrossCheckScrollbar(mouseX, mouseY - topPos), checkScrollGrab >= 0);
        }
        y += STABILITY_GAP;
        if (y + 10 > bottom) {
            return;
        }
        graphics.fill(20, y - 5, mainWidth - 20, y - 4, 0xff806252);
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.town_hall.stability"),
                21, y + 1, STABILITY_X - 26, ClockworkUi.TEXT, false);
        int seconds = progress.seconds();
        int required = TownHallAdvancement.STABILITY_SECONDS;
        double fraction = seconds / (double) required;
        int meterWidth = Math.clamp(mainWidth - STABILITY_X - 20, 8, STABILITY_WIDTH);
        if (progress.paused()) {
            ClockworkUi.meter(graphics, STABILITY_X, y, meterWidth, fraction, true);
        } else {
            ClockworkUi.experienceMeter(graphics, STABILITY_X, y, meterWidth, fraction);
        }
        if (mouseX >= leftPos + 21 && mouseX < leftPos + STABILITY_X + meterWidth
                && mouseY >= topPos + y && mouseY < topPos + y + 10) {
            var tooltip = new ArrayList<>(font.split(Component.translatable("clockwork_core.town_hall.stability_time",
                    duration(seconds), duration(required)), 210));
            String status = progress.paused() ? "stability_paused" : seconds >= required ? "ready" : "stability_help";
            tooltip.addAll(font.split(Component.translatable("clockwork_core.town_hall." + status), 210));
            graphics.setTooltipForNextFrame(tooltip, mouseX, mouseY);
        }
    }

    private int upgradeRowsTop() {
        return upgradeTop + 8 + UPGRADE_HEADING_HEIGHT;
    }

    private int checkThumbHeight() {
        return Math.max(9, visibleChecks * CHECK_ROW_HEIGHT * visibleChecks / menu.checklist().size());
    }

    private boolean acrossCheckScrollbar(double mouseX, double y) {
        int x = leftPos + mainWidth - 25;
        int top = upgradeRowsTop() - 2;
        return !rosterOpen && visibleChecks > 0 && visibleChecks < menu.checklist().size()
                && mouseX >= x && mouseX < x + CHECK_SCROLL_WIDTH && y >= top && y < top + visibleChecks * CHECK_ROW_HEIGHT;
    }

    private void dragCheckScrollbar(double y) {
        int max = menu.checklist().size() - visibleChecks;
        int travel = visibleChecks * CHECK_ROW_HEIGHT - checkThumbHeight();
        double offset = y - (upgradeRowsTop() - 2) - checkScrollGrab;
        firstCheck = Math.clamp((int) Math.round(offset * max / travel), 0, max);
    }

    private static String duration(int seconds) {
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private void extractSkills(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int right = panelWidth - 12 - SKILL_RIGHT_PADDING;
        int meterX = right - SKILL_METER_WIDTH;
        if (skillScrollbar != null) {
            right = skillScrollbar.x() - SKILL_SCROLL_GAP;
        }
        int labelX = skillsX() + SKILL_LABEL_PADDING;
        ClockworkUi.label(graphics, font, Component.translatable("clockwork_core.golem.profile_skills").withStyle(ChatFormatting.BOLD),
                labelX, skillTop + 8, right - labelX, PANEL_TEAL, false);
        int y = skillTop + SKILL_TOP_PADDING;
        for (int index = firstSkill; index < firstSkill + visibleSkills; index++) {
            var skill = skills.get(index);
            var level = Component.translatable("clockwork_core.golem.skill_level", skill.level());
            int levelWidth = Math.min(font.width(level), 70);
            int levelX = right - levelWidth;
            ClockworkUi.label(graphics, font, level, levelX, y, levelWidth, ClockworkUi.GREEN);
            int meterY = y + 10;
            ClockworkUi.label(graphics, font, skill.name(), labelX, meterY + 1, meterX - labelX - SKILL_LABEL_GAP, ClockworkUi.TEXT);
            ClockworkUi.experienceMeter(graphics, meterX, meterY, right - meterX, skill.progress());
            if (mouseX >= labelX && mouseX < right && mouseY >= y && mouseY < meterY + 10) {
                var text = skill.nextThreshold() == 0
                        ? Component.translatable("clockwork_core.golem.skill_max_xp", skill.experience())
                        : Component.translatable("clockwork_core.golem.skill_progress", skill.experience(), skill.nextThreshold());
                var tooltip = new ArrayList<>(font.split(text, 190));
                skill.benefit().ifPresent(benefit -> tooltip.addAll(font.split(benefit, 190)));
                skill.extraDetails().forEach(detail -> tooltip.addAll(font.split(detail, 210)));
                graphics.setTooltipForNextFrame(tooltip, leftPos + mouseX, topPos + mouseY);
            }
            y += SKILL_ROW_HEIGHT;
        }
        if (skillScrollbar != null) {
            var scrollbar = skillScrollbar;
            int x = scrollbar.x();
            int top = scrollbar.top();
            int bottom = top + scrollbar.height();
            graphics.fill(x, top, x + SKILL_SCROLL_WIDTH, bottom, 0xff382923);
            graphics.fill(x + 1, top + 1, x + SKILL_SCROLL_WIDTH - 1, bottom - 1, 0xff4e3b31);
            ClockworkUi.scrollThumb(graphics, x, scrollbar.thumbTop(firstSkill), SKILL_SCROLL_WIDTH,
                    scrollbar.thumbHeight(), scrollbar.contains(mouseX, mouseY), skillScrollGrab >= 0);
        }
    }

    @Override
    protected boolean hasClickedOutside(double x, double y, int left, int top) {
        return x < left || y < top || x >= left + panelWidth || y >= top + panelHeight;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        var scrollbar = skillScrollbar;
        double y = event.y() - topPos;
        if (event.button() == 0 && acrossCheckScrollbar(event.x(), y)) {
            int thumb = checkThumbHeight();
            int top = upgradeRowsTop() - 2;
            int thumbY = top + (visibleChecks * CHECK_ROW_HEIGHT - thumb) * firstCheck / (menu.checklist().size() - visibleChecks);
            boolean onThumb = y >= thumbY && y < thumbY + thumb;
            checkScrollGrab = onThumb ? y - thumbY : thumb / 2.0;
            if (!onThumb) dragCheckScrollbar(y);
            return true;
        }
        if (event.button() == 0 && scrollbar != null && scrollbar.contains(event.x() - leftPos, y)
                && menu.getCarried().isEmpty() && !isQuickCrafting) {
            int thumbTop = scrollbar.thumbTop(firstSkill);
            skillScrollGrab = y >= thumbTop && y < thumbTop + scrollbar.thumbHeight()
                    ? y - thumbTop : scrollbar.thumbHeight() / 2.0;
            if (y < thumbTop || y >= thumbTop + scrollbar.thumbHeight()) {
                firstSkill = scrollbar.skillAt(y - skillScrollGrab);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (event.button() == 0 && checkScrollGrab >= 0) {
            dragCheckScrollbar(event.y() - topPos);
            return true;
        }
        if (event.button() == 0 && skillScrollbar != null && skillScrollGrab >= 0) {
            firstSkill = skillScrollbar.skillAt(event.y() - topPos - skillScrollGrab);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0 && checkScrollGrab >= 0) {
            checkScrollGrab = -1;
            return true;
        }
        if (event.button() == 0 && skillScrollGrab >= 0) {
            skillScrollGrab = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxCheck = menu.checklist().size() - visibleChecks;
        if (!rosterOpen && visibleChecks > 0 && maxCheck > 0 && scrollY != 0
                && mouseX >= leftPos + 12 && mouseX < leftPos + panelWidth - 12
                && mouseY >= topPos + upgradeTop && mouseY < topPos + contentBottom) {
            firstCheck = Math.clamp(firstCheck - (int) Math.signum(scrollY), 0, maxCheck);
            return true;
        }
        int max = skills.size() - visibleSkills;
        if (visibleSkills > 0 && max > 0 && scrollY != 0 && mouseX >= leftPos + skillsX() && mouseX < leftPos + panelWidth - 12
                && mouseY >= topPos + skillTop && mouseY < topPos + skillsBottom - 1) {
            firstSkill = Math.clamp(firstSkill - (int) Math.signum(scrollY), 0, max);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private record SkillScrollbar(int x, int top, int height, int thumbHeight, int maxSkill) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + SKILL_SCROLL_WIDTH && mouseY >= top && mouseY < top + height;
        }

        int thumbTop(int firstSkill) {
            return top + (int) Math.round((height - thumbHeight) * (firstSkill / (double) maxSkill));
        }

        int skillAt(double thumbTop) {
            int skill = (int) Math.round((thumbTop - top) * maxSkill / (height - thumbHeight));
            return Math.clamp(skill, 0, maxSkill);
        }
    }
}
