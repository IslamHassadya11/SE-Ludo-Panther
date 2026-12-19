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
 * The achievements and the leaderboard on one page (F24), opened by ACHIEVEMENTS on the main menu: the achievements
 * on the reading side on a soft blue card, the leaderboard beside them on a warm pink-yellow card, no white and no
 * dots.
 * <ul>
 *     <li>An unlocked achievement shows one of our round panther pictures and the day it was unlocked; a locked one
 *         is grey with a lock.</li>
 *     <li>The top 3 of the leaderboard get gold, silver and bronze rows.</li>
 *     <li>Achievements stay with the player: the page shows those of the player chosen in the leaderboard, the first
 *         one at the start.</li>
 * </ul>
 * The page only shows what the controller gives it.
 */
public final class AchievementsPage extends JDialog {

    /** The ink of the lines and letters. */
    private static final Color INK = Theme.Brand.INK;
    /** The green of the green panther. */
    private static final Color GREEN = new Color(0x22C55E);
    /** The pictures and colors of the achievements, in the order of {@link Achievements.Achievement}. */
    private static final Color[] ACCENTS = {new Color(0xE11D48), new Color(0x8B5CF6), new Color(0x16A34A),
            new Color(0xEC4899), new Color(0xE0A100), new Color(0x7B3FE4)};
    private static final Color[] PANTHERS = {Theme.Brand.RED, Theme.Brand.BLUE, GREEN,
            Theme.Brand.PINK, Theme.Brand.GOLD, Theme.Brand.PURPLE};
    /** The panther pictures of the leaderboard rows, one after another. */
    private static final Color[] ROW_PANTHERS = {GREEN, Theme.Brand.PURPLE, Theme.Brand.BLUE,
            Theme.Brand.GOLD, Theme.Brand.RED, Theme.Brand.PINK};

    private final List<Achievements.Standing> standings;
    private final Map<String, Map<Achievements.Achievement, LocalDate>> unlocked;
    private final JPanel cards = new JPanel(new GridLayout(3, 2, 18, 14));
    private final JLabel whose = new JLabel(" ", SwingConstants.CENTER);

