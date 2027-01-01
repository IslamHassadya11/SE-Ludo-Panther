package view;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * The emotes of online games. A pink round key on the Now playing card opens four small clouds around the panther of
 * the card, in the color of the player; a small key under them turns to the next page. The emote that is picked shows
 * under the panther for a few seconds, on the screen of every player of the room.
 */
final class Emotes {

    /** The emotes every player has, in the order of the clouds: four on a page. */
    static final List<String> BASE = List.of("wow", "haha", "nice", "gg", "close", "sorry", "nooo", "oops");
    /** How many clouds one page has. */
    static final int CLOUDS_A_PAGE = 4;
    /** How long a picked emote stays under the panther. */
    static final int SHOWN_MILLIS = 3500;

    private static final Color INK = new Color(0x24203A);

    private Emotes() {
    }

    /**
     * @param key the short name of an emote
     * @return the word on its cloud, in capital letters
     */
    static String word(String key) {
        String text = BASE.contains(key) ? Assets.Texts.get("emote." + key)
                : Assets.Texts.get("shop.item.emote-" + key);
        return text.toUpperCase(Locale.ROOT);
    }

    /**
     * @param key a text that came over the network
     * @return {@code true} if it is the short name of an emote of the game
     */
    static boolean isEmote(String key) {
        return key != null && (BASE.contains(key) || model.Shop.find("emote-" + key).isPresent());
    }

