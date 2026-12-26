package com.crazerium.waymark.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/**
 * Changes to the quest book made in the editor. An edit is a small JSON object such as
 * {@code {"op": "move_quest", "quest": "...", "x": 2, "y": 3}}. The server checks and applies it, saves, and sends
 * the same edit to every client, which applies it to its own copy. Applying is deterministic, so all copies stay
 * equal without resending the whole book.
 */
public final class BookEdits {

    public static final String UNDO = "undo";
    public static final String REDO = "redo";
    public static final String MOVE_QUEST = "move_quest";
    public static final String MOVE_QUESTS = "move_quests";
    public static final String UPDATE_QUESTS = "update_quests";
    public static final String ALIGN_QUESTS = "align_quests";
    public static final String COPY_QUESTS = "copy_quests";
    public static final String LINK_QUESTS = "link_quests";
    public static final String MOVE_LINK = "move_link";
    public static final String CREATE_QUEST = "create_quest";
    public static final String DELETE_QUEST = "delete_quest";
    public static final String DELETE_QUESTS = "delete_quests";
    public static final String DELETE_LINK = "delete_link";
    public static final String TOGGLE_DEPENDENCY = "toggle_dependency";
    public static final String SET_LINE_STYLE = "set_line_style";
    public static final String UPDATE_QUEST = "update_quest";
    public static final String MOVE_QUEST_TO_CHAPTER = "move_quest_to_chapter";
    public static final String ADD_LINK = "add_link";
    public static final String CREATE_CHAPTER = "create_chapter";
    public static final String UPDATE_CHAPTER = "update_chapter";
    public static final String SET_BACKGROUNDS = "set_backgrounds";
    public static final String DECORATION = "decoration";
    public static final String DELETE_CHAPTER = "delete_chapter";
    public static final String MOVE_CHAPTER = "move_chapter";
    public static final String RENAME_GROUP = "rename_chapter_group";

    /** Moves a quest to another chapter, keeping its id, so progress and dependencies stay. */
    public static JsonObject moveQuestToChapter(Quest quest, Chapter chapter) {
        JsonObject op = op(MOVE_QUEST_TO_CHAPTER);
        op.addProperty("quest", Ids.format(quest.getId()));
        op.addProperty("chapter", Ids.format(chapter.getId()));
        return op;
    }

    public static JsonObject addLink(Chapter chapter, Quest quest, double x, double y) {
        JsonObject op = op(ADD_LINK);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("quest", Ids.format(quest.getId()));
        op.addProperty("x", x);
        op.addProperty("y", y);
        return op;
    }

    /** The server fills in "id" and "filename" before applying. */
    public static JsonObject createChapter(String title) {
        return createChapter(title, "");
    }

    public static JsonObject createChapter(String title, String group) {
        JsonObject op = op(CREATE_CHAPTER);
        op.addProperty("title", title);
        if (!group.isEmpty()) op.addProperty("group", group);
        return op;
    }

    public static JsonObject renameGroup(String from, String to) {
        JsonObject op = op(RENAME_GROUP);
        op.addProperty("from", from);
        op.addProperty("to", to);
        return op;
    }

    private static String groupName(JsonObject op, String key) {
        String label = JsonUtil.getString(op, key, "")
            .trim();
        if (label.length() > 96 || label.indexOf('\n') >= 0 || label.indexOf('\r') >= 0)
            throw new IllegalArgumentException("Invalid chapter group name");
        return label;
    }

    /** {@code data} holds "title", "description" and "icon", as in a chapter file. */
    public static JsonObject updateChapter(Chapter chapter, JsonObject data) {
        JsonObject op = op(UPDATE_CHAPTER);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.add("data", data);
        return op;
    }

    public static JsonObject backgrounds(Chapter chapter, List<ChapterImage> layers) {
        JsonObject op = op(SET_BACKGROUNDS);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.add("backgrounds", ChapterImage.write(layers));
        return op;
    }

