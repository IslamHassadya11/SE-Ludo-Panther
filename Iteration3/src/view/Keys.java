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

        /**
         * @param text the choice
         * @param fill the face of the chosen key
         * @param side the side under the key
         */
        Chip(String text, Color fill, Color side) {
            super(text);
            this.fill = fill;
            this.side = side;
            setFont(Theme.Fonts.BOLD);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(7, 18, 7 + DEPTH, 18));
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
            // A pressed key sits down on its side; the others stand on it.
            double top = on ? 1.5 + DEPTH : 1.5;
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
            FontMetrics fm = g2.getFontMetrics();
            Color letters = on ? Theme.Brand.INK : text();
            g2.setColor(enabled ? letters : Theme.mix(letters, face(), 0.5));
            // Centered on the letters really drawn, so tall Hebrew and Arabic letters are never cut.
            String label = getText();
            double y = top + h / 2;
            if (!label.isEmpty()) {
                y -= new TextLayout(label, getFont(), g2.getFontRenderContext()).getBounds().getCenterY();
            }
            g2.drawString(label, (float) (1.5 + (w - fm.stringWidth(label)) / 2), (float) y);
            g2.dispose();
        }
    }

    /**
     * A push button in comic letters: a round key in two colors with a dark outline, raised on a side in a deeper
     * shade, that presses down while it is held. A button that cannot be pressed now keeps its colors, a little paler.
     */
    static final class Push extends JButton {

        private final Color from;
        private final Color to;
        private final Color side;
        private final float size;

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
            return new Dimension(in.left + in.right + fm.stringWidth(getText()) + Theme.textSlack(fm, getText()),
                    in.top + in.bottom + fm.getAscent());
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
            g2.setPaint(new GradientPaint(1.5f, 0, start, (float) (1.5 + w), 0, end));
            g2.fill(key);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(key);
            Font font = letters();
            FontMetrics fm = g2.getFontMetrics(font);
            double baseline = top + (h + fm.getAscent() - fm.getDescent()) / 2.0;
            Theme.Comic.outlinedText(g2, getText(), font, 1.5 + w / 2.0, baseline, Color.WHITE, size / 9f);
            g2.dispose();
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
            javax.swing.plaf.basic.BasicComboPopup popup = new javax.swing.plaf.basic.BasicComboPopup(comboBox);
            if (listFrame != null) {
                popup.setBorder(BorderFactory.createLineBorder(listFrame, 2));
            }
            return popup;
        }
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
        JPanel box = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D under = new RoundRectangle2D.Double(2, DEPTH + 1, getWidth() - 4,
                        getHeight() - DEPTH - 2, 16, 16);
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
