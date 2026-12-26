package com.crazerium.waymark.client.gui;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.ClientSettings;
import com.crazerium.waymark.client.ClientSettings.HudOption;
import com.crazerium.waymark.client.HudPlacement;
import com.crazerium.waymark.client.QuestTracker;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BuiltinTypes;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.task.ItemTask;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Adjust a local draft over the world. Only an explicit save changes the in-game overlay. */
@SideOnly(Side.CLIENT)
final class HudEditorScreen extends GuiScreen {

    private static final int PANEL_W = 280;
    private static final int PANEL_H = 36;

    private enum Button {

        SMALLER(6, 16, "-"),
        LARGER(62, 16, "+"),
        RESET(86, 55, "waymark.hud.reset"),
        SAVE(145, 66, "waymark.edit.save"),
        CANCEL(215, 59, "gui.cancel");

        final int offset, width;
        final String label;

        Button(int offset, int width, String label) {
            this.offset = offset;
            this.width = width;
            this.label = label;
        }
    }

    private final GuiScreen parent;
    private HudPlacement draft = ClientSettings.hudPlacement();
    private HudPlacement.Bounds bounds;
    private int barX, barY;
    private boolean dragging;
    private int grabX, grabY;
    private List<Quest> example;
    private TeamProgress exampleProgress;

    HudEditorScreen(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        dragging = false;
        bounds = null;
        barX = (width - PANEL_W) / 2;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** A separate book keeps the example out of the player's pins, progress and ME subscriptions. */
    private void createExample() {
        Quest quest = new QuestBook().createChapter("")
            .createQuest(0, 0);
        quest.setTitle(I18n.format("waymark.hud.example"));
        quest.setIcon(new ItemStack(Blocks.furnace));
        example = Collections.singletonList(quest);
        exampleProgress = new TeamProgress(new UUID(0, 0));
        ItemTask iron = quest.addTask(BuiltinTypes.ITEM_TASK);
        iron.getFilter()
            .setItems(Collections.singletonList(new ItemStack(Items.iron_ingot)));
        iron.setCount(64);
        exampleProgress.setProgress(iron.getId(), 32);
        ItemTask dust = quest.addTask(BuiltinTypes.ITEM_TASK);
        dust.getFilter()
            .setItems(Collections.singletonList(new ItemStack(Items.redstone)));
        dust.setCount(16);
        exampleProgress.setProgress(dust.getId(), 12);
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        List<Quest> quests = QuestTracker.quests();
        TeamProgress team = ClientQuests.getProgress();
        if (quests.isEmpty() || team == null) {
            if (example == null) createExample();
            quests = example;
            team = exampleProgress;
        }
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        bounds = QuestHud.draw(width, height, draft, quests, team);
        if (bounds != null) drawOutline(mx, my);

        // Keep the controls on the opposite edge so the whole screen is available for placement.
        barY = bounds != null && bounds.top * 2 + bounds.height > height ? 2 : height - PANEL_H - 2;
        GuiUtil.frame(barX, barY, PANEL_W, PANEL_H, 0xFF101A29, 0xFF597595);
        String hint = dragging && bounds != null
            ? "X " + bounds.left + "    Y " + bounds.top + "    ·    " + draft.scale + "%"
            : I18n.format("waymark.hud.move_hint");
        if (!HudOption.VISIBLE.enabled()) hint = "§6" + I18n.format("waymark.hud.hidden") + " §7· §r" + hint;
        drawCenteredString(
            fontRendererObj,
            GuiUtil.trim(fontRendererObj, hint, PANEL_W - 8),
            width / 2,
            barY + 4,
            0xC0D8ED);
        drawCenteredString(fontRendererObj, draft.scale + "%", barX + 42, barY + 20, 0x77EBFF);
        for (Button button : Button.values()) {
            String label = button.label.length() == 1 ? button.label : I18n.format(button.label);
            if (button == Button.SAVE) label = "§a" + label;
            GuiUtil.button(
                fontRendererObj,
                barX + button.offset,
                barY + 16,
                button.width,
                16,
                GuiUtil.trim(fontRendererObj, label, button.width - 4),
                dragging ? -1 : mx,
                my);
        }
    }

    private boolean overHud(int mx, int my) {
        return bounds != null
            && GuiUtil.inside(mx, my, bounds.left - 2, bounds.top - 2, bounds.width + 4, bounds.height + 4);
    }

    private void drawOutline(int mx, int my) {
        int x = Math.max(0, bounds.left - 2), y = Math.max(0, bounds.top - 2);
        int right = Math.min(width - 1, bounds.left + bounds.width + 1);
        int bottom = Math.min(height - 1, bounds.top + bounds.height + 1);
        int color = dragging ? 0xFFFFCF61 : overHud(mx, my) ? 0xFF75E8FF : 0xB590B9DC;
        GuiUtil.rect(x, y, right - x + 1, 1, color);
        GuiUtil.rect(x, bottom, right - x + 1, 1, color);
        GuiUtil.rect(x, y, 1, bottom - y + 1, color);
        GuiUtil.rect(right, y, 1, bottom - y + 1, color);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button != 0) return;
        for (Button action : Button.values()) {
            if (GuiUtil.inside(mx, my, barX + action.offset, barY + 16, action.width, 16)) {
                activate(action);
                return;
            }
        }
        if (overHud(mx, my)) {
            dragging = true;
            grabX = mx - bounds.left;
            grabY = my - bounds.top;
        }
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long time) {
        if (!dragging || button != 0 || bounds == null) return;
        int left = mx - grabX, top = my - grabY;
        if (bounds.left != left || bounds.top != top) draft = bounds.moveTo(left, top);
    }

    @Override
    protected void mouseMovedOrUp(int mx, int my, int button) {
        if (button == 0) {
            mouseClickMove(mx, my, button, 0);
            dragging = false;
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && !dragging) activate(wheel > 0 ? Button.LARGER : Button.SMALLER);
    }

    private void activate(Button action) {
        switch (action) {
            case SMALLER:
                draft = draft.scaled(draft.scale - HudPlacement.STEP);
                break;
            case LARGER:
                draft = draft.scaled(draft.scale + HudPlacement.STEP);
                break;
            case RESET:
                draft = HudPlacement.DEFAULT;
                break;
            case SAVE:
                ClientSettings.saveHudPlacement(draft);
                mc.displayGuiScreen(parent);
                break;
            case CANCEL:
                mc.displayGuiScreen(parent);
                break;
        }
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) activate(Button.CANCEL);
        else if (key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) activate(Button.SAVE);
    }
}
