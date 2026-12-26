package com.crazerium.waymark.quest;

import java.util.Locale;

/** Unit outlines shared by rendering, mouse picking and dependency arrows. */
public enum QuestShape {

    SQUARE(4, -Math.PI / 4, 1, 1),
    CIRCLE(24, 0, 1, 0.70),
    DIAMOND(4, 0, 1, 0.50),
    HEXAGON(6, 0, 1, 0.66),
    STAR(10, -Math.PI / 2, 0.64, 0.45);

    public final String key = name().toLowerCase(Locale.ROOT);
    /** Half-width of a centered square that fits inside the outline, relative to the radius. */
    public final double iconScale;
    private final double[] xs, ys;

    QuestShape(int sides, double angle, double inner, double iconScale) {
        this.iconScale = iconScale;
        xs = new double[sides + 1];
        ys = new double[sides + 1];
        double width = 0, height = 0;
        for (int i = 0; i < sides; i++) {
            double radius = (i & 1) == 0 ? 1 : inner;
            double a = angle - 2 * Math.PI * i / sides;
            xs[i] = radius * Math.cos(a);
            ys[i] = radius * Math.sin(a);
            width = Math.max(width, Math.abs(xs[i]));
            height = Math.max(height, Math.abs(ys[i]));
        }
        for (int i = 0; i < sides; i++) {
            xs[i] /= width;
            ys[i] /= height;
        }
        xs[sides] = xs[0];
        ys[sides] = ys[0];
    }

    public static QuestShape fromKey(String key) {
        for (QuestShape shape : values()) if (shape.key.equals(key)) return shape;
        return SQUARE;
    }

    public int sides() {
        return xs.length - 1;
    }

    public double x(int index) {
        return xs[index];
    }

    public double y(int index) {
        return ys[index];
    }

    /** Distance to the edge along a unit vector. Each edge spans one sector, including the star's notches. */
    public double reach(double ux, double uy, double radius) {
        if (this == SQUARE) return radius / Math.max(Math.abs(ux), Math.abs(uy));
        for (int i = 0; i < sides(); i++) {
            double a = xs[i] * uy - ys[i] * ux;
            double b = ux * ys[i + 1] - uy * xs[i + 1];
            if (a <= 1e-10 && b <= 1e-10) return radius * (xs[i] * ys[i + 1] - ys[i] * xs[i + 1]) / (a + b);
        }
        return radius;
    }

    public boolean contains(double dx, double dy, double radius) {
        if (Math.abs(dx) > radius || Math.abs(dy) > radius) return false;
        if (this == SQUARE || dx == 0 && dy == 0) return true;
        double distance = Math.sqrt(dx * dx + dy * dy);
        return distance <= reach(dx / distance, dy / distance, radius) + 1e-8;
    }
}
