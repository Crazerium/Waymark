package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.quest.MapDecoration.Kind;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class MapDecorationTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Map");
    private final Quest a = chapter.createQuest(0.1, 0.2);
    private final Quest b = chapter.createQuest(3, 1);
    private final UUID author = UUID.randomUUID();
    private final EditHistory history = new EditHistory(book);
    private QuestBook client;

    private JsonObject wire(JsonObject edit) {
        return new JsonParser().parse(edit.toString())
            .getAsJsonObject();
    }

    private EditHistory.Result apply(JsonObject op) {
        if (client == null) client = BookSync.read(wire(BookSync.write(book)));
        assertTrue(MessageEditRequest.fits(op));
        EditHistory.Result result = history.apply(author, wire(op));
        assertNotNull(result.edit, result.feedback);
        EditHistory.replay(client, wire(result.edit));
        assertEquals(BookSync.write(book), BookSync.write(client));
        return result;
    }

    private JsonObject add(MapDecoration item) {
        return BookEdits.decoration(
            chapter,
            chapter.getDecorations()
                .size(),
            null,
            item,
            false);
    }

    private void roundTrip(JsonObject op) {
        JsonObject before = BookSync.write(book);
        apply(op);
        JsonObject after = BookSync.write(book);
        apply(BookEdits.history(false));
        assertEquals(before, BookSync.write(book));
        apply(BookEdits.history(true));
        assertEquals(after, BookSync.write(book));
    }

    @Test
    void decorationsSurviveStorageUpdatesAndUndoInDrawOrder(@TempDir File directory) throws IOException {
        assertFalse(
            chapter.toJson()
                .has("decorations"));
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        MapDecoration text = MapDecoration.create(Kind.TEXT, -4, 1, "&lЭлектроника");
        MapDecoration image = MapDecoration.create(Kind.IMAGE, 5, 6, "logo.png");
        MapDecoration arrow = MapDecoration.create(Kind.ARROW, 0, 3, "")
            .bounds(0, 3, -2, -3);
        roundTrip(add(text));
        roundTrip(add(image));
        roundTrip(add(arrow));
        roundTrip(add(MapDecoration.create(Kind.LINE, 1, 2, "")));
        roundTrip(BookEdits.decoration(chapter, 1, image, null, false));
        assertEquals(
            Kind.ARROW,
            chapter.getDecorations()
                .get(1).kind);
        roundTrip(BookEdits.decoration(chapter, 0, text, text.style("Updated", 0x123456, 70, 2.5), false));
        apply(BookEdits.backgrounds(chapter, Collections.singletonList(new ChapterImage("sky.png", 0, 0, 8, 60))));
        JsonObject rename = chapter.properties();
        rename.addProperty("title", "Renamed");
        apply(BookEdits.updateChapter(chapter, rename));
        EditHistory.Result result = apply(add(image));
        storage.saveChapters(book, result.changed);
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
        roundTrip(BookEdits.deleteChapter(chapter));
    }

    @Test
    void groupMoveRestoresOnlyOriginalMembersWithExactPositions(@TempDir File directory) throws IOException {
        b.setSize(2);
        b.addDependency(a);
        Quest other = chapter.createQuest(10, -5);
        Chapter another = book.createChapter("Other");
        Quest external = another.createQuest(0, 0);
        chapter.addLink(external, 1, 0);
        MapDecoration group = MapDecoration.frame(Arrays.asList(a, b), "Tier 1");
        assertTrue(group.contains(a));
        assertTrue(group.contains(b));
        assertFalse(group.contains(other));
        assertTrue(group.x + group.w > 4);
        apply(add(group));
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        JsonObject before = BookSync.write(book);
        MapDecoration moved = group.bounds(group.x + 10, group.y - 5, group.w, group.h);
        EditHistory.Result move = apply(BookEdits.decoration(chapter, 0, group, moved, true));
        assertEquals(Collections.singleton(chapter), move.changed);
        storage.saveChapters(book, move.changed);
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
        assertEquals(10.1, a.getX());
        assertEquals(-4, b.getY());
        assertEquals(Collections.singletonList(a), b.getDependencies());
        assertTrue(moved.contains(other));
        assertEquals(10, other.getX());
        assertEquals(0, external.getX());
        assertEquals(
            1,
            chapter.getLinks()
                .get(0)
                .getX());
        EditHistory.Result undo = apply(BookEdits.history(false));
        storage.saveChapters(book, undo.changed);
        assertEquals(before, BookSync.write(storage.load()));
        assertEquals(before, BookSync.write(book));
        apply(BookEdits.history(true));
        assertEquals(10.1, a.getX());
        roundTrip(BookEdits.decoration(chapter, 0, moved, group, false));
        assertEquals(10.1, a.getX());
        roundTrip(BookEdits.decoration(chapter, 0, group, null, false));
        assertEquals(
            3,
            chapter.getQuests()
                .size());
        assertEquals(Collections.singletonList(a), b.getDependencies());
    }

    @Test
    void invalidOrStaleEditsNeverPartiallyMoveAGroup() {
        MapDecoration frame = MapDecoration.create(Kind.GROUP, 0, 0, "Area");
        apply(add(frame));
        JsonObject before = BookSync.write(book);
        MapDecoration resized = frame.bounds(1, 2, 9, 6);
        MapDecoration outside = frame.bounds(99999, 0, frame.w, frame.h);
        for (JsonObject invalid : Arrays.asList(
            BookEdits.decoration(chapter, 0, frame, outside, true),
            BookEdits.decoration(chapter, 0, frame, resized, true),
            BookEdits.decoration(chapter, 0, resized, null, false),
            BookEdits.decoration(chapter, 1, frame, null, false),
            BookEdits.decoration(chapter, -1, null, resized, false))) {
            assertThrows(IllegalArgumentException.class, () -> history.apply(author, invalid));
            assertEquals(before, BookSync.write(book));
        }
        JsonObject bad = add(resized);
        bad.getAsJsonObject("after")
            .addProperty("opacity", 70.5);
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, bad));
        apply(BookEdits.history(false));
        assertTrue(
            chapter.getDecorations()
                .isEmpty());
    }

    @Test
    void malformedDecorationsDoNotHideQuestsOrOtherLayers() {
        assertThrows(IllegalArgumentException.class, () -> MapDecoration.create(Kind.IMAGE, 0, 0, "../bad.png"));
        assertThrows(IllegalArgumentException.class, () -> MapDecoration.create(Kind.TEXT, Double.NaN, 0, "x"));
        assertThrows(IllegalArgumentException.class, () -> MapDecoration.create(Kind.TEXT, 1, 1, "  "));
        MapDecoration line = MapDecoration.create(Kind.LINE, 0, 0, "");
        assertThrows(IllegalArgumentException.class, () -> line.bounds(0, 0, 0, 0));
        apply(add(line));
        JsonObject data = chapter.toJson();
        JsonObject malformed = line.toJson();
        malformed.addProperty("kind", "future_kind");
        data.getAsJsonArray("decorations")
            .add(malformed);
        data.getAsJsonArray("decorations")
            .add(new JsonObject());
        Chapter restored = Chapter.fromJson(new QuestBook(), chapter.getFilename(), data);
        assertEquals(chapter.toJson(), restored.toJson());
    }
}
