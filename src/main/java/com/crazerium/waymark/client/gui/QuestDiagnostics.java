package com.crazerium.waymark.client.gui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.crazerium.waymark.item.ItemMissing;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.reward.ChoiceReward;
import com.crazerium.waymark.quest.reward.CommandReward;
import com.crazerium.waymark.quest.reward.CompleteQuestReward;
import com.crazerium.waymark.quest.reward.ItemReward;
import com.crazerium.waymark.quest.reward.KitReward;
import com.crazerium.waymark.quest.reward.UnknownReward;
import com.crazerium.waymark.quest.task.CraftTask;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemFilter;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.quest.task.KillTask;
import com.crazerium.waymark.quest.task.MetricTask;
import com.crazerium.waymark.quest.task.UnknownTask;
import com.crazerium.waymark.util.Ids;

/** Read-only checks on the editor's full book. No player progress or server commands are involved. */
final class QuestDiagnostics {

    static final class Issue {

        final String key;
        final Object detail;
        final boolean warning;

        Issue(String key, Object detail, boolean warning) {
            this.key = key;
            this.detail = detail;
            this.warning = warning;
        }
    }

    private final Map<Quest, List<Issue>> issues = new HashMap<>();

    QuestDiagnostics(QuestBook book) {
        List<Quest> quests = book.getAllQuests();
        Set<Quest> completedByReward = new HashSet<>();
        Map<Quest, List<Quest>> dependents = new HashMap<>();
        for (Quest quest : quests) {
            int number = 0;
            for (Task task : quest.getTasks()) {
                number++;
                String problem = checkTask(task);
                if (problem != null) add(quest, problem, number, false);
            }
            number = 0;
            for (Reward reward : quest.getRewards()) {
                number++;
                if (reward instanceof CompleteQuestReward) {
                    Quest target = ((CompleteQuestReward) reward).getTarget();
                    if (target == null || target == quest) add(quest, "target", number, false);
                    else completedByReward.add(target);
                } else {
                    String problem = checkReward(reward);
                    if (problem != null) add(quest, problem, number, false);
                }
            }
            for (long id : quest.getDependencyIds()) {
                Quest dependency = book.getQuest(id);
                if (dependency == null) add(quest, "dependency", Ids.format(id), true);
                else dependents.computeIfAbsent(dependency, k -> new ArrayList<>())
                    .add(quest);
            }
        }
        checkCycles(quests, dependents);
        for (Quest quest : quests) {
            if (quest.getTasks()
                .isEmpty() && !completedByReward.contains(quest)) add(quest, "no_tasks", "", true);
        }
    }

    List<Issue> issues(Quest quest) {
        return issues.getOrDefault(quest, Collections.emptyList());
    }

    private void add(Quest quest, String key, Object detail, boolean warning) {
        issues.computeIfAbsent(quest, k -> new ArrayList<>())
            .add(new Issue(key, detail, warning));
    }

    private static String checkTask(Task task) {
        if (task instanceof UnknownTask) return "unknown_task";
        if (task instanceof ItemTask) return checkFilter(((ItemTask) task).getFilter());
        if (task instanceof CraftTask) return checkFilter(((CraftTask) task).getFilter());
        if (task instanceof FluidTask && ((FluidTask) task).getFluid() == null) return "fluid";
        if (task instanceof MetricTask && ((MetricTask) task).metric()
            .isEmpty()) return "metric";
        if (task instanceof KillTask && ((KillTask) task).getEntity()
            .trim()
            .isEmpty()) return "entity";
        return null;
    }

    private static String checkFilter(ItemFilter filter) {
        if (!filter.getOreDict()
            .trim()
            .isEmpty()) return null;
        if (filter.getItems()
            .isEmpty()) return "empty_filter";
        for (ItemStack stack : filter.getItems()) if (missing(stack)) return "missing_item";
        return null;
    }

    private static boolean missing(ItemStack stack) {
        return stack == null || stack.getItem() == null || stack.getItem() instanceof ItemMissing;
    }

    private static String checkReward(Reward reward) {
        if (reward instanceof UnknownReward) return "unknown_reward";
        if (reward instanceof ItemReward && missing(((ItemReward) reward).getItem())) return "reward_item";
        if (reward instanceof CommandReward && ((CommandReward) reward).getCommand()
            .trim()
            .isEmpty()) return "command";
        if (reward instanceof KitReward) {
            List<List<ItemStack>> kits = ((KitReward) reward).getKits();
            if (kits.isEmpty()) return "empty_choices";
            for (List<ItemStack> kit : kits) {
                for (ItemStack stack : kit) if (missing(stack)) return "reward_item";
            }
        } else if (reward instanceof ChoiceReward) {
            List<ItemStack> choices = ((ChoiceReward) reward).getChoices();
            if (choices.isEmpty()) return "empty_choices";
            for (ItemStack stack : choices) if (missing(stack)) return "reward_item";
        }
        return null;
    }

    // Iterative Kosaraju traversal keeps long imported chains off the call stack. Only actual members of a
    // cycle are flagged. An ANY prerequisite or a completion reward can still provide a way into a cycle.
    private void checkCycles(List<Quest> quests, Map<Quest, List<Quest>> dependents) {
        Set<Quest> seen = new HashSet<>();
        Deque<Quest> order = new ArrayDeque<>();
        Deque<Quest> path = new ArrayDeque<>();
        Deque<Iterator<Quest>> edges = new ArrayDeque<>();
        for (Quest start : quests) {
            if (!seen.add(start)) continue;
            path.push(start);
            edges.push(
                start.getDependencies()
                    .iterator());
            while (!path.isEmpty()) {
                if (!edges.peek()
                    .hasNext()) {
                    order.push(path.pop());
                    edges.pop();
                    continue;
                }
                Quest next = edges.peek()
                    .next();
                if (seen.add(next)) {
                    path.push(next);
                    edges.push(
                        next.getDependencies()
                            .iterator());
                }
            }
        }
        seen.clear();
        List<Quest> component = new ArrayList<>();
        for (Quest start : order) {
            if (!seen.add(start)) continue;
            component.clear();
            path.push(start);
            while (!path.isEmpty()) {
                Quest quest = path.pop();
                component.add(quest);
                for (Quest next : dependents.getOrDefault(quest, Collections.emptyList())) {
                    if (seen.add(next)) path.push(next);
                }
            }
            if (component.size() > 1 || start.getDependencies()
                .contains(start)) {
                for (Quest quest : component) add(quest, "cycle", component.size(), true);
            }
        }
    }
}
