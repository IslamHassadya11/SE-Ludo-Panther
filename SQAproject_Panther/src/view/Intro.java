package view;

import model.Player;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The opening of a new match, as in the agreed picture of the opening. First four claw scratches, one in each
 * corner, each slashing toward its own corner: the first is there after a quarter of a second, the next after half a
 * second, then the third and the fourth, so all four are there after one second. They stay one more second with
 * PANTHER LUDO and GET READY! Then a card for every player, two seconds each, with the background of the name cards
 * of round 3: the player's color, deep behind the panther and bright toward the words, with a soft band of light
 * across it, and the panther statue of the player's color glowing in that color; black bars above and below, as in a
 * film. On the card PLAYER 1, the name, the color and Person or CPU, and the castle. A click or a key skips it. This
 * class only draws; the game screen decides when it is shown.
 */
final class Intro {

    /** How long it takes until all four scratches are there, in milliseconds. */
    static final int SCRATCHES_MILLIS = 1000;
    /** How long the four scratches and the title stay before the cards, in milliseconds. */
    static final int TITLE_MILLIS = 1000;
    /** How long each player's card stays, in milliseconds. */
    static final int CARD_MILLIS = 2000;

    /** The night blue of the picture: in the middle, at 60%, at the corners. */
    private static final Color[] NIGHT = {new Color(0x3B1D7A), new Color(0x1B1640), new Color(0x0C0A22)};
    /** The ink of the outlines and the hard shadows. */
    private static final Color INK = new Color(0x1B1640);

    /**
     * One scratch: its color and its three claw lines, each from its end toward the middle of the screen to its end
     * toward the corner, in the 1600 × 900 picture.
     *
     * @param color the color of the scratch
     * @param lines x and y of where each line starts and ends
     */
    private record Scratch(Color color, double[][] lines) {
    }

    /** The four scratches of the picture, in the order they appear: top left, top right, bottom right, bottom left. */
    private static final Scratch[] SCRATCHES = {
            new Scratch(new Color(0x2EE66B), new double[][]{{640, 60, 120, 250}, {700, 110, 150, 320},
                    {760, 160, 190, 390}}),
            new Scratch(new Color(0xFFD23F), new double[][]{{960, 60, 1480, 230}, {900, 110, 1450, 300},
                    {850, 160, 1410, 370}}),
            new Scratch(new Color(0xFF4D5E), new double[][]{{960, 850, 1470, 650}, {900, 800, 1430, 580},
                    {840, 750, 1380, 510}}),
            new Scratch(new Color(0x3D9BFF), new double[][]{{650, 850, 140, 660}, {710, 800, 180, 590},
                    {770, 750, 230, 520}}),
    };

    /** The soft glow of each statue picture in its own color, made once. */
    private static final Map<BufferedImage, BufferedImage> GLOWS = new WeakHashMap<>();

    /**
     * One opening on the screen.
     *
     * @param players    the players of the match, in turn order
     * @param startNanos when it began
     */
    record Show(List<Player> players, long startNanos) {

        /**
         * @return how long it lasts in all, in milliseconds
         */
        long millis() {
            return SCRATCHES_MILLIS + TITLE_MILLIS + (long) CARD_MILLIS * players.size();
        }

        /**
         * @param nowNanos the time now
         * @return {@code true} once it is over
         */
        boolean isOver(long nowNanos) {
            return (nowNanos - startNanos) / 1e6 >= millis();
        }
    }

    private Intro() {
    }

    private static double clamp(double t) {
        return Math.max(0, Math.min(1, t));
    }

    private static double ease(double t) {
        return 1 - Math.pow(1 - clamp(t), 3);
    }

