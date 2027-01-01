package view;

import model.PlayerAccounts;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The online leaderboard of the Achievements page, one click on the arrow beside the title of the local leaderboard:
 * the players with a profile on the Panther server under a blue and purple ribbon, with level, experience points,
 * wins and win rate, for Everybody or My friends, and for the time picked in the date list beside them: This week,
 * This month, This year or All time. The row of the player who is logged in says YOU. Long lists are turned in
 * pages.
 */
final class OnlineBoardCard extends JPanel {

    /**
     * Gets the online leaderboard from the Panther server.
     */
    public interface Source {

        /**
         * Asks the server for a leaderboard.
         *
         * @param board  which players to list
         * @param period the time that counts
         * @param additional {@code false} to count only the classic games
         * @param then   run on the screen thread with the rows, or with {@code null} and why there are none
         */
        void load(PlayerAccounts.Board board, PlayerAccounts.Period period, boolean additional,
                  BiConsumer<List<PlayerAccounts.Standing>, String> then);

        /**
         * @return the name of the logged-in player, or {@code null} for a guest
         */
        String playerName();
    }

    /** How many players one page shows. */
    static final int ROWS_A_PAGE = 5;

    private static final Color INK = PlayerParts.INK;

    private final Source source;
    private final Map<PlayerAccounts.Board, ReportParts.Pill> pills = new EnumMap<>(PlayerAccounts.Board.class);
    private final JPanel rows = new JPanel();
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JLabel note = new JLabel(" ", SwingConstants.CENTER);
    private PlayerAccounts.Board board = PlayerAccounts.Board.EVERYBODY;
    private PlayerAccounts.Period period = PlayerAccounts.Period.ALL;
    private final DateKey date = new DateKey();
    /** Counts the additional game modes too; off, only the classic games count. */
    private final Keys.Toggle includeAdditional = new Keys.Toggle(Assets.Texts.get("history.includeAdditional"));
    private List<PlayerAccounts.Standing> standings = List.of();
    /** Counts the questions to the server, so an old answer never replaces a newer one. */
    private int asked;

    /**
     * @param source gets the leaderboard from the server
     * @param head   the title with its arrows and dots
     */
    OnlineBoardCard(Source source, JComponent head) {
        super(new BorderLayout(0, 10));
        this.source = source;
        setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.setOpaque(false);
        top.add(head, BorderLayout.NORTH);
        JPanel choices = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        choices.setOpaque(false);
        for (PlayerAccounts.Board each : PlayerAccounts.Board.values()) {
            ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.get("leaderboard.online." + each.name()),
                    new Color(0xA5F3FC));
            pill.setName("board " + each.name());
            pill.addActionListener(e -> choose(each));
            pills.put(each, pill);
            choices.add(pill);
        }
        choices.add(Box.createHorizontalStrut(10));
        choices.add(date);
        // The same switch as on the local leaderboard and in the game history. It starts on, so the list opens
        // with the levels and the points the players really have.
        includeAdditional.setName("boardAdditional");
        includeAdditional.setSelected(true);
        includeAdditional.addActionListener(e -> choose(board));
        JPanel under = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
        under.setOpaque(false);
        under.add(includeAdditional);
        JPanel both = new JPanel(new BorderLayout());
        both.setOpaque(false);
        both.add(choices, BorderLayout.NORTH);
        both.add(under, BorderLayout.SOUTH);
        top.add(both, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(rows, BorderLayout.NORTH);
        add(holder, BorderLayout.CENTER);
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        foot.setOpaque(false);
        note.setFont(Theme.Fonts.baseFont(13, true));
        note.setForeground(Theme.textMuted());
        foot.add(note);
        foot.add(pager);
        add(foot, BorderLayout.SOUTH);
        pager.setOnTurn(this::fillRows);
        pills.forEach((each, pill) -> pill.setChosen(each == board));
    }

    /**
     * Asks the server for the chosen leaderboard and shows it.
     *
     * @param chosen which players to list
     */
    void choose(PlayerAccounts.Board chosen) {
        board = chosen;
        pills.forEach((each, pill) -> pill.setChosen(each == board));
        if (chosen == PlayerAccounts.Board.FRIENDS && source.playerName() == null) {
            show(List.of(), Assets.Texts.get("leaderboard.online.logIn"));
            return;
        }
        note.setText(Assets.Texts.get("leaderboard.online.loading"));
        int mine = ++asked;
        source.load(chosen, period, includeAdditional.isSelected(), (found, problem) -> {
            if (mine == asked) {
                show(found == null ? List.of() : found, found == null ? problem : found.isEmpty()
                        ? Assets.Texts.get("leaderboard.online.empty") : " ");
            }
        });
    }

