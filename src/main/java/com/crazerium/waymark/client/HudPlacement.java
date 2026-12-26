package com.crazerium.waymark.client;

import net.minecraftforge.common.config.Configuration;

/** Personal HUD position in fractions of the free space, independent of resolution and Minecraft GUI scale. */
public final class HudPlacement {

    public static final int MIN_SCALE = 50;
    public static final int MAX_SCALE = 200;
    public static final int STEP = 5;
    private static final int RANGE = 10000;
    public static final HudPlacement DEFAULT = new HudPlacement(0, -1, 100);

    public final int x, y, scale;

    /** A negative Y keeps the original top corner margins until the first drag. */
    public HudPlacement(int x, int y, int scale) {
        this.x = Math.max(0, Math.min(RANGE, x));
        this.y = Math.max(-1, Math.min(RANGE, y));
        this.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
    }

    public static HudPlacement corner(boolean right, int scale) {
        return new HudPlacement(right ? RANGE : 0, -1, scale);
    }

    static HudPlacement read(Configuration config) {
        // Existing installations only have a left/right preference.
        int fallbackX = config.get("hud", "right", false)
            .getBoolean() ? RANGE : 0;
        return new HudPlacement(
            config.get("hud", "x", fallbackX)
                .getInt(fallbackX),
            config.get("hud", "y", DEFAULT.y)
                .getInt(DEFAULT.y),
            config.get("hud", "scale", DEFAULT.scale)
                .getInt(DEFAULT.scale));
    }

    void write(Configuration config) {
        config.get("hud", "right", false)
            .set(right());
        config.get("hud", "x", DEFAULT.x)
            .set(x);
        config.get("hud", "y", DEFAULT.y)
            .set(y);
        config.get("hud", "scale", DEFAULT.scale)
            .set(scale);
    }

    public boolean right() {
        return x >= RANGE / 2;
    }

    public HudPlacement scaled(int percent) {
        return new HudPlacement(x, y, percent);
    }

    public Bounds bounds(int screenWidth, int screenHeight, int width, int height) {
        return new Bounds(screenWidth, screenHeight, width, height);
    }

    /** Both the renderer and the mouse use these scaled GUI coordinates. */
    public final class Bounds {

        public final int left, top, width, height;
        private final int freeX, freeY;

        private Bounds(int screenWidth, int screenHeight, int w, int h) {
            width = (w * scale + 99) / 100;
            height = (h * scale + 99) / 100;
            freeX = Math.max(0, screenWidth - width);
            freeY = Math.max(0, screenHeight - height);
            if (y < 0) {
                int margin = Math.min(6, freeX);
                left = right() ? freeX - margin : margin;
                top = Math.min(right() ? 38 : 6, freeY);
            } else {
                left = Math.round(freeX * x / (float) RANGE);
                top = Math.round(freeY * y / (float) RANGE);
            }
        }

        public HudPlacement moveTo(int left, int top) {
            int nextX = freeX == 0 ? x : Math.round(left * RANGE / (float) freeX);
            int nextY = freeY == 0 ? 0 : Math.round(top * RANGE / (float) freeY);
            return new HudPlacement(nextX, Math.max(0, nextY), scale);
        }
    }
}
