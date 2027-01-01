package view;

import model.DailyChallenge;
import model.Game;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The Daily challenge screen: one ready board situation a day, the same for everybody. It shows the board of the day,
 * the task, the ghost (the player's best try, which walks next to the player on the next try), the days in a row,
 * the best tries of the day and the key that starts the challenge. Today and Yesterday can be looked at; only today
 * can be played.
 */
public final class DailyChallengePanel extends Widgets.Background {

    /**
     * Receives what the player does on the screen.
     */
    public interface Listener {

        /** Back was pressed. */
        void challengeClosed();

        /**
         * Today or Yesterday was chosen.
         *
         * @param today {@code true} for today, {@code false} for yesterday
         */
        void challengeDayChosen(boolean today);

        /** Play today's challenge was pressed. */
        void challengePlayRequested();
    }

    /**
     * One player in the list of the best tries.
     *
     * @param name  the name
     * @param rolls the rolls of the best try
     */
    public record Row(String name, int rolls) {
    }

    private static final Color INK = ReportParts.INK;

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final ReportParts.Pill todayPill = new ReportParts.Pill(Assets.Texts.get("challenge.today"),
            new Color(0xC4B5FD));
    private final ReportParts.Pill yesterdayPill = new ReportParts.Pill(Assets.Texts.get("challenge.yesterday"),
            new Color(0xC4B5FD));
    private final JPanel boardHolder = new SquareHolder();
    private final JLabel taskCaption = PlayerParts.comic(Assets.Texts.get("challenge.today"), 17f, INK);
    private final JLabel task = new JLabel(" ");
    private final JLabel taskLine = PlayerParts.label(" ", 14f, true, PlayerParts.words());
    /** How the last try ended; hidden until a try was played. */
    private final JLabel result = PlayerParts.label(" ", 14f, true, new Color(0x15803D));
    private final JLabel ghostRolls = new JLabel(" ");
    private final Widgets.Paragraph ghostLine = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(13.5f, true),
            PlayerParts.words(), 230);
    private final Week week = new Week();
    private final JLabel streakLine = PlayerParts.label(" ", 13.5f, true, PlayerParts.words());
    private final JLabel bestCaption = PlayerParts.comic(Assets.Texts.get("challenge.todaysBest"), 17f, INK);
    private final JPanel bestRows = new JPanel(new GridLayout(DailyChallengePanel.BEST_SHOWN, 1));
    private final JLabel bestNote = PlayerParts.label(" ", 12.5f, false, Theme.textMuted());
    private final Widgets.Button play = PlayerParts.key(Assets.Texts.get("challenge.play"), new Color(0x16A34A),
            new Color(0x34D399), 18f);
    private Listener listener;

    /** How many of the best tries the list shows. */
    static final int BEST_SHOWN = 3;

    /**
     * Builds the screen; {@link #show} fills it.
     */
    public DailyChallengePanel() {
        super(new BorderLayout(0, 0));
        setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 26, 20, 26));
        add(ScreenTabs.topLine(back, ScreenTabs.Tab.DAILY_CHALLENGE), BorderLayout.NORTH);

        // One card, with the tabs standing on its edge: the title, the two days under the stripe line, and the
        // board with its boxes under them.
        JPanel card = new AdminHomePanel.PageCard();
        card.add(titleRow(), BorderLayout.NORTH);
        JPanel content = new JPanel(new BorderLayout(14, 0));
        content.setOpaque(false);
        boardHolder.setOpaque(false);
        content.add(boardHolder, BorderLayout.LINE_START);
        content.add(rightColumn(), BorderLayout.CENTER);
        JPanel inner = new JPanel(new BorderLayout(0, 12));
        inner.setOpaque(false);
        inner.add(toolsRow(), BorderLayout.NORTH);
        inner.add(content, BorderLayout.CENTER);
        card.add(inner, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);

        play.setName("challengePlay");
        todayPill.setName("challengeToday");
        yesterdayPill.setName("challengeYesterday");
        back.addActionListener(e -> tell(Listener::challengeClosed));
        todayPill.addActionListener(e -> tell(l -> l.challengeDayChosen(true)));
        yesterdayPill.addActionListener(e -> tell(l -> l.challengeDayChosen(false)));
        play.addActionListener(e -> tell(Listener::challengePlayRequested));
        Assets.Texts.applyOrientation(this);
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    private JPanel titleRow() {
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 8, 16, 8));
        // The picture of the tab of this screen.
        row.add(new JLabel(Theme.iconOf("feature_crown_pawn", 60)), BorderLayout.LINE_START);
        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
        JComponent title = new Decor.ComicTitle(Assets.Texts.get("challenge.title").toUpperCase(Locale.ROOT), 36f);
        title.setAlignmentX(start);
        JLabel line = new JLabel(Assets.Texts.get("challenge.line"));
        line.setFont(Theme.Fonts.baseFont(16, true));
        line.setForeground(Theme.text());
        line.setBorder(BorderFactory.createEmptyBorder(8, 6, 0, 0));
        line.setAlignmentX(start);
        texts.add(title);
        texts.add(line);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    private JPanel toolsRow() {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(10, 8, 8, 8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        pills.setOpaque(false);
        pills.add(todayPill);
        pills.add(yesterdayPill);
        row.add(pills, BorderLayout.LINE_START);
        JLabel coins = PlayerParts.label(Assets.Texts.get("challenge.coins", DailyChallenge.COINS), 13.5f, true,
                PlayerParts.words());
        coins.setIcon(Theme.iconOf("panther_coin", 20));
        coins.setIconTextGap(6);
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 4));
        end.setOpaque(false);
        end.add(coins);
        row.add(end, BorderLayout.LINE_END);
        return row;
    }

    private JComponent rightColumn() {
        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 2;
        c.weightx = 1;
        c.fill = GridBagConstraints.BOTH;
        // The task.
        Box taskBox = new Box(new Color(0xF97316));
        task.setForeground(PlayerParts.words());
        taskBox.add(taskCaption);
        taskBox.add(task);
        taskBox.add(taskLine);
        result.setName("challengeResult");
        result.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        result.setVisible(false);
        taskBox.add(result);
        column.add(taskBox, c);
        // The ghost and the days in a row.
        c.gridy = 1;
        c.gridwidth = 1;
        c.weighty = 1;
        c.insets = new Insets(10, 0, 0, 10);
        Box ghostBox = new Box(new Color(0x7C3AED));
        ghostBox.add(PlayerParts.comic(Assets.Texts.get("challenge.yourGhost"), 17f, INK));
        JPanel ghostRow = new JPanel(new BorderLayout(12, 0));
        ghostRow.setOpaque(false);
        ghostRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        ghostRow.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        JPanel ghostHolder = new JPanel(new BorderLayout());
        ghostHolder.setOpaque(false);
        ghostHolder.add(new Ghost(), BorderLayout.NORTH);
        ghostRow.add(ghostHolder, BorderLayout.LINE_START);
        JPanel ghostWords = new JPanel();
        ghostWords.setOpaque(false);
        ghostWords.setLayout(new BoxLayout(ghostWords, BoxLayout.PAGE_AXIS));
        ghostRolls.setForeground(PlayerParts.words());
        ghostRolls.setAlignmentX(Component.LEFT_ALIGNMENT);
        ghostLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        ghostWords.add(ghostRolls);
        ghostWords.add(ghostLine);
        ghostRow.add(ghostWords, BorderLayout.CENTER);
        ghostBox.add(ghostRow);
        column.add(ghostBox, c);
        c.gridx = 1;
        c.insets = new Insets(10, 0, 0, 0);
        Box streakBox = new Box(new Color(0xF97316));
        streakBox.add(PlayerParts.comic(Assets.Texts.get("challenge.streak"), 17f, INK));
        week.setAlignmentX(Component.LEFT_ALIGNMENT);
        streakBox.add(week);
        streakBox.add(streakLine);
        column.add(streakBox, c);
        // The best tries of the day and the key that starts the challenge.
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 2;
        c.weighty = 0;
        Box bestBox = new Box(INK);
        bestBox.setLayout(new BorderLayout(14, 0));
        JPanel list = new JPanel();
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.PAGE_AXIS));
        bestCaption.setAlignmentX(Component.LEFT_ALIGNMENT);
        bestRows.setOpaque(false);
        bestRows.setAlignmentX(Component.LEFT_ALIGNMENT);
        bestNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        list.add(bestCaption);
        list.add(bestRows);
        list.add(bestNote);
        bestBox.add(list, BorderLayout.CENTER);
        JPanel keyHolder = new JPanel(new GridBagLayout());
        keyHolder.setOpaque(false);
        play.setBorder(BorderFactory.createEmptyBorder(12, 28, 13, 28));
        keyHolder.add(play);
        bestBox.add(keyHolder, BorderLayout.LINE_END);
        column.add(bestBox, c);
        return column;
    }

    /**
     * Connects the screen to its controller.
     *
     * @param listener receives what the player does on this screen
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the challenge of a day.
     *
     * @param day     the day
     * @param today   {@code true} if it is today: only today can be played
     * @param board   the board of that day as the game starts
     * @param ghost   the rolls of the player's best try of that day, or -1 if there is none
     * @param done    for the seven days that end today, the oldest first: whether the player finished the challenge
     * @param streak  how many days in a row the player finished the challenge
     * @param best    the best tries of that day, the fewest rolls first
     * @param note    a line under the list, e.g. that a guest must log in to be listed; may be blank
     */
    public void show(LocalDate day, boolean today, Game.State board, int ghost, List<Boolean> done, int streak,
                     List<Row> best, String note) {
        todayPill.setChosen(today);
        yesterdayPill.setChosen(!today);
        boardHolder.removeAll();
        boardHolder.add(new SaveWindows.BoardPicture(board, SquareHolder.SIDE));
        taskCaption.setText(Assets.Texts.get(today ? "challenge.today" : "challenge.yesterday")
                .toUpperCase(Locale.ROOT));
        String words = Assets.Texts.get("challenge.task", DailyChallenge.ROLL_LIMIT).toUpperCase(Locale.ROOT);
        task.setText(words);
        task.setFont(Theme.Fonts.comicFont(30f, words));
        taskLine.setText(Assets.Texts.get(board.level() == Game.Level.EASY ? "challenge.taskLineEasy"
                : "challenge.taskLine", Assets.Texts.level(board.level())));
        String rolls = (ghost < 0 ? Assets.Texts.get("challenge.noGhost")
                : Assets.Texts.get("challenge.rolls", ghost)).toUpperCase(Locale.ROOT);
        ghostRolls.setText(rolls);
        ghostRolls.setFont(Theme.Fonts.comicFont(26f, rolls));
        ghostLine.setText(Assets.Texts.get(ghost < 0 ? "challenge.noGhostLine" : "challenge.ghostLine"));
        week.show(day, today, done);
        streakLine.setText(Assets.Texts.get(streak == 1 ? "challenge.streakOne" : "challenge.streakDays", streak));
        bestCaption.setText(Assets.Texts.get(today ? "challenge.todaysBest" : "challenge.yesterdaysBest")
                .toUpperCase(Locale.ROOT));
        bestRows.removeAll();
        for (int i = 0; i < BEST_SHOWN; i++) {
            JPanel line = new JPanel(new BorderLayout());
            line.setOpaque(false);
            if (i < best.size()) {
                line.add(PlayerParts.label(best.get(i).name(), 14f, true, PlayerParts.words()),
                        BorderLayout.LINE_START);
                JLabel count = PlayerParts.comic(Assets.Texts.get("challenge.rolls", best.get(i).rolls()), 17f, INK);
                line.add(count, BorderLayout.LINE_END);
            }
            line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            bestRows.add(line);
        }
        bestNote.setText(note == null || note.isBlank() ? (best.isEmpty() ? Assets.Texts.get("challenge.nobody")
                : " ") : note);
        play.setVisible(today);
        shown = new ArrayList<>(List.of(task.getText(), taskLine.getText(), ghostRolls.getText(),
                streakLine.getText(), bestNote.getText()));
        best.stream().limit(BEST_SHOWN).forEach(row -> shown.add(row.name() + " " + row.rolls()));
        revalidate();
        repaint();
    }

    private List<String> shown = new ArrayList<>();

    /**
     * Shows how the last try ended, under the task.
     *
     * @param text the line, or {@code null} for no line
     * @param good {@code true} for a finished challenge (green), {@code false} for rolls that ran out (red)
     */
    public void showResult(String text, boolean good) {
        result.setText(text == null ? " " : text);
        result.setForeground(good ? new Color(0x15803D) : new Color(0xB91C1C));
        result.setVisible(text != null);
        revalidate();
        repaint();
    }

    /**
     * @return the line about the last try, or an empty text while there is none
     */
    public String resultText() {
        return result.isVisible() ? result.getText() : "";
    }

    /**
     * @return the words the screen shows now: the task, its line, the ghost, the days in a row, the note and the list
     */
    public List<String> shownWords() {
        return List.copyOf(shown);
    }

    /**
     * @return how many of the seven days of the week are marked as finished
     */
    int daysMarked() {
        return (int) week.done.stream().filter(Boolean::booleanValue).count();
    }

    /**
     * Holds the board of the day as a square, as large as the body of the screen allows.
     */
    private static final class SquareHolder extends JPanel {

        /** The side the board asks for. */
        static final int SIDE = 470;

        SquareHolder() {
            super(null);
            setOpaque(false);
            setPreferredSize(new Dimension(SIDE, SIDE));
            setMinimumSize(new Dimension(300, 300));
        }

        @Override
        public void doLayout() {
            int side = Math.min(getWidth(), getHeight());
            for (Component part : getComponents()) {
                part.setBounds((getWidth() - side) / 2, (getHeight() - side) / 2, side, side);
            }
        }
    }

    /**
     * A white box with an ink frame on a side in its color.
     */
    private static final class Box extends JPanel {

        private final Color color;

        Box(Color color) {
            // A page column: in Hebrew and Arabic its parts stand at the right, where reading starts.
            this.color = color;
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.PAGE_AXIS));
            setBorder(BorderFactory.createEmptyBorder(10, 16, 16, 16));
        }

        @Override
        public Component add(Component part) {
            if (part instanceof JComponent c && getLayout() instanceof BoxLayout) {
                c.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            return super.add(part);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 7, 12, 12);
            g2.setColor(color);
            g2.fill(new RoundRectangle2D.Double(1.5, 5.5, getWidth() - 3, getHeight() - 7, 12, 12));
            g2.setColor(Popups.Question.face());
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * The ghost: a pale panther statue with a halo.
     */
    private static final class Ghost extends JComponent {

        Ghost() {
            setPreferredSize(new Dimension(84, 96));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.6f));
            Theme.Panther.paintStatue(g2, getWidth() / 2.0, getHeight() - 4, getHeight() - 20,
                    new Color(0xC9CDD6), 0, 0);
            g2.setComposite(AlphaComposite.SrcOver);
            double w = getWidth() * 0.5;
            Ellipse2D ring = new Ellipse2D.Double(getWidth() / 2.0 - w / 2, 3, w, 10);
            g2.setStroke(new BasicStroke(3f));
            g2.setColor(new Color(0xFFF3B0));
            g2.draw(ring);
            g2.setStroke(new BasicStroke(1.2f));
            g2.setColor(new Color(0xD4A017));
            g2.draw(ring);
            g2.dispose();
        }
    }

    /**
     * The seven days that end today as circles with the first letter of the day: orange for a finished day, white
     * for an open one.
     */
    private static final class Week extends JComponent {

        private List<Boolean> done = List.of();
        private LocalDate last = LocalDate.now();

        Week() {
            setPreferredSize(new Dimension(7 * 42, 48));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        }

        void show(LocalDate day, boolean today, List<Boolean> done) {
            this.last = today ? day : day.plusDays(1);
            this.done = List.copyOf(done);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Locale locale = Locale.forLanguageTag(Assets.Texts.language().code());
            boolean ltr = getComponentOrientation().isLeftToRight();
            double d = 34;
            for (int i = 0; i < 7; i++) {
                boolean finished = i < done.size() && done.get(i);
                double x = ltr ? 2 + i * (d + 7) : getWidth() - 2 - d - i * (d + 7);
                g2.setColor(finished ? new Color(0xFDBA74) : Color.WHITE);
                g2.fill(new Ellipse2D.Double(x, 6, d, d));
                g2.setColor(finished ? INK : new Color(0xA9A3C6));
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(new Ellipse2D.Double(x, 6, d, d));
                String letter = last.minusDays(6 - i).getDayOfWeek().getDisplayName(TextStyle.NARROW, locale);
                g2.setFont(Theme.Fonts.comicFont(17f, letter));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(letter, (float) (x + (d - fm.stringWidth(letter)) / 2),
                        (float) (6 + d / 2 + (fm.getAscent() - fm.getDescent()) / 2.0));
            }
            g2.dispose();
        }
    }
}
