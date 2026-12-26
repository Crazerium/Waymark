package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonObject;

class ChapterListTest {

    private final QuestBook book = new QuestBook();
    private final Chapter first = book.createChapter("Start");
    private final Chapter second = book.createChapter("Electricity");
    private final Chapter third = book.createChapter("ME");
    private final ChapterList list = new ChapterList(new HashMap<>());
    private final UUID author = UUID.randomUUID();
    private final EditHistory history = new EditHistory(book);

    @Test
    void oldBooksRemainFlatAndFoldingDoesNotChangeProgressOrReorderChapters() {
        list.refresh(book);
        assertEquals(
            3,
            list.rows()
                .size());
        assertSame(first, list.at(0).chapter);
        assertNull(list.at(-1));
        assertNull(list.at(3));
        history.apply(author, BookEdits.moveChapter(first, 0, "Main"));
        history.apply(author, BookEdits.moveChapter(second, 1, "Main"));
        history.apply(author, BookEdits.moveChapter(third, 2, "Logistics"));
        list.refresh(book);
        assertTrue(
            list.at(0)
                .header());
        assertSame(second, list.at(2).chapter);
        assertEquals(
            4,
            list.rows()
                .size());
        int before = book.getVersion();
        list.setOpen("Main", false);
        assertEquals(
            2,
            list.rows()
                .size());
        assertTrue(
            list.at(0)
                .hasReward(Collections.singleton(second)));
        assertEquals(2, list.reveal(third));
        assertEquals(2, list.at(2).index);
        assertSame(third, list.at(2).chapter);
        assertEquals(before, book.getVersion());
        assertFalse(list.isOpen("Main"));
    }

    @Test
    void movesAndRenameAreReversibleAndSurviveSync() {
        history.apply(author, BookEdits.moveChapter(first, 0, "Main"));
        history.apply(author, BookEdits.moveChapter(third, 2, "Main"));
        history.apply(author, BookEdits.moveChapter(second, 1, "Power"));
        list.refresh(book);
        assertEquals(2, list.at(2).index);
        assertThrows(
            IllegalArgumentException.class,
            () -> history.apply(author, BookEdits.renameGroup("Main", "Power")));
        assertEquals("Main", first.getGroup());
        history.apply(author, BookEdits.renameGroup("Main", "Stages"));
        assertEquals("Stages", third.getGroup());
        QuestBook copy = BookSync.read(BookSync.write(book));
        assertEquals(
            "Stages",
            copy.getChapters()
                .get(0)
                .getGroup());
        assertEquals(
            third.getId(),
            copy.getChapters()
                .get(2)
                .getId());
        history.apply(author, BookEdits.history(false));
        assertEquals("Main", first.getGroup());
        assertEquals("Main", third.getGroup());
        history.apply(author, BookEdits.history(true));
        assertEquals("Stages", first.getGroup());
        history.apply(author, BookEdits.moveChapter(first, 2, ""));
        assertTrue(
            first.getGroup()
                .isEmpty());
        history.apply(author, BookEdits.history(false));
        assertEquals("Stages", first.getGroup());
        assertSame(
            first,
            book.getChapters()
                .get(0));
    }

    @Test
    void serverAssignedChapterKeepsItsGroupThroughUndoAndRedo() {
        JsonObject op = BookEdits.createChapter("New page", "Group");
        op.addProperty("filename", "new_page");
        op.addProperty("id", Ids.format(book.newId()));
        history.apply(author, op);
        Chapter page = book.getChapters()
            .get(3);
        assertEquals("Group", page.getGroup());
        assertEquals(
            "Group",
            page.properties()
                .get("group")
                .getAsString());
        history.apply(author, BookEdits.history(false));
        assertEquals(
            3,
            book.getChapters()
                .size());
        history.apply(author, BookEdits.history(true));
        assertEquals(
            "Group",
            book.getChapters()
                .get(3)
                .getGroup());
    }
}
