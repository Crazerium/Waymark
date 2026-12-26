package com.crazerium.waymark.server;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.Fluid;

import com.crazerium.waymark.compat.AppEng;
import com.crazerium.waymark.io.ProgressStorage;
import com.crazerium.waymark.network.MessageBlob;
import com.crazerium.waymark.network.MessageCanEdit;
import com.crazerium.waymark.network.MessageHudStock;
import com.crazerium.waymark.network.MessageQuestCompleted;
import com.crazerium.waymark.network.MessageQuestReset;
import com.crazerium.waymark.network.MessageRewardClaimed;
import com.crazerium.waymark.network.MessageTaskProgress;
import com.crazerium.waymark.network.WaymarkNetwork;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestObject;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.reward.ChoiceReward;
import com.crazerium.waymark.quest.task.CraftTask;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.quest.task.KillTask;
import com.crazerium.waymark.quest.task.MetricTask;
import com.google.gson.JsonObject;

import cpw.mods.fml.common.network.simpleimpl.IMessage;

/** Server-side quest progress: changes it, checks quest completion and keeps clients in sync. */
public final class ServerProgress {

    private static ProgressStorage storage;
    private static final Map<UUID, TeamProgress> teams = new HashMap<>();
    /** Auto-detected tasks other than "have items", which are indexed below instead. */
    private static final List<Task> autoDetectedTasks = new ArrayList<>();
    /** "Have items" tasks by the item they want, and by ore dictionary id, so only plausible ones are checked. */
    private static final ItemTaskIndex heldItems = new ItemTaskIndex();
    private static final Map<UUID, long[]> watched = new ConcurrentHashMap<>();
    /** Quest id to the quests that depend on it. */
    private static final Map<Long, List<Quest>> dependents = new HashMap<>();
    private static final List<CraftTask> craftTasks = new ArrayList<>();
    private static final List<KillTask> killTasks = new ArrayList<>();
    private static final List<Quest> repeatableQuests = new ArrayList<>();

    // Server integrations send actual work, never packets from a quest screen. Coalesce each owner's
    // contributions to keep packet rates independent of machine count and EU/t.
    private static final Set<UUID> connected = new HashSet<>();
    private static final Map<String, List<MetricTask>> metrics = new HashMap<>();
    private static final Map<UUID, Map<MetricTask, Long>> meters = new HashMap<>();

    public static void onMetric(UUID owner, String metric, long amount) {
        if (amount <= 0 || storage == null || !connected.contains(owner)) return;
        List<MetricTask> matching = metrics.get(metric);
        if (matching == null) return;
        TeamProgress team = teams.get(lastTeam.get(owner));
        if (team == null) return;
        for (MetricTask task : matching) {
            if (team.isComplete(task) || !team.canProgress(task.getQuest())) continue;
            Map<MetricTask, Long> totals = meters.computeIfAbsent(owner, id -> new HashMap<>());
            totals.put(task, task.advance(totals.getOrDefault(task, 0L), amount));
        }
    }

    private static void flushMetrics(UUID owner) {
        Map<MetricTask, Long> totals = meters.remove(owner);
        if (totals == null) return;
        TeamProgress team = teams.get(lastTeam.get(owner));
        if (team == null) return;
        for (Map.Entry<MetricTask, Long> entry : totals.entrySet()) {
            MetricTask task = entry.getKey();
            if (!team.isComplete(task) && team.canProgress(task.getQuest()))
                setProgress(team, task, task.advance(team.getProgress(task), entry.getValue()));
        }
    }

    static void logout(UUID owner) {
        flushMetrics(owner);
        connected.remove(owner);
    }

    private ServerProgress() {}

    public static void load(File worldDir) {
        storage = new ProgressStorage(worldDir);
        teams.clear();
        teams.putAll(storage.loadAll());
    }

    public static void save() {
        if (storage != null) storage.saveDirty(teams.values());
    }

