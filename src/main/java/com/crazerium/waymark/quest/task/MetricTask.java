package com.crazerium.waymark.quest.task;

import java.util.Arrays;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.EditorField;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.TaskType;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonObject;

/** An amount or high-water mark supplied by trusted server code. No client submission path. */
public final class MetricTask extends Task {

    private String metric = "";
    private long target = 1;
    private boolean peak;
    private ItemStack icon;

    public MetricTask(Quest quest, long id) {
        super(quest, id);
    }

    @Override
    public TaskType<?> getType() {
        return BuiltinTypes.METRIC_TASK;
    }

    @Override
    public List<EditorField> editorFields() {
        return Arrays.asList(
            EditorField.text("metric", ""),
            EditorField.integer("count", 1),
            EditorField.bool("peak", false),
            EditorField.item("icon"));
    }

    public String metric() {
        return metric;
    }

    public long advance(long previous, long value) {
        if (value <= 0 || previous >= target) return previous;
        return peak ? Math.max(previous, Math.min(target, value)) : previous + Math.min(target - previous, value);
    }

    @Override
    public long getMaxProgress() {
        return target;
    }

    @Override
    public ItemStack getIcon() {
        return icon == null ? new ItemStack(Items.comparator) : icon;
    }

    @Override
    public String getTitle() {
        return StatCollector.translateToLocalFormatted("waymark.task.metric", metric, target);
    }

    @Override
    public void writeJson(JsonObject json) {
        json.addProperty("metric", metric);
        json.addProperty("count", target);
        if (peak) json.addProperty("peak", true);
        if (icon != null) json.add("icon", JsonUtil.writeStack(icon));
    }

    @Override
    public void readJson(JsonObject json) {
        metric = JsonUtil.getString(json, "metric", "")
            .trim();
        target = Math.max(1, JsonUtil.getLong(json, "count", 1));
        peak = JsonUtil.getBoolean(json, "peak", false);
        icon = json.has("icon") ? JsonUtil.readStack(JsonUtil.getObject(json, "icon")) : null;
    }
}
