package com.crazerium.waymark.quest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** A PNG under the quest graph. Position is the center, size is the longer side, both in map units. */
public final class ChapterImage {

    private static final Pattern FILE = Pattern.compile("[a-z0-9_.-]+\\.png");
    public static final double MIN_SIZE = 0.25, MAX_SIZE = 4096;
    public final String name;
    public final double x, y, size;
    public final int opacity;

    public ChapterImage(String name, double x, double y, double size, int opacity) {
        if (!validName(name)) throw new IllegalArgumentException("Invalid background image name");
        if (!(Math.abs(x) <= 100000 && Math.abs(y) <= 100000 && size >= MIN_SIZE && size <= MAX_SIZE) || opacity < 1
            || opacity > 100) throw new IllegalArgumentException("Invalid background image placement");
        this.name = name;
        this.x = x;
        this.y = y;
        this.size = size;
        this.opacity = opacity;
    }

    public static boolean validName(String name) {
        return name != null && FILE.matcher(name)
            .matches() && !name.contains("..");
    }

    public double width(int pixelWidth, int pixelHeight) {
        return size * pixelWidth / Math.max(pixelWidth, pixelHeight);
    }

    public double height(int pixelWidth, int pixelHeight) {
        return size * pixelHeight / Math.max(pixelWidth, pixelHeight);
    }

    static JsonArray write(List<ChapterImage> layers) {
        JsonArray array = new JsonArray();
        for (ChapterImage layer : layers) {
            JsonObject json = new JsonObject();
            json.addProperty("name", layer.name);
            json.addProperty("x", layer.x);
            json.addProperty("y", layer.y);
            json.addProperty("size", layer.size);
            json.addProperty("opacity", layer.opacity);
            array.add(json);
        }
        return array;
    }

    /** A malformed decoration in a chapter file must not prevent the quests from loading. Edits are atomic. */
    static List<ChapterImage> read(JsonArray array, boolean strict) {
        List<ChapterImage> layers = new ArrayList<>();
        for (JsonElement element : array) {
            try {
                if (!element.isJsonObject()) throw new IllegalArgumentException("Invalid background layer");
                JsonObject json = element.getAsJsonObject();
                double opacity = JsonUtil.getDouble(json, "opacity", Double.NaN);
                if (opacity != (int) opacity) throw new IllegalArgumentException("Invalid background opacity");
                layers.add(
                    new ChapterImage(
                        JsonUtil.getString(json, "name", ""),
                        JsonUtil.getDouble(json, "x", Double.NaN),
                        JsonUtil.getDouble(json, "y", Double.NaN),
                        JsonUtil.getDouble(json, "size", Double.NaN),
                        (int) opacity));
            } catch (IllegalArgumentException ex) {
                if (strict) throw ex;
            }
        }
        return layers;
    }
}
