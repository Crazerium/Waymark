package com.crazerium.waymark.client.gui;

import net.minecraft.client.gui.FontRenderer;

import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.ClientImages;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.MapDecoration.Kind;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Artwork drawn below dependencies and quest icons. */
@SideOnly(Side.CLIENT)
final class DecorationView extends DecorationBounds {

    private final FontRenderer font;
    private final String label;
    private final ClientImages.Image image;

    DecorationView(QuestBookScreen map, MapDecoration item) {
        this(
            map,
            item,
            item.kind == Kind.GROUP || item.kind == Kind.TEXT ? GuiUtil.colorCodes(item.text) : "",
            item.kind == Kind.IMAGE ? ClientImages.get(item.text) : null);
    }

    private DecorationView(QuestBookScreen map, MapDecoration item, String label, ClientImages.Image image) {
        super(
            item,
            map.mapX(0),
            map.mapY(0),
            map.mapScale(),
            item.kind == Kind.TEXT ? map.font()
                .getStringWidth(label) : image == null ? 1 : image.width,
            item.kind == Kind.TEXT ? map.font().FONT_HEIGHT : image == null ? 1 : image.height);
        this.font = map.font();
        this.label = label;
        this.image = image;
    }

    void draw(boolean active, boolean editing) {
        int argb = item.opacity * 255 / 100 << 24 | item.color;
        if (line()) {
            MapArt.separator(x, y, x + w, y + h, item.size * zoom, argb, item.kind == Kind.ARROW);
        } else if (item.kind == Kind.GROUP) {
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GuiUtil.rect(x, y, w, h, argb);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            int header = header();
            if (header > 0) {
                GuiUtil.rect(x, y, w, header, 0xE00D1B2B);
                GuiUtil.rect(x, y, 3, header, 0xFF000000 | item.color);
                double scale = Math.min(
                    zoom * item.size,
                    Math.min((header - 2.0) / font.FONT_HEIGHT, (w - 6.0) / Math.max(1, font.getStringWidth(label))));
                if (scale > 0)
                    text(x + 5, y + (header - font.FONT_HEIGHT * scale) / 2 + 0.5, scale, 0xFF000000 | item.color);
            }
            outline(active ? 0xFFFFFFFF : 0xDD000000 | item.color);
        } else if (item.kind == Kind.TEXT) {
            text(x, y, item.size * zoom, argb);
        } else if (image != null) {
            GuiUtil.picture(image.texture, x, y, w, h, item.opacity / 100f);
        } else if (editing) {
            GuiUtil.frame(x, y, w, h, 0xFF18283C, 0xFF526479);
            if (w >= 14 && h >= 14) font.drawString("?", x + w / 2 - 3, y + h / 2 - 4, 0xFFCC66);
        }
        if (!active) return;
        if (item.kind == Kind.GROUP || line()) handle(x, y);
        if (item.kind == Kind.GROUP) {
            handle(x + w, y);
            handle(x, y + h);
        } else if (!line()) outline(0xFF72DFF5);
        handle(x + w, y + h);
    }

    private void text(double left, double top, double scale, int argb) {
        GL11.glPushMatrix();
        GL11.glTranslated(left, top, 0);
        GL11.glScaled(scale, scale, 1);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        font.drawStringWithShadow(label, 0, 0, argb);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glPopMatrix();
    }

    private void outline(int tint) {
        GuiUtil.rect(x, y, w, 1, tint);
        GuiUtil.rect(x, y + h - 1, w, 1, tint);
        GuiUtil.rect(x, y, 1, h, tint);
        GuiUtil.rect(x + w - 1, y, 1, h, tint);
    }

    private static void handle(int x, int y) {
        GuiUtil.frame(x - 3, y - 3, 7, 7, 0xFF142739, 0xFF72DFF5);
    }
}
