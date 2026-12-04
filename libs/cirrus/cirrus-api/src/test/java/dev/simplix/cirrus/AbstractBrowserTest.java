package dev.simplix.cirrus;

import dev.simplix.cirrus.actionhandler.ActionHandler;
import dev.simplix.cirrus.item.CirrusBaseItemStack;
import dev.simplix.cirrus.item.CirrusItem;
import dev.simplix.cirrus.item.CirrusItemType;
import dev.simplix.cirrus.menu.CirrusInventoryType;
import dev.simplix.cirrus.menu.DisplayedMenu;
import dev.simplix.cirrus.menu.Menu;
import dev.simplix.cirrus.menus.AbstractBrowser;
import dev.simplix.cirrus.model.CirrusClickType;
import dev.simplix.cirrus.model.Click;
import dev.simplix.cirrus.player.CirrusPlayerWrapper;
import dev.simplix.cirrus.service.CirrusServiceRegistry;
import dev.simplix.cirrus.service.MenuBuildService;
import dev.simplix.cirrus.text.CirrusChatElement;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

public class AbstractBrowserTest {

    @Test
    public void elementsFillThePagesAroundTheInterceptedSlot() {
        RecordingMenuBuildService menuBuildService = registerMenuBuildService();
        try {
            InterceptingBrowser browser = new InterceptingBrowser();

            browser.display(player());

            assertEquals(4, browser.totalPages());
            assertEquals(1, browser.currentPageNumber());
            Menu firstPage = menuBuildService.opened.get(0);
            assertEquals(CirrusInventoryType.GENERIC_9X6, firstPage.type());
            assertEquals("Elements (1/4)", firstPage.title());
            assertEquals("0", nameAt(firstPage, 0));
            assertEquals("44", nameAt(firstPage, 44));
            assertEquals(CirrusItemType.ACACIA_BOAT, itemAt(firstPage, 45).itemType());
            assertEquals("45", nameAt(firstPage, 46));
            assertEquals("52", nameAt(firstPage, 53));
        } finally {
            CirrusServiceRegistry.unregister(MenuBuildService.class, menuBuildService);
        }
    }

    @Test
    public void nullElementsAreFetchedAgainOnTheNextDisplay() {
        RecordingMenuBuildService menuBuildService = registerMenuBuildService();
        try {
            LazyBrowser browser = new LazyBrowser();

            browser.display(player());
            browser.display(player());

            assertEquals(2, browser.elementCalls.get());
        } finally {
            CirrusServiceRegistry.unregister(MenuBuildService.class, menuBuildService);
        }
    }

    private static CirrusBaseItemStack itemAt(Menu page, int slot) {
        CirrusBaseItemStack item = page.get(slot);
        assertNotNull(item, "slot " + slot);
        return item;
    }

    private static String nameAt(Menu page, int slot) {
        return itemAt(page, slot).displayName().asLegacyText();
    }

    @Test
    public void anInitialPageSetBeforeDisplayIsTheDisplayedPage() {
        RecordingMenuBuildService menuBuildService = registerMenuBuildService();
        try {
            ThreePageBrowser browser = new ThreePageBrowser();
            browser.startAt(2);

            browser.display(player());

            assertEquals(3, browser.currentPageNumber());
            assertEquals("Reports (3/3)", menuBuildService.opened.get(0).title());
        } finally {
            CirrusServiceRegistry.unregister(MenuBuildService.class, menuBuildService);
        }
    }

    @Test
    public void anInitialPageBeyondTheLastPageOpensTheLastPage() {
        RecordingMenuBuildService menuBuildService = registerMenuBuildService();
        try {
            ThreePageBrowser browser = new ThreePageBrowser();
            browser.startAt(7);

            browser.display(player());

            assertEquals(3, browser.currentPageNumber());
            assertEquals("Reports (3/3)", menuBuildService.opened.get(0).title());
        } finally {
            CirrusServiceRegistry.unregister(MenuBuildService.class, menuBuildService);
        }
    }

    @Test
    public void aClickSelectsTheElementAtItsPositionEvenWhenElementsPrintAlike() {
        RecordingMenuBuildService menuBuildService = registerMenuBuildService();
        try {
            AlikeElement first = new AlikeElement();
            AlikeElement second = new AlikeElement();
            AlikeBrowser browser = new AlikeBrowser(Arrays.asList(first, second));
            browser.display(player());
            Menu page = menuBuildService.opened.get(0);

            click(page, 0);
            click(page, 1);

            assertEquals(2, browser.clicked.size());
            assertSame(first, browser.clicked.get(0));
            assertSame(second, browser.clicked.get(1));
        } finally {
            CirrusServiceRegistry.unregister(MenuBuildService.class, menuBuildService);
        }
    }

