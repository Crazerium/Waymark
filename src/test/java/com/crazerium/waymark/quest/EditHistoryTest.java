package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.QuestTemplates;
import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.network.MessageBlob;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cpw.mods.fml.common.registry.WaymarkTestItems;

class EditHistoryTest {

    private final UUID author = UUID.randomUUID();
    private final QuestBook book = new QuestBook();
    private final EditHistory history = new EditHistory(book);
    private final Chapter first = book.createChapter("First");
    private final Chapter second = book.createChapter("Second");
    private final Quest a = first.createQuest(0.1, 0.2);
    private final Quest b = first.createQuest(2, 1);
    private final Quest c = second.createQuest(0, 0);

    private EditHistory.Result edit(JsonObject op) {
        EditHistory.Result result = history.apply(author, op);
        assertNotNull(result.edit, result.feedback);
        return result;
    }

    private void roundTrip(JsonObject op) {
        JsonObject before = BookSync.write(book);
        QuestBook client = BookSync.read(before);
        replay(client, edit(op));
        JsonObject after = BookSync.write(book);
        replay(client, edit(BookEdits.history(false)));
        assertEquals(before, BookSync.write(book));
        replay(client, edit(BookEdits.history(true)));
        assertEquals(after, BookSync.write(book));
    }

    private void replay(QuestBook client, EditHistory.Result result) {
        EditHistory.replay(
            client,
            new JsonParser().parse(result.edit.toString())
                .getAsJsonObject());
        assertEquals(BookSync.write(book), BookSync.write(client));
    }

    @Test
    void chapterBackgroundsPersistAndReplayAsOneEdit(@TempDir File directory) throws IOException {
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        assertFalse(
            first.toJson()
                .has("backgrounds"));
        ChapterImage sky = new ChapterImage("sky.png", -2.25, 3.5, 12, 65);
        ChapterImage logo = new ChapterImage("logo.png", 0, 0, 1.5, 100);
        JsonObject layers = BookEdits.backgrounds(first, Arrays.asList(sky, logo));
        QuestBook client = BookSync.read(BookSync.write(book));
        EditHistory.Result result = edit(layers);
        replay(client, result);
        storage.saveChapters(book, result.changed);
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
        assertEquals(
            "sky.png",
            first.getBackgrounds()
                .get(0).name);
        assertEquals(
            "logo.png",
            first.getBackgrounds()
                .get(1).name);
        assertEquals(6, sky.height(512, 256));
        assertEquals(3, sky.width(256, 1024));
        replay(client, edit(BookEdits.history(false)));
        assertFalse(
            first.toJson()
                .has("backgrounds"));
        replay(client, edit(BookEdits.history(true)));
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
        JsonObject rename = first.properties();
        rename.addProperty("title", "Renamed");
        edit(BookEdits.updateChapter(first, rename));
        assertEquals(
            2,
            first.getBackgrounds()
                .size());
        roundTrip(BookEdits.backgrounds(first, Arrays.asList(logo, sky)));
        roundTrip(BookEdits.backgrounds(first, Collections.emptyList()));
        assertFalse(
            first.toJson()
                .has("backgrounds"));
        edit(layers);
        roundTrip(BookEdits.deleteChapter(first));
    }

