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

        private Font font() {
            return Theme.Fonts.comicFont(size, text);
        }

        @Override
        public Dimension getPreferredSize() {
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

        /**
         * @param table the table whose games are counted; the counter is drawn again when its contents change, and
         *              the screen asks for it when its filter changes
         */
        Counter(JTable table) {
            this.table = table;
            setPreferredSize(new Dimension(430, 46));
            table.getModel().addTableModelListener(e -> repaint());
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            smooth(g2);
            Color ink = Theme.Comic.inkColor();
            int shown = table.getRowCount();
            int total = table.getModel().getRowCount();
            int[] perLevel = new int[Game.Level.values().length];
            for (int r = 0; r < total; r++) {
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
            column = c;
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
            Color stripe = light ? new Color(0xF6F0FF) : Theme.mix(Theme.surface(), Color.WHITE, 0.05);
            g2.setColor(row % 2 == 0 ? face() : stripe);
            g2.fillRect(0, 0, w, h);
            g2.setColor(light ? new Color(0xE4DAF7) : Theme.gridColor());
            g2.fillRect(0, h - 1, w, 1);
            double mid = h / 2.0;
            Color ink = Theme.Comic.inkColor();
            Font bold = Theme.Fonts.baseFont(15, true);
            Font plain = Theme.Fonts.baseFont(15, false);
            g2.setColor(Theme.text());
            if (value instanceof Integer id) {
                String t = "#" + id;
                g2.setFont(Theme.Fonts.comicFont(20f, t));
                centered(g2, t, w, mid);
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
}
