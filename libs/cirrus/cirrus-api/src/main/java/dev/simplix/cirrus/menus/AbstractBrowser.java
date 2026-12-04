package dev.simplix.cirrus.menus;

import com.google.common.collect.Lists;
import dev.simplix.cirrus.Utils;
import dev.simplix.cirrus.actionhandler.ActionHandler;
import dev.simplix.cirrus.actionhandler.RegisteredActionHandler;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.menu.MenuElement;
import dev.simplix.cirrus.model.BusinessItemMap;
import dev.simplix.cirrus.model.CallResult;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.experimental.Accessors;
import lombok.extern.slf4j.Slf4j;

/**
 * Abstract implementation of a browser Represent a menu with a list of items that are browsable.
 * Menu is paginated and the size of the pages are automatically defined This behavior can be
 * overridden using {@link #fixedSize}
 *
 * @param <T> Type of the elements to be displayed
 */
@Getter(AccessLevel.PROTECTED)
@Setter(AccessLevel.PROTECTED)
@Accessors(fluent = true, makeFinal = true)
@NoArgsConstructor
@AllArgsConstructor
@Slf4j
public abstract class AbstractBrowser<T> {

    /**
     * Defines the call result that should
     */
    protected CallResult standardResult = CallResult.DENY_GRABBING;
    //
    //
    //
    @Setter(AccessLevel.NONE)
    private transient final AtomicInteger currentPageIndex = new AtomicInteger(0);
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient int initialPageIndex = 0;
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private final transient List<T> mappedElements = new ArrayList<>();
    private final transient List<RegisteredActionHandler> actionHandlers = new ArrayList<>();
    /**
     * Map of slot index to static MenuElement. These slots will not contain browser items
     * and will remain static across all pages.
     */
    private final transient Map<Integer, MenuElement> interceptedSlots = new HashMap<>();
    private transient List<BrowserPage> pages = new ArrayList<>();
    private BusinessItemMap businessItemMap;
    @NonNull
    private String title;
    /**
     * If this is set to null, the fixedSize of the menu will be determined automatically based on the
     * amount of items the menu will contain. Must at least be capable of holding 18 items.
     */
    private CirrusInventoryType fixedSize = null;
    private boolean built = false;
    public static final String NEXT_PAGE_ACTION_HANDLER = "nextPage";
    public static final String PREVIOUS_PAGE_ACTION_HANDLER = "previousPage";

    //
    //
    //
    public static final String CLICK_ACTION_HANDLER = "Click_";

    public AbstractBrowser(@NonNull BrowserSchematic browserSchematic) {
        loadFrom(browserSchematic);
    }

    public void loadFrom(BrowserSchematic browserSchematic) {
        this.title = browserSchematic.title();
        if (browserSchematic.standardResult() != null) {
            this.standardResult = browserSchematic.standardResult();
        }
        if (browserSchematic.fixedSize() != null) {
            this.fixedSize = browserSchematic.fixedSize();
        }
        if (browserSchematic.businessItemMap() != null) {
            this.businessItemMap = browserSchematic.businessItemMap();
        }
    }

    // ----------------------------------------------------------------------------------------------------
    // API
    // ----------------------------------------------------------------------------------------------------

    public DisplayedMenu display(CirrusPlayerWrapper player) {
        if (!built) {
            build();
        }
        return currentPage().display(player);
    }

    public void registerActionHandler(String name, Consumer<Click> consumer) {
        actionHandlers.add(new RegisteredActionHandler(name, click -> {
            consumer.accept(click);
            return CallResult.DENY_GRABBING;
        }));
    }

    @SuppressWarnings("overloads")
    public void registerActionHandler(String name, ActionHandler actionHandler) {
        actionHandlers.add(new RegisteredActionHandler(name, actionHandler));
    }

    public int currentPageNumber() {
        return currentPageIndex.get() + 1;
    }

    public int totalPages() {
        return pages().size();
    }

    public int nextPageNumber() {
        return currentPageIndex.get() + 2;
    }

    public int previousPageNumber() {
        return currentPageIndex.get();
    }

    public boolean hasNextPage() {
        return currentPageIndex.get() < pageTotal(pages.size()) - 1;
    }

    /**
     * Called before navigating to the next page. Return {@code true} to block the built-in navigation
     * (e.g., when data for the next page has not been loaded yet).
     */
    protected boolean interceptNextPage(Click click) { return false; }

    /**
     * Called before navigating to the previous page. Return {@code true} to block the built-in navigation.
     */
    protected boolean interceptPreviousPage(Click click) { return false; }

    protected void setInitialPage(int pageIndex) {
        initialPageIndex = Math.max(pageIndex, 0);
        if (built) {
            currentPageIndex.set(initialPage());
        }
    }

    private int initialPage() {
        return Math.min(initialPageIndex, Math.max(pages.size() - 1, 0));
    }

    // ----------------------------------------------------------------------------------------------------
    // Methods that might be overridden by subclasses
    // ----------------------------------------------------------------------------------------------------

    public boolean hasPreviousPage() {
        return currentPageIndex.get() > 0;
    }

    protected void registerActionHandlers() {

    }

    protected abstract void handleClick(Click click, T value);

    protected abstract Collection<T> elements();

    protected abstract CirrusItem map(T element);

    protected boolean addPageNumberToTitle() {
        return true;
    }

    protected String titleAddon(List<List<CirrusItem>> pages) {
        int total = pageTotal(pages.size());
        return total <= 1 ? "" : " (" + currentPageNumber() + "/" + total + ")";
    }

    protected int pageTotal(int builtPages) {
        return builtPages;
    }

