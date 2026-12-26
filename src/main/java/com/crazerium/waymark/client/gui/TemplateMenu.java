package com.crazerium.waymark.client.gui;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;

import com.crazerium.waymark.Waymark;
import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.ClientSettings;
import com.crazerium.waymark.client.QuestTemplates;
import com.crazerium.waymark.client.QuestTemplates.Entry;
import com.crazerium.waymark.quest.Quest;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Place at the original map position, even though the picker opens on the other side of the screen. */
@SideOnly(Side.CLIENT)
final class TemplateMenu extends ContextMenu {

    private static final int PAGE_SIZE = 12;
    private final QuestBookScreen map;
    private final QuestTemplates library;
    private final List<String> names;
    private final List<ItemStack> icons = new ArrayList<>();
    final double x, y;
    Entry preview;
    ItemStack icon;

    private interface Operation {

        void run() throws IOException;
    }

    private static void run(Operation operation) {
        if (!QuestBookScreen.isEditing()) return;
        try {
            operation.run();
        } catch (IOException | RuntimeException e) {
            Waymark.LOG.error("Could not use the local quest template library", e);
            ClientQuests.editorMessage("waymark.template.failed");
        }
    }

    static void save(QuestBookScreen map, Quest source) {
        run(() -> {
            Entry entry = new Entry(source);
            String title = QuestSearch.title(source)
                .replaceAll("[§&][0-9a-fA-Fk-oK-OrR]", "");
            map.templateName(title, name -> run(() -> {
                QuestTemplates library = new QuestTemplates(ClientSettings.templateFile());
                Runnable write = () -> run(() -> {
                    library.save(name, entry);
                    ClientQuests.editorMessage("waymark.template.saved");
                });
                if (library.get(name) == null) write.run();
                else {
                    ContextMenu confirm = new ContextMenu(map.width / 2 - 75, map.height / 2);
                    confirm.addDangerous(
                        I18n.format("waymark.template.replace"),
                        I18n.format("waymark.edit.confirm"),
                        write);
                    confirm.add(I18n.format("gui.cancel"), () -> {});
                    map.openMenu(confirm);
                }
            }));
        });
    }

    static void open(QuestBookScreen map, int mx, int my, double x, double y) {
        run(() -> {
            QuestTemplates library = new QuestTemplates(ClientSettings.templateFile());
            if (library.names()
                .isEmpty()) ClientQuests.editorMessage("waymark.template.empty");
            else map.openMenu(new TemplateMenu(map, mx, my, x, y, library, 0));
        });
    }

    private TemplateMenu(QuestBookScreen map, int mx, int my, double x, double y, QuestTemplates library, int start) {
        super(mx < map.width / 2 ? map.width : 8, my);
        this.map = map;
        this.library = library;
        this.x = x;
        this.y = y;
        List<String> all = library.names();
        int end = Math.min(start + PAGE_SIZE, all.size());
        names = all.subList(start, end);
        for (String name : names) {
            Entry entry = library.get(name);
            ItemStack stack = entry.icon();
            icons.add(stack);
            String label = GuiUtil.trim(map.font(), name, Math.min(196, map.width / 2 - 30));
            Runnable place = () -> map.placeTemplate(entry, x, y);
            if (stack != null) add(stack, label, place);
            else addShape(label, entry.shape, place);
        }
        if (start > 0) add(
            I18n.format("waymark.line.previous"),
            () -> run(() -> map.openMenu(new TemplateMenu(map, mx, my, x, y, library, start - PAGE_SIZE))));
        if (end < all.size()) add(
            I18n.format("waymark.line.next"),
            () -> run(() -> map.openMenu(new TemplateMenu(map, mx, my, x, y, library, end))));
    }

    void previewAt(int mx, int my) {
        int index = hoveredIndex(mx, my);
        preview = index < 0 || index >= names.size() ? null : library.get(names.get(index));
        icon = preview == null ? null : icons.get(index);
    }

    String hint() {
        return I18n.format("waymark.template.hint") + (preview == null ? ""
            : I18n.format("waymark.template.counts", preview.taskCount(), preview.rewardCount()));
    }

    void manage(int mx, int my) {
        int index = hoveredIndex(mx, my);
        if (index < 0 || index >= names.size()) return;
        String name = names.get(index);
        ContextMenu actions = new ContextMenu(mx, my);
        actions.add(I18n.format("waymark.template.rename"), () -> map.templateName(name, next -> run(() -> {
            if (name.equals(next)) return;
            if (library.get(next) != null) ClientQuests.editorMessage("waymark.template.duplicate");
            else {
                library.rename(name, next);
                ClientQuests.editorMessage("waymark.template.saved");
            }
        })));
        actions
            .addDangerous(I18n.format("waymark.template.delete"), I18n.format("waymark.edit.confirm"), () -> run(() -> {
                library.delete(name);
                ClientQuests.editorMessage("waymark.template.deleted");
            }));
        map.openMenu(actions);
    }
}
