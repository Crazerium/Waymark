package com.crazerium.waymark.quest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Layout is calculated from quest centers in map units, identically for the live preview and the server. */
public enum QuestLayout {

    ROW,
    COLUMN,
    LEFT,
    CENTER_X,
    RIGHT,
    TOP,
    CENTER_Y,
    BOTTOM,
    DISTRIBUTE_X,
    DISTRIBUTE_Y,
    GRID;

    public final String key = name().toLowerCase(Locale.ROOT);

    public static final class Position {

        public final double x, y;

        private Position(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }

    /** Returns just the moved quests. The book stays untouched until all coordinates have been checked. */
    public Map<Quest, Position> preview(Collection<Quest> selection) {
        if (selection.size() < 2) throw new IllegalArgumentException("Select at least two quests");
        double left = Double.POSITIVE_INFINITY, right = Double.NEGATIVE_INFINITY;
        double top = Double.POSITIVE_INFINITY, bottom = Double.NEGATIVE_INFINITY;
        double spacing = 1;
        for (Quest q : selection) {
            left = Math.min(left, q.getX());
            right = Math.max(right, q.getX());
            top = Math.min(top, q.getY());
            bottom = Math.max(bottom, q.getY());
            spacing = Math.max(spacing, q.getSize());
        }
        double cx = (left + right) / 2, cy = (top + bottom) / 2;
        List<Quest> sorted = new ArrayList<>(selection);
        if (this == ROW || this == DISTRIBUTE_X) sorted.sort(
            Comparator.comparingDouble(Quest::getX)
                .thenComparingDouble(Quest::getY));
        if (this == COLUMN || this == DISTRIBUTE_Y) sorted.sort(
            Comparator.comparingDouble(Quest::getY)
                .thenComparingDouble(Quest::getX));

        // A row or column may need to grow to fit a formerly stacked group. Distribution keeps both ends fixed.
        int last = sorted.size() - 1;
        if (this == ROW && right - left < last * spacing) {
            left = cx - last * spacing / 2;
            right = cx + last * spacing / 2;
        }
        if (this == COLUMN && bottom - top < last * spacing) {
            top = cy - last * spacing / 2;
            bottom = cy + last * spacing / 2;
        }
        Map<Quest, Position> moves = new LinkedHashMap<>();
        for (int i = 0; i <= last; i++) {
            Quest q = sorted.get(i);
            double x = q.getX(), y = q.getY();
            switch (this) {
                case ROW:
                case DISTRIBUTE_X:
                    x = i == last ? right : left + (right - left) * i / last;
                    if (this == ROW) y = cy;
                    break;
                case COLUMN:
                case DISTRIBUTE_Y:
                    y = i == last ? bottom : top + (bottom - top) * i / last;
                    if (this == COLUMN) x = cx;
                    break;
                case LEFT:
                    x = left;
                    break;
                case CENTER_X:
                    x = cx;
                    break;
                case RIGHT:
                    x = right;
                    break;
                case TOP:
                    y = top;
                    break;
                case CENTER_Y:
                    y = cy;
                    break;
                case BOTTOM:
                    y = bottom;
                    break;
                case GRID:
                    x = Math.round(x * 2) / 2.0;
                    y = Math.round(y * 2) / 2.0;
                    break;
            }
            if (x != q.getX() || y != q.getY()) moves.put(q, new Position(x, y));
        }
        return moves;
    }
}
