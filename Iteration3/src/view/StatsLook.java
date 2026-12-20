package view;

import model.Question;
import model.QuestionStats;

import javax.swing.*;
import javax.swing.table.TableCellRenderer;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The look of the question statistics page on a computer: soft tiles with a sign and a number, the share of right
 * answers of every topic in two columns, the band of the Question Magnifier with its rainbow line, the rows of its
 * table, and the card of the chosen question with the TRAP! card of its most common mistake. Light colors with thin
 * borders; in the dark look the same colors are mixed with the dark face of the page.
 */
final class StatsLook {

    /** The light lilac of the borders. */
    static final Color LILAC = new Color(0xDDD6FE);
    /** The lilac of a chosen row and of the outline of the search. */
    static final Color LILAC_STRONG = new Color(0xC4B5FD);
    /** The faint lilac of the empty part of a bar. */
    static final Color TRACK = new Color(0xF5F3FF);
    /** The grey violet of small words. */
    static final Color MUTED = new Color(0x7C74A6);
    /** The green, the yellow and the red of a share of right answers: under 40, under 70, and the rest. */
    private static final Color[] SHARE_FILLS = {new Color(0xFDA4AF), new Color(0xFCD34D), new Color(0x86EFAC)};
    private static final Color[] SHARE_WORDS = {new Color(0xBE123C), new Color(0xB45309), new Color(0x15803D)};

    private StatsLook() {
    }

    /**
     * @return {@code true} in the dark look
     */
    static boolean dark() {
        return Theme.mode() == Theme.Mode.DARK;
    }

    /**
     * @param light a light color of the page
     * @return the color; in the dark look mixed with the dark face, so it does not glare
     */
    static Color soft(Color light) {
        return dark() ? Theme.mix(light, Decor.face(), 0.16) : light;
    }

    /**
     * @param color a color that fills a bar, a pill or a border
     * @return the color; in the dark look a little darker, so it does not glare, but still clear
     */
    static Color fill(Color color) {
        return dark() ? Theme.mix(color, Decor.face(), 0.7) : color;
    }

    /**
     * @param word a dark color of words
     * @return the color; in the dark look lighter, so it reads on the dark face
     */
    static Color word(Color word) {
        return dark() ? Theme.mix(word, Color.WHITE, 0.55) : word;
    }

    /**
     * @param share a share of right answers, 0 to 100
     * @return 0 under 40, 1 under 70, 2 from 70
     */
    private static int band(int share) {
        return share < 40 ? 0 : share < 70 ? 1 : 2;
    }

    /**
     * Draws a rounded bar from the side where reading starts on its faint track.
     */
    static void bar(Graphics2D g2, double x, double y, double width, double height, int percent, Color fill,
                    boolean ltr) {
        g2.setColor(soft(TRACK));
        g2.fill(new RoundRectangle2D.Double(x, y, width, height, height, height));
        double part = width * Math.max(0, Math.min(100, percent)) / 100.0;
        if (part <= 0) {
            return;
        }
        g2.setColor(fill(fill));
        g2.fill(new RoundRectangle2D.Double(ltr ? x : x + width - part, y, part, height, height, height));
    }

    /**
     * Draws a pill with a word on it, its left edge at x (its right edge in Hebrew and Arabic).
     *
     * @return the width of the pill
     */
    static double pill(Graphics2D g2, String text, Color fill, double x, double middle, Font font, boolean ltr) {
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        double w = fm.stringWidth(text) + 20;
        double h = fm.getAscent() + 6;
        double left = ltr ? x : x - w;
        // In the dark look too the pill keeps a bright color with dark letters, so yellow and the light colors read.
        g2.setColor(dark() ? Theme.mix(fill, Decor.face(), 0.88) : fill);
        g2.fill(new RoundRectangle2D.Double(left, middle - h / 2, w, h, h, h));
        g2.setColor(Theme.Brand.INK);
        g2.drawString(text, (float) (left + 10), (float) (middle + (fm.getAscent() - fm.getDescent()) / 2.0));
        return w;
    }

    /**
     * A number on a soft tile: a sign on a small square, the number in comic letters, and its name under it.
     */
    static final class Tile extends JComponent {

        private final String sign;
        private final String value;
        private final String caption;
        private final Color face;
        private final Color line;
        private final Color ink;

