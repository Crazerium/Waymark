package com.crazerium.waymark.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.client.gui.DecorationBounds.Handle;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.MapDecoration.Kind;

/** Exercises the map projection and drag preview without rendering or sending packets. */
class DecorationEditorTest {

    @Test
    void groupHeaderMovesItsContentsButTheBodyDoesNotBlockTheMap() {
        MapDecoration frame = MapDecoration.create(Kind.GROUP, 0, 0, "Test");
        DecorationBounds view = new DecorationBounds(frame, 210, 180, 28, 0, 0);
        assertEquals(Handle.MOVE, view.hit(240, 186));
        assertEquals(Handle.NW, view.hit(210, 180));
        assertEquals(Handle.SE, view.hit(350, 264));
        assertNull(view.hit(240, 210));
        assertTrue(view.carries(Handle.MOVE, false));
        assertFalse(view.carries(Handle.MOVE, true));
        assertFalse(view.carries(Handle.NW, false));
        MapDecoration moved = view.drag(Handle.MOVE, 29, -15, false);
        assertEquals(1, moved.x);
        assertEquals(-0.5, moved.y);
        assertEquals(0, frame.x);
        assertEquals(29.0 / 28, view.drag(Handle.MOVE, 29, 0, true).x);
        MapDecoration resized = view.drag(Handle.NW, 28, 0, false);
        assertEquals(1, resized.x);
        assertEquals(4, resized.w);
        assertEquals(1, view.drag(Handle.SE, -400, -400, false).w);
    }

    @Test
    void reverseArrowUsesSegmentAndBothEndpointsAtMapZoom() {
        MapDecoration arrow = MapDecoration.create(Kind.ARROW, 0, 0, "")
            .bounds(0, 0, -2, 1);
        DecorationBounds view = new DecorationBounds(arrow, 200, 160, 56, 0, 0);
        assertEquals(Handle.NW, view.hit(200, 160));
        assertEquals(Handle.MOVE, view.hit(144, 188));
        assertEquals(Handle.SE, view.hit(88, 216));
        assertNull(view.hit(88, 160));
        assertNull(view.hit(32, 244));
        MapDecoration moved = view.drag(Handle.NW, -56, 28, true);
        assertEquals(-1, moved.x);
        assertEquals(0.5, moved.y);
        assertEquals(-2, moved.x + moved.w);
        assertEquals(1, moved.y + moved.h);
    }

    @Test
    void imageCornerPreservesAspectAndTextResizesAboutItsOrigin() {
        MapDecoration logo = MapDecoration.create(Kind.IMAGE, 1, -2, "logo.png");
        DecorationBounds view = new DecorationBounds(logo, 30, 80, 28, 320, 160);
        assertEquals(58, view.x);
        assertEquals(24, view.y);
        assertEquals(84, view.w);
        assertEquals(42, view.h);
        assertEquals(Handle.SE, view.hit(142, 66));
        assertEquals(6, view.drag(Handle.SE, 84, 42, true).size);
        MapDecoration label = MapDecoration.create(Kind.TEXT, 1, 2, "Text");
        DecorationBounds text = new DecorationBounds(label, 0, 0, 56, 32, 9);
        MapDecoration bigger = text.drag(Handle.SE, 96, 27, true);
        assertEquals(3, bigger.size);
        assertEquals(label.x, bigger.x);
        assertEquals(label.y, bigger.y);
    }
}