    /**
     * Draws the opening over a screen of the given size.
     *
     * @param g2       graphics of the screen
     * @param show     the opening
     * @param nowNanos the time now
     * @param w        width of the screen
     * @param h        height of the screen
     */
    static void paint(Graphics2D g2, Show show, long nowNanos, int w, int h) {
        double elapsed = (nowNanos - show.startNanos()) / 1e6;
        if (elapsed >= show.millis()) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // The night blue of the picture behind everything; it fades out in the last quarter of a second.
        g.setComposite(AlphaComposite.SrcOver.derive((float) clamp((show.millis() - elapsed) / 250.0)));
        Point2D middle = new Point2D.Double(w / 2.0, h * 0.45);
        float reach = (float) Math.hypot(Math.max(middle.getX(), w - middle.getX()),
                Math.max(middle.getY(), h - middle.getY()));
        g.setPaint(new RadialGradientPaint(middle, Math.max(1, reach), new float[]{0f, 0.6f, 1f}, NIGHT));
        g.fillRect(0, 0, w, h);
        // Laid out as in the 1600 × 900 picture: the scratches reach into the corners of the screen, the title and the
        // cards are fitted in its middle (on a screen held upright the card takes the whole width).
        double fit = w >= h ? Math.min(w / 1600.0, h / 900.0) : Math.min(w / 1060.0, h / 900.0);
        if (elapsed < SCRATCHES_MILLIS + TITLE_MILLIS) {
            paintScratches(g, elapsed, w, h, fit, scratchColors(show.players()));
        } else {
            double cards = elapsed - SCRATCHES_MILLIS - TITLE_MILLIS;
            int index = Math.min((int) (cards / CARD_MILLIS), show.players().size() - 1);
            double within = (cards - index * (double) CARD_MILLIS) / CARD_MILLIS;
            paintFilmBars(g, cards, w, h);
            g.translate(w / 2.0 - 800 * fit, h / 2.0 - 450 * fit);
            g.scale(fit, fit);
            paintCard(g, show.players().get(index), index + 1, within);
        }
        g.dispose();
    }

    // ------------------------------------------------------------------ the four scratches

    /**
     * The colors of the four scratches: with two players each corner takes a player's color in turn, with four
     * players each corner takes the color of its player, and with three players the scratches keep the four colors
     * of the picture.
     *
     * @param players the players of the match, in turn order
     * @return the color of each scratch, in the order of {@link #SCRATCHES}
     */
    static Color[] scratchColors(List<Player> players) {
        Color[] colors = new Color[SCRATCHES.length];
        for (int i = 0; i < colors.length; i++) {
            colors[i] = players.size() == 2 || players.size() == 4
                    ? Theme.colorOf(players.get(i % players.size()).color()) : SCRATCHES[i].color();
        }
        return colors;
    }

    /**
     * @param w      width of the screen
     * @param h      height of the screen
     * @param fit    how large the title is, against the 1600 × 900 picture
     * @param colors the color of each scratch
     */
    private static void paintScratches(Graphics2D g, double elapsed, int w, int h, double fit, Color[] colors) {
        int slot = SCRATCHES_MILLIS / SCRATCHES.length;
        double sx = w / 1600.0;
        double sy = h / 900.0;
        double thick = Math.min(sx, sy) * (w >= h ? 1 : 1.5);
        for (int i = 0; i < SCRATCHES.length; i++) {
            Scratch scratch = SCRATCHES[i];
            for (int line = 0; line < scratch.lines().length; line++) {
                // The three lines of a scratch slash one right after the other within its quarter of a second.
                double drawn = ease((elapsed - i * slot - line * 30) / (slot - 60.0));
                if (drawn > 0) {
                    double[] l = scratch.lines()[line];
                    double x0 = l[0] * sx;
                    double y0 = l[1] * sy;
                    paintClawLine(g, x0, y0, x0 + (l[2] * sx - x0) * drawn, y0 + (l[3] * sy - y0) * drawn,
                            colors[i], thick);
                }
            }
        }
        g.translate(w / 2.0 - 800 * fit, h / 2.0 - 450 * fit);
        g.scale(fit, fit);
        double title = clamp((elapsed - SCRATCHES_MILLIS) / 200.0);
        if (title <= 0) {
            return;
        }
        Graphics2D words = (Graphics2D) g.create();
        words.setComposite(AlphaComposite.SrcOver.derive((float) title));
        // A small pop as it comes.
        double pop = 0.85 + 0.15 * ease(title);
        words.translate(800, 450);
        words.scale(pop, pop);
        words.translate(-800, -450);
        String name = Assets.Texts.get("app.title").toUpperCase(Locale.ROOT);
        comicLine(words, name, Theme.Fonts.comicFont(150f, name), 800, 465, 3, 5, true, Color.WHITE);
        String ready = Assets.Texts.get("intro.ready").toUpperCase(Locale.ROOT);
        comicLine(words, ready, Theme.Fonts.comicFont(46f, ready), 800, 540, 3, 5, true, new Color(0xFFD23F));
        words.dispose();
    }

