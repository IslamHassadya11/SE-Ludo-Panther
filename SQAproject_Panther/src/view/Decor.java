package view;

import model.Game;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Comic pieces shared by several screens: titles in white letters with a pink and blue shadow, ribbons, gradient
 * headings, info boxes, the labels over fields and the parts of the game history table. They all use the ink outline
 * and the hard shadows of the game's comic look.
 */
final class Decor {

    /** First color of the pink and blue pieces. */
    static final Color PINK = Theme.Brand.PINK;
    /** Second color of the pink and blue pieces. */
    static final Color SKY = new Color(0x38BDF8);

    private Decor() {
    }

    /**
     * @return the face of white cards and boxes: white, or the color of the cards in the dark appearance
     */
    static Color face() {
        return Theme.mode() == Theme.Mode.LIGHT ? Color.WHITE : Theme.surface();
    }

    /**
     * Turns on smooth edges for shapes and text.
     *
     * @param g2 the graphics to set up
     */
    static void smooth(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    /**
     * @param text a text
     * @param font its font
     * @return the exact outline box of the text, measured without a screen
     */
    private static Rectangle2D textBounds(String text, Font font) {
        return new TextLayout(text, font, new FontRenderContext(null, true, true)).getBounds();
    }

    /**
     * A screen title: white comic letters with an ink outline and a hard shadow, pink under the first word and blue
     * under the rest.
     */
    /**
     * Paints the cover of a song in its rounded tile, filling the tile and cut to its corners.
     *
     * @param g2    where to paint
     * @param cover the cover's picture
     * @param tile  the tile of the cover
     */
    static void paintCover(Graphics2D g2, Image cover, RoundRectangle2D tile) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.clip(tile);
        Rectangle2D at = tile.getBounds2D();
        g.drawImage(cover, (int) Math.floor(at.getX()), (int) Math.floor(at.getY()), (int) Math.ceil(at.getWidth()) + 1,
                (int) Math.ceil(at.getHeight()) + 1, null);
        g.dispose();
    }

    /**
     * The sign of the Question Magnifier, as in the approved statistics page: a magnifying glass in a white circle.
     *
     * @param size the width and height of the circle
     * @return the sign
     */
    static JComponent magnifierBadge(int size) {
        JComponent badge = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                smooth(g2);
                double d = Math.min(getWidth(), getHeight()) - 3;
                g2.setColor(Color.WHITE);
                g2.fill(new Ellipse2D.Double(1.5, 1.5, d, d));
                g2.setColor(new Color(0xC4B5FD));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(new Ellipse2D.Double(1.5, 1.5, d, d));
                double c = 1.5 + d / 2;
                double r = d * 0.2;
                double lx = c - d * 0.07;
                double ly = c - d * 0.07;
                g2.setColor(new Color(0x7B3FE4));
                g2.setStroke(new BasicStroke((float) (d * 0.075), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new Ellipse2D.Double(lx - r, ly - r, 2 * r, 2 * r));
                double edge = r / Math.sqrt(2);
                g2.setStroke(new BasicStroke((float) (d * 0.11), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new java.awt.geom.Line2D.Double(lx + edge + 1, ly + edge + 1, lx + edge + d * 0.17,
                        ly + edge + d * 0.17));
                g2.dispose();
            }
        };
        badge.setPreferredSize(new Dimension(size, size));
        return badge;
    }

    static final class ComicTitle extends JComponent {
        private String text;
        private float size;

        /**
         * @param text the title
         * @param size font size
         */
        ComicTitle(String text, float size) {
            this.text = text;
            this.size = size;
            setOpaque(false);
            setAlignmentX(CENTER_ALIGNMENT);
        }

        /**
         * @param text the new title
         */
        void setText(String text) {
            this.text = text;
            revalidate();
            repaint();
        }

        /**
         * @param size the new font size
         */
        void setTitleSize(float size) {
            this.size = size;
            revalidate();
            repaint();
        }

        private Font font() {
            return Theme.Fonts.comicFont(size, text);
        }

        @Override
        public Dimension getPreferredSize() {
            Rectangle2D b = textBounds(text, font());
            return new Dimension((int) b.getWidth() + 34, (int) b.getHeight() + 22);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            TextLayout layout = new TextLayout(text, font(), g2.getFontRenderContext());
            Rectangle2D b = layout.getBounds();
            double x = (getWidth() - b.getWidth()) / 2 - b.getX() - 2;
            double y = (getHeight() - b.getHeight()) / 2 - b.getY() - 2;
            Shape letters = layout.getOutline(AffineTransform.getTranslateInstance(x, y));
            double drop = Math.max(2.5, size / 11) * 1.25;
            Shape shadow = AffineTransform.getTranslateInstance(drop, drop * 1.2).createTransformedShape(letters);
            float line = Math.max(3f, size / 8f);
            // The shadow is pink under the first word and blue under the rest (or split in the middle).
            Rectangle r = letters.getBounds();
            int cut = text.indexOf(' ');
            double split = cut < 0 ? r.x + r.width / 2.0
                    : x + new TextLayout(text.substring(0, cut + 1), font(), g2.getFontRenderContext()).getAdvance();
            Shape clip = g2.getClip();
            for (int k = 0; k < 2; k++) {
                g2.setClip(clip);
                g2.clip(k == 0 ? new Rectangle2D.Double(0, 0, split, getHeight())
                        : new Rectangle2D.Double(split, 0, getWidth(), getHeight()));
                g2.setColor(k == 0 ? new Color(0xEC4899) : new Color(0x2563EB));
                g2.fill(shadow);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(line * 0.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(shadow);
            }
            g2.setClip(clip);
            g2.setStroke(new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.Comic.inkColor());
            g2.draw(letters);
            g2.setColor(Color.WHITE);
            g2.fill(letters);
            g2.dispose();
        }
    }

