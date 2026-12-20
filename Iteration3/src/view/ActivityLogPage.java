package view;

import model.ActivityLog;
import model.Game;
import model.Question;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.RoundRectangle2D;
import java.text.AttributedString;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The admin activity log page (security audit): every recorded admin action, newest first, with its date and time,
 * what happened and its details, in the language of the screen. Failed and blocked logins, refused changes and a log
 * that was changed outside the game are shown in red, so they stand out. Opened from question management; Close or
 * Esc closes it.
 * <p>Above the table are the filter keys, each with how many entries it holds, a key that chooses the dates, and a
 * search field that finds words and dates. Beside the table, the chosen entry is shown as cards: an added or deleted
 * question whole, on a page for the question and a page for the explanations; an edited question as it was before and
 * as it is after, with only the parts that changed; a login with the wrong passwords before it; an import with every
 * question it added, one at a time.
 */
public final class ActivityLogPage extends JDialog {

    /** Entries that may be an attack or a mistake, shown in red. */
    private static final Set<ActivityLog.Kind> WARNINGS = Set.of(ActivityLog.Kind.LOGIN_FAILED,
            ActivityLog.Kind.LOGIN_BLOCKED, ActivityLog.Kind.LOGIN_TAMPERED, ActivityLog.Kind.PROFILE_REFUSED,
            ActivityLog.Kind.LOG_DAMAGED);

    /** Width of the page (smaller on a small screen). */
    private static final int WIDTH = 1180;
    /** Width of the cards beside the table. */
    private static final int CARD = 430;
    /**
     * The width of a card in the window of a line: {@link #CARD}. The log that is open sets it; only one log is open
     * at a time.
     */
    private static int cardWidth = CARD;

    /** Date and time of an entry, in the time zone of this computer. */
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd  HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    /**
     * Builds the page over the given window.
     */
    private ActivityLogPage(Window owner, List<ActivityLog.Entry> entries) {
        super(owner, Assets.Texts.get("activity.title"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        this.all = List.copyOf(entries);
        cardWidth = CARD;
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.setBackground(Decor.face());
        // A dark frame on the light look; on the dark look the neon stripe of the game, pink to purple to cyan.
        root.setBorder(BorderFactory.createCompoundBorder(Keys.dark() ? new NeonFrame()
                : BorderFactory.createLineBorder(Theme.Comic.inkColor(), 4), BorderFactory.createEmptyBorder(14, 20, 12,
                20)));

        // The title on the ribbon of the game where reading starts, the search field on its line at the other end.
        JPanel titleRow = new JPanel(new BorderLayout(16, 0));
        titleRow.setOpaque(false);
        JPanel titleStart = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        titleStart.setOpaque(false);
        titleStart.add(new Decor.RibbonTitle(Assets.Texts.get("activity.title"), 30f, null));
        titleRow.add(titleStart, BorderLayout.LINE_START);
        searchBox.setOpaque(false);
        // The magnifying glass at the start of the search, as in the agreed log.
        Widgets.TextField.addSearchGlass(search);
        searchBox.add(Keys.raised(search, Theme.Brand.PINK));
        titleRow.add(searchBox, BorderLayout.LINE_END);
        JPanel header = new JPanel(new BorderLayout(0, 6));
        header.setOpaque(false);
        header.add(titleRow, BorderLayout.NORTH);
        // The explanation wraps, so it is never cut off in a longer language.
        Widgets.Paragraph subtitle = new Widgets.Paragraph(Assets.Texts.get("activity.subtitle"),
                Theme.Fonts.baseFont(14, false), Theme.textMuted(), WIDTH - 80);
        subtitle.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        header.add(subtitle, BorderLayout.SOUTH);
        root.add(header, BorderLayout.NORTH);

        root.add(entries.isEmpty() ? emptyNote() : body(), BorderLayout.CENTER);

        Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                Theme.Brand.PINK, new Color(0x6D28D9), 20f);
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.TRAILING, 14, 4));
        footer.setOpaque(false);
        footer.add(close);
        root.add(footer, BorderLayout.SOUTH);

