package com.crazerium.waymark.client.gui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.crazerium.waymark.client.ClientEvents;
import com.crazerium.waymark.client.ClientQuests;
import com.crazerium.waymark.client.ClientSettings;
import com.crazerium.waymark.client.ClientSettings.HudOption;
import com.crazerium.waymark.client.HudPlacement;
import com.crazerium.waymark.client.QuestState;
import com.crazerium.waymark.client.QuestTemplates;
import com.crazerium.waymark.client.QuestTracker;
import com.crazerium.waymark.client.compat.Recipes;
import com.crazerium.waymark.compat.AppEng;
import com.crazerium.waymark.network.MessageMeUnbind;
import com.crazerium.waymark.network.MessageTrackedQuests;
import com.crazerium.waymark.network.WaymarkNetwork;
import com.crazerium.waymark.progress.TeamProgress;
import com.crazerium.waymark.quest.BookEdits;
import com.crazerium.waymark.quest.Chapter;
import com.crazerium.waymark.quest.ChapterImage;
import com.crazerium.waymark.quest.LineStyle;
import com.crazerium.waymark.quest.MapDecoration;
import com.crazerium.waymark.quest.Quest;
import com.crazerium.waymark.quest.QuestBook;
import com.crazerium.waymark.quest.QuestLayout;
import com.crazerium.waymark.quest.QuestLink;
import com.crazerium.waymark.quest.QuestObject;
import com.crazerium.waymark.quest.QuestSetting;
import com.crazerium.waymark.quest.QuestShape;
import com.crazerium.waymark.quest.Reward;
import com.crazerium.waymark.quest.Visibility;
import com.crazerium.waymark.quest.reward.ChoiceReward;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The quest book: chapter list on the left, a pannable and zoomable map of the chapter's quests on the right. */
@SideOnly(Side.CLIENT)
public class QuestBookScreen extends GuiScreen {

    private static final int MARGIN = 8;
    private static final int HEADER = 18;

    private int listWidth() {
        return Math.max(110, Math.min(160, width / 4));
    }

    /** Width of the folded chapter list: just the chapter icons. */
    private static final int LIST_COLLAPSED = 24;
    private static final int ROW = 18;
    private static final int CATALOG_BUTTON = 28;
    /** Screen pixels per quest position unit at zoom 1. */
    static final int GRID = 28;
    /** Node size in pixels for a size 1 quest at zoom 1. */
    private static final int NODE = 22;
    private static final double MIN_ZOOM = 0.25, MAX_ZOOM = 3;

    // Kept between openings so the book reopens where the player left it.
    private static long lastChapterId;
    private static final Map<Long, double[]> savedViews = new HashMap<>();
    private static final Map<String, Boolean> openGroups = new HashMap<>();
    private final ChapterList chapterList = new ChapterList(openGroups);

    public static void clearViews() {
        lastChapterId = 0;
        savedViews.clear();
        openGroups.clear();
    }

    private Chapter chapter;
    private double panX, panY, zoom = 1;
    private int listScroll;
    private QuestView questView;
    private QuestSearchScreen search;
    private long highlightedQuest, highlightUntil;

    /** What a held left mouse button on the map is doing. */
    private enum Drag {
        NONE,
        PAN,
        /** Edit mode: moving a quest or link. */
        MOVE,
        /** Edit mode: Ctrl+drag from a quest to another to toggle a dependency. */
        CONNECT,
        /** Ctrl+drag starting on empty space selects original quests inside the rectangle. */
        SELECT,
        ART,
        ITEM,
        PAINT,
        /** Edit mode: dragging a chapter in the list to a new position. */
        CHAPTER
    }

    private static boolean editMode;
    private Drag drag = Drag.NONE;
    private final DragPosition pointer = new DragPosition();
    private Node dragNode;
    private final DecorationEditor art = new DecorationEditor(this);
    private final DependencyPath linePath = new DependencyPath();
    private QuestBrush brush;
    private List<Node> paintNodes;
    private QuestItemPanel itemPanel;
    private int catalogX = -1;
    private ItemStack draggedItem;
    private int itemCount;
    /** A Ctrl-drag ending on empty space reserves this position until an item is picked. */
    private Node pendingFrom;
    private double pendingX, pendingY;
    private final Set<Quest> selected = new LinkedHashSet<>();
    /** The first entry is the anchor placed at the paste position. References stay local to this book screen. */
    private final List<Quest> clipboard = new ArrayList<>();
    private ContextMenu menu;
    private QuestBook cachedBook;
    private TeamProgress cachedProgress;
    private int cachedBookVersion = -1, cachedProgressVersion = -1;
    private final java.util.Set<Chapter> claimableChapters = new java.util.HashSet<>();
    private boolean anyClaimable;
    private TextPrompt prompt;
    /** Edit mode: index of the chapter being dragged in the list. */
    private int dragChapter;
    /** Edit mode: the quest copied with "Copy as link", pasted as a link into another chapter. */
    private static long linkClipboard;
    private int editButtonX, editButtonW;
    private int claimAllX, claimAllW;

    private List<String> tooltip;
    private ItemStack tooltipStack;
    /** The item under the mouse this frame (a task, reward or quest icon), for the R/U recipe keys. */
    private ItemStack hoveredStack;
    private int tooltipX, tooltipY;

    private int listX, listY, listH, canvasX, canvasY, canvasW, canvasH;
    /** Current width of the chapter list; it animates between folded and open when not pinned. */
    private int listW = LIST_COLLAPSED;
    private int pinX, searchX, backgroundX = -1;
    private int trackingX = -1;

    @Override
    public void initGui() {
        listX = MARGIN;
        listY = MARGIN + HEADER;
        listH = height - listY - MARGIN;
        boolean pinned = ClientSettings.isChapterListPinned();
        // A pinned list takes its own column; an unpinned one only keeps its folded strip and opens over the map.
        if (pinned) listW = listWidth();
        int right = width - MARGIN;
        if (itemPanel != null) {
            itemPanel.blur();
            right = itemPanel.layout(fontRendererObj, right, listY, listH);
        }
        layoutCanvas(listX + (pinned ? listWidth() : LIST_COLLAPSED) + 4, listY, right, height - MARGIN);
        if (questView != null) questView.layout();
    }