    /**
     * A word in comic letters filled with a color of its own, with an ink outline and a hard ink shadow, as the
     * ADDED! and EXPORTED! titles.
     */
    static final class ComicWord extends JComponent {
        private final String text;
        private final float size;
        private final Color fill;

        /**
         * @param text the word
         * @param size font size
         * @param fill the color of the letters
         */
        ComicWord(String text, float size, Color fill) {
            this.text = text;
            this.size = size;
            this.fill = fill;
            setOpaque(false);
        }

        /**
         * Gives the drawn word a name that screen readers can read.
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

        private Font font() {
            return Theme.Fonts.comicFont(size, text);
        }

        @Override
        public Dimension getPreferredSize() {
            Rectangle2D b = textBounds(text, font());
            return new Dimension((int) b.getWidth() + 16, (int) b.getHeight() + 14);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            TextLayout layout = new TextLayout(text, font(), g2.getFontRenderContext());
            Rectangle2D b = layout.getBounds();
            boolean rightToLeft = !getComponentOrientation().isLeftToRight();
            double x = rightToLeft ? getWidth() - b.getWidth() - b.getX() - 10 : 4 - b.getX();
            double y = (getHeight() - b.getHeight()) / 2 - b.getY() - 3;
            Shape letters = layout.getOutline(AffineTransform.getTranslateInstance(x, y));
            float line = Math.max(2.5f, size / 14f);
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(AffineTransform.getTranslateInstance(3, 3.5).createTransformedShape(letters));
            g2.setStroke(new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(letters);
            g2.setColor(fill);
            g2.fill(letters);
            g2.dispose();
        }
    }

    /**
     * The red round close button of the message cards: a white X on red, with an ink line, in both looks.
     */
    static final class RedClose extends JButton {

        /**
         * @param size width and height of the circle
         */
        RedClose(int size) {
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(size, size));
            setToolTipText(Assets.Texts.get("common.close"));
            getAccessibleContext().setAccessibleName(Assets.Texts.get("common.close"));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            int d = Math.min(getWidth(), getHeight()) - 3;
            g2.setColor(getModel().isRollover() ? new Color(0xFF7A88) : new Color(0xFF4D5E));
            g2.fillOval(1, 1, d, d);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.drawOval(1, 1, d, d);
            double m = d / 2.0 + 1;
            double arm = d * 0.18;
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new java.awt.geom.Line2D.Double(m - arm, m - arm, m + arm, m + arm));
            g2.draw(new java.awt.geom.Line2D.Double(m - arm, m + arm, m + arm, m - arm));
            g2.dispose();
        }
    }

    /**
     * A scroll bar in the look of the game's ribbon: a white track with a dark frame, and on it a handle that runs
     * from pink through purple to cyan, with a dark frame of its own. It has no arrow keys.
     */
    static final class RibbonScrollBar extends javax.swing.plaf.basic.BasicScrollBarUI {

        /** The width of the bar, with the room that keeps it off the edge. */
        static final int WIDTH = 22;
        private static final int INSET = 3;

        /**
         * Gives the vertical scroll bar of a scroll pane this look.
         *
         * @param pane the scroll pane
         */
        static void on(JScrollPane pane) {
            JScrollBar bar = pane.getVerticalScrollBar();
            bar.setUI(new RibbonScrollBar());
            bar.setOpaque(false);
        }

        @Override
        public Dimension getPreferredSize(JComponent c) {
            return new Dimension(WIDTH, 10);
        }

        private static JButton noKey() {
            JButton none = new JButton();
            Dimension zero = new Dimension(0, 0);
            none.setPreferredSize(zero);
            none.setMinimumSize(zero);
            none.setMaximumSize(zero);
            return none;
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return noKey();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return noKey();
        }

        @Override
        protected Dimension getMinimumThumbSize() {
            return new Dimension(WIDTH, 36);
        }

        @Override
        protected void paintTrack(Graphics g, JComponent c, Rectangle track) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            double inset = INSET;
            RoundRectangle2D shape = new RoundRectangle2D.Double(track.x + inset, track.y + inset,
                    track.width - 2 * inset - 1, track.height - 2 * inset - 1, 8, 8);
            g2.setColor(face());
            g2.fill(shape);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(shape);
            g2.dispose();
        }

