package com.crazerium.waymark.client.gui;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestShape;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Untextured map details. Grid, paths and node frames are batched separately from item rendering. */
@SideOnly(Side.CLIENT)
final class MapArt {

    private MapArt() {}

    static void begin() {
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glShadeModel(GL11.GL_SMOOTH);
        Tessellator.instance.startDrawingQuads();
    }

    static void end() {
        Tessellator.instance.draw();
        GL11.glShadeModel(GL11.GL_FLAT);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1, 1, 1, 1);
    }

    private static void color(int argb) {
        Tessellator.instance.setColorRGBA_I(argb & 0xFFFFFF, argb >>> 24);
    }

    private static void gradient(double x, double y, double w, double h, int top, int bottom) {
        Tessellator t = Tessellator.instance;
        color(bottom);
        t.addVertex(x, y + h, 0);
        t.addVertex(x + w, y + h, 0);
        color(top);
        t.addVertex(x + w, y, 0);
        t.addVertex(x, y, 0);
    }

    private static void rect(double x, double y, double w, double h, int argb) {
        gradient(x, y, w, h, argb, argb);
    }

    static void paper(int x, int y, int w, int h, double ox, double oy, double step, boolean editing) {
        begin();
        gradient(x, y, w, h, 0xFF152438, 0xFF0A101E);
        while (step < 14) step *= 2;
        double startX = ox + Math.ceil((x - ox) / step) * step;
        double startY = oy + Math.ceil((y - oy) / step) * step;
        for (double px = startX; px < x + w; px += step) {
            for (double py = startY; py < y + h; py += step) {
                int dx = (int) Math.round(px), dy = (int) Math.round(py);
                rect(dx, dy, 1, 1, editing ? 0x887BA7CC : 0x48688CAD);
                if (editing && step >= 24) {
                    rect(dx - 1, dy, 3, 1, 0x30688CAD);
                    rect(dx, dy - 1, 1, 3, 0x30688CAD);
                }
            }
        }
        end();
    }

    /** A dark keyline separates dependencies from the chapter artwork. */
    static void path(DependencyPath path, boolean done, boolean focused, boolean picked, int left, int top, int width,
        int height) {
        double radius = path.radius + (focused ? 0.4 : 0);
        int tint = path.style.color != Quest.AUTO_COLOR ? 0xFF000000 | path.style.color
            : focused ? 0xFFFFDA85 : done ? 0xFF54C9A6 : 0xFF71849E;
        int outline = picked ? 0xFF8FDEFF : 0xD0070E1A;
        double outer = radius + (picked ? 1.6 : 1);
        if (path.style.kind == LineStyle.Kind.DASHED) {
            double ux = path.ux(1), uy = path.uy(1);
            double first = path.firstDash(left, top, width, height);
            double limit = path.dashLimit(left, top, width, height);
            int count = Math.min(width + height + 32, (int) Math.ceil((limit - first) / path.dashPeriod));
            for (int i = 0; i < count; i++) {
                double at = first + i * path.dashPeriod;
                double start = Math.max(0, at), end = Math.min(path.length(), at + path.dashLength);
                if (start >= end) continue;
                double x = path.x[0] + start * ux, y = path.y[0] + start * uy;
                double tx = path.x[0] + end * ux, ty = path.y[0] + end * uy;
                stroke(x, y, tx, ty, ux, uy, outer, outline);
                stroke(x, y, tx, ty, ux, uy, radius, tint);
            }
        } else {
            // Finish all of the outline first so internal joins never show a dark seam.
            polyline(path, outer, outline);
            polyline(path, radius, tint);
        }
        if (path.arrow == 0) return;
        double ux = path.ux(path.arrow), uy = path.uy(path.arrow);
        for (int sign = -1; sign <= 1; sign += 2) {
            double ex = path.tipX - path.arrowSize * (ux + sign * uy);
            double ey = path.tipY - path.arrowSize * (uy - sign * ux);
            stroke(ex, ey, path.tipX, path.tipY, (ux + sign * uy) * 0.707, (uy - sign * ux) * 0.707, radius, tint);
        }
    }

    private static void polyline(DependencyPath path, double radius, int tint) {
        double overlap = path.style.kind == LineStyle.Kind.ORTHOGONAL ? radius : radius * 0.2;
        for (int i = 1; i <= path.segments; i++) {
            double ux = path.ux(i), uy = path.uy(i);
            double start = i == 1 ? 0 : overlap, end = i == path.segments ? 0 : overlap;
            stroke(
                path.x[i - 1] - ux * start,
                path.y[i - 1] - uy * start,
                path.x[i] + ux * end,
                path.y[i] + uy * end,
                ux,
                uy,
                radius,
                tint);
        }
    }

    static void separator(double x, double y, double tx, double ty, double thickness, int argb, boolean arrow) {
        double length = Math.hypot(tx - x, ty - y);
        if (length < 1) return;
        double ux = (tx - x) / length, uy = (ty - y) / length;
        double r = Math.max(0.5, thickness / 2);
        double head = arrow ? Math.min(length * 0.6, Math.max(5, r * 5)) : 0;
        double bx = tx - head * ux, by = ty - head * uy;
        begin();
        stroke(x, y, bx, by, ux, uy, r, argb);
        if (arrow) {
            double wing = Math.max(head * 0.62, r * 1.6);
            Tessellator t = Tessellator.instance;
            t.addVertex(bx - uy * wing, by + ux * wing, 0);
            t.addVertex(tx, ty, 0);
            t.addVertex(tx, ty, 0);
            t.addVertex(bx + uy * wing, by - ux * wing, 0);
        }
        end();
    }

    private static void stroke(double x, double y, double tx, double ty, double ux, double uy, double r, int argb) {
        Tessellator t = Tessellator.instance;
        color(argb);
        t.addVertex(x - uy * r, y + ux * r, 0);
        t.addVertex(tx - uy * r, ty + ux * r, 0);
        t.addVertex(tx + uy * r, ty - ux * r, 0);
        t.addVertex(x + uy * r, y - ux * r, 0);
    }

    /** Square pixel-art tiles with clipped corners and a raised top edge. */
    private static void tile(int x, int y, int size, int tint) {
        rect(x + 1, y, size - 2, size, tint);
        rect(x, y + 1, 1, size - 2, tint);
        rect(x + size - 1, y + 1, 1, size - 2, tint);
    }

    /** Two neighboring triangles form a quad. For a star, pair the triangles on either side of each tip. */
    private static void fill(QuestShape shape, int cx, int cy, int half, int top, int bottom) {
        if (shape == QuestShape.SQUARE) {
            if (top == bottom) tile(cx - half, cy - half, half * 2, top);
            else gradient(cx - half, cy - half, 2 * half, 2 * half, top, bottom);
            return;
        }
        Tessellator t = Tessellator.instance;
        boolean solid = top == bottom;
        if (solid) color(top);
        for (int i = shape == QuestShape.STAR ? 1 : 0; i < shape.sides(); i += 2) {
            if (!solid) color(shade(top, bottom, 0));
            t.addVertex(cx, cy, 0);
            for (int j = i; j <= i + 2; j++) {
                int k = j > shape.sides() ? 1 : j;
                double y = shape.y(k);
                if (!solid) color(shade(top, bottom, y));
                t.addVertex(cx + half * shape.x(k), cy + half * y, 0);
            }
        }
    }

    private static int shade(int top, int bottom, double y) {
        int b = (int) ((1 + y) * 128), a = 256 - b;
        int rb = ((top & 0xFF00FF) * a + (bottom & 0xFF00FF) * b) >>> 8;
        int g = ((top & 0xFF00) * a + (bottom & 0xFF00) * b) >>> 8;
        return 0xFF000000 | rb & 0xFF00FF | g & 0xFF00;
    }

    private static void fill(QuestShape shape, int cx, int cy, int half, int argb) {
        fill(shape, cx, cy, half, argb, argb);
    }

    static void star(int cx, int cy, boolean pinned) {
        fill(QuestShape.STAR, cx, cy, 6, 0xFF091420);
        fill(QuestShape.STAR, cx, cy, 5, pinned ? 0xFFFFCE53 : 0xFFBDD3E5);
        if (!pinned) fill(QuestShape.STAR, cx, cy, 3, 0xFF20344A);
    }

    static void symbol(QuestShape shape, int cx, int cy) {
        begin();
        fill(shape, cx, cy, 6, 0xFF98DFF4);
        fill(shape, cx, cy, 4, 0xFF284769);
        end();
    }

    static void node(int cx, int cy, int half, QuestShape shape, int border, QuestState state, boolean hovered,
        boolean selected, boolean found, boolean dragging) {
        int x = cx - half, y = cy - half, size = half * 2;
        int accent = state.color;
        if (state == QuestState.CLAIMABLE) {
            int gold = 194 + (int) (34 * Math.sin(System.currentTimeMillis() / 260.0));
            accent = 0xFFFF0041 | gold << 8;
        }
        int frame = border == Quest.AUTO_COLOR ? accent : 0xFF000000 | border;
        if (dragging) frame = 0xFFFFFFFF;
        fill(shape, cx, cy + 2, half + 1, 0x90030A12);
        if (hovered || selected || found || state == QuestState.CLAIMABLE) {
            int ring = selected ? 0xFF54EAFF : found ? 0xFFFFCC55 : hovered ? 0xFFFFFFFF : accent;
            fill(shape, cx, cy, half + 3, 0x44000000 | ring & 0xFFFFFF);
            if (selected || found || hovered) fill(shape, cx, cy, half + 2, ring);
        }
        fill(shape, cx, cy, half + 1, 0xFF070F1D);
        fill(shape, cx, cy, half, frame);
        fill(shape, cx, cy, inside(shape, half), hovered ? 0xFF455D76 : 0xFF293950, 0xFF111827);
        if (shape == QuestShape.SQUARE && half >= 8) {
            rect(x + 2, y + 1, size - 4, 1, 0x55000000 | frame & 0xFFFFFF);
            rect(x + 2, y + size - 2, size - 4, 1, 0xFF080F1A);
        }
    }

    private static int inside(QuestShape shape, int half) {
        return half - (shape == QuestShape.SQUARE || half < 8 ? 1 : 2);
    }

    private static boolean hasBadge(QuestState state, int half) {
        return half >= 10 && (state == QuestState.COMPLETED || state == QuestState.CLAIMABLE);
    }

    /** Keep the badges attached to sloping edges at large zoom levels. */
    private static int badgeOffset(QuestShape shape, int half) {
        return shape == QuestShape.SQUARE ? half - 7 : Math.max(3, (int) Math.round(half * shape.iconScale) - 4);
    }

    static boolean hit(QuestShape shape, QuestState state, int half, double dx, double dy) {
        if (shape.contains(dx, dy, half)) return true;
        if (!hasBadge(state, half)) return false;
        int start = badgeOffset(shape, half) - 1;
        return dx >= start && dy >= start && dx < start + 9 && dy < start + 9;
    }

    static void overlay(int cx, int cy, int half, QuestShape shape, QuestState state, Quest quest, boolean link) {
        int inside = inside(shape, half);
        if (state == QuestState.LOCKED || state == QuestState.HIDDEN) fill(shape, cx, cy, inside, 0xA0000000);
        if (state == QuestState.IN_PROGRESS) {
            int r = Math.max(2, (int) (inside * shape.iconScale));
            int width = (int) (2 * r * QuestState.fraction(quest));
            rect(cx - r, cy + r - 2, 2 * r, 2, 0xC0070F1D);
            rect(cx - r, cy + r - 2, width, 2, QuestState.IN_PROGRESS.color);
        }
        if (link) {
            int offset = shape == QuestShape.SQUARE ? half - 1 : (int) Math.round(half * shape.iconScale) + 2;
            rect(cx + offset - 4, cy - offset, 4, 4, 0xFF55AAFF);
        }
        if (hasBadge(state, half)) {
            int offset = badgeOffset(shape, half);
            badge(cx + offset, cy + offset, state);
        } else if (half < 10 && quest.getBorderColor() != Quest.AUTO_COLOR
            && (state == QuestState.COMPLETED || state == QuestState.CLAIMABLE)) {
                rect(cx - 1, cy + inside - 2, 2, 2, state.color);
            }
    }

    private static void badge(int x, int y, QuestState state) {
        tile(x - 1, y - 1, 9, 0xFF081221);
        if (state == QuestState.COMPLETED) {
            rect(x + 1, y + 3, 1, 1, 0xFF71F0B6);
            rect(x + 2, y + 4, 1, 1, 0xFF71F0B6);
            for (int i = 0; i < 4; i++) rect(x + 2 + i, y + 5 - i, 1, 1, 0xFF71F0B6);
        } else {
            rect(x + 3, y, 1, 7, 0xFFFFD35C);
            rect(x, y + 3, 7, 1, 0xFFFFD35C);
            rect(x + 2, y + 2, 3, 3, 0xFFFFEFAD);
        }
    }
}