    void layoutCanvas(int left, int top, int right, int bottom) {
        canvasX = left;
        canvasY = top;
        canvasW = right - left;
        canvasH = bottom - top;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    FontRenderer font() {
        return fontRendererObj;
    }

    void showTooltip(List<String> lines, int x, int y) {
        tooltip = lines;
        tooltipX = x;
        tooltipY = y;
    }

    void setHoveredStack(ItemStack stack) {
        hoveredStack = stack;
    }

    /** A tooltip line about the R/U keys, or null when no recipe viewer is installed. */
    static String recipeHint() {
        return Recipes.available() ? "§8" + I18n.format("waymark.gui.recipe_keys") : null;
    }

    void showItemTooltip(ItemStack stack, int x, int y) {
        tooltipStack = stack;
        tooltipX = x;
        tooltipY = y;
    }

    void openQuest(Quest quest) {
        questView = new QuestView(this, quest);
    }

    private void openSearch(boolean checkBook) {
        if (ClientQuests.getBook() == null || ClientQuests.getProgress() == null) return;
        if (search == null) search = new QuestSearchScreen(this, false, this::locateQuest);
        search.prepare(checkBook && isEditing());
        mc.displayGuiScreen(search);
    }

    private void locateQuest(Quest quest, boolean details) {
        closeQuest();
        selectChapter(quest.getChapter());
        int index = chapterList.reveal(chapter);
        listScroll = Math.max(0, index * ROW - (listH - ROW) / 2);
        zoom = Math.max(1, zoom);
        panX = -quest.getX() * GRID * zoom;
        panY = -quest.getY() * GRID * zoom;
        highlightedQuest = quest.getId();
        highlightUntil = System.currentTimeMillis() + 2500;
        if (details) openQuest(quest);
        playClick();
    }

    String trackingHint(Quest quest) {
        if (QuestTracker.pinned(quest)) return "§6" + I18n.format("waymark.hud.unpin");
        if (QuestTracker.full()) return "§c" + I18n.format("waymark.hud.full", MessageTrackedQuests.LIMIT);
        return "§b" + I18n.format("waymark.hud.pin");
    }

    void toggleTracking(Quest quest, int x, int y) {
        if (!QuestTracker.eligible(quest)) return;
        if (QuestTracker.full() && !QuestTracker.pinned(quest)) openTrackingMenu(x, y);
        else QuestTracker.toggle(quest);
    }

    void openTrackingMenu(int x, int y) {
        menu = new ContextMenu(x, y);
        for (Quest q : QuestTracker.quests()) {
            String title = GuiUtil
                .trim(fontRendererObj, GuiUtil.colorCodes(QuestSearch.title(q)), Math.min(196, width - 40));
            menu.add(q.getIcon(), title, () -> {
                Quest current = ClientQuests.getBook()
                    .getQuest(q.getId());
                if (QuestTracker.eligible(current)) locateQuest(current, true);
            });
        }
        menu.add("§6" + I18n.format("waymark.hud.adjust"), () -> mc.displayGuiScreen(new HudEditorScreen(this)));
        hudOption(HudOption.VISIBLE, "waymark.hud.hide", "waymark.hud.show");
        hudOption(HudOption.COMPACT, "waymark.hud.expand", "waymark.hud.compact");
        HudPlacement placement = ClientSettings.hudPlacement();
        menu.add(
            "§b" + I18n.format(placement.right() ? "waymark.hud.left" : "waymark.hud.right"),
            () -> ClientSettings.saveHudPlacement(HudPlacement.corner(!placement.right(), placement.scale)));
        hudOption(HudOption.TRANSLUCENT, "waymark.hud.dark", "waymark.hud.light");
        if (!QuestTracker.quests()
            .isEmpty())
            menu.addDangerous(
                I18n.format("waymark.hud.clear"),
                I18n.format("waymark.hud.confirm"),
                QuestTracker::unpinAll);
    }

    private void hudOption(HudOption option, String on, String off) {
        menu.add("§b" + I18n.format(option.enabled() ? on : off), () -> QuestTracker.toggleOption(option));
    }

    static boolean isEditing() {
        return editMode && ClientQuests.canEdit();
    }

    void editQuest(Quest quest) {
        questView = null;
        mc.displayGuiScreen(new QuestEditScreen(this, quest));
    }

    void openMenu(ContextMenu contextMenu) {
        menu = contextMenu;
    }

    void openPrompt(String heading, String value, java.util.function.Consumer<String> onAccept) {
        prompt = new TextPrompt(fontRendererObj, width, height, heading, value, onAccept);
    }

    void openArtPrompt(String heading, String value, java.util.function.Consumer<String> onAccept) {
        prompt = new TextPrompt(fontRendererObj, width, height, heading, value, MapDecoration.MAX_TEXT, onAccept);
    }

    void templateName(String initial, java.util.function.Consumer<String> accept) {
        prompt = new TextPrompt(
            fontRendererObj,
            width,
            height,
            I18n.format("waymark.template.name"),
            initial,
            QuestTemplates.NAME_LIMIT,
            value -> {
                String name = value.trim();
                if (name.isEmpty()) ClientQuests.editorMessage("waymark.template.blank");
                else accept.accept(name);
            });
        prompt.selectAll();
    }

    @Override
    public void updateScreen() {
        if (prompt != null) prompt.tick();
        if (itemPanel != null) itemPanel.tick();
    }

    void closeQuest() {
        questView = null;
    }

    void playClick() {
        mc.getSoundHandler()
            .playSound(PositionedSoundRecord.func_147674_a(new ResourceLocation("gui.button.press"), 1.0F));
    }

    /** A restored chapter has new objects with the same ids. Keep the current view instead of centering it again. */
    private void refresh(QuestBook book) {
        chapterList.refresh(book);
        if (book == cachedBook && book.getVersion() == cachedBookVersion) return;
        QuestObject found = book.get(chapter == null ? lastChapterId : chapter.getId());
        if (chapter != null && found instanceof Chapter) {
            boolean wasLocked = chapter.lockedBy() != null;
            chapter = (Chapter) found;
            if (wasLocked && chapter.lockedBy() == null) centerView();
        } else {
            selectChapter(
                found instanceof Chapter ? (Chapter) found
                    : book.getChapters()
                        .isEmpty() ? null
                            : book.getChapters()
                                .get(0));
        }
        if (questView != null) {
            Quest quest = book.getQuest(questView.quest.getId());
            if (quest != questView.quest) questView = quest != null ? new QuestView(this, quest) : null;
        }
    }

    private void selectChapter(Chapter next) {
        saveView();
        cancelDrag();
        selected.clear();
        chapter = next;
        if (next == null) return;
        lastChapterId = next.getId();
        double[] view = savedViews.get(next.getId());
        if (view != null) {
            panX = view[0];
            panY = view[1];
            zoom = view[2];
        } else {
            centerView();
        }
    }

    private void saveView() {
        if (chapter != null) savedViews.put(chapter.getId(), new double[] { panX, panY, zoom });
    }

    /** Something drawn on the map: one of the chapter's quests, or a link to a quest from another chapter. */
    private static final class Node {

        final Quest quest;
        final double x, y;
        double size;
        final boolean link;
        /** Index in the chapter's link list, or -1 for a quest. */
        final int linkIndex;
        final QuestState state;
        QuestShape shape;
        int border;

        Node(Quest quest, double x, double y, double size, int linkIndex) {
            this.quest = quest;
            this.x = x;
            this.y = y;
            this.size = size;
            this.link = linkIndex >= 0;
            this.linkIndex = linkIndex;
            this.state = QuestState.of(quest);
            this.shape = quest.getShape();
            this.border = quest.getBorderColor();
        }

        boolean sameAs(Node other) {
            return other != null && other.quest == quest && other.linkIndex == linkIndex;
        }
    }

    /**
     * Visible nodes of the open chapter, quests first and links after. In edit mode hidden quests are included too,
     * and the node being dragged is placed under the mouse.
     */
    private List<Node> nodes() {
        List<Node> nodes = new ArrayList<>();
        if (chapter == null) return nodes;
        for (Quest q : chapter.getQuests()) addNode(nodes, new Node(q, q.getX(), q.getY(), q.getSize(), -1));
        List<QuestLink> links = chapter.getLinks();
        for (int i = 0; i < links.size(); i++) {
            QuestLink link = links.get(i);
            Quest q = link.getQuest();
            if (q != null) addNode(nodes, new Node(q, link.getX(), link.getY(), link.getSize(), i));
        }
        return nodes;
    }

    private void addNode(List<Node> nodes, Node node) {
        if (node.state == QuestState.HIDDEN && !editMode) return;
        if (!node.link && menu instanceof AlignmentMenu) {
            QuestLayout.Position pos = ((AlignmentMenu) menu).preview.get(node.quest);
            if (pos != null) node = new Node(node.quest, pos.x, pos.y, node.size, -1);
        }
        if (drag == Drag.MOVE && pointer.moved && (node.sameAs(dragNode) || isSelected(node))) {
            double dx = dragOffset(dragNode.x, pointer.x - pointer.startX);
            double dy = dragOffset(dragNode.y, pointer.y - pointer.startY);
            node = new Node(node.quest, node.x + dx, node.y + dy, node.size, node.linkIndex);
        }
        if (drag == Drag.ART && !node.link && art.carries(node.quest))
            node = new Node(node.quest, node.x + art.dx(), node.y + art.dy(), node.size, -1);
        if (menu instanceof QuestStyleMenu) {
            QuestStyleMenu style = (QuestStyleMenu) menu;
            if (style.targets(node.quest)) {
                if (style.shape != null) node.shape = style.shape;
                if (style.border != null) node.border = style.border;
            }
        }
        nodes.add(node);
    }

    private boolean isSelected(Node node) {
        if (drag == Drag.SELECT && pointer.moved) return insideSelection(node, pointer.x, pointer.y);
        return !node.link && selected.contains(node.quest);
    }

    private boolean insideSelection(Node node, int mx, int my) {
        if (node.link) return false;
        double x = screenX(node), y = screenY(node);
        return x >= Math.min(pointer.startX, mx) && x <= Math.max(pointer.startX, mx)
            && y >= Math.min(pointer.startY, my)
            && y <= Math.max(pointer.startY, my);
    }

    private double dragOffset(double origin, int pixels) {
        return snap(origin + pixels / (GRID * zoom)) - origin;
    }

    private void cancelDrag() {
        art.cancel();
        if (brush != null) brush.cancel();
        paintNodes = null;
        drag = Drag.NONE;
        dragNode = null;
        draggedItem = null;
        pendingFrom = null;
        pointer.begin(0, 0);
    }

    /** Stale selections must never turn a drop into a partial move after another editor changed the book. */
    private void refreshSelection(QuestBook book) {
        if (book == cachedBook && book.getVersion() == cachedBookVersion) return;
        cancelDrag();
        if (menu instanceof AlignmentMenu || menu instanceof DecorationEditor.StyleMenu
            || menu instanceof QuestStyleMenu
            || menu instanceof LineStyleMenu
            || menu instanceof TemplateMenu) menu = null;
        if (book != cachedBook) {
            brush = null;
            selected.clear();
            clipboard.clear();
            art.clearCopy();
            return;
        }
        if (!selected.isEmpty()) {
            List<Quest> previous = new ArrayList<>(selected);
            selected.clear();
            for (Quest q : previous) {
                Quest current = book.getQuest(q.getId());
                if (current == null || current.getChapter() != chapter) {
                    selected.clear();
                    break;
                }
                selected.add(current);
            }
        }
        if (!clipboard.isEmpty()) {
            clipboard.replaceAll(q -> book.getQuest(q.getId()));
            if (clipboard.contains(null)) {
                clipboard.clear();
                return;
            }
            Chapter source = clipboard.get(0)
                .getChapter();
            if (clipboard.stream()
                .anyMatch(q -> q.getChapter() != source)) clipboard.clear();
        }
    }

    double worldX(int mx) {
        return (mx - canvasX - canvasW / 2.0 - panX) / (GRID * zoom);
    }

    double worldY(int my) {
        return (my - canvasY - canvasH / 2.0 - panY) / (GRID * zoom);
    }

    /** Positions snap to half a grid cell; holding Shift places freely. */
    private static double snap(double v) {
        if (isShiftKeyDown()) return Math.round(v * 100) / 100.0;
        return Math.round(v * 2) / 2.0;
    }

    private void centerView() {
        zoom = 1;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (Node n : nodes()) {
            minX = Math.min(minX, n.x);
            maxX = Math.max(maxX, n.x);
            minY = Math.min(minY, n.y);
            maxY = Math.max(maxY, n.y);
        }
        if (minX > maxX && chapter != null) {
            for (MapDecoration item : chapter.getDecorations()) {
                minX = Math.min(minX, Math.min(item.x, item.x + item.w));
                maxX = Math.max(maxX, Math.max(item.x, item.x + item.w));
                minY = Math.min(minY, Math.min(item.y, item.y + item.h));
                maxY = Math.max(maxY, Math.max(item.y, item.y + item.h));
            }
            for (ChapterImage layer : chapter.getBackgrounds()) {
                minX = Math.min(minX, layer.x);
                maxX = Math.max(maxX, layer.x);
                minY = Math.min(minY, layer.y);
                maxY = Math.max(maxY, layer.y);
            }
        }
        if (minX > maxX) {
            panX = panY = 0;
            return;
        }
        panX = -(minX + maxX) / 2 * GRID;
        panY = -(minY + maxY) / 2 * GRID;
    }

    private double screenX(Node n) {
        return mapX(n.x);
    }

    private double screenY(Node n) {
        return mapY(n.y);
    }

    double mapX(double x) {
        return canvasX + canvasW / 2.0 + panX + x * mapScale();
    }

    double mapY(double y) {
        return canvasY + canvasH / 2.0 + panY + y * mapScale();
    }

    double mapScale() {
        return GRID * zoom;
    }

    boolean inView(double x, double y, double tx, double ty) {
        return mapX(Math.max(x, tx)) >= canvasX - 20 && mapX(Math.min(x, tx)) <= canvasX + canvasW + 20
            && mapY(Math.max(y, ty)) >= canvasY - 20
            && mapY(Math.min(y, ty)) <= canvasY + canvasH + 20;
    }

    void panBy(int dx, int dy) {
        panX += dx;
        panY += dy;
    }

    private int halfSize(Node n) {
        return Math.max(4, (int) Math.round(NODE * n.size * zoom / 2));
    }

    private Node nodeAt(List<Node> nodes, int mx, int my) {
        if (!GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH)) return null;
        for (int i = nodes.size() - 1; i >= 0; i--) {
            Node n = nodes.get(i);
            int half = halfSize(n);
            if (MapArt.hit(n.shape, n.state, half, mx - Math.round(screenX(n)), my - Math.round(screenY(n)))) return n;
        }
        return null;
    }

    private Quest questAt(int mx, int my) {
        Node n = nodeAt(nodes(), mx, my);
        return n != null ? n.quest : null;
    }

