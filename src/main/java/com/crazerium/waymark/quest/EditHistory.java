package com.crazerium.waymark.quest;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.crazerium.waymark.util.Compression;
import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * One chronological history per loaded book. Only the author of the top entry may step over it.
 * The forward edit already contains server-assigned ids, so redo never allocates new ones.
 */
public final class EditHistory {

    private static final int MAX_STEPS = 64;
    private static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final String RESTORE = "restore_chapters";
    private static final String POSITIONS = "restore_positions";
    private static final String SETTINGS = "restore_settings";

    private static final class Entry {

        final UUID author;
        final byte[] backward, forward;

        Entry(UUID author, JsonObject backward, JsonObject forward) {
            this.author = author;
            this.backward = Compression.gzip(backward.toString());
            this.forward = Compression.gzip(forward.toString());
        }

        int size() {
            return backward.length + forward.length;
        }
    }

    /** The actual edit to broadcast and the files to save, or just a message when a step was refused. */
    public static final class Result {

        public final JsonObject edit;
        public final Set<Chapter> changed;
        public final String feedback;

        private Result(JsonObject edit, Set<Chapter> changed, String feedback) {
            this.edit = edit;
            this.changed = changed;
            this.feedback = feedback;
        }
    }

    private final QuestBook book;
    private final int byteLimit;
    private final Deque<Entry> undo = new ArrayDeque<>();
    private final Deque<Entry> redo = new ArrayDeque<>();
    private int bytes;

    public EditHistory(QuestBook book) {
        this(book, MAX_BYTES);
    }

    EditHistory(QuestBook book, int byteLimit) {
        this.book = book;
        this.byteLimit = byteLimit;
    }

    /** Called after permission checks and id allocation. Requests cannot supply their own inverse or restore data. */
    public Result apply(UUID author, JsonObject request) {
        String name = JsonUtil.getString(request, "op", "");
        if (BookEdits.UNDO.equals(name)) return step(author, undo, redo, false);
        if (BookEdits.REDO.equals(name)) return step(author, redo, undo, true);

        JsonObject inverse = inverse(name, request);
        Entry entry = null;
        if (BookEdits.DELETE_QUESTS.equals(name)) {
            // Refuse the whole deletion if its undo step would be evicted immediately.
            entry = new Entry(author, inverse, request);
            if (entry.size() > byteLimit) return new Result(null, null, "delete_too_large");
        }
        Set<Chapter> changed = BookEdits.apply(book, request);
        // Applying a layout twice or choosing values the whole group already has must preserve redo.
        if (changed.isEmpty() && (BookEdits.ALIGN_QUESTS.equals(name) || BookEdits.UPDATE_QUESTS.equals(name)))
            return new Result(null, null, null);
        if (inverse.equals(request)) return new Result(request, changed, null);
        if (entry == null) entry = new Entry(author, inverse, request);
        while (!redo.isEmpty()) bytes -= redo.pop()
            .size();
        undo.push(entry);
        bytes += entry.size();
        while (undo.size() > MAX_STEPS || bytes > byteLimit) bytes -= undo.removeLast()
            .size();
        return new Result(request, changed, undo.isEmpty() ? "too_large" : null);
    }

    private Result step(UUID author, Deque<Entry> from, Deque<Entry> to, boolean forward) {
        Entry entry = from.peek();
        if (entry == null) return new Result(null, null, forward ? "nothing_to_redo" : "nothing_to_undo");
        if (!entry.author.equals(author)) return new Result(null, null, "other_editor");
        JsonObject edit = new JsonParser().parse(Compression.gunzip(forward ? entry.forward : entry.backward))
            .getAsJsonObject();
        Set<Chapter> changed = replay(book, edit);
        to.push(from.pop());
        return new Result(edit, changed, forward ? "redone" : "undone");
    }

