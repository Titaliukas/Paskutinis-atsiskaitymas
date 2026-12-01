package lt.ktu.paskutinisatsiskaitymas.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import lt.ktu.paskutinisatsiskaitymas.protocol.ArenaId;
import lt.ktu.paskutinisatsiskaitymas.protocol.ListLobbies;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbyList;
import lt.ktu.paskutinisatsiskaitymas.protocol.LobbySummary;

final class RoomBrowserPanel extends JPanel {
    private static final int REVEAL_DELAY_MS = 80;
    private static final int MAX_REVEAL_TICKS = 10;
    private final RoomTable model = new RoomTable();
    private final JTable table = new JTable(model);
    private final JButton joinSelected = new PixelButton("Join selected", PixelButton.Variant.PRIMARY);
    private final JButton joinByCode = new PixelButton("Join by code", PixelButton.Variant.SECONDARY);
    private final JButton create = new PixelButton("Create room", PixelButton.Variant.ACCENT);
    private final JComboBox<ArenaChoice> creationArena = new JComboBox<>(new ArenaChoice[]{
            new ArenaChoice(ArenaId.COMBAT), new ArenaChoice(ArenaId.TRAINING)
    });
    private final JComboBox<ArenaChoice> arenaFilter = new JComboBox<>(new ArenaChoice[]{
            new ArenaChoice(null), new ArenaChoice(ArenaId.COMBAT), new ArenaChoice(ArenaId.TRAINING)
    });
    private final JComboBox<String> slotsFilter = new JComboBox<>(
            new String[]{"Any", "1 free slot", "2 free slots", "3 free slots"});
    private final JButton refresh = new PixelButton("Refresh", PixelButton.Variant.SECONDARY);
    private final JButton previous = new PixelButton("Previous", PixelButton.Variant.SECONDARY);
    private final JButton next = new PixelButton("Next", PixelButton.Variant.SECONDARY);
    private final JTextField code = new JTextField(8);
    private final JLabel pageInfo = new JLabel();
    private final List<String> cursors = new ArrayList<>();
    private final IntFunction<Timer> timerFactory;
    private Timer revealTimer;
    private boolean hasMore;
    private boolean busy;

    RoomBrowserPanel(Consumer<ArenaId> createRoom, Consumer<String> joinRoom, Consumer<ListLobbies> loadPage) {
        this(createRoom, joinRoom, loadPage, delay -> new Timer(delay, null));
    }

