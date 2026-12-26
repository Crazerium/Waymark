package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.crazerium.waymark.client.ClientImages;
import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.ChapterImage;
import com.google.gson.JsonObject;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Edits a detached layer stack over the book's actual map. Saving commits the entire stack as one edit. */
@SideOnly(Side.CLIENT)
final class BackgroundScreen extends GuiScreen {

    private static final int LEFT = 122, TOP = 28;
    private final QuestBookScreen map;
    private final Chapter chapter;
    private final List<ChapterImage> original, layers;
    private int selected, viewW, viewH;
    private final DragPosition pointer = new DragPosition();
    private boolean pan, moving, resize;
    private String error;

    BackgroundScreen(QuestBookScreen map, Chapter chapter) {
        this.map = map;
        this.chapter = chapter;
        original = chapter.getBackgrounds();
        layers = new ArrayList<>(original);
        selected = layers.size() - 1;
    }

    @Override
    public void initGui() {
        viewW = width - LEFT - 8;
        viewH = height - TOP - 30;
        map.layoutCanvas(LEFT, TOP, LEFT + viewW, TOP + viewH);
        pan = moving = resize = false;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean stale() {
        return !QuestBookScreen.isEditing() || ClientQuests.getBook() != chapter.getBook()
            || chapter.getBook()
                .get(chapter.getId()) != chapter
            || chapter.getBackgrounds() != original;
    }

    /** A missing texture keeps a selectable placeholder in the editor and is invisible to players. */
    private static final class Box {

        final int x, y, w, h;
        final ClientImages.Image image;

        Box(QuestBookScreen map, ChapterImage layer) {
            image = ClientImages.get(layer.name);
            int pw = image == null ? 1 : image.width, ph = image == null ? 1 : image.height;
            w = Math.max(1, (int) Math.round(layer.width(pw, ph) * map.mapScale()));
            h = Math.max(1, (int) Math.round(layer.height(pw, ph) * map.mapScale()));
            x = (int) Math.round(map.mapX(layer.x) - w / 2.0);
            y = (int) Math.round(map.mapY(layer.y) - h / 2.0);
        }

        boolean handle(int mx, int my) {
            return (Math.abs(mx - x) <= 4 || Math.abs(mx - (x + w)) <= 4)
                && (Math.abs(my - y) <= 4 || Math.abs(my - (y + h)) <= 4);
        }

        void outline() {
            int color = 0xFF72DFF5;
            GuiUtil.rect(x, y, w, 1, color);
            GuiUtil.rect(x, y + h, w, 1, color);
            GuiUtil.rect(x, y, 1, h, color);
            GuiUtil.rect(x + w, y, 1, h, color);
            for (int cx : new int[] { x, x + w })
                for (int cy : new int[] { y, y + h }) GuiUtil.frame(cx - 3, cy - 3, 7, 7, 0xFF142739, color);
        }
    }

    static void drawLayers(QuestBookScreen map, List<ChapterImage> layers, int x, int y, int w, int h) {
        for (ChapterImage layer : layers) {
            double radius = layer.size * map.mapScale() / 2;
            double cx = map.mapX(layer.x), cy = map.mapY(layer.y);
            if (cx + radius < x || cy + radius < y || cx - radius > x + w || cy - radius > y + h) continue;
            Box box = new Box(map, layer);
            if (box.image != null) GuiUtil.picture(box.image.texture, box.x, box.y, box.w, box.h, layer.opacity / 100f);
        }
    }

    private ChapterImage active() {
        return layers.get(selected);
    }

    private void replace(double x, double y, double size, int opacity) {
        double clamped = Math.max(ChapterImage.MIN_SIZE, Math.min(ChapterImage.MAX_SIZE, size));
        layers.set(
            selected,
            new ChapterImage(
                active().name,
                Math.max(-100000, Math.min(100000, x)),
                Math.max(-100000, Math.min(100000, y)),
                clamped,
                Math.max(1, Math.min(100, opacity))));
    }

    ImagePickerScreen pickAt(double x, double y) {
        ImagePickerScreen picker = ImagePickerScreen.background(this, name -> {
            if (stale()) return;
            double size = Math.min(viewW, viewH) * 0.8 / map.mapScale();
            layers.add(
                new ChapterImage(
                    name,
                    Math.max(-100000, Math.min(100000, x)),
                    Math.max(-100000, Math.min(100000, y)),
                    Math.min(ChapterImage.MAX_SIZE, Math.max(1, size)),
                    60));
            selected = layers.size() - 1;
            // Opening the sidebar can cover the point that was clicked on a folded map.
            int cx = (int) Math.round(map.mapX(active().x)), cy = (int) Math.round(map.mapY(active().y));
            if (!GuiUtil.inside(cx, cy, LEFT, TOP, viewW, viewH))
                map.panBy(LEFT + viewW / 2 - cx, TOP + viewH / 2 - cy);
        });
        mc.displayGuiScreen(picker);
        return picker;
    }

    private ImagePickerScreen add() {
        return pickAt(map.worldX(LEFT + viewW / 2), map.worldY(TOP + viewH / 2));
    }

    private void fit() {
        ChapterImage layer = active();
        ClientImages.Image image = ClientImages.get(layer.name);
        if (image == null) return;
        double scale = Math.min((viewW - 12.0) / image.width, (viewH - 12.0) / image.height);
        replace(
            map.worldX(LEFT + viewW / 2),
            map.worldY(TOP + viewH / 2),
            scale * Math.max(image.width, image.height) / map.mapScale(),
            layer.opacity);
    }

    private void adjust(double factor, int opacityDelta) {
        ChapterImage layer = active();
        replace(layer.x, layer.y, layer.size * factor, layer.opacity + opacityDelta);
    }

    private void move(int dx, int dy) {
        ChapterImage layer = active();
        replace(layer.x + dx / map.mapScale(), layer.y + dy / map.mapScale(), layer.size, layer.opacity);
    }

    private void reorder(int delta) {
        int next = selected + delta;
        if (next < 0 || next >= layers.size()) return;
        Collections.swap(layers, selected, next);
        selected = next;
    }

    private void remove() {
        layers.remove(selected);
        selected = Math.min(selected, layers.size() - 1);
        moving = resize = false;
    }

    private void save() {
        if (stale()) return;
        JsonObject op = BookEdits.backgrounds(chapter, layers);
        if (!MessageEditRequest.fits(op)) {
            error = "waymark.edit.request_too_big";
            return;
        }
        if (!op.equals(BookEdits.backgrounds(chapter, original))) ClientQuests.sendEdit(op);
        mc.displayGuiScreen(map);
    }

    private void button(int x, int y, int w, String text, int mx, int my) {
        GuiUtil.button(fontRendererObj, x, y, w, 16, GuiUtil.trim(fontRendererObj, text, w - 4), mx, my);
    }

    private void stepper(int y, String text, int mx, int my) {
        button(14, y, 16, "-", mx, my);
        drawCenteredString(fontRendererObj, text, 63, y + 4, 0xFFFFFF);
        button(96, y, 16, "+", mx, my);
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawDefaultBackground();
        String title = I18n.format("waymark.background.title", GuiUtil.colorCodes(chapter.getTitle()));
        fontRendererObj.drawStringWithShadow(GuiUtil.trim(fontRendererObj, title, width - 172), 9, 12, 0xFFFFFF);
        button(width - 152, 8, 70, I18n.format("waymark.edit.save"), mx, my);
        button(width - 78, 8, 70, I18n.format("gui.cancel"), mx, my);
        if (stale()) {
            drawCenteredString(fontRendererObj, I18n.format("waymark.batch.stale"), width / 2, height / 2, 0xFF7777);
            return;
        }
        updateDrag(mx, my);
        map.drawCanvas(-1, -1, layers);
        GuiUtil.frame(8, TOP, 110, viewH, 0xFF101A29, 0xFF426079);
        button(14, 34, 98, "§b+ " + I18n.format("waymark.background.add"), mx, my);
        String hint = "waymark.background.empty";
        if (selected < 0) {
            button(14, 56, 98, I18n.format("waymark.images.paste"), mx, my);
        } else {
            ChapterImage layer = active();
            Box box = new Box(map, layer);
            GuiUtil.scissor(LEFT + 1, TOP + 1, viewW - 2, viewH - 2);
            box.outline();
            GuiUtil.endScissor();
            button(14, 56, 16, "<", mx, my);
            button(96, 56, 16, ">", mx, my);
            drawCenteredString(fontRendererObj, (selected + 1) + " / " + layers.size(), 63, 60, 0xBBD8F0);
            drawCenteredString(fontRendererObj, GuiUtil.trim(fontRendererObj, layer.name, 98), 63, 75, 0x88DAF0);
            fontRendererObj.drawString(I18n.format("waymark.background.size"), 14, 87, 0xAABBDD);
            stepper(97, Math.round(layer.size * 100) / 100.0 + "x", mx, my);
            fontRendererObj.drawString(I18n.format("waymark.background.opacity"), 14, 117, 0xAABBDD);
            stepper(127, layer.opacity + "%", mx, my);
            button(14, 147, 98, I18n.format("waymark.background.fit"), mx, my);
            button(14, 167, 48, I18n.format("waymark.background.lower"), mx, my);
            button(64, 167, 48, I18n.format("waymark.background.raise"), mx, my);
            button(14, 187, 98, "§c" + I18n.format("waymark.background.remove"), mx, my);
            if (box.image != null && height >= 274) {
                double scale = Math.min(98.0 / box.image.width, Math.min(98, height - 246.0) / box.image.height);
                double w = scale * box.image.width, h = scale * box.image.height;
                GuiUtil.picture(box.image.texture, 63 - w / 2, 210, w, h, 1);
            }
            hint = box.image != null ? "waymark.background.drag"
                : ClientImages.names()
                    .contains(layer.name) ? "waymark.background.loading" : "waymark.background.missing";
        }
        fontRendererObj.drawString(
            GuiUtil.trim(fontRendererObj, I18n.format(error == null ? hint : error), width - 16),
            8,
            height - 26,
            error == null ? 0xCCDEF2 : 0xFF7777);
        fontRendererObj.drawString(
            GuiUtil.trim(fontRendererObj, I18n.format("waymark.background.pan"), width - 16),
            8,
            height - 14,
            0x9EBDD7);
    }

    private static boolean hit(int mx, int my, int x, int y, int w) {
        return GuiUtil.inside(mx, my, x, y, w, 16);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button == 0 && hit(mx, my, width - 78, 8, 70)) {
            mc.displayGuiScreen(map);
            return;
        }
        if (stale() || moving || resize || pan) return;
        error = null;
        if (GuiUtil.inside(mx, my, LEFT, TOP, viewW, viewH)) {
            pointer.begin(mx, my);
            if (button == 0) {
                if (selected >= 0 && new Box(map, active()).handle(mx, my)) {
                    resize = true;
                    return;
                }
                if (selected >= 0 && isCtrlKeyDown()) {
                    moving = true;
                    return;
                }
                for (int i = layers.size() - 1; i >= 0; i--) {
                    Box box = new Box(map, layers.get(i));
                    if (GuiUtil.inside(mx, my, box.x, box.y, box.w, box.h)) {
                        selected = i;
                        moving = true;
                        return;
                    }
                }
            }
            pan = true;
            return;
        }
        if (button != 0) return;
        if (hit(mx, my, width - 152, 8, 70)) save();
        else if (hit(mx, my, 14, 34, 98)) add();
        else if (selected < 0 && hit(mx, my, 14, 56, 98)) add().pasteClipboard();
        else if (selected >= 0) {
            if (hit(mx, my, 14, 56, 16)) selected = Math.floorMod(selected - 1, layers.size());
            else if (hit(mx, my, 96, 56, 16)) selected = (selected + 1) % layers.size();
            else if (hit(mx, my, 14, 97, 16)) adjust(1 / 1.1, 0);
            else if (hit(mx, my, 96, 97, 16)) adjust(1.1, 0);
            else if (hit(mx, my, 14, 127, 16)) adjust(1, -5);
            else if (hit(mx, my, 96, 127, 16)) adjust(1, 5);
            else if (hit(mx, my, 14, 147, 98)) fit();
            else if (hit(mx, my, 14, 167, 48)) reorder(-1);
            else if (hit(mx, my, 64, 167, 48)) reorder(1);
            else if (hit(mx, my, 14, 187, 98)) remove();
        }
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long elapsed) {
        if (!stale()) updateDrag(mx, my);
    }

