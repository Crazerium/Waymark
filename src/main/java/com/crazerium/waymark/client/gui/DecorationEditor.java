package com.crazerium.waymark.client.gui;

import static com.crazerium.waymark.client.gui.DecorationBounds.clamp;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.gui.DecorationBounds.Handle;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.MapDecoration.Kind;
import com.crazerium.waymark.quest.Quest;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Direct map manipulation. Only the final mouse release or menu choice sends an edit. */
@SideOnly(Side.CLIENT)
final class DecorationEditor {

    private final QuestBookScreen map;
    private DecorationView start;
    private Handle handle;
    private MapDecoration preview;
    private boolean carry;
    private MapDecoration copied;

    DecorationEditor(QuestBookScreen map) {
        this.map = map;
    }

    private boolean valid(Chapter chapter) {
        return QuestBookScreen.isEditing() && chapter.getBook() == ClientQuests.getBook()
            && chapter.getBook()
                .get(chapter.getId()) == chapter;
    }

    private void save(Chapter chapter, MapDecoration old, MapDecoration next, boolean carry) {
        if (!valid(chapter) || old == next) return;
        if (old != null && next != null
            && old.toJson()
                .equals(next.toJson()))
            return;
        List<MapDecoration> items = chapter.getDecorations();
        int index = old == null ? items.size() : items.indexOf(old);
        if (index >= 0) ClientQuests.sendEdit(BookEdits.decoration(chapter, index, old, next, carry));
    }

    private boolean visible(MapDecoration item) {
        if (item.kind == Kind.TEXT) {
            double height = map.font().FONT_HEIGHT * item.size / QuestBookScreen.GRID;
            return map.inView(item.x, item.y, item.x + height * item.text.length(), item.y + height);
        }
        double span = item.kind == Kind.IMAGE ? item.size : 0;
        return map.inView(item.x, item.y, item.x + item.w + span, item.y + item.h + span);
    }

    DecorationView hit(Chapter chapter, int mx, int my) {
        List<MapDecoration> items = chapter.getDecorations();
        for (int i = items.size() - 1; i >= 0; i--) {
            MapDecoration item = items.get(i);
            if (!visible(item)) continue;
            DecorationView view = new DecorationView(map, item);
            if (view.hit(mx, my) != null) return view;
        }
        return null;
    }

    void draw(Chapter chapter, int mx, int my, ContextMenu menu) {
        boolean editing = QuestBookScreen.isEditing();
        DecorationView hover = editing && mx >= 0 && start == null ? hit(chapter, mx, my) : null;
        for (MapDecoration original : chapter.getDecorations()) {
            MapDecoration item = start != null && start.item == original ? preview : original;
            if (menu instanceof StyleMenu) item = ((StyleMenu) menu).preview(item);
            if (!visible(item)) continue;
            boolean active = start != null && start.item == original || hover != null && hover.item == original;
            new DecorationView(map, item).draw(active, editing);
        }
        if (hover != null) {
            List<String> info = new ArrayList<>();
            String title = label(hover.item.kind);
            if (hover.item.kind == Kind.GROUP) {
                int count = 0;
                for (Quest q : chapter.getQuests()) if (hover.item.contains(q)) count++;
                title += " (" + count + ")";
            }
            info.add("§b" + title);
            info.add("§7" + I18n.format("waymark.art.hint"));
            if (hover.item.kind == Kind.GROUP) info.add("§7" + I18n.format("waymark.art.carry"));
            map.showTooltip(info, mx, my);
        }
    }

    void start(DecorationView target, int mx, int my, boolean frameOnly) {
        start = target;
        handle = target.hit(mx, my);
        preview = target.item;
        carry = target.carries(handle, frameOnly);
    }

    boolean carries(Quest q) {
        return carry && start.item.contains(q);
    }

    double dx() {
        return preview.x - start.item.x;
    }

    double dy() {
        return preview.y - start.item.y;
    }

    void drag(int pixelsX, int pixelsY, boolean free) {
        preview = start.drag(handle, pixelsX, pixelsY, free);
    }

    void finish(Chapter chapter, boolean commit) {
        if (commit && start != null) save(chapter, start.item, preview, carry);
        cancel();
    }

    void cancel() {
        start = null;
        preview = null;
        carry = false;
    }

    void clearCopy() {
        copied = null;
    }

    boolean hasCopy() {
        return copied != null;
    }

    void copy(MapDecoration item) {
        map.clearQuestCopy();
        copied = item;
        map.playClick();
    }

    void paste(Chapter chapter, double x, double y) {
        if (copied != null) save(chapter, null, copied.bounds(clamp(x), clamp(y), copied.w, copied.h), false);
    }

    private static String label(Kind kind) {
        return I18n.format("waymark.art." + kind.key);
    }

    private void prompt(Kind kind, String value, Consumer<String> accept) {
        if (kind == Kind.IMAGE) {
            Minecraft.getMinecraft()
                .displayGuiScreen(ImagePickerScreen.background(map, accept));
        } else if (kind == Kind.GROUP || kind == Kind.TEXT) {
            map.openArtPrompt(
                label(kind),
                value,
                text -> {
                    if (kind == Kind.GROUP || !text.trim()
                        .isEmpty()) accept.accept(text);
                });
        } else accept.accept("");
    }