    /** One object per edit, independent of how much other artwork the chapter contains. */
    public static JsonObject decoration(Chapter chapter, int index, MapDecoration before, MapDecoration after,
        boolean carry) {
        JsonObject op = op(DECORATION);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("index", index);
        if (before != null) op.add("before", before.toJson());
        if (after != null) op.add("after", after.toJson());
        if (carry) op.addProperty("carry", true);
        return op;
    }

    /** Deletes a chapter and every quest in it. */
    public static JsonObject deleteChapter(Chapter chapter) {
        JsonObject op = op(DELETE_CHAPTER);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        return op;
    }

    public static JsonObject moveChapter(Chapter chapter, int index) {
        return moveChapter(chapter, index, chapter.getGroup());
    }

    public static JsonObject moveChapter(Chapter chapter, int index, String group) {
        JsonObject op = op(MOVE_CHAPTER);
        op.addProperty("group", group);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("index", index);
        return op;
    }

    private BookEdits() {}

    public static JsonObject history(boolean redo) {
        return op(redo ? REDO : UNDO);
    }

    /** A selection consists of original quests from one chapter. */
    private static JsonObject selected(String action, Collection<Quest> quests) {
        if (quests.isEmpty()) throw new IllegalArgumentException("Empty quest selection");
        JsonObject op = op(action);
        op.addProperty(
            "source",
            Ids.format(
                quests.iterator()
                    .next()
                    .getChapter()
                    .getId()));
        JsonArray ids = new JsonArray();
        for (Quest q : quests) ids.add(new JsonPrimitive(Ids.format(q.getId())));
        op.add("quests", ids);
        return op;
    }

    public static JsonObject group(String action, Collection<Quest> quests, Chapter target, double dx, double dy) {
        JsonObject op = selected(action, quests);
        op.addProperty("chapter", Ids.format(target.getId()));
        op.addProperty("dx", dx);
        op.addProperty("dy", dy);
        return op;
    }

    /** Send only the explicitly chosen properties, never the contents of the quests. */
    public static JsonObject updateQuests(Collection<Quest> quests, JsonObject settings) {
        JsonObject op = selected(UPDATE_QUESTS, quests);
        op.add("settings", settings);
        return op;
    }

    public static JsonObject alignQuests(Collection<Quest> quests, QuestLayout layout) {
        JsonObject op = selected(ALIGN_QUESTS, quests);
        op.addProperty("layout", layout.key);
        return op;
    }

    public static JsonObject moveQuest(Quest quest, double x, double y) {
        JsonObject op = op(MOVE_QUEST);
        op.addProperty("quest", Ids.format(quest.getId()));
        op.addProperty("x", x);
        op.addProperty("y", y);
        return op;
    }

    public static JsonObject moveLink(Chapter chapter, int index, double x, double y) {
        JsonObject op = op(MOVE_LINK);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("index", index);
        op.addProperty("x", x);
        op.addProperty("y", y);
        return op;
    }

    /** The server fills in the new quest's "id" before applying. */
    public static JsonObject createQuest(Chapter chapter, double x, double y) {
        JsonObject op = op(CREATE_QUEST);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("x", x);
        op.addProperty("y", y);
        return op;
    }

    /** Creates a quest that already has content, e.g. the task picked from the map menu. */
    public static JsonObject createQuest(Chapter chapter, double x, double y, JsonObject data) {
        JsonObject op = createQuest(chapter, x, y);
        op.add("data", data);
        return op;
    }

    /** A catalog drop uses the first task's localized name and icon. The catalog stack stays untouched. */
    public static JsonObject createItemQuest(Chapter chapter, double x, double y, ItemStack stack, int count,
        Quest prerequisite) {
        if (stack == null || stack.getItem() == null || count < 1) throw new IllegalArgumentException("Invalid item");
        ItemStack sample = stack.copy();
        sample.stackSize = 1;
        JsonObject task = new JsonObject();
        task.addProperty("type", BuiltinTypes.ITEM_TASK.getId());
        task.add("item", JsonUtil.writeStack(sample));
        task.addProperty("count", count);
        task.addProperty("consume", false);
        if (sample.hasTagCompound()) task.addProperty("match_nbt", true);
        JsonArray tasks = new JsonArray();
        tasks.add(task);
        JsonObject data = new JsonObject();
        data.add("tasks", tasks);
        JsonObject op = createQuest(chapter, x, y, data);
        if (prerequisite != null) op.addProperty("dependency", Ids.format(prerequisite.getId()));
        return op;
    }