    /**
     * @param owner     the window of the game
     * @param standings the leaderboard, best first
     * @param unlocked  the achievements of every player of the leaderboard and the day each was unlocked
     */
    private AchievementsPage(Window owner, List<Achievements.Standing> standings,
                             Map<String, Map<Achievements.Achievement, LocalDate>> unlocked) {
        super(owner, Assets.Texts.get("achievements.window"), ModalityType.APPLICATION_MODAL);
        this.standings = standings;
        this.unlocked = unlocked;
        setUndecorated(true);
        if (Theme.Phone.upright(owner)) {
            buildForPhone(owner);
            return;
        }
        JPanel page = new JPanel(new BorderLayout(0, 10)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setPaint(new GradientPaint(0, 0, Theme.mix(Theme.Brand.LIGHT_PURPLE, Color.WHITE, 0.16), getWidth(),
                        getHeight(), Theme.mix(Theme.Brand.CYAN, Color.WHITE, 0.12)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        page.setBorder(BorderFactory.createEmptyBorder(14, 22, 24, 22));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        AwardsPage.CloseButton close = new AwardsPage.CloseButton();
        close.addActionListener(e -> dispose());
        top.add(close, BorderLayout.LINE_END);
        page.add(top, BorderLayout.NORTH);

        JPanel both = new JPanel(new GridLayout(1, 2, 26, 0));
        both.setOpaque(false);
        both.add(achievementsCard());
        both.add(leaderboardCard());
        page.add(both, BorderLayout.CENTER);

        page.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        page.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        setContentPane(page);
        choose(standings.isEmpty() ? null : standings.get(0).name());
        Assets.Texts.applyOrientation(this);
        Widgets.ScreenFit.packAndPlace(this, owner);
    }

    /**
     * Shows the page and waits until it is closed.
     *
     * @param parent    a component of the main menu
     * @param standings the leaderboard, best first
     * @param unlocked  the achievements of every player of the leaderboard and the day each was unlocked
     */
    public static void show(Component parent, List<Achievements.Standing> standings,
                            Map<String, Map<Achievements.Achievement, LocalDate>> unlocked) {
        new AchievementsPage(Widgets.ScreenFit.windowOf(parent), standings, unlocked).setVisible(true);
    }

    /**
     * Shows the achievements of a player.
     *
     * @param name the player, or {@code null} when nobody has finished a game yet
     */
    /** {@code true} on a phone held upright: the achievements one under the other, then the leaderboard. */
    private boolean phone;

    /**
     * Builds the page for a phone held upright, in the look of the approved phone screens: as large as the phone, the
     * back key at the top, the achievements of the chosen player one under the other on their card, and the
     * leaderboard on its card under them. A row of the leaderboard shows that player's achievements.
     *
     * @param owner the window of the game
     */
    private void buildForPhone(Window owner) {
        phone = true;
        int side = Theme.Phone.SIDE;
        JPanel page = new Widgets.Background(new BorderLayout(0, 10));
        page.setBorder(BorderFactory.createEmptyBorder(Theme.Phone.TOP + 1, side, Theme.Phone.BOTTOM, side));
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        Widgets.Button back = Widgets.PageLayout.backButton();
        back.setPhoneLook(Keys.PhoneLook.TAG, Keys.PhoneLook.BLUE);
        back.addActionListener(e -> dispose());
        top.add(back, BorderLayout.LINE_START);
        page.add(top, BorderLayout.NORTH);

        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        Keys.PhoneCard mine = new Keys.PhoneCard(new BorderLayout(0, 10));
        JPanel head = new JPanel(new GridBagLayout());
        head.setOpaque(false);
        GridBagConstraints h = new GridBagConstraints();
        h.gridx = 0;
        Decor.Ribbon title = new Decor.Ribbon(Assets.Texts.get("achievements.title").toUpperCase(Locale.ROOT), 22f);
        title.setPhoneLook(Keys.PhoneLook.BLUE);
        head.add(title, h);
        whose.setFont(Theme.Fonts.baseFont(14, true));
        whose.setForeground(Theme.text());
        h.insets = new Insets(6, 0, 0, 0);
        head.add(whose, h);
        mine.add(head, BorderLayout.NORTH);
        cards.setLayout(new GridLayout(0, 1, 0, 10));
        cards.setOpaque(false);
        mine.add(cards, BorderLayout.CENTER);
        column.add(mine, c);

        Keys.PhoneCard board = new Keys.PhoneCard(new BorderLayout(0, 10));
        JPanel boardHead = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        boardHead.setOpaque(false);
        Decor.Ribbon boardTitle = new Decor.Ribbon(Assets.Texts.get("leaderboard.title").toUpperCase(Locale.ROOT),
                22f);
        boardTitle.setPhoneLook(Keys.PhoneLook.PINK);
        boardHead.add(boardTitle);
        board.add(boardHead, BorderLayout.NORTH);
        JPanel rows = new JPanel(new GridBagLayout());
        rows.setOpaque(false);
        GridBagConstraints r = new GridBagConstraints();
        r.gridx = 0;
        r.weightx = 1;
        r.fill = GridBagConstraints.HORIZONTAL;
        if (standings.isEmpty()) {
            rows.add(new Widgets.Paragraph(Assets.Texts.get("leaderboard.empty"), Theme.Fonts.baseFont(14, false),
                    Theme.text(), 340).setFlexible(true).setCentered(true), r);
        } else {
            HeaderRow header = new HeaderRow();
            header.setPreferredSize(new Dimension(100, 22));
            rows.add(header, r);
            for (int i = 0; i < standings.size(); i++) {
                Achievements.Standing standing = standings.get(i);
                Row row = new Row(i + 1, standing);
                row.setPreferredSize(new Dimension(100, 48));
                row.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        choose(standing.name());
                    }
                });
                r.insets = new Insets(i == 0 ? 4 : 8, 0, 0, 0);
                rows.add(row, r);
            }
        }
        board.add(rows, BorderLayout.CENTER);
        c.insets = new Insets(Theme.Phone.GAP, 0, 4, 0);
        column.add(board, c);
        JScrollPane scroll = new JScrollPane(Popups.phoneRoom(owner, column));
        // The scroll bar in the look of the game.
        Decor.RibbonScrollBar.on(scroll);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setPreferredSize(new Dimension(100, 100));
        page.add(scroll, BorderLayout.CENTER);
        page.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        page.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        setContentPane(page);
        choose(standings.isEmpty() ? null : standings.get(0).name());
        Assets.Texts.applyOrientation(this);
        setBounds(owner.getBounds());
    }

