package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderGameOverlayEvent;

import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.ClientSettings;
import com.crazerium.waymark.client.ClientSettings.HudOption;
import com.crazerium.waymark.client.HudPlacement;
import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.client.QuestTracker;
import com.crazerium.waymark.client.gui.HudLayout.Row;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.task.CraftTask;
import com.crazerium.waymark.quest.task.FluidTask;
import com.crazerium.waymark.quest.task.ItemTask;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read-only overlay. The server owns progress, and ME stock is always a separate observation. */
@SideOnly(Side.CLIENT)
public final class QuestHud {

    private static final long PAGE_MS = 6000;
    private static View view;

    public static void clear() {
        view = null;
    }

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null
            || mc.currentScreen != null
            || mc.gameSettings.hideGUI
            || mc.gameSettings.showDebugInfo) return;
        List<Quest> quests = QuestTracker.quests();
        TeamProgress team = ClientQuests.getProgress();
        if (quests.isEmpty() || team == null || !HudOption.VISIBLE.enabled()) {
            clear();
            return;
        }
        draw(
            event.resolution.getScaledWidth(),
            event.resolution.getScaledHeight(),
            ClientSettings.hudPlacement(),
            quests,
            team);
    }

    /** Preview and gameplay share the same layout, page rotation and rendering transform. */
    static HudPlacement.Bounds draw(int width, int height, HudPlacement placement, List<Quest> quests,
        TeamProgress team) {
        Minecraft mc = Minecraft.getMinecraft();
        int w = HudLayout.width(width), h = HudLayout.pageHeight(height, placement.scale);
        if (w < 110 || height < 1) return null;
        View current = view;
        if (current == null || current.quests != quests
            || current.width != w
            || current.height != h
            || !current.language.equals(mc.gameSettings.language)) {
            long start = current != null && current.quests.equals(quests) ? current.start : Minecraft.getSystemTime();
            current = new View(quests, team, w, h, mc.gameSettings.language, start);
            view = current;
        }
        HudPlacement.Bounds bounds = placement.bounds(width, height, w, current.contentHeight);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_LIGHTING_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glTranslated(bounds.left, bounds.top, 0);
            GL11.glScaled(placement.scale / 100.0, placement.scale / 100.0, 1);
            current.draw(mc.fontRenderer, team);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
        return bounds;
    }

    /** Keep item lookups, translations and text measurements off the per-frame path. */
    private static final class View {

        final List<Quest> quests;
        final int width, height, contentHeight;
        final String language;
        final long start;
        final List<List<Row>> pages;
        final List<Line> lines = new ArrayList<>();
        Map<Long, Long> stock;
        int page = -1;

        View(List<Quest> quests, TeamProgress team, int width, int height, String language, long start) {
            this.quests = quests;
            this.width = width;
            this.height = height;
            this.language = language;
            this.start = start;
            pages = HudLayout.pages(quests, team, height, HudOption.COMPACT.enabled());
            contentHeight = HudLayout.contentHeight(pages);
        }

        void draw(FontRenderer font, TeamProgress team) {
            int next = (int) ((Minecraft.getSystemTime() - start) / PAGE_MS % pages.size());
            Map<Long, Long> amounts = QuestTracker.stock();
            if (page != next || stock != amounts) {
                page = next;
                stock = amounts;
                lines.clear();
                for (Row row : pages.get(page)) lines.add(new Line(font, row, team, stock, width));
            }
            int y = 0;
            for (Line line : lines) {
                line.draw(font, 0, y, width);
                y += line.row.height;
            }
            if (pages.size() > 1) {
                String index = (page + 1) + " / " + pages.size();
                font.drawStringWithShadow(index, width - font.getStringWidth(index), y + 2, 0xC5DBED);
            }
        }
    }

    private static final class Line {

        final Row row;
        final ItemStack icon;
        final String name, value, stockInfo;
        final int color, valueX, filled;

        Line(FontRenderer font, Row row, TeamProgress team, Map<Long, Long> stock, int width) {
            this.row = row;
            Task task = row.task;
            String title;
            if (task == null) {
                QuestState state = QuestState.of(row.quest, team);
                double fraction = QuestState.fraction(row.quest, team);
                color = state == QuestState.LOCKED ? 0xFFA8B9CC : state.color;
                value = state == QuestState.LOCKED ? I18n.format("waymark.gui.locked")
                    : state == QuestState.CLAIMABLE ? I18n.format("waymark.gui.claim") : (int) (100 * fraction) + "%";
                title = QuestSearch.title(row.quest);
                icon = row.quest.getIcon();
                stockInfo = null;
                filled = (int) ((width - 2) * fraction);
            } else {
                long max = task.getMaxProgress(), done = Math.min(team.getProgress(task), max);
                String unit = task instanceof FluidTask ? " mB" : "";
                String current = HudLayout.amount(done), goal = HudLayout.amount(max);
                // Compact counts can coincide before completion. Show the remaining amount in that case.
                value = done < max && current.equals(goal)
                    ? I18n.format("waymark.hud.remaining", HudLayout.amount(max - done) + unit)
                    : current + "/" + goal + unit;
                title = (task.isOptional() ? "§7* §r" : "") + QuestSearch.name(() -> taskName(task));
                color = done >= max ? 0xFF66E0AD : 0xFF9BCBFF;
                icon = task.getIcon();
                filled = (int) ((width - 26) * ((double) done / max));
                if (row.stock) {
                    Long count = stock.get(task.getId());
                    String amount = count == null ? "—" : HudLayout.amount(count) + unit;
                    String key = task.hasSubmitButton() ? "waymark.hud.submit" : "waymark.hud.detect";
                    stockInfo = GuiUtil.trim(font, I18n.format(key, amount), width - 26);
                } else stockInfo = null;
            }
            valueX = width - 5 - font.getStringWidth(value);
            name = GuiUtil.trim(font, GuiUtil.colorCodes(title), valueX - 28);
        }

        void draw(FontRenderer font, int x, int y, int w) {
            boolean header = row.task == null;
            boolean light = HudOption.TRANSLUCENT.enabled();
            if (header) y += 3;
            int h = header ? 20 : row.height;
            int bg = header ? (light ? 0x8A20344A : 0xE520344A) : (light ? 0x6709121F : 0xD3101A29);
            GuiUtil.rect(x, y, w, h, bg);
            GuiUtil.rect(x, y, 2, h, header ? color : 0x885E7992);
            if (header) {
                GuiUtil.item(icon, x + 4, y + 2);
                if (icon == null) {
                    MapArt.begin();
                    MapArt.star(x + 12, y + 10, true);
                    MapArt.end();
                }
                GuiUtil.rect(x + 2, y + h - 1, filled, 1, color);
            } else {
                if (icon != null) {
                    GL11.glPushMatrix();
                    GL11.glTranslated(x + 7, y + 2, 0);
                    GL11.glScaled(0.6875, 0.6875, 1);
                    GuiUtil.item(icon, 0, 0);
                    GL11.glPopMatrix();
                } else GuiUtil.rect(x + 10, y + 6, 4, 4, color);
                if (stockInfo != null) font.drawStringWithShadow(stockInfo, x + 21, y + 13, 0x74DED7);
                GuiUtil.rect(x + 21, y + h - 3, w - 26, 1, 0x99546F8B);
                GuiUtil.rect(x + 21, y + h - 3, filled, 1, color);
            }
            int top = y + (header ? 6 : 3);
            font.drawStringWithShadow(name, x + 22, top, header ? 0xFFFFFF : 0xD2DEED);
            font.drawStringWithShadow(value, x + valueX, top, color);
        }
    }

    private static String taskName(Task task) {
        if (!task.getCustomTitle()
            .isEmpty()) return task.getCustomTitle();
        if (task instanceof ItemTask) return ((ItemTask) task).getFilter()
            .getName();
        if (task instanceof FluidTask) return ((FluidTask) task).getFluidName();
        if (task instanceof CraftTask) return I18n.format(
            "waymark.task.craft",
            ((CraftTask) task).getFilter()
                .getName());
        return task.getTitle();
    }
}
