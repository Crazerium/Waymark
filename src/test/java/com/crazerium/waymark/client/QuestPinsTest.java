package com.crazerium.waymark.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.network.MessageTrackedQuests;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.util.Ids;

class QuestPinsTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Test");
    private final TeamProgress team = new TeamProgress(UUID.randomUUID());
    private final QuestPins pins = new QuestPins(new String[0]);

    @Test
    void personalProfilesAreScopedToTheServerOrSave() {
        UUID player = UUID.randomUUID();
        String id = QuestTracker.profile(player, "save:test");
        assertEquals(id, QuestTracker.profile(player, "save:test"));
        assertNotEquals(id, QuestTracker.profile(player, "server:test"));
        assertNotEquals(id, QuestTracker.profile(UUID.randomUUID(), "save:test"));
    }

    @Test
    void preservesOrderAfterReloadAndResolvesTheLatestBook() {
        Quest a = chapter.createQuest(0, 0), b = chapter.createQuest(1, 0);
        pins.toggle(b, team);
        pins.toggle(a, team);
        QuestPins restored = new QuestPins(pins.save());
        assertEquals(Arrays.asList(b, a), restored.resolve(book, team));
        QuestBook copy = BookSync.read(BookSync.write(book));
        assertSame(
            copy.getQuest(b.getId()),
            restored.resolve(copy, team)
                .get(0));
        chapter.removeQuest(b);
        assertEquals(Collections.singletonList(a), restored.resolve(book, team));
        assertArrayEquals(new String[] { Ids.format(a.getId()) }, restored.save());
    }

    @Test
    void onlySubscribeForUnfinishedStockTasksThatCanProgress() {
        Quest a = chapter.createQuest(0, 0), b = chapter.createQuest(1, 0), c = chapter.createQuest(2, 0);
        Task item = a.addTask(BuiltinTypes.ITEM_TASK);
        b.addTask(BuiltinTypes.CRAFT_TASK);
        c.addTask(BuiltinTypes.FLUID_TASK);
        c.addDependency(a);
        pins.toggle(a, team);
        pins.toggle(b, team);
        pins.toggle(c, team);
        assertEquals(0, QuestPins.stockIds(pins.resolve(book, team), team).length);
        team.setMeLink(new int[4]);
        assertArrayEquals(new long[] { a.getId() }, QuestPins.stockIds(pins.resolve(book, team), team));
        team.setProgress(item.getId(), 1);
        assertEquals(0, QuestPins.stockIds(pins.resolve(book, team), team).length);
        team.setCompleted(a.getId(), 1);
        assertArrayEquals(new long[] { c.getId() }, QuestPins.stockIds(pins.resolve(book, team), team));
    }

    @Test
    void ignoresGarbageAndDuplicatesAndAllowsUnpinningAtLimit() {
        Quest first = chapter.createQuest(0, 0);
        String id = Ids.format(first.getId());
        QuestPins restored = new QuestPins(new String[] { "?", "0", id, id });
        assertEquals(1, restored.size());
        for (int i = 1; i < MessageTrackedQuests.LIMIT; i++)
            assertTrue(restored.toggle(chapter.createQuest(i, 0), team));
        Quest next = chapter.createQuest(20, 0);
        assertTrue(restored.full());
        assertFalse(restored.toggle(next, team));
        assertTrue(restored.toggle(first, team));
        assertTrue(restored.toggle(next, team));
        assertFalse(restored.contains(first));
    }

    @Test
    void onlyRemovesOrdinaryCompletionsAndHiddenQuests() {
        Quest a = chapter.createQuest(0, 0), b = chapter.createQuest(1, 0), c = chapter.createQuest(2, 0);
        b.setRepeatable(true);
        c.addDependency(a);
        c.setVisibility(Visibility.UNLOCKED);
        assertFalse(pins.toggle(c, team));
        pins.toggle(a, team);
        pins.toggle(b, team);
        team.setCompleted(a.getId(), 1);
        team.setCompleted(b.getId(), 2);
        assertTrue(pins.toggle(c, team));
        assertEquals(Arrays.asList(b, c), pins.resolve(book, team));
        assertFalse(pins.toggle(a, team));
        team.resetQuest(b);
        c.setVisibility(Visibility.NEVER);
        assertEquals(Collections.singletonList(b), pins.resolve(book, team));
    }
}
