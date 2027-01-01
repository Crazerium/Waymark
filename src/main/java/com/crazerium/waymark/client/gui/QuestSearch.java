package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Task;
import com.crazerium.waymark.quest.reward.ChoiceReward;
import com.crazerium.waymark.quest.reward.CompleteQuestReward;
import com.crazerium.waymark.quest.reward.ItemReward;
import com.crazerium.waymark.quest.reward.KitReward;
import com.crazerium.waymark.quest.task.CraftTask;
import com.crazerium.waymark.quest.task.ItemFilter;
import com.crazerium.waymark.quest.task.ItemTask;
import com.crazerium.waymark.util.Ids;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Search original quests in book order. Links never contribute duplicate rows. */
@SideOnly(Side.CLIENT)
final class QuestSearch {

    enum Filter {

        ALL,
        AVAILABLE,
        STARTED,
        REWARDS,
        PINNED,
        ISSUES;

        final String key = "waymark.search.filter." + name().toLowerCase(Locale.ROOT);
    }

    private static final Pattern COLORS = Pattern.compile("[§&][0-9a-fk-or]", Pattern.CASE_INSENSITIVE);
    private final Map<Quest, Entry> index = new HashMap<>();
    private QuestBook book;
    private TeamProgress progress;
    private int bookVersion, progressVersion;
    private boolean editing;
    private String query;
    private Filter filter;
    private UUID viewer;
    private List<Quest> pins;
    private QuestDiagnostics diagnostics;
    private List<Quest> results = Collections.emptyList();

    private static String normalize(String text) {
        return COLORS.matcher(text)
            .replaceAll("")
            .toLowerCase(Locale.ROOT);
    }

    // Modded names can depend on missing NBT or a removed item. Keep the rest of the book searchable.
    static String name(Supplier<String> provider) {
        try {
            String value = provider.get();
            return value == null ? "" : value;
        } catch (RuntimeException e) {
            return "";
        }
    }

    static String title(Quest quest) {
        String title = name(quest::getDisplayTitle);
        return title.isEmpty() ? Ids.format(quest.getId()) : title;
    }

    private static final class Entry {

        final String title;
        final String text;

        Entry(Quest quest) {
            title = normalize(title(quest));
            StringBuilder details = new StringBuilder(
                quest.getChapter()
                    .getTitle());
            details.append('\n')
                .append(quest.getSubtitle());
            for (String line : quest.getDescription()) {
                String trimmed = line.trim();
                if (!trimmed.equalsIgnoreCase(DescriptionPages.PAGE_BREAK) && !trimmed.startsWith("{image:"))
                    details.append('\n')
                        .append(line);
            }
            for (Task task : quest.getTasks()) {
                details.append('\n')
                    .append(name(task::getDisplayTitle));
                if (task instanceof ItemTask) addFilter(details, ((ItemTask) task).getFilter());
                if (task instanceof CraftTask) addFilter(details, ((CraftTask) task).getFilter());
            }
            for (Reward reward : quest.getRewards()) {
                // A completion reward can point to a hidden quest. Do not index another quest's title here.
                if (reward instanceof CompleteQuestReward) continue;
                details.append('\n')
                    .append(name(reward::getTitle));
                if (reward instanceof ItemReward) addItem(details, ((ItemReward) reward).getItem());
                if (reward instanceof KitReward) {
                    for (java.util.List<ItemStack> kit : ((KitReward) reward).getKits())
                        for (ItemStack item : kit) addItem(details, item);
                } else if (reward instanceof ChoiceReward) {
                    for (ItemStack choice : ((ChoiceReward) reward).getChoices()) addItem(details, choice);
                }
            }
            text = normalize(details.toString());
        }

        private static void addFilter(StringBuilder details, ItemFilter filter) {
            details.append('\n')
                .append(filter.getOreDict());
            for (ItemStack stack : filter.getItems()) addItem(details, stack);
        }

        private static void addItem(StringBuilder details, ItemStack stack) {
            if (stack == null || stack.getItem() == null) return;
            details.append('\n')
                .append(name(stack::getDisplayName));
            String id = Item.itemRegistry.getNameForObject(stack.getItem());
            if (id != null) details.append('\n')
                .append(id);
        }

        boolean matches(String[] terms) {
            for (String term : terms) if (!title.contains(term) && !text.contains(term)) return false;
            return true;
        }
    }

    List<Quest> find(QuestBook current, TeamProgress team, boolean editMode, String input) {
        return find(current, team, editMode, input, Filter.ALL, null, Collections.emptyList());
    }

    List<QuestDiagnostics.Issue> issues(Quest quest) {
        return diagnostics == null ? Collections.emptyList() : diagnostics.issues(quest);
    }

    private boolean matchesFilter(Quest quest) {
        switch (filter) {
            case AVAILABLE:
                return progress.canProgress(quest);
            case STARTED:
                return !progress.isCompleted(quest) && QuestState.of(quest, progress) == QuestState.IN_PROGRESS;
            case REWARDS:
                return QuestState.hasUnclaimedReward(quest, progress, viewer);
            case PINNED:
                return pins.contains(quest);
            case ISSUES:
                return !issues(quest).isEmpty();
            default:
                return true;
        }
    }

    /** Pin snapshots are immutable. Progress changes affect visibility but do not invalidate item names or checks. */
    List<Quest> find(QuestBook current, TeamProgress team, boolean editMode, String input, Filter mode, UUID player,
        List<Quest> pinned) {
        if (current == null || team == null) return Collections.emptyList();
        if (!editMode && mode == Filter.ISSUES) return Collections.emptyList();
        if (book != current || bookVersion != current.getVersion()) {
            book = current;
            bookVersion = current.getVersion();
            index.clear();
            diagnostics = null;
        } else if ((mode == Filter.ISSUES || (team == progress && progressVersion == team.getVersion()))
            && editing == editMode
            && filter == mode
            && (mode != Filter.REWARDS || Objects.equals(viewer, player))
            && (mode != Filter.PINNED || pins == pinned)
            && input.equals(query)) {
                return results;
            }
        progress = team;
        progressVersion = team.getVersion();
        editing = editMode;
        query = input;
        filter = mode;
        viewer = player;
        pins = pinned;
        if (!editing) diagnostics = null;
        else if (mode == Filter.ISSUES && diagnostics == null) diagnostics = new QuestDiagnostics(book);
        String text = normalize(input).trim();
        String[] terms = text.split("\\s+");
        long id = text.startsWith("#") ? Ids.parse(text.substring(1))
            : text.length() == 16 ? Ids.parse(text) : Ids.NONE;
        List<Quest> exact = new ArrayList<>(), titles = new ArrayList<>(), other = new ArrayList<>();
        for (Quest quest : book.getAllQuests()) {
            if (!editing && !QuestState.isVisible(quest, team)) continue;
            if (!matchesFilter(quest)) continue;
            if (text.isEmpty() || quest.getId() == id) {
                exact.add(quest);
                continue;
            }
            Entry entry = index.computeIfAbsent(quest, Entry::new);
            if (entry.title.equals(text)) exact.add(quest);
            else if (entry.title.contains(text)) titles.add(quest);
            else if (entry.matches(terms)) other.add(quest);
        }
        exact.addAll(titles);
        exact.addAll(other);
        if (mode == Filter.ISSUES && text.isEmpty()) {
            // Within each severity keep the author's chapter and quest order.
            exact.sort((a, b) -> Boolean.compare(issues(a).get(0).warning, issues(b).get(0).warning));
        }
        results = exact;
        return results;
    }
}
