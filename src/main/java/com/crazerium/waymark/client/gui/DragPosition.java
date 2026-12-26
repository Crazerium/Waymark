package com.crazerium.waymark.client.gui;

/** Shared cursor for input events, rendered frames and the final button release, in scaled GUI coordinates. */
final class DragPosition {

    int startX, startY, x, y;
    int dx, dy;
    boolean moved;

    void begin(int mx, int my) {
        startX = x = mx;
        startY = y = my;
        dx = dy = 0;
        moved = false;
    }

    boolean update(int mx, int my) {
        dx = mx - x;
        dy = my - y;
        x = mx;
        y = my;
        if (Math.abs(x - startX) + Math.abs(y - startY) > 3) moved = true;
        return dx != 0 || dy != 0;
    }
}
