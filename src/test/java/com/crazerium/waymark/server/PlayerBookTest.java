package com.crazerium.waymark.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.reward.CommandReward;
import com.google.gson.JsonObject;

class PlayerBookTest {

    @Test
    void integratedServerCannotSeePrivateBookEvenWithCopiedConfig(@TempDir File root) throws IOException {
        QuestBook owner = new QuestBook();
        owner.createChapter("Dedicated");
        new QuestBookStorage(new File(root, "waymark/dedicated")).save(owner);
        ServerQuests.init(root, false);
        ServerQuests.load();
        assertTrue(
            ServerQuests.get()
                .getChapters()
                .isEmpty());
        ServerQuests.save();
        ServerQuests.init(root, true);
        ServerQuests.load();
        assertTrue(ServerQuests.isDedicatedBook());
        assertEquals(
            "Dedicated",
            ServerQuests.get()
                .getChapters()
                .get(0)
                .getTitle());
        ServerQuests.unload();
    }

    @Test
    void normalBooksStillUseTheStandardPath(@TempDir File root) throws IOException {
        QuestBook normal = new QuestBook();
        normal.createChapter("Local");
        new QuestBookStorage(new File(root, "waymark")).save(normal);
        for (boolean server : new boolean[] { true, false }) {
            ServerQuests.init(root, server);
            ServerQuests.load();
            assertFalse(ServerQuests.isDedicatedBook());
            assertEquals(
                "Local",
                ServerQuests.get()
                    .getChapters()
                    .get(0)
                    .getTitle());
            ServerQuests.unload();
        }
    }

    @Test
    void lockedChapterIsOnlyAnIndexEntryUntilItsPrerequisiteIsMet() {
        QuestBook owner = new QuestBook();
        Chapter start = owner.createChapter("Begin");
        Quest first = start.createQuest(0, 0);
        Chapter end = owner.createChapter("Final");
        Quest last = end.createQuest(1, 0);
        last.setTitle("unseen");
        last.addDependency(first);
        last.setDescription(Arrays.asList("{image:server:disk.png width=128}"));
        TeamProgress team = new TeamProgress(UUID.randomUUID());
        JsonObject wire = PlayerBook.write(owner, team);
        assertFalse(
            wire.toString()
                .contains("unseen"));
        assertFalse(
            PlayerBook.images(owner, team)
                .contains("disk.png"));
        QuestBook preview = BookSync.read(wire);
        assertEquals(
            "Begin",
            preview.getChapters()
                .get(1)
                .lockedBy());
        assertTrue(
            preview.getChapters()
                .get(1)
                .getQuests()
                .isEmpty());
        team.setCompleted(first.getId(), 1);
        assertTrue(
            PlayerBook.images(owner, team)
                .contains("disk.png"));
        assertEquals(
            "unseen",
            BookSync.read(PlayerBook.write(owner, team))
                .getQuest(last.getId())
                .getTitle());
        team.reset();
        assertFalse(
            PlayerBook.write(owner, team)
                .toString()
                .contains("unseen"));
    }

    @Test
    void aPlayersViewHasNoFutureCardsCommandsOrUnreleasedIllustrations() {
        QuestBook owner = new QuestBook();
        Chapter chapter = owner.createChapter("Industry");
        Quest start = chapter.createQuest(0, 0);
        Quest goal = chapter.createQuest(3, 0);
        goal.addDependency(start);
        goal.setDescription(Arrays.asList("secret", "{image:server:plan.png width=128}"));
        goal.addTask(BuiltinTypes.CHECKMARK_TASK);
        CommandReward reward = (CommandReward) goal.addReward(BuiltinTypes.COMMAND_REWARD);
        reward.setCommand("private-console");
        TeamProgress team = new TeamProgress(UUID.randomUUID());
        JsonObject first = PlayerBook.write(owner, team);
        assertFalse(
            first.toString()
                .contains("secret"));
        assertFalse(
            first.toString()
                .contains("filename"));
        assertFalse(
            PlayerBook.images(owner, team)
                .contains("plan.png"));
        QuestBook client = BookSync.read(first);
        assertTrue(
            client.getQuest(goal.getId())
                .getTasks()
                .isEmpty());
        team.setCompleted(start.getId(), 1);
        EditHistory.replay(client, BookEdits.updateQuest(goal, PlayerBook.publicCard(goal.toJson())));
        Quest opened = client.getQuest(goal.getId());
        assertEquals(
            1,
            opened.getTasks()
                .size());
        assertEquals(
            1,
            opened.getRewards()
                .size());
        assertEquals(goal.getDependencyIds(), opened.getDependencyIds());
        assertTrue(
            PlayerBook.images(owner, team)
                .contains("plan.png"));
        assertFalse(
            BookSync.write(client)
                .toString()
                .contains("private-console"));
        assertFalse(
            PlayerBook.write(owner, team)
                .toString()
                .contains("private-console"));
        assertTrue(
            BookSync.write(owner)
                .toString()
                .contains("private-console"));
        assertFalse(
            PlayerBook.write(owner, new TeamProgress(UUID.randomUUID()))
                .toString()
                .contains("secret"));
    }
}
