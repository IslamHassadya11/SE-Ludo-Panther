package view;

import model.Achievements;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The achievements and the leaderboard on one page (F24), the first screen of My progress: under the first line with
 * Back, the ribbon and the tabs stands one card. Its header holds the picture of the panther with the cup, the name
 * of the page and one line; under the stripe line are the achievements on the reading side and the leaderboard
 * beside them, each on a clean white card with a thin orange or pink edge (dark in the dark look).
 * <ul>
 *     <li>An unlocked achievement shows one of our round panther pictures and the day it was unlocked; a locked one
 *         is grey with a lock.</li>
 *     <li>The top 3 of the leaderboard get gold, silver and bronze medals; every player is on a card with the wins,
 *         the games and the win rate as a bar.</li>
 *     <li>Achievements stay with the player: the page shows those of the player chosen in the leaderboard, the first
 *         one at the start, with the name on our name sticker under the title and the row marked in pink.</li>
 * </ul>
 * The page only shows what the controller gives it.
 */
public final class AchievementsPage extends Widgets.Background {

    /** The ink of the lines and letters. */
    private static final Color INK = Theme.Brand.INK;
    /** The green of the green panther. */
    private static final Color GREEN = new Color(0x22C55E);
    /** The pictures and colors of the achievements, in the order of {@link Achievements.Achievement}. */
    private static final Color[] ACCENTS = {new Color(0xE11D48), new Color(0x8B5CF6), new Color(0x16A34A),
            new Color(0xEC4899), new Color(0xE0A100), new Color(0x7B3FE4)};
    static final Color[] PANTHERS = {Theme.Brand.RED, Theme.Brand.BLUE, GREEN,
            Theme.Brand.PINK, Theme.Brand.GOLD, Theme.Brand.PURPLE};
    /**
     * @param index the place of an achievement in {@link Achievements.Achievement}
     * @return its color
     */
    static Color accent(int index) {
        return ACCENTS[index];
    }

    /** The panther pictures of the leaderboard rows, one after another. */
    private static final Color[] ROW_PANTHERS = {GREEN, Theme.Brand.PURPLE, Theme.Brand.BLUE,
            Theme.Brand.GOLD, Theme.Brand.RED, Theme.Brand.PINK};

    /** The leaderboard of the classic games only. */
    private final List<Achievements.Standing> classicStandings;
    /** The leaderboard of every game, with the additional game modes. */
    private final List<Achievements.Standing> allStandings;
    /** The leaderboard shown now: the classic games, or every game while the switch is on. */
    private List<Achievements.Standing> standings;
    private final Map<String, Map<Achievements.Achievement, LocalDate>> unlocked;
    /** Includes the games of the additional game modes in the leaderboard, as on the Game History screen. */
    private final Keys.Toggle includeAdditional = new Keys.Toggle(Assets.Texts.get("history.includeAdditional"));
    /** The rows of the leaderboard, filled again when the switch changes. */
    private final JPanel rows = new JPanel();
    /** The player whose achievements are shown, or {@code null}. */
    private String chosen;
    private final JPanel cards = new JPanel(new GridLayout(3, 2, 14, 12));
    private final JLabel whose = new JLabel(" ", SwingConstants.CENTER);
    /** Under the title: the name of the chosen player on our name sticker, as under Settings. */
    private final JPanel whoseHolder = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
    /** The rows of the leaderboard; the chosen player's row is marked in pink. */
    private final List<Row> rowList = new java.util.ArrayList<>();
    /** The pictures of the panthers of the leaderboard rows, in the order of {@link #ROW_PANTHERS}. */
    private static final String[] ROW_PICTURES = {"avatar_green", "avatar_purple", "avatar_blue", "avatar_gold",
            "avatar_red", "avatar_pink"};

    /** Gets the online leaderboard from the Panther server, or {@code null} for a page with the local one only. */
    private final OnlineBoardCard.Source online;
    /** The online leaderboard, once it was opened. */
    private OnlineBoardCard onlineCard;
    /** Holds the local and the online leaderboard; one of them is shown. */
    private final JPanel boards = new JPanel(new CardLayout());