        // Escape closes the window of a line first, and the log after it.
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (cardWindow.isVisible()) {
                    closeCards();
                } else {
                    dispose();
                }
            }
        });
        setContentPane(root);
        setGlassPane(cardWindow);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(new Dimension(WIDTH, 720));
        Assets.Texts.applyOrientation(this);
        Widgets.ScreenFit.placeOver(this, owner);
        getRootPane().setDefaultButton(close);
        // The table has the keyboard at first, so the search field still shows what it is for.
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowOpened(java.awt.event.WindowEvent e) {
                if (table != null) {
                    table.requestFocusInWindow();
                }
            }
        });
    }

    /**
     * Opens the page over the given screen and waits until the admin closes it.
     *
     * @param parent  any component of the window
     * @param entries the entries of the log, newest first
     */

    public static void show(Component parent, List<ActivityLog.Entry> entries) {
        new ActivityLogPage(Widgets.ScreenFit.windowOf(parent), entries).setVisible(true);
    }

    /**
     * @param entry an entry of the log
     * @return what happened, in the language of the screen
     */
    public static String event(ActivityLog.Entry entry) {
        return Assets.Texts.get("activity.kind." + entry.kind().name());
    }

    /**
     * @param entry an entry of the log
     * @return its details in the language of the screen, or an empty text for an entry without details
     */
    public static String details(ActivityLog.Entry entry) {
        return details(entry, List.of(entry));
    }

    /**
     * @param entry an entry of the log
     * @param all   every entry of the log, newest first (for the user an entry belongs to)
     * @return its details in the language of the screen, or an empty text for an entry without details
     */
    public static String details(ActivityLog.Entry entry, List<ActivityLog.Entry> all) {
        return switch (entry.kind()) {
            case LOGIN_FAILED, LOGIN_BLOCKED, QUESTION_ADDED, QUESTION_EDITED, QUESTION_DELETED, QUESTIONS_IMPORTED,
                 BANK_REPLACED, QUESTIONS_EXPORTED, HISTORY_IMPORTED, HISTORY_EXPORTED, LOG_DAMAGED ->
                    Assets.Texts.get("activity.detail." + entry.kind().name(), entry.value(0), entry.value(1));
            case TEST_GAME -> Assets.Texts.get("activity.detail.TEST_GAME", levelName(entry.value(0)), entry.value(1));
            case QUESTIONS_RESTORED -> Assets.Texts.get("DELETED".equals(entry.value(1))
                    ? "activity.detail.QUESTIONS_RESTORED.DELETED" : "activity.detail.QUESTIONS_RESTORED.KEPT",
                    entry.value(0));
            // What was done with the account: by whom.
            case LOGIN, LOGOUT, ACCOUNT_CREATED, USERNAME_CHANGED, PASSWORD_CHANGED -> who(entry, all);
            default -> "";
        };
    }

    /**
     * @param entry an entry of the log
     * @param all   every entry of the log, newest first
     * @return who made the entry: the username of its login, or "Admin" for an entry whose user the log does not hold
     */
    static String who(ActivityLog.Entry entry, List<ActivityLog.Entry> all) {
        return ActivityLog.actor(all, entry).orElse(Assets.Texts.get("activity.card.admin"));
    }

    /**
     * @return the name of a level in the language of the screen, or the saved text if it is not a level
     */
    private static String levelName(String saved) {
        try {
            return Assets.Texts.level(Game.Level.valueOf(saved));
        } catch (IllegalArgumentException e) {
            return saved;
        }
    }

    /**
     * @return the name of a topic in the language of the screen, or the saved text if the topic no longer exists
     */
    private static String topicName(String saved) {
        try {
            return Assets.Texts.topic(Question.Topic.valueOf(saved));
        } catch (IllegalArgumentException e) {
            return saved;
        }
    }

    /**
     * The groups of the filter keys above the table.
     */
    enum Filter {
        /** Every entry. */
        ALL,
        /** Logins, logouts and changes of the admin account. */
        ACCOUNT,
        /** Questions that were added, edited or deleted. */
        QUESTIONS,
        /** Imports and exports of questions and of the game history. */
        FILES,
        /** Test games, and a log that was damaged. */
        OTHER
    }

    /**
     * @param kind a kind of entry
     * @return the filter group it belongs to
     */
    static Filter groupOf(ActivityLog.Kind kind) {
        return switch (kind) {
            case QUESTION_ADDED, QUESTION_EDITED, QUESTION_DELETED -> Filter.QUESTIONS;
            case QUESTIONS_IMPORTED, BANK_REPLACED, QUESTIONS_RESTORED, QUESTIONS_EXPORTED, HISTORY_IMPORTED,
                 HISTORY_EXPORTED -> Filter.FILES;
            case TEST_GAME, LOG_DAMAGED -> Filter.OTHER;
            default -> Filter.ACCOUNT;
        };
    }

    /**
     * The days the table shows.
     *
     * @param from the first day, or {@code null} for no first day
     * @param to   the last day, or {@code null} for no last day
     */
    record DateRange(LocalDate from, LocalDate to) {

        /** Every day. */
        static final DateRange ANY = new DateRange(null, null);

        /**
         * @param today the day it is
         * @return only that day
         */
        static DateRange today(LocalDate today) {
            return new DateRange(today, today);
        }

        /**
         * @param today the day it is
         * @return that day and the six days before it
         */
        static DateRange lastWeek(LocalDate today) {
            return new DateRange(today.minusDays(6), today);
        }

        /**
         * @param today the day it is
         * @return the month of that day, from its first day
         */
        static DateRange thisMonth(LocalDate today) {
            return new DateRange(today.withDayOfMonth(1), today);
        }

        /**
         * @param time a moment
         * @return {@code true} if its day, in the time zone of this computer, is one of the days
         */
        boolean holds(Instant time) {
            LocalDate day = time.atZone(ZoneId.systemDefault()).toLocalDate();
            return (from == null || !day.isBefore(from)) && (to == null || !day.isAfter(to));
        }
    }

    /** How a day is typed in the two fields of "From … to …". */
    private static final DateTimeFormatter TYPED_DAY = DateTimeFormatter.ofPattern("d/M/uuuu");

    /**
     * @param typed a day as it was typed, such as 18/12/2026
     * @return that day, or empty if the text is not a day
     */
    static Optional<LocalDate> day(String typed) {
        try {
            return Optional.of(LocalDate.parse(typed.strip(), TYPED_DAY));
        } catch (DateTimeParseException | NullPointerException e) {
            return Optional.empty();
        }
    }

    /**
     * @param entries the entries of the log
     * @param filter  the chosen filter key
     * @param words   what was typed in the search field; may be empty
     * @return the entries of that group whose time, event, details or question contain the words (upper or lower
     *         case)
     */
    static List<ActivityLog.Entry> matching(List<ActivityLog.Entry> entries, Filter filter, String words) {
        return matching(entries, filter, words, DateRange.ANY);
    }

    /**
     * @param entries the entries of the log
     * @param filter  the chosen filter key
     * @param words   what was typed in the search field: words, or a date such as 18/12, 18 Dec or 2026-12-18; may
     *                be empty
     * @param dates   the days to show
     * @return the entries of that group and those days whose time, event, details or question contain the words
     *         (upper or lower case)
     */
    static List<ActivityLog.Entry> matching(List<ActivityLog.Entry> entries, Filter filter, String words,
                                            DateRange dates) {
        String wanted = words == null ? "" : words.strip().toLowerCase(Locale.ROOT);
        List<ActivityLog.Entry> found = new ArrayList<>();
        for (ActivityLog.Entry entry : entries) {
            if (filter != Filter.ALL && groupOf(entry.kind()) != filter) {
                continue;
            }
            if (!dates.holds(entry.time())) {
                continue;
            }
            if (wanted.isEmpty() || searched(entry).contains(wanted)) {
                found.add(entry);
            }
        }
        return found;
    }

    /**
     * @return everything of an entry the search looks through, in lower case: its date written in several ways, its
     *         time, what happened, its details and the text of its questions
     */
    private static String searched(ActivityLog.Entry entry) {
        StringBuilder text = new StringBuilder(WHEN.format(entry.time()));
        for (String pattern : new String[]{"dd/MM/uuuu", "d/M/uuuu", "dd.MM.uuuu", "d MMM uuuu", "d MMMM uuuu"}) {
            text.append(' ').append(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH)
                    .withZone(ZoneId.systemDefault()).format(entry.time()));
        }
        text.append(' ').append(when(entry)).append(' ').append(event(entry)).append(' ').append(details(entry));
        // The name of a login is found too.
        if (groupOf(entry.kind()) == Filter.ACCOUNT) {
            text.append(' ').append(entry.value(0)).append(' ').append(entry.value(1));
        }
        // The text of a question is found too, also when the table shows only its number.
        if (groupOf(entry.kind()) == Filter.QUESTIONS) {
            text.append(' ').append(entry.value(1));
        }
        entry.before().ifPresent(q -> text.append(' ').append(q.text()));
        entry.after().ifPresent(q -> text.append(' ').append(q.text()));
        entry.imported().forEach(q -> text.append(' ').append(q.question().text()));
        return text.toString().toLowerCase(Locale.ROOT);
    }

    /**
     * @param entry an entry of the log
     * @return its date and time as the table and the cards show it, in the language of the screen
     */
    static String when(ActivityLog.Entry entry) {
        return DateTimeFormatter.ofPattern("d MMM uuuu, HH:mm", Locale.forLanguageTag(Assets.Texts.language().code()))
                .withZone(ZoneId.systemDefault()).format(entry.time());
    }

    /** Every entry of the log, newest first. */
    private final List<ActivityLog.Entry> all;
    /** The entries the table shows now, after the filter key, the dates and the search. */
    private List<ActivityLog.Entry> shown = List.of();
    private Filter filter = Filter.ALL;
    private DateRange dates = DateRange.ANY;
    private final Widgets.TextField search = new Widgets.TextField(18, Assets.Texts.get("activity.search"));
    private final Map<Filter, FilterKey> filterKeys = new EnumMap<>(Filter.class);
    private final Widgets.TextField fromDay = new Widgets.TextField(8, Assets.Texts.get("activity.date.hint"));
    private final Widgets.TextField toDay = new Widgets.TextField(8, Assets.Texts.get("activity.date.hint"));
    private final JPanel customDays = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
    private final DateKey dateKey = new DateKey();
    private DefaultTableModel rows;
    private JTable table;
    /** Holds the search field; the date key stands in the middle under it. */
    private final JPanel searchBox = new JPanel(new GridBagLayout());
    /** Says that no entry matches the filter keys, the days and the search. */
    private final JLabel noMatch = new JLabel(Assets.Texts.get("activity.none"), SwingConstants.CENTER);
    /** The cards of the chosen entry, in the window that opens over the log. */
    private final JPanel cards = new JPanel();
    /** The window that opens over the log with the cards of a clicked line. */
    private final CardWindow cardWindow = new CardWindow();
    private ActivityLog.Entry chosen;
    /** 0 for the page of the question, 1 for the page of the explanations. */
    private int page;
    /** Which question of an import is shown. */
    private int importedAt;

    /**
     * @return the filter keys with the date key on their line, and the table of the entries over the whole width; a
     *         click on a line opens its cards in a window over the log
     */
    private JComponent body() {
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);

        // The filter keys where reading starts, the dates at the other end.
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        keys.setOpaque(false);
        ButtonGroup group = new ButtonGroup();
        for (Filter each : Filter.values()) {
            FilterKey key = new FilterKey(Assets.Texts.get("activity.filter." + each.name()));
            key.setSelected(each == Filter.ALL);
            group.add(key);
            keys.add(key);
            filterKeys.put(each, key);
            key.addActionListener(e -> {
                filter = each;
                refill();
            });
        }
        customDays.setOpaque(false);
        customDays.add(dayLabel("activity.date.from"));
        customDays.add(Keys.raised(fromDay, Theme.Brand.PURPLE));
        customDays.add(dayLabel("activity.date.to"));
        customDays.add(Keys.raised(toDay, Theme.Brand.PURPLE));
        customDays.setVisible(false);
        // The date key on the line of the filter keys, in the middle under the search field.
        JPanel days = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0)) {
            @Override
            public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(Math.max(d.width, searchBox.getPreferredSize().width), d.height);
            }
        };
        days.setOpaque(false);
        days.add(customDays);
        days.add(dateKey);
        dateKey.addActionListener(e -> showDateChoices());
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(8, 0, 4, 0));
        bar.add(keys, BorderLayout.CENTER);
        bar.add(days, BorderLayout.LINE_END);
        noMatch.setFont(Theme.Fonts.baseFont(15, true));
        noMatch.setForeground(Theme.textMuted());
        noMatch.setBorder(BorderFactory.createEmptyBorder(10, 0, 0, 0));
        noMatch.setVisible(false);
        bar.add(noMatch, BorderLayout.SOUTH);
        javax.swing.event.DocumentListener typed = new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changedUpdate(e);
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changedUpdate(e);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                if (customDays.isVisible()) {
                    // A day that is not written yet, or not a day, leaves that end open.
                    dates = new DateRange(day(fromDay.getText()).orElse(null), day(toDay.getText()).orElse(null));
                }
                refill();
            }
        };
        search.getDocument().addDocumentListener(typed);
        fromDay.getDocument().addDocumentListener(typed);
        toDay.getDocument().addDocumentListener(typed);
        body.add(bar, BorderLayout.NORTH);

        rows = new DefaultTableModel(new Object[]{Assets.Texts.get("activity.col.time"),
                Assets.Texts.get("activity.col.event"), Assets.Texts.get("activity.col.details")}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        table = new JTable(rows);
        Widgets.PageLayout.styleTable(table);
        table.setFont(Theme.Fonts.baseFont(15, false));
        table.setRowHeight(40);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setShowHorizontalLines(true);
        table.setGridColor(Theme.gridColor());
        // The titles of the columns: white comic letters on the dark ink of the frames.
        table.getTableHeader().setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(t, value, false, false, row, column);
                String words = String.valueOf(value).toUpperCase(Locale.ROOT);
                setText(words);
                setFont(Theme.Fonts.comicFont(18f, words));
                setBackground(new Color(0x1B143A));
                setForeground(Color.WHITE);
                setHorizontalAlignment(t.getComponentOrientation().isLeftToRight() ? LEFT : RIGHT);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                return this;
            }
        });
        DefaultTableCellRenderer cells = new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                           int row, int column) {
                super.getTableCellRendererComponent(t, value, selected, false, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
                setHorizontalAlignment(t.getComponentOrientation().isLeftToRight() ? LEFT : RIGHT);
                setFont(selected ? t.getFont().deriveFont(Font.BOLD) : t.getFont());
                if (!selected) {
                    setBackground(row % 2 == 0 ? Keys.face() : Theme.mix(Theme.Brand.PURPLE, Keys.face(), 0.05));
                    setForeground(Keys.text());
                }
                setToolTipText(column == 2 && value != null && !value.toString().isEmpty() ? value.toString() : null);
                return this;
            }
        };
        table.getColumnModel().getColumn(0).setCellRenderer(cells);
        table.getColumnModel().getColumn(1).setCellRenderer(new Tag());
        table.getColumnModel().getColumn(2).setCellRenderer(cells);
        int[] widths = {190, 250, 250};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        // The date and time are never cut off; the details give way first (they also show in full as a tip).
        table.getColumnModel().getColumn(0).setMinWidth(170);
        // A click on a line, or Enter or Space on the chosen line, opens its cards in a window over the log.
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                if (SwingUtilities.isLeftMouseButton(e) && row >= 0 && row < shown.size()) {
                    table.setRowSelectionInterval(row, row);
                    openCards(shown.get(row));
                }
            }
        });
        AbstractAction open = new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                int row = table.getSelectedRow();
                if (row >= 0 && row < shown.size()) {
                    openCards(shown.get(row));
                }
            }
        };
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("ENTER"), "open");
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke("SPACE"), "open");
        table.getActionMap().put("open", open);
        JScrollPane tablePane = Widgets.PageLayout.scrollPane(table);
        tablePane.setBorder(BorderFactory.createLineBorder(Theme.Comic.inkColor(), 2, true));
        Decor.RibbonScrollBar.on(tablePane);
        // The dark line of the column titles runs on above the scroll bar.
        JPanel corner = new JPanel();
        corner.setBackground(new Color(0x1B143A));
        tablePane.setCorner(ScrollPaneConstants.UPPER_TRAILING_CORNER, corner);
        body.add(tablePane, BorderLayout.CENTER);

        cards.setOpaque(false);
        cards.setLayout(new BoxLayout(cards, BoxLayout.Y_AXIS));
        refill();
        return body;
    }

    /**
     * @return a small caption before one of the two day fields
     */
    private static JLabel dayLabel(String key) {
        JLabel label = new JLabel(Assets.Texts.get(key));
        label.setFont(Theme.Fonts.baseFont(14, true));
        label.setForeground(Keys.text());
        return label;
    }

    /**
     * Opens the choices of the date key under it: any date, today, the last seven days, this month, or two days the
     * admin types.
     */
    private void showDateChoices() {
        JPopupMenu menu = new JPopupMenu();
        LocalDate today = LocalDate.now();
        String[] names = {"ANY", "TODAY", "WEEK", "MONTH", "CUSTOM"};
        DateRange[] ranges = {DateRange.ANY, DateRange.today(today), DateRange.lastWeek(today),
                DateRange.thisMonth(today), null};
        for (int i = 0; i < names.length; i++) {
            String name = names[i];
            DateRange range = ranges[i];
            JMenuItem item = new JMenuItem(Assets.Texts.get("activity.date." + name));
            item.setFont(Theme.Fonts.baseFont(15, true));
            item.addActionListener(e -> chooseDates(name, range));
            menu.add(item);
        }
        Assets.Texts.applyOrientation(menu);
        menu.show(dateKey, 0, dateKey.getHeight());
    }

    /**
     * Shows the entries of the chosen days.
     *
     * @param name  which choice of the date key: ANY, TODAY, WEEK, MONTH or CUSTOM
     * @param range its days, or {@code null} for CUSTOM, whose days are typed in the two fields
     */
    void chooseDates(String name, DateRange range) {
        boolean custom = range == null;
        customDays.setVisible(custom);
        dateKey.setText(Assets.Texts.get("activity.date." + name));
        dates = custom ? new DateRange(day(fromDay.getText()).orElse(null), day(toDay.getText()).orElse(null)) : range;
        refill();
        revalidate();
        repaint();
    }

    /**
     * Fills the table with the entries of the chosen filter key and days that match the search, and writes on every
     * filter key how many entries it holds. No line is chosen: the table fills the window until a line is clicked.
     */
    private void refill() {
        shown = matching(all, filter, search.getText(), dates);
        filterKeys.forEach((each, key) -> key.setCount(matching(all, each, search.getText(), dates).size()));
        rows.setRowCount(0);
        for (ActivityLog.Entry entry : shown) {
            rows.addRow(new Object[]{when(entry), entry, details(entry, all)});
        }
        table.clearSelection();
        noMatch.setVisible(shown.isEmpty());
    }

    /**
     * Opens the window over the log with the cards of an entry.
     *
     * @param entry the entry of the clicked line
     */
    void openCards(ActivityLog.Entry entry) {
        if (entry != chosen) {
            page = 0;
            importedAt = 0;
        }
        chosen = entry;
        cards.removeAll();
        Pager pager = new Pager() {
            @Override
            public void page(int wanted) {
                page = wanted;
                openCards(chosen);
            }

            @Override
            public void imported(int wanted) {
                importedAt = wanted;
                openCards(chosen);
            }
        };
        List<Card> shownCards = cards(entry, all, page, importedAt, pager);
        for (int i = 0; i < shownCards.size(); i++) {
            Card card = shownCards.get(i);
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            cards.add(card);
            if (i < shownCards.size() - 1) {
                cards.add(Box.createVerticalStrut(12));
            }
        }
        // The heading in the color of the first card; on the dark look in the color of the entry's tag.
        cardWindow.show(heading(entry), Keys.dark() ? tagColor(entry.kind())
                : shownCards.isEmpty() ? GREEN : shownCards.get(0).band());
        Assets.Texts.applyOrientation(cardWindow);
        cardWindow.revalidate();
        cardWindow.repaint();
    }

    /**
     * Closes the window of a line; the log is as it was, with the line still marked.
     */
    void closeCards() {
        cardWindow.setVisible(false);
        if (table != null) {
            table.requestFocusInWindow();
        }
    }

    /**
     * @return {@code true} while the window with the cards of a line is open
     */
    boolean showsCards() {
        return cardWindow.isVisible();
    }

    /**
     * @return the heading of the window that is open over the log, or an empty text
     */
    String cardsHeading() {
        return cardWindow.isVisible() ? cardWindow.heading.words : "";
    }

    /**
     * The window that opens over the log when a line is clicked: the log behind it goes dim, and in its middle
     * stands a white window with a dark frame and a hard shadow. At its top is the heading on a slanted box in the
     * light color of the entry's card, under it the cards (they scroll if they are taller than the log), and at the
     * bottom the blue CLOSE key. A click beside the window or Escape closes it too.
     */
    private final class CardWindow extends JPanel {

        /** The room around the cards inside the window, and the hard shadow under it. */
        private static final int PAD = 20;
        private static final int SHADOW = 8;

        private final SlantedHeading heading = new SlantedHeading();
        /** Holds the cards; when they scroll it keeps some room between them and the scroll bar. */
        private final JPanel holder = new JPanel(new BorderLayout());
        private final JScrollPane scroll;
        private final Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT),
                Theme.Brand.BLUE, Theme.Brand.CYAN, new Color(0x1D6FD1), 19f);
        private final JPanel box = new JPanel(new BorderLayout(0, 14)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color ink = Theme.Comic.inkColor();
                int w = getWidth() - SHADOW;
                int h = getHeight() - SHADOW;
                g2.setColor(ink);
                g2.fillRect(SHADOW, SHADOW, w, h);
                g2.setColor(Decor.face());
                g2.fillRect(0, 0, w, h);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(4f));
                g2.drawRect(2, 2, w - 4, h - 4);
                g2.dispose();
            }
        };

        CardWindow() {
            super(new GridBagLayout());
            setOpaque(false);
            setVisible(false);
            box.setOpaque(false);
            box.setBorder(BorderFactory.createEmptyBorder(PAD, PAD + 2, PAD + SHADOW, PAD + 2 + SHADOW));
            JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            top.setOpaque(false);
            top.add(heading);
            box.add(top, BorderLayout.NORTH);
            holder.setOpaque(false);
            holder.add(cards, BorderLayout.NORTH);
            scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            Decor.RibbonScrollBar.on(scroll);
            box.add(scroll, BorderLayout.CENTER);
            JPanel bottom = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            bottom.setOpaque(false);
            bottom.add(close);
            box.add(bottom, BorderLayout.SOUTH);
            close.addActionListener(e -> closeCards());
            add(box);
            // The window keeps the keyboard, and a click beside it closes it.
            box.setFocusCycleRoot(true);
            box.addMouseListener(new java.awt.event.MouseAdapter() {
            });
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    closeCards();
                }
            });
        }

        /**
         * Opens the window, or shows another page of its cards.
         *
         * @param words the heading
         * @param light the light color of the entry's card
         */
        void show(String words, Color light) {
            heading.show(words, light);
            // No taller than the log, with room around it; the cards scroll inside.
            int room = Math.max(200, ActivityLogPage.this.getHeight() - 96 - heading.getPreferredSize().height
                    - close.getPreferredSize().height - 2 * PAD);
            Dimension wanted = cards.getPreferredSize();
            boolean scrolls = wanted.height > room;
            holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, scrolls ? 14 : 0));
            scroll.setPreferredSize(new Dimension(wanted.width + (scrolls ? 14 + Decor.RibbonScrollBar.WIDTH : 0),
                    Math.min(wanted.height, room)));
            box.revalidate();
            if (!isVisible()) {
                setVisible(true);
                scroll.getVerticalScrollBar().setValue(0);
                close.requestFocusInWindow();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            // The log behind the window goes dim.
            g.setColor(new Color(27, 20, 58, 72));
            g.fillRect(0, 0, getWidth(), getHeight());
        }
    }

    /**
     * The heading of the window of a line: comic letters on a slanted box in the light color of the entry's card,
     * with a dark frame and a hard shadow.
     */
    private static final class SlantedHeading extends JComponent {

        private static final int LEAN = 8;
        private static final int SHADOW = 4;

        private String words = "";
        private Color light = GREEN;

        /**
         * @param text  the heading
         * @param color the light color of the entry's card
         */
        void show(String text, Color color) {
            words = text.toUpperCase(Locale.ROOT);
            light = color;
            revalidate();
            repaint();
        }

        private Font letters() {
            return Theme.Fonts.comicFont(24f, words);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(letters());
            return new Dimension(fm.stringWidth(words) + 36 + LEAN + SHADOW, fm.getHeight() + 8 + SHADOW);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            double w = getWidth() - SHADOW - 2;
            double h = getHeight() - SHADOW - 2;
            java.awt.geom.Path2D shape = new java.awt.geom.Path2D.Double();
            shape.moveTo(1 + LEAN, 1);
            shape.lineTo(1 + w, 1);
            shape.lineTo(1 + w - LEAN, 1 + h);
            shape.lineTo(1, 1 + h);
            shape.closePath();
            g2.translate(SHADOW, SHADOW);
            g2.setColor(ink);
            g2.fill(shape);
            g2.translate(-SHADOW, -SHADOW);
            g2.setColor(tone(light));
            g2.fill(shape);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(shape);
            g2.setFont(letters());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Keys.dark() ? Color.WHITE : new Color(0x1B143A));
            g2.drawString(words, (float) (1 + (w - fm.stringWidth(words)) / 2.0),
                    (float) (1 + (h - fm.getHeight()) / 2.0 + fm.getAscent()));
            g2.dispose();
        }
    }

    /**
     * @param entry an entry of the log
     * @return the line above its cards: "Question 7 edited" for a question, otherwise what happened
     */
    static String heading(ActivityLog.Entry entry) {
        return groupOf(entry.kind()) == Filter.QUESTIONS
                ? Assets.Texts.get("activity.card.heading." + entry.kind().name(), entry.value(0)) : event(entry);
    }

    // ------------------------------------------------------------------ the cards of an entry

    /**
     * Turns the pages of a card.
     */
    interface Pager {

        /**
         * @param wanted 0 for the page of the question, 1 for the page of the explanations
         */
        void page(int wanted);

        /**
         * @param wanted which question of an import to show, from 0
         */
        void imported(int wanted);
    }

    /** The colors of the cards: the band along the top, and the marker behind the important words. */
    private static final Color GREEN = new Color(0xCFF7DD);
    private static final Color PINK = new Color(0xFFD6E7);
    private static final Color YELLOW = new Color(0xFDE68A);
    private static final Color RED = new Color(0xFDA4AF);
    private static final Color RED_MARK = new Color(0xFECACA);
    private static final Color BLUE = new Color(0xBFDBFE);

    /**
     * @param light a color of a card on the light appearance
     * @return that color on the appearance in use: as it is on the light look, the bright color of the same kind on
     *         the dark look (the green of a correct answer, the red of a wrong one, and so on), with white letters
     */
    private static Color tone(Color light) {
        return Keys.dark() ? bright(light) : light;
    }

    /**
     * @param light a color of a card on the light appearance
     * @return the soft marker behind the important words on the appearance in use
     */
    private static Color markerTone(Color light) {
        return Keys.dark() ? Theme.mix(bright(light), Theme.surfaceHighlight(), 0.4) : light;
    }

    /**
     * @param light a light color of a card or a tag
     * @return the bright color of the same kind, for the dark look
     */
    static Color bright(Color light) {
        return switch (light.getRGB() & 0xFFFFFF) {
            case 0xCFF7DD, 0x86EFAC -> new Color(0x22C55E);
            case 0xFFD6E7 -> new Color(0xEC4899);
            case 0xFDE68A -> new Color(0xE0A800);
            case 0xFDA4AF, 0xFECACA -> new Color(0xF43F5E);
            case 0xBFDBFE, 0x93C5FD -> new Color(0x2E9BFF);
            case 0xC4B5FD -> new Color(0x8B5CF6);
            default -> Theme.mix(light, Color.BLACK, 0.7);
        };
    }

    /**
     * The frame of the log on the dark look: the neon stripe of the game, pink at the top, purple, cyan at the bottom,
     * inside a thin dark line.
     */
    private static final class NeonFrame extends javax.swing.border.AbstractBorder {

        private static final int WIDTH = 5;

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(WIDTH + 1, WIDTH + 1, WIDTH + 1, WIDTH + 1);
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setPaint(new LinearGradientPaint(0, y, 0, y + height, new float[]{0f, 0.5f, 1f},
                    new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
            java.awt.geom.Area ring = new java.awt.geom.Area(new Rectangle(x, y, width, height));
            ring.subtract(new java.awt.geom.Area(new Rectangle(x + WIDTH + 1, y + WIDTH + 1, width - 2 * WIDTH - 2,
                    height - 2 * WIDTH - 2)));
            g2.fill(ring);
            g2.setColor(Theme.Comic.inkColor());
            g2.drawRect(x, y, width - 1, height - 1);
            g2.dispose();
        }
    }

    /**
     * The cards that show an entry.
     *
     * @param entry      an entry of the log
     * @param all        every entry of the log, newest first (for the wrong passwords before a login)
     * @param page       0 for the page of the question, 1 for the page of the explanations
     * @param importedAt which question of an import to show, from 0
     * @param pager      turns the pages, or {@code null} for cards that are only read
     * @return its cards, from top to bottom
     */
    static List<Card> cards(ActivityLog.Entry entry, List<ActivityLog.Entry> all, int page, int importedAt,
                            Pager pager) {
        List<Card> cards = new ArrayList<>();
        String admin = who(entry, all);
        String when = when(entry);
        switch (entry.kind()) {
            case QUESTION_ADDED, QUESTION_DELETED -> {
                boolean added = entry.kind() == ActivityLog.Kind.QUESTION_ADDED;
                Color mark = added ? GREEN : PINK;
                Card card = new Card(Assets.Texts.get(added ? "activity.card.ADDED" : "activity.card.DELETED"), mark);
                Optional<ActivityLog.QuestionSnapshot> question = added ? entry.after() : entry.before();
                if (question.isEmpty()) {
                    card.row(Assets.Texts.get("activity.field.TEXT"), entry.value(1), mark, true, false);
                    card.row(Assets.Texts.get("activity.row.by"), admin, mark, true, false);
                    card.row(Assets.Texts.get("activity.row.when"), when, mark, true, false);
                    card.row("", Assets.Texts.get("activity.noDetails"), null, false, false);
                } else if (page == 1) {
                    card.keys(key("‹ " + Assets.Texts.get("activity.card.back"), false, pager, p -> p.page(0)),
                            key("1 " + Assets.Texts.get("activity.field.TEXT"), false, pager, p -> p.page(0)),
                            key("2 " + Assets.Texts.get("activity.card.explanations"), true, pager, p -> p.page(1)));
                    explanationRows(card, question.get());
                } else {
                    card.keys(key("1 " + Assets.Texts.get("activity.field.TEXT"), true, pager, p -> p.page(0)),
                            key("2 " + Assets.Texts.get("activity.card.explanations"), false, pager, p -> p.page(1)),
                            key(Assets.Texts.get("activity.card.next") + " ›", false, pager, p -> p.page(1)));
                    questionRows(card, question.get(), mark);
                    card.row(Assets.Texts.get("activity.row.by"), admin, mark, true, false);
                    card.row(Assets.Texts.get("activity.row.when"), when, mark, true, false);
                }
                cards.add(card);
            }
            case QUESTION_EDITED -> {
                Optional<ActivityLog.QuestionSnapshot> before = entry.before();
                Optional<ActivityLog.QuestionSnapshot> after = entry.after();
                Card was = new Card(Assets.Texts.get("activity.before"), PINK);
                Card became = new Card(Assets.Texts.get("activity.after"), GREEN);
                if (before.isPresent() && after.isPresent()) {
                    List<String> names = fieldNames();
                    List<String> old = fields(before.get());
                    List<String> now = fields(after.get());
                    for (int i = 0; i < names.size(); i++) {
                        if (!old.get(i).equals(now.get(i))) {
                            was.row(names.get(i), old.get(i), PINK, true, false);
                            became.row(names.get(i), now.get(i), GREEN, true, false);
                        }
                    }
                    if (was.lines().isEmpty()) {
                        // Only a translation changed: the English texts are the same on both sides.
                        was.row("", Assets.Texts.get("activity.card.sameEnglish"), null, false, false);
                        became.row("", Assets.Texts.get("activity.card.sameEnglish"), null, false, false);
                    }
                } else {
                    was.row(Assets.Texts.get("activity.field.TEXT"), entry.value(1), null, false, false);
                    became.row("", Assets.Texts.get("activity.noDetails"), null, false, false);
                }
                cards.add(was);
                cards.add(became);
                Card by = new Card(Assets.Texts.get("activity.card.EDITED_BY"), YELLOW);
                by.row(Assets.Texts.get("activity.row.by"), admin, YELLOW, true, false);
                by.row(Assets.Texts.get("activity.row.when"), when, YELLOW, true, false);
                cards.add(by);
            }
            case QUESTIONS_IMPORTED, BANK_REPLACED -> {
                Card card = new Card(Assets.Texts.get("activity.card.IMPORTED"), BLUE);
                card.row(Assets.Texts.get("activity.row.file"), entry.value(1), BLUE, true, false);
                card.row(Assets.Texts.get("activity.row.result"), Assets.Texts.get(
                        entry.kind() == ActivityLog.Kind.BANK_REPLACED ? "activity.card.replaced"
                                : "activity.card.addedToBank", entry.value(0)), BLUE, true, false);
                card.row(Assets.Texts.get("activity.row.by"), admin, BLUE, true, false);
                card.row(Assets.Texts.get("activity.row.when"), when, BLUE, true, false);
                List<ActivityLog.Numbered> questions = entry.imported();
                if (!questions.isEmpty() && !String.valueOf(questions.size()).equals(entry.value(0))) {
                    card.row("", Assets.Texts.get("activity.card.firstKept", questions.size()), null, false, false);
                }
                cards.add(card);
                if (!questions.isEmpty()) {
                    int at = Math.max(0, Math.min(questions.size() - 1, importedAt));
                    ActivityLog.Numbered shown = questions.get(at);
                    Card question = new Card(Assets.Texts.get("activity.card.QUESTION", shown.number()), GREEN);
                    question.keys(key("‹", false, pager, p -> p.imported(Math.max(0, at - 1))),
                            key(Assets.Texts.get("activity.card.of", at + 1, questions.size()), true, pager, p -> { }),
                            key("›", false, pager, p -> p.imported(Math.min(questions.size() - 1, at + 1))),
                            key(Assets.Texts.get(page == 1 ? "activity.field.TEXT" : "activity.card.explanations"),
                                    false, pager, p -> p.page(page == 1 ? 0 : 1)));
                    if (page == 1) {
                        explanationRows(question, shown.question());
                    } else {
                        questionRows(question, shown.question(), GREEN);
                    }
                    cards.add(question);
                }
            }
            case LOGIN, LOGOUT, ACCOUNT_CREATED, USERNAME_CHANGED, PASSWORD_CHANGED -> {
                Card card = new Card(event(entry).toUpperCase(Locale.ROOT), YELLOW);
                card.row(Assets.Texts.get("activity.row.who"), admin, YELLOW, true, false);
                card.row(Assets.Texts.get("activity.row.when"), when, YELLOW, true, false);
                if (entry.kind() == ActivityLog.Kind.LOGIN) {
                    List<ActivityLog.Entry> failed = ActivityLog.failedBefore(all, entry);
                    String before = failed.isEmpty() ? Assets.Texts.get("activity.card.noWrong")
                            : failed.size() == 1 ? Assets.Texts.get("activity.card.oneWrong", clock(failed.get(0)))
                            : Assets.Texts.get("activity.card.manyWrong", failed.size(), clock(failed.get(0)));
                    card.row(Assets.Texts.get("activity.row.beforeThat"), before, YELLOW, true, false);
                }
                cards.add(card);
            }
            case LOGIN_FAILED, LOGIN_BLOCKED, LOGIN_TAMPERED, PROFILE_REFUSED, LOG_DAMAGED -> {
                Card card = new Card(event(entry).toUpperCase(Locale.ROOT), RED);
                card.row(Assets.Texts.get("activity.row.when"), when, RED_MARK, true, false);
                if (entry.kind() == ActivityLog.Kind.LOGIN_FAILED) {
                    card.row(Assets.Texts.get("activity.row.tries"), Assets.Texts.get("activity.card.tryNumber",
                            ActivityLog.failedBefore(all, entry).size() + 1), RED_MARK, true, false);
                    card.row(Assets.Texts.get("activity.row.result"), "0".equals(entry.value(0))
                            || entry.value(0).isEmpty() ? Assets.Texts.get("activity.card.noWait")
                            : Assets.Texts.get("activity.card.locked", entry.value(0)), RED_MARK, true, false);
                } else if (!details(entry).isEmpty()) {
                    card.row(Assets.Texts.get("activity.row.result"), details(entry), RED_MARK, true, false);
                }
                cards.add(card);
            }
            default -> {
                Card card = new Card(event(entry).toUpperCase(Locale.ROOT), BLUE);
                if (entry.kind() == ActivityLog.Kind.TEST_GAME) {
                    card.row(Assets.Texts.get("activity.field.LEVEL"), levelName(entry.value(0)), BLUE, true, false);
                    card.row(Assets.Texts.get("activity.row.players"), entry.value(1), BLUE, true, false);
                } else {
                    // Restoring the original questions uses no file, so its card has no file line.
                    if (entry.kind() != ActivityLog.Kind.QUESTIONS_RESTORED) {
                        card.row(Assets.Texts.get("activity.row.file"), entry.value(1), BLUE, true, false);
                    }
                    card.row(Assets.Texts.get("activity.row.result"), details(entry), BLUE, true, false);
                }
                card.row(Assets.Texts.get("activity.row.by"), admin, BLUE, true, false);
                card.row(Assets.Texts.get("activity.row.when"), when, BLUE, true, false);
                cards.add(card);
            }
        }
        return cards;
    }

    /**
     * @return the time of an entry without its date, such as 09:40
     */
    private static String clock(ActivityLog.Entry entry) {
        return DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault()).format(entry.time());
    }

    /**
     * @param index the index (0-3) of an answer
     * @return its letter, A to D
     */
    private static String letter(int index) {
        return String.valueOf((char) ('A' + index));
    }

    /**
     * Adds the page of the question to a card: the question, its four answers each on its own row with the correct
     * one marked green, the level and the topic.
     *
     * @param mark the marker behind the question, the level and the topic
     */
    private static void questionRows(Card card, ActivityLog.QuestionSnapshot question, Color mark) {
        card.row(Assets.Texts.get("activity.field.TEXT"), question.text(), mark, true, false);
        for (int i = 0; i < question.answers().size(); i++) {
            boolean correct = i == question.correctIndex();
            card.row(Assets.Texts.get("activity.field.ANSWER", letter(i)), question.answers().get(i),
                    correct ? GREEN : null, correct, correct);
        }
        card.row(Assets.Texts.get("activity.field.LEVEL"), levelName(question.level()), mark, true, false);
        card.row(Assets.Texts.get("activity.field.TOPIC"), topicName(question.topic()), mark, true, false);
    }

    /**
     * Adds the page of the explanations to a card: why each wrong answer is wrong, and why the correct one is
     * correct, marked green.
     */
    private static void explanationRows(Card card, ActivityLog.QuestionSnapshot question) {
        for (int i = 0; i < question.answers().size(); i++) {
            if (i == question.correctIndex()) {
                card.row(Assets.Texts.get("activity.row.whyCorrect", letter(i)), question.explanation(), GREEN, true,
                        true);
            } else {
                card.row(Assets.Texts.get("activity.row.whyWrong", letter(i)), question.whyWrong(i), null, false,
                        false);
            }
        }
    }

    /**
     * @return a small key in the band of a card
     */
    private static MiniKey key(String words, boolean on, Pager pager, java.util.function.Consumer<Pager> action) {
        MiniKey key = new MiniKey(words, on);
        if (pager != null) {
            key.addActionListener(e -> action.accept(pager));
        }
        return key;
    }

    /**
     * @return the names of the parts of a question, in the order of {@link #fields}
     */
    private static List<String> fieldNames() {
        List<String> names = new ArrayList<>();
        names.add(Assets.Texts.get("activity.field.TEXT"));
        for (int i = 0; i < Question.ANSWER_COUNT; i++) {
            names.add(Assets.Texts.get("activity.field.ANSWER", letter(i)));
        }
        names.add(Assets.Texts.get("activity.field.CORRECT"));
        names.add(Assets.Texts.get("activity.field.EXPLANATION"));
        names.add(Assets.Texts.get("activity.field.LEVEL"));
        names.add(Assets.Texts.get("activity.field.TOPIC"));
        for (int i = 0; i < Question.ANSWER_COUNT; i++) {
            names.add(Assets.Texts.get("activity.row.whyWrong", letter(i)));
        }
        return names;
    }

    /**
     * @param question a question as the log kept it
     * @return its parts as they are shown: the question, the four answers, the correct answer, the explanation, the
     *         level and the topic in the language of the screen, and why each answer is wrong
     */
    private static List<String> fields(ActivityLog.QuestionSnapshot question) {
        List<String> fields = new ArrayList<>();
        fields.add(question.text());
        fields.addAll(question.answers());
        int correct = question.correctIndex();
        fields.add(correct >= 0 && correct < question.answers().size()
                ? Assets.Texts.get("activity.field.ANSWER", letter(correct)) + ": " + question.answers().get(correct)
                : "");
        fields.add(question.explanation());
        fields.add(levelName(question.level()));
        fields.add(topicName(question.topic()));
        for (int i = 0; i < Question.ANSWER_COUNT; i++) {
            fields.add(question.whyWrong(i));
        }
        return fields;
    }

    /**
     * @return the line shown while the log has no entries
     */
    private static JComponent emptyNote() {
        JLabel note = new JLabel(Assets.Texts.get("activity.empty"), SwingConstants.CENTER);
        note.setFont(Theme.Fonts.baseFont(18, true));
        // Dark ink on the light page, white letters on the dark page, so the line can be read.
        note.setForeground(Theme.mode() == Theme.Mode.DARK ? Color.WHITE : Theme.Comic.inkColor());
        return note;
    }

    // ------------------------------------------------------------------ the parts of the page

    /**
     * One card of an entry: a rounded frame, a colored band along its top with a title in comic letters and,
     * at its other end, small keys, and under the band one row for each fact: its name in small grey letters and its
     * value. An important value is bold on a marker in the color of the card; a correct answer also gets a green
     * "correct" tag.
     */
    static final class Card extends JPanel {

        /** Width of the names of the rows. */
        private static final int NAME = 104;
        private final Color band;
        private final JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 5, 0));
        private final JPanel head = new JPanel(new BorderLayout(8, 0));
        private final JPanel rows = new JPanel();
        private final List<String> lines = new ArrayList<>();
        private final List<String> marked = new ArrayList<>();
        private final List<String> correct = new ArrayList<>();
        private final String title;

        /**
         * @param title the words in the band
         * @param band  the color of the band, on the light appearance
         */
        Card(String title, Color band) {
            super(new BorderLayout());
            this.title = title;
            this.band = band;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2, 2, 3, 2));
            JLabel words = new JLabel(title);
            words.setFont(Theme.Fonts.comicFont(19f, title));
            words.setForeground(Keys.dark() ? Color.WHITE : new Color(0x1B143A));
            head.setOpaque(false);
            head.setBorder(BorderFactory.createEmptyBorder(6, 12, 7, 8));
            head.add(words, BorderLayout.LINE_START);
            keys.setOpaque(false);
            head.add(keys, BorderLayout.LINE_END);
            add(head, BorderLayout.NORTH);
            rows.setOpaque(false);
            rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
            add(rows, BorderLayout.CENTER);
        }

        /**
         * @return the color of the band, on the light appearance
         */
        Color band() {
            return band;
        }

        /**
         * Puts small keys at the end of the band.
         *
         * @param small the keys, in reading order
         */
        void keys(MiniKey... small) {
            for (MiniKey key : small) {
                keys.add(key);
            }
        }

        /**
         * Adds a row.
         *
         * @param name    the name of the fact, or an empty text for a note across the card
         * @param value   the fact
         * @param marker  the marker behind the value, on the light appearance, or {@code null} for none
         * @param bold    {@code true} for a bold value
         * @param correct {@code true} to put the green "correct" tag after the value
         * @return this card
         */
        Card row(String name, String value, Color marker, boolean bold, boolean correct) {
            int tag = correct ? 86 : 0;
            int width = cardWidth - 4 - 24 - (name.isEmpty() ? 0 : NAME + 8) - tag;
            JPanel row = new JPanel(new BorderLayout(8, 0)) {
                @Override
                protected void paintComponent(Graphics g) {
                    // A thin line above every row but the first.
                    if (getParent() != null && getParent().getComponent(0) != this) {
                        g.setColor(Keys.dark() ? new Color(0x3A3357) : new Color(0xE6E1F4));
                        g.fillRect(0, 0, getWidth(), 1);
                    }
                }
            };
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
            if (!name.isEmpty()) {
                // The name wraps too, so a long one ("Why A is wrong") is never cut.
                Marked label = new Marked(name.toUpperCase(Locale.ROOT), Theme.Fonts.baseFont(12, true),
                        Theme.textMuted(), null, NAME);
                label.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
                row.add(label, BorderLayout.LINE_START);
            }
            row.add(new Marked(value, Theme.Fonts.baseFont(14.5f, bold), Keys.text(),
                    marker == null ? null : markerTone(marker), width), BorderLayout.CENTER);
            if (correct) {
                JPanel end = new JPanel(new BorderLayout());
                end.setOpaque(false);
                end.add(new CorrectTag(), BorderLayout.NORTH);
                row.add(end, BorderLayout.LINE_END);
                this.correct.add(name);
            }
            rows.add(row);
            lines.add(name.isEmpty() ? value : name + ": " + value);
            if (marker != null) {
                marked.add(name);
            }
            return this;
        }

        /**
         * @return the title in the band
         */
        String title() {
            return title;
        }

        /**
         * @return the rows as text, "name: value", from top to bottom
         */
        List<String> lines() {
            return List.copyOf(lines);
        }

        /**
         * @return the names of the rows whose value is on the marker
         */
        List<String> marked() {
            return List.copyOf(marked);
        }

        /**
         * @return the names of the rows that carry the "correct" tag
         */
        List<String> correct() {
            return List.copyOf(correct);
        }

        /**
         * @return the words on the small keys of the band, in reading order
         */
        List<String> keyWords() {
            List<String> words = new ArrayList<>();
            for (Component key : keys.getComponents()) {
                words.add(((MiniKey) key).getText());
            }
            return words;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(cardWidth, super.getPreferredSize().height);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D frame = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 4, 14, 14);
            g2.setColor(Keys.face());
            g2.fill(frame);
            Shape clip = g2.getClip();
            g2.clip(frame);
            int bandHeight = head.getHeight() + 2;
            g2.setColor(tone(band));
            g2.fillRect(0, 0, getWidth(), bandHeight);
            g2.setColor(Theme.Comic.inkColor());
            g2.fillRect(0, bandHeight, getWidth(), 2);
            g2.setClip(clip);
            g2.dispose();
        }

        @Override
        public void paint(Graphics g) {
            super.paint(g);
            // The frame over everything, so no row paints across it.
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 4, 14, 14));
            g2.dispose();
        }
    }

    /**
     * A text that wraps at a given width; with a marker, every line stands on a soft colored box, like a line drawn
     * over with a highlighter.
     */
    static final class Marked extends JComponent {

        private final String text;
        private final Font font;
        private final Color color;
        private final Color marker;
        private final int width;
        private final List<TextLayout> lines = new ArrayList<>();
        private final int lineHeight;

        /**
         * @param text   the text
         * @param font   its font
         * @param color  the color of its letters
         * @param marker the color behind the lines, or {@code null} for none
         * @param width  the width at which the text wraps
         */
        Marked(String text, Font font, Color color, Color marker, int width) {
            this.text = text == null || text.isBlank() ? " " : text.replace("\u200f", "").strip();
            this.font = font;
            this.color = color;
            this.marker = marker;
            this.width = Math.max(60, width);
            FontRenderContext context = new FontRenderContext(null, true, true);
            AttributedString styled = new AttributedString(this.text);
            styled.addAttribute(TextAttribute.FONT, font);
            LineBreakMeasurer measurer = new LineBreakMeasurer(styled.getIterator(), context);
            while (measurer.getPosition() < this.text.length()) {
                lines.add(measurer.nextLayout(this.width - 8));
            }
            TextLayout sample = new TextLayout("Ag", font, context);
            lineHeight = (int) Math.ceil(sample.getAscent() + sample.getDescent() + 5);
        }

        /**
         * @return the text
         */
        String text() {
            return text;
        }

        @Override
        public Dimension getPreferredSize() {
            Insets in = getInsets();
            return new Dimension(width, Math.max(1, lines.size()) * lineHeight + in.top + in.bottom);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            int y = getInsets().top;
            for (TextLayout line : lines) {
                float advance = line.getVisibleAdvance();
                float x = leftToRight ? 4 : getWidth() - 4 - advance;
                if (marker != null && !text.isBlank()) {
                    g2.setColor(marker);
                    g2.fill(new RoundRectangle2D.Double(x - 4, y + 1, advance + 8, lineHeight - 2, 6, 6));
                }
                g2.setColor(color);
                line.draw(g2, x, y + 2 + line.getAscent());
                y += lineHeight;
            }
            g2.dispose();
        }
    }

    /**
     * The small green tag after a correct answer: a tick and the word "correct".
     */
    private static final class CorrectTag extends JComponent {

        private final String words = "\u2713 " + Assets.Texts.get("activity.card.correct");

        CorrectTag() {
            setFont(Theme.Fonts.baseFont(12, true));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(words) + 18, 20);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new Color(0x22C55E));
            g2.fill(new RoundRectangle2D.Double(0, 1, getWidth(), 18, 18, 18));
            g2.setColor(Color.WHITE);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            Theme.Fonts.drawMixed(g2, words, (getWidth() - Theme.Fonts.mixedWidth(g2, words)) / 2f,
                    1 + (18 + fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }

    /**
     * A small key in the band of a card: a white pill with a dark frame; the key of the page that is shown is dark
     * with white letters.
     */
    static final class MiniKey extends JButton {

        private final boolean on;

        /**
         * @param words the words on the key
         * @param on    {@code true} for the key of what is shown now
         */
        MiniKey(String words, boolean on) {
            super(words);
            this.on = on;
            setFont(Theme.Fonts.baseFont(12, true));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(3, 10, 5, 10));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = new Color(0x1B143A);
            double h = getHeight() - 4;
            if (!on) {
                g2.setColor(ink);
                g2.fill(new RoundRectangle2D.Double(1, 3, getWidth() - 2, h, h, h));
            }
            RoundRectangle2D pill = new RoundRectangle2D.Double(1, 1, getWidth() - 2, h, h, h);
            g2.setColor(on ? ink : getModel().isRollover() ? new Color(0xEDE4FF) : Color.WHITE);
            g2.fill(pill);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(pill);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(on ? Color.WHITE : ink);
            g2.drawString(getText(), (getWidth() - fm.stringWidth(getText())) / 2,
                    (int) (1 + (h + fm.getAscent() - fm.getDescent()) / 2));
            g2.dispose();
        }
    }

    /**
     * A filter key above the table: a raised pill with its name and, on a small dark disc, how many entries it
     * holds; the chosen key is pressed down and purple.
     */
    static final class FilterKey extends JToggleButton {

        private int count;

        /**
         * @param name the name of the group
         */
        FilterKey(String name) {
            super(name);
            setFont(Theme.Fonts.baseFont(15, true));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        /**
         * @param entries how many entries the group holds now
         */
        void setCount(int entries) {
            count = entries;
            getAccessibleContext().setAccessibleName(getText() + " " + entries);
            revalidate();
            repaint();
        }

        /**
         * @return how many entries the key says its group holds
         */
        int count() {
            return count;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            FontMetrics small = getFontMetrics(Theme.Fonts.baseFont(12, true));
            return new Dimension(16 + fm.stringWidth(getText()) + 8 + small.stringWidth(String.valueOf(count)) + 16 + 12,
                    34 + Keys.DEPTH);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isSelected();
            Color ink = Theme.Comic.inkColor();
            double w = getWidth() - 3;
            double h = getHeight() - Keys.DEPTH - 3;
            double top = on ? 1.5 + Keys.DEPTH : 1.5;
            if (!on) {
                g2.setColor(ink);
                g2.fill(new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, h, h));
            }
            RoundRectangle2D key = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
            g2.setColor(on ? new Color(0xC4B5FD) : getModel().isRollover() ? Theme.mix(new Color(0xC4B5FD), Keys.face(), 0.3)
                    : Keys.face());
            g2.fill(key);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(key);
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            Font smallFont = Theme.Fonts.baseFont(12, true);
            FontMetrics small = g2.getFontMetrics(smallFont);
            String number = String.valueOf(count);
            double disc = small.stringWidth(number) + 16;
            double nameX = leftToRight ? 1.5 + 16 : 1.5 + w - 16 - fm.stringWidth(getText());
            double discX = leftToRight ? 1.5 + w - 10 - disc : 1.5 + 10;
            g2.setColor(on ? new Color(0x1B143A) : Keys.text());
            g2.drawString(getText(), (float) nameX, (float) (top + (h + fm.getAscent() - fm.getDescent()) / 2));
            g2.setColor(new Color(0x1B143A));
            g2.fill(new RoundRectangle2D.Double(discX, top + (h - 18) / 2, disc, 18, 18, 18));
            g2.setColor(Color.WHITE);
            g2.setFont(smallFont);
            g2.drawString(number, (float) (discX + 8), (float) (top + (h + small.getAscent() - small.getDescent()) / 2));
            g2.dispose();
        }
    }

    /**
     * The key that chooses the days: a raised yellow pill with a small calendar, the chosen days and an arrow.
     */
    static final class DateKey extends JButton {

        DateKey() {
            super(Assets.Texts.get("activity.date.ANY"));
            setFont(Theme.Fonts.baseFont(15, true));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(getFontMetrics(getFont()).stringWidth(getText()) + 76, 34 + Keys.DEPTH);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            boolean down = getModel().isArmed() && getModel().isPressed();
            double w = getWidth() - 3;
            double h = getHeight() - Keys.DEPTH - 3;
            double top = down ? 1.5 + Keys.DEPTH : 1.5;
            if (!down) {
                g2.setColor(new Color(0xE0A800));
                g2.fill(new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, h, h));
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, h, h));
            }
            RoundRectangle2D key = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
            g2.setColor(Keys.dark() ? new Color(0x5C4A12) : new Color(0xFFF7D6));
            g2.fill(key);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(key);
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            // A small calendar: a page with a dark top and two rings.
            double cx = leftToRight ? 1.5 + 14 : 1.5 + w - 14 - 16;
            double cy = top + (h - 16) / 2;
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Double(cx, cy, 16, 16, 4, 4));
            g2.setColor(new Color(0xEF4444));
            g2.fill(new RoundRectangle2D.Double(cx, cy, 16, 6, 4, 4));
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new RoundRectangle2D.Double(cx, cy, 16, 16, 4, 4));
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Keys.text());
            double textX = leftToRight ? cx + 16 + 8 : cx - 8 - fm.stringWidth(getText());
            float base = (float) (top + (h + fm.getAscent() - fm.getDescent()) / 2);
            g2.drawString(getText(), (float) textX, base);
            // The arrow that says the key opens a list.
            double ax = leftToRight ? 1.5 + w - 22 : 1.5 + 12;
            double ay = top + h / 2 - 2;
            java.awt.geom.Path2D arrow = new java.awt.geom.Path2D.Double();
            arrow.moveTo(ax, ay);
            arrow.lineTo(ax + 10, ay);
            arrow.lineTo(ax + 5, ay + 6);
            arrow.closePath();
            g2.fill(arrow);
            g2.dispose();
        }
    }

    /**
     * How the table shows what happened: the words on a pill in the color of its kind: purple for an edited
     * question, green for an added one, red for a deleted one and for everything that may be an attack or a mistake,
     * yellow for the admin account, blue for files and test games.
     */
    private final class Tag extends JComponent implements javax.swing.table.TableCellRenderer {

        private String words = "";
        private Color fill = Color.WHITE;
        private boolean selected;
        private boolean odd;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean isSelected, boolean focus,
                                                       int row, int column) {
            ActivityLog.Entry entry = (ActivityLog.Entry) value;
            words = event(entry);
            fill = tagColor(entry.kind());
            selected = isSelected;
            odd = row % 2 == 1;
            setComponentOrientation(t.getComponentOrientation());
            setFont(Theme.Fonts.baseFont(13, true));
            setToolTipText(words);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(selected ? table.getSelectionBackground() : odd
                    ? Theme.mix(Theme.Brand.PURPLE, Keys.face(), 0.05) : Keys.face());
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String shownWords = words;
            int room = getWidth() - 24 - 22;
            while (shownWords.length() > 3 && fm.stringWidth(shownWords) > room) {
                shownWords = shownWords.substring(0, shownWords.length() - 2).strip() + "…";
            }
            double w = fm.stringWidth(shownWords) + 22;
            double x = getComponentOrientation().isLeftToRight() ? 12 : getWidth() - 12 - w;
            double y = (getHeight() - 24) / 2.0;
            RoundRectangle2D pill = new RoundRectangle2D.Double(x, y, w, 24, 24, 24);
            g2.setColor(fill);
            g2.fill(pill);
            g2.setColor(new Color(0x1B143A));
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(pill);
            g2.drawString(shownWords, (float) (x + 11), (float) (y + (24 + fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }
    }

    /**
     * @param kind a kind of entry
     * @return the color of its pill in the table
     */
    static Color tagColor(ActivityLog.Kind kind) {
        if (WARNINGS.contains(kind) || kind == ActivityLog.Kind.QUESTION_DELETED) {
            return new Color(0xFDA4AF);
        }
        return switch (kind) {
            case QUESTION_EDITED -> new Color(0xC4B5FD);
            case QUESTION_ADDED -> new Color(0x86EFAC);
            default -> groupOf(kind) == Filter.ACCOUNT ? new Color(0xFDE68A) : new Color(0x93C5FD);
        };
    }
}
