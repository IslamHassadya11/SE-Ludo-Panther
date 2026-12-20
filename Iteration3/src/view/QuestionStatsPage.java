package view;

import model.Question;
import model.QuestionStats;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The question statistics page of the administrator: how well the players answer. Three numbers on top (answers, how
 * many were right, questions asked at least once), a bar for every topic with the weakest topic first, and a table of
 * the questions with the hardest first, which shows the wrong answer that is chosen most. Opened from question
 * management; Close or Esc closes it.
 */
public final class QuestionStatsPage extends JDialog {

    /** Width of the page (smaller on a small screen). */
    private static final int WIDTH = 1180;
    /**
     * Builds the page over the given window.
     */
    QuestionStatsPage(Window owner, List<QuestionStats.Result> results) {
        super(owner, Assets.Texts.get("stats.title"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        // One card: the rainbow line along its top, under the dark frame.
        JPanel root = new JPanel(new BorderLayout(0, 10)) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new LinearGradientPaint(0, 0, Math.max(1, getWidth()), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
                g2.fillRect(0, 4, getWidth(), 6);
                g2.dispose();
            }
        };
        root.setBackground(Decor.face());
        root.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.Comic.inkColor(), 4),
                BorderFactory.createEmptyBorder(16, 30, 10, 30)));

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        // The title on its lilac and blue ribbon.
        Decor.Ribbon title = new Decor.Ribbon(Assets.Texts.get("stats.title").toUpperCase(Locale.ROOT), 27f);
        title.setBand(new Color[]{new Color(0xA78BFA), new Color(0x60A5FA)});
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        header.add(title);
        Widgets.Paragraph subtitle = new Widgets.Paragraph(Assets.Texts.get("stats.subtitle"),
                Theme.Fonts.baseFont(15, false), StatsLook.word(StatsLook.MUTED), WIDTH - 80);
        subtitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        subtitle.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
        header.add(subtitle);
        root.add(header, BorderLayout.NORTH);

        List<QuestionStats.Result> asked = results.stream().filter(r -> r.answered() > 0).toList();
        if (asked.isEmpty()) {
            JLabel note = new JLabel(Assets.Texts.get("stats.empty"), SwingConstants.CENTER);
            note.setFont(Theme.Fonts.baseFont(18, true));
            note.setForeground(Theme.text());
            root.add(note, BorderLayout.CENTER);
        } else {
            // The four tiles, and under them the topics in two columns.
            JPanel overview = new JPanel(new BorderLayout(0, 10));
            overview.setOpaque(false);
            overview.add(StatsLook.tiles(results, asked), BorderLayout.NORTH);
            overview.add(new StatsLook.TopicGrid(QuestionStats.byTopic(asked)), BorderLayout.CENTER);
            JPanel body = new JPanel(new BorderLayout(0, 12));
            body.setOpaque(false);
            body.add(overview, BorderLayout.NORTH);
            body.add(magnifier(asked), BorderLayout.CENTER);
            root.add(body, BorderLayout.CENTER);
        }

        Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                Theme.Brand.PINK, new Color(0x6D28D9), 20f);
        close.addActionListener(e -> dispose());
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.TRAILING, 14, 4));
        footer.setOpaque(false);
        footer.add(close);
        root.add(footer, BorderLayout.SOUTH);
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
        root.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                dispose();
            }
        });
        // On a low screen the page scrolls rather than squeezing the card of the chosen question.
        setContentPane(Widgets.scrollWhenSmall(root, true));
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        // Taller where the screen has the room, so the card of the chosen question shows whole.
        setSize(new Dimension(WIDTH, Math.max(720, Math.min(880, Widgets.ScreenFit.usableArea(owner).height - 20))));
        Assets.Texts.applyOrientation(this);
        Widgets.ScreenFit.placeOver(this, owner);
        getRootPane().setDefaultButton(close);
    }

    /**
     * Opens the page over the given screen and waits until the admin closes it.
     *
     * @param parent  any component of the window
     * @param results the result of every question of the bank
     */

    public static void show(Component parent, List<QuestionStats.Result> results) {
        new QuestionStatsPage(Widgets.ScreenFit.windowOf(parent), results).setVisible(true);
    }

    /**
     * @param percent a share of 100
     * @return the share as text, such as "72%"
     */
    static String percent(int percent) {
        return Assets.Texts.directional(percent + "%");
    }

    /**
     * @param result the result of a question
     * @return the wrong answer that was chosen most, in the language of the screen, and how often; an empty text if
     *         nobody answered it wrong
     */
    static String commonMistake(QuestionStats.Result result) {
        int mistake = result.commonMistake();
        return mistake < 0 ? "" : Assets.Texts.get("stats.mistake",
                Assets.Texts.question(result.question()).answers().get(mistake), result.picks().get(mistake));
    }

    /**
     * @return a big number with its caption next to it
     */
    private static JComponent number(String value, String caption) {
        JPanel tile = new JPanel(new BorderLayout(14, 0));
        tile.setBackground(Theme.surfaceHighlight());
        tile.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        JLabel big = new JLabel(value);
        big.setFont(Theme.Fonts.baseFont(30, true));
        big.setForeground(Theme.text());
        JLabel small = new JLabel(caption);
        small.setFont(Theme.Fonts.baseFont(15, false));
        small.setForeground(Theme.text());
        tile.add(big, BorderLayout.LINE_START);
        tile.add(small, BorderLayout.CENTER);
        tile.setPreferredSize(new Dimension(330, 58));
        return tile;
    }

    /**
     * @param asked  the questions that were answered
     * @param words  what was typed in the search field; may be empty
     * @param topic  the chosen topic, or {@code null} for every topic
     * @return the questions of that topic whose number or text (in the language of the screen) contains the words,
     *         the hardest first
     */
    static List<QuestionStats.Result> matching(List<QuestionStats.Result> asked, String words, Question.Topic topic) {
        String wanted = words == null ? "" : words.strip().toLowerCase(Locale.ROOT);
        List<QuestionStats.Result> found = new ArrayList<>();
        for (QuestionStats.Result result : asked) {
            Question shown = Assets.Texts.question(result.question());
            String line = ("#" + result.question().id() + " " + shown.text()).toLowerCase(Locale.ROOT);
            if ((topic == null || result.question().topic() == topic) && (wanted.isEmpty() || line.contains(wanted))) {
                found.add(result);
            }
        }
        found.sort(Comparator.comparingInt(QuestionStats.Result::percentRight)
                .thenComparing(Comparator.comparingInt(QuestionStats.Result::answered).reversed()));
        return found;
    }

    /**
     * The Question Magnifier of the computer: its band with the sign, the name, the search and the topics; under it
     * the table of the questions (question, topic, answers, share answered right) and, beside it, the card of the
     * chosen question with the TRAP! card of its most common mistake.
     */
    private JComponent softMagnifier(List<QuestionStats.Result> asked) {
        JPanel band = StatsLook.magnifierBand();
        band.add(StatsLook.magnifierTitle(), BorderLayout.LINE_START);
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        tools.setOpaque(false);
        topics.addItem(Assets.Texts.get("stats.allTopics"));
        for (Question.Topic topic : Question.Topic.values()) {
            topics.addItem(topic);
        }
        topics.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                                                          boolean focus) {
                Object words = value instanceof Question.Topic topic ? Assets.Texts.topic(topic) : value;
                return super.getListCellRendererComponent(list, words, index, selected, focus);
            }
        });
        Keys.pill(topics, StatsLook.fill(StatsLook.LILAC_STRONG), Keys.dark() ? Theme.surface() : Color.WHITE);
        topics.setPreferredSize(new Dimension(190, 36 + Keys.DEPTH));
        topics.getAccessibleContext().setAccessibleName(Assets.Texts.get("admin.col.topic"));
        search.setFont(Theme.Fonts.baseFont(15, false));
        search.putClientProperty("fieldLine", StatsLook.fill(StatsLook.LILAC_STRONG));
        search.setPreferredSize(new Dimension(320, 40));
        tools.add(search);
        tools.add(topics);
        band.add(tools, BorderLayout.CENTER);

        rows = new DefaultTableModel(new Object[]{Assets.Texts.get("admin.col.question"),
                Assets.Texts.get("admin.col.topic"), Assets.Texts.get("stats.col.answers"),
                Assets.Texts.get("stats.col.answeredRight")}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }

            @Override
            public Class<?> getColumnClass(int column) {
                return column == 2 || column == 3 ? Integer.class : String.class;
            }
        };
        questions = new JTable(rows);
        Widgets.PageLayout.styleTable(questions);
        questions.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        // Every row a rounded strip of its own, with room between the rows.
        questions.setShowGrid(false);
        questions.setIntercellSpacing(new Dimension(0, 6));
        questions.setRowHeight(44);
        questions.setBackground(Decor.face());
        questions.getTableHeader().setDefaultRenderer(new StatsLook.HeadCell());
        questions.getTableHeader().setPreferredSize(new Dimension(10, 26));
        questions.getTableHeader().setBackground(Decor.face());
        StatsLook.RowCell cell = new StatsLook.RowCell();
        int[] widths = {250, 134, 90, 150};
        for (int i = 0; i < widths.length; i++) {
            questions.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
            questions.getColumnModel().getColumn(i).setCellRenderer(cell);
        }
        questions.getSelectionModel().addListSelectionListener(e -> {
            int row = questions.getSelectedRow();
            card.show(row >= 0 && row < shown.size() ? shown.get(row) : null);
        });
        javax.swing.event.DocumentListener typed = new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                refill(asked);
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                refill(asked);
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                refill(asked);
            }
        };
        search.getDocument().addDocumentListener(typed);
        topics.addActionListener(e -> refill(asked));

        // Room for the four answers with their tags, bars and words, and for the TRAP! card under them.
        card.setPreferredSize(new Dimension(510, 450));
        JScrollPane list = Widgets.PageLayout.scrollPane(questions);
        list.setBorder(BorderFactory.createEmptyBorder());
        list.getViewport().setBackground(Decor.face());
        // The scroll bar in the look of the game.
        Decor.RibbonScrollBar.on(list);
        JPanel middle = new JPanel(new BorderLayout(16, 0));
        middle.setOpaque(false);
        middle.add(list, BorderLayout.CENTER);
        middle.add(card, BorderLayout.LINE_END);
        JPanel magnifier = new JPanel(new BorderLayout(0, 10));
        magnifier.setOpaque(false);
        magnifier.add(band, BorderLayout.NORTH);
        magnifier.add(middle, BorderLayout.CENTER);
        refill(asked);
        return magnifier;
    }

    /** The questions the magnifier's table shows now, after the search and the topic. */
    private List<QuestionStats.Result> shown = List.of();
    private final Widgets.TextField search = new Widgets.TextField(16, Assets.Texts.get("stats.search"));
    private final JComboBox<Object> topics = new JComboBox<>();
    private final QuestionCard card = new QuestionCard();
    private DefaultTableModel rows;
    private JTable questions;

    /**
     * The Question Magnifier: under its own band in the colors of the game, a search field and a list of topics, the
     * table of the questions (question, topic, answers, share answered right) and, next to it, the card of the
     * question that is chosen in the table.
     */
    private JComponent magnifier(List<QuestionStats.Result> asked) {
    return softMagnifier(asked);
    }

    /**
     * Fills the magnifier's table with the questions that match the search and the topic, and chooses the first one.
     */
    private void refill(List<QuestionStats.Result> asked) {
        shown = matching(asked, search.getText(), topics.getSelectedItem() instanceof Question.Topic topic ? topic
                : null);
        rows.setRowCount(0);
        for (QuestionStats.Result r : shown) {
            Question question = Assets.Texts.question(r.question());
            rows.addRow(new Object[]{"#" + r.question().id() + "  " + question.text(),
                    Assets.Texts.topic(question.topic()), r.answered(), r.percentRight()});
        }
        if (shown.isEmpty()) {
            card.show(null);
        } else {
            questions.setRowSelectionInterval(0, 0);
        }
    }

    /**
     * The card of the question that is chosen in the magnifier: the question, its four answers on keys with their
     * letters, each with how often it was picked and a bar of that number (the correct answer in green), and under
     * them the comic strip of the most common mistake.
     */
    static final class QuestionCard extends JComponent {

        private static final int WIDTH = 372;
        private QuestionStats.Result result;
        /**
         * @param chosen the question to show, or {@code null} for the hint that none is chosen
         */
        void show(QuestionStats.Result chosen) {
            result = chosen;
            getAccessibleContext().setAccessibleName(spoken());
            repaint();
        }

        /**
         * @return the card in words: the question, every answer with how often it was picked, the most common mistake
         */
        String spoken() {
            if (result == null) {
                return Assets.Texts.get("stats.none");
            }
            Question question = Assets.Texts.question(result.question());
            StringBuilder text = new StringBuilder(question.text());
            for (int i = 0; i < question.answers().size(); i++) {
                text.append(". ").append((char) ('A' + i)).append(": ").append(question.answers().get(i)).append(", ")
                        .append(Assets.Texts.get("stats.times", result.picks().get(i)));
            }
            return text.append(". ").append(mistakeLine(result)).toString();
        }

        /**
         * @param result the result of a question
         * @return the line of the comic strip: the wrong answer that was picked most often and how often, or that
         *         nobody got the question wrong yet
         */
        static String mistakeLine(QuestionStats.Result result) {
            String mistake = commonMistake(result);
            return mistake.isEmpty() ? Assets.Texts.get("stats.noMistake") : mistake;
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return isPreferredSizeSet() ? super.getPreferredSize() : new Dimension(WIDTH, 300);
        }

        /**
         * Draws a text on up to the given number of lines, broken between words; the last line ends with "…" if the
         * text is longer.
         *
         * @return the y under the last line
         */
        static double drawLines(Graphics2D g2, String text, double x, double y, double width, int lines,
                                        boolean leftToRight) {
            FontMetrics fm = g2.getFontMetrics();
            String[] words = text.split(" ");
            int word = 0;
            for (int line = 0; line < lines && word < words.length; line++) {
                StringBuilder row = new StringBuilder(words[word++]);
                while (word < words.length && fm.stringWidth(row + " " + words[word]) <= width) {
                    row.append(' ').append(words[word++]);
                }
                String drawn = row.toString();
                if (line == lines - 1 && word < words.length) {
                    drawn = Theme.Fonts.shortened(fm, drawn + " " + words[word], width);
                } else if (fm.stringWidth(drawn) > width) {
                    drawn = Theme.Fonts.shortened(fm, drawn, width);
                }
                y += fm.getHeight();
                g2.drawString(drawn, (float) (leftToRight ? x : x + width - fm.stringWidth(drawn)),
                        (float) (y - fm.getDescent()));
            }
            return y;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            StatsLook.paintCard(g2, this, result, getWidth(), getHeight());
            g2.dispose();
        }
    }
}
