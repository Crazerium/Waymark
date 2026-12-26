package com.crazerium.waymark.client;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestShape;
import com.crazerium.waymark.quest.TaskType;
import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Personal templates are detached from the book. Only placing a quest sends an edit to the server. */
public final class QuestTemplates {

    public static final int NAME_LIMIT = 80;
    private final File file;
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public static final class Entry {

        private final JsonObject data;
        public final QuestShape shape;
        public final int border;
        public final double size;

        public Entry(Quest quest) {
            this(quest.toJson());
        }

        private Entry(JsonObject json) {
            data = json;
            for (String key : new String[] { "id", "x", "y", "dependencies", "hidden_lines", "line_styles" })
                data.remove(key);
            for (String key : new String[] { "tasks", "rewards" }) {
                if (!data.has(key) && key.equals("rewards")) continue;
                if (!data.has(key) || !data.get(key)
                    .isJsonArray()) throw new IllegalArgumentException("Invalid " + key);
                for (JsonElement element : data.getAsJsonArray(key)) {
                    if (!element.isJsonObject() || JsonUtil.getString(element.getAsJsonObject(), "type", "")
                        .isEmpty()) throw new IllegalArgumentException("Invalid template entry");
                    element.getAsJsonObject()
                        .remove("id");
                }
            }
            shape = QuestShape.fromKey(JsonUtil.getString(data, "shape", ""));
            border = JsonUtil.getInt(data, "border_color", Quest.AUTO_COLOR);
            size = JsonUtil.getDouble(data, "size", 1);
            if (!Double.isFinite(size) || size <= 0) throw new IllegalArgumentException("Invalid template size");
        }

        public int taskCount() {
            return JsonUtil.getArray(data, "tasks")
                .size();
        }

        public int rewardCount() {
            return JsonUtil.getArray(data, "rewards")
                .size();
        }

        public ItemStack icon() {
            ItemStack icon = JsonUtil.readStack(JsonUtil.getObject(data, "icon"));
            if (icon != null) return icon;
            for (JsonElement element : JsonUtil.getArray(data, "tasks")) {
                JsonObject task = element.getAsJsonObject();
                TaskType<?> type = TaskType.get(JsonUtil.getString(task, "type", ""));
                if (type == null) continue;
                icon = type.preview(task)
                    .getIcon();
                if (icon != null) return icon;
            }
            return null;
        }

        public boolean hasMissingTarget(QuestBook book) {
            for (JsonElement element : JsonUtil.getArray(data, "rewards")) {
                JsonObject reward = element.getAsJsonObject();
                if ("complete_quest".equals(JsonUtil.getString(reward, "type", ""))
                    && book.getQuest(Ids.parse(JsonUtil.getString(reward, "quest", ""))) == null) return true;
            }
            return false;
        }

        public JsonObject create(Chapter chapter, double x, double y) {
            if (hasMissingTarget(chapter.getBook())) throw new IllegalArgumentException("Missing reward target");
            // ServerEditor allocates fresh ids for the quest, tasks and rewards of every instance.
            return BookEdits.createQuest(
                chapter,
                x,
                y,
                new JsonParser().parse(data.toString())
                    .getAsJsonObject());
        }
    }

    public QuestTemplates(File file) throws IOException {
        this.file = file;
        if (!file.exists()) return;
        try {
            JsonObject root = QuestBookStorage.readJson(file);
            JsonObject templates = JsonUtil.getObject(root, "templates");
            if (JsonUtil.getInt(root, "version", 0) != 1 || templates == null)
                throw new IOException("Unknown Waymark template format");
            for (Map.Entry<String, JsonElement> pair : templates.entrySet()) {
                checkName(pair.getKey());
                entries.put(
                    pair.getKey(),
                    new Entry(
                        pair.getValue()
                            .getAsJsonObject()));
            }
        } catch (RuntimeException e) {
            throw new IOException("Invalid Waymark template library", e);
        }
    }

    public List<String> names() {
        return new ArrayList<>(entries.keySet());
    }

    public Entry get(String name) {
        return entries.get(name);
    }

    private static void checkName(String name) {
        if (name.trim()
            .isEmpty() || name.length() > NAME_LIMIT) throw new IllegalArgumentException("Invalid name");
    }

    public void save(String name, Entry entry) throws IOException {
        checkName(name);
        Map<String, Entry> next = new LinkedHashMap<>(entries);
        next.put(name, entry);
        write(next);
    }

    public void rename(String name, String newName) throws IOException {
        checkName(newName);
        if (!entries.containsKey(name) || entries.containsKey(newName))
            throw new IllegalArgumentException("Invalid name");
        Map<String, Entry> next = new LinkedHashMap<>(entries);
        next.put(newName, next.remove(name));
        write(next);
    }

    public void delete(String name) throws IOException {
        Map<String, Entry> next = new LinkedHashMap<>(entries);
        if (next.remove(name) != null) write(next);
    }

    private void write(Map<String, Entry> next) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject templates = new JsonObject();
        for (Map.Entry<String, Entry> pair : next.entrySet()) templates.add(pair.getKey(), pair.getValue().data);
        root.add("templates", templates);
        QuestBookStorage.writeJson(file, root);
        entries.clear();
        entries.putAll(next);
    }
}
