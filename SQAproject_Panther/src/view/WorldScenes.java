package view;

import view.WorldKit.Drawing;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.IntToDoubleFunction;

import static view.WorldKit.INK;
import static view.WorldKit.a;
import static view.WorldKit.c;
import static view.WorldKit.dark;
import static view.WorldKit.light;
import static view.WorldKit.ring;

/**
 * The 3D worlds as in the approved pictures: the sky and the far things of a world, the ground the board stands on
 * with everything around it, and what stands in a castle (its walls, its gate and the things of the world).
 * <p>
 * The measures are those of the pictures, drawn for a board of 17 squares with castles of 6; on a smaller or larger
 * board the things keep their distance from the nearest edge of the board, and a castle keeps its measure.
 */
final class WorldScenes {

    /** How far the ground lies under the top of the board in the pictures: the body of the board and its base. */
    private static final double GROUND = -0.86;

    private WorldScenes() {
    }

    private static String f(String format, Object... numbers) {
        return String.format(Locale.ROOT, format, numbers);
    }

    // ================================================================== the sky and the far things

    /** The sky of a world at the size of the panel it was last painted on. */
    private static BufferedImage skyAt;
    private static Worlds.World skyOf;
    /** The language of the words in that sky. */
    private static Object skyIn;
    /** Whether the kept sky was painted for dark mode: the studio of the classic board has a night of its own. */
    private static boolean skyDark;

    /** A world of the picker, named here for short. */
    private enum World {
        JUNGLE, SPACE, HAIFA, NIGHT, COMIC, CODE, REEF, LAVA, FROZEN
    }

    /** @return whether the worlds are shown at night: in dark mode */
    static boolean night() {
        return Theme.mode() == Theme.Mode.DARK;
    }

    /** The small lights of each light world at night, in the coordinates of its picture: x, y, and 1 for a window. */
    private static final Map<Worlds.World, int[][]> NIGHT_LIGHTS = Map.of(
            Worlds.World.JUNGLE, new int[][]{{90, 330, 0}, {150, 470, 0}, {330, 120, 0}, {560, 45, 0}, {720, 100, 0},
                    {1040, 240, 0}, {420, 730, 0}, {640, 715, 0}, {250, 60, 0}, {900, 130, 0}, {60, 600, 0},
                    {1000, 540, 0}},
            Worlds.World.HAIFA, new int[][]{{240, 70, 1}, {262, 70, 1}, {284, 95, 1}, {240, 120, 1}, {262, 145, 1},
                    {284, 50, 1}, {250, 165, 1}, {370, 132, 1}, {410, 132, 1}, {450, 132, 1}, {490, 132, 1},
                    {530, 132, 1}, {600, 158, 1}, {625, 158, 1}, {418, 96, 0}, {568, 121, 0}, {708, 141, 0}},
            Worlds.World.COMIC, new int[][]{{75, 115, 1}, {95, 140, 1}, {200, 130, 1}, {230, 160, 1}, {330, 150, 1},
                    {395, 160, 1}, {570, 125, 1}, {625, 110, 1}, {690, 140, 1}, {720, 170, 1}, {860, 150, 1},
                    {900, 130, 1}, {985, 110, 1}, {1010, 150, 1}, {1060, 140, 1}, {150, 180, 1}},
            Worlds.World.FROZEN, new int[][]{{55, 245, 0}, {120, 265, 0}, {1012, 255, 0}, {1050, 245, 0},
                    {1075, 265, 0}, {300, 252, 0}, {700, 252, 0}});

