package view;

import model.ActivityLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The first line of the screens that share a key of the main menu: Back, the ribbon of the group and the tabs of its
 * screens. My progress holds Achievements, Game History, Daily Challenge and Practice; Player management holds the
 * Player directory and the Admin inbox; System monitoring holds the Activity Log and the System report.
 */
class ScreenTabsTest {

    @AfterEach
    void forget() {
        ScreenTabs.setListener(null);
        ScreenTabs.setPlayerName(null);
    }

    private static List<ScreenTabs.TabKey> keys(Container screen) {
        return ComponentFinder.find(screen, ScreenTabs.TabKey.class);
    }

    private static void layOut(Container part) {
        part.doLayout();
        for (Component child : part.getComponents()) {
            if (child instanceof Container inner) {
                layOut(inner);
            }
        }
    }

    /**
     * The line of a screen shows every tab of its group, in the order of the group, and marks only its own as open.
     */
    @Test
    void aLineShowsEveryTabOfItsGroupAndMarksItsOwn() {
        for (ScreenTabs.Tab open : ScreenTabs.Tab.values()) {
            JComponent line = ScreenTabs.topLine(Widgets.PageLayout.backButton(), open);
            List<ScreenTabs.Tab> wanted = new ArrayList<>();
            for (ScreenTabs.Tab tab : ScreenTabs.Tab.values()) {
                if (tab.group() == open.group()) {
                    wanted.add(tab);
                }
            }
            List<ScreenTabs.TabKey> shown = keys(line);
            assertAll(open.name(),
                    () -> assertEquals(wanted, shown.stream().map(ScreenTabs.TabKey::tab).toList()),
                    () -> assertEquals(List.of(open), shown.stream().filter(ScreenTabs.TabKey::isOpen)
                            .map(ScreenTabs.TabKey::tab).toList()),
                    () -> assertEquals("tab." + open.name(), shown.stream().filter(ScreenTabs.TabKey::isOpen)
                            .findFirst().orElseThrow().getName()));
        }
        assertEquals(4, keys(ScreenTabs.topLine(Widgets.PageLayout.backButton(), ScreenTabs.Tab.PRACTICE)).size());
        assertEquals(2, keys(ScreenTabs.topLine(Widgets.PageLayout.backButton(), ScreenTabs.Tab.INBOX)).size());
        assertEquals(2, keys(ScreenTabs.topLine(Widgets.PageLayout.backButton(), ScreenTabs.Tab.SYSTEM_REPORT)).size());
    }

    /**
     * A tab tells the listener which screen the user asked for; the tab of the screen that is open tells nothing.
     */
    @Test
    void aTabTellsWhichScreenWasAskedFor() {
        List<ScreenTabs.Tab> asked = new ArrayList<>();
        ScreenTabs.setListener(asked::add);
        JComponent line = ScreenTabs.topLine(Widgets.PageLayout.backButton(), ScreenTabs.Tab.HISTORY);
        assertTrue(ScreenTabs.press(line, ScreenTabs.Tab.PRACTICE));
        assertTrue(ScreenTabs.press(line, ScreenTabs.Tab.HISTORY), "the open tab is there");
        assertTrue(ScreenTabs.press(line, ScreenTabs.Tab.ACHIEVEMENTS));
        assertFalse(ScreenTabs.press(line, ScreenTabs.Tab.INBOX), "a tab of another group is not on this line");
        assertEquals(List.of(ScreenTabs.Tab.PRACTICE, ScreenTabs.Tab.ACHIEVEMENTS), asked);
    }

    /**
     * The ribbon of My progress carries the name of the logged-in player, and the plain name of the key for a guest;
     * the ribbons of the admin's groups carry the names of their keys.
     */
    @Test
    void theRibbonCarriesThePlayersName() {
        assertEquals(Assets.Texts.get("menu.myProgress"), ScreenTabs.ribbonText(ScreenTabs.Group.PROGRESS));
        ScreenTabs.setPlayerName("Dana");
        assertEquals(Assets.Texts.get("tabs.progressOf", "Dana"), ScreenTabs.ribbonText(ScreenTabs.Group.PROGRESS));
        assertTrue(ScreenTabs.ribbonText(ScreenTabs.Group.PROGRESS).contains("Dana"));
        assertEquals(Assets.Texts.get("menu.playerManagement"), ScreenTabs.ribbonText(ScreenTabs.Group.PLAYERS));
        assertEquals(Assets.Texts.get("menu.systemMonitoring"), ScreenTabs.ribbonText(ScreenTabs.Group.SYSTEM));
        ScreenTabs.setPlayerName(" ");
        assertEquals(Assets.Texts.get("menu.myProgress"), ScreenTabs.ribbonText(ScreenTabs.Group.PROGRESS));
    }

