package com.crazerium.waymark.client;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Personal client options, kept in config/waymark-client.cfg (separate from the server's quests). */
@SideOnly(Side.CLIENT)
public final class ClientSettings {

    private static final String BOOK = "book";
    private static final String PIN_CHAPTERS = "pinChapterList";

    private static Configuration config;
    private static File templateFile;
    private static boolean pinChapters;
    private static HudPlacement hud = HudPlacement.DEFAULT;

    public enum HudOption {

        VISIBLE("visible", true),
        COMPACT("compact", false),
        TRANSLUCENT("translucent", false);

        private final String key;
        private boolean enabled;

        HudOption(String key, boolean enabled) {
            this.key = key;
            this.enabled = enabled;
        }

        public boolean enabled() {
            return enabled;
        }

        public void toggle() {
            enabled = !enabled;
            if (config == null) return;
            config.get("hud", key, enabled)
                .set(enabled);
            config.save();
        }
    }

    private ClientSettings() {}

    public static void load(File configDir) {
        templateFile = new File(configDir, "waymark-templates.json");
        config = new Configuration(new File(configDir, "waymark-client.cfg"));
        for (HudOption option : HudOption.values()) option.enabled = config.get("hud", option.key, option.enabled)
            .getBoolean();
        hud = HudPlacement.read(config);
        pinChapters = config.getBoolean(
            PIN_CHAPTERS,
            BOOK,
            false,
            "Keep the chapter list open next to the quest map. When false it folds into a strip of icons and opens on hover.");
        if (config.hasChanged()) config.save();
    }

    public static HudPlacement hudPlacement() {
        return hud;
    }

    public static void saveHudPlacement(HudPlacement placement) {
        hud = placement;
        if (config == null) return;
        hud.write(config);
        config.save();
    }

    public static boolean isChapterListPinned() {
        return pinChapters;
    }

    public static File templateFile() {
        return templateFile;
    }

    static String[] pins(String profile) {
        return config == null || !config.hasKey("tracked", profile) ? new String[0]
            : config.get("tracked", profile, new String[0])
                .getStringList();
    }

    static void savePins(String profile, String[] ids) {
        if (config == null) return;
        config.get("tracked", profile, new String[0])
            .set(ids);
        config.save();
    }

    public static void setChapterListPinned(boolean pinned) {
        pinChapters = pinned;
        if (config == null) return;
        config.get(BOOK, PIN_CHAPTERS, false)
            .set(pinned);
        config.save();
    }
}
