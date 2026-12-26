package com.crazerium.waymark.quest;

import java.util.Locale;

import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonObject;

/** Appearance of a single prerequisite connection. Width is in GUI pixels at normal zoom. */
public final class LineStyle {

    public enum Kind {

        STRAIGHT,
        CURVED,
        DASHED,
        ORTHOGONAL;

        public final String key = name().toLowerCase(Locale.ROOT);
    }

    public static final int MAX_WIDTH = 8;
    public static final LineStyle DEFAULT = new LineStyle(Kind.STRAIGHT, Quest.AUTO_COLOR, 2);

    public final Kind kind;
    public final int color;
    public final int width;

    public LineStyle(Kind kind, int color, int width) {
        if (kind == null || color < Quest.AUTO_COLOR || color > 0xFFFFFF || width < 1 || width > MAX_WIDTH)
            throw new IllegalArgumentException("Invalid dependency line style");
        this.kind = kind;
        this.color = color;
        this.width = width;
    }

    public boolean sameAs(LineStyle other) {
        return kind == other.kind && color == other.color && width == other.width;
    }

    JsonObject toJson() {
        JsonObject data = new JsonObject();
        data.addProperty("style", kind.key);
        data.addProperty("color", color);
        data.addProperty("width", width);
        return data;
    }

    static LineStyle read(JsonObject data) {
        if (data == null) throw new IllegalArgumentException("Missing dependency line style");
        Kind kind = Kind.valueOf(
            JsonUtil.getString(data, "style", "")
                .toUpperCase(Locale.ROOT));
        double color = JsonUtil.getDouble(data, "color", Double.NaN);
        double width = JsonUtil.getDouble(data, "width", Double.NaN);
        if (color != (int) color || width != (int) width)
            throw new IllegalArgumentException("Invalid line color or width");
        return new LineStyle(kind, (int) color, (int) width);
    }
}