    public static JsonObject deleteQuest(Quest quest) {
        JsonObject op = op(DELETE_QUEST);
        op.addProperty("quest", Ids.format(quest.getId()));
        return op;
    }

    public static JsonObject deleteQuests(Collection<Quest> quests) {
        return selected(DELETE_QUESTS, quests);
    }

    public static JsonObject deleteLink(Chapter chapter, int index) {
        JsonObject op = op(DELETE_LINK);
        op.addProperty("chapter", Ids.format(chapter.getId()));
        op.addProperty("index", index);
        return op;
    }

    /** Makes {@code quest} depend on {@code dependency}, or removes that dependency if it exists. */
    public static JsonObject toggleDependency(Quest quest, Quest dependency) {
        JsonObject op = op(TOGGLE_DEPENDENCY);
        op.addProperty("quest", Ids.format(quest.getId()));
        op.addProperty("dependency", Ids.format(dependency.getId()));
        return op;
    }

    public static JsonObject lineStyle(Quest quest, Quest dependency, LineStyle style) {
        JsonObject op = op(SET_LINE_STYLE);
        op.addProperty("quest", Ids.format(quest.getId()));
        op.addProperty("dependency", Ids.format(dependency.getId()));
        op.add("data", style.toJson());
        return op;
    }

    /**
     * Replaces a quest's properties, tasks and rewards with {@code data} (quest JSON from the editor). The server
     * gives tasks and rewards without a usable id a new one before applying.
     */
    public static JsonObject updateQuest(Quest quest, JsonObject data) {
        JsonObject op = op(UPDATE_QUEST);
        op.addProperty("quest", Ids.format(quest.getId()));
        op.add("data", data);
        return op;
    }

    static JsonObject op(String name) {
        JsonObject op = new JsonObject();
        op.addProperty("op", name);
        return op;
    }

