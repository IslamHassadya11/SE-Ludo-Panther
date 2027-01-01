package view;

import model.PlayerAccounts;
import model.Shop;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The pictures of the things of the Panther Shop and of a profile. A panther is the panther of the board in its
 * finish; dice are a 3D die in its material; a board is the picture of its world in a frame; an emote is its word on
 * its cloud. The picture of a profile is one of the five panther pictures in the player's color, or the thing of the
 * shop the player made the look of the profile.
 */
final class ShopArt {

    /**
     * The colors of a die: its top, its left side, its right side and its dots.
     *
     * @param top   the top face
     * @param left  the left face
     * @param right the right face
     * @param dots  the dots
     */
    record Die(Color top, Color left, Color right, Color dots) {

        private Die(int top, int left, int right, int dots) {
            this(new Color(top), new Color(left), new Color(right), new Color(dots));
        }
    }

    /** The material of each set of dice of the shop, by its short name. */
    private static final Map<String, Die> DICE = Map.ofEntries(
            Map.entry("dice-gold", new Die(0xFFE27A, 0xE3A91E, 0xC98B10, 0x5B3A06)),
            Map.entry("dice-ruby", new Die(0xFF8A96, 0xD9243F, 0xB01430, 0xFFF1F2)),
            Map.entry("dice-emerald", new Die(0x8CF0B8, 0x1FA868, 0x128450, 0xF0FFF7)),
            Map.entry("dice-sapphire", new Die(0xA9CBFF, 0x3B7BE8, 0x255FC4, 0xFFFFFF)),
            Map.entry("dice-candy", new Die(0xFFE3F0, 0xFF9CC8, 0xF070A8, 0x8A1C6A)),
            Map.entry("dice-midnight", new Die(0x3A3378, 0x1B1740, 0x120F2C, 0x67E8F9)),
            Map.entry("dice-ice", new Die(0xFFFFFF, 0xCBEAFA, 0x9CCDE6, 0x1E5A82)),
            Map.entry("dice-lava", new Die(0x5A4747, 0x2F2323, 0x1E1212, 0xFB923C)),
            Map.entry("dice-chrome", new Die(0xF8FAFC, 0xB8C2D0, 0x8E9AAC, 0x1B1838)),
            Map.entry("dice-neon", new Die(0x2A1050, 0x1A0A36, 0x120626, 0xFF5AC8)),
            Map.entry("dice-jungle", new Die(0xD8E8A0, 0x8FB548, 0x6E9434, 0x3A2A0E)),
            Map.entry("dice-royal", new Die(0xDCC2FF, 0x8B4DE0, 0x6A32BC, 0xFFD750)),
            Map.entry("dice-galaxy", new Die(0x6D4AD8, 0x2B1B6B, 0x1B1147, 0xFDE68A)),
            Map.entry("dice-ghost", new Die(0xFFFFFF, 0xEEF6FF, 0xDCEBFA, 0x9DB7D6)),
            Map.entry("dice-copper", new Die(0xF0AC78, 0xC8703C, 0xA4582A, 0x3A1A08)));

    /** The white die every player has. */
    static final Die PLAIN = new Die(0xFFFFFF, 0xECE9F7, 0xD9D4EC, 0x1B1838);

    private static final Color INK = PlayerParts.INK;

    /** The blue the bright panther was painted in, by its place on the color wheel. */
    private static final float BRIGHT_HUE = 0.6f;
    /** The bright panther in each color it was asked for. */
    private static final Map<Integer, BufferedImage> BRIGHT = new ConcurrentHashMap<>();

    private ShopArt() {
    }

    /**
     * @param id the short name of a set of dice of the shop
     * @return its material, or the white die for a name the shop does not have
     */
    static Die dieOf(String id) {
        return DICE.getOrDefault(id, PLAIN);
    }

