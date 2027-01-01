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

        /**
         * Game log was pressed with a game chosen in the table.
         *
         * @param label the number of the game as the table shows it
         */
        default void historyLogRequested(String label) {
        }

        /**
         * My recordings was pressed.
         */
        default void historyRecordingsRequested() {
        }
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
            Assets.Texts.get("history.col.duration"), Assets.Texts.get("history.col.mode")}, 0) {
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
    /** Include additional game modes: off, only the games of the course's file; on, every game, with its mode. */
    private final Keys.Toggle includeAdditional = new Keys.Toggle(Assets.Texts.get("history.includeAdditional"));
    /** The column of the modes; it is in the table only while the additional game modes are included. */
    private javax.swing.table.TableColumn modeColumn;
    /** The column of the modes in the table's model. */
    private static final int MODE = 8;
    /** The lavender of the Sort by pill: its shadow and the row under the mouse in its list. */
    private static final Color SORT_LAVENDER = new Color(0xA78BFA);
    /** The purple of the round arrow of the Sort by pill. */
    private static final Color SORT_PURPLE = new Color(0x7C5CF5);
    /** How many games are shown, and how many of each level. */
    private final Decor.Counter counter = new Decor.Counter(table);
    private final JLabel summary = new JLabel(" ");
    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.Button importFile = fileButton(Assets.Texts.get("history.import"), "icon_history",
            Theme.Brand.BLUE, Theme.Brand.CYAN);
    private final Widgets.Button exportFile = fileButton(Assets.Texts.get("history.export"), "icon_stats",
            Theme.Brand.PURPLE, Theme.Brand.PINK);
    /** Told the number of the game whose log is wanted; set with the listener. */
    private java.util.function.Consumer<String> logWanted = label -> { };
    /** Opens the log of the game that is chosen in the table: its moves, one after another. */
    private final Widgets.Button gameLog = fileButton(Assets.Texts.get("history.gameLog"), "icon_game_number",
            new Color(0xA78BFA), new Color(0x3B82F6));
    /** Told that My recordings is wanted; set with the listener. */
    private Runnable recordingsWanted = () -> { };
    /** Opens My recordings: the parts of games that were recorded with Record game. */
    private final Widgets.Button recordings = fileButton(Assets.Texts.get("recordings.title"), "icon_history",
            Theme.Brand.PINK, Theme.Brand.PURPLE);
    private final Widgets.Button emptyNewGame = fileButton(Assets.Texts.get("menu.newGame"), "tile_dice",
            Theme.Brand.DEEP_PINK, Theme.Brand.PINK);
    /** The card of an empty history; in a low window it is drawn smaller, so its key is never cut. */
    private final FitPane emptyCard = new FitPane(emptyCard());
    /** The room the heading of the table takes, which the card of an empty history leaves free. */
    private static final int HEADING_ROOM = 44;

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
    /** The top of the screen: the line with Back, the ribbon of My progress and its tabs. */
    private final JPanel north = new JPanel(new BorderLayout());
    /** The card of the screen: the title, the tools and the table under them. */
    private JPanel frame;

    public HistoryPanel() {
        super(new BorderLayout(0, 0));
        setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 26, 20, 26));

        north.setOpaque(false);
        north.add(ScreenTabs.topLine(back, ScreenTabs.Tab.HISTORY), BorderLayout.NORTH);
        importFile.setToolTipText(Assets.Texts.get("history.importTip"));
        exportFile.setToolTipText(Assets.Texts.get("history.exportTip"));
        importFile.setVisible(false);
        add(north, BorderLayout.NORTH);

        // One card, with the tabs standing on its edge: the title, then under the stripe line the filter, the
        // sorting and the count, then the table.
        frame = new AdminHomePanel.PageCard();
        frame.add(buildTitleRow(), BorderLayout.NORTH);
        styleTable();
        emptyCard.setVisible(false);
        JPanel inner = new JPanel(new BorderLayout(0, 12));
        inner.setOpaque(false);
        inner.add(buildTools(), BorderLayout.NORTH);
        inner.add(new TableArea(Widgets.PageLayout.scrollPane(table), emptyCard), BorderLayout.CENTER);
        frame.add(inner, BorderLayout.CENTER);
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
        gameLog.setName("historyGameLog");
        gameLog.addActionListener(e -> {
            int chosen = table.getSelectedRow();
            if (chosen < 0) {
                showMessage(Assets.Texts.get("history.gameLog"), Assets.Texts.get("history.gameLogPick"));
                return;
            }
            GameHistory.GameRecord game = rows.get(table.convertRowIndexToModel(chosen));
            logWanted.accept(GameHistory.label(game.gameId(), game.isAdditional()));
        });
        recordings.setName("historyRecordings");
        recordings.addActionListener(e -> recordingsWanted.run());
        buttons.add(recordings);
        buttons.add(gameLog);
        buttons.add(importFile);
        buttons.add(exportFile);
        JPanel buttonsBox = new JPanel(new GridBagLayout());
        buttonsBox.setOpaque(false);
        buttonsBox.add(buttons);
        row.add(buttonsBox, BorderLayout.LINE_END);
        return row;
    }

    /**
     * Gives the Sort by drop-down its pill: a white face with an ink line (dark in the dark look), the chosen order at
     * the reading side and a purple round arrow at the other end.
     *
     * @param combo the drop-down
     */
    static void stylePill(JComboBox<?> combo) {
        combo.setUI(new Keys.DropDownLook(() -> Keys.arrowButton(40, 40, (g2, arrow) -> {
            double d = 28;
            double cx = arrow.getWidth() / 2.0;
            double cy = arrow.getHeight() / 2.0;
            g2.setColor(SORT_PURPLE);
            g2.fill(new java.awt.geom.Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
            java.awt.geom.Path2D tip = new java.awt.geom.Path2D.Double();
            tip.moveTo(cx - 6, cy - 3);
            tip.lineTo(cx + 6, cy - 3);
            tip.lineTo(cx, cy + 4);
            tip.closePath();
            g2.setColor(Color.WHITE);
            g2.fill(tip);
        }), Theme.Comic.inkColor()) {
            @Override
            protected void paintFace(Graphics2D g2, JComponent c, Rectangle arrowBox) {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5,
                        c.getWidth() - 3, c.getHeight() - 3, c.getHeight() - 3, c.getHeight() - 3);
                g2.setColor(Keys.dark() ? new Color(0x2C2A48) : Color.WHITE);
                g2.fill(face);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3f));
                g2.draw(face);
            }
        });
        combo.setBorder(BorderFactory.createEmptyBorder(2, 16, 2, 4));
        combo.setForeground(Keys.dark() ? new Color(0xECEAF7) : Theme.Brand.INK);
        combo.setPreferredSize(new Dimension(Math.max(250, combo.getPreferredSize().width), 42));
        // The chosen value stands on the round face of the pill itself: it brings no square background of its own,
        // marked or not. The rows of the open list keep theirs.
        @SuppressWarnings("unchecked")
        JComboBox<Object> any = (JComboBox<Object>) combo;
        any.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean chosen,
                                                          boolean focused) {
                JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, chosen, focused);
                if (index < 0) {
                    label.setOpaque(false);
                    label.setForeground(combo.getForeground());
                } else {
                    label.setOpaque(true);
                }
                return label;
            }
        });
    }

    /**
     * @param pill the Sort by drop-down
     * @return the drop-down on a lavender pill that shows as its hard shadow
     */
    private static JComponent pillShadow(JComponent pill) {
        JPanel box = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double h = getHeight() - 4;
                g2.setColor(Keys.dark() ? new Color(0x6D5BD0) : SORT_LAVENDER);
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(4, 4, getWidth() - 4, h, h, h));
                g2.dispose();
            }
        };
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 4));
        box.add(pill, BorderLayout.CENTER);
        return box;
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
        AdminHomePanel.styleFilter(sortBy, SORT_LAVENDER);
        stylePill(sortBy);
        sortBy.addActionListener(e -> applySort((Sort) sortBy.getSelectedItem()));
        tools.add(pillShadow(sortBy));
        if (sortBy.getAccessibleContext().getAccessibleChild(0) instanceof javax.swing.plaf.basic.BasicComboPopup popup) {
            popup.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.Comic.inkColor(), 3),
                    BorderFactory.createEmptyBorder(4, 0, 4, 0)));
        }
        tools.add(Box.createHorizontalStrut(30));
        tools.add(counter);
        includeAdditional.setToolTipText(Assets.Texts.get("history.includeAdditionalTip"));
        includeAdditional.addActionListener(e -> showModes(includeAdditional.isSelected()));
        // The switch has a line of its own under the keys: beside them it does not fit a small window.
        JPanel second = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        second.setOpaque(false);
        second.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        second.add(includeAdditional);
        JPanel both = new JPanel();
        both.setOpaque(false);
        both.setLayout(new BoxLayout(both, BoxLayout.Y_AXIS));
        tools.setAlignmentX(0f);
        second.setAlignmentX(0f);
        both.add(tools);
        both.add(second);
        return both;
    }

    /**
     * Shows the saved games, newest first (FR-57), and how many rows had to be skipped (NFR-26).
     *
     * @param records the games read from the history file
     */
    public void showRecords(GameHistory.ReadResult records) {
        showRecords(records, new GameHistory.ReadResult(List.of(), 0));
    }

    /**
     * Shows the saved games of the course's file and of the file of the additional game modes, newest first (FR-57);
     * the games of the additional modes only while they are included.
     *
     * @param records    the games of the course's history file
     * @param additional the games of the file of the additional game modes
     */
    public void showRecords(GameHistory.ReadResult records, GameHistory.ReadResult additional) {
        rows.clear();
        rows.addAll(records.games());
        rows.addAll(additional.games());
        model.setRowCount(0);
        for (GameHistory.GameRecord r : rows) {
            Object[] cells = new Object[9];
            cells[0] = r.isAdditional() ? GameHistory.label(r.gameId(), true) : r.gameId();
            cells[1] = r.level();
            cells[2] = r.finishedAt();
            if (r.mode() == GameHistory.Mode.TEAMS && r.placeNames().size() == 4) {
                // In 2 vs 2 the winning pair shares 1st place and the other pair 2nd place.
                cells[3] = new Decor.HistoryCell.Places(r.placeNames().subList(0, 2), 1);
                cells[4] = new Decor.HistoryCell.Places(r.placeNames().subList(2, 4), 2);
                cells[5] = "";
                cells[6] = "";
            } else {
                for (int place = 0; place < 4; place++) {
                    cells[3 + place] = place < r.placeNames().size()
                            ? new Decor.HistoryCell.Places(List.of(r.placeNames().get(place)), place + 1) : "";
                }
            }
            cells[7] = r.duration();
            cells[MODE] = r.mode();
            model.addRow(cells);
        }
        levelFilter.setSelectedIndex(0);
        sortBy.setSelectedItem(Sort.NEWEST);
        applySort(Sort.NEWEST);
        applyFilter();
        emptyCard.setVisible(rows.isEmpty());
        int unreadable = records.unreadableRows() + additional.unreadableRows();
        if (rows.isEmpty()) {
            summary.setText(" ");
        } else if (unreadable > 0) {
            summary.setForeground(Theme.warning());
            summary.setText(Assets.Texts.get("history.skipped", unreadable));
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
        logWanted = listener::historyLogRequested;
        recordingsWanted = listener::historyRecordingsRequested;
    }

    /**
     * Shows a message card over the history, as EXPORTED! and ADDED! of Question Management.
     *
     * @param title the comic title
     * @param line  the line under it
     */
    public void showMessage(String title, String line) {
        MessageCard.show(this, title, line, null, () -> { });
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
        return card;
    }

    /**
     * The table with the empty-history card on top of it, in the middle.
     */
    private static final class TableArea extends JPanel {

        private final Component table;
        private final FitPane card;

        /**
         * @param table the scroll pane of the table
         * @param card  the card shown over it when there are no games
         */
        TableArea(Component table, FitPane card) {
            super(null);
            this.table = table;
            this.card = card;
            setOpaque(false);
            add(card);
            add(table);
        }

        @Override
        public Dimension getMinimumSize() {
            Dimension size = super.getMinimumSize();
            int needed = card.isVisible() ? HEADING_ROOM + card.getPreferredSize().height + 8 : 0;
            return new Dimension(size.width, Math.max(size.height, needed));
        }

        @Override
        public void doLayout() {
            table.setBounds(0, 0, getWidth(), getHeight());
            Dimension size = card.fullSize();
            // The card starts under the heading of the table, never on it; where the table is too low for the
            // whole card, the card is drawn smaller, all of it by the same measure.
            int room = Math.max(0, getHeight() - HEADING_ROOM - 8);
            double fits = Math.min(1, Math.min(getWidth() / (double) Math.max(1, size.width),
                    room / (double) Math.max(1, size.height)));
            int w = (int) Math.floor(size.width * fits);
            int h = (int) Math.floor(size.height * fits);
            int top = Math.max(HEADING_ROOM, (getHeight() - h) / 2);
            card.setBounds((getWidth() - w) / 2, top, w, h);
        }

        @Override
        public Dimension getPreferredSize() {
            // At least as high as the heading and the card of an empty history, so the card is never cut.
            Dimension size = table.getPreferredSize();
            int needed = card.isVisible() ? HEADING_ROOM + card.fullSize().height + 8 : 0;
            return new Dimension(size.width, Math.max(size.height, needed));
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
        // The games of the course's file by their number, then the games of the additional modes (A1, A2…).
        sorter.setComparator(0, Comparator.comparingInt(o -> o instanceof Integer id ? id
                : 1_000_000 + Integer.parseInt(o.toString().substring(1))));
        sorter.setComparator(MODE, Comparator.comparing(o -> (GameHistory.Mode) o));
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
        int[] widths = {90, 110, 200, 140, 140, 140, 140, 110, 130};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        modeColumn = table.getColumnModel().getColumn(MODE);
        table.getColumnModel().removeColumn(modeColumn);
        counter.setCounted(row -> includeAdditional.isSelected() || !rows.get(row).isAdditional());
    }

    /**
     * Includes the games of the additional game modes, with the Mode column after the game number, or leaves them out.
     *
     * @param on {@code true} to include them
     */
    private void showModes(boolean on) {
        javax.swing.table.TableColumnModel columns = table.getColumnModel();
        boolean shown = false;
        for (int i = 0; i < columns.getColumnCount(); i++) {
            shown |= columns.getColumn(i) == modeColumn;
        }
        if (on && !shown) {
            columns.addColumn(modeColumn);
            columns.moveColumn(columns.getColumnCount() - 1, 1);
        } else if (!on && shown) {
            columns.removeColumn(modeColumn);
        }
        applyFilter();
    }

    /**
     * @return {@code true} while the games of the additional game modes are included
     */
    boolean includesAdditional() {
        return includeAdditional.isSelected();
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
                GameHistory.GameRecord game = rows.get(entry.getIdentifier());
                return (includeAdditional.isSelected() || !game.isAdditional())
                        && (!(level instanceof Game.Level l) || game.level() == l);
            }
        });
        counter.repaint();
    }
}
