package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.network.MessageEditRequest;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestSetting;
import com.crazerium.waymark.util.Durations;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Current values are read-only. Only explicit overrides in the right column are sent on save. */
@SideOnly(Side.CLIENT)
final class QuestBatchScreen extends GuiScreen {

    private int row;
    private static final QuestSetting[] FIELDS = QuestSetting.values();
    private final QuestBookScreen parent;
    private final List<Quest> quests;
    private final QuestBook book;
    private final int version;
    private final Map<QuestSetting, JsonPrimitive> common = new EnumMap<>(QuestSetting.class);
    private final JsonObject overrides = new JsonObject();
    private GuiTextField cooldown;
    private ContextMenu menu;
    private TextPrompt prompt;
    private String error;
    private int x, y, w, h, currentX, inputX, inputW;

    QuestBatchScreen(QuestBookScreen parent, Collection<Quest> selection) {
        this.parent = parent;
        quests = new ArrayList<>(selection);
        book = quests.get(0)
            .getBook();
        version = book.getVersion();
        for (QuestSetting field : FIELDS) {
            JsonPrimitive value = field.get(quests.get(0));
            if (quests.stream()
                .allMatch(q -> value.equals(field.get(q)))) common.put(field, value);
        }
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        menu = null;
        prompt = null;
        w = Math.min(380, width - 16);
        row = Math.max(16, Math.min(18, (height - 80) / FIELDS.length));
        h = 80 + row * FIELDS.length;
        x = (width - w) / 2;
        y = (height - h) / 2;
        currentX = x + w * 37 / 100;
        inputW = w / 3;
        inputX = x + w - inputW - 8;
        String text = cooldown == null ? "" : cooldown.getText();
        cooldown = new GuiTextField(
            fontRendererObj,
            inputX + 1,
            rowY(QuestSetting.REPEAT_COOLDOWN) + 1,
            inputW - 2,
            13);
        cooldown.setMaxStringLength(20);
        cooldown.setText(text);
    }

    private int rowY(QuestSetting field) {
        return y + 36 + row * field.ordinal();
    }

