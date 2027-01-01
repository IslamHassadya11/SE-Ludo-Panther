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
        // A plain window in the pink and blue frame, without dots (F23).
        Popups.Question.NeonBox page = new Popups.Question.NeonBox(new BorderLayout(0, 18)).withoutDots();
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
            // More space around and between the cards (F23).
            c.insets = new Insets(14, 16, 14, 16);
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

    /** No awards this time in light mode: pink letters over a dark blue shadow. */
    static Color noAwardsFill = new Color(0xEC4899);
    static Color noAwardsShadow = new Color(0x1E1B4B);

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
        // Yellow letters are weak on the white page of light mode: there they are pink over a dark blue shadow.
        box.add(Keys.dark() ? new TitleText(text, 44f, Theme.Brand.GOLD)
                : new TitleText(text, 44f, noAwardsFill, noAwardsShadow), c);
        box.add(new Widgets.Paragraph(Assets.Texts.get("awards.noneLine"), Theme.Fonts.baseFont(16, true),
                Keys.dark() ? new Color(0xE6E9FF) : Theme.Brand.INK, 470).setCentered(true), c);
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
    public static ComicKey awardsButton() {
        return comicButton(Assets.Texts.get("awards.button"), PINK, 26f);
    }

    /**
     * The comic "REVIEW THE QUESTIONS" button that stands next to AWARDS! on the victory screen and opens the review of
     * the questions of the match.
     *
     * @return the button
     */
    public static ComicKey reviewButton() {
        return comicButton(Assets.Texts.get("review.button"), Theme.Brand.PURPLE, 26f);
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
     * A button of the game-over bar in the comic shape of AWARDS!, with its own two colors and its small picture.
     *
     * @param text the words; they are shown in capital letters
     * @param from the color where reading starts
     * @param to   the color at the other end
     * @param icon the name of the small picture before the words
     * @return the button
     */
    public static ComicKey barButton(String text, Color from, Color to, String icon) {
        return new ComicKey(text, from, to, icon, 26f);
    }

    /**
     * A comic button in one color.
     */
    private static ComicKey comicButton(String text, Color fill, float size) {
        return new ComicKey(text, fill, fill, null, size);
    }

    /**
     * A comic button: comic letters in capitals, a thick ink outline, a slanted shape and a hard shadow. Its face is
     * one color or runs from one color to another, and a small picture can stand before the words. It can be made
     * smaller, so that a row of these buttons fits a narrow window.
     */
    public static final class ComicKey extends JButton {

        private final Color from;
        private final Color to;
        private final String icon;
        private final float full;
        private double scale = 1;

        /**
         * @param text the words
         * @param from the color where reading starts
         * @param to   the color at the other end
         * @param icon the name of the small picture before the words, or {@code null}
         * @param size the size of the letters at full size
         */
        ComicKey(String text, Color from, Color to, String icon, float size) {
            super(text);
            this.from = from;
            this.to = to;
            this.icon = icon;
            this.full = size;
            setForeground(INK);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setScale(1);
        }

        /**
         * @return the words as they are drawn, in capital letters
         */
        String label() {
            return getText().toUpperCase(Locale.ROOT);
        }

        /**
         * Makes the button and its letters smaller or back to full size.
         *
         * @param share 1 for the full size, less for a smaller button
         */
        public void setScale(double share) {
            scale = share;
            setFont(Theme.Fonts.comicFont((float) (full * share), label()));
            FontMetrics fm = getFontMetrics(getFont());
            int picture = icon == null ? 0 : (int) Math.round(fm.getHeight() * 0.9) + 8;
            // A smaller button also keeps less room beside its words, so its letters can stay bigger.
            setPreferredSize(new Dimension(fm.stringWidth(label()) + picture
                    + (int) Math.round(Math.max(30, 64 * share * share)),
                    (int) Math.max(52 * share, fm.getHeight() + 26 * share)));
            revalidate();
            repaint();
        }

        /**
         * @return 1 at full size, less when the button was made smaller
         */
        public double scale() {
            return scale;
        }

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
            boolean over = getModel().isRollover();
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            g2.setPaint(new GradientPaint(0, 0, over ? (leftToRight ? from : to).brighter() : leftToRight ? from : to,
                    w, 0, over ? (leftToRight ? to : from).brighter() : leftToRight ? to : from));
            g2.fill(shape);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke((float) Math.max(3, 4 * scale)));
            g2.draw(shape);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String label = label();
            double picture = icon == null ? 0 : Math.round(fm.getHeight() * 0.9);
            double words = fm.stringWidth(label);
            double start = (w - words - (icon == null ? 0 : picture + 8)) / 2.0;
            double middle = icon == null ? w / 2.0 : leftToRight ? start + picture + 8 + words / 2.0
                    : start + words / 2.0;
            if (icon != null) {
                Theme.drawIcon(g2, icon, leftToRight ? start + picture / 2.0 : start + words + 8 + picture / 2.0,
                        h / 2.0, picture);
            }
            Theme.Comic.outlinedText(g2, label, getFont(), middle, (h - fm.getHeight()) / 2.0 + fm.getAscent(),
                    Color.WHITE, (float) Math.max(3, 4 * scale));
            g2.dispose();
        }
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
            return new Dimension(fm.stringWidth(Assets.Texts.directional(text)) + 110, fm.getHeight() + 14);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth() - 5;
            int h = getHeight() - 5;
            // A pink ribbon with a notch cut into each end and an ink line along its top and bottom (F23).
            double cut = h * 0.22;
            Path2D label = new Path2D.Double();
            label.moveTo(0, 1);
            label.lineTo(w, 1);
            label.lineTo(w - cut, h / 2.0);
            label.lineTo(w, h - 1);
            label.lineTo(0, h - 1);
            label.lineTo(cut, h / 2.0);
            label.closePath();
            g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PINK, w, 0, Theme.Brand.DEEP_PINK));
            g2.fill(label);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new Line2D.Double(0, 1, w, 1));
            g2.draw(new Line2D.Double(0, h - 1, w, h - 1));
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
            // White letters with a hard ink shadow down and to the right.
            g2.setColor(INK);
            g2.fill(java.awt.geom.AffineTransform.getTranslateInstance(3, 3.5).createTransformedShape(outline));
            g2.setColor(Color.WHITE);
            g2.fill(outline);
            g2.dispose();
        }
    }

    /**
     * Big comic letters in a color, with a thick ink outline, in the middle of their box.
     */
    private static final class TitleText extends JComponent {

        /** How far the hard shadow of the letters stands to the right and down. */
        private static final int SHADOW_STEP = 3;

        private final String text;
        private final Font font;
        private final Color fill;
        /** The color of a hard shadow under the letters in place of their dark outline, or {@code null}. */
        private final Color shadow;

        /**
         * @param text the words
         * @param size the font size
         * @param fill the color of the letters
         */
        TitleText(String text, float size, Color fill) {
            this(text, size, fill, null);
        }

        /**
         * @param text   the words
         * @param size   the font size
         * @param fill   the color of the letters
         * @param shadow the color of a hard shadow under the letters, which then have no outline; {@code null} for
         *               letters with the dark outline
         */
        TitleText(String text, float size, Color fill, Color shadow) {
            this.text = text;
            this.font = Theme.Fonts.comicFont(size, text);
            this.fill = fill;
            this.shadow = shadow;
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
            if (shadow != null) {
                g2.translate(SHADOW_STEP, SHADOW_STEP);
                g2.setColor(shadow);
                g2.fill(outline);
                g2.translate(-SHADOW_STEP, -SHADOW_STEP);
            } else {
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(outline);
            }
            g2.setColor(fill);
            g2.fill(outline);
            g2.dispose();
        }
    }

    /**
     * The round pink close button in the corner of the page, with a white X, an ink outline and a hard shadow.
     */
    static final class CloseButton extends JButton {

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
     * One award as a card of F23: on the reading side our own icon in a dark round badge with a ring in the award's
     * colour (claw marks for Most Ruthless, a paw with a graduation cap for Big Brain, a cracked die for Unluckiest,
     * paw prints for Marathon); beside it the award's name in its colour, the winner in big comic letters and what they
     * did. The card has a soft tint of its colour and an edge in that colour along its bottom.
     */
    private static final class AwardCard extends JComponent {

        /** The size of the round badge. */
        private static final int BADGE = 108;
        private final Awards.Award award;
        private final Color accent;

        /**
         * @param kind an award
         * @return the colour of that award (F23)
         */
        private static Color colorOf(Awards.Kind kind) {
            return switch (kind) {
                case MOST_RUTHLESS -> new Color(0xFF4D6D);
                case BIG_BRAIN -> new Color(0x22C55E);
                case UNLUCKIEST -> new Color(0x8B5CF6);
                case MARATHON -> new Color(0x2E9BFF);
            };
        }

        /**
         * @param award the award
         */
        AwardCard(Awards.Award award) {
            this.award = award;
            this.accent = colorOf(award.kind());
            setPreferredSize(new Dimension(450, 172));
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
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            boolean light = !Keys.dark();
            double w = getWidth();
            double h = getHeight();
            double edge = 8;
            // The edge in the award's colour under the card, then the card with its soft tint and the ink frame.
            RoundRectangle2D card = new RoundRectangle2D.Double(2, 2, w - 4, h - 4 - edge, 26, 26);
            g2.setColor(accent);
            g2.fill(new RoundRectangle2D.Double(2, 2 + edge, w - 4, h - 4 - edge, 26, 26));
            if (light) {
                g2.setPaint(new GradientPaint(0, 0, Color.WHITE, 0, (float) h, Theme.mix(accent, Color.WHITE, 0.10)));
            } else {
                g2.setPaint(new GradientPaint(0, 0, new Color(0x1C1850), 0, (float) h, new Color(0x0D1336)));
            }
            g2.fill(card);
            g2.setColor(light ? INK : Theme.mix(accent, Color.WHITE, 0.4));
            g2.setStroke(new BasicStroke(2.6f));
            g2.draw(card);

            // The badge on the reading side.
            double cy = (h - edge) / 2.0;
            double cx = rtl ? w - 26 - BADGE / 2.0 : 26 + BADGE / 2.0;
            paintBadge(g2, award.kind(), accent, cx, cy, BADGE);

            // The words beside it.
            double start = 26 + BADGE + 26;
            double width = w - start - 22;
            Color shadow = Theme.alpha(Theme.Brand.LIGHT_PURPLE, light ? 0.45 : 0.6);
            String title = Assets.Texts.get("awards." + award.kind().name()).toUpperCase(Locale.ROOT);
            drawShadowed(g2, title, Theme.Fonts.comicFont(30f, title), accent, shadow, 2, start, cy - 22, width, rtl);
            String winner = winnerText(award).toUpperCase(Locale.ROOT);
            drawShadowed(g2, winner, Theme.Fonts.comicFont(46f, winner), light ? INK : Color.WHITE, shadow, 3, start,
                    cy + 22, width, rtl);
            drawFitted(g2, bubbleText(award), Theme.Fonts.baseFont(19, true), light ? new Color(0x5B4A7A)
                    : new Color(0xC9C2E8), start, cy + 54, width, rtl);
            g2.dispose();
        }

        /**
         * A line in comic letters with a soft shadow down and to the right.
         */
        private void drawShadowed(Graphics2D g2, String text, Font font, Color color, Color shadow, double offset,
                                  double start, double baseline, double maxWidth, boolean rtl) {
            drawFitted(g2, text, font, shadow, start + (rtl ? -offset : offset), baseline + offset, maxWidth, rtl);
            drawFitted(g2, text, font, color, start, baseline, maxWidth, rtl);
        }

        /**
         * Our own icon of an award in its round badge: a dark disc with a ring in the award's colour.
         */
        static void paintBadge(Graphics2D g, Awards.Kind kind, Color accent, double cx, double cy, double size) {
            Graphics2D g2 = (Graphics2D) g.create();
            double r = size / 2.0;
            g2.setColor(accent);
            g2.fill(new java.awt.geom.Ellipse2D.Double(cx - r, cy - r, size, size));
            double inner = r - size * 0.085;
            g2.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy - inner * 0.2), (float) inner,
                    new float[]{0f, 1f}, new Color[]{new Color(0x2E2457), new Color(0x0D0A20)}));
            g2.fill(new java.awt.geom.Ellipse2D.Double(cx - inner, cy - inner, inner * 2, inner * 2));
            double u = inner / 50.0;
            g2.setColor(accent);
            switch (kind) {
                case MOST_RUTHLESS -> {
                    // Three claw marks.
                    g2.setStroke(new BasicStroke((float) (8 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    for (int i = -1; i <= 1; i++) {
                        // Side by side across the slash, the outer ones a little shorter, all inside the ring.
                        double mx = cx + i * 13 * u;
                        double my = cy + i * 13 * u;
                        double e = (19 - Math.abs(i) * 5) * u;
                        g2.draw(new Line2D.Double(mx - e, my + e, mx + e, my - e));
                    }
                }
                case BIG_BRAIN -> {
                    // A paw with a graduation cap.
                    paintPaw(g2, cx, cy + 10 * u, 1.0 * u);
                    Path2D cap = new Path2D.Double();
                    cap.moveTo(cx, cy - 44 * u);
                    cap.lineTo(cx + 30 * u, cy - 32 * u);
                    cap.lineTo(cx, cy - 20 * u);
                    cap.lineTo(cx - 30 * u, cy - 32 * u);
                    cap.closePath();
                    g2.setStroke(new BasicStroke((float) (3.2 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(cap);
                    g2.draw(new Line2D.Double(cx + 22 * u, cy - 29 * u, cx + 22 * u, cy - 15 * u));
                }
                case UNLUCKIEST -> {
                    // A die with a crack.
                    RoundRectangle2D die = new RoundRectangle2D.Double(cx - 26 * u, cy - 26 * u, 52 * u, 52 * u,
                            16 * u, 16 * u);
                    g2.setStroke(new BasicStroke((float) (7 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(die);
                    g2.fill(new java.awt.geom.Ellipse2D.Double(cx - 6 * u, cy - 4 * u, 12 * u, 12 * u));
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke((float) (3.2 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D crack = new Path2D.Double();
                    crack.moveTo(cx - 3 * u, cy - 30 * u);
                    crack.lineTo(cx + 4 * u, cy - 14 * u);
                    crack.lineTo(cx - 6 * u, cy - 2 * u);
                    crack.lineTo(cx + 2 * u, cy + 12 * u);
                    g2.draw(crack);
                    g2.setColor(accent);
                    g2.draw(new Line2D.Double(cx + 30 * u, cy - 38 * u, cx + 36 * u, cy - 45 * u));
                    g2.draw(new Line2D.Double(cx + 38 * u, cy - 30 * u, cx + 46 * u, cy - 34 * u));
                }
                case MARATHON -> {
                    // Paw prints walking up the badge.
                    paintPaw(g2, cx - 24 * u, cy + 24 * u, 0.5 * u);
                    paintPaw(g2, cx - 4 * u, cy + 2 * u, 0.5 * u);
                    paintPaw(g2, cx + 22 * u, cy - 22 * u, 0.5 * u);
                }
            }
            g2.dispose();
        }

        /**
         * A paw: the big pad and four toes, in the current colour.
         */
        private static void paintPaw(Graphics2D g2, double cx, double cy, double u) {
            g2.fill(new java.awt.geom.Ellipse2D.Double(cx - 20 * u, cy - 6 * u, 40 * u, 32 * u));
            double[][] toes = {{-27, -14}, {-12, -28}, {6, -28}, {21, -14}};
            for (double[] toe : toes) {
                g2.fill(new java.awt.geom.Ellipse2D.Double(cx + toe[0] * u - 3 * u, cy + toe[1] * u - 6 * u, 12 * u,
                        15 * u));
            }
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
