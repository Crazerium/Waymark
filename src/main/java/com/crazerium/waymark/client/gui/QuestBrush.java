package com.crazerium.waymark.client.gui;

import java.util.LinkedHashSet;
import java.util.Set;

import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestSetting;
import com.crazerium.waymark.quest.QuestShape;
import com.google.gson.JsonObject;

/** Snapshot appearance only. A complete mouse stroke is one ordinary bulk edit. */
final class QuestBrush {

    final QuestShape shape;
    final int border;
    final double size;
    private final Set<Quest> stroke = new LinkedHashSet<>();

    QuestBrush(Quest source) {
        shape = source.getShape();
        border = source.getBorderColor();
        size = source.getSize();
    }

    interface Sample {

        void at(int x, int y);
    }

    /** Sample the gaps between mouse events, even at minimum zoom (four-pixel node radius). */
    static void sweep(int x, int y, int endX, int endY, Sample sample) {
        int dx = endX - x, dy = endY - y;
        int steps = Math.max(1, (Math.max(Math.abs(dx), Math.abs(dy)) + 2) / 3);
        for (int i = 1; i <= steps; i++)
            sample.at(x + Math.round((float) dx * i / steps), y + Math.round((float) dy * i / steps));
    }

    void touch(Quest quest, Set<Quest> selection) {
        if (stroke.add(quest) && selection.contains(quest)) stroke.addAll(selection);
    }

    boolean preview(Quest quest, Quest hovered, Set<Quest> selection) {
        return stroke.contains(quest)
            || hovered != null && (quest == hovered || selection.contains(hovered) && selection.contains(quest));
    }

    void cancel() {
        stroke.clear();
    }

    JsonObject finish() {
        stroke.removeIf(q -> q.getShape() == shape && q.getBorderColor() == border && q.getSize() == size);
        if (stroke.isEmpty()) return null;
        JsonObject patch = new JsonObject();
        patch.addProperty(QuestSetting.SHAPE.key, shape.key);
        patch.addProperty(QuestSetting.BORDER_COLOR.key, border);
        patch.addProperty(QuestSetting.SIZE.key, size);
        JsonObject edit = BookEdits.updateQuests(stroke, patch);
        cancel();
        return edit;
    }
}