    @Override
    public void updateScreen() {
        cooldown.updateCursorCounter();
        if (prompt != null) prompt.tick();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean stale() {
        return !QuestBookScreen.isEditing() || book != ClientQuests.getBook() || version != book.getVersion();
    }

    private static String label(QuestSetting field, JsonPrimitive value) {
        if (value == null) return I18n.format("waymark.batch.keep");
        if (value.isBoolean()) return I18n.format(value.getAsBoolean() ? "waymark.edit.yes" : "waymark.edit.no");
        if (field == QuestSetting.REPEAT_COOLDOWN) return Durations.format(value.getAsLong());
        if (field == QuestSetting.SIZE) return value.getAsString();
        if (field == QuestSetting.SHAPE || field == QuestSetting.BORDER_COLOR)
            return QuestStyleMenu.label(field, value);
        String prefix = field == QuestSetting.VISIBILITY ? "waymark.edit.visibility." : "waymark.edit.mode.";
        return I18n.format(prefix + value.getAsString());
    }

    private boolean hasChanges() {
        return !overrides.entrySet()
            .isEmpty()
            || !cooldown.getText()
                .trim()
                .isEmpty();
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawDefaultBackground();
        boolean stale = stale();
        if (stale) {
            menu = null;
            prompt = null;
        }
        int hx = menu == null && prompt == null ? mx : -1;
        GuiUtil.frame(x, y, w, h, 0xF0101018, 0xFF8090B0);
        fontRendererObj.drawStringWithShadow(I18n.format("waymark.batch.title", quests.size()), x + 8, y + 7, 0xFFFFFF);
        fontRendererObj.drawString(I18n.format("waymark.batch.current"), currentX, y + 22, 0xAABBDD);
        fontRendererObj.drawString(I18n.format("waymark.batch.new"), inputX, y + 22, 0xAABBDD);
        for (QuestSetting field : FIELDS) {
            int ry = rowY(field);
            String name = I18n.format("waymark.batch." + field.key);
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, name, currentX - x - 12), x + 8, ry + 4, 0xDDDDDD);
            JsonPrimitive value = common.get(field);
            String current = value == null ? I18n.format("waymark.batch.mixed") : label(field, value);
            fontRendererObj.drawString(
                GuiUtil.trim(fontRendererObj, current, inputX - currentX - 4),
                currentX,
                ry + 4,
                value == null ? 0xFFCC66 : 0xAABBDD);
            if (field == QuestSetting.REPEAT_COOLDOWN) {
                cooldown.drawTextBox();
                if (!cooldown.isFocused() && cooldown.getText()
                    .isEmpty()) fontRendererObj.drawString(label(field, null), inputX + 5, ry + 4, 0x999999);
            } else {
                JsonPrimitive chosen = overrides.getAsJsonPrimitive(field.key);
                String caption = (chosen == null ? "§7" : "§a") + label(field, chosen);
                GuiUtil.button(
                    fontRendererObj,
                    inputX,
                    ry,
                    inputW,
                    15,
                    GuiUtil.trim(fontRendererObj, caption, inputW - 6),
                    hx,
                    my);
            }
        }
        String status = stale ? "waymark.batch.stale" : error == null ? "waymark.batch.hint" : error;
        fontRendererObj.drawString(
            GuiUtil.trim(fontRendererObj, I18n.format(status), w - 16),
            x + 8,
            y + h - 40,
            stale || error != null ? 0xFF6666 : 0xAABBDD);
        int by = y + h - 24;
        boolean enabled = !stale && hasChanges();
        String save = (enabled ? "" : "§8") + I18n.format("waymark.edit.save");
        GuiUtil.button(fontRendererObj, x + w - 152, by, 70, 16, save, enabled ? hx : -1, my);
        GuiUtil.button(fontRendererObj, x + w - 78, by, 70, 16, I18n.format("gui.cancel"), hx, my);
        if (menu != null) menu.draw(fontRendererObj, mx, my);
        if (prompt != null) prompt.draw(fontRendererObj, mx, my);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (prompt != null) {
            if (prompt.mouseClicked(mx, my, button)) prompt = null;
            return;
        }
        if (menu != null) {
            if (!menu.mouseClicked(mx, my)) menu = null;
            return;
        }
        if (GuiUtil.inside(mx, my, x + w - 78, y + h - 24, 70, 16)) {
            mc.displayGuiScreen(parent);
            return;
        }
        if (stale()) return;
        error = null;
        cooldown.mouseClicked(mx, my, button);
        for (QuestSetting field : FIELDS) {
            if (!GuiUtil.inside(mx, my, inputX, rowY(field), inputW, 15)) continue;
            if (button == 1) {
                if (field == QuestSetting.REPEAT_COOLDOWN) cooldown.setText("");
                else overrides.remove(field.key);
            } else if (button == 0 && field != QuestSetting.REPEAT_COOLDOWN) {
                menu = new ContextMenu(inputX, rowY(field) + 15);
                menu.add(label(field, null), () -> overrides.remove(field.key));
                JsonPrimitive current = overrides.has(field.key) ? overrides.getAsJsonPrimitive(field.key)
                    : common.get(field);
                for (JsonPrimitive choice : field.choices) {
                    Runnable set = () -> overrides.add(field.key, choice);
                    if (field == QuestSetting.SHAPE || field == QuestSetting.BORDER_COLOR)
                        QuestStyleMenu.addChoice(menu, field, choice, choice.equals(current), set);
                    else menu.add(label(field, choice), set);
                }
                if (field == QuestSetting.BORDER_COLOR) menu.add(
                    I18n.format("waymark.style.custom"),
                    () -> prompt = QuestStyleMenu.colorPrompt(
                        fontRendererObj,
                        width,
                        height,
                        current == null ? Quest.AUTO_COLOR : current.getAsInt(),
                        value -> overrides.add(field.key, value)));
            }
            return;
        }
        if (button == 0 && GuiUtil.inside(mx, my, x + w - 152, y + h - 24, 70, 16)) save();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (prompt != null) {
            if (prompt.keyTyped(c, key)) prompt = null;
        } else if (key == Keyboard.KEY_ESCAPE) {
            if (menu != null) menu = null;
            else mc.displayGuiScreen(parent);
        } else if (menu == null && !stale()) {
            if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) save();
            else if (cooldown.textboxKeyTyped(c, key)) error = null;
        }
    }

    private void save() {
        if (!hasChanges() || stale()) return;
        String text = cooldown.getText()
            .trim();
        JsonObject settings = new JsonObject();
        overrides.entrySet()
            .forEach(entry -> settings.add(entry.getKey(), entry.getValue()));
        if (!text.isEmpty()) {
            long seconds = Durations.parse(text);
            if (seconds < 0 || seconds > Long.MAX_VALUE / 1000) {
                error = "waymark.edit.bad_cooldown";
                return;
            }
            settings.addProperty(QuestSetting.REPEAT_COOLDOWN.key, seconds);
        }
        JsonObject op = BookEdits.updateQuests(quests, settings);
        if (!MessageEditRequest.fits(op)) {
            error = "waymark.edit.request_too_big";
            return;
        }
        ClientQuests.sendEdit(op);
        mc.displayGuiScreen(parent);
    }
}
