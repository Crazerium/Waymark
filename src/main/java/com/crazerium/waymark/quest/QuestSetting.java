package com.crazerium.waymark.quest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** The only quest fields a bulk edit may change. The editor and server share the same choices. */
public enum QuestSetting {

    SIZE(q -> new JsonPrimitive(q.getSize()), (q, v) -> q.setSize(v.getAsDouble()), sizes()),
    SHAPE(q -> new JsonPrimitive(q.getShape().key), (q, v) -> q.setShape(QuestShape.fromKey(v.getAsString())),
        shapes()),
    BORDER_COLOR(q -> new JsonPrimitive(q.getBorderColor()), (q, v) -> q.setBorderColor(v.getAsInt()), colors()),
    VISIBILITY(q -> new JsonPrimitive(
        q.getVisibility()
            .key()),
        (q, v) -> q.setVisibility(Visibility.fromKey(v.getAsString())),
        options("always", "unlocked", "completed", "never")),
    DEPENDENCY_MODE(q -> new JsonPrimitive(
        q.getDependencyMode()
            .key()),
        (q, v) -> q.setDependencyMode(LogicMode.fromKey(v.getAsString())), options("all", "any", "one")),
    TASK_MODE(q -> new JsonPrimitive(
        q.getTaskMode()
            .key()),
        (q, v) -> q.setTaskMode(LogicMode.fromKey(v.getAsString())), options("all", "any", "one")),
    OPTIONAL(q -> new JsonPrimitive(q.isOptional()), (q, v) -> q.setOptional(v.getAsBoolean()), toggle()),
    AUTO_CLAIM(q -> new JsonPrimitive(q.isAutoClaim()), (q, v) -> q.setAutoClaim(v.getAsBoolean()), toggle()),
    REPEATABLE(q -> new JsonPrimitive(q.isRepeatable()), (q, v) -> q.setRepeatable(v.getAsBoolean()), toggle()),
    REPEAT_COOLDOWN(q -> new JsonPrimitive(q.getRepeatCooldown()), (q, v) -> q.setRepeatCooldown(v.getAsLong()),
        Collections.emptyList());

    public final String key = name().toLowerCase(Locale.ROOT);
    public final List<JsonPrimitive> choices;
    private final Function<Quest, JsonPrimitive> getter;
    private final BiConsumer<Quest, JsonPrimitive> setter;

    QuestSetting(Function<Quest, JsonPrimitive> getter, BiConsumer<Quest, JsonPrimitive> setter,
        List<JsonPrimitive> options) {
        this.getter = getter;
        this.setter = setter;
        choices = Collections.unmodifiableList(options);
    }

    private static List<JsonPrimitive> sizes() {
        List<JsonPrimitive> sizes = new ArrayList<>();
        for (double size = 0.5; size <= 3; size += 0.25) sizes.add(new JsonPrimitive(size));
        return sizes;
    }

    private static List<JsonPrimitive> shapes() {
        List<JsonPrimitive> shapes = new ArrayList<>();
        for (QuestShape shape : QuestShape.values()) shapes.add(new JsonPrimitive(shape.key));
        return shapes;
    }

    private static List<JsonPrimitive> colors() {
        List<JsonPrimitive> colors = new ArrayList<>();
        colors.add(new JsonPrimitive(Quest.AUTO_COLOR));
        for (int rgb : MapDecoration.PALETTE) colors.add(new JsonPrimitive(rgb));
        return colors;
    }

    private static List<JsonPrimitive> toggle() {
        return Arrays.asList(new JsonPrimitive(true), new JsonPrimitive(false));
    }

    private static List<JsonPrimitive> options(String... names) {
        List<JsonPrimitive> options = new ArrayList<>();
        for (String name : names) options.add(new JsonPrimitive(name));
        return options;
    }

    public JsonPrimitive get(Quest quest) {
        return getter.apply(quest);
    }

    void set(Quest quest, JsonPrimitive value) {
        setter.accept(quest, value);
    }

    /** Reject the entire request before any quest is changed, including unknown or mistyped fields. */
    static Map<QuestSetting, JsonPrimitive> parse(JsonObject data, QuestBook book) {
        if (data == null || data.entrySet()
            .isEmpty()) throw new IllegalArgumentException("No quest settings");
        Map<QuestSetting, JsonPrimitive> patch = new EnumMap<>(QuestSetting.class);
        for (QuestSetting setting : values()) {
            if (!data.has(setting.key)) continue;
            if (!data.get(setting.key)
                .isJsonPrimitive()) throw new IllegalArgumentException("Bad " + setting.key);
            JsonPrimitive value = data.getAsJsonPrimitive(setting.key);
            if (setting == REPEAT_COOLDOWN) {
                if (!value.isNumber()) throw new IllegalArgumentException("Bad repeat cooldown");
                long seconds = Long.parseLong(value.getAsString());
                if (seconds < 0 || seconds > Long.MAX_VALUE / 1000)
                    throw new IllegalArgumentException("Bad repeat cooldown");
            } else if (setting == SIZE && !setting.choices.contains(value)) {
                // A brush may sample a non-preset size from a BetterQuesting import.
                double size = value.isNumber() ? value.getAsDouble() : Double.NaN;
                if (!Double.isFinite(size) || size <= 0 || !knownSize(book, size))
                    throw new IllegalArgumentException("Bad size");
            } else if (setting == BORDER_COLOR) {
                if (!value.isNumber()) throw new IllegalArgumentException("Bad border color");
                int rgb = Integer.parseInt(value.getAsString());
                if (rgb < Quest.AUTO_COLOR || rgb > 0xFFFFFF) throw new IllegalArgumentException("Bad border color");
            } else if (!setting.choices.contains(value)) throw new IllegalArgumentException("Bad " + setting.key);
            patch.put(setting, value);
        }
        if (patch.size() != data.entrySet()
            .size()) throw new IllegalArgumentException("Unknown quest setting");
        return patch;
    }

    private static boolean knownSize(QuestBook book, double size) {
        for (Chapter chapter : book.getChapters()) {
            for (Quest quest : chapter.getQuests()) if (quest.getSize() == size) return true;
        }
        return false;
    }
}
