package com.crazerium.waymark.client;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

import com.crazerium.waymark.client.ClientSettings.HudOption;
import com.crazerium.waymark.network.MessageTrackedQuests;
import com.crazerium.waymark.network.WaymarkNetwork;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Pins belong to the local player. The server only needs them while showing live ME quantities. */
@SideOnly(Side.CLIENT)
public final class QuestTracker {

    private static String profile;
    private static QuestPins pins;
    private static List<Quest> quests = Collections.emptyList();
    private static QuestBook book;
    private static TeamProgress team;
    private static int bookVersion, teamVersion;
    private static long[] subscribed = new long[0];
    private static volatile Map<Long, Long> stock = Collections.emptyMap();
    private static volatile long expires;

    private QuestTracker() {}

    static String profile(UUID player, String world) {
        return UUID.nameUUIDFromBytes((player + "@" + world).getBytes(StandardCharsets.UTF_8))
            .toString();
    }

    static void tick() {
        Minecraft mc = Minecraft.getMinecraft();
        QuestBook current = ClientQuests.getBook();
        TeamProgress progress = ClientQuests.getProgress();
        if (mc.thePlayer == null || mc.theWorld == null || current == null || progress == null) return;
        if (pins == null) {
            ServerData server = mc.func_147104_D();
            String world;
            if (mc.isSingleplayer()) world = "save:" + mc.getIntegratedServer()
                .getFolderName();
            else if (server != null) world = "server:" + server.serverIP;
            else world = "address:" + mc.getNetHandler()
                .getNetworkManager()
                .getSocketAddress();
            profile = profile(ClientQuests.playerId(), world);
            pins = new QuestPins(ClientSettings.pins(profile));
        }
        if (book == current && team == progress
            && bookVersion == current.getVersion()
            && teamVersion == progress.getVersion()) return;
        if (team != progress || book != current || bookVersion != current.getVersion()) clearStock();
        book = current;
        team = progress;
        bookVersion = current.getVersion();
        teamVersion = progress.getVersion();
        refresh(false);
    }

    private static void refresh(boolean changed) {
        int before = pins.size();
        quests = Collections.unmodifiableList(pins.resolve(book, team));
        if (changed || quests.size() != before) ClientSettings.savePins(profile, pins.save());
        long[] wanted = HudOption.VISIBLE.enabled() && !HudOption.COMPACT.enabled() ? QuestPins.stockIds(quests, team)
            : new long[0];
        if (!Arrays.equals(wanted, subscribed)) {
            subscribed = wanted;
            if (wanted.length == 0) clearStock();
            WaymarkNetwork.CHANNEL.sendToServer(new MessageTrackedQuests(wanted));
        }
    }

    public static List<Quest> quests() {
        return quests;
    }

    public static boolean pinned(Quest quest) {
        return pins != null && pins.contains(quest);
    }

    public static boolean full() {
        return pins != null && pins.full();
    }

    public static boolean eligible(Quest quest) {
        return QuestPins.eligible(quest, ClientQuests.getProgress());
    }

    public static void toggle(Quest quest) {
        tick();
        if (pins == null || book.getQuest(quest.getId()) != quest) return;
        if (pins.toggle(quest, team)) refresh(true);
    }

    public static void unpinAll() {
        if (pins == null) return;
        pins = new QuestPins(new String[0]);
        refresh(true);
    }

    public static void toggleOption(HudOption option) {
        option.toggle();
        if (pins != null) refresh(false);
    }

    public static void receive(Map<Long, Long> amounts) {
        stock = amounts;
        expires = System.currentTimeMillis() + 12000;
    }

    public static Map<Long, Long> stock() {
        return System.currentTimeMillis() < expires ? stock : Collections.emptyMap();
    }

    private static void clearStock() {
        stock = Collections.emptyMap();
        expires = 0;
    }

    static void clear() {
        pins = null;
        profile = null;
        quests = Collections.emptyList();
        book = null;
        team = null;
        subscribed = new long[0];
        clearStock();
    }
}