    @Override
    public void drawScreen(int mx, int my, float partialTicks) {
        tooltip = null;
        tooltipStack = null;
        hoveredStack = null;
        drawDefaultBackground();
        fontRendererObj.drawStringWithShadow(I18n.format("waymark.gui.title"), MARGIN, MARGIN + 4, 0xFFFFFF);
        pinX = MARGIN + fontRendererObj.getStringWidth(I18n.format("waymark.gui.title")) + 6;
        searchX = pinX + (AppEng.available() ? 38 : 16);

        QuestBook book = ClientQuests.getBook();
        if (book == null || ClientQuests.getProgress() == null) {
            drawCenteredString(fontRendererObj, I18n.format("waymark.gui.loading"), width / 2, height / 2, 0xAAAAAA);
            return;
        }
        refresh(book);
        // GUI mouse events arrive on client ticks. The renderer already has this frame's cursor position.
        updateDrag(mx, my);
        refreshSelection(book);
        refreshClaimCache(book);
        if (!ClientQuests.canEdit() && editMode) {
            editMode = false;
            cancelDrag();
            brush = null;
            selected.clear();
            clipboard.clear();
            art.clearCopy();
            menu = null;
        }
        if (itemPanel != null && (!isEditing() || chapter == null || !Recipes.available())) closeCatalog();

        // While the quest window or a menu is open the map behind it must not react to the mouse.
        if (menu instanceof AlignmentMenu) ((AlignmentMenu) menu).previewAt(mx, my);
        if (menu instanceof DecorationEditor.StyleMenu) ((DecorationEditor.StyleMenu) menu).previewAt(mx, my);
        if (menu instanceof QuestStyleMenu) ((QuestStyleMenu) menu).previewAt(mx, my);
        if (menu instanceof LineStyleMenu) ((LineStyleMenu) menu).previewAt(mx, my);
        if (menu instanceof TemplateMenu) ((TemplateMenu) menu).previewAt(mx, my);
        boolean blocked = questView != null || menu != null || prompt != null;
        int hx = blocked ? -1 : mx;
        int hy = blocked ? -1 : my;
        drawHeader(book, hx, hy);
        updateListWidth(hx, hy);
        if (itemPanel != null) itemPanel.draw(this, drag == Drag.NONE ? hx : -1, hy, pendingFrom != null);
        if (ClientSettings.isChapterListPinned()) {
            drawChapterList(book, hx, hy);
            drawCanvas(hx, hy);
        } else {
            // The open list covers part of the map, so the map must not react to the mouse under it.
            boolean overList = GuiUtil.inside(hx, hy, listX, listY, listW, listH);
            drawCanvas(overList ? -1 : hx, hy);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            drawChapterList(book, hx, hy);
        }
        drawPinButton(hx, hy);
        drawMeButton(hx, hy);
        if (GuiUtil.searchButton(searchX, MARGIN, hx, hy)) {
            List<String> tips = new ArrayList<>();
            tips.add(I18n.format("waymark.search.open"));
            if (isEditing()) tips.add("§b" + I18n.format("waymark.check.open"));
            showTooltip(tips, mx, my);
        }
        if (backgroundX >= 0 && GuiUtil.backgroundButton(backgroundX, MARGIN, hx, hy)) {
            showTooltip(Collections.singletonList(I18n.format("waymark.background.menu")), mx, my);
        }
        if (drag == Drag.ITEM && !onCanvas(mx, my)) GuiUtil.item(draggedItem, mx - 8, my - 8);

        if (questView != null) {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            questView.draw(menu == null ? mx : -1, menu == null ? my : -1);
        }
        String historyMessage = ClientQuests.historyMessage();
        if (editMode && historyMessage != null && menu == null && prompt == null) {
            String text = GuiUtil.trim(fontRendererObj, I18n.format(historyMessage), width - 32);
            int w = fontRendererObj.getStringWidth(text) + 12;
            GuiUtil.frame((width - w) / 2, height - 23, w, 15, 0xF0101018, 0xFF8090B0);
            drawCenteredString(fontRendererObj, text, width / 2, height - 20, 0xFFFFFF);
        }
        if (menu != null) {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            menu.draw(fontRendererObj, mx, my);
        }
        if (prompt != null) {
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
            prompt.draw(fontRendererObj, mx, my);
        }

        super.drawScreen(mx, my, partialTicks);

        if (tooltipStack != null) renderToolTip(tooltipStack, tooltipX, tooltipY);
        else if (tooltip != null) drawHoveringText(tooltip, tooltipX, tooltipY, fontRendererObj);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        RenderHelper.disableStandardItemLighting();
    }

    /**
     * The bar above the map: the open chapter's completion, a "claim all" button when rewards are waiting, and for
     * operators the edit mode toggle (with a line of help while editing).
     */
    /** Rewards of completed quests the player has not taken yet, except choices, which need picking by hand. */
    private static List<Reward> claimableRewards(QuestBook book) {
        List<Reward> list = new ArrayList<>();
        TeamProgress progress = ClientQuests.getProgress();
        if (progress == null) return list;
        java.util.UUID player = ClientQuests.playerId();
        for (Quest quest : book.getAllQuests()) {
            if (!progress.isCompleted(quest)) continue;
            for (Reward reward : quest.getRewards()) {
                if (!(reward instanceof ChoiceReward) && !progress.isClaimed(player, reward)) list.add(reward);
            }
        }
        return list;
    }

    /** {done, total} over the chapter's quests that count: not optional and not invisible. */
    private static int[] chapterCompletion(Chapter c) {
        TeamProgress progress = ClientQuests.getProgress();
        int done = 0, total = 0;
        for (Quest quest : c.getQuests()) {
            if (quest.isOptional() || quest.getVisibility() == Visibility.NEVER) continue;
            total++;
            if (progress != null && progress.hasEverCompleted(quest)) done++;
        }
        return new int[] { done, total };
    }

    private void drawHeader(QuestBook book, int mx, int my) {
        int textX = Math.max(canvasX, searchX + 18);
        backgroundX = -1;
        trackingX = -1;
        catalogX = -1;
        int right = width - MARGIN;
        editButtonW = 0;
        if (ClientQuests.canEdit()) {
            String label = I18n.format(editMode ? "waymark.edit.on" : "waymark.edit.off");
            editButtonW = fontRendererObj.getStringWidth(label) + 12;
            editButtonX = right - editButtonW;
            GuiUtil.button(fontRendererObj, editButtonX, MARGIN, editButtonW, 14, label, mx, my);
            right = editButtonX - 4;
        }
        claimAllW = 0;
        if (!editMode && anyClaimable) {
            String label = "§e" + I18n.format("waymark.gui.claim_all");
            claimAllW = fontRendererObj.getStringWidth(label) + 12;
            claimAllX = right - claimAllW;
            GuiUtil.button(fontRendererObj, claimAllX, MARGIN, claimAllW, 14, label, mx, my);
            right = claimAllX - 4;
        }
        if (!editMode && chapter != null) {
            if (searchX + 42 <= right) {
                trackingX = searchX + 16;
                textX = Math.max(textX, trackingX + 29);
                boolean hover = GuiUtil.button(fontRendererObj, trackingX, MARGIN, 26, 14, "", mx, my);
                int count = QuestTracker.quests()
                    .size();
                boolean visible = HudOption.VISIBLE.enabled();
                MapArt.begin();
                MapArt.star(trackingX + 8, MARGIN + 7, count > 0 && visible);
                MapArt.end();
                fontRendererObj
                    .drawString(String.valueOf(count), trackingX + 16, MARGIN + 3, visible ? 0xFFDC82 : 0xAAAABB);
                if (hover) {
                    List<String> lines = new ArrayList<>();
                    lines.add(I18n.format("waymark.hud.menu", count, MessageTrackedQuests.LIMIT));
                    lines.add("§7" + I18n.format("waymark.hud.help"));
                    if (!visible) lines.add("§6" + I18n.format("waymark.hud.hidden"));
                    showTooltip(lines, mx, my);
                }
            }
            int[] done = chapterCompletion(chapter);
            if (done[1] > 0) {
                String label = I18n.format("waymark.gui.chapter_completion", done[0], done[1], done[0] * 100 / done[1]);
                if (fontRendererObj.getStringWidth(label) > right - textX) label = done[0] + "/" + done[1];
                if (fontRendererObj.getStringWidth(label) <= right - textX)
                    fontRendererObj.drawString(label, textX, MARGIN + 4, 0xC0C0C0);
            }
        }
        if (editMode) {
            right = editButtonX;
            if (chapter != null && searchX + 34 <= right) {
                backgroundX = searchX + 16;
                textX = Math.max(textX, backgroundX + 18);
            }
            if (chapter != null && Recipes.available() && right - searchX >= CATALOG_BUTTON + 40) {
                catalogX = right - CATALOG_BUTTON - 4;
                right = catalogX;
                if (GuiUtil.button(
                    fontRendererObj,
                    catalogX,
                    MARGIN,
                    CATALOG_BUTTON,
                    14,
                    itemPanel != null ? "§bNEI" : "NEI",
                    mx,
                    my)) {
                    List<String> info = new ArrayList<>();
                    info.add(I18n.format("waymark.nei.open"));
                    int wrap = Math.min(244, catalogX - 28);
                    for (String key : new String[] { "waymark.nei.help", "waymark.nei.link" }) {
                        for (Object line : fontRendererObj.listFormattedStringToWidth(I18n.format(key), wrap))
                            info.add("§7" + line);
                    }
                    showTooltip(info, mx, my);
                }
            }
            String text;
            if (menu instanceof TemplateMenu) text = ((TemplateMenu) menu).hint();
            else if (brush != null) text = I18n.format("waymark.brush.hint");
            else if (pendingFrom != null) text = I18n.format("waymark.nei.link_hint");
            else if (drag == Drag.ITEM) text = I18n.format("waymark.nei.help");
            else if (menu instanceof AlignmentMenu) text = I18n.format("waymark.align.hint");
            else if (menu instanceof LineStyleMenu) text = ((LineStyleMenu) menu).title();
            else if (menu instanceof QuestStyleMenu)
                text = I18n.format("waymark.style.hint", ((QuestStyleMenu) menu).count());
            else if (selected.size() > 1) text = I18n.format("waymark.batch.selected", selected.size())
                + (clipboard.isEmpty() ? "" : " | " + I18n.format("waymark.edit.copied", clipboard.size()));
            else if (!clipboard.isEmpty())
                text = selected.isEmpty() ? I18n.format("waymark.edit.copied", clipboard.size())
                    : I18n.format("waymark.edit.selection_and_copy", selected.size(), clipboard.size());
            else text = selected.isEmpty() ? I18n.format("waymark.edit.help")
                : I18n.format("waymark.edit.selected", selected.size());
            if (right - textX > 24) {
                String help = GuiUtil.trim(fontRendererObj, text, right - textX - 8);
                fontRendererObj.drawString(help, textX, MARGIN + 4, 0xFFCC66);
            }
            if (drag == Drag.NONE && GuiUtil.inside(mx, my, textX, MARGIN, right - textX, 14)) {
                List<String> lines = new ArrayList<>();
                int wrap = Math.min(290, width - 32);
                for (String key : new String[] { "select", "batch", "templates", "art", "background", "move", "connect",
                    "copy", "history" }) {
                    for (Object line : fontRendererObj
                        .listFormattedStringToWidth(I18n.format("waymark.edit.help." + key), wrap))
                        lines.add((String) line);
                }
                showTooltip(lines, Math.min(mx, width - wrap - 20), MARGIN + HEADER + 15);
            }
        }
    }

    /**
     * Opens the unpinned list while the mouse is over it (or a chapter or quest is being dragged to it) and folds it
     * again otherwise, sliding a little each frame.
     */
    private void updateListWidth(int mx, int my) {
        if (ClientSettings.isChapterListPinned()) {
            listW = listWidth();
            return;
        }
        boolean dragging = pointer.moved && (drag == Drag.CHAPTER || drag == Drag.MOVE);
        boolean hovered = GuiUtil.inside(mx, my, listX, listY, listW, listH);
        boolean nearForDrag = dragging && mx < listX + listWidth();
        if (drag == Drag.SELECT) return;
        int target = hovered || nearForDrag || drag == Drag.CHAPTER ? listWidth() : LIST_COLLAPSED;
        int step = Math.max(1, Math.abs(target - listW) / 3);
        listW = listW < target ? Math.min(target, listW + step) : Math.max(target, listW - step);
    }

    /** A small pin next to the book title: pins the chapter list open, or lets it fold away. */
    /**
     * With AE2 installed: shows whether the team has bound an ME network (green) or not (grey). Shift+click unbinds.
     */
    private void drawMeButton(int mx, int my) {
        if (!AppEng.available()) return;
        TeamProgress progress = ClientQuests.getProgress();
        int[] link = progress != null ? progress.getMeLink() : null;
        int x = pinX + 16;
        boolean hover = GuiUtil.inside(mx, my, x, MARGIN + 1, 18, 12);
        GuiUtil.frame(x, MARGIN + 1, 18, 12, hover ? 0xFF404058 : 0xFF202030, link != null ? 0xFF55DD55 : 0xFF606070);
        fontRendererObj.drawString(link != null ? "§aME" : "§7ME", x + 3, MARGIN + 3, 0xFFFFFF);
        if (!hover) return;
        List<String> lines = new ArrayList<>();
        if (link != null) {
            lines.add("§a" + I18n.format("waymark.me.tooltip_bound", link[0], link[1], link[2], link[3]));
            lines.add("§7" + I18n.format("waymark.me.tooltip_claim"));
            lines.add("§8" + I18n.format("waymark.me.tooltip_unbind"));
        } else {
            lines.add(I18n.format("waymark.me.tooltip_none"));
            lines.add("§7" + I18n.format("waymark.me.tooltip_how"));
        }
        showTooltip(lines, mx, my);
    }

