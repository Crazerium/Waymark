package com.crazerium.waymark.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;

import com.crazerium.waymark.network.MessageHudStock;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;

/** Per ME refresh. Manual hand-ins must never enter the index used to grant automatic progress. */
final class HudStock {

    private final Map<ItemTask, Long> manual = new HashMap<>();
    private final Set<ItemTask> candidates = new HashSet<>();
    private final ItemTaskIndex index = new ItemTaskIndex();

    List<Task> include(QuestBook book, TeamProgress team, long[] pins) {
        List<Task> tasks = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (long id : pins) {
            if (!seen.add(id)) continue;
            Quest quest = book.getQuest(id);
            if (quest == null || !team.canProgress(quest)
                || quest.getVisibility() != Visibility.ALWAYS && quest.getVisibility() != Visibility.UNLOCKED) continue;
            for (Task task : quest.getTasks()) {
                if (team.isComplete(task) || !(task instanceof ItemTask || task instanceof FluidTask)) continue;
                if (task instanceof ItemTask && ((ItemTask) task).isConsume()) {
                    ItemTask item = (ItemTask) task;
                    if (manual.putIfAbsent(item, 0L) == null) index.add(item);
                }
                tasks.add(task);
                if (tasks.size() == MessageHudStock.LIMIT) return tasks;
            }
        }
        return tasks;
    }

    void count(ItemStack stack, long size) {
        if (!manual.isEmpty()) index.count(manual, candidates, stack, size);
    }

    /** A missing value means the monitor was unreachable. Zero means the monitor was read and the item was absent. */
    Map<Long, Long> snapshot(List<Task> tasks, Map<ItemTask, Long> detected, Map<Fluid, Long> fluids) {
        Map<Long, Long> result = new HashMap<>();
        for (Task task : tasks) {
            if (task instanceof ItemTask && detected != null) {
                ItemTask item = (ItemTask) task;
                result.put(task.getId(), (item.isConsume() ? manual : detected).getOrDefault(item, 0L));
            } else if (task instanceof FluidTask && fluids != null) {
                Fluid fluid = ((FluidTask) task).getFluid();
                if (fluid != null) result.put(task.getId(), fluids.getOrDefault(fluid, 0L));
            }
        }
        return result;
    }
}
