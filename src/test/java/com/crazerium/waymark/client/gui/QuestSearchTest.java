package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.client.gui.QuestSearch.Filter;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.EditorField;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.quest.reward.CompleteQuestReward;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonObject;

class QuestSearchTest {

    private final QuestSearch search = new QuestSearch();
    private final QuestBook book = new QuestBook();
    private final Chapter chapter = book.createChapter("§6Энергия");
    private final TeamProgress team = new TeamProgress(UUID.randomUUID());

    private Quest quest(String title) {
        Quest quest = chapter.createQuest(0, 0);
        quest.setTitle(title);
        return quest;
    }

    private List<Quest> find(String query) {
        return search.find(book, team, false, query);
    }

    private List<Quest> filter(Filter mode, String query) {
        return search.find(book, team, false, query, mode, team.getId(), Collections.emptyList());
    }

    @Test
    void filtersByPlayableAndStartedQuestsWithoutRevealingHiddenOrLockedOnes() {
        Quest start = quest("Power");
        Quest active = quest("Power cable");
        Task task = active.addTask(BuiltinTypes.CHECKMARK_TASK);
        Quest locked = quest("Locked");
        locked.addDependency(start);
        Quest secret = quest("Secret");
        secret.setVisibility(Visibility.NEVER);
        for (Quest q : Arrays.asList(locked, secret)) {
            team.setProgress(
                q.addTask(BuiltinTypes.CHECKMARK_TASK)
                    .getId(),
                1);
        }
        assertTrue(filter(Filter.STARTED, "").isEmpty());
        team.setProgress(task.getId(), 1);
        assertEquals(Arrays.asList(start, active), filter(Filter.AVAILABLE, ""));
        assertEquals(Collections.singletonList(active), filter(Filter.STARTED, "power"));
        assertTrue(filter(Filter.STARTED, "locked").isEmpty());
        team.setCompleted(start.getId(), 1);
        team.setCompleted(active.getId(), 2);
        assertEquals(Collections.singletonList(locked), filter(Filter.AVAILABLE, ""));
        assertEquals(Collections.singletonList(locked), filter(Filter.STARTED, ""));
        team.resetQuest(active);
        assertEquals(Arrays.asList(active, locked), filter(Filter.AVAILABLE, ""));
        assertEquals(Collections.singletonList(locked), filter(Filter.STARTED, ""));
    }

    @Test
    void filtersClaimableRewardsForThisViewerAndRespectsSharedClaims() {
        UUID me = team.getId(), friend = UUID.randomUUID();
        Quest personal = quest("Choose");
        Reward choice = personal.addReward(BuiltinTypes.CHOICE_REWARD);
        Quest shared = quest("Team");
        Reward reward = shared.addReward(BuiltinTypes.XP_REWARD);
        reward.setTeamReward(true);
        Quest secret = quest("Hidden");
        secret.setVisibility(Visibility.NEVER);
        secret.addReward(BuiltinTypes.XP_REWARD);
        assertTrue(filter(Filter.REWARDS, "").isEmpty());
        for (Quest q : book.getAllQuests()) team.setCompleted(q.getId(), 1);
        assertEquals(Arrays.asList(personal, shared), filter(Filter.REWARDS, ""));
        team.setClaimed(friend, reward);
        team.setClaimed(friend, choice);
        assertEquals(Collections.singletonList(personal), filter(Filter.REWARDS, ""));
        assertTrue(
            search.find(book, team, false, "", Filter.REWARDS, friend, Collections.emptyList())
                .isEmpty());
        assertEquals(Collections.singletonList(personal), filter(Filter.REWARDS, ""));
        team.setClaimed(me, choice);
        assertTrue(filter(Filter.REWARDS, "").isEmpty());
    }

    @Test
    void changingPinsInvalidatesTheFilterWithoutAnyProgressEvent() {
        Quest a = quest("First");
        Quest b = quest("Second");
        Quest hidden = quest("Secret");
        hidden.setVisibility(Visibility.NEVER);
        List<Quest> pinned = Arrays.asList(a, hidden);
        List<Quest> first = search.find(book, team, false, "", Filter.PINNED, null, pinned);
        assertEquals(Collections.singletonList(a), first);
        assertSame(first, search.find(book, team, false, "", Filter.PINNED, null, pinned));
        List<Quest> other = Collections.singletonList(b);
        assertEquals(other, search.find(book, team, false, "", Filter.PINNED, null, other));
        assertTrue(
            search.find(book, team, false, "first", Filter.PINNED, null, other)
                .isEmpty());
        assertTrue(filter(Filter.PINNED, "").isEmpty());
    }

    @Test
    void ranksTitlesBeforeDescriptionAndDeduplicatesLinks() {
        Quest description = quest("Турбина");
        description.setDescription(Arrays.asList("Нужен пар", "{@pagebreak}", "{image:server:turbine.png}"));
        Quest partial = quest("Перегретый §bпар");
        Quest exact = book.createChapter("Котлы")
            .createQuest(0, 0);
        exact.setTitle("&bПар&r");
        chapter.addLink(exact, 1, 1);
        assertEquals(Arrays.asList(description, partial, exact), find(" "));
        assertEquals(Arrays.asList(exact, partial, description), find("  ПАР "));
        assertEquals(Collections.singletonList(description), find("энергия  пар турб"));
        assertTrue(find("turbine.png").isEmpty());
        assertTrue(find("pagebreak").isEmpty());
    }