    /**
     * Paints a cloud with a word: a pill in a color with an ink frame and a hard shadow, a little turned, with the
     * word in white comic letters.
     *
     * @param g2    graphics
     * @param cx    the middle of the cloud
     * @param cy    the middle of the cloud
     * @param word  the word
     * @param color the color of the cloud
     * @param size  the size of the letters
     * @return how wide the cloud is
     */
    static double paintCloud(Graphics2D g2, double cx, double cy, String word, Color color, float size) {
        Font font = Theme.Fonts.comicFont(size, word);
        FontMetrics fm = g2.getFontMetrics(font);
        double width = fm.stringWidth(word) + size * 1.3;
        double height = size * 1.6;
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.rotate(-0.05, cx, cy);
        g.setColor(INK);
        g.fill(new RoundRectangle2D.Double(cx - width / 2 + 1.5, cy - height / 2 + 3, width, height, 14, 14));
        g.setColor(color);
        g.fill(new RoundRectangle2D.Double(cx - width / 2, cy - height / 2, width, height, 14, 14));
        g.setColor(INK);
        g.setStroke(new BasicStroke(2f));
        g.draw(new RoundRectangle2D.Double(cx - width / 2, cy - height / 2, width, height, 14, 14));
        Theme.Comic.outlinedText(g, word, font, cx, cy + (fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE,
                2.4f);
        g.dispose();
        return width;
    }

    /**
     * The pink round key with a smiling face that opens and closes the clouds.
     */
    static final class Key extends JButton {

        Key() {
            setName("emoteKey");
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFocusable(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get("emote.key");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(40, 42);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(3, 6, 33, 33));
            g2.setColor(getModel().isRollover() ? new Color(0xF472B6) : new Color(0xEC4899));
            g2.fill(new Ellipse2D.Double(3, 3, 33, 33));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new Ellipse2D.Double(3, 3, 33, 33));
            // The face: a white ring, two eyes and a smile.
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Ellipse2D.Double(11, 11, 17, 17));
            g2.fill(new Ellipse2D.Double(15.4, 16, 2.6, 2.6));
            g2.fill(new Ellipse2D.Double(21, 16, 2.6, 2.6));
            g2.draw(new java.awt.geom.Arc2D.Double(15, 15.5, 9, 9, 205, 130, java.awt.geom.Arc2D.OPEN));
            g2.dispose();
        }
    }

    /**
     * The clouds around the panther: four emotes of a page, each a key, and under them the small key that turns the
     * page. The clouds are in the color of the player.
     */
    static final class Picker extends JPanel {

        /** Where the four clouds and the page key stand, from the middle of the panther. */
        private static final double[][] SPOTS = {{-34, -62}, {38, -70}, {-76, -30}, {-88, 4}};
        private static final double[] PAGE_SPOT = {-76, 38};

        private final List<String> emotes = new ArrayList<>();
        private final List<Cloud> clouds = new ArrayList<>();
        private final PageKey pageKey = new PageKey();
        private Color color = new Color(0x22C55E);
        private int page;
        private Consumer<String> onPick = key -> { };
        /** How far toward the board a cloud may reach, inside the picker; no limit until it is set. */
        private Integer edge;

        Picker() {
            super(null);
            setOpaque(false);
            for (int i = 0; i < CLOUDS_A_PAGE; i++) {
                Cloud cloud = new Cloud();
                clouds.add(cloud);
                add(cloud);
            }
            add(pageKey);
            pageKey.addActionListener(e -> {
                page = (page + 1) % pages();
                arrange();
            });
        }

        /**
         * @param keys   the emotes the player can pick
         * @param color  the color of the player
         * @param onPick told which emote was picked
         */
        void open(List<String> keys, Color color, Consumer<String> onPick) {
            emotes.clear();
            emotes.addAll(keys);
            this.color = color;
            this.onPick = onPick;
            page = 0;
            arrange();
        }

        private int pages() {
            return Math.max(1, (emotes.size() + CLOUDS_A_PAGE - 1) / CLOUDS_A_PAGE);
        }

        /**
         * Keeps the clouds off the board: no cloud reaches past this line on the side of the board.
         *
         * @param x the line, inside the picker: the smallest x of a cloud where reading runs from left to right,
         *          the largest x of its far end otherwise
         */
        void setEdge(int x) {
            edge = x;
            arrange();
        }

        private int kept(int x, int width) {
            if (edge == null) {
                return x;
            }
            return getComponentOrientation().isLeftToRight() ? Math.max(x, edge) : Math.min(x, edge - width);
        }

        /**
         * @return the size of the picker; the middle of the panther is at {@link #anchor()}
         */
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(240, 150);
        }

        /**
         * @return where the middle of the panther is inside the picker
         */
        Point anchor() {
            return new Point(132, 92);
        }

        private void arrange() {
            Point at = anchor();
            boolean ltr = getComponentOrientation().isLeftToRight();
            for (int i = 0; i < CLOUDS_A_PAGE; i++) {
                int index = page * CLOUDS_A_PAGE + i;
                Cloud cloud = clouds.get(i);
                cloud.setVisible(index < emotes.size());
                if (index < emotes.size()) {
                    cloud.show(emotes.get(index));
                    Dimension size = cloud.getPreferredSize();
                    double x = at.x + (ltr ? SPOTS[i][0] : -SPOTS[i][0]);
                    cloud.setBounds(kept((int) Math.round(x - size.width / 2.0), size.width),
                            (int) Math.round(at.y + SPOTS[i][1] - size.height / 2.0), size.width, size.height);
                }
            }
            pageKey.setVisible(pages() > 1);
            pageKey.setText(Assets.Texts.get("emote.page", page + 1, pages()).toUpperCase(Locale.ROOT));
            Dimension size = pageKey.getPreferredSize();
            double x = at.x + (ltr ? PAGE_SPOT[0] : -PAGE_SPOT[0]);
            pageKey.setBounds(kept((int) Math.round(x - size.width / 2.0), size.width),
                    (int) Math.round(at.y + PAGE_SPOT[1] - size.height / 2.0), size.width, size.height);
            repaint();
        }

        /**
         * @return the emotes on the page that is open, in the order of the clouds
         */
        List<String> shown() {
            List<String> keys = new ArrayList<>();
            for (Cloud cloud : clouds) {
                if (cloud.isVisible()) {
                    keys.add(cloud.key);
                }
            }
            return keys;
        }

        /**
         * @return the key that turns the page of the clouds
         */
        AbstractButton pageKey() {
            return pageKey;
        }

        /**
         * One cloud as a key.
         */
        private final class Cloud extends JButton {

            private String key = "";

            Cloud() {
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setFocusable(false);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addActionListener(e -> onPick.accept(key));
            }

            void show(String emote) {
                key = emote;
                setName("emote " + emote);
                getAccessibleContext().setAccessibleName(word(emote));
            }

            @Override
            public Dimension getPreferredSize() {
                FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(14f, word(key)));
                return new Dimension(fm.stringWidth(word(key)) + 26, 32);
            }

            @Override
            protected void paintComponent(Graphics g) {
                paintCloud((Graphics2D) g, getWidth() / 2.0, getHeight() / 2.0 - 1, word(key),
                        getModel().isRollover() ? Theme.mix(color, Color.WHITE, 0.8) : color, 14f);
            }
        }

        /**
         * The small white key under the clouds: the page of the pages and an arrow in the color of the player.
         */
        private final class PageKey extends JButton {

            PageKey() {
                setName("emotePage");
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setFocusable(false);
                setFont(Theme.Fonts.comicFont(12f, "1 OF 2"));
                setForeground(INK);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setBorder(BorderFactory.createEmptyBorder(3, 10, 5, 24));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double h = getHeight() - 5;
                g2.setColor(INK);
                g2.fill(new RoundRectangle2D.Double(1.5, 3.5, getWidth() - 3, h, 10, 10));
                g2.setColor(Color.WHITE);
                g2.fill(new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, 10, 10));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, 10, 10));
                boolean ltr = getComponentOrientation().isLeftToRight();
                double ax = ltr ? getWidth() - 19 : 9;
                double cy = 1.5 + h / 2;
                Path2D arrow = new Path2D.Double();
                arrow.moveTo(ax + (ltr ? 0 : 10), cy - 5);
                arrow.lineTo(ax + (ltr ? 10 : 0), cy);
                arrow.lineTo(ax + (ltr ? 0 : 10), cy + 5);
                arrow.closePath();
                g2.setColor(color);
                g2.fill(arrow);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.2f));
                g2.draw(arrow);
                g2.dispose();
                super.paintComponent(g);
            }
        }
    }
}