    public static void unload() {
        storage = null;
        teams.clear();
        autoDetectedTasks.clear();
        meters.clear();
        metrics.clear();
        lastTeam.clear();
        connected.clear();
        watched.clear();
        networkCounts.clear();
        networkFluids.clear();
        networkCheckedAt.clear();
    }

    public static void watch(UUID player, long[] quests) {
        if (quests.length == 0) watched.remove(player);
        else watched.put(player, quests);
    }

    public static void onBookLoaded(QuestBook book) {
        autoDetectedTasks.clear();
        heldItems.clear();
        networkCounts.clear();
        networkFluids.clear();
        networkCheckedAt.clear();
        dependents.clear();
        meters.clear();
        metrics.clear();
        craftTasks.clear();
        repeatableQuests.clear();
        killTasks.clear();
        for (Quest quest : book.getAllQuests()) {
            if (quest.isRepeatable()) repeatableQuests.add(quest);
            for (Quest dep : quest.getDependencies()) dependents.computeIfAbsent(dep.getId(), k -> new ArrayList<>())
                .add(quest);
            for (Task task : quest.getTasks()) {
                if (task instanceof ItemTask && task.isAutoDetected()) heldItems.add((ItemTask) task);
                else if (task.isAutoDetected()) autoDetectedTasks.add(task);
                if (task instanceof MetricTask) {
                    MetricTask m = (MetricTask) task;
                    if (!m.metric()
                        .isEmpty())
                        metrics.computeIfAbsent(m.metric(), k -> new ArrayList<>())
                            .add(m);
                }
                if (task instanceof CraftTask) craftTasks.add((CraftTask) task);
                if (task instanceof KillTask) killTasks.add((KillTask) task);
            }
        }
    }

    private static UUID teamIdOf(UUID player) {
        return Teams.teamOf(player);
    }

    public static TeamProgress get(EntityPlayer player) {
        return teams.computeIfAbsent(teamIdOf(player.getUniqueID()), TeamProgress::new);
    }

    /**
     * The team each player was in when last checked this session, to notice joins and leaves (including being
     * removed from a team while offline).
     */
    private static final Map<UUID, UUID> lastTeam = new HashMap<>();

    /**
     * Notices that a player joined, left or switched team. Their old progress is merged into the new team's, so
     * joining a team never loses quests and leaving keeps what the team did. Then the player and their new team get
     * the merged progress.
     */
    private static void checkTeamChange(EntityPlayerMP player) {
        UUID now = teamIdOf(player.getUniqueID());
        UUID before = lastTeam.put(player.getUniqueID(), now);
        if (before == null || before.equals(now)) return;
        TeamProgress from = teams.get(before);
        TeamProgress to = teams.computeIfAbsent(now, TeamProgress::new);
        if (from != null) to.mergeFrom(from);
        for (EntityPlayerMP member : onlineMembers(to)) {
            if (restricted(member)) sendBook(member, to);
            sendProgress(member, to);
        }
    }

    private static void sendProgress(EntityPlayerMP player, TeamProgress team) {
        // A local server can assign a different UUID from the one in the client's session.
        JsonObject snapshot = team.toJson();
        snapshot.addProperty(
            "viewer",
            player.getUniqueID()
                .toString());
        for (MessageBlob part : MessageBlob.split(MessageBlob.PROGRESS, snapshot))
            WaymarkNetwork.CHANNEL.sendTo(part, player);
    }

    public static Collection<TeamProgress> all() {
        return teams.values();
    }

    @SuppressWarnings("unchecked")
    static List<EntityPlayerMP> onlinePlayers() {
        return MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList;
    }

    private static List<EntityPlayerMP> onlineMembers(TeamProgress team) {
        List<EntityPlayerMP> list = new ArrayList<>();
        for (EntityPlayerMP player : onlinePlayers()) {
            if (teamIdOf(player.getUniqueID()).equals(team.getId())) list.add(player);
        }
        return list;
    }

