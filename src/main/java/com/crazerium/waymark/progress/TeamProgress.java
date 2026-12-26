package com.crazerium.waymark.progress;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Quest progress shared by a team. Task progress and completed quests belong to the team; claimed rewards are
 * tracked per player so every member gets their own rewards. Until teams exist, each player is a team of one whose
 * id is the player's UUID.
 */
public class TeamProgress {

    private final UUID id;
    private final Map<Long, Long> taskProgress = new HashMap<>();
    /** Quest id to completion time (epoch millis). */
    private final Map<Long, Long> completed = new HashMap<>();
    private final Map<UUID, Set<Long>> claimed = new HashMap<>();
    /** How many times each quest was completed; repeatable quests count up, others stay at 1. */
    private final Map<Long, Integer> times = new HashMap<>();
    /** The bound ME network: an AE2 device at {dimension, x, y, z}, or null. */
    private int[] meLink;
    private boolean dirty;
    /** Changes with every change of progress, so the client can cache what it computes from it. */
    private int version;

    public TeamProgress(UUID id) {
        this.id = id;
    }

    public UUID getId() {
        return id;
    }

    public long getProgress(Task task) {
        Long value = taskProgress.get(task.getId());
        return value == null ? 0 : value;
    }

    public void setProgress(long taskId, long value) {
        if (value <= 0) taskProgress.remove(taskId);
        else taskProgress.put(taskId, value);
        markDirty();
    }

    public boolean isComplete(Task task) {
        return getProgress(task) >= task.getMaxProgress();
    }

    public boolean isCompleted(Quest quest) {
        return completed.containsKey(quest.getId());
    }

    public void setCompleted(long questId, long time) {
        completed.put(questId, time);
        times.merge(questId, 1, Integer::sum);
        markDirty();
    }

    /** When the quest was completed (epoch millis), or -1 if it is not completed right now. */
    public long getCompletedTime(Quest quest) {
        Long time = completed.get(quest.getId());
        return time == null ? -1 : time;
    }

    public int getTimesCompleted(Quest quest) {
        Integer n = times.get(quest.getId());
        return n == null ? 0 : n;
    }

    /** Completed now, or at least once before a repeatable quest was reset. This is what dependencies check. */
    public boolean hasEverCompleted(Quest quest) {
        return isCompleted(quest) || getTimesCompleted(quest) > 0;
    }

    /** Makes a repeatable quest doable again: clears its completion, task progress and every member's claims. */
    public void resetQuest(Quest quest) {
        completed.remove(quest.getId());
        for (Task task : quest.getTasks()) taskProgress.remove(task.getId());
        for (Set<Long> set : claimed.values()) for (Reward reward : quest.getRewards()) set.remove(reward.getId());
        markDirty();
    }

    public int getCompletedCount() {
        return completed.size();
    }

    /** Dependencies that point at deleted quests are ignored. */
    public boolean isUnlocked(Quest quest) {
        List<Quest> deps = quest.getDependencies();
        if (deps.isEmpty()) return true;
        int met = 0;
        for (Quest dep : deps) if (hasEverCompleted(dep)) met++;
        return quest.getDependencyMode()
            .test(met, deps.size());
    }

    /**
     * True if enough non-optional tasks are done for the quest's task mode. A quest whose tasks are all optional is
     * done at once; a quest with no tasks at all never is (it can only be completed by a reward or a command).
     */
    public boolean areTasksDone(Quest quest) {
        if (quest.getTasks()
            .isEmpty()) return false;
        int total = 0, met = 0;
        for (Task task : quest.getTasks()) {
            if (task.isOptional()) continue;
            total++;
            if (isComplete(task)) met++;
        }
        return total == 0 || quest.getTaskMode()
            .test(met, total);
    }

    /** True if tasks of this quest can currently make progress. */
    public boolean canProgress(Quest quest) {
        return !isCompleted(quest) && isUnlocked(quest);
    }

    /** Claims of team rewards are stored under this key instead of a player, so one claim counts for everyone. */
    private static final UUID WHOLE_TEAM = new UUID(0, 0);

    private static UUID claimKey(UUID player, Reward reward) {
        return reward.isTeamReward() ? WHOLE_TEAM : player;
    }

    /** For a team reward: claimed by anyone in the team. Otherwise: claimed by this player. */
    public boolean isClaimed(UUID player, Reward reward) {
        Set<Long> set = claimed.get(claimKey(player, reward));
        return set != null && set.contains(reward.getId());
    }

    public void setClaimed(UUID player, Reward reward) {
        claimed.computeIfAbsent(claimKey(player, reward), k -> new HashSet<>())
            .add(reward.getId());
        markDirty();
    }

