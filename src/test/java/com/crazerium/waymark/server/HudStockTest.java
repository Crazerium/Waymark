package com.crazerium.waymark.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;

class HudStockTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Test");
    private final Quest quest = chapter.createQuest(0, 0);
    private final TeamProgress team = new TeamProgress(UUID.randomUUID());
    private final HudStock hud = new HudStock();

    private List<Task> include(Quest q) {
        return hud.include(book, team, new long[] { q.getId() });
    }

    @Test
    void handInsRespectAlternativesMetadataAndNbtWithoutAdvancingProgress() {
        Item material = new Item();
        ItemStack a = new ItemStack(material, 1, 3).setStackDisplayName("A");
        ItemStack b = new ItemStack(material, 1, 4).setStackDisplayName("B");
        ItemTask submit = quest.addTask(BuiltinTypes.ITEM_TASK);
        submit.setCount(100);
        submit.getFilter()
            .setMatchNbt(true);
        submit.getFilter()
            .setItems(Arrays.asList(a, b, a));
        team.setProgress(submit.getId(), 5);
        ItemTask detect = quest.addTask(BuiltinTypes.ITEM_TASK);
        detect.setConsume(false);
        detect.getFilter()
            .setItems(Collections.singletonList(a));
        List<Task> tasks = hud.include(book, team, new long[] { quest.getId(), quest.getId() });
        assertEquals(Arrays.asList(submit, detect), tasks);
        include(quest);
        hud.count(a, 12);
        hud.count(b, 27);
        hud.count(new ItemStack(material, 1, 4), 500);
        hud.count(new ItemStack(material, 1, 5).setStackDisplayName("A"), 500);
        Map<ItemTask, Long> automatic = new HashMap<>();
        ItemTaskIndex index = new ItemTaskIndex();
        index.add(detect);
        index.count(automatic, new HashSet<>(), a, 12);
        Map<Long, Long> snapshot = hud.snapshot(tasks, automatic, null);
        assertEquals(39L, snapshot.get(submit.getId()));
        assertEquals(12L, snapshot.get(detect.getId()));
        assertFalse(automatic.containsKey(submit));
        assertEquals(5L, team.getProgress(submit));
        assertEquals(1, a.stackSize);
    }

    @Test
    void lockedHiddenFinishedAndInvalidPinsDoNotReturnStock() {
        Task active = quest.addTask(BuiltinTypes.ITEM_TASK);
        quest.addTask(BuiltinTypes.CHECKMARK_TASK);
        quest.addTask(BuiltinTypes.CRAFT_TASK);
        Task done = quest.addTask(BuiltinTypes.ITEM_TASK);
        team.setProgress(done.getId(), 1);
        Quest locked = chapter.createQuest(1, 0);
        locked.addDependency(quest);
        locked.addTask(BuiltinTypes.ITEM_TASK);
        Quest hidden = chapter.createQuest(2, 0);
        hidden.setVisibility(Visibility.NEVER);
        hidden.addTask(BuiltinTypes.ITEM_TASK);
        assertEquals(
            Collections.singletonList(active),
            hud.include(book, team, new long[] { 0, hidden.getId(), locked.getId(), active.getId(), quest.getId() }));
        team.setCompleted(quest.getId(), 1);
        assertTrue(include(quest).isEmpty());
        assertEquals(1, include(locked).size());
    }

    @Test
    void eachViewerOnlyReceivesTheirTasksAndZeroIsDifferentFromUnavailable() {
        Quest other = chapter.createQuest(1, 0);
        ItemTask a = quest.addTask(BuiltinTypes.ITEM_TASK);
        ItemTask b = other.addTask(BuiltinTypes.ITEM_TASK);
        ItemStack stack = new ItemStack(new Item());
        a.getFilter()
            .setItems(Collections.singletonList(stack));
        List<Task> first = include(quest), second = include(other);
        hud.count(stack, 12_000_000_000L);
        assertEquals(
            Collections.singletonMap(a.getId(), 12_000_000_000L),
            hud.snapshot(first, Collections.emptyMap(), null));
        assertEquals(Collections.singletonMap(b.getId(), 0L), hud.snapshot(second, Collections.emptyMap(), null));
        assertTrue(
            hud.snapshot(first, null, null)
                .isEmpty());
    }

    @Test
    void fluidsUseMillibucketsIndependentOfItemMonitorAvailability() {
        Fluid water = new Fluid("water");
        FluidTask fluid = new FluidTask(quest, 51) {

            @Override
            public Fluid getFluid() {
                return water;
            }
        };
        List<Task> tasks = Collections.singletonList(fluid);
        assertEquals(
            Collections.singletonMap(51L, 4000L),
            hud.snapshot(tasks, null, Collections.singletonMap(water, 4000L)));
        assertEquals(Collections.singletonMap(51L, 0L), hud.snapshot(tasks, null, Collections.emptyMap()));
        assertTrue(
            hud.snapshot(tasks, Collections.emptyMap(), null)
                .isEmpty());
        assertEquals(0, team.getProgress(fluid));
    }
}
