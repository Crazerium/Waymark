package com.crazerium.waymark.client.gui;

import com.crazerium.waymark.quest.ChapterImage;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.MapDecoration.Kind;

/** Screen-space projection and drag math, independent of Minecraft's rendering state. */
class DecorationBounds {

    enum Handle {
        MOVE,
        NW,
        NE,
        SW,
        SE
    }

    final MapDecoration item;
    final int x, y, w, h;
    final double zoom;
    private final double scale;

    DecorationBounds(MapDecoration item, double originX, double originY, double scale, int pixelWidth,
        int pixelHeight) {
        this.item = item;
        this.scale = scale;
        zoom = scale / QuestBookScreen.GRID;
        x = (int) Math.round(originX + item.x * scale);
        y = (int) Math.round(originY + item.y * scale);
        if (item.kind == Kind.IMAGE || item.kind == Kind.TEXT) {
            double factor = item.kind == Kind.TEXT ? item.size * zoom
                : item.size * scale / Math.max(pixelWidth, pixelHeight);
            w = Math.max(1, (int) Math.round(pixelWidth * factor));
            h = Math.max(1, (int) Math.round(pixelHeight * factor));
        } else {
            w = (int) Math.round(item.w * scale);
            h = (int) Math.round(item.h * scale);
        }
    }

    boolean line() {
        return item.kind == Kind.LINE || item.kind == Kind.ARROW;
    }

    int header() {
        return item.text.isEmpty() ? 0 : Math.min(h, (int) Math.round(16 * zoom));
    }

    Handle hit(int mx, int my) {
        int dx = mx - x, dy = my - y;
        boolean west = Math.abs(dx) <= 4, east = Math.abs(dx - w) <= 4;
        boolean north = Math.abs(dy) <= 4, south = Math.abs(dy - h) <= 4;
        if (east && south) return Handle.SE;
        if (line()) {
            if (west && north) return Handle.NW;
            double t = (dx * (double) w + dy * (double) h) / (w * (double) w + h * (double) h);
            return t >= 0 && t <= 1 && Math.hypot(dx - t * w, dy - t * h) <= 3 + item.size * zoom / 2 ? Handle.MOVE
                : null;
        }
        if (dx < -4 || dy < -4 || dx > w + 4 || dy > h + 4) return null;
        if (item.kind == Kind.GROUP) {
            if (west && north) return Handle.NW;
            if (east && north) return Handle.NE;
            if (west && south) return Handle.SW;
            // The body stays free for panning and adding quests.
            if (!west && !east && !south && dy > header() + 2) return null;
        }
        return Handle.MOVE;
    }

    boolean carries(Handle handle, boolean frameOnly) {
        return !frameOnly && handle == Handle.MOVE && item.kind == Kind.GROUP;
    }

    static double clamp(double value) {
        return Math.max(-100000, Math.min(100000, value));
    }

    MapDecoration drag(Handle handle, int pixelsX, int pixelsY, boolean free) {
        MapDecoration d = item;
        double dx = pixelsX / scale, dy = pixelsY / scale;
        if (!free) {
            dx = Math.round(dx * 4) / 4.0;
            dy = Math.round(dy * 4) / 4.0;
        }
        if (handle == Handle.MOVE) {
            return d.bounds(clamp(d.x + dx), clamp(d.y + dy), d.w, d.h);
        } else if (d.kind == Kind.TEXT || d.kind == Kind.IMAGE) {
            double width = w, height = h;
            double ratio = 1 + (pixelsX * width + pixelsY * height) / (width * width + height * height);
            double limit = d.kind == Kind.TEXT ? 8 : ChapterImage.MAX_SIZE;
            return d.style(d.text, d.color, d.opacity, Math.min(limit, Math.max(0.25, d.size * ratio)));
        } else if (d.kind == Kind.GROUP) {
            boolean west = handle == Handle.NW || handle == Handle.SW;
            boolean north = handle == Handle.NW || handle == Handle.NE;
            double x = west ? clamp(Math.min(d.x + dx, d.x + d.w - 1)) : d.x;
            double y = north ? clamp(Math.min(d.y + dy, d.y + d.h - 1)) : d.y;
            double w = west ? d.x + d.w - x : d.w + dx;
            double h = north ? d.y + d.h - y : d.h + dy;
            return d.bounds(x, y, Math.max(1, Math.min(200000, w)), Math.max(1, Math.min(200000, h)));
        } else {
            boolean first = handle == Handle.NW;
            double x = first ? clamp(d.x + dx) : d.x, y = first ? clamp(d.y + dy) : d.y;
            double w = first ? d.x + d.w - x : d.w + dx, h = first ? d.y + d.h - y : d.h + dy;
            double length = Math.max(Math.abs(w), Math.abs(h));
            return length >= 0.25 && length <= 200000 ? d.bounds(x, y, w, h) : d;
        }
    }
}
