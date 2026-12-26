package com.crazerium.waymark.quest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.item.ItemStack;

import com.crazerium.waymark.Waymark;
import com.crazerium.waymark.quest.reward.UnknownReward;
import com.crazerium.waymark.quest.task.UnknownTask;
import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

public class Quest extends QuestObject {

    private Chapter chapter;
    private final List<Task> tasks = new ArrayList<>();
    private final List<Reward> rewards = new ArrayList<>();
    private final List<Long> dependencies = new ArrayList<>();
    private List<Quest> cachedDependencies;
    private int cachedVersion;
    /** Dependencies that still count but whose line is not drawn, to keep busy maps readable. */
    private final Set<Long> hiddenLines = new HashSet<>();
    private final Map<Long, LineStyle> lineStyles = new HashMap<>();

    private String title = "";
    private String subtitle = "";
    private List<String> description = new ArrayList<>();
    private ItemStack icon;
    private double x, y;
    private double size = 1.0;
    public static final int AUTO_COLOR = -1;
    private QuestShape shape = QuestShape.SQUARE;
    private int borderColor = AUTO_COLOR;
    private LogicMode dependencyMode = LogicMode.ALL;
    private LogicMode taskMode = LogicMode.ALL;
    private Visibility visibility = Visibility.ALWAYS;
    private boolean optional;
    private boolean autoClaim;
    private boolean repeatable;
    /** Seconds after completion before a repeatable quest can be done again. */
    private long repeatCooldown;

    Quest(Chapter chapter, long id) {
        super(id);
        this.chapter = chapter;
    }

    @Override
    public QuestBook getBook() {
        return chapter.getBook();
    }

    public Chapter getChapter() {
        return chapter;
    }