    private void drawPinButton(int mx, int my) {
        boolean pinned = ClientSettings.isChapterListPinned();
        boolean hover = GuiUtil.inside(mx, my, pinX, MARGIN + 1, 12, 12);
        GuiUtil.frame(pinX, MARGIN + 1, 12, 12, hover ? 0xFF404058 : 0xFF202030, pinned ? 0xFFFFCC66 : 0xFF606070);
        int color = pinned ? 0xFFFFCC66 : 0xFFA0A0A0;
        // A push pin: round head, short body, thin needle.
        GuiUtil.rect(pinX + 4, MARGIN + 3, 4, 3, color);
        GuiUtil.rect(pinX + 3, MARGIN + 6, 6, 1, color);
        GuiUtil.rect(pinX + 6, MARGIN + 7, 1, 4, color);
        if (hover) showTooltip(
            java.util.Collections
                .singletonList(I18n.format(pinned ? "waymark.gui.unpin_chapters" : "waymark.gui.pin_chapters")),
            mx,
            my);
    }

    private void drawGroup(ChapterList.Row row, int y, boolean hover, int mx, int my) {
        boolean expanded = chapterList.isOpen(row.group);
        boolean active = chapter != null && row.group.equals(chapter.getGroup());
        int color = active || hover ? 0xFF84E7FB : 0xFFA8BAD0;
        GuiUtil.rect(listX + 1, y, listW - 2, ROW - 1, hover ? 0xFF29435B : active ? 0xFF19384B : 0xF41B2638);
        if (active) GuiUtil.rect(listX + 1, y, 2, ROW - 1, color);
        for (int i = 0; i < 4; i++) {
            if (expanded) GuiUtil.rect(listX + 8 + i, y + 7 + i, 7 - i * 2, 1, color);
            else GuiUtil.rect(listX + 10 + i, y + 5 + i, 1, 7 - i * 2, color);
        }
        String title = GuiUtil.colorCodes(row.group);
        if (listW >= 60) {
            String count = Integer.toString(row.children.size());
            int countX = listX + listW - 10 - fontRendererObj.getStringWidth(count);
            fontRendererObj
                .drawString(GuiUtil.trim(fontRendererObj, title, countX - listX - 23), listX + 19, y + 5, color);
            fontRendererObj.drawString(count, countX, y + 5, 0xFF96A9C0);
        }
        boolean reward = row.hasReward(claimableChapters);
        if (reward) GuiUtil.rect(listX + listW - 7, y + 7, 4, 4, QuestState.CLAIMABLE.color);
        if (hover && drag == Drag.NONE) {
            List<String> info = new ArrayList<>();
            info.add(title);
            info.add("§7" + I18n.format(expanded ? "waymark.group.collapse" : "waymark.group.expand"));
            if (reward) info.add("§e" + I18n.format("waymark.group.rewards"));
            if (editMode) info.add("§b" + I18n.format("waymark.group.edit_hint"));
            showTooltip(info, mx, my);
        }
    }

    private void drawChapterList(QuestBook book, int mx, int my) {
        GuiUtil.frame(listX, listY, listW, listH, 0xC0101018, 0xFF404860);
        List<Chapter> chapters = book.getChapters();
        boolean draggingToList = pointer.moved && (drag == Drag.CHAPTER || drag == Drag.MOVE);
        // Holding a dragged chapter or quest near the list's top or bottom edge scrolls it.
        if (draggingToList && mx >= listX && mx < listX + listW) {
            if (my < listY + 16) listScroll -= 4;
            else if (my > listY + listH - 16) listScroll += 4;
        }
        List<ChapterList.Row> shown = chapterList.rows();
        listScroll = Math.max(0, Math.min(listScroll, shown.size() * ROW - (listH - 4)));

        GuiUtil.scissor(listX + 1, listY + 1, listW - 2, listH - 2);
        boolean mouseInList = GuiUtil.inside(mx, my, listX, listY, listW, listH);
        boolean draggingChapter = drag == Drag.CHAPTER && pointer.moved && dragChapter < chapters.size();
        Chapter dragged = draggingChapter ? chapters.get(dragChapter) : null;
        ChapterList.Row drop = draggingChapter ? dropTarget(my) : null;
        if (drop != null && !drop.header() && drop.group.equals(dragged.getGroup())) {
            // Preview the reorder without shifting headings or unrelated groups.
            int from = chapterList.reveal(dragged);
            int to = shown.indexOf(drop);
            if (from >= 0 && to >= 0) {
                shown = new ArrayList<>(shown);
                shown.add(to, shown.remove(from));
            }
        }
        Chapter hoveredChapter = null;
        for (int i = 0; i < shown.size(); i++) {
            int y = listY + 2 + i * ROW - listScroll;
            if (y + ROW < listY || y > listY + listH) continue;
            ChapterList.Row row = shown.get(i);
            boolean rowHovered = mouseInList && GuiUtil.inside(mx, my, listX, y, listW, ROW);
            if (row.header()) {
                drawGroup(row, y, rowHovered, mx, my);
                if (drop == row) GuiUtil.frame(listX + 1, y, listW - 2, ROW, 0x30FFCC00, 0xFFFFCC00);
                continue;
            }
            Chapter c = row.chapter;
            boolean selected = c == chapter;
            if (c == dragged) GuiUtil.frame(listX + 1, y, listW - 2, ROW, 0x50FFCC00, 0xFFFFCC00);
            else if (selected) {
                GuiUtil.rect(listX + 1, y, listW - 2, ROW, 0xFF243E55);
                GuiUtil.rect(listX + 1, y, 2, ROW, 0xFF71D8E9);
            } else if (!draggingChapter && mouseInList && GuiUtil.inside(mx, my, listX, y, listW, ROW))
                GuiUtil.rect(listX + 1, y, listW - 2, ROW, 0x30FFFFFF);

            int indent = row.group.isEmpty() || listW < 60 ? 0 : 11;
            if (indent > 0) GuiUtil.rect(listX + 10, y, 1, ROW, 0xFF334963);
            GuiUtil.item(chapterIcon(c), listX + 3 + indent, y + 1);
            String title = c.getTitle()
                .isEmpty() ? c.getFilename() : GuiUtil.colorCodes(c.getTitle());
            // Titles only once the list has opened far enough to fit some text.
            if (listW >= 60) fontRendererObj.drawString(
                GuiUtil.trim(fontRendererObj, title, listW - 32 - indent),
                listX + 22 + indent,
                y + 5,
                selected ? 0xFFFFFF : c.lockedBy() != null ? 0x858E9D : 0xC0C0C0);
            if (claimableChapters.contains(c)) GuiUtil.rect(listX + listW - 8, y + 8, 4, 4, QuestState.CLAIMABLE.color);
            // A quest being dragged over a chapter shows where it will go.
            if ((drag == Drag.MOVE && pointer.moved && rowHovered && c != chapter)
                || (drop == row && !drop.group.equals(dragged.getGroup())))
                GuiUtil.frame(listX + 1, y, listW - 2, ROW, 0x30FFCC00, 0xFFFFCC00);
            if (rowHovered && drag == Drag.NONE) hoveredChapter = c;
        }
        GuiUtil.endScissor();

        if (hoveredChapter != null) {
            List<String> lines = new ArrayList<>();
            lines.add(GuiUtil.colorCodes(hoveredChapter.getTitle()));
            int[] done = chapterCompletion(hoveredChapter);
            if (done[1] > 0) lines
                .add("§7" + I18n.format("waymark.gui.chapter_completion", done[0], done[1], done[0] * 100 / done[1]));
            for (String line : hoveredChapter.getDescription()) {
                for (Object wrapped : fontRendererObj.listFormattedStringToWidth("§7" + GuiUtil.colorCodes(line), 220))
                    lines.add((String) wrapped);
            }
            showTooltip(lines, mx, my);
        }
    }

    private static ItemStack chapterIcon(Chapter c) {
        if (c.getIcon() != null) return c.getIcon();
        for (Quest q : c.getQuests()) {
            ItemStack icon = q.getIcon();
            if (icon != null) return icon;
        }
        return null;
    }

    /**
     * Which chapters have rewards waiting, and whether any reward can be claimed at all. Scanning the whole book
     * every frame is slow for a big pack, so this is only redone when the book or the progress changes.
     */
    private void refreshClaimCache(QuestBook book) {
        TeamProgress progress = ClientQuests.getProgress();
        int progressVersion = progress != null ? progress.getVersion() : -1;
        if (book == cachedBook && book.getVersion() == cachedBookVersion
            && progress == cachedProgress
            && progressVersion == cachedProgressVersion) return;
        cachedBook = book;
        cachedBookVersion = book.getVersion();
        cachedProgress = progress;
        cachedProgressVersion = progressVersion;
        claimableChapters.clear();
        for (Chapter c : book.getChapters()) if (hasClaimable(c)) claimableChapters.add(c);
        anyClaimable = !claimableRewards(book).isEmpty();
    }

    private static boolean hasClaimable(Chapter c) {
        for (Quest q : c.getQuests()) {
            if (QuestState.of(q) == QuestState.CLAIMABLE) return true;
        }
        return false;
    }

    private static final class LineHit {

        final Node from, to;

        LineHit(Node from, Node to) {
            this.from = from;
            this.to = to;
        }
    }

    private boolean projectLine(Node from, Node to, LineStyle style) {
        double x = screenX(from), y = screenY(from), tx = screenX(to), ty = screenY(to);
        double margin = 12 + (style.kind == LineStyle.Kind.CURVED ? 24 * zoom : 0);
        if (Math.max(x, tx) < canvasX - margin || Math.min(x, tx) > canvasX + canvasW + margin
            || Math.max(y, ty) < canvasY - margin
            || Math.min(y, ty) > canvasY + canvasH + margin) return false;
        return linePath.set(x, y, tx, ty, from.shape, halfSize(from), to.shape, halfSize(to), zoom, style);
    }

    private void drawLine(Node from, boolean focused, boolean picked) {
        boolean done = from.state == QuestState.COMPLETED || from.state == QuestState.CLAIMABLE;
        MapArt.path(linePath, done, focused, picked, canvasX, canvasY, canvasW, canvasH);
    }

    /** Project the same visible dependencies for rendering and clicks, including cross-chapter links. */
    private LineHit connections(List<Node> nodes, Node hovered, int mx, int my, boolean draw) {
        Map<Long, Node> byQuest = new HashMap<>();
        for (Node node : nodes) byQuest.putIfAbsent(node.quest.getId(), node);
        LineStyleMenu styles = menu instanceof LineStyleMenu ? (LineStyleMenu) menu : null;
        List<LineHit> previews = styles == null ? Collections.emptyList() : new ArrayList<>();
        LineHit closest = null;
        double best = Double.POSITIVE_INFINITY;
        for (Node to : nodes) {
            for (Quest dep : to.quest.getDependencies()) {
                if (to.quest.isLineHidden(dep)) continue;
                Node from = byQuest.get(dep.getId());
                if (from == null) continue;
                if (styles != null && styles.matches(to.quest, dep)) {
                    previews.add(new LineHit(from, to));
                    continue;
                }
                if (!projectLine(from, to, to.quest.getLineStyle(dep))) continue;
                if (mx >= 0) {
                    double distance = linePath.pick(mx, my);
                    if (distance < best) {
                        best = distance;
                        closest = new LineHit(from, to);
                    }
                }
                if (draw) drawLine(from, from == hovered || to == hovered, false);
            }
        }
        // Draw the edited connection last so shared sections remain visible even on dense maps.
        for (LineHit line : previews) {
            if (draw && projectLine(line.from, line.to, styles.preview()))
                drawLine(line.from, false, styles.highlight());
        }
        if (draw && closest != null) {
            projectLine(closest.from, closest.to, closest.to.quest.getLineStyle(closest.from.quest));
            drawLine(closest.from, false, true);
        }
        return closest;
    }

