package view;

import model.*;

import javax.swing.*;
import javax.swing.table.*;
import java.awt.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.List; // java.util.List, not java.awt.List

/**
 * The game history screen (FR-57, FR-58): every finished game with all fields of the history file — game ID,
 * difficulty, the time it ended, the names from 1st to 4th place and the game duration, newest first. The Level
 * drop-down shows only the games of one level; the Sort-by drop-down (or a click on a column title) sorts the table.
 * Rows of the file that could not be read are skipped and counted (NFR-26). Only the logged-in admin sees Export,
 * which saves the history as a CSV file or an Excel workbook, and Import, which adds the games of such a file.
 */
public final class HistoryPanel extends Widgets.Background {

    /**
     * Receives the choices made on the game history screen.
     */
    public interface Listener {

        /**
         * Back was pressed.
         */
        void historyClosed();

        /**
         * Export was pressed: save the history as a CSV file or an Excel workbook.
         */
        void historyExportRequested();

        /**
         * Import was pressed (admin only): add the games of a CSV file or Excel workbook to the history.
         */
        void historyImportRequested();

        /**
         * New Game was pressed on the card that an empty history shows.
         */
        void historyNewGameRequested();
    }


    /** The orders of the Sort-by drop-down: column and direction. */
    private enum Sort {
        NEWEST(2, SortOrder.DESCENDING), OLDEST(2, SortOrder.ASCENDING), SHORTEST(7, SortOrder.ASCENDING),
        LONGEST(7, SortOrder.DESCENDING), LEVEL(1, SortOrder.ASCENDING), WINNER(3, SortOrder.ASCENDING);

        private final int column;
        private final SortOrder order;

        /**
         * @param column table column to sort by
         * @param order  ascending or descending
         */
        Sort(int column, SortOrder order) {
            this.column = column;
            this.order = order;
        }

        @Override
        public String toString() {
            return Assets.Texts.get("history.sort." + name());
        }
    }

    private final DefaultTableModel model = new DefaultTableModel(new Object[]{Assets.Texts.get("history.col.id"),
            Assets.Texts.get("history.col.level"), Assets.Texts.get("history.col.when"), placeName(1), placeName(2), placeName(3), placeName(4),
            Assets.Texts.get("history.col.duration")}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final List<GameHistory.GameRecord> rows = new ArrayList<>();
    private final JComboBox<Object> levelFilter = new JComboBox<>();
    private final JComboBox<Sort> sortBy = new JComboBox<>(Sort.values());
    /** A soft blue for the Sort-by drop-down. */
    private static final Color SORT_BLUE = new Color(0x7EB6F2);
    /** How many games are shown, and how many of each level. */
    private final Decor.Counter counter = new Decor.Counter(table);
    private final JLabel summary = new JLabel(" ");
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.Button importFile = fileButton(Assets.Texts.get("history.import"), "icon_history",
            Theme.Brand.BLUE, Theme.Brand.CYAN);
    private final Widgets.Button exportFile = fileButton(Assets.Texts.get("history.export"), "icon_stats",
            Theme.Brand.PURPLE, Theme.Brand.PINK);
    private final Widgets.Button emptyNewGame = fileButton(Assets.Texts.get("menu.newGame"), "tile_dice",
            Theme.Brand.DEEP_PINK, Theme.Brand.PINK);
    private final JPanel emptyCard = emptyCard();

    /**
     * @param n a place 1–4
     * @return the column title, e.g. "1st place"
     */
    private static String placeName(int n) {
        return Assets.Texts.get("history.col.place", Assets.Texts.ordinal(n));
    }

    /**
     * Builds the screen; {@link #showRecords(GameHistory.ReadResult)} fills it.
     */
    public HistoryPanel() {
        super(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(26, 26, 20, 26));

        JPanel north = new JPanel(new BorderLayout(0, 14));
        north.setOpaque(false);
        JPanel heading = new JPanel(new BorderLayout(0, 10));
        heading.setOpaque(false);
        heading.add(Widgets.PageLayout.backRow(back), BorderLayout.NORTH);
        importFile.setToolTipText(Assets.Texts.get("history.importTip"));
        exportFile.setToolTipText(Assets.Texts.get("history.exportTip"));
        importFile.setVisible(false);

        // The title and, under a stripe line, the filter, the sorting and the count, in one card as in Question
        // Management.
        JPanel card = new AdminHomePanel.PageCard();
        card.add(buildTitleRow(), BorderLayout.NORTH);
        card.add(buildTools(), BorderLayout.CENTER);
        // Room for the Settings gear that floats in the corner.
        JPanel room = new JPanel(new BorderLayout());
        room.setOpaque(false);
        room.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, Widgets.CORNER_ROOM));
        room.add(card);
        heading.add(room, BorderLayout.CENTER);
        north.add(heading, BorderLayout.NORTH);
        add(north, BorderLayout.NORTH);

