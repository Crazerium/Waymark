package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class QuestBookPanTest {

    private final DragPosition drag = new DragPosition();
    private double x = 25.2, y = -0.21;

    private void sample(int mx, int my) {
        if (drag.update(mx, my)) {
            x += drag.dx;
            y += drag.dy;
        }
    }

    @Test
    void followsEveryFrameWithoutDoubleCountingQueuedEvents() {
        drag.begin(410, 320);
        for (int i = 1; i <= 8; i++) {
            sample(410 + i, 320 - i);
            assertEquals(25.2 + i, x, 1e-8);
            assertEquals(-0.21 - i, y, 1e-8);
        }
        sample(416, 314);
        sample(418, 312);
        assertFalse(drag.update(418, 312));
        assertEquals(33.2, x, 1e-8);
        assertEquals(-8.21, y, 1e-8);
    }

    @Test
    void releaseIncludesLastDeltaAndDoesNotTurnADragBackIntoAClick() {
        drag.begin(410, 320);
        sample(412, 319);
        assertFalse(drag.moved);
        sample(430, 328);
        sample(410, 320);
        assertTrue(drag.moved);
        assertEquals(25.2, x, 1e-8);
        assertEquals(-0.21, y, 1e-8);
        drag.begin(27, 38);
        assertFalse(drag.moved);
        sample(36, 25);
        assertTrue(drag.moved);
        assertEquals(34.2, x, 1e-8);
        assertEquals(-13.21, y, 1e-8);
    }
}