    /**
     * Picks the time the leaderboard counts, asks the server again and shows it.
     *
     * @param chosen the time
     */
    void choose(PlayerAccounts.Period chosen) {
        period = chosen;
        date.setText(Assets.Texts.get("leaderboard.period." + chosen.name()));
        choose(board);
    }

    /**
     * @return the time that is picked in the date list
     */
    PlayerAccounts.Period period() {
        return period;
    }

    private void show(List<PlayerAccounts.Standing> found, String words) {
        standings = List.copyOf(found);
        note.setText(words);
        // A new list starts on its first page.
        pager.toFirst();
        pager.setPages((standings.size() + ROWS_A_PAGE - 1) / ROWS_A_PAGE);
        fillRows();
    }

    private void fillRows() {
        rows.removeAll();
        if (!standings.isEmpty()) {
            rows.add(new Header());
            rows.add(Box.createVerticalStrut(8));
            int from = pager.page() * ROWS_A_PAGE;
            for (int i = from; i < Math.min(standings.size(), from + ROWS_A_PAGE); i++) {
                PlayerAccounts.Standing standing = standings.get(i);
                rows.add(new Row(i + 1, standing, standing.name().equalsIgnoreCase(source.playerName())));
                rows.add(Box.createVerticalStrut(8));
            }
        }
        rows.applyComponentOrientation(Assets.Texts.orientation());
        rows.revalidate();
        rows.repaint();
    }

    /**
     * @return the names on the page, from the top
     */
    List<String> shownNames() {
        List<String> names = new ArrayList<>();
        for (Component row : rows.getComponents()) {
            if (row instanceof Row shown) {
                names.add(shown.standing.name() + (shown.you ? " (you)" : ""));
            }
        }
        return names;
    }

    /**
     * @return the words under the rows: empty, loading, or why there are no rows
     */
    String noteText() {
        return note.getText();
    }

    /**
     * @return the board that is chosen
     */
    PlayerAccounts.Board board() {
        return board;
    }

    /**
     * The date key: a white pill with the picked time and an arrow. Its list opens under it: This week, This month,
     * This year, All time.
     */
    private final class DateKey extends JButton {

        private final JPopupMenu list = new JPopupMenu();
        private final Map<PlayerAccounts.Period, ReportParts.Pill> choices = new EnumMap<>(
                PlayerAccounts.Period.class);

