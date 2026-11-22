package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbySummary;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoomBrowserPanelTest {
    @Test
    void creationUsesTheChosenArenaAndTheBrowserShowsRoomArenas() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<ArenaId> created = new ArrayList<>();
            var browser = new RoomBrowserPanel(created::add, code -> { }, cursor -> { });
            var layout = (BorderLayout) browser.getLayout();
            var footer = (JPanel) layout.getLayoutComponent(BorderLayout.SOUTH);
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

            browser.showPage(new LobbyList(List.of(new LobbySummary("ABC123", "Host", 1, ArenaId.TRAINING),
                    new LobbySummary("DEF456", "Other host", 2, ArenaId.COMBAT)), false));
            var scroll = (JScrollPane) layout.getLayoutComponent(BorderLayout.CENTER);
            var table = (JTable) scroll.getViewport().getView();
            assertEquals("Arena", table.getColumnName(2));
            assertEquals("Training", table.getValueAt(0, 2));
            assertEquals("Combat", table.getValueAt(1, 2));
        });
    }
}
