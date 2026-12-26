package com.crazerium.waymark.client;

import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.crazerium.waymark.server.ServerImages;

/** Prepare a local image for the existing server limits without touching the original file. */
public final class PngUpload {

    public final String name;
    public final BufferedImage preview;
    public final byte[] bytes;

    private PngUpload(String name, BufferedImage preview, byte[] bytes) {
        this.name = name;
        this.preview = preview;
        this.bytes = bytes;
    }

    /** A copied PNG file keeps its original alpha channel even if the clipboard also offers a bitmap. */
    public static PngUpload fromClipboard(Transferable contents) throws IOException, UnsupportedFlavorException {
        if (contents == null) throw new IOException("Empty clipboard");
        if (contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
            List<?> files = (List<?>) contents.getTransferData(DataFlavor.javaFileListFlavor);
            if (files.size() != 1 || !(files.get(0) instanceof File)) throw new IOException("Expected one PNG");
            return read((File) files.get(0));
        }
        return prepare("clipboard.png", (Image) contents.getTransferData(DataFlavor.imageFlavor));
    }

    public static PngUpload read(File file) throws IOException {
        if (!file.getName()
            .toLowerCase(Locale.ROOT)
            .endsWith(".png")) throw new IOException("Expected a PNG");
        ImageReader reader = ImageIO.getImageReadersByFormatName("png")
            .next();
        try (ImageInputStream input = ImageIO.createImageInputStream(file)) {
            if (input == null) throw new IOException("Cannot open PNG");
            reader.setInput(input, true, true);
            int longest = Math.max(reader.getWidth(0), reader.getHeight(0));
            // Downsample very large backgrounds while decoding so a full-size raster is never needed.
            int step = Math.max(1, (int) Math.ceil(longest / (2.0 * ServerImages.MAX_SIZE)));
            ImageReadParam params = reader.getDefaultReadParam();
            params.setSourceSubsampling(step, step, 0, 0);
            BufferedImage image = reader.read(0, params);
            if (longest <= ServerImages.MAX_SIZE && file.length() <= ServerImages.MAX_BYTES) {
                return new PngUpload(file.getName(), image, Files.readAllBytes(file.toPath()));
            }
            return prepare(file.getName(), image);
        } finally {
            reader.dispose();
        }
    }

    public static PngUpload prepare(String name, Image source) throws IOException {
        if (source == null) throw new IOException("No image data");
        int w = source.getWidth(null), h = source.getHeight(null);
        if (w <= 0 || h <= 0) throw new IOException("Invalid image dimensions");
        double scale = Math.min(1, (double) ServerImages.MAX_SIZE / Math.max(w, h));
        while (true) {
            int width = Math.max(1, (int) Math.round(w * scale));
            int height = Math.max(1, (int) Math.round(h * scale));
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                if (!g.drawImage(source, 0, 0, width, height, null)) throw new IOException("Incomplete image");
            } finally {
                g.dispose();
            }
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            if (!ImageIO.write(image, "png", data)) throw new IOException("No PNG encoder");
            if (data.size() <= ServerImages.MAX_BYTES) return new PngUpload(name, image, data.toByteArray());
            scale *= 0.8;
        }
    }
}