    void frame(Chapter chapter, Collection<Quest> selected) {
        if (!valid(chapter) || selected.isEmpty()) return;
        MapDecoration frame = MapDecoration.frame(selected, "");
        prompt(
            Kind.GROUP,
            "",
            title -> save(chapter, null, frame.style(title, frame.color, frame.opacity, frame.size), false));
    }

    void createMenu(Chapter chapter, int mx, int my, double x, double y) {
        ContextMenu menu = new ContextMenu(mx, my);
        for (Kind kind : Kind.values()) {
            menu.add(
                label(kind),
                () -> prompt(
                    kind,
                    "",
                    text -> save(chapter, null, MapDecoration.create(kind, clamp(x), clamp(y), text), false)));
        }
        map.openMenu(menu);
    }

    void editMenu(Chapter chapter, MapDecoration d, int mx, int my) {
        ContextMenu menu = new ContextMenu(mx, my);
        if (d.kind == Kind.GROUP || d.kind == Kind.TEXT || d.kind == Kind.IMAGE) {
            menu.add(
                I18n.format(d.kind == Kind.IMAGE ? "waymark.art.replace" : "waymark.art.rename"),
                () -> prompt(
                    d.kind,
                    d.text,
                    text -> save(chapter, d, d.style(text, d.color, d.opacity, d.size), false)));
        }
        if (d.kind == Kind.GROUP) {
            menu.add(I18n.format("waymark.art.select"), () -> map.selectInside(d));
        }
        if (d.kind != Kind.IMAGE) menu.add(I18n.format("waymark.art.color"), () -> {
            StyleMenu colors = new StyleMenu(mx, my, chapter, d, true);
            int[] rgb = { 0xFFFFFF, 0x58BFE9, 0x729BFF, 0xBB92F3, 0xF58ACD, 0xFF7474, 0xFFAC5C, 0xFFD072, 0x72DE9A,
                0x98AABC };
            for (int i = 0; i < rgb.length; i++)
                colors.option(I18n.format("waymark.art.color." + i), d.style(d.text, rgb[i], d.opacity, d.size));
            map.openMenu(colors);
        });
        menu.add(I18n.format("waymark.background.opacity") + "  " + d.opacity + "%", () -> {
            StyleMenu alpha = new StyleMenu(mx, my, chapter, d, false);
            for (int i = 10; i <= 100; i += 10) alpha.option(i + "%", d.style(d.text, d.color, i, d.size));
            map.openMenu(alpha);
        });
        if (d.kind != Kind.GROUP) {
            boolean line = d.kind == Kind.LINE || d.kind == Kind.ARROW;
            menu.add(I18n.format(line ? "waymark.art.thickness" : "waymark.background.size"), () -> {
                StyleMenu sizes = new StyleMenu(mx, my, chapter, d, false);
                for (double size : new double[] { 0.5, 0.75, 1, 1.5, 2, 3, 4, 6, 8 })
                    sizes.option(size + (line ? " px" : "x"), d.style(d.text, d.color, d.opacity, size));
                map.openMenu(sizes);
            });
        }
        menu.add(I18n.format("waymark.art.copy"), () -> copy(d));
        menu.add(I18n.format("waymark.art.under"), () -> map.openMapMenu(mx, my));
        List<MapDecoration> items = chapter.getDecorations();
        for (int i = items.indexOf(d) - 1; i >= 0; i--) {
            MapDecoration below = items.get(i);
            if (visible(below) && new DecorationView(map, below).hit(mx, my) != null) {
                menu.add(I18n.format("waymark.art.below", label(below.kind)), () -> editMenu(chapter, below, mx, my));
                break;
            }
        }
        menu.addDangerous(
            I18n.format(d.kind == Kind.GROUP ? "waymark.art.unframe" : "waymark.art.delete"),
            I18n.format("waymark.edit.confirm"),
            () -> save(chapter, d, null, false));
        map.openMenu(menu);
    }

    /** Hover previews a choice without touching the live chapter. */
    final class StyleMenu extends ContextMenu {

        private final Chapter chapter;
        private final MapDecoration target;
        private final boolean swatches;
        private final List<MapDecoration> choices = new ArrayList<>();
        private int hovered = -1;

        StyleMenu(int mx, int my, Chapter chapter, MapDecoration target, boolean swatches) {
            // Put the palette on the opposite edge so the live preview stays visible.
            super(mx < map.width / 2 ? map.width : 8, my);
            this.chapter = chapter;
            this.target = target;
            this.swatches = swatches;
        }

        void option(String label, MapDecoration next) {
            choices.add(next);
            String text = target.toJson()
                .equals(next.toJson()) ? "§a✓ §r" + label : label;
            Runnable apply = () -> save(chapter, target, next, false);
            if (swatches) addSwatch(text, next.color, apply);
            else add(text, apply);
        }

        void previewAt(int mx, int my) {
            hovered = hoveredIndex(mx, my);
        }

        MapDecoration preview(MapDecoration item) {
            return item == target && hovered >= 0 ? choices.get(hovered) : item;
        }
    }
}
