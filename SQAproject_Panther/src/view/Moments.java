package view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * The big moments of a match, shown for about a second and a half over the whole game screen.
 * <ul>
 *     <li>PANTHER HOME!, THREE SIXES! and FIRST BLOOD!: the screen goes dark in the player's color with a stripe of
 *         light, the panther picture of the moment slides in, and the title drops next to it.</li>
 *     <li>Before PANTHER HOME!, three claw scratches in the player's color tear across the screen over a light wash
 *         of that color, for half a second.</li>
 *     <li>EATEN! and OUT!: the screen goes dark grey, like GTA "wasted", the round panther of the player it
 *         happened to turns grey and one clear crack runs through it, the comic word lands under it, and then the
 *         colors come back.</li>
 * </ul>
 * This class only draws; the game screen decides when a moment is shown.
 */
final class Moments {

    /** How long a moment stays, in milliseconds. */
    static final int MILLIS = 1600;
    /** How long the claw scratches stay before PANTHER HOME!, in milliseconds. */
    static final int CLAW_MILLIS = 500;
    /** How long the scratches of a chaos event tear across the screen, and how long its burst stays after them. */
    static final int CHAOS_CLAW_MILLIS = 700;
    static final int CHAOS_BURST_MILLIS = 2100;

    /**
     * The kinds of big moments.
     */
    enum Kind {
        /** A panther reached its home; the claw scratches come first. */
        HOME("home", true),
        /** Three sixes in a row. */
        THREE_SIXES("sixes", false),
        /** The first panther of the match was eaten. */
        FIRST_BLOOD("blood", false),
        /** A panther was eaten. */
        EATEN(null, false),
        /** A player went out of an elimination match. */
        OUT(null, false),
        /**
         * A chaos event of a Chaos match: claw scratches in pink and blue over the dark screen, then the burst with
         * the chaos panther says what happens.
         */
        CHAOS("chaos", false),
        /**
         * The match is won, in the Game recap: the winner's crowned panther with the cup on a gold screen with
         * rays, and confetti falls.
         */
        VICTORY("home", false);

        private final String picture;
        private final boolean clawFirst;

        Kind(String picture, boolean clawFirst) {
            this.picture = picture;
            this.clawFirst = clawFirst;
        }

        /**
         * @return {@code true} if claw scratches in the player's color come before the moment
         */
        boolean clawFirst() {
            return clawFirst;
        }

        /**
         * @return how long the moment stays in all, with the claw scratches before it, in milliseconds
         */
        int millis() {
            if (this == CHAOS) {
                return CHAOS_CLAW_MILLIS + CHAOS_BURST_MILLIS;
            }
            return clawFirst ? CLAW_MILLIS + MILLIS : MILLIS;
        }

        /**
         * @return {@code true} for the grey moments (EATEN!, OUT!), {@code false} for the ones in the player's color
         */
        boolean isGrey() {
            return picture == null;
        }
    }

    /**
     * One moment on the screen.
     *
     * @param kind       which moment
     * @param title      the big comic words
     * @param line       the sentence under them
     * @param color      the color of the player the moment belongs to
     * @param startNanos when it began
     */
    record Moment(Kind kind, String title, String line, Color color, long startNanos) {

        /**
         * @param nowNanos the time now
         * @return how far the moment is, with the claw scratches before it, from 0 (just began) to 1 (over)
         */
        double progress(long nowNanos) {
            return Math.max(0, Math.min(1, (nowNanos - startNanos) / 1e6 / kind.millis()));
        }

        /**
         * @param nowNanos the time now
         * @return how many milliseconds ago the moment began
         */
        double elapsedMillis(long nowNanos) {
            return (nowNanos - startNanos) / 1e6;
        }
    }

    /** The four colors the pictures of the moments were painted in, by their place on the color wheel. */
    private static final String[] PICTURE_COLORS = {"red", "yellow", "green", "blue"};
    private static final float[] PICTURE_HUES = {0.96f, 0.11f, 0.37f, 0.59f};

    /**
     * Only static helpers; no objects of this class are created.
     */
    private Moments() {
    }

    /**
     * @param kind  a moment in the player's color
     * @param color the player's color
     * @return the path of the picture that was painted in the color nearest to the player's (the blue one for a
     *         player without a color of its own, such as white or black); {@link #pictureFor} gives it the player's
     *         exact color
     */
    static String picture(Kind kind, Color color) {
        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        int best = 3;
        if (hsb[1] > 0.2f) {
            float nearest = 2;
            for (int i = 0; i < PICTURE_HUES.length; i++) {
                float distance = Math.abs(hsb[0] - PICTURE_HUES[i]);
                distance = Math.min(distance, 1 - distance);
                if (distance < nearest) {
                    nearest = distance;
                    best = i;
                }
            }
        }
        return "images/moments/" + kind.picture + "_" + PICTURE_COLORS[best] + ".png";
    }