    private void drawCanvas(int mx, int my) {
        drawCanvas(mx, my, chapter == null ? Collections.emptyList() : chapter.getBackgrounds());
    }

    void drawCanvas(int mx, int my, List<ChapterImage> layers) {
        GuiUtil.frame(canvasX, canvasY, canvasW, canvasH, 0xC0080810, 0xFF404860);
        if (chapter == null) {
            drawCenteredString(
                fontRendererObj,
                I18n.format("waymark.gui.no_chapters"),
                canvasX + canvasW / 2,
                canvasY + canvasH / 2,
                0xAAAAAA);
            return;
        }

        GuiUtil.scissor(canvasX + 1, canvasY + 1, canvasW - 2, canvasH - 2);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        MapArt.paper(canvasX, canvasY, canvasW, canvasH, mapX(0), mapY(0), mapScale(), editMode);
        BackgroundScreen.drawLayers(this, layers, canvasX, canvasY, canvasW, canvasH);

        if (chapter.lockedBy() != null) {
            int cx = canvasX + canvasW / 2;
            int cy = canvasY + canvasH / 2;
            GuiUtil.item(chapterIcon(chapter), cx - 8, cy - 34);
            drawCenteredString(fontRendererObj, GuiUtil.colorCodes(chapter.getTitle()), cx, cy - 10, 0xFFCD75);
            String reason = I18n.format("waymark.gui.chapter_locked", chapter.lockedBy());
            for (Object line : fontRendererObj.listFormattedStringToWidth(reason, canvasW - 20)) {
                drawCenteredString(fontRendererObj, (String) line, cx, cy + 6, 0xA8C8DB);
                cy += fontRendererObj.FONT_HEIGHT + 1;
            }
        }

        List<Node> nodes = nodes();
        Node hoveredNode = nodeAt(nodes, mx, my);
        Quest hovered = hoveredNode != null ? hoveredNode.quest : null;
        // Pick using the original geometry. A smaller preview must not make its own hit target disappear.
        boolean painting = brush != null && (drag == Drag.PAINT || drag == Drag.NONE && !isCtrlKeyDown());
        if (painting) {
            Quest target = hoveredNode == null || hoveredNode.link ? null : hovered;
            for (Node node : nodes) {
                if (node.link || !brush.preview(node.quest, target, selected)) continue;
                node.size = brush.size;
                node.shape = brush.shape;
                node.border = brush.border;
            }
        }
        boolean hoverArt = !painting && hovered == null
            && drag == Drag.NONE
            && GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH);
        art.draw(chapter, hoverArt ? mx : -1, my, menu);
        MapArt.begin();
        boolean pickLine = hoverArt && isEditing() && !isAltKeyDown();
        LineHit line = connections(nodes, hoveredNode, pickLine ? mx : -1, my, true);

