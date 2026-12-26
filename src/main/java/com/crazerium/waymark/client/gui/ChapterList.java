package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.QuestBook;

/** One projection for drawing, hit testing, search and drag targets. Headers never become quest objects. */
final class ChapterList {

    static final class Row {

        final String group;
        final Chapter chapter;
        final int index;
        final List<Row> children = new ArrayList<>();

        Row(String group, Chapter chapter, int index) {
            this.group = group;
            this.chapter = chapter;
            this.index = index;
        }

        boolean header() {
            return chapter == null;
        }

        boolean hasReward(Set<Chapter> pending) {
            for (Row child : children) if (pending.contains(child.chapter)) return true;
            return false;
        }
    }

    private final Map<String, Boolean> expanded;
    private final List<Row> visible = new ArrayList<>();
    private final Map<String, Row> headers = new HashMap<>();
    private QuestBook book;
    private int version;

    ChapterList(Map<String, Boolean> expanded) {
        this.expanded = expanded;
    }

    void refresh(QuestBook next) {
        if (book == next && version == next.getVersion()) return;
        book = next;
        version = next.getVersion();
        headers.clear();
        List<Row> roots = new ArrayList<>();
        List<Chapter> chapters = next.getChapters();
        for (int i = 0; i < chapters.size(); i++) {
            Chapter c = chapters.get(i);
            String name = c.getGroup();
            if (name.isEmpty()) {
                roots.add(new Row(name, c, i));
                continue;
            }
            Row header = headers.get(name);
            if (header == null) {
                header = new Row(name, null, i);
                expanded.putIfAbsent(name, headers.isEmpty());
                headers.put(name, header);
                roots.add(header);
            }
            header.children.add(new Row(name, c, i));
        }
        visible.clear();
        for (Row row : roots) {
            visible.add(row);
            if (row.header() && isOpen(row.group)) visible.addAll(row.children);
        }
    }

    boolean contains(String name) {
        return headers.containsKey(name);
    }

    boolean isOpen(String name) {
        return Boolean.TRUE.equals(expanded.get(name));
    }

    void setOpen(String name, boolean open) {
        if (name.isEmpty()) return;
        expanded.put(name, open);
        version = -1;
        if (book != null) refresh(book);
    }

    List<Row> rows() {
        return Collections.unmodifiableList(visible);
    }

    Row at(int index) {
        return index < 0 || index >= visible.size() ? null : visible.get(index);
    }

    int reveal(Chapter target) {
        refresh(target.getBook());
        if (!isOpen(target.getGroup())) setOpen(target.getGroup(), true);
        for (int i = 0; i < visible.size(); i++) if (visible.get(i).chapter == target) return i;
        return -1;
    }
}
