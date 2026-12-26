package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class QuestShapeTest {

    @Test
    void pickingAndConnectionsFollowTheDrawnEdges() {
        for (QuestShape shape : QuestShape.values()) {
            assertEquals(shape, QuestShape.fromKey(shape.key));
            assertTrue(shape.contains(0, 0, 11));
            for (int i = 0; i < shape.sides(); i++) {
                for (double t : new double[] { 0, 0.25, 0.5, 0.75 }) {
                    double x = 11 * (shape.x(i) * (1 - t) + shape.x(i + 1) * t);
                    double y = 11 * (shape.y(i) * (1 - t) + shape.y(i + 1) * t);
                    double length = Math.hypot(x, y);
                    assertEquals(length, shape.reach(x / length, y / length, 11), 1e-8, shape.key);
                    assertTrue(shape.contains(0.99 * x, 0.99 * y, 11), shape.key);
                    assertFalse(shape.contains(1.01 * x, 1.01 * y, 11), shape.key);
                }
            }
            for (int x : new int[] { -1, 1 }) for (int y : new int[] { -1, 1 }) {
                assertTrue(shape.contains(x * shape.iconScale, y * shape.iconScale, 1), shape.key);
            }
        }
        assertFalse(QuestShape.DIAMOND.contains(7, 7, 11));
        assertFalse(QuestShape.STAR.contains(0, 9, 11));
        assertTrue(QuestShape.STAR.contains(0, -10, 11));
    }

    @Test
    void legacyAndUnknownStylesDefaultToStateColoredSquares() {
        QuestBook book = new QuestBook();
        Quest q = book.createChapter("Page")
            .createQuest(0, 0);
        JsonObject original = q.toJson();
        assertFalse(original.has("shape"));
        assertFalse(original.has("border_color"));
        JsonObject bad = q.toJson();
        bad.addProperty("shape", "other");
        bad.addProperty("border_color", 0x1000000);
        q.reload(bad);
        assertEquals(original, q.toJson());
    }

    @Test
    void colorOnlyEditsAndCopiesKeepShapeAndQuestContent() {
        QuestBook book = new QuestBook();
        Chapter chapter = book.createChapter("Page");
        Quest q = chapter.createQuest(2, 1);
        q.setTitle("Ore");
        q.setShape(QuestShape.CIRCLE);
        for (int rgb : new int[] { 0, 0xFFFFFF, 0x012345 }) {
            JsonObject color = new JsonObject();
            color.addProperty("border_color", rgb);
            BookEdits.apply(book, BookEdits.updateQuests(Collections.singleton(q), color));
            assertEquals(QuestShape.CIRCLE, q.getShape());
            assertEquals(rgb, q.getBorderColor());
        }
        JsonObject copy = BookEdits.group(BookEdits.COPY_QUESTS, Collections.singleton(q), chapter, 1, 0);
        QuestCopies.assignIds(book, copy);
        BookEdits.apply(book, copy);
        Quest clone = chapter.getQuests()
            .get(1);
        assertEquals("Ore", clone.getTitle());
        assertEquals(0x012345, clone.getBorderColor());
        assertEquals(QuestShape.CIRCLE, clone.getShape());
    }
}