    /** Capture small edits directly. Structural changes also need list order, links and hidden dependency lines. */
    private JsonObject inverse(String name, JsonObject op) {
        switch (name) {
            case BookEdits.MOVE_QUEST: {
                Quest q = BookEdits.quest(book, op, "quest");
                return BookEdits.moveQuest(q, q.getX(), q.getY());
            }
            case BookEdits.MOVE_LINK: {
                Chapter chapter = BookEdits.chapter(book, op);
                QuestLink link = BookEdits.link(chapter, op);
                return BookEdits.moveLink(chapter, JsonUtil.getInt(op, "index", -1), link.getX(), link.getY());
            }
            case BookEdits.RENAME_GROUP:
                return BookEdits.renameGroup(JsonUtil.getString(op, "to", ""), JsonUtil.getString(op, "from", ""));
            case BookEdits.MOVE_CHAPTER: {
                Chapter chapter = BookEdits.chapter(book, op);
                return BookEdits.moveChapter(
                    chapter,
                    book.getChapters()
                        .indexOf(chapter));
            }
            case BookEdits.DECORATION: {
                Chapter chapter = BookEdits.chapter(book, op);
                int index = MapDecoration.integer(op, "index");
                MapDecoration before = op.has("before") ? MapDecoration.read(JsonUtil.getObject(op, "before")) : null;
                MapDecoration after = op.has("after") ? MapDecoration.read(JsonUtil.getObject(op, "after")) : null;
                JsonObject inverse = BookEdits.decoration(chapter, index, after, before, false);
                if (before == null || !JsonUtil.getBoolean(op, "carry", false)) return inverse;
                // The destination may contain unrelated quests. Restore exactly the original members.
                JsonObject positions = BookEdits.op(POSITIONS);
                JsonArray moves = new JsonArray();
                moves.add(inverse);
                for (Quest q : chapter.getQuests())
                    if (before.contains(q)) moves.add(BookEdits.moveQuest(q, q.getX(), q.getY()));
                positions.add("moves", moves);
                return positions;
            }
            case BookEdits.SET_BACKGROUNDS: {
                Chapter chapter = BookEdits.chapter(book, op);
                return BookEdits.backgrounds(chapter, chapter.getBackgrounds());
            }
            case BookEdits.UPDATE_CHAPTER: {
                Chapter chapter = BookEdits.chapter(book, op);
                JsonObject properties = chapter.properties();
                properties.remove("id");
                return BookEdits.updateChapter(chapter, properties);
            }
            case BookEdits.UPDATE_QUEST: {
                Quest q = BookEdits.quest(book, op, "quest");
                return BookEdits.updateQuest(q, q.toJson());
            }
            case BookEdits.CREATE_QUEST:
            case BookEdits.CREATE_CHAPTER: {
                boolean quest = BookEdits.CREATE_QUEST.equals(name);
                JsonObject remove = BookEdits.op(quest ? BookEdits.DELETE_QUEST : BookEdits.DELETE_CHAPTER);
                remove.add(quest ? "quest" : "chapter", op.get("id"));
                return remove;
            }
            case BookEdits.ADD_LINK: {
                Chapter chapter = BookEdits.chapter(book, op);
                return BookEdits.deleteLink(
                    chapter,
                    chapter.getLinks()
                        .size());
            }
            case BookEdits.DELETE_QUEST: {
                Quest q = BookEdits.quest(book, op, "quest");
                return snapshotDeletion(q.getChapter(), Collections.singletonList(q));
            }
            case BookEdits.DELETE_QUESTS: {
                List<Quest> quests = BookEdits.selection(book, op);
                return snapshotDeletion(
                    quests.get(0)
                        .getChapter(),
                    quests);
            }
            case BookEdits.DELETE_CHAPTER: {
                Chapter chapter = BookEdits.chapter(book, op);
                return snapshotDeletion(chapter, chapter.getQuests());
            }
            case BookEdits.MOVE_QUEST_TO_CHAPTER:
                return snapshot(
                    BookEdits.quest(book, op, "quest")
                        .getChapter(),
                    BookEdits.chapter(book, op));
            case BookEdits.UPDATE_QUESTS: {
                JsonObject settings = JsonUtil.getObject(op, "settings");
                if (settings == null) throw new IllegalArgumentException("No quest settings");
                JsonObject restore = BookEdits.op(SETTINGS);
                JsonArray previous = new JsonArray();
                for (Quest q : BookEdits.selection(book, op)) {
                    JsonObject fields = new JsonObject();
                    for (QuestSetting field : QuestSetting.values()) {
                        if (settings.has(field.key)) fields.add(field.key, field.get(q));
                    }
                    previous.add(fields);
                }
                restore.add("source", op.get("source"));
                restore.add("quests", op.get("quests"));
                restore.add("previous", previous);
                return restore;
            }
            case BookEdits.ALIGN_QUESTS:
            case BookEdits.MOVE_QUESTS: {
                List<Quest> group = BookEdits.selection(book, op);
                Chapter source = group.get(0)
                    .getChapter();
                Chapter target = BookEdits.ALIGN_QUESTS.equals(name) ? source : BookEdits.chapter(book, op);
                if (source != target) return snapshot(source, target);
                // Save exact positions instead of subtracting the delta later, which can introduce rounding errors.
                JsonObject positions = BookEdits.op(POSITIONS);
                JsonArray moves = new JsonArray();
                for (Quest q : group) moves.add(BookEdits.moveQuest(q, q.getX(), q.getY()));
                positions.add("moves", moves);
                return positions;
            }
            case BookEdits.SET_LINE_STYLE: {
                Quest quest = BookEdits.quest(book, op, "quest");
                Quest dependency = BookEdits.quest(book, op, "dependency");
                return BookEdits.lineStyle(quest, dependency, quest.getLineStyle(dependency));
            }
            case BookEdits.TOGGLE_DEPENDENCY:
                return snapshot(
                    BookEdits.quest(book, op, "quest")
                        .getChapter());
            case BookEdits.DELETE_LINK:
            case BookEdits.LINK_QUESTS:
            case BookEdits.COPY_QUESTS:
                return snapshot(BookEdits.chapter(book, op));
            default:
                throw new IllegalArgumentException("Unknown edit '" + name + "'");
        }
    }