        styleTable();
        // The table on a card of the game with the stripe along its top.
        JPanel frame = new Keys.StripedCard(new BorderLayout(), true, false, new Insets(4, 4, 4, 4));
        frame.add(new TableArea(Widgets.PageLayout.scrollPane(table), emptyCard));
        add(frame, BorderLayout.CENTER);

        summary.setFont(Theme.Fonts.SMALL);
        summary.setForeground(Theme.textMuted());
        add(summary, BorderLayout.SOUTH);
        Assets.Texts.applyOrientation(this);
    }

    /**
     * The title row: the history icon, the title in white comic letters with a pink and blue shadow, the line under
     * it, and Import and Export at the other end.
     */
    private JPanel buildTitleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 16, 8));
        row.add(new JLabel(Theme.iconOf("icon_history", 60)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("history.title").toUpperCase(Locale.ROOT), 36f);
        title.setAlignmentX(start);
        JLabel line = new JLabel(Assets.Texts.get("history.subtitle"));
        line.setFont(Theme.Fonts.baseFont(16, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(8, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 6));
        buttons.setOpaque(false);
        buttons.add(importFile);
        buttons.add(exportFile);
        JPanel buttonsBox = new JPanel(new GridBagLayout());
        buttonsBox.setOpaque(false);
        buttonsBox.add(buttons);
        row.add(buttonsBox, BorderLayout.LINE_END);
        return row;
    }

    /**
     * The tools under the title: a key for all levels and one for each level (FR-58), the Sort-by drop-down, and how
     * many games are shown.
     */
    private JPanel buildTools() {
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        tools.setOpaque(false);
        tools.setBorder(BorderFactory.createEmptyBorder(26, 8, 4, 8));
        tools.add(Widgets.PageLayout.createCaption(Assets.Texts.get("history.filter")));
        levelFilter.addItem(Assets.Texts.get("history.allLevels"));
        for (Game.Level level : Game.Level.values()) {
            levelFilter.addItem(level);
        }
        // The levels are keys; the hidden drop-down behind them keeps the choice.
        ButtonGroup group = new ButtonGroup();
        List<Keys.Chip> keys = new ArrayList<>();
        for (int i = 0; i < levelFilter.getItemCount(); i++) {
            Object item = levelFilter.getItemAt(i);
            Keys.Chip key = item instanceof Game.Level level
                    ? new Keys.Chip(Assets.Texts.level(level), Theme.levelKey(level), Theme.levelKeySide(level))
                    : new Keys.Chip(String.valueOf(item), new Color(0xB98BFF), new Color(0x7C3AED));
            int index = i;
            key.addActionListener(e -> levelFilter.setSelectedIndex(index));
            group.add(key);
            keys.add(key);
            tools.add(key);
        }
        keys.get(0).setSelected(true);
        levelFilter.addActionListener(e -> {
            keys.get(Math.max(0, levelFilter.getSelectedIndex())).setSelected(true);
            applyFilter();
        });
        tools.add(Box.createHorizontalStrut(24));
        tools.add(Widgets.PageLayout.createCaption(Assets.Texts.get("history.sort")));
        AdminHomePanel.styleFilter(sortBy, SORT_BLUE);
        sortBy.addActionListener(e -> applySort((Sort) sortBy.getSelectedItem()));
        tools.add(AdminHomePanel.raised(sortBy, SORT_BLUE));
        if (sortBy.getAccessibleContext().getAccessibleChild(0) instanceof javax.swing.plaf.basic.BasicComboPopup popup) {
            popup.setBorder(BorderFactory.createLineBorder(Theme.Comic.inkColor(), 2));
        }
        tools.add(Box.createHorizontalStrut(30));
        tools.add(counter);
        return tools;
    }

    /**
     * Shows the saved games, newest first (FR-57), and how many rows had to be skipped (NFR-26).
     *
     * @param records the games read from the history file
     */
    public void showRecords(GameHistory.ReadResult records) {
        rows.clear();
        rows.addAll(records.games());
        model.setRowCount(0);
        for (GameHistory.GameRecord r : records.games()) {
            Object[] cells = new Object[8];
            cells[0] = r.gameId();
            cells[1] = r.level();
            cells[2] = r.finishedAt();
            for (int place = 0; place < 4; place++) {
                cells[3 + place] = place < r.placeNames().size() ? r.placeNames().get(place) : "";
            }
            cells[7] = r.duration();
            model.addRow(cells);
        }
        levelFilter.setSelectedIndex(0);
        sortBy.setSelectedItem(Sort.NEWEST);
        applySort(Sort.NEWEST);
        applyFilter();
        emptyCard.setVisible(records.games().isEmpty());
        if (records.games().isEmpty()) {
            summary.setText(" ");
        } else if (records.unreadableRows() > 0) {
            summary.setForeground(Theme.warning());
            summary.setText(Assets.Texts.get("history.skipped", records.unreadableRows()));
        } else {
            summary.setText(" ");
        }
    }

    /**
     * Explains that the history file cannot be read.
     */
    public void showReadError() {
        rows.clear();
        model.setRowCount(0);
        emptyCard.setVisible(false);
        counter.repaint();
        summary.setForeground(Theme.error());
        summary.setText(Assets.Texts.get("game.historyUnreadable") + " " + Assets.Texts.get("game.historyUnreadableFix"));
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        setOnBack(listener::historyClosed);
        importFile.addActionListener(e -> listener.historyImportRequested());
        exportFile.addActionListener(e -> listener.historyExportRequested());
        emptyNewGame.addActionListener(e -> listener.historyNewGameRequested());
    }

    /**
     * Import and Export are tools of the administrator, so only the logged-in admin sees them.
     *
     * @param admin {@code true} for the logged-in admin
     */
    public void setAdmin(boolean admin) {
        importFile.setVisible(admin);
        exportFile.setVisible(admin);
        revalidate();
        repaint();
    }

    /**
     * A gradient pill button with an icon, like the buttons of Question Management.
     */
    private static Widgets.Button fileButton(String text, String icon, Color from, Color to) {
        Widgets.Button button = new Widgets.Button(text, from, true);
        button.setGradient(from, to);
        button.setIconName(icon);
        button.setFont(Theme.Fonts.baseFont(18, true));
        button.setBorder(BorderFactory.createEmptyBorder(10, 22, 10, 22));
        return button;
    }

    /**
     * The card in the middle of an empty history: the quiz master panther, "NO GAMES YET!", one line and New Game.
     * The empty table stays visible behind it.
     */
    private JPanel emptyCard() {
        Widgets.GlowCard card = new Widgets.GlowCard(new GridBagLayout(), 70);
        card.setBorder(BorderFactory.createEmptyBorder(22, 40, 26, 40));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.anchor = GridBagConstraints.CENTER;
        card.add(new JLabel(Theme.iconOf("quiz_master", 120)), c);
        String title = Assets.Texts.get("history.emptyTitle");
        JLabel heading = new JLabel(title, SwingConstants.CENTER);
        heading.setFont(Theme.Fonts.comicFont(40, title));
        heading.setForeground(Theme.Brand.DEEP_PINK);
        c.insets = new Insets(6, 0, 4, 0);
        card.add(heading, c);
        card.add(new Widgets.Paragraph(Assets.Texts.get("history.emptyLine"), Theme.Fonts.baseFont(18, false),
                Theme.text(), 380).setCentered(true), c);
        c.insets = new Insets(14, 0, 0, 0);
        card.add(emptyNewGame, c);
        card.setVisible(false);
        return card;
    }

    /**
     * The table with the empty-history card on top of it, in the middle.
     */
    private static final class TableArea extends JPanel {

        private final Component table;
        private final Component card;

        /**
         * @param table the scroll pane of the table
         * @param card  the card shown over it when there are no games
         */
        TableArea(Component table, Component card) {
            super(null);
            this.table = table;
            this.card = card;
            setOpaque(false);
            add(card);
            add(table);
        }

        @Override
        public void doLayout() {
            table.setBounds(0, 0, getWidth(), getHeight());
            Dimension size = card.getPreferredSize();
            int w = Math.min(size.width, getWidth());
            int h = Math.min(size.height, getHeight());
            card.setBounds((getWidth() - w) / 2, (getHeight() - h) / 2, w, h);
        }

        @Override
        public Dimension getPreferredSize() {
            return table.getPreferredSize();
        }

        @Override
        public boolean isOptimizedDrawingEnabled() {
            return false;
        }
    }

    /**
     * @param handler called when Back is pressed
     */
    private void setOnBack(Runnable handler) {
        back.addActionListener(e -> handler.run());
    }

    /**
     * Look of the table and how each column is shown and sorted (FR-58).
     */
    private void styleTable() {
        table.setRowSorter(sorter);
        sorter.setComparator(0, Comparator.comparingInt(o -> (Integer) o));
        sorter.setComparator(1, Comparator.comparing(o -> (Game.Level) o));
        sorter.setComparator(2, Comparator.comparing(o -> (LocalDateTime) o));
        sorter.setComparator(7, Comparator.comparing(o -> (Duration) o));
        for (int place = 3; place <= 6; place++) {
            sorter.setComparator(place, Comparator.comparing(Object::toString, String.CASE_INSENSITIVE_ORDER));
        }
        sorter.setSortsOnUpdates(true);
        Widgets.PageLayout.styleTable(table);
        table.getTableHeader().setToolTipText(Assets.Texts.get("admin.sortHint"));
        // Light striped rows: the game number in comic letters, the level on a pill, a medal before each name.
        Decor.HistoryCell cells = new Decor.HistoryCell();
        for (int i = 0; i < model.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(cells);
        }
        table.getTableHeader().setDefaultRenderer(
                new AdminHomePanel.HeaderCell(table.getTableHeader().getDefaultRenderer()));
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(44);
        table.setFillsViewportHeight(true);
        table.setBackground(Decor.face());
        int[] widths = {90, 110, 200, 140, 140, 140, 140, 110};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
    }

    /**
     * Sorts the table by one of the Sort-by choices.
     */
    private void applySort(Sort sort) {
        if (sort != null) {
            sorter.setSortKeys(List.of(new RowSorter.SortKey(sort.column, sort.order)));
        }
    }

    /**
     * Shows only the games of the chosen level (FR-58); the counter shows how many are left.
     */
    private void applyFilter() {
        Object level = levelFilter.getSelectedItem();
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                return !(level instanceof Game.Level l) || rows.get(entry.getIdentifier()).level() == l;
            }
        });
        counter.repaint();
    }
}
