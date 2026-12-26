package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidContainerItem;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.quest.EditorField;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.RewardType;
import com.crazerium.waymark.quest.TaskType;
import com.crazerium.waymark.util.Ids;
import com.crazerium.waymark.util.JsonUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Edits one task or reward. The form is built from the type's {@link EditorField}s, so every type, including ones
 * from other mods, gets an editor without writing one.
 */
@SideOnly(Side.CLIENT)
public class ObjectEditScreen extends GuiScreen {

    private static final int ROW = 22;
    private static final int LABEL_W = 100;
    private static final int SLOT = 18;

    private final GuiScreen parent;
    private final String heading;
    private final List<EditorField> fields;
    private final JsonObject original;
    private final Consumer<JsonObject> onSave;

    private final Map<String, GuiTextField> textFields = new HashMap<>();
    private final Map<String, Boolean> bools = new HashMap<>();
    private final Map<String, JsonObject> items = new HashMap<>();
    private final Map<String, List<JsonObject>> itemLists = new HashMap<>();
    /** Text values kept across initGui, which recreates the fields on resize. */
    private final Map<String, String> texts = new HashMap<>();

    private ItemPicker picker;
    private ItemStack tooltipStack;
    private int px, py, pw, ph;

    /** {@code onSave} gets the edited JSON; it is not called on cancel. */
    public ObjectEditScreen(GuiScreen parent, String heading, List<EditorField> fields, JsonObject json,
        Consumer<JsonObject> onSave) {
        this.parent = parent;
        this.heading = heading;
        this.fields = fields;
        this.original = json;
        this.onSave = onSave;
        for (EditorField f : fields) {
            JsonElement v = json.get(f.key);
            switch (f.kind) {
                case BOOLEAN:
                    bools.put(
                        f.key,
                        v != null && v.isJsonPrimitive() ? v.getAsBoolean() : f.defaultValue.getAsBoolean());
                    break;
                case ITEM:
                    items.put(f.key, v != null && v.isJsonObject() ? v.getAsJsonObject() : null);
                    break;
                case ITEM_LIST: {
                    List<JsonObject> list = new ArrayList<>();
                    if (v != null && v.isJsonArray())
                        for (JsonElement e : v.getAsJsonArray()) if (e.isJsonObject()) list.add(e.getAsJsonObject());
                    itemLists.put(f.key, list);
                    break;
                }
                default:
                    texts.put(f.key, v != null && v.isJsonPrimitive() ? v.getAsString() : f.defaultValue.getAsString());
            }
        }
    }

    /** The form for a task or reward JSON; tasks also get their title and optional fields. */
    static ObjectEditScreen create(GuiScreen parent, JsonObject json, boolean isTask, Consumer<JsonObject> onSave) {
        String type = JsonUtil.getString(json, "type", "");
        List<EditorField> fields = new ArrayList<>();
        if (isTask) {
            fields.add(EditorField.text("title", ""));
            fields.add(EditorField.bool("optional", false));
            TaskType<?> t = TaskType.get(type);
            if (t != null) fields.addAll(t.editorFields());
        } else {
            fields.add(EditorField.bool("team_reward", false));
            RewardType<?> r = RewardType.get(type);
            if (r != null) fields.addAll(r.editorFields());
        }
        return new ObjectEditScreen(parent, QuestEditScreen.typeName(type, isTask), fields, json, onSave);
    }

    /**
     * A menu of every task (or reward) type with its icon. Picking one opens the form for a new object of that type,
     * and saving the form passes the new JSON to {@code onCreate}.
     */
    static ContextMenu typeMenu(GuiScreen parent, int x, int y, boolean isTask, Consumer<JsonObject> onCreate) {
        ContextMenu menu = new ContextMenu(x, y);
        if (isTask) {
            for (TaskType<?> type : TaskType.all()) menu.add(
                type.getIcon(),
                QuestEditScreen.typeName(type.getId(), true),
                () -> openNew(parent, type.getId(), true, onCreate));
        } else {
            for (RewardType<?> type : RewardType.all()) menu.add(
                type.getIcon(),
                QuestEditScreen.typeName(type.getId(), false),
                () -> openNew(parent, type.getId(), false, onCreate));
        }
        return menu;
    }

