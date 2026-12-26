package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.util.Durations;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class QuestBatchTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Chapter");
    private final Quest a = chapter.createQuest(-3, 5);
    private final Quest b = chapter.createQuest(-2, -1);
    private final Quest c = chapter.createQuest(7, 0);
    private final List<Quest> group = Arrays.asList(c, a, b);

    @Test
    void onlyChosenPropertiesChangeAndProgressAndReferencesStayIntact() {
        Quest outside = chapter.createQuest(10, 10);
        QuestLink link = book.createChapter("Other")
            .addLink(a, 9, 8);
        a.setVisibility(Visibility.COMPLETED);
        a.setRepeatable(true);
        a.setRepeatCooldown(700);
        a.setTitle("Original");
        a.addDependency(outside);
        a.setLineHidden(outside, true);
        Task task = a.addTask(BuiltinTypes.CHECKMARK_TASK);
        Reward reward = a.addReward(BuiltinTypes.XP_REWARD);
        UUID author = UUID.randomUUID();
        TeamProgress team = new TeamProgress(author);
        team.setProgress(task.getId(), 1);
        team.setCompleted(a.getId(), 10);
        team.setClaimed(author, reward);
        JsonObject patch = new JsonObject();
        patch.addProperty("optional", true);
        patch.addProperty("size", 2);
        assertEquals(Collections.singleton(chapter), BookEdits.apply(book, BookEdits.updateQuests(group, patch)));
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.ROW));
        assertTrue(a.isOptional() && b.isOptional() && c.isOptional());
        assertFalse(outside.isOptional());
        assertEquals(1, outside.getSize());
        assertEquals(10, outside.getY());
        assertEquals(Visibility.COMPLETED, a.getVisibility());
        assertEquals(Visibility.ALWAYS, b.getVisibility());
        assertEquals(700, a.getRepeatCooldown());
        assertTrue(a.isRepeatable());
        assertEquals("Original", a.getTitle());
        assertTrue(a.isLineHidden(outside));
        assertSame(
            outside,
            a.getDependencies()
                .get(0));
        assertSame(
            task,
            a.getTasks()
                .get(0));
        assertSame(
            reward,
            a.getRewards()
                .get(0));
        assertTrue(team.isCompleted(a) && team.isComplete(task) && team.isClaimed(author, reward));
        assertSame(a, link.getQuest());
        assertEquals(9, link.getX());
        assertEquals(8, link.getY());
    }

    @Test
    void previewNeverMutatesTheBookAndMatchesAllFinalLayouts() {
        for (QuestLayout layout : QuestLayout.values()) {
            QuestBook clone = BookSync.read(BookSync.write(book));
            int version = book.getVersion();
            JsonObject before = BookSync.write(book);
            Map<Quest, QuestLayout.Position> preview = layout.preview(group);
            assertEquals(before, BookSync.write(book));
            assertEquals(version, book.getVersion());
            BookEdits.apply(clone, BookEdits.alignQuests(group, layout));
            for (Quest q : group) {
                Quest moved = clone.getQuest(q.getId());
                assertEquals(preview.containsKey(q) ? preview.get(q).x : q.getX(), moved.getX());
                assertEquals(preview.containsKey(q) ? preview.get(q).y : q.getY(), moved.getY());
            }
        }
    }

    @Test
    void alignsCentersAndPreservesTheOtherAxis() {
        for (QuestLayout layout : Arrays.asList(QuestLayout.LEFT, QuestLayout.CENTER_X, QuestLayout.RIGHT)) {
            double x = layout == QuestLayout.LEFT ? -3 : layout == QuestLayout.CENTER_X ? 2 : 7;
            assertEquals(
                x,
                layout.preview(group)
                    .get(b).x);
            assertEquals(
                -1,
                layout.preview(group)
                    .get(b).y);
        }
        for (QuestLayout layout : Arrays.asList(QuestLayout.TOP, QuestLayout.CENTER_Y, QuestLayout.BOTTOM)) {
            double y = layout == QuestLayout.TOP ? -1 : layout == QuestLayout.CENTER_Y ? 2 : 5;
            assertEquals(
                y,
                layout.preview(group)
                    .get(c).y);
            assertEquals(
                7,
                layout.preview(group)
                    .get(c).x);
        }
        a.setPosition(-1.28, 1.18);
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.GRID));
        assertEquals(-1.5, a.getX());
        assertEquals(1, a.getY());
    }

    @Test
    void distributionPreservesBoundsRegardlessOfSelectionOrder() {
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.DISTRIBUTE_X));
        assertEquals(-3, a.getX());
        assertEquals(2, b.getX());
        assertEquals(7, c.getX());
        assertEquals(-1, b.getY());
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.DISTRIBUTE_Y));
        assertEquals(-1, b.getY());
        assertEquals(2, c.getY());
        assertEquals(5, a.getY());
        assertEquals(7, c.getX());
    }

    @Test
    void rowAndColumnSpreadStackedQuestsAndRespectIconSize() {
        b.setSize(2.5);
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.LEFT));
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.ROW));
        assertEquals(-5.5, b.getX());
        assertEquals(-3, c.getX());
        assertEquals(-0.5, a.getX());
        for (Quest q : group) assertEquals(2, q.getY());
        BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.COLUMN));
        for (Quest q : group) assertEquals(-3, q.getX());
        assertEquals(-0.5, b.getY());
        assertEquals(2, c.getY());
        assertEquals(4.5, a.getY());
    }

    @Test
    void malformedSettingsAndInvalidSelectionsAreAtomic() {
        JsonObject before = BookSync.write(book);
        for (String invalid : Arrays.asList(
            "{}",
            "{'title':'bad'}",
            "{'optional':true,'shape':'unknown'}",
            "{'shape':1}",
            "{'shape':'star','border_color':-2}",
            "{'border_color':16777216}",
            "{'border_color':123.75}",
            "{'border_color':'123'}",
            "{'size':0}",
            "{'optional':'false'}",
            "{'visibility':'wrong'}",
            "{'auto_claim':true,'task_mode':'wrong'}",
            "{'repeat_cooldown':1.5}",
            "{'repeat_cooldown':-1}",
            "{'dependency_mode':null}",
            "{'repeat_cooldown':99999999999999999999}")) {
            JsonObject patch = new JsonParser().parse(invalid)
                .getAsJsonObject();
            assertThrows(
                IllegalArgumentException.class,
                () -> BookEdits.apply(book, BookEdits.updateQuests(group, patch)));
        }
        JsonObject patch = new JsonObject();
        patch.addProperty("size", 2);
        assertThrows(
            IllegalArgumentException.class,
            () -> BookEdits.apply(book, BookEdits.updateQuests(Arrays.asList(a, a), patch)));
        JsonObject unknown = BookEdits.alignQuests(group, QuestLayout.TOP);
        unknown.addProperty("layout", "unknown");
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, unknown));
        assertEquals(before, BookSync.write(book));
        JsonObject stale = BookEdits.updateQuests(group, patch);
        JsonObject staleLayout = BookEdits.alignQuests(group, QuestLayout.ROW);
        BookEdits.apply(book, BookEdits.moveQuestToChapter(b, book.createChapter("Other")));
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, stale));
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, staleLayout));
        assertEquals(1, c.getSize());
        assertEquals(0, c.getY());
    }

    @Test
    void invalidLayoutFailsBeforeMovingAnyQuest() {
        for (Quest q : group) q.setPosition(100000, q.getY());
        JsonObject before = BookSync.write(book);
        assertThrows(
            IllegalArgumentException.class,
            () -> BookEdits.apply(book, BookEdits.alignQuests(group, QuestLayout.ROW)));
        assertEquals(before, BookSync.write(book));
    }

    @Test
    void largeSelectionsUseCompactRequestsAndSurviveReload(@TempDir File directory) throws IOException {
        for (int i = 0; i < 700; i++) chapter.createQuest(i, 2);
        QuestBookStorage storage = new QuestBookStorage(directory);
        storage.save(book);
        JsonObject settings = new JsonObject();
        settings.addProperty("auto_claim", true);
        settings.addProperty("size", 1.5);
        settings.addProperty("shape", "hexagon");
        settings.addProperty("border_color", 0x135AC0);
        for (JsonObject edit : Arrays.asList(
            BookEdits.updateQuests(chapter.getQuests(), settings),
            BookEdits.alignQuests(chapter.getQuests(), QuestLayout.ROW))) {
            assertTrue(MessageEditRequest.fits(edit));
            storage.saveChapters(book, BookEdits.apply(book, edit));
        }
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
    }

    @Test
    void cooldownRejectsOverflowAndAcceptsZeroAndCombinedUnits() {
        assertEquals(0, Durations.parse("0"));
        assertEquals(5400, Durations.parse("1h30m"));
        assertEquals(-1, Durations.parse("99999999999999999999"));
        assertEquals(-1, Durations.parse("999999999999999999d"));
    }
}