    protected Map<Integer, CirrusItem> pageControls(int pageIndex, int pageTotal) {
        return Collections.emptyMap();
    }

    /**
     * Override this method to return a map of slots to intercept. Intercepted slots will remain static
     * across all pages and will not contain browser items. The key is the slot index, and the value
     * is the CirrusItem to display at that slot (or null for an empty slot).
     *
     * @param menuSize the total size of the menu (number of slots)
     * @return a map of slot index to CirrusItem (null values create empty intercepted slots)
     */
    protected Map<Integer, CirrusItem> intercept(int menuSize) {
        return Collections.emptyMap();
    }
    // ----------------------------------------------------------------------------------------------------
    // Implementation
    // ----------------------------------------------------------------------------------------------------

    private void build() {
        currentPageIndex.set(0);
        Collection<T> elements = elements();
        if (elements == null) {
            return;
        }

        built = true;
        registerActionHandlers();

        int menuSize = fixedSize == null
                       ? Utils.calculateSizeForContent(elements.size())
                       : Utils.sizeOfType(fixedSize);

        Map<Integer, CirrusItem> interceptMap = intercept(menuSize);
        for (Map.Entry<Integer, CirrusItem> entry : interceptMap.entrySet()) {
            MenuElement element = new MenuElement();
            if (entry.getValue() != null) {
                element.set(entry.getValue());
            }
            interceptedSlots.put(entry.getKey(), element);
        }

        List<Integer> availableSlots = IntStream.range(0, menuSize)
            .filter(slot -> !interceptedSlots.containsKey(slot))
            .boxed()
            .collect(Collectors.toList());

        int maximumItemsPerPage = availableSlots.size();

        mappedElements.clear();
        final List<CirrusItem> collect = new ArrayList<>(elements.size());
        for (T element : elements) {
            collect.add(mapAndPut(element));
        }

        if (maximumItemsPerPage == 0 || collect.isEmpty()) {
            currentPage().type(CirrusInventoryType.GENERIC_9X2);
            currentPage().title(this.title());
            return;
        }

        List<List<CirrusItem>> pages = Lists.partition(collect, maximumItemsPerPage);

        this.pages.clear();
        currentPageIndex.set(0);

        for (List<CirrusItem> page : pages) {
            Menu menu = currentPage();
            menu.type(fixedSize == null ? Utils.calculateTypeForContent(menuSize) : fixedSize);

            for (int i = 0; i < page.size(); i++) {
                CirrusItem cirrusItem = page.get(i);
                int actualSlot = availableSlots.get(i);
                cirrusItem.slot(actualSlot);
                cirrusItem.actionHandler(CLICK_ACTION_HANDLER);
                menu.set(cirrusItem);
            }
            for (Map.Entry<Integer, CirrusItem> control : pageControls(currentPageIndex.get(), pageTotal(pages.size())).entrySet()) {
                menu.set(control.getValue().slot(control.getKey()));
            }

            final String stringToAdd = titleAddon(pages);
            menu.title(this.title() + (addPageNumberToTitle() ? stringToAdd : ""));

            currentPageIndex.incrementAndGet();
        }

        currentPageIndex.set(initialPage());
    }

    private BrowserPage currentPage() {
        int index = Math.max(currentPageIndex.get(), 0);
        BrowserPage got = pages.size() > index ? pages.get(index) : null;
        if (got == null) {
            got = new BrowserPage();
            registerActionHandlersForMenu(got);
            pages.add(got);
        }
        return got;
    }

    private CirrusItem mapAndPut(T element) {
        final CirrusItem result = map(element);
        result.actionArguments(Collections.singletonList(Integer.toString(mappedElements.size())));
        mappedElements.add(element);
        return result;
    }

    private void handleElementClick(Click click) {
        List<String> arguments = click.arguments();
        if (arguments == null || arguments.isEmpty()) {
            return;
        }
        final int index;
        try {
            index = Integer.parseInt(arguments.get(0));
        } catch (NumberFormatException e) {
            return;
        }
        if (index >= 0 && index < mappedElements.size()) {
            this.handleClick(click, mappedElements.get(index));
        }
    }

    private void registerActionHandlersForMenu(Menu menu) {
        menu.registerActionHandler(CLICK_ACTION_HANDLER, this::handleElementClick);
        menu.registerActionHandler(NEXT_PAGE_ACTION_HANDLER, (ActionHandler) (click) -> {
            if (interceptNextPage(click)) return CallResult.DENY_GRABBING;
            if (hasNextPage()) {
                currentPageIndex.incrementAndGet();
                currentPage().display(click.player());
            }
            return CallResult.DENY_GRABBING;
        });

        menu.registerActionHandler(PREVIOUS_PAGE_ACTION_HANDLER, (ActionHandler) (click) -> {
            if (interceptPreviousPage(click)) return CallResult.DENY_GRABBING;
            if (hasPreviousPage()) {
                currentPageIndex.decrementAndGet();
                currentPage().display(click.player());
            }
            return CallResult.DENY_GRABBING;
        });

        for (RegisteredActionHandler actionHandler : actionHandlers()) {
            menu.registerActionHandler(actionHandler.name(), actionHandler.handler());
        }
    }

    @RequiredArgsConstructor
    private class BrowserPage extends SimpleMenu {

        @Override
        protected void handleDisplay0() {
            for (Map.Entry<Integer, MenuElement> entry : interceptedSlots.entrySet()) {
                int slot = entry.getKey();
                MenuElement menuElement = entry.getValue();
                menuElement
                    .item()
                    .ifPresent(baseItemStack -> menuElement.applyChanges(this, slot));
            }
        }
    }

}