    private void updateDrag(int mx, int my) {
        if ((!pan && !moving && !resize) || !pointer.update(mx, my)) return;
        if (pan) map.panBy(pointer.dx, pointer.dy);
        else if (moving || resize) {
            ChapterImage layer = active();
            if (moving) move(pointer.dx, pointer.dy);
            else replace(
                layer.x,
                layer.y,
                2 * Math.max(Math.abs(map.worldX(mx) - layer.x), Math.abs(map.worldY(my) - layer.y)),
                layer.opacity);
        }
    }

    @Override
    protected void mouseMovedOrUp(int mx, int my, int button) {
        if (!stale()) updateDrag(mx, my);
        pan = moving = resize = false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || stale() || moving || resize || pan) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (!GuiUtil.inside(mx, my, LEFT, TOP, viewW, viewH)) return;
        if (selected < 0 || isCtrlKeyDown()) map.zoomAt(mx, my, wheel > 0 ? 1.2 : 1 / 1.2);
        else if (isShiftKeyDown()) adjust(1, wheel > 0 ? 5 : -5);
        else adjust(wheel > 0 ? 1.1 : 1 / 1.1, 0);
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(map);
        else if (!stale() && !moving && !resize && !pan && !Keyboard.isRepeatEvent()) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER
                || isCtrlKeyDown() && key == Keyboard.KEY_S) save();
            else if (isCtrlKeyDown() && key == Keyboard.KEY_V) add().pasteClipboard();
            else if (key == Keyboard.KEY_INSERT) add();
            else if (selected >= 0 && key == Keyboard.KEY_DELETE) remove();
            else if (selected >= 0 && key == Keyboard.KEY_TAB) selected = (selected + 1) % layers.size();
            else if (selected >= 0 && key == Keyboard.KEY_LEFT) move(-1, 0);
            else if (selected >= 0 && key == Keyboard.KEY_RIGHT) move(1, 0);
            else if (selected >= 0 && key == Keyboard.KEY_UP) move(0, -1);
            else if (selected >= 0 && key == Keyboard.KEY_DOWN) move(0, 1);
        }
    }
}