    /** The place of the blue picture in {@link #PICTURE_COLORS}; the pictures in other colors are made from it. */
    private static final int BLUE = 3;
    /** The pictures already painted in a player's color, by moment and color. */
    private static final java.util.Map<String, BufferedImage> RECOLORED = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The picture of a moment in exactly the player's color, whatever color the player chose. A player with one of
     * the four colors the pictures were painted in gets that picture. For every other color the blue picture is
     * taken and each of its blue parts is given the player's color; the other parts (the gold crown, the white dice,
     * the stars, the mouth) stay as they are. For a player without a color of its own the colored parts become white
     * (a white player), grey or silver (a grey or black player).
     *
     * @param kind  a moment in the player's color
     * @param color the player's color
     * @return the picture, or {@code null} if it cannot be read
     */
    static BufferedImage pictureFor(Kind kind, Color color) {
        float[] wanted = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        String path = picture(kind, color);
        int index = java.util.Arrays.asList(PICTURE_COLORS).indexOf(path.substring(path.lastIndexOf('_') + 1,
                path.length() - 4));
        float away = Math.abs(wanted[0] - PICTURE_HUES[index]);
        if (wanted[1] > 0.45f && wanted[2] > 0.6f && Math.min(away, 1 - away) < 0.02f) {
            // One of the four colors the pictures were painted in.
            return Assets.Images.get(path);
        }
        String bluePath = "images/moments/" + kind.picture + "_" + PICTURE_COLORS[BLUE] + ".png";
        BufferedImage blue = Assets.Images.get(bluePath);
        if (blue == null) {
            return null;
        }
        return RECOLORED.computeIfAbsent(bluePath + ":" + (color.getRGB() & 0xFFFFFF),
                key -> recolored(blue, PICTURE_HUES[BLUE], wanted));
    }

    /**
     * @param base    a picture painted in one color
     * @param baseHue the place of that color on the color wheel
     * @param wanted  the color to give it, as hue, saturation and brightness
     * @return the picture with every part in the painted color turned to the wanted color
     */
    private static BufferedImage recolored(BufferedImage base, float baseHue, float[] wanted) {
        BufferedImage picture = new BufferedImage(base.getWidth(), base.getHeight(), BufferedImage.TYPE_INT_ARGB);
        float[] hsb = new float[3];
        boolean plain = wanted[1] <= 0.25f || wanted[2] < 0.25f;
        for (int y = 0; y < base.getHeight(); y++) {
            for (int x = 0; x < base.getWidth(); x++) {
                int argb = base.getRGB(x, y);
                if (argb >>> 24 == 0) {
                    continue;
                }
                Color.RGBtoHSB(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, hsb);
                float distance = Math.abs(hsb[0] - baseHue);
                distance = Math.min(distance, 1 - distance);
                if (hsb[1] > 0.12f && distance < 0.14f) {
                    // A part in the painted color: the same shade of the wanted color.
                    float shift = hsb[0] - baseHue;
                    shift = shift > 0.5f ? shift - 1 : shift < -0.5f ? shift + 1 : shift;
                    float hue = wanted[0] + shift;
                    hue -= (float) Math.floor(hue);
                    // A color without a hue: white stays bright, black becomes silver so that it shows on the dark disc.
                    float saturation = plain ? hsb[1] * 0.1f : Math.min(1, hsb[1] * (0.5f + 0.5f * wanted[1]));
                    float brightness = plain ? hsb[2] * (0.5f + 0.5f * wanted[2])
                            : hsb[2] * (0.55f + 0.45f * Math.max(wanted[2], 0.45f));
                    argb = argb & 0xFF000000 | Color.HSBtoRGB(hue, saturation, Math.min(1, brightness)) & 0xFFFFFF;
                }
                picture.setRGB(x, y, argb);
            }
        }
        return picture;
    }

    /**
     * @param t a share from 0 to 1
     * @return the share eased out: fast at first, slow at the end
     */
    private static double easeOut(double t) {
        double clamped = Math.max(0, Math.min(1, t));
        return 1 - Math.pow(1 - clamped, 3);
    }

    /**
     * Draws a moment over a screen of the given size.
     *
     * @param g2       graphics of the screen
     * @param moment   the moment
     * @param nowNanos the time now
     * @param w        width of the screen
     * @param h        height of the screen
     */
    static void paint(Graphics2D g2, Moment moment, long nowNanos, int w, int h) {
        if (moment.kind() == Kind.CHAOS) {
            paintChaos(g2, moment, moment.elapsedMillis(nowNanos), w, h);
            return;
        }
        double elapsed = moment.elapsedMillis(nowNanos);
        double claw = moment.kind().clawFirst() ? CLAW_MILLIS : 0;
        double t = Math.max(0, Math.min(1, (elapsed - claw) / MILLIS));
        // It fades in quickly and fades out at the end.
        float strength = (float) (Math.min(1, t / 0.1) * Math.min(1, (1 - t) / 0.14));
        // The claw scratches stay under the moment until it has faded in.
        boolean scratches = claw > 0 && elapsed >= 0 && elapsed < claw + MILLIS * 0.1;
        if (strength <= 0 && !scratches) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        if (scratches) {
            paintClaw(g, moment.color(), elapsed, w, h);
        }
        if (strength <= 0) {
            g.dispose();
            return;
        }
        g.setComposite(AlphaComposite.SrcOver.derive(strength));
        if (moment.kind().isGrey()) {
            paintGrey(g, moment, t, w, h);
        } else if (moment.kind() == Kind.VICTORY) {
            paintVictory(g, moment, t, w, h);
        } else {
            paintColored(g, moment, t, w, h);
        }
        g.dispose();
    }

    /**
     * Where the three claw scratches run, on a screen 1600 wide and 900 high: from where each starts, the point it
     * bends toward, and where it ends.
     */
    private static final double[][] CLAWS = {
            {330, 130, 800, 330, 1180, 760},
            {470, 90, 940, 300, 1330, 700},
            {200, 200, 650, 380, 1030, 820}};
    /** How wide a claw scratch is at its widest and how wide the dark cut in it is, on a screen 1600 wide. */
    private static final double CLAW_WIDE = 70;
    private static final double CUT_WIDE = 22;

    /**
     * The claw scratches of a panther that reached home: the screen goes a little dark with a light wash of the
     * player's color, and three scratches tear across it one after the other, each glowing in the player's color
     * with a dark cut down its middle.
     *
     * @param g       graphics of the screen
     * @param color   the player's color
     * @param elapsed how many milliseconds ago the moment began
     * @param w       width of the screen
     * @param h       height of the screen
     */
    private static void paintClaw(Graphics2D g, Color color, double elapsed, int w, int h) {
        Graphics2D claw = (Graphics2D) g.create();
        claw.setComposite(AlphaComposite.SrcOver.derive((float) Math.min(1, elapsed / 80)));
        claw.setColor(new Color(0, 0, 0, 115));
        claw.fillRect(0, 0, w, h);
        claw.setColor(Theme.alpha(color, 0.18));
        claw.fillRect(0, 0, w, h);
        double sx = w / 1600.0;
        double sy = h / 900.0;
        Color light = Theme.mix(color, Color.WHITE, 0.25);
        for (int i = 0; i < CLAWS.length; i++) {
            // Each scratch tears across in 150 milliseconds, 50 after the one before.
            double drawn = easeOut((elapsed - i * 50) / 150);
            if (drawn <= 0) {
                continue;
            }
            double[] c = CLAWS[i];
            double[] curve = {c[0] * sx, c[1] * sy, c[2] * sx, c[3] * sy, c[4] * sx, c[5] * sy};
            java.awt.Shape scratch = scratch(curve, CLAW_WIDE * sx, drawn);
            // The glow: the scratch drawn wider and fainter around itself.
            for (int ring = 3; ring >= 1; ring--) {
                claw.setColor(Theme.alpha(light, 0.1 + 0.06 * (3 - ring)));
                claw.setStroke(new BasicStroke((float) (ring * 9 * sx), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                claw.draw(scratch);
            }
            claw.setColor(color);
            claw.fill(scratch);
            claw.setColor(new Color(12, 10, 34, 215));
            claw.fill(scratch(curve, CUT_WIDE * sx, drawn));
        }
        claw.dispose();
    }

    /**
     * @param curve where the scratch starts, the point it bends toward and where it ends
     * @param wide  how wide it is at its widest
     * @param drawn how much of it is drawn, from 0 to 1
     * @return the outline of a claw scratch: thin at both ends, widest in the middle, a little uneven
     */
    private static java.awt.Shape scratch(double[] curve, double wide, double drawn) {
        int steps = 40;
        double[][] left = new double[steps + 1][];
        double[][] right = new double[steps + 1][];
        for (int i = 0; i <= steps; i++) {
            double t = drawn * i / steps;
            double[] p = onCurve(curve, t);
            double[] before = onCurve(curve, Math.max(0, t - 0.01));
            double[] after = onCurve(curve, Math.min(1, t + 0.01));
            double dx = after[0] - before[0];
            double dy = after[1] - before[1];
            double length = Math.max(1e-9, Math.hypot(dx, dy));
            double half = wide * Math.pow(Math.sin(Math.PI * t), 0.7) * (1 + 0.12 * Math.sin(t * 37)) / 2;
            left[i] = new double[]{p[0] - dy / length * half, p[1] + dx / length * half};
            right[i] = new double[]{p[0] + dy / length * half, p[1] - dx / length * half};
        }
        Path2D path = new Path2D.Double();
        path.moveTo(left[0][0], left[0][1]);
        for (int i = 1; i <= steps; i++) {
            path.lineTo(left[i][0], left[i][1]);
        }
        for (int i = steps; i >= 0; i--) {
            path.lineTo(right[i][0], right[i][1]);
        }
        path.closePath();
        return path;
    }

    /**
     * @param curve where the curve starts, the point it bends toward and where it ends
     * @param t     how far along it, from 0 to 1
     * @return the point that far along the curve
     */
    private static double[] onCurve(double[] curve, double t) {
        double a = (1 - t) * (1 - t);
        double b = 2 * (1 - t) * t;
        double c = t * t;
        return new double[]{a * curve[0] + b * curve[2] + c * curve[4], a * curve[1] + b * curve[3] + c * curve[5]};
    }

    /**
     * The moments in the player's color: dark screen, stripe of light, picture, title and sentence.
     */
    private static void paintColored(Graphics2D g, Moment moment, double t, int w, int h) {
        Color color = moment.color();
        g.setColor(Theme.mix(color, Color.BLACK, 0.26));
        g.fillRect(0, 0, w, h);
        // A stripe of light across the screen, a little aslant.
        Path2D stripe = new Path2D.Double();
        stripe.moveTo(0, h * 0.48);
        stripe.lineTo(w, h * 0.30);
        stripe.lineTo(w, h * 0.58);
        stripe.lineTo(0, h * 0.76);
        stripe.closePath();
        g.setColor(Theme.mix(color, Color.BLACK, 0.5));
        g.fill(stripe);
        g.setColor(Theme.alpha(Color.WHITE, 0.18));
        g.setStroke(new BasicStroke(3f));
        g.draw(new java.awt.geom.Line2D.Double(0, h * 0.48, w, h * 0.30));

        // The picture slides in from the side where reading starts.
        double size = Math.min(h * 0.5, w * 0.3);
        boolean leftToRight = !Assets.Texts.language().isRightToLeft();
        double restX = leftToRight ? w * 0.2 : w * 0.8;
        double fromX = leftToRight ? -size : w + size;
        double x = fromX + (restX - fromX) * easeOut(t / 0.3);
        BufferedImage picture = pictureFor(moment.kind(), color);
        if (picture != null) {
            g.drawImage(picture, (int) (x - size / 2), (int) (h / 2.0 - size / 2), (int) size, (int) size, null);
        }

        // The title drops next to the picture, the sentence stands under it.
        String title = moment.title();
        Font font = Theme.Fonts.comicFont((float) (h * 0.11), title);
        double room = w * 0.56;
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(title) > room) {
            font = font.deriveFont((float) (font.getSize2D() * room / fm.stringWidth(title)));
            g.setFont(font);
            fm = g.getFontMetrics();
        }
        double titleX = leftToRight ? restX + size / 2 + w * 0.03 : restX - size / 2 - w * 0.03 - fm.stringWidth(title);
        double drop = easeOut((t - 0.14) / 0.26);
        double titleY = -fm.getHeight() + (h * 0.5 + fm.getHeight()) * drop;
        g.setColor(Theme.mix(color, Color.BLACK, 0.15));
        g.drawString(title, (float) (titleX + 4), (float) (titleY + 5));
        g.setColor(Theme.mix(color, Color.WHITE, 0.45));
        g.drawString(title, (float) titleX, (float) titleY);
        if (t > 0.36) {
            String line = moment.line();
            g.setFont(Theme.Fonts.baseFont((float) Math.max(15, h * 0.03), true));
            FontMetrics lm = g.getFontMetrics();
            double lineX = leftToRight ? titleX : titleX + fm.stringWidth(title) - lm.stringWidth(line);
            g.setColor(Color.WHITE);
            g.drawString(line, (float) lineX, (float) (titleY + lm.getHeight() + 8));
        }
    }

    /** The colors of the confetti of the Victory moment. */
    private static final Color[] CONFETTI = {new Color(0xEC4899), new Color(0x38BDF8), new Color(0x22C55E),
            new Color(0xFFFFFF), new Color(0xA855F7), new Color(0xEF4444)};

    /**
     * The Victory moment: a gold screen with rays of light from behind the winner, the winner's crowned panther in
     * the player's color with the cup at its foot, the comic word and the sentence in ink, and confetti falls over
     * all of it.
     */
    private static void paintVictory(Graphics2D g, Moment moment, double t, int w, int h) {
        boolean leftToRight = !Assets.Texts.language().isRightToLeft();
        double size = Math.min(h * 0.56, w * 0.32);
        double restX = leftToRight ? w * 0.22 : w * 0.78;
        double middle = h / 2.0;
        // The gold screen, lightest behind the panther.
        g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(restX, middle),
                (float) Math.max(w, h), new float[]{0f, 0.45f, 1f},
                new Color[]{new Color(0xFFE680), new Color(0xF5B301), new Color(0xB86A00)}));
        g.fillRect(0, 0, w, h);
        // Rays of light turn slowly behind the panther.
        g.setColor(Theme.alpha(Color.WHITE, 0.16));
        double reach = Math.hypot(w, h);
        for (int ray = 0; ray < 12; ray++) {
            double angle = ray * Math.PI / 6 + t * 0.5;
            Path2D beam = new Path2D.Double();
            beam.moveTo(restX, middle);
            beam.lineTo(restX + Math.cos(angle) * reach, middle + Math.sin(angle) * reach);
            beam.lineTo(restX + Math.cos(angle + 0.2) * reach, middle + Math.sin(angle + 0.2) * reach);
            beam.closePath();
            g.fill(beam);
        }
        // The panther pops in; the cup comes after it at its foot, on the side of the words.
        double pop = easeOut(t / 0.26);
        double shown = size * (0.6 + 0.4 * pop);
        BufferedImage picture = pictureFor(moment.kind(), moment.color());
        if (picture != null) {
            g.setColor(Theme.Brand.INK);
            g.fill(new java.awt.geom.Ellipse2D.Double(restX - shown / 2 - 5, middle - shown / 2 - 1, shown + 10,
                    shown + 10));
            g.drawImage(picture, (int) (restX - shown / 2), (int) (middle - shown / 2), (int) shown, (int) shown,
                    null);
        }
        BufferedImage cup = Assets.Images.get("images/icons/icon_win.png");
        double rise = easeOut((t - 0.16) / 0.22);
        if (cup != null && rise > 0) {
            double cupSize = size * 0.46 * rise;
            double cupX = restX + (leftToRight ? 1 : -1) * size * 0.36;
            g.drawImage(cup, (int) (cupX - cupSize / 2), (int) (middle + size * 0.5 - cupSize * 0.86),
                    (int) cupSize, (int) (cupSize * cup.getHeight() / cup.getWidth()), null);
        }
        // The word drops beside the panther, the sentence stands under it.
        String title = moment.title();
        Font font = Theme.Fonts.comicFont((float) (h * 0.13), title);
        double room = w * 0.5;
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(title) > room) {
            font = font.deriveFont((float) (font.getSize2D() * room / fm.stringWidth(title)));
            g.setFont(font);
            fm = g.getFontMetrics();
        }
        double gap = size / 2 + w * 0.06;
        double titleX = leftToRight ? restX + gap : restX - gap - fm.stringWidth(title);
        double drop = easeOut((t - 0.14) / 0.26);
        double titleY = -fm.getHeight() + (h * 0.5 + fm.getHeight()) * drop;
        g.setColor(Theme.Brand.INK);
        g.drawString(title, (float) (titleX + 4), (float) (titleY + 5));
        g.setColor(Color.WHITE);
        g.drawString(title, (float) titleX, (float) titleY);
        if (t > 0.36) {
            String line = moment.line();
            Font lineFont = Theme.Fonts.baseFont((float) Math.max(15, h * 0.034), true);
            FontMetrics lm = g.getFontMetrics(lineFont);
            if (lm.stringWidth(line) > room) {
                lineFont = lineFont.deriveFont((float) Math.max(10, lineFont.getSize2D() * room / lm.stringWidth(line)));
                lm = g.getFontMetrics(lineFont);
            }
            g.setFont(lineFont);
            double lineX = leftToRight ? titleX : titleX + fm.stringWidth(title) - lm.stringWidth(line);
            g.setColor(Theme.Brand.INK);
            g.drawString(line, (float) lineX, (float) (titleY + lm.getHeight() + 8));
        }
        // Confetti falls, each piece on its own way, turning as it goes.
        java.util.Random places = new java.util.Random(7);
        double piece = Math.max(6, h * 0.022);
        for (int i = 0; i < 46; i++) {
            double x = places.nextDouble() * w + Math.sin(t * 9 + i) * piece;
            double y = ((places.nextDouble() + t * (0.7 + places.nextDouble() * 0.8)) % 1.0) * (h + piece * 2) - piece;
            Graphics2D turned = (Graphics2D) g.create();
            turned.translate(x, y);
            turned.rotate(i + t * (6 + i % 5));
            turned.setColor(CONFETTI[i % CONFETTI.length]);
            turned.fill(new java.awt.geom.Rectangle2D.Double(-piece / 2, -piece / 4, piece, piece / 2));
            turned.setColor(Theme.Brand.INK);
            turned.setStroke(new BasicStroke(1.2f));
            turned.draw(new java.awt.geom.Rectangle2D.Double(-piece / 2, -piece / 4, piece, piece / 2));
            turned.dispose();
        }
    }

    /**
     * The grey moments: dark grey screen, the round panther turned grey with one crack, the comic word and the
     * sentence.
     */
    private static void paintGrey(Graphics2D g, Moment moment, double t, int w, int h) {
        // A dark grey screen, darkest at the edges.
        g.setColor(new Color(26, 26, 32, 226));
        g.fillRect(0, 0, w, h);
        g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(w / 2.0, h * 0.45),
                (float) Math.max(w, h) * 0.7f, new float[]{0.3f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, 150)}));
        g.fillRect(0, 0, w, h);
        double size = Math.min(h * 0.34, w * 0.26);
        double cx = w / 2.0;
        double cy = h * 0.38;
        // A small shake while the cracks open.
        Random shake = new Random((long) (t * 40));
        double jolt = t > 0.18 && t < 0.42 ? 5 : 0;
        if (Theme.Motion.shake()) {
            cx += (shake.nextDouble() - 0.5) * jolt;
            cy += (shake.nextDouble() - 0.5) * jolt;
        }
        Theme.Panther.paintAvatar(g, cx, cy, size, new Color(0x9A9AA2), 0);
        // One clear crack runs through the panther from top to bottom, opening a little further every moment.
        double open = easeOut((t - 0.16) / 0.3);
        if (open > 0) {
            Random lines = new Random(7);
            Path2D path = new Path2D.Double();
            double top = cy - size * 0.5;
            double x = cx + size * 0.06;
            path.moveTo(x, top);
            int parts = 7;
            for (int part = 1; part <= parts; part++) {
                double y = top + size * open * part / parts;
                x = cx + (part % 2 == 0 ? 1 : -1) * size * (0.05 + lines.nextDouble() * 0.06);
                path.lineTo(x, y);
            }
            g.setStroke(new BasicStroke((float) Math.max(5, size * 0.04), BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND));
            g.setColor(new Color(14, 14, 18));
            g.draw(path);
            g.setStroke(new BasicStroke((float) Math.max(2.5, size * 0.016), BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND));
            g.setColor(new Color(245, 245, 250));
            g.draw(path);
        }
        // The comic word lands under the panther, a little aslant, with a dark shadow.
        String title = moment.title();
        Font font = Theme.Fonts.comicFont((float) (h * 0.15), title);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(title) > w * 0.8) {
            g.setFont(font.deriveFont((float) (font.getSize2D() * w * 0.8 / fm.stringWidth(title))));
            fm = g.getFontMetrics();
        }
        double land = easeOut((t - 0.1) / 0.22);
        double scale = 1.6 - 0.6 * land;
        Graphics2D word = (Graphics2D) g.create();
        word.translate(w / 2.0, h * 0.68);
        word.rotate(Math.toRadians(-4));
        word.scale(scale, scale);
        float titleX = -fm.stringWidth(title) / 2f;
        word.setColor(new Color(20, 12, 40));
        word.drawString(title, titleX + 5, 6);
        word.setColor(new Color(0xFF3D6E));
        word.drawString(title, titleX, 0);
        word.dispose();
        // The sentence on a white tag with a dark frame.
        if (t > 0.3) {
            String line = moment.line();
            g.setFont(Theme.Fonts.baseFont((float) Math.max(15, h * 0.028), true));
            FontMetrics lm = g.getFontMetrics();
            double tagWidth = lm.stringWidth(line) + 36;
            RoundRectangle2D tag = new RoundRectangle2D.Double(w / 2.0 - tagWidth / 2, h * 0.76, tagWidth,
                    lm.getHeight() + 16, 16, 16);
            g.setColor(Color.WHITE);
            g.fill(tag);
            g.setColor(Theme.Brand.INK);
            g.setStroke(new BasicStroke(2.6f));
            g.draw(tag);
            g.drawString(line, (float) (w / 2.0 - lm.stringWidth(line) / 2.0),
                    (float) (h * 0.76 + 8 + lm.getAscent()));
        }
    }

    // ------------------------------------------------------------------ the chaos event

    /** The three scratches of a chaos event on a screen 1512 wide and 864 high: left, top, width and height. */
    private static final double[][] CHAOS_SCRATCHES = {{330, 250, 860, 30}, {310, 400, 900, 38}, {350, 550, 840, 30}};
    /** The 28 points of the burst, in hundredths of its width and height. */
    private static final double[][] BURST = {{50, 0}, {58, 17}, {72, 4}, {73, 22}, {92, 14}, {85, 31}, {100, 36},
            {87, 48}, {100, 62}, {84, 65}, {90, 84}, {73, 77}, {70, 97}, {58, 82}, {48, 100}, {41, 82}, {26, 95},
            {27, 76}, {8, 83}, {16, 65}, {0, 60}, {13, 48}, {0, 34}, {16, 31}, {9, 13}, {28, 21}, {30, 3}, {42, 17}};
    private static final Color CHAOS_PINK = new Color(0xF472B6);
    private static final Color CHAOS_BLUE = new Color(0x60A5FA);
    private static final Color CHAOS_INK = new Color(0x1B1838);
    /** The chaos panther, painted once. */
    private static BufferedImage chaosPanther;

    /**
     * The chaos event: the screen goes dark, three claw scratches in pink and blue tear across it, then the burst
     * pops up with the chaos panther at its corner, CHAOS! across it and what happens on the tag under it.
     *
     * @param g2      graphics of the screen
     * @param moment  the moment; its line says what happens
     * @param elapsed how many milliseconds ago it began
     * @param w       width of the screen
     * @param h       height of the screen
     */
    private static void paintChaos(Graphics2D g2, Moment moment, double elapsed, int w, int h) {
        double total = CHAOS_CLAW_MILLIS + CHAOS_BURST_MILLIS;
        if (elapsed < 0 || elapsed >= total) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        // The whole event fades in quickly and fades out at its end.
        float all = (float) (Math.min(1, elapsed / 120) * Math.min(1, (total - elapsed) / 260));
        g.setComposite(AlphaComposite.SrcOver.derive(all));
        g.setColor(new Color(14, 13, 22, 214));
        g.fillRect(0, 0, w, h);
        // Everything is laid out on a screen of 1512 by 864 and kept in the middle of the real one.
        double scale = Math.min(w / 1512.0, h / 864.0);
        g.translate((w - 1512 * scale) / 2, (h - 864 * scale) / 2);
        g.scale(scale, scale);
        double burst = elapsed - CHAOS_CLAW_MILLIS;
        // The scratches leave as the burst comes.
        float scratchesSeen = (float) Math.max(0, Math.min(1, 1 - burst / 180));
        if (scratchesSeen > 0) {
            for (int i = 0; i < CHAOS_SCRATCHES.length; i++) {
                // Each scratch tears across in 200 milliseconds, 110 after the one before.
                double drawn = easeOut((elapsed - i * 110) / 200);
                if (drawn > 0) {
                    paintChaosScratch(g, CHAOS_SCRATCHES[i], drawn, all * scratchesSeen);
                }
            }
        }
        if (burst > 0) {
            paintChaosBurst(g, moment, burst, all);
        }
        g.dispose();
    }

    /**
     * One scratch of the chaos event: a long thin streak leaning up to the right, pink at its ends and blue in its
     * middle, with a blue and pink glow around it.
     */
    private static void paintChaosScratch(Graphics2D g, double[] place, double drawn, float seen) {
        Graphics2D s = (Graphics2D) g.create();
        double cx = place[0] + place[2] / 2;
        double cy = place[1] + place[3] / 2;
        s.rotate(Math.toRadians(-20), cx, cy);
        double length = place[2] * drawn;
        double thick = place[3];
        float[] stops = {0f, 0.14f, 0.5f, 0.86f, 1f};
        // The glow: the streak drawn wider and fainter around itself, blue near it and pink further out.
        for (int ring = 6; ring >= 1; ring--) {
            double grow = ring * 9;
            Color glow = ring > 3 ? CHAOS_PINK : CHAOS_BLUE;
            s.setComposite(AlphaComposite.SrcOver.derive(seen * (ring > 3 ? 0.07f : 0.13f)));
            s.setColor(glow);
            s.fill(new java.awt.geom.Ellipse2D.Double(place[0] - grow, place[1] - grow, length + 2 * grow,
                    thick + 2 * grow));
        }
        s.setComposite(AlphaComposite.SrcOver.derive(seen));
        Color clearPink = new Color(CHAOS_PINK.getRed(), CHAOS_PINK.getGreen(), CHAOS_PINK.getBlue(), 0);
        s.setPaint(new java.awt.LinearGradientPaint((float) place[0], 0, (float) (place[0] + Math.max(1, length)), 0,
                stops, new Color[]{clearPink, CHAOS_PINK, CHAOS_BLUE, CHAOS_PINK, clearPink}));
        s.fill(new java.awt.geom.Ellipse2D.Double(place[0], place[1], length, thick));
        s.dispose();
    }

    /**
     * @param x left edge
     * @param y top edge
     * @param w width
     * @param h height
     * @return the outline of the burst in that box
     */
    private static Path2D burstShape(double x, double y, double w, double h) {
        Path2D shape = new Path2D.Double();
        for (int i = 0; i < BURST.length; i++) {
            double px = x + w * BURST[i][0] / 100;
            double py = y + h * BURST[i][1] / 100;
            if (i == 0) {
                shape.moveTo(px, py);
            } else {
                shape.lineTo(px, py);
            }
        }
        shape.closePath();
        return shape;
    }

    /**
     * The burst of the chaos event: a white burst with a purple one inside, the chaos panther at its top corner,
     * CHAOS! across it, and what happens on a white tag at its bottom.
     */
    private static void paintChaosBurst(Graphics2D g, Moment moment, double burst, float seen) {
        Graphics2D b = (Graphics2D) g.create();
        // It pops up: a little too big for a moment, then its size.
        double pop = easeOut(burst / 220);
        double size = 0.55 + 0.45 * pop + 0.06 * Math.sin(Math.PI * Math.min(1, burst / 320));
        double cx = 486 + 310;
        double cy = 190 + 250;
        b.translate(cx, cy);
        b.scale(size, size);
        b.translate(-cx, -cy);
        b.setComposite(AlphaComposite.SrcOver.derive(seen * (float) Math.min(1, burst / 120)));
        b.setColor(Color.WHITE);
        b.fill(burstShape(486, 190, 620, 500));
        b.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(796, 440), 300f,
                new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(0xF5D0FE), new Color(0xA855F7), new Color(0x6D28D9)}));
        b.fill(burstShape(496, 199, 600, 482));

        // CHAOS! in white comic letters with an ink outline and a hard ink shadow, leaning.
        String title = moment.title();
        Font font = Theme.Fonts.comicFont(128f, title).deriveFont(Font.ITALIC);
        b.setFont(font);
        FontMetrics fm = b.getFontMetrics();
        if (fm.stringWidth(title) > 520) {
            font = font.deriveFont((float) (font.getSize2D() * 520.0 / fm.stringWidth(title)));
            b.setFont(font);
            fm = b.getFontMetrics();
        }
        Graphics2D word = (Graphics2D) b.create();
        word.translate(796, 444);
        word.rotate(Math.toRadians(-6));
        float x = -fm.stringWidth(title) / 2f;
        float y = (fm.getAscent() - fm.getDescent()) / 2f;
        // Laid out as a line of text, so the letters of Hebrew and Arabic stand in their order and join.
        java.awt.Shape letters = new java.awt.font.TextLayout(title, font, word.getFontRenderContext())
                .getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x, y));
        word.setColor(CHAOS_INK);
        word.translate(6, 7);
        word.fill(letters);
        word.translate(-6, -7);
        word.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        word.draw(letters);
        word.setColor(Color.WHITE);
        word.fill(letters);
        word.dispose();

        // The chaos panther in its round frame at the top corner of the burst, with a white ring and a purple glow.
        double px = 400;
        double py = 176;
        double ps = 220;
        for (int ring = 5; ring >= 1; ring--) {
            b.setColor(new Color(168, 85, 247, 22));
            b.fill(new java.awt.geom.Ellipse2D.Double(px - 5 - ring * 5, py - 5 - ring * 5, ps + 10 + ring * 10,
                    ps + 10 + ring * 10));
        }
        b.setColor(Color.WHITE);
        b.fill(new java.awt.geom.Ellipse2D.Double(px - 5, py - 5, ps + 10, ps + 10));
        BufferedImage panther = chaosPanther();
        if (panther != null) {
            b.drawImage(panther, (int) px, (int) py, (int) ps, (int) ps, null);
        } else {
            Theme.Panther.paintAvatar(b, px + ps / 2, py + ps / 2, ps, new Color(0xA855F7), 0);
        }

        // What happens: on a white tag with an ink frame and a hard ink shadow, leaning a little.
        if (burst > 200) {
            String line = moment.line().toUpperCase(java.util.Locale.ROOT);
            Font small = Theme.Fonts.comicFont(34f, line).deriveFont(Font.ITALIC);
            b.setFont(small);
            FontMetrics lm = b.getFontMetrics();
            if (lm.stringWidth(line) > 760) {
                small = small.deriveFont((float) (small.getSize2D() * 760.0 / lm.stringWidth(line)));
                b.setFont(small);
                lm = b.getFontMetrics();
            }
            double tagW = lm.stringWidth(line) + 52;
            double tagH = lm.getAscent() + lm.getDescent() + 8;
            Graphics2D tag = (Graphics2D) b.create();
            tag.translate(796, 612 + tagH / 2);
            tag.rotate(Math.toRadians(-3));
            java.awt.geom.Rectangle2D box = new java.awt.geom.Rectangle2D.Double(-tagW / 2, -tagH / 2, tagW, tagH);
            tag.setColor(CHAOS_INK);
            tag.translate(5, 5);
            tag.fill(box);
            tag.translate(-5, -5);
            tag.setColor(Color.WHITE);
            tag.fill(box);
            tag.setColor(CHAOS_INK);
            tag.setStroke(new BasicStroke(4f));
            tag.draw(box);
            tag.drawString(line, (float) (-lm.stringWidth(line) / 2.0),
                    (float) (-tagH / 2 + 4 + lm.getAscent() + 1));
            tag.dispose();
        }
        b.dispose();
    }

    /**
     * The chaos panther: our round panther head in blue, pink and purple. The picture of the blue panther gives the
     * light and the dark; the colors run from blue at the top through pink to purple at the bottom.
     *
     * @return the picture, or {@code null} if the panther picture cannot be read
     */
    static synchronized BufferedImage chaosPanther() {
        if (chaosPanther != null) {
            return chaosPanther;
        }
        BufferedImage base = Assets.Images.get("images/panthers/avatar_blue.png");
        if (base == null) {
            return null;
        }
        int size = Math.min(440, Math.min(base.getWidth(), base.getHeight()));
        BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sg = scaled.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        sg.drawImage(base, 0, 0, size, size, null);
        sg.dispose();
        BufferedImage picture = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        int[][] stops = {{0x38, 0xBD, 0xF8}, {0xF4, 0x72, 0xB6}, {0xA8, 0x55, 0xF7}};
        // The colors run at 160 degrees: almost straight down, a little toward the right.
        double dx = Math.sin(Math.toRadians(160));
        double dy = -Math.cos(Math.toRadians(160));
        double run = size * (Math.abs(dx) + Math.abs(dy));
        double middle = size / 2.0;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                // Only the round middle of the picture is kept.
                double away = Math.hypot(x + 0.5 - middle, y + 0.5 - middle);
                double edge = Math.max(0, Math.min(1, middle - away));
                int argb = scaled.getRGB(x, y);
                int alpha = (int) ((argb >>> 24) * edge);
                if (alpha == 0) {
                    continue;
                }
                // The light of the grey picture, a little brighter and stronger.
                double grey = (0.3 * (argb >> 16 & 0xFF) + 0.59 * (argb >> 8 & 0xFF) + 0.11 * (argb & 0xFF)) / 255;
                grey = Math.max(0, Math.min(1, (grey * 1.25 - 0.5) * 1.1 + 0.5));
                double t = ((x - middle) * dx + (y - middle) * dy) / run + 0.5;
                t = Math.max(0, Math.min(1, (t - 0.08) / 0.84));
                int from = t < 0.5 ? 0 : 1;
                double part = t < 0.5 ? t / 0.5 : (t - 0.5) / 0.5;
                double[] c = new double[3];
                for (int k = 0; k < 3; k++) {
                    c[k] = (stops[from][k] + (stops[from + 1][k] - stops[from][k]) * part) / 255;
                }
                // The color keeps its hue and gets the light of the picture.
                double shift = grey - (0.3 * c[0] + 0.59 * c[1] + 0.11 * c[2]);
                double low = 1;
                double high = 0;
                for (int k = 0; k < 3; k++) {
                    c[k] += shift;
                    low = Math.min(low, c[k]);
                    high = Math.max(high, c[k]);
                }
                for (int k = 0; k < 3; k++) {
                    if (low < 0) {
                        c[k] = grey + (c[k] - grey) * grey / (grey - low);
                    }
                    if (high > 1) {
                        c[k] = grey + (c[k] - grey) * (1 - grey) / (high - grey);
                    }
                    c[k] = Math.max(0, Math.min(1, c[k]));
                }
                picture.setRGB(x, y, alpha << 24 | (int) Math.round(c[0] * 255) << 16
                        | (int) Math.round(c[1] * 255) << 8 | (int) Math.round(c[2] * 255));
            }
        }
        chaosPanther = picture;
        return picture;
    }
}