    private void choose(String name) {
        whose.setText(name == null ? Assets.Texts.get("achievements.empty") : Assets.Texts.directional(name));
        Map<Achievements.Achievement, LocalDate> mine = name == null ? Map.of() : unlocked.getOrDefault(name, Map.of());
        cards.removeAll();
        for (Achievements.Achievement achievement : Achievements.Achievement.values()) {
            AchievementCard card = new AchievementCard(achievement, mine.get(achievement));
            if (phone) {
                card.setPreferredSize(new Dimension(100, 84));
                card.setDarkFace(Keys.dark());
            }
            cards.add(card);
        }
        cards.applyComponentOrientation(Assets.Texts.orientation());
        cards.revalidate();
        cards.repaint();
        repaint();
    }

    // ------------------------------------------------------------------ the two cards

    /**
     * @return the soft blue card of the achievements
     */
    private JComponent achievementsCard() {
        JPanel card = new SoftCard(new Color(0xEEF4FF), new Color(0xF3EFFF), new Color(0x2E9BFF), new Color(0x8B5CF6));
        card.setLayout(new BorderLayout(0, 10));
        JPanel head = new JPanel(new BorderLayout(0, 2));
        head.setOpaque(false);
        head.add(new Ribbon(Assets.Texts.get("achievements.title").toUpperCase(Locale.ROOT), new Color(0x1D6FD1),
                new Color(0x38BDF8)), BorderLayout.NORTH);
        whose.setFont(Theme.Fonts.baseFont(14, true));
        whose.setForeground(new Color(0x3B4A6B));
        head.add(whose, BorderLayout.SOUTH);
        card.add(head, BorderLayout.NORTH);
        cards.setOpaque(false);
        card.add(cards, BorderLayout.CENTER);
        return card;
    }