    void setChapter(Chapter chapter) {
        this.chapter = chapter;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    /** The title, or the icon's item name if the title is empty. */
    public String getDisplayTitle() {
        if (!title.isEmpty()) return title;
        ItemStack displayIcon = getIcon();
        return displayIcon != null ? displayIcon.getDisplayName() : "Quest " + Ids.format(getId());
    }

    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    public List<String> getDescription() {
        return description;
    }

    public void setDescription(List<String> description) {
        this.description = new ArrayList<>(description);
    }

    /** The explicit icon, or the first task's icon if none is set. */
    public ItemStack getIcon() {
        if (icon != null) return icon;
        for (Task task : tasks) {
            ItemStack taskIcon = task.getIcon();
            if (taskIcon != null) return taskIcon;
        }
        return null;
    }

    public void setIcon(ItemStack icon) {
        this.icon = icon;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public void setPosition(double x, double y) {
        this.x = x;
        this.y = y;
    }

    public double getSize() {
        return size;
    }

    public void setSize(double size) {
        this.size = size;
    }

    public QuestShape getShape() {
        return shape;
    }

    void setShape(QuestShape shape) {
        this.shape = shape;
    }

    /** RGB or AUTO_COLOR to follow progress. */
    public int getBorderColor() {
        return borderColor;
    }

    void setBorderColor(int color) {
        borderColor = color;
    }

    public LogicMode getDependencyMode() {
        return dependencyMode;
    }

    public void setDependencyMode(LogicMode dependencyMode) {
        this.dependencyMode = dependencyMode;
    }

    /** How many of the non-optional tasks must be done. */
    public LogicMode getTaskMode() {
        return taskMode;
    }

    public void setTaskMode(LogicMode taskMode) {
        this.taskMode = taskMode;
    }

    public Visibility getVisibility() {
        return visibility;
    }

    public void setVisibility(Visibility visibility) {
        this.visibility = visibility;
    }

    public boolean isOptional() {
        return optional;
    }

    public void setOptional(boolean optional) {
        this.optional = optional;
    }

    /** Rewards are given automatically on completion (except ones where the player has to choose). */
    public boolean isAutoClaim() {
        return autoClaim;
    }

    public void setAutoClaim(boolean autoClaim) {
        this.autoClaim = autoClaim;
    }

    /**
     * A repeatable quest resets once its cooldown has passed since completion and the player has claimed its
     * rewards. For dependencies it counts as done after the first completion.
     */
    public boolean isRepeatable() {
        return repeatable;
    }

    public void setRepeatable(boolean repeatable) {
        this.repeatable = repeatable;
    }

    public long getRepeatCooldown() {
        return repeatCooldown;
    }

    public void setRepeatCooldown(long seconds) {
        this.repeatCooldown = Math.max(0, seconds);
    }

    /** Ids of quests this one depends on. Ids that point at deleted quests are kept and simply ignored. */
    public List<Long> getDependencyIds() {
        return Collections.unmodifiableList(dependencies);
    }

    /** Dependency quests that exist, cached until the book changes (this is called for every quest, often). */
    public List<Quest> getDependencies() {
        QuestBook book = getBook();
        if (cachedDependencies == null || cachedVersion != book.getVersion()) {
            List<Quest> list = new ArrayList<>();
            for (long id : dependencies) {
                Quest quest = book.getQuest(id);
                if (quest != null) list.add(quest);
            }
            cachedDependencies = Collections.unmodifiableList(list);
            cachedVersion = book.getVersion();
        }
        return cachedDependencies;
    }

    public void addDependency(Quest quest) {
        getBook().markChanged();
        if (quest != this && !dependencies.contains(quest.getId())) dependencies.add(quest.getId());
    }

    /** Remove all drawing metadata for prerequisites that no longer exist. */
    boolean removeDependencies(Set<Long> ids) {
        if (!dependencies.removeAll(ids)) return false;
        hiddenLines.removeAll(ids);
        lineStyles.keySet()
            .removeAll(ids);
        getBook().markChanged();
        return true;
    }

    public void removeDependency(Quest quest) {
        getBook().markChanged();
        dependencies.remove(quest.getId());
        hiddenLines.remove(quest.getId());
        lineStyles.remove(quest.getId());
    }

    public LineStyle getLineStyle(Quest dependency) {
        return lineStyles.isEmpty() ? LineStyle.DEFAULT
            : lineStyles.getOrDefault(dependency.getId(), LineStyle.DEFAULT);
    }

    void setLineStyle(Quest dependency, LineStyle style) {
        if (!dependencies.contains(dependency.getId())) throw new IllegalArgumentException("No such dependency");
        if (style.sameAs(LineStyle.DEFAULT)) lineStyles.remove(dependency.getId());
        else lineStyles.put(dependency.getId(), style);
    }

    public boolean isLineHidden(Quest dependency) {
        return hiddenLines.contains(dependency.getId());
    }

    public void setLineHidden(Quest dependency, boolean hidden) {
        if (hidden) hiddenLines.add(dependency.getId());
        else hiddenLines.remove(dependency.getId());
    }

    public List<Task> getTasks() {
        return Collections.unmodifiableList(tasks);
    }

    public <T extends Task> T addTask(TaskType<T> type) {
        T task = type.create(this, getBook().newId());
        tasks.add(task);
        getBook().register(task);
        return task;
    }

    public void removeTask(Task task) {
        if (tasks.remove(task)) getBook().unregister(task);
    }

    public List<Reward> getRewards() {
        return Collections.unmodifiableList(rewards);
    }

    public <R extends Reward> R addReward(RewardType<R> type) {
        R reward = type.create(this, getBook().newId());
        rewards.add(reward);
        getBook().register(reward);
        return reward;
    }

    public void removeReward(Reward reward) {
        if (rewards.remove(reward)) getBook().unregister(reward);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("id", Ids.format(getId()));
        if (!title.isEmpty()) json.addProperty("title", title);
        if (!subtitle.isEmpty()) json.addProperty("subtitle", subtitle);
        if (!description.isEmpty()) json.add("description", JsonUtil.toArray(description));
        if (icon != null) json.add("icon", JsonUtil.writeStack(icon));
        json.addProperty("x", x);
        json.addProperty("y", y);
        if (size != 1.0) json.addProperty("size", size);
        if (shape != QuestShape.SQUARE) json.addProperty("shape", shape.key);
        if (borderColor != AUTO_COLOR) json.addProperty("border_color", borderColor);
        if (!dependencies.isEmpty()) {
            JsonArray deps = new JsonArray();
            for (long id : dependencies) deps.add(new JsonPrimitive(Ids.format(id)));
            json.add("dependencies", deps);
            JsonArray hidden = new JsonArray();
            for (long id : dependencies) if (hiddenLines.contains(id)) hidden.add(new JsonPrimitive(Ids.format(id)));
            if (hidden.size() > 0) json.add("hidden_lines", hidden);
            if (!lineStyles.isEmpty()) {
                JsonObject styles = new JsonObject();
                for (long id : dependencies) {
                    LineStyle style = lineStyles.get(id);
                    if (style != null) styles.add(Ids.format(id), style.toJson());
                }
                json.add("line_styles", styles);
            }
        }
        if (dependencyMode != LogicMode.ALL) json.addProperty("dependency_mode", dependencyMode.key());
        if (taskMode != LogicMode.ALL) json.addProperty("task_mode", taskMode.key());
        if (visibility != Visibility.ALWAYS) json.addProperty("visibility", visibility.key());
        if (optional) json.addProperty("optional", true);
        if (autoClaim) json.addProperty("auto_claim", true);
        if (repeatable) json.addProperty("repeatable", true);
        if (repeatCooldown > 0) json.addProperty("repeat_cooldown", repeatCooldown);

        JsonArray taskArray = new JsonArray();
        for (Task task : tasks) {
            JsonObject t = new JsonObject();
            t.addProperty("id", Ids.format(task.getId()));
            t.addProperty(
                "type",
                task.getType()
                    .getId());
            if (!task.getCustomTitle()
                .isEmpty()) t.addProperty("title", task.getCustomTitle());
            if (task.isOptional()) t.addProperty("optional", true);
            task.writeJson(t);
            taskArray.add(t);
        }
        json.add("tasks", taskArray);

        JsonArray rewardArray = new JsonArray();
        for (Reward reward : rewards) {
            JsonObject r = new JsonObject();
            r.addProperty("id", Ids.format(reward.getId()));
            r.addProperty(
                "type",
                reward.getType()
                    .getId());
            if (reward.isTeamReward()) r.addProperty("team_reward", true);
            reward.writeJson(r);
            rewardArray.add(r);
        }
        if (rewardArray.size() > 0) json.add("rewards", rewardArray);
        return json;
    }

    /**
     * Replaces everything about this quest with {@code json}, as written by the quest editor. Position and
     * dependencies are kept, since the map editor owns those. Tasks and rewards that keep their ids keep progress.
     */
    void reload(JsonObject json) {
        JsonObject data = new JsonObject();
        for (Map.Entry<String, JsonElement> e : json.entrySet()) data.add(e.getKey(), e.getValue());
        JsonObject current = toJson();
        for (String key : new String[] { "x", "y", "dependencies", "hidden_lines", "line_styles" }) {
            data.remove(key);
            if (current.has(key)) data.add(key, current.get(key));
        }
        for (Task task : tasks) getBook().unregister(task);
        for (Reward reward : rewards) getBook().unregister(reward);
        tasks.clear();
        rewards.clear();
        dependencies.clear();
        hiddenLines.clear();
        lineStyles.clear();
        icon = null;
        readJson(data);
    }

    void readJson(JsonObject json) {
        getBook().markChanged();
        title = JsonUtil.getString(json, "title", "");
        subtitle = JsonUtil.getString(json, "subtitle", "");
        description = JsonUtil.getStringList(json, "description");
        icon = JsonUtil.readStack(JsonUtil.getObject(json, "icon"));
        x = JsonUtil.getDouble(json, "x", 0);
        y = JsonUtil.getDouble(json, "y", 0);
        size = JsonUtil.getDouble(json, "size", 1.0);
        shape = QuestShape.fromKey(JsonUtil.getString(json, "shape", ""));
        double color = JsonUtil.getDouble(json, "border_color", AUTO_COLOR);
        borderColor = color >= 0 && color <= 0xFFFFFF && color == (int) color ? (int) color : AUTO_COLOR;
        for (String dep : JsonUtil.getStringList(json, "dependencies")) {
            long id = Ids.parse(dep);
            if (id != Ids.NONE) dependencies.add(id);
        }
        for (String dep : JsonUtil.getStringList(json, "hidden_lines")) {
            long id = Ids.parse(dep);
            if (dependencies.contains(id)) hiddenLines.add(id);
        }
        JsonObject styles = JsonUtil.getObject(json, "line_styles");
        if (styles != null) for (Map.Entry<String, JsonElement> entry : styles.entrySet()) {
            long id = Ids.parse(entry.getKey());
            if (!dependencies.contains(id) || !entry.getValue()
                .isJsonObject()) continue;
            try {
                LineStyle style = LineStyle.read(
                    entry.getValue()
                        .getAsJsonObject());
                if (!style.sameAs(LineStyle.DEFAULT)) lineStyles.put(id, style);
            } catch (IllegalArgumentException ignored) {
                // A malformed visual override in a chapter file must not discard the prerequisite.
            }
        }
        dependencyMode = LogicMode.fromKey(JsonUtil.getString(json, "dependency_mode", "all"));
        taskMode = LogicMode.fromKey(JsonUtil.getString(json, "task_mode", "all"));
        visibility = Visibility.fromKey(JsonUtil.getString(json, "visibility", "always"));
        optional = JsonUtil.getBoolean(json, "optional", false);
        autoClaim = JsonUtil.getBoolean(json, "auto_claim", false);
        repeatable = JsonUtil.getBoolean(json, "repeatable", false);
        repeatCooldown = Math.max(0, JsonUtil.getLong(json, "repeat_cooldown", 0));

        for (JsonElement e : JsonUtil.getArray(json, "tasks")) {
            if (!e.isJsonObject()) continue;
            JsonObject t = e.getAsJsonObject();
            String typeId = JsonUtil.getString(t, "type", "");
            TaskType<?> type = TaskType.get(typeId);
            long id = getBook().claimId(t, "Task in " + this);
            Task task;
            if (type != null) {
                task = type.create(this, id);
            } else {
                Waymark.LOG.warn("{}: unknown task type '{}', it is kept but does nothing", this, typeId);
                task = new UnknownTask(this, id);
            }
            task.setCustomTitle(JsonUtil.getString(t, "title", ""));
            task.setOptional(JsonUtil.getBoolean(t, "optional", false));
            tasks.add(task);
            getBook().register(task);
            task.readJson(t);
        }

        for (JsonElement e : JsonUtil.getArray(json, "rewards")) {
            if (!e.isJsonObject()) continue;
            JsonObject r = e.getAsJsonObject();
            String typeId = JsonUtil.getString(r, "type", "");
            RewardType<?> type = RewardType.get(typeId);
            long id = getBook().claimId(r, "Reward in " + this);
            Reward reward;
            if (type != null) {
                reward = type.create(this, id);
            } else {
                Waymark.LOG.warn("{}: unknown reward type '{}', it is kept but does nothing", this, typeId);
                reward = new UnknownReward(this, id);
            }
            reward.setTeamReward(JsonUtil.getBoolean(r, "team_reward", false));
            rewards.add(reward);
            getBook().register(reward);
            reward.readJson(r);
        }
    }
}
