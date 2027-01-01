package view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The drawing kit of the 3D worlds: shapes given in squares of the board and placed on the screen by the camera of the
 * board. Flat pieces lie at a height, boxes stand on the board, and a small drawing can stand upright at a place and
 * face the viewer, lie flat on the floor, or be painted on a wall.
 * <p>
 * The widths of the lines are given for a board whose square is about 33 pixels wide and grow and shrink with the
 * board.
 */
final class WorldKit {

    /** The ink of the outlines. */
    static final Color INK = new Color(0x1B1838);

    private final Graphics2D g;
    private final BoardPanel.Home.Projection p;
    /** How much wider or narrower the lines are than on a board with squares of 33 pixels. */
    private final double pen;

    /**
     * @param g2   where to paint
     * @param p    places a point of the board on the screen
     * @param cols how many squares the board is wide
     * @param rows how many squares it is high
     */
    WorldKit(Graphics2D g2, BoardPanel.Home.Projection p, double cols, double rows) {
        this.g = (Graphics2D) g2.create();
        this.p = p;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Point2D a = p.at(cols / 2 - 0.5, rows / 2, 0);
        Point2D b = p.at(cols / 2 + 0.5, rows / 2, 0);
        double unit = a == null || b == null ? 33 : a.distance(b);
        pen = Math.max(0.45, Math.min(3, unit / 33));
    }

    /**
     * A kit for small drawings that are placed on the screen directly, not by the camera.
     *
     * @param g2   where to paint
     * @param unit how many pixels one square of the drawings is
     */
    WorldKit(Graphics2D g2, double unit) {
        this.g = (Graphics2D) g2.create();
        this.p = (x, y, z) -> null;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        pen = Math.max(0.45, Math.min(3, unit / 33));
    }

    /**
     * @param place where the drawing is on the screen: what one unit of it is, and where its zero is
     * @return a drawing placed on the screen directly
     */
    Drawing drawing(AffineTransform place) {
        return new Drawing(place);
    }

    /** Ends the painting of this kit. */
    void done() {
        g.dispose();
    }

    // ------------------------------------------------------------------ colors

    static Color c(int rgb) {
        return new Color(rgb);
    }

    /** A color with an opacity from 0 to 1. */
    static Color a(Color color, double opacity) {
        return new Color(color.getRed(), color.getGreen(), color.getBlue(),
                (int) Math.round(255 * Math.max(0, Math.min(1, opacity))));
    }

    /** One color mixed toward another: 0 keeps the first, 1 gives the second. */
    static Color mix(Color from, Color to, double much) {
        return new Color((int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * much),
                (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * much),
                (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * much));
    }

    static Color dark(Color color, double much) {
        return mix(color, Color.BLACK, much);
    }

    static Color light(Color color, double much) {
        return mix(color, Color.WHITE, much);
    }

    // ------------------------------------------------------------------ points and flat pieces

