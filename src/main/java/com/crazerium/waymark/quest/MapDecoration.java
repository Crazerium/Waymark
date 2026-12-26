package com.crazerium.waymark.quest;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonObject;

/** Map-local artwork. Groups are spatial, so moving a quest into or out of a frame needs no membership edit. */
public final class MapDecoration {

    public enum Kind {

        GROUP,
        TEXT,
        IMAGE,
        LINE,
        ARROW;

        public final String key = name().toLowerCase(Locale.ROOT);
    }

    public static final int MAX_TEXT = 160;
    public static final List<Integer> PALETTE = Collections.unmodifiableList(
        Arrays.asList(
            0xFFFFFF,
            0x58BFE9,
            0x729BFF,
            0xBB92F3,
            0xF58ACD,
            0xFF7474,
            0xFFAC5C,
            0xFFD072,
            0x72DE9A,
            0x98AABC));
    public final Kind kind;
    /** Top left, or start of a line. Width and height are signed offsets for line endpoints. */
    public final double x, y, w, h;
    /** Font scale, image's longest side in map units, or stroke width at default zoom. */
    public final double size;
    public final int color, opacity;
    public final String text;

    public MapDecoration(Kind kind, double x, double y, double w, double h, double size, int color, int opacity,
        String text) {
        if (kind == null || text == null
            || text.length() > (kind == Kind.IMAGE ? 255 : MAX_TEXT)
            || text.indexOf('\n') >= 0
            || text.indexOf('\r') >= 0
            || color < 0
            || color > 0xFFFFFF
            || opacity < 1
            || opacity > 100) throw new IllegalArgumentException("Invalid decoration style");
        if (!(Math.abs(x) <= 100000 && Math.abs(y) <= 100000
            && Math.abs(w) <= 200000
            && Math.abs(h) <= 200000
            && size >= 0.25
            && size <= (kind == Kind.IMAGE ? ChapterImage.MAX_SIZE : 8)))
            throw new IllegalArgumentException("Invalid decoration coordinates");
        if (kind == Kind.GROUP && (w < 1 || h < 1) || kind == Kind.TEXT && text.trim()
            .isEmpty()
            || kind == Kind.IMAGE && !ChapterImage.validName(text)
            || (kind == Kind.LINE || kind == Kind.ARROW) && Math.max(Math.abs(w), Math.abs(h)) < 0.25)
            throw new IllegalArgumentException("Invalid decoration");
        this.kind = kind;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.size = size;
        this.color = color;
        this.opacity = opacity;
        this.text = text;
    }

    public static MapDecoration create(Kind kind, double x, double y, String text) {
        boolean group = kind == Kind.GROUP;
        boolean line = kind == Kind.LINE || kind == Kind.ARROW;
        return new MapDecoration(
            kind,
            x,
            y,
            group ? 5 : line ? 3 : 0,
            group ? 3 : 0,
            kind == Kind.IMAGE ? 3 : kind == Kind.TEXT ? 1.5 : line ? 2 : 1,
            group ? 0x58BFE9 : line ? 0xFFD072 : 0xFFFFFF,
            group ? 18 : 100,
            text);
    }

    public static MapDecoration frame(Collection<Quest> quests, String title) {
        if (quests.isEmpty()) throw new IllegalArgumentException("Empty frame");
        double x = Double.POSITIVE_INFINITY, y = x, right = -x, bottom = -y;
        for (Quest q : quests) {
            double radius = Math.max(0.5, q.getSize() * 0.5 + 0.25);
            x = Math.min(x, q.getX() - radius);
            y = Math.min(y, q.getY() - radius - 0.65);
            right = Math.max(right, q.getX() + radius);
            bottom = Math.max(bottom, q.getY() + radius);
        }
        x = Math.max(-100000, Math.min(100000, x));
        y = Math.max(-100000, Math.min(100000, y));
        return create(Kind.GROUP, x, y, title)
            .bounds(x, y, Math.min(200000, Math.max(2.5, right - x)), Math.min(200000, Math.max(1, bottom - y)));
    }

    public boolean contains(Quest q) {
        return contains(q.getX(), q.getY());
    }

    public boolean contains(double px, double py) {
        return kind == Kind.GROUP && px >= x && px <= x + w && py >= y && py <= y + h;
    }

    public MapDecoration bounds(double x, double y, double w, double h) {
        return new MapDecoration(kind, x, y, w, h, size, color, opacity, text);
    }

    public MapDecoration style(String text, int color, int opacity, double size) {
        return new MapDecoration(kind, x, y, w, h, size, color, opacity, text);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("kind", kind.key);
        json.addProperty("x", x);
        json.addProperty("y", y);
        json.addProperty("w", w);
        json.addProperty("h", h);
        json.addProperty("size", size);
        json.addProperty("color", color);
        json.addProperty("opacity", opacity);
        json.addProperty("text", text);
        return json;
    }

    static int integer(JsonObject json, String key) {
        double value = JsonUtil.getDouble(json, key, Double.NaN);
        if (value != (int) value) throw new IllegalArgumentException("Invalid decoration " + key);
        return (int) value;
    }

    static MapDecoration read(JsonObject json) {
        if (json == null) throw new IllegalArgumentException("Missing decoration");
        Kind kind = Kind.valueOf(
            JsonUtil.getString(json, "kind", "")
                .toUpperCase(Locale.ROOT));
        return new MapDecoration(
            kind,
            JsonUtil.getDouble(json, "x", Double.NaN),
            JsonUtil.getDouble(json, "y", Double.NaN),
            JsonUtil.getDouble(json, "w", Double.NaN),
            JsonUtil.getDouble(json, "h", Double.NaN),
            JsonUtil.getDouble(json, "size", Double.NaN),
            integer(json, "color"),
            integer(json, "opacity"),
            JsonUtil.getString(json, "text", ""));
    }
}
