package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.resources.I18n;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.Quest;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One prerequisite, even when one of the endpoints is a link to another chapter. */
@SideOnly(Side.CLIENT)
final class LineStyleMenu extends ContextMenu {

    private enum Panel {
        MAIN,
        FROM_QUEST,
        STYLE,
        COLOR,
        WIDTH
    }

    private final Quest quest, dependency;
    private final int version;
    private final LineStyle original;
    private final List<LineStyle> choices = new ArrayList<>();
    private LineStyle preview;

    LineStyleMenu(QuestBookScreen map, int mx, int my, Quest quest, Quest dependency) {
        this(map, mx, my, quest, dependency, Panel.MAIN);
    }

    /** A second way to pick short or overlapping lines, by the name of the prerequisite. */
    static ContextMenu incoming(QuestBookScreen map, int mx, int my, Quest quest, List<Quest> sources, int start) {
        if (sources.size() == 1) return new LineStyleMenu(map, mx, my, quest, sources.get(0), Panel.FROM_QUEST);
        ContextMenu menu = new ContextMenu(mx, my);
        int pageSize = 12;
        int end = Math.min(start + pageSize, sources.size());
        int version = quest.getBook()
            .getVersion();
        for (Quest source : sources.subList(start, end)) {
            String title = GuiUtil
                .trim(map.font(), GuiUtil.colorCodes(source.getDisplayTitle()), Math.min(196, map.width - 44));
            menu.add(source.getIcon(), title, () -> {
                if (QuestBookScreen.isEditing() && quest.getBook() == ClientQuests.getBook()
                    && quest.getBook()
                        .getVersion() == version)
                    map.openMenu(new LineStyleMenu(map, mx, my, quest, source, Panel.FROM_QUEST));
            });
        }
        if (start > 0) menu.add(
            I18n.format("waymark.line.previous"),
            () -> map.openMenu(incoming(map, mx, my, quest, sources, start - pageSize)));
        if (end < sources.size())
            menu.add(I18n.format("waymark.line.next"), () -> map.openMenu(incoming(map, mx, my, quest, sources, end)));
        return menu;
    }

    private LineStyleMenu(QuestBookScreen map, int mx, int my, Quest quest, Quest dependency, Panel panel) {
        super(panel == Panel.MAIN ? mx : mx < map.width / 2 ? map.width : 8, my);
        this.quest = quest;
        this.dependency = dependency;
        version = quest.getBook()
            .getVersion();
        original = quest.getLineStyle(dependency);
        preview = original;
        switch (panel) {
            case MAIN:
            case FROM_QUEST:
                add(
                    I18n.format("waymark.line.style", kindLabel(original.kind)),
                    () -> map.openMenu(new LineStyleMenu(map, mx, my, quest, dependency, Panel.STYLE)));
                String color = original.color == Quest.AUTO_COLOR ? I18n.format("waymark.style.auto")
                    : QuestStyleMenu.hex(original.color);
                add(
                    I18n.format("waymark.line.color", color),
                    () -> map.openMenu(new LineStyleMenu(map, mx, my, quest, dependency, Panel.COLOR)));
                add(
                    I18n.format("waymark.line.width", original.width),
                    () -> map.openMenu(new LineStyleMenu(map, mx, my, quest, dependency, Panel.WIDTH)));
                if (!original.sameAs(LineStyle.DEFAULT))
                    add(I18n.format("waymark.line.reset"), () -> apply(LineStyle.DEFAULT));
                if (panel == Panel.MAIN) add(I18n.format("waymark.line.under"), () -> map.openMapMenu(mx, my));
                break;
            case STYLE:
                for (LineStyle.Kind kind : LineStyle.Kind.values())
                    option(kindLabel(kind), new LineStyle(kind, original.color, original.width), false);
                break;
            case WIDTH:
                for (int i = 1; i <= LineStyle.MAX_WIDTH; i++)
                    option(i + " px", new LineStyle(original.kind, original.color, i), false);
                break;
            case COLOR:
                option(I18n.format("waymark.style.auto"), colored(Quest.AUTO_COLOR), false);
                for (int i = 0; i < MapDecoration.PALETTE.size(); i++)
                    option(I18n.format("waymark.art.color." + i), colored(MapDecoration.PALETTE.get(i)), true);
                add(
                    I18n.format("waymark.style.custom"),
                    () -> map.openLineColor(original.color, colorValue -> apply(colored(colorValue))));
                break;
        }
    }

    private static String kindLabel(LineStyle.Kind kind) {
        return I18n.format("waymark.line." + kind.key);
    }

    private LineStyle colored(int rgb) {
        return new LineStyle(original.kind, rgb, original.width);
    }

    private void option(String label, LineStyle next, boolean swatch) {
        choices.add(next);
        String text = (next.sameAs(original) ? "§a✓ §r" : "") + label;
        if (swatch) addSwatch(text, next.color, () -> apply(next));
        else add(text, () -> apply(next));
    }

    boolean matches(Quest target, Quest source) {
        return target == quest && source == dependency;
    }

    static String endpoints(Quest source, Quest target) {
        return GuiUtil.colorCodes(source.getDisplayTitle()) + " §7→ §r" + GuiUtil.colorCodes(target.getDisplayTitle());
    }

    String title() {
        return endpoints(dependency, quest);
    }

    LineStyle preview() {
        return preview;
    }

    boolean highlight() {
        return preview == original;
    }

    void previewAt(int mx, int my) {
        int index = hoveredIndex(mx, my);
        preview = index < 0 || index >= choices.size() ? original : choices.get(index);
    }

    private void apply(LineStyle next) {
        if (!QuestBookScreen.isEditing() || quest.getBook() != ClientQuests.getBook()
            || quest.getBook()
                .getVersion() != version
            || original.sameAs(next)) return;
        ClientQuests.sendEdit(BookEdits.lineStyle(quest, dependency, next));
    }
}