    /**
     * @return the warm card of the leaderboard
     */
    private JComponent leaderboardCard() {
        JPanel card = new SoftCard(new Color(0xFFF1E8), new Color(0xFFF8EC), new Color(0xFF4FB8), new Color(0xFF9F43));
        card.setLayout(new BorderLayout(0, 10));
        card.add(new Ribbon(Assets.Texts.get("leaderboard.title").toUpperCase(Locale.ROOT), new Color(0xFF4FB8),
                new Color(0xDB2777)), BorderLayout.NORTH);
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        if (standings.isEmpty()) {
            Widgets.Paragraph none = new Widgets.Paragraph(Assets.Texts.get("leaderboard.empty"),
                    Theme.Fonts.baseFont(15, false), new Color(0x5B4A5E), 360);
            none.setCentered(true);
            none.setAlignmentX(Component.CENTER_ALIGNMENT);
            rows.add(Box.createVerticalStrut(30));
            rows.add(none);
        } else {
            rows.add(new HeaderRow());
            rows.add(Box.createVerticalStrut(4));
            for (int i = 0; i < standings.size(); i++) {
                Achievements.Standing standing = standings.get(i);
                Row row = new Row(i + 1, standing);
                row.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseClicked(MouseEvent e) {
                        choose(standing.name());
                    }
                });
                rows.add(row);
                rows.add(Box.createVerticalStrut(8));
            }
        }
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(rows, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        scroll.setPreferredSize(new Dimension(520, 6 * 60 + 30));
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    // ------------------------------------------------------------------ parts

    /**
     * A card with a soft colored face and a thick border that runs from one color to another, with round corners.
     */
    static final class SoftCard extends JPanel {

        private final Color faceFrom;
        private final Color faceTo;
        private final Color edgeFrom;
        private final Color edgeTo;

        SoftCard(Color faceFrom, Color faceTo, Color edgeFrom, Color edgeTo) {
            this.faceFrom = faceFrom;
            this.faceTo = faceTo;
            this.edgeFrom = edgeFrom;
            this.edgeTo = edgeTo;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(18, 22, 22, 22));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            RoundRectangle2D outer = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 30, 30);
            g2.setPaint(new GradientPaint(0, 0, edgeFrom, w, h, edgeTo));
            g2.fill(outer);
            RoundRectangle2D inner = new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 24, 24);
            g2.setPaint(new GradientPaint(0, 0, faceFrom, w, h, faceTo));
            g2.fill(inner);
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

        /** {@code true} for the dark face of the dark look on a phone. */
        private boolean darkFace;

        /**
         * Gives the card the dark face of the dark look, for the phone, where the page around it is dark.
         *
         * @param on {@code true} for the dark face
         */
        void setDarkFace(boolean on) {
            darkFace = on;
            repaint();
        }

        AchievementCard(Achievements.Achievement achievement, LocalDate day) {
            this.achievement = achievement;
            this.day = day;
            setPreferredSize(new Dimension(330, 84));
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
            Color accent = ACCENTS[achievement.ordinal()];
            int w = getWidth();
            int h = getHeight();
            double r = 14;
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 7, r, r);
            Color face = Keys.face();
            if (darkFace && open) {
                // The dark look on a phone: a dark face tinted with the color of the achievement.
                g2.setColor(accent);
                g2.fill(new RoundRectangle2D.Double(1.5, 5.5, w - 3, h - 7, r, r));
                g2.setPaint(new GradientPaint(0, 0, Theme.mix(accent, face, 0.22), w, 0, Theme.mix(accent, face, 0.08)));
                g2.fill(box);
                g2.setColor(accent);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(box);
            } else if (darkFace) {
                g2.setColor(new Color(0x2A2648));
                g2.fill(new RoundRectangle2D.Double(1.5, 4, w - 3, h - 7, r, r));
                g2.setColor(face);
                g2.fill(box);
                g2.setColor(new Color(0x3A3560));
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(box);
            } else if (open) {
                // The colored edge under the card.
                g2.setColor(accent);
                g2.fill(new RoundRectangle2D.Double(1.5, 5.5, w - 3, h - 7, r, r));
                g2.setPaint(new GradientPaint(0, 0, Theme.mix(accent, Color.WHITE, 0.10), w, 0,
                        Theme.mix(accent, Color.WHITE, 0.03)));
                g2.fill(box);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(box);
            } else {
                g2.setColor(new Color(0xDDE3EC));
                g2.fill(new RoundRectangle2D.Double(1.5, 4, w - 3, h - 7, r, r));
                g2.setColor(new Color(0xF7F9FC));
                g2.fill(box);
                g2.setColor(new Color(0xD5DCE7));
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(box);
            }
            // The picture: a round panther, or a grey circle with a lock.
            double size = 52;
            double cx = ltr ? 16 + size / 2 : w - 16 - size / 2;
            double cy = (h - 5) / 2.0;
            if (open) {
                g2.setColor(INK);
                g2.fill(new Ellipse2D.Double(cx - size / 2 - 1, cy - size / 2 - 1, size + 2, size + 2));
                Theme.Panther.paintAvatar(g2, cx, cy, size * 1.02, PANTHERS[achievement.ordinal()], 0);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
            } else {
                g2.setColor(darkFace ? new Color(0x2A2648) : new Color(0xE6EBF2));
                g2.fill(new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
                paintLock(g2, cx, cy, size * 0.42);
            }
            // The words.
            double textX = ltr ? cx + size / 2 + 14 : 14;
            double width = w - size - 46;
            Font title = Theme.Fonts.comicFont(22f, name());
            line(g2, name().toUpperCase(Locale.ROOT), title, open ? accent : new Color(0x9AA4B2), textX, cy - 8, width,
                    ltr);
            line(g2, Assets.Texts.get("achievement." + achievement.name() + ".text"), Theme.Fonts.baseFont(13, false),
                    open ? (darkFace ? Keys.text() : INK) : new Color(0x98A2B3), textX, cy + 9, width, ltr);
            line(g2, state(), Theme.Fonts.baseFont(11, true), open ? (darkFace ? new Color(0x4ADE80)
                    : new Color(0x15803D)) : new Color(0x98A2B3), textX,
                    cy + 23, width, ltr);
            g2.dispose();
        }

        /**
         * A gold padlock.
         */
        private static void paintLock(Graphics2D g2, double cx, double cy, double size) {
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

    /**
     * The places of the columns of the leaderboard, as shares of the row's width: rank, picture, name, wins, games,
     * win rate.
     */
    private static final double[] COLUMNS = {0.035, 0.13, 0.20, 0.66, 0.78, 0.89};

    /**
     * @return the x of a column, from the reading side
     */
    private static double column(int index, int width, boolean ltr) {
        double x = COLUMNS[index] * width;
        return ltr ? x : width - x;
    }

    /**
     * The names of the columns.
     */
    static final class HeaderRow extends JComponent {

        HeaderRow() {
            setPreferredSize(new Dimension(500, 22));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 22));
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setFont(Theme.Fonts.baseFont(12, true));
            g2.setColor(new Color(0x6B5B73));
            String[] names = {"leaderboard.col.rank", null, "leaderboard.col.player", "leaderboard.col.wins",
                    "leaderboard.col.games", "leaderboard.col.rate"};
            for (int i = 0; i < names.length; i++) {
                if (names[i] == null) {
                    continue;
                }
                String text = Assets.Texts.get(names[i]);
                int index = i == 2 ? 1 : i;
                double x = column(index, getWidth(), ltr);
                int drawn = g2.getFontMetrics().stringWidth(text);
                g2.drawString(text, (float) (ltr ? x : x - drawn), 15f);
            }
            g2.dispose();
        }
    }

    /**
     * One player of the leaderboard: the rank in a circle, a panther, the name, the wins, the games and the win rate.
     * The top 3 rows are gold, silver and bronze.
     */
    static final class Row extends JComponent {

        private static final Color[][] MEDALS = {
                {new Color(0xFFE38A), new Color(0xFFF7DA), new Color(0xFFD23F)},
                {new Color(0xE3E6EC), new Color(0xF4F5F8), new Color(0xCBD2DC)},
                {new Color(0xFCD3A1), new Color(0xFFEFDD), new Color(0xF59E0B)}};
        private final int rank;
        private final Achievements.Standing standing;

        Row(int rank, Achievements.Standing standing) {
            this.rank = rank;
            this.standing = standing;
            setPreferredSize(new Dimension(500, 52));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(Assets.Texts.get("leaderboard.pick"));
            getAccessibleContext();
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
            int w = getWidth();
            int h = getHeight();
            boolean medal = rank <= 3;
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 3, 14, 14);
            if (medal) {
                Color[] colors = MEDALS[rank - 1];
                g2.setPaint(new GradientPaint(0, 0, colors[0], w, 0, colors[1]));
                g2.fill(box);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.2f));
            } else {
                g2.setColor(Color.WHITE);
                g2.fill(box);
                g2.setColor(new Color(0xF2D9F4));
                g2.setStroke(new BasicStroke(1.8f));
            }
            g2.draw(box);
            double cy = h / 2.0;
            // The rank.
            double badge = 26;
            double bx = column(0, w, ltr) + (ltr ? badge / 2 : -badge / 2);
            Ellipse2D circle = new Ellipse2D.Double(bx - badge / 2, cy - badge / 2, badge, badge);
            g2.setColor(medal ? MEDALS[rank - 1][2] : Color.WHITE);
            g2.fill(circle);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(circle);
            g2.setFont(Theme.Fonts.baseFont(13, true));
            String number = String.valueOf(rank);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(number, (float) (bx - fm.stringWidth(number) / 2.0),
                    (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            // The panther and the name.
            double px = column(1, w, ltr) + (ltr ? 15 : -15);
            Theme.Panther.paintAvatar(g2, px, cy, 32, ROW_PANTHERS[(rank - 1) % ROW_PANTHERS.length], 0);
            double nameX = column(1, w, ltr) + (ltr ? 38 : -38);
            double nameWidth = (COLUMNS[3] - COLUMNS[1]) * w - 46;
            line(g2, standing.name(), Theme.Fonts.baseFont(16, true), INK, ltr ? nameX : nameX - nameWidth, cy + 6,
                    nameWidth, ltr);
            // The numbers.
            cell(g2, String.valueOf(standing.wins()), Theme.Fonts.baseFont(16, true), column(3, w, ltr), cy, ltr);
            cell(g2, String.valueOf(standing.games()), Theme.Fonts.baseFont(14, false), column(4, w, ltr), cy, ltr);
            cell(g2, Math.round(standing.winRate() * 100) + "%", Theme.Fonts.baseFont(14, false), column(5, w, ltr),
                    cy, ltr);
            g2.dispose();
        }

        /**
         * One number of the row.
         */
        private static void cell(Graphics2D g2, String text, Font font, double x, double cy, boolean ltr) {
            g2.setFont(font);
            g2.setColor(INK);
            FontMetrics fm = g2.getFontMetrics();
            int drawn = fm.stringWidth(text);
            g2.drawString(text, (float) (ltr ? x : x - drawn), (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
    }
}