    /**
     * Paints a thing of the shop in the middle of a square room.
     *
     * @param g2   graphics
     * @param item the thing
     * @param cx   the middle of the room
     * @param cy   the middle of the room
     * @param size the side of the room
     */
    static void paint(Graphics2D g2, Shop.Item item, double cx, double cy, double size) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        switch (item.category()) {
            case PANTHERS -> {
                BufferedImage statue = Assets.Images.get("images/shop/" + item.id() + ".png");
                if (statue != null) {
                    double h = size;
                    double w = h * statue.getWidth() / statue.getHeight();
                    g.drawImage(statue, (int) Math.round(cx - w / 2), (int) Math.round(cy - h / 2),
                            (int) Math.round(w), (int) Math.round(h), null);
                }
            }
            case DICE -> paintDie(g, cx, cy, size * 0.92, dieOf(item.id()));
            case BOARDS -> {
                BufferedImage world = Assets.Images.get("images/shop/" + item.id() + ".jpg");
                double side = size * 0.9;
                RoundRectangle2D frame = new RoundRectangle2D.Double(cx - side / 2, cy - side / 2, side, side,
                        side * 0.16, side * 0.16);
                Shape before = g.getClip();
                g.clip(frame);
                if (world != null) {
                    g.drawImage(world, (int) Math.round(cx - side / 2), (int) Math.round(cy - side / 2),
                            (int) Math.ceil(side), (int) Math.ceil(side), null);
                } else {
                    g.setColor(new Color(item.rgb()));
                    g.fill(frame);
                }
                g.setClip(before);
                g.setColor(INK);
                g.setStroke(new BasicStroke((float) Math.max(1.6, size * 0.03)));
                g.draw(frame);
            }
            case EMOTES -> paintCloud(g, cx, cy, size,
                    Assets.Texts.get("shop.item." + item.id()).toUpperCase(Locale.ROOT), new Color(item.rgb()));
        }
        g.dispose();
    }

    /**
     * Paints a 3D die seen from above a corner: three faces in the colors of its material with their dots, an ink
     * edge, a line of light along the near edges and a soft shadow under it.
     *
     * @param g2   graphics
     * @param cx   the middle of the die
     * @param cy   the middle of the die
     * @param size the side of the room the die fills
     * @param die  the colors of the die
     */
    static void paintDie(Graphics2D g2, double cx, double cy, double size, Die die) {
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        // The die is drawn in a room of 120 by 120 and scaled to its place.
        g.translate(cx - size / 2, cy - size / 2);
        g.scale(size / 120, size / 120);
        g.setColor(new Color(27, 24, 56, 46));
        g.fill(new Ellipse2D.Double(14, 95, 92, 18));
        Path2D top = polygon(60, 12, 104, 35, 60, 58, 16, 35);
        Path2D left = polygon(16, 35, 60, 58, 60, 108, 16, 85);
        Path2D right = polygon(60, 58, 104, 35, 104, 85, 60, 108);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Color[] faces = {die.top(), die.left(), die.right()};
        Path2D[] shapes = {top, left, right};
        for (int i = 0; i < shapes.length; i++) {
            g.setColor(faces[i]);
            g.fill(shapes[i]);
            g.setColor(INK);
            g.draw(shapes[i]);
        }
        g.setColor(die.dots());
        dots(g, new AffineTransform(44, 23, -44, 23, 60, 12), new double[][]{{.25, .25}, {.5, .5}, {.75, .75}});
        dots(g, new AffineTransform(44, 23, 0, 50, 16, 35),
                new double[][]{{.25, .25}, {.75, .25}, {.5, .5}, {.25, .75}, {.75, .75}});
        dots(g, new AffineTransform(44, -23, 0, 50, 60, 58),
                new double[][]{{.28, .28}, {.72, .28}, {.28, .72}, {.72, .72}});
        g.setColor(new Color(255, 255, 255, 178));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D light = new Path2D.Double();
        light.moveTo(22, 37);
        light.lineTo(60, 56);
        light.lineTo(98, 37);
        g.draw(light);
        g.dispose();
    }

    private static Path2D polygon(double... points) {
        Path2D shape = new Path2D.Double();
        shape.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) {
            shape.lineTo(points[i], points[i + 1]);
        }
        shape.closePath();
        return shape;
    }

    private static void dots(Graphics2D g, AffineTransform face, double[][] places) {
        Graphics2D on = (Graphics2D) g.create();
        on.transform(face);
        for (double[] place : places) {
            on.fill(new Ellipse2D.Double(place[0] - 0.1, place[1] - 0.1, 0.2, 0.2));
        }
        on.dispose();
    }

    private static void paintCloud(Graphics2D g2, double cx, double cy, double size, String word, Color color) {
        Font font = Theme.Fonts.comicFont((float) Math.max(9, size * 0.3), word);
        FontMetrics fm = g2.getFontMetrics(font);
        double room = size * 1.5;
        if (fm.stringWidth(word) + size * 0.4 > room) {
            font = font.deriveFont((float) Math.max(7, font.getSize2D() * (room - size * 0.4) / fm.stringWidth(word)));
            fm = g2.getFontMetrics(font);
        }
        double width = fm.stringWidth(word) + size * 0.4;
        double height = size * 0.5;
        Graphics2D g = (Graphics2D) g2.create();
        g.rotate(-0.06, cx, cy);
        RoundRectangle2D cloud = new RoundRectangle2D.Double(cx - width / 2, cy - height / 2, width, height,
                height * 0.55, height * 0.55);
        g.setColor(INK);
        g.fill(new RoundRectangle2D.Double(cx - width / 2 + 2, cy - height / 2 + 3, width, height, height * 0.55,
                height * 0.55));
        g.setColor(color);
        g.fill(cloud);
        g.setColor(INK);
        g.setStroke(new BasicStroke((float) Math.max(1.5, size * 0.035)));
        g.draw(cloud);
        Theme.Comic.outlinedText(g, word, font, cx, cy + (fm.getAscent() - fm.getDescent()) / 2.0, Color.WHITE,
                (float) Math.max(1.6, size * 0.045));
        g.dispose();
    }

    /**
     * Paints one of the panther pictures of a profile in a color.
     *
     * @param g2      graphics
     * @param picture which panther picture
     * @param color   the color of the player
     * @param cx      center x
     * @param cy      center y
     * @param size    diameter in pixels
     */
    static void paintPicture(Graphics2D g2, PlayerAccounts.Picture picture, Color color, double cx, double cy,
                             double size) {
        BufferedImage image = switch (picture == null ? PlayerAccounts.Picture.PANTHER : picture) {
            case PANTHER -> null;
            case BRIGHT -> bright(color);
            case CROWNED -> Moments.pictureFor(Moments.Kind.HOME, color);
            case CLAWS -> Moments.pictureFor(Moments.Kind.FIRST_BLOOD, color);
            case LUCKY -> Moments.pictureFor(Moments.Kind.THREE_SIXES, color);
            case CYBER -> turned("pic_cyber", 0.55f, color);
            case GRAFFITI -> turned("pic_graffiti", 0.50f, color);
            case FIRE -> turned("pic_fire", 0.02f, color);
            case MOON -> turned("pic_moon", 0.73f, color);
            case ICE -> turned("pic_ice", 0.55f, color);
            // The golden panther of the admin is gold for every color.
            case GOLD -> Assets.Images.get("images/panthers/pic_gold.png");
        };
        if (image == null) {
            Theme.Panther.paintAvatar(g2, cx, cy, size, color, 0);
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int side = (int) Math.round(size);
        g.drawImage(smaller(image, side), (int) Math.round(cx - size / 2), (int) Math.round(cy - size / 2), side,
                side, null);
        g.dispose();
    }

    /**
     * Paints a ready picture in a circle of a size, drawn cleanly however small it is.
     *
     * @param g2    graphics
     * @param image the picture
     * @param cx    center x
     * @param cy    center y
     * @param size  diameter in pixels
     */
    static void paintPicture(Graphics2D g2, BufferedImage image, double cx, double cy, double size) {
        int side = (int) Math.round(size);
        g2.drawImage(smaller(image, side), (int) Math.round(cx - size / 2), (int) Math.round(cy - size / 2), side,
                side, null);
    }

    /** Small copies of large pictures, by the picture and the size. */
    private static final Map<String, BufferedImage> SMALLER = new ConcurrentHashMap<>();

    /**
     * A painted picture is much larger than the place it is shown at. Drawn there in one step it loses its lines
     * and looks grainy, so it is made smaller by halves first, each half the mean of four points, and kept.
     *
     * @param image a picture
     * @param side  the side it is shown at, in pixels
     * @return the picture, or a copy of it that is at most twice as large as it is shown
     */
    static BufferedImage smaller(BufferedImage image, int side) {
        if (side <= 0 || image.getWidth() < side * 2) {
            return image;
        }
        return SMALLER.computeIfAbsent(System.identityHashCode(image) + "@" + side, key -> {
            BufferedImage now = image;
            while (now.getWidth() >= side * 2) {
                BufferedImage half = new BufferedImage(Math.max(1, now.getWidth() / 2), Math.max(1,
                        now.getHeight() / 2), BufferedImage.TYPE_INT_ARGB);
                Graphics2D h = half.createGraphics();
                h.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                h.drawImage(now, 0, 0, half.getWidth(), half.getHeight(), null);
                h.dispose();
                now = half;
            }
            return now;
        });
    }

    /**
     * Paints the picture of a profile: the thing of the shop the player made its look, on a white disc with a ring
     * in the player's color, or else the player's panther picture in the player's color.
     *
     * @param g2      graphics
     * @param picture the panther picture of the profile
     * @param look    the thing of the shop that is the look of the profile, if any
     * @param color   the color of the player
     * @param cx      center x
     * @param cy      center y
     * @param size    diameter in pixels
     */
    static void paintProfile(Graphics2D g2, PlayerAccounts.Picture picture, Optional<Shop.Item> look, Color color,
                             double cx, double cy, double size) {
        if (look.isEmpty()) {
            paintPicture(g2, picture, color, cx, cy, size);
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Ellipse2D disc = new Ellipse2D.Double(cx - size / 2 + 1, cy - size / 2 + 1, size - 2, size - 2);
        g.setPaint(new java.awt.GradientPaint(0, (float) (cy - size / 2), new Color(0xF8F6FF), 0,
                (float) (cy + size / 2), new Color(0xDDD6F5)));
        g.fill(disc);
        Shape before = g.getClip();
        g.clip(disc);
        paint(g, look.get(), cx, cy + size * 0.02, size * 0.8);
        g.setClip(before);
        g.setColor(color);
        g.setStroke(new BasicStroke((float) Math.max(2, size * 0.05)));
        g.draw(disc);
        g.dispose();
    }

    /** The pictures of a profile turned to a color, by the name of the picture and the color. */
    private static final Map<String, BufferedImage> TURNED = new ConcurrentHashMap<>();

    /**
     * @return the grey panther of a guest, or {@code null} if its picture is missing
     */
    static BufferedImage guestPicture() {
        return Assets.Images.get("images/panthers/pic_guest.png");
    }

    /**
     * A painted panther picture with its colors turned to the color of the player. Every color of the picture
     * turns by the same angle, the one that brings the main color of the picture to the player's color: so a
     * picture of many colors keeps its many colors, around the player's own. For a grey or a very dark color the
     * picture loses most of its color.
     *
     * @param name the name of the picture file, without its ending
     * @param main the main color of the picture as it was painted, as a hue from 0 to 1
     * @param color the color of the player
     * @return the picture in that color, or {@code null} if the picture is missing
     */
    private static BufferedImage turned(String name, float main, Color color) {
        BufferedImage base = Assets.Images.get("images/panthers/" + name + ".png");
        if (base == null) {
            return null;
        }
        return TURNED.computeIfAbsent(name + (color.getRGB() & 0xFFFFFF), key -> {
            float[] wanted = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
            boolean plain = wanted[1] <= 0.25f || wanted[2] < 0.25f;
            float turn = wanted[0] - main;
            BufferedImage picture = new BufferedImage(base.getWidth(), base.getHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            float[] hsb = new float[3];
            for (int y = 0; y < base.getHeight(); y++) {
                for (int x = 0; x < base.getWidth(); x++) {
                    int argb = base.getRGB(x, y);
                    if (argb >>> 24 == 0) {
                        continue;
                    }
                    Color.RGBtoHSB(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, hsb);
                    if (hsb[1] > 0.12f) {
                        float hue = hsb[0] + turn;
                        hue -= (float) Math.floor(hue);
                        float saturation = plain ? hsb[1] * 0.12f : hsb[1];
                        argb = argb & 0xFF000000 | Color.HSBtoRGB(hue, saturation, hsb[2]) & 0xFFFFFF;
                    }
                    picture.setRGB(x, y, argb);
                }
            }
            return picture;
        });
    }

    /**
     * @param color a color
     * @return the bright panther with its blue turned to that color
     */
    private static BufferedImage bright(Color color) {
        BufferedImage base = Assets.Images.get("images/icons/theme_light.png");
        if (base == null) {
            return null;
        }
        return BRIGHT.computeIfAbsent(color.getRGB() & 0xFFFFFF, rgb -> {
            float[] wanted = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
            boolean plain = wanted[1] <= 0.25f || wanted[2] < 0.25f;
            BufferedImage picture = new BufferedImage(base.getWidth(), base.getHeight(),
                    BufferedImage.TYPE_INT_ARGB);
            float[] hsb = new float[3];
            for (int y = 0; y < base.getHeight(); y++) {
                for (int x = 0; x < base.getWidth(); x++) {
                    int argb = base.getRGB(x, y);
                    if (argb >>> 24 == 0) {
                        continue;
                    }
                    Color.RGBtoHSB(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, hsb);
                    if (hsb[1] > 0.12f) {
                        // Every colored part takes the wanted color. A part that was a little off the blue stays a
                        // little off the wanted color, never far: so no part turns to a color of its own.
                        float off = hsb[0] - BRIGHT_HUE;
                        off -= Math.round(off);
                        float hue = wanted[0] + Math.max(-0.05f, Math.min(0.05f, off));
                        hue -= (float) Math.floor(hue);
                        float saturation = plain ? hsb[1] * 0.1f : Math.min(1, hsb[1] * (0.5f + 0.5f * wanted[1]));
                        argb = argb & 0xFF000000 | Color.HSBtoRGB(hue, saturation, hsb[2]) & 0xFFFFFF;
                    }
                    picture.setRGB(x, y, argb);
                }
            }
            return picture;
        });
    }
}
