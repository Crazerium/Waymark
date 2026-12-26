package com.crazerium.waymark.client;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.crazerium.waymark.network.MessageTrackedQuests;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.util.Ids;

/** Ordered by pin time. Quest instances can be replaced during resync or undo. */
final class QuestPins {

    private final Set<Long> pins = new LinkedHashSet<>();

    QuestPins(String[] saved) {
        for (String value : saved) {
            long id = Ids.parse(value);
            if (id != Ids.NONE) pins.add(id);
            if (full()) break;
        }
    }

    static boolean eligible(Quest quest, TeamProgress progress) {
        return quest != null && QuestState.isVisible(quest, progress)
            && (!progress.isCompleted(quest) || quest.isRepeatable());
    }

    boolean full() {
        return pins.size() >= MessageTrackedQuests.LIMIT;
    }

    int size() {
        return pins.size();
    }

    boolean contains(Quest quest) {
        return pins.contains(quest.getId());
    }

    boolean toggle(Quest quest, TeamProgress progress) {
        if (pins.remove(quest.getId())) return true;
        return !full() && eligible(quest, progress) && pins.add(quest.getId());
    }

    List<Quest> resolve(QuestBook book, TeamProgress progress) {
        List<Quest> result = new ArrayList<>();
        for (Iterator<Long> it = pins.iterator(); it.hasNext();) {
            Quest quest = book.getQuest(it.next());
            if (eligible(quest, progress)) result.add(quest);
            else it.remove();
        }
        return result;
    }

    String[] save() {
        return pins.stream()
            .map(Ids::format)
            .toArray(String[]::new);
    }

    static long[] stockIds(List<Quest> quests, TeamProgress team) {
        if (quests.isEmpty() || !team.hasMeLink()) return new long[0];
        return quests.stream()
            .filter(team::canProgress)
            .filter(quest -> needsStock(quest, team))
            .mapToLong(Quest::getId)
            .toArray();
    }

    private static boolean needsStock(Quest quest, TeamProgress team) {
        for (Task task : quest.getTasks()) {
            if ((task instanceof ItemTask || task instanceof FluidTask) && !team.isComplete(task)) return true;
        }
        return false;
    }
}
