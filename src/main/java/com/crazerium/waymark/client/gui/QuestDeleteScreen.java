package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.google.gson.JsonObject;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The confirmation and the request refer to the same selection, even if a server edit arrives while open. */
@SideOnly(Side.CLIENT)
final class QuestDeleteScreen extends GuiScreen {

    private final QuestBookScreen parent;
    private final QuestBook book;
    private final int version, count;
    private final JsonObject request;
    private final boolean fits;
    private final List<String> names = new ArrayList<>();
    private int x, y, w, h;

    QuestDeleteScreen(QuestBookScreen parent, Collection<Quest> selection) {
        this.parent = parent;
        book = selection.iterator()
            .next()
            .getBook();
        version = book.getVersion();
        count = selection.size();
        request = BookEdits.deleteQuests(selection);
        fits = MessageEditRequest.fits(request);
        for (Quest q : selection) {
            if (names.size() == 3) break;
            names.add(GuiUtil.colorCodes(QuestSearch.title(q)));
        }
        if (count > names.size()) names.add(I18n.format("waymark.delete.more", count - names.size()));
    }

    @Override
    public void initGui() {
        w = Math.min(340, width - 16);
        h = 88 + names.size() * 12;
        x = (width - w) / 2;
        y = (height - h) / 2;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private String error() {
        if (!QuestBookScreen.isEditing() || book != ClientQuests.getBook() || version != book.getVersion())
            return "waymark.batch.stale";
        return fits ? null : "waymark.delete.too_many";
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        if (width == parent.width && height == parent.height) parent.drawScreen(-1, -1, partialTicks);
        else drawDefaultBackground();
        GuiUtil.rect(0, 0, width, height, 0x80000000);
        GuiUtil.frame(x, y, w, h, 0xFF171721, 0xFFCC6666);
        String title = count == 1 ? I18n.format("waymark.delete.single") : I18n.format("waymark.delete.title", count);
        fontRendererObj.drawStringWithShadow(title, x + 10, y + 9, 0xFF8888);
        for (int i = 0; i < names.size(); i++) {
            fontRendererObj
                .drawString(GuiUtil.trim(fontRendererObj, names.get(i), w - 24), x + 12, y + 26 + i * 12, 0xDDDDDD);
        }
        String error = error();
        String warning = I18n.format(error == null ? "waymark.delete.warning" : error);
        fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, warning, w - 20), x + 10, y + h - 54, 0xFFCC88);
        if (error == null) fontRendererObj.drawString(I18n.format("waymark.delete.undo"), x + 10, y + h - 42, 0xAABBDD);
        String label = (error == null ? "§c" : "§8") + I18n.format("waymark.delete.confirm");
        GuiUtil.button(fontRendererObj, x + w - 184, y + h - 25, 100, 16, label, error == null ? mx : -1, my);
        GuiUtil.button(fontRendererObj, x + w - 80, y + h - 25, 70, 16, I18n.format("gui.cancel"), mx, my);
    }

    private void confirm() {
        if (mc.currentScreen != this || error() != null) return;
        ClientQuests.sendEdit(request);
        mc.displayGuiScreen(parent);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button != 0) return;
        if (GuiUtil.inside(mx, my, x + w - 184, y + h - 25, 100, 16)) confirm();
        else if (GuiUtil.inside(mx, my, x + w - 80, y + h - 25, 70, 16) || !GuiUtil.inside(mx, my, x, y, w, h))
            mc.displayGuiScreen(parent);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
        else if (!Keyboard.isRepeatEvent() && (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER))
            confirm();
    }
}