    static boolean restricted(EntityPlayerMP player) {
        return ServerQuests.isDedicatedBook() && !ServerEditor.canEdit(player);
    }

    static void sendBook(EntityPlayerMP player, TeamProgress team) {
        List<MessageBlob> parts = restricted(player)
            ? MessageBlob.split(MessageBlob.BOOK, PlayerBook.write(ServerQuests.get(), team))
            : MessageBlob.split(MessageBlob.BOOK, ServerQuests.syncData());
        for (MessageBlob part : parts) WaymarkNetwork.CHANNEL.sendTo(part, player);
        WaymarkNetwork.CHANNEL.sendTo(new MessageCanEdit(ServerEditor.canEdit(player)), player);
        ServerImages.sendIndex(player);
    }

    /** Reveal only the newly opened card. No client request can unlock it. */
    private static void reveal(TeamProgress team, Quest quest) {
        if (!ServerQuests.isDedicatedBook()) return;
        List<MessageBlob> parts = MessageBlob
            .split(MessageBlob.EDIT, BookEdits.updateQuest(quest, PlayerBook.publicCard(quest.toJson())));
        for (EntityPlayerMP member : onlineMembers(team)) {
            if (!restricted(member)) continue;
            for (MessageBlob part : parts) WaymarkNetwork.CHANNEL.sendTo(part, member);
            if (PlayerBook.hasImages(quest)) ServerImages.sendIndex(member);
        }
    }

    public static void syncPlayer(EntityPlayerMP player) {
        connected.add(player.getUniqueID());
        QuestBook book = ServerQuests.get();
        checkTeamChange(player);
        TeamProgress team = get(player);
        sendBook(player, team);
        sendProgress(player, team);
        for (Quest quest : book.getAllQuests()) checkQuest(team, quest);
    }

    public static void syncAll() {
        for (EntityPlayerMP player : onlinePlayers()) syncPlayer(player);
    }

    public static void detect(EntityPlayerMP player) {
        flushMetrics(player.getUniqueID());
        checkTeamChange(player);
        TeamProgress team = get(player);
        checkRepeats(team, player);
        detectHeldItems(team, player);
        for (Task task : autoDetectedTasks) {
            if (team.isComplete(task) || !team.canProgress(task.getQuest())) continue;
            if (task instanceof FluidTask) {
                // Fluid in containers and in the bound ME network add up.
                FluidTask fluidTask = (FluidTask) task;
                long have = fluidTask.countHeld(player) + networkFluids(team).getOrDefault(fluidTask.getFluid(), 0L);
                setProgress(team, task, Math.max(team.getProgress(task), Math.min(have, fluidTask.getAmount())));
                continue;
            }
            setProgress(team, task, task.detect(player, team.getProgress(task)));
        }
    }

    /**
     * Resets repeatable quests whose cooldown has passed, once this player has claimed their rewards (otherwise the
     * reset would take the rewards away).
     */
    private static void checkRepeats(TeamProgress team, EntityPlayerMP player) {
        long now = System.currentTimeMillis();
        for (Quest quest : repeatableQuests) {
            long completedAt = team.getCompletedTime(quest);
            if (completedAt < 0 || now - completedAt < quest.getRepeatCooldown() * 1000) continue;
            boolean claimedAll = true;
            for (Reward reward : quest.getRewards()) {
                if (!team.isClaimed(player.getUniqueID(), reward)) claimedAll = false;
            }
            if (!claimedAll) continue;
            team.resetQuest(quest);
            sendToTeam(team, new MessageQuestReset(quest.getId()));
            checkQuest(team, quest);
        }
    }

    /** How often a team's ME network is read; big networks are slow to walk. */
    private static final long NETWORK_INTERVAL_MS = 5000;
    private static final Map<UUID, Map<ItemTask, Long>> networkCounts = new HashMap<>();
    private static final Map<UUID, Long> networkCheckedAt = new HashMap<>();
    private static final Map<UUID, Map<Fluid, Long>> networkFluids = new HashMap<>();