    private static void openNew(GuiScreen parent, String type, boolean isTask, Consumer<JsonObject> onCreate) {
        JsonObject json = new JsonObject();
        json.addProperty("type", type);
        Minecraft.getMinecraft()
            .displayGuiScreen(create(parent, json, isTask, onCreate));
    }

    static String label(String key) {
        String k = "waymark.field." + key;
        String s = I18n.format(k);
        return s.equals(k) ? key : s;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        pw = Math.min(360, width - 20);
        ph = Math.min(fields.size() * ROW + 60, height - 20);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        for (GuiTextField field : textFields.values()) texts.put(keyOf(field), field.getText());
        textFields.clear();
        int y = py + 24;
        for (EditorField f : fields) {
            if (texts.containsKey(f.key)) {
                boolean hasButton = f.kind == EditorField.Kind.FLUID || f.kind == EditorField.Kind.QUEST;
                int fw = pw - LABEL_W - 10 - (hasButton ? 20 : 0);
                GuiTextField field = new GuiTextField(fontRendererObj, px + LABEL_W, y + 3, fw, 14);
                field.setMaxStringLength(2000);
                field.setText(texts.get(f.key));
                textFields.put(f.key, field);
            }
            y += ROW;
        }
    }

    private String keyOf(GuiTextField field) {
        for (Map.Entry<String, GuiTextField> e : textFields.entrySet()) if (e.getValue() == field) return e.getKey();
        return "";
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        for (GuiTextField field : textFields.values()) field.updateCursorCounter();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        tooltipStack = null;
        String fieldHint = null;
        String footer = I18n.format("waymark.edit.slot_help");
        drawDefaultBackground();
        int hx = picker == null ? mx : -1, hy = picker == null ? my : -1;
        GuiUtil.frame(px, py, pw, ph, 0xF0101018, 0xFF8090B0);
        fontRendererObj.drawStringWithShadow(heading, px + 8, py + 8, 0xFFFFFF);

        int y = py + 24;
        for (EditorField f : fields) {
            fontRendererObj.drawString(label(f.key), px + 8, y + 6, 0xC0C0C0);
            int cx = px + LABEL_W;
            switch (f.kind) {
                case BOOLEAN:
                    GuiUtil.button(
                        fontRendererObj,
                        cx,
                        y + 2,
                        60,
                        16,
                        I18n.format(bools.get(f.key) ? "waymark.edit.yes" : "waymark.edit.no"),
                        hx,
                        hy);
                    break;
                case ITEM:
                    drawSlot(items.get(f.key), cx, y + 1, hx, hy, false);
                    break;
                case ITEM_LIST: {
                    List<JsonObject> list = itemLists.get(f.key);
                    int max = maxSlots();
                    for (int i = 0; i < list.size() && i < max; i++)
                        drawSlot(list.get(i), cx + i * SLOT, y + 1, hx, hy, true);
                    if (list.size() < max) {
                        int sx = cx + list.size() * SLOT;
                        GuiUtil.button(fontRendererObj, sx, y + 1, SLOT - 1, SLOT - 1, "+", hx, hy);
                    }
                    break;
                }
                case FLUID: {
                    textFields.get(f.key)
                        .drawTextBox();
                    int bx = px + pw - 26;
                    GuiUtil.button(fontRendererObj, bx, y + 2, 16, 16, "§b⇩", hx, hy);
                    if (GuiUtil.inside(hx, hy, bx, y + 2, 16, 16)) fieldHint = "waymark.edit.fluid_from_container";
                    break;
                }
                case QUEST: {
                    GuiTextField field = textFields.get(f.key);
                    field.drawTextBox();
                    if (GuiUtil.searchButton(px + pw - 25, y + 3, hx, hy)) fieldHint = "waymark.search.open";
                    QuestBook book = ClientQuests.getBook();
                    Quest target = book == null ? null : book.getQuest(Ids.parse(field.getText()));
                    footer = target == null ? I18n.format("waymark.search.open")
                        : GuiUtil.colorCodes(QuestSearch.title(target));
                    break;
                }
                default:
                    textFields.get(f.key)
                        .drawTextBox();
            }
            y += ROW;
        }

        int by = py + ph - 22;
        GuiUtil.button(fontRendererObj, px + pw - 140, by, 64, 16, I18n.format("waymark.edit.save"), hx, hy);
        GuiUtil.button(fontRendererObj, px + pw - 72, by, 64, 16, I18n.format("gui.cancel"), hx, hy);
        if (picker == null)
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, footer, pw - 154), px + 8, by + 4, 0xAABBDD);

        if (picker != null) {
            picker.draw(fontRendererObj, width, height, mx, my);
            tooltipStack = picker.hovered();
        }
        super.drawScreen(mx, my, partialTicks);
        if (tooltipStack != null) renderToolTip(tooltipStack, mx, my);
        else if (fieldHint != null)
            drawHoveringText(java.util.Collections.singletonList(I18n.format(fieldHint)), mx, my, fontRendererObj);
    }

    private int maxSlots() {
        return Math.max(1, (pw - LABEL_W - 10) / SLOT);
    }

    private void drawSlot(JsonObject json, int x, int y, int mx, int my, boolean showCount) {
        boolean hover = GuiUtil.inside(mx, my, x, y, SLOT - 1, SLOT - 1);
        GuiUtil.frame(x, y, SLOT - 1, SLOT - 1, hover ? 0xFF404058 : 0xFF202030, 0xFF404860);
        ItemStack stack = JsonUtil.readStack(json);
        if (stack == null) return;
        GuiUtil.item(stack, x, y);
        if (showCount && stack.stackSize > 1) {
            String n = String.valueOf(stack.stackSize);
            fontRendererObj.drawStringWithShadow(n, x + 17 - fontRendererObj.getStringWidth(n), y + 9, 0xFFFFFF);
        }
        if (hover) tooltipStack = stack;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (picker != null) {
            if (picker.mouseClicked(mx, my)) picker = null;
            return;
        }
        for (GuiTextField field : textFields.values()) field.mouseClicked(mx, my, button);

        int y = py + 24;
        for (EditorField f : fields) {
            int cx = px + LABEL_W;
            switch (f.kind) {
                case BOOLEAN:
                    if (GuiUtil.inside(mx, my, cx, y + 2, 60, 16)) bools.put(f.key, !bools.get(f.key));
                    break;
                case ITEM:
                    if (GuiUtil.inside(mx, my, cx, y + 1, SLOT, SLOT)) {
                        if (button == 1) items.put(f.key, null);
                        else picker = new ItemPicker(stack -> items.put(f.key, single(stack)), true);
                    }
                    break;
                case ITEM_LIST: {
                    List<JsonObject> list = itemLists.get(f.key);
                    int index = (mx - cx) / SLOT;
                    if (!GuiUtil.inside(mx, my, cx, y + 1, maxSlots() * SLOT, SLOT) || index > list.size()) break;
                    if (index == list.size()) {
                        picker = new ItemPicker(
                            stack -> { if (stack != null) list.add(JsonUtil.writeStack(stack)); },
                            false);
                    } else if (button == 1) {
                        list.remove(index);
                    } else {
                        picker = new ItemPicker(stack -> {
                            if (stack == null) list.remove(index);
                            else list.set(index, JsonUtil.writeStack(stack));
                        }, true);
                    }
                    break;
                }
                case QUEST:
                    if (button == 0 && GuiUtil.inside(mx, my, px + pw - 25, y + 3, 14, 14)) {
                        pickQuest(f);
                        return;
                    }
                    break;
                case FLUID:
                    if (GuiUtil.inside(mx, my, px + pw - 26, y + 2, 16, 16)) picker = new ItemPicker(stack -> {
                        String name = fluidName(stack);
                        if (name != null) textFields.get(f.key)
                            .setText(name);
                    }, false);
                    break;
                default:
            }
            y += ROW;
        }

        int by = py + ph - 22;
        if (GuiUtil.inside(mx, my, px + pw - 140, by, 64, 16)) save();
        else if (GuiUtil.inside(mx, my, px + pw - 72, by, 64, 16)) mc.displayGuiScreen(parent);
    }

    private void pickQuest(EditorField field) {
        mc.displayGuiScreen(new QuestSearchScreen(this, true, (quest, details) -> {
            // Returning from search recreates the text fields in initGui.
            textFields.get(field.key)
                .setText(Ids.format(quest.getId()));
        }));
    }

    /** The registry name of the fluid in a container (bucket, cell, tank), or null if it holds none. */
    private static String fluidName(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        FluidStack fs = stack.getItem() instanceof IFluidContainerItem
            ? ((IFluidContainerItem) stack.getItem()).getFluid(stack)
            : FluidContainerRegistry.getFluidForFilledItem(stack);
        return fs != null && fs.getFluid() != null ? fs.getFluid()
            .getName() : null;
    }

    private static JsonObject single(ItemStack stack) {
        if (stack == null) return null;
        stack.stackSize = 1;
        return JsonUtil.writeStack(stack);
    }

    /** The mouse wheel over a slot in an item list changes that stack's count (Shift: by 10). */
    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && picker != null) {
            picker.scroll(wheel > 0 ? -1 : 1);
            return;
        }
        if (wheel == 0 || picker != null) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        int y = py + 24;
        for (EditorField f : fields) {
            if (f.kind == EditorField.Kind.ITEM_LIST && my >= y + 1 && my < y + 1 + SLOT) {
                List<JsonObject> list = itemLists.get(f.key);
                int index = (mx - px - LABEL_W) / SLOT;
                if (mx >= px + LABEL_W && index < list.size()) {
                    JsonObject item = list.get(index);
                    int step = (wheel > 0 ? 1 : -1) * (isShiftKeyDown() ? 10 : 1);
                    int count = Math.max(1, JsonUtil.getInt(item, "count", 1) + step);
                    if (count == 1) item.remove("count");
                    else item.addProperty("count", count);
                }
            }
            y += ROW;
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (picker != null) {
            // The picker has its own search box; it closes itself on Esc.
            if (picker.keyTyped(c, key)) picker = null;
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
            return;
        }
        if (isCtrlKeyDown() && key == Keyboard.KEY_F) {
            for (EditorField field : fields) {
                if (field.kind == EditorField.Kind.QUEST) {
                    if (!Keyboard.isRepeatEvent()) pickQuest(field);
                    return;
                }
            }
        }
        for (EditorField f : fields) {
            GuiTextField field = textFields.get(f.key);
            if (field == null || !field.isFocused()) continue;
            // Number fields only take digits and a minus sign (control keys still work).
            if (f.kind == EditorField.Kind.INTEGER && c >= ' ' && !Character.isDigit(c) && c != '-') return;
            field.textboxKeyTyped(c, key);
        }
    }

    private void save() {
        JsonObject result = new JsonObject();
        for (Map.Entry<String, JsonElement> e : original.entrySet()) result.add(e.getKey(), e.getValue());
        for (EditorField f : fields) {
            result.remove(f.key);
            switch (f.kind) {
                case BOOLEAN:
                    if (bools.get(f.key) != f.defaultValue.getAsBoolean()) result.addProperty(f.key, bools.get(f.key));
                    break;
                case ITEM:
                    if (items.get(f.key) != null) result.add(f.key, items.get(f.key));
                    break;
                case ITEM_LIST: {
                    List<JsonObject> list = itemLists.get(f.key);
                    if (list.isEmpty()) break;
                    JsonArray array = new JsonArray();
                    for (JsonObject item : list) array.add(item);
                    result.add(f.key, array);
                    break;
                }
                case INTEGER: {
                    long value;
                    try {
                        value = Long.parseLong(
                            textFields.get(f.key)
                                .getText()
                                .trim());
                    } catch (NumberFormatException ex) {
                        value = f.defaultValue.getAsLong();
                    }
                    if (value != f.defaultValue.getAsLong()) result.add(f.key, new JsonPrimitive(value));
                    break;
                }
                default: {
                    String text = textFields.get(f.key)
                        .getText();
                    if (!text.equals(f.defaultValue.getAsString())) result.addProperty(f.key, text);
                }
            }
        }
        onSave.accept(result);
        mc.displayGuiScreen(parent);
    }
}