    /**
     * In the smallest window of the game, and with a long name on the ribbon, every tab of My progress is still in
     * sight: the line sets the ribbon and the tabs closer together in place of cutting the last tab.
     */
    @Test
    void everyTabStaysInSightInASmallWindow() throws Exception {
        ScreenTabs.setPlayerName("Maximilian");
        SwingUtilities.invokeAndWait(() -> {
            for (int width : new int[]{1868, 1314, 1228}) {
                JComponent line = ScreenTabs.topLine(Widgets.PageLayout.backButton(), ScreenTabs.Tab.DAILY_CHALLENGE);
                line.setSize(width, line.getPreferredSize().height);
                layOut(line);
                layOut(line);
                for (ScreenTabs.TabKey key : keys(line)) {
                    int end = SwingUtilities.convertPoint(key.getParent(), key.getX() + key.getWidth(), 0, line).x;
                    assertTrue(key.getWidth() >= key.getPreferredSize().width, width + ": " + key.getName()
                            + " has its whole width");
                    assertTrue(end <= width - 230, width + ": " + key.getName() + " ends at " + end
                            + ", before the keys of the corner");
                }
            }
        });
    }

    /**
     * Every screen of a group carries the line of the group with its own tab open.
     */
    @Test
    void everyScreenOfAGroupCarriesItsTabs() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<ScreenTabs.Tab, Container> screens = new java.util.EnumMap<>(ScreenTabs.Tab.class);
            screens.put(ScreenTabs.Tab.ACHIEVEMENTS, new AchievementsPage(List.of(), List.of(), Map.of(), null,
                    () -> { }));
            screens.put(ScreenTabs.Tab.HISTORY, new HistoryPanel());
            screens.put(ScreenTabs.Tab.DAILY_CHALLENGE, new DailyChallengePanel());
            screens.put(ScreenTabs.Tab.PRACTICE, new PracticePanel());
            screens.put(ScreenTabs.Tab.PLAYERS, new PlayersPanel());
            screens.put(ScreenTabs.Tab.INBOX, new AdminInboxPanel());
            screens.put(ScreenTabs.Tab.ACTIVITY_LOG, new ActivityLogPage(List.<ActivityLog.Entry>of(), () -> { }));
            screens.put(ScreenTabs.Tab.SYSTEM_REPORT, new SystemReportPanel());
            assertEquals(ScreenTabs.Tab.values().length, screens.size(), "a screen for every tab");
            screens.forEach((tab, screen) -> {
                List<ScreenTabs.TabKey> open = keys(screen).stream().filter(ScreenTabs.TabKey::isOpen).toList();
                assertEquals(1, open.size(), tab.name());
                assertEquals(tab, open.get(0).tab());
                assertTrue(keys(screen).stream().allMatch(key -> key.tab().group() == tab.group()), tab.name());
            });
        });
    }

    /**
     * Back of the Achievements screen and of the Activity Log is passed on, and both screens are built again every
     * time they are opened.
     */
    @Test
    void theTwoScreensThatWereWindowsPassBackOn() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> calls = new ArrayList<>();
            AchievementsScreen achievements = new AchievementsScreen();
            achievements.setListener(() -> calls.add("achievements"));
            achievements.showBoards(List.of(), List.of(), Map.of(), (board, period, additional, then) -> { }, null);
            Component first = achievements.getComponent(0);
            ComponentFinder.button(achievements, Widgets.PageLayout.backButton().getText()).doClick();
            achievements.showBoards(List.of(), List.of(), Map.of(), (board, period, additional, then) -> { }, "Dana");
            assertEquals(1, achievements.getComponentCount());
            assertTrue(first != achievements.getComponent(0), "built again");

            ActivityLogScreen log = new ActivityLogScreen();
            log.setListener(() -> calls.add("log"));
            log.showEntries(List.of());
            ComponentFinder.button(log, Widgets.PageLayout.backButton().getText()).doClick();
            assertEquals(List.of("achievements", "log"), calls);
        });
    }

    /**
     * The keys of the main menu that hold several screens open the first screen of their group.
     */
    @Test
    void theKeysOfTheGroupsOpenTheirFirstScreen() throws Exception {
        List<String> calls = new ArrayList<>();
        MenuPanel menu = new MenuPanel();
        menu.setListener(AllScreensTest.recorder(MenuPanel.Listener.class, calls));
        menu.showSession(true, "boss");
        SwingUtilities.invokeAndWait(() -> { });
        AbstractButton progress = ComponentFinder.button(menu, Assets.Texts.get("menu.myProgress"));
        progress.doClick();
        ComponentFinder.button(menu, Assets.Texts.get("menu.adminTools")).doClick();
        SwingUtilities.invokeAndWait(() -> { });
        ComponentFinder.button(menu, Assets.Texts.get("menu.playerManagement")).doClick();
        ComponentFinder.button(menu, Assets.Texts.get("menu.systemMonitoring")).doClick();
        assertEquals(List.of("achievementsChosen", "adminPlayersChosen", "activityLogChosen"), calls);
    }
}