    private BasicStroke stroke(double width) {
        return new BasicStroke((float) Math.max(0.6, width * pen), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    }

    private BasicStroke dashed(double width, double on, double off) {
        return new BasicStroke((float) Math.max(0.6, width * pen), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                new float[]{(float) (on * pen), (float) (off * pen)}, 0f);
    }

    /**
     * @param xyz points of the board, three numbers each: x, y and height
     * @return the outline through them on the screen, or {@code null} if one of them cannot be seen
     */
    private Path2D outline(boolean closed, double... xyz) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i + 2 < xyz.length; i += 3) {
            Point2D at = p.at(xyz[i], xyz[i + 1], xyz[i + 2]);
            if (at == null) {
                return null;
            }
            if (i == 0) {
                path.moveTo(at.getX(), at.getY());
            } else {
                path.lineTo(at.getX(), at.getY());
            }
        }
        if (closed) {
            path.closePath();
        }
        return path;
    }

    private void paint(Shape shape, Color fill, Color edge, double width) {
        if (shape == null) {
            return;
        }
        if (fill != null) {
            g.setColor(fill);
            g.fill(shape);
        }
        if (edge != null && width > 0) {
            g.setColor(edge);
            g.setStroke(stroke(width));
            g.draw(shape);
        }
    }

    /** A filled shape through points of the board (x, y, height each). */
    void pg(Color fill, Color edge, double width, double... xyz) {
        paint(outline(true, xyz), fill, edge, width);
    }

    /** An open line through points of the board (x, y, height each). */
    void pl(Color color, double width, double... xyz) {
        paint(outline(false, xyz), null, color, width);
    }

    /** A dashed open line through points of the board. */
    void plDashed(Color color, double width, double on, double off, double... xyz) {
        Path2D line = outline(false, xyz);
        if (line != null) {
            g.setColor(color);
            g.setStroke(dashed(width, on, off));
            g.draw(line);
        }
    }

    /** A line of light through points of the board: a soft glow in a color, then a thin bright line. */
    void neon(Color color, Color core, double glow, double width, double... xyz) {
        Path2D line = outline(false, xyz);
        if (line == null) {
            return;
        }
        Theme.Glow.paintGlowStroke(g, line, color, (float) (glow * pen), 0.8);
        g.setColor(core);
        g.setStroke(stroke(width));
        g.draw(line);
    }

    /** A rectangle lying flat at a height. */
    void flat(double l, double t, double r, double b, double z, Color fill, Color edge, double width) {
        pg(fill, edge, width, l, t, z, r, t, z, r, b, z, l, b, z);
    }

    /** A straight line lying flat at a height. */
    void seg(double x0, double y0, double x1, double y1, double z, Color color, double width) {
        pl(color, width, x0, y0, z, x1, y1, z);
    }

    /**
     * @return the points of a ring lying flat at a height: n points around (cx, cy), r wide and ry deep
     */
    static double[] ring(double cx, double cy, double r, double z, int n, double ry) {
        double[] xyz = new double[3 * n];
        for (int k = 0; k < n; k++) {
            double angle = 2 * Math.PI * k / n;
            xyz[3 * k] = cx + r * Math.cos(angle);
            xyz[3 * k + 1] = cy + ry * Math.sin(angle);
            xyz[3 * k + 2] = z;
        }
        return xyz;
    }

    static double[] ring(double cx, double cy, double r, double z, int n) {
        return ring(cx, cy, r, z, n, r);
    }

    static double[] ring(double cx, double cy, double r) {
        return ring(cx, cy, r, 0, 28, r);
    }

    /** A soft light lying flat at a height: bright in the middle and gone at its edge. */
    void pool(double cx, double cy, double z, double rx, double ry, Color color, double opacity) {
        Point2D at = p.at(cx, cy, z);
        Point2D side = p.at(cx + rx, cy, z);
        Point2D front = p.at(cx, cy + ry, z);
        if (at == null || side == null || front == null) {
            return;
        }
        double w = Math.max(2, at.distance(side));
        double h = Math.max(2, Math.abs(front.getY() - at.getY()));
        soft(at.getX(), at.getY(), w, h, color, opacity);
    }

    /** A soft light on the screen. */
    private void soft(double x, double y, double rx, double ry, Color color, double opacity) {
        Graphics2D soft = (Graphics2D) g.create();
        soft.translate(x, y);
        soft.scale(1, ry / rx);
        soft.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) rx, new float[]{0f, 0.55f, 1f},
                new Color[]{a(color, opacity), a(color, opacity * 0.6), a(color, 0)}));
        soft.fill(new Ellipse2D.Double(-rx, -rx, 2 * rx, 2 * rx));
        soft.dispose();
    }

    // ------------------------------------------------------------------ boxes

    private static double area(double[][] at) {
        double sum = 0;
        for (int i = 0; i < at.length; i++) {
            double[] here = at[i];
            double[] next = at[(i + 1) % at.length];
            sum += here[0] * next[1] - next[0] * here[1];
        }
        return sum / 2;
    }

    private double[][] screen(double[][] xyz) {
        double[][] at = new double[xyz.length][];
        for (int i = 0; i < xyz.length; i++) {
            Point2D point = p.at(xyz[i][0], xyz[i][1], xyz[i][2]);
            if (point == null) {
                return null;
            }
            at[i] = new double[]{point.getX(), point.getY()};
        }
        return at;
    }

    private void face(double[][] at, Color fill, Color edge, double width) {
        Path2D path = new Path2D.Double();
        for (int i = 0; i < at.length; i++) {
            if (i == 0) {
                path.moveTo(at[i][0], at[i][1]);
            } else {
                path.lineTo(at[i][0], at[i][1]);
            }
        }
        path.closePath();
        paint(path, fill, edge, width);
    }

    /**
     * A box with straight sides: of its four sides the ones that face the viewer, then its top.
     *
     * @param top   the color of its top
     * @param front the color of the sides that face the front or the back of the board
     * @param side  the color of the sides that face left or right
     * @param edge  the color of its outlines
     * @param width the width of its outlines
     */
    void box(double l, double t, double r, double b, double z0, double z1, Color top, Color front, Color side,
             Color edge, double width) {
        double[][] lid = screen(new double[][]{{l, t, z1}, {r, t, z1}, {r, b, z1}, {l, b, z1}});
        if (lid == null) {
            return;
        }
        double facing = Math.signum(area(lid));
        double[][][] sides = {
                {{l, b, z0}, {l, t, z0}, {l, t, z1}, {l, b, z1}},
                {{r, t, z0}, {r, b, z0}, {r, b, z1}, {r, t, z1}},
                {{l, t, z0}, {r, t, z0}, {r, t, z1}, {l, t, z1}},
                {{r, b, z0}, {l, b, z0}, {l, b, z1}, {r, b, z1}}};
        for (int i = 0; i < 4; i++) {
            double[][] at = screen(sides[i]);
            if (at != null && Math.signum(area(at)) == facing) {
                face(at, i < 2 ? side : front, edge, width);
            }
        }
        face(lid, top, edge, width);
    }

    void box(double l, double t, double r, double b, double z0, double z1, Color top, Color front, Color side) {
        box(l, t, r, b, z0, z1, top, front, side, INK, 1.1);
    }

    // ------------------------------------------------------------------ the ground under the board

    /**
     * @return a rounded outline around the board, m squares away from it, with a slightly uneven edge: x and y of
     *         each point
     */
    static List<double[]> blob(double cols, double rows, double m, int n, double wobble, long seed) {
        Random rnd = pythonLike(seed);
        List<double[]> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double angle = 2 * Math.PI * k / n;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            double w = 1 + wobble * (rnd.nextDouble() - 0.5) / 4;
            out.add(new double[]{cols / 2 + (cols / 2 + m) * w * Math.copySign(Math.pow(Math.abs(cos), 0.42), cos),
                    rows / 2 + (rows / 2 + m) * w * Math.copySign(Math.pow(Math.abs(sin), 0.42), sin)});
        }
        return out;
    }

    /**
     * @return a straight outline around the board, m squares away (front squares at the front), with cut corners
     */
    static List<double[]> rectOut(double cols, double rows, double m, double cut, double front) {
        double l = -m;
        double t = -m;
        double r = cols + m;
        double b = rows + front;
        if (cut == 0) {
            return List.of(new double[]{l, t}, new double[]{r, t}, new double[]{r, b}, new double[]{l, b});
        }
        return List.of(new double[]{l + cut, t}, new double[]{r - cut, t}, new double[]{r, t + cut},
                new double[]{r, b - cut}, new double[]{r - cut, b}, new double[]{l + cut, b}, new double[]{l, b - cut},
                new double[]{l, t + cut});
    }

    /** Random numbers that give the same picture every time for a seed. */
    static Random pythonLike(long seed) {
        return new Random(seed * 7919 + 17);
    }

    /**
     * A piece of ground the board stands on: its sides down to a rough underside, then its top.
     *
     * @param outline the outline of the ground, x and y of each point
     * @param z       the height of its top
     * @param depth   how deep its sides go
     * @param jag     how uneven its underside is, from 0 to 1
     */
    void island(List<double[]> outline, double z, double depth, Color top, Color side, Color edge, double width,
                long seed, double jag) {
        Random rnd = pythonLike(seed);
        int n = outline.size();
        double[] low = new double[n];
        for (int i = 0; i < n; i++) {
            low[i] = depth * (1 - jag + 2 * jag * rnd.nextDouble());
        }
        for (int i = 0; i < n; i++) {
            double[] here = outline.get(i);
            double[] next = outline.get((i + 1) % n);
            pg(side, edge, width, here[0], here[1], z, next[0], next[1], z, next[0], next[1], z - low[(i + 1) % n],
                    here[0], here[1], z - low[i]);
        }
        double[] xyz = new double[3 * n];
        for (int i = 0; i < n; i++) {
            xyz[3 * i] = outline.get(i)[0];
            xyz[3 * i + 1] = outline.get(i)[1];
            xyz[3 * i + 2] = z;
        }
        pg(top, edge, width, xyz);
    }

    /** The closed line through an outline at a height, as points of the board. */
    static double[] loop(List<double[]> outline, double z) {
        int n = outline.size();
        double[] xyz = new double[3 * (n + 1)];
        for (int i = 0; i <= n; i++) {
            xyz[3 * i] = outline.get(i % n)[0];
            xyz[3 * i + 1] = outline.get(i % n)[1];
            xyz[3 * i + 2] = z;
        }
        return xyz;
    }

    // ------------------------------------------------------------------ small drawings placed on the board

    /**
     * Something that stands upright at a place of the board and faces the viewer. Inside the drawing one unit is one
     * square, and up is minus y.
     */
    Drawing stand(double x, double y, double z) {
        Point2D at = p.at(x, y, z);
        Point2D left = p.at(x - 0.5, y, z);
        Point2D right = p.at(x + 0.5, y, z);
        Point2D up = p.at(x, y, z + 1);
        if (at == null || left == null || right == null || up == null) {
            return new Drawing(null);
        }
        double wide = left.distance(right);
        double high = at.distance(up);
        return new Drawing(new AffineTransform(wide, 0, 0, high, at.getX(), at.getY()));
    }

    /** Something painted flat on the floor at a place. Inside the drawing one unit is one square from that place. */
    Drawing decal(double x, double y, double z) {
        Point2D o = p.at(x, y, z);
        Point2D ex = p.at(x + 1, y, z);
        Point2D ey = p.at(x, y + 1, z);
        if (o == null || ex == null || ey == null) {
            return new Drawing(null);
        }
        return new Drawing(new AffineTransform(ex.getX() - o.getX(), ex.getY() - o.getY(), ey.getX() - o.getX(),
                ey.getY() - o.getY(), o.getX(), o.getY()));
    }

    /**
     * Something painted on an upright wall that runs left to right at this y. Inside the drawing x goes to the right
     * and y goes down from the given height.
     */
    Drawing facade(double x, double y, double z) {
        Point2D o = p.at(x, y, z);
        Point2D ex = p.at(x + 1, y, z);
        Point2D ez = p.at(x, y, z - 1);
        if (o == null || ex == null || ez == null) {
            return new Drawing(null);
        }
        return new Drawing(new AffineTransform(ex.getX() - o.getX(), ex.getY() - o.getY(), ez.getX() - o.getX(),
                ez.getY() - o.getY(), o.getX(), o.getY()));
    }

    /**
     * A small drawing in its own measure, placed on the screen as one piece. Every shape returns the drawing, so the
     * shapes of one thing are written one after the other.
     */
    final class Drawing {

        private final AffineTransform place;

        private Drawing(AffineTransform place) {
            this.place = place;
        }

        private void put(Shape shape, Color fill, Color edge, double width) {
            if (place != null) {
                paint(place.createTransformedShape(shape), fill, edge, width);
            }
        }

        /** The same drawing moved, and made larger or smaller, inside itself. */
        Drawing moved(double dx, double dy, double scale) {
            if (place == null) {
                return this;
            }
            AffineTransform inner = new AffineTransform(place);
            inner.translate(dx, dy);
            inner.scale(scale, scale);
            return new Drawing(inner);
        }

        /** The same drawing turned by an angle in degrees around a point of itself. */
        Drawing turned(double degrees, double x, double y) {
            if (place == null) {
                return this;
            }
            AffineTransform inner = new AffineTransform(place);
            inner.rotate(Math.toRadians(degrees), x, y);
            return new Drawing(inner);
        }

        Drawing rect(double x, double y, double w, double h, Color fill, Color edge, double width) {
            put(new Rectangle2D.Double(x, y, w, h), fill, edge, width);
            return this;
        }

        Drawing rect(double x, double y, double w, double h, Color fill) {
            return rect(x, y, w, h, fill, INK, 1.1);
        }

        Drawing round(double x, double y, double w, double h, double corner, Color fill, Color edge, double width) {
            put(new RoundRectangle2D.Double(x, y, w, h, 2 * corner, 2 * corner), fill, edge, width);
            return this;
        }

        Drawing poly(Color fill, Color edge, double width, double... xy) {
            Path2D path = new Path2D.Double();
            for (int i = 0; i + 1 < xy.length; i += 2) {
                if (i == 0) {
                    path.moveTo(xy[i], xy[i + 1]);
                } else {
                    path.lineTo(xy[i], xy[i + 1]);
                }
            }
            path.closePath();
            put(path, fill, edge, width);
            return this;
        }

        Drawing poly(Color fill, double... xy) {
            return poly(fill, INK, 1.1, xy);
        }

        Drawing circle(double x, double y, double r, Color fill, Color edge, double width) {
            put(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r), fill, edge, width);
            return this;
        }

        Drawing circle(double x, double y, double r, Color fill) {
            return circle(x, y, r, fill, INK, 1.1);
        }

        Drawing ellipse(double x, double y, double rx, double ry, Color fill, Color edge, double width) {
            put(new Ellipse2D.Double(x - rx, y - ry, 2 * rx, 2 * ry), fill, edge, width);
            return this;
        }

        Drawing ellipse(double x, double y, double rx, double ry, Color fill) {
            return ellipse(x, y, rx, ry, fill, INK, 1.1);
        }

        /**
         * A path written as in a drawing file: M and L with places, Q with a bend and a place, Z to close; small
         * letters count from the last place.
         */
        Drawing path(String d, Color fill, Color edge, double width) {
            put(pathOf(d), fill, edge, width);
            return this;
        }

        /** A soft light around a point of the drawing. */
        Drawing glow(double x, double y, double r, Color color, double opacity) {
            if (place != null) {
                Point2D at = place.transform(new Point2D.Double(x, y), null);
                Point2D side = place.transform(new Point2D.Double(x + r, y), null);
                Point2D top = place.transform(new Point2D.Double(x, y - r), null);
                soft(at.getX(), at.getY(), Math.max(2, at.distance(side)), Math.max(2, at.distance(top)), color,
                        opacity);
            }
            return this;
        }

        /**
         * A word in the drawing, its middle at x and its foot at y.
         *
         * @param size    the height of the letters, in squares
         * @param mono    {@code true} for the letters of a code editor, {@code false} for the comic letters of the game
         * @param around  an ink line around the letters, or {@code null}
         * @param spacing more room between the letters, as a share of their height
         */
        Drawing text(double x, double y, String word, double size, Color fill, boolean mono, Color around,
                     double spacing) {
            return text(x, y, word, size, fill, mono, around, spacing, 0, false);
        }

        /**
         * A word in the drawing, as {@link #text(double, double, String, double, Color, boolean, Color, double)}.
         *
         * @param room   the widest the word may be, in squares; a longer word gets smaller letters; 0 for any width
         * @param atLeft {@code true} if x is where the word starts, {@code false} if x is its middle
         */
        Drawing text(double x, double y, String word, double size, Color fill, boolean mono, Color around,
                     double spacing, double room, boolean atLeft) {
            if (place == null || word == null || word.isEmpty()) {
                return this;
            }
            Font font = mono ? new Font(Font.MONOSPACED, Font.BOLD, 100) : Theme.Fonts.comicFont(100f, word);
            if (spacing > 0) {
                font = font.deriveFont(java.util.Map.of(java.awt.font.TextAttribute.TRACKING, (float) spacing));
            }
            TextLayout layout = new TextLayout(word, font, g.getFontRenderContext());
            double wide = layout.getAdvance();
            double fit = room > 0 && wide * size / 100 > room ? room / (wide * size / 100) : 1;
            AffineTransform letters = new AffineTransform();
            letters.translate(x, y);
            letters.scale(fit * size / 100, fit * size / 100);
            letters.translate(atLeft ? 0 : -wide / 2, 0);
            Shape shape = place.createTransformedShape(layout.getOutline(letters));
            if (around != null) {
                g.setColor(around);
                g.setStroke(stroke(4));
                g.draw(shape);
            }
            g.setColor(fill);
            g.fill(shape);
            return this;
        }

        Drawing text(double x, double y, String word, double size, Color fill) {
            return text(x, y, word, size, fill, false, null, 0.04);
        }

        /** A picture in the drawing, as the file is: its sides keep their measure inside the given room. */
        Drawing image(BufferedImage picture, double x, double y, double w, double h) {
            if (place == null || picture == null) {
                return this;
            }
            double fit = Math.min(w / picture.getWidth(), h / picture.getHeight());
            AffineTransform at = new AffineTransform(place);
            at.translate(x + (w - picture.getWidth() * fit) / 2, y + (h - picture.getHeight() * fit) / 2);
            at.scale(fit, fit);
            g.drawImage(picture, at, null);
            return this;
        }
    }

    /**
     * Reads a path written with the letters M, L, Q, Z (places as written) and m, l, q, z (counted from the last
     * place), with numbers separated by spaces or commas.
     */
    static Path2D pathOf(String d) {
        Path2D path = new Path2D.Double();
        java.util.regex.Matcher tokens = java.util.regex.Pattern
                .compile("[MmLlQqZz]|-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").matcher(d);
        List<String> parts = new ArrayList<>();
        while (tokens.find()) {
            parts.add(tokens.group());
        }
        double x = 0;
        double y = 0;
        double startX = 0;
        double startY = 0;
        char command = 'M';
        int i = 0;
        while (i < parts.size()) {
            String part = parts.get(i);
            if (part.length() == 1 && Character.isLetter(part.charAt(0))) {
                command = part.charAt(0);
                i++;
                if (command == 'Z' || command == 'z') {
                    path.closePath();
                    x = startX;
                    y = startY;
                }
                continue;
            }
            boolean relative = Character.isLowerCase(command);
            switch (Character.toUpperCase(command)) {
                case 'M' -> {
                    x = (relative ? x : 0) + Double.parseDouble(parts.get(i));
                    y = (relative ? y : 0) + Double.parseDouble(parts.get(i + 1));
                    path.moveTo(x, y);
                    startX = x;
                    startY = y;
                    i += 2;
                    // More places after a move are lines.
                    command = relative ? 'l' : 'L';
                }
                case 'L' -> {
                    x = (relative ? x : 0) + Double.parseDouble(parts.get(i));
                    y = (relative ? y : 0) + Double.parseDouble(parts.get(i + 1));
                    path.lineTo(x, y);
                    i += 2;
                }
                case 'Q' -> {
                    double bx = (relative ? x : 0) + Double.parseDouble(parts.get(i));
                    double by = (relative ? y : 0) + Double.parseDouble(parts.get(i + 1));
                    x = (relative ? x : 0) + Double.parseDouble(parts.get(i + 2));
                    y = (relative ? y : 0) + Double.parseDouble(parts.get(i + 3));
                    path.quadTo(bx, by, x, y);
                    i += 4;
                }
                default -> i++;
            }
        }
        return path;
    }

    /** Paints with an opacity from 0 to 1 until {@link #solid()} is called. */
    void faint(double opacity) {
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) opacity));
    }

    /** Paints solid again. */
    void solid() {
        g.setComposite(AlphaComposite.SrcOver);
    }

    /** @return the graphics of this kit, for a painter of the game that draws by itself */
    Graphics2D graphics() {
        return g;
    }
}
