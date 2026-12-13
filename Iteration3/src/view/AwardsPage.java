package view;

import model.Awards;
import model.Player;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.geom.*;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * The awards page of a finished match (US-05, FR-55), in the dark neon style of the question window and the other
 * pop-ups: a white comic title on a pink label in the middle, a round pink close button in the corner, and one glowing
 * card per earned award (Most Ruthless, Big Brain, Unluckiest, Marathon) with its icon, the winner's name and a neon
 * speech pill, two in a row (a last single card in the middle). It opens only when a player presses AWARDS! on the
 * game-over screen, and closes with the close button or Esc. An award nobody earned is left out; when nobody earned
 * any, the page shows the quiz master panther, says so and tells how awards are won.
 */
public final class AwardsPage extends JDialog {

    /** Ink of the AWARDS! button on the comic game-over screen. */
    private static final Color INK = new Color(0x1E1B3A);
    /** Pink of the AWARDS! button and the label of the title. */
    private static final Color PINK = new Color(0xFF5FA8);

    /**
     * @param owner  the game window
     * @param awards the earned awards
     */
    private AwardsPage(Window owner, List<Awards.Award> awards) {
        super(owner, Assets.Texts.get("awards.window"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        Popups.Question.NeonBox page = new Popups.Question.NeonBox(new BorderLayout(0, 18));
        page.setBorder(BorderFactory.createEmptyBorder(26, 30, 26, 30));

        JPanel top = new JPanel(new BorderLayout(16, 0));
        top.setOpaque(false);
        String titleText = Assets.Texts.get("awards.title").toUpperCase(Locale.ROOT);
        JPanel titleBox = new JPanel(new GridBagLayout());
        titleBox.setOpaque(false);
        titleBox.add(new TitleLabel(titleText));
        top.add(titleBox, BorderLayout.CENTER);
        JButton close = new CloseButton();
        close.addActionListener(e -> dispose());
        JPanel closeBox = new JPanel(new GridBagLayout());
        closeBox.setOpaque(false);
        closeBox.add(close);
        top.add(closeBox, BorderLayout.LINE_END);
        // An empty box as wide as Close on the other side keeps the title in the middle of the page.
        top.add(javax.swing.Box.createHorizontalStrut(closeBox.getPreferredSize().width), BorderLayout.LINE_START);
        page.add(top, BorderLayout.NORTH);

        if (awards.isEmpty()) {
            page.add(noAwards(), BorderLayout.CENTER);
        } else {
            // Two cards in a row; a last card alone goes in the middle of its row.
            JPanel grid = new JPanel(new GridBagLayout());
            grid.setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.insets = new Insets(10, 10, 10, 10);
            for (int i = 0; i < awards.size(); i++) {
                boolean alone = i == awards.size() - 1 && awards.size() % 2 == 1;
                c.gridx = alone ? 0 : i % 2;
                c.gridy = i / 2;
                c.gridwidth = alone ? 2 : 1;
                c.anchor = GridBagConstraints.CENTER;
                grid.add(new AwardCard(awards.get(i)), c);
            }
            page.add(grid, BorderLayout.CENTER);
        }
        page.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        page.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        setContentPane(Widgets.ScreenFit.wrapInScroll(page, Theme.surface()));
        Assets.Texts.applyOrientation(this);
        getRootPane().setDefaultButton(close);
        Widgets.ScreenFit.packAndPlace(this, owner);
    }

    /**
     * The page when nobody earned an award: the quiz master panther, "NO AWARDS THIS TIME!" in yellow comic letters and
     * how awards are won.
     */
    private static JComponent noAwards() {
        JPanel box = new JPanel(new GridBagLayout());
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(0, 30, 10, 30));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        box.add(new JLabel(Theme.iconOf("quiz_master", 150)), c);
        String text = Assets.Texts.get("awards.none").toUpperCase(Locale.ROOT);
        c.insets = new Insets(6, 0, 6, 0);
        box.add(new TitleText(text, 44f, Theme.Brand.GOLD), c);
        box.add(new Widgets.Paragraph(Assets.Texts.get("awards.noneLine"), Theme.Fonts.baseFont(16, false),
                new Color(0xC9D0F5), 470).setCentered(true), c);
        return box;
    }

    /**
     * Shows the awards page and waits until it is closed.
     *
     * @param parent a component of the game-over screen
     * @param awards the earned awards
     */
    public static void show(Component parent, List<Awards.Award> awards) {
        new AwardsPage(Widgets.ScreenFit.windowOf(parent), awards).setVisible(true);
    }

    /**
     * The AWARDS! button of the game-over screen: pink, slanted, with a hard black shadow, like the comic look of that
     * screen.
     *
     * @return the button
     */
    public static JButton awardsButton() {
        return comicButton(Assets.Texts.get("awards.button"), PINK, 26f);
    }

    /**
     * @param award an earned award
     * @return the words of its speech pill, for example "Ate 3 panthers!"
     */
    static String bubbleText(Awards.Award award) {
        String kind = "awards." + award.kind().name();
        if (award.kind() == Awards.Kind.BIG_BRAIN && award.winners().size() == 1 && award.asked() > 1) {
            return Assets.Texts.get(kind + ".of", award.value(), award.asked());
        }
        if (award.winners().size() > 1) {
            return Assets.Texts.get(kind + (award.value() == 1 ? ".sharedOne" : ".shared"), award.value());
        }
        return Assets.Texts.get(kind + (award.value() == 1 ? ".one" : ".many"), award.value());
    }

    /**
     * @param award an earned award
     * @return the winner's name, or the names of the players who share it
     */
    static String winnerText(Awards.Award award) {
        return award.winners().stream().map(Player::name).collect(Collectors.joining(" & "));
    }

    /**
     * A comic button: comic letters, a thick ink outline, a slanted shape and a hard shadow.
     */
    private static JButton comicButton(String text, Color fill, float size) {
        JButton button = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth() - 8;
                int h = getHeight() - 8;
                boolean down = getModel().isPressed();
                int shift = down ? 4 : 0;
                Path2D shape = new Path2D.Double();
                shape.moveTo(w * 0.05, 0);
                shape.lineTo(w, h * 0.08);
                shape.lineTo(w * 0.95, h);
                shape.lineTo(0, h * 0.9);
                shape.closePath();
                g2.translate(shift, shift);
                if (!down) {
                    g2.setColor(INK);
                    g2.fill(AffineTransform.getTranslateInstance(6, 6).createTransformedShape(shape));
                }
                g2.setColor(getModel().isRollover() ? fill.brighter() : fill);
                g2.fill(shape);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(4f));
                g2.draw(shape);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                String label = getText();
                Theme.Comic.outlinedText(g2, label, getFont(), w / 2.0, (h - fm.getHeight()) / 2.0 + fm.getAscent(), Color.WHITE, 4f);
                g2.setColor(INK);
                if (isFocusOwner()) {
                    g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                            new float[]{4f, 4f}, 0f));
                    g2.draw(new Rectangle2D.Double(6, 6, w - 12, h - 12));
                }
                g2.dispose();
            }
        };
        button.setFont(Theme.Fonts.comicFont(size, text));
        button.setForeground(INK);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setOpaque(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        FontMetrics fm = button.getFontMetrics(button.getFont());
        button.setPreferredSize(new Dimension(fm.stringWidth(text) + 64, Math.max(52, fm.getHeight() + 26)));
        return button;
    }

    /**
     * "THE AWARDS!" in white comic letters with a dark outline, on a pink label with a hard shadow.
     */
    private static final class TitleLabel extends JComponent {

        private final String text;
        private final Font font;

        /**
         * @param text the title
         */
        TitleLabel(String text) {
            this.text = text;
            this.font = Theme.Fonts.comicFont(44f, text);
            getAccessibleContext().setAccessibleName(text);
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
                };
            }
            return accessibleContext;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font);
            return new Dimension(fm.stringWidth(Assets.Texts.directional(text)) + 56, fm.getHeight() + 14);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth() - 5;
            int h = getHeight() - 5;
            RoundRectangle2D label = new RoundRectangle2D.Double(0, 0, w, h, 18, 18);
            g2.setColor(new Color(0x9D1458));
            g2.fill(new RoundRectangle2D.Double(4, 5, w, h, 18, 18));
            g2.setPaint(new GradientPaint(0, 0, Theme.Brand.LIGHT_PINK, 0, h, Theme.Brand.DEEP_PINK));
            g2.fill(label);
            String shown = Assets.Texts.directional(text);
            FontMetrics fm = g2.getFontMetrics(font);
            float x = (w - fm.stringWidth(shown)) / 2f;
            float y = (h - fm.getHeight()) / 2f + fm.getAscent();
            // A text layout puts Hebrew and Arabic letters in their reading order before the outline is taken.
            java.text.AttributedString words = new java.text.AttributedString(shown);
            words.addAttribute(java.awt.font.TextAttribute.FONT, font);
            words.addAttribute(java.awt.font.TextAttribute.RUN_DIRECTION, getComponentOrientation().isLeftToRight()
                    ? java.awt.font.TextAttribute.RUN_DIRECTION_LTR : java.awt.font.TextAttribute.RUN_DIRECTION_RTL);
            Shape outline = new java.awt.font.TextLayout(words.getIterator(), g2.getFontRenderContext())
                    .getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
            g2.setColor(new Color(0x6B0F3F));
            g2.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(outline);
            g2.setColor(Color.WHITE);
            g2.fill(outline);
            g2.dispose();
        }
    }

    /**
     * Big comic letters in a color, with a thick ink outline, in the middle of their box.
     */
    private static final class TitleText extends JComponent {

        private final String text;
        private final Font font;
        private final Color fill;

        /**
         * @param text the words
         * @param size the font size
         * @param fill the color of the letters
         */
        TitleText(String text, float size, Color fill) {
            this.text = text;
            this.font = Theme.Fonts.comicFont(size, text);
            this.fill = fill;
            getAccessibleContext().setAccessibleName(text);
        }

        /**
         * Gives the drawn words a name that screen readers can read.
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

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font);
            return new Dimension(fm.stringWidth(Assets.Texts.directional(text)) + 16, fm.getHeight() + 8);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            String shown = Assets.Texts.directional(text);
            FontMetrics fm = g2.getFontMetrics(font);
            float x = (getWidth() - fm.stringWidth(shown)) / 2f;
            float y = (getHeight() - fm.getHeight()) / 2f + fm.getAscent();
            java.text.AttributedString words = new java.text.AttributedString(shown);
            words.addAttribute(java.awt.font.TextAttribute.FONT, font);
            words.addAttribute(java.awt.font.TextAttribute.RUN_DIRECTION, getComponentOrientation().isLeftToRight()
                    ? java.awt.font.TextAttribute.RUN_DIRECTION_LTR : java.awt.font.TextAttribute.RUN_DIRECTION_RTL);
            Shape outline = new java.awt.font.TextLayout(words.getIterator(), g2.getFontRenderContext())
                    .getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(outline);
            g2.setColor(fill);
            g2.fill(outline);
            g2.dispose();
        }
    }

    /**
     * The round pink close button in the corner of the page, with a white X, an ink outline and a hard shadow.
     */
    private static final class CloseButton extends JButton {

        /** Width and height of the button. */
        private static final int SIZE = 46;

        /**
         * Creates the button; its name for screen readers and its tip is "Close".
         */
        CloseButton() {
            setToolTipText(Assets.Texts.get("awards.close"));
            getAccessibleContext().setAccessibleName(Assets.Texts.get("awards.close"));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(SIZE + 4, SIZE + 5));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean down = getModel().isPressed();
            double shift = down ? 2 : 0;
            g2.setColor(new Color(0, 0, 0, 170));
            g2.fill(new Ellipse2D.Double(3, 4, SIZE - 2, SIZE - 2));
            Ellipse2D circle = new Ellipse2D.Double(1 + shift, 1 + shift, SIZE - 2, SIZE - 2);
            Color top = getModel().isRollover() ? new Color(0xFFB0D6) : Theme.Brand.LIGHT_PINK;
            g2.setPaint(new GradientPaint(0, 0, top, 0, SIZE, Theme.Brand.DEEP_PINK));
            g2.fill(circle);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(circle);
            double c = SIZE / 2.0 + shift;
            double arm = SIZE * 0.17;
            g2.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Color.WHITE);
            g2.draw(new Line2D.Double(c - arm, c - arm, c + arm, c + arm));
            g2.draw(new Line2D.Double(c - arm, c + arm, c + arm, c - arm));
            g2.dispose();
        }
    }

    /**
     * One award: a deep navy card with a glowing edge in the award's color, its icon and name at the top, the winner
     * in big comic letters and what they did in a neon speech pill, all in the middle of the card.
     */
    private static final class AwardCard extends JComponent {

        private static final int ICON = 46;
        private final Awards.Award award;
        private final Color accent;
        private final Icon icon;

        /**
         * @param kind an award
         * @return the neon color of that award
         */
        private static Color colorOf(Awards.Kind kind) {
            return switch (kind) {
                case MOST_RUTHLESS -> Theme.Brand.RED;
                case BIG_BRAIN -> new Color(0x39F08F);
                case UNLUCKIEST -> new Color(0xB98CFF);
                case MARATHON -> Theme.Brand.CYAN;
            };
        }

        /**
         * @param kind an award
         * @return the name of the icon of that award
         */
        private static String iconNameOf(Awards.Kind kind) {
            return switch (kind) {
                case MOST_RUTHLESS -> "feature_crown_pawn";
                case BIG_BRAIN -> "feature_quiz_master";
                case UNLUCKIEST -> "tile_block";
                case MARATHON -> "feature_star_player";
            };
        }

        /**
         * @param award the award
         */
        AwardCard(Awards.Award award) {
            this.award = award;
            this.accent = colorOf(award.kind());
            this.icon = Theme.iconOf(iconNameOf(award.kind()), ICON);
            setPreferredSize(new Dimension(330, 210));
            getAccessibleContext().setAccessibleName(Assets.Texts.get("awards." + award.kind().name()) + ": "
                    + winnerText(award) + ". " + bubbleText(award));
        }

        /**
         * Gives the drawn component a name that screen readers can read.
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

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            double w = getWidth();
            double h = getHeight();

            // The card: deep navy with a soft tint and a glowing edge in the award's color.
            RoundRectangle2D card = new RoundRectangle2D.Double(5, 5, w - 10, h - 10, 24, 24);
            g2.setPaint(new GradientPaint(0, 0, new Color(0x1C1850), 0, (float) h, new Color(0x0D1336)));
            g2.fill(card);
            g2.setPaint(new RadialGradientPaint(new Point2D.Double(rtl ? w * 0.15 : w * 0.85, h * 0.2),
                    (float) (w * 0.6), new float[]{0f, 1f},
                    new Color[]{Theme.alpha(accent, 0.18), Theme.alpha(accent, 0)}));
            g2.fill(card);
            Theme.Glow.paintGlowStroke(g2, card, accent, 1.8f, 0.75);

            // The heading in the middle of the card: the icon and the award's name together.
            double pad = 20;
            String title = Assets.Texts.get("awards." + award.kind().name()).toUpperCase(Locale.ROOT);
            Font titleFont = Theme.Fonts.comicFont(26f, title);
            String shownTitle = Assets.Texts.directional(title);
            double titleWidth = Math.min(g2.getFontMetrics(titleFont).stringWidth(shownTitle),
                    w - 2 * pad - ICON - 12);
            double headingStart = (w - (ICON + 12 + titleWidth)) / 2;
            double iconX = rtl ? w - headingStart - ICON : headingStart;
            Theme.Glow.paintHalo(g2, iconX + ICON / 2.0, 18 + ICON / 2.0, ICON * 0.8, accent, 0.35);
            icon.paintIcon(this, g2, (int) iconX, 18);
            drawFitted(g2, title, titleFont, accent, headingStart + ICON + 12, 18 + ICON / 2.0 + 9, titleWidth, rtl);
            g2.setColor(Theme.alpha(accent, 0.35));
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new Line2D.Double(pad, 18 + ICON + 10, w - pad, 18 + ICON + 10));

            // The winner, in the middle.
            String winner = winnerText(award).toUpperCase(Locale.ROOT);
            Font winnerFont = Theme.Fonts.comicFont(40f, winner);
            double winnerWidth = Math.min(g2.getFontMetrics(winnerFont).stringWidth(Assets.Texts.directional(winner)),
                    w - 2 * pad);
            drawFitted(g2, winner, winnerFont, Color.WHITE, (w - winnerWidth) / 2, 18 + ICON + 54, winnerWidth, rtl);

            // What they did, in a neon speech pill whose tip points at the name.
            String said = bubbleText(award);
            Font pillFont = Theme.Fonts.baseFont(16, true);
            FontMetrics fm = g2.getFontMetrics(pillFont);
            double pw = Math.min(w - 2 * pad, fm.stringWidth(Assets.Texts.directional(said)) + 32);
            double ph = fm.getHeight() + 14;
            double px = (w - pw) / 2;
            double py = h - pad - ph;
            RoundRectangle2D pill = new RoundRectangle2D.Double(px, py, pw, ph, ph, ph);
            double tipX = px + pw / 2;
            Path2D tip = new Path2D.Double();
            tip.moveTo(tipX - 8, py + 1);
            tip.lineTo(tipX + (rtl ? 6 : -6), py - 11);
            tip.lineTo(tipX + 8, py + 1);
            tip.closePath();
            Area shape = new Area(pill);
            shape.add(new Area(tip));
            g2.setColor(new Color(9, 13, 40, 235));
            g2.fill(shape);
            g2.setColor(Theme.alpha(accent, 0.12));
            g2.fill(shape);
            Theme.Glow.paintGlowStroke(g2, shape, accent, 1.3f, 0.55);
            drawFitted(g2, said, pillFont, new Color(0xE6EAFF), px + 16,
                    py + (ph + fm.getAscent() - fm.getDescent()) / 2.0, pw - 32, rtl);
            g2.dispose();
        }

        /**
         * Draws one line of text from the reading side, made smaller if it does not fit the width.
         *
         * @param start distance from the reading side (the left, or the right in Hebrew and Arabic)
         */
        private void drawFitted(Graphics2D g2, String text, Font font, Color color, double start, double baseline,
                                double maxWidth, boolean rtl) {
            String shown = Assets.Texts.directional(text);
            FontMetrics fm = g2.getFontMetrics(font);
            double width = fm.stringWidth(shown);
            Font fitted = width > maxWidth ? font.deriveFont((float) (font.getSize2D() * maxWidth / width)) : font;
            g2.setFont(fitted);
            double drawn = g2.getFontMetrics().stringWidth(shown);
            g2.setColor(color);
            g2.drawString(shown, (float) (rtl ? getWidth() - start - drawn : start), (float) baseline);
        }
    }
}
