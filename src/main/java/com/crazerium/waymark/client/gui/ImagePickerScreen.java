package com.crazerium.waymark.client.gui;

import java.awt.Desktop;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.I18n;

import org.lwjgl.Sys;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.crazerium.waymark.Waymark;
import com.crazerium.waymark.client.ClientImages;
import com.crazerium.waymark.client.PngUpload;
import com.crazerium.waymark.quest.ChapterImage;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The server gallery and uploads for descriptions and chapter backgrounds. Descriptions can also use resource paths.
 */
@SideOnly(Side.CLIENT)
public class ImagePickerScreen extends GuiScreen {

    private static final int CELL = 52;

    private final GuiScreen parent;
    private final Consumer<String> onPick;
    private final boolean background;
    private int px, py, pw, ph, cols, gridTop, gridRows;
    private int scroll;
    private List<File> localFiles;
    private long nextFolderScan;
    private String status;
    private int statusColor;
    /** Set by the file dialog thread, picked up on the render thread. */
    private volatile File chosen;
    private volatile boolean dialogOpen;
    private int uploadId;
    private long uploadStarted;
    private volatile boolean preparing;
    private volatile PngUpload prepared;
    private volatile String prepareError;
    private boolean fromClipboard;
    private DynamicTexture preview;
    private PngUpload clipboard;
    private PngUpload uploading;

    /** {@code onPick} gets the description line to insert. */
    public ImagePickerScreen(GuiScreen parent, Consumer<String> onPick) {
        this(parent, onPick, false);
    }

    static ImagePickerScreen background(GuiScreen parent, Consumer<String> onPick) {
        return new ImagePickerScreen(parent, onPick, true);
    }

    private ImagePickerScreen(GuiScreen parent, Consumer<String> onPick, boolean background) {
        this.parent = parent;
        this.onPick = onPick;
        this.background = background;
    }

    private File uploadsDir() {
        return new File(mc.mcDataDir, "waymark_uploads");
    }

    private List<File> scanFolder() {
        File[] files = uploadsDir().listFiles(
            (d, n) -> n.toLowerCase()
                .endsWith(".png"));
        List<File> list = new ArrayList<>();
        if (files != null) {
            Arrays.sort(files);
            list.addAll(Arrays.asList(files));
        }
        return list;
    }