        List<Node> visible = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Node n : nodes) {
            Quest q = n.quest;
            QuestState state = n.state;
            int cx = (int) Math.round(screenX(n));
            int cy = (int) Math.round(screenY(n));
            int half = halfSize(n);
            if (cx + half < canvasX || cx - half > canvasX + canvasW
                || cy + half < canvasY
                || cy - half > canvasY + canvasH) continue;

            visible.add(n);
            MapArt.node(
                cx,
                cy,
                half,
                n.shape,
                n.border,
                state,
                n == hoveredNode,
                isSelected(n),
                !n.link && q.getId() == highlightedQuest && now < highlightUntil,
                n.sameAs(dragNode) && drag != Drag.NONE);
        }
        MapArt.end();
        for (Node n : visible) {
            int cx = (int) Math.round(screenX(n)), cy = (int) Math.round(screenY(n));
            int half = halfSize(n);
            ItemStack icon = n.quest.getIcon();
            double iconHalf = (half - 2) * n.shape.iconScale;
            GL11.glPushMatrix();
            GL11.glTranslated(cx, cy, 0);
            if (icon != null) {
                GL11.glScaled(iconHalf / 8, iconHalf / 8, 1);
                GuiUtil.item(icon, -8, -8);
            } else {
                double scale = Math.min(1, iconHalf / 4);
                GL11.glScaled(scale, scale, 1);
                drawCenteredString(fontRendererObj, "?", 0, -4, 0xFFFFFF);
            }
            GL11.glPopMatrix();
        }
        MapArt.begin();
        for (Node n : visible) {
            MapArt.overlay(
                (int) Math.round(screenX(n)),
                (int) Math.round(screenY(n)),
                halfSize(n),
                n.shape,
                n.state,
                n.quest,
                n.link);
            if (!editMode && QuestTracker.pinned(n.quest)) {
                int offset = Math.max(3, halfSize(n) - 2);
                MapArt.star((int) Math.round(screenX(n)) - offset, (int) Math.round(screenY(n)) - offset, true);
            }
        }
        MapArt.end();
        if (drag == Drag.CONNECT && pointer.moved && dragNode != null) {
            float lineWidth = (float) Math.max(1, 2 * zoom * GuiUtil.guiScale());
            GuiUtil.line(screenX(dragNode), screenY(dragNode), pointer.x, pointer.y, lineWidth, 0xFFFFCC00);
        }
        if (pendingFrom != null || drag == Drag.ITEM && onCanvas(mx, my)) drawItemPlacement(nodes, mx, my);
        if (menu instanceof TemplateMenu) {
            TemplateMenu picker = (TemplateMenu) menu;
            QuestTemplates.Entry entry = picker.preview;
            if (entry != null) {
                boolean valid = freePosition(nodes, picker.x, picker.y, entry.size);
                drawPlacement(
                    (int) Math.round(mapX(picker.x)),
                    (int) Math.round(mapY(picker.y)),
                    entry.size,
                    entry.shape,
                    entry.border,
                    picker.icon,
                    valid);
            }
        }
        if (painting && onCanvas(mx, my)) {
            MapArt.begin();
            MapArt
                .node(mx - 10, my + 11, 6, brush.shape, brush.border, QuestState.AVAILABLE, false, false, false, false);
            MapArt.end();
        }
        if (drag == Drag.SELECT && pointer.moved) {
            int x = Math.min(pointer.startX, pointer.x), y = Math.min(pointer.startY, pointer.y);
            int w = Math.abs(pointer.x - pointer.startX) + 1, h = Math.abs(pointer.y - pointer.startY) + 1;
            GuiUtil.rect(x, y, w, h, 0x3055DDFF);
            GuiUtil.rect(x, y, w, 1, 0xFF55DDFF);
            GuiUtil.rect(x, y + h - 1, w, 1, 0xFF55DDFF);
            GuiUtil.rect(x, y, 1, h, 0xFF55DDFF);
            GuiUtil.rect(x + w - 1, y, 1, h, 0xFF55DDFF);
        }
        GuiUtil.endScissor();

        if (line != null) {
            String endpoints = LineStyleMenu.endpoints(line.from.quest, line.to.quest);
            List<String> info = new ArrayList<>();
            info.add(GuiUtil.trim(fontRendererObj, endpoints, Math.min(230, width / 2 - 20)));
            info.add("§b" + I18n.format("waymark.line.hint"));
            showTooltip(info, mx, my);
        }
        if (hovered != null && drag == Drag.NONE) {
            List<String> lines = questTooltip(hovered);
            if (!editMode && QuestTracker.eligible(hovered))
                lines.add(I18n.format("waymark.hud.quick", trackingHint(hovered)));
            if (painting) {
                int count = selected.contains(hovered) ? selected.size() : 1;
                lines.add("§b" + I18n.format(hoveredNode.link ? "waymark.brush.link" : "waymark.brush.apply", count));
            }
            setHoveredStack(hovered.getIcon());
            if (hoveredNode.link) lines.add(
                "§b" + I18n.format(
                    "waymark.gui.linked_from",
                    GuiUtil.colorCodes(
                        hovered.getChapter()
                            .getTitle())));
            showTooltip(lines, mx, my);
        }
    }

    private List<String> questTooltip(Quest q) {
        List<String> lines = new ArrayList<>();
        lines.add(GuiUtil.colorCodes(q.getDisplayTitle()));
        if (!q.getSubtitle()
            .isEmpty()) lines.add("§7" + GuiUtil.colorCodes(q.getSubtitle()));
        String repeat = QuestState.repeatInfo(q);
        if (repeat != null) lines.add("§b" + repeat);
        switch (QuestState.of(q)) {
            case LOCKED:
                lines.add("§8" + I18n.format("waymark.gui.locked"));
                break;
            case COMPLETED:
                lines.add("§a" + I18n.format("waymark.gui.completed"));
                break;
            case CLAIMABLE:
                lines.add("§e" + I18n.format("waymark.gui.claimable"));
                break;
            default:
                if (!q.getTasks()
                    .isEmpty()) lines.add("§9" + (int) (QuestState.fraction(q) * 100) + "%");
        }
        return lines;
    }

    @Override
    protected void mouseClicked(int mx, int my, int button) {
        super.mouseClicked(mx, my, button);
        if (button == 1 && drag == Drag.PAINT) {
            cancelDrag();
            brush = null;
            return;
        }
        if (button == 1 && drag == Drag.ITEM) {
            cancelDrag();
            return;
        }
        if (ClientQuests.getBook() == null || drag != Drag.NONE) return;
        if (prompt != null) {
            if (prompt.mouseClicked(mx, my, button)) prompt = null;
            return;
        }
        if (menu != null) {
            ContextMenu clicked = menu;
            if (clicked instanceof TemplateMenu && button != 0) {
                menu = null;
                if (button == 1) ((TemplateMenu) clicked).manage(mx, my);
                return;
            }
            if ((clicked instanceof AlignmentMenu || clicked instanceof QuestStyleMenu
                || clicked instanceof LineStyleMenu) && button != 0) menu = null;
            else if (!clicked.mouseClicked(mx, my)) {
                // A command may have opened a submenu.
                if (menu == clicked) menu = null;
            } else playClick();
            return;
        }
        if (questView != null) {
            questView.mouseClicked(mx, my, button);
            return;
        }
        if (!editMode && trackingX >= 0 && GuiUtil.inside(mx, my, trackingX, MARGIN, 26, 14)) {
            openTrackingMenu(trackingX, MARGIN + 15);
            playClick();
            return;
        }
        if (button == 0 && catalogX >= 0 && GuiUtil.inside(mx, my, catalogX, MARGIN, CATALOG_BUTTON, 14)) {
            toggleCatalog();
            return;
        }
        if (itemPanel != null) {
            if (itemPanel.contains(mx, my)) {
                ItemStack stack = itemPanel.click(mx, my, button);
                if (stack != null && isEditing()) {
                    brush = null;
                    drag = Drag.ITEM;
                    draggedItem = stack;
                    itemCount = 1;
                }
                return;
            }
            itemPanel.blur();
            if (pendingFrom != null) {
                pendingFrom = null;
                return;
            }
        }
        if ((button == 0 || (button == 1 && isEditing())) && GuiUtil.inside(mx, my, searchX, MARGIN, 14, 14)) {
            openSearch(button == 1);
            return;
        }
        if (button == 0 && backgroundX >= 0 && GuiUtil.inside(mx, my, backgroundX, MARGIN, 14, 14)) {
            editBackground(chapter);
            return;
        }
        if (AppEng.available() && isShiftKeyDown() && GuiUtil.inside(mx, my, pinX + 16, MARGIN + 1, 18, 12)) {
            TeamProgress progress = ClientQuests.getProgress();
            if (progress != null && progress.getMeLink() != null) {
                WaymarkNetwork.CHANNEL.sendToServer(new MessageMeUnbind());
                playClick();
            }
            return;
        }
        if (GuiUtil.inside(mx, my, pinX, MARGIN + 1, 12, 12)) {
            ClientSettings.setChapterListPinned(!ClientSettings.isChapterListPinned());
            initGui();
            playClick();
            return;
        }
        if (claimAllW > 0 && GuiUtil.inside(mx, my, claimAllX, MARGIN, claimAllW, 14)) {
            for (Reward reward : claimableRewards(ClientQuests.getBook())) ClientQuests.claim(reward, -1);
            playClick();
            return;
        }
        if (ClientQuests.canEdit() && GuiUtil.inside(mx, my, editButtonX, MARGIN, editButtonW, 14)) {
            editMode = !editMode;
            brush = null;
            if (itemPanel != null) closeCatalog();
            selected.clear();
            clipboard.clear();
            art.clearCopy();
            playClick();
            return;
        }
        if (GuiUtil.inside(mx, my, listX, listY, listW, listH)) {
            ChapterList.Row row = rowAt(my);
            Chapter clicked = row == null ? null : row.chapter;
            if (button == 1 && editMode) {
                openChapterMenu(row, mx, my);
                return;
            }
            if (button == 0 && row != null && row.header()) {
                chapterList.setOpen(row.group, !chapterList.isOpen(row.group));
                playClick();
                return;
            }
            if (button == 0 && editMode && clicked != null) {
                // Selecting happens on release, so the same press can also start dragging the chapter.
                drag = Drag.CHAPTER;
                dragChapter = row.index;
                pointer.begin(mx, my);
                return;
            }
            if (clicked != null && clicked != chapter) {
                selectChapter(clicked);
                playClick();
            }
            return;
        }
        if (chapter == null || !GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH)) return;
        List<Node> nodes = nodes();
        Node node = nodeAt(nodes, mx, my);
        if (!editMode && button == 1 && node != null && QuestTracker.eligible(node.quest)) {
            toggleTracking(node.quest, mx, my);
            playClick();
            return;
        }
        if (brush != null && button == 1) {
            brush = null;
            return;
        }
        if (brush != null && button == 0 && !isCtrlKeyDown() && node != null) {
            if (!node.link && canEditMap()) {
                drag = Drag.PAINT;
                paintNodes = nodes;
                pointer.begin(mx, my);
                brush.touch(node.quest, selected);
            }
            return;
        }
        DecorationView decoration = isEditing() && (node == null || button == 1 && isAltKeyDown())
            ? art.hit(chapter, mx, my)
            : null;
        if (button == 1 && editMode) {
            LineHit line = node == null && !isAltKeyDown() ? connections(nodes, null, mx, my, false) : null;
            if (line != null) menu = new LineStyleMenu(this, mx, my, line.to.quest, line.from.quest);
            else if (decoration != null) art.editMenu(chapter, decoration.item, mx, my);
            else openEditMenu(node, mx, my);
            return;
        }
        if (button != 0) return;
        if (isEditing() && isCtrlKeyDown()) drag = node == null ? Drag.SELECT : Drag.CONNECT;
        else if (decoration != null && brush == null) {
            selected.clear();
            drag = Drag.ART;
            art.start(decoration, mx, my, isAltKeyDown());
        } else if (isEditing() && node != null) {
            if (!isSelected(node)) selected.clear();
            drag = Drag.MOVE;
        } else drag = Drag.PAN;
        dragNode = node;
        pointer.begin(mx, my);
    }

    @Override
    protected void mouseClickMove(int mx, int my, int button, long timeSinceClick) {
        // Keep every brush sample, including intermediate nodes crossed between rendered frames.
        if (drag == Drag.PAINT) paintAt(mx, my);
        else updateDrag(mx, my);
    }

    /** A pointer position may arrive via input, rendering and release. Apply only the unconsumed distance. */
    private void updateDrag(int mx, int my) {
        if (drag == Drag.NONE || drag == Drag.ITEM || drag == Drag.PAINT) return;
        if (!pointer.update(mx, my)) return;
        if (drag == Drag.PAN) panBy(pointer.dx, pointer.dy);
        if (drag == Drag.ART && pointer.moved) art.drag(mx - pointer.startX, my - pointer.startY, isShiftKeyDown());
    }

    @Override
    protected void mouseMovedOrUp(int mx, int my, int which) {
        super.mouseMovedOrUp(mx, my, which);
        if (which != 0 || drag == Drag.NONE) return;
        QuestBook book = ClientQuests.getBook();
        if (book == null || book != cachedBook || book.getVersion() != cachedBookVersion) {
            cancelDrag();
            return;
        }
        updateDrag(mx, my);
        Drag finished = drag;
        Node from = dragNode;
        drag = Drag.NONE;
        dragNode = null;
        List<Chapter> chapters = book.getChapters();

        if (finished == Drag.PAINT) {
            if (canEditMap() && onCanvas(mx, my)) {
                paintAt(mx, my);
                JsonObject change = brush.finish();
                if (change != null) {
                    ClientQuests.sendEdit(change);
                    playClick();
                }
            } else brush.cancel();
            paintNodes = null;
            return;
        }
        if (finished == Drag.ITEM) {
            if (onCanvas(mx, my)) placeItem(snap(worldX(mx)), snap(worldY(my)));
            else if (pendingFrom != null && itemPanel.itemAt(mx, my) == draggedItem) placeItem(pendingX, pendingY);
            draggedItem = null;
            pendingFrom = null;
            return;
        }
        if (finished == Drag.ART) {
            boolean commit = pointer.moved && GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH);
            if (commit) art.drag(mx - pointer.startX, my - pointer.startY, isShiftKeyDown());
            art.finish(chapter, commit);
            return;
        }
        if (finished == Drag.SELECT) {
            selected.clear();
            if (pointer.moved) for (Node node : nodes()) {
                if (insideSelection(node, mx, my)) selected.add(node.quest);
            }
            return;
        }
        if (finished == Drag.CONNECT && !pointer.moved && !from.link) {
            if (!selected.add(from.quest)) selected.remove(from.quest);
            return;
        }

        if (finished == Drag.CHAPTER) {
            if (dragChapter >= chapters.size()) return;
            Chapter dragged = chapters.get(dragChapter);
            if (!pointer.moved) {
                if (dragged != chapter) {
                    selectChapter(dragged);
                    playClick();
                }
                return;
            }
            ChapterList.Row target = dropTarget(my);
            if (target != null && (target.index != dragChapter || !target.group.equals(dragged.getGroup()))) {
                chapterList.setOpen(target.group, true);
                ClientQuests.sendEdit(BookEdits.moveChapter(dragged, target.index, target.group));
            }
            return;
        }

        if (finished == Drag.MOVE && pointer.moved && GuiUtil.inside(mx, my, listX, listY, listW, listH)) {
            // Dropped on a chapter: move the quest there, or with Alt leave it and add a link to it there.
            ChapterList.Row row = rowAt(my);
            Chapter target = row == null ? null : row.chapter;
            if (target == null || target == chapter) return;
            if (isSelected(from)) {
                String action = isAltKeyDown() ? BookEdits.LINK_QUESTS : BookEdits.MOVE_QUESTS;
                ClientQuests.sendEdit(BookEdits.group(action, selected, target, 0, 0));
            } else if (isAltKeyDown()) {
                if (target != from.quest.getChapter())
                    ClientQuests.sendEdit(BookEdits.addLink(target, from.quest, from.quest.getX(), from.quest.getY()));
            } else if (!from.link) {
                ClientQuests.sendEdit(BookEdits.moveQuestToChapter(from.quest, target));
            }
            return;
        }

        if (!pointer.moved) {
            // A click without dragging opens the quest, in edit mode too.
            Quest quest = questAt(mx, my);
            if (quest != null) {
                openQuest(quest);
                playClick();
            } else selected.clear();
            return;
        }
        if (!GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH)) return;
        if (finished == Drag.MOVE) {
            double dx = dragOffset(from.x, mx - pointer.startX), dy = dragOffset(from.y, my - pointer.startY);
            if (dx == 0 && dy == 0) return;
            if (isSelected(from)) {
                ClientQuests.sendEdit(BookEdits.group(BookEdits.MOVE_QUESTS, selected, chapter, dx, dy));
                return;
            }
            double x = from.x + dx, y = from.y + dy;
            ClientQuests.sendEdit(
                from.link ? BookEdits.moveLink(chapter, from.linkIndex, x, y) : BookEdits.moveQuest(from.quest, x, y));
        } else if (finished == Drag.CONNECT) {
            Node to = nodeAt(nodes(), mx, my);
            // Dragging from A to B makes B require A (or removes that requirement).
            if (to != null && to.quest != from.quest)
                ClientQuests.sendEdit(BookEdits.toggleDependency(to.quest, from.quest));
            else if (to == null && onCanvas(mx, my) && isEditing() && Recipes.available()) beginItemLink(from, mx, my);
        }
    }

    private void paintAt(int mx, int my) {
        if (onCanvas(mx, my)) {
            boolean continuous = onCanvas(pointer.x, pointer.y);
            QuestBrush.sweep(continuous ? pointer.x : mx, continuous ? pointer.y : my, mx, my, (x, y) -> {
                Node target = nodeAt(paintNodes, x, y);
                if (target != null && !target.link) brush.touch(target.quest, selected);
            });
        }
        pointer.update(mx, my);
    }

    private void sampleStyle(Quest source) {
        if (!canEditMap() || cachedBook.getQuest(source.getId()) != source) return;
        pendingFrom = null;
        brush = new QuestBrush(source);
        playClick();
    }

    private boolean onCanvas(int mx, int my) {
        return GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH)
            && !GuiUtil.inside(mx, my, listX, listY, listW, listH);
    }

    private void toggleCatalog() {
        if (itemPanel != null) closeCatalog();
        else if (isEditing() && chapter != null && Recipes.available()) {
            itemPanel = new QuestItemPanel();
            initGui();
            itemPanel.focus();
        }
        playClick();
    }

    private void closeCatalog() {
        cancelDrag();
        itemPanel.blur();
        itemPanel = null;
        initGui();
    }

    private void beginItemLink(Node from, int mx, int my) {
        pendingX = snap(worldX(mx));
        pendingY = snap(worldY(my));
        if (!freePosition(nodes(), pendingX, pendingY, 1)) return;
        brush = null;
        if (itemPanel == null) toggleCatalog();
        else itemPanel.focus();
        pendingFrom = from;
        // Opening the sidebar narrows the map. Keep the chosen point visible without changing its world position.
        int edge = (int) Math.round(NODE * zoom / 2) + 4;
        double x = mapX(pendingX);
        panX += Math.max(canvasX + edge, Math.min(canvasX + canvasW - edge, x)) - x;
    }

    /** Check the snapped location, including links, at any map zoom. */
    private static boolean freePosition(List<Node> nodes, double x, double y, double size) {
        for (Node node : nodes) {
            double spacing = (node.size + size) * NODE / (2.0 * GRID);
            if (Math.abs(node.x - x) < spacing && Math.abs(node.y - y) < spacing) return false;
        }
        return true;
    }

    private void placeItem(double x, double y) {
        if (!canEditMap() || chapter == null || !freePosition(nodes(), x, y, 1)) return;
        Quest source = pendingFrom == null ? null : pendingFrom.quest;
        ClientQuests.sendEdit(BookEdits.createItemQuest(chapter, x, y, draggedItem, itemCount, source));
        playClick();
    }

    void placeTemplate(QuestTemplates.Entry entry, double x, double y) {
        if (!canEditMap() || chapter == null) return;
        if (!freePosition(nodes(), x, y, entry.size)) ClientQuests.editorMessage("waymark.nei.occupied");
        else if (entry.hasMissingTarget(cachedBook)) ClientQuests.editorMessage("waymark.template.missing");
        else {
            ClientQuests.sendEdit(entry.create(chapter, x, y));
            playClick();
        }
    }

    private void drawItemPlacement(List<Node> nodes, int mx, int my) {
        boolean moving = draggedItem != null && onCanvas(mx, my);
        double x = moving ? snap(worldX(mx)) : pendingX, y = moving ? snap(worldY(my)) : pendingY;
        int cx = (int) Math.round(mapX(x)), cy = (int) Math.round(mapY(y));
        boolean valid = freePosition(nodes, x, y, 1);
        if (pendingFrom != null) {
            GuiUtil.line(
                screenX(pendingFrom),
                screenY(pendingFrom),
                cx,
                cy,
                (float) Math.max(1, 2 * zoom * GuiUtil.guiScale()),
                0xFFFFCC00);
        }
        ItemStack preview = draggedItem == null ? itemPanel.itemAt(mx, my) : draggedItem;
        drawPlacement(cx, cy, 1, QuestShape.SQUARE, 0x72DE9A, preview, valid);
    }

    private void drawPlacement(int cx, int cy, double size, QuestShape shape, int border, ItemStack preview,
        boolean valid) {
        int half = Math.max(4, (int) Math.round(NODE * size * zoom / 2));
        MapArt.begin();
        MapArt.node(cx, cy, half, shape, valid ? border : 0xFF6060, QuestState.AVAILABLE, false, false, false, false);
        MapArt.end();
        if (preview == null) drawCenteredString(fontRendererObj, "+", cx, cy - 4, 0xFFCC66);
        else {
            double scale = (half - 2) * shape.iconScale / 8.0;
            GL11.glPushMatrix();
            GL11.glTranslated(cx, cy, 0);
            GL11.glScaled(scale, scale, 1);
            GuiUtil.item(preview, -8, -8);
            GL11.glPopMatrix();
        }
        if (!valid)
            drawCenteredString(fontRendererObj, I18n.format("waymark.nei.occupied"), cx, cy + half + 3, 0xFF6666);
        else if (draggedItem != null) drawCenteredString(fontRendererObj, "×" + itemCount, cx, cy + half + 3, 0xFFFFFF);
    }

    private static boolean isAltKeyDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
    }

    private ChapterList.Row rowAt(int my) {
        int offset = my - listY - 2 + listScroll;
        return offset < 0 ? null : chapterList.at(offset / ROW);
    }

    private ChapterList.Row dropTarget(int my) {
        int index = (my - listY - 2 + listScroll) / ROW;
        return chapterList.at(
            Math.max(
                0,
                Math.min(
                    chapterList.rows()
                        .size() - 1,
                    index)));
    }

    private void groupPrompt(String key, String initial, java.util.function.Consumer<String> accept) {
        prompt = new TextPrompt(fontRendererObj, width, height, I18n.format(key), initial, 96, value -> {
            String name = value.trim();
            if (!name.isEmpty() && !name.equals(initial)) accept.accept(name);
        });
    }

    private void openChapterMenu(ChapterList.Row row, int mx, int my) {
        menu = new ContextMenu(mx, my);
        Chapter clicked = row == null ? null : row.chapter;
        String group = row == null ? "" : row.group;
        if (!group.isEmpty()) menu.add(I18n.format("waymark.group.add"), () -> {
            openPrompt(I18n.format("waymark.group.child_title"), "", value -> {
                if (value.trim()
                    .isEmpty()) return;
                chapterList.setOpen(group, true);
                ClientQuests.sendEdit(BookEdits.createChapter(value.trim(), group));
            });
        });
        if (row != null && row.header())
            menu.add(I18n.format("waymark.group.rename"), () -> groupPrompt("waymark.group.rename", group, name -> {
                if (chapterList.contains(name)) {
                    ClientQuests.editorMessage("waymark.group.duplicate");
                    return;
                }
                chapterList.setOpen(name, chapterList.isOpen(group));
                ClientQuests.sendEdit(BookEdits.renameGroup(group, name));
            }));
        menu.add(I18n.format("waymark.group.create"), () -> groupPrompt("waymark.group.name", "", name -> {
            if (chapterList.contains(name)) {
                ClientQuests.editorMessage("waymark.group.duplicate");
                return;
            }
            chapterList.setOpen(name, true);
            ClientQuests.sendEdit(BookEdits.createChapter(I18n.format("waymark.edit.new_chapter_title"), name));
        }));
        menu.add(
            I18n.format("waymark.edit.new_chapter"),
            () -> ClientQuests.sendEdit(BookEdits.createChapter(I18n.format("waymark.edit.new_chapter_title"))));
        if (clicked == null) return;
        menu.add(I18n.format("waymark.group.move"), () -> groupPrompt("waymark.group.move", group, name -> {
            chapterList.setOpen(name, true);
            ClientQuests.sendEdit(BookEdits.moveChapter(clicked, row.index, name));
        }));
        if (!group.isEmpty()) menu.add(
            I18n.format("waymark.group.remove"),
            () -> ClientQuests.sendEdit(BookEdits.moveChapter(clicked, row.index, "")));
        menu.add(
            I18n.format("waymark.edit.edit_chapter"),
            () -> mc.displayGuiScreen(new ChapterEditScreen(this, clicked)));
        menu.add(I18n.format("waymark.background.menu"), () -> editBackground(clicked));
        menu.addDangerous(
            I18n.format("waymark.edit.delete_chapter"),
            I18n.format("waymark.edit.confirm"),
            () -> ClientQuests.sendEdit(BookEdits.deleteChapter(clicked)));
    }

    private BackgroundScreen editBackground(Chapter target) {
        if (!isEditing() || target == null
            || ClientQuests.getBook() != target.getBook()
            || target.getBook()
                .get(target.getId()) != target)
            return null;
        if (target != chapter) selectChapter(target);
        BackgroundScreen screen = new BackgroundScreen(this, chapter);
        mc.displayGuiScreen(screen);
        return screen;
    }

    /** A checkable menu entry that switches the quest to {@code mode}, or back to always visible if it is on. */
    private static void visibilityToggle(ContextMenu menu, Quest quest, Visibility mode, String key) {
        boolean on = quest.getVisibility() == mode;
        menu.add((on ? "§a☑ §r" : "☐ ") + I18n.format(key), () -> {
            JsonObject data = quest.toJson();
            data.remove("visibility");
            if (!on) data.addProperty("visibility", mode.key());
            ClientQuests.sendEdit(BookEdits.updateQuest(quest, data));
        });
    }

    void openLineColor(int current, java.util.function.IntConsumer onAccept) {
        prompt = QuestStyleMenu.colorPrompt(
            fontRendererObj,
            width,
            height,
            current,
            "waymark.line.hex",
            rgb -> onAccept.accept(rgb.getAsInt()));
    }

    void openMapMenu(int mx, int my) {
        if (isEditing() && chapter != null) openEditMenu(null, mx, my);
    }

    private void openEditMenu(Node node, int mx, int my) {
        menu = new ContextMenu(mx, my);
        if (node == null) {
            double imageX = worldX(mx), imageY = worldY(my);
            double x = snap(imageX), y = snap(imageY);
            Chapter target = chapter;
            menu = ObjectEditScreen.typeMenu(this, mx, my, true, task -> {
                JsonObject data = new JsonObject();
                JsonArray tasks = new JsonArray();
                tasks.add(task);
                data.add("tasks", tasks);
                ClientQuests.sendEdit(BookEdits.createQuest(target, x, y, data));
            });
            menu.add(
                "§b" + I18n.format("waymark.template.menu"),
                () -> { if (canEditMap() && target == chapter) TemplateMenu.open(this, mx, my, x, y); });
            menu.add("§b" + I18n.format("waymark.art.menu"), () -> art.createMenu(target, mx, my, imageX, imageY));
            List<MapDecoration> items = target.getDecorations();
            for (int i = items.size() - 1; i >= 0; i--) {
                MapDecoration d = items.get(i);
                if (d.contains(imageX, imageY)) {
                    menu.add(I18n.format("waymark.art.edit_group"), () -> art.editMenu(target, d, mx, my));
                    break;
                }
            }
            if (!selected.isEmpty()) menu.add(I18n.format("waymark.art.frame"), this::frameSelection);
            if (art.hasCopy()) menu.add(I18n.format("waymark.art.paste"), () -> art.paste(target, imageX, imageY));
            menu.add("§b" + I18n.format("waymark.background.insert"), () -> {
                BackgroundScreen screen = editBackground(target);
                if (screen != null) screen.pickAt(imageX, imageY);
            });
            if (!target.getBackgrounds()
                .isEmpty()) menu.add(I18n.format("waymark.background.menu"), () -> editBackground(target));
            if (!clipboard.isEmpty()) menu.add(
                clipboard.get(0)
                    .getIcon(),
                I18n.format("waymark.edit.paste_quests", clipboard.size()),
                () -> paste(x, y));
            Quest copied = ClientQuests.getBook()
                .getQuest(linkClipboard);
            if (copied != null && copied.getChapter() != chapter) menu.add(
                I18n.format("waymark.edit.paste_link", GuiUtil.colorCodes(copied.getDisplayTitle())),
                () -> ClientQuests.sendEdit(BookEdits.addLink(chapter, copied, x, y)));
        } else if (node.link) {
            int index = node.linkIndex;
            addStyleActions(node, mx, my);
            menu.add(
                I18n.format("waymark.edit.remove_link"),
                () -> ClientQuests.sendEdit(BookEdits.deleteLink(chapter, index)));
        } else {
            Quest quest = node.quest;
            int count = selected.contains(quest) ? selected.size() : 1;
            if (selected.contains(quest)) menu.add(I18n.format("waymark.art.frame"), this::frameSelection);
            if (count > 1) {
                menu.add(I18n.format("waymark.batch.menu", count), this::editSelection);
                menu.add(I18n.format("waymark.align.menu", count), this::alignSelection);
                menu.add("§c" + I18n.format("waymark.delete.menu", count), this::confirmDeleteSelection);
            }
            menu.add(I18n.format("waymark.edit.edit_quest"), () -> editQuest(quest));
            addStyleActions(node, mx, my);
            menu.add(I18n.format("waymark.edit.copy_quests", count), () -> copy(quest));
            menu.add(I18n.format("waymark.edit.copy_link"), () -> linkClipboard = quest.getId());
            visibilityToggle(menu, quest, Visibility.NEVER, "waymark.edit.hide_editor_only");
            visibilityToggle(menu, quest, Visibility.UNLOCKED, "waymark.edit.hide_until_unlocked");
            menu.addDangerous(
                I18n.format("waymark.edit.delete_quest"),
                I18n.format("waymark.edit.confirm"),
                () -> ClientQuests.sendEdit(BookEdits.deleteQuest(quest)));
        }
    }

    private void addStyleActions(Node node, int mx, int my) {
        menu.addShape("§b" + I18n.format("waymark.brush.sample"), node.quest.getShape(), () -> sampleStyle(node.quest));
        menu.add(
            I18n.format("waymark.template.save"),
            () -> {
                if (canEditMap() && cachedBook.getQuest(node.quest.getId()) == node.quest)
                    TemplateMenu.save(this, node.quest);
            });
        Set<Quest> targets = !node.link && selected.contains(node.quest) ? new LinkedHashSet<>(selected)
            : Collections.singleton(node.quest);
        QuestBook book = node.quest.getBook();
        int version = book.getVersion();
        for (QuestSetting field : new QuestSetting[] { QuestSetting.SHAPE, QuestSetting.BORDER_COLOR }) {
            String label = I18n.format((node.link ? "waymark.style.link." : "waymark.batch.") + field.key);
            if (targets.size() > 1) label += " (" + targets.size() + ")";
            menu.add("§b" + label + "...", () -> {
                if (isEditing() && book == ClientQuests.getBook() && version == book.getVersion()) {
                    menu = new QuestStyleMenu(this, mx, my, targets, field, dialog -> prompt = dialog);
                }
            });
        }
        List<Quest> sources = new ArrayList<>();
        for (Quest source : node.quest.getDependencies()) {
            if (node.quest.isLineHidden(source)) continue;
            if (source.getChapter() == chapter || chapter.getLinks()
                .stream()
                .anyMatch(link -> link.getQuestId() == source.getId())) sources.add(source);
        }
        if (!sources.isEmpty()) menu.add("§b" + I18n.format("waymark.line.incoming", sources.size()), () -> {
            if (isEditing() && book == ClientQuests.getBook() && version == book.getVersion())
                menu = LineStyleMenu.incoming(this, mx, my, node.quest, sources, 0);
        });
    }

    private boolean canEditSelection() {
        return canEditMap() && !selected.isEmpty();
    }

    private boolean canEditMap() {
        return isEditing() && cachedBook != null
            && cachedBook == ClientQuests.getBook()
            && cachedBook.getVersion() == cachedBookVersion;
    }

    private void editSelection() {
        if (canEditSelection()) mc.displayGuiScreen(new QuestBatchScreen(this, selected));
    }

    private void frameSelection() {
        if (canEditSelection()) art.frame(chapter, selected);
    }

    void selectInside(MapDecoration group) {
        if (!isEditing() || chapter == null
            || !chapter.getDecorations()
                .contains(group))
            return;
        selected.clear();
        for (Quest q : chapter.getQuests()) if (group.contains(q)) selected.add(q);
    }

    private void confirmDeleteSelection() {
        if (canEditSelection()) mc.displayGuiScreen(new QuestDeleteScreen(this, selected));
    }

    private void alignSelection() {
        if (!canEditSelection()) return;
        // Keep the menu on the side opposite the selected quests so the preview remains visible.
        double center = selected.stream()
            .mapToDouble(Quest::getX)
            .average()
            .orElse(0);
        menu = new AlignmentMenu(panX + center * GRID * zoom < 0 ? width : MARGIN, canvasY);
    }

    private final class AlignmentMenu extends ContextMenu {

        private final QuestLayout[] layouts = QuestLayout.values();
        private int hovered = -1;
        private Map<Quest, QuestLayout.Position> preview = Collections.emptyMap();

        AlignmentMenu(int x, int y) {
            super(x, y);
            for (QuestLayout layout : layouts) {
                add(
                    I18n.format("waymark.align." + layout.key),
                    () -> { if (canEditSelection()) ClientQuests.sendEdit(BookEdits.alignQuests(selected, layout)); });
            }
        }

        void previewAt(int mx, int my) {
            int index = hoveredIndex(mx, my);
            if (index == hovered) return;
            hovered = index;
            preview = index < 0 ? Collections.emptyMap() : layouts[index].preview(selected);
        }
    }

    void clearQuestCopy() {
        clipboard.clear();
    }

    private void copy(Quest anchor) {
        art.clearCopy();
        clipboard.clear();
        clipboard.add(anchor);
        if (selected.contains(anchor)) for (Quest q : selected) if (q != anchor) clipboard.add(q);
        playClick();
    }

    private void paste(double x, double y) {
        if (clipboard.isEmpty() || chapter == null) return;
        Quest anchor = clipboard.get(0);
        ClientQuests
            .sendEdit(BookEdits.group(BookEdits.COPY_QUESTS, clipboard, chapter, x - anchor.getX(), y - anchor.getY()));
        selected.clear();
        playClick();
    }

    private boolean mapShortcut(int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (brush != null && (drag == Drag.NONE || drag == Drag.PAINT)) {
                cancelDrag();
                brush = null;
            } else if (drag != Drag.NONE) cancelDrag();
            else if (itemPanel != null) closeCatalog();
            else if (!selected.isEmpty()) selected.clear();
            else return false;
            return true;
        }
        if (drag != Drag.NONE || chapter == null) return false;
        if (key == Keyboard.KEY_DELETE && !selected.isEmpty()) {
            if (!Keyboard.isRepeatEvent()) confirmDeleteSelection();
            return true;
        }
        if (!isCtrlKeyDown()) return false;
        if (key == Keyboard.KEY_G && !selected.isEmpty()) {
            if (!Keyboard.isRepeatEvent()) frameSelection();
            return true;
        }
        if (key == Keyboard.KEY_B) {
            if (!Keyboard.isRepeatEvent()) editBackground(chapter);
            return true;
        }
        if (selected.size() > 1 && (key == Keyboard.KEY_E || key == Keyboard.KEY_L)) {
            if (!Keyboard.isRepeatEvent()) {
                if (key == Keyboard.KEY_E) editSelection();
                else alignSelection();
            }
            return true;
        }
        if (key == Keyboard.KEY_A) {
            selected.clear();
            selected.addAll(chapter.getQuests());
            return true;
        }
        int mx = Mouse.getX() * width / mc.displayWidth;
        int my = height - Mouse.getY() * height / mc.displayHeight - 1;
        boolean onMap = onCanvas(mx, my);
        if (key == Keyboard.KEY_T && onMap) {
            if (!Keyboard.isRepeatEvent() && canEditMap()) {
                pendingFrom = null;
                brush = null;
                TemplateMenu.open(this, mx, my, snap(worldX(mx)), snap(worldY(my)));
            }
            return true;
        }
        if (key == Keyboard.KEY_C && isShiftKeyDown() && onMap) {
            Node hovered = nodeAt(nodes(), mx, my);
            if (hovered != null && !Keyboard.isRepeatEvent()) sampleStyle(hovered.quest);
            return true;
        }
        if (key == Keyboard.KEY_C) {
            Node hovered = onMap ? nodeAt(nodes(), mx, my) : null;
            if (!selected.isEmpty()) copy(
                hovered != null && isSelected(hovered) ? hovered.quest
                    : selected.iterator()
                        .next());
            else if (hovered != null && !hovered.link) copy(hovered.quest);
            else if (onMap && hovered == null) {
                DecorationView decoration = art.hit(chapter, mx, my);
                if (decoration != null) art.copy(decoration.item);
            }
            return true;
        }
        if (key == Keyboard.KEY_V && onMap) {
            if (art.hasCopy()) {
                if (!Keyboard.isRepeatEvent()) art.paste(chapter, worldX(mx), worldY(my));
            } else paste(snap(worldX(mx)), snap(worldY(my)));
            return true;
        }
        return false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || menu != null || prompt != null) return;
        int mx = Mouse.getEventX() * width / mc.displayWidth;
        int my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (questView != null) {
            questView.scroll(wheel > 0 ? -1 : 1);
        } else if (drag == Drag.ITEM) {
            int step = isCtrlKeyDown() ? 10 : 1;
            itemCount = Math.max(1, Math.min(999999, itemCount + (wheel > 0 ? step : -step)));
        } else if (itemPanel != null && itemPanel.contains(mx, my)) {
            itemPanel.turn(wheel > 0 ? -1 : 1);
        } else if (GuiUtil.inside(mx, my, listX, listY, listW, listH)) {
            listScroll += wheel > 0 ? -ROW : ROW;
        } else if (drag == Drag.NONE && chapter != null && GuiUtil.inside(mx, my, canvasX, canvasY, canvasW, canvasH)) {
            zoomAt(mx, my, wheel > 0 ? 1.2 : 1 / 1.2);
        }
    }

    /** Zooms while keeping the point under the cursor in place. */
    void zoomAt(int mx, int my, double factor) {
        double next = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
        double cx = canvasX + canvasW / 2.0;
        double cy = canvasY + canvasH / 2.0;
        double wx = (mx - cx - panX) / zoom;
        double wy = (my - cy - panY) / zoom;
        zoom = next;
        panX = mx - cx - wx * zoom;
        panY = my - cy - wy * zoom;
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (prompt != null) {
            if (prompt.keyTyped(c, key)) prompt = null;
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && menu != null) {
            menu = null;
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && questView != null) {
            closeQuest();
            return;
        }
        if (isEditing() && menu == null && questView == null && drag == Drag.NONE) {
            if (key == Keyboard.KEY_I && isCtrlKeyDown() && Recipes.available() && chapter != null) {
                if (!Keyboard.isRepeatEvent()) toggleCatalog();
                return;
            }
            if (key == Keyboard.KEY_ESCAPE && pendingFrom != null) {
                pendingFrom = null;
                itemPanel.blur();
                return;
            }
            if (itemPanel != null && itemPanel.keyTyped(c, key)) return;
        }
        if (!editMode && menu == null
            && questView == null
            && drag == Drag.NONE
            && isCtrlKeyDown()
            && key == Keyboard.KEY_T) {
            if (!Keyboard.isRepeatEvent()) openTrackingMenu(searchX + 16, MARGIN + 15);
            return;
        }
        if (menu == null && drag == Drag.NONE && isCtrlKeyDown() && key == Keyboard.KEY_F) {
            if (!Keyboard.isRepeatEvent()) openSearch(isShiftKeyDown());
            return;
        }
        // History also works in a quest's detail view and after deleting the last chapter.
        if (isEditing() && menu == null
            && drag == Drag.NONE
            && isCtrlKeyDown()
            && (key == Keyboard.KEY_Z || key == Keyboard.KEY_Y)) {
            // A hover preview would otherwise cover up the result of undo under the cursor.
            brush = null;
            if (!Keyboard.isRepeatEvent()) ClientQuests.sendEdit(BookEdits.history(key == Keyboard.KEY_Y));
            return;
        }
        if (isEditing() && menu == null && questView == null && mapShortcut(key)) return;
        if ((key == Keyboard.KEY_R || key == Keyboard.KEY_U) && hoveredStack != null) {
            Recipes.show(hoveredStack, key == Keyboard.KEY_U);
            return;
        }
        if (questView != null && isEditing() && questView.shortcut(key)) return;
        if (key == ClientEvents.OPEN_BOOK.getKeyCode() && questView == null) {
            mc.displayGuiScreen(null);
            return;
        }
        super.keyTyped(c, key);
    }

    @Override
    public void onGuiClosed() {
        if (itemPanel != null) itemPanel.blur();
        cancelDrag();
        saveView();
    }
}