    /**
     * The bound network's contents counted per "have items" task, refreshed every few seconds. Empty when the team has
     * no network, its chunk is no longer claimed by the team, or it is not loaded.
     */
    private static Map<ItemTask, Long> networkCounts(TeamProgress team) {
        int[] link = team.getMeLink();
        if (link == null || !AppEng.available()) return Collections.emptyMap();
        long now = System.currentTimeMillis();
        Long checked = networkCheckedAt.get(team.getId());
        if (checked != null && now - checked < NETWORK_INTERVAL_MS)
            return networkCounts.getOrDefault(team.getId(), Collections.emptyMap());
        networkCheckedAt.put(team.getId(), now);
        Map<ItemTask, Long> counts = new HashMap<>();
        Map<Fluid, Long> fluids = new HashMap<>();
        HudStock hud = watched.isEmpty() ? null : new HudStock();
        Map<EntityPlayerMP, List<Task>> viewers = new HashMap<>();
        if (hud != null) for (EntityPlayerMP member : onlinePlayers()) {
            long[] pins = watched.get(member.getUniqueID());
            if (pins == null || !teamIdOf(member.getUniqueID()).equals(team.getId())) continue;
            List<Task> tasks = hud.include(ServerQuests.get(), team, pins);
            if (!tasks.isEmpty()) viewers.put(member, tasks);
        }
        boolean itemsReady = false, fluidsReady = false;
        if (meLinkUsable(team, link)) {
            Set<ItemTask> candidates = new HashSet<>();
            itemsReady = AppEng.forEachStored(link, (stack, size) -> {
                heldItems.count(counts, candidates, stack, size);
                if (hud != null) hud.count(stack, size);
            });
            fluidsReady = AppEng.forEachFluid(link, (fluid, amount) -> fluids.merge(fluid, amount, Long::sum));
        }
        networkCounts.put(team.getId(), counts);
        networkFluids.put(team.getId(), fluids);
        for (Map.Entry<EntityPlayerMP, List<Task>> viewer : viewers.entrySet()) {
            Map<Long, Long> values = hud
                .snapshot(viewer.getValue(), itemsReady ? counts : null, fluidsReady ? fluids : null);
            WaymarkNetwork.CHANNEL.sendTo(new MessageHudStock(values), viewer.getKey());
        }
        return counts;
    }

    /** mB of each fluid in the team's bound network, refreshed together with the item counts. */
    private static Map<Fluid, Long> networkFluids(TeamProgress team) {
        if (!team.hasMeLink() || !AppEng.available()) return Collections.emptyMap();
        networkCounts(team);
        return networkFluids.getOrDefault(team.getId(), Collections.emptyMap());
    }

    /** The network may only be used while its chunk is claimed by this very team. */
    private static boolean meLinkUsable(TeamProgress team, int[] link) {
        return team.getId()
            .equals(Teams.claimedBy(link[0], link[1], link[2], link[3]));
    }

    /** Binds the ME network of the device a player right-clicked with the quest book, if the team claims its chunk. */
    public static void bindMeNetwork(EntityPlayerMP player, int dimension, int x, int y, int z) {
        if (!Teams.claimsEnabled()) {
            tell(player, "waymark.me.no_claims", EnumChatFormatting.RED);
            return;
        }
        TeamProgress team = get(player);
        UUID owner = Teams.claimedBy(dimension, x, y, z);
        if (owner == null) {
            tell(player, "waymark.me.not_claimed", EnumChatFormatting.RED);
            return;
        }
        if (!owner.equals(team.getId())) {
            tell(player, "waymark.me.other_team", EnumChatFormatting.RED);
            return;
        }
        team.setMeLink(new int[] { dimension, x, y, z });
        networkCheckedAt.remove(team.getId());
        tell(player, "waymark.me.bound", EnumChatFormatting.GREEN);
        for (EntityPlayerMP member : onlineMembers(team)) sendProgress(member, team);
    }

