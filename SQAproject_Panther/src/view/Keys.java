package view;

import javax.swing.*;
import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * The comic keys shared by the Settings, New Game, test panel and question screens: round keys with a dark outline
 * that stand on a side in a deeper color, so they look raised and press down when chosen; a raised push button with
 * comic letters; a white card with a dark frame, a hard shadow and the pink-purple-cyan stripe of the game; and the
 * short neon line under a title. In the dark appearance the faces are dark, the letters light, and an outline that
 * would vanish on the dark background takes the key's own color.
 */
final class Keys {

    /** How far a raised key stands above its side. */
    static final int DEPTH = 4;
    /** The colors of the stripe of the game: pink, purple, cyan. */
    static final Color[] STRIPE = {Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN};

    /**
     * Only static helpers and nested classes; no objects of this class are created.
     */
    private Keys() {
    }

    /**
     * @return {@code true} in the dark appearance
     */
    static boolean dark() {
        return Theme.mode() == Theme.Mode.DARK;
    }

    /**
     * @return the face of a key or a field: white, or dark in the dark appearance
     */
    static Color face() {
        return dark() ? Theme.surfaceHighlight() : Color.WHITE;
    }

    /**
     * @return the letters on a key or a field: dark ink, or light in the dark appearance
     */
    static Color text() {
        return dark() ? Theme.text() : Theme.Comic.inkColor();
    }

    /**
     * @param accent the key's own color
     * @return the outline of a key: dark ink, or the key's own color in the dark appearance
     */
    static Color outline(Color accent) {
        return dark() ? accent : Theme.Comic.inkColor();
    }

    /**
     * Paints a raised key or field over the whole component, leaving {@link #DEPTH} pixels at the bottom for its side:
     * the side in its color, the face, a tinted box behind an arrow button if there is one, and the outline.
     *
     * @param g2    the graphics
     * @param c     the component
     * @param side  the color of the side under the key
     * @param tint  the color behind the arrow button, or {@code null}
     * @param arrow where the arrow button is, or {@code null}
     * @param pill  {@code true} for fully round ends, {@code false} for rounded corners
     */
    static void paintKey(Graphics2D g2, JComponent c, Color side, Color tint, Rectangle arrow, boolean pill) {
        paintKey(g2, c, side, tint, arrow, pill, face(), outline(side));
    }

