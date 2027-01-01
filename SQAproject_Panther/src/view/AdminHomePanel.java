package view;

import model.*;

import javax.swing.*;
import javax.swing.event.*;
import javax.swing.table.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List; // java.util.List, not java.awt.List
import java.util.function.IntConsumer;

/**
 * The Question wizard (question management, FR-63–68), opened from MANAGE on the main menu by the logged-in admin.
 * Back (top corner) returns to the main menu and keeps the admin logged in; "Log Out" returns to the welcome screen.
 * The username and password are changed on Edit Profile.
 * <ul>
 *     <li>The table lists every question of the bank with its ID, level, topic and text (FR-63). A click on a column
 *         header sorts by that column; the search field and the level and topic filters narrow the list (FR-64).</li>
 *     <li>Add, Edit (also a double click) and Delete are passed to the controller, which uses the question bank and
 *         shows the editor and the confirmation (FR-65–67).</li>
 *     <li>If the bank file cannot be read, the page explains it and the question buttons are disabled (NFR-27).</li>
 * </ul>
 */
public final class AdminHomePanel extends Widgets.Background {

    /**
     * Receives the actions of question management.
     */
    public interface Listener {

        /**
         * Add Question was pressed.
         */
        void addRequested();

        /**
         * Edit was pressed.
         *
         * @param id ID of the selected question
         */
        void editRequested(int id);

        /**
         * Delete was pressed.
         *
         * @param id ID of the selected question
         */
        void deleteRequested(int id);

        /**
         * Log Out was pressed.
         */
        void logoutRequested();

        /**
         * Back was pressed: return to the main menu, still logged in.
         */
        void menuRequested();

        /**
         * Import CSV was pressed (FR-65–68).
         */
        void importRequested();

        /**
         * Export CSV was pressed.
         */
        void exportRequested();

        /**
         * Restore originals was pressed: put the questions the game came with back as they were.
         */
        default void restoreRequested() {
        }

        /**
         * Statistics was pressed: show how well the players answer the questions.
         */
        default void lecturerReportRequested() {
        }

        /**
         * Statistics was pressed: the statistics of the questions open.
         */
        default void statisticsRequested() {
        }
    }

