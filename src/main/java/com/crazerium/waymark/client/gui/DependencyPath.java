package com.crazerium.waymark.client.gui;

import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.QuestShape;

/** Reusable screen-space polyline shared by the renderer and right-click picking. */
final class DependencyPath {

    private static final int MAX_STEPS = 32;
    final double[] x = new double[MAX_STEPS + 1], y = new double[MAX_STEPS + 1];
    private final double[] distance = new double[MAX_STEPS + 1];
    int segments;
    LineStyle style;
    double radius;
    int arrow;
    double tipX, tipY, arrowSize;
    double dashLength, dashPeriod, dashOrigin;

    boolean set(double sx, double sy, double tx, double ty, QuestShape fromShape, int fromHalf, QuestShape toShape,
        int toHalf, double zoom, LineStyle style) {
        this.style = style;
        segments = 0;
        arrow = 0;
        double dx = tx - sx, dy = ty - sy;
        double length = Math.sqrt(dx * dx + dy * dy);
        if (!Double.isFinite(length) || length < 1) return false;
        radius = Math.max(0.5, style.width * Math.max(0.65, Math.min(1.75, zoom)) / 2);
        x[0] = sx;
        y[0] = sy;
        if (style.kind == LineStyle.Kind.CURVED) {
            // A quadratic arc with a perpendicular offset also bends horizontal and vertical connections.
            double bend = Math.min(24 * zoom, length * 0.24);
            int steps = Math.min(MAX_STEPS, Math.max(6, (int) Math.ceil(Math.sqrt(bend * 5))));
            for (int i = 1; i < steps; i++) {
                double t = (double) i / steps;
                double offset = 4 * t * (1 - t) * bend / length;
                point(sx + dx * t - dy * offset, sy + dy * t + dx * offset);
            }
        } else if (style.kind == LineStyle.Kind.ORTHOGONAL && dx != 0 && dy != 0) {
            if (Math.abs(dx) >= Math.abs(dy)) {
                point(sx + dx / 2, sy);
                point(sx + dx / 2, ty);
            } else {
                point(sx, sy + dy / 2);
                point(tx, sy + dy / 2);
            }
        }
        point(tx, ty);
        if (segments == 0) return false;
        double start = fromShape.reach(ux(1), uy(1), fromHalf);
        double end = distance[segments] - toShape.reach(-ux(segments), -uy(segments), toHalf);
        double gap = end - start;
        arrowSize = Math.min(8, Math.max(2.5 + zoom, 1.8 * radius));
        double at = start + gap * 0.58;
        if (style.kind == LineStyle.Kind.ORTHOGONAL && segments > 1) {
            // Keep the entire chevron on the longest exposed straight section, away from elbows.
            double longest = 0;
            for (int i = 1; i <= segments; i++) {
                double lo = Math.max(start, distance[i - 1]);
                double span = Math.min(end, distance[i]) - lo;
                if (span > longest) {
                    longest = span;
                    at = lo + span * 0.58;
                }
            }
            gap = longest;
        }
        if (zoom >= 0.5 && gap >= Math.max(14, 2 * arrowSize + 2 * radius)) {
            arrow = 1;
            while (arrow < segments && distance[arrow] < at) arrow++;
            double offset = at - distance[arrow - 1];
            tipX = x[arrow - 1] + offset * ux(arrow);
            tipY = y[arrow - 1] + offset * uy(arrow);
        }
        if (style.kind == LineStyle.Kind.DASHED) {
            dashPeriod = Math.min(Math.max(6, 10 * zoom + radius), Math.max(4, gap * 0.6));
            dashLength = dashPeriod * 0.62;
            // Keep the arrow on a dash. Short links show a gap in the middle.
            dashOrigin = (arrow == 0 ? (start + end + dashPeriod) / 2 : at) - dashLength / 2;
        }
        return true;
    }

    private void point(double px, double py) {
        double dx = px - x[segments], dy = py - y[segments];
        double length = Math.sqrt(dx * dx + dy * dy);
        if (length < 1e-6) return;
        distance[segments + 1] = distance[segments] + length;
        x[++segments] = px;
        y[segments] = py;
    }

    double ux(int i) {
        return (x[i] - x[i - 1]) / (distance[i] - distance[i - 1]);
    }

    double uy(int i) {
        return (y[i] - y[i - 1]) / (distance[i] - distance[i - 1]);
    }

    double length() {
        return distance[segments];
    }

    /** A dash gap is clickable, too. Prefer the closest center line at crossings. */
    double pick(double mx, double my) {
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 1; i <= segments; i++) {
            double dx = mx - x[i - 1], dy = my - y[i - 1];
            double ux = ux(i), uy = uy(i);
            double projected = Math.max(0, Math.min(distance[i] - distance[i - 1], dx * ux + dy * uy));
            dx -= projected * ux;
            dy -= projected * uy;
            nearest = Math.min(nearest, dx * dx + dy * dy);
        }
        double tolerance = radius + 3;
        return nearest <= tolerance * tolerance ? nearest : Double.POSITIVE_INFINITY;
    }

    /** Limit dashes to the projection of the viewport, even for endpoints many thousands of units away. */
    double firstDash(int left, int top, int width, int height) {
        double ux = ux(1), uy = uy(1);
        double lo = (left + (ux < 0 ? width : 0) - x[0]) * ux + (top + (uy < 0 ? height : 0) - y[0]) * uy;
        return dashOrigin + Math.floor((Math.max(0, lo - 12) - dashOrigin) / dashPeriod) * dashPeriod;
    }

    double dashLimit(int left, int top, int width, int height) {
        double ux = ux(1), uy = uy(1);
        double hi = (left + (ux > 0 ? width : 0) - x[0]) * ux + (top + (uy > 0 ? height : 0) - y[0]) * uy;
        return Math.min(length(), hi + 12);
    }
}