        /**
         * @param sign    the sign on the small square, such as "✓"
         * @param value   the number, or the name of the hardest topic
         * @param caption what the number is
         * @param face    the light color of the tile
         * @param line    the color of its border and of the small square
         * @param ink     the color of the number and the sign
         */
        Tile(String sign, String value, String caption, Color face, Color line, Color ink) {
            this.sign = sign;
            this.value = value;
            this.caption = caption;
            this.face = face;
            this.line = line;
            this.ink = ink;
            setPreferredSize(new Dimension(240, 62));
            getAccessibleContext().setAccessibleName(value + " " + caption);
        }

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
            boolean ltr = getComponentOrientation().isLeftToRight();
            double w = getWidth() - 2;
            double h = getHeight() - 2;
            RoundRectangle2D tile = new RoundRectangle2D.Double(1, 1, w, h, 16, 16);
            g2.setColor(soft(face));
            g2.fill(tile);
            g2.setColor(fill(line));
            g2.setStroke(new BasicStroke(2f));
            g2.draw(tile);
            double box = 44;
            double boxX = ltr ? 16 : getWidth() - 16 - box;
            double boxY = (getHeight() - box) / 2;
            g2.setColor(dark() ? Theme.mix(line, Decor.face(), 0.35) : line);
            g2.fill(new RoundRectangle2D.Double(boxX, boxY, box, box, 12, 12));
            Font signFont = Theme.Fonts.able(Theme.Fonts.baseFont(24, true), sign);
            g2.setFont(signFont);
            FontMetrics sm = g2.getFontMetrics();
            g2.setColor(word(ink));
            g2.drawString(sign, (float) (boxX + (box - sm.stringWidth(sign)) / 2),
                    (float) (boxY + (box + sm.getAscent() - sm.getDescent()) / 2));
            double textX = ltr ? boxX + box + 12 : 16;
            double room = getWidth() - 16 - box - 12 - 16;
            Font big = Theme.Fonts.fit(g2, value, Theme.Fonts.comicFont(36f, value), room, 18f);
            g2.setFont(big);
            FontMetrics bm = g2.getFontMetrics();
            g2.setColor(word(ink));
            double valueY = getHeight() / 2.0 + 4;
            g2.drawString(value, (float) (ltr ? textX : getWidth() - 16 - box - 12 - bm.stringWidth(value)),
                    (float) valueY);
            g2.setFont(Theme.Fonts.baseFont(14, true));
            FontMetrics cm = g2.getFontMetrics();
            String shown = Theme.Fonts.shortened(cm, caption, room);
            g2.setColor(word(new Color(0x5B5480)));
            g2.drawString(shown, (float) (ltr ? textX : getWidth() - 16 - box - 12 - cm.stringWidth(shown)),
                    (float) (valueY + cm.getAscent() + 4));
            g2.dispose();
        }
    }

    /**
     * The four tiles of the page: answered right, answers given, questions asked so far, and the hardest topic.
     *
     * @param all   the result of every question of the bank
     * @param asked the results of the questions that were answered
     * @return the tiles side by side
     */
    static JComponent tiles(List<QuestionStats.Result> all, List<QuestionStats.Result> asked) {
        QuestionStats.Total total = QuestionStats.total(asked);
        JPanel tiles = new JPanel(new GridLayout(1, 4, 16, 0));
        tiles.setOpaque(false);
        tiles.add(new Tile("\u2713", QuestionStatsPage.percent(total.percentRight()), Assets.Texts.get("stats.right"),
                new Color(0xF0FDF4), new Color(0xBBF7D0), new Color(0x15803D)));
        tiles.add(new Tile("\u270E", String.valueOf(total.answered()), Assets.Texts.get("stats.answers"),
                new Color(0xF5F3FF), LILAC, new Color(0x6D28D9)));
        tiles.add(new Tile("?", Assets.Texts.directional(asked.size() + " / " + all.size()),
                Assets.Texts.get("stats.asked"), new Color(0xEFF6FF), new Color(0xBFDBFE), new Color(0x1D4ED8)));
        String hardest = QuestionStats.byTopic(asked).entrySet().stream()
                .min(Comparator.comparingInt(e -> e.getValue().percentRight()))
                .map(e -> Assets.Texts.topic(e.getKey())).orElse("-");
        tiles.add(new Tile("!", hardest.toUpperCase(Locale.ROOT), Assets.Texts.get("stats.hardest"),
                new Color(0xFFF1F2), new Color(0xFECDD3), new Color(0xBE123C)));
        return tiles;
    }

    /**
     * The share of right answers of every topic that was asked, in two columns: the name, a bar in the topic's
     * color, and the share. The weakest topic comes first.
     */
    static final class TopicGrid extends JComponent {

        private static final int ROW = 25;
        private static final int HEAD = 27;
        private final List<Map.Entry<Question.Topic, QuestionStats.Total>> topics;

        /**
         * @param totals the answers of every topic
         */
        TopicGrid(Map<Question.Topic, QuestionStats.Total> totals) {
            topics = new ArrayList<>(totals.entrySet());
            topics.sort(Comparator.comparingInt(e -> e.getValue().percentRight()));
            int rows = (topics.size() + 1) / 2;
            setPreferredSize(new Dimension(600, HEAD + rows * ROW));
            StringBuilder name = new StringBuilder(Assets.Texts.get("stats.byTopic"));
            topics.forEach(e -> name.append(". ").append(Assets.Texts.topic(e.getKey())).append(' ')
                    .append(QuestionStatsPage.percent(e.getValue().percentRight())));
            getAccessibleContext().setAccessibleName(name.toString());
        }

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
            boolean ltr = getComponentOrientation().isLeftToRight();
            String head = Assets.Texts.get("stats.byTopic").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(20f, head));
            FontMetrics hm = g2.getFontMetrics();
            g2.setColor(dark() ? Color.WHITE : Theme.Brand.INK);
            g2.drawString(head, ltr ? 0 : getWidth() - hm.stringWidth(head), hm.getAscent());
            g2.setFont(Theme.Fonts.baseFont(15, true));
            FontMetrics fm = g2.getFontMetrics();
            double gap = 60;
            double column = (getWidth() - gap) / 2;
            double names = 180;
            double values = 48;
            for (int i = 0; i < topics.size(); i++) {
                Map.Entry<Question.Topic, QuestionStats.Total> topic = topics.get(i);
                int row = i / 2;
                int col = i % 2;
                double left = col == 0 ? 0 : column + gap;
                double x = ltr ? left : getWidth() - left - column;
                double y = HEAD + row * ROW;
                double base = y + (ROW + fm.getAscent() - fm.getDescent()) / 2.0;
                String name = Theme.Fonts.shortened(fm, Assets.Texts.topic(topic.getKey()), names - 10);
                String value = QuestionStatsPage.percent(topic.getValue().percentRight());
                g2.setColor(Theme.text());
                g2.drawString(name, (float) (ltr ? x : x + column - fm.stringWidth(name)), (float) base);
                g2.setColor(word(new Color(0x5B5480)));
                g2.drawString(value, (float) (ltr ? x + column - fm.stringWidth(value) : x), (float) base);
                double barX = ltr ? x + names : x + values + 10;
                double barWidth = column - names - values - 10;
                bar(g2, barX, y + ROW / 2.0 - 7, barWidth, 14, topic.getValue().percentRight(),
                        Theme.topicColor(topic.getKey()), ltr);
            }
            g2.dispose();
        }
    }

    /**
     * The sign of the Question Magnifier: a magnifying glass in a white circle with a lilac ring.
     */
    static JComponent magnifierSign(int size) {
        return Decor.magnifierBadge(size);
    }

    /**
     * The band of the Question Magnifier: a light wash of pink, lilac and cyan under the rainbow line, with a thin
     * lilac border.
     *
     * @return the band, with a border layout for its title and its tools
     */
    static JPanel magnifierBand() {
        JPanel band = new JPanel(new BorderLayout(12, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D shape = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 14, 14);
                g2.setPaint(new LinearGradientPaint(0, 0, Math.max(1, getWidth()), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{soft(new Color(0xFDF2F8)), soft(new Color(0xF5F3FF)), soft(new Color(0xECFEFF))}));
                g2.fill(shape);
                Shape clip = g2.getClip();
                g2.clip(shape);
                g2.setPaint(new LinearGradientPaint(0, 0, Math.max(1, getWidth()), 0, new float[]{0f, 0.5f, 1f},
                        new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
                g2.fill(new Rectangle2D.Double(0, 0, getWidth(), 5));
                g2.setClip(clip);
                g2.setColor(fill(new Color(0xE9D5FF)));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(shape);
                g2.dispose();
            }
        };
        band.setOpaque(false);
        band.setBorder(BorderFactory.createEmptyBorder(12, 16, 8, 16));
        return band;
    }

    /**
     * @return the title of the Question Magnifier: its sign, then its name in white comic letters on the pink and blue
     *         ribbon of the game's titles
     */
    static JComponent magnifierTitle() {
        JPanel title = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        title.setOpaque(false);
        title.add(magnifierSign(42));
        title.add(new Decor.Ribbon(Assets.Texts.get("stats.magnifier").toUpperCase(Locale.ROOT), 22f));
        return title;
    }

    /**
     * The titles of the columns of the magnifier's table: small grey violet capitals.
     */
    static final class HeadCell extends JLabel implements TableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            setText(String.valueOf(value).toUpperCase(Locale.ROOT));
            setFont(Theme.Fonts.baseFont(12, true));
            setForeground(word(MUTED));
            setOpaque(true);
            setBackground(Decor.face());
            boolean number = column == 2;
            setHorizontalAlignment(number ? CENTER : t.getComponentOrientation().isLeftToRight() ? LEFT : RIGHT);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            return this;
        }
    }

    /**
     * A cell of the magnifier's table. Each row is a white rounded strip with a thin outline (lilac when chosen): the
     * question with its number, the topic on a pill, how many answers, and the share answered right as a bar in green,
     * yellow or red with the share next to it.
     */
    static final class RowCell extends JComponent implements TableCellRenderer {

        private Object value;
        private int column;
        private int columns;
        private boolean chosen;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
                                                       int row, int column) {
            this.value = value;
            this.column = column;
            this.columns = t.getColumnCount();
            this.chosen = selected;
            setComponentOrientation(t.getComponentOrientation());
            setToolTipText(column == 0 && value != null ? value.toString() : null);
            return this;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            int w = getWidth();
            int h = getHeight();
            // The part of the strip in this cell: rounded only at the two ends of the row.
            boolean first = column == 0;
            boolean last = column == columns - 1;
            boolean roundStart = ltr ? first : last;
            boolean roundEnd = ltr ? last : first;
            double from = roundStart ? 1 : -12;
            double to = roundEnd ? w - 1 : w + 12;
            RoundRectangle2D strip = new RoundRectangle2D.Double(from, 1, to - from, h - 2, 12, 12);
            Shape clip = g2.getClip();
            g2.clip(new Rectangle2D.Double(0, 0, w, h));
            g2.setColor(chosen ? (dark() ? Theme.mix(Theme.Brand.PURPLE, Decor.face(), 0.25) : TRACK)
                    : dark() ? Theme.surface() : Color.WHITE);
            g2.fill(strip);
            g2.setColor(chosen ? fill(LILAC_STRONG) : dark() ? Theme.mix(LILAC, Decor.face(), 0.3)
                    : new Color(0xEFE9FB));
            g2.setStroke(new BasicStroke(chosen ? 2.5f : 1.5f));
            g2.draw(strip);
            g2.setClip(clip);
            switch (column) {
                case 0 -> paintQuestion(g2, w, h, ltr);
                case 1 -> {
                    String topic = String.valueOf(value);
                    Font font = Theme.Fonts.baseFont(12, true);
                    Color fill = new Color(0xEDE9FE);
                    for (Question.Topic each : Question.Topic.values()) {
                        if (Assets.Texts.topic(each).equals(topic)) {
                            fill = Theme.topicColor(each);
                        }
                    }
                    g2.setFont(font);
                    String shown = Theme.Fonts.shortened(g2.getFontMetrics(), topic, w - 34 + 12);
                    pill(g2, shown, fill, ltr ? 6 : w - 6, h / 2.0, font, ltr);
                }
                case 2 -> {
                    g2.setFont(Theme.Fonts.baseFont(15, true));
                    FontMetrics fm = g2.getFontMetrics();
                    String text = String.valueOf(value);
                    g2.setColor(Theme.text());
                    g2.drawString(text, (w - fm.stringWidth(text)) / 2f, (h + fm.getAscent() - fm.getDescent()) / 2f);
                }
                default -> {
                    int share = value instanceof Integer i ? i : 0;
                    int band = band(share);
                    String text = QuestionStatsPage.percent(share);
                    g2.setFont(Theme.Fonts.baseFont(15, true));
                    FontMetrics fm = g2.getFontMetrics();
                    double label = 46;
                    double barWidth = w - label - 26;
                    bar(g2, ltr ? 8 : label + 18, h / 2.0 - 6, barWidth, 12, share, SHARE_FILLS[band], ltr);
                    g2.setColor(word(SHARE_WORDS[band]));
                    g2.drawString(text, (float) (ltr ? w - 10 - fm.stringWidth(text) : 10),
                            (h + fm.getAscent() - fm.getDescent()) / 2f);
                }
            }
            g2.dispose();
        }

        /**
         * The question: its number in grey violet, then its words in bold.
         */
        private void paintQuestion(Graphics2D g2, int w, int h, boolean ltr) {
            String text = String.valueOf(value);
            String number = "";
            String words = text;
            if (text.startsWith("#") && text.indexOf(' ') > 0) {
                number = text.substring(0, text.indexOf(' '));
                words = text.substring(text.indexOf(' ')).strip();
            }
            Font numberFont = Theme.Fonts.baseFont(13, true);
            Font wordsFont = Theme.Fonts.baseFont(14, true);
            g2.setFont(numberFont);
            FontMetrics nm = g2.getFontMetrics();
            double numberWidth = nm.stringWidth(number) + 8;
            g2.setFont(wordsFont);
            FontMetrics wm = g2.getFontMetrics();
            String shown = Theme.Fonts.shortened(wm, words, w - 22 - numberWidth);
            float base = (h + wm.getAscent() - wm.getDescent()) / 2f;
            if (ltr) {
                g2.setFont(numberFont);
                g2.setColor(word(MUTED));
                g2.drawString(number, 12, base);
                g2.setFont(wordsFont);
                g2.setColor(Theme.text());
                g2.drawString(shown, (float) (12 + numberWidth), base);
            } else {
                g2.setFont(numberFont);
                g2.setColor(word(MUTED));
                g2.drawString(number, w - 12 - nm.stringWidth(number), base);
                g2.setFont(wordsFont);
                g2.setColor(Theme.text());
                g2.drawString(Assets.Texts.directional(shown), (float) (w - 12 - numberWidth - wm.stringWidth(shown)),
                        base);
            }
        }
    }

    /** The colors of the letters A to D on the keys of the chosen question (the right answer's letter is green). */
    private static final Color[] LETTER_COLORS = {Theme.Brand.PINK, new Color(0x2E9BFF), new Color(0xF59E0B),
            new Color(0x8B5CF6)};
    private static final Color RIGHT_GREEN = new Color(0x22C55E);

    /**
     * Paints the card of the chosen question (Round 11, option A) and, under it, the TRAP! card of its most common
     * mistake. A comic card with an ink line, a hard shadow and the rainbow stripe: the question's number, topic and
     * level on pills and how often it was answered at the other end, the question, and its four answers as comic keys
     * in two rows. Each key has its letter in a colored circle, how many chose it, a thick bar and the share in big
     * comic numbers; the right answer is green with CORRECT on a sticker at its corner. In Hebrew and Arabic
     * everything is turned round.
     *
     * @param g2     where to paint
     * @param owner  the component painted on, for the reading direction
     * @param result the chosen question, or {@code null}
     * @param w      the width
     * @param h      the height
     */
    static void paintCard(Graphics2D g2, Component owner, QuestionStats.Result result, double w, double h) {
        boolean ltr = owner.getComponentOrientation().isLeftToRight();
        double trapHeight = 78;
        double cardHeight = h - trapHeight - 14 - 5;
        // The comic card: the ink shadow, the face, the rainbow stripe along its top and the ink line.
        Color ink = Theme.Comic.inkColor();
        g2.setColor(ink);
        g2.fill(new RoundRectangle2D.Double(6, 6, w - 7, cardHeight - 5, 18, 18));
        RoundRectangle2D card = new RoundRectangle2D.Double(1, 1, w - 7, cardHeight - 5, 18, 18);
        g2.setColor(dark() ? Theme.surface() : Color.WHITE);
        g2.fill(card);
        Shape clip = g2.getClip();
        g2.clip(card);
        g2.setPaint(new LinearGradientPaint(0, 0, (float) w, 0, new float[]{0f, 0.5f, 1f},
                new Color[]{Theme.Brand.PINK, Theme.Brand.PURPLE, Theme.Brand.CYAN}));
        g2.fill(new Rectangle2D.Double(0, 0, w, 7));
        g2.setClip(clip);
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(2.5f));
        g2.draw(card);
        double x = 20;
        double width = w - 46;
        if (result == null) {
            g2.setFont(Theme.Fonts.baseFont(15, true));
            g2.setColor(Theme.textMuted());
            String none = Assets.Texts.get("stats.none");
            g2.drawString(Assets.Texts.directional(none),
                    (float) (ltr ? x : x + width - g2.getFontMetrics().stringWidth(none)), 40f);
            return;
        }
        Question question = Assets.Texts.question(result.question());
        paintCardHead(g2, result, question, x, width, 30, ltr);
        // The question.
        g2.setFont(Theme.Fonts.baseFont(18, true));
        g2.setColor(Theme.text());
        double y = QuestionStatsPage.QuestionCard.drawLines(g2, question.text(), x, 50, width, 2, ltr) + 20;
        // The four answers as comic keys in two rows.
        int total = Math.max(1, result.answered());
        int correct = question.correctIndex();
        double gap = 12;
        double keyW = (width - gap) / 2;
        double keyH = Math.max(104, (cardHeight - y - 22 - gap) / 2);
        for (int i = 0; i < question.answers().size() && i < 4; i++) {
            boolean right = i == correct;
            int picked = result.picks().get(i);
            int share = Math.round(100f * picked / total);
            int col = i % 2;
            double kx = ltr ? x + col * (keyW + gap) : x + width - keyW - col * (keyW + gap);
            double ky = y + (i / 2) * (keyH + gap);
            paintAnswerKey(g2, question.answers().get(i), i, right, picked, share, kx, ky, keyW, keyH, ltr);
        }
        paintTrap(g2, result, question, 1, h - trapHeight - 5, w - 2, trapHeight, ltr);
    }

    /**
     * The head of the card of the chosen question: its number, topic and level on pills with an ink line, and how
     * often it was answered on a lilac chip with two small people at the other end.
     */
    private static void paintCardHead(Graphics2D g2, QuestionStats.Result result, Question question, double x,
                                      double width, double middle, boolean ltr) {
        Font pillFont = Theme.Fonts.baseFont(13, true);
        String number = "#" + result.question().id();
        Object[][] pills = {{number, Theme.Brand.PURPLE, Theme.Fonts.comicFont(19f, number), Color.WHITE},
                {Assets.Texts.topic(question.topic()), Theme.topicColor(question.topic()), pillFont, Theme.Brand.INK},
                {Assets.Texts.level(question.level()), switch (question.level()) {
                    case EASY -> Keys.ComicLook.EASY;
                    case MEDIUM -> Keys.ComicLook.MEDIUM;
                    case HARD -> Keys.ComicLook.HARD;
                }, pillFont, Theme.Brand.INK}};
        double at = ltr ? x : x + width;
        for (Object[] pill : pills) {
            String text = (String) pill[0];
            Font font = (Font) pill[2];
            double pw = g2.getFontMetrics(font).stringWidth(text) + 22;
            inkPill(g2, text, (Color) pill[1], ltr ? at : at - pw, middle, font, (Color) pill[3]);
            at += ltr ? pw + 8 : -pw - 8;
        }
        String times = Assets.Texts.get("stats.answeredN", result.answered());
        g2.setFont(Theme.Fonts.baseFont(13, true));
        FontMetrics fm = g2.getFontMetrics();
        double tw = fm.stringWidth(times) + 40;
        double th = 28;
        double left = ltr ? x + width - tw : x;
        g2.setColor(dark() ? Theme.mix(new Color(0x8B5CF6), Decor.face(), 0.3) : new Color(0xF3EEFF));
        g2.fill(new RoundRectangle2D.Double(left, middle - th / 2, tw, th, th, th));
        g2.setColor(new Color(0xC4B5FD));
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(new RoundRectangle2D.Double(left, middle - th / 2, tw, th, th, th));
        // Two small people at the start of the chip.
        double px = ltr ? left + 12 : left + tw - 28;
        g2.setColor(new Color(0x8B5CF6));
        g2.fill(new Ellipse2D.Double(px, middle - 8, 7, 7));
        g2.fill(new RoundRectangle2D.Double(px - 2, middle, 11, 7, 6, 6));
        g2.setColor(new Color(0xC084FC));
        g2.fill(new Ellipse2D.Double(px + 8, middle - 7, 6, 6));
        g2.fill(new RoundRectangle2D.Double(px + 6, middle, 10, 6, 6, 6));
        g2.setColor(dark() ? Color.WHITE : new Color(0x5B21B6));
        g2.drawString(Assets.Texts.directional(times), (float) (ltr ? px + 20 : px - 4 - fm.stringWidth(times)),
                (float) (middle + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    /**
     * A pill with an ink line and a hard ink shadow under it, as the pills of the game's question window.
     */
    private static void inkPill(Graphics2D g2, String text, Color fill, double x, double middle, Font font,
                                Color words) {
        g2.setFont(font);
        FontMetrics fm = g2.getFontMetrics();
        double w = fm.stringWidth(text) + 22;
        double h = fm.getAscent() + 10;
        Color ink = Theme.Comic.inkColor();
        g2.setColor(ink);
        g2.fill(new RoundRectangle2D.Double(x, middle - h / 2 + 2.5, w, h, h, h));
        RoundRectangle2D pill = new RoundRectangle2D.Double(x, middle - h / 2, w, h, h, h);
        g2.setColor(fill);
        g2.fill(pill);
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(1.8f));
        g2.draw(pill);
        g2.setColor(words);
        g2.drawString(Assets.Texts.directional(text), (float) (x + 11),
                (float) (middle + (fm.getAscent() - fm.getDescent()) / 2.0));
    }

    /**
     * One answer of the chosen question as a comic key: its letter in a colored circle, the answer beside it, how
     * many chose it, a thick bar and the share in big comic numbers; the right one is green with a CORRECT sticker.
     */
    private static void paintAnswerKey(Graphics2D g2, String answer, int index, boolean right, int picked, int share,
                                       double kx, double ky, double keyW, double keyH, boolean ltr) {
        Color ink = Theme.Comic.inkColor();
        g2.setColor(right ? new Color(0x16A34A) : new Color(0xC4B5FD));
        g2.fill(new RoundRectangle2D.Double(kx, ky + 4, keyW, keyH - 4, 14, 14));
        RoundRectangle2D key = new RoundRectangle2D.Double(kx, ky, keyW, keyH - 4, 14, 14);
        g2.setColor(right ? (dark() ? new Color(0x14532D) : new Color(0xDCFCE7)) : dark() ? Theme.surface()
                : Color.WHITE);
        g2.fill(key);
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(2f));
        g2.draw(key);
        // The letter in its circle, at the start of the key.
        double cx = ltr ? kx + 25 : kx + keyW - 25;
        Ellipse2D circle = new Ellipse2D.Double(cx - 15, ky + 10, 30, 30);
        g2.setColor(right ? RIGHT_GREEN : LETTER_COLORS[index % LETTER_COLORS.length]);
        g2.fill(circle);
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(1.8f));
        g2.draw(circle);
        String letter = String.valueOf((char) ('A' + index));
        Font letterFont = Theme.Fonts.comicFont(20f, letter);
        FontMetrics lm = g2.getFontMetrics(letterFont);
        Theme.Comic.outlinedText(g2, letter, letterFont, cx, ky + 25 + (lm.getAscent() - lm.getDescent()) / 2.0,
                Color.WHITE, 2f);
        // The answer beside the letter, on two lines when it is long.
        g2.setFont(Theme.Fonts.baseFont(14, true));
        FontMetrics am = g2.getFontMetrics();
        g2.setColor(Theme.text());
        double lineY = ky + 12;
        for (String line : twoLines(am, answer, keyW - 62)) {
            String shown = Assets.Texts.directional(line);
            g2.drawString(shown, (float) (ltr ? kx + 48 : kx + keyW - 48 - am.stringWidth(shown)),
                    (float) (lineY + am.getAscent()));
            lineY += am.getHeight();
        }
        if (right) {
            // CORRECT on a green sticker, a little turned, on the far corner.
            String word = "\u2713 " + Assets.Texts.get("stats.correct").toUpperCase(Locale.ROOT);
            g2.setFont(Theme.Fonts.comicFont(15f, word));
            double bw = Theme.Fonts.mixedWidth(g2, word) + 14;
            Graphics2D sticker = (Graphics2D) g2.create();
            sticker.translate(ltr ? kx + keyW - bw / 2 - 8 : kx + bw / 2 + 8, ky + 2);
            sticker.rotate(ltr ? 0.08 : -0.08);
            RoundRectangle2D tag = new RoundRectangle2D.Double(-bw / 2, -11, bw, 22, 8, 8);
            sticker.setColor(RIGHT_GREEN);
            sticker.fill(tag);
            sticker.setColor(ink);
            sticker.setStroke(new BasicStroke(1.8f));
            sticker.draw(tag);
            sticker.setColor(Color.WHITE);
            FontMetrics cm = sticker.getFontMetrics();
            Theme.Fonts.drawMixed(sticker, word, (float) (-Theme.Fonts.mixedWidth(sticker, word) / 2.0),
                    (float) ((cm.getAscent() - cm.getDescent()) / 2.0));
            sticker.dispose();
        }
        // How many chose it, the thick bar and the share in big comic numbers.
        String percent = QuestionStatsPage.percent(share);
        Font percentFont = Theme.Fonts.comicFont(26f, percent);
        double pw = g2.getFontMetrics(percentFont).stringWidth(percent);
        double barY = ky + keyH - 30;
        double barW = keyW - 30 - pw - 10;
        double barX = ltr ? kx + 12 : kx + keyW - 12 - barW;
        String chose = picked == 0 ? Assets.Texts.get("stats.nobody") : Assets.Texts.get("stats.chose", picked);
        g2.setFont(Theme.Fonts.baseFont(12, true));
        g2.setColor(Theme.textMuted());
        String shownChose = Assets.Texts.directional(chose);
        g2.drawString(shownChose, (float) (ltr ? kx + 12 : kx + keyW - 12 - g2.getFontMetrics().stringWidth(shownChose)),
                (float) (barY - 7));
        RoundRectangle2D track = new RoundRectangle2D.Double(barX, barY, barW, 12, 12, 12);
        g2.setColor(dark() ? Theme.mix(new Color(0x8B5CF6), Decor.face(), 0.2) : new Color(0xF1EDFC));
        g2.fill(track);
        if (share > 0) {
            double part = Math.max(12, barW * share / 100.0);
            Color from = right ? new Color(0x4ADE80) : new Color(0xFDA4AF);
            Color to = right ? new Color(0x16A34A) : new Color(0xF43F5E);
            g2.setPaint(ltr ? new GradientPaint((float) barX, 0, from, (float) (barX + barW), 0, to)
                    : new GradientPaint((float) (barX + barW), 0, from, (float) barX, 0, to));
            g2.fill(new RoundRectangle2D.Double(ltr ? barX : barX + barW - part, barY, part, 12, 12, 12));
        }
        g2.setColor(ink);
        g2.setStroke(new BasicStroke(1.5f));
        g2.draw(track);
        Color shareColor = right ? new Color(0x16A34A) : picked > 0 ? new Color(0xE11D48) : new Color(0x9CA3AF);
        Theme.Comic.outlinedText(g2, percent, percentFont, ltr ? kx + keyW - 12 - pw / 2 : kx + 12 + pw / 2,
                barY + 12, shareColor, 0f);
    }

    /**
     * @return the words broken between words into one or two lines that fit the width; the second ends with "…" when
     *         the words are longer
     */
    static List<String> twoLines(FontMetrics fm, String text, double width) {
        if (fm.stringWidth(text) <= width) {
            return List.of(text);
        }
        String[] words = text.split(" ");
        StringBuilder first = new StringBuilder();
        int word = 0;
        while (word < words.length && fm.stringWidth((first + " " + words[word]).strip()) <= width) {
            first.append(first.length() == 0 ? "" : " ").append(words[word++]);
        }
        if (first.length() == 0) {
            return List.of(Theme.Fonts.shortened(fm, text, width));
        }
        StringBuilder rest = new StringBuilder();
        while (word < words.length) {
            rest.append(rest.length() == 0 ? "" : " ").append(words[word++]);
        }
        return List.of(first.toString(), Theme.Fonts.shortened(fm, rest.toString(), width));
    }

    /**
     * The TRAP! card: a red comic burst, MOST COMMON MISTAKE, the wrong answer chosen most, and how many chose it, on
     * a pink dotted card. When nobody answered wrong, it says so on a green card without the burst.
     */
    private static void paintTrap(Graphics2D g2, QuestionStats.Result result, Question question, double x, double y,
                                  double w, double h, boolean ltr) {
        int mistake = result.commonMistake();
        boolean none = mistake < 0;
        Color line = none ? new Color(0xBBF7D0) : new Color(0xFECDD3);
        RoundRectangle2D card = new RoundRectangle2D.Double(x, y, w, h, 16, 16);
        g2.setColor(soft(line));
        g2.fill(new RoundRectangle2D.Double(x, y + 5, w, h, 16, 16));
        g2.setColor(soft(none ? new Color(0xF0FDF4) : new Color(0xFFF5F6)));
        g2.fill(card);
        Shape clip = g2.getClip();
        g2.clip(card);
        g2.setColor(soft(line));
        for (double dy = y + 6; dy < y + h; dy += 12) {
            for (double dx = x + 6; dx < x + w; dx += 12) {
                g2.fill(new Ellipse2D.Double(dx - 1.3, dy - 1.3, 2.6, 2.6));
            }
        }
        g2.setClip(clip);
        g2.setColor(fill(line));
        g2.setStroke(new BasicStroke(2f));
        g2.draw(card);
        double textX = ltr ? x + 136 : x + 18;
        double room = w - 136 - 18;
        if (none) {
            textX = ltr ? x + 18 : x + 18;
            room = w - 36;
            g2.setFont(Theme.Fonts.baseFont(15, true));
            g2.setColor(word(new Color(0x15803D)));
            String text = Assets.Texts.get("stats.noMistake");
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (float) (ltr ? textX : x + w - 18 - fm.stringWidth(text)),
                    (float) (y + (h + fm.getAscent() - fm.getDescent()) / 2));
            return;
        }
        // The red burst with TRAP! on it, slanted.
        double cx = ltr ? x + 66 : x + w - 66;
        double cy = y + h / 2;
        Graphics2D burst = (Graphics2D) g2.create();
        burst.translate(cx, cy);
        burst.rotate(-0.14);
        Path2D star = new Path2D.Double();
        int points = 20;
        for (int i = 0; i < points; i++) {
            double a = -Math.PI / 2 + i * Math.PI * 2 / points;
            double r = i % 2 == 0 ? 1 : 0.72;
            double px = Math.cos(a) * 54 * r;
            double py = Math.sin(a) * 42 * r;
            if (i == 0) {
                star.moveTo(px, py);
            } else {
                star.lineTo(px, py);
            }
        }
        star.closePath();
        burst.setColor(new Color(0xFB7185));
        burst.fill(star);
        String trap = Assets.Texts.get("stats.trap");
        Font trapFont = Theme.Fonts.comicFont(24f, trap);
        burst.setFont(trapFont);
        FontMetrics bm = burst.getFontMetrics();
        burst.setColor(Color.WHITE);
        burst.drawString(trap, (float) (-bm.stringWidth(trap) / 2.0),
                (float) ((bm.getAscent() - bm.getDescent()) / 2.0));
        burst.dispose();
        // The words.
        String title = Assets.Texts.get("stats.mistakeTitle");
        g2.setFont(Theme.Fonts.baseFont(12, true));
        FontMetrics tm = g2.getFontMetrics();
        g2.setColor(word(new Color(0xBE123C)));
        double line1 = y + 26;
        g2.drawString(title, (float) (ltr ? textX : textX + room - tm.stringWidth(title)), (float) line1);
        String answer = (char) ('A' + mistake) + " \u00B7 " + question.answers().get(mistake).toUpperCase(Locale.ROOT);
        Font big = Theme.Fonts.fit(g2, answer, Theme.Fonts.comicFont(27f, answer), room, 15f);
        g2.setFont(big);
        FontMetrics am = g2.getFontMetrics();
        String shown = Theme.Fonts.shortened(am, answer, room);
        g2.setColor(dark() ? Color.WHITE : Theme.Brand.INK);
        double line2 = line1 + am.getAscent() + 2;
        g2.drawString(Assets.Texts.directional(shown), (float) (ltr ? textX : textX + room - am.stringWidth(shown)),
                (float) line2);
        String chose = Assets.Texts.get("stats.playersChose", result.picks().get(mistake), result.answered());
        g2.setFont(Theme.Fonts.baseFont(14, true));
        FontMetrics cm = g2.getFontMetrics();
        g2.setColor(word(new Color(0xBE123C)));
        g2.drawString(Assets.Texts.directional(chose), (float) (ltr ? textX : textX + room - cm.stringWidth(chose)),
                (float) (line2 + cm.getAscent() + 6));
    }
}
