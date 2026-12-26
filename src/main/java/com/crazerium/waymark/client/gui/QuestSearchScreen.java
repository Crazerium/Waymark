package com.crazerium.waymark.client.gui;

import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.util.Ids;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Search the book or choose a quest reference without changing the map. */
@SideOnly(Side.CLIENT)
final class QuestSearchScreen extends GuiScreen {

    private static final int ROW = 24;
    private final GuiScreen parent;
    private final boolean picking;
    private final BiConsumer<Quest, Boolean> onSelect;
    private final QuestSearch search = new QuestSearch();
    private List<Quest> results = Collections.emptyList();
    private GuiTextField query;
    private int x, y, w, h, rows, first, selected;

    QuestSearchScreen(GuiScreen parent, boolean picking, BiConsumer<Quest, Boolean> onSelect) {
        this.parent = parent;
        this.picking = picking;
        this.onSelect = onSelect;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        w = Math.min(390, width - 16);
        rows = Math.max(1, Math.min(11, (height - 82) / ROW));
        h = 66 + rows * ROW;
        x = (width - w) / 2;
        y = (height - h) / 2;
        String text = query == null ? "" : query.getText();
        query = new GuiTextField(fontRendererObj, x + 9, y + 23, w - 18, 14);
        query.setMaxStringLength(160);
        query.setText(text);
        query.setFocused(true);
        query.setCanLoseFocus(false);
        query.setSelectionPos(0);
        refresh();
        select(selected);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void updateScreen() {
        query.updateCursorCounter();
    }

    private void refresh() {
        List<Quest> next = search
            .find(ClientQuests.getBook(), ClientQuests.getProgress(), QuestBookScreen.isEditing(), query.getText());
        if (next == results) return;
        int keep = results.isEmpty() ? -1 : next.indexOf(results.get(selected));
        results = next;
        select(keep >= 0 ? keep : 0);
    }

    private void select(int index) {
        selected = Math.max(0, Math.min(index, results.size() - 1));
        first = Math.max(selected - rows + 1, Math.min(first, selected));
        first = Math.max(0, Math.min(first, results.size() - rows));
    }

    private int rowAt(int mx, int my) {
        if (!GuiUtil.inside(mx, my, x + 6, y + 43, w - 16, rows * ROW)) return -1;
        int index = first + (my - y - 43) / ROW;
        return index < results.size() ? index : -1;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        refresh();
        drawDefaultBackground();
        GuiUtil.frame(x, y, w, h, 0xF0101018, 0xFF8090B0);
        String title = I18n.format(picking ? "waymark.search.select" : "waymark.search.title");
        fontRendererObj.drawStringWithShadow(title, x + 8, y + 8, 0xFFFFFF);
        String count = I18n.format("waymark.search.count", results.size());
        fontRendererObj.drawString(count, x + w - 28 - fontRendererObj.getStringWidth(count), y + 8, 0xAABBDD);
        GuiUtil.button(fontRendererObj, x + w - 20, y + 5, 14, 14, "x", mx, my);
        query.drawTextBox();
        if (query.getText()
            .isEmpty()) {
            String hint = I18n.format("waymark.search.placeholder");
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, hint, w - 34), x + 17, y + 26, 0x808090);
        }
        if (results.isEmpty()) {
            drawCenteredString(
                fontRendererObj,
                I18n.format("waymark.search.empty"),
                width / 2,
                y + h / 2 + 6,
                0xAAAAAA);
        }
        int hovered = rowAt(mx, my);
        for (int i = first; i < Math.min(results.size(), first + rows); i++) {
            Quest quest = results.get(i);
            int ry = y + 43 + (i - first) * ROW;
            int bg = i == selected ? 0xFF354D70 : i == hovered ? 0xFF303848 : 0xFF1A1A24;
            GuiUtil.rect(x + 6, ry, w - 16, ROW - 1, bg);
            QuestState state = QuestState.of(quest);
            GuiUtil.rect(x + 6, ry, 2, ROW - 1, state == QuestState.HIDDEN ? 0xFF9050C0 : state.color);
            GuiUtil.item(quest.getIcon(), x + 11, ry + 3);
            String name = GuiUtil.colorCodes(QuestSearch.title(quest));
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, name, w - 46), x + 32, ry + 2, 0xFFFFFF);
            int available = w - 46;
            if (QuestBookScreen.isEditing()) {
                String id = Ids.format(quest.getId());
                available -= fontRendererObj.getStringWidth(id) + 6;
                fontRendererObj.drawString(id, x + 38 + available, ry + 13, 0x92A4C0);
            }
            String chapter = GuiUtil.colorCodes(
                quest.getChapter()
                    .getTitle());
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, chapter, available), x + 32, ry + 13, 0xAABBDD);
        }
        if (results.size() > rows) {
            int track = rows * ROW - 1;
            int thumb = Math.max(6, track * rows / results.size());
            int offset = (track - thumb) * first / (results.size() - rows);
            GuiUtil.rect(x + w - 7, y + 43, 2, track, 0xFF303848);
            GuiUtil.rect(x + w - 7, y + 43 + offset, 2, thumb, 0xFF8090B0);
        }
        String hint = I18n.format(picking ? "waymark.search.pick_hint" : "waymark.search.hint");
        fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, hint, w - 16), x + 8, y + h - 15, 0xAABBDD);
    }

    private void choose(int index, boolean details) {
        if (index < 0 || index >= results.size()) return;
        Quest quest = results.get(index);
        // A server edit or a progress update can invalidate a row between drawing and clicking.
        refresh();
        if (index >= results.size() || results.get(index) != quest) return;
        select(index);
        mc.displayGuiScreen(parent);
        onSelect.accept(quest, details);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (!GuiUtil.inside(mx, my, x, y, w, h) || GuiUtil.inside(mx, my, x + w - 20, y + 5, 14, 14)) {
            mc.displayGuiScreen(parent);
        } else if (button == 1 && GuiUtil.inside(mx, my, x + 9, y + 23, w - 18, 14)) {
            query.setText("");
            refresh();
            select(0);
        } else {
            query.mouseClicked(mx, my, button);
            if (button == 0 || (button == 1 && !picking)) choose(rowAt(mx, my), button == 1);
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || results.size() <= rows) return;
        first = Math.max(0, Math.min(first + (wheel > 0 ? -3 : 3), results.size() - rows));
        selected = Math.max(first, Math.min(selected, first + rows - 1));
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) choose(selected, isCtrlKeyDown());
        else if (key == Keyboard.KEY_UP) select(selected - 1);
        else if (key == Keyboard.KEY_DOWN) select(selected + 1);
        else if (key == Keyboard.KEY_PRIOR) select(selected - rows);
        else if (key == Keyboard.KEY_NEXT) select(selected + rows);
        else {
            String before = query.getText();
            query.textboxKeyTyped(c, key);
            if (!before.equals(query.getText())) {
                refresh();
                select(0);
            }
        }
    }
}