        @Override
        protected void paintThumb(Graphics g, JComponent c, Rectangle thumb) {
            if (thumb.isEmpty() || !c.isEnabled()) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            double inset = INSET;
            double gap = 2.5;
            double x = thumb.x + inset + gap;
            double y = thumb.y + inset + gap;
            double w = thumb.width - 2 * inset - 2 * gap - 1;
            double h = thumb.height - 2 * inset - 2 * gap - 1;
            RoundRectangle2D shape = new RoundRectangle2D.Double(x, y, w, h, 6, 6);
            g2.setPaint(new LinearGradientPaint(0, (float) y, 0, (float) (y + h), new float[]{0f, 0.52f, 1f},
                    new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
            g2.fill(shape);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(shape);
            g2.dispose();
        }
    }

    /**
     * The title of a window on the ribbon of the game: white comic letters with an ink outline and a hard shadow,
     * pink under the first word and blue under the rest (the letters of {@link ComicTitle}), on a band that runs
     * from pink through purple to cyan with a folded end on each side. A short text, such as the number of a
     * question, can sit on a yellow sticker at the top corner of the band where reading ends.
     */
    static final class RibbonTitle extends JComponent {

        /** How far each folded end shows beyond the band, and how far it hangs under it. */
        private static final int FOLD = 30;
        private static final int HANG = 12;
        /** The room the sticker takes above the band and beside it. */
        private static final int STICKER_RISE = 16;
        private static final int STICKER_OUT = 44;

        private final String text;
        private final float size;
        private final String sticker;

        /**
         * @param text    the title
         * @param size    font size
         * @param sticker the words on the yellow sticker, or {@code null} for no sticker
         */
        RibbonTitle(String text, float size, String sticker) {
            this.text = text;
            this.size = size;
            this.sticker = sticker == null || sticker.isBlank() ? null : sticker;
            setOpaque(false);
            setAlignmentX(CENTER_ALIGNMENT);
        }

        /**
         * @return the title on the ribbon
         */
        String text() {
            return text;
        }

        /**
         * @return the words on the sticker, or {@code null} if the ribbon has none
         */
        String sticker() {
            return sticker;
        }

        private Font font() {
            return Theme.Fonts.comicFont(size, text);
        }

        /**
         * @return the width and height of the band: the letters with room around them
         */
        private Dimension band() {
            Rectangle2D b = textBounds(text, font());
            return new Dimension((int) b.getWidth() + 84, (int) b.getHeight() + 30);
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension band = band();
            // The same room on both sides, so the band stays in the middle with or without a sticker.
            int side = FOLD + (sticker == null ? 0 : STICKER_OUT);
            return new Dimension(band.width + 2 * side, band.height + HANG + 4 + (sticker == null ? 0 : STICKER_RISE));
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            Color ink = Theme.Comic.inkColor();
            Dimension band = band();
            double bx = (getWidth() - band.width) / 2.0;
            double by = sticker == null ? 2 : STICKER_RISE;
            boolean leftToRight = getComponentOrientation().isLeftToRight();

            // The folded ends, behind the band: each a little lower, with a notch cut into its far side.
            Color[] ends = {new Color(0xC2187A), new Color(0x128CA8)};
            for (int k = 0; k < 2; k++) {
                double near = k == 0 ? bx + 14 : bx + band.width - 14;
                double far = k == 0 ? bx - FOLD : bx + band.width + FOLD;
                double notch = k == 0 ? far + 16 : far - 16;
                Path2D end = new Path2D.Double();
                end.moveTo(near, by + HANG);
                end.lineTo(far, by + HANG);
                end.lineTo(notch, by + HANG + band.height / 2.0);
                end.lineTo(far, by + HANG + band.height);
                end.lineTo(near, by + HANG + band.height);
                end.closePath();
                g2.setColor(ends[k]);
                g2.fill(end);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(end);
            }
            RoundRectangle2D bar = new RoundRectangle2D.Double(bx, by, band.width, band.height, 12, 12);
            g2.setPaint(new LinearGradientPaint((float) bx, 0, (float) (bx + band.width), 0, new float[]{0f, 0.52f, 1f},
                    new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
            g2.fill(bar);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.8f));
            g2.draw(bar);

            // The letters: a hard shadow in two colors, an ink outline, white faces.
            TextLayout layout = new TextLayout(text, font(), g2.getFontRenderContext());
            Rectangle2D b = layout.getBounds();
            double x = bx + (band.width - b.getWidth()) / 2 - b.getX() - 2;
            double y = by + (band.height - b.getHeight()) / 2 - b.getY() - 2;
            Shape letters = layout.getOutline(AffineTransform.getTranslateInstance(x, y));
            double drop = Math.max(2.5, size / 11) * 1.1;
            Shape shadow = AffineTransform.getTranslateInstance(drop, drop * 1.2).createTransformedShape(letters);
            float line = Math.max(3f, size / 8f);
            Rectangle r = letters.getBounds();
            int cut = text.indexOf(' ');
            double split = cut < 0 ? r.x + r.width / 2.0
                    : x + new TextLayout(text.substring(0, cut + 1), font(), g2.getFontRenderContext()).getAdvance();
            Shape clip = g2.getClip();
            for (int k = 0; k < 2; k++) {
                g2.setClip(clip);
                g2.clip(k == 0 ? new Rectangle2D.Double(0, 0, split, getHeight())
                        : new Rectangle2D.Double(split, 0, getWidth(), getHeight()));
                g2.setColor(k == 0 ? new Color(0xEC4899) : new Color(0x2563EB));
                g2.fill(shadow);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(line * 0.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(shadow);
            }
            g2.setClip(clip);
            g2.setStroke(new BasicStroke(line, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(ink);
            g2.draw(letters);
            g2.setColor(Color.WHITE);
            g2.fill(letters);

            if (sticker != null) {
                // The yellow sticker: a little turned, on the top corner where reading ends.
                Font small = Theme.Fonts.comicFont(size * 0.56f, sticker);
                TextLayout words = new TextLayout(sticker, small, g2.getFontRenderContext());
                Rectangle2D wb = words.getBounds();
                double w = wb.getWidth() + 24;
                double h = wb.getHeight() + 14;
                double cx = leftToRight ? bx + band.width + 6 : bx - 6;
                double cy = by + 4;
                AffineTransform before = g2.getTransform();
                g2.rotate(Math.toRadians(leftToRight ? 7 : -7), cx, cy);
                RoundRectangle2D back = new RoundRectangle2D.Double(cx - w / 2 + 3, cy - h / 2 + 3, w, h, 12, 12);
                g2.setColor(ink);
                g2.fill(back);
                RoundRectangle2D face = new RoundRectangle2D.Double(cx - w / 2, cy - h / 2, w, h, 12, 12);
                g2.setColor(new Color(0xFDE047));
                g2.fill(face);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.6f));
                g2.draw(face);
                g2.setColor(new Color(0x1B143A));
                words.draw(g2, (float) (cx - wb.getCenterX()), (float) (cy - wb.getCenterY()));
                g2.setTransform(before);
            }
            g2.dispose();
        }
    }

    /**
     * White comic letters on a pink to blue ribbon with folded tails.
     */
    static final class Ribbon extends JComponent {
        private final String text;
        private final float size;

        /**
         * @param text the words on the ribbon
         * @param size font size
         */
        Ribbon(String text, float size) {
            this.text = text;
            this.size = size;
            setAlignmentX(CENTER_ALIGNMENT);
        }

        /** The two colors of the band of the ribbon, or {@code null} for the usual ribbon. */
        private Color[] bandColors;

        /**
         * Gives the ribbon one band in two colors with a notch cut in both ends, an ink line and white letters on an
         * ink shadow, as the title of the question statistics has.
         *
         * @param colors the two colors of the band, or {@code null} for the usual ribbon
         */
        void setBand(Color[] colors) {
            bandColors = colors;
            revalidate();
            repaint();
        }

        /**
         * Paints the ribbon with its band in two colors (see {@link #setBand}).
         */
        private void paintBand(Graphics2D g2) {
            double w = getWidth() - 1;
            double h = getHeight() - 1;
            Path2D band = new Path2D.Double();
            band.moveTo(0.5, 0.5);
            band.lineTo(w, 0.5);
            band.lineTo(w * 0.96, h / 2);
            band.lineTo(w, h);
            band.lineTo(0.5, h);
            band.lineTo(w * 0.04, h / 2);
            band.closePath();
            g2.setPaint(new GradientPaint(0, 0, bandColors[0], (float) w, 0, bandColors[1]));
            g2.fill(band);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(band);
            Font f = Keys.ComicLook.comic(size, text, 2);
            FontMetrics fm = g2.getFontMetrics(f);
            double baseline = h / 2 - new TextLayout(text, f, g2.getFontRenderContext()).getBounds().getCenterY();
            double x = (w - fm.stringWidth(text)) / 2;
            g2.setFont(f);
            g2.setColor(Theme.Comic.inkColor());
            g2.drawString(text, (float) (x + 2), (float) (baseline + 2));
            g2.setColor(Color.WHITE);
            g2.drawString(text, (float) x, (float) baseline);
        }

        private Font font() {
            return Theme.Fonts.comicFont(size, text);
        }

        @Override
        public Dimension getPreferredSize() {
            if (bandColors != null) {
                FontMetrics fm = getFontMetrics(Keys.ComicLook.comic(size, text, 2));
                return new Dimension(fm.stringWidth(text) + 44 + 6, (int) Math.ceil(size * 1.15) + 8 + 6);
            }
            FontMetrics fm = getFontMetrics(font());
            return new Dimension(fm.stringWidth(text) + 120, (int) (size * 1.9) + 14);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            if (bandColors != null) {
                paintBand(g2);
                g2.dispose();
                return;
            }
            Color ink = Theme.Comic.inkColor();
            double w = getWidth();
            double bandHeight = size * 1.6;
            double y = 4;
            double tail = 34;
            double inset = 22;
            // The tails, lower and darker, behind the band.
            for (int side = 0; side < 2; side++) {
                double x0 = side == 0 ? 2 : w - 2 - tail - inset;
                double ty = y + 9;
                Path2D p = new Path2D.Double();
                if (side == 0) {
                    p.moveTo(x0, ty);
                    p.lineTo(x0 + tail + inset, ty);
                    p.lineTo(x0 + tail + inset, ty + bandHeight);
                    p.lineTo(x0, ty + bandHeight);
                    p.lineTo(x0 + 12, ty + bandHeight / 2);
                } else {
                    p.moveTo(x0, ty);
                    p.lineTo(x0 + tail + inset, ty);
                    p.lineTo(x0 + tail + inset - 12, ty + bandHeight / 2);
                    p.lineTo(x0 + tail + inset, ty + bandHeight);
                    p.lineTo(x0, ty + bandHeight);
                }
                p.closePath();
                g2.setColor(side == 0 ? new Color(0xC0267E) : new Color(0x0E7490));
                g2.fill(p);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(p);
            }
            RoundRectangle2D band = new RoundRectangle2D.Double(tail, y, w - 2 * tail, bandHeight, 8, 8);
            g2.setColor(ink);
            g2.fill(new RoundRectangle2D.Double(tail + 3, y + 4, w - 2 * tail, bandHeight, 8, 8));
            g2.setPaint(new GradientPaint((float) tail, 0, PINK, (float) (w - tail), 0, SKY));
            g2.fill(band);
            // A light shine along the top of the band.
            g2.setColor(new Color(255, 255, 255, 70));
            g2.fill(new Rectangle2D.Double(tail + 4, y + 3, w - 2 * tail - 8, bandHeight * 0.28));
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(2.6f));
            g2.draw(band);
            Font f = font();
            FontMetrics fm = g2.getFontMetrics(f);
            Theme.Comic.outlinedText(g2, text, f, w / 2, y + (bandHeight + fm.getAscent() - fm.getDescent()) / 2,
                    Color.WHITE, size / 7f);
            g2.dispose();
        }
    }

    /**
     * A heading in comic letters filled with a gradient from start to end, with an ink outline and a hard shadow.
     */
    static final class GradientText extends JComponent {
        private final String text;
        private final float size;
        private final Color from;
        private final Color to;

        /**
         * @param text the heading
         * @param size font size
         * @param from color at the start of the letters
         * @param to   color at the end of the letters
         */
        GradientText(String text, float size, Color from, Color to) {
            this.text = text;
            this.size = size;
            this.from = from;
            this.to = to;
            setAlignmentX(CENTER_ALIGNMENT);
        }

        @Override
        public Dimension getPreferredSize() {
            Rectangle2D b = textBounds(text, Theme.Fonts.comicFont(size, text));
            return new Dimension((int) b.getWidth() + 18, (int) b.getHeight() + 14);
        }

        @Override
        public Dimension getMaximumSize() {
            return getPreferredSize();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            TextLayout layout = new TextLayout(text, Theme.Fonts.comicFont(size, text), g2.getFontRenderContext());
            Rectangle2D b = layout.getBounds();
            double x = (getWidth() - b.getWidth()) / 2 - b.getX() - 1;
            double y = (getHeight() - b.getHeight()) / 2 - b.getY() - 1;
            Shape letters = layout.getOutline(AffineTransform.getTranslateInstance(x, y));
            Shape shadow = AffineTransform.getTranslateInstance(2, 2.6).createTransformedShape(letters);
            g2.setStroke(new BasicStroke(3.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(Theme.Comic.inkColor());
            g2.fill(shadow);
            g2.draw(shadow);
            g2.draw(letters);
            Rectangle r = letters.getBounds();
            g2.setPaint(new GradientPaint(r.x, 0, from, r.x + r.width, 0, to));
            g2.fill(letters);
            g2.dispose();
        }
    }

    /**
     * How many games the history table shows: a big comic number over a stripe line, the words, and a colored dot
     * with the number of games of each level.
     */
    static final class Counter extends JComponent {
        private final JTable table;
        /** Which rows of the table's model are counted at all; the rows of the other games are left out. */
        private java.util.function.IntPredicate counted = row -> true;

        /**
         * @param table the table whose games are counted; the counter is drawn again when its contents change, and
         *              the screen asks for it when its filter changes
         */
        Counter(JTable table) {
            this.table = table;
            setPreferredSize(new Dimension(430, 46));
            table.getModel().addTableModelListener(e -> repaint());
        }

        /**
         * @param rows which rows of the table's model are counted at all
         */
        void setCounted(java.util.function.IntPredicate rows) {
            counted = rows;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            Color ink = Theme.Comic.inkColor();
            int shown = table.getRowCount();
            int total = 0;
            int[] perLevel = new int[Game.Level.values().length];
            for (int r = 0; r < table.getModel().getRowCount(); r++) {
                if (!counted.test(r)) {
                    continue;
                }
                total++;
                if (table.getModel().getValueAt(r, 1) instanceof Game.Level level) {
                    perLevel[level.ordinal()]++;
                }
            }
            String number = String.valueOf(shown);
            Font big = Theme.Fonts.comicFont(32f, number);
            FontMetrics bm = g2.getFontMetrics(big);
            double nx = 4;
            double base = 32;
            Theme.Comic.outlinedText(g2, number, big, nx + bm.stringWidth(number) / 2.0, base, Theme.Brand.PURPLE, 3f);
            g2.setPaint(new LinearGradientPaint((float) nx, 0, (float) (nx + bm.stringWidth(number) + 70), 0,
                    new float[]{0f, 0.5f, 1f}, Keys.STRIPE));
            g2.fill(new RoundRectangle2D.Double(nx, 38, bm.stringWidth(number) + 70, 4, 4, 4));
            double x = nx + bm.stringWidth(number) + 8;
            g2.setFont(Theme.Fonts.baseFont(14, true));
            g2.setColor(Theme.textMuted());
            String words = shown == total ? Assets.Texts.get("history.countAll")
                    : Assets.Texts.get("history.countSome", total);
            g2.drawString(words, (float) x, (float) (base - 4));
            x += g2.getFontMetrics().stringWidth(words) + 20;
            for (Game.Level level : Game.Level.values()) {
                Ellipse2D dot = new Ellipse2D.Double(x, base - 16, 13, 13);
                g2.setColor(Theme.levelKey(level));
                g2.fill(dot);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(1.4f));
                g2.draw(dot);
                String t = perLevel[level.ordinal()] + " " + Assets.Texts.level(level);
                g2.setColor(Theme.text());
                g2.drawString(t, (float) (x + 18), (float) (base - 4));
                x += 18 + g2.getFontMetrics().stringWidth(t) + 16;
            }
            g2.dispose();
        }
    }

    /**
     * The cells of the game history table on light striped rows: the game number in comic letters, the level on a
     * pill of its color, the date, a medal with the place before each player's name, and the duration with a clock.
     */
    static final class HistoryCell extends DefaultTableCellRenderer {

        /**
         * The names of one place of a game: one name, or the two players of a pair in 2 vs 2.
         *
         * @param names the players who have this place
         * @param place the place, from 1
         */
        record Places(java.util.List<String> names, int place) {

            @Override
            public String toString() {
                return String.join(" & ", names);
            }
        }

        /**
         * Draws the mode of a game as a pill in its own color.
         */
        private static void paintMode(Graphics2D g2, model.GameHistory.Mode mode, double w, double mid, Color ink) {
            String t = Assets.Texts.get("history.mode." + mode.name());
            g2.setFont(Theme.Fonts.baseFont(12, true));
            FontMetrics fm = g2.getFontMetrics();
            double pw = fm.stringWidth(t) + 22;
            double ph = 22;
            double px = (w - pw) / 2;
            double py = mid - ph / 2;
            RoundRectangle2D pill = new RoundRectangle2D.Double(px, py, pw, ph, ph, ph);
            g2.setColor(switch (mode) {
                case TEAMS -> new Color(0xFFB3E6);
                case ELIMINATION -> new Color(0xFFC58F);
                case COMPUTER -> new Color(0xA9ECFF);
                default -> Color.WHITE;
            });
            g2.fill(pill);
            g2.setColor(ink);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(pill);
            g2.setColor(new Color(0x1E1B3A));
            g2.drawString(t, (float) (px + 11), (float) (py + (ph + fm.getAscent() - fm.getDescent()) / 2));
        }

        private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm");
        /** Gold, silver, bronze and a light violet for the fourth place. */
        private static final Color[] MEDALS = {new Color(0xFFD23F), new Color(0xD6DCE5), new Color(0xF59E5B),
                new Color(0xEDE9FE)};
        /** First column of the player names (1st place); the next three are the 2nd to 4th places. */
        private static final int FIRST_PLACE_COLUMN = 3;
        private Object value;
        private int row;
        private int column;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean selected, boolean focus, int r,
                                                       int c) {
            super.getTableCellRendererComponent(t, "", false, false, r, c);
            value = v;
            row = r;
            column = t.convertColumnIndexToModel(c);
            setOpaque(false);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            int w = getWidth();
            int h = getHeight();
            boolean light = Theme.mode() == Theme.Mode.LIGHT;
            Color stripe = light ? new Color(0xF6F0FF) : Theme.mix(Color.WHITE, Theme.surface(), 0.05);
            g2.setColor(row % 2 == 0 ? face() : stripe);
            g2.fillRect(0, 0, w, h);
            g2.setColor(light ? new Color(0xE4DAF7) : Theme.gridColor());
            g2.fillRect(0, h - 1, w, 1);
            double mid = h / 2.0;
            Color ink = Theme.Comic.inkColor();
            Font bold = Theme.Fonts.baseFont(15, true);
            Font plain = Theme.Fonts.baseFont(15, false);
            g2.setColor(Theme.text());
            if (value instanceof Integer || column == 0 && value instanceof String) {
                String t = "#" + value;
                g2.setFont(Theme.Fonts.comicFont(20f, t));
                centered(g2, t, w, mid);
            } else if (value instanceof model.GameHistory.Mode mode) {
                paintMode(g2, mode, w, mid, ink);
            } else if (value instanceof Places places) {
                if (places.names().size() == 1) {
                    paintPlace(g2, places.place() - 1, places.names().get(0), w, mid, bold);
                } else {
                    // The two players of a pair, one over the other, with the place they share.
                    Font small = Theme.Fonts.baseFont(13, true);
                    paintPlace(g2, places.place() - 1, places.names().get(0), w, mid - 10, small);
                    paintPlace(g2, places.place() - 1, places.names().get(1), w, mid + 10, small);
                }
            } else if (value instanceof Game.Level level) {
                String t = Assets.Texts.level(level);
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                double pw = fm.stringWidth(t) + 26;
                double ph = 24;
                double px = (w - pw) / 2;
                double py = mid - ph / 2;
                RoundRectangle2D pill = new RoundRectangle2D.Double(px, py, pw, ph, ph, ph);
                g2.setColor(Theme.levelKey(level));
                g2.fill(pill);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(pill);
                g2.setColor(new Color(0x1E1B3A));
                g2.drawString(t, (float) (px + 13), (float) (py + (ph + fm.getAscent() - fm.getDescent()) / 2));
            } else if (value instanceof LocalDateTime when) {
                g2.setFont(plain);
                centered(g2, WHEN.format(when), w, mid);
            } else if (value instanceof Duration d) {
                String t = Assets.Texts.formatDuration(d);
                g2.setFont(Theme.Fonts.CLOCK);
                FontMetrics fm = g2.getFontMetrics();
                double x = (w - fm.stringWidth(t) - 22) / 2;
                Ellipse2D clock = new Ellipse2D.Double(x, mid - 8, 16, 16);
                g2.setColor(new Color(0xCFF6FF));
                g2.fill(clock);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(clock);
                g2.draw(new Line2D.Double(x + 8, mid, x + 8, mid - 5));
                g2.draw(new Line2D.Double(x + 8, mid, x + 11.5, mid + 2));
                g2.setColor(Theme.text());
                g2.drawString(t, (float) (x + 22), (float) (mid + (fm.getAscent() - fm.getDescent()) / 2.0));
            } else if (column >= FIRST_PLACE_COLUMN && column < FIRST_PLACE_COLUMN + MEDALS.length) {
                String name = value == null ? "" : value.toString();
                if (name.isBlank()) {
                    g2.setFont(plain);
                    g2.setColor(Theme.textMuted());
                    centered(g2, "-", w, mid);
                } else {
                    paintPlace(g2, column - FIRST_PLACE_COLUMN, name, w, mid, bold);
                }
            }
            g2.dispose();
        }

        /**
         * Draws a medal with the place number and the player's name after it, in the middle of the cell.
         */
        private static void paintPlace(Graphics2D g2, int place, String name, double w, double mid, Font bold) {
            g2.setFont(bold);
            FontMetrics fm = g2.getFontMetrics();
            double d = 24;
            double x = (w - (d + 8 + fm.stringWidth(name))) / 2;
            Ellipse2D medal = new Ellipse2D.Double(x, mid - d / 2, d, d);
            g2.setColor(MEDALS[place]);
            g2.fill(medal);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(medal);
            String number = String.valueOf(place + 1);
            Font n = Theme.Fonts.comicFont(15f, number);
            FontMetrics nm = g2.getFontMetrics(n);
            g2.setColor(new Color(0x1E1B3A));
            g2.setFont(n);
            g2.drawString(number, (float) (x + (d - nm.stringWidth(number)) / 2),
                    (float) (mid + (nm.getAscent() - nm.getDescent()) / 2.0));
            g2.setFont(bold);
            g2.setColor(Theme.text());
            g2.drawString(name, (float) (x + d + 8), (float) (mid + (fm.getAscent() - fm.getDescent()) / 2.0));
        }

        private static void centered(Graphics2D g2, String t, double w, double mid) {
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(t, (float) ((w - fm.stringWidth(t)) / 2), (float) (mid + (fm.getAscent() - fm.getDescent()) / 2.0));
        }
    }

    /**
     * Gives the caption over a field bold letters in the color of the text.
     *
     * @param label the caption
     * @return the same caption
     */
    static JLabel fieldLabel(JLabel label) {
        label.setFont(Theme.Fonts.baseFont(15, true));
        label.setForeground(Theme.text());
        return label;
    }

    /**
     * An info box of the game: a white box with an ink frame, a hard shadow in its color and a comic "i" badge at
     * the start, then the text.
     */
    static final class InfoBox extends JPanel {
        private final Color color;
        private final Widgets.Paragraph text;

        /**
         * @param text  what the box says
         * @param color color of the shadow and the badge
         */
        InfoBox(String text, Color color) {
            super(new BorderLayout(12, 0));
            this.color = color;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(10, 12, 15, 16));
            JComponent badge = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    smooth(g2);
                    Ellipse2D circle = new Ellipse2D.Double(2, 2, 30, 30);
                    g2.setPaint(new GradientPaint(0, 2, Theme.mix(color, Color.WHITE, 0.25), 0, 32, color));
                    g2.fill(circle);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(2.2f));
                    g2.draw(circle);
                    Font f = Theme.Fonts.comicFont(22f, "i");
                    Theme.Comic.outlinedText(g2, "i", f, 17, 17 + g2.getFontMetrics(f).getAscent() / 2.6, Color.WHITE, 3f);
                    g2.dispose();
                }
            };
            badge.setPreferredSize(new Dimension(34, 34));
            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.add(badge, BorderLayout.NORTH);
            add(holder, BorderLayout.LINE_START);
            this.text = new Widgets.Paragraph(text, Theme.Fonts.baseFont(14, false), Theme.text(), 340).setFlexible(true);
            add(this.text, BorderLayout.CENTER);
        }

        /**
         * @param text what the box says now
         */
        void setText(String text) {
            this.text.setText(text);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            double w = getWidth() - 7;
            double h = getHeight() - 7;
            RoundRectangle2D under = new RoundRectangle2D.Double(5, 5.5, w, h, 18, 18);
            g2.setColor(Theme.Comic.candyColor(color));
            g2.fill(under);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(under);
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w, h, 18, 18);
            g2.setColor(face());
            g2.fill(box);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.4f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * The line of a form that says what happened. A problem (a text in the red of errors) stands in a red box with
     * an exclamation badge, so it cannot be missed; any other text is a plain line in its own color. It is used
     * like the paragraph it stands for: set the color, then the text.
     */
    static final class ProblemBox extends JPanel {

        private final Widgets.Paragraph words;
        private final JComponent badge;
        private boolean problem;

        /**
         * @param text  what the line says at first
         * @param font  the letters
         * @param color the color of a plain line
         * @param width the width the words wrap at
         */
        ProblemBox(String text, Font font, Color color, int width) {
            super(new BorderLayout(10, 0));
            setOpaque(false);
            words = new Widgets.Paragraph(text, font, color, width - 46);
            badge = new JComponent() {
                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    smooth(g2);
                    Ellipse2D circle = new Ellipse2D.Double(1.5, 1.5, 23, 23);
                    g2.setPaint(new GradientPaint(0, 2, Theme.mix(Theme.Brand.RED, Color.WHITE, 0.25), 0, 25,
                            Theme.Brand.RED));
                    g2.fill(circle);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(circle);
                    Font f = Theme.Fonts.comicFont(17f, "!");
                    Theme.Comic.outlinedText(g2, "!", f, 13, 13 + g2.getFontMetrics(f).getAscent() / 2.6, Color.WHITE,
                            2.6f);
                    g2.dispose();
                }
            };
            badge.setPreferredSize(new Dimension(26, 26));
            JPanel holder = new JPanel(new GridBagLayout());
            holder.setOpaque(false);
            holder.add(badge);
            add(holder, BorderLayout.LINE_START);
            add(words, BorderLayout.CENTER);
            badge.setVisible(false);
            // The room of the box is kept from the start, so a form does not change its size when a problem shows.
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 12));
            holder.setPreferredSize(new Dimension(26, 26));
            setForeground(color);
            setFont(font);
            getAccessibleContext().setAccessibleName(text);
        }

        @Override
        public void setFont(Font font) {
            super.setFont(font);
            if (words != null) {
                words.setFont(font);
            }
        }

        @Override
        public void setForeground(Color color) {
            super.setForeground(color);
            if (words != null) {
                words.setForeground(color);
            }
        }

        /**
         * @param text what the line says now; in the red of errors it is shown as a problem, in its box
         */
        void setText(String text) {
            problem = text != null && !text.isBlank() && Theme.error().equals(getForeground());
            badge.setVisible(problem);
            // In the box the words are in the color of the text, so they read well on the red tint.
            words.setForeground(problem ? Theme.text() : getForeground());
            words.setText(text);
            getAccessibleContext().setAccessibleName(text);
            revalidate();
            repaint();
            // A window that was made as high as its parts needed gets the room of a longer text, so nothing in
            // it is squeezed.
            java.awt.Window window = SwingUtilities.getWindowAncestor(this);
            if (window instanceof JDialog && window.isShowing()) {
                int need = window.getPreferredSize().height;
                if (need > window.getHeight()) {
                    int more = need - window.getHeight();
                    window.setBounds(window.getX(), Math.max(0, window.getY() - more / 2), window.getWidth(), need);
                    window.validate();
                }
            }
        }

        /**
         * @return what the line says now
         */
        String getText() {
            return words.getText();
        }

        /**
         * @param flexible {@code true} if the words wrap at the width the line is given, so they never make
         *                 their form wider
         */
        void setFlexible(boolean flexible) {
            words.setFlexible(flexible);
        }

        /**
         * @return {@code true} while the line shows a problem in its red box
         */
        boolean showsProblem() {
            return problem;
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (!problem) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            RoundRectangle2D box = new RoundRectangle2D.Double(1.2, 1.2, getWidth() - 2.4, getHeight() - 2.4, 14, 14);
            g2.setColor(Theme.mix(Theme.Brand.RED, face(), 0.16));
            g2.fill(box);
            g2.setColor(Theme.Brand.RED);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * Draws the small sign of a language, 27 by 18: a globe for English, and for the others the flag in its own
     * colors (Israel for Hebrew, the Arab flag for Arabic, Russia for Russian, Spain for Spanish).
     *
     * @param g2      the graphics
     * @param lang    the language
     * @param cx      the middle of the sign
     * @param cy      the middle of the sign
     * @param globe   the color of the lines of the globe
     * @param outline the color of the line around a flag
     */
    static void paintLanguageSign(Graphics2D g2, Assets.Texts.Language lang, double cx, double cy, Color globe,
                                  Color outline) {
        if (lang == Assets.Texts.Language.ENGLISH) {
        double r = 10;
            g2.setColor(globe);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
            g2.setStroke(new BasicStroke(1.5f));
            g2.draw(new java.awt.geom.Ellipse2D.Double(cx - r * 0.45, cy - r, r * 0.9, 2 * r));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r, cy, cx + r, cy));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r * 0.85, cy - r * 0.5, cx + r * 0.85, cy - r * 0.5));
            g2.draw(new java.awt.geom.Line2D.Double(cx - r * 0.85, cy + r * 0.5, cx + r * 0.85, cy + r * 0.5));
            return;
        }
        double w = 27;
        double h = 18;
        double x = cx - w / 2;
        double y = cy - h / 2;
        java.awt.geom.RoundRectangle2D whole = new java.awt.geom.RoundRectangle2D.Double(x, y, w, h, 4, 4);
        Shape before = g2.getClip();
        g2.clip(whole);
        switch (lang) {
            case HEBREW -> {
                Color blue = new Color(0x0038B8);
                g2.setColor(Color.WHITE);
                g2.fill(whole);
                g2.setColor(blue);
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + 2.2, w, 2.4));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + h - 4.6, w, 2.4));
                g2.setStroke(new BasicStroke(1.2f));
                double r = 3.4;
                for (int flip = -1; flip <= 1; flip += 2) {
                    java.awt.geom.Path2D tri = new java.awt.geom.Path2D.Double();
                    tri.moveTo(cx, cy - flip * r);
                    tri.lineTo(cx + r * 0.87, cy + flip * r * 0.5);
                    tri.lineTo(cx - r * 0.87, cy + flip * r * 0.5);
                    tri.closePath();
                    g2.draw(tri);
                }
            }
            case ARABIC -> {
                g2.setColor(new Color(0x111111));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y, w, h / 3));
                g2.setColor(new Color(0x007A3D));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + h / 3, w, h / 3));
                g2.setColor(Color.WHITE);
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + 2 * h / 3, w, h / 3 + 1));
                g2.setColor(new Color(0xCE1126));
                java.awt.geom.Path2D tri = new java.awt.geom.Path2D.Double();
                tri.moveTo(x, y);
                tri.lineTo(x + w * 0.38, cy);
                tri.lineTo(x, y + h);
                tri.closePath();
                g2.fill(tri);
            }
            case SPANISH -> {
                g2.setColor(new Color(0xAA151B));
                g2.fill(whole);
                g2.setColor(new Color(0xF1BF00));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + h / 4, w, h / 2));
                g2.setColor(new Color(0xAA151B));
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(x + w * 0.24, cy - 2.6, 4.2, 5.2, 2, 2));
            }
            default -> {
                g2.setColor(Color.WHITE);
                g2.fill(whole);
                g2.setColor(new Color(0x0039A6));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + h / 3, w, h / 3));
                g2.setColor(new Color(0xD52B1E));
                g2.fill(new java.awt.geom.Rectangle2D.Double(x, y + 2 * h / 3, w, h / 3 + 1));
            }
        }
        g2.setClip(before);
        g2.setColor(outline);
        g2.setStroke(new BasicStroke(1.4f));
        g2.draw(whole);
    }
}
