package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbySummary;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoomBrowserPanelTest {
    @Test
    void creationUsesTheChosenArenaAndTheBrowserShowsRoomArenas() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<ArenaId> created = new ArrayList<>();
            var timers = new ArrayList<Timer>();
            var browser = new RoomBrowserPanel(created::add, code -> { }, request -> { },
                    delay -> manualTimer(delay, timers));
            var footer = region(browser, BorderLayout.SOUTH);
            var creation = (JPanel) ((BorderLayout) footer.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
            var arena = (JComboBox<?>) creation.getComponent(1);
            var create = (JButton) creation.getComponent(2);
            create.doClick(0);
            arena.setSelectedIndex(1);
            create.doClick(0);
            assertEquals(List.of(ArenaId.COMBAT, ArenaId.TRAINING), created);
            browser.setBusy(true);
            assertFalse(arena.isEnabled());
            assertFalse(create.isEnabled());

            try {
                browser.showPage(new LobbyList(List.of(new LobbySummary("ABC123", "Host", 1, ArenaId.TRAINING),
                        new LobbySummary("DEF456", "Other host", 2, ArenaId.COMBAT)), false));
                var table = table(browser);
                assertEquals("Arena", table.getColumnName(2));
                assertEquals(1, table.getRowCount());
                assertEquals("Training", table.getValueAt(0, 2));
                assertEquals(80, timers.getLast().getDelay());
                tick(timers.getLast());
                assertEquals(2, table.getRowCount());
                assertEquals("Combat", table.getValueAt(1, 2));
                assertFalse(timers.getLast().isRunning());
            } finally {
                browser.stopReveal();
            }
        });
    }

    @Test
    void filtersAndPagingUseTheWholePageAndCancelOutdatedRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var requests = new ArrayList<ListLobbies>();
            var timers = new ArrayList<Timer>();
            var browser = new RoomBrowserPanel(arena -> { }, code -> { }, requests::add,
                    delay -> manualTimer(delay, timers));
            var filters = region(region(browser, BorderLayout.NORTH), BorderLayout.SOUTH);
            var arenaFilter = (JComboBox<?>) filters.getComponent(1);
            var slotsFilter = (JComboBox<?>) filters.getComponent(3);
            var pages = region(region(browser, BorderLayout.SOUTH), BorderLayout.NORTH);
            var previous = (JButton) pages.getComponent(0);
            var next = (JButton) pages.getComponent(1);
            var refresh = (JButton) pages.getComponent(2);
            var pageInfo = (JLabel) pages.getComponent(3);
            var table = table(browser);
            try {
                browser.setBusy(true);
                assertFalse(arenaFilter.isEnabled());
                assertFalse(slotsFilter.isEnabled());
                browser.setBusy(false);
                arenaFilter.setSelectedIndex(2);
                slotsFilter.setSelectedIndex(2);
                var firstRequest = new ListLobbies(null, ArenaId.TRAINING, 2);
                assertEquals(List.of(new ListLobbies(null, ArenaId.TRAINING, null), firstRequest), requests);

                var page = fullPage();
                browser.showPage(page);
                Timer firstTimer = timers.getLast();
                assertEquals(1, table.getRowCount());
                assertTrue(next.isEnabled());
                next.doClick(0);
                assertEquals(new ListLobbies(page.rooms().getLast().code(), ArenaId.TRAINING, 2), requests.getLast());
                assertFalse(firstTimer.isRunning());
                tick(firstTimer);
                assertEquals(0, table.getRowCount());
                assertTrue(previous.isEnabled());

                browser.showPage(new LobbyList(List.of(
                        new LobbySummary("999991", "Host", 2, ArenaId.TRAINING),
                        new LobbySummary("999992", "Another host", 2, ArenaId.TRAINING)), false));
                Timer secondTimer = timers.getLast();
                tick(firstTimer);
                assertEquals(1, table.getRowCount());
                assertFalse(next.isEnabled());
                previous.doClick(0);
                assertEquals(firstRequest, requests.getLast());
                assertFalse(secondTimer.isRunning());
                tick(secondTimer);
                assertEquals(0, table.getRowCount());

                browser.showPage(page);
                Timer refreshTimer = timers.getLast();
                refresh.doClick(0);
                assertEquals(firstRequest, requests.getLast());
                assertFalse(refreshTimer.isRunning());
                tick(refreshTimer);
                assertEquals(0, table.getRowCount());

                browser.showPage(page);
                next.doClick(0);
                browser.showPage(new LobbyList(page.rooms().subList(0, 2), false));
                Timer filterTimer = timers.getLast();
                arenaFilter.setSelectedIndex(0);
                assertEquals(new ListLobbies(null, null, 2), requests.getLast());
                assertFalse(previous.isEnabled());
                assertFalse(filterTimer.isRunning());
                browser.showPage(new LobbyList(List.of(), false));
                tick(filterTimer);
                assertEquals(0, table.getRowCount());
                assertEquals("No matching rooms", pageInfo.getText());
                assertFalse(next.isEnabled());
            } finally {
                browser.stopReveal();
            }
        });
    }

    @Test
    void largePageRevealsSmallOrderedBatchesAndCanStopWhenLeaving() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var timers = new ArrayList<Timer>();
            var browser = new RoomBrowserPanel(arena -> { }, code -> { }, request -> { },
                    delay -> manualTimer(delay, timers));
            var table = table(browser);
            var page = fullPage();
            try {
                browser.showPage(page);
                Timer timer = timers.getLast();
                assertEquals(1, table.getRowCount());
                int ticks = 0;
                while (timer.isRunning()) {
                    assertTrue(++ticks * timer.getDelay() < 1000);
                    int alreadyVisible = table.getRowCount();
                    tick(timer);
                    assertTrue(table.getRowCount() - alreadyVisible <= 3);
                }
                assertEquals(page.rooms().size(), table.getRowCount());
                for (int row = 0; row < table.getRowCount(); row++) {
                    assertEquals(page.rooms().get(row).code(), table.getValueAt(row, 1));
                }

                browser.showPage(page);
                Timer leaving = timers.getLast();
                browser.stopReveal();
                assertFalse(leaving.isRunning());
                tick(leaving);
                assertEquals(1, table.getRowCount());
            } finally {
                browser.stopReveal();
            }
        });
    }

    private static JPanel region(JPanel panel, String region) {
        return (JPanel) ((BorderLayout) panel.getLayout()).getLayoutComponent(region);
    }

    private static JTable table(RoomBrowserPanel browser) {
        var scroll = (JScrollPane) ((BorderLayout) browser.getLayout()).getLayoutComponent(BorderLayout.CENTER);
        return (JTable) scroll.getViewport().getView();
    }

    private static Timer manualTimer(int delay, List<Timer> timers) {
        var timer = new Timer(delay, null);
        timer.setInitialDelay(Integer.MAX_VALUE);
        timers.add(timer);
        return timer;
    }

    private static void tick(Timer timer) {
        var event = new ActionEvent(timer, ActionEvent.ACTION_PERFORMED, null);
        for (var listener : timer.getActionListeners()) {
            listener.actionPerformed(event);
        }
    }

    private static LobbyList fullPage() {
        List<LobbySummary> rooms = new ArrayList<>();
        for (int index = 100000; index < 100000 + LobbyList.PAGE_SIZE; index++) {
            rooms.add(new LobbySummary(Integer.toString(index), "Host " + index, 2, ArenaId.TRAINING));
        }
        return new LobbyList(rooms, true);
    }
}