    public static void unbindMeNetwork(EntityPlayerMP player) {
        TeamProgress team = get(player);
        if (team.getMeLink() == null) return;
        team.setMeLink(null);
        networkCounts.remove(team.getId());
        networkFluids.remove(team.getId());
        networkCheckedAt.remove(team.getId());
        tell(player, "waymark.me.unbound", EnumChatFormatting.YELLOW);
        for (EntityPlayerMP member : onlineMembers(team)) sendProgress(member, team);
    }

    private static void tell(EntityPlayerMP player, String key, EnumChatFormatting color) {
        ChatComponentTranslation message = new ChatComponentTranslation(key);
        message.setChatStyle(new ChatStyle().setColor(color));
        player.addChatMessage(message);
    }

    private static void detectHeldItems(TeamProgress team, EntityPlayerMP player) {
        Map<ItemTask, Long> found = new HashMap<>();
        Set<ItemTask> candidates = new HashSet<>();
        for (ItemStack stack : player.inventory.mainInventory) {
            if (stack != null && stack.getItem() != null) heldItems.count(found, candidates, stack, stack.stackSize);
        }
        // Items in the team's bound ME network count as well.
        for (Map.Entry<ItemTask, Long> e : networkCounts(team).entrySet())
            found.merge(e.getKey(), e.getValue(), Long::sum);
        for (Map.Entry<ItemTask, Long> e : found.entrySet()) {
            ItemTask task = e.getKey();
            if (team.isComplete(task) || !team.canProgress(task.getQuest())) continue;
            long progress = team.getProgress(task);
            setProgress(team, task, Math.max(progress, Math.min(e.getValue(), task.getCount())));
        }
    }

    public static void submit(EntityPlayerMP player, long taskId) {
        QuestObject object = ServerQuests.get()
            .get(taskId);
        if (!(object instanceof Task)) return;
        Task task = (Task) object;
        TeamProgress team = get(player);
        if (team.isComplete(task) || !team.canProgress(task.getQuest())) return;
        setProgress(team, task, task.submit(player, team.getProgress(task)));
        // What the inventory did not cover is taken from the team's bound ME network.
        if (task instanceof FluidTask && ((FluidTask) task).isConsume() && !team.isComplete(task)) {
            int[] link = team.getMeLink();
            if (link != null && meLinkUsable(team, link)) {
                FluidTask fluidTask = (FluidTask) task;
                long need = fluidTask.getAmount() - team.getProgress(task);
                long taken = AppEng.extractFluid(link, player, fluidTask.getFluid(), need);
                if (taken > 0) {
                    setProgress(team, task, team.getProgress(task) + taken);
                    networkCheckedAt.remove(team.getId());
                }
            }
        }
        if (task instanceof ItemTask && ((ItemTask) task).isConsume() && !team.isComplete(task)) {
            int[] link = team.getMeLink();
            if (link != null && meLinkUsable(team, link)) {
                ItemTask itemTask = (ItemTask) task;
                long need = itemTask.getCount() - team.getProgress(task);
                long taken = AppEng.extract(link, player, itemTask.getFilter()::matches, need);
                if (taken > 0) {
                    setProgress(team, task, team.getProgress(task) + taken);
                    networkCheckedAt.remove(team.getId());
                }
            }
        }
    }

    public static void onCrafted(EntityPlayerMP player, ItemStack stack, boolean smelted) {
        if (stack == null || stack.stackSize <= 0) return;
        TeamProgress team = get(player);
        for (CraftTask task : craftTasks) {
            if (team.isComplete(task) || !team.canProgress(task.getQuest())) continue;
            if (!(smelted ? task.countsSmelting() : task.countsCrafting()) || !task.getFilter()
                .matches(stack)) continue;
            setProgress(team, task, team.getProgress(task) + stack.stackSize);
        }
    }