    /** How many questions are shown, with a bar of the bank by level. */
    private final StatsBar stats = new StatsBar();
    private final Widgets.TextField search = new Widgets.TextField(11, Assets.Texts.get("admin.search"));
    private final JComboBox<Object> levelFilter = new FilterBox<>();
    private final JComboBox<Object> topicFilter = new FilterBox<>();
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[]{Assets.Texts.get("admin.col.id"),
            Assets.Texts.get("admin.col.level"), Assets.Texts.get("admin.col.topic"), Assets.Texts.get("admin.col.question")}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Integer.class : String.class;
        }
    };
    /** The light green of ADDED!: its title and the rows of the questions an import just added. */
    static final Color ADDED_GREEN = new Color(0x8DFACB);
    /** The questions an import just added: green in the list while ADDED! is open (F28). */
    private final java.util.Set<Integer> justAdded = new java.util.HashSet<>();
    private final JTable table = new JTable(tableModel) {
        @Override
        public Component prepareRenderer(javax.swing.table.TableCellRenderer renderer, int row, int column) {
            Component cell = super.prepareRenderer(renderer, row, column);
            if (!justAdded.isEmpty() && !isRowSelected(row) && justAdded.contains(idAt(row))) {
                // The light green of ADDED!, with ink letters in both looks.
                cell.setBackground(ADDED_GREEN);
                cell.setForeground(Theme.Brand.INK);
            }
            return cell;
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (justAdded.isEmpty()) {
                return;
            }
            // A green frame around each new row.
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x16A34A));
            g2.setStroke(new BasicStroke(2.5f));
            for (int row = 0; row < getRowCount(); row++) {
                if (justAdded.contains(idAt(row))) {
                    Rectangle r = getCellRect(row, 0, true).union(getCellRect(row, getColumnCount() - 1, true));
                    g2.drawRect(r.x + 1, r.y + 1, r.width - 3, r.height - 3);
                }
            }
            g2.dispose();
        }

        /**
         * @return the id of the question shown in a row of the table
         */
        private int idAt(int row) {
            Object id = getValueAt(row, convertColumnIndexToView(0) < 0 ? 0 : convertColumnIndexToView(0));
            return id instanceof Integer number ? number : -1;
        }
    };
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(tableModel);
    /** The questions behind the table rows, in model order. */
    private final List<Question> shownQuestions = new ArrayList<>();
    private final Widgets.Button add = actionButton(Assets.Texts.get("admin.add"), "tile_quiz", Theme.Brand.PURPLE,
            Theme.Brand.PINK);
    private final Widgets.Button edit = actionButton(Assets.Texts.get("admin.edit"), "tile_block", new Color(0x14B8A6),
            Theme.Brand.BLUE);
    private final Widgets.Button delete = actionButton(Assets.Texts.get("admin.delete"), null, Theme.Brand.RED,
            new Color(0xFF7AA8));
    private final Widgets.Button importCsv = actionButton(Assets.Texts.get("admin.import"), "icon_history",
            Theme.Brand.BLUE, Theme.Brand.CYAN);
    private final Widgets.Button exportCsv = actionButton(Assets.Texts.get("admin.export"), "icon_stats",
            Theme.Brand.BLUE, Theme.Brand.PURPLE);
    /** Puts the questions the game came with back as they were. */
    private final Widgets.Button restore = actionButton(Assets.Texts.get("admin.restore"), "icon_history",
            new Color(0xB45309), new Color(0xF59E0B));
    /** Opens the lecturer report. */
    private final Widgets.Button lecturerReport = actionButton(Assets.Texts.get("admin.lecturerReport"),
            "feature_quiz_master", new Color(0xFB923C), new Color(0xEA580C));
    private final Widgets.Button statistics = actionButton(Assets.Texts.get("admin.statistics"), "icon_stats",
            Theme.Brand.DEEP_PURPLE, Theme.Brand.LIGHT_PURPLE);
    private final Widgets.Paragraph bankProblem = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.warning(), 640);
    private final JLabel message = createLabel(" ", Theme.text(), Theme.Fonts.BASE);
    private final JLabel userLabel = createLabel(" ", Theme.textMuted(), Theme.Fonts.BASE);
    /** Log Out in the title card, in the same comic style as the buttons at the bottom. */
    private final Widgets.Button logout = actionButton(Assets.Texts.get("menu.logOut"), "icon_players",
            Theme.Brand.PURPLE,
            new Color(0xB07CFF));
    private final Widgets.Button menu = Widgets.PageLayout.backButton();
    private Runnable onAdd = () -> { };
    private IntConsumer onEdit = id -> { };
    private IntConsumer onDelete = id -> { };
    /** Questions in the bank per level, for the count line. */
    private final Map<Game.Level, Long> countPerLevel = new EnumMap<>(Game.Level.class);

    /**
     * Builds the page: title, filters, the question table and the action buttons.
     */
    /** The parts of the computer screen: the top, the table and the keys under it. */
    private final JPanel north = new JPanel(new BorderLayout(0, 12));
    private JScrollPane tableScroll;
    /** Holds the table so that it always ends on a whole row. */
    private JPanel tableHolder;
    private final JPanel south = new JPanel(new BorderLayout());
    private JComponent toolbar;
    private JPanel actions;
    private JPanel reports;
    private JPanel tools;

    public AdminHomePanel() {
        super(new BorderLayout(0, 14));
        setBorder(BorderFactory.createEmptyBorder(26, 26, 20, 26));

        north.setOpaque(false);
        JPanel heading = new JPanel(new BorderLayout(0, 10));
        heading.setOpaque(false);
        // Statistics and the activity log are about the whole bank and the admin, not about one question, so they stand
        // in the top row; the row keeps room for the Settings gear that floats in its corner.
        reports = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        reports.setOpaque(false);
        statistics.setToolTipText(Assets.Texts.get("admin.statisticsTip"));
        // The lecturer report stands before Statistics: what the players get wrong most.
        lecturerReport.setToolTipText(Assets.Texts.get("admin.lecturerReportTip"));
        reports.add(lecturerReport);
        reports.add(statistics);
        reports.add(Box.createHorizontalStrut(Widgets.CORNER_ROOM - 20));
        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(Widgets.PageLayout.backRow(menu), BorderLayout.LINE_START);
        topRow.add(reports, BorderLayout.LINE_END);
        heading.add(topRow, BorderLayout.NORTH);
        logout.setIconName("icon_players");
        // The title and, under a stripe line, the search and the filters, in one card.
        JPanel card = new PageCard();
        card.add(new TitleBanner(Assets.Texts.get("admin.title"), Assets.Texts.get("admin.subtitle"), logout),
                BorderLayout.NORTH);
        tools = new JPanel(new BorderLayout());
        tools.setOpaque(false);
        tools.setBorder(BorderFactory.createEmptyBorder(26, 8, 4, 8));
        toolbar = buildToolbar();
        tools.add(toolbar, BorderLayout.CENTER);
        card.add(tools, BorderLayout.CENTER);
        heading.add(card, BorderLayout.CENTER);
        north.add(heading, BorderLayout.NORTH);
        bankProblem.setVisible(false);
        north.add(bankProblem, BorderLayout.SOUTH);
        add(north, BorderLayout.NORTH);

        styleTable();
        // The table in a thick dark frame (grey violet in the dark appearance), so it stands out from the background.
        tableScroll = Widgets.PageLayout.scrollPane(table);
        tableScroll.setBorder(BorderFactory.createLineBorder(cardFrame(), 3));
        tableHolder = wholeRows(tableScroll, table);
        add(tableHolder, BorderLayout.CENTER);

        south.setOpaque(false);
        actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        actions.setOpaque(false);
        importCsv.setToolTipText(Assets.Texts.get("admin.importTip"));
        exportCsv.setToolTipText(Assets.Texts.get("admin.exportTip"));
        restore.setToolTipText(Assets.Texts.get("admin.restoreTip"));
        for (Widgets.Button button : new Widgets.Button[]{add, edit, delete, importCsv, exportCsv, restore}) {
            actions.add(button);
        }
        south.add(actions, BorderLayout.NORTH);
        // The status line and "Logged in as" one under the other below the keys, so a long one never covers the other.
        JPanel status = new JPanel();
        status.setLayout(new BoxLayout(status, BoxLayout.PAGE_AXIS));
        status.setOpaque(false);
        status.setBorder(BorderFactory.createEmptyBorder(6, 12, 0, 12));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        userLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        status.add(message);
        status.add(userLabel);
        south.add(status, BorderLayout.CENTER);
        add(south, BorderLayout.SOUTH);

        add.addActionListener(e -> onAdd.run());
        edit.addActionListener(e -> selectedId().ifPresent(onEdit::accept));
        delete.addActionListener(e -> selectedId().ifPresent(onDelete::accept));
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && edit.isEnabled()) {
                    selectedId().ifPresent(onEdit::accept);
                }
            }
        });
        table.getSelectionModel().addListSelectionListener(e -> {
            updateButtons();
        });
        updateButtons();
        Assets.Texts.applyOrientation(this);
    }

    /**
     * @param username logged-in admin
     */
    public void setUser(String username) {
        userLabel.setText(Assets.Texts.get("admin.loggedInAs", username));
    }

    /**
     * Shows the questions of the bank (FR-63) and keeps the current search, filters, sorting and, if possible, the
     * selected question.
     *
     * @param questions all questions
     */
    public void showQuestions(List<Question> questions) {
        Integer selected = selectedId().orElse(null);
        shownQuestions.clear();
        shownQuestions.addAll(questions);
        tableModel.setRowCount(0);
        for (Question q : questions) {
            // The question in the language of the screen (English where it is not translated).
            tableModel.addRow(new Object[]{q.id(), Assets.Texts.level(q.level()), Assets.Texts.topic(q.topic()),
                    Assets.Texts.question(q).text()});
        }
        countPerLevel.clear();
        for (Game.Level level : Game.Level.values()) {
            countPerLevel.put(level, questions.stream().filter(q -> q.level() == level).count());
        }
        applyFilter();
        if (selected != null) {
            select(selected);
        }
        bankProblem.setVisible(false);
        add.setEnabled(true);
        importCsv.setEnabled(true);
        exportCsv.setEnabled(true);
        restore.setEnabled(true);
        updateButtons();
    }

    /**
     * Explains that the question bank cannot be read (NFR-27); questions cannot be changed then.
     *
     * @param reason why the bank cannot be read
     */
    public void showBankProblem(QuestionBank.UnreadableException.Reason reason) {
        shownQuestions.clear();
        tableModel.setRowCount(0);
        stats.clear();
        bankProblem.setText(Assets.Texts.get("bank.problem." + reason.name()) + " " + Assets.Texts.get("bank.easyOnly"));
        bankProblem.setVisible(true);
        add.setEnabled(false);
        importCsv.setEnabled(false);
        exportCsv.setEnabled(false);
        restore.setEnabled(false);
        updateButtons();
    }

    /**
     * Selects the row of a question, e.g. after it was added or edited.
     *
     * @param id question id
     */
    public void select(int id) {
        for (int i = 0; i < shownQuestions.size(); i++) {
            if (shownQuestions.get(i).id() == id) {
                int view = table.convertRowIndexToView(i);
                if (view >= 0) {
                    table.setRowSelectionInterval(view, view);
                    table.scrollRectToVisible(table.getCellRect(view, 0, true));
                }
                return;
            }
        }
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the user does on this screen
     */
    public void setListener(Listener listener) {
        setOnAdd(listener::addRequested);
        setOnEdit(listener::editRequested);
        setOnDelete(listener::deleteRequested);
        setOnLogout(listener::logoutRequested);
        setOnMenu(listener::menuRequested);
        importCsv.addActionListener(e -> listener.importRequested());
        exportCsv.addActionListener(e -> listener.exportRequested());
        restore.addActionListener(e -> listener.restoreRequested());
        statistics.addActionListener(e -> listener.statisticsRequested());
        lecturerReport.addActionListener(e -> listener.lecturerReportRequested());
    }

    /**
     * @param handler called when Add Question is pressed (FR-65)
     */
    private void setOnAdd(Runnable handler) {
        this.onAdd = handler;
    }

    /**
     * @param handler called with the selected question's id when Edit is pressed (FR-66)
     */
    private void setOnEdit(IntConsumer handler) {
        this.onEdit = handler;
    }

    /**
     * @param handler called with the selected question's id when Delete is pressed (FR-67)
     */
    private void setOnDelete(IntConsumer handler) {
        this.onDelete = handler;
    }

    /**
     * @param handler called when Log Out is pressed
     */
    private void setOnLogout(Runnable handler) {
        logout.addActionListener(e -> handler.run());
    }

    /**
     * @param handler called when Back is pressed (stays logged in)
     */
    private void setOnMenu(Runnable handler) {
        menu.addActionListener(e -> handler.run());
    }

    /**
     * Clears all fields, filters and messages (on logout).
     */
    public void clear() {
        search.setText("");
        levelFilter.setSelectedIndex(0);
        topicFilter.setSelectedIndex(0);
        table.getRowSorter().setSortKeys(null);
        applyFilter();
        showText(" ", Theme.text());
    }

    // ------------------------------------------------------------------ building the page

    /**
     * Search field, level and topic drop-downs, and how many questions are shown, on one line in the middle. When the
     * window is too narrow the statistics move to a second line.
     */
    private JComponent buildToolbar() {
        JPanel tools = new WrappingRow();
        tools.setOpaque(false);
        tools.add(cardCaption(Assets.Texts.get("admin.searchCaption")));
        search.setFont(Theme.Fonts.baseFont(18, false));
        search.setAccent(SEARCH_PINK);
        tools.add(raised(search, SEARCH_PINK));
        levelFilter.addItem(Assets.Texts.get("history.allLevels"));
        for (Game.Level level : Game.Level.values()) {
            levelFilter.addItem(level);
        }
        topicFilter.addItem(Assets.Texts.get("admin.allTopics"));
        for (Question.Topic topic : Question.Topic.values()) {
            topicFilter.addItem(topic);
        }
        String[] captions = {Assets.Texts.get("admin.col.level"), Assets.Texts.get("admin.col.topic")};
        List<JComboBox<Object>> combos = List.of(levelFilter, topicFilter);
        Color[] stripes = {LEVEL_BLUE, TOPIC_PURPLE};
        for (int i = 0; i < combos.size(); i++) {
            JComboBox<Object> combo = combos.get(i);
            styleFilter(combo, stripes[i]);
            combo.addActionListener(e -> applyFilter());
            tools.add(Box.createHorizontalStrut(2));
            tools.add(cardCaption(captions[i]));
            tools.add(raised(combo, stripes[i]));
        }
        tools.add(Box.createHorizontalStrut(4));
        tools.add(stats);
        // When the card gets narrower or wider, the number of lines may change, so the card asks for a new height.
        tools.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                if (tools.getPreferredSize().height != tools.getHeight()) {
                    tools.revalidate();
                }
            }
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyFilter();
            }
        });
        return tools;
    }

    /**
     * A row of parts in the middle that goes on to a second line when the window is too narrow for one line.
     */
    private static final class WrappingRow extends JPanel {

        /**
         * Creates the empty row.
         */
        WrappingRow() {
            super(new FlowLayout(FlowLayout.CENTER, 8, 6));
        }

        @Override
        public Dimension getPreferredSize() {
            // The height of all the lines FlowLayout needs at the width the card gives.
            Dimension one = super.getPreferredSize();
            int width = getWidth() > 0 ? getWidth() : (getParent() == null ? 0 : getParent().getWidth());
            if (width <= 0 || one.width <= width) {
                return one;
            }
            int lineWidth = 8;
            int lineHeight = 0;
            int height = 6;
            for (Component part : getComponents()) {
                if (!part.isVisible()) {
                    continue;
                }
                Dimension d = part.getPreferredSize();
                if (lineWidth + d.width + 8 > width && lineWidth > 8) {
                    height += lineHeight + 6;
                    lineWidth = 8;
                    lineHeight = 0;
                }
                lineWidth += d.width + 8;
                lineHeight = Math.max(lineHeight, d.height);
            }
            return new Dimension(width, height + lineHeight + 6);
        }
    }

    /**
     * Look of the question table: colors, fonts, row height, column widths and sorting by column (FR-64).
     */
    private void styleTable() {
        table.setRowSorter(sorter);
        // The level column sorts in the order Easy, Medium, Hard, whatever the language of the names.
        sorter.setComparator(1, Comparator.comparing(name -> levelOf(name).orElse(null),
                Comparator.nullsLast(Comparator.naturalOrder())));
        Widgets.PageLayout.styleTable(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // The text keeps a small space from the lines on both sides.
        DefaultTableCellRenderer left = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(t, value, selected, focus, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                // The text starts where reading starts: on the left, or on the right in Hebrew and Arabic.
                setHorizontalAlignment(t.getComponentOrientation().isLeftToRight() ? LEFT : RIGHT);
                return this;
            }
        };
        left.setHorizontalAlignment(SwingConstants.LEADING);
        DefaultTableCellRenderer middle = new DefaultTableCellRenderer();
        middle.setHorizontalAlignment(SwingConstants.CENTER);
        table.getColumnModel().getColumn(0).setCellRenderer(middle);
        table.getColumnModel().getColumn(3).setCellRenderer(left);
        table.getTableHeader().setToolTipText(Assets.Texts.get("admin.sortHint"));
        int[] widths = {110, 150, 230, 900};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        // Lines between all rows and columns, so every cell is clear: dark ink, or grey violet in the dark appearance.
        table.setShowVerticalLines(true);
        table.setShowHorizontalLines(true);
        table.setGridColor(dark() ? Theme.gridColor() : Theme.Comic.inkColor());
        table.setIntercellSpacing(new Dimension(1, 1));
        // The chosen row in light lilac, a color of the title stripe; in the dark appearance a deep violet, so its
        // light text stays readable.
        table.setSelectionBackground(dark() ? Theme.mix(Theme.neonPurple(), Theme.surface(), 0.35)
                : new Color(0xEFE4FF));
        table.getTableHeader().setDefaultRenderer(new HeaderCell(table.getTableHeader().getDefaultRenderer()));
        table.getColumnModel().getColumn(1).setCellRenderer(new ChipCell(true));
        table.getColumnModel().getColumn(2).setCellRenderer(new ChipCell(false));
    }

    /**
     * How many questions are shown: the number in big comic letters over a short pink-purple-cyan line, "questions
     * shown" ("of n questions shown" when a filter hides some), and the count and name of each level in the bank next
     * to a dot of its color (green, yellow, red). Screen readers and the tip get the same facts as one sentence.
     */
    private static final class StatsBar extends JComponent {

        private int shown;
        private int total;
        private final Map<Game.Level, Long> perLevel = new EnumMap<>(Game.Level.class);

        /**
         * Creates an empty bar.
         */
        StatsBar() {
            setOpaque(false);
        }

        /**
         * Gives the drawn bar a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        /**
         * @param shown    questions shown in the table
         * @param total    questions in the bank
         * @param perLevel questions in the bank per level
         */
        void show(int shown, int total, Map<Game.Level, Long> perLevel) {
            this.shown = shown;
            this.total = total;
            for (Game.Level level : Game.Level.values()) {
                this.perLevel.put(level, perLevel.getOrDefault(level, 0L));
            }
            String sentence = Assets.Texts.get("admin.count", shown, total, this.perLevel.get(Game.Level.EASY),
                    this.perLevel.get(Game.Level.MEDIUM), this.perLevel.get(Game.Level.HARD));
            setToolTipText(sentence);
            getAccessibleContext().setAccessibleName(sentence);
            revalidate();
            repaint();
        }

        /**
         * Shows nothing (no bank).
         */
        void clear() {
            total = 0;
            setToolTipText(null);
            repaint();
        }

        /**
         * @return how many questions of a level the bank holds
         */
        private long count(Game.Level level) {
            return perLevel.getOrDefault(level, 0L);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics bf = getFontMetrics(Theme.Fonts.comicFont(30f));
            FontMetrics sf = getFontMetrics(Theme.Fonts.baseFont(15, true));
            int width = 8 + bf.stringWidth(String.valueOf(shown)) + 10
                    + sf.stringWidth(Assets.Texts.get("admin.statsShown") + " " + Assets.Texts.get("admin.statsOf", total))
                    + 4;
            for (Game.Level level : Game.Level.values()) {
                width += 10 + 20 + sf.stringWidth(count(level) + " " + Assets.Texts.level(level));
            }
            return new Dimension(width, 44);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (total == 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            int h = getHeight();
            double mid = h / 2.0;
            // Parts in reading order; x runs from the reading side.
            double[] x = {ltr ? 4 : getWidth() - 4};
            java.util.function.DoubleUnaryOperator place = width -> {
                double start = ltr ? x[0] : x[0] - width;
                x[0] = ltr ? x[0] + width : x[0] - width;
                return start;
            };
            String number = String.valueOf(shown);
            Font big = Theme.Fonts.comicFont(30f);
            FontMetrics bf = g2.getFontMetrics(big);
            double nx = place.applyAsDouble(bf.stringWidth(number));
            g2.setFont(big);
            g2.setColor(cardText());
            g2.drawString(number, (float) nx, (float) (mid + bf.getAscent() / 2.0 - 4));
            place.applyAsDouble(10);
            String words = (shown < total ? Assets.Texts.get("admin.statsOf", total) + " " : "")
                    + Assets.Texts.get("admin.statsShown");
            Font small = Theme.Fonts.baseFont(15, true);
            FontMetrics sf = g2.getFontMetrics(small);
            double wx = place.applyAsDouble(sf.stringWidth(words));
            g2.setFont(small);
            g2.setColor(cardMuted());
            float baseline = (float) (mid + sf.getAscent() / 2.0 - 4);
            g2.drawString(words, (float) wx, baseline);
            // The short line in the colors of the title stripe under the number and the words.
            double lineFrom = Math.min(nx, wx);
            double lineTo = Math.max(nx + bf.stringWidth(number), wx + sf.stringWidth(words));
            g2.setPaint(new LinearGradientPaint((float) lineFrom, 0, (float) lineTo + 1, 0, new float[]{0f, 0.5f, 1f},
                    new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(lineFrom, h - 8, lineTo - lineFrom, 4, 4, 4));
            // The count of each level next to a dot of its color.
            g2.setFont(small);
            for (Game.Level level : Game.Level.values()) {
                place.applyAsDouble(10);
                String text = count(level) + " " + Assets.Texts.level(level);
                double dx = place.applyAsDouble(14 + 6 + sf.stringWidth(text));
                double dotX = ltr ? dx : dx + sf.stringWidth(text) + 6;
                java.awt.geom.Ellipse2D dot = new java.awt.geom.Ellipse2D.Double(dotX, mid - 7, 14, 14);
                g2.setColor(Theme.questionColor(level));
                g2.fill(dot);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(dot);
                g2.setColor(cardText());
                g2.drawString(text, (float) (ltr ? dx + 20 : dx), baseline);
            }
            g2.dispose();
        }
    }

    /**
     * A white comic card for the top of a page: a dark frame, a hard shadow, a pink-purple-cyan stripe down the
     * reading side and a stripe line under its first part (the title). In the dark appearance the card is dark.
     * Question Management and the game history use it for the title and the tools under it.
     */
    static final class PageCard extends JPanel {

        /** Width of the stripe on the reading side. */
        private static final int STRIPE = 16;
        /** How far the hard shadow falls to the right and down. */
        private static final int SHADOW = 7;

        /**
         * Makes an empty card; its first part goes to {@link BorderLayout#NORTH}.
         */
        PageCard() {
            super(new BorderLayout(0, 0));
            setOpaque(false);
            setComponentOrientation(getComponentOrientation());
        }

        @Override
        public void setComponentOrientation(ComponentOrientation o) {
            super.setComponentOrientation(o);
            // The wide margin is on the side of the stripe.
            boolean ltr = o.isLeftToRight();
            setBorder(BorderFactory.createEmptyBorder(10, ltr ? STRIPE + 14 : 18, 18, ltr ? 18 : STRIPE + 14));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color[] stripe = {Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN};
            double w = getWidth() - SHADOW - 3;
            double h = getHeight() - SHADOW - 3;
            java.awt.geom.RoundRectangle2D card = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, w, h, 24, 24);
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(1.5 + SHADOW, 2.5 + SHADOW, w, h, 24, 24));
            g2.setColor(cardFace());
            g2.fill(card);
            Shape clip = g2.getClip();
            g2.clip(card);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double stripeX = ltr ? 1.5 : 1.5 + w - STRIPE;
            g2.setPaint(new LinearGradientPaint(0, 1, 0, (float) (1 + h), new float[]{0f, 0.5f, 1f}, stripe));
            g2.fill(new java.awt.geom.Rectangle2D.Double(stripeX, 1.5, STRIPE, h));
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(new java.awt.geom.Rectangle2D.Double(ltr ? stripeX + STRIPE : stripeX - 2.5, 1.5, 2.5, h));
            // The stripe line under the title.
            if (getComponentCount() > 0) {
                Component title = getComponent(0);
                double under = title.getY() + title.getHeight() + 2;
                double from = ltr ? STRIPE + 14 : 24;
                g2.setPaint(new LinearGradientPaint((float) from, 0, (float) (from + w - 50), 0,
                        new float[]{0f, 0.5f, 1f}, stripe));
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(from, under - 1, w - 50, 4, 4, 4));
            }
            g2.setClip(clip);
            g2.setColor(cardFrame());
            g2.setStroke(new BasicStroke(3f));
            g2.draw(card);
            g2.dispose();
        }
    }

    /**
     * The title row of Question Management: the quiz master icon, the title in white comic letters with a pink and
     * blue shadow, the line under it, and the buttons at the other end.
     */
    private static final class TitleBanner extends JPanel {

        /** The title and the line under it. */
        private final JPanel texts;
        /** The row of the buttons at the end. */
        private final JPanel end;

        /**
         * @param title    the title
         * @param subtitle the line under it
         * @param buttons  the buttons at the end of the row
         */
        TitleBanner(String title, String subtitle, JComponent... buttons) {
            super(new BorderLayout(16, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(6, 8, 16, 8));
            JPanel left = new JPanel(new BorderLayout(16, 0));
            left.setOpaque(false);
            left.add(new JLabel(Theme.iconOf("feature_quiz_master", 64)), BorderLayout.LINE_START);
            texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            texts.add(new Decor.ComicTitle(title.toUpperCase(Locale.ROOT), 36f));
            JLabel small = new JLabel(subtitle);
            small.setFont(Theme.Fonts.baseFont(16, true));
            small.setForeground(cardText());
            small.setBorder(BorderFactory.createEmptyBorder(8, 6, 0, 0));
            texts.add(small);
            for (Component line : texts.getComponents()) {
                ((JComponent) line).setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            // The title and the line under it start at the reading side, next to the icon.
            JPanel middle = new JPanel(new GridBagLayout());
            middle.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.weightx = 1;
            c.anchor = GridBagConstraints.LINE_START;
            middle.add(texts, c);
            left.add(middle, BorderLayout.CENTER);
            add(left, BorderLayout.LINE_START);
            end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
            end.setOpaque(false);
            for (JComponent button : buttons) {
                end.add(button);
            }
            JPanel endBox = new JPanel(new GridBagLayout());
            endBox.setOpaque(false);
            endBox.add(end);
            add(endBox, BorderLayout.LINE_END);
        }

        @Override
        public void setComponentOrientation(ComponentOrientation o) {
            super.setComponentOrientation(o);
            if (texts != null) {
                float side = o.isLeftToRight() ? Component.LEFT_ALIGNMENT : Component.RIGHT_ALIGNMENT;
                for (Component line : texts.getComponents()) {
                    ((JComponent) line).setAlignmentX(side);
                }
            }
        }
    }

    /**
     * A column heading of the question table: dark letters on white with a thick line under each heading in a color of
     * the title stripe (pink, orchid, purple, cyan), and dark lines between the headings like between the cells. In the
     * dark appearance the headings are light letters on a dark face, with the lines of the table between them.
     */
    /**
     * @param scroll the scroll area of a table
     * @param table  the table
     * @return a holder that makes the scroll area only as high as its whole rows: it ends on the last whole row that
     *         fits (or on the last row of the table), never on a row cut in half
     */
    static JPanel wholeRows(JScrollPane scroll, JTable table) {
        JPanel holder = new JPanel(null) {
            @Override
            public void doLayout() {
                if (getComponentCount() == 0) {
                    return;
                }
                Component inside = getComponent(0);
                Insets frame = scroll.getInsets();
                int header = table.getTableHeader() == null ? 0 : table.getTableHeader().getPreferredSize().height;
                int row = Math.max(1, table.getRowHeight());
                int fit = Math.max(1, (getHeight() - header - frame.top - frame.bottom) / row);
                int rows = Math.max(1, Math.min(fit, table.getRowCount()));
                int height = Math.min(getHeight(), header + frame.top + frame.bottom + rows * row);
                inside.setBounds(0, 0, getWidth(), height);
            }

            @Override
            public Dimension getPreferredSize() {
                return getComponentCount() == 0 ? new Dimension(0, 0) : getComponent(0).getPreferredSize();
            }

            @Override
            public Dimension getMinimumSize() {
                return new Dimension(0, 0);
            }
        };
        holder.setOpaque(false);
        holder.add(scroll);
        table.getModel().addTableModelListener(e -> holder.revalidate());
        return holder;
    }

    static final class HeaderCell implements javax.swing.table.TableCellRenderer {

        /** The line under each column, in the colors of the title stripe. */
        private static final Color[] LINES = {Theme.Brand.PINK, new Color(0xB06CF4), Theme.Brand.PURPLE,
                Theme.Brand.CYAN};

        private final javax.swing.table.TableCellRenderer base;

        /**
         * @param base the usual heading, which also draws the sort arrow
         */
        HeaderCell(javax.swing.table.TableCellRenderer base) {
            this.base = base;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            Component c = base.getTableCellRendererComponent(t, value, selected, focus, row, column);
            if (c instanceof JLabel label) {
                label.setOpaque(true);
                label.setBackground(fieldFace());
                label.setForeground(cardText());
                label.setFont(Theme.Fonts.baseFont(16, true));
                int model = t.convertColumnIndexToModel(column);
                label.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 0, 0, 1, t.getGridColor()),
                        BorderFactory.createMatteBorder(0, 0, 5, 0, LINES[model % LINES.length])));
            }
            return c;
        }
    }

    /**
     * A cell with a small comic chip with a dark frame: the level in its color (Easy green, Medium yellow, Hard red)
     * with white letters, or the topic in its own color of the title stripe with dark letters.
     */
    private final class ChipCell extends DefaultTableCellRenderer {

        private final boolean level;
        private Color fill = Color.WHITE;
        private Color ink = Color.BLACK;

        /**
         * @param level {@code true} for the level column, {@code false} for the topic column
         */
        ChipCell(boolean level) {
            this.level = level;
            setHorizontalAlignment(CENTER);
            setOpaque(true);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            super.getTableCellRendererComponent(t, value, selected, false, row, column);
            setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
            setFont(Theme.Fonts.baseFont(15, true));
            ink = Theme.Comic.inkColor();
            if (level) {
                Game.Level shown = levelOf(value).orElse(Game.Level.HARD);
                fill = Theme.questionColor(shown);
                // White letters on green and red; dark letters on yellow, where white would be hard to read.
                ink = shown == Game.Level.MEDIUM ? Theme.Comic.inkColor() : Color.WHITE;
            } else {
                fill = Theme.topicColor(topicOf(value).orElse(Question.Topic.AGILE));
            }
            setForeground(ink);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            String text = getText() == null ? "" : getText();
            FontMetrics fm = g2.getFontMetrics(getFont());
            int chipW = Math.min(getWidth() - 12, fm.stringWidth(text) + 24);
            int chipH = Math.min(getHeight() - 10, fm.getHeight() + 8);
            int x = (getWidth() - chipW) / 2;
            int y = (getHeight() - chipH) / 2;
            java.awt.geom.RoundRectangle2D chip = new java.awt.geom.RoundRectangle2D.Double(x, y, chipW, chipH, chipH,
                    chipH);
            g2.setColor(fill);
            g2.fill(chip);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(chip);
            g2.setFont(getFont());
            g2.setColor(ink);
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2f, y + (chipH + fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }

    /**
     * A filter drop-down that paints its own face: white, rounded, with a dark outline and an arrow box in the color of
     * the filter on the side where reading ends.
     */
    static final class FilterBox<T> extends JComboBox<T> {

        FilterBox() {
            super();
        }

        /**
         * @param model the choices, shared with another drop-down that shows the same choice
         */
        FilterBox(ComboBoxModel<T> model) {
            super(model);
        }

        /**
         * Keeps the room for the text on the reading side and puts the arrow at the very edge of the other side, also
         * in Hebrew and Arabic.
         */
        @Override
        public void setComponentOrientation(ComponentOrientation o) {
            super.setComponentOrientation(o);
            setBorder(o.isLeftToRight() ? BorderFactory.createEmptyBorder(2, 10, 2, 2)
                    : BorderFactory.createEmptyBorder(2, 2, 2, 10));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color color = getClientProperty("filterColor") instanceof Color c ? c : Theme.neonPurple();
            java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3,
                    getHeight() - 3, 14, 14);
            g2.setColor(fieldFace());
            g2.fill(face);
            Shape clip = g2.getClip();
            g2.clip(face);
            boolean ltr = getComponentOrientation().isLeftToRight();
            // The tinted box reaches from the arrow to the edge, so the arrow is always in its middle.
            int arrowFrom = ltr ? getWidth() - 40 : 0;
            int arrowTo = ltr ? getWidth() : 40;
            for (Component part : getComponents()) {
                if (part instanceof JButton arrow) {
                    arrowFrom = ltr ? arrow.getX() : 0;
                    arrowTo = ltr ? getWidth() : arrow.getX() + arrow.getWidth();
                }
            }
            g2.setColor(Theme.mix(color, fieldFace(), dark() ? 0.45 : 0.3));
            g2.fillRect(arrowFrom, 0, arrowTo - arrowFrom, getHeight());
            g2.setColor(cardFrame());
            g2.fillRect(ltr ? arrowFrom : arrowTo - 2, 0, 2, getHeight());
            g2.setClip(clip);
            g2.setColor(cardFrame());
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(face);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * @return {@code true} in the dark appearance: the cards, the drop-downs and the table headings of this page are
     *         dark then, with light text
     */
    private static boolean dark() {
        return Theme.mode() == Theme.Mode.DARK;
    }

    /**
     * @return the face of the title card and the filter card: white, or the dark surface in the dark appearance
     */
    private static Color cardFace() {
        return dark() ? Theme.surface() : Color.WHITE;
    }

    /**
     * @return the face of the drop-downs and the table headings: white, or a little lighter than the cards in the dark
     *         appearance
     */
    private static Color fieldFace() {
        return dark() ? Theme.surfaceHighlight() : Color.WHITE;
    }

    /**
     * @return the main text on the cards: dark ink, or light text in the dark appearance
     */
    private static Color cardText() {
        return dark() ? Theme.text() : Theme.Comic.inkColor();
    }

    /**
     * @return the grey text on the cards
     */
    private static Color cardMuted() {
        return dark() ? Theme.textMuted() : new Color(0x4B4566);
    }

    /**
     * @return the frames of the cards and drop-downs and the lines of the table: dark ink, or a grey violet that shows
     *         on the dark background
     */
    private static Color cardFrame() {
        return dark() ? Theme.mix(Theme.gridColor(), Theme.textMuted(), 0.55) : Theme.Comic.inkColor();
    }

    /** The stripe under the search field. */
    private static final Color SEARCH_PINK = Theme.Brand.PINK;
    /** The stripe and frame of the level filter. */
    private static final Color LEVEL_BLUE = Theme.Brand.BLUE;
    /** The stripe and frame of the topic filter. */
    private static final Color TOPIC_PURPLE = Theme.Brand.PURPLE;

    /** Height of the colored side under a raised field, which makes it look like a pressed-in key. */
    private static final int DEPTH = 5;

    /**
     * @param control a field or drop-down of the search bar
     * @param color   its color
     * @return the control raised like a comic key: a side in its color under it, with a dark outline
     */
    static JComponent raised(JComponent control, Color color) {
        JPanel box = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.geom.RoundRectangle2D side = new java.awt.geom.RoundRectangle2D.Double(2, DEPTH + 1,
                        getWidth() - 4, getHeight() - DEPTH - 2, 16, 16);
                g2.setColor(color.darker());
                g2.fill(side);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(side);
                g2.dispose();
            }
        };
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(0, 0, DEPTH, 0));
        box.add(control, BorderLayout.CENTER);
        return box;
    }

    /**
     * Styles a filter drop-down: a white rounded face with a dark outline, the chosen value in the middle, and an arrow
     * box in the filter's color. The open list has roomy rows; a level or topic has a dot in its chip color, and the
     * row under the mouse is tinted in the filter's color. In the dark appearance the face and the list are dark with
     * light text and a grey violet outline.
     */
    static void styleFilter(JComboBox<?> combo, Color color) {
        combo.setFont(Theme.Fonts.baseFont(17, true));
        combo.setFocusable(false);
        combo.setOpaque(false);
        combo.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 2));
        combo.setPreferredSize(new Dimension(Math.max(160, combo.getPreferredSize().width + 24), 42));
        combo.setRenderer(new DefaultListCellRenderer() {
            private Color dot;

            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                                                          boolean focus) {
                Object shown = value instanceof Question.Topic t ? Assets.Texts.topic(t)
                        : value instanceof Game.Level l ? Assets.Texts.level(l) : value;
                super.getListCellRendererComponent(list, shown, index, selected, false);
                dot = value instanceof Game.Level l ? Theme.questionColor(l)
                        : value instanceof Question.Topic t ? Theme.topicColor(t) : null;
                setFont(Theme.Fonts.baseFont(index < 0 ? 17 : 16, true));
                setForeground(cardText());
                // The chosen value sits in the middle of its drop-down; the rows of the list start at the reading side.
                setHorizontalAlignment(index < 0 ? CENTER : list.getComponentOrientation().isLeftToRight() ? LEFT
                        : RIGHT);
                setOpaque(index >= 0);
                setBackground(selected ? Theme.mix(color, fieldFace(), dark() ? 0.45 : 0.2) : fieldFace());
                boolean ltr = list.getComponentOrientation().isLeftToRight();
                int room = index >= 0 && dot != null ? 26 : 0;
                // The row keeps its own room, so the colored dot never stands on the first letters.
                putClientProperty(Keys.OWN_ROOM, Boolean.TRUE);
                setBorder(index < 0 ? BorderFactory.createEmptyBorder()
                        : BorderFactory.createEmptyBorder(8, 12 + (ltr ? room : 0), 8, 12 + (ltr ? 0 : room)));
                if (index < 0) {
                    dot = null;
                }
                return this;
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (dot != null) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    boolean ltr = getComponentOrientation().isLeftToRight();
                    double x = ltr ? 12 : getWidth() - 12 - 16;
                    java.awt.geom.Ellipse2D circle = new java.awt.geom.Ellipse2D.Double(x, (getHeight() - 16) / 2.0,
                            16, 16);
                    g2.setColor(dot);
                    g2.fill(circle);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(1.5f));
                    g2.draw(circle);
                    g2.dispose();
                }
            }
        });
        combo.setUI(new Keys.DropDownLook(() -> Keys.arrowButton(38, 38, (g2, arrow) -> Keys.paintLargeChevron(g2,
                arrow.getWidth() / 2.0, arrow.getHeight() / 2.0, cardText())), cardFrame()));
        // The face: white with a dark outline (dark with a grey violet outline in the dark appearance), and the arrow
        // box tinted in the filter's color.
        combo.putClientProperty("filterColor", color);
        // The closed field shows the chosen value in the combo's own colors: dark ink on its white face, or light text
        // on its dark face in the dark appearance.
        combo.setForeground(cardText());
        combo.setBackground(fieldFace());
    }

    /**
     * A caption on the filter card: dark grey on the white card, or light grey on the dark card in the dark appearance.
     */
    private static JLabel cardCaption(String text) {
        JLabel caption = Widgets.PageLayout.createCaption(text);
        caption.setForeground(cardMuted());
        return caption;
    }

    /**
     * @param topicName a topic as shown in the table
     * @return that topic, or empty if it is not the name of a topic
     */
    private static Optional<Question.Topic> topicOf(Object topicName) {
        for (Question.Topic topic : Question.Topic.values()) {
            if (Assets.Texts.topic(topic).equals(topicName)) {
                return Optional.of(topic);
            }
        }
        return Optional.empty();
    }

    /**
     * @param levelName a level as shown in the table
     * @return that level, or empty if it is not the name of a level
     */
    private static Optional<Game.Level> levelOf(Object levelName) {
        for (Game.Level level : Game.Level.values()) {
            if (Assets.Texts.level(level).equals(levelName)) {
                return Optional.of(level);
            }
        }
        return Optional.empty();
    }

    /**
     * A question action button: a colorful gradient pill with comic letters, like the main menu buttons.
     *
     * @param label the button's text
     * @param icon  a Panther Ludo icon before the text, or {@code null}
     * @param from  left color of the gradient
     * @param to    right color of the gradient
     */
    private static Widgets.Button actionButton(String label, String icon, Color from, Color to) {
        Widgets.Button button = new Widgets.Button(label, Theme.neonCyan(), true);
        button.setGradient(from, to);
        button.setIconName(icon);
        button.setFont(Theme.Fonts.baseFont(19, true));
        button.setBorder(BorderFactory.createEmptyBorder(12, 26, 12, 26));
        return button;
    }

    /**
     * Edit and Delete need a selected question.
     */
    private void updateButtons() {
        boolean selected = selectedId().isPresent();
        edit.setEnabled(selected);
        delete.setEnabled(selected);
    }

    /**
     * The id of the selected question, if any.
     */
    private Optional<Integer> selectedId() {
        int view = table.getSelectedRow();
        if (view < 0) {
            return Optional.empty();
        }
        return Optional.of(shownQuestions.get(table.convertRowIndexToModel(view)).id());
    }

    /**
     * Shows only the rows that match the search text (in topic, question or answers), the chosen level and the chosen
     * topic (FR-64).
     */
    private void applyFilter() {
        String text = search.getText().strip().toLowerCase(Locale.ROOT);
        Object chosenLevel = levelFilter.getSelectedItem();
        Game.Level level = chosenLevel instanceof Game.Level l ? l : null;
        Object topic = topicFilter.getSelectedItem();
        sorter.setRowFilter(new RowFilter<DefaultTableModel, Integer>() {
            @Override
            public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> entry) {
                // The search finds a question by its English texts and by its texts in the language of the screen.
                Question english = shownQuestions.get(entry.getIdentifier());
                Question shown = Assets.Texts.question(english);
                boolean levelMatches = level == null || english.level() == level;
                boolean topicMatches = !(topic instanceof Question.Topic t) || english.topic() == t;
                boolean textMatches = text.isEmpty() || String.valueOf(english.id()).equals(text)
                        || Assets.Texts.topic(english.topic()).toLowerCase(Locale.ROOT).contains(text);
                for (Question q : List.of(english, shown)) {
                    textMatches = textMatches || q.text().toLowerCase(Locale.ROOT).contains(text)
                            || q.answers().stream().anyMatch(a -> a.toLowerCase(Locale.ROOT).contains(text));
                }
                return levelMatches && topicMatches && textMatches;
            }
        });
        updateButtons();
        if (shownQuestions.isEmpty()) {
            stats.clear();
        } else {
            stats.show(table.getRowCount(), shownQuestions.size(), countPerLevel);
        }
    }

    /**
     * Shows that an import or export worked, next to the buttons.
     *
     * @param text what was done
     */
    public void showDone(String text) {
        showText(text, Theme.success());
    }

    /**
     * Shows a status line next to the buttons in the given color.
     */
    private void showText(String text, Color color) {
        message.setForeground(color);
        message.setText(text);
    }

    /**
     * A label in the given color and font.
     */
    private static JLabel createLabel(String value, Color color, Font font) {
        JLabel label = new JLabel(value);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    /**
     * While an import file is read: its icon and name, "Reading the file..." and a bar over the question list (F28).
     *
     * @param fileName the name of the file
     * @return closes the card once the file is read
     */
    public Runnable showReading(String fileName) {
        JRootPane root = getRootPane();
        if (root == null) {
            return () -> { };
        }
        JPanel shade = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(new Color(10, 8, 30, 110));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        shade.setOpaque(false);
        // Clicks wait while the file is read.
        shade.addMouseListener(new MouseAdapter() {
        });
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(20, 34, 26, 34));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        JLabel name = new JLabel(fileName);
        name.setFont(Theme.Fonts.baseFont(22, true));
        name.setForeground(Theme.text());
        name.setIcon(new ImportDialog.FileIcon(fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx"), 1.35));
        name.setIconTextGap(14);
        card.add(name, c);
        JLabel line = new JLabel(Assets.Texts.get("import.reading"));
        line.setFont(Theme.Fonts.baseFont(19, true));
        line.setForeground(Theme.text());
        c.gridy = 1;
        c.insets = new Insets(14, 0, 12, 0);
        card.add(line, c);
        double[] share = {0};
        JComponent bar = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth() - 3;
                int h = getHeight() - 3;
                java.awt.geom.RoundRectangle2D track = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
                g2.setColor(Keys.face());
                g2.fill(track);
                Shape before = g2.getClip();
                g2.clip(track);
                g2.setPaint(new GradientPaint(0, 0, Theme.Brand.BLUE, w, 0, Theme.Brand.PINK));
                g2.fill(new java.awt.geom.Rectangle2D.Double(1.5, 1.5, w * share[0], h));
                g2.setClip(before);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(track);
                g2.dispose();
            }
        };
        bar.setPreferredSize(new Dimension(620, 22));
        c.gridy = 2;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(bar, c);
        shade.add(card);
        Assets.Texts.applyOrientation(shade);
        Component before = root.getGlassPane();
        root.setGlassPane(shade);
        shade.setVisible(true);
        // The bar fills towards the end while the file is read, and is full when it is done.
        javax.swing.Timer filling = new javax.swing.Timer(30, e -> {
            share[0] += (0.92 - share[0]) * 0.06;
            bar.repaint();
        });
        filling.start();
        return () -> {
            filling.stop();
            share[0] = 1;
            bar.paintImmediately(0, 0, bar.getWidth(), bar.getHeight());
            if (root.getGlassPane() == shade) {
                shade.setVisible(false);
                root.setGlassPane(before);
                before.setVisible(false);
                root.repaint();
            }
        };
    }

    /**
     * Right after an import: ADDED! over the question list, with a panther and how many questions came in. It stays
     * until it is closed with the close circle, a click on it, or Escape (F28). The new questions are green in the
     * list meanwhile.
     *
     * @param ids      the numbers of the questions that were added
     * @param skipped  how many rows of the file had problems
     * @param replaced {@code true} if the import replaced the whole bank
     */
    public void showAdded(List<Integer> ids, int skipped, boolean replaced) {
        JRootPane root = getRootPane();
        if (root == null) {
            return;
        }
        int added = ids.size();
        String line = replaced ? Assets.Texts.get("import.added.replaced", added) : added == 1
                ? Assets.Texts.get("import.added.one", ids.get(0)) : Assets.Texts.get("import.added.many", added,
                ids.isEmpty() ? 0 : ids.get(0), ids.isEmpty() ? 0 : ids.get(ids.size() - 1));
        // The new questions are green in the list, and the list shows the first of them.
        if (!replaced) {
            justAdded.addAll(ids);
            if (!ids.isEmpty()) {
                int first = ids.get(0);
                for (int row = 0; row < table.getRowCount(); row++) {
                    if (Integer.valueOf(first).equals(table.getValueAt(row, 0))) {
                        table.scrollRectToVisible(table.getCellRect(row, 0, true));
                        break;
                    }
                }
            }
            table.repaint();
        }
        showCard(Assets.Texts.get("import.added.title"), line, skipped > 0 && !replaced ? skipped == 1
                ? Assets.Texts.get("import.added.skippedOne") : Assets.Texts.get("import.added.skipped", skipped) : null);
    }

    /**
     * Right after an export: EXPORTED! over the question list, with the panther and where the questions were saved.
     * It closes like ADDED!.
     *
     * @param line how many questions were saved, and to which file
     */
    public void showExported(String line) {
        showCard(Assets.Texts.get("export.exported"), line, null);
    }

    /**
     * Shows a message card over the question list (see {@link MessageCard}); closing it takes the green off the
     * questions an import just added.
     *
     * @param titleText the comic title
     * @param line      the line under it
     * @param smallLine a small grey line under that, or {@code null}
     */
    private void showCard(String titleText, String line, String smallLine) {
        MessageCard.show(this, titleText, line, smallLine, () -> {
            justAdded.clear();
            table.repaint();
        });
    }
}
