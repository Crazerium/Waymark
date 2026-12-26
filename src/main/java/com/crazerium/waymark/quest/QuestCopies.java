package com.crazerium.waymark.quest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** Copies use the book's existing definitions. Only the server allocates ids for the new objects. */
public final class QuestCopies {

    private QuestCopies() {}

    public static void assignIds(QuestBook book, JsonObject op) {
        JsonObject ids = new JsonObject();
        Set<Long> used = new HashSet<>();
        for (Quest q : BookEdits.selection(book, op)) {
            assign(book, ids, used, q);
            for (Task task : q.getTasks()) assign(book, ids, used, task);
            for (Reward reward : q.getRewards()) assign(book, ids, used, reward);
        }
        op.add("ids", ids);
    }

    private static void assign(QuestBook book, JsonObject ids, Set<Long> used, QuestObject original) {
        long id;
        do {
            id = book.newId();
        } while (!used.add(id));
        ids.addProperty(Ids.format(original.getId()), Ids.format(id));
    }

    static void apply(List<Quest> sources, Chapter target, double dx, double dy, JsonObject op) {
        JsonObject ids = JsonUtil.getObject(op, "ids");
        if (ids == null) throw new IllegalArgumentException("Missing copy ids");
        QuestBook book = target.getBook();
        Set<Long> used = new HashSet<>();
        List<JsonObject> copies = new ArrayList<>();
        for (Quest source : sources) {
            JsonObject data = source.toJson();
            replaceId(book, ids, used, data);
            data.addProperty("x", source.getX() + dx);
            data.addProperty("y", source.getY() + dy);
            // Only references within the selection change. External prerequisites keep their original targets.
            for (String key : new String[] { "dependencies", "hidden_lines" }) {
                if (!data.has(key)) continue;
                JsonArray refs = new JsonArray();
                for (String ref : JsonUtil.getStringList(data, key))
                    refs.add(new JsonPrimitive(JsonUtil.getString(ids, ref, ref)));
                data.add(key, refs);
            }
            JsonObject styles = JsonUtil.getObject(data, "line_styles");
            if (styles != null) {
                JsonObject remapped = new JsonObject();
                for (Map.Entry<String, JsonElement> entry : styles.entrySet())
                    remapped.add(JsonUtil.getString(ids, entry.getKey(), entry.getKey()), entry.getValue());
                data.add("line_styles", remapped);
            }
            for (JsonElement task : JsonUtil.getArray(data, "tasks"))
                replaceId(book, ids, used, task.getAsJsonObject());
            for (JsonElement entry : JsonUtil.getArray(data, "rewards")) {
                JsonObject reward = entry.getAsJsonObject();
                replaceId(book, ids, used, reward);
                if ("complete_quest".equals(JsonUtil.getString(reward, "type", ""))) {
                    String ref = JsonUtil.getString(reward, "quest", "");
                    reward.addProperty("quest", JsonUtil.getString(ids, ref, ref));
                }
            }
            copies.add(data);
        }

        List<Quest> created = new ArrayList<>();
        try {
            for (JsonObject data : copies) {
                Quest copy = target.createQuest(
                    Ids.parse(
                        data.get("id")
                            .getAsString()),
                    0,
                    0);
                created.add(copy);
                copy.readJson(data);
            }
        } catch (RuntimeException e) {
            for (Quest copy : created) target.removeQuest(copy);
            throw new IllegalArgumentException("Failed to copy quests", e);
        }
    }

    private static void replaceId(QuestBook book, JsonObject ids, Set<Long> used, JsonObject data) {
        long id = Ids.parse(
            JsonUtil.getString(
                ids,
                data.get("id")
                    .getAsString(),
                ""));
        if (id == Ids.NONE || book.get(id) != null || !used.add(id))
            throw new IllegalArgumentException("Invalid copy id");
        data.addProperty("id", Ids.format(id));
    }
}