    /**
     * Paints the small lights of a light world at night over its darkened picture: fireflies, lit windows, cable car
     * lights and lanterns. They are few and small on purpose, and they glow a little stronger and weaker in turn.
     *
     * @param g2      where to paint
     * @param w       the width of the board's part of the screen
     * @param h       its height
     * @param world   the world
     * @param seconds the seconds since the game started, for the glow
     */
    static void paintNightLights(Graphics2D g2, int w, int h, Worlds.World world, double seconds) {
        int[][] lights = NIGHT_LIGHTS.get(world);
        if (lights == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(new RoundRectangle2D.Double(0, 0, w, h, 26, 26));
        double s = Math.max(w / 852.0, h / 772.0);
        g.translate((w - 852 * s) / 2 - 185 * s, (h - 772 * s) / 2 - 4 * s);
        g.scale(s, s);
        for (int i = 0; i < lights.length; i++) {
            int[] light = lights[i];
            double glow = 0.75 + 0.25 * Math.sin(seconds * 1.3 + i * 1.7);
            softOval(g, light[0], light[1], 13, 13, c(0xFFB347), 0.42 * glow);
            g.setColor(a(c(0xFFE08A), 0.9 * glow + 0.1));
            if (light[2] == 1) {
                g.fill(new Rectangle2D.Double(light[0] - 3, light[1] - 3.5, 6, 7));
            } else {
                g.fill(new Ellipse2D.Double(light[0] - 2.5, light[1] - 2.5, 5, 5));
            }
        }
        g.dispose();
    }

    /**
     * Paints the sky and the far things of a world behind the 3D board, as in its picture. The picture was drawn
     * for a board panel of 852 × 772 with a strip of 185 to its left; it is placed the same way and covers the panel.
     *
     * @param g2    where to paint
     * @param w     the width of the board's part of the screen
     * @param h     its height
     * @param world the world, Classic too
     */
    static void paintSky(Graphics2D g2, int w, int h, Worlds.World world) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.clip(new RoundRectangle2D.Double(0, 0, w, h, 26, 26));
        double s = Math.max(w / 852.0, h / 772.0);
        double left = (w - 852 * s) / 2 - 185 * s;
        double top = (h - 772 * s) / 2 - 4 * s;
        BufferedImage sky = world == Worlds.World.CLASSIC ? null
                : Assets.Images.get("images/worlds/" + world.name().toLowerCase(Locale.ROOT) + ".jpg");
        if (sky != null || world == Worlds.World.CLASSIC) {
            // The picture at the size of this panel is kept, so a frame only copies it.
            Object language = Assets.Texts.language();
            if (skyAt == null || skyOf != world || skyIn != language || skyDark != night() || skyAt.getWidth() != w
                    || skyAt.getHeight() != h) {
                skyAt = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_RGB);
                Graphics2D once = skyAt.createGraphics();
                once.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                once.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                once.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if (sky == null) {
                    // The classic board stands in the studio of the game.
                    once.translate(left, top);
                    once.scale(s, s);
                    paintStudio(once);
                } else {
                    once.drawImage(sky, (int) Math.round(left), (int) Math.round(top), (int) Math.round(1090 * s),
                            (int) Math.round(776 * s), null);
                    // The pictures hold no words: the words of a world are written here, in the chosen language.
                    once.translate(left, top);
                    once.scale(s, s);
                    once.translate(0, -88);
                    paintSkyWords(once, world);
                }
                once.dispose();
                skyOf = world;
                skyIn = language;
                skyDark = night();
            }
            g.drawImage(skyAt, 0, 0, null);
        } else {
            g.setColor(Worlds.skin(world).skyBottom());
            g.fillRect(0, 0, w, h);
        }
        g.dispose();
    }

    /**
     * The words of a world's sky, in the chosen language, at their places in the drawing the sky comes from (1090
     * wide, its top at 88): the three shouts on the bursts of the Comic world, and the neon sign over the city of
     * Panther Night. The other skies have no words.
     */
    private static void paintSkyWords(Graphics2D g, Worlds.World world) {
        if (world == Worlds.World.COMIC) {
            // Each shout: its text, the middle of its burst, how far it leans, its size and the room it has.
            Object[][] shouts = {{"world.comic.roll", 150.0, 424.0, -10.0, 46f, 118.0},
                    {"world.comic.chomp", 1012.0, 794.0, 8.0, 36f, 112.0}, {"world.comic.six", 118.0, 802.0, -6.0, 36f, 88.0}};
            for (Object[] shout : shouts) {
                String word = Assets.Texts.get((String) shout[0]);
                Font font = Theme.Fonts.fit(g, word, Theme.Fonts.comicFont((Float) shout[4], word), (Double) shout[5],
                        12);
                Graphics2D leaning = (Graphics2D) g.create();
                leaning.rotate(Math.toRadians((Double) shout[3]), (Double) shout[1], (Double) shout[2]);
                FontMetrics fm = leaning.getFontMetrics(font);
                Theme.Comic.outlinedText(leaning, word, font, (Double) shout[1],
                        (Double) shout[2] + (fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE, 2.5f);
                leaning.dispose();
            }
        } else if (world == Worlds.World.NIGHT) {
            // The neon sign on its board over the houses: a soft pink light, then the bright letters.
            String word = Assets.Texts.get("world.night.sign");
            Font font = Theme.Fonts.fit(g, word, Theme.Fonts.comicFont(30f, word), 124, 12);
            FontMetrics fm = g.getFontMetrics(font);
            float x = (float) (471 - fm.stringWidth(word) / 2.0);
            float y = (float) (160 + (fm.getAscent() - fm.getDescent()) / 2.0);
            g.setFont(font);
            for (int spread = 4; spread >= 1; spread--) {
                g.setColor(a(c(0xF472B6), 0.10));
                for (int dx = -spread; dx <= spread; dx += spread) {
                    for (int dy = -spread; dy <= spread; dy += spread) {
                        g.drawString(word, x + dx, y + dy);
                    }
                }
            }
            g.setColor(c(0xFBCFE8));
            g.drawString(word, x, y);
        }
    }

    /**
     * The studio of the game around the classic board, in a picture of 1090 × 776: beams of light, the floor of
     * lines that run to the horizon, the ribbon of the game on the back wall and the small stars.
     */
    private static void paintStudio(Graphics2D g) {
        // In dark mode the studio is the same studio at night: its own colors turned dark, not a grey layer over it.
        boolean night = night();
        g.setPaint(new LinearGradientPaint(0, 0, 0, 776, new float[]{0f, 0.27f, 0.315f, 1f}, night
                ? new Color[]{c(0x17123F), c(0x2E1F72), c(0x5A2C9C), c(0x21164F)}
                : new Color[]{c(0xCFE6FB), c(0xE2DAFB), c(0xF3D3EF), c(0xFBEAF4)}));
        g.fillRect(0, 0, 1090, 776);
        // Everything below is written with the top of the picture at 88, as in the drawing it comes from.
        g.translate(0, -88);
        double[][] beams = {{90, 70, .28}, {330, 110, .22}, {650, 60, .3}, {880, 120, .2}};
        for (double[] beam : beams) {
            Path2D light = new Path2D.Double();
            light.moveTo(beam[0], 88);
            light.lineTo(beam[0] + beam[1], 88);
            light.lineTo(beam[0] + beam[1] + 40, 336);
            light.lineTo(beam[0] - 40, 336);
            light.closePath();
            g.setColor(night ? a(c(0xC4B5FD), beam[2] * 0.55) : a(Color.WHITE, beam[2]));
            g.fill(light);
        }
        if (night) {
            // A soft light on the floor under and behind the board, so its far side stands out in the dark.
            softOval(g, 545, 470, 620, 330, c(0xC4B5FD), .34);
            softOval(g, 545, 330, 520, 150, c(0x67E8F9), .22);
        }
        softOval(g, 170, 250, 260, 120, c(0x5EEAD4), .28);
        softOval(g, 930, 230, 260, 120, c(0xC084FC), .26);
        g.setStroke(new BasicStroke(2f));
        g.setColor(night ? a(c(0x8B5CF6), .65) : a(c(0xC4B5FD), .7));
        for (int x = 65; x < 1090; x += 80) {
            g.draw(new Line2D.Double(x, 336, 545 + (x - 545) * 3.4, 864));
        }
        g.setColor(night ? a(c(0x22D3EE), .38) : a(c(0xC4B5FD), .6));
        for (int y : new int[]{336, 352, 378, 420, 486, 588, 740}) {
            g.draw(new Line2D.Double(0, y, 1090, y));
        }
        Random rnd = new Random(21);
        Color[] dots = {c(0x2DD4BF), c(0xF5B942), c(0xA78BFA), c(0x60A5FA)};
        for (int i = 0; i < 46; i++) {
            double r = new double[]{2, 2.6, 3.2}[rnd.nextInt(3)];
            g.setColor(a(dots[rnd.nextInt(dots.length)], .7));
            g.fill(new Ellipse2D.Double(rnd.nextInt(1090) - r, 96 + rnd.nextInt(764) - r, 2 * r, 2 * r));
        }
        double[][] stars = {{120, 180, 1.3, 0xFDE047}, {1010, 150, 1.0, 0xF9A8D4}, {60, 560, .9, 0x93C5FD},
                {1040, 600, 1.2, 0xFDE047}};
        for (double[] star : stars) {
            double x = star[0];
            double y = star[1];
            double k = star[2];
            Path2D shape = WorldKit.pathOf(f("M%f %f Q%f %f %f %f Q%f %f %f %f Q%f %f %f %f Q%f %f %f %f Z", x,
                    y - 14 * k, x + 2 * k, y - 2 * k, x + 14 * k, y, x + 2 * k, y + 2 * k, x, y + 14 * k, x - 2 * k,
                    y + 2 * k, x - 14 * k, y, x - 2 * k, y - 2 * k, x, y - 14 * k));
            g.setColor(c((int) star[3]));
            g.fill(shape);
            g.setColor(INK);
            g.draw(shape);
        }
        // The ribbon of the game on the back wall, with the line of the news band of the menu. At night it stands
        // at the top edge of the stage, above the board, so the board never covers it.
        if (night) {
            g.translate(0, -44);
        }
        // The ribbon is a small sign on the wall, not a headline over the board: it is drawn at this share of its
        // full size, around its own middle.
        g.translate(460, 167);
        g.scale(RIBBON_SHARE, RIBBON_SHARE);
        g.translate(-460, -167);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D leftEnd = WorldKit.pathOf("M218 150 L184 170 L218 190 Z");
        Path2D rightEnd = WorldKit.pathOf("M702 150 L736 170 L702 190 Z");
        g.setColor(c(0xBE2A8E));
        g.fill(leftEnd);
        g.setColor(INK);
        g.draw(leftEnd);
        g.setColor(c(0x1D7FA6));
        g.fill(rightEnd);
        g.setColor(INK);
        g.draw(rightEnd);
        RoundRectangle2D band = new RoundRectangle2D.Double(212, 144, 496, 46, 16, 16);
        g.setPaint(new GradientPaint(212, 0, c(0xF053BC), 708, 0, c(0x38BDF8)));
        g.fill(band);
        g.setColor(INK);
        g.setStroke(new BasicStroke(3.5f));
        g.draw(band);
        String line = Assets.Texts.get("news.run").toUpperCase(java.util.Locale.ROOT);
        g.setFont(Theme.Fonts.fit(g, line, Theme.Fonts.comicFont(33f, line), 470, 14));
        FontMetrics fm = g.getFontMetrics();
        float tx = 460 - fm.stringWidth(line) / 2f;
        g.setColor(INK);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                g.drawString(line, tx + dx, 179 + dy);
            }
        }
        g.setColor(Color.WHITE);
        g.drawString(line, tx, 179);
    }

    /** How large the ribbon of the game is drawn on the back wall of the 3D view, as a share of its full size. */
    private static final double RIBBON_SHARE = 0.78;

    private static void softOval(Graphics2D g2, double x, double y, double rx, double ry, Color color,
                                 double opacity) {
        Graphics2D g = (Graphics2D) g2.create();
        g.translate(x, y);
        g.scale(1, ry / rx);
        g.setPaint(new java.awt.RadialGradientPaint(new Point2D.Double(0, 0), (float) rx, new float[]{0f, 0.6f, 1f},
                new Color[]{a(color, opacity), a(color, opacity * 0.55), a(color, 0)}));
        g.fill(new Ellipse2D.Double(-rx, -rx, 2 * rx, 2 * rx));
        g.dispose();
    }

    /**
     * The name of the world on a sticker in the lower corner of the board's part of the screen, behind the board.
     */
    static void paintLabel(Graphics2D g2, int w, int h, Worlds.World world, boolean atRight) {
        String name = Assets.Texts.get("world." + world.name()).toUpperCase(java.util.Locale.ROOT);
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        double s = Math.max(0.7, Math.min(1.3, Math.min(w / 852.0, h / 772.0)));
        g.setFont(Theme.Fonts.comicFont((float) (27 * s), name));
        FontMetrics fm = g.getFontMetrics();
        double wide = fm.stringWidth(name) + 30 * s;
        double high = 36 * s;
        // The tag stands in the lower corner the minimap does not use, so neither covers the other.
        g.translate(atRight ? w - 14 * s - wide : 14 * s, h - 14 * s - high);
        g.rotate(Math.toRadians(-2), wide / 2, high / 2);
        RoundRectangle2D tag = new RoundRectangle2D.Double(0, 0, wide, high, 14 * s, 14 * s);
        g.setPaint(new GradientPaint(0, 0, c(0xF053BC), (float) wide, 0, c(0x905DF6)));
        g.fill(tag);
        g.setColor(INK);
        g.setStroke(new BasicStroke((float) (2.4 * s)));
        g.draw(tag);
        float tx = (float) (15 * s);
        float ty = (float) (high / 2 + (fm.getAscent() - fm.getDescent()) / 2.0);
        g.setColor(INK);
        for (int dx = -1; dx <= 2; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                g.drawString(name, tx + dx, ty + dy);
            }
        }
        g.setColor(Color.WHITE);
        g.drawString(name, tx, ty);
        g.dispose();
    }

    // ================================================================== things that stand in a world

    private static void palm(Drawing d, double h) {
        double lean = -.25;
        double tx = lean + .35;
        String trunk = f("M0 0 q%f %f %f %f", lean, -h / 2, tx, -h);
        d.path(trunk, null, INK, 8).path(trunk, null, c(0x9A6B3F), 5);
        double[][] leaves = {{-1.5, -.15}, {-1.15, -.85}, {-.25, -1.2}, {.95, -.95}, {1.45, -.2}, {1.0, .5}, {-.95, .55}};
        for (double[] leaf : leaves) {
            double dx = leaf[0];
            double dy = leaf[1];
            d.path(f("M%f %f q%f %f %f %f q%f %f %f %f z", tx, -h, dx * .5, dy * .9 - .28, dx, dy, -dx * .35,
                    -dy * .3 + .1, -dx, -dy), c(0x22A552), INK, 1.4);
        }
        d.circle(tx - .1, -h + .1, .13, c(0x7A4B2A)).circle(tx + .13, -h + .13, .13, c(0x7A4B2A));
    }

    private static void bush(Drawing d, double s) {
        d.circle(-.3 * s, -.25 * s, .32 * s, c(0x178A40)).circle(.3 * s, -.22 * s, .3 * s, c(0x178A40))
                .circle(0, -.42 * s, .42 * s, c(0x1F9D4A));
    }

    private static void pine(Drawing d, double h, Color color) {
        d.rect(-.1, -.4, .2, .4, c(0x7A4B2A)).poly(color, 0, -h, -.62, -.3, .62, -.3)
                .poly(light(color, .12), 0, -h, -.42, -h * .52, .42, -h * .52);
    }

    private static void cypress(Drawing d, double h) {
        d.rect(-.04, -.12, .08, .12, c(0x7A4B2A)).ellipse(0, -h * .56, .17, h * .46, c(0x2F7D4B));
    }

    private static void flame(Drawing d, double y) {
        d.path(f("M0 %f q-.2 -.2 0 -.55 q.2 .35 0 .55 z", y), c(0xFB923C), INK, 1)
                .path(f("M0 %f q-.09 -.1 0 -.3 q.09 .2 0 .3 z", y), c(0xFDE047), null, 0);
    }

    private static void torch(Drawing d, double h) {
        d.rect(-.06, -h, .12, h, c(0x7A4B2A)).glow(0, -h - .2, .5, c(0xFDBA74), .35);
        flame(d, -h);
    }

    private static void poleFlag(Drawing d, double h, Color color, double w) {
        d.rect(-.025, -h, .05, h, c(0xE5E7EB), INK, .8).poly(color, INK, 1, .025, -h, .025 + w, -h + .16, .025, -h + .32);
    }

    private static void lamp(Drawing d, double h, Color bulb, Color post) {
        d.rect(-.04, -h, .08, h, post, c(0x0B0820), 1).glow(0, -h, .42, bulb, .35).circle(0, -h, .13, bulb, c(0x0B0820), 1);
    }

    private static void beacon(Drawing d, double h, Color color) {
        d.rect(-.03, -h, .06, h, c(0xCBD5E1), INK, .8).glow(0, -h, .4, color, .55)
                .circle(0, -h, .11, light(color, .35), INK, .8);
    }

    private static void coral(Drawing d, Color color, double h) {
        String branches = f("M0 0 L0 %f M0 %f L%f %f M0 %f L%f %f M%f %f L%f %f M%f %f L%f %f M0 %f L0 %f", -h * .55,
                -h * .3, -.26 * h, -h * .62, -h * .38, .26 * h, -h * .72, -.26 * h, -h * .62, -.32 * h, -h * .9,
                .26 * h, -h * .72, .36 * h, -h * .95, -h * .55, -h);
        d.path(branches, null, INK, 6.5).path(branches, null, color, 4);
    }

    private static void weed(Drawing d, double h, Color color) {
        String blade = f("M0 0 q-.18 %f 0 %f q.18 %f 0 %f", -h / 4, -h / 2, -h / 4, -h / 2);
        d.path(blade, null, INK, 6).path(blade, null, color, 3.6);
    }

    private static void crystal(Drawing d, Color color, double h) {
        d.glow(0, -h * .5, h * .55, color, .6)
                .poly(light(color, .25), 0, -h, .24 * h, -h * .55, .15 * h, 0, -.15 * h, 0, -.24 * h, -h * .55)
                .poly(light(color, .6), INK, .8, 0, -h, .24 * h, -h * .55, 0, -h * .4)
                .path(f("M0 %f L0 0", -h * .4), null, INK, .8);
    }

    // ================================================================== the ground and everything around the board

    /**
     * Paints the ground a world's board stands on and everything around the board, as in the picture of the world.
     * It is painted before the board, so the board and the panthers are never covered.
     *
     * @param g2    where to paint
     * @param p     places a point of the board on the screen
     * @param cols  how many squares the board is wide
     * @param rows  how many squares it is high
     * @param world a world other than Classic
     */
    static void paintAround(Graphics2D g2, BoardPanel.Home.Projection p, int cols, int rows, Worlds.World world) {
        WorldKit k = new WorldKit(g2, p, cols, rows);
        double w = cols;
        double h = rows;
        double z = GROUND;
        // A place of the picture along an edge of a board of 17 squares, on this board.
        double fx = w / 17;
        double fy = h / 17;
        switch (World.valueOf(world.name())) {
            case JUNGLE -> {
                k.island(WorldKit.blob(w, h, 2.0, 34, .9, 4), z, 1.7, c(0x4FA64A), c(0x8B775F), INK, 1.6, 2, .45);
                // A waterfall over the front edge, and green things on the ground around the board.
                k.pg(c(0xBFE9FF), c(0x5FA8D8), 1.4, 2.2, h + 2.25, z, 3.7, h + 2.3, z, 3.75, h + 2.3, z - 2.54, 2.1,
                        h + 2.25, z - 2.54);
                k.faint(.8);
                for (int i = 0; i < 5; i++) {
                    k.pl(Color.WHITE, 1.6, 2.4 + .3 * i, h + 2.28, z - .04, 2.4 + .3 * i, h + 2.28, z - 2.44);
                }
                k.solid();
                k.pg(c(0x7CCBF2), c(0x3B8FC4), 1.3, ring(2.95, h + 1.9, .95, z, 20, .45));
                double[][] palms = {{-1.4, -1.2, 1.0}, {w + 1.5, -1.1, .9}, {-1.75, 6.5 * fy, .8},
                        {w + 1.8, 11.5 * fy, .85}};
                for (double[] at : palms) {
                    palm(k.stand(at[0], at[1], z), 3.3 * at[2]);
                }
                double[][] bushes = {{-1.3, 2.5 * fy, 1}, {-1.5, 11 * fy, 1.2}, {-1.3, 15.5 * fy, .9},
                        {w + 1.4, 3.5 * fy, 1.1}, {w + 1.5, 7 * fy, .9}, {w + 1.4, 16 * fy, 1.2}, {6 * fx, h + 1.6, 1},
                        {12.5 * fx, h + 1.7, 1.1}, {16.5 * fx, h + 1.6, .8}, {5 * fx, -1.4, 1}, {12 * fx, -1.5, 1.1}};
                for (double[] at : bushes) {
                    bush(k.stand(at[0], at[1], z), at[2]);
                }
            }
            case SPACE -> {
                k.pool(w / 2, h + 1.6, z - .7, w / 2 + 2.5, 1.5, c(0x22D3EE), .45);
                // The engines under the platform.
                for (double x : new double[]{2 * fx, 6.3 * fx, 10.7 * fx, 15 * fx}) {
                    Drawing engine = k.stand(x, h + 1.9, z - .7);
                    engine.glow(0, 1.0, 1.1, c(0x67E8F9), .55);
                    k.faint(.9);
                    engine.poly(c(0xECFEFF), null, 0, -.45, 0, .45, 0, .16, 1.5, -.16, 1.5);
                    k.solid();
                    engine.poly(c(0x64748B), -.75, -.32, .75, -.32, .6, .05, -.6, .05);
                }
                k.island(WorldKit.rectOut(w, h, 1.9, 2.4, 1.9), z, .7, c(0x2A3558), c(0x151B33), INK, 1.5, 1, 0);
                k.neon(c(0x22D3EE), c(0xA5F3FC), 3, 1.2, WorldKit.loop(WorldKit.rectOut(w, h, 1.55, 2.2, 1.55), z));
                int n = 0;
                for (double x = .5; x < w; x += 1.6) {
                    k.pg(n++ % 2 == 1 ? c(0xF87171) : c(0xF8FAFC), INK, .8, ring(x, h + 1.55, .16, z, 12));
                }
                for (double y = 1; y < h; y += 2) {
                    k.pg(n++ % 2 == 1 ? c(0xF87171) : c(0xF8FAFC), INK, .8, ring(-1.5, y, .16, z, 12));
                }
                for (double y = 1; y < h; y += 2) {
                    k.pg(n++ % 2 == 1 ? c(0xF87171) : c(0xF8FAFC), INK, .8, ring(w + 1.5, y, .16, z, 12));
                }
            }
            case HAIFA -> {
                k.island(WorldKit.rectOut(w, h, 1.9, .8, 3.6), z, 1.0, c(0x7FC06C), c(0xC9B892), INK, 1.5, 1, 0);
                double[] path = WorldKit.loop(WorldKit.rectOut(w, h, 1.35, .6, 1.35), z);
                k.pl(c(0xEFE6D2), 5, path);
                k.plDashed(c(0xB9AB8C), 1, 5, 4, path);
                // The round stone steps on the lawn, as in front of the main building.
                double[] radii = {3.3, 2.7, 2.1};
                for (int i = 0; i < radii.length; i++) {
                    double[] arc = new double[3 * 26];
                    for (int j = 0; j < 26; j++) {
                        double t = .12 + (Math.PI - .24) * j / 25;
                        arc[3 * j] = w / 2 + radii[i] * 1.9 * Math.cos(t);
                        arc[3 * j + 1] = h + .9 + radii[i] * Math.sin(t);
                        arc[3 * j + 2] = z;
                    }
                    k.pl(INK, 7, arc);
                    k.pl(i % 2 == 1 ? c(0xEFE6D2) : c(0xDDD2B9), 4.6, arc);
                }
                k.pg(c(0xF6EFDF), INK, 1.2, ring(w / 2, h + 1.6, 1.5, z, 24, .55));
                // The round concrete stairs, and the red lift.
                Drawing stairs = k.stand(1.2, h + 1.9, z);
                stairs.ellipse(0, -.25, 1.0, .36, c(0xAEB3BA), INK, 1.3).ellipse(0, -.33, .62, .2, c(0x7C828B), INK, 1)
                        .rect(-.2, -1.5, .4, 1.25, c(0x9CA2AA), INK, 1.1)
                        .ellipse(.25, -1.35, 1.05, .38, c(0xC3C7CD), INK, 1.3)
                        .ellipse(.25, -1.43, .64, .2, c(0x8A9099), INK, 1);
                for (int i = 0; i < 8; i++) {
                    stairs.path(f("M%f %f l.1 -.16", -.9 + .22 * i, -.3 - .02 * i), null, INK, 1);
                }
                k.box(w + .6, h + 1.4, w + 1.5, h + 2.2, z, .9, c(0xEF4444), c(0xDC2626), c(0xB91C1C));
                k.pg(c(0xBFE3FF), INK, 1, w + .72, h + 2.2, .7, w + 1.38, h + 2.2, .7, w + 1.38, h + 2.2, -.3, w + .72,
                        h + 2.2, -.3);
                double[][] pines = {{-1.5, -1.4, 1.0}, {w + 1.6, -1.3, 1.0}, {-1.55, 4.5 * fy, .85},
                        {-1.6, 9.5 * fy, .9}, {-1.6, 14.5 * fy, .95}, {w + 1.6, 5.5 * fy, .85}, {w + 1.6, 10.5 * fy, .9},
                        {w + 1.65, 15.2 * fy, .95}};
                for (double[] at : pines) {
                    pine(k.stand(at[0], at[1], z), 2.3 * at[2], c(0x1F7A3C));
                }
            }
            case NIGHT -> {
                Random rnd = WorldKit.pythonLike(12);
                k.pool(w / 2, h + .3, z - .5, w / 2 + 3, 2.2, c(0xA855F7), .5);
                // The board is the roof of a tower: its wall with lit windows goes down at the front.
                k.island(WorldKit.rectOut(w, h, 1.7, .6, 1.5), z, 4.2, c(0x231D4A), c(0x15102E), c(0x0B0820), 1.6, 1,
                        0);
                Color[] lights = {c(0xFDE047), c(0xFDE047), c(0xF9A8D4), c(0x2A2456), c(0x2A2456), c(0x7DD3FC)};
                for (double x0 = -.75; x0 + .5 < w + 1.2; x0 += .94) {
                    for (int j = 0; j < 4; j++) {
                        double zt = z - .54 - .8 * j;
                        k.pg(lights[rnd.nextInt(lights.length)], c(0x0B0820), .8, x0, h + 1.5, zt, x0 + .5, h + 1.5, zt,
                                x0 + .5, h + 1.5, zt - .44, x0, h + 1.5, zt - .44);
                    }
                }
                k.pg(c(0x3A3378), c(0x0B0820), 1.2, -1.1, h + 1.5, z, w + 1.1, h + 1.5, z, w + 1.1, h + 1.5, z - .26,
                        -1.1, h + 1.5, z - .26);
                for (double x = -1; x < w + 1; x += 1.5) {
                    k.seg(x, h + 1.05, x + .7, h + 1.05, z, c(0xFDE68A), 2);
                }
                for (double y = -.5; y < h + .5; y += 1.5) {
                    k.seg(-1.15, y, -1.15, y + .7, z, c(0xFDE68A), 2);
                    k.seg(w + 1.15, y, w + 1.15, y + .7, z, c(0xFDE68A), 2);
                }
                double[][] lamps = {{-1.4, -1.3}, {w + 1.4, -1.3}, {-1.45, h / 2}, {w + 1.45, h / 2}, {-1.45, h + .6},
                        {w + 1.45, h + .6}};
                for (double[] at : lamps) {
                    lamp(k.stand(at[0], at[1], z), 1.6, c(0xFDE68A), c(0x3A3378));
                }
                // The panther billboard beside the board, with the name of the world under the panther.
                Drawing bill = k.stand(-1.9, 2.2, z).moved(0, 0, 1.55);
                bill.rect(-.08, -2.2, .16, 2.2, c(0x2A2456), c(0x0B0820), 1).glow(0, -3.2, 1.7, c(0xF472B6), .55)
                        .round(-1.2, -4.25, 2.4, 2.1, .1, c(0x120F2C), c(0xF472B6), 2.2)
                        .image(Assets.Images.get("images/panthers/avatar_purple.png"), -.85, -4.12, 1.7, 1.7)
                        .text(0, -2.3, Assets.Texts.get("world.NIGHT").toUpperCase(java.util.Locale.ROOT),
                                .24, c(0xFBCFE8));
                // Things of a roof on the rim: air boxes.
                double[][] air = {{w + 1.0, 2.0}, {w + 1.05, 6.2 * fy}, {-1.3, 12.5 * fy}};
                for (double[] at : air) {
                    k.box(at[0] - .35, at[1], at[0] + .35, at[1] + .9, z, z + .46, c(0x3A3378), c(0x221C4E), c(0x2B2560),
                            c(0x0B0820), 1);
                    k.pg(c(0x15112E), c(0xA78BFA), .9, ring(at[0], at[1] + .45, .22, z + .46, 12));
                }
                k.pool(3 * fx, h + 1.1, z, 1.8, .4, c(0xF472B6), .3);
                k.pool(13 * fx, h + 1.15, z, 2.1, .46, c(0x38BDF8), .3);
                k.pool(-1.2, 6 * fy, z, .7, .16, c(0xF472B6), .3);
                k.pool(w + 1.2, 13 * fy, z, .8, .18, c(0x38BDF8), .3);
            }
            case COMIC -> {
                k.box(-2.3, -1.3, w + 1.4, h + 2.0, z - .84, z - .56, c(0xF472B6), c(0xDB2777), c(0xBE185D), INK, 2.4);
                k.box(-1.5, -2.0, w + 2.1, h + 1.6, z - .56, z - .28, c(0x60A5FA), c(0x2563EB), c(0x1D4ED8), INK, 2.4);
                k.box(-1.9, -1.7, w + 1.9, h + 1.9, z - .28, z, c(0xFFFFFF), c(0xF1F5F9), c(0xE2E8F0), INK, 2.4);
                k.faint(.22);
                for (double x = -1.5; x < w + 1.6; x += .45) {
                    k.pg(INK, null, 0, ring(x, h + 1.25, .13, z, 8));
                }
                for (double x = -1.3; x < w + 1.6; x += .45) {
                    k.pg(INK, null, 0, ring(x, h + 1.62, .09, z, 8));
                }
                k.faint(.2);
                for (double y = -1.2; y < h + 1; y += .5) {
                    k.pg(INK, null, 0, ring(-1.45, y, .12, z, 8));
                    k.pg(INK, null, 0, ring(w + 1.45, y, .12, z, 8));
                }
                k.solid();
            }
            case CODE -> {
                Color gold = c(0xF5C542);
                k.island(WorldKit.rectOut(w, h, 2.0, .9, 1.6), z, .4, c(0x0E6B45), c(0x07432B), INK, 1.5, 1, 0);
                // The gold lines of the circuit, and the teeth on the front edge.
                int i = 0;
                for (double x = .6; x < w - .4; x += 1.05) {
                    double end = x + (i++ % 2 == 1 ? .4 : -.4);
                    k.pl(gold, 1.6, x, h + .95, z, x, h + 1.2, z, end, h + 1.45, z);
                    k.pg(gold, c(0x8A6A10), .7, ring(end, h + 1.45, .09, z, 8));
                }
                for (double y = .8; y < h - .2; y += 1.15) {
                    k.pl(gold, 1.6, -.95, y, z, -1.35, y, z, -1.65, y + .35, z);
                    k.pl(gold, 1.6, w + .95, y, z, w + 1.35, y, z, w + 1.65, y + .35, z);
                }
                for (double x = -1.2; x < w + 1; x += .9) {
                    k.pg(gold, c(0x8A6A10), .8, x, h + 1.6, z - .04, x + .5, h + 1.6, z - .04, x + .5, h + 1.6, z - .36, x,
                            h + 1.6, z - .36);
                }
                double[][] chips = {{-1.85, -1.7, 1.5, .9}, {w + .3, -1.7, 1.5, .9}, {3.5 * fx, -1.75, 2.2, .7},
                        {11.2 * fx, -1.75, 2.2, .7}};
                for (double[] chip : chips) {
                    k.box(chip[0], chip[1], chip[0] + chip[2], chip[1] + chip[3], z, z + .3, c(0x1F2937), c(0x111827),
                            c(0x0B1220));
                    for (int leg = 0; leg < (int) (chip[2] / .3); leg++) {
                        k.seg(chip[0] + .15 + .3 * leg, chip[1] + chip[3], chip[0] + .15 + .3 * leg,
                                chip[1] + chip[3] + .16, z, c(0xCBD5E1), 1.4);
                    }
                }
            }
            case REEF -> {
                k.pool(w / 2, h + 1.4, z - .8, w / 2 + 2.8, 1.6, c(0x38BDF8), .25);
                k.island(WorldKit.blob(w, h, 2.0, 34, .9, 14), z, 1.8, c(0xE7D3A0), c(0x3E6A86), INK, 1.6, 6, .5);
                Random rnd = WorldKit.pythonLike(8);
                Color[] corals = {c(0xFB7185), c(0xFB923C), c(0xF472B6), c(0xC084FC)};
                double[][] things = {{-1.4, -1.2, 0}, {w + 1.5, -1.1, 1}, {-1.6, 5.5 * fy, 1}, {-1.5, 10.5 * fy, 0},
                        {-1.4, 15.5 * fy, 1}, {w + 1.6, 4.5 * fy, 0}, {w + 1.6, 9.5 * fy, 1}, {w + 1.5, 14.5 * fy, 0},
                        {3 * fx, h + 1.7, 1}, {6.5 * fx, h + 1.8, 0}, {11 * fx, h + 1.8, 1}, {15 * fx, h + 1.7, 0}};
                for (double[] at : things) {
                    Drawing d = k.stand(at[0], at[1], z);
                    if (at[2] == 0) {
                        coral(d, corals[rnd.nextInt(corals.length)], 1.5);
                    } else {
                        weed(d, 1.7, c(0x22C55E));
                        weed(d.moved(.3, 0, 1), 1.2, c(0x16A34A));
                    }
                }
                double[][] stars = {{1, h + 1.5}, {8.7 * fx, h + 1.6}, {13 * fx, h + 1.4}, {-1.3, 8 * fy},
                        {w + 1.4, 12 * fy}};
                for (double[] at : stars) {
                    double[] star = new double[30];
                    for (int j = 0; j < 10; j++) {
                        double r = .3 * (j % 2 == 0 ? 1 : .45);
                        star[3 * j] = at[0] + r * Math.cos(Math.PI * j / 5);
                        star[3 * j + 1] = at[1] + r * Math.sin(Math.PI * j / 5);
                        star[3 * j + 2] = z;
                    }
                    k.pg(c(0xFB923C), INK, 1, star);
                }
            }
            case LAVA -> {
                k.pool(w / 2, h + 1.5, z - .8, w / 2 + 3, 2.0, c(0xF97316), .55);
                k.island(WorldKit.blob(w, h, 2.0, 34, .9, 21), z, 1.9, c(0x3A2A2A), c(0x231515), INK, 1.6, 11, .5);
                // Lava runs over the front edge.
                double[][] falls = {{1.5, 2.6}, {9.0 * fx, 9.0 * fx + .9}, {w - 2.8, w - 1.5}};
                for (double[] fall : falls) {
                    double x0 = fall[0];
                    double x1 = fall[1];
                    k.pool((x0 + x1) / 2, h + 2.3, z - 1.4, (x1 - x0) * .9, 1.4, c(0xFB923C), .5);
                    k.pg(c(0xFB923C), c(0xB45309), 1.3, x0, h + 2.3, z, x1, h + 2.3, z, x1 - .1, h + 2.3, z - 2.74,
                            x0 + .1, h + 2.3, z - 2.74);
                    k.pg(c(0xFDE047), null, 0, x0 + .15, h + 2.3, z, x1 - .15, h + 2.3, z, x1 - .3, h + 2.3, z - 2.74,
                            x0 + .3, h + 2.3, z - 2.74);
                    k.pg(c(0xFB923C), c(0xB45309), 1.2, ring((x0 + x1) / 2, h + 1.9, .8, z, 16, .4));
                }
                double[][] rocks = {{-1.4, -1.2, 1.2}, {w + 1.5, -1.1, 1.0}, {-1.6, 6 * fy, .8}, {-1.5, 12.5 * fy, 1.1},
                        {w + 1.6, 4.5 * fy, .9}, {w + 1.6, 11 * fy, 1.2}, {5.5 * fx, h + 1.7, .7}, {12 * fx, h + 1.8, .8}};
                for (double[] at : rocks) {
                    double s = at[2];
                    k.stand(at[0], at[1], z)
                            .poly(c(0x4A3838), -.5 * s, 0, -.3 * s, -.8 * s, 0, -1.3 * s, .35 * s, -.7 * s, .55 * s, 0)
                            .poly(c(0x6B5555), INK, .8, 0, -1.3 * s, .35 * s, -.7 * s, .1 * s, -.5 * s);
                }
            }
            default -> {
                // Frozen Den: an iceberg, pines with snow and blocks of ice.
                k.pool(w / 2, h + 1.7, z - .9, w / 2 + 3.4, 1.5, c(0x2E7FB5), .55);
                k.island(WorldKit.blob(w, h, 2.0, 30, .9, 33), z, 1.7, c(0xF4FBFF), c(0x8ECBEA), INK, 1.6, 12, .5);
                double[][] pines = {{-1.4, -1.2, 1.0}, {w + 1.5, -1.1, .9}, {-1.6, 7 * fy, .8}, {w + 1.7, 12 * fy, .85}};
                for (double[] at : pines) {
                    double s = at[2];
                    Drawing d = k.stand(at[0], at[1], z);
                    pine(d, 2.2 * s, c(0x2F6F5E));
                    d.poly(Color.WHITE, INK, .8, 0, -2.2 * s, -.3 * s, -1.4 * s, .3 * s, -1.4 * s);
                }
                double[][] blocks = {{-1.4, 3 * fy, 1}, {-1.5, 12.5 * fy, 1.2}, {w + 1.5, 4.5 * fy, 1.1},
                        {w + 1.5, 16 * fy, 1}, {5 * fx, h + 1.7, .9}, {12.5 * fx, h + 1.8, 1.1}};
                for (double[] at : blocks) {
                    double s = at[2];
                    k.stand(at[0], at[1], z)
                            .poly(c(0xBFE6FA), -.5 * s, 0, -.25 * s, -.9 * s, .05 * s, -1.25 * s, .3 * s, -.7 * s, .5 * s, 0)
                            .poly(c(0xE8F7FF), INK, .8, .05 * s, -1.25 * s, .3 * s, -.7 * s, .05 * s, -.5 * s);
                }
            }
        }
        k.done();
    }

    // ================================================================== what stands in a castle

    /** A colored stripe on the faces of a wall that are seen from inside the castle: its color, its foot, its top. */
    private record Band(Color color, double low, double high) {
    }

    /**
     * One castle of a world: where it is, its measure, the color and the name of its player.
     *
     * @param c     the column of its corner
     * @param r     the row of its corner
     * @param s     how many times larger than six squares it is
     * @param color the color of its player, grey for a free corner
     * @param name  the name of its player
     * @param left  {@code true} if it lies left of the middle of the board
     * @param logo  {@code true} for the castle that carries the logo of the university
     */
    private record Castle(double c, double r, double s, Color color, String name, boolean left, boolean logo) {

        double x(double dx) {
            return c + dx * s;
        }

        /**
         * @param dy a row of the castle, from 0 at its back wall to 6 at its front
         * @return that row on the board; the back wall stands {@link #BACK_MARGIN} inside the castle's own back edge
         */
        double y(double dy) {
            return r + BACK_MARGIN + dy * (6 * s - BACK_MARGIN) / 6;
        }
    }

    /** Collects the standing things of a castle, each with the place that decides what it stands in front of. */
    private static final class Pieces {

        private final List<BoardPanel.Scenery.Item> items;
        private final Graphics2D g2;
        private final BoardPanel.Home.Projection p;
        private final int cols;
        private final int rows;

        Pieces(List<BoardPanel.Scenery.Item> items, Graphics2D g2, BoardPanel.Home.Projection p, int cols, int rows) {
            this.items = items;
            this.g2 = g2;
            this.p = p;
            this.cols = cols;
            this.rows = rows;
        }

        void add(double x, double y, Consumer<WorldKit> paint) {
            items.add(new BoardPanel.Scenery.Item(x, y, () -> {
                WorldKit kit = new WorldKit(g2, p, cols, rows);
                paint.accept(kit);
                kit.done();
            }));
        }

        void box(double l, double t, double r, double b, double z0, double z1, Color top, Color front, Color side,
                 Color edge, double width) {
            add((l + r) / 2, (t + b) / 2, k -> k.box(l, t, r, b, z0, z1, top, front, side, edge, width));
        }

        void box(double l, double t, double r, double b, double z0, double z1, Color top, Color front, Color side) {
            box(l, t, r, b, z0, z1, top, front, side, INK, 1.1);
        }
    }

    private static int count(double from, double to, double step) {
        return (int) Math.max(1, Math.round((to - from) / step));
    }

    /**
     * The margin between the back edge of a castle and its back wall, in squares: the walls and everything on them
     * stand this far in, so their tops do not reach over the row of squares behind the castle and that row shows
     * whole.
     */
    static final double BACK_MARGIN = 0.55;

    /**
     * The four walls of a castle in pieces of one length, as in the pictures: the back wall, the two side walls, and
     * the front wall with the gate left open.
     *
     * @param high      the height of piece i of the back and the side walls
     * @param thick     how thick the walls are
     * @param step      the length of a piece
     * @param gate      where the gate is in the front wall, from and to in squares of the castle, or {@code null}
     * @param frontHigh the height of piece i of the front wall
     * @param band      a stripe on the faces seen from inside, or {@code null}
     * @param parts     which walls to build: 1 the back, 2 the sides, 4 the front
     */
    private static void fence(Pieces out, Castle at, IntToDoubleFunction high, double thick, Color top, Color front,
                              Color side, double step, double[] gate, IntToDoubleFunction frontHigh, Band band,
                              Color edge, double width, int parts) {
        double inset = .04;
        double l = at.c() + inset;
        double t = at.y(0) + inset;
        double rr = at.x(6) - inset;
        double b = at.y(6) - inset;
        double k = thick * at.s();
        double len = step * at.s();
        if ((parts & 1) != 0) {
            int n = count(l, rr, len);
            for (int i = 0; i < n; i++) {
                double x0 = l + (rr - l) * i / n;
                double x1 = l + (rr - l) * (i + 1) / n;
                double hi = high.applyAsDouble(i);
                out.add((x0 + x1) / 2, t + k / 2, kit -> {
                    kit.box(x0, t, x1, t + k, 0, hi, top, front, side, edge, width);
                    if (band != null) {
                        kit.pg(band.color(), edge, width * .8, x0, t + k, band.high(), x1, t + k, band.high(), x1,
                                t + k, band.low(), x0, t + k, band.low());
                    }
                });
            }
        }
        if ((parts & 2) != 0) {
            int n = count(t + k, b - k, len);
            for (int i = 0; i < n; i++) {
                double y0 = t + k + (b - 2 * k - t) * i / n;
                double y1 = t + k + (b - 2 * k - t) * (i + 1) / n;
                double hi = high.applyAsDouble(i + 1);
                out.add(l + k / 2, (y0 + y1) / 2, kit -> {
                    kit.box(l, y0, l + k, y1, 0, hi, top, front, side, edge, width);
                    if (band != null && at.left()) {
                        kit.pg(band.color(), edge, width * .8, l + k, y0, band.high(), l + k, y1, band.high(), l + k,
                                y1, band.low(), l + k, y0, band.low());
                    }
                });
                out.add(rr - k / 2, (y0 + y1) / 2, kit -> {
                    kit.box(rr - k, y0, rr, y1, 0, hi, top, front, side, edge, width);
                    if (band != null && !at.left()) {
                        kit.pg(band.color(), edge, width * .8, rr - k, y0, band.high(), rr - k, y1, band.high(),
                                rr - k, y1, band.low(), rr - k, y0, band.low());
                    }
                });
            }
        }
        if ((parts & 4) != 0) {
            int n = count(l, rr, len);
            for (int i = 0; i < n; i++) {
                double x0 = l + (rr - l) * i / n;
                double x1 = l + (rr - l) * (i + 1) / n;
                if (gate != null && x0 >= at.x(gate[0]) - .01 && x1 <= at.x(gate[1]) + .01) {
                    continue;
                }
                double hi = frontHigh.applyAsDouble(i);
                out.add((x0 + x1) / 2, b - k / 2, kit -> {
                    kit.box(x0, b - k, x1, b, 0, hi, top, front, side, edge, width);
                    if (band != null && hi > band.high()) {
                        kit.pg(band.color(), edge, width * .8, x0, b, band.high(), x1, b, band.high(), x1, b,
                                band.low(), x0, b, band.low());
                    }
                });
            }
        }
    }

    /**
     * Adds what stands in one castle of a world to the standing things of the board: its walls and gate, and the
     * things of the world, each in the color of its player.
     *
     * @param items  the standing things of the board; the castle's are added
     * @param g2     where they are painted
     * @param p      places a point of the board on the screen
     * @param cols   how many squares the board is wide
     * @param rows   how many squares it is high
     * @param world  a world other than Classic
     * @param col    the column of the castle
     * @param row    its row
     * @param size   how many squares it is wide
     * @param player the color of its player, or {@code null} for a free corner
     * @param name   the name of its player
     */
    static void castle(List<BoardPanel.Scenery.Item> items, Graphics2D g2, BoardPanel.Home.Projection p, int cols,
                       int rows, Worlds.World world, double col, double row, double size, Color player, String name) {
        Pieces out = new Pieces(items, g2, p, cols, rows);
        boolean left = col + size / 2 < cols / 2.0;
        Castle at = new Castle(col, row, size / 6, player == null ? c(0x9CA3AF) : player, name, left,
                left && row + size / 2 > rows / 2.0);
        Color color = at.color();
        String shout = name.toUpperCase(java.util.Locale.ROOT);
        double l = at.c() + .04;
        double t = at.y(0) + .04;
        double rr = at.x(6) - .04;
        double b = at.y(6) - .04;
        double[] gate = {2.3, 3.7};
        switch (World.valueOf(world.name())) {
            case JUNGLE -> {
                // A den behind a fence of logs, with a gate of two posts, torches, and flags of the player on a rope.
                fence(out, at, i -> i % 2 == 1 ? .62 : .5, .32, c(0xD2A66E), c(0xA8743F), c(0x8A5E33), .37,
                        new double[]{2.25, 3.75}, i -> i % 2 == 1 ? .44 : .4, new Band(color, .1, .36), INK, 1.1, 7);
                for (double gx : new double[]{2.2, 3.8}) {
                    out.add(at.x(gx), at.y(5.79), k -> {
                        k.box(at.x(gx) - .16, at.y(5.62), at.x(gx) + .16, at.y(5.96), 0, .8, c(0xD2A66E), c(0xA8743F),
                                c(0x8A5E33));
                        torch(k.stand(at.x(gx), at.y(5.79), .8), .25);
                    });
                }
                out.add(at.x(3), at.y(5.8), k -> {
                    k.pl(c(0x5B3A1C), 1.2, at.x(2.2), at.y(5.79), .78, at.x(3), at.y(5.79), .62, at.x(3.8), at.y(5.79),
                            .78);
                    for (int i = 0; i < 5; i++) {
                        k.stand(at.x(2.2 + .32 * i + .16), at.y(5.79), .78 - .16 * Math.sin(Math.PI * (i + .5) / 5))
                                .poly(color, INK, .9, -.12, 0, .12, 0, 0, .3);
                    }
                });
            }
            case SPACE -> {
                // A landing station: metal walls with a strip of light, a gate of light, a lamp on every corner.
                Color top = c(0xB4BFDA);
                Color front = c(0x6F7C9E);
                Color side = c(0x8B97B8);
                fence(out, at, i -> .45, .3, top, front, side, 6.0, null, i -> .45, null, INK, 1.1, 3);
                double zz = .46;
                Color core = light(color, .6);
                out.add(l + .2, (t + b) / 2 + .01, k -> k.neon(color, core, 3.2, 1.3, l + .15, b - .15, zz, l + .15,
                        t + .15, zz));
                out.add((l + rr) / 2, t + .31, k -> k.neon(color, core, 3.2, 1.3, l + .15, t + .15, zz, rr - .15,
                        t + .15, zz));
                out.add(rr - .2, (t + b) / 2 + .01, k -> k.neon(color, core, 3.2, 1.3, rr - .15, t + .15, zz, rr - .15,
                        b - .15, zz));
                out.box(l, b - .3, at.x(2.2), b, 0, .45, top, front, side);
                out.box(at.x(3.8), b - .3, rr, b, 0, .45, top, front, side);
                out.add(at.x(3), b - .15, k -> k.pg(a(color, .38), light(color, .5), 1, at.x(2.2), b - .15, .42,
                        at.x(3.8), b - .15, .42, at.x(3.8), b - .15, 0, at.x(2.2), b - .15, 0));
                // The lamps stand on the two front corners, where they cover no square behind the castle.
                double[][] corners = {{l + .15, b - .15}, {rr - .15, b - .15}};
                for (double[] corner : corners) {
                    out.add(corner[0], corner[1] + .02, k -> beacon(k.stand(corner[0], corner[1], .45), .5, color));
                }
                double dish = at.x(at.left() ? .95 : 5.05);
                out.add(dish, at.y(.95), k -> {
                    Drawing d = k.stand(dish, at.y(.95), 0);
                    d.rect(-.03, -.5, .06, .5, c(0xCBD5E1), INK, .8);
                    d.turned(-25, 0, -.62).ellipse(0, -.62, .3, .2, c(0xE2E8F0), INK, 1);
                    d.circle(.05, -.66, .05, color, INK, .6);
                });
            }
            case HAIFA -> {
                // A campus courtyard: low stone walls, a small building at the back with the name over its door.
                fence(out, at, i -> .42, .26, c(0xF6EFDF), c(0xCBBEA2), c(0xDDD2B9), 1.5, gate, i -> .34,
                        new Band(color, .1, .26), INK, 1.1, 7);
                double bl = at.x(1.25);
                double br = at.x(4.75);
                double bt = at.y(.5);
                double bb = at.y(1.15);
                double bh = .86;
                BufferedImage logo = at.logo() ? Assets.Images.get("images/worlds/haifa_logo.png") : null;
                out.add((bl + br) / 2, (bt + bb) / 2, k -> {
                    k.box(bl, bt, br, bb, 0, bh, c(0xE5E7EB), c(0xF8FAFC), c(0xD8DEE8));
                    k.flat(bl + .12, bt + .1, br - .12, bb - .1, bh, color, INK, .9);
                    Drawing wall = k.facade(bl, bb, bh).moved(0, 0, at.s());
                    Color glass = c(0xBFE3FF);
                    if (logo != null) {
                        // The little building that carries the logo of the university, the file as it is.
                        for (int i = 0; i < 2; i++) {
                            wall.rect(2.3 + .5 * i, .36, .28, .3, glass, INK, .7);
                        }
                        wall.rect(1.66, .34, .46, .52, c(0x7C5A3A), INK, .8).rect(2.2, .03, 1.18, .25, color, INK, .8)
                                .text(2.79, .225, shout, .2, Color.WHITE)
                                .round(.1, .05, 1.42, .74, .04, Color.WHITE, INK, 1)
                                .image(logo, .1 + 1.42 * .06, .05 + .74 * .08, 1.42 * .88, .74 * .84);
                    } else {
                        for (int i = 0; i < 8; i++) {
                            if (i != 3 && i != 4) {
                                wall.rect(.22 + .44 * i, .3, .26, .3, glass, INK, .7);
                            }
                        }
                        wall.rect(1.5, .3, .5, .56, c(0x7C5A3A), INK, .8).rect(.75, .02, 2.0, .24, color, INK, .8)
                                .text(1.75, .21, shout, .2, Color.WHITE);
                    }
                });
                for (double x : new double[]{.62, 5.38}) {
                    out.add(at.x(x), at.y(5.35), k -> cypress(k.stand(at.x(x), at.y(5.35), 0), 1.0));
                }
                for (double x : gate) {
                    out.add(at.x(x), at.y(5.83) + .02, k -> {
                        k.box(at.x(x) - .13, at.y(5.7), at.x(x) + .13, at.y(5.96), 0, .55, c(0xF6EFDF), c(0xCBBEA2),
                                c(0xDDD2B9));
                        k.stand(at.x(x), at.y(5.83), .55).circle(0, -.1, .1, c(0xFDE68A), INK, .7);
                    });
                }
            }
            case NIGHT -> {
                // A roof in the city: a low wall with a neon tube, and a neon sign with the name of the player.
                Color edge = c(0x0B0820);
                Color core = light(color, .7);
                fence(out, at, i -> .42, .26, c(0x3A3378), c(0x15112E), c(0x221C4E), 6.0, null, i -> .34, null, edge,
                        1.1, 7);
                out.add(l + .2, (t + b) / 2 + .01, k -> k.neon(color, core, 4, 1.5, l + .13, b - .13, .43, l + .13,
                        t + .13, .43));
                out.add((l + rr) / 2, t + .27, k -> k.neon(color, core, 4, 1.5, l + .13, t + .13, .43, rr - .13,
                        t + .13, .43));
                out.add(rr - .2, (t + b) / 2 + .01, k -> k.neon(color, core, 4, 1.5, rr - .13, t + .13, .43, rr - .13,
                        b - .13, .43));
                out.add(at.x(3), at.y(1.05), k -> {
                    Drawing sign = k.stand(at.x(3), at.y(1.05), 0).moved(0, 0, at.s());
                    sign.moved(-1.0, 0, 1).rect(-.05, -.2, .05, .2, c(0x3A3378), edge, .8);
                    sign.moved(1.05, 0, 1).rect(-.05, -.2, .05, .2, c(0x3A3378), edge, .8);
                    sign.round(-1.3, -.82, 2.6, .62, .08, c(0x120F2C), color, 1.6).glow(0, -.5, 1.2, color, .35)
                            .text(0, -.33, shout, .46 * shrink(shout, 9), core);
                });
                out.add((l + rr) / 2, b - .1, k -> k.neon(color, core, 4, 1.5, l + .13, b - .13, .35, rr - .13,
                        b - .13, .35));
                for (double x : new double[]{l + .13, rr - .13}) {
                    out.add(x, b - .12, k -> lamp(k.stand(x, b - .13, .34), .6, c(0xFDE68A), c(0x3A3378)));
                }
            }
            case COMIC -> {
                // A drawn fort in light pink, with corner towers as low as the walls and the name in a burst.
                fence(out, at, i -> i % 2 == 0 ? .56 : .4, .34, c(0xFFF0F5), c(0xFFD9E6), c(0xF5B8CC), .76, gate,
                        i -> i % 2 == 0 ? .34 : .24, null, INK, 1.8, 7);
                for (double tx : new double[]{0, 5.2}) {
                    out.box(at.x(tx), at.y(0), at.x(tx + .8), at.y(.8), 0, .5, light(color, .25), color,
                            dark(color, .18), INK, 2);
                    out.box(at.x(tx), at.y(5.2), at.x(tx + .8), at.y(6.0), 0, .6, light(color, .25), color,
                            dark(color, .18), INK, 2);
                }
                for (double tx : new double[]{.4, 5.6}) {
                    out.add(at.x(tx), at.y(5.6) + .02, k -> poleFlag(k.stand(at.x(tx), at.y(5.6), .6), .3, color, .36));
                }
                out.add(at.x(3), at.y(1.2), k -> {
                    double[] burst = new double[36];
                    for (int i = 0; i < 18; i++) {
                        double x = 1.5 * (i % 2 == 0 ? 1.0 : .72) * Math.cos(Math.PI * i / 9);
                        double y = -.52 + .5 * (i % 2 == 0 ? 1.0 : .66) * Math.sin(Math.PI * i / 9);
                        burst[2 * i] = x * .8;
                        burst[2 * i + 1] = -.3 + (y + .52) * .7;
                    }
                    String word = shout + "!";
                    k.stand(at.x(3), at.y(1.2), 0).moved(0, 0, at.s()).poly(Color.WHITE, INK, 2, burst)
                            .text(0, -.2, word, .36 * shrink(word, 9), color, false, INK, .06);
                });
            }
            case CODE -> {
                // An editor window: its title bar is the back wall, and curly brackets stand at the front.
                Color tone = light(color, .45);
                fence(out, at, i -> .3, .18, tone, color, dark(color, .25), 6.0, gate, i -> .3, null, INK, 1.1, 6);
                out.add((l + rr) / 2, at.y(.17), k -> {
                    // The bar is thin, so the tab with the name of the file on the floor in front of it shows whole.
                    k.box(l, t, rr, at.y(.3), 0, .45, c(0x374151), c(0x111827), c(0x1F2937));
                    Color[] keys = {c(0xF87171), c(0xFBBF24), c(0x4ADE80)};
                    for (int i = 0; i < 3; i++) {
                        k.pg(keys[i], INK, .7, ring(at.x(.42 + .42 * i), at.y(.17), .1 * at.s(), .45, 12));
                    }
                });
                String[] braces = {"{", "}"};
                double[] where = {.55, 5.45};
                for (int i = 0; i < 2; i++) {
                    String brace = braces[i];
                    double x = at.x(where[i]);
                    out.add(x, at.y(5.6), k -> k.stand(x, at.y(5.6), 0).glow(0, -.45, .55, color, .4)
                            .text(0, -.08, brace, 1.15, light(color, .6), true, null, 0));
                }
            }
            case REEF -> {
                // A cove with walls of coral in the color of the player.
                int shift = (int) at.c();
                fence(out, at, i -> .42 + .16 * ((i * 7 + shift) % 3) / 2, .34, light(color, .45), color,
                        dark(color, .22), .5, gate, i -> .3 + .1 * (i % 2), null, INK, 1.1, 7);
                for (double x : new double[]{.25, 5.75}) {
                    out.add(at.x(x), at.y(5.75) + .02, k -> coral(k.stand(at.x(x), at.y(5.75), .3), light(color, .2),
                            .95));
                }
                for (double x : new double[]{2.25, 3.75}) {
                    out.add(at.x(x), at.y(5.8), k -> {
                        coral(k.stand(at.x(x), at.y(5.8), 0), light(color, .2), .8);
                        for (int i = 0; i < 3; i++) {
                            k.stand(at.x(x) + .15 * i, at.y(5.8), 0)
                                    .circle(0, -1.0 - .28 * i, .06 + .02 * i, null, c(0xE0F2FE), 1);
                        }
                    });
                }
            }
            case LAVA -> {
                // A fort of black rock with a stripe and crystals in the color of the player.
                fence(out, at, i -> i % 2 == 0 ? .5 : .4, .3, c(0x6B5757), c(0x2A1D1D), c(0x3A2A2A), .75, gate, i -> .34,
                        new Band(color, .12, .26), INK, 1.1, 7);
                for (double x : new double[]{.3, 5.7}) {
                    double cx = at.x(x + (x < 3 ? .5 : -.5));
                    out.add(cx, at.y(1.0), k -> crystal(k.stand(cx, at.y(1.0), 0), color, .6));
                }
                for (double x : new double[]{2.25, 3.75}) {
                    out.add(at.x(x), at.y(5.81) + .02, k -> {
                        k.box(at.x(x) - .16, at.y(5.66), at.x(x) + .16, at.y(5.96), 0, .5, c(0x6B5757), c(0x2A1D1D),
                                c(0x3A2A2A));
                        crystal(k.stand(at.x(x), at.y(5.81), .5), color, .55);
                    });
                }
            }
            default -> {
                // Frozen Den: a fort of ice blocks with flags and a stripe in the color of the player.
                fence(out, at, i -> i % 2 == 0 ? .52 : .44, .34, c(0xFFFFFF), c(0xBDE4F8), c(0xA2D5F0), .75, gate,
                        i -> .36, new Band(color, .1, .24), INK, 1.1, 7);
                for (double x : new double[]{.21, 5.79}) {
                    out.add(at.x(x), at.y(5.79) + .02, k -> poleFlag(k.stand(at.x(x), at.y(5.79), .36), .7, color, .5));
                }
                for (double x : new double[]{2.25, 3.75}) {
                    out.add(at.x(x), at.y(5.8) + .02, k -> {
                        k.box(at.x(x) - .17, at.y(5.64), at.x(x) + .17, at.y(5.96), 0, .62, c(0xFFFFFF), c(0xBDE4F8),
                                c(0xA2D5F0));
                        k.stand(at.x(x), at.y(5.8), .62).circle(0, -.12, .13, light(color, .3), INK, .8);
                    });
                }
            }
        }
    }

    /** How much smaller the letters of a name on a sign are when the name is longer than the sign was drawn for. */
    private static double shrink(String name, int letters) {
        return name.length() <= letters ? 1 : (double) letters / name.length();
    }
    // ================================================================== the bursts of a world

    /**
     * @param world the world of the board
     * @return {@code true} if the bursts of the game have a look of their own in that world: every world but the
     *         classic board
     */
    static boolean hasCapture(Worlds.World world) {
        return world != Worlds.World.CLASSIC;
    }

    /**
     * Paints the capture of a world: the burst of the world with its word, and what belongs to a capture alone (in
     * Space the beam that takes the panther up, in Code the line that deletes it).
     *
     * @param g2    where to paint
     * @param world a world other than Classic
     * @param word  the word of the capture in the language of the game
     * @param unit  how many pixels one square is where the capture happened
     * @param age   how long ago the capture was, in milliseconds
     */
    static void paintCapture(Graphics2D g2, Worlds.World world, String word, double unit, double age) {
        paintBurst(g2, world, word, unit, age, true);
    }

    /**
     * Paints a burst of the game in the look of a world, as in its picture: bits of the world fly out, the burst of
     * the world pops up over the square, and the word stands in it. Zero is the middle of the burst; the square it
     * belongs to lies 1.9 squares under it.
     *
     * @param g2      where to paint
     * @param world   a world other than Classic
     * @param word    the word of the burst in the language of the game
     * @param unit    how many pixels one square is where the burst pops up
     * @param age     how long ago the burst began, in milliseconds
     * @param capture {@code true} for a capture, which also shows what belongs to a capture alone
     */
    static void paintBurst(Graphics2D g2, Worlds.World world, String word, double unit, double age,
                           boolean capture) {
        WorldKit k = new WorldKit(g2, unit);
        // A point of the picture stands 1.9 squares over the square of the burst.
        Drawing d = k.drawing(new java.awt.geom.AffineTransform(unit, 0, 0, unit, 0, 1.9 * unit));
        double fly = 1 - Math.pow(1 - Math.min(1, age / 500), 3);
        Random rnd = WorldKit.pythonLike(3);
        d.ellipse(0, 0, .7, .32, null, Color.WHITE, 3);
        if (world == Worlds.World.SPACE && capture) {
            // The beam that takes the panther up.
            k.faint(.4);
            d.poly(c(0x67E8F9), null, 0, -.7, 0, .7, 0, 1.1, -8, -1.1, -8);
            k.faint(.55);
            d.poly(c(0xECFEFF), null, 0, -.4, 0, .4, 0, .6, -8, -.6, -8);
            k.solid();
        }
        for (int i = 0; i < 22; i++) {
            double x = (-2.6 + 5.2 * rnd.nextDouble()) * fly;
            double y = -1.9 + ((-3.4 + 3.1 * rnd.nextDouble()) + 1.9) * fly;
            Drawing bit = d.moved(x, y, 1).turned(rnd.nextInt(360), 0, 0);
            switch (world) {
                case JUNGLE -> bit.path("M0 0 q.16 -.2 .34 0 q-.18 .2 -.34 0 z",
                        new Color[]{c(0x22A552), c(0x4ADE80), c(0x15803D)}[rnd.nextInt(3)], INK, .8);
                case SPACE -> bit.circle(0, 0, new double[]{.05, .08, .11}[rnd.nextInt(3)], c(0xECFEFF), null, 0);
                case REEF -> bit.circle(0, 0, new double[]{.08, .13, .19}[rnd.nextInt(3)], null, c(0xE0F2FE), 1.4);
                case HAIFA -> {
                    // Graduation caps and sheets of paper.
                    if (i % 3 == 0) {
                        bit.poly(c(0x1F2937), INK, .8, -.2, 0, 0, -.1, .2, 0, 0, .1)
                                .rect(-.03, 0, .06, .16, c(0xFACC15), INK, .6);
                    } else {
                        bit.rect(-.13, -.17, .26, .34, Color.WHITE, INK, .9)
                                .path("M-.08 -.08 L.08 -.08 M-.08 0 L.08 0 M-.08 .08 L.04 .08", null, c(0x60A5FA), .8);
                    }
                }
                case NIGHT -> bit.path("M-.14 0 L.14 0", null,
                        new Color[]{c(0xF472B6), c(0xA78BFA), c(0x38BDF8)}[rnd.nextInt(3)], 2.4);
                case COMIC -> {
                    // Small stars and ink dots.
                    if (i % 2 == 0) {
                        bit.poly(new Color[]{c(0xF472B6), c(0x60A5FA)}[rnd.nextInt(2)], INK, 1, 0, -.16, .05, -.05, .16,
                                0, .05, .05, 0, .16, -.05, .05, -.16, 0, -.05, -.05);
                    } else {
                        bit.circle(0, 0, .05, INK, null, 0);
                    }
                }
                case LAVA -> {
                    // Pieces of rock and glowing sparks.
                    if (i % 3 == 0) {
                        bit.poly(c(0x4A3838), INK, .8, -.1, .06, -.04, -.1, .1, -.04, .08, .08);
                    } else {
                        bit.glow(0, 0, .16, c(0xFB923C), .7)
                                .circle(0, 0, new double[]{.04, .06, .08}[rnd.nextInt(3)], c(0xFDE047), null, 0);
                    }
                }
                case FROZEN -> {
                    // Snowflakes and pieces of ice.
                    if (i % 2 == 0) {
                        bit.path("M-.13 0 L.13 0 M-.065 -.11 L.065 .11 M.065 -.11 L-.065 .11", null, Color.WHITE, 1.6);
                    } else {
                        bit.poly(c(0xE8F7FF), c(0x6FB3D8), .8, -.1, .08, 0, -.14, .1, .08);
                    }
                }
                default -> bit.rect(0, 0, new double[]{.12, .2}[rnd.nextInt(2)], .12,
                        new Color[]{c(0x4ADE80), c(0xF472B6), c(0xFDE047)}[rnd.nextInt(3)], null, 0);
            }
        }
        switch (world) {
            case JUNGLE -> {
                d.poly(c(0xFDE047), INK, 2.2, burst(2.1, .72, 11));
                d.text(0, -1.66, word, .74, c(0x16A34A), false, INK, .06, 3.0, false);
            }
            case SPACE -> {
                d.poly(c(0x0F1630), c(0x67E8F9), 2.4, burst(2.0, .7, 12));
                d.text(0, -1.7, word, .6, c(0x67E8F9), false, INK, .06, 2.9, false);
            }
            case REEF -> {
                d.poly(c(0x38BDF8), INK, 2.2, burst(2.1, .8, 14));
                d.text(0, -1.66, word, .74, Color.WHITE, false, INK, .06, 3.1, false);
            }
            case HAIFA -> {
                // A sheet of a notebook, a little aslant.
                Drawing sheet = d.turned(-4, 0, -1.9);
                sheet.rect(-2.0, -2.62, 4.0, 1.44, Color.WHITE, INK, 2.2);
                for (int i = 0; i < 5; i++) {
                    sheet.path(f("M-1.9 %f L1.9 %f", -2.38 + .24 * i, -2.38 + .24 * i), null, c(0xBFDBFE), 1);
                }
                sheet.path("M-1.62 -2.62 L-1.62 -1.18", null, c(0xFCA5A5), 1.4);
                sheet.text(.1, -1.68, word, .56, c(0x1D4ED8), false, INK, .05, 3.4, false);
            }
            case NIGHT -> {
                // A neon sign.
                d.glow(0, -1.9, 2.6, c(0xF472B6), .5);
                d.round(-2.15, -2.55, 4.3, 1.3, .14, c(0x120F2C), c(0xF472B6), 2.6)
                        .round(-2.02, -2.43, 4.04, 1.06, .1, null, c(0x38BDF8), 1.2);
                d.text(0, -1.68, word, .66, c(0xFBCFE8), false, c(0xBE185D), .07, 3.7, false);
            }
            case COMIC -> {
                // A white burst on its pink shadow, with dots of print in one corner.
                d.moved(.1, .1, 1).poly(c(0xF472B6), INK, 2.2, burst(2.15, .7, 12));
                d.poly(Color.WHITE, INK, 2.4, burst(2.1, .7, 12));
                k.faint(.3);
                for (double y = -2.5; y < -1.3; y += .16) {
                    for (double x = -1.3; x < 1.3; x += .16) {
                        if (x + (y + 1.9) > .3) {
                            d.circle(x, y, .035, c(0x60A5FA), null, 0);
                        }
                    }
                }
                k.solid();
                d.text(0, -1.64, word, .8, c(0xF472B6), false, INK, .07, 3.0, false);
            }
            case LAVA -> {
                // A burst of rock with fire and a hot heart.
                d.glow(0, -1.9, 2.6, c(0xF97316), .55);
                d.poly(c(0x2F1010), INK, 2.2, burst(2.2, .66, 13));
                d.poly(c(0xF97316), c(0x7C2D12), 1.6, burst(1.9, .7, 13));
                d.poly(c(0xFDE047), null, 0, burst(1.45, .74, 13));
                d.text(0, -1.66, word, .74, Color.WHITE, false, c(0x7C2D12), .07, 2.6, false);
            }
            case FROZEN -> {
                // A crystal of ice.
                d.poly(c(0x8ECBEA), INK, 2.2, burst(2.15, .62, 8));
                d.poly(c(0xF4FBFF), c(0x6FB3D8), 1.4, burst(1.8, .66, 8));
                d.text(0, -1.66, word, .76, c(0x1E5A82), false, Color.WHITE, .07, 2.7, false);
            }
            default -> {
                // Code: a small window of an editor; at a capture its title deletes the panther.
                Drawing window = d.round(-2.3, -2.5, 4.6, 1.25, .1, c(0x0F172A), c(0xF87171), 2.2)
                        .round(-2.3, -2.5, 4.6, .32, .1, c(0x7F1D1D), c(0xF87171), 1.5);
                if (capture) {
                    window.text(-2.1, -2.26, "panther.delete()", .2, c(0xFECACA), true, null, 0, 0, true);
                } else {
                    for (int i = 0; i < 3; i++) {
                        window.circle(-2.08 + .22 * i, -2.34, .065,
                                new Color[]{c(0xF87171), c(0xFBBF24), c(0x4ADE80)}[i], null, 0);
                    }
                }
                window.text(0, -1.5, word, .62, c(0xF87171), true, INK, 0, 4.2, false);
            }
        }
        k.done();
    }

    /** The points of a burst around the middle of a capture: n spikes, r1 wide, their gaps r2 of that. */
    private static double[] burst(double r1, double r2, int n) {
        double[] xy = new double[4 * n];
        for (int i = 0; i < 2 * n; i++) {
            double r = r1 * (i % 2 == 0 ? 1 : r2);
            xy[2 * i] = r * Math.cos(Math.PI * i / n);
            xy[2 * i + 1] = -1.9 + .62 * r * Math.sin(Math.PI * i / n);
        }
        return xy;
    }
}
