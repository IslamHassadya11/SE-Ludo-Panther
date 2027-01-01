package view;

import model.PlayerAccounts;
import model.Shop;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The parts the pages of a logged-in player share (Profile, Friends, Panther Shop, My report): the card of the page
 * with its ribbon title and the line of the team, the player card on top, boxes with a colored heading band, soft
 * boxes inside them, bars, percent rings and round panthers.
 */
final class PlayerParts {

    /** The room a page leaves between its ribbon title and what stands under it, where the page asks for it. */
    static final int UNDER_RIBBON = 12;
    /** How light a color may be and still read on white paper, from 0 (black) to 1 (white). */
    private static final double PAPER_LIGHTEST = 0.52;
    static final Color INK = new Color(0x24203A);
    static final Color PURPLE = new Color(0x7C3AED);
    static final Color GREEN = new Color(0x16A34A);
    static final Color TEAL = new Color(0x0E7490);
    static final Color PINK = new Color(0xDB2777);

    private PlayerParts() {
    }

    /**
     * Arranges a page: Back in the corner where reading starts, and under it the card with the stripe along its top,
     * the title on its ribbon, the content and the line of the team.
     *
     * @param screen  the screen
     * @param back    its Back key
     * @param title   the title on the ribbon
     * @param content what the page shows
     */
    static void page(JComponent screen, Widgets.Button back, String title, JComponent content) {
        screen.removeAll();
        screen.setLayout(new GridBagLayout());
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(8, 22, 8, 22));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        card.add(new Decor.RibbonTitle(title, 28f, null), c);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(2, 0, 0, 0);
        card.add(content, c);
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(6, 0, 0, 0);
        card.add(SettingsPanel.aboutStrip(), c);
        GridBagConstraints b = new GridBagConstraints();
        b.gridx = 0;
        b.gridy = 0;
        b.weightx = 1;
        b.anchor = GridBagConstraints.LINE_START;
        b.insets = new Insets(26, 26, 0, 26);
        screen.add(back, b);
        b.gridy = 1;
        b.weighty = 1;
        b.anchor = GridBagConstraints.CENTER;
        b.insets = new Insets(4, 0, 6, 0);
        screen.add(card, b);
        Assets.Texts.applyOrientation(screen);
    }

    /**
     * Arranges a page that is reached through a tab: the first line with Back, the ribbon of the group and its tabs,
     * and under it the card with the stripe along its top. The card starts with a heading in its middle, the name of
     * the page between two pictures with one line under it, and a stripe line; then the content and the line of the
     * team.
     *
     * @param screen  the screen
     * @param back    its Back key
     * @param tab     the tab of this page
     * @param heading the heading in the middle of the card
     * @param content what the page shows
     */
    static void tabbedPage(JComponent screen, Widgets.Button back, ScreenTabs.Tab tab, JComponent heading,
                           JComponent content) {
        screen.removeAll();
        screen.setLayout(new BorderLayout());
        screen.setBorder(BorderFactory.createEmptyBorder(ScreenTabs.TOP, 26, 0, 26));
        Keys.StripedCard card = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(8, 22, 8, 22));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(6, 2, 8, 2);
        JPanel block = new JPanel(new BorderLayout(0, 8));
        block.setOpaque(false);
        block.add(heading, BorderLayout.CENTER);
        block.add(ScreenTabs.neonLine(), BorderLayout.SOUTH);
        card.add(block, c);
        c.gridy++;
        c.insets = new Insets(2, 0, 0, 0);
        card.add(content, c);
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(6, 0, 0, 0);
        card.add(SettingsPanel.aboutStrip(), c);
        screen.add(ScreenTabs.topLine(back, tab), BorderLayout.NORTH);
        // The card starts right under the first line, so the tabs stand on its edge.
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        GridBagConstraints m = new GridBagConstraints();
        m.weightx = 1;
        m.weighty = 1;
        m.anchor = GridBagConstraints.NORTH;
        m.insets = new Insets(0, 0, 6, 0);
        holder.add(card, m);
        screen.add(holder, BorderLayout.CENTER);
        Assets.Texts.applyOrientation(screen);
    }

    /**
     * @param text the words
     * @param from the color where reading starts
     * @param to   the color at the other end
     * @param size the size of the letters
     * @return a key of these pages
     */
    static Widgets.Button key(String text, Color from, Color to, float size) {
        Widgets.Button key = new Widgets.Button(text, from, true);
        key.setGradient(from, to);
        key.setFont(Theme.Fonts.baseFont(Math.max(13.5f, size), true));
        key.setBorder(BorderFactory.createEmptyBorder(7, 18, 8, 18));
        key.setPreferredSize(null);
        return key;
    }

    /**
     * A key of a card in the plain letters of the cards: a round pill in a color, on a darker side, with dark
     * letters. It is the clean key for the small actions of a card (All friends, Invite to room, See all, My
     * report), where the comic letters of the large keys would be too loud.
     *
     * @param text  the words on the key
     * @param color the color of the key
     * @return the key
     */
    static JButton pillKey(String text, Color color) {
        JButton key = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean down = getModel().isArmed() && getModel().isPressed();
                double w = getWidth() - 3;
                double h = getHeight() - Keys.DEPTH - 3;
                double top = down ? 1.5 + Keys.DEPTH : 1.5;
                if (!down) {
                    RoundRectangle2D under = new RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, h, h);
                    g2.setColor(Theme.mix(color, Color.BLACK, 0.72));
                    g2.fill(under);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(2f));
                    g2.draw(under);
                }
                RoundRectangle2D face = new RoundRectangle2D.Double(1.5, top, w, h, h, h);
                g2.setColor(getModel().isRollover() ? Theme.mix(color, Color.WHITE, 0.82) : color);
                g2.fill(face);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(face);
                g2.setFont(getFont());
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Theme.Brand.INK);
                Theme.Fonts.drawMixed(g2, getText(), (float) (1.5 + (w - Theme.Fonts.mixedWidth(g2, getText())) / 2),
                        (float) (top + (h + fm.getAscent() - fm.getDescent()) / 2));
                g2.dispose();
            }

            @Override
            public Dimension getPreferredSize() {
                FontMetrics fm = getFontMetrics(getFont());
                return new Dimension(fm.stringWidth(getText()) + 34 + Theme.textSlack(fm, getText()),
                        fm.getHeight() + 14 + Keys.DEPTH);
            }
        };
        key.setFont(Theme.Fonts.BOLD);
        key.setContentAreaFilled(false);
        key.setBorderPainted(false);
        key.setFocusPainted(false);
        key.setOpaque(false);
        key.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return key;
    }

    /**
     * @param text  the words
     * @param size  the size of the letters
     * @param bold  {@code true} for bold letters
     * @param color the color of the letters
     * @return a label
     */
    static JLabel label(String text, float size, boolean bold, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.Fonts.baseFont(size, bold));
        label.setForeground(color);
        return label;
    }

    /**
     * @return an empty see-through column: its parts stand one under the other
     */
    static JPanel column() {
        JPanel column = new JPanel();
        column.setOpaque(false);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        return column;
    }

    /**
     * @param align where the parts stand, as in {@link FlowLayout}
     * @param gap   the room between two parts
     * @param parts the parts
     * @return a see-through line with the parts side by side
     */
    static JPanel line(int align, int gap, JComponent... parts) {
        JPanel line = new JPanel(new FlowLayout(align, gap, 0));
        line.setOpaque(false);
        for (JComponent part : parts) {
            line.add(part);
        }
        return line;
    }

    /**
     * @param gap   the room between two parts
     * @param parts the parts
     * @return a see-through row that starts right where reading starts, with no room before its first part
     */
    static JPanel row(int gap, JComponent... parts) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new BoxLayout(row, BoxLayout.LINE_AXIS));
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                row.add(Box.createHorizontalStrut(gap));
            }
            parts[i].setAlignmentY(0.5f);
            // No part grows: each keeps the size it asks for.
            parts[i].setMaximumSize(parts[i].getPreferredSize());
            row.add(parts[i]);
        }
        row.add(Box.createHorizontalGlue());
        return row;
    }

    /**
     * Makes a part of a column start where reading starts and stay as high as it wants to be.
     *
     * @param part the part
     * @param <T>  its kind
     * @return the part
     */
    static <T extends JComponent> T leading(T part) {
        part.setAlignmentX(0f);
        part.setMaximumSize(new Dimension(Integer.MAX_VALUE, part.getPreferredSize().height));
        return part;
    }

    /**
     * Makes a part of a column stand in the middle of its line.
     *
     * @param part the part
     * @param <T>  its kind
     * @return the part
     */
    static <T extends JComponent> T centered(T part) {
        if (part instanceof JLabel label) {
            label.setHorizontalAlignment(SwingConstants.CENTER);
        }
        return leading(part);
    }

    /**
     * @param text  a few words
     * @param color the color of the tag
     * @return a small tag: dark bold letters on a color
     */
    static JLabel tag(String text, Color color) {
        JLabel tag = label(" " + text + " ", 11.5f, true, new Color(0x1B1640));
        tag.setOpaque(true);
        tag.setBackground(color);
        tag.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
        return tag;
    }

    /**
     * A tag with a small picture in front of its words: a clock for a length, a star for big moments, a cloud for
     * what is kept on the server of the game.
     *
     * @param kind  the picture
     * @param text  the words
     * @param color the color of the tag
     * @return the tag
     */
    static JLabel tag(Glyph.Kind kind, String text, Color color) {
        JLabel tag = label(text + " ", 11.5f, true, new Color(0x1B1640));
        tag.setIcon(new Glyph(kind, new Color(0x1B1640), 13));
        tag.setIconTextGap(5);
        tag.setOpaque(true);
        tag.setBackground(color);
        tag.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 6));
        return tag;
    }

    /**
     * A small picture in one color: a cloud, a clock or a star.
     */
    static final class Glyph implements Icon {

        /** The pictures. */
        enum Kind {
            /** Kept on the server of the game. */
            CLOUD,
            /** A length of time. */
            CLOCK,
            /** Big moments. */
            STAR
        }

        private final Kind kind;
        private final Color color;
        private final int size;

        /**
         * @param kind  the picture
         * @param color its color
         * @param size  its width and height in pixels
         */
        Glyph(Kind kind, Color color, int size) {
            this.kind = kind;
            this.color = color;
            this.size = size;
        }

        @Override
        public int getIconWidth() {
            return size;
        }

        @Override
        public int getIconHeight() {
            return size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(color);
            double s = size;
            switch (kind) {
                case CLOUD -> {
                    g2.fill(new java.awt.geom.Ellipse2D.Double(0, s * 0.42, s * 0.5, s * 0.5));
                    g2.fill(new java.awt.geom.Ellipse2D.Double(s * 0.24, s * 0.14, s * 0.56, s * 0.62));
                    g2.fill(new java.awt.geom.Ellipse2D.Double(s * 0.58, s * 0.4, s * 0.42, s * 0.5));
                    g2.fill(new java.awt.geom.Rectangle2D.Double(s * 0.24, s * 0.62, s * 0.56, s * 0.3));
                }
                case CLOCK -> {
                    g2.setStroke(new BasicStroke((float) (s * 0.13), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(new java.awt.geom.Ellipse2D.Double(s * 0.1, s * 0.1, s * 0.8, s * 0.8));
                    g2.draw(new java.awt.geom.Line2D.Double(s * 0.5, s * 0.5, s * 0.5, s * 0.26));
                    g2.draw(new java.awt.geom.Line2D.Double(s * 0.5, s * 0.5, s * 0.68, s * 0.58));
                }
                default -> {
                    java.awt.geom.Path2D star = new java.awt.geom.Path2D.Double();
                    for (int i = 0; i < 10; i++) {
                        double r = i % 2 == 0 ? s * 0.5 : s * 0.21;
                        double angle = -Math.PI / 2 + i * Math.PI / 5;
                        if (i == 0) {
                            star.moveTo(s * 0.5 + r * Math.cos(angle), s * 0.52 + r * Math.sin(angle));
                        } else {
                            star.lineTo(s * 0.5 + r * Math.cos(angle), s * 0.52 + r * Math.sin(angle));
                        }
                    }
                    star.closePath();
                    g2.fill(star);
                }
            }
            g2.dispose();
        }
    }

    /**
     * @param text a line that explains
     * @return the line in the quiet color of these pages
     */
    static JLabel muted(String text) {
        return label(text, 12.5f, true, Theme.textMuted());
    }

    /**
     * @param text  the heading of a part of a card
     * @param color its color
     * @return the heading in comic capitals
     */
    static JLabel heading(String text, Color color) {
        return leading(comic(text.toUpperCase(Locale.ROOT), 17f, color));
    }

    /**
     * The heading of a part of a card in the letters of the band on top of the card: white comic capitals with an
     * ink outline.
     */
    static final class BandHeading extends JLabel {

        private final String text;
        private final Font font;

        /**
         * @param text the heading
         */
        BandHeading(String text) {
            // The label carries the words for a screen reader; the letters are painted here.
            super(text);
            this.text = text.toUpperCase(Locale.ROOT);
            this.font = Theme.Fonts.comicFont(20f, this.text);
            setAlignmentX(0f);
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(font);
            return new Dimension(fm.stringWidth(text) + 14, fm.getAscent() + fm.getDescent() + 6);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            FontMetrics fm = g2.getFontMetrics(font);
            double half = fm.stringWidth(text) / 2.0 + 2;
            double middle = getComponentOrientation().isLeftToRight() ? half : getWidth() - half;
            Theme.Comic.outlinedText(g2, text, font, middle, (getHeight() + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 2.6f);
            g2.dispose();
        }
    }

    /**
     * Words on at most two lines, in letters that keep their size: what does not fit on the second line ends in
     * three dots. For a long sentence in a small box, such as a question in a list.
     */
    static final class TwoLines extends JLabel {

        private final String text;
        /** Extra room between the two lines, in pixels. */
        private int between;

        /**
         * @param pixels extra room between the first line and the second
         * @return this part
         */
        TwoLines spaced(int pixels) {
            between = Math.max(0, pixels);
            revalidate();
            return this;
        }

        /**
         * @param text  the words
         * @param size  the size of the letters
         * @param color their color
         */
        TwoLines(String text, float size, Color color) {
            // The label carries the words for a screen reader; the lines are painted here.
            super(text);
            this.text = text;
            setFont(Theme.Fonts.baseFont(size, false));
            setForeground(color);
            setAlignmentX(0f);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(120, getFontMetrics(getFont()).getHeight() * 2 + between);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        /**
         * @param fm    the measure of the letters
         * @param width the room of a line
         * @return the one or two lines the words are written on
         */
        List<String> lines(FontMetrics fm, int width) {
            List<String> lines = new ArrayList<>();
            StringBuilder line = new StringBuilder();
            String[] words = text.trim().split("\\s+");
            for (int i = 0; i < words.length; i++) {
                String longer = line.isEmpty() ? words[i] : line + " " + words[i];
                if (fm.stringWidth(longer) <= width || line.isEmpty()) {
                    line.setLength(0);
                    line.append(longer);
                    continue;
                }
                if (lines.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                    line.append(words[i]);
                    continue;
                }
                // The second line is full and words are left: it ends in three dots.
                String cut = line.toString();
                while (!cut.isEmpty() && fm.stringWidth(cut + "...") > width) {
                    cut = cut.substring(0, cut.length() - 1);
                }
                lines.add(cut.stripTrailing() + "...");
                return lines;
            }
            lines.add(line.toString());
            return lines;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(getFont());
            g2.setColor(getForeground());
            FontMetrics fm = g2.getFontMetrics();
            boolean ltr = getComponentOrientation().isLeftToRight();
            int y = fm.getAscent();
            for (String line : lines(fm, getWidth())) {
                g2.drawString(line, ltr ? 0 : getWidth() - fm.stringWidth(line), y);
                y += fm.getHeight() + between;
            }
            g2.dispose();
        }
    }

    /**
     * A line of words that is always shown whole: when the line is longer than its room the letters are drawn
     * smaller, as small as needed for the whole line to fit.
     */
    static final class FitLabel extends JLabel {

        private static final float SMALLEST = 9f;

        FitLabel() {
            super(" ");
        }

        @Override
        public Dimension getMinimumSize() {
            return new Dimension(0, super.getMinimumSize().height);
        }

        /** The line takes the room it is given: its words never make a screen wider. */
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(10, super.getPreferredSize().height);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, super.getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Insets in = getInsets();
            int room = getWidth() - in.left - in.right;
            String words = getText();
            Font font = getFont();
            FontMetrics fm = g2.getFontMetrics(font);
            while (fm.stringWidth(words) > room && font.getSize2D() > SMALLEST) {
                font = font.deriveFont(font.getSize2D() - 0.5f);
                fm = g2.getFontMetrics(font);
            }
            boolean leading = getHorizontalAlignment() != SwingConstants.TRAILING;
            boolean atLeft = leading == getComponentOrientation().isLeftToRight();
            int x = atLeft ? in.left : getWidth() - in.right - fm.stringWidth(words);
            int y = in.top + (getHeight() - in.top - in.bottom + fm.getAscent() - fm.getDescent()) / 2;
            g2.setFont(font);
            g2.setColor(getForeground());
            g2.drawString(words, x, y);
            g2.dispose();
        }
    }

    /**
     * @return the color of plain words on these pages
     */
    static Color words() {
        return Keys.dark() ? Theme.text() : INK;
    }

    /**
     * @param text  the words in comic letters
     * @param size  their size
     * @param color their color
     * @return the label
     */
    static JLabel comic(String text, float size, Color color) {
        JLabel label = new JLabel(text.toUpperCase(Locale.ROOT));
        label.setFont(Theme.Fonts.comicFont(size, label.getText()));
        label.setForeground(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : onPaper(color));
        // Comic letters lean: a little room at the end keeps the last one whole.
        label.setBorder(BorderFactory.createEmptyBorder(0, 1, 0, 6));
        return label;
    }

    /**
     * Makes the letters of a part smaller, half a point at a time, until the part is no wider than its room: for
     * words that are longer in another language. The letters never get smaller than six tenths of their size.
     *
     * @param part  a label, or a row of labels
     * @param room  the widest the part may be, in pixels
     */
    static void shrinkToFit(JComponent part, int room) {
        List<JLabel> labels = new ArrayList<>();
        if (part instanceof JLabel label) {
            labels.add(label);
        }
        for (Component inside : part.getComponents()) {
            if (inside instanceof JLabel label) {
                labels.add(label);
            }
        }
        float[] full = new float[labels.size()];
        for (int i = 0; i < full.length; i++) {
            full[i] = labels.get(i).getFont().getSize2D();
        }
        for (int step = 1; step <= 40 && part.getPreferredSize().width > room; step++) {
            float by = 1f - step * 0.01f;
            for (int i = 0; i < full.length; i++) {
                JLabel label = labels.get(i);
                label.setFont(label.getFont().deriveFont(Math.max(full[i] * 0.6f, full[i] * by)));
            }
            part.invalidate();
        }
    }

    /**
     * The shade of a color that reads on the white paper of the light screens: a color that is dark enough stays
     * as it is, white and pale greys become the color of the text, and a bright color such as yellow or cyan keeps
     * its hue and gets deeper.
     *
     * @param color any color
     * @return the color to write with on white paper
     */
    static Color onPaper(Color color) {
        double light = (0.299 * color.getRed() + 0.587 * color.getGreen() + 0.114 * color.getBlue()) / 255;
        if (light <= PAPER_LIGHTEST) {
            return color;
        }
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        if (hsb[1] < 0.25f) {
            return light > 0.9 ? Theme.text() : Theme.textMuted();
        }
        return Color.getHSBColor(hsb[0], Math.max(0.8f, hsb[1]), (float) (hsb[2] * PAPER_LIGHTEST / light));
    }

    /**
     * The picture of a player: a round panther in the player's color with a ring around it. A profile shows its
     * own panther picture, or the thing of the shop that the player made its look.
     */
    static final class Avatar extends JComponent {

        private Color color;
        private final boolean ring;
        private PlayerAccounts.Picture picture = PlayerAccounts.Picture.PANTHER;
        private Optional<Shop.Item> look = Optional.empty();

        /**
         * @param color the color of the panther
         * @param size  the diameter in pixels
         * @param ring  {@code true} for a ring in the color around the panther
         */
        Avatar(Color color, int size, boolean ring) {
            this.color = color;
            this.ring = ring;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
        }

        /**
         * @param color the color of the panther from now on
         */
        void setColor(Color color) {
            this.color = color;
            repaint();
        }

        /**
         * @param picture the panther picture of the profile
         * @param look    the thing of the shop that is the look of the profile, if any
         */
        void setLook(PlayerAccounts.Picture picture, Optional<Shop.Item> look) {
            this.picture = picture;
            this.look = look;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double size = Math.min(getWidth(), getHeight());
            double cx = getWidth() / 2.0;
            double cy = getHeight() / 2.0;
            if (ring && look.isEmpty()) {
                g2.setColor(Color.WHITE);
                g2.fill(new Ellipse2D.Double(cx - size / 2 + 1, cy - size / 2 + 1, size - 2, size - 2));
                g2.setColor(color);
                g2.setStroke(new BasicStroke((float) Math.max(2, size * 0.035)));
                g2.draw(new Ellipse2D.Double(cx - size / 2 + 2, cy - size / 2 + 2, size - 4, size - 4));
                ShopArt.paintPicture(g2, picture, color, cx, cy, size * 0.86);
            } else {
                ShopArt.paintProfile(g2, picture, look, color, cx, cy, size - 2);
            }
            g2.dispose();
        }
    }

    /**
     * A bar that is filled as far as a share goes, with an ink frame.
     */
    static final class Bar extends JComponent {

        private double share;
        private final Color from;
        private final Color to;

        /**
         * @param from   the color of the filling where reading starts
         * @param to     its color at the other end
         * @param height the height in pixels
         */
        Bar(Color from, Color to, int height) {
            this.from = from;
            this.to = to;
            setPreferredSize(new Dimension(60, height));
            setMinimumSize(new Dimension(20, height));
        }

        /**
         * @param share how full the bar is, 0 to 1
         */
        void setShare(double share) {
            this.share = Math.max(0, Math.min(1, share));
            repaint();
        }

        /**
         * @return how full the bar is, 0 to 1
         */
        double share() {
            return share;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double w = getWidth() - 2;
            double h = getHeight() - 2;
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w, h, h, h);
            g2.setColor(Keys.dark() ? new Color(0x3A3760) : new Color(0xEDEAF7));
            g2.fill(box);
            Shape clip = g2.getClip();
            g2.clip(box);
            boolean ltr = getComponentOrientation().isLeftToRight();
            double filled = w * share;
            g2.setPaint(new GradientPaint(1, 0, ltr ? from : to, (float) (1 + w), 0, ltr ? to : from));
            g2.fill(new java.awt.geom.Rectangle2D.Double(ltr ? 1 : 1 + w - filled, 1, filled, h));
            g2.setClip(clip);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * A ring that is drawn as far as a share goes, with the percent in comic letters in its middle and a line of
     * words under it.
     */
    static final class Ring extends JLabel {

        private double share;
        private String under = "";
        private final Color color;

        /**
         * @param color the color of the ring
         */
        Ring(Color color) {
            this.color = color;
            setPreferredSize(new Dimension(76, 78));
        }

        /**
         * @param share how far the ring goes, 0 to 1
         * @param under the words under the ring
         */
        void set(double share, String under) {
            this.share = Math.max(0, Math.min(1, share));
            this.under = under;
            getAccessibleContext().setAccessibleName(Math.round(this.share * 100) + "% " + under);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            Font small = Theme.Fonts.baseFont(10.5f, true);
            FontMetrics sm = g2.getFontMetrics(small);
            double d = Math.min(getWidth() - 4, getHeight() - sm.getHeight() - 6);
            double x = (getWidth() - d) / 2;
            double y = 2;
            double thick = d * 0.17;
            g2.setColor(Keys.dark() ? new Color(0x3A3760) : new Color(0xE9E4F8));
            g2.fill(new Ellipse2D.Double(x, y, d, d));
            g2.setColor(color);
            g2.fill(new Arc2D.Double(x, y, d, d, 90, -360 * share, Arc2D.PIE));
            g2.setColor(Decor.face());
            g2.fill(new Ellipse2D.Double(x + thick, y + thick, d - 2 * thick, d - 2 * thick));
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Ellipse2D.Double(x, y, d, d));
            g2.draw(new Ellipse2D.Double(x + thick, y + thick, d - 2 * thick, d - 2 * thick));
            String percent = Math.round(share * 100) + "%";
            Font font = Theme.Fonts.comicFont((float) (d * 0.3), percent);
            FontMetrics fm = g2.getFontMetrics(font);
            g2.setFont(font);
            g2.setColor(words());
            g2.drawString(percent, (float) (getWidth() / 2.0 - fm.stringWidth(percent) / 2.0),
                    (float) (y + d / 2 + (fm.getAscent() - fm.getDescent()) / 2.0));
            g2.setFont(small);
            g2.drawString(under, (float) (getWidth() / 2.0 - sm.stringWidth(under) / 2.0),
                    (float) (y + d + 3 + sm.getAscent()));
            g2.dispose();
        }
    }

    /**
     * A box with a colored band along its top that carries the heading in white comic letters, an ink frame and a
     * hard shadow, as the boxes of the Settings screen.
     */
    static class BandBox extends JPanel {

        private static final int BAND = 30;
        private static final int BIG_BAND = 40;
        private static final int SHADOW = 4;

        private final String title;
        private final Color from;
        private final Color to;
        /** The height of the band: {@link #BAND}, or {@link #BIG_BAND} after {@link #useBigBand()}. */
        private int band = BAND;

        /**
         * Gives the box a taller band with bigger letters, for a card that opens alone over a screen.
         */
        void useBigBand() {
            band = BIG_BAND;
            setBorder(BorderFactory.createEmptyBorder(band + 10, 10, 8 + SHADOW, 10 + SHADOW));
            revalidate();
            repaint();
        }

        /**
         * @param title the heading
         * @param from  the color of the band where reading starts
         * @param to    its color at the other end
         */
        BandBox(String title, Color from, Color to) {
            super(new BorderLayout());
            this.title = title.toUpperCase(Locale.ROOT);
            this.from = from;
            this.to = to;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(BAND + 10, 10, 8 + SHADOW, 10 + SHADOW));
            getAccessibleContext().setAccessibleName(title);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - SHADOW - 2;
            int h = getHeight() - SHADOW - 2;
            RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, w, h, 14, 14);
            g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.25));
            g2.fill(new RoundRectangle2D.Double(1 + SHADOW, 1 + SHADOW, w, h, 14, 14));
            g2.setColor(Theme.mode() == Theme.Mode.LIGHT ? new Color(0xFBFAFF) : Theme.surfaceHighlight());
            g2.fill(box);
            Shape clip = g2.getClip();
            g2.clip(box);
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setPaint(new GradientPaint(1, 0, ltr ? from : to, 1 + w, 0, ltr ? to : from));
            g2.fillRect(1, 1, w, band);
            g2.setColor(Theme.Comic.inkColor());
            g2.fillRect(1, 1 + band, w, 2);
            g2.setClip(clip);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(box);
            Font font = Theme.Fonts.comicFont(band == BAND ? 20f : 27f, title);
            FontMetrics fm = g2.getFontMetrics(font);
            Theme.Comic.outlinedText(g2, title, font, 1 + w / 2.0, 1 + (band + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 2.6f);
            g2.dispose();
        }
    }

    /**
     * A soft box inside another box: a light filling and a frame in its color, with a heading in comic letters of
     * that color if it has one.
     */
    static class SoftBox extends JPanel {

        private final Color color;
        private final boolean dashed;

        /**
         * @param heading the heading, or {@code null}
         * @param color   the color of the frame and the heading
         * @param dashed  {@code true} for a dashed frame
         */
        SoftBox(String heading, Color color, boolean dashed) {
            super(new GridBagLayout());
            this.color = color;
            this.dashed = dashed;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(6, 10, 7, 10));
            if (heading != null) {
                GridBagConstraints c = new GridBagConstraints();
                c.gridx = 0;
                c.gridy = 0;
                c.weightx = 1;
                c.gridwidth = GridBagConstraints.REMAINDER;
                c.anchor = GridBagConstraints.LINE_START;
                add(comic(heading, 15f, color), c);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 3, 12, 12);
            g2.setColor(Theme.mix(color, Decor.face(), Keys.dark() ? 0.16 : 0.07));
            g2.fill(box);
            g2.setColor(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.75) : color);
            g2.setStroke(dashed ? new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f,
                    new float[]{4f, 3f}, 0f) : new BasicStroke(2f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * One number with its name: the name at the start, the number in comic letters at the end, and a thin line
     * under both.
     */
    static final class Fact extends JPanel {

        private final JLabel value;

        /**
         * @param name what the number counts
         */
        Fact(String name) {
            super(new BorderLayout(8, 0));
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(3, 0, 4, 0));
            add(label(name, 12.5f, true, words()), BorderLayout.CENTER);
            value = new JLabel("0");
            value.setFont(Theme.Fonts.comicFont(18f, "0"));
            value.setForeground(words());
            add(value, BorderLayout.LINE_END);
        }

        /**
         * @param number the number to show
         */
        void set(int number) {
            value.setText(String.format(Locale.ROOT, "%,d", number));
        }

        /**
         * @param color the color of the number, such as green for wins and red for losses
         */
        void tint(Color color) {
            value.setForeground(color);
        }

        /**
         * @return the number as it is shown
         */
        String shown() {
            return value.getText();
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.14));
            g.fillRect(0, getHeight() - 1, getWidth(), 1);
        }
    }

    /**
     * The small round picture before a fact of the player card, the size of the coin: a flame on orange for the
     * daily streak, a calendar leaf on purple for the day the player started.
     */
    static final class FactIcon implements Icon {

        private static final int SIZE = 20;
        private final boolean flame;

        /**
         * @param flame {@code true} for the flame of the daily streak, {@code false} for the calendar
         */
        FactIcon(boolean flame) {
            this.flame = flame;
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            Ellipse2D disc = new Ellipse2D.Double(0.5, 0.5, SIZE - 1, SIZE - 1);
            g2.setPaint(flame ? new GradientPaint(0, 0, new Color(0xFDBA74), 0, SIZE, new Color(0xEA580C))
                    : new GradientPaint(0, 0, new Color(0xC4B5FD), 0, SIZE, new Color(0x7C3AED)));
            g2.fill(disc);
            g2.setColor(new Color(0x1B1640));
            g2.setStroke(new BasicStroke(1.4f));
            g2.draw(disc);
            g2.setColor(Color.WHITE);
            if (flame) {
                java.awt.geom.Path2D fire = new java.awt.geom.Path2D.Double();
                fire.moveTo(10, 3.6);
                fire.curveTo(13.2, 6.4, 15, 9, 15, 11.6);
                fire.curveTo(15, 14.6, 12.8, 16.6, 10, 16.6);
                fire.curveTo(7.2, 16.6, 5, 14.6, 5, 11.8);
                fire.curveTo(5, 10, 6, 8.6, 7.2, 7.6);
                fire.curveTo(7.4, 9, 8, 9.8, 8.8, 10.2);
                fire.curveTo(8.6, 7.8, 9, 5.4, 10, 3.6);
                fire.closePath();
                g2.fill(fire);
            } else {
                g2.fill(new RoundRectangle2D.Double(5, 5.6, 10, 10, 2.4, 2.4));
                g2.fill(new RoundRectangle2D.Double(6.8, 3.6, 1.6, 3.4, 1, 1));
                g2.fill(new RoundRectangle2D.Double(11.6, 3.6, 1.6, 3.4, 1, 1));
                g2.setColor(new Color(0x7C3AED));
                g2.fill(new java.awt.geom.Rectangle2D.Double(6.2, 8.6, 7.6, 1.2));
                g2.fill(new java.awt.geom.Rectangle2D.Double(7, 11, 1.8, 1.6));
                g2.fill(new java.awt.geom.Rectangle2D.Double(9.2, 11, 1.8, 1.6));
                g2.fill(new java.awt.geom.Rectangle2D.Double(11.4, 11, 1.8, 1.6));
            }
            g2.dispose();
        }
    }

    /**
     * The player card on top of the Profile and Friends pages: the round panther of the player, the name, the level
     * with its bar of experience points, the coins with the Shop key, and Edit and Log out at its end.
     */
    static final class PlayerCard extends JPanel {

        private final Avatar avatar = new Avatar(GREEN, 74, true);
        private final JLabel name = new JLabel(" ");
        private final JLabel handle = label(" ", 11.5f, true, Theme.textMuted());
        /** On the profile page: the days in a row of the daily challenge and the day the profile was made, in the
         *  letters of the coins, each after its own small round picture. */
        private final JLabel streak = label(" ", 14.5f, true, words());
        private final JLabel since = label(" ", 14.5f, true, words());
        /** {@code true} on the profile page; {@code false} on the pages that show the short card. */
        private final boolean whole;
        private final JLabel level = new JLabel(" ");
        private final JLabel xp = label(" ", 12f, true, words());
        private final Bar bar = new Bar(Theme.Brand.CYAN, new Color(0x8B5CF6), 14);
        private final JLabel coins = label(" ", 14.5f, true, words());
        final Widgets.Button shop = key(Assets.Texts.get("player.card.shop"), new Color(0x8B5CF6),
                new Color(0xB79CFF), 12.5f);
        final Widgets.Button items = key(Assets.Texts.get("player.card.items"), new Color(0x0891B2),
                new Color(0x67E8F9), 12.5f);
        final Widgets.Button edit = key(Assets.Texts.get("player.card.edit"), new Color(0x2563EB),
                new Color(0x38BDF8), 13f);
        final Widgets.Button logOut = key(Assets.Texts.get("player.card.logOut"), new Color(0xE83E8C),
                new Color(0xFF8FC8), 13f);
        /** The key with plus and minus beside the coins: only the admin of the game sees it. */
        final Widgets.Button setCoins = key("+ \u2212", new Color(0xD97706), new Color(0xFFD23F), 12.5f);

        /**
         * The short card of the Friends page: the coins with Shop beside them, and the keys Edit and Log out.
         */
        PlayerCard() {
            this(false);
        }

        /**
         * @param whole {@code true} for the card of the profile page: beside the coins stand the daily streak and
         *              the day the player started, the keys are Edit, My items and Shop, the name has no line
         *              under it, and Log out is left for the page to place beside its title
         */
        PlayerCard(boolean whole) {
            super(new GridBagLayout());
            this.whole = whole;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(8, 14, 13, 16));
            shop.setName("playerShop");
            items.setName("playerItems");
            edit.setName("playerEdit");
            logOut.setName("playerLogOut");
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridheight = 3;
            add(avatar, c);

            JPanel who = new JPanel();
            who.setOpaque(false);
            who.setLayout(new BoxLayout(who, BoxLayout.PAGE_AXIS));
            JLabel player = label(Assets.Texts.get("player.card.player").toUpperCase(Locale.ROOT), 10f, true,
                    Theme.textMuted());
            for (JComponent part : whole ? new JComponent[]{player, name} : new JComponent[]{player, name, handle}) {
                part.setAlignmentX(Component.LEFT_ALIGNMENT);
                who.add(part);
            }
            c.gridx = 1;
            c.insets = new Insets(0, 12, 0, 14);
            add(who, c);

            c.gridheight = 1;
            c.gridx = 2;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(0, 0, 0, 0);
            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            level.setForeground(words());
            top.add(level, BorderLayout.LINE_START);
            top.add(xp, BorderLayout.LINE_END);
            add(top, c);
            c.gridy = 1;
            c.insets = new Insets(2, 0, 4, 0);
            add(bar, c);
            c.gridy = 2;
            c.insets = new Insets(0, 0, 0, 0);
            JPanel money = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
            money.setOpaque(false);
            money.add(new JLabel(Theme.iconOf("panther_coin", 20)));
            money.add(coins);
            // The admin sets the coins of the profile from here; nobody else sees this key.
            setCoins.setName("playerSetCoins");
            setCoins.setToolTipText(Assets.Texts.get("player.card.setCoinsTip"));
            setCoins.getAccessibleContext().setAccessibleName(Assets.Texts.get("player.card.setCoinsTip"));
            setCoins.setVisible(false);
            money.add(setCoins);
            if (whole) {
                // Three facts in one style: a small round picture, then bold words.
                money.add(Box.createHorizontalStrut(18));
                money.add(new JLabel(new FactIcon(true)));
                money.add(streak);
                money.add(Box.createHorizontalStrut(18));
                money.add(new JLabel(new FactIcon(false)));
                money.add(since);
            } else {
                money.add(shop);
                money.add(items);
            }
            add(money, c);

            JPanel keys = new JPanel(new GridLayout(whole ? 3 : 2, 1, 0, whole ? 5 : 6));
            keys.setOpaque(false);
            keys.add(edit);
            if (whole) {
                keys.add(items);
                keys.add(shop);
            } else {
                keys.add(logOut);
            }
            c.gridx = 3;
            c.gridy = 0;
            c.gridheight = 3;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            c.insets = new Insets(0, 22, 0, 0);
            add(keys, c);
        }

        /**
         * Shows a player on the card.
         *
         * @param profile the profile of the player
         */
        void show(PlayerAccounts.Profile profile) {
            Color color = new Color(profile.color());
            // The card takes the color the player chose: its frame, its side and the tone of its face.
            tone = color;
            repaint();
            avatar.setColor(color);
            avatar.setLook(profile.picture(), profile.look());
            name.setText(profile.name().toUpperCase(Locale.ROOT));
            name.setFont(Theme.Fonts.comicFont(30f, name.getText()));
            name.setForeground(Keys.dark() ? Theme.mix(color, Color.WHITE, 0.75) : Theme.mix(color, Color.BLACK, 0.85));
            handle.setText("@" + profile.name().toLowerCase(Locale.ROOT));
            level.setText(Assets.Texts.get("player.card.level", profile.level()).toUpperCase(Locale.ROOT));
            level.setFont(Theme.Fonts.comicFont(19f, level.getText()));
            xp.setText(Assets.Texts.get("player.card.xp", profile.xpInLevel(), PlayerAccounts.XP_PER_LEVEL,
                    profile.level() + 1));
            bar.setShare((double) profile.xpInLevel() / PlayerAccounts.XP_PER_LEVEL);
            coins.setText(Assets.Texts.get("player.card.coins", String.format(Locale.ROOT, "%,d", profile.coins())));
            since.setText(Assets.Texts.get("player.card.since", profile.joined().format(
                    java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))));
            getAccessibleContext().setAccessibleName(profile.name() + ", " + level.getText() + ", " + coins.getText());
            revalidate();
            repaint();
        }

        /**
         * Shows the days in a row of the daily challenge beside the coins, on the profile page.
         *
         * @param days how many days in a row the player finished the daily challenge
         */
        void showStreak(int days) {
            streak.setText(days == 1 ? Assets.Texts.get("player.card.streakOne")
                    : Assets.Texts.get("player.card.streak", days));
            revalidate();
            repaint();
        }

        /**
         * @return the daily streak and the day the player started, as they are written beside the coins
         */
        String facts() {
            return streak.getText() + " | " + since.getText();
        }

        /**
         * @return the words of the card: the name, the level, the experience points and the coins
         */
        String shown() {
            return name.getText() + " | " + level.getText() + " | " + xp.getText() + " | " + coins.getText();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 8, 18, 18);
            g2.setColor(tone);
            g2.fill(new RoundRectangle2D.Double(1.5, 6.5, getWidth() - 3, getHeight() - 8, 18, 18));
            g2.setColor(Theme.mix(tone, Decor.face(), Keys.dark() ? 0.2 : 0.1));
            g2.fill(face);
            g2.setColor(tone);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(face);
            g2.dispose();
        }

        /** The color of the card: green until a profile is shown, then the color of the player. */
        private Color tone = GREEN;
    }

    /**
     * The keys that turn the pages of a list: a round key back, the page of the pages, and a round key ahead. A list
     * that fits on one page shows no keys.
     */
    static final class Pager extends JPanel {

        private final PageKey before = new PageKey(false);
        private final PageKey after = new PageKey(true);
        private final JLabel label = new JLabel(" ", SwingConstants.CENTER);
        private int page;
        private int pages = 1;
        private Runnable onTurn = () -> { };

        Pager() {
            super(new FlowLayout(FlowLayout.CENTER, 6, 0));
            setOpaque(false);
            label.setFont(Theme.Fonts.baseFont(11.5f, true));
            label.setForeground(words());
            add(before);
            add(label);
            add(after);
            before.addActionListener(e -> turn(page - 1));
            after.addActionListener(e -> turn(page + 1));
            setPages(1);
        }

        private void turn(int wanted) {
            int to = Math.max(0, Math.min(pages - 1, wanted));
            if (to != page) {
                page = to;
                refresh();
                onTurn.run();
            }
        }

        private void refresh() {
            label.setText(Assets.Texts.get("file.page", page + 1, pages));
            before.setEnabled(page > 0);
            after.setEnabled(page < pages - 1);
            before.setVisible(pages > 1);
            after.setVisible(pages > 1);
            label.setVisible(pages > 1);
        }

        /**
         * Gives the two keys their own colors, as the pink and the blue of the menu, and the words between them
         * one color.
         *
         * @param first the key that turns back
         * @param last  the key that turns on
         * @param words the color of the words between them
         */
        void tint(Color first, Color last, Color words) {
            before.face = first;
            after.face = last;
            label.setForeground(words);
            label.setFont(Theme.Fonts.baseFont(12.5f, true));
            repaint();
        }

        /**
         * Gives the keys and the words between them one color.
         *
         * @param color the color
         */
        void tint(Color color) {
            tint(color, color, color);
        }

        /**
         * @param onTurn run after the page was turned
         */
        void setOnTurn(Runnable onTurn) {
            this.onTurn = onTurn;
        }

        /**
         * @param pages how many pages the list has now; the shown page stays if it still exists
         */
        void setPages(int pages) {
            this.pages = Math.max(1, pages);
            page = Math.min(page, this.pages - 1);
            refresh();
        }

        /**
         * Turns back to the first page, for a new list.
         */
        void toFirst() {
            page = 0;
            refresh();
        }

        /**
         * Opens a page without telling that it was turned, for a list that is about to be shown.
         *
         * @param wanted the page, counted from 0; a page that does not exist opens the nearest one
         */
        void toPage(int wanted) {
            page = Math.max(0, Math.min(pages - 1, wanted));
            refresh();
        }

        /**
         * @return the shown page, counted from 0
         */
        int page() {
            return page;
        }

        /**
         * @return the key that turns ahead
         */
        AbstractButton next() {
            return after;
        }
    }

    /**
     * A round key that turns a page.
     */
    private static final class PageKey extends JButton {

        private final boolean ahead;
        /** The color of the key while it can be pressed. */
        private Color face = new Color(0xDDD6FE);

        PageKey(boolean ahead) {
            this.ahead = ahead;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get(ahead ? "file.nextPage" : "file.previousPage");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(26, 26);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isEnabled();
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(2, 4, 21, 21));
            g2.setColor(on ? face : Theme.mix(face, Color.WHITE, 0.55));
            g2.fill(new Ellipse2D.Double(2, 2, 21, 21));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Ellipse2D.Double(2, 2, 21, 21));
            boolean right = ahead == getComponentOrientation().isLeftToRight();
            g2.setColor(on ? INK : new Color(0xA9A3C6));
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            java.awt.geom.Path2D arrow = new java.awt.geom.Path2D.Double();
            arrow.moveTo(12.5 + (right ? -2 : 2), 8);
            arrow.lineTo(12.5 + (right ? 2.5 : -2.5), 12.5);
            arrow.lineTo(12.5 + (right ? -2 : 2), 17);
            g2.draw(arrow);
            g2.dispose();
        }
    }

    /**
     * A plain white key with an ink frame, such as No.
     */
    static final class WhiteKey extends JButton {

        /**
         * @param text the words
         */
        WhiteKey(String text) {
            super(text.toUpperCase(Locale.ROOT));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.comicFont(14f, getText()));
            setForeground(INK);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(5, 14, 7, 14));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 5, 12, 12);
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1.5, 3.5, getWidth() - 3, getHeight() - 5, 12, 12));
            g2.setColor(getModel().isRollover() ? new Color(0xF3F0FF) : Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(face);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
