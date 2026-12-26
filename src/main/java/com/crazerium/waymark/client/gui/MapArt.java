package com.crazerium.waymark.client.gui;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.QuestState;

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

    /** A dark keyline keeps connections readable on light illustrations. */
    static void path(double x, double y, double tx, double ty, double zoom, boolean done, boolean focused, int fromHalf,
        int toHalf) {
        double dx = tx - x, dy = ty - y;
        double length = Math.sqrt(dx * dx + dy * dy);
        if (length < 1) return;
        double ux = dx / length, uy = dy / length;
        double radius = Math.max(0.65, Math.min(1.75, zoom)) + (focused ? 0.4 : 0);
        int tint = focused ? 0xFFFFDA85 : done ? 0xFF54C9A6 : 0xFF71849E;
        stroke(x, y, tx, ty, ux, uy, radius + 1, 0xD0070E1A);
        stroke(x, y, tx, ty, ux, uy, radius, tint);

        double side = Math.max(Math.abs(ux), Math.abs(uy));
        double gap = length - (fromHalf + toHalf) / side;
        if (gap < 14 || zoom < 0.5) return;
        double distance = fromHalf / side + gap * 0.58;
        double tipX = x + ux * distance, tipY = y + uy * distance;
        double a = Math.min(5, 2.5 + zoom);
        for (int sign = -1; sign <= 1; sign += 2) {
            double ex = tipX - a * (ux + sign * uy), ey = tipY - a * (uy - sign * ux);
            stroke(ex, ey, tipX, tipY, (ux + sign * uy) * 0.707, (uy - sign * ux) * 0.707, radius, tint);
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

    static void node(int cx, int cy, int half, QuestState state, boolean hovered, boolean selected, boolean found,
        boolean dragging) {
        int x = cx - half, y = cy - half, size = half * 2;
        int accent = state.color;
        if (state == QuestState.CLAIMABLE) {
            int gold = 194 + (int) (34 * Math.sin(System.currentTimeMillis() / 260.0));
            accent = 0xFFFF0041 | gold << 8;
        }
        if (dragging) accent = 0xFFFFFFFF;
        tile(x - 1, y + 1, size + 2, 0x90030A12);
        if (hovered || selected || found || state == QuestState.CLAIMABLE) {
            int ring = selected ? 0xFF54EAFF : found ? 0xFFFFCC55 : hovered ? 0xFFFFFFFF : accent;
            tile(x - 3, y - 3, size + 6, 0x44000000 | ring & 0xFFFFFF);
            if (selected || found || hovered) tile(x - 2, y - 2, size + 4, ring);
        }
        tile(x - 1, y - 1, size + 2, 0xFF070F1D);
        tile(x, y, size, accent);
        gradient(x + 1, y + 1, size - 2, size - 2, hovered ? 0xFF455D76 : 0xFF293950, 0xFF111827);
        if (half >= 8) {
            rect(x + 2, y + 1, size - 4, 1, 0x55000000 | accent & 0xFFFFFF);
            rect(x + 2, y + size - 2, size - 4, 1, 0xFF080F1A);
        }
    }

    static void badge(int x, int y, QuestState state) {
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
