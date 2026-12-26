package com.crazerium.waymark.client;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.imageio.ImageIO;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;

import com.crazerium.waymark.Waymark;
import com.crazerium.waymark.network.MessageImageRequest;
import com.crazerium.waymark.network.MessageImageUpload;
import com.crazerium.waymark.network.WaymarkNetwork;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The server's quest images on this client: the list of names, and the pictures downloaded so far as textures. A
 * picture is requested from the server the first time something wants to draw it.
 */
@SideOnly(Side.CLIENT)
public final class ClientImages {

    public static final class Image {

        public final DynamicTexture texture;
        public final int width, height;

        Image(DynamicTexture texture, int width, int height) {
            this.texture = texture;
            this.width = width;
            this.height = height;
        }
    }

    private static List<String> index = new ArrayList<>();
    private static final Map<String, Image> loaded = new HashMap<>();
    private static final Set<String> requested = new HashSet<>();
    private static volatile int uploadId;
    private static volatile String uploadResult;

    private ClientImages() {}

    public static List<String> names() {
        return Collections.unmodifiableList(index);
    }

    public static void setIndex(List<String> names) {
        index = new ArrayList<>(names);
    }

    /** The picture, or null while it is still downloading (the first call starts the download). */
    public static Image get(String name) {
        Image image = loaded.get(name);
        if (image == null && index.contains(name) && requested.add(name))
            WaymarkNetwork.CHANNEL.sendToServer(new MessageImageRequest(name));
        return image;
    }

    public static void receive(String name, byte[] bytes) {
        requested.remove(name);
        try {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(bytes));
            if (picture == null) return;
            cache(name, picture);
        } catch (IOException e) {
            Waymark.LOG.warn("Could not read quest image {}", name, e);
        }
    }

    /** The server saves the upload unchanged, so the uploader already has the pixels when the receipt arrives. */
    public static void cache(String name, BufferedImage picture) {
        // In 1.7.10 TextureManager retains deleted dynamic textures, including their full pixel arrays.
        Image image = new Image(new DynamicTexture(picture), picture.getWidth(), picture.getHeight());
        Image previous = loaded.put(name, image);
        if (previous != null) previous.texture.deleteGlTexture();
    }

    public static int upload(PngUpload png) {
        int id = ++uploadId;
        uploadResult = null;
        for (MessageImageUpload part : MessageImageUpload.split(png.name, png.bytes, id))
            WaymarkNetwork.CHANNEL.sendToServer(part);
        return id;
    }

    public static void uploadFinished(int id, String savedName) {
        if (id == uploadId) uploadResult = savedName;
    }

    /** Null while pending, empty on failure, otherwise the exact name chosen by the server. */
    public static String uploadResult(int id) {
        return id == uploadId ? uploadResult : "";
    }

    /** Forgets everything from the last server, freeing the textures. */
    public static void clear() {
        // Disconnects are handled off the render thread; textures may only be freed on it.
        List<Image> textures = new ArrayList<>(loaded.values());
        Minecraft.getMinecraft()
            .func_152344_a(() -> { for (Image image : textures) image.texture.deleteGlTexture(); });
        loaded.clear();
        requested.clear();
        uploadId++;
        uploadResult = null;
        index = new ArrayList<>();
    }
}
