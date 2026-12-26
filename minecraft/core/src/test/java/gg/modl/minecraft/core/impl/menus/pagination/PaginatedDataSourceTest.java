package gg.modl.minecraft.core.impl.menus.pagination;

import gg.modl.minecraft.core.impl.menus.pagination.PaginatedDataSource.FetchResult;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaginatedDataSourceTest {
    private final List<Integer> requestedPages = new ArrayList<>();
    private final Deque<CompletableFuture<FetchResult<Integer>>> pendingFetches = new ArrayDeque<>();
    private final PaginatedDataSource<Integer> dataSource = new PaginatedDataSource<>(2, (page, limit) -> {
        requestedPages.add(page);
        CompletableFuture<FetchResult<Integer>> fetch = new CompletableFuture<>();
        pendingFetches.add(fetch);
        return fetch;
    });

    @Test
    void aSecondFetchWhileOneIsRunningJoinsTheRunningFetch() {
        dataSource.initialize(Arrays.asList(1, 2), 4);

        CompletableFuture<Void> first = dataSource.fetchNext();
        CompletableFuture<Void> second = dataSource.fetchNext();
        answer(Arrays.asList(3, 4), 4);

        assertSame(first, second);
        assertEquals(Collections.singletonList(2), requestedPages);
        assertTrue(first.isDone());
        assertFalse(first.isCompletedExceptionally());
        assertEquals(Arrays.asList(1, 2, 3, 4), dataSource.getAllLoadedItems());
    }

    @Test
    void fullPagesAdvanceTheNextApiPage() {
        dataSource.initialize(Arrays.asList(1, 2), 6);

        requestNextPage();
        answer(Arrays.asList(3, 4), 6);
        requestNextPage();
        answer(Arrays.asList(5, 6), 6);

        assertEquals(Arrays.asList(2, 3), requestedPages);
        assertEquals(Arrays.asList(1, 2, 3, 4, 5, 6), dataSource.getAllLoadedItems());
        assertEquals(6, dataSource.getTotalCount());
    }

    @Test
    void initialItemsNotAlignedToThePageSizeAppendOnlyTheMissingTail() {
        dataSource.initialize(Arrays.asList(1, 2, 3), 6);

        requestNextPage();
        answer(Arrays.asList(3, 4), 6);
        requestNextPage();

        assertEquals(Arrays.asList(2, 3), requestedPages);
        assertEquals(Arrays.asList(1, 2, 3, 4), dataSource.getAllLoadedItems());
    }

    @Test
    void aShortPageWithAStaleLargerTotalEndsTheList() {
        dataSource.initialize(Arrays.asList(1, 2), 6);

        requestNextPage();
        answer(Collections.singletonList(3), 6);
        dataSource.prefetchIfNeeded(1);

        assertEquals(Collections.singletonList(2), requestedPages);
        assertEquals(Arrays.asList(1, 2, 3), dataSource.getAllLoadedItems());
        assertEquals(3, dataSource.getTotalCount());
        assertTrue(dataSource.isPageLoaded(2));
    }

    @Test
    void aStaleFetchDoesNotOverwriteAFreshPage() {
        dataSource.initialize(Arrays.asList(1, 2), 4);

        CompletableFuture<Void> stale = dataSource.fetchNext();
        dataSource.initialize(Arrays.asList(5, 6, 7, 8), 8);
        answer(Arrays.asList(3, 4), 4);

        assertTrue(stale.isDone());
        assertEquals(Arrays.asList(5, 6, 7, 8), dataSource.getAllLoadedItems());
        assertEquals(8, dataSource.getTotalCount());
        assertEquals(4, dataSource.getTotalMenuPages());
    }

    @Test
    void aFailedFetchReportsTheFailureAndKeepsTheLoadedPages() {
        dataSource.initialize(Arrays.asList(1, 2), 6);

        CompletableFuture<Void> loaded = dataSource.fetchNext();
        nextPendingFetch().completeExceptionally(new IllegalStateException("network down"));

        assertTrue(loaded.isCompletedExceptionally());
        assertEquals(Arrays.asList(1, 2), dataSource.getAllLoadedItems());
        assertEquals(6, dataSource.getTotalCount());
        assertEquals(3, dataSource.getTotalMenuPages());
        requestNextPage();
        assertEquals(2, requestedPages.size());
    }

    @Test
    void aFetchAfterAFailureAsksForTheSamePageAgain() {
        dataSource.initialize(Arrays.asList(1, 2), 6);

        requestNextPage();
        nextPendingFetch().completeExceptionally(new IllegalStateException("network down"));
        requestNextPage();

        assertEquals(Arrays.asList(2, 2), requestedPages);
    }

    private void requestNextPage() {
        assertFalse(dataSource.fetchNext().isDone());
    }

    private void answer(List<Integer> items, int totalCount) {
        nextPendingFetch().complete(new FetchResult<>(items, totalCount));
    }

    private CompletableFuture<FetchResult<Integer>> nextPendingFetch() {
        CompletableFuture<FetchResult<Integer>> fetch = pendingFetches.poll();
        if (fetch == null) throw new AssertionError("no page fetch is pending");
        return fetch;
    }
}
