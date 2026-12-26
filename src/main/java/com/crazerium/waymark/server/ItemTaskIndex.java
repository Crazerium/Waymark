package com.crazerium.waymark.server;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.crazerium.waymark.quest.task.ItemFilter;
import com.crazerium.waymark.quest.task.ItemTask;

/** Match inventory and ME stacks by item or ore first, then check alternatives, metadata and NBT. */
final class ItemTaskIndex {

    private final Map<Item, List<ItemTask>> heldByItem = new HashMap<>();
    private final Map<Integer, List<ItemTask>> heldByOre = new HashMap<>();

    void clear() {
        heldByItem.clear();
        heldByOre.clear();
    }

    void add(ItemTask task) {
        ItemFilter filter = task.getFilter();
        if (!filter.getOreDict()
            .isEmpty()) {
            heldByOre.computeIfAbsent(OreDictionary.getOreID(filter.getOreDict()), k -> new ArrayList<>())
                .add(task);
            return;
        }
        for (ItemStack stack : filter.getItems()) heldByItem.computeIfAbsent(stack.getItem(), k -> new ArrayList<>())
            .add(task);
    }

    /** Adds {@code size} of this stack to every indexed task that wants it. */
    void count(Map<ItemTask, Long> found, Set<ItemTask> candidates, ItemStack stack, long size) {
        candidates.clear();
        List<ItemTask> byItem = heldByItem.get(stack.getItem());
        if (byItem != null) candidates.addAll(byItem);
        if (!heldByOre.isEmpty()) for (int ore : OreDictionary.getOreIDs(stack)) {
            List<ItemTask> byOre = heldByOre.get(ore);
            if (byOre != null) candidates.addAll(byOre);
        }
        for (ItemTask task : candidates) {
            if (task.getFilter()
                .matches(stack)) found.merge(task, size, Long::sum);
        }
    }
}