    /**
     * One claw line: a glowing stripe of the scratch's color that is thick in the middle and sharp at both ends,
     * slightly bent, with the dark cut along it.
     */
    /**
     * @param size how thick it is, against the 1600 × 900 picture
     */
    private static void paintClawLine(Graphics2D g, double x0, double y0, double x1, double y1, Color color,
                                      double size) {
        Shape stripe = clawShape(x0, y0, x1, y1, 44 * size, 0);
        if (stripe == null) {
            return;
        }
        for (int ring = 4; ring >= 1; ring--) {
            g.setColor(Theme.alpha(color, 0.10));
            g.setStroke(new BasicStroke((float) (ring * 7 * size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(stripe);
        }
        g.setColor(color);
        g.fill(stripe);
        g.setColor(new Color(12, 10, 34, 217));
        g.fill(clawShape(x0, y0, x1, y1, 14 * size, -4 * size));
    }

    /**
     * @param wide  how thick it is in the middle
     * @param shift how far the cut sits from the middle line
     * @return the outline of a claw line, or {@code null} while it is too short to see
     */
    private static Shape clawShape(double x0, double y0, double x1, double y1, double wide, double shift) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double length = Math.hypot(dx, dy);
        if (length < 2) {
            return null;
        }
        double nx = -dy / length;
        double ny = dx / length;
        double bend = length * 0.045;
        int steps = 40;
        Path2D shape = new Path2D.Double();
        for (int side = 1; side >= -1; side -= 2) {
            for (int k = 0; k <= steps; k++) {
                double t = side == 1 ? k / (double) steps : 1 - k / (double) steps;
                double along = Math.sin(Math.PI * t);
                double off = (bend + shift) * along + side * wide * Math.pow(along, 0.75) / 2;
                double px = x0 + dx * t + nx * off;
                double py = y0 + dy * t + ny * off;
                if (side == 1 && k == 0) {
                    shape.moveTo(px, py);
                } else {
                    shape.lineTo(px, py);
                }
            }
        }
        shape.closePath();
        return shape;
    }

    // ------------------------------------------------------------------ a player's card

    /**
     * The black bars along the top and the bottom of the screen while the cards are shown, as in a film; they slide in
     * when the first card comes.
     *
     * @param cards how long the cards have been shown, in milliseconds
     */
    private static void paintFilmBars(Graphics2D g, double cards, int w, int h) {
        double bar = h * 0.11 * ease(cards / 250.0);
        g.setColor(Color.BLACK);
        g.fill(new Rectangle2D.Double(0, 0, w, bar));
        g.fill(new Rectangle2D.Double(0, h - bar, w, bar));
    }

    private static void paintCard(Graphics2D g, Player player, int number, double within) {
        // The card slides in, waits, and slides out.
        double slide = within < 0.15 ? 1 - ease(within / 0.15) : within > 0.87 ? -ease((within - 0.87) / 0.13) : 0;
        boolean ltr = !Assets.Texts.language().isRightToLeft();
        double x = 300 + slide * 1500 * (ltr ? 1 : -1);
        double y = 110;
        double cw = 1000;
        double ch = 680;
        Color color = Theme.colorOf(player.color());
        RoundRectangle2D card = new RoundRectangle2D.Double(x, y, cw, ch, 68, 68);
        // The hard shadow, then the card in the player's color from light to deep.
        g.setColor(INK);
        g.fill(new RoundRectangle2D.Double(x + 16, y + 16, cw, ch, 68, 68));
        Graphics2D inside = (Graphics2D) g.create();
        inside.clip(card);
        paintBackground(inside, color, x, y, cw, ch, ltr);
        paintStatue(inside, color, ltr ? x + cw - 40 : x + 40, y + ch + 10, ltr);
        inside.dispose();
        g.setColor(INK);
        g.setStroke(new BasicStroke(6f));
        g.draw(card);
        double textX = ltr ? x + 46 : x + cw - 46;
        // PLAYER 1
        String label = Assets.Texts.get("setup.player", number).toUpperCase(Locale.ROOT);
        comicLine(g, label, Theme.Fonts.comicFont(44f, label), textX, y + 30 + 44, 3, 5, false, Color.WHITE);
        // The name, big; a long name is made smaller to fit beside the statue.
        String name = player.name().toUpperCase(Locale.ROOT);
        Font big = Theme.Fonts.comicFont(150f, name);
        double room = cw - 46 - 480;
        double wide = g.getFontMetrics(big).stringWidth(name);
        if (wide > room) {
            big = big.deriveFont((float) (150 * room / wide));
        }
        double nameBase = y + 200 + 128;
        comicLine(g, name, big, textX, nameBase, 3, 5, false, Color.WHITE);
        // The pills: the color, and Person or CPU with its skill.
        double pillTop = nameBase + 22 + 26;
        String who = player.computer().map(skill -> Assets.Texts.get("setup.who.CPU") + " "
                + Assets.Texts.get("setup.skill." + skill.name())).orElse(Assets.Texts.get("setup.who.PERSON"));
        double next = pill(g, Assets.Texts.color(player.color()).toUpperCase(Locale.ROOT), textX, pillTop, ltr);
        pill(g, who.toUpperCase(Locale.ROOT), next + (ltr ? 12 : -12), pillTop, ltr);
        // The castle.
        String castle = Assets.Texts.get("intro.castle", Assets.Texts.get("seat." + player.seat().name()))
                .toUpperCase(Locale.ROOT);
        double castleBase = pillTop + pillHeight(g) + 26 + 30;
        comicLine(g, castle, Theme.Fonts.comicFont(34f, castle), textX, castleBase, 2, 3, false, Color.WHITE);
    }

    /**
     * The background of the name cards of round 3: the player's color, deep on the panther's side and bright on the
     * side of the words, a soft band of light across it, a little darker along the top and the bottom, and the glow of
     * the player's color behind the panther.
     */
    private static void paintBackground(Graphics2D g, Color color, double x, double y, double cw, double ch,
                                        boolean ltr) {
        Color deep = Theme.mix(color, Color.BLACK, 0.26);
        Color bright = Theme.mix(color, Color.WHITE, 0.94);
        float near = (float) (ltr ? x + cw : x);
        float far = (float) (ltr ? x : x + cw);
        g.setPaint(new LinearGradientPaint(near, 0, far, 0, new float[]{0f, 0.4f, 1f},
                new Color[]{deep, Theme.mix(color, Color.BLACK, 0.58), bright}));
        g.fill(new Rectangle2D.Double(x, y, cw, ch));
        // The soft band of light, rising across the card.
        Graphics2D band = (Graphics2D) g.create();
        band.rotate(Math.toRadians(ltr ? -11 : 11), x + cw / 2, y + ch / 2);
        double middle = y + ch * 0.55;
        double half = ch * 0.17;
        band.setPaint(new LinearGradientPaint(0, (float) (middle - half), 0, (float) (middle + half),
                new float[]{0f, 0.5f, 1f}, new Color[]{new Color(255, 255, 255, 0), new Color(255, 255, 255, 38),
                new Color(255, 255, 255, 0)}));
        band.fill(new Rectangle2D.Double(x - cw, middle - half, cw * 3, half * 2));
        band.dispose();
        // A little darker along the top and the bottom.
        g.setPaint(new LinearGradientPaint(0, (float) y, 0, (float) (y + ch), new float[]{0f, 0.18f, 0.82f, 1f},
                new Color[]{new Color(0, 0, 0, 70), new Color(0, 0, 0, 0), new Color(0, 0, 0, 0),
                        new Color(0, 0, 0, 80)}));
        g.fill(new Rectangle2D.Double(x, y, cw, ch));
        // The glow of the player's color behind the panther.
        double gx = ltr ? x + cw - 40 - 215 : x + 40 + 215;
        double gy = y + ch * 0.55;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(gx, gy), 300f, new float[]{0f, 0.5f, 1f},
                new Color[]{Theme.alpha(color, 0.55), Theme.alpha(color, 0.22), Theme.alpha(color, 0)}));
        g.fill(new Rectangle2D.Double(x, y, cw, ch));
    }

