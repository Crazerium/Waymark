package com.crazerium.waymark.server;

import java.io.File;
import java.io.IOException;
import java.util.Collection;

import com.crazerium.waymark.Waymark;
import com.crazerium.waymark.io.QuestBookStorage;
import com.crazerium.waymark.network.BookSync;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.EditHistory;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.util.Compression;

/** Holds the server's copy of the quest book, which is the source of truth for all clients. */
public final class ServerQuests {

    private static QuestBookStorage storage;
    private static File directory;
    private static boolean dedicatedBook;
    private static QuestBook book;
    private static EditHistory history;
    /** The book as gzipped JSON for clients, built on first use after each load. */
    private static byte[] syncData;

    private ServerQuests() {}

    /** A physical client, including LAN games, never loads the dedicated server's subdirectory. */
    public static void init(File configDir, boolean dedicated) {
        File normal = new File(configDir, "waymark");
        File restricted = new File(normal, "dedicated");
        dedicatedBook = dedicated && restricted.isDirectory();
        directory = dedicatedBook ? restricted : normal;
        storage = new QuestBookStorage(directory);
        ServerImages.init(directory);
    }

    static File directory() {
        return directory;
    }

    static boolean isDedicatedBook() {
        return dedicatedBook;
    }

    public static QuestBook get() {
        return book;
    }

    static EditHistory history() {
        return history;
    }

    public static void load() {
        book = storage.load();
        history = new EditHistory(book);
        syncData = null;
        ServerProgress.onBookLoaded(book);
    }

    public static byte[] syncData() {
        if (syncData == null) syncData = Compression.gzip(
            BookSync.write(book)
                .toString());
        return syncData;
    }

    /** A chapter file name for a new chapter that clashes neither with the book nor with any file on disk. */
    public static String freeFilename(String title) {
        String base = book.uniqueFilename(title);
        String name = base;
        for (int i = 2; storage.fileExists(name); i++) name = base + "_" + i;
        return name;
    }

    /** Saves the chapters an edit changed and refreshes everything derived from the book. */
    public static void onEdited(Collection<Chapter> changed) {
        syncData = null;
        ServerProgress.onBookLoaded(book);
        try {
            storage.saveChapters(book, changed);
        } catch (IOException e) {
            Waymark.LOG.error("Failed to save edited quests", e);
        }
    }

    public static void save() throws IOException {
        if (book != null) storage.save(book);
    }

    public static void unload() {
        ServerImages.clear();
        book = null;
        history = null;
        syncData = null;
    }
}
