package com.crazerium.waymark.client.gui;

import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.crazerium.waymark.client.compat.NeiCatalog;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The quest book is not a container. Its own panel only offers copies of NEI items as quest templates. */
@SideOnly(Side.CLIENT)
final class QuestItemPanel {

    private static final int SLOT = 18;
    private final NeiCatalog catalog = new NeiCatalog();
    private GuiTextField search;
    private int x, y, w, h, cols, rows, page;
    private List<ItemStack> results = Collections.emptyList();
    private ItemStack[] slots;

    int layout(FontRenderer font, int right, int top, int height) {
        cols = Math.max(4, Math.min(9, right / (4 * SLOT)));
        rows = Math.max(1, (height - 56) / SLOT);
        w = cols * SLOT + 8;
        h = height;
        x = right - w;
        y = top;
        String text = search == null ? catalog.initialQuery() : search.getText();
        search = new GuiTextField(font, x + 5, y + 5, w - 10, 14);
        search.setMaxStringLength(160);
        search.setText(text);
        slots = null;
        return x - 4;
    }

    void focus() {
        search.setFocused(true);
        search.setCursorPositionEnd();
        search.setSelectionPos(0);
        Keyboard.enableRepeatEvents(true);
    }

    void blur() {
        // The book clears focus before layout, including the first time the catalog opens.
        if (search != null && search.isFocused()) {
            search.setFocused(false);
            Keyboard.enableRepeatEvents(false);
        }
    }

    void tick() {
        search.updateCursorCounter();
    }

    boolean keyTyped(char c, int key) {
        if (!search.isFocused()) return false;
        if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) blur();
        else if (key == Keyboard.KEY_PRIOR || key == Keyboard.KEY_NEXT) turn(key == Keyboard.KEY_PRIOR ? -1 : 1);
        else if (search.textboxKeyTyped(c, key)) slots = null;
        return true;
    }

    boolean contains(int mx, int my) {
        return GuiUtil.inside(mx, my, x, y, w, h);
    }

    private int pages() {
        return Math.max(1, (results.size() + cols * rows - 1) / (cols * rows));
    }

    void turn(int by) {
        page = Math.floorMod(page + by, pages());
        slots = null;
    }

    private void refresh() {
        List<ItemStack> next = catalog.find(
            search.getText()
                .trim());
        if (next != results) {
            results = next;
            page = 0;
            slots = null;
        }
        if (slots != null) return;
        page = Math.min(page, pages() - 1);
        int first = page * cols * rows;
        slots = new ItemStack[Math.min(cols * rows, results.size() - first)];
        for (int i = 0; i < slots.length; i++) slots[i] = results.get(first + i)
            .copy();
    }

    ItemStack itemAt(int mx, int my) {
        if (slots == null || !GuiUtil.inside(mx, my, x + 4, y + 23, cols * SLOT, rows * SLOT)) return null;
        int slot = (my - y - 23) / SLOT * cols + (mx - x - 4) / SLOT;
        return slot < slots.length ? slots[slot] : null;
    }

    /** Returns the stack to drag or use at the end of a new connection. */
    ItemStack click(int mx, int my, int button) {
        if (GuiUtil.inside(mx, my, x + 5, y + 5, w - 10, 14)) {
            if (button == 1) {
                search.setText("");
                slots = null;
                focus();
            } else if (button == 0) {
                search.mouseClicked(mx, my, button);
                Keyboard.enableRepeatEvents(true);
            }
            return null;
        }
        blur();
        if (button != 0) return null;
        if (GuiUtil.inside(mx, my, x + 4, y + h - 18, 14, 14)) turn(-1);
        else if (GuiUtil.inside(mx, my, x + w - 18, y + h - 18, 14, 14)) turn(1);
        else return itemAt(mx, my);
        return null;
    }

    void draw(QuestBookScreen map, int mx, int my, boolean linking) {
        refresh();
        FontRenderer font = map.font();
        GuiUtil.frame(x, y, w, h, 0xF0101520, linking ? 0xFFFFCC66 : 0xFF536886);
        search.drawTextBox();
        if (search.getText()
            .isEmpty())
            font.drawString(GuiUtil.trim(font, I18n.format("waymark.nei.search"), w - 22), x + 11, y + 8, 0x8899AA);
        ItemStack hovered = itemAt(mx, my);
        for (int i = 0; i < slots.length; i++) {
            int sx = x + 4 + i % cols * SLOT, sy = y + 23 + i / cols * SLOT;
            GuiUtil.rect(sx, sy, SLOT - 1, SLOT - 1, hovered == slots[i] ? 0xFF436686 : 0xFF202B3C);
            GuiUtil.item(slots[i], sx + 1, sy + 1);
        }
        if (hovered != null) {
            map.setHoveredStack(hovered);
            map.showItemTooltip(hovered, mx, my);
        }
        if (slots.length == 0) {
            int ty = y + 29;
            for (Object line : font.listFormattedStringToWidth(I18n.format(catalog.status()), w - 10)) {
                font.drawString((String) line, x + 5, ty, 0xADBBD0);
                ty += 10;
            }
        }
        String hint = I18n.format(linking ? "waymark.nei.pick" : "waymark.nei.drag");
        font.drawString(GuiUtil.trim(font, hint, w - 8), x + 4, y + h - 30, linking ? 0xFFCC66 : 0x9CC8E8);
        int bottom = y + h - 18;
        GuiUtil.button(font, x + 4, bottom, 14, 14, "<", mx, my);
        GuiUtil.button(font, x + w - 18, bottom, 14, 14, ">", mx, my);
        String label = GuiUtil.trim(font, (page + 1) + "/" + pages(), w - 38);
        font.drawString(label, x + (w - font.getStringWidth(label)) / 2, bottom + 3, 0xDDEEFF);
    }
}