    /**
     * Adds another team's progress to this one, keeping whatever is further along: used when a player joins, leaves
     * or switches team, so nobody loses quests.
     */
    public void mergeFrom(TeamProgress other) {
        for (Map.Entry<Long, Long> e : other.taskProgress.entrySet())
            taskProgress.merge(e.getKey(), e.getValue(), Math::max);
        for (Map.Entry<Long, Long> e : other.completed.entrySet()) completed.merge(e.getKey(), e.getValue(), Math::min);
        for (Map.Entry<Long, Integer> e : other.times.entrySet()) times.merge(e.getKey(), e.getValue(), Math::max);
        for (Map.Entry<UUID, Set<Long>> e : other.claimed.entrySet())
            claimed.computeIfAbsent(e.getKey(), k -> new HashSet<>())
                .addAll(e.getValue());
        markDirty();
    }

    public void reset() {
        taskProgress.clear();
        completed.clear();
        claimed.clear();
        times.clear();
        markDirty();
    }

    private void markDirty() {
        dirty = true;
        version++;
    }

    public int getVersion() {
        return version;
    }

    public boolean hasMeLink() {
        return meLink != null;
    }

    /** {dimension, x, y, z} of the device the team bound its ME network with, or null. */
    public int[] getMeLink() {
        return meLink == null ? null : meLink.clone();
    }

    public void setMeLink(int[] link) {
        meLink = link == null ? null : link.clone();
        markDirty();
    }

    public boolean isDirty() {
        return dirty;
    }

    public void clearDirty() {
        dirty = false;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        JsonObject tasks = new JsonObject();
        for (Map.Entry<Long, Long> e : taskProgress.entrySet()) tasks.addProperty(Ids.format(e.getKey()), e.getValue());
        json.add("tasks", tasks);
        JsonObject quests = new JsonObject();
        for (Map.Entry<Long, Long> e : completed.entrySet()) quests.addProperty(Ids.format(e.getKey()), e.getValue());
        json.add("completed", quests);
        JsonObject counts = new JsonObject();
        for (Map.Entry<Long, Integer> e : times.entrySet()) counts.addProperty(Ids.format(e.getKey()), e.getValue());
        json.add("times", counts);
        JsonObject rewards = new JsonObject();
        for (Map.Entry<UUID, Set<Long>> e : claimed.entrySet()) {
            JsonArray array = new JsonArray();
            for (long rewardId : e.getValue()) array.add(new JsonPrimitive(Ids.format(rewardId)));
            rewards.add(
                e.getKey()
                    .toString(),
                array);
        }
        json.add("claimed", rewards);
        if (meLink != null) {
            JsonObject link = new JsonObject();
            link.addProperty("dim", meLink[0]);
            link.addProperty("x", meLink[1]);
            link.addProperty("y", meLink[2]);
            link.addProperty("z", meLink[3]);
            json.add("me_link", link);
        }
        return json;
    }

    public void readJson(JsonObject json) {
        taskProgress.clear();
        completed.clear();
        claimed.clear();
        times.clear();
        readLongMap(json.get("tasks"), taskProgress);
        readLongMap(json.get("completed"), completed);
        JsonElement link = json.get("me_link");
        if (link != null && link.isJsonObject()) {
            JsonObject l = link.getAsJsonObject();
            meLink = new int[] { l.get("dim")
                .getAsInt(),
                l.get("x")
                    .getAsInt(),
                l.get("y")
                    .getAsInt(),
                l.get("z")
                    .getAsInt() };
        } else {
            meLink = null;
        }
        Map<Long, Long> counts = new HashMap<>();
        readLongMap(json.get("times"), counts);
        for (Map.Entry<Long, Long> e : counts.entrySet()) times.put(
            e.getKey(),
            e.getValue()
                .intValue());
        JsonElement rewards = json.get("claimed");
        if (rewards != null && rewards.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : rewards.getAsJsonObject()
                .entrySet()) {
                if (!e.getValue()
                    .isJsonArray()) continue;
                UUID player;
                try {
                    player = UUID.fromString(e.getKey());
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                Set<Long> set = new HashSet<>();
                for (JsonElement r : e.getValue()
                    .getAsJsonArray()) {
                    long rewardId = Ids.parse(r.getAsString());
                    if (rewardId != Ids.NONE) set.add(rewardId);
                }
                claimed.put(player, set);
            }
        }
        version++;
        dirty = false;
    }

    private static void readLongMap(JsonElement element, Map<Long, Long> into) {
        if (element == null || !element.isJsonObject()) return;
        for (Map.Entry<String, JsonElement> e : element.getAsJsonObject()
            .entrySet()) {
            long key = Ids.parse(e.getKey());
            if (key != Ids.NONE && e.getValue()
                .isJsonPrimitive())
                into.put(
                    key,
                    e.getValue()
                        .getAsLong());
        }
    }
}
