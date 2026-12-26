package com.crazerium.waymark.client.compat;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import net.minecraft.item.ItemStack;

import com.crazerium.waymark.Waymark;

import codechicken.nei.ItemList;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.SearchField;
import codechicken.nei.api.ItemFilter;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read-only view of NEI's sorted items. Does not change the inventory search, page or held stack. */
@SideOnly(Side.CLIENT)
public final class NeiCatalog {

    private List<ItemStack> source, results = Collections.emptyList();
    private String query;
    private CompletableFuture<List<ItemStack>> pending;
    private boolean requested, failed;
    private String status;

    public String initialQuery() {
        try {
            return NEIClientConfig.isLoaded() ? NEIClientConfig.getSearchExpression() : "";
        } catch (RuntimeException | LinkageError e) {
            Waymark.LOG.warn("Could not read the initial NEI search", e);
            return "";
        }
    }

    /** Poll from the GUI thread. Never queue another scan while a previous search is still running. */
    public List<ItemStack> find(String text) {
        if (failed) return Collections.emptyList();
        try {
            if (!NEIClientConfig.isLoaded() || !LayoutManager.itemsLoaded || !ItemList.loadFinished) {
                boolean enabled = NEIClientConfig.isLoaded() && NEIClientConfig.isEnabled();
                if (enabled && !LayoutManager.itemsLoaded && !requested) {
                    // The player can open the book before opening any GuiContainer.
                    ItemList.loadItems.restart();
                    requested = true;
                }
                status = NEIClientConfig.isLoaded() && !enabled ? "waymark.nei.disabled" : "waymark.nei.loading";
                return Collections.emptyList();
            }
            requested = false;
            List<ItemStack> items = ItemList.items;
            if (source != items || !text.equals(query)) {
                if (pending != null && !pending.isDone()) {
                    status = "waymark.nei.loading";
                    return text.isEmpty() ? items : Collections.emptyList();
                }
                source = items;
                query = text;
                results = text.isEmpty() ? items : Collections.emptyList();
                pending = text.isEmpty() ? null : CompletableFuture.supplyAsync(() -> {
                    ItemFilter filter = SearchField.getFilter(text);
                    return items.parallelStream()
                        .filter(filter::matches)
                        .collect(Collectors.toList());
                }, ItemList.forkJoinPool);
            }
            if (pending != null && pending.isDone()) {
                try {
                    results = pending.join();
                } catch (RuntimeException e) {
                    Waymark.LOG.warn("NEI could not filter the quest editor catalog", e);
                    results = Collections.emptyList();
                }
                pending = null;
            }
            status = pending == null ? "waymark.nei.empty" : "waymark.nei.loading";
            return results;
        } catch (RuntimeException | LinkageError e) {
            failed = true;
            status = "waymark.nei.failed";
            Waymark.LOG.error("Could not load the NEI quest editor catalog", e);
            return Collections.emptyList();
        }
    }

    public String status() {
        return status;
    }
}