    @Test
    void badBackgroundEditsAreAtomicButBadFileLayersDoNotHideQuests() {
        ChapterImage image = new ChapterImage("tree.png", 3, 5, 1, 50);
        JsonObject op = BookEdits.backgrounds(first, Arrays.asList(image, image));
        JsonObject bad = op.getAsJsonArray("backgrounds")
            .get(1)
            .getAsJsonObject();
        bad.addProperty("name", "../tree.png");
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, op));
        bad.addProperty("name", "tree.png");
        bad.addProperty("opacity", 50.5);
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, op));
        assertThrows(IllegalArgumentException.class, () -> new ChapterImage("tree.png", Double.NaN, 0, 1, 50));
        assertThrows(IllegalArgumentException.class, () -> new ChapterImage("tree.png", 0, 0, -1, 50));
        assertTrue(
            first.getBackgrounds()
                .isEmpty());
        assertEquals("nothing_to_undo", history.apply(author, BookEdits.history(false)).feedback);
        JsonObject file = first.toJson();
        file.add("backgrounds", op.get("backgrounds"));
        Chapter loaded = Chapter.fromJson(new QuestBook(), first.getFilename(), file);
        assertEquals(
            1,
            loaded.getBackgrounds()
                .size());
        assertEquals(
            first.getQuests()
                .size(),
            loaded.getQuests()
                .size());
    }

    @Test
    void changingStylesTogetherRestoresEachQuestsOwnShapeAndColor() {
        a.setShape(QuestShape.DIAMOND);
        b.setBorderColor(0x003366);
        b.addDependency(a);
        QuestLink link = second.addLink(b, 5, 6);
        JsonObject style = new JsonObject();
        style.addProperty("shape", "star");
        style.addProperty("border_color", 0xC95A0E);
        roundTrip(BookEdits.updateQuests(Arrays.asList(a, b), style));
        assertEquals(QuestShape.STAR, a.getShape());
        assertEquals(
            0xC95A0E,
            link.getQuest()
                .getBorderColor());
        assertEquals(QuestShape.SQUARE, c.getShape());
        assertEquals(Quest.AUTO_COLOR, c.getBorderColor());
        assertEquals(Collections.singletonList(a), b.getDependencies());
        JsonObject reset = new JsonObject();
        reset.addProperty("border_color", Quest.AUTO_COLOR);
        roundTrip(BookEdits.updateQuests(Collections.singleton(a), reset));
        assertEquals(QuestShape.STAR, a.getShape());
        assertFalse(
            a.toJson()
                .has("border_color"));
        assertEquals(0xC95A0E, b.getBorderColor());
        edit(BookEdits.history(false));
        edit(BookEdits.history(false));
        assertEquals(QuestShape.DIAMOND, a.getShape());
        assertEquals(Quest.AUTO_COLOR, a.getBorderColor());
        assertEquals(QuestShape.SQUARE, b.getShape());
        assertEquals(0x003366, b.getBorderColor());
    }

    @Test
    void templateInstancesAreIndependentAndReplayAsSingleCreations(@TempDir File directory) throws IOException {
        b.setTitle("Mixer");
        b.setSubtitle("LV");
        b.setDescription(Arrays.asList("Первая страница", "Second"));
        b.setShape(QuestShape.DIAMOND);
        b.setSize(1.75);
        b.setBorderColor(0x4290FE);
        b.setOptional(true);
        b.setRepeatable(true);
        b.setRepeatCooldown(400);
        b.addDependency(a);
        b.setLineHidden(a, true);
        b.setLineStyle(a, new LineStyle(LineStyle.Kind.CURVED, 0xFF88CC, 3));
        ItemTask task = b.addTask(BuiltinTypes.ITEM_TASK);
        task.setCount(42);
        task.getFilter()
            .setItems(Collections.singletonList(new ItemStack(WaymarkTestItems.MACHINE, 1, 7)));
        b.addReward(BuiltinTypes.XP_REWARD)
            .setAmount(50);
        b.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD)
            .setTarget(a);
        JsonObject before = BookSync.write(book);
        File file = new File(directory, "templates.json");
        new QuestTemplates(file).save("Смеситель", new QuestTemplates.Entry(b));
        assertEquals(before, BookSync.write(book));
        b.setTitle("Edited after saving");
        task.setCount(99);
        QuestTemplates.Entry template = new QuestTemplates(file).get("Смеситель");
        assertEquals(
            7,
            template.icon()
                .getItemDamage());
        assertEquals(1, template.taskCount());
        assertEquals(2, template.rewardCount());
        for (int i = 0; i < 2; i++) {
            JsonObject op = template.create(second, 4 + i * 2, -3);
            JsonObject data = op.getAsJsonObject("data");
            for (String key : Arrays.asList("id", "x", "y", "dependencies", "hidden_lines", "line_styles"))
                assertFalse(data.has(key));
            long id = book.newId();
            op.addProperty("id", Ids.format(id));
            for (String key : Arrays.asList("tasks", "rewards")) {
                for (com.google.gson.JsonElement e : data.getAsJsonArray(key)) {
                    assertFalse(
                        e.getAsJsonObject()
                            .has("id"));
                    e.getAsJsonObject()
                        .addProperty("id", Ids.format(book.newId()));
                }
            }
            roundTrip(op);
            Quest q = book.getQuest(id);
            assertEquals(4 + i * 2, q.getX());
            assertEquals(-3, q.getY());
            assertEquals("Mixer", q.getTitle());
            assertEquals(b.getDescription(), q.getDescription());
            assertTrue(q.isOptional() && q.isRepeatable());
            assertEquals(400, q.getRepeatCooldown());
            assertTrue(
                q.getDependencies()
                    .isEmpty());
            assertEquals(QuestShape.DIAMOND, q.getShape());
            assertEquals(0x4290FE, q.getBorderColor());
            assertEquals(1.75, q.getSize());
            assertEquals(
                42,
                q.getTasks()
                    .get(0)
                    .getMaxProgress());
            assertEquals(
                2,
                q.getRewards()
                    .size());
            assertEquals(
                Ids.format(a.getId()),
                q.toJson()
                    .getAsJsonArray("rewards")
                    .get(1)
                    .getAsJsonObject()
                    .get("quest")
                    .getAsString());
        }
        first.removeQuest(a);
        assertTrue(template.hasMissingTarget(book));
        assertThrows(IllegalArgumentException.class, () -> template.create(second, 0, 0));
    }

    @Test
    void templateLibraryPersistsRenamesAndDeletesWithoutChangingPlacedQuests(@TempDir File directory)
        throws IOException {
        File file = new File(directory, "templates.json");
        QuestTemplates templates = new QuestTemplates(file);
        templates.save("A", new QuestTemplates.Entry(a));
        templates.save("B", new QuestTemplates.Entry(b));
        assertThrows(IllegalArgumentException.class, () -> templates.rename("A", "B"));
        assertThrows(IllegalArgumentException.class, () -> templates.save("   ", new QuestTemplates.Entry(a)));
        templates.rename("A", "C");
        templates.delete("B");
        assertEquals(Collections.singletonList("C"), new QuestTemplates(file).names());
        assertEquals(
            2,
            first.getQuests()
                .size());
        QuestBookStorage.writeJson(file, new JsonObject());
        assertThrows(IOException.class, () -> new QuestTemplates(file));
        assertEquals(new JsonObject(), QuestBookStorage.readJson(file));
    }

    @Test
    void catalogDropCreatesLocalizedNonConsumingTaskAndLinkInOneUndoStep() {
        Item machine = WaymarkTestItems.MACHINE;
        ItemStack sample = new ItemStack(machine, 64, 42).setStackDisplayName("Mixer");
        long id = book.newId();
        JsonObject op = BookEdits.createItemQuest(first, 4.5, -2, sample, 128, c);
        op.addProperty("id", Ids.format(id));
        op.getAsJsonObject("data")
            .getAsJsonArray("tasks")
            .get(0)
            .getAsJsonObject()
            .addProperty("id", Ids.format(book.newId()));
        assertEquals(64, sample.stackSize);
        roundTrip(op);
        Quest created = book.getQuest(id);
        assertEquals(4.5, created.getX());
        assertEquals(-2, created.getY());
        assertEquals(Collections.singletonList(c), created.getDependencies());
        assertEquals(
            1,
            created.getTasks()
                .size());
        ItemTask task = (ItemTask) created.getTasks()
            .get(0);
        assertTrue(task.isAutoDetected());
        assertEquals(128, task.getCount());
        assertTrue(
            task.getFilter()
                .matches(sample));
        assertFalse(
            task.getFilter()
                .matches(new ItemStack(machine, 1, 42)));
        assertEquals(
            42,
            created.getIcon()
                .getItemDamage());
        assertEquals(1, created.getIcon().stackSize);
        assertEquals("Mixer", created.getDisplayTitle());
        assertTrue(
            created.getTitle()
                .isEmpty());
    }

    @Test
    void catalogDropWithoutLinkOrNbtNeedsNoSpecialMatching() {
        ItemStack sample = new ItemStack(WaymarkTestItems.MACHINE, 16, 5);
        JsonObject op = BookEdits.createItemQuest(first, 1, 2, sample, 1, null);
        assertFalse(op.has("dependency"));
        JsonObject task = op.getAsJsonObject("data")
            .getAsJsonArray("tasks")
            .get(0)
            .getAsJsonObject();
        assertFalse(task.has("match_nbt"));
        assertFalse(
            task.getAsJsonObject("item")
                .has("count"));
        assertEquals(
            5,
            task.getAsJsonObject("item")
                .get("damage")
                .getAsInt());
        assertEquals(16, sample.stackSize);
        assertThrows(IllegalArgumentException.class, () -> BookEdits.createItemQuest(first, 0, 0, sample, 0, null));
    }

    @Test
    void staleSourceDoesNotLeaveAnOrphanQuestOrUndoStep() {
        JsonObject op = BookEdits.createQuest(first, 2, 1);
        op.addProperty("id", Ids.format(book.newId()));
        op.addProperty("dependency", Ids.format(book.newId()));
        JsonObject before = BookSync.write(book);
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, op));
        assertEquals(before, BookSync.write(book));
        assertEquals("nothing_to_undo", history.apply(author, BookEdits.history(false)).feedback);
    }

    @Test
    void lineStylesArePerPrerequisiteAndSurviveReloadAndHistory(@TempDir File directory) throws IOException {
        b.addDependency(a);
        b.addDependency(c);
        b.setLineHidden(a, true);
        first.addLink(c, 9, 9);
        assertFalse(
            b.toJson()
                .has("line_styles"));
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        LineStyle curve = new LineStyle(LineStyle.Kind.CURVED, 0x0080A2, 5);
        LineStyle dashed = new LineStyle(LineStyle.Kind.DASHED, 0, 1);
        roundTrip(BookEdits.lineStyle(b, c, curve));
        assertTrue(
            b.getLineStyle(a)
                .sameAs(LineStyle.DEFAULT));
        assertTrue(
            b.getLineStyle(c)
                .sameAs(curve));
        assertTrue(b.isLineHidden(a));
        EditHistory.Result result = edit(BookEdits.lineStyle(b, c, dashed));
        assertEquals(Collections.singleton(first), result.changed);
        storage.saveChapters(book, result.changed);
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
        assertTrue(
            storage.load()
                .getQuest(b.getId())
                .getLineStyle(c)
                .sameAs(dashed));
        edit(BookEdits.history(false));
        assertTrue(
            b.getLineStyle(c)
                .sameAs(curve));
        roundTrip(BookEdits.lineStyle(b, c, LineStyle.DEFAULT));
        assertFalse(
            b.toJson()
                .has("line_styles"));
        assertEquals(Arrays.asList(a, c), b.getDependencies());
        assertTrue(b.isLineHidden(a));
    }

    @Test
    void malformedAndOrphanedLineStylesLeaveOtherDependenciesIntact() {
        b.addDependency(a);
        b.addDependency(c);
        LineStyle curve = new LineStyle(LineStyle.Kind.CURVED, 0xFFA726, 3);
        edit(BookEdits.lineStyle(b, c, curve));
        JsonObject saved = BookSync.write(book);
        JsonObject styles = saved.getAsJsonArray("chapters")
            .get(0)
            .getAsJsonObject()
            .getAsJsonArray("quests")
            .get(1)
            .getAsJsonObject()
            .getAsJsonObject("line_styles");
        JsonObject broken = curve.toJson();
        broken.addProperty("width", -1);
        styles.add(Ids.format(a.getId()), broken);
        styles.add(Ids.format(b.getId()), curve.toJson());
        Quest loaded = BookSync.read(saved)
            .getQuest(b.getId());
        assertEquals(b.getDependencyIds(), loaded.getDependencyIds());
        assertTrue(
            loaded.getLineStyle(a)
                .sameAs(LineStyle.DEFAULT));
        assertTrue(
            loaded.getLineStyle(c)
                .sameAs(curve));
        assertEquals(b.toJson(), loaded.toJson());
    }

    @Test
    void removingAndRestoringStyledDependenciesKeepsOnlyExistingLines() {
        b.addDependency(a);
        b.addDependency(c);
        LineStyle style = new LineStyle(LineStyle.Kind.ORTHOGONAL, Quest.AUTO_COLOR, 8);
        edit(BookEdits.lineStyle(b, a, style));
        edit(BookEdits.lineStyle(b, c, style));
        JsonObject before = BookSync.write(book);
        edit(BookEdits.toggleDependency(b, a));
        assertTrue(
            b.getLineStyle(a)
                .sameAs(LineStyle.DEFAULT));
        assertTrue(
            b.getLineStyle(c)
                .sameAs(style));
        edit(BookEdits.history(false));
        assertEquals(before, BookSync.write(book));
        roundTrip(BookEdits.deleteQuest(c));
        assertFalse(
            book.getQuest(b.getId())
                .toJson()
                .getAsJsonObject("line_styles")
                .has(Ids.format(c.getId())));
    }

    @Test
    void copyingAStyledBranchRemapsInternalButNotExternalLines() {
        b.addDependency(a);
        b.addDependency(c);
        LineStyle internal = new LineStyle(LineStyle.Kind.DASHED, 0xFF5500, 3);
        LineStyle external = new LineStyle(LineStyle.Kind.CURVED, 0xFFFFFF, 1);
        edit(BookEdits.lineStyle(b, a, internal));
        edit(BookEdits.lineStyle(b, c, external));
        JsonObject copy = BookEdits.group(BookEdits.COPY_QUESTS, Arrays.asList(a, b), first, 3, 0);
        QuestCopies.assignIds(book, copy);
        edit(copy);
        Quest from = first.getQuests()
            .get(2),
            to = first.getQuests()
                .get(3);
        assertTrue(
            to.getLineStyle(from)
                .sameAs(internal));
        assertTrue(
            to.getLineStyle(c)
                .sameAs(external));
        assertTrue(
            to.getLineStyle(a)
                .sameAs(LineStyle.DEFAULT));
        JsonObject rename = to.toJson();
        rename.remove("line_styles");
        rename.addProperty("title", "Renamed");
        edit(BookEdits.updateQuest(to, rename));
        assertTrue(
            to.getLineStyle(from)
                .sameAs(internal));
        assertTrue(
            to.getLineStyle(c)
                .sameAs(external));
    }

    @Test
    void invalidLineEditsDoNotChangeDependenciesOrPolluteHistory() {
        b.addDependency(a);
        JsonObject before = BookSync.write(book);
        for (String invalid : Arrays.asList(
            "{'style':'wrong','color':0,'width':2}",
            "{'style':'curved','color':-2,'width':2}",
            "{'style':'curved','color':16777216,'width':2}",
            "{'style':'curved','color':0,'width':1.5}",
            "{'style':'straight','color':0,'width':9}",
            "{'style':'dashed','color':0,'width':0}",
            "{'style':'orthogonal','color':'0','width':2}",
            "{}")) {
            JsonObject op = BookEdits.lineStyle(b, a, LineStyle.DEFAULT);
            op.add("data", new JsonParser().parse(invalid));
            assertThrows(IllegalArgumentException.class, () -> history.apply(author, op));
        }
        assertThrows(
            IllegalArgumentException.class,
            () -> history.apply(author, BookEdits.lineStyle(b, c, LineStyle.DEFAULT)));
        assertEquals(before, BookSync.write(book));
        assertEquals("nothing_to_undo", history.apply(author, BookEdits.history(false)).feedback);
    }

    @Test
    void movesAndBranchingHistory() {
        edit(BookEdits.moveQuest(a, 2, 3));
        edit(BookEdits.moveQuest(a, 4, 5));
        edit(BookEdits.history(false));
        assertEquals(2, a.getX());
        edit(BookEdits.history(false));
        assertEquals(0.1, a.getX());
        assertEquals("nothing_to_undo", history.apply(author, BookEdits.history(false)).feedback);
        edit(BookEdits.history(true));
        assertEquals(2, a.getX());
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, BookEdits.moveQuest(a, 200000, 0)));
        edit(BookEdits.history(true));
        assertEquals(4, a.getX());
        edit(BookEdits.history(false));
        edit(BookEdits.moveQuest(b, 5, 6));
        assertEquals("nothing_to_redo", history.apply(author, BookEdits.history(true)).feedback);
        assertEquals(2, a.getX());
    }

    @Test
    void deletingSelectionRestoresLinksHiddenDependenciesAndProgressInOneStep(@TempDir File directory)
        throws IOException {
        Quest keep = first.createQuest(7, 9);
        Chapter linked = book.createChapter("Links");
        Chapter unrelated = book.createChapter("Unrelated");
        b.addDependency(a);
        keep.addDependency(a);
        c.addDependency(a);
        c.addDependency(keep);
        c.addDependency(b);
        c.setLineHidden(b, true);
        linked.addLink(a, 1, 2);
        linked.addLink(keep, 3, 4);
        linked.addLink(b, 5, 6);
        linked.addLink(a, 7, 8);
        Task task = a.addTask(BuiltinTypes.CHECKMARK_TASK);
        Reward reward = b.addReward(BuiltinTypes.XP_REWARD);
        TeamProgress team = new TeamProgress(author);
        team.setProgress(task.getId(), 1);
        team.setCompleted(b.getId(), 42);
        team.setClaimed(author, reward);
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        JsonObject before = BookSync.write(book);
        QuestBook client = BookSync.read(before);

        EditHistory.Result deletion = edit(BookEdits.deleteQuests(Arrays.asList(b, a)));
        assertEquals(3, deletion.changed.size());
        assertFalse(deletion.changed.contains(unrelated));
        assertEquals(Collections.singletonList(keep), first.getQuests());
        assertTrue(
            keep.getDependencyIds()
                .isEmpty());
        assertEquals(Collections.singletonList(keep), c.getDependencies());
        assertFalse(c.isLineHidden(b));
        assertEquals(
            1,
            linked.getLinks()
                .size());
        assertEquals(
            keep,
            linked.getLinks()
                .get(0)
                .getQuest());
        for (QuestObject removed : Arrays.asList(a, b, task, reward)) assertNull(book.get(removed.getId()));
        replay(client, deletion);
        storage.saveChapters(book, deletion.changed);
        JsonObject after = BookSync.write(book);
        assertEquals(after, BookSync.write(storage.load()));

        EditHistory.Result undo = edit(BookEdits.history(false));
        replay(client, undo);
        storage.saveChapters(book, undo.changed);
        assertEquals(before, BookSync.write(storage.load()));
        assertTrue(team.isComplete((Task) book.get(task.getId())));
        assertTrue(team.isCompleted(book.getQuest(b.getId())));
        assertTrue(team.isClaimed(author, (Reward) book.get(reward.getId())));
        assertEquals("nothing_to_undo", history.apply(author, BookEdits.history(false)).feedback);

        EditHistory.Result redo = edit(BookEdits.history(true));
        replay(client, redo);
        storage.saveChapters(book, redo.changed);
        assertEquals(after, BookSync.write(storage.load()));
    }

    @Test
    void invalidOrStaleDeletionsDoNotPartiallyApplyOrReplaceHistory() {
        JsonObject stale = BookEdits.deleteQuests(Arrays.asList(a, b));
        edit(BookEdits.moveQuestToChapter(b, second));
        JsonObject before = BookSync.write(book);
        int version = book.getVersion();
        assertThrows(IllegalArgumentException.class, () -> BookEdits.deleteQuests(Collections.emptyList()));
        for (JsonObject request : Arrays
            .asList(stale, BookEdits.deleteQuests(Arrays.asList(a, a)), BookEdits.deleteQuests(Arrays.asList(a, c)))) {
            assertThrows(IllegalArgumentException.class, () -> history.apply(author, request));
            assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, request));
        }
        assertEquals(version, book.getVersion());
        assertEquals(before, BookSync.write(book));
        edit(BookEdits.history(false));
        assertEquals(
            first.getId(),
            book.getQuest(b.getId())
                .getChapter()
                .getId());
    }

    @Test
    void oversizedDeletionIsRefusedBeforeMutationAndPreviousStepSurvives() {
        EditHistory limited = new EditHistory(book, 512);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 50; i++) text.append(UUID.randomUUID());
        a.setDescription(Collections.singletonList(text.toString()));
        limited.apply(author, BookEdits.moveQuest(a, 5, 5));
        JsonObject before = BookSync.write(book);
        EditHistory.Result result = limited.apply(author, BookEdits.deleteQuests(first.getQuests()));
        assertNull(result.edit);
        assertEquals("delete_too_large", result.feedback);
        assertEquals(before, BookSync.write(book));
        assertEquals("undone", limited.apply(author, BookEdits.history(false)).feedback);
        assertEquals(0.1, a.getX());
    }

    @Test
    void deletingEveryQuestLeavesTheChapterAndItsLinksToOtherChapters() {
        first.addLink(c, 9, 8);
        for (int i = 0; i < 700; i++) first.createQuest(i, 0)
            .addTask(BuiltinTypes.CHECKMARK_TASK);
        JsonObject request = BookEdits.deleteQuests(first.getQuests());
        assertTrue(MessageEditRequest.fits(request));
        roundTrip(request);
        assertEquals(
            2,
            book.getChapters()
                .size());
        Chapter empty = (Chapter) book.get(first.getId());
        assertTrue(
            empty.getQuests()
                .isEmpty());
        assertEquals(
            c,
            empty.getLinks()
                .get(0)
                .getQuest());
    }

    @Test
    void deletedChapterRestoresFilesReferencesAndIds(@TempDir File directory) throws IOException {
        Chapter third = book.createChapter("Third");
        Chapter unrelated = book.createChapter("Unrelated");
        b.addDependency(c);
        b.setLineHidden(c, true);
        third.addLink(c, 2, 3);
        Task task = c.addTask(BuiltinTypes.CHECKMARK_TASK);
        Reward reward = c.addReward(BuiltinTypes.XP_REWARD);
        TeamProgress team = new TeamProgress(author);
        team.setProgress(task.getId(), 1);
        team.setClaimed(author, reward);
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        JsonObject before = BookSync.write(book);
        QuestBook client = BookSync.read(before);
        EditHistory.Result deletion = edit(BookEdits.deleteChapter(second));
        storage.saveChapters(book, deletion.changed);
        replay(client, deletion);
        assertNull(
            storage.load()
                .get(c.getId()));
        EditHistory.Result undo = edit(BookEdits.history(false));
        assertEquals(3, undo.changed.size());
        assertEquals(unrelated, book.get(unrelated.getId()));
        storage.saveChapters(book, undo.changed);
        replay(client, undo);
        assertEquals(before, BookSync.write(storage.load()));
        assertTrue(team.isComplete((Task) book.get(task.getId())));
        assertTrue(team.isClaimed(author, (Reward) book.get(reward.getId())));
        EditHistory.Result redo = edit(BookEdits.history(true));
        storage.saveChapters(book, redo.changed);
        replay(client, redo);
        assertNull(
            storage.load()
                .get(c.getId()));
    }

    @Test
    void movingBetweenChaptersRestoresRemovedLinksAndOrder() {
        second.addLink(b, 1, 3);
        second.addLink(a, 2, 4);
        b.addDependency(a);
        roundTrip(BookEdits.group(BookEdits.MOVE_QUESTS, Arrays.asList(b, a), second, 0, 0));
    }

    @Test
    void copyingAndMovingAGroupAreSingleSteps() {
        a.addTask(BuiltinTypes.CHECKMARK_TASK);
        b.addDependency(a);
        JsonObject copy = BookEdits.group(BookEdits.COPY_QUESTS, Arrays.asList(a, b), second, 1, 4);
        QuestCopies.assignIds(book, copy);
        roundTrip(copy);
        roundTrip(BookEdits.group(BookEdits.MOVE_QUESTS, Arrays.asList(a, b), first, 3.75, -9));
        edit(BookEdits.history(false));
        edit(BookEdits.history(false));
        assertEquals(
            3,
            book.getAllQuests()
                .size());
        edit(BookEdits.history(true));
        assertEquals(
            5,
            book.getAllQuests()
                .size());
    }

    @Test
    void creationAndChangesPreserveServerAssignedIds() {
        JsonObject create = BookEdits.createChapter("Third");
        create.addProperty("id", Ids.format(book.newId()));
        create.addProperty("filename", "third");
        roundTrip(create);
        roundTrip(BookEdits.moveChapter(second, 0));
        JsonObject properties = new JsonObject();
        properties.addProperty("title", "Renamed");
        roundTrip(BookEdits.updateChapter(second, properties));
        JsonObject quest = BookEdits.createQuest(first, 4, 2);
        quest.addProperty("id", Ids.format(book.newId()));
        roundTrip(quest);
        a.addTask(BuiltinTypes.CHECKMARK_TASK);
        a.addReward(BuiltinTypes.XP_REWARD);
        a.addDependency(c);
        a.setLineHidden(c, true);
        JsonObject data = a.toJson();
        data.remove("tasks");
        data.remove("rewards");
        data.addProperty("title", "Changed");
        roundTrip(BookEdits.updateQuest(a, data));
    }

    @Test
    void linkAndDependencyEditsAndDeletion() {
        b.addDependency(a);
        b.setLineHidden(a, true);
        c.addDependency(a);
        roundTrip(BookEdits.addLink(second, a, 3, 5));
        roundTrip(BookEdits.moveLink(second, 0, 8, 9));
        roundTrip(BookEdits.deleteLink(second, 0));
        roundTrip(
            BookEdits.group(BookEdits.LINK_QUESTS, Arrays.asList(a, b), (Chapter) book.get(second.getId()), 0, 0));
        roundTrip(BookEdits.toggleDependency(b, a));
        roundTrip(BookEdits.deleteQuest(book.getQuest(a.getId())));
    }

    @Test
    void settingsAndLayoutsAreSingleStepsAndReplayOnAnotherBook() {
        a.setSize(0.375);
        b.setSize(2);
        b.setOptional(true);
        b.setRepeatable(true);
        b.setRepeatCooldown(600);
        b.setVisibility(Visibility.NEVER);
        b.addDependency(a);
        b.setLineHidden(a, true);
        a.addTask(BuiltinTypes.CHECKMARK_TASK);
        b.addReward(BuiltinTypes.XP_REWARD);
        second.addLink(b, 5, 6);
        JsonObject patch = new JsonObject();
        patch.addProperty("size", 1.25);
        patch.addProperty("visibility", "unlocked");
        patch.addProperty("repeatable", true);
        patch.addProperty("repeat_cooldown", 3600);
        patch.addProperty("optional", false);
        patch.addProperty("auto_claim", true);
        patch.addProperty("task_mode", "any");
        patch.addProperty("dependency_mode", "one");
        List<Quest> group = Arrays.asList(b, a);
        roundTrip(BookEdits.updateQuests(group, patch));
        for (Quest q : group) {
            assertEquals(1.25, q.getSize());
            assertEquals(Visibility.UNLOCKED, q.getVisibility());
            assertTrue(q.isRepeatable() && q.isAutoClaim() && !q.isOptional());
            assertEquals(3600, q.getRepeatCooldown());
            assertEquals(LogicMode.ANY, q.getTaskMode());
            assertEquals(LogicMode.ONE, q.getDependencyMode());
        }
        roundTrip(BookEdits.alignQuests(group, QuestLayout.COLUMN));
        assertEquals(a.getX(), b.getX());
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, BookEdits.op("restore_settings")));
    }

    @Test
    void unchangedSelectionPreservesRedo() {
        List<Quest> group = Arrays.asList(a, b);
        JsonObject settings = new JsonObject();
        settings.addProperty("optional", false);
        edit(BookEdits.alignQuests(group, QuestLayout.TOP));
        edit(BookEdits.moveQuest(a, 9, 0));
        edit(BookEdits.history(false));
        int version = book.getVersion();
        assertNull(history.apply(author, BookEdits.updateQuests(group, settings)).edit);
        assertNull(history.apply(author, BookEdits.alignQuests(group, QuestLayout.TOP)).edit);
        assertEquals(version, book.getVersion());
        edit(BookEdits.history(true));
        assertEquals(9, a.getX());
    }

    @Test
    void cannotUndoAnotherAuthorOrSubmitRestorationData() {
        UUID other = UUID.randomUUID();
        edit(BookEdits.moveQuest(a, 1, 2));
        history.apply(other, BookEdits.moveQuest(b, 4, 5));
        assertEquals("other_editor", history.apply(author, BookEdits.history(false)).feedback);
        assertEquals(4, b.getX());
        history.apply(other, BookEdits.history(false));
        assertEquals(2, b.getX());
        assertEquals("other_editor", history.apply(author, BookEdits.history(true)).feedback);
        edit(BookEdits.history(false));
        assertEquals(0.1, a.getX());
        assertThrows(IllegalArgumentException.class, () -> history.apply(author, BookEdits.op("restore_chapters")));
        assertNull(new EditHistory(book).apply(author, BookEdits.history(true)).edit);
    }

    @Test
    void deletingTheLastChapterCanBeUndoneAndRedone() {
        JsonObject before = BookSync.write(book);
        edit(BookEdits.deleteChapter(first));
        edit(BookEdits.deleteChapter(second));
        assertTrue(
            book.getChapters()
                .isEmpty());
        edit(BookEdits.history(false));
        edit(BookEdits.history(false));
        assertEquals(before, BookSync.write(book));
        edit(BookEdits.history(true));
        edit(BookEdits.history(true));
        assertEquals(0, book.getObjectCount());
    }

    @Test
    void largeUndoIsAppliedOnlyAfterTheLastPart() {
        for (int i = 0; i < 1000; i++) {
            Quest q = first.createQuest(i, 0);
            q.addTask(BuiltinTypes.CHECKMARK_TASK);
            q.addReward(BuiltinTypes.XP_REWARD);
        }
        JsonObject before = BookSync.write(book);
        edit(BookEdits.deleteChapter(first));
        ClientQuests.setBook(BookSync.read(BookSync.write(book)));
        try {
            List<MessageBlob> parts = MessageBlob.split(MessageBlob.EDIT, edit(BookEdits.history(false)).edit);
            assertTrue(parts.size() > 1);
            MessageBlob.Handler handler = new MessageBlob.Handler();
            for (MessageBlob part : parts) {
                assertNull(
                    ClientQuests.getBook()
                        .get(first.getId()));
                handler.onMessage(part, null);
            }
            assertEquals(before, BookSync.write(ClientQuests.getBook()));
            ClientQuests.applyEdit(edit(BookEdits.history(true)).edit);
            assertEquals(BookSync.write(book), BookSync.write(ClientQuests.getBook()));
        } finally {
            ClientQuests.clear();
        }
    }

    @Test
    void singleQuestTransferRestoresLinkAndHiddenDependency() {
        second.addLink(a, 7, 8);
        b.addDependency(a);
        b.setLineHidden(a, true);
        roundTrip(BookEdits.moveQuestToChapter(a, second));
    }

    @Test
    void historyIsBounded() {
        for (int i = 1; i <= 70; i++) edit(BookEdits.moveQuest(a, i, 0));
        for (int i = 0; i < 64; i++) edit(BookEdits.history(false));
        assertNull(history.apply(author, BookEdits.history(false)).edit);
        assertEquals(6, a.getX());
    }
}
