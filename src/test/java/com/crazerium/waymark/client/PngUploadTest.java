package com.crazerium.waymark.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.crazerium.waymark.server.ServerImages;

class PngUploadTest {

    private Transferable contents(DataFlavor flavor, Object data) {
        return new Transferable() {

            public DataFlavor[] getTransferDataFlavors() {
                return new DataFlavor[] { flavor };
            }

            public boolean isDataFlavorSupported(DataFlavor type) {
                return type.equals(flavor);
            }

            public Object getTransferData(DataFlavor type) throws UnsupportedFlavorException {
                if (!isDataFlavorSupported(type)) throw new UnsupportedFlavorException(type);
                return data;
            }
        };
    }

    @Test
    void acceptsABitmapOrASingleCopiedPng(@TempDir File directory) throws Exception {
        BufferedImage image = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
        File file = new File(directory, "sky.png");
        ImageIO.write(image, "png", file);
        PngUpload bitmap = PngUpload.fromClipboard(contents(DataFlavor.imageFlavor, image));
        assertEquals("clipboard.png", bitmap.name);
        PngUpload copied = PngUpload
            .fromClipboard(contents(DataFlavor.javaFileListFlavor, Collections.singletonList(file)));
        assertEquals(file.getName(), copied.name);
        assertArrayEquals(Files.readAllBytes(file.toPath()), copied.bytes);
        assertThrows(
            IOException.class,
            () -> PngUpload.fromClipboard(contents(DataFlavor.javaFileListFlavor, Arrays.asList(file, file))));
        assertThrows(
            UnsupportedFlavorException.class,
            () -> PngUpload.fromClipboard(contents(DataFlavor.stringFlavor, "some text")));
    }

    @Test
    void downscalesProportionallyWithoutChangingSource(@TempDir File directory) throws IOException {
        File file = new File(directory, "Map.PNG");
        BufferedImage image = new BufferedImage(2048, 1024, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 32; x++) for (int y = 0; y < 32; y++) image.setRGB(x, y, 0x80FF0000);
        ImageIO.write(image, "png", file);
        byte[] before = Files.readAllBytes(file.toPath());
        PngUpload upload = PngUpload.read(file);
        assertEquals("Map.PNG", upload.name);
        assertEquals(1024, upload.preview.getWidth());
        assertEquals(512, upload.preview.getHeight());
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(upload.bytes));
        assertEquals(0x80FF0000, decoded.getRGB(5, 5));
        assertEquals(0, decoded.getRGB(100, 100));
        assertArrayEquals(before, Files.readAllBytes(file.toPath()));
    }

    @Test
    void smallPngKeepsItsPaletteAndOriginalBytes(@TempDir File directory) throws IOException {
        File file = new File(directory, "palette.png");
        ImageIO.write(new BufferedImage(32, 16, BufferedImage.TYPE_BYTE_INDEXED), "png", file);
        assertArrayEquals(Files.readAllBytes(file.toPath()), PngUpload.read(file).bytes);
        Files.write(file.toPath(), new byte[] { 1, 2, 3 });
        assertThrows(IOException.class, () -> PngUpload.read(file));
    }

    @Test
    void noisyClipboardImageFitsBothServerLimits() throws IOException {
        BufferedImage source = new BufferedImage(700, 700, BufferedImage.TYPE_INT_ARGB);
        Random random = new Random(123);
        for (int y = 0; y < 700; y++) for (int x = 0; x < 700; x++) source.setRGB(x, y, random.nextInt());
        PngUpload upload = PngUpload.prepare("clipboard.png", source);
        assertTrue(upload.bytes.length <= ServerImages.MAX_BYTES);
        assertTrue(upload.preview.getWidth() < source.getWidth());
        assertEquals(
            upload.preview.getHeight(),
            ImageIO.read(new ByteArrayInputStream(upload.bytes))
                .getHeight());
        assertThrows(IOException.class, () -> PngUpload.prepare("clipboard.png", null));
    }
}