        DateKey() {
            super(Assets.Texts.get("leaderboard.period." + PlayerAccounts.Period.ALL.name()));
            setName("boardDate");
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(13f, true));
            setForeground(INK);
            setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 32));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("leaderboard.period.tip"));
            // The room for the arrow is at the end the arrow is drawn at: on the left in Hebrew and Arabic.
            addPropertyChangeListener("componentOrientation", e -> setBorder(getComponentOrientation().isLeftToRight()
                    ? BorderFactory.createEmptyBorder(6, 16, 6, 32) : BorderFactory.createEmptyBorder(6, 32, 6, 16)));
            JPanel panel = new JPanel();
            panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
            panel.setBackground(Color.WHITE);
            panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(INK, 2, true),
                    BorderFactory.createEmptyBorder(8, 10, 10, 10)));
            JLabel caption = PlayerParts.label(Assets.Texts.get("leaderboard.period.tip").toUpperCase(Locale.ROOT),
                    10f, true, PlayerParts.PURPLE);
            caption.setAlignmentX(Component.LEFT_ALIGNMENT);
            panel.add(caption);
            for (PlayerAccounts.Period each : PlayerAccounts.Period.values()) {
                ReportParts.Pill pill = new ReportParts.Pill(Assets.Texts.get("leaderboard.period." + each.name()),
                        new Color(0xA5F3FC));
                pill.setName("boardPeriod " + each.name());
                pill.setAlignmentX(Component.LEFT_ALIGNMENT);
                pill.addActionListener(e -> {
                    list.setVisible(false);
                    choose(each);
                });
                choices.put(each, pill);
                panel.add(Box.createVerticalStrut(4));
                panel.add(pill);
            }
            list.setBorder(BorderFactory.createEmptyBorder());
            list.add(panel);
            addActionListener(e -> {
                choices.forEach((each, pill) -> pill.setChosen(each == period));
                list.show(this, 0, getHeight() + 2);
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double h = getHeight() - 3;
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, h, h);
            g2.setColor(Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            // The arrow at the end of the key.
            boolean ltr = getComponentOrientation().isLeftToRight();
            double ax = ltr ? getWidth() - 22 : 12;
            double cy = getHeight() / 2.0;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(ax, cy - 2.5);
            arrow.lineTo(ax + 4.5, cy + 2.5);
            arrow.lineTo(ax + 9, cy - 2.5);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(arrow);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * A round key with an arrow beside the title of a leaderboard; it turns to the other leaderboard.
     */
    static final class ArrowKey extends JButton {

        private final boolean ahead;
        private final Color color;

        /**
         * @param ahead {@code true} for the arrow after the title, {@code false} for the one before it
         * @param color the color of the key while it can be pressed
         */
        ArrowKey(boolean ahead, Color color) {
            this.ahead = ahead;
            this.color = color;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get(ahead ? "leaderboard.toOnline" : "leaderboard.toLocal");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(34, 36);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isEnabled();
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(3, 5, 27, 27));
            g2.setColor(on ? color : new Color(0xECEAF4));
            g2.fill(new Ellipse2D.Double(3, 3, 27, 27));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Double(3, 3, 27, 27));
            boolean right = ahead == getComponentOrientation().isLeftToRight();
            g2.setColor(on ? INK : new Color(0xA9A3C6));
            g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(16.5 + (right ? -2.5 : 2.5), 11);
            arrow.lineTo(16.5 + (right ? 3 : -3), 16.5);
            arrow.lineTo(16.5 + (right ? -2.5 : 2.5), 22);
            g2.draw(arrow);
            g2.dispose();
        }
    }

    /**
     * The two dots under the title: which of the two leaderboards is shown.
     */
    static final class Dots extends JComponent {

        private final boolean second;
        private final Color color;

        /**
         * @param second {@code true} if the second leaderboard (the online one) is shown
         * @param color  the color of the filled dot
         */
        Dots(boolean second, Color color) {
            this.second = second;
            this.color = color;
            setPreferredSize(new Dimension(40, 10));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            for (int i = 0; i < 2; i++) {
                boolean filled = (i == 1) == (second == ltr);
                double x = getWidth() / 2.0 - 11 + i * 14;
                g2.setColor(filled ? color : Color.WHITE);
                g2.fill(new Ellipse2D.Double(x, 1, 8, 8));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.4f));
                g2.draw(new Ellipse2D.Double(x, 1, 8, 8));
            }
            g2.dispose();
        }
    }

    /** Where the parts of a row are, as shares of its width from the reading side. */
    private static final double NAME_AT = 0.19;
    private static final double LEVEL_AT = 0.50;
    private static final double XP_AT = 0.62;
    private static final double WINS_AT = 0.74;
    private static final double RATE_AT = 0.80;

    /**
     * The names of the columns on a soft band.
     */
    private static final class Header extends JComponent {

        Header() {
            setPreferredSize(new Dimension(500, 34));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setColor(Keys.dark() ? new Color(0x2C2A48) : new Color(0xF6F4FB));
            g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 12, 12));
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            String[] names = {"leaderboard.col.player", "leaderboard.col.level", "leaderboard.col.xp",
                    "leaderboard.col.wins", "leaderboard.col.rate"};
            double[] at = {NAME_AT, LEVEL_AT, XP_AT, WINS_AT, RATE_AT};
            for (int i = 0; i < names.length; i++) {
                String text = Assets.Texts.get(names[i]).toUpperCase(Locale.ROOT);
                int drawn = g2.getFontMetrics().stringWidth(text);
                double x = at[i] * getWidth() - (i >= 1 && i <= 3 ? drawn / 2.0 : 0);
                g2.drawString(text, (float) (ltr ? x : getWidth() - x - drawn), 22f);
            }
            g2.dispose();
        }
    }

    /**
     * One player of the online leaderboard: the place on a medal, the panther in the player's color, the name (with
     * YOU for the logged-in player), the level, the experience points, the wins and the win rate.
     */
    private static final class Row extends JLabel {

        private static final Color[][] MEDALS = {
                {new Color(0xFFD23F), new Color(0xB7791F)}, {new Color(0xD9DEE9), new Color(0x6B7280)},
                {new Color(0xF4A261), new Color(0x9A4A12)}, {Color.WHITE, new Color(0x9CA3AF)}};
        private static final Color PURPLE = new Color(0x7C3AED);
        private final int rank;
        private final PlayerAccounts.Standing standing;
        private final boolean you;

        Row(int rank, PlayerAccounts.Standing standing, boolean you) {
            this.rank = rank;
            this.standing = standing;
            this.you = you;
            setPreferredSize(new Dimension(500, 56));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            getAccessibleContext().setAccessibleName(Assets.Texts.get("leaderboard.online.row", rank,
                    standing.name(), standing.level(), standing.xp(), standing.wins()));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            boolean dark = Keys.dark();
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 16, 16);
            g2.setColor(you ? (dark ? new Color(0x2E2A5A) : new Color(0xF1EEFF)) : dark ? new Color(0x2C2A48)
                    : Color.WHITE);
            g2.fill(box);
            g2.setColor(you ? PURPLE : dark ? new Color(0x3D3A60) : new Color(0xEFEDF5));
            g2.setStroke(new BasicStroke(you ? 3f : 2f));
            g2.draw(box);
            double cy = h / 2.0;
            Color text = Theme.text();
            Color[] medal = MEDALS[Math.min(rank, 4) - 1];
            double badge = 32;
            double bx = ltr ? 18 + badge / 2 : w - 18 - badge / 2;
            Ellipse2D circle = new Ellipse2D.Double(bx - badge / 2, cy - badge / 2, badge, badge);
            g2.setColor(medal[0]);
            g2.fill(circle);
            g2.setColor(medal[1]);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(circle);
            String number = String.valueOf(rank);
            g2.setFont(Theme.Fonts.comicFont(18f, number));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(INK);
            g2.drawString(number, (float) (bx - fm.stringWidth(number) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            double px = ltr ? NAME_AT * w - 26 : w - NAME_AT * w + 26;
            Theme.Panther.paintAvatar(g2, px, cy, 36, new Color(standing.color()), 0);
            double nameX = NAME_AT * w + 4;
            double nameRoom = (LEVEL_AT - NAME_AT) * w - 70;
            g2.setFont(Theme.Fonts.baseFont(17, true));
            g2.setColor(text);
            fm = g2.getFontMetrics();
            String name = standing.name();
            double nameDrawn = Math.min(nameRoom, fm.stringWidth(name));
            float baseline = (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0);
            ReportParts.text(g2, name, ltr ? nameX : w - nameX - nameRoom, baseline, nameRoom, ltr);
            if (you) {
                String tag = Assets.Texts.get("leaderboard.online.you").toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.baseFont(10.5f, true));
                FontMetrics tm = g2.getFontMetrics();
                double tw = tm.stringWidth(tag) + 16;
                double tx = ltr ? nameX + nameDrawn + 8 : w - nameX - nameDrawn - 8 - tw;
                g2.setPaint(new GradientPaint((float) tx, 0, new Color(0x22D3EE), (float) (tx + tw), 0, PURPLE));
                g2.fill(new RoundRectangle2D.Double(tx, cy - 9, tw, 18, 18, 18));
                g2.setColor(Color.WHITE);
                g2.drawString(tag, (float) (tx + 8), (float) (cy + (tm.getAscent() - tm.getDescent()) / 2.0));
            }
            center(g2, String.valueOf(standing.level()), Theme.Fonts.comicFont(22f, "0"),
                    dark ? new Color(0xC4B5FD) : PURPLE, ltr ? LEVEL_AT * w : w - LEVEL_AT * w, cy);
            center(g2, String.format(Locale.ROOT, "%,d", standing.xp()), Theme.Fonts.baseFont(15, false),
                    Theme.textMuted(), ltr ? XP_AT * w : w - XP_AT * w, cy);
            center(g2, String.valueOf(standing.wins()), Theme.Fonts.comicFont(24f, "0"), text,
                    ltr ? WINS_AT * w : w - WINS_AT * w, cy);
            int rate = standing.games() == 0 ? 0 : (int) Math.round(100.0 * standing.wins() / standing.games());
            String percent = rate + "%";
            g2.setFont(Theme.Fonts.baseFont(13.5f, true));
            fm = g2.getFontMetrics();
            double barW = w * (0.97 - RATE_AT) - fm.stringWidth("100%") - 10;
            double barX = ltr ? RATE_AT * w : w - RATE_AT * w - barW;
            g2.setColor(dark ? new Color(0x3D3A60) : new Color(0xF1EEF8));
            g2.fill(new RoundRectangle2D.Double(barX, cy - 5, barW, 10, 10, 10));
            if (rate > 0) {
                double filled = barW * rate / 100.0;
                g2.setPaint(new GradientPaint((float) barX, 0, new Color(0x22D3EE), (float) (barX + barW), 0,
                        PURPLE));
                g2.fill(new RoundRectangle2D.Double(ltr ? barX : barX + barW - filled, cy - 5, filled, 10, 10, 10));
            }
            g2.setColor(text);
            g2.drawString(percent, (float) (ltr ? barX + barW + 8 : barX - 8 - fm.stringWidth(percent)),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }

        private static void center(Graphics2D g2, String words, Font font, Color color, double x, double cy) {
            g2.setFont(font);
            g2.setColor(color);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(words, (float) (x - fm.stringWidth(words) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
    }
}
