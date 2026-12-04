package dev.simplix.cirrus;

import dev.simplix.cirrus.actionhandler.RegisteredActionHandler;
import dev.simplix.cirrus.menus.SimpleMenu;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleMenuTest {

    @Test
    void actionHandlersAreRegisteredOnceAcrossRepeatedDisplays() {
        CountingMenu menu = new CountingMenu();

        menu.handleDisplay();
        menu.handleDisplay();

        assertEquals(1, menu.registrations);
        List<String> names = menu.actionHandlers().stream()
            .map(RegisteredActionHandler::name)
            .collect(Collectors.toList());
        assertEquals(2, names.size());
        assertTrue(names.contains("open"));
        assertTrue(names.contains("close"));
    }

    private static final class CountingMenu extends SimpleMenu {

        private int registrations;

        @Override
        protected void registerActionHandlers() {
            registrations++;
            registerActionHandler("open", click -> { });
            registerActionHandler("close", click -> { });
        }
    }
}
