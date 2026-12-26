package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestShape;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class QuestBrushTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Paint");
    private final Quest source = book.createChapter("Source")
        .createQuest(0, 0);
    private final Quest a = chapter.createQuest(1, 0);
    private final Quest b = chapter.createQuest(2, 0);
    private final Quest c = chapter.createQuest(3, 0);
    private final Set<Quest> selected = new LinkedHashSet<>(Arrays.asList(a, b));

    @Test
    void oneStrokeAcrossASelectionAndAnotherQuestOnlyChangesAppearance() {
        JsonObject style = new JsonObject();
        style.addProperty("shape", "hexagon");
        style.addProperty("border_color", 0x1166DD);
        BookEdits.apply(book, BookEdits.updateQuests(Collections.singleton(source), style));
        source.setSize(0.375);
        a.setTitle("Keep");
        a.setOptional(true);
        a.addDependency(c);
        BookEdits.apply(book, BookEdits.lineStyle(a, c, new LineStyle(LineStyle.Kind.CURVED, 0, 4)));
        b.setSize(2);
        b.addReward(BuiltinTypes.XP_REWARD);
        c.addTask(BuiltinTypes.CHECKMARK_TASK);
        JsonObject before = BookSync.write(book);
        QuestBrush brush = new QuestBrush(source);
        assertTrue(brush.preview(b, a, selected));
        assertFalse(brush.preview(c, a, selected));
        brush.touch(a, selected);
        brush.touch(c, selected);
        brush.touch(a, selected);
        assertTrue(brush.preview(b, null, selected));
        assertEquals(before, BookSync.write(book));
        JsonObject op = brush.finish();
        assertEquals(
            3,
            op.getAsJsonArray("quests")
                .size());
        assertEquals(
            3,
            op.getAsJsonObject("settings")
                .entrySet()
                .size());
        assertFalse(brush.preview(a, null, selected));

        EditHistory history = new EditHistory(book);
        UUID author = UUID.randomUUID();
        QuestBook client = BookSync.read(before);
        EditHistory.replay(
            client,
            new JsonParser().parse(history.apply(author, op).edit.toString())
                .getAsJsonObject());
        for (Quest q : chapter.getQuests()) {
            assertEquals(QuestShape.HEXAGON, q.getShape());
            assertEquals(0x1166DD, q.getBorderColor());
            assertEquals(0.375, q.getSize());
        }
        assertTrue(a.isOptional());
        assertEquals("Keep", a.getTitle());
        assertEquals(LineStyle.Kind.CURVED, a.getLineStyle(c).kind);
        assertEquals(
            1,
            b.getRewards()
                .size());
        assertEquals(
            1,
            c.getTasks()
                .size());
        JsonObject after = BookSync.write(book);
        assertEquals(after, BookSync.write(client));
        EditHistory.replay(client, history.apply(author, BookEdits.history(false)).edit);
        assertEquals(before, BookSync.write(book));
        assertEquals(before, BookSync.write(client));
        EditHistory.replay(client, history.apply(author, BookEdits.history(true)).edit);
        assertEquals(after, BookSync.write(book));
        assertEquals(after, BookSync.write(client));
    }

    @Test
    void brushIsASnapshotAndCancelledOrIdenticalStrokesSendNothing() {
        QuestBrush brush = new QuestBrush(source);
        source.setSize(2);
        brush.touch(a, selected);
        assertNull(brush.finish());
        a.setSize(2.5);
        brush.touch(b, selected);
        brush.cancel();
        assertNull(brush.finish());
        brush.touch(a, selected);
        JsonObject op = brush.finish();
        assertEquals(
            1,
            op.getAsJsonArray("quests")
                .size());
        BookEdits.apply(book, op);
        assertEquals(1, a.getSize());
        assertEquals(Quest.AUTO_COLOR, a.getBorderColor());
    }

    @Test
    void fastReverseStrokeTouchesIntermediateQuestsAndItsEndpoint() {
        Set<Integer> hits = new LinkedHashSet<>();
        QuestBrush.sweep(106, 20, 6, 70, (x, y) -> {
            if (QuestShape.DIAMOND.contains(x - 56, y - 45, 4)) hits.add(1);
            if (QuestShape.CIRCLE.contains(x - 26, y - 60, 4)) hits.add(2);
            if (x == 6 && y == 70) hits.add(3);
        });
        assertEquals(Arrays.asList(1, 2, 3), new java.util.ArrayList<>(hits));
    }

    @Test
    void arbitrarySizesCannotBeInjectedAsImportedSizes() {
        for (String size : Arrays.asList("0", "-1", "0.375", "'1'", "1e400")) {
            JsonObject settings = new JsonParser().parse("{'size':" + size + "}")
                .getAsJsonObject();
            assertThrows(
                IllegalArgumentException.class,
                () -> BookEdits.apply(book, BookEdits.updateQuests(selected, settings)));
        }
    }
}