    /**
     * Applies an edit and returns the chapters whose files changed.
     *
     * @throws IllegalArgumentException if the edit is invalid; the book is left unchanged.
     */
    public static Set<Chapter> apply(QuestBook book, JsonObject op) {
        Set<Chapter> changed = new LinkedHashSet<>();
        String name = JsonUtil.getString(op, "op", "");
        switch (name) {
            case MOVE_QUEST: {
                Quest quest = quest(book, op, "quest");
                quest.setPosition(coord(op, "x"), coord(op, "y"));
                changed.add(quest.getChapter());
                break;
            }
            case UPDATE_QUESTS: {
                List<Quest> quests = selection(book, op);
                Map<QuestSetting, JsonPrimitive> patch = QuestSetting.parse(JsonUtil.getObject(op, "settings"), book);
                for (Quest q : quests) {
                    for (Map.Entry<QuestSetting, JsonPrimitive> field : patch.entrySet()) {
                        if (field.getKey()
                            .get(q)
                            .equals(field.getValue())) continue;
                        field.getKey()
                            .set(q, field.getValue());
                        changed.add(q.getChapter());
                    }
                }
                if (changed.isEmpty()) return changed;
                break;
            }
            case ALIGN_QUESTS: {
                QuestLayout layout = QuestLayout.valueOf(
                    JsonUtil.getString(op, "layout", "")
                        .toUpperCase(Locale.ROOT));
                Map<Quest, QuestLayout.Position> moves = layout.preview(selection(book, op));
                if (moves.isEmpty()) return changed;
                for (QuestLayout.Position pos : moves.values()) {
                    validateCoord(pos.x, "x");
                    validateCoord(pos.y, "y");
                }
                moves.forEach((q, pos) -> {
                    q.setPosition(pos.x, pos.y);
                    changed.add(q.getChapter());
                });
                break;
            }
            case MOVE_QUESTS:
            case LINK_QUESTS:
            case COPY_QUESTS: {
                Chapter target = chapter(book, op);
                List<Quest> quests = selection(book, op);
                Chapter source = quests.get(0)
                    .getChapter();
                double dx = coord(op, "dx"), dy = coord(op, "dy");
                // Check the entire drop before moving even the first quest.
                for (Quest q : quests) {
                    validateCoord(q.getX() + dx, "x");
                    validateCoord(q.getY() + dy, "y");
                }
                if (COPY_QUESTS.equals(name)) {
                    QuestCopies.apply(quests, target, dx, dy, op);
                } else if (LINK_QUESTS.equals(name)) {
                    if (source == target) throw new IllegalArgumentException("The quests are already in this chapter");
                    for (Quest q : quests) target.addLink(q, q.getX() + dx, q.getY() + dy);
                } else {
                    for (Quest q : quests) {
                        q.setPosition(q.getX() + dx, q.getY() + dy);
                        target.moveHere(q);
                    }
                    changed.add(source);
                }
                changed.add(target);
                break;
            }
            case MOVE_LINK: {
                Chapter chapter = chapter(book, op);
                link(chapter, op).setPosition(coord(op, "x"), coord(op, "y"));
                changed.add(chapter);
                break;
            }
            case CREATE_QUEST: {
                Chapter chapter = chapter(book, op);
                long id = Ids.parse(JsonUtil.getString(op, "id", ""));
                if (id == Ids.NONE || book.get(id) != null) throw new IllegalArgumentException("Bad new quest id");
                // Resolve before registration so a stale drag cannot leave a partial, unconnected quest.
                Quest prerequisite = op.has("dependency") ? quest(book, op, "dependency") : null;
                Quest created = chapter.createQuest(id, coord(op, "x"), coord(op, "y"));
                JsonObject data = JsonUtil.getObject(op, "data");
                if (data != null) created.reload(data);
                if (prerequisite != null) created.addDependency(prerequisite);
                changed.add(chapter);
                break;
            }
            case DELETE_QUEST:
            case DELETE_QUESTS: {
                // Resolve the entire selection before unregistering the first quest, task or reward.
                List<Quest> quests = DELETE_QUESTS.equals(name) ? selection(book, op)
                    : Collections.singletonList(quest(book, op, "quest"));
                Chapter source = quests.get(0)
                    .getChapter();
                Set<Long> removed = new HashSet<>();
                for (Quest q : quests) {
                    removed.add(q.getId());
                    source.removeQuest(q);
                }
                changed.add(source);
                removeReferences(book, removed, changed);
                break;
            }
            case DELETE_LINK: {
                Chapter chapter = chapter(book, op);
                chapter.removeLink(link(chapter, op));
                changed.add(chapter);
                break;
            }
            case SET_LINE_STYLE: {
                Quest quest = quest(book, op, "quest");
                Quest dependency = quest(book, op, "dependency");
                quest.setLineStyle(dependency, LineStyle.read(JsonUtil.getObject(op, "data")));
                changed.add(quest.getChapter());
                break;
            }
            case TOGGLE_DEPENDENCY: {
                Quest quest = quest(book, op, "quest");
                Quest dependency = quest(book, op, "dependency");
                if (quest == dependency) throw new IllegalArgumentException("A quest cannot depend on itself");
                if (quest.getDependencyIds()
                    .contains(dependency.getId())) {
                    quest.removeDependency(dependency);
                } else {
                    if (dependsOn(dependency, quest))
                        throw new IllegalArgumentException("That would make a dependency loop");
                    quest.addDependency(dependency);
                }
                changed.add(quest.getChapter());
                break;
            }
            case MOVE_QUEST_TO_CHAPTER: {
                Quest quest = quest(book, op, "quest");
                Chapter from = quest.getChapter();
                Chapter to = chapter(book, op);
                if (from == to) break;
                to.moveHere(quest);
                changed.add(from);
                changed.add(to);
                break;
            }
            case ADD_LINK: {
                Chapter chapter = chapter(book, op);
                Quest quest = quest(book, op, "quest");
                if (quest.getChapter() == chapter)
                    throw new IllegalArgumentException("The quest is already in this chapter");
                chapter.addLink(quest, coord(op, "x"), coord(op, "y"));
                changed.add(chapter);
                break;
            }
            case CREATE_CHAPTER: {
                long id = Ids.parse(JsonUtil.getString(op, "id", ""));
                String filename = JsonUtil.getString(op, "filename", "");
                if (id == Ids.NONE || book.get(id) != null || !filename.matches("[a-z0-9_]+"))
                    throw new IllegalArgumentException("Bad new chapter");
                for (Chapter c : book.getChapters()) if (c.getFilename()
                    .equals(filename)) throw new IllegalArgumentException("Chapter file already exists");
                Chapter chapter = new Chapter(book, id, filename);
                chapter.setTitle(JsonUtil.getString(op, "title", ""));
                chapter.setGroup(groupName(op, "group"));
                book.addChapter(chapter);
                changed.add(chapter);
                break;
            }
            case DECORATION: {
                Chapter chapter = chapter(book, op);
                changeDecoration(chapter, op);
                changed.add(chapter);
                break;
            }
            case SET_BACKGROUNDS: {
                Chapter chapter = chapter(book, op);
                JsonElement layers = op.get("backgrounds");
                if (layers == null || !layers.isJsonArray()) throw new IllegalArgumentException("Missing backgrounds");
                chapter.setBackgrounds(ChapterImage.read(layers.getAsJsonArray(), true));
                changed.add(chapter);
                break;
            }
            case UPDATE_CHAPTER: {
                Chapter chapter = chapter(book, op);
                JsonObject data = JsonUtil.getObject(op, "data");
                if (data == null) throw new IllegalArgumentException("No chapter data");
                chapter.setTitle(JsonUtil.getString(data, "title", ""));
                chapter.setDescription(JsonUtil.getStringList(data, "description"));
                chapter.setIcon(JsonUtil.readStack(JsonUtil.getObject(data, "icon")));
                changed.add(chapter);
                break;
            }
            case DELETE_CHAPTER: {
                Chapter chapter = chapter(book, op);
                Set<Long> removed = new HashSet<>();
                for (Quest quest : chapter.getQuests()) removed.add(quest.getId());
                book.removeChapter(chapter);
                removeReferences(book, removed, changed);
                break;
            }
            case RENAME_GROUP: {
                String from = groupName(op, "from");
                String to = groupName(op, "to");
                if (from.isEmpty() || to.isEmpty()) throw new IllegalArgumentException("Missing group name");
                for (Chapter c : book.getChapters()) {
                    if (to.equals(c.getGroup())) throw new IllegalArgumentException("Group already exists");
                    if (from.equals(c.getGroup())) changed.add(c);
                }
                if (changed.isEmpty()) throw new IllegalArgumentException("Unknown chapter group");
                for (Chapter c : changed) c.setGroup(to);
                break;
            }
            case MOVE_CHAPTER: {
                Chapter chapter = chapter(book, op);
                if (op.has("group")) {
                    String group = groupName(op, "group");
                    if (!group.equals(chapter.getGroup())) {
                        chapter.setGroup(group);
                        changed.add(chapter);
                    }
                }
                book.moveChapter(chapter, JsonUtil.getInt(op, "index", 0));
                break;
            }
            case UPDATE_QUEST: {
                Quest quest = quest(book, op, "quest");
                JsonObject data = JsonUtil.getObject(op, "data");
                if (data == null) throw new IllegalArgumentException("No quest data");
                quest.reload(data);
                changed.add(quest.getChapter());
                break;
            }
            default:
                throw new IllegalArgumentException("Unknown edit '" + name + "'");
        }
        book.markChanged();
        return changed;
    }