    @Test
    void matchesSubtitleAndTaskFilterEvenWithCustomTitle() {
        Quest machine = quest("Mixer");
        machine.setSubtitle("Advanced alloy");
        ItemTask task = machine.addTask(BuiltinTypes.ITEM_TASK);
        task.setCustomTitle("Supply components");
        task.getFilter()
            .setOreDict("dustCopper");
        assertEquals(Collections.singletonList(machine), find("alloy COPPER supply"));
        assertTrue(find("alloy tin").isEmpty());
    }

    @Test
    void matchesAlternativeIngredientsAndAllRewardChoicesByItemName() {
        Item material = new Item();
        ItemStack copper = new ItemStack(material).setStackDisplayName("Copper wire");
        ItemStack gold = new ItemStack(material).setStackDisplayName("§eGold wire");
        Quest craft = quest("Craft");
        craft.addTask(BuiltinTypes.CRAFT_TASK)
            .getFilter()
            .setItems(Arrays.asList(copper, gold));
        Quest choice = quest("Pick a material");
        choice.addReward(BuiltinTypes.CHOICE_REWARD)
            .setChoices(Arrays.asList(copper, gold));
        Quest reward = quest("Reward");
        reward.addReward(BuiltinTypes.ITEM_REWARD)
            .setItem(copper);
        assertEquals(Arrays.asList(craft, choice), find("gold wire"));
        assertEquals(Arrays.asList(craft, choice, reward), find("copper"));
    }

    @Test
    void aBrokenItemNameDoesNotPreventSearchingOtherFields() {
        Item broken = new Item() {

            @Override
            public String getItemStackDisplayName(ItemStack stack) {
                throw new IllegalStateException("Missing NBT");
            }
        };
        Quest bad = quest("Old item");
        bad.addReward(BuiltinTypes.ITEM_REWARD)
            .setItem(new ItemStack(broken));
        Quest good = quest("New item");
        assertEquals(Arrays.asList(bad, good), find("item"));
        assertEquals(Collections.singletonList(good), find("new"));
    }

    @Test
    void followsMapVisibilityOnProgressAndTeamChanges() {
        Quest initial = quest("Start");
        Quest locked = quest("Locked");
        locked.addDependency(initial);
        Quest unlocked = quest("Next");
        unlocked.addDependency(initial);
        unlocked.setVisibility(Visibility.UNLOCKED);
        Quest completed = quest("Finished");
        completed.setVisibility(Visibility.COMPLETED);
        Quest never = quest("Secret");
        never.setVisibility(Visibility.NEVER);
        assertEquals(Arrays.asList(initial, locked), find(""));
        team.setCompleted(initial.getId(), 1);
        assertEquals(Arrays.asList(initial, locked, unlocked), find(""));
        team.setCompleted(completed.getId(), 2);
        team.setCompleted(never.getId(), 3);
        assertEquals(Arrays.asList(initial, locked, unlocked, completed), find(""));
        assertEquals(book.getAllQuests(), search.find(book, team, true, ""));
        assertEquals(Arrays.asList(initial, locked, unlocked, completed), find(""));
        TeamProgress other = new TeamProgress(UUID.randomUUID());
        assertEquals(Arrays.asList(initial, locked), search.find(book, other, false, ""));
        assertTrue(
            search.find(book, null, false, "")
                .isEmpty());
        assertTrue(
            search.find(null, team, true, "")
                .isEmpty());
    }

    @Test
    void hiddenTargetsCannotBeFoundByNameRewardOrIdOutsideEditMode() {
        Quest source = quest("Source");
        Quest secret = quest("Hidden destination");
        secret.setVisibility(Visibility.NEVER);
        source.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD)
            .setTarget(secret);
        String id = Ids.format(secret.getId())
            .toLowerCase(Locale.ROOT);
        assertTrue(find("destination").isEmpty());
        assertTrue(find(id).isEmpty());
        for (String query : Arrays.asList(id, "#" + id, "destination")) {
            assertEquals(Collections.singletonList(secret), search.find(book, team, true, query));
            assertTrue(find(query).isEmpty());
        }
    }

    @Test
    void refreshesCachedResultsOnEditUndoRedoAndBookReplacement() {
        Quest quest = quest("Before");
        long id = quest.getId();
        EditHistory history = new EditHistory(book);
        UUID author = UUID.randomUUID();
        List<Quest> before = find("before");
        assertEquals(Collections.singletonList(quest), before);
        assertSame(before, find("before"));
        JsonObject data = quest.toJson();
        data.addProperty("title", "After");
        history.apply(author, BookEdits.updateQuest(quest, data));
        assertTrue(find("before").isEmpty());
        assertEquals(Collections.singletonList(book.getQuest(id)), find("after"));
        history.apply(author, BookEdits.history(false));
        assertTrue(find("after").isEmpty());
        assertEquals(Collections.singletonList(book.getQuest(id)), find("before"));
        history.apply(author, BookEdits.history(true));
        assertTrue(find("before").isEmpty());
        assertEquals(Collections.singletonList(book.getQuest(id)), find("after"));
        assertTrue(
            search.find(new QuestBook(), team, false, "after")
                .isEmpty());
    }

    @Test
    void questPickerPreservesTheRewardIdFormat() {
        Quest source = quest("Source");
        Quest target = quest("Target");
        CompleteQuestReward reward = source.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD);
        EditorField field = reward.editorFields()
            .get(0);
        assertEquals(EditorField.Kind.QUEST, field.kind);
        JsonObject data = new JsonObject();
        data.addProperty(field.key, Ids.format(target.getId()));
        reward.readJson(data);
        assertSame(target, reward.getTarget());
        JsonObject saved = new JsonObject();
        reward.writeJson(saved);
        assertEquals(data, saved);
    }
}
