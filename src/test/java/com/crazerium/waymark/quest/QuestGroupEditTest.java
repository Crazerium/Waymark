package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.network.MessageBlob;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.reward.CompleteQuestReward;
import com.crazerium.waymark.util.Ids;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class QuestGroupEditTest {

    private final QuestBook book = new QuestBook();
    private final Chapter source = book.createChapter("Source");
    private final Chapter target = book.createChapter("Target");
    private final Quest a = source.createQuest(1, -2);
    private final Quest b = source.createQuest(2.25, 1);
    private final List<Quest> group = Arrays.asList(a, b);

    @Test
    void moveAndLinkKeepLayoutAndProgress() {
        Task task = a.addTask(BuiltinTypes.CHECKMARK_TASK);
        TeamProgress team = new TeamProgress(UUID.randomUUID());
        team.setProgress(task.getId(), 1);
        team.setCompleted(a.getId(), 100L);
        b.addDependency(a);
        BookEdits.apply(book, BookEdits.group(BookEdits.MOVE_QUESTS, group, source, -3, 0.5));
        assertEquals(-2, a.getX());
        assertEquals(-0.75, b.getX());
        assertEquals(1.5, b.getY());
        BookEdits.apply(book, BookEdits.group(BookEdits.LINK_QUESTS, group, target, 0, 0));
        assertSame(
            a,
            target.getLinks()
                .get(0)
                .getQuest());
        assertEquals(
            b.getX(),
            target.getLinks()
                .get(1)
                .getX());
        assertEquals(group, source.getQuests());
        assertEquals(
            2,
            BookEdits.apply(book, BookEdits.group(BookEdits.MOVE_QUESTS, group, target, 0, 0))
                .size());
        assertTrue(
            source.getQuests()
                .isEmpty());
        assertTrue(
            target.getLinks()
                .isEmpty());
        assertEquals(group, target.getQuests());
        assertSame(target, a.getChapter());
        assertSame(task, book.get(task.getId()));
        assertTrue(
            team.isComplete(
                a.getTasks()
                    .get(0)));
        assertTrue(team.isUnlocked(b));
    }

    @Test
    void copyRemapsInternalReferencesAndReplaysOnClient() {
        Quest external = source.createQuest(0, 0);
        a.setTitle("Start");
        a.setDescription(Arrays.asList("First page", "Second page"));
        Task task = a.addTask(BuiltinTypes.CHECKMARK_TASK);
        b.addDependency(a);
        b.addDependency(external);
        b.setLineHidden(a, true);
        CompleteQuestReward reward = a.addReward(BuiltinTypes.COMPLETE_QUEST_REWARD);
        reward.setTarget(b);
        reward.setTeamReward(true);
        UUID player = UUID.randomUUID();
        TeamProgress team = new TeamProgress(player);
        team.setCompleted(a.getId(), 100);
        team.setClaimed(player, reward);
        team.setProgress(task.getId(), 1);
        QuestBook client = BookSync.read(BookSync.write(book));
        JsonObject op = BookEdits.group(BookEdits.COPY_QUESTS, group, target, 4, -2);
        QuestCopies.assignIds(book, op);
        BookEdits.apply(book, op);
        BookEdits.apply(
            client,
            new JsonParser().parse(op.toString())
                .getAsJsonObject());
        assertEquals(BookSync.write(book), BookSync.write(client));

        Quest first = target.getQuests()
            .get(0),
            second = target.getQuests()
                .get(1);
        assertEquals(5, first.getX());
        assertEquals(-1, second.getY());
        assertEquals(a.getDescription(), first.getDescription());
        assertNotEquals(a.getId(), first.getId());
        assertEquals(Arrays.asList(first, external), second.getDependencies());
        assertTrue(second.isLineHidden(first));
        CompleteQuestReward copy = (CompleteQuestReward) first.getRewards()
            .get(0);
        assertSame(second, copy.getTarget());
        assertSame(b, reward.getTarget());
        assertTrue(copy.isTeamReward());
        assertFalse(team.isCompleted(first));
        assertFalse(
            team.isComplete(
                first.getTasks()
                    .get(0)));
        assertFalse(team.isClaimed(player, copy));
        assertTrue(team.isClaimed(player, reward));
    }

    @Test
    void rejectsWholeEditOnStaleOrInvalidSelection() {
        JsonObject before = BookSync.write(book);
        JsonObject badPosition = BookEdits.group(BookEdits.MOVE_QUESTS, group, target, 99999, 0);
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, badPosition));
        JsonObject duplicate = BookEdits.group(BookEdits.LINK_QUESTS, Arrays.asList(a, a), target, 0, 0);
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, duplicate));
        JsonObject collision = BookEdits.group(BookEdits.COPY_QUESTS, group, source, 5, 0);
        QuestCopies.assignIds(book, collision);
        collision.getAsJsonObject("ids")
            .addProperty(Ids.format(b.getId()), Ids.format(a.getId()));
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, collision));
        assertEquals(before, BookSync.write(book));
        JsonObject stale = BookEdits.group(BookEdits.MOVE_QUESTS, group, source, 5, 0);
        BookEdits.apply(book, BookEdits.moveQuestToChapter(b, target));
        assertThrows(IllegalArgumentException.class, () -> BookEdits.apply(book, stale));
        assertEquals(1, a.getX());
    }

    @Test
    void groupEditsSurviveSavingOnlyChangedChapters(@TempDir File directory) throws IOException {
        QuestBookStorage storage = new QuestBookStorage(directory);
        b.addDependency(a);
        storage.save(book);
        JsonObject move = BookEdits.group(BookEdits.MOVE_QUESTS, group, target, -1, 0);
        storage.saveChapters(book, BookEdits.apply(book, move));
        JsonObject copy = BookEdits.group(BookEdits.COPY_QUESTS, group, source, 1, 0);
        QuestCopies.assignIds(book, copy);
        storage.saveChapters(book, BookEdits.apply(book, copy));
        assertEquals(BookSync.write(book), BookSync.write(storage.load()));
    }

    @Test
    void largeCopyReachesClientInParts() {
        for (int i = 0; i < 700; i++) {
            Quest q = source.createQuest(i, 0);
            q.addTask(BuiltinTypes.CHECKMARK_TASK);
            q.addReward(BuiltinTypes.XP_REWARD);
        }
        JsonObject op = BookEdits.group(BookEdits.COPY_QUESTS, source.getQuests(), source, 0, 3);
        assertTrue(MessageEditRequest.fits(op));
        QuestCopies.assignIds(book, op);
        assertFalse(MessageEditRequest.fits(op));
        List<MessageBlob> parts = MessageBlob.split(MessageBlob.EDIT, op);
        assertTrue(parts.size() > 1);
        ClientQuests.setBook(BookSync.read(BookSync.write(book)));
        try {
            BookEdits.apply(book, op);
            MessageBlob.Handler handler = new MessageBlob.Handler();
            for (MessageBlob part : parts) {
                ByteBuf buf = Unpooled.buffer();
                try {
                    part.toBytes(buf);
                    MessageBlob decoded = new MessageBlob();
                    decoded.fromBytes(buf);
                    handler.onMessage(decoded, null);
                } finally {
                    buf.release();
                }
            }
            assertEquals(
                1404,
                source.getQuests()
                    .size());
            assertEquals(BookSync.write(book), BookSync.write(ClientQuests.getBook()));
        } finally {
            ClientQuests.clear();
        }
    }

    @Test
    void requestLimitCountsUtf8Bytes() {
        JsonObject op = new JsonObject();
        char[] chars = new char[8187];
        Arrays.fill(chars, 'я');
        op.addProperty("a", new String(chars) + "x");
        assertTrue(MessageEditRequest.fits(op));
        op.addProperty("a", new String(chars) + "xx");
        assertFalse(MessageEditRequest.fits(op));
    }
}
