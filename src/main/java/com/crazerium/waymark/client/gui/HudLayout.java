package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.List;

import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;

/** Keep a quest together if it fits. On longer quests repeat the header on each continuation page. */
final class HudLayout {

    static final int HEADER = 23;
    static final int TASK = 16;
    static final int STOCK = 10;
    static final int FOOTER = 12;
    static final int TOOLBAR = 40;

    static final class Row {

        final Quest quest;
        final Task task;
        final boolean stock;
        final int height;

        Row(Quest quest, Task task, boolean stock) {
            this.quest = quest;
            this.task = task;
            this.stock = stock;
            height = task == null ? HEADER : TASK + (stock ? STOCK : 0);
        }
    }

    private HudLayout() {}

    static int width(int screenWidth) {
        return Math.min(196, screenWidth / 2 - 14);
    }

    /** Reserve space for the page indicator and for controls on either side of a centered preview. */
    static int pageHeight(int screenHeight, int scale) {
        int available = Math.min(screenHeight * 70 / scale, (screenHeight - 2 * TOOLBAR) * 100 / scale - FOOTER);
        return Math.max(HEADER + TASK + STOCK, available);
    }

    /** A single footprint prevents the HUD from jumping when a shorter page comes into view. */
    static int contentHeight(List<List<Row>> pages) {
        int height = 0;
        for (List<Row> page : pages) {
            int used = 0;
            for (Row row : page) used += row.height;
            height = Math.max(height, used);
        }
        return pages.size() > 1 ? height + FOOTER : height;
    }

    static List<List<Row>> pages(List<Quest> quests, TeamProgress team, int height, boolean compact) {
        List<List<Row>> pages = new ArrayList<>();
        List<Row> page = new ArrayList<>();
        int used = 0;
        boolean linked = team.hasMeLink();
        for (Quest quest : quests) {
            Row header = new Row(quest, null, false);
            List<Row> tasks = new ArrayList<>();
            int total = HEADER;
            if (!compact && !team.isCompleted(quest)) {
                boolean canCount = linked && team.isUnlocked(quest);
                for (Task task : quest.getTasks()) {
                    boolean stock = canCount && !team.isComplete(task)
                        && (task instanceof ItemTask || task instanceof FluidTask);
                    Row row = new Row(quest, task, stock);
                    tasks.add(row);
                    total += row.height;
                }
            }
            int needed = total <= height || tasks.isEmpty() ? total : HEADER + tasks.get(0).height;
            if (!page.isEmpty() && used + needed > height) {
                pages.add(page);
                page = new ArrayList<>();
                used = 0;
            }
            page.add(header);
            used += HEADER;
            for (Row row : tasks) {
                if (used + row.height > height && page.get(page.size() - 1) != header) {
                    pages.add(page);
                    page = new ArrayList<>();
                    page.add(header);
                    used = HEADER;
                }
                page.add(row);
                used += row.height;
            }
        }
        if (!page.isEmpty()) pages.add(page);
        return pages;
    }

    /** Truncate instead of rounding up to the target, including counts above Integer.MAX_VALUE. */
    static String amount(long value) {
        if (value < 10000) return Long.toString(value);
        int unit = 0;
        while (value >= 1000000) {
            value /= 1000;
            unit++;
        }
        long decimal = value / 100 % 10;
        return (value / 1000) + (decimal == 0 ? "" : "." + decimal) + "kMGTPE".charAt(unit);
    }
}