    /**
     * @param classic  the leaderboard of the classic games, best first
     * @param all      the leaderboard of every game, with the additional game modes, best first
     * @param unlocked the achievements of every player of the leaderboard and the day each was unlocked
     * @param online   gets the online leaderboard from the Panther server, or {@code null} for none
     * @param onBack   what Back does
     */
    AchievementsPage(List<Achievements.Standing> classic, List<Achievements.Standing> all,
                     Map<String, Map<Achievements.Achievement, LocalDate>> unlocked,
                     OnlineBoardCard.Source online, Runnable onBack) {
        super(new BorderLayout(0, 0));
        this.online = online;
        this.classicStandings = classic;
        this.allStandings = all;
        this.standings = classic;
        this.unlocked = unlocked;
        setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 26, 20, 26));
        Widgets.Button back = Widgets.PageLayout.backButton();
        back.addActionListener(e -> onBack.run());
        add(ScreenTabs.topLine(back, ScreenTabs.Tab.ACHIEVEMENTS), BorderLayout.NORTH);

        // One card, with the tabs standing on its edge: the header on top, the two cards under its line.
        JPanel card = new AdminHomePanel.PageCard();
        JPanel heading = ScreenTabs.heading(ScreenTabs.picture("images/panthers/achievements_cup.png", 94, false),
                Assets.Texts.get("achievements.hub"), Assets.Texts.get("achievements.hubLine"));
        heading.setBorder(BorderFactory.createEmptyBorder(8, 10, 16, 8));
        card.add(heading, BorderLayout.NORTH);
        JPanel both = new JPanel(new GridLayout(1, 2, 26, 0));
        both.setOpaque(false);
        both.add(achievementsCard());
        both.add(leaderboardCard());
        JPanel inside = new JPanel(new BorderLayout());
        inside.setOpaque(false);
        inside.setBorder(BorderFactory.createEmptyBorder(22, 8, 4, 8));
        // In a window smaller than the two cards need, only the cards are drawn smaller, so they are never cut and
        // the first line keeps the place it has on the other screens.
        inside.add(new FitPane(both), BorderLayout.CENTER);
        card.add(inside, BorderLayout.CENTER);
        add(card, BorderLayout.CENTER);

        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                onBack.run();
            }
        });
        choose(standings.isEmpty() ? null : standings.get(0).name());
        Assets.Texts.applyOrientation(this);
    }

    /**
     * Gets the online leaderboard from the Panther server for the page.
     */
    public interface OnlineBoards {

        /**
         * Asks the server for a leaderboard.
         *
         * @param board  which players to list
         * @param period the time that counts
         * @param additional {@code false} to count only the classic games
         * @param then   run on the screen thread with the rows, or with {@code null} and why there are none
         */
        void load(model.PlayerAccounts.Board board, model.PlayerAccounts.Period period, boolean additional,
                  java.util.function.BiConsumer<List<model.PlayerAccounts.Standing>, String> then);
    }

    /**
     * Builds the page with the arrows that lead to the online leaderboard.
     *
     * @param classic  the leaderboard of the classic games, best first
     * @param all      the leaderboard of every game, with the additional game modes, best first
     * @param unlocked the achievements of every player of the leaderboard and the day each was unlocked
     * @param names    asks the Panther server for the online leaderboard
     * @param player   the name of the logged-in player, or {@code null} for a guest
     * @param onBack   what Back does
     * @return the page
     */
    static AchievementsPage of(List<Achievements.Standing> classic, List<Achievements.Standing> all,
                               Map<String, Map<Achievements.Achievement, LocalDate>> unlocked,
                               OnlineBoards names, String player, Runnable onBack) {
        OnlineBoardCard.Source source = new OnlineBoardCard.Source() {
            @Override
            public void load(model.PlayerAccounts.Board board, model.PlayerAccounts.Period period,
                             boolean additional,
                             java.util.function.BiConsumer<List<model.PlayerAccounts.Standing>, String> then) {
                names.load(board, period, additional, then);
            }

            @Override
            public String playerName() {
                return player;
            }
        };
        return new AchievementsPage(classic, all, unlocked, source, onBack);
    }

    /**
     * Turns to the online leaderboard, or back to the local one.
     *
     * @param toOnline {@code true} for the online leaderboard
     */
    void showBoard(boolean toOnline) {
        if (online == null) {
            return;
        }
        if (toOnline && onlineCard == null) {
            onlineCard = new OnlineBoardCard(online, boardHead(Assets.Texts.get("leaderboard.titleOnline"),
                    new Color(0x22D3EE), new Color(0x7C3AED), true));
            boards.add(onlineCard, "online");
            onlineCard.applyComponentOrientation(Assets.Texts.orientation());
        }
        ((CardLayout) boards.getLayout()).show(boards, toOnline ? "online" : "local");
        if (toOnline) {
            onlineCard.choose(onlineCard.board());
        }
    }

    /**
     * @return the online leaderboard, or {@code null} while it was never opened
     */
    OnlineBoardCard onlineBoard() {
        return onlineCard;
    }

    /**
     * The title of a leaderboard on its ribbon. With an online leaderboard there is an arrow on each side of it and
     * two dots under it: the arrow after the local title leads to the online leaderboard, the one before the online
     * title leads back.
     */
    private JComponent boardHead(String title, Color from, Color to, boolean second) {
        Ribbon ribbon = new Ribbon(title.toUpperCase(Locale.ROOT), from, to);
        if (online == null) {
            return ribbon;
        }
        OnlineBoardCard.ArrowKey before = new OnlineBoardCard.ArrowKey(false, new Color(0x60A5FA));
        OnlineBoardCard.ArrowKey after = new OnlineBoardCard.ArrowKey(true, new Color(0xF9A8D4));
        before.setName(second ? "boardToLocal" : "boardBeforeLocal");
        after.setName(second ? "boardAfterOnline" : "boardToOnline");
        before.setEnabled(second);
        after.setEnabled(!second);
        before.addActionListener(e -> showBoard(false));
        after.addActionListener(e -> showBoard(true));
        // The arrows stand right beside the ribbon, one on each side.
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 2, 0));
        row.setOpaque(false);
        row.add(before);
        row.add(ribbon);
        row.add(after);
        JPanel head = new JPanel(new BorderLayout(0, 4));
        head.setOpaque(false);
        head.add(row, BorderLayout.NORTH);
        JPanel dots = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        dots.setOpaque(false);
        dots.add(new OnlineBoardCard.Dots(second, second ? new Color(0x7C3AED) : new Color(0xDB2777)));
        head.add(dots, BorderLayout.SOUTH);
        return head;
    }

    /**
     * Shows the achievements of a player.
     *
     * @param name the player, or {@code null} when nobody has finished a game yet
     */

    private void choose(String name) {
        chosen = name;
        whose.setText(name == null ? Assets.Texts.get("achievements.empty") : Assets.Texts.directional(name));
        whoseHolder.removeAll();
        if (name == null) {
            whoseHolder.add(whose);
        } else {
            int rank = 0;
            for (int i = 0; i < standings.size(); i++) {
                if (standings.get(i).name().equals(name)) {
                    rank = i;
                }
            }
            whoseHolder.add(new SettingsPanel.NameSticker(name, ROW_PANTHERS[rank % ROW_PANTHERS.length],
                    ROW_PICTURES[rank % ROW_PICTURES.length], 0));
        }
        for (Row row : rowList) {
            row.setChosen(row.standing.name().equals(name));
        }
        whoseHolder.revalidate();
        Map<Achievements.Achievement, LocalDate> mine = name == null ? Map.of() : unlocked.getOrDefault(name, Map.of());
        cards.removeAll();
        for (Achievements.Achievement achievement : Achievements.Achievement.values()) {
            AchievementCard card = new AchievementCard(achievement, mine.get(achievement));
            cards.add(card);
        }
        cards.applyComponentOrientation(Assets.Texts.orientation());
        cards.revalidate();
        cards.repaint();
        repaint();
    }

    // ------------------------------------------------------------------ the two cards

    /**
     * @return the soft orange card of the achievements
     */
    private JComponent achievementsCard() {
        JPanel card = new CleanCard(Keys.dark() ? new Color(0x9A5A2E) : new Color(0xFFE2C4));
        card.setLayout(new BorderLayout(0, 14));
        JPanel head = new JPanel(new BorderLayout(0, 12));
        head.setOpaque(false);
        head.add(new Ribbon(Assets.Texts.get("achievements.title").toUpperCase(Locale.ROOT), new Color(0xEA580C),
                new Color(0xFBBF24)), BorderLayout.NORTH);
        whose.setFont(Theme.Fonts.baseFont(14, true));
        whose.setForeground(Theme.textMuted());
        whoseHolder.setOpaque(false);
        head.add(whoseHolder, BorderLayout.SOUTH);
        card.add(head, BorderLayout.NORTH);
        cards.setOpaque(false);
        card.add(cards, BorderLayout.CENTER);
        return card;
    }

    /**
     * @return the warm card of the leaderboard
     */
    private JComponent leaderboardCard() {
        JPanel frame = new CleanCard(Keys.dark() ? new Color(0x7A3566) : new Color(0xFFD3EA));
        frame.setLayout(new BorderLayout());
        boards.setOpaque(false);
        frame.add(boards, BorderLayout.CENTER);
        JPanel card = new JPanel(new BorderLayout(0, 12));
        card.setOpaque(false);
        boards.add(card, "local");
        JPanel head = new JPanel(new BorderLayout(0, 10));
        head.setOpaque(false);
        // "Local": the leaderboard counts the games saved on this computer, online games played here included.
        head.add(boardHead(Assets.Texts.get("leaderboard.titleLocal"), new Color(0xFF4FB8), new Color(0xDB2777),
                false), BorderLayout.NORTH);
        // The switch of the additional game modes, as on the Game History screen.
        JPanel switchRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        switchRow.setOpaque(false);
        includeAdditional.setToolTipText(Assets.Texts.get("history.includeAdditionalTip"));
        includeAdditional.addActionListener(e -> {
            standings = includeAdditional.isSelected() ? allStandings : classicStandings;
            fillRows();
            boolean stillThere = standings.stream().anyMatch(s -> s.name().equals(chosen));
            choose(stillThere ? chosen : standings.isEmpty() ? null : standings.get(0).name());
        });
        switchRow.add(includeAdditional);
        head.add(switchRow, BorderLayout.SOUTH);
        card.add(head, BorderLayout.NORTH);
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        fillRows();
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(rows, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        Decor.RibbonScrollBar.on(scroll);
        scroll.setPreferredSize(new Dimension(560, 5 * 78 + 40));
        card.add(scroll, BorderLayout.CENTER);
        return frame;
    }

    /**
     * Fills the rows of the leaderboard with the players of the leaderboard shown now.
     */
    private void fillRows() {
        rows.removeAll();
        rowList.clear();
        if (standings.isEmpty()) {
            Widgets.Paragraph none = new Widgets.Paragraph(Assets.Texts.get("leaderboard.empty"),
                    Theme.Fonts.baseFont(15, false), new Color(0x5B4A5E), 360);
            none.setCentered(true);
            none.setAlignmentX(Component.CENTER_ALIGNMENT);
            rows.add(Box.createVerticalStrut(30));
            rows.add(none);
        } else {
            rows.add(new HeaderRow());
            rows.add(Box.createVerticalStrut(12));
            for (int i = 0; i < standings.size(); i++) {
                Achievements.Standing standing = standings.get(i);
                Row row = new Row(i + 1, standing);
                rowList.add(row);
                row.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        choose(standing.name());
                    }
                });
                rows.add(row);
                rows.add(Box.createVerticalStrut(12));
            }
            JLabel hint = new JLabel(Assets.Texts.get("leaderboard.hint"), SwingConstants.CENTER);
            hint.setFont(Theme.Fonts.baseFont(14, false));
            hint.setForeground(Theme.textMuted());
            hint.setAlignmentX(Component.LEFT_ALIGNMENT);
            JPanel hintRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 6));
            hintRow.setOpaque(false);
            hintRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            hintRow.add(hint);
            rows.add(hintRow);
        }
        rows.applyComponentOrientation(Assets.Texts.orientation());
        rows.revalidate();
        rows.repaint();
    }

    // ------------------------------------------------------------------ parts

    /**
     * A clean white card (dark in the dark look) with a thin soft edge in one color and a soft shadow.
     */
    static final class CleanCard extends JPanel {

        private final Color edge;

        CleanCard(Color edge) {
            this.edge = edge;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(14, 20, 20, 20));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(new Color(60, 40, 120, Keys.dark() ? 0 : 18));
            g2.fill(new RoundRectangle2D.Double(2, 6, w - 4, h - 7, 26, 26));
            RoundRectangle2D face = new RoundRectangle2D.Double(1, 1, w - 3, h - 7, 24, 24);
            g2.setColor(Keys.dark() ? new Color(0x24223C) : Color.WHITE);
            g2.fill(face);
            g2.setColor(edge);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * A title on a ribbon with cut ends, in white comic letters with an ink outline.
     */
    static final class Ribbon extends JComponent {

        private final String text;
        private final Color from;
        private final Color to;

        Ribbon(String text, Color from, Color to) {
            this.text = text;
            this.from = from;
            this.to = to;
            getAccessibleContext();
        }

        /**
         * Gives the drawn title a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }

                    @Override
                    public String getAccessibleName() {
                        return text;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(300, 54);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font font = Theme.Fonts.comicFont(30f, text);
            FontMetrics fm = g2.getFontMetrics(font);
            // A title that is longer than the ribbon, as in Russian, gets smaller letters until it fits.
            while (font.getSize2D() > 14f && fm.stringWidth(text) + 60 > getWidth() - 4) {
                font = font.deriveFont(font.getSize2D() - 1f);
                fm = g2.getFontMetrics(font);
            }
            double width = Math.min(getWidth() - 4, fm.stringWidth(text) + 90);
            double left = (getWidth() - width) / 2;
            double top = 4;
            double h = getHeight() - 10;
            double cut = 12;
            Path2D band = new Path2D.Double();
            band.moveTo(left, top);
            band.lineTo(left + width, top);
            band.lineTo(left + width - cut, top + h / 2);
            band.lineTo(left + width, top + h);
            band.lineTo(left, top + h);
            band.lineTo(left + cut, top + h / 2);
            band.closePath();
            g2.setColor(INK);
            g2.fill(java.awt.geom.AffineTransform.getTranslateInstance(2, 3).createTransformedShape(band));
            g2.setPaint(new GradientPaint((float) left, 0, from, (float) (left + width), 0, to));
            g2.fill(band);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(band);
            double baseline = top + (h + fm.getAscent() - fm.getDescent()) / 2.0;
            Theme.Comic.outlinedText(g2, text, font, getWidth() / 2.0, baseline, Color.WHITE, 3.4f);
            g2.dispose();
        }
    }

    /**
     * One achievement: unlocked with its panther, its color and the day; locked in grey with a lock.
     */
    static final class AchievementCard extends JComponent {

        private final Achievements.Achievement achievement;
        private final LocalDate day;

        AchievementCard(Achievements.Achievement achievement, LocalDate day) {
            this.achievement = achievement;
            this.day = day;
            setPreferredSize(new Dimension(330, 108));
            getAccessibleContext();
        }

        /**
         * Gives the drawn card a name that screen readers can read: the achievement, what it asks and whether it is
         * unlocked.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }

                    @Override
                    public String getAccessibleName() {
                        return name() + ". " + Assets.Texts.get("achievement." + achievement.name() + ".text")
                                + ". " + state();
                    }
                };
            }
            return accessibleContext;
        }

        /**
         * @return the name of the achievement
         */
        private String name() {
            return Assets.Texts.get("achievement." + achievement.name());
        }

        /**
         * @return "Unlocked 12/12" or "Locked"
         */
        private String state() {
            return day == null ? Assets.Texts.get("achievements.locked")
                    : Assets.Texts.get("achievements.unlocked", day.format(DateTimeFormatter.ofPattern("d/M")));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            boolean open = day != null;
            boolean dark = Keys.dark();
            Color accent = ACCENTS[achievement.ordinal()];
            Color shown = dark ? Theme.mix(accent, Color.WHITE, 0.7) : accent;
            int w = getWidth();
            int h = getHeight();
            double r = 14;
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, r, r);
            if (open) {
                // A clean tile with a line in the achievement's color along the reading side.
                g2.setColor(dark ? new Color(0x2C2A48) : new Color(0xFBFCFF));
                g2.fill(box);
                Shape before = g2.getClip();
                g2.clip(box);
                g2.setColor(shown);
                g2.fill(new java.awt.geom.Rectangle2D.Double(ltr ? 0 : w - 6, 0, 6, h));
                g2.setClip(before);
                g2.setColor(dark ? new Color(0x3D3A60) : new Color(0xEEF0F7));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
            } else {
                g2.setColor(dark ? new Color(0x25233B) : new Color(0xFAFAFC));
                g2.fill(box);
                g2.setColor(dark ? new Color(0x46436A) : new Color(0xDCD8E8));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                        new float[]{7f, 5f}, 0f));
                g2.draw(box);
            }
            // The picture: a round panther, or a grey circle with a lock.
            double size = 60;
            double cx = ltr ? 20 + size / 2 : w - 20 - size / 2;
            double cy = h / 2.0;
            if (open) {
                Theme.Panther.paintAvatar(g2, cx, cy, size * 1.02, PANTHERS[achievement.ordinal()], 0);
            } else {
                g2.setColor(dark ? new Color(0x34314F) : new Color(0xEEF0F5));
                g2.fill(new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
                paintLock(g2, cx, cy, size * 0.42);
            }
            // The words.
            double textX = ltr ? cx + size / 2 + 14 : 14;
            double width = w - size - 52;
            Color grey = dark ? new Color(0x7D7A99) : new Color(0xA3A8B8);
            Font title = Theme.Fonts.comicFont(24f, name());
            line(g2, name().toUpperCase(Locale.ROOT), title, open ? shown : grey, textX, cy - 10, width, ltr);
            line(g2, Assets.Texts.get("achievement." + achievement.name() + ".text"), Theme.Fonts.baseFont(14, false),
                    open ? Theme.text() : grey, textX, cy + 10, width, ltr);
            line(g2, state(), Theme.Fonts.baseFont(12, true), open ? (dark ? new Color(0x86EFAC)
                    : new Color(0x15803D)) : grey, textX, cy + 27, width, ltr);
            g2.dispose();
        }

        /**
         * A gold padlock.
         */
        static void paintLock(Graphics2D g2, double cx, double cy, double size) {
            double bodyW = size;
            double bodyH = size * 0.78;
            double top = cy - bodyH * 0.2;
            g2.setColor(new Color(0x8A94A6));
            g2.setStroke(new BasicStroke((float) (size * 0.16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new java.awt.geom.Arc2D.Double(cx - bodyW * 0.32, top - bodyW * 0.58, bodyW * 0.64, bodyW * 0.9, 0,
                    180, java.awt.geom.Arc2D.OPEN));
            g2.draw(new java.awt.geom.Line2D.Double(cx - bodyW * 0.32, top - bodyW * 0.13, cx - bodyW * 0.32, top));
            g2.draw(new java.awt.geom.Line2D.Double(cx + bodyW * 0.32, top - bodyW * 0.13, cx + bodyW * 0.32, top));
            RoundRectangle2D body = new RoundRectangle2D.Double(cx - bodyW / 2, top, bodyW, bodyH, size * 0.2,
                    size * 0.2);
            g2.setPaint(new GradientPaint(0, (float) top, new Color(0xFFD86B), 0, (float) (top + bodyH),
                    new Color(0xF0A500)));
            g2.fill(body);
            g2.setColor(new Color(0xB7791F));
            g2.setStroke(new BasicStroke(1.2f));
            g2.draw(body);
            g2.setColor(new Color(0x7A4E0A));
            g2.fill(new Ellipse2D.Double(cx - size * 0.08, top + bodyH * 0.32, size * 0.16, size * 0.16));
        }
    }

    /**
     * Draws one line of words from the reading side, smaller if it does not fit.
     */
    private static void line(Graphics2D g2, String text, Font font, Color color, double x, double baseline,
                             double width, boolean ltr) {
        String shown = Assets.Texts.directional(text);
        Font fitted = Theme.Fonts.fit(g2, shown, font, width, 9f);
        g2.setFont(fitted);
        g2.setColor(color);
        double drawn = g2.getFontMetrics().stringWidth(shown);
        g2.drawString(shown, (float) (ltr ? x : x + width - drawn), (float) baseline);
    }

;

    /**
     * The names of the columns.
     */
    static final class HeaderRow extends JComponent {

        HeaderRow() {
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
            // A soft band with the names of the columns in small capitals.
            g2.setColor(Keys.dark() ? new Color(0x2C2A48) : new Color(0xF6F4FB));
            g2.fill(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight(), 12, 12));
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(Theme.textMuted());
            String[] names = {"leaderboard.col.player", "leaderboard.col.wins", "leaderboard.col.games",
                    "leaderboard.col.rate"};
            double[] at = {Row.NAME_AT, Row.WINS_AT, Row.GAMES_AT, Row.RATE_AT};
            for (int i = 0; i < names.length; i++) {
                String text = Assets.Texts.get(names[i]).toUpperCase(Locale.ROOT);
                int drawn = g2.getFontMetrics().stringWidth(text);
                double x = at[i] * getWidth() - (i == 1 || i == 2 ? drawn / 2.0 : 0);
                g2.drawString(text, (float) (ltr ? x : getWidth() - x - drawn), 22f);
            }
            g2.dispose();
        }
    }

    /**
     * One player of the leaderboard: the rank in a circle, a panther, the name, the wins, the games and the win rate.
     * The top 3 rows are gold, silver and bronze.
     */
    static final class Row extends JComponent {

        /** Where the parts of a row are, as shares of its width from the reading side. */
        static final double NAME_AT = 0.19;
        static final double WINS_AT = 0.60;
        static final double GAMES_AT = 0.71;
        static final double RATE_AT = 0.79;
        /** The fill and the ring of the gold, silver and bronze places, and of the others. */
        private static final Color[][] MEDALS = {
                {new Color(0xFFD23F), new Color(0xB7791F)}, {new Color(0xD9DEE9), new Color(0x6B7280)},
                {new Color(0xF4A261), new Color(0x9A4A12)}, {Color.WHITE, new Color(0x9CA3AF)}};
        private static final Color PINK = new Color(0xFF4FB8);
        private final int rank;
        private final Achievements.Standing standing;
        /** {@code true} for the row of the player whose achievements are shown. */
        private boolean chosen;

        Row(int rank, Achievements.Standing standing) {
            this.rank = rank;
            this.standing = standing;
            setPreferredSize(new Dimension(500, 66));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("leaderboard.pick"));
            getAccessibleContext();
        }

        /**
         * @param on {@code true} if this is the row of the player whose achievements are shown
         */
        void setChosen(boolean on) {
            chosen = on;
            repaint();
        }

        /**
         * Gives the drawn row a name that screen readers can read.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.PUSH_BUTTON;
                    }

                    @Override
                    public String getAccessibleName() {
                        return Assets.Texts.get("leaderboard.row", rank, standing.name(), standing.wins(),
                                standing.games(), Math.round(standing.winRate() * 100));
                    }
                };
            }
            return accessibleContext;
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
            // Each player on a card of its own; the chosen player's card is pink.
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 16, 16);
            g2.setColor(chosen ? (dark ? new Color(0x4A2440) : new Color(0xFFF0F8)) : dark ? new Color(0x2C2A48)
                    : Color.WHITE);
            g2.fill(box);
            g2.setColor(chosen ? PINK : dark ? new Color(0x3D3A60) : new Color(0xEFEDF5));
            g2.setStroke(new BasicStroke(chosen ? 3f : 2f));
            g2.draw(box);
            double cy = h / 2.0;
            Color text = Theme.text();
            // The place on a medal: gold, silver, bronze, then white.
            Color[] medal = MEDALS[Math.min(rank, 4) - 1];
            double badge = 34;
            double bx = ltr ? 18 + badge / 2 : w - 18 - badge / 2;
            Ellipse2D circle = new Ellipse2D.Double(bx - badge / 2, cy - badge / 2, badge, badge);
            g2.setColor(medal[0]);
            g2.fill(circle);
            g2.setColor(medal[1]);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(circle);
            String number = String.valueOf(rank);
            g2.setFont(Theme.Fonts.comicFont(19f, number));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(INK);
            g2.drawString(number, (float) (bx - fm.stringWidth(number) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            // The panther and the name, with SHOWN after the chosen player's name.
            double px = ltr ? NAME_AT * w - 26 : w - NAME_AT * w + 26;
            Theme.Panther.paintAvatar(g2, px, cy, 38, ROW_PANTHERS[(rank - 1) % ROW_PANTHERS.length], 0);
            double nameX = NAME_AT * w + 4;
            double nameWidth = (WINS_AT - NAME_AT) * w - 70;
            g2.setFont(Theme.Fonts.baseFont(18, true));
            String name = Assets.Texts.directional(standing.name());
            double nameDrawn = Math.min(nameWidth, g2.getFontMetrics().stringWidth(name));
            line(g2, standing.name(), Theme.Fonts.baseFont(18, true), text, ltr ? nameX : w - nameX - nameWidth,
                    cy + 6, nameWidth, ltr);
            if (chosen) {
                String tag = Assets.Texts.get("leaderboard.shown").toUpperCase(Locale.ROOT);
                g2.setFont(Theme.Fonts.baseFont(11, true));
                FontMetrics tm = g2.getFontMetrics();
                double tw = tm.stringWidth(tag) + 18;
                double tx = ltr ? nameX + nameDrawn + 10 : w - nameX - nameDrawn - 10 - tw;
                RoundRectangle2D pill = new RoundRectangle2D.Double(tx, cy - 10, tw, 20, 20, 20);
                g2.setColor(PINK);
                g2.fill(pill);
                g2.setColor(Color.WHITE);
                g2.drawString(tag, (float) (tx + 9), (float) (cy + (tm.getAscent() - tm.getDescent()) / 2.0));
            }
            // The wins large, the games, and the win rate as a bar with its number.
            String wins = String.valueOf(standing.wins());
            Font big = Theme.Fonts.comicFont(28f, wins);
            g2.setFont(big);
            fm = g2.getFontMetrics();
            double wx = ltr ? WINS_AT * w : w - WINS_AT * w;
            g2.setColor(text);
            g2.drawString(wins, (float) (wx - fm.stringWidth(wins) / 2.0), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            String games = String.valueOf(standing.games());
            g2.setFont(Theme.Fonts.baseFont(16, false));
            fm = g2.getFontMetrics();
            double gx = ltr ? GAMES_AT * w : w - GAMES_AT * w;
            g2.setColor(Theme.textMuted());
            g2.drawString(games, (float) (gx - fm.stringWidth(games) / 2.0), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            int rate = (int) Math.round(standing.winRate() * 100);
            String percent = rate + "%";
            g2.setFont(Theme.Fonts.baseFont(14, true));
            fm = g2.getFontMetrics();
            double barW = w * (0.97 - RATE_AT) - fm.stringWidth("100%") - 10;
            double barX = ltr ? RATE_AT * w : w - RATE_AT * w - barW;
            RoundRectangle2D track = new RoundRectangle2D.Double(barX, cy - 5, barW, 10, 10, 10);
            g2.setColor(dark ? new Color(0x3D3A60) : new Color(0xF1EEF8));
            g2.fill(track);
            if (rate > 0) {
                double filled = barW * rate / 100.0;
                g2.setPaint(new GradientPaint((float) barX, 0, PINK, (float) (barX + barW), 0, new Color(0x8B5CF6)));
                g2.fill(new RoundRectangle2D.Double(ltr ? barX : barX + barW - filled, cy - 5, filled, 10, 10, 10));
            }
            g2.setColor(text);
            float tx = (float) (ltr ? barX + barW + 8 : barX - 8 - fm.stringWidth(percent));
            g2.drawString(percent, tx, (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }

    }
}
