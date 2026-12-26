package com.crazerium.waymark.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraftforge.common.config.Configuration;

import org.junit.jupiter.api.Test;

class HudPlacementTest {

    @Test
    void existingCornerPreferenceKeepsOriginalMargins() {
        Configuration config = new Configuration();
        config.get("hud", "right", false)
            .set(true);
        HudPlacement right = HudPlacement.read(config);
        HudPlacement.Bounds box = right.bounds(600, 400, 196, 120);
        assertEquals(398, box.left);
        assertEquals(38, box.top);
        assertEquals(100, right.scale);
        assertTrue(right.right());
        HudPlacement.DEFAULT.write(config);
        HudPlacement left = HudPlacement.read(config);
        assertFalse(left.right());
        assertEquals(6, left.bounds(600, 400, 196, 120).left);
        assertEquals(6, left.bounds(600, 400, 196, 120).top);
    }

    @Test
    void draftOnlyChangesTheConfigOnSave() {
        Configuration config = new Configuration();
        HudPlacement saved = HudPlacement.read(config);
        HudPlacement draft = saved.scaled(135)
            .bounds(620, 340, 196, 82)
            .moveTo(154, 28);
        assertEquals(100, HudPlacement.read(config).scale);
        assertEquals(6, saved.bounds(620, 340, 196, 82).left);
        draft.write(config);
        HudPlacement restored = HudPlacement.read(config);
        HudPlacement.Bounds box = restored.bounds(620, 340, 196, 82);
        assertEquals(135, restored.scale);
        assertEquals(154, box.left);
        assertEquals(28, box.top);
        assertEquals(265, box.width);
        assertEquals(111, box.height);
    }

    @Test
    void draggingPastEdgesClampsAndBottomRightSurvivesResize() {
        HudPlacement.Bounds box = HudPlacement.DEFAULT.bounds(620, 340, 196, 82);
        HudPlacement.Bounds topLeft = box.moveTo(-300, -70)
            .bounds(620, 340, 196, 82);
        assertEquals(0, topLeft.left);
        assertEquals(0, topLeft.top);
        HudPlacement pinned = box.moveTo(1000, 400);
        for (int scale = 50; scale <= 200; scale += 5) {
            HudPlacement.Bounds resized = pinned.scaled(scale)
                .bounds(320, 240, 146, 94);
            assertEquals(320, resized.left + resized.width);
            assertEquals(240, resized.top + resized.height);
        }
    }

    @Test
    void centeredHudStaysCenteredAsContentChanges() {
        HudPlacement centered = HudPlacement.DEFAULT.bounds(600, 400, 196, 120)
            .moveTo(202, 140);
        for (int height : new int[] { 23, 55, 180 }) {
            HudPlacement.Bounds box = centered.scaled(125)
                .bounds(855, 481, 196, height);
            assertEquals(855, 2 * box.left + box.width, 1);
            assertEquals(481, 2 * box.top + box.height, 1);
        }
    }

    @Test
    void invalidSettingsAndRepeatedZoomStayInRange() {
        HudPlacement bad = new HudPlacement(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
        assertEquals(200, bad.scale);
        assertEquals(50, bad.scaled(-10).scale);
        HudPlacement.Bounds box = bad.bounds(640, 480, 196, 120);
        assertEquals(640, box.left + box.width);
        assertEquals(480, box.top + box.height);
        assertEquals(
            0,
            bad.bounds(392, 240, 196, 120)
                .moveTo(0, 0)
                .bounds(392, 240, 196, 120).top);
    }
}