    @Override
    public void initGui() {
        pw = Math.min(420, width - 20);
        ph = height - 20;
        px = (width - pw) / 2;
        py = 10;
        cols = Math.max(1, (pw - 16) / CELL);
        gridTop = py + 24;
        gridRows = Math.max(1, (ph - 24 - 90) / CELL);
        localFiles = scanFolder();
        nextFolderScan = System.nanoTime() + 1_000_000_000L;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void updateScreen() {
        if (System.nanoTime() - nextFolderScan >= 0) {
            localFiles = scanFolder();
            nextFolderScan = System.nanoTime() + 1_000_000_000L;
        }
        File file = chosen;
        if (file != null && !dialogOpen) {
            chosen = null;
            prepare(file);
        }
        if (preparing) return;
        if (prepareError != null) {
            setStatus(I18n.format(prepareError), 0xFF7777);
            prepareError = null;
        }
        if (prepared != null) {
            PngUpload png = prepared;
            prepared = null;
            if (fromClipboard) {
                clipboard = png;
                preview = new DynamicTexture(png.preview);
            } else upload(png);
        }
        if (uploadId != 0) {
            String saved = ClientImages.uploadResult(uploadId);
            if (saved == null && System.nanoTime() - uploadStarted < 30_000_000_000L) return;
            uploadId = 0;
            PngUpload sent = uploading;
            uploading = null;
            if (saved == null) setStatus(I18n.format("waymark.images.timeout"), 0xFF7777);
            else if (!ChapterImage.validName(saved)) setStatus(I18n.format("waymark.images.failed"), 0xFF7777);
            else {
                ClientImages.cache(saved, sent.preview);
                if (background) pick(saved);
                else setStatus(I18n.format("waymark.images.uploaded") + " " + saved, 0x55FF55);
            }
        }
    }

    void pasteClipboard() {
        prepare(null);
    }

    /** Read only on a deliberate paste. A clipboard image stays local until the preview is accepted. */
    private void prepare(File file) {
        if (preparing || prepared != null || uploadId != 0 || clipboard != null || dialogOpen) return;
        preparing = true;
        fromClipboard = file == null;
        setStatus(I18n.format("waymark.images.preparing"), 0xFFCC66);
        Thread worker = new Thread(() -> {
            try {
                prepared = file == null ? PngUpload.fromClipboard(
                    Toolkit.getDefaultToolkit()
                        .getSystemClipboard()
                        .getContents(null))
                    : PngUpload.read(file);
            } catch (Exception e) {
                prepareError = file == null ? "waymark.images.no_clipboard" : "waymark.images.read_failed";
            } finally {
                preparing = false;
            }
        }, "Waymark PNG preparation");
        worker.setDaemon(true);
        worker.start();
    }

    private void upload(PngUpload png) {
        uploading = png;
        uploadStarted = System.nanoTime();
        uploadId = ClientImages.upload(png);
        setStatus(I18n.format("waymark.images.uploading", png.name), 0xFFCC66);
    }

    private void closePreview(boolean accept) {
        if (preview != null) preview.deleteGlTexture();
        preview = null;
        status = null;
        if (accept && clipboard != null) upload(clipboard);
        clipboard = null;
    }

    @Override
    public void onGuiClosed() {
        closePreview(false);
    }

    private void setStatus(String text, int color) {
        status = text;
        statusColor = color;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        drawDefaultBackground();
        GuiUtil.frame(px, py, pw, ph, 0xF0101018, 0xFF8090B0);
        if (clipboard != null) {
            int imageW = clipboard.preview.getWidth(), imageH = clipboard.preview.getHeight();
            double scale = Math.min((pw - 24.0) / imageW, (ph - 70.0) / imageH);
            double w = imageW * scale, h = imageH * scale;
            drawCenteredString(
                fontRendererObj,
                I18n.format("waymark.images.preview", imageW, imageH),
                width / 2,
                py + 10,
                0xFFFFFF);
            GuiUtil.picture(preview, px + (pw - w) / 2, py + 26 + (ph - 70 - h) / 2, w, h, 1);
            int by = py + ph - 26;
            GuiUtil.button(fontRendererObj, width / 2 - 106, by, 130, 16, I18n.format("waymark.images.send"), mx, my);
            GuiUtil.button(fontRendererObj, width / 2 + 28, by, 78, 16, I18n.format("gui.cancel"), mx, my);
            return;
        }
        fontRendererObj.drawStringWithShadow(I18n.format("waymark.images.heading"), px + 8, py + 8, 0xFFFFFF);

        // Server images.
        List<String> names = ClientImages.names();
        int maxScroll = Math.max(0, (names.size() + cols - 1) / cols - gridRows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        String hoveredName = null;
        for (int i = 0; i < cols * gridRows; i++) {
            int index = scroll * cols + i;
            if (index >= names.size()) break;
            int cx = px + 8 + (i % cols) * CELL, cy = gridTop + (i / cols) * CELL;
            boolean hover = GuiUtil.inside(mx, my, cx, cy, CELL - 4, CELL - 4);
            GuiUtil.frame(cx, cy, CELL - 4, CELL - 4, hover ? 0xFF303048 : 0xFF181820, hover ? 0xFFFFCC66 : 0xFF404860);
            drawThumbnail(names.get(index), cx + 2, cy + 2, CELL - 8);
            if (hover) hoveredName = names.get(index);
        }
        if (names.isEmpty())
            fontRendererObj.drawString(I18n.format("waymark.images.none"), px + 10, gridTop + 4, 0x808080);

        // Local uploads folder.
        int localTop = gridTop + gridRows * CELL + 4;
        fontRendererObj.drawString(I18n.format("waymark.images.folder"), px + 8, localTop, 0xC0C0C0);
        int lx = px + 8, ly = localTop + 12;
        for (File file : localFiles) {
            String label = GuiUtil.trim(fontRendererObj, file.getName(), 100);
            int bw = fontRendererObj.getStringWidth(label) + 10;
            if (lx + bw > px + pw - 8) {
                lx = px + 8;
                ly += 16;
            }
            if (ly > py + ph - 50) break;
            GuiUtil.button(fontRendererObj, lx, ly, bw, 14, label, mx, my);
            lx += bw + 4;
        }

        // Buttons.
        int by = py + ph - 22;
        String[] labels = buttonLabels();
        int bx = px + 8;
        for (String label : labels) {
            int bw = (pw - 28) / 4;
            GuiUtil.button(fontRendererObj, bx, by, bw, 16, GuiUtil.trim(fontRendererObj, label, bw - 4), mx, my);
            bx += bw + 4;
        }
        if (status != null)
            fontRendererObj.drawString(GuiUtil.trim(fontRendererObj, status, pw - 16), px + 8, by - 12, statusColor);

        super.drawScreen(mx, my, partialTicks);
        if (hoveredName != null)
            drawHoveringText(java.util.Collections.singletonList(hoveredName), mx, my, fontRendererObj);
    }

    private String[] buttonLabels() {
        return new String[] { I18n.format("waymark.images.file"), I18n.format("waymark.images.open_folder"),
            I18n.format(background ? "waymark.images.paste" : "waymark.images.texture_path"),
            I18n.format("gui.cancel") };
    }

    private void drawThumbnail(String name, int x, int y, int size) {
        ClientImages.Image image = ClientImages.get(name);
        if (image == null) {
            drawCenteredString(fontRendererObj, "...", x + size / 2, y + size / 2 - 4, 0x808080);
            return;
        }
        int w = size, h = size;
        if (image.width > image.height) h = Math.max(1, size * image.height / image.width);
        else w = Math.max(1, size * image.width / Math.max(1, image.height));
        int dx = x + (size - w) / 2, dy = y + (size - h) / 2;
        GuiUtil.picture(image.texture, dx, dy, w, h, 1);
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        if (button != 0) return;
        if (clipboard != null) {
            int by = py + ph - 26;
            if (GuiUtil.inside(mx, my, width / 2 - 106, by, 130, 16)) closePreview(true);
            else if (GuiUtil.inside(mx, my, width / 2 + 28, by, 78, 16)) closePreview(false);
            return;
        }
        if (preparing || prepared != null || uploadId != 0 || dialogOpen) {
            int bw = (pw - 28) / 4;
            if (GuiUtil.inside(mx, my, px + 8 + 3 * (bw + 4), py + ph - 22, bw, 16)) mc.displayGuiScreen(parent);
            return;
        }
        List<String> names = ClientImages.names();
        for (int i = 0; i < cols * gridRows; i++) {
            int index = scroll * cols + i;
            if (index >= names.size()) break;
            int cx = px + 8 + (i % cols) * CELL, cy = gridTop + (i / cols) * CELL;
            if (!GuiUtil.inside(mx, my, cx, cy, CELL - 4, CELL - 4)) continue;
            String name = names.get(index);
            if (background) {
                if (ChapterImage.validName(name)) pick(name);
                else setStatus(I18n.format("waymark.images.invalid_name"), 0xFF7777);
                return;
            }
            ClientImages.Image image = ClientImages.get(name);
            int width = image != null ? Math.min(image.width, 128) : 128;
            pick("{image:server:" + name + " width=" + width + "}");
            return;
        }

        int localTop = gridTop + gridRows * CELL + 4;
        int lx = px + 8, ly = localTop + 12;
        for (File file : localFiles) {
            String label = GuiUtil.trim(fontRendererObj, file.getName(), 100);
            int bw = fontRendererObj.getStringWidth(label) + 10;
            if (lx + bw > px + pw - 8) {
                lx = px + 8;
                ly += 16;
            }
            if (ly > py + ph - 50) break;
            if (GuiUtil.inside(mx, my, lx, ly, bw, 14)) {
                prepare(file);
                return;
            }
            lx += bw + 4;
        }

        int by = py + ph - 22;
        String[] labels = buttonLabels();
        int bx = px + 8;
        for (int i = 0; i < labels.length; i++) {
            int bw = (pw - 28) / 4;
            if (GuiUtil.inside(mx, my, bx, by, bw, 16)) {
                if (i == 0) openFileDialog();
                else if (i == 1) openFolder();
                else if (i == 2 && background) prepare(null);
                else if (i == 2) pick(DescriptionPages.IMAGE_TEMPLATE);
                else mc.displayGuiScreen(parent);
                return;
            }
            bx += bw + 4;
        }
    }

    private void pick(String line) {
        onPick.accept(line);
        mc.displayGuiScreen(parent);
    }

    /** The system file dialog, on its own thread so the game keeps drawing while it is open. */
    private void openFileDialog() {
        if (dialogOpen) return;
        if (GraphicsEnvironment.isHeadless()) {
            setStatus(I18n.format("waymark.images.no_dialog"), 0xFF5555);
            return;
        }
        dialogOpen = true;
        String title = I18n.format("waymark.images.upload");
        Thread thread = new Thread(() -> {
            try {
                FileDialog dialog = new FileDialog((Frame) null, title, FileDialog.LOAD);
                dialog.setFile("*.png");
                dialog.setVisible(true);
                if (dialog.getFile() != null) chosen = new File(dialog.getDirectory(), dialog.getFile());
            } catch (Throwable e) {
                Waymark.LOG.warn("File dialog failed", e);
            } finally {
                dialogOpen = false;
            }
        }, "Waymark file dialog");
        thread.setDaemon(true);
        thread.start();
    }

    private void openFolder() {
        File dir = uploadsDir();
        dir.mkdirs();
        try {
            Desktop.getDesktop()
                .open(dir);
        } catch (Throwable e) {
            Sys.openURL("file://" + dir.getAbsolutePath());
        }
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) scroll += wheel > 0 ? -1 : 1;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (clipboard != null) closePreview(false);
            else mc.displayGuiScreen(parent);
        } else if (isCtrlKeyDown() && key == Keyboard.KEY_V && !Keyboard.isRepeatEvent()) prepare(null);
    }
}