    /** Scan the remaining links and dependencies once for the whole deletion. */
    private static void removeReferences(QuestBook book, Set<Long> removed, Set<Chapter> changed) {
        if (removed.isEmpty()) return;
        for (Chapter chapter : book.getChapters()) {
            if (chapter.removeLinksTo(removed)) changed.add(chapter);
            for (Quest q : chapter.getQuests()) {
                if (q.removeDependencies(removed)) changed.add(chapter);
            }
        }
    }

    /** Check the original object and every destination before moving any part of a group. */
    private static void changeDecoration(Chapter chapter, JsonObject op) {
        int index = MapDecoration.integer(op, "index");
        List<MapDecoration> items = chapter.getDecorations();
        MapDecoration before = op.has("before") ? MapDecoration.read(JsonUtil.getObject(op, "before")) : null;
        MapDecoration after = op.has("after") ? MapDecoration.read(JsonUtil.getObject(op, "after")) : null;
        if (index < 0 || index > items.size()
            || before == null && after == null
            || before != null && (index == items.size() || !items.get(index)
                .toJson()
                .equals(before.toJson())))
            throw new IllegalArgumentException("Invalid or outdated map decoration");
        if (JsonUtil.getBoolean(op, "carry", false)) {
            if (before == null || after == null
                || before.kind != MapDecoration.Kind.GROUP
                || after.kind != before.kind
                || before.w != after.w
                || before.h != after.h) throw new IllegalArgumentException("Only a group translation can move quests");
            double dx = after.x - before.x, dy = after.y - before.y;
            for (Quest q : chapter.getQuests()) if (before.contains(q)) {
                validateCoord(q.getX() + dx, "x");
                validateCoord(q.getY() + dy, "y");
            }
            for (Quest q : chapter.getQuests()) if (before.contains(q)) q.setPosition(q.getX() + dx, q.getY() + dy);
        }
        chapter.changeDecoration(index, before != null, after);
    }