    /**
     * The panther statue of the player's color, 600 tall, standing on the bottom of the card with a hard ink shadow.
     *
     * @param side   the edge of the statue away from the words (its right edge, or its left on a right-to-left
     *               screen)
     * @param bottom where the base stands
     */
    private static void paintStatue(Graphics2D g, Color color, double side, double bottom, boolean ltr) {
        double tall = 600;
        BufferedImage image = Theme.Panther.statueImage(color, tall * Math.max(1, g.getTransform().getScaleY()));
        if (image == null) {
            return;
        }
        double wide = tall * image.getWidth() / image.getHeight();
        double left = ltr ? side - wide : side;
        // The panther glows in its color all around its shape.
        BufferedImage glow = GLOWS.computeIfAbsent(image, picture -> softGlow(picture, color));
        double grow = 0.10;
        for (int pass = 0; pass < 2; pass++) {
            g.drawImage(glow, (int) Math.round(left - wide * grow / 2),
                    (int) Math.round(bottom - tall - tall * grow / 2), (int) Math.round(wide * (1 + grow)),
                    (int) Math.round(tall * (1 + grow)), null);
        }
        g.drawImage(image, (int) Math.round(left), (int) Math.round(bottom - tall), (int) Math.round(wide), (int) tall,
                null);
    }