    /**
     * Paints a raised key or field with a given face and outline, for a part of the game that keeps its light colors
     * in both appearances (the test panel).
     *
     * @param g2       the graphics
     * @param c        the component
     * @param side     the color of the side under the key
     * @param tint     the color behind the arrow button, or {@code null}
     * @param arrow    where the arrow button is, or {@code null}
     * @param pill     {@code true} for fully round ends, {@code false} for rounded corners
     * @param keyFace  the face of the key
     * @param line     the outline
     */
    static void paintKey(Graphics2D g2, JComponent c, Color side, Color tint, Rectangle arrow, boolean pill,
                         Color keyFace, Color line) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double w = c.getWidth() - 3;
        double h = c.getHeight() - DEPTH - 3;
        double arc = pill ? h : 14;
        RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + DEPTH, w, h, arc, arc);
        g2.setColor(c.isEnabled() ? side : Theme.mix(side, keyFace, 0.35));
        g2.fill(under);
        g2.setColor(line);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(under);
        RoundRectangle2D key = new RoundRectangle2D.Double(1.5, 1.5, w, h, arc, arc);
        g2.setColor(keyFace);
        g2.fill(key);
        if (tint != null && arrow != null) {
            Shape clip = g2.getClip();
            g2.clip(key);
            boolean ltr = c.getComponentOrientation().isLeftToRight();
            double from = ltr ? arrow.x : 0;
            double to = ltr ? c.getWidth() : arrow.x + arrow.width;
            g2.setColor(tint);
            g2.fill(new Rectangle2D.Double(from, 0, to - from, h + 3));
            g2.setColor(line);
            g2.fill(new Rectangle2D.Double(ltr ? from : to - 2, 0, 2, h + 3));
            g2.setClip(clip);
        }
        g2.setColor(line);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(key);
    }

    /**
     * Draws a small chevron, the arrow of a drop-down.
     *
     * @param g2 the graphics
     * @param cx its middle
     * @param cy its middle
     */
    static void paintChevron(Graphics2D g2, double cx, double cy) {
        paintChevron(g2, cx, cy, 5, 2.5, 3, 2.4f, text());
    }

    /**
     * Paints the larger chevron of the drop-downs of the admin screens and of the settings.
     *
     * @param g2    where to paint
     * @param cx    the middle of the chevron
     * @param cy    the middle of the chevron
     * @param color the color of the chevron
     */
    static void paintLargeChevron(Graphics2D g2, double cx, double cy, Color color) {
        paintChevron(g2, cx, cy, 6, 3, 4, 2.8f, color);
    }

    /**
     * Paints a chevron that points down: two round lines that meet under the middle.
     */
    private static void paintChevron(Graphics2D g2, double cx, double cy, double half, double up, double down,
                                     float width, Color color) {
        Path2D p = new Path2D.Double();
        p.moveTo(cx - half, cy - up);
        p.lineTo(cx, cy + down);
        p.lineTo(cx + half, cy - up);
        g2.setColor(color);
        g2.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(p);
    }

    /**
     * A choice (Dark or Light, On or Off, 2 players, Easy, ...): a round key with an outline, raised on a side in a
     * deeper shade of its color. The chosen key is pressed down onto its side and filled with its bright color; the
     * others keep the face of the keys. A key that cannot be chosen now is faded.
     */
    static final class Chip extends JToggleButton {

        private final Color fill;
        private final Color side;
        /** {@code true} for a smaller key inside a row; chosen, it keeps its place and its size. */
        private final boolean small;

        /**
         * @param text the choice
         * @param fill the face of the chosen key
         * @param side the side under the key
         */
        Chip(String text, Color fill, Color side) {
            this(text, fill, side, false);
        }

        /**
         * @param text  the choice
         * @param fill  the face of the chosen key
         * @param side  the side under the key
         * @param small {@code true} for a smaller key with smaller letters, for a choice inside a row
         */
        Chip(String text, Color fill, Color side, boolean small) {
            super(text);
            this.fill = fill;
            this.side = side;
            this.small = small;
            setFont(small ? Theme.Fonts.SMALL : Theme.Fonts.BOLD);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(small ? BorderFactory.createEmptyBorder(3, 12, 3 + DEPTH, 12)
                    : BorderFactory.createEmptyBorder(7, 18, 7 + DEPTH, 18));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            // Room so the label is never cut when Windows enlarges the screen (see Theme.textSlack).
            size.width += Theme.textSlack(getFontMetrics(getFont()), getText());
            return size;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isSelected();
            boolean enabled = isEnabled();
            double w = getWidth() - 3;
            double h = getHeight() - DEPTH - 3;
            // A pressed key sits down on its side; the others stand on it. A small key that is chosen stays level
            // with its neighbours and as tall as they are: its face covers its side.
            boolean level = on && small;
            double top = on && !small ? 1.5 + DEPTH : 1.5;
            if (level) {
                h += DEPTH;
            }
            Color line = on ? Theme.Comic.inkColor() : outline(fill);
            if (!enabled) {
                line = Theme.mix(line, face(), 0.45);
            }
            if (!on) {
                RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + DEPTH, w, h, h, h);
                g2.setColor(enabled ? side : Theme.mix(side, face(), 0.3));
                g2.fill(under);
                g2.setColor(line);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(under);
            }
            RoundRectangle2D key = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
            Color faceColor = face();
            if (!on && enabled && getModel().isRollover()) {
                faceColor = Theme.mix(fill, faceColor, 0.25);
            }
            g2.setColor(on ? fill : faceColor);
            g2.fill(key);
            g2.setColor(line);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(key);
            g2.setFont(getFont());
            Color letters = on ? Theme.Brand.INK : text();
            g2.setColor(enabled ? letters : Theme.mix(letters, face(), 0.5));
            // Centered on the letters really drawn, so tall Hebrew and Arabic letters are never cut.
            String label = getText();
            // The words of a small chosen key stay on the line of its neighbours' words.
            double y = top + (level ? h - DEPTH : h) / 2;
            if (!label.isEmpty()) {
                y -= new TextLayout(label, getFont(), g2.getFontRenderContext()).getBounds().getCenterY();
            }
            // A star or a note in the words is taken from a font that has it (Windows' letters have none).
            Theme.Fonts.drawMixed(g2, label, (float) (1.5 + (w - Theme.Fonts.mixedWidth(g2, label)) / 2), (float) y);
            g2.dispose();
        }
    }

    /**
     * A switch with its caption in one pill, for an extra that stays off until the user turns it on. Off, the pill has
     * a dashed purple outline; on, the outline is solid, the face is light purple and the knob has slid to the other
     * end. The switch is where reading starts, the caption after it.
     */
    static final class Toggle extends JToggleButton {

        private static final int TRACK_WIDTH = 44;
        private static final int TRACK_HEIGHT = 24;
        /** Space around the switch and the caption inside the pill. */
        private static final int PAD = 9;
        private static final int GAP = 10;
        /** {@code true} for a switch inside a bar: no frame of its own, its words first and then the switch. */
        private boolean inBar;

        /**
         * Makes this a switch that sits inside a bar: the words, then the switch, without a frame around them.
         *
         * @return this switch
         */
        Toggle inBar() {
            inBar = true;
            return this;
        }

        /**
         * @param text the caption
         */
        Toggle(String text) {
            super(text);
            setFont(Theme.Fonts.BOLD);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            if (inBar) {
                return new Dimension(fm.stringWidth(getText()) + Theme.textSlack(fm, getText()) + BAR_GAP + BAR_TRACK_WIDTH,
                        Math.max(BAR_TRACK_HEIGHT, fm.getHeight()));
            }
            int width = PAD + TRACK_WIDTH + GAP + fm.stringWidth(getText()) + Theme.textSlack(fm, getText()) + 2 * PAD;
            return new Dimension(width, Math.max(TRACK_HEIGHT, fm.getHeight()) + 2 * PAD);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean on = isSelected();
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            if (inBar) {
                paintInBar(g2, on, leftToRight);
                g2.dispose();
                return;
            }
            double w = getWidth() - 3;
            double h = getHeight() - 3;
            RoundRectangle2D pill = new RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
            g2.setColor(on ? Theme.mix(Theme.Brand.PURPLE, face(), 0.12) : face());
            g2.fill(pill);
            g2.setColor(on ? Theme.Brand.PURPLE : Theme.mix(Theme.Brand.PURPLE, face(), 0.7));
            g2.setStroke(on ? new BasicStroke(2.5f) : new BasicStroke(2.5f, BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND, 1f, new float[] {6f, 6f}, 0f));
            g2.draw(pill);

            // The switch: a short track with a round knob, at the off end or at the on end.
            double trackX = leftToRight ? PAD : getWidth() - PAD - TRACK_WIDTH;
            double trackY = (getHeight() - TRACK_HEIGHT) / 2.0;
            RoundRectangle2D track = new RoundRectangle2D.Double(trackX, trackY, TRACK_WIDTH, TRACK_HEIGHT,
                    TRACK_HEIGHT, TRACK_HEIGHT);
            g2.setColor(on ? Theme.Brand.PURPLE : Theme.mix(text(), face(), 0.22));
            g2.fill(track);
            g2.setColor(outline(Theme.Brand.PURPLE));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(track);
            double knob = TRACK_HEIGHT - 7;
            boolean atEnd = on == leftToRight;
            double knobX = atEnd ? trackX + TRACK_WIDTH - knob - 3.5 : trackX + 3.5;
            java.awt.geom.Ellipse2D circle = new java.awt.geom.Ellipse2D.Double(knobX, trackY + 3.5, knob, knob);
            g2.setColor(Color.WHITE);
            g2.fill(circle);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(circle);

            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String label = getText();
            g2.setColor(text());
            double y = getHeight() / 2.0;
            if (!label.isEmpty()) {
                y -= new TextLayout(label, getFont(), g2.getFontRenderContext()).getBounds().getCenterY();
            }
            double x = leftToRight ? trackX + TRACK_WIDTH + GAP : trackX - GAP - fm.stringWidth(label);
            g2.drawString(label, (float) x, (float) y);
            g2.dispose();
        }

        /** The switch inside the bar beside the board, as in the agreed picture: 64 by 34 with a 3 px ink line. */
        private static final int BAR_TRACK_WIDTH = 64;
        private static final int BAR_TRACK_HEIGHT = 34;
        private static final int BAR_GAP = 10;

        /**
         * The switch inside a bar, as in the agreed picture of the bar beside the board: the words, then the track
         * with an ink line around it; the track is grey when it is off and purple to pink when it is on, with the
         * white knob at its far end.
         */
        private void paintInBar(Graphics2D g2, boolean on, boolean leftToRight) {
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String label = getText();
            boolean enabled = isEnabled();
            Color ink = enabled ? Theme.Comic.inkColor() : Theme.mix(Theme.Comic.inkColor(), face(), 0.45);
            double trackX = leftToRight ? getWidth() - BAR_TRACK_WIDTH : 0;
            double trackY = (getHeight() - BAR_TRACK_HEIGHT) / 2.0;
            g2.setColor(ink);
            double y = getHeight() / 2.0;
            if (!label.isEmpty()) {
                y -= new TextLayout(label, getFont(), g2.getFontRenderContext()).getBounds().getCenterY();
            }
            g2.drawString(label, (float) (leftToRight ? 0 : getWidth() - fm.stringWidth(label)), (float) y);
            RoundRectangle2D track = new RoundRectangle2D.Double(trackX + 1.5, trackY + 1.5, BAR_TRACK_WIDTH - 3,
                    BAR_TRACK_HEIGHT - 3, BAR_TRACK_HEIGHT - 3, BAR_TRACK_HEIGHT - 3);
            if (on) {
                g2.setPaint(new GradientPaint((float) trackX, 0, new Color(0x8B5CF6), (float) (trackX + BAR_TRACK_WIDTH),
                        0, new Color(0xFF4FB8)));
            } else {
                g2.setColor(dark() ? Theme.mix(text(), face(), 0.22) : new Color(0xE5E7EB));
            }
            g2.fill(track);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(track);
            // The knob: 22 across with a 2 px ink line, 3 from the inside of the track's line.
            boolean atEnd = on == leftToRight;
            double knobX = atEnd ? trackX + 3 + 31 : trackX + 3 + 3;
            java.awt.geom.Ellipse2D circle = new java.awt.geom.Ellipse2D.Double(knobX + 1, trackY + 3 + 3 + 1, 24, 24);
            g2.setColor(Color.WHITE);
            g2.fill(circle);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(circle);
        }
    }

    /**
     * A key of the bar beside the board, as in the agreed picture of the 3D board: a white pill with a 3 px ink line
     * that stands on its ink shadow; the chosen one is lilac.
     */
    static final class BarKey extends JToggleButton {

        private static final int SHADOW = 4;
        private final int padX;
        private final int padY;

        /**
         * @param text  the words on the key
         * @param size  the size of its letters
         * @param padX  the room left and right of the words
         * @param padY  the room above and under the words
         */
        BarKey(String text, float size, int padX, int padY) {
            super(text);
            this.padX = padX;
            this.padY = padY;
            setFont(Theme.Fonts.baseFont(size, true));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(getText()) + Theme.textSlack(fm, getText()) + 2 * padX + 6,
                    fm.getHeight() + 2 * padY + 6 + SHADOW);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            double w = getWidth() - 3;
            double h = getHeight() - SHADOW - 3;
            boolean down = getModel().isArmed() && getModel().isPressed();
            double top = down ? 1.5 + SHADOW - 1 : 1.5;
            g2.setColor(ink);
            g2.fill(new RoundRectangle2D.Double(1.5, 1.5 + SHADOW, w, h, h, h));
            g2.setStroke(new BasicStroke(3f));
            g2.draw(new RoundRectangle2D.Double(1.5, 1.5 + SHADOW, w, h, h, h));
            RoundRectangle2D key = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
            g2.setColor(isSelected() ? new Color(0xC4B5FD) : dark() ? face() : Color.WHITE);
            g2.fill(key);
            g2.setColor(ink);
            g2.draw(key);
            g2.setFont(getFont());
            String label = getText();
            g2.setColor(isSelected() ? Theme.Brand.INK : text());
            double y = top + h / 2;
            if (!label.isEmpty()) {
                y -= new TextLayout(label, getFont(), g2.getFontRenderContext()).getBounds().getCenterY();
            }
            // A star or a note in the words is taken from a font that has it (Windows' letters have none).
            Theme.Fonts.drawMixed(g2, label, (float) (1.5 + (w - Theme.Fonts.mixedWidth(g2, label)) / 2), (float) y);
            g2.dispose();
        }
    }

    /**
     * A small switch between two words in one pill, for example "Person" and "CPU": the chosen word has the color, the
     * other is plain. A click on a word chooses it.
     */
    static final class TwoWay extends JComponent {

        private final String first;
        private final String second;
        private final Color fill;
        private boolean secondChosen;
        private Runnable onChange = () -> { };

        /**
         * @return what it says when it is read aloud: its name and the word chosen now
         */
        String spoken() {
            String name = getAccessibleContext().getAccessibleName();
            String chosen = secondChosen ? second : first;
            return (name != null && !name.isBlank() ? name : first + " / " + second) + ": " + chosen;
        }

        /**
         * @param first  the word chosen at the start
         * @param second the other word
         * @param fill   the face of the chosen word
         */
        TwoWay(String first, String second, Color fill) {
            this.first = first;
            this.second = second;
            this.fill = fill;
            setOpaque(false);
            setFont(Theme.Fonts.SMALL.deriveFont(11.5f));
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mousePressed(java.awt.event.MouseEvent e) {
                    boolean onFirstHalf = e.getX() < firstWidth() == getComponentOrientation().isLeftToRight();
                    choose(!onFirstHalf);
                }
            });
            addKeyListener(new java.awt.event.KeyAdapter() {
                @Override
                public void keyPressed(java.awt.event.KeyEvent e) {
                    if (e.getKeyCode() == java.awt.event.KeyEvent.VK_SPACE
                            || e.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
                        choose(!secondChosen);
                    }
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent e) {
                    repaint();
                }

                @Override
                public void focusLost(java.awt.event.FocusEvent e) {
                    repaint();
                }
            });
        }

        /**
         * The user chose a word: tells the listener if that changes the choice.
         *
         * @param secondWord {@code true} for the second word
         */
        void choose(boolean secondWord) {
            if (secondWord == secondChosen || !isEnabled()) {
                return;
            }
            secondChosen = secondWord;
            Assets.Sound.play(Assets.Sound.Effect.CLICK);
            repaint();
            onChange.run();
        }

        /**
         * Shows a choice without telling the listener.
         *
         * @param secondWord {@code true} to show the second word as chosen
         */
        void showChoice(boolean secondWord) {
            secondChosen = secondWord;
            repaint();
        }

        /**
         * Lets reading aloud describe the switch: a toggle with the name it was given and the chosen word as its value.
         */
        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.TOGGLE_BUTTON;
                    }

                    @Override
                    public String getAccessibleDescription() {
                        return secondChosen ? second : first;
                    }
                };
            }
            return accessibleContext;
        }

        /**
         * @return {@code true} if the second word is chosen
         */
        boolean secondChosen() {
            return secondChosen;
        }

        /**
         * @param handler called after the user changed the choice
         */
        void setOnChange(Runnable handler) {
            onChange = handler;
        }

        /**
         * @return the width of the half with the first word
         */
        private int firstWidth() {
            FontMetrics fm = getFontMetrics(getFont());
            int half = fm.stringWidth(first) + 14;
            return getComponentOrientation().isLeftToRight() ? half : getWidth() - half;
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(first) + fm.stringWidth(second) + 28 + 3, fm.getHeight() + 6);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean leftToRight = getComponentOrientation().isLeftToRight();
            double w = getWidth() - 3;
            double h = getHeight() - 3;
            RoundRectangle2D pill = new RoundRectangle2D.Double(1.5, 1.5, w, h, h, h);
            g2.setColor(face());
            g2.fill(pill);
            // The half of the chosen word is filled; the pill clips it to a round end.
            int split = firstWidth();
            boolean fillLeft = secondChosen != leftToRight;
            Shape clip = g2.getClip();
            g2.clip(pill);
            g2.setColor(fill);
            if (fillLeft) {
                g2.fillRect(0, 0, split, getHeight());
            } else {
                g2.fillRect(split, 0, getWidth() - split, getHeight());
            }
            g2.setClip(clip);
            g2.setColor(isFocusOwner() ? Theme.Brand.PURPLE : outline(fill));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(pill);
            g2.draw(new java.awt.geom.Line2D.Double(split, 2, split, getHeight() - 2));

            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String left = leftToRight ? first : second;
            String right = leftToRight ? second : first;
            float y = (float) ((getHeight() + fm.getAscent() - fm.getDescent()) / 2.0);
            g2.setColor(wordColor(fillLeft));
            g2.drawString(left, (float) ((split - fm.stringWidth(left)) / 2.0 + 1), y);
            g2.setColor(wordColor(!fillLeft));
            g2.drawString(right, (float) (split + (getWidth() - split - fm.stringWidth(right)) / 2.0 - 1), y);
            g2.dispose();
        }

        /**
         * @param chosen {@code true} if the word is the chosen one
         * @return the color of its letters: dark on the color, plain otherwise, paler while the switch is off
         */
        private Color wordColor(boolean chosen) {
            Color letters = chosen ? Theme.Brand.INK : text();
            return isEnabled() ? letters : Theme.mix(letters, face(), 0.45);
        }
    }

    /**
     * A push button in comic letters: a round key in two colors with a dark outline, raised on a side in a deeper
     * shade, that presses down while it is held. A button that cannot be pressed now keeps its colors, a little paler.
     */
    static final class Push extends JButton {

        /** Soft glitter on the face: 0 for none, 1 for small stars, 2 for small rounds. */
        private int glitter;

        /**
         * @param kind 0 for no glitter, 1 for small stars, 2 for small rounds
         * @return this key
         */
        Push glitter(int kind) {
            glitter = kind;
            repaint();
            return this;
        }

        private Color from;
        private Color to;
        private Color side;
        private float size;
        /** The color in the middle of the face, or {@code null} for a face that runs from one color to the other. */
        private Color middle;
        /** The color of the letters. */
        private Color letters = Color.WHITE;
        /** {@code true} for a play triangle before the label. */
        private boolean play;

        /** {@code true} for the triangle after the label in reading order, as on NEXT. */
        private boolean playAfter;
        /** {@code true} for a triangle that points back, as on Back. */
        private boolean playBack;
        /**
         * Draws a play triangle before the label, as on Continue.
         */
        void showPlay() {
            play = true;
            revalidate();
            repaint();
        }

        /**
         * Draws a triangle after the label, pointing on, as on NEXT.
         */
        void showNextArrow() {
            playAfter = true;
            playBack = false;
            showPlay();
        }

        /**
         * Draws a triangle before the label, pointing back, as on Back.
         */
        void showBackArrow() {
            playAfter = false;
            playBack = true;
            showPlay();
        }

        /** The color of a round dot before the label, as on a key that records; {@code null} for no dot. */
        private Color dot;

        /**
         * Shows a round dot before the label, or takes it away.
         *
         * @param color the color of the dot, or {@code null} for no dot
         */
        void showDot(Color color) {
            dot = color;
            revalidate();
            repaint();
        }

        /**
         * Gives the key other colors, for a key whose color says what is chosen.
         *
         * @param start its face where reading starts
         * @param end   its face at the other end
         * @param under the side under the key
         */
        void setColors(Color start, Color end, Color under) {
            from = start;
            to = end;
            side = under;
            repaint();
        }

        /**
         * @param color the color of the letters, for a key with a light face (white by default)
         */
        void setLetterColor(Color color) {
            letters = color;
            repaint();
        }

        /**
         * Gives the face a third color in its middle, as on the stripe of the game: pink, purple, cyan.
         *
         * @param middle the color in the middle of the face, or {@code null} for none
         */
        void setMiddle(Color middle) {
            this.middle = middle;
            repaint();
        }

        /**
         * @return the color in the middle of the face, or {@code null} if the face has two colors
         */
        Color middle() {
            return middle;
        }

        /**
         * @param text the label
         * @param from the color of the face where reading starts
         * @param to   its color at the other end
         * @param side the side under the key
         * @param size the size of the letters
         */
        Push(String text, Color from, Color to, Color side, float size) {
            super(text);
            this.from = from;
            this.to = to;
            this.side = side;
            this.size = size;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            int pad = Math.round(size * 0.35f);
            setBorder(BorderFactory.createEmptyBorder(pad, Math.round(size * 1.1f), pad + DEPTH,
                    Math.round(size * 1.1f)));
            addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
        }

        /**
         * @return the size of the letters of the key
         */
        float letterSize() {
            return size;
        }

        /**
         * Gives the key letters of another size, with the room around them that goes with it: for a row of keys
         * that has to fit a narrow place.
         *
         * @param lettersSize the new size of the letters
         */
        void setLetterSize(float lettersSize) {
            if (lettersSize == size) {
                return;
            }
            size = lettersSize;
            int pad = Math.round(size * 0.35f);
            setBorder(BorderFactory.createEmptyBorder(pad, Math.round(size * 1.1f), pad + DEPTH,
                    Math.round(size * 1.1f)));
        }

        /**
         * @param lettersSize a size of letters
         * @return how wide the key would be with letters of that size
         */
        int widthAt(float lettersSize) {
            FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(lettersSize, getText()));
            return 2 * Math.round(lettersSize * 1.1f) + fm.stringWidth(getText()) + Theme.textSlack(fm, getText())
                    + (play || dot != null ? Math.round(lettersSize * 1.1f) : 0);
        }

        /**
         * @return the font of the label: comic letters, or a bold font for scripts the comic font does not have
         */
        private Font letters() {
            return Theme.Fonts.comicFont(size, getText());
        }

        @Override
        public Dimension getPreferredSize() {
            if (isPreferredSizeSet()) {
                return super.getPreferredSize();
            }
            Insets in = getInsets();
            FontMetrics fm = getFontMetrics(letters());
            return new Dimension(in.left + in.right + fm.stringWidth(getText()) + Theme.textSlack(fm, getText())
                    + (play || dot != null ? Math.round(size * 1.1f) : 0), in.top + in.bottom + fm.getAscent());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean enabled = isEnabled();
            boolean down = enabled && getModel().isArmed() && getModel().isPressed();
            double w = getWidth() - 3;
            double h = getHeight() - DEPTH - 3;
            double top = down ? 1.5 + DEPTH : 1.5;
            Color ink = Theme.Comic.inkColor();
            Color a = enabled ? from : Theme.mix(from, Color.WHITE, 0.6);
            Color b = enabled ? to : Theme.mix(to, Color.WHITE, 0.6);
            if (!down) {
                RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + DEPTH, w, h, h, h);
                g2.setColor(enabled ? side : Theme.mix(side, Color.WHITE, 0.6));
                g2.fill(under);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(under);
            }
            RoundRectangle2D key = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
            boolean ltr = getComponentOrientation().isLeftToRight();
            Color start = ltr ? a : b;
            Color end = ltr ? b : a;
            if (enabled && getModel().isRollover() && !down) {
                start = Theme.mix(Color.WHITE, start, 0.15);
                end = Theme.mix(Color.WHITE, end, 0.15);
            }
            if (middle == null) {
                g2.setPaint(new GradientPaint(1.5f, 0, start, (float) (1.5 + w), 0, end));
            } else {
                Color between = enabled ? middle : Theme.mix(middle, Color.WHITE, 0.6);
                if (enabled && getModel().isRollover() && !down) {
                    between = Theme.mix(Color.WHITE, between, 0.15);
                }
                g2.setPaint(new LinearGradientPaint(1.5f, 0, (float) (1.5 + w), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{start, between, end}));
            }
            g2.fill(key);
            if (glitter > 0) {
                // Soft glitter on the face: small stars (1) or small rounds (2), always in the same places.
                java.awt.Shape before = g2.getClip();
                g2.clip(key);
                java.util.Random spots = new java.util.Random(glitter * 97L + getText().length());
                int count = Math.max(6, (int) (w / 16));
                for (int i = 0; i < count; i++) {
                    double sx = 1.5 + 10 + spots.nextDouble() * (w - 20);
                    double sy = top + 3 + spots.nextDouble() * (h - 6);
                    double r = 1.6 + spots.nextDouble() * 2.6;
                    g2.setColor(new Color(255, 255, 255, 70 + spots.nextInt(90)));
                    if (glitter == 1) {
                        java.awt.geom.Path2D star = new java.awt.geom.Path2D.Double();
                        star.moveTo(sx, sy - r);
                        star.quadTo(sx, sy, sx + r, sy);
                        star.quadTo(sx, sy, sx, sy + r);
                        star.quadTo(sx, sy, sx - r, sy);
                        star.quadTo(sx, sy, sx, sy - r);
                        g2.fill(star);
                    } else {
                        g2.fill(new java.awt.geom.Ellipse2D.Double(sx - r * 0.55, sy - r * 0.55, r * 1.1, r * 1.1));
                    }
                }
                g2.setClip(before);
            }
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(key);
            Font font = letters();
            FontMetrics fm = g2.getFontMetrics(font);
            // A label that is longer than its key (a long word of a language, the time of a recording beside its
            // dot) is written a little smaller, so it always stays inside the key.
            double room = w - size * 1.5 - (dot != null ? size * 1.14 : 0) - (play ? size * 1.1 : 0);
            double written = fm.stringWidth(getText());
            if (written > room && room > 20) {
                font = font.deriveFont((float) Math.max(font.getSize2D() * 0.7, font.getSize2D() * room / written));
                fm = g2.getFontMetrics(font);
            }
            double baseline = top + (h + fm.getAscent() - fm.getDescent()) / 2.0;
            double middle = 1.5 + w / 2.0;
            if (play) {
                // The triangle before or after the label in reading order, pointing on (Next, Continue) or back
                // (Back), in the color of the letters.
                double tri = size * 0.62;
                double textWidth = fm.stringWidth(getText());
                double gap = size * 0.48;
                double left = middle - (textWidth + tri + gap) / 2.0;
                // In the order of the screen: is the triangle on the left of the label?
                boolean triangleLeft = ltr != playAfter;
                double tx = triangleLeft ? left : left + textWidth + gap;
                double ty = baseline - fm.getAscent() * 0.42;
                // Pointing right: on in left-to-right reading, back in right-to-left reading.
                boolean pointsRight = ltr != playBack;
                java.awt.geom.Path2D shape = new java.awt.geom.Path2D.Double();
                if (pointsRight) {
                    shape.moveTo(tx, ty - tri / 2);
                    shape.lineTo(tx + tri * 0.9, ty);
                    shape.lineTo(tx, ty + tri / 2);
                } else {
                    shape.moveTo(tx + tri * 0.9, ty - tri / 2);
                    shape.lineTo(tx, ty);
                    shape.lineTo(tx + tri * 0.9, ty + tri / 2);
                }
                shape.closePath();
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(size / 9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(shape);
                g2.setColor(letters);
                g2.fill(shape);
                middle = triangleLeft ? left + tri + gap + textWidth / 2.0 : left + textWidth / 2.0;
            }
            if (dot != null) {
                // The dot stands before the label in reading order, as high as the middle of the letters.
                double wide = size * 0.72;
                double textWidth = fm.stringWidth(getText());
                double gap = size * 0.42;
                double left = middle - (textWidth + wide + gap) / 2.0;
                double dx = ltr ? left : left + textWidth + gap;
                java.awt.geom.Ellipse2D round = new java.awt.geom.Ellipse2D.Double(dx, baseline - fm.getAscent() * 0.42 - wide / 2, wide, wide);
                g2.setColor(dot);
                g2.fill(round);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(size / 9f));
                g2.draw(round);
                middle = ltr ? left + wide + gap + textWidth / 2.0 : left + textWidth / 2.0;
            }
            // Light letters get a dark outline; dark letters on a light face only a thin one.
            Theme.Comic.outlinedText(g2, getText(), font, middle, baseline, letters,
                    letters.equals(Color.WHITE) ? size / 9f : size / 22f);
            g2.dispose();
        }
    }

    static Dimension pillSize(JComponent part, String text) {
        return pillSize(part, text, 14);
    }

    /**
     * @param part a pill
     * @param text its words
     * @param size the size of its letters
     * @return its size: its words with room around them, the ink line and the shadow; the words get a little room
     *         to spare, so the pills of one row fit their row
     */
    static Dimension pillSize(JComponent part, String text, float size) {
        FontMetrics fm = part.getFontMetrics(Theme.Fonts.baseFont(size, true));
        int spare = text.isEmpty() ? 0 : (int) Math.ceil(fm.stringWidth(text) * 0.03) + 2;
        return new Dimension(fm.stringWidth(text) + spare + 24 + 5, fm.getHeight() + 8 + 5 + 2);
    }

    /**
     * @param text the words of the pill
     * @param fill its face, or {@code null} for a white pill
     * @return a pill that only shows something, such as the level of a question: filled with its
     *         color (or white), with an ink line and a shadow
     */
    static JComponent pill(String text, Color fill) {
        JLabel pill = new JLabel(text) {
            @Override
            public Dimension getPreferredSize() {
                return pillSize(this, getText());
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                Color fill = (Color) getClientProperty("fill");
                paintPill(g2, this, getText(), fill != null, fill);
                g2.dispose();
            }
        };
        pill.putClientProperty("fill", fill);
        return pill;
    }

    /**
     * Paints a pill with its words in the middle.
     *
     * @param g2      where to paint
     * @param part    the pill
     * @param text    its words
     * @param on      {@code true} when it is chosen
     * @param fill    its face when it is chosen
     */
    static void paintPill(Graphics2D g2, JComponent part, String text, boolean on, Color fill) {
        paintPill(g2, part, text, on, fill, 14);
    }

    /**
     * Paints a pill with its words in the middle, in letters of a size.
     */
    static void paintPill(Graphics2D g2, JComponent part, String text, boolean on, Color fill, 
                              float size) {
        ComicLook.paintPill(g2, part.getWidth(), part.getHeight(), on, fill);
        Font font = Theme.Fonts.baseFont(size, true);
        g2.setFont(font);
        Color letters = on ? Theme.Brand.INK : text();
        g2.setColor(letters);
        double y = (part.getHeight() - 2) / 2.0;
        if (!text.isEmpty()) {
            y -= new TextLayout(text, font, g2.getFontRenderContext()).getBounds().getCenterY();
        }
        Theme.Fonts.drawMixed(g2, text, (float) ((part.getWidth() - Theme.Fonts.mixedWidth(g2, text)) / 2.0),
                (float) y);
    }

    /**
     * The comic look of the pills and of some keys and titles: their colors and sizes, and how each is drawn.
     */
    static final class ComicLook {
        /** The small captions and quiet lines. */
        static final Color LABEL = new Color(0x5B5480);
        /** The soft lilac of shadows, rings and chosen pills. */
        static final Color LILAC = new Color(0xC4B5FD);
        /** The shadow under a pill that is not chosen. */
        static final Color PILL_SHADOW = new Color(0xD9D3F0);
        /** The two colors of each kind of key, from where reading starts to the other end. */
        static final Color[] PINK = {new Color(0xFF4FB8), new Color(0x8B5CF6)};
        static final Color[] BLUE = {new Color(0x2CE5FF), new Color(0x2E9BFF)};
        static final Color[] GREEN = {new Color(0x22C55E), new Color(0x16A34A)};
        static final Color[] RED = {new Color(0xFF4D6D), new Color(0xE11D48)};
        static final Color[] PURPLE = {new Color(0xA78BFA), new Color(0x7B3FE4)};
        static final Color[] GOLD = {new Color(0xFFD23F), new Color(0xF59E0B)};
        /** The face of a pill by the level it names. */
        static final Color EASY = new Color(0xBBF7D0);
        static final Color MEDIUM = new Color(0xFDE68A);
        static final Color HARD = new Color(0xFECACA);

        /**
         * The size of a key in the comic look.
         *
         * @param height  its height with its line, without its shadow
         * @param letters the size of its comic letters
         * @param corner  the radius of its corners
         * @param line    the width of its ink line
         * @param shadow  how far its ink shadow falls under it
         * @param spacing the room between its letters, in pixels
         */
        record Key(int height, float letters, double corner, double line, double shadow, double spacing) {

            /**
             * @return the height of the key with its shadow
             */
            int full() {
                return height + (int) Math.ceil(shadow);
            }
        }

        /** The key inside a card of the first screen. */
        static final Key CARD = new Key(44, 21f, 14, 3, 5, 1);
        /** The smaller key next to other parts, such as ROLL DICE next to the dice. */
        static final Key SMALL = new Key(38, 19f, 12, 2.5, 4, 1);
        /** The back key and the GUEST tag in the top corner. */
        static final Key TAG = new Key(32, 17f, 10, 2, 0, 0.5);

        private ComicLook() {
        }

        /**
         * @param size    the size of the letters
         * @param text    the words they will show
         * @param spacing the room between the letters, in pixels
         * @return the comic letters, with that room between them
         */
        static Font comic(float size, String text, double spacing) {
            Font font = Theme.Fonts.comicFont(size, text);
            return font.deriveFont(java.util.Map.of(java.awt.font.TextAttribute.TRACKING, (float) (spacing / size)));
        }

        /**
         * Paints the body of a key: a face in its two colors with round corners and an ink line, on an ink shadow it
         * sinks onto while it is pressed.
         *
         * @param g2      where to paint
         * @param part    the key, for its size and reading direction
         * @param key     the size of the key
         * @param colors  its two colors
         * @param enabled {@code false} for a paler key that cannot be pressed now
         * @param down    {@code true} while it is pressed
         * @return the face of the key
         */
        static RoundRectangle2D paintKey(Graphics2D g2, JComponent part, Key key, Color[] colors, boolean enabled,
                                         boolean down) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double half = key.line() / 2;
            double w = part.getWidth() - key.line();
            double h = part.getHeight() - key.shadow() - key.line();
            double top = half + (down ? key.shadow() : 0);
            Color ink = Theme.Comic.inkColor();
            if (key.shadow() > 0 && !down) {
                g2.setColor(enabled ? ink : Theme.mix(ink, Color.WHITE, 0.5));
                g2.fill(new RoundRectangle2D.Double(half - half, half + key.shadow() - half, w + key.line(),
                        h + key.line(), key.corner() * 2 + key.line(), key.corner() * 2 + key.line()));
            }
            RoundRectangle2D face = new RoundRectangle2D.Double(half, top, w, h, key.corner() * 2, key.corner() * 2);
            boolean ltr = part.getComponentOrientation().isLeftToRight();
            Color a = enabled ? colors[0] : Theme.mix(colors[0], Color.WHITE, 0.55);
            Color b = enabled ? colors[1] : Theme.mix(colors[1], Color.WHITE, 0.55);
            g2.setPaint(new GradientPaint((float) half, 0, ltr ? a : b, (float) (half + w), 0, ltr ? b : a));
            g2.fill(face);
            g2.setColor(enabled ? ink : Theme.mix(ink, Color.WHITE, 0.5));
            g2.setStroke(new BasicStroke((float) key.line()));
            g2.draw(face);
            return face;
        }

        /**
         * Paints a pill: white with an ink line and a soft shadow, or filled with its color and an ink shadow when it
         * is chosen.
         *
         * @param g2      where to paint
         * @param w       the width of the pill
         * @param h       the height of the pill with its shadow
         * @param on      {@code true} when it is chosen
         * @param color   its face when it is chosen
         */
        static void paintPill(Graphics2D g2, double w, double h, boolean on, Color color) {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color ink = Theme.Comic.inkColor();
            double body = h - 2;
            g2.setColor(on ? ink : dark() ? Theme.mix(ink, face(), 0.5) : PILL_SHADOW);
            g2.fill(new RoundRectangle2D.Double(0, 2, w, body, body, body));
            RoundRectangle2D pill = new RoundRectangle2D.Double(1.25, 1.25, w - 2.5, body - 2.5, body - 2.5,
                    body - 2.5);
            Color fill = on ? color : dark() ? face() : Color.WHITE;
            g2.setColor(fill);
            g2.fill(pill);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(pill);
        }
    }

    /**
     * A card of the game: a white face (dark in the dark appearance) with a dark frame and a hard shadow, and the
     * pink-purple-cyan stripe along its top, down the side where reading starts or down both sides.
     */
    static class StripedCard extends JPanel {

        /** Width of the stripe down the side. */
        private static final int SIDE = 14;
        /** Height of the stripe along the top. */
        private static final int TOP = 9;
        /** How far the hard shadow falls. */
        private static final int SHADOW = 7;

        private final boolean top;
        private final boolean side;
        /** {@code true} for a stripe down both sides, in every language. */
        private final boolean both;
        private final Insets padding;

        /**
         * @param layout  the layout of the card's parts
         * @param top     {@code true} for the stripe along the top
         * @param side    {@code true} for the stripe down the reading side
         * @param padding the room around the parts, inside the frame and the stripes
         */
        StripedCard(LayoutManager layout, boolean top, boolean side, Insets padding) {
            this(layout, top, side, false, padding);
        }

        /**
         * @param layout  the layout of the card's parts
         * @param top     {@code true} for the stripe along the top
         * @param side    {@code true} for the stripe down the reading side
         * @param both    {@code true} for the stripe down both sides, left and right, in every language
         * @param padding the room around the parts, inside the frame and the stripes
         */
        StripedCard(LayoutManager layout, boolean top, boolean side, boolean both, Insets padding) {
            super(layout);
            this.top = top;
            this.side = side || both;
            this.both = both;
            this.padding = padding;
            setOpaque(false);
            applyBorder(true);
        }

        /**
         * Keeps the room for the side stripe on the reading side.
         */
        private void applyBorder(boolean ltr) {
            int stripe = side ? SIDE : 0;
            setBorder(BorderFactory.createEmptyBorder(padding.top + (top ? TOP : 0),
                    padding.left + (ltr || both ? stripe : 0), padding.bottom + SHADOW,
                    padding.right + SHADOW + (!ltr || both ? stripe : 0)));
        }

        @Override
        public void setComponentOrientation(ComponentOrientation o) {
            super.setComponentOrientation(o);
            applyBorder(o.isLeftToRight());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double w = getWidth() - SHADOW - 3;
            double h = getHeight() - SHADOW - 3;
            RoundRectangle2D card = new RoundRectangle2D.Double(1.5, 1.5, w, h, 24, 24);
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(new RoundRectangle2D.Double(1.5 + SHADOW, 1.5 + SHADOW, w, h, 24, 24));
            g2.setColor(dark() ? Theme.surface() : Color.WHITE);
            g2.fill(card);
            Shape clip = g2.getClip();
            g2.clip(card);
            if (side) {
                boolean ltr = getComponentOrientation().isLeftToRight();
                g2.setPaint(new LinearGradientPaint(0, 1.5f, 0, (float) (1.5 + h), new float[]{0f, 0.5f, 1f}, STRIPE));
                if (both || ltr) {
                    g2.fill(new Rectangle2D.Double(1.5, 1.5, SIDE, h));
                }
                if (both || !ltr) {
                    g2.fill(new Rectangle2D.Double(1.5 + w - SIDE, 1.5, SIDE, h));
                }
            }
            if (top) {
                g2.setPaint(new LinearGradientPaint(1.5f, 0, (float) (1.5 + w), 0, new float[]{0f, 0.5f, 1f}, STRIPE));
                g2.fill(new Rectangle2D.Double(1.5, 1.5, w, TOP));
                // A dark edge under the stripe makes it look raised.
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new Rectangle2D.Double(1.5, 1.5 + TOP, w, 2));
            }
            g2.setClip(clip);
            g2.setColor(dark() ? Theme.mix(Theme.gridColor(), Theme.textMuted(), 0.55) : Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(3f));
            g2.draw(card);
            g2.dispose();
        }
    }

    /**
     * The short line in the stripe colors under a title.
     */
    static final class Underline extends JComponent {

        private final int width;

        /**
         * @param width the length of the line
         */
        Underline(int width) {
            this.width = width;
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(width, 6);
        }

        @Override
        public Dimension getMinimumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double x = (getWidth() - width) / 2.0;
            g2.setPaint(new LinearGradientPaint((float) x, 0, (float) (x + width), 0, new float[]{0f, 0.5f, 1f},
                    STRIPE));
            g2.fill(new RoundRectangle2D.Double(x, 0, width, 5, 5, 5));
            g2.dispose();
        }
    }

    /**
     * A dark line across the whole width it is given, between two parts of a card.
     */
    static final class Rule extends JComponent {

        /**
         * Creates the line.
         */
        Rule() {
            setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(10, 3);
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(dark() ? Theme.mix(Theme.gridColor(), Theme.textMuted(), 0.55) : Theme.Comic.inkColor());
            g.fillRect(0, 0, getWidth(), 3);
        }
    }

    /**
     * The look of every drop-down of the game. The parts that are the same everywhere are here: the face is painted
     * first and the chosen value on top of it, the arrow is a button without a face of its own, and the open list can
     * get a frame. A drop-down that has a face of its own paints it in {@link #paintFace}.
     */
    static class DropDownLook extends javax.swing.plaf.basic.BasicComboBoxUI {

        /** Makes the arrow button of the drop-down. */
        private final Supplier<JButton> arrow;
        /** The color of the frame around the open list, or {@code null} when the list keeps its own frame. */
        private final Color listFrame;

        /**
         * @param arrow     makes the arrow button, see {@link Keys#arrowButton}
         * @param listFrame the color of the frame around the open list, or {@code null} to keep the list's own frame
         */
        DropDownLook(Supplier<JButton> arrow, Color listFrame) {
            this.arrow = arrow;
            this.listFrame = listFrame;
        }

        @Override
        public void paint(Graphics g, JComponent c) {
            Graphics2D g2 = (Graphics2D) g.create();
            paintFace(g2, c, arrowButton == null ? null : arrowButton.getBounds());
            g2.dispose();
            super.paint(g, c);
        }

        /**
         * Paints the face of the closed drop-down, under the chosen value and the arrow. Nothing is painted here; a
         * drop-down with a face of its own paints it.
         *
         * @param g2       where to paint
         * @param c        the drop-down
         * @param arrowBox where the arrow button is, or {@code null} if there is none
         */
        protected void paintFace(Graphics2D g2, JComponent c, Rectangle arrowBox) {
        }

        @Override
        public void paintCurrentValueBackground(Graphics g, Rectangle bounds, boolean hasFocus) {
        }

        @Override
        protected JButton createArrowButton() {
            return arrow.get();
        }

        @Override
        protected javax.swing.plaf.basic.ComboPopup createPopup() {
            javax.swing.plaf.basic.BasicComboPopup popup = new javax.swing.plaf.basic.BasicComboPopup(comboBox) {
                @Override
                public void show(Component invoker, int x, int y) {
                    // In a screen that is drawn smaller (or larger) the list opens where the box is drawn.
                    Point real = FitPane.onMonitor(invoker, x, y);
                    Point believed = invoker.getLocationOnScreen();
                    // The list always opens downward and never leaves the window of the game: where the room under
                    // the box is too low for it, its rows are made lower until all of them fit.
                    java.awt.Window window = javax.swing.SwingUtilities.getWindowAncestor(invoker);
                    if (window != null) {
                        java.awt.Rectangle inside = window.getBounds();
                        // A window that fills the screen reaches a little past it, and the task bar takes room at
                        // an edge: the list stays inside what of the window is on the screen, or the system would
                        // move it above the box.
                        java.awt.GraphicsConfiguration screen = window.getGraphicsConfiguration();
                        if (screen != null) {
                            java.awt.Rectangle shown = new java.awt.Rectangle(screen.getBounds());
                            java.awt.Insets taken = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(screen);
                            shown.x += taken.left;
                            shown.y += taken.top;
                            shown.width -= taken.left + taken.right;
                            shown.height -= taken.top + taken.bottom;
                            inside = inside.intersection(shown);
                        }
                        int rows = Math.max(1, comboBox.getItemCount());
                        int room = inside.y + inside.height - 14 - real.y;
                        java.awt.Insets edge = getInsets();
                        list.setFixedCellHeight(-1);
                        int wanted = list.getPreferredSize().height + edge.top + edge.bottom + 8;
                        if (wanted > room) {
                            int row = Math.max(14, (room - edge.top - edge.bottom - 8) / rows);
                            list.setFixedCellHeight(row);
                            java.awt.Dimension now = getPreferredSize();
                            setPopupSize(now.width, row * rows + edge.top + edge.bottom + 8);
                        }
                        java.awt.Dimension size = getPreferredSize();
                        real.x = Math.max(inside.x + 6, Math.min(real.x, inside.x + inside.width - size.width - 6));
                    }
                    super.show(invoker, real.x - believed.x, real.y - believed.y);
                }

                @Override
                protected void configureList() {
                    super.configureList();
                    styleOpenList(list, comboBox);
                }

                @Override
                protected JScrollPane createScroller() {
                    JScrollPane scroll = super.createScroller();
                    Decor.RibbonScrollBar.on(scroll);
                    return scroll;
                }
            };
            Color frame = listFrame != null ? listFrame : Theme.Comic.inkColor();
            popup.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(frame, 2),
                    BorderFactory.createEmptyBorder(4, 4, 4, 4)));
            popup.setBackground(dark() ? new Color(0x221C3D) : Color.WHITE);
            return popup;
        }
    }

    /** The name under which a row of a drop-down says that it keeps its own room, as for a check mark. */
    static final String OWN_ROOM = "pantherludo.ownRoom";

    /**
     * The open list of a drop-down in the look of the game: rows with room around their words, the chosen row in
     * lilac with ink letters, the others on white.
     *
     * @param list  the open list
     * @param combo its drop-down
     */
    @SuppressWarnings("unchecked")
    static void styleOpenList(javax.swing.JList<Object> list, JComboBox<?> combo) {
        Color plain = dark() ? new Color(0x221C3D) : Color.WHITE;
        Color chosen = dark() ? new Color(0x4B3A80) : new Color(0xE6DDFF);
        Color words = dark() ? new Color(0xF2F2F8) : Theme.Brand.INK;
        list.setBackground(plain);
        list.setSelectionBackground(chosen);
        list.setSelectionForeground(words);
        list.setFixedCellHeight(-1);
        javax.swing.ListCellRenderer<Object> base = (javax.swing.ListCellRenderer<Object>) combo.getRenderer();
        list.setCellRenderer((l, value, index, selected, focus) -> {
            Component row = base.getListCellRendererComponent(l, value, index, selected, focus);
            if (row instanceof JComponent part) {
                part.setOpaque(true);
                if (part.getClientProperty(OWN_ROOM) == null) {
                    part.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
                }
            }
            row.setBackground(selected ? chosen : plain);
            row.setForeground(words);
            return row;
        });
    }

    /**
     * Makes the arrow button of a drop-down: a button without a border and without a face of its own, on which only
     * the given arrow is painted.
     *
     * @param width  the width of the button
     * @param height the height of the button
     * @param arrow  paints the arrow on the button
     * @return the button
     */
    static JButton arrowButton(int width, int height, BiConsumer<Graphics2D, JButton> arrow) {
        JButton button = new JButton() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                arrow.accept(g2, this);
                g2.dispose();
            }
        };
        button.setBorder(BorderFactory.createEmptyBorder());
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setFocusable(false);
        button.setPreferredSize(new Dimension(width, height));
        return button;
    }

    /**
     * Turns a drop-down into a round pill key: the face with an outline, raised on a side in the given color, the
     * chosen value in the middle and a chevron in a tinted box at the end where reading ends. The open list keeps the
     * drop-down's own rows.
     *
     * @param combo the drop-down
     * @param side  the color of the side under the key
     * @param tint  the color of the box behind the arrow
     */
    static void pill(JComboBox<?> combo, Color side, Color tint) {
        combo.setOpaque(false);
        combo.setFocusable(false);
        combo.setFont(Theme.Fonts.baseFont(16, true));
        combo.setUI(new DropDownLook(() -> arrowButton(34, 30, (g2, arrow) -> paintChevron(g2, arrow.getWidth() / 2.0,
                arrow.getHeight() / 2.0)), outline(side)) {
            @Override
            protected void paintFace(Graphics2D g2, JComponent c, Rectangle arrowBox) {
                paintKey(g2, c, side, tint, arrowBox, true);
            }
        });
        // Room for the side under the key; the text keeps a little room on the side where reading starts.
        java.util.function.Consumer<Boolean> pad = ltr -> combo.setBorder(BorderFactory.createEmptyBorder(1,
                ltr ? 12 : 2, 1 + DEPTH, ltr ? 2 : 12));
        pad.accept(true);
        combo.addPropertyChangeListener("componentOrientation",
                e -> pad.accept(combo.getComponentOrientation().isLeftToRight()));
        combo.setForeground(text());
        combo.setBackground(face());
    }

    /**
     * Wraps a text field in a key: the field keeps its own look and stands on a side in the given color, so it looks
     * raised like the other keys.
     *
     * @param field the field
     * @param side  the color of the side
     * @return the field on its side
     */
    static JComponent raised(JComponent field, Color side) {
        return raised(field, () -> side);
    }

    /**
     * Puts a text field on a side whose color can change, such as the color a player picked.
     *
     * @param field the field
     * @param color gives the color of the side each time it is painted
     * @return the field on its side
     */
    static JComponent raised(JComponent field, java.util.function.Supplier<Color> color) {
        // The ring of a field that is typed in has the color of its side, so one field shows one color.
        field.putClientProperty("fieldAccent", color);
        JPanel box = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D under = new RoundRectangle2D.Double(2, DEPTH + 1, getWidth() - 4,
                        getHeight() - DEPTH - 2, 16, 16);
                Color side = color.get();
                g2.setColor(side);
                g2.fill(under);
                g2.setColor(outline(side));
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(under);
                g2.dispose();
            }
        };
        box.setOpaque(false);
        box.setBorder(BorderFactory.createEmptyBorder(0, 0, DEPTH, 0));
        box.add(field, BorderLayout.CENTER);
        return box;
    }
}
