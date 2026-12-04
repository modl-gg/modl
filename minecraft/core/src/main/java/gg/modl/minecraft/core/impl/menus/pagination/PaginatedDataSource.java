package gg.modl.minecraft.core.impl.menus.pagination;

import gg.modl.minecraft.core.util.Futures;
import gg.modl.minecraft.core.util.PluginLogger;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiFunction;
import java.util.logging.Logger;

public class PaginatedDataSource<T> {
    private static final Logger logger = Logger.getLogger(PaginatedDataSource.class.getName());
    private static final PluginLogger pluginLogger = PluginLogger.fromJul(logger);

    private final List<T> loadedItems = new ArrayList<>();
    private int totalCount;
    private int generation;
    private int nextApiPage = 1;
    private int loadedOfNextApiPage;
    private @Nullable CompletableFuture<Void> inFlight;
    private final int pageSize;
    private final BiFunction<Integer, Integer, CompletableFuture<FetchResult<T>>> fetcher;

    public PaginatedDataSource(int pageSize, BiFunction<Integer, Integer, CompletableFuture<FetchResult<T>>> fetcher) {
        this.pageSize = pageSize;
        this.fetcher = fetcher;
    }

    public void initialize(List<T> initialItems, int totalCount) {
        synchronized (loadedItems) {
            loadedItems.clear();
            loadedItems.addAll(initialItems);
            this.totalCount = totalCount;
            this.nextApiPage = initialItems.size() / pageSize + 1;
            this.loadedOfNextApiPage = initialItems.size() % pageSize;
            this.generation++;
        }
    }

    public List<T> getAllLoadedItems() {
        synchronized (loadedItems) {
            return new ArrayList<>(loadedItems);
        }
    }

    public int getTotalCount() {
        synchronized (loadedItems) {
            return totalCount;
        }
    }

    public int getTotalMenuPages() {
        synchronized (loadedItems) {
            return Math.max(1, (int) Math.ceil((double) totalCount / pageSize));
        }
    }

    public boolean isPageLoaded(int menuPage) {
        synchronized (loadedItems) {
            int requiredItems = (menuPage + 1) * pageSize;
            return requiredItems <= loadedItems.size() || loadedItems.size() >= totalCount;
        }
    }

    public void prefetchIfNeeded(int currentMenuPage) {
        synchronized (loadedItems) {
            int nextPageStart = (currentMenuPage + 1) * pageSize;
            if (nextPageStart >= totalCount || nextPageStart < loadedItems.size()) {
                return;
            }
        }
        Futures.ignoreResult(fetchNext(), pluginLogger);
    }

    public CompletableFuture<Void> fetchNext() {
        CompletableFuture<Void> loaded;
        int apiPage;
        int fetchGeneration;
        synchronized (loadedItems) {
            CompletableFuture<Void> running = inFlight;
            if (running != null) return running;
            loaded = new CompletableFuture<>();
            inFlight = loaded;
            apiPage = nextApiPage;
            fetchGeneration = generation;
        }

        CompletableFuture<FetchResult<T>> fetchFuture;
        try {
            fetchFuture = fetcher.apply(apiPage, pageSize);
        } catch (RuntimeException e) {
            finish(loaded, e);
            return loaded;
        }
        Futures.whenComplete(fetchFuture, (result, failure) -> {
            @Nullable Throwable outcome = failure;
            if (outcome == null) {
                try {
                    apply(apiPage, fetchGeneration, Objects.requireNonNull(result, "page result"));
                } catch (RuntimeException e) {
                    outcome = e;
                }
            }
            finish(loaded, outcome);
        }, pluginLogger);
        return loaded;
    }

    private void apply(int apiPage, int fetchGeneration, FetchResult<T> result) {
        synchronized (loadedItems) {
            if (fetchGeneration != generation) {
                pluginLogger.debug("Dropping stale page fetch " + apiPage + " from generation "
                        + fetchGeneration + " (current generation " + generation + ").");
                return;
            }
            List<T> items = result.items();
            int alreadyLoaded = Math.min(loadedOfNextApiPage, items.size());
            if (alreadyLoaded > 0) {
                pluginLogger.debug("Page fetch " + apiPage + " overlapped " + alreadyLoaded + " loaded items.");
            }
            loadedItems.addAll(items.subList(alreadyLoaded, items.size()));
            if (items.size() < pageSize) {
                if (loadedItems.size() < result.totalCount()) {
                    pluginLogger.debug("Page fetch " + apiPage + " came back short (" + items.size() + " of "
                            + pageSize + "), ending the list at " + loadedItems.size() + " items.");
                }
                totalCount = loadedItems.size();
                loadedOfNextApiPage = items.size();
                return;
            }
            totalCount = Math.max(result.totalCount(), loadedItems.size());
            nextApiPage = apiPage + 1;
            loadedOfNextApiPage = 0;
        }
    }

    private void finish(CompletableFuture<Void> loaded, @Nullable Throwable failure) {
        synchronized (loadedItems) {
            if (inFlight == loaded) inFlight = null;
        }
        if (failure == null) loaded.complete(null);
        else loaded.completeExceptionally(failure);
    }

    public boolean isFetching() {
        synchronized (loadedItems) {
            return inFlight != null;
        }
    }

    public static class FetchResult<T> {
        private final List<T> items;
        private final int totalCount;

        public FetchResult(List<T> items, int totalCount) {
            this.items = items;
            this.totalCount = totalCount;
        }

        public List<T> items() { return this.items; }
        public int totalCount() { return this.totalCount; }
    }
}
