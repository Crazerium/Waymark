package com.crazerium.waymark.server;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.ChapterImage;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Public map and the cards a team has reached. The editor document never goes to regular players. */
final class PlayerBook {

    private static final Pattern SERVER_IMAGE = Pattern.compile("\\{image:server:([a-z0-9_.-]+\\.png)(?=\\s|})");
    private static final String[] PREVIEW = { "id", "title", "icon", "x", "y", "size", "shape", "border_color",
        "dependencies", "dependency_mode", "hidden_lines", "line_styles", "optional", "visibility" };

    private PlayerBook() {}

    private static boolean accessible(Chapter chapter, TeamProgress team) {
        for (Quest quest : chapter.getQuests()) {
            if (team.isCompleted(quest) || team.isUnlocked(quest)) return true;
        }
        return false;
    }

    private static String prerequisite(Chapter chapter, TeamProgress team) {
        for (Quest quest : chapter.getQuests()) {
            for (Quest parent : quest.getDependencies()) {
                if (parent.getChapter() != chapter && !team.isCompleted(parent)) return parent.getChapter()
                    .getTitle();
            }
        }
        return "";
    }

    static JsonObject write(QuestBook book, TeamProgress team) {
        JsonArray chapters = new JsonArray();
        for (Chapter chapter : book.getChapters()) {
            if (!accessible(chapter, team)) {
                JsonObject index = chapter.properties();
                index.remove("description");
                index.addProperty("locked_by", prerequisite(chapter, team));
                chapters.add(index);
                continue;
            }
            JsonObject view = chapter.toJson();
            JsonArray quests = new JsonArray();
            int i = 0;
            for (JsonElement entry : view.getAsJsonArray("quests")) {
                Quest quest = chapter.getQuests()
                    .get(i++);
                JsonObject card = entry.getAsJsonObject();
                if (team.canProgress(quest) || team.isCompleted(quest)) quests.add(publicCard(card));
                else {
                    JsonObject preview = new JsonObject();
                    for (String key : PREVIEW) if (card.has(key)) preview.add(key, card.get(key));
                    quests.add(preview);
                }
            }
            view.add("quests", quests);
            chapters.add(view);
        }
        JsonObject root = new JsonObject();
        root.add("chapters", chapters);
        return root;
    }

    /** Operates on a freshly serialized card, never on a saved document or an editor change. */
    static JsonObject publicCard(JsonObject card) {
        for (JsonElement reward : JsonUtil.getArray(card, "rewards")) {
            reward.getAsJsonObject()
                .remove("command");
        }
        return card;
    }

    static Set<String> images(QuestBook book, TeamProgress team) {
        Set<String> names = new HashSet<>();
        for (Chapter chapter : book.getChapters()) {
            if (!accessible(chapter, team)) continue;
            for (ChapterImage image : chapter.getBackgrounds()) names.add(image.name);
            for (MapDecoration art : chapter.getDecorations()) {
                if (art.kind == MapDecoration.Kind.IMAGE) names.add(art.text);
            }
            include(names, chapter.getDescription());
            for (Quest quest : chapter.getQuests()) {
                if (team.canProgress(quest) || team.isCompleted(quest)) include(names, quest.getDescription());
            }
        }
        return names;
    }

    static boolean hasImages(Quest quest) {
        for (String line : quest.getDescription()) if (SERVER_IMAGE.matcher(line)
            .find()) return true;
        return false;
    }

    private static void include(Set<String> names, List<String> lines) {
        for (String line : lines) {
            Matcher matcher = SERVER_IMAGE.matcher(line);
            while (matcher.find()) names.add(matcher.group(1));
        }
    }
}