    private JsonObject snapshotDeletion(Chapter source, Collection<Quest> quests) {
        Set<Long> removed = new HashSet<>();
        for (Quest q : quests) removed.add(q.getId());
        Set<Chapter> affected = new LinkedHashSet<>();
        affected.add(source);
        for (Chapter chapter : book.getChapters()) {
            if (chapter != source && references(chapter, removed)) affected.add(chapter);
        }
        return snapshot(affected.toArray(new Chapter[0]));
    }

    private static boolean references(Chapter chapter, Set<Long> removed) {
        for (QuestLink link : chapter.getLinks()) if (removed.contains(link.getQuestId())) return true;
        for (Quest q : chapter.getQuests()) {
            for (long dep : q.getDependencyIds()) if (removed.contains(dep)) return true;
        }
        return false;
    }

    private JsonObject snapshot(Chapter... affected) {
        JsonObject edit = BookEdits.op(RESTORE);
        JsonArray chapters = new JsonArray();
        // Store in book order so inserting at the original indices also restores a deleted chapter's position.
        Set<Chapter> selected = new HashSet<>(Arrays.asList(affected));
        int index = 0;
        for (Chapter chapter : book.getChapters()) {
            if (selected.contains(chapter)) {
                JsonObject data = chapter.toJson();
                data.addProperty("filename", chapter.getFilename());
                data.addProperty("index", index);
                chapters.add(data);
            }
            index++;
        }
        edit.add("chapters", chapters);
        return edit;
    }

    /** Only for a server-authored edit, either from the history or received by a client. */
    public static Set<Chapter> replay(QuestBook book, JsonObject edit) {
        String name = JsonUtil.getString(edit, "op", "");
        Set<Chapter> changed = new LinkedHashSet<>();
        if (SETTINGS.equals(name)) {
            List<Quest> quests = BookEdits.selection(book, edit);
            JsonArray previous = JsonUtil.getArray(edit, "previous");
            if (previous.size() != quests.size()) throw new IllegalArgumentException("Missing quest settings");
            for (int i = 0; i < quests.size(); i++) {
                Quest q = quests.get(i);
                JsonObject fields = previous.get(i)
                    .getAsJsonObject();
                // Original sizes may come from imported books and fall outside the editor's size presets.
                for (QuestSetting field : QuestSetting.values()) {
                    if (fields.has(field.key)) field.set(q, fields.getAsJsonPrimitive(field.key));
                }
                changed.add(q.getChapter());
            }
            book.markChanged();
            return changed;
        }
        if (POSITIONS.equals(name)) {
            for (JsonElement move : JsonUtil.getArray(edit, "moves"))
                changed.addAll(BookEdits.apply(book, move.getAsJsonObject()));
            return changed;
        }
        if (!RESTORE.equals(name)) return BookEdits.apply(book, edit);
        JsonArray chapters = JsonUtil.getArray(edit, "chapters");
        // Unregister all affected ids first. A quest may currently be registered in the other chapter.
        for (JsonElement element : chapters) {
            long id = Ids.parse(JsonUtil.getString(element.getAsJsonObject(), "id", ""));
            QuestObject previous = book.get(id);
            if (previous instanceof Chapter) book.removeChapter((Chapter) previous);
        }
        for (JsonElement element : chapters) {
            JsonObject data = element.getAsJsonObject();
            Chapter restored = Chapter.fromJson(book, JsonUtil.getString(data, "filename", ""), data);
            book.moveChapter(restored, JsonUtil.getInt(data, "index", 0));
            changed.add(restored);
        }
        return changed;
    }
}