    private static void click(Menu page, int slot) {
        DisplayedMenu displayedMenu = new DisplayedMenu(page, 0, player(), null, 0L, new AtomicBoolean());
        ActionHandler handler = page.actionHandler(slot).orElseThrow(AssertionError::new);
        handler.handle(new Click(CirrusClickType.LEFT_CLICK, displayedMenu, page.get(slot), slot));
    }

    private static RecordingMenuBuildService registerMenuBuildService() {
        RecordingMenuBuildService menuBuildService = new RecordingMenuBuildService();
        CirrusServiceRegistry.register(MenuBuildService.class, menuBuildService);
        return menuBuildService;
    }

    private static CirrusPlayerWrapper player() {
        return (CirrusPlayerWrapper) Proxy.newProxyInstance(CirrusPlayerWrapper.class.getClassLoader(),
            new Class<?>[]{CirrusPlayerWrapper.class}, (proxy, method, arguments) -> null);
    }

    private static final class RecordingMenuBuildService implements MenuBuildService {

        private final List<Menu> opened = new ArrayList<>();

        @Override
        public DisplayedMenu openAndBuildMenu0(Menu menu, CirrusPlayerWrapper playerWrapper) {
            opened.add(menu);
            return null;
        }

        @Override
        public void updateMenu(DisplayedMenu displayedMenu) {
        }

        @Override
        public void closeMenu0(DisplayedMenu displayedMenu) {
        }
    }

    private static final class ThreePageBrowser extends AbstractBrowser<String> {

        private ThreePageBrowser() {
            title("Reports");
            fixedSize(CirrusInventoryType.GENERIC_9X1);
        }

        private void startAt(int pageIndex) {
            setInitialPage(pageIndex);
        }

        @Override
        protected void handleClick(Click click, String value) {
        }

        @Override
        protected Collection<String> elements() {
            List<String> elements = new ArrayList<>();
            for (int i = 0; i < 27; i++) {
                elements.add(Integer.toString(i));
            }
            return elements;
        }

        @Override
        protected CirrusItem map(String element) {
            return CirrusItem.of(CirrusItemType.STONE, CirrusChatElement.ofLegacyText(element));
        }
    }

    private static final class InterceptingBrowser extends AbstractBrowser<String> {

        private InterceptingBrowser() {
            title("Elements");
        }

        @Override
        protected void handleClick(Click click, String value) {
        }

        @Override
        protected Collection<String> elements() {
            List<String> elements = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                elements.add(Integer.toString(i));
            }
            return elements;
        }

        @Override
        protected CirrusItem map(String element) {
            return CirrusItem.of(CirrusItemType.STONE, CirrusChatElement.ofLegacyText(element));
        }

        @Override
        protected Map<Integer, CirrusItem> intercept(int menuSize) {
            return Collections.singletonMap(
                menuSize - 9,
                CirrusItem.of(CirrusItemType.ACACIA_BOAT, CirrusChatElement.ofLegacyText("next page")));
        }
    }

    private static final class AlikeElement {

        @Override
        public String toString() {
            return "alike";
        }
    }

    private static final class AlikeBrowser extends AbstractBrowser<AlikeElement> {

        private final List<AlikeElement> elements;
        private final List<AlikeElement> clicked = new ArrayList<>();

        private AlikeBrowser(List<AlikeElement> elements) {
            this.elements = elements;
            title("Alike");
        }

        @Override
        protected void handleClick(Click click, AlikeElement value) {
            clicked.add(value);
        }

        @Override
        protected Collection<AlikeElement> elements() {
            return elements;
        }

        @Override
        protected CirrusItem map(AlikeElement element) {
            return CirrusItem.of(CirrusItemType.STONE, CirrusChatElement.ofLegacyText("alike"));
        }
    }

    private static final class LazyBrowser extends AbstractBrowser<String> {

        private final AtomicInteger elementCalls = new AtomicInteger();

        @Override
        protected void handleClick(Click click, String value) {
        }

        @Override
        protected Collection<String> elements() {
            if (elementCalls.incrementAndGet() == 1) {
                return null;
            }
            return Collections.emptyList();
        }

        @Override
        protected CirrusItem map(String element) {
            return CirrusItem.of(CirrusItemType.STONE, CirrusChatElement.ofLegacyText(element));
        }
    }
}