    /**
     * @param image the statue picture
     * @param color the player's color
     * @return the shape of the picture in a light tone of the color, blurred into a soft glow, with room around it
     */
    private static BufferedImage softGlow(BufferedImage image, Color color) {
        // Made small and blurred, then drawn large: soft and quick to make.
        int pad = 12;
        int w = Math.max(8, image.getWidth() / 4);
        int h = Math.max(8, image.getHeight() / 4);
        BufferedImage shape = new BufferedImage(w + pad * 2, h + pad * 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = shape.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image, pad, pad, w, h, null);
        g.setComposite(AlphaComposite.SrcIn);
        g.setColor(Theme.mix(color, Color.WHITE, 0.6));
        g.fillRect(0, 0, shape.getWidth(), shape.getHeight());
        g.dispose();
        float[] box = new float[25];
        java.util.Arrays.fill(box, 1f / 25);
        java.awt.image.ConvolveOp blur = new java.awt.image.ConvolveOp(new java.awt.image.Kernel(5, 5, box),
                java.awt.image.ConvolveOp.EDGE_NO_OP, null);
        for (int pass = 0; pass < 3; pass++) {
            shape = blur.filter(shape, null);
        }
        // Without its padding, so it lines up with the picture when drawn a little larger than it.
        return shape.getSubimage(pad / 2, pad / 2, w + pad, h + pad);
    }

    /**
     * Writes a line of comic letters as in the picture: in its color with an ink outline and a hard ink shadow.
     *
     * @param x        where the line starts (its end on a right-to-left screen), or its middle when centered
     * @param baseline the baseline
     * @param stroke   outline width
     * @param shadow   how far down and right the shadow falls
     * @param centered {@code true} to center the line on x
     * @param fill     the color of the letters
     */
    private static void comicLine(Graphics2D g, String text, Font font, double x, double baseline, float stroke,
                                  double shadow, boolean centered, Color fill) {
        text = Assets.Texts.directional(text);
        double width = g.getFontMetrics(font).stringWidth(text);
        boolean ltr = !Assets.Texts.language().isRightToLeft();
        double cx = centered ? x : ltr ? x + width / 2 : x - width / 2;
        Theme.Comic.outlinedText(g, text, font, cx + shadow, baseline + shadow, INK, stroke);
        Theme.Comic.outlinedText(g, text, font, cx, baseline, fill, stroke);
    }

    /**
     * Draws a white pill with ink letters, an ink frame and a hard shadow under it.
     *
     * @return where the next pill starts
     */
    private static double pill(Graphics2D g, String text, double x, double top, boolean ltr) {
        Font font = Theme.Fonts.comicFont(34f, text);
        text = Assets.Texts.directional(text);
        FontMetrics fm = g.getFontMetrics(font);
        double w = fm.stringWidth(text) + 52;
        double h = pillHeight(g);
        double left = ltr ? x : x - w;
        g.setColor(INK);
        g.fill(new RoundRectangle2D.Double(left, top + 5, w, h, h, h));
        RoundRectangle2D shape = new RoundRectangle2D.Double(left, top, w, h, h, h);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.setColor(INK);
        g.setStroke(new BasicStroke(4f));
        g.draw(shape);
        g.setFont(font);
        g.drawString(text, (float) (left + 26), (float) (top + (h + fm.getAscent() - fm.getDescent()) / 2));
        return ltr ? left + w : left;
    }

    /**
     * @return how tall a pill is
     */
    private static double pillHeight(Graphics2D g) {
        FontMetrics fm = g.getFontMetrics(Theme.Fonts.comicFont(34f));
        return fm.getAscent() + fm.getDescent() + 12;
    }
}
