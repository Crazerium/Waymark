package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.LineStyle.Kind;
import com.crazerium.waymark.quest.QuestShape;

class DependencyPathTest {

    private final DependencyPath path = new DependencyPath();

    private void project(Kind kind, double x, double y, double tx, double ty) {
        assertTrue(path.set(x, y, tx, ty, QuestShape.SQUARE, 11, QuestShape.SQUARE, 11, 1, new LineStyle(kind, -1, 2)));
        assertEquals(tx, path.x[path.segments], 1e-6);
        assertEquals(ty, path.y[path.segments], 1e-6);
    }

    @Test
    void straightPathsMatchTheOriginalWidthAndRespectNodeOutlines() {
        project(Kind.STRAIGHT, 0, 0, 100, 0);
        assertEquals(1, path.segments);
        assertEquals(1, path.radius);
        assertEquals(11 + 78 * 0.58, path.tipX, 1e-6);
        assertEquals(0, path.tipY);
        assertEquals(0, path.pick(50, 0));
        assertTrue(Double.isInfinite(path.pick(50, 6)));
        assertTrue(
            path.set(
                0,
                0,
                100,
                0,
                QuestShape.CIRCLE,
                15,
                QuestShape.DIAMOND,
                5,
                1,
                new LineStyle(Kind.STRAIGHT, 0, 8)));
        assertEquals(15 + 80 * 0.58, path.tipX, 1e-6);
        assertEquals(36, path.pick(50, 6), 1e-6);
        assertFalse(path.set(5, 5, 5, 5, QuestShape.STAR, 5, QuestShape.STAR, 5, 1, LineStyle.DEFAULT));
    }

    @Test
    void curvePicksItsArcAndPointsInTravelDirection() {
        project(Kind.CURVED, 0, 0, 100, 0);
        assertTrue(path.segments > 2);
        assertTrue(path.length() > 100);
        assertTrue(path.pick(50, 24) < 1);
        assertTrue(Double.isInfinite(path.pick(50, 0)));
        assertTrue(path.arrow > 0 && path.ux(path.arrow) > 0);
        assertEquals(0, path.pick(path.tipX, path.tipY), 1e-8);
        project(Kind.CURVED, 50, 100, 50, 0);
        assertTrue(path.pick(74, 50) < 1);
        assertTrue(path.uy(path.arrow) < 0);
    }

    @Test
    void orthogonalTurnsAndArrowStayOnTheSegments() {
        project(Kind.ORTHOGONAL, 0, 0, 100, 60);
        assertEquals(3, path.segments);
        assertEquals(160, path.length());
        assertEquals(0, path.pick(50, 30));
        assertTrue(Double.isInfinite(path.pick(25, 15)));
        assertEquals(2, path.arrow);
        assertEquals(50, path.tipX);
        assertEquals(1, path.uy(path.arrow));
        project(Kind.ORTHOGONAL, 60, 100, 0, 0);
        assertEquals(0, path.pick(15, 50));
        assertEquals(-1, path.ux(path.arrow));
        project(Kind.ORTHOGONAL, 0, 0, 0, 30);
        assertEquals(1, path.segments);
        assertEquals(0, path.arrow);
    }

    @Test
    void dashedGapsAreSelectableAndOffscreenDashesAreSkipped() {
        project(Kind.DASHED, 0, 0, 28, 0);
        assertEquals(0, path.arrow);
        assertTrue(path.dashLength < path.dashPeriod);
        assertEquals(0, path.pick(14, 0));
        for (int sign : new int[] { 1, -1 }) {
            project(Kind.DASHED, -sign * 2000000, 10, sign * 2000000, 10);
            double first = path.firstDash(0, 0, 320, 180);
            double limit = path.dashLimit(0, 0, 320, 180);
            assertTrue(first > 1900000);
            assertTrue(limit - first >= 320 && limit - first < 360);
            assertEquals(0, path.pick(100, 10));
        }
    }
}