    /** True if {@code quest} depends on {@code target}, directly or through other quests. */
    private static boolean dependsOn(Quest quest, Quest target) {
        Set<Quest> seen = new HashSet<>();
        Deque<Quest> todo = new ArrayDeque<>();
        todo.add(quest);
        while (!todo.isEmpty()) {
            Quest q = todo.poll();
            if (q == target) return true;
            if (!seen.add(q)) continue;
            todo.addAll(q.getDependencies());
        }
        return false;
    }

    static Quest quest(QuestBook book, JsonObject op, String key) {
        Quest quest = book.getQuest(Ids.parse(JsonUtil.getString(op, key, "")));
        if (quest == null) throw new IllegalArgumentException("No such quest: " + op.get(key));
        return quest;
    }

    static List<Quest> selection(QuestBook book, JsonObject op) {
        long source = Ids.parse(JsonUtil.getString(op, "source", ""));
        List<Quest> quests = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonElement entry : JsonUtil.getArray(op, "quests")) {
            long id = entry.isJsonPrimitive() ? Ids.parse(entry.getAsString()) : Ids.NONE;
            Quest q = book.getQuest(id);
            if (q == null || q.getChapter()
                .getId() != source || !seen.add(id))
                throw new IllegalArgumentException("Invalid or outdated quest selection");
            quests.add(q);
        }
        if (quests.isEmpty()) throw new IllegalArgumentException("Empty quest selection");
        return quests;
    }

    static Chapter chapter(QuestBook book, JsonObject op) {
        QuestObject o = book.get(Ids.parse(JsonUtil.getString(op, "chapter", "")));
        if (!(o instanceof Chapter)) throw new IllegalArgumentException("No such chapter: " + op.get("chapter"));
        return (Chapter) o;
    }

    static QuestLink link(Chapter chapter, JsonObject op) {
        List<QuestLink> links = chapter.getLinks();
        int index = JsonUtil.getInt(op, "index", -1);
        if (index < 0 || index >= links.size()) throw new IllegalArgumentException("No such link: " + index);
        return links.get(index);
    }

    private static double coord(JsonObject op, String key) {
        return validateCoord(JsonUtil.getDouble(op, key, Double.NaN), key);
    }

    private static double validateCoord(double v, String key) {
        if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 100000)
            throw new IllegalArgumentException("Bad coordinate " + key);
        return v;
    }
}