    public static void onKill(EntityPlayerMP player, Entity victim) {
        TeamProgress team = get(player);
        for (KillTask task : killTasks) {
            if (team.isComplete(task) || !team.canProgress(task.getQuest()) || !task.matches(victim)) continue;
            setProgress(team, task, team.getProgress(task) + 1);
        }
    }

    public static void claim(EntityPlayerMP player, long rewardId, int choice) {
        QuestObject object = ServerQuests.get()
            .get(rewardId);
        if (!(object instanceof Reward)) return;
        Reward reward = (Reward) object;
        if (reward instanceof ChoiceReward && (choice < 0 || choice >= ((ChoiceReward) reward).getChoices()
            .size())) return;
        TeamProgress team = get(player);
        if (!team.isCompleted(reward.getQuest()) || team.isClaimed(player.getUniqueID(), reward)) return;
        team.setClaimed(player.getUniqueID(), reward);
        reward.claim(player, choice);
        // A team reward is gone for everyone once one member takes it.
        if (reward.isTeamReward()) sendToTeam(team, new MessageRewardClaimed(reward.getId()));
        else WaymarkNetwork.CHANNEL.sendTo(new MessageRewardClaimed(reward.getId()), player);
    }

    /** Completes a quest regardless of its dependencies, filling all of its tasks. */
    public static void forceComplete(TeamProgress team, Quest quest) {
        if (team.isCompleted(quest)) return;
        for (Task task : quest.getTasks()) {
            team.setProgress(task.getId(), task.getMaxProgress());
            sendToTeam(team, new MessageTaskProgress(task.getId(), task.getMaxProgress()));
        }
        complete(team, quest);
    }

    public static void reset(TeamProgress team) {
        meters.keySet()
            .removeIf(
                owner -> team.getId()
                    .equals(lastTeam.get(owner)));
        team.reset();
        for (EntityPlayerMP player : onlineMembers(team)) syncPlayer(player);
    }

    private static void setProgress(TeamProgress team, Task task, long value) {
        value = Math.max(0, Math.min(value, task.getMaxProgress()));
        if (value == team.getProgress(task)) return;
        team.setProgress(task.getId(), value);
        sendToTeam(team, new MessageTaskProgress(task.getId(), value));
        if (team.isComplete(task)) checkQuest(team, task.getQuest());
    }

    private static void checkQuest(TeamProgress team, Quest quest) {
        if (team.canProgress(quest) && team.areTasksDone(quest)) complete(team, quest);
    }

    private static void complete(TeamProgress team, Quest quest) {
        long time = System.currentTimeMillis();
        List<Quest> next = dependents.getOrDefault(quest.getId(), Collections.emptyList());
        boolean refresh = ServerQuests.isDedicatedBook() && (!team.isUnlocked(quest) || next.stream()
            .anyMatch(q -> q.getChapter() != quest.getChapter()));
        team.setCompleted(quest.getId(), time);
        if (refresh) {
            // One projection for all the new chapters, instead of a reveal for each root.
            for (EntityPlayerMP member : onlineMembers(team)) {
                if (restricted(member)) sendBook(member, team);
            }
        }
        // Clients show a "quest completed" notification when this arrives.
        sendToTeam(team, new MessageQuestCompleted(quest.getId(), time));

        if (quest.isAutoClaim()) for (EntityPlayerMP player : onlineMembers(team)) {
            for (Reward reward : quest.getRewards()) {
                if (!(reward instanceof ChoiceReward)) claim(player, reward.getId(), -1);
            }
        }

        // Quests whose tasks are all optional complete as soon as they unlock, so completion can cascade.
        for (Quest dependent : next) {
            if (!refresh && team.canProgress(dependent)) reveal(team, dependent);
            checkQuest(team, dependent);
        }
    }

    private static void sendToTeam(TeamProgress team, IMessage message) {
        for (EntityPlayerMP player : onlineMembers(team)) WaymarkNetwork.CHANNEL.sendTo(message, player);
    }
}
