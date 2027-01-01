package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.client.gui.QuestSearch.Filter;
import com.crazerium.waymark.item.ItemMissing;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.LogicMode;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.TaskType;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

class QuestDiagnosticsTest {

    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("Start");
    private final QuestSearch search = new QuestSearch();
    private final TeamProgress team = new TeamProgress(UUID.randomUUID());

    private Quest valid(Chapter parent) {
        Quest quest = parent.createQuest(0, 0);
        quest.addTask(BuiltinTypes.CHECKMARK_TASK);
        return quest;
    }

    private List<Quest> check(String input) {
        return search.find(book, team, true, input, Filter.ISSUES, null, Collections.emptyList());
    }

    private List<String> keys(Quest quest) {
        return search.issues(quest)
            .stream()
            .map(issue -> issue.key)
            .collect(Collectors.toList());
    }

    @Test
    void warnsOnlyAboutCycleMembersAcrossChaptersEvenWithAnotherEntryPoint() {
        Quest root = valid(chapter);
        Quest one = valid(chapter);
        Quest downstream = valid(chapter);
        Quest two = valid(book.createChapter("End"));
        one.addDependency(root);
        one.addDependency(two);
        one.setDependencyMode(LogicMode.ANY);
        two.addDependency(one);
        downstream.addDependency(one);
        chapter.addLink(two, 1, 2);
        assertEquals(Arrays.asList(one, two), check(""));
        assertEquals(Collections.singletonList("cycle"), keys(one));
        assertTrue(
            search.issues(one)
                .get(0).warning);
        two.removeDependency(one);
        assertTrue(check("").isEmpty());
    }

    @Test
    void handlesLargeImportedChainsWithoutRecursion() {
        Quest end = valid(chapter);
        Quest last = end;
        for (int i = 0; i < 10000; i++) {
            Quest next = valid(chapter);
            last.addDependency(next);
            last = next;
        }
        assertTrue(check("").isEmpty());
        last.addDependency(end);
        assertEquals(10001, check("").size());
        assertEquals(
            10001,
            search.issues(last)
                .get(0).detail);
    }

    @Test
    void preservesImportedUnknownTypesAndReportsMissingAndSelfReferences() {
        JsonObject raw = new JsonParser()
            .parse(
                "{'id':'1','quests':[{'id':'2','dependencies':['2','AB'],"
                    + "'tasks':[{'id':'3','type':'bq:legacy','extra':17}],"
                    + "'rewards':[{'id':'4','type':'bq:legacy'}]}]}")
            .getAsJsonObject();
        Chapter imported = Chapter.fromJson(book, "import", raw);
        Quest quest = book.getQuest(2);
        JsonObject before = imported.toJson();
        int version = book.getVersion();
        assertEquals(Collections.singletonList(quest), check(""));
        assertEquals(Arrays.asList("unknown_task", "unknown_reward", "dependency", "cycle"), keys(quest));
        assertEquals(
            Ids.format(0xAB),
            search.issues(quest)
                .get(2).detail);
        assertEquals(before, imported.toJson());
        assertEquals(version, book.getVersion());
    }

    @Test
    void distinguishesExternalCompletionFromBrokenRewards() {
        Quest target = chapter.createQuest(0, 0);
        Quest empty = chapter.createQuest(0, 0);
        Quest source = valid(chapter);
        source.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD)
            .setTarget(target);
        assertEquals(Collections.singletonList(empty), check(""));
        assertTrue(
            search.issues(empty)
                .get(0).warning);
        chapter.removeQuest(target);
        source.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD)
            .setTarget(source);
        assertEquals(Arrays.asList(source, empty), check(""));
        assertEquals(Arrays.asList("target", "target"), keys(source));
        assertEquals(
            2,
            search.issues(source)
                .get(1).detail);
        assertFalse(
            search.issues(source)
                .get(0).warning);
    }

    @Test
    void checksTaskConfigurationWithoutRejectingOreDictionaryFilters() {
        Quest q = chapter.createQuest(0, 0);
        q.addTask(BuiltinTypes.ITEM_TASK)
            .getFilter()
            .setOreDict("ingotCopper");
        q.addTask(BuiltinTypes.CRAFT_TASK);
        q.addTask(BuiltinTypes.ITEM_TASK)
            .getFilter()
            .setItems(Collections.singletonList(new ItemStack(new ItemMissing())));
        q.addTask(BuiltinTypes.METRIC_TASK);
        q.addTask(BuiltinTypes.KILL_TASK)
            .setEntity(" ");
        // Forge's fluid registry needs vanilla blocks bootstrapped by a running game.
        q.addTask(TaskType.unregistered("missing_fluid", (quest, id) -> new FluidTask(quest, id) {

            @Override
            public Fluid getFluid() {
                return null;
            }
        }));
        assertEquals(Collections.singletonList(q), check(""));
        assertEquals(Arrays.asList("empty_filter", "missing_item", "metric", "entity", "fluid"), keys(q));
        assertEquals(
            2,
            search.issues(q)
                .get(0).detail);
    }

    @Test
    void groupsAllInvalidRewardsInOneRow() {
        Quest q = valid(chapter);
        q.addReward(BuiltinTypes.COMMAND_REWARD)
            .setCommand(" ");
        q.addReward(BuiltinTypes.ITEM_REWARD);
        q.addReward(BuiltinTypes.CHOICE_REWARD);
        q.addReward(BuiltinTypes.KIT_REWARD);
        assertEquals(Collections.singletonList(q), check(""));
        assertEquals(Arrays.asList("command", "reward_item", "empty_choices", "empty_choices"), keys(q));
    }

    @Test
    void cachesDiagnosticsUntilEditedAndRestrictsThemToEditors() {
        Quest secret = chapter.createQuest(0, 0);
        secret.setVisibility(Visibility.NEVER);
        secret.setTitle("Secret");
        Quest valid = valid(chapter);
        List<Quest> result = check("");
        assertEquals(Collections.singletonList(secret), result);
        assertSame(result, check(""));
        List<QuestDiagnostics.Issue> issues = search.issues(secret);
        team.setCompleted(valid.getId(), 1);
        assertSame(result, check(""));
        assertEquals(result, check("sec"));
        assertSame(issues, search.issues(secret));
        assertTrue(check("absent").isEmpty());
        assertTrue(
            search.find(book, team, false, "", Filter.ISSUES, null, Collections.emptyList())
                .isEmpty());
        assertEquals(Collections.singletonList(valid), search.find(book, team, false, ""));
        assertTrue(
            search.issues(secret)
                .isEmpty());
    }

    @Test
    void refreshesAfterFixUndoAndRedo() {
        Quest a = valid(chapter), b = valid(chapter);
        a.addDependency(b);
        b.addDependency(a);
        EditHistory history = new EditHistory(book);
        UUID editor = UUID.randomUUID();
        assertEquals(2, check("").size());
        history.apply(editor, BookEdits.toggleDependency(a, b));
        assertTrue(check("").isEmpty());
        history.apply(editor, BookEdits.history(false));
        assertEquals(2, check("").size());
        history.apply(editor, BookEdits.history(true));
        assertTrue(check("").isEmpty());
    }
}
