package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.client.gui.HudLayout.Row;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Task;

class HudLayoutTest {

    private final Chapter chapter = new QuestBook().createChapter("Test");
    private final Quest quest = chapter.createQuest(0, 0);
    private final TeamProgress team = new TeamProgress(UUID.randomUUID());

    @Test
    void longQuestsRepeatTheHeaderAndKeepEveryTaskOnce() {
        team.setMeLink(new int[4]);
        for (int i = 0; i < 13; i++) {
            quest.addTask(BuiltinTypes.ITEM_TASK)
                .setOptional(i % 2 == 0);
            quest.addTask(BuiltinTypes.CHECKMARK_TASK);
        }
        for (int height = 50; height < 300; height++) {
            List<Task> shown = new ArrayList<>();
            for (List<Row> page : HudLayout.pages(Collections.singletonList(quest), team, height, false)) {
                assertTrue(page.size() > 1);
                assertNull(page.get(0).task);
                assertSame(quest, page.get(0).quest);
                int used = 0;
                for (Row row : page) {
                    used += row.height;
                    if (row.task != null) shown.add(row.task);
                }
                assertTrue(used <= height);
            }
            assertEquals(quest.getTasks(), shown);
        }
    }

    @Test
    void shortQuestsStayTogetherAndCompactModeOnlyShowsHeaders() {
        Quest second = chapter.createQuest(1, 0);
        quest.addTask(BuiltinTypes.ITEM_TASK);
        second.addTask(BuiltinTypes.CRAFT_TASK);
        second.addTask(BuiltinTypes.KILL_TASK);
        List<Quest> pins = Arrays.asList(quest, second);
        List<List<Row>> pages = HudLayout.pages(pins, team, 80, false);
        assertEquals(2, pages.size());
        assertEquals(
            2,
            pages.get(0)
                .size());
        assertEquals(
            3,
            pages.get(1)
                .size());
        pages = HudLayout.pages(pins, team, 80, true);
        assertEquals(1, pages.size());
        assertEquals(
            2,
            pages.get(0)
                .size());
        assertNull(
            pages.get(0)
                .get(1).task);
    }

    @Test
    void stockRowsOnlyForIncompleteItemsAndFluidsWhileLinkedAndUnlocked() {
        quest.addTask(BuiltinTypes.ITEM_TASK);
        quest.addTask(BuiltinTypes.FLUID_TASK);
        quest.addTask(BuiltinTypes.CRAFT_TASK);
        Task done = quest.addTask(BuiltinTypes.ITEM_TASK);
        team.setProgress(done.getId(), 1);
        List<Quest> pins = Collections.singletonList(quest);
        assertFalse(
            HudLayout.pages(pins, team, 200, false)
                .get(0)
                .get(1).stock);
        team.setMeLink(new int[4]);
        List<Row> rows = HudLayout.pages(pins, team, 200, false)
            .get(0);
        assertTrue(rows.get(1).stock);
        assertTrue(rows.get(2).stock);
        assertFalse(rows.get(3).stock);
        assertFalse(rows.get(4).stock);
        quest.addDependency(chapter.createQuest(1, 0));
        assertFalse(
            HudLayout.pages(pins, team, 200, false)
                .get(0)
                .get(1).stock);
        team.setCompleted(quest.getId(), 1);
        assertEquals(
            1,
            HudLayout.pages(pins, team, 200, false)
                .get(0)
                .size());
    }

    @Test
    void formatsLargeCountsWithoutOverflowOrRoundingUp() {
        assertEquals("9999", HudLayout.amount(9999));
        assertEquals("10k", HudLayout.amount(10000));
        assertEquals("999.9k", HudLayout.amount(999999));
        assertEquals("1M", HudLayout.amount(1000000));
        assertEquals("9.2E", HudLayout.amount(Long.MAX_VALUE));
    }
}
