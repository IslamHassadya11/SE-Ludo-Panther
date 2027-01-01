package view;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * The music bar of the game screen (F12), under the turn order: a little cover, NOW PLAYING, the title and the
 * artist of what plays, how far it has come, and the keys back, pause and next. The keys are passed to the
 * listener; the bar only shows what plays.
 */
public final class MusicBar extends JComponent {

    /**
     * Receives the keys of the bar.
     */
    public interface Listener {

        /** Back: the track before. */
        void previousChosen();

        /** Pause, or go on. */
        void pauseChosen();

        /** Next: the next track. */
        void nextChosen();
    }

    private static final int HEIGHT = 96;
    private static final int KEY = 30;
    private Listener listener;

    /**
     * Makes the bar; it follows what plays by itself.
     */
    public MusicBar() {
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setPreferredSize(new Dimension(380, HEIGHT));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, HEIGHT));
        Theme.Motion.subscribe(this);
        Assets.Sound.whenPlayingChanges(() -> SwingUtilities.invokeLater(this::repaint));
        addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (listener == null) {
                    return;
                }
                int key = keyAt(e.getX(), e.getY());
                if (key == 0) {
                    listener.previousChosen();
                } else if (key == 1) {
                    listener.pauseChosen();
                } else if (key == 2) {
                    listener.nextChosen();
                }
                repaint();
            }
        });
        getAccessibleContext().setAccessibleName(Assets.Texts.get("music.nowPlaying"));
    }

    /**
     * Gives the drawn bar a name that screen readers can read.
     */
    @Override
    public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override
                public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.PANEL;
                }
            };
        }
        return accessibleContext;
    }

    /**
     * @param listener receives back, pause and next
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * @return {@code true} while the bar is narrow (beside the board): then the words stand beside the cover and the
     *         keys under them
     */
    private boolean narrow() {
        return getWidth() < 260;
    }

    /**
     * @return the middle of each key: back, pause, next
     */
    private double[][] keys() {
        boolean ltr = getComponentOrientation().isLeftToRight();
        double y = (narrow() ? getHeight() : HEIGHT) - 28;
        double right = getWidth() - 24;
        double[][] at = {{right - 2 * KEY - 14, y}, {right - KEY - 7, y}, {right, y}};
        if (narrow()) {
            // In a narrow bar the keys stand in the middle of its lower line.
            double middle = (getWidth() - 6) / 2.0;
            at = new double[][]{{middle - KEY - 7, y}, {middle, y}, {middle + KEY + 7, y}};
        }
        if (!ltr) {
            for (double[] k : at) {
                k[0] = getWidth() - k[0];
            }
            double[] first = at[0];
            at[0] = at[2];
            at[2] = first;
        }
        return at;
    }

    /**
     * @return 0, 1 or 2 for the key under the point, or -1
     */
    private int keyAt(int x, int y) {
        double[][] at = keys();
        for (int i = 0; i < at.length; i++) {
            if (Math.hypot(x - at[i][0], y - at[i][1]) <= KEY / 2.0 + 3) {
                return i;
            }
        }
        return -1;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        boolean ltr = getComponentOrientation().isLeftToRight();
        int w = getWidth();
        int h = (narrow() ? getHeight() : HEIGHT) - 6;
        // The card: an ink shadow, the face, and the pink-to-cyan line along its top.
        g2.setColor(Theme.Comic.inkColor());
        g2.fill(new RoundRectangle2D.Double(5, 5, w - 6, h, 16, 16));
        RoundRectangle2D card = new RoundRectangle2D.Double(0, 0, w - 6, h, 16, 16);
        g2.setColor(Keys.face());
        g2.fill(card);
        Shape before = g2.getClip();
        g2.clip(card);
        g2.setPaint(new LinearGradientPaint(0, 0, w, 0, new float[]{0f, 0.5f, 1f},
                new Color[]{Theme.Brand.PINK, Theme.Brand.LIGHT_PURPLE, Theme.Brand.CYAN}));
        g2.fill(new Rectangle2D.Double(0, 0, w, 7));
        g2.setClip(before);
        g2.setColor(Theme.Comic.inkColor());
        g2.setStroke(new BasicStroke(2.5f));
        g2.draw(card);

        // The cover.
        double cover = 52;
        double coverX = ltr ? 14 : w - 20 - cover;
        RoundRectangle2D tile = new RoundRectangle2D.Double(coverX, 18, cover, cover, 12, 12);
        java.util.Optional<Assets.Sound.Track> track = Assets.Sound.nowPlaying();
        java.awt.image.BufferedImage art = Assets.Images.cover(track.map(Assets.Sound.Track::cover).orElse(null));
        if (art != null) {
            // The song's own cover.
            Decor.paintCover(g2, art, tile);
        } else {
            g2.setPaint(new GradientPaint((float) coverX, 18, Theme.Brand.BLUE, (float) (coverX + cover), 70,
                    Theme.Brand.PINK));
            g2.fill(tile);
            g2.setColor(Theme.alpha(Color.WHITE, 0.25));
            g2.fill(new RoundRectangle2D.Double(coverX + 3, 21, cover - 6, cover * 0.3, 9, 9));
        }
        g2.setColor(Theme.Comic.inkColor());
        g2.setStroke(new BasicStroke(2f));
        g2.draw(tile);
        if (art == null) {
            g2.setColor(Color.WHITE);
            g2.setFont(Theme.Fonts.able(Theme.Fonts.baseFont(26, true), "\u266B"));
            FontMetrics nm = g2.getFontMetrics();
            g2.drawString("\u266B", (float) (coverX + (cover - nm.stringWidth("\u266B")) / 2), 54f);
        }

        // What plays.
        // Measured from the side of the cover; drawText turns it round for Hebrew and Arabic, so the words start
        // beside the cover there too and never run over it.
        double textX = ltr ? coverX + cover + 14 : 20 + cover + 14;
        double textWidth = narrow() ? w - cover - 44 : w - cover - 60 - 3 * (KEY + 8);
        String title = track.map(Assets.Sound.Track::title).orElse(Assets.Texts.get("music.silence"));
        String artist = track.map(Assets.Sound.Track::artist).orElse("");
        drawText(g2, Assets.Texts.get("music.nowPlaying").toUpperCase(java.util.Locale.ROOT),
                Theme.Fonts.baseFont(11, true).deriveFont(java.util.Map.of(java.awt.font.TextAttribute.TRACKING, 0.12)),
                Theme.textMuted(), textX, 26, textWidth, ltr);
        drawText(g2, title, Theme.Fonts.baseFont(16, true), Keys.text(), textX, 46, textWidth, ltr);
        drawText(g2, artist, Theme.Fonts.baseFont(12, false), Theme.textMuted(), textX, 62, textWidth, ltr);

        // How far it has come.
        double barX = narrow() ? 14 : ltr ? textX : 20 + 3 * (KEY + 8);
        double barWidth = narrow() ? w - 34 : Math.max(40, textWidth - 4);
        double barY = narrow() ? 80 : h - 20;
        RoundRectangle2D track2 = new RoundRectangle2D.Double(barX, barY, barWidth, 6, 6, 6);
        g2.setColor(Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.25));
        g2.fill(track2);
        double done = Assets.Sound.progress();
        if (done > 0) {
            double from = ltr ? barX : barX + barWidth * (1 - done);
            g2.setPaint(new GradientPaint((float) barX, 0, Theme.Brand.BLUE, (float) (barX + barWidth), 0,
                    Theme.Brand.PINK));
            g2.fill(new RoundRectangle2D.Double(from, barY, barWidth * done, 6, 6, 6));
        }

        // The keys: back, pause (or play), next.
        double[][] at = keys();
        for (int i = 0; i < at.length; i++) {
            double cx = at[i][0];
            double cy = at[i][1];
            double size = i == 1 ? KEY + 6 : KEY;
            Ellipse2D key = new Ellipse2D.Double(cx - size / 2.0, cy - size / 2.0, size, size);
            if (i == 1) {
                g2.setPaint(new GradientPaint((float) (cx - KEY / 2.0), 0, Theme.Brand.PURPLE,
                        (float) (cx + KEY / 2.0), 0, Theme.Brand.PINK));
            } else {
                g2.setColor(Keys.face());
            }
            g2.fill(key);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2f));
            g2.draw(key);
            g2.setColor(i == 1 ? Color.WHITE : Keys.text());
            if (i == 1) {
                if (Assets.Sound.isPaused()) {
                    triangle(g2, cx + 1, cy, 1);
                } else {
                    g2.fill(new Rectangle2D.Double(cx - 5, cy - 6, 3.5, 12));
                    g2.fill(new Rectangle2D.Double(cx + 1.5, cy - 6, 3.5, 12));
                }
            } else {
                double dir = (i == 2) == ltr ? 1 : -1;
                triangle(g2, cx - 3 * dir, cy, dir);
                triangle(g2, cx + 3 * dir, cy, dir);
            }
        }
        g2.dispose();
    }

    /**
     * A small triangle pointing right (1) or left (-1).
     */
    private static void triangle(Graphics2D g2, double cx, double cy, double dir) {
        Path2D t = new Path2D.Double();
        t.moveTo(cx - 4 * dir, cy - 5.5);
        t.lineTo(cx + 4 * dir, cy);
        t.lineTo(cx - 4 * dir, cy + 5.5);
        t.closePath();
        g2.fill(t);
    }

    /**
     * One line of text from the reading side, made smaller if it does not fit.
     */
    private void drawText(Graphics2D g2, String text, Font font, Color color, double x, double baseline,
                          double width, boolean ltr) {
        String shown = Assets.Texts.directional(text);
        Font fitted = Theme.Fonts.fit(g2, shown, font, width, 9f);
        g2.setFont(fitted);
        g2.setColor(color);
        double drawn = g2.getFontMetrics().stringWidth(shown);
        g2.drawString(shown, (float) (ltr ? x : getWidth() - x - drawn), (float) baseline);
    }
}