    RoomBrowserPanel(Consumer<ArenaId> createRoom, Consumer<String> joinRoom, Consumer<ListLobbies> loadPage,
            IntFunction<Timer> timerFactory) {
        super(new BorderLayout(10, 12));
        // Transparent so the window's corner glows show around the table.
        setOpaque(false);
        this.timerFactory = timerFactory;
        setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        for (JComboBox<?> box : List.of(creationArena, arenaFilter, slotsFilter)) {
            box.setUI(new PixelComboBoxUI());
        }
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Available rooms");
        title.setFont(KtuTheme.heading(24f));
        title.setForeground(Color.WHITE);
        header.add(title, BorderLayout.NORTH);
        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT));
        filters.setOpaque(false);
        JLabel arenaFilterLabel = new JLabel("Arena filter");
        arenaFilterLabel.setLabelFor(arenaFilter);
        filters.add(arenaFilterLabel);
        filters.add(arenaFilter);
        JLabel slotsFilterLabel = new JLabel("Free slots");
        slotsFilterLabel.setLabelFor(slotsFilter);
        filters.add(slotsFilterLabel);
        filters.add(slotsFilter);
        header.add(filters, BorderLayout.SOUTH);
        add(header, BorderLayout.NORTH);

        DefaultTableCellRenderer plainText = new DefaultTableCellRenderer();
        plainText.putClientProperty("html.disable", Boolean.TRUE);
        table.setDefaultRenderer(Object.class, plainText);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setRowHeight(36);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(250);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout());
        footer.setOpaque(false);
        JPanel pages = new JPanel(new FlowLayout(FlowLayout.LEFT));
        pages.setOpaque(false);
        pages.add(previous);
        pages.add(next);
        pages.add(refresh);
        pages.add(pageInfo);
        footer.add(pages, BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        actions.add(new JLabel("Room code"));
        actions.add(code);
        actions.add(joinByCode);
        actions.add(joinSelected);
        footer.add(actions, BorderLayout.CENTER);
        JPanel creation = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        creation.setOpaque(false);
        JLabel arenaLabel = new JLabel("Arena");
        arenaLabel.setLabelFor(creationArena);
        creation.add(arenaLabel);
        creation.add(creationArena);
        creation.add(create);
        footer.add(creation, BorderLayout.SOUTH);
        add(footer, BorderLayout.SOUTH);

        table.getSelectionModel().addListSelectionListener(event -> updateActions());
        joinSelected.addActionListener(event -> joinRoom.accept(model.rooms.get(table.getSelectedRow()).code()));
        joinByCode.addActionListener(event -> joinRoom.accept(code.getText()));
        code.addActionListener(event -> joinByCode.doClick());
        create.addActionListener(event ->
                createRoom.accept(creationArena.getItemAt(creationArena.getSelectedIndex()).id()));
        Runnable loadFirstPage = () -> {
            resetPages();
            loadPage.accept(pageRequest(null));
        };
        arenaFilter.addActionListener(event -> loadFirstPage.run());
        slotsFilter.addActionListener(event -> loadFirstPage.run());
        refresh.addActionListener(event -> loadFirstPage.run());
        previous.addActionListener(event -> {
            cursors.removeLast();
            showLoading();
            loadPage.accept(pageRequest(cursors.getLast()));
        });
        next.addActionListener(event -> {
            String cursor = model.rooms.getLast().code();
            cursors.add(cursor);
            showLoading();
            loadPage.accept(pageRequest(cursor));
        });
        resetPages();
    }

    ListLobbies pageRequest(String afterCode) {
        ArenaId arena = arenaFilter.getItemAt(arenaFilter.getSelectedIndex()).id();
        int slots = slotsFilter.getSelectedIndex();
        return new ListLobbies(afterCode, arena, slots == 0 ? null : slots);
    }

    void resetPages() {
        cursors.clear();
        cursors.add(null);
        showLoading();
    }

    private void showLoading() {
        stopReveal();
        hasMore = false;
        model.rooms = List.of();
        model.visibleRows = 0;
        model.fireTableDataChanged();
        pageInfo.setText("Loading rooms...");
        updateActions();
    }

    void showPage(LobbyList page) {
        stopReveal();
        model.rooms = page.rooms();
        model.visibleRows = Math.min(1, model.rooms.size());
        hasMore = page.hasMore();
        table.clearSelection();
        model.fireTableDataChanged();
        pageInfo.setText(page.rooms().isEmpty()
                ? cursors.size() == 1 ? "No matching rooms" : "No more matching rooms"
                : "Page " + cursors.size());
        updateActions();
        if (model.rooms.size() > 1) {
            int batchSize = Math.ceilDiv(model.rooms.size() - 1, MAX_REVEAL_TICKS);
            revealTimer = timerFactory.apply(REVEAL_DELAY_MS);
            revealTimer.addActionListener(event -> {
                if (event.getSource() == revealTimer) {
                    int first = model.visibleRows;
                    model.visibleRows = Math.min(first + batchSize, model.rooms.size());
                    if (model.visibleRows == model.rooms.size()) {
                        stopReveal();
                    }
                    model.fireTableRowsInserted(first, model.visibleRows - 1);
                }
            });
            revealTimer.start();
        }
    }

    void stopReveal() {
        if (revealTimer != null) {
            revealTimer.stop();
            revealTimer = null;
        }
    }

    @Override
    public void removeNotify() {
        stopReveal();
        super.removeNotify();
    }

    void setBusy(boolean busy) {
        this.busy = busy;
        updateActions();
    }

    private void updateActions() {
        table.setEnabled(!busy);
        code.setEnabled(!busy);
        joinByCode.setEnabled(!busy);
        joinSelected.setEnabled(!busy && table.getSelectedRow() >= 0);
        creationArena.setEnabled(!busy);
        arenaFilter.setEnabled(!busy);
        slotsFilter.setEnabled(!busy);
        create.setEnabled(!busy);
        refresh.setEnabled(!busy);
        previous.setEnabled(!busy && cursors.size() > 1);
        next.setEnabled(!busy && hasMore);
    }

    private static final class RoomTable extends AbstractTableModel {
        private static final String[] COLUMNS = {"Host", "Code", "Arena", "Players"};
        private List<LobbySummary> rooms = List.of();
        private int visibleRows;

        @Override public int getRowCount() { return visibleRows; }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int column) { return COLUMNS[column]; }

        @Override
        public Object getValueAt(int row, int column) {
            LobbySummary room = rooms.get(row);
            return switch (column) {
                case 0 -> room.hostNickname();
                case 1 -> room.code();
                case 2 -> ArenaChoice.label(room.arenaType());
                case 3 -> room.playerCount() + "/4";
                default -> throw new IndexOutOfBoundsException(column);
            };
        }
    }
}
