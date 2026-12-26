package com.crazerium.waymark.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

import com.crazerium.waymark.quest.task.MetricTask;
import com.google.gson.JsonObject;

class MetricTaskTest {

    private static MetricTask task(boolean peak, long count) {
        MetricTask task = new MetricTask(null, 19);
        JsonObject json = new JsonObject();
        json.addProperty("metric", "test:output");
        json.addProperty("count", count);
        json.addProperty("peak", peak);
        task.readJson(json);
        return task;
    }

    @Test
    void countsOnlyServerWorkAndSaturates() {
        MetricTask task = task(false, 20);
        assertFalse(task.hasSubmitButton());
        assertFalse(task.isAutoDetected());
        assertEquals(7, task.advance(7, -1));
        assertEquals(15, task.advance(7, 8));
        assertEquals(20, task.advance(15, Long.MAX_VALUE));
    }

    @Test
    void peakDoesNotAddConsecutiveReadings() {
        MetricTask task = task(true, 4000000000L);
        JsonObject stored = new JsonObject();
        task.writeJson(stored);
        MetricTask restored = task(false, 1);
        restored.readJson(stored);
        assertEquals("test:output", restored.metric());
        assertEquals(4000000000L, restored.getMaxProgress());
        assertEquals(11, restored.advance(11, 6));
        assertEquals(14, restored.advance(11, 14));
        assertEquals(4000000000L, restored.advance(11, Long.MAX_VALUE));
    }
}
