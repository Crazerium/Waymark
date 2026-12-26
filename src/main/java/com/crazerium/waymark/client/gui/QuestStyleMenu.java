package com.crazerium.waymark.client.gui;

import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.resources.I18n;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestSetting;
import com.crazerium.waymark.quest.QuestShape;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Snapshot the affected quests when the menu opens. Hover changes only the rendered map nodes. */
@SideOnly(Side.CLIENT)
final class QuestStyleMenu extends ContextMenu {

    private static final Pattern RGB = Pattern.compile("#?[0-9a-fA-F]{6}");
    private final Set<Quest> targets;
    private final QuestSetting field;
    private final QuestBook book;
    private final int version;
    QuestShape shape;
    Integer border;

    QuestStyleMenu(QuestBookScreen map, int mx, int my, Set<Quest> targets, QuestSetting field,
        Consumer<TextPrompt> prompt) {
        super(mx < map.width / 2 ? map.width : 8, my);
        this.targets = targets;
        this.field = field;
        Quest first = targets.iterator()
            .next();
        book = first.getBook();
        version = book.getVersion();
        JsonPrimitive value = field.get(first);
        boolean common = targets.stream()
            .allMatch(q -> value.equals(field.get(q)));
        for (JsonPrimitive choice : field.choices)
            addChoice(this, field, choice, common && value.equals(choice), () -> apply(choice));
        if (field == QuestSetting.BORDER_COLOR) {
            int current = common ? value.getAsInt() : Quest.AUTO_COLOR;
            String label = I18n.format("waymark.style.custom");
            Runnable edit = () -> prompt.accept(colorPrompt(map.font(), map.width, map.height, current, this::apply));
            if (common && !field.choices.contains(value)) addSwatch(label + "  " + hex(current), current, edit);
            else add(label, edit);
        }
    }

    int count() {
        return targets.size();
    }

    boolean targets(Quest quest) {
        return targets.contains(quest);
    }

    void previewAt(int mx, int my) {
        int index = hoveredIndex(mx, my);
        shape = null;
        border = null;
        if (index < 0 || index >= field.choices.size()) return;
        JsonPrimitive choice = field.choices.get(index);
        if (field == QuestSetting.SHAPE) shape = QuestShape.fromKey(choice.getAsString());
        else border = choice.getAsInt();
    }

    private void apply(JsonPrimitive choice) {
        if (!QuestBookScreen.isEditing() || book != ClientQuests.getBook() || version != book.getVersion()) return;
        JsonObject patch = new JsonObject();
        patch.add(field.key, choice);
        ClientQuests.sendEdit(BookEdits.updateQuests(targets, patch));
    }

    static String label(QuestSetting field, JsonPrimitive value) {
        if (field == QuestSetting.SHAPE) return I18n.format("waymark.style.shape." + value.getAsString());
        int rgb = value.getAsInt();
        if (rgb == Quest.AUTO_COLOR) return I18n.format("waymark.style.auto");
        int index = MapDecoration.PALETTE.indexOf(rgb);
        return index < 0 ? hex(rgb) : I18n.format("waymark.art.color." + index);
    }

    static void addChoice(ContextMenu menu, QuestSetting field, JsonPrimitive choice, boolean current,
        Runnable action) {
        String text = (current ? "§a✓ §r" : "") + label(field, choice);
        if (field == QuestSetting.SHAPE) menu.addShape(text, QuestShape.fromKey(choice.getAsString()), action);
        else if (choice.getAsInt() == Quest.AUTO_COLOR) menu.add(text, action);
        else menu.addSwatch(text, choice.getAsInt(), action);
    }

    static String hex(int rgb) {
        return String.format(Locale.ROOT, "#%06X", rgb);
    }

    static int parseColor(String text) {
        String value = text.trim();
        if (!RGB.matcher(value)
            .matches()) return -1;
        return Integer.parseInt(value.startsWith("#") ? value.substring(1) : value, 16);
    }

    static TextPrompt colorPrompt(FontRenderer font, int width, int height, int current,
        Consumer<JsonPrimitive> accept) {
        return colorPrompt(font, width, height, current, "waymark.style.hex", accept);
    }

    static TextPrompt colorPrompt(FontRenderer font, int width, int height, int current, String heading,
        Consumer<JsonPrimitive> accept) {
        return new TextPrompt(
            font,
            width,
            height,
            I18n.format(heading),
            current == Quest.AUTO_COLOR ? "" : hex(current),
            32,
            text -> accept.accept(new JsonPrimitive(parseColor(text))),
            QuestStyleMenu::parseColor);
    }
}
