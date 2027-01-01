package view;

import model.Board;
import model.Game;
import model.Player;
import model.Square;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The worlds of the board: in each world the frame, the plain squares, the castles and the ground around the board
 * have a look of their own, on the flat board and on the 3D board. The special squares, the lanes, the home in the
 * middle and the panthers stay as they are. Classic is the board of the game without a world.
 * <p>
 * Worlds are off until they are switched on in Settings; while they are off every board is Classic, there is no
 * weather, and a capture looks as always.
 */
public final class Worlds {

    /**
     * The worlds, in the order of the picker.
     */
    public enum World {
        /** The board of the game as it always was. */
        CLASSIC,
        /** Stones in the grass; the castle is a den behind a fence of logs. */
        JUNGLE,
        /** A platform among the stars; the castle is a landing station. */
        SPACE,
        /** The campus of the University of Haifa; the castle is a courtyard. */
        HAIFA,
        /** The roof of a tower in the city at night; the squares have edges of neon. */
        NIGHT,
        /** A drawn fort with ink lines and dots, in light blue and pink. */
        COMIC,
        /** A circuit board; the squares are keys and the castle is an editor window. */
        CODE,
        /** Under the water; the castle is a cove in the sand. */
        REEF,
        /** Plates of dark rock with lava between them. */
        LAVA,
        /** Ice tiles on an iceberg; the castle is a fort of ice with a rink. */
        FROZEN
    }

    /**
     * The weather over a world.
     */
    public enum Weather {
        /** No weather. */
        OFF,
        /** Rain: a light gray tone and drops behind the board. */
        RAIN,
        /** Snow that falls slowly behind the board. */
        SNOW,
        /** A thunderstorm: heavy rain, and lightning now and then. */
        STORM
    }

    /**
     * The colors of a world.
     *
     * @param dark        {@code true} if the special squares stand on the black board in this world
     * @param ground      the ground around the board
     * @param islandTop   the top of the piece of ground the board stands on
     * @param islandSide  its sides in the 3D view
     * @param round       {@code true} for a rounded piece of ground, {@code false} for a straight one
     * @param frame       the frame of the board
     * @param slabSide    the side of the body of the 3D board
     * @param baseTop     the top of its base
     * @param baseSide    the side of its base
     * @param rim         a line of light around the frame, or {@code null}
     * @param tileGround  what shows between the plain squares
     * @param tiles       the faces of the plain squares; each square takes one of them
     * @param tileEdge    the edge of a plain square
     * @param castleFloor the floor of a castle
     * @param castleEdge  the edge of that floor
     * @param wallTop     the top of a castle wall, or {@code null} for the color of the player
     * @param wallSide    the side of a castle wall, or {@code null} for a darker color of the player
     * @param wallHeight  how high a castle wall stands, in squares
     * @param gate        {@code true} if the front wall has a gate in its middle
     * @param skyTop      the top of the sky of the 3D view
     * @param skyBottom   the bottom of that sky
     */
    record Skin(boolean dark, Color ground, Color islandTop, Color islandSide, boolean round, Color frame,
                Color slabSide, Color baseTop, Color baseSide, Color rim, Color tileGround, Color[] tiles,
                Color tileEdge, Color castleFloor, Color castleEdge, Color wallTop, Color wallSide, double wallHeight,
                boolean gate, Color skyTop, Color skyBottom) {
    }

    private static final Color INK = new Color(0x24203A);

    private static boolean on;
    /** Says which worlds can be chosen; every world, unless the game sells them. */
    private static java.util.function.Predicate<World> open = world -> true;
    private static World chosen = World.CLASSIC;
    private static Weather weather = Weather.OFF;

    private Worlds() {
    }

    /**
     * Switches the worlds on or off. While they are off every board is Classic and there is no weather.
     *
     * @param switchedOn {@code true} to show the chosen world
     */
    public static void setOn(boolean switchedOn) {
        on = switchedOn;
    }

    /**
     * @return {@code true} while the worlds are switched on
     */
    public static boolean isOn() {
        return on;
    }

    /**
     * @param world the world chosen in the picker; it shows while the worlds are switched on
     */
    public static void choose(World world) {
        chosen = world == null ? World.CLASSIC : world;
    }

    /**
     * @return the world chosen in the picker, also while the worlds are switched off
     */
    public static World chosen() {
        return chosen;
    }

    /**
     * Where the worlds are sold in the Panther Shop: says which worlds the player at this computer can choose.
     * Classic is always open.
     *
     * @param isOpen gives {@code true} for a world the player can choose
     */
    public static void setOpen(java.util.function.Predicate<World> isOpen) {
        open = isOpen == null ? world -> true : isOpen;
    }

    /**
     * @param world a world
     * @return {@code true} if it can be chosen: Classic always, the others unless they must be bought first
     */
    public static boolean isOpen(World world) {
        return world == World.CLASSIC || open.test(world);
    }

    /**
     * @return the world the boards show now: the chosen one, or Classic while the worlds are switched off or the
     *         chosen world is not open to the player
     */
    public static World current() {
        return on && isOpen(chosen) ? chosen : World.CLASSIC;
    }

    /**
     * @param kind the weather chosen in Settings; it shows while the worlds are switched on
     */
    public static void setWeather(Weather kind) {
        weather = kind == null ? Weather.OFF : kind;
    }

    /**
     * @return the weather chosen in Settings, also while the worlds are switched off
     */
    public static Weather chosenWeather() {
        return weather;
    }

    /**
     * @return the weather the boards show now: none while the worlds are switched off or the weather does not fit
     *         the world
     */
    public static Weather weather() {
        return on && fits(current(), weather) ? weather : Weather.OFF;
    }

    /**
     * Tells whether a weather can be over a world. There is no weather where there is no open sky (the classic board,
     * inside a computer, in space, under water, inside a volcano), no snow in the jungle or on the campus, and only
     * snow over the ice.
     *
     * @param world a world
     * @param kind  a weather
     * @return {@code true} if that weather can be chosen for that world; clear weather always can
     */
    public static boolean fits(World world, Weather kind) {
        if (kind == Weather.OFF) {
            return true;
        }
        return switch (world) {
            case JUNGLE, HAIFA -> kind != Weather.SNOW;
            case NIGHT, COMIC -> true;
            case FROZEN -> kind == Weather.SNOW;
            default -> false;
        };
    }

    /**
     * @param text a text typed or saved by a player
     * @return the world with that name, or Classic
     */
    public static World worldOf(String text) {
        for (World world : World.values()) {
            if (world.name().equalsIgnoreCase(text == null ? "" : text.strip())) {
                return world;
            }
        }
        return World.CLASSIC;
    }

    /**
     * @param text a text saved in the settings
     * @return the weather with that name, or none
     */
    public static Weather weatherOf(String text) {
        for (Weather kind : Weather.values()) {
            if (kind.name().equalsIgnoreCase(text == null ? "" : text.strip())) {
                return kind;
            }
        }
        return Weather.OFF;
    }

    private static Color c(int rgb) {
        return new Color(rgb);
    }

    private static Color[] cs(int... rgb) {
        Color[] colors = new Color[rgb.length];
        for (int i = 0; i < rgb.length; i++) {
            colors[i] = new Color(rgb[i]);
        }
        return colors;
    }

    /** A color made lighter: that much of the way to white. */
    static Color light(Color color, double much) {
        return Theme.mix(Color.WHITE, color, much);
    }

    /** A color made darker: that much of the way to black. */
    static Color dark(Color color, double much) {
        return Theme.mix(Color.BLACK, color, much);
    }

    /**
     * @param world a world other than Classic
     * @return its colors
     */
    static Skin skin(World world) {
        Skin day = daySkin(world);
        if (Theme.mode() != Theme.Mode.DARK || day.dark()) {
            return day;
        }
        // In dark mode a light world is shown at night: the same world with every color darker and a little blue.
        Color[] tiles = new Color[day.tiles().length];
        for (int i = 0; i < tiles.length; i++) {
            tiles[i] = atNight(day.tiles()[i]);
        }
        return new Skin(true, atNight(day.ground()), atNight(day.islandTop()), atNight(day.islandSide()), day.round(),
                atNight(day.frame()), atNight(day.slabSide()), atNight(day.baseTop()), atNight(day.baseSide()),
                day.rim(), atNight(day.tileGround()), tiles, atNight(day.tileEdge()), atNight(day.castleFloor()),
                atNight(day.castleEdge()), atNight(day.wallTop()), atNight(day.wallSide()), day.wallHeight(),
                day.gate(), c(0x070B22), c(0x1A2152));
    }

    /**
     * @param color a color of a world by day, or nothing
     * @return the color at night: darker and a little blue
     */
    private static Color atNight(Color color) {
        if (color == null) {
            return null;
        }
        double keep = 0.36;
        return new Color((int) (color.getRed() * keep + 6), (int) (color.getGreen() * keep + 10),
                (int) (color.getBlue() * keep + 30));
    }

    /**
     * @param world a world other than Classic
     * @return its colors by day, as its picture shows it
     */
    static Skin daySkin(World world) {
        return switch (world) {
            case JUNGLE -> new Skin(false, c(0x2F8F4B), c(0x4FA64A), c(0x8B775F), true, c(0xA8743F), c(0x7E5530),
                    c(0x6B4526), c(0x553519), null, c(0x4E9A45), cs(0xC9CDBB, 0xBEC3AE, 0xD2D6C6), c(0x6F7662),
                    c(0x5DAE4E), c(0x3F8A3A), c(0xD2A66E), c(0xA8743F), 0.56, true, c(0x8FD3F4), c(0xC9F0C2));
            case SPACE -> new Skin(true, c(0x0A0F2E), c(0x2A3558), c(0x151B33), false, c(0x93A0C0), c(0x5B6788),
                    c(0x3A4566), c(0x2A3352), c(0x67E8F9), c(0x0F1630), cs(0x2B3760), c(0x5EEAD4), c(0x18203C),
                    c(0x0B1020), c(0xB4BFDA), c(0x6F7C9E), 0.45, true, c(0x060A1F), c(0x141B45));
            case HAIFA -> new Skin(false, c(0x8CC878), c(0x7FC06C), c(0xC9B892), false, c(0xF2EADA), c(0xCDBFA3),
                    c(0xB5A688), c(0x9C8E72), null, c(0xB4A88E), cs(0xF3ECDB, 0xEDE4CF, 0xF7F1E3), c(0xA8997C),
                    c(0xEDE4CF), c(0xB9AB8C), c(0xF6EFDF), c(0xCBBEA2), 0.42, true, c(0x9AD4F5), c(0xDDF1FB));
            case NIGHT -> new Skin(true, c(0x17142E), c(0x231D4A), c(0x15102E), false, c(0x2B2560), c(0x1B1740),
                    c(0x120F2C), c(0x0B0820), c(0xF472B6), c(0x0E0B22), cs(0x241D50), c(0xA78BFA), c(0x17133A),
                    c(0x0B0820), c(0x3A3378), c(0x15112E), 0.42, false, c(0x0B0820), c(0x2A1B5C));
            case COMIC -> new Skin(false, c(0xDFF1FF), c(0xFFFFFF), c(0xE2E8F0), false, c(0xCFE8FF), c(0x9CC7EE),
                    c(0xEF4444), c(0xB91C1C), null, INK, cs(0xFFFFFF), INK, null, INK, c(0xFFF0F5), c(0xFFD9E6), 0.5,
                    true, c(0xBFE3FF), c(0xFFE4F1));
            case CODE -> new Skin(true, c(0x07130D), c(0x0E6B45), c(0x07432B), false, c(0x111827), c(0x0B1220),
                    c(0x052E16), c(0x03200F), c(0x4ADE80), c(0x020617), cs(0x1E293B), c(0x22C55E), c(0x0F172A),
                    c(0x020617), null, null, 0.3, true, c(0x020617), c(0x052E16));
            case REEF -> new Skin(true, c(0x0B5E99), c(0xE7D3A0), c(0x3E6A86), true, c(0x3C93B8), c(0x236C8C),
                    c(0x1A556F), c(0x123E53), c(0xA5F3FC), c(0x15648A), cs(0xF2E6C4, 0xEADBB2, 0xF6EDD3), c(0x7FA9B5),
                    c(0xEAD8A6), c(0xB79E63), null, null, 0.4, true, c(0x1479B8), c(0x042A4D));
            case LAVA -> new Skin(true, c(0x3A1210), c(0x3A2A2A), c(0x231515), true, c(0x4E3A3A), c(0x2E1F1F),
                    c(0x1E1212), c(0x140B0B), c(0xFB923C), c(0xF97316), cs(0x3D3030, 0x463636, 0x352929), c(0x1C1212),
                    c(0xF97316), c(0x7C2D12), c(0x6B5757), c(0x2A1D1D), 0.4, true, c(0x1A0808), c(0x7C2D12));
            case FROZEN -> new Skin(false, c(0xDDF1FC), c(0xF4FBFF), c(0x8ECBEA), true, c(0xD6F0FF), c(0x8CC9EA),
                    c(0x5FA9D0), c(0x3E86AE), c(0xFFFFFF), c(0x86C8EC), cs(0xF4FBFF, 0xE6F5FE, 0xFFFFFF), c(0x6FB3D8),
                    c(0xF7FCFF), c(0x9CCDE6), c(0xFFFFFF), c(0xBDE4F8), 0.42, true, c(0x123A6B), c(0xBFE6FA));
            default -> throw new IllegalArgumentException("Classic has no skin");
        };
    }

    // ------------------------------------------------------------------ the artwork of the board

    /**
     * Dresses the artwork of a board in a world: the frame, the plain squares and the castles are painted over those
     * of the board, everything else of the artwork stays.
     *
     * @param art    the artwork of the board, changed in place
     * @param game   the match
     * @param cell   how many pixels of the artwork one square is
     * @param world  a world other than Classic
     * @param raised {@code true} for the 3D view, where the walls and the signs of a castle stand on the board and
     *               are not painted on its floor
     */
    static void dress(BufferedImage art, Game.State game, double cell, World world, boolean raised) {
        Skin skin = skin(world);
        Board board = game.board();
        double m = BoardPanel.BoardArt.MARGIN * cell;
        Graphics2D g2 = art.createGraphics();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        // The frame: the band around the grid.
        Path2D band = new Path2D.Double(Path2D.WIND_EVEN_ODD);
        band.append(new Rectangle2D.Double(0, 0, art.getWidth(), art.getHeight()), false);
        band.append(new Rectangle2D.Double(m, m, board.cols() * cell, board.rows() * cell), false);
        g2.setComposite(AlphaComposite.Src);
        g2.setColor(skin.frame());
        g2.fill(band);
        g2.setComposite(AlphaComposite.SrcOver);
        paintFrame(g2, world, skin, art.getWidth(), art.getHeight(), m, cell);
        Random pick = new Random(5);
        for (Square square : board.squares()) {
            if (square.type() != Square.Type.REGULAR && square.type() != Square.Type.STAR) {
                continue;
            }
            Rectangle2D r = new Rectangle2D.Double(m + square.position().col() * cell,
                    m + square.position().row() * cell, cell, cell);
            paintTile(g2, world, skin, r, cell, square.position().col(), square.position().row(), pick);
            if (square.type() == Square.Type.STAR) {
                paintStar(g2, r.getCenterX(), r.getCenterY(), cell * 0.34);
            }
        }
        for (Board.Seat seat : Board.Seat.values()) {
            Board.GridArea area = board.castleArea(seat);
            if (area == null) {
                continue;
            }
            Player owner = BoardPanel.BoardArt.playerAt(game, seat);
            Rectangle2D r = new Rectangle2D.Double(m + area.col() * cell, m + area.row() * cell, area.cols() * cell,
                    area.rows() * cell);
            List<Point2D> slots = new ArrayList<>();
            for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
                Point2D slot = BoardPanel.BoardArt.castleSlot(area, i);
                slots.add(new Point2D.Double(m + slot.getX() * cell, m + slot.getY() * cell));
            }
            paintCastle(g2, world, skin, r, cell, owner == null ? null : Theme.colorOf(owner.color()),
                    owner == null ? Assets.Texts.get("board.freeCorner") : owner.name(), slots, raised);
            if (owner != null) {
                Theme.paintSeatSymbol(g2, seat, r.getCenterX(), r.getCenterY() + cell * 0.1, cell * 0.8);
            }
        }
        g2.dispose();
    }

    private static void paintFrame(Graphics2D g2, World world, Skin skin, int w, int h, double m, double cell) {
        g2.setStroke(new BasicStroke((float) Math.max(1.2, cell * 0.035)));
        g2.setColor(INK);
        g2.draw(new Rectangle2D.Double(0.6, 0.6, w - 1.2, h - 1.2));
        g2.draw(new Rectangle2D.Double(m, m, w - 2 * m, h - 2 * m));
        if (world == World.JUNGLE) {
            // The logs of the frame: a line across it at every square.
            g2.setColor(c(0x6B4526));
            for (double at = m + cell / 2; at < w - m; at += cell) {
                g2.draw(new Line2D.Double(at, 1, at, m - 1));
                g2.draw(new Line2D.Double(at, h - m + 1, at, h - 1));
                g2.draw(new Line2D.Double(1, at, m - 1, at));
                g2.draw(new Line2D.Double(w - m + 1, at, w - 1, at));
            }
        } else if (world == World.HAIFA) {
            // The stones of the frame: a line across it every square and a half.
            g2.setColor(c(0xCDBFA3));
            for (double at = m + cell * 0.75; at < w - m; at += cell * 1.5) {
                g2.draw(new Line2D.Double(at, 1, at, m - 1));
                g2.draw(new Line2D.Double(at, h - m + 1, at, h - 1));
                g2.draw(new Line2D.Double(1, at, m - 1, at));
                g2.draw(new Line2D.Double(w - m + 1, at, w - 1, at));
            }
        } else if (world == World.COMIC) {
            // A second ink line and a red line inside it.
            g2.setColor(c(0xEF4444));
            g2.setStroke(new BasicStroke((float) (cell * 0.09)));
            g2.draw(new Rectangle2D.Double(m * 0.5, m * 0.5, w - m, h - m));
        }
        if (skin.rim() != null) {
            g2.setColor(skin.rim());
            g2.setStroke(new BasicStroke((float) Math.max(1.4, cell * 0.05)));
            g2.draw(new Rectangle2D.Double(m * 0.5, m * 0.5, w - m, h - m));
        }
    }

    private static void paintTile(Graphics2D g2, World world, Skin skin, Rectangle2D r, double cell, int col, int row,
                                  Random pick) {
        g2.setColor(skin.tileGround());
        g2.fill(r);
        double inset = cell * (world == World.LAVA ? 0.1 : 0.08);
        Rectangle2D tile = new Rectangle2D.Double(r.getX() + inset, r.getY() + inset, r.getWidth() - 2 * inset,
                r.getHeight() - 2 * inset);
        g2.setColor(skin.tiles()[pick.nextInt(skin.tiles().length)]);
        g2.fill(tile);
        Color edge = world == World.NIGHT ? cs(0xF472B6, 0xA78BFA, 0x38BDF8)[(col + row) % 3] : skin.tileEdge();
        g2.setColor(edge);
        g2.setStroke(new BasicStroke((float) Math.max(1, cell * (world == World.COMIC ? 0.05 : 0.03))));
        g2.draw(tile);
        double x = r.getX();
        double y = r.getY();
        switch (world) {
            case JUNGLE -> {
                // Moss on some of the stones.
                if (pick.nextDouble() < 0.45) {
                    g2.setColor(c(0x7FB56A));
                    double d = cell * 0.26;
                    g2.fill(new Ellipse2D.Double(x + cell * (0.25 + 0.4 * pick.nextDouble()) - d / 2,
                            y + cell * (0.3 + 0.35 * pick.nextDouble()) - d / 2, d, d));
                }
            }
            case SPACE -> {
                g2.setColor(Theme.alpha(c(0x67E8F9), 0.8));
                double d = cell * 0.14;
                g2.fill(new Ellipse2D.Double(r.getCenterX() - d / 2, r.getCenterY() - d / 2, d, d));
            }
            case HAIFA -> {
                g2.setColor(c(0xD6CAB0));
                if (pick.nextBoolean()) {
                    g2.draw(new Line2D.Double(r.getCenterX(), y + cell * 0.14, r.getCenterX(), y + cell * 0.86));
                } else {
                    g2.draw(new Line2D.Double(x + cell * 0.14, r.getCenterY(), x + cell * 0.86, r.getCenterY()));
                }
            }
            case NIGHT -> {
                if ((col * 3 + row) % 4 == 0) {
                    g2.setColor(Theme.alpha(edge, 0.75));
                    double d = cell * 0.2;
                    g2.fill(new Ellipse2D.Double(r.getCenterX() - d / 2, r.getCenterY() - d / 2, d, d));
                }
            }
            case COMIC -> {
                // A small corner in light blue, as on a page of a comic.
                Path2D corner = new Path2D.Double();
                corner.moveTo(x + cell * 0.62, y + cell * 0.9);
                corner.lineTo(x + cell * 0.9, y + cell * 0.9);
                corner.lineTo(x + cell * 0.9, y + cell * 0.62);
                corner.closePath();
                g2.setColor(c(0xCFE8FF));
                g2.fill(corner);
            }
            case CODE -> {
                // The key cap and its letter.
                Rectangle2D cap = new Rectangle2D.Double(x + cell * 0.17, y + cell * 0.13, cell * 0.66, cell * 0.61);
                g2.setColor(c(0x334155));
                g2.fill(cap);
                g2.setColor(c(0x475569));
                g2.draw(cap);
                String keys = "QWERTYUIOPASDFGHJKLZXCVBNM0123456789";
                String letter = String.valueOf(keys.charAt(pick.nextInt(keys.length())));
                g2.setFont(new Font(Font.MONOSPACED, Font.BOLD, (int) Math.max(8, Math.round(cell * 0.36))));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(c(0x86EFAC));
                g2.drawString(letter, (float) (r.getCenterX() - fm.stringWidth(letter) / 2.0),
                        (float) (y + cell * 0.6));
            }
            case REEF -> {
                if (pick.nextBoolean()) {
                    g2.setColor(c(0x5BA7BF));
                    double d = cell * 0.14;
                    g2.draw(new Ellipse2D.Double(x + cell * (0.3 + 0.4 * pick.nextDouble()) - d / 2,
                            y + cell * (0.3 + 0.4 * pick.nextDouble()) - d / 2, d, d));
                }
            }
            case LAVA -> {
                g2.setColor(c(0x5A4747));
                g2.draw(new Line2D.Double(x + cell * 0.2, y + cell * (0.25 + 0.4 * pick.nextDouble()), x + cell * 0.55,
                        y + cell * 0.5));
            }
            case FROZEN -> {
                if (pick.nextDouble() < 0.6) {
                    g2.setColor(c(0xBFE6FA));
                    g2.draw(new Line2D.Double(x + cell * 0.22, y + cell * 0.7, x + cell * 0.5, y + cell * 0.3));
                }
            }
            default -> {
            }
        }
    }

    private static void paintStar(Graphics2D g2, double cx, double cy, double outer) {
        Path2D star = new Path2D.Double();
        for (int i = 0; i < 10; i++) {
            double radius = i % 2 == 0 ? outer : outer * 0.45;
            double angle = -Math.PI / 2 + i * Math.PI / 5;
            if (i == 0) {
                star.moveTo(cx + radius * Math.cos(angle), cy + radius * Math.sin(angle));
            } else {
                star.lineTo(cx + radius * Math.cos(angle), cy + radius * Math.sin(angle));
            }
        }
        star.closePath();
        g2.setPaint(new GradientPaint((float) cx, (float) (cy - outer), Theme.mix(Theme.starColor(), Color.WHITE, 0.45),
                (float) cx, (float) (cy + outer), Theme.starColor()));
        g2.fill(star);
        g2.setColor(Theme.mix(Theme.starColor(), Color.BLACK, 0.7));
        g2.setStroke(new BasicStroke(1f));
        g2.draw(star);
    }

    /** An eight-sided shape inside a rectangle given in shares of a castle. */
    private static Path2D eight(Rectangle2D r, double l, double t, double rr, double b, double cut) {
        double u = r.getWidth() / 6;
        double v = r.getHeight() / 6;
        double[][] at = {{l + cut, t}, {rr - cut, t}, {rr, t + cut}, {rr, b - cut}, {rr - cut, b}, {l + cut, b},
                {l, b - cut}, {l, t + cut}};
        Path2D shape = new Path2D.Double();
        for (int i = 0; i < at.length; i++) {
            double x = r.getX() + at[i][0] * u;
            double y = r.getY() + at[i][1] * v;
            if (i == 0) {
                shape.moveTo(x, y);
            } else {
                shape.lineTo(x, y);
            }
        }
        shape.closePath();
        return shape;
    }

    private static Rectangle2D part(Rectangle2D r, double l, double t, double rr, double b) {
        double u = r.getWidth() / 6;
        double v = r.getHeight() / 6;
        return new Rectangle2D.Double(r.getX() + l * u, r.getY() + t * v, (rr - l) * u, (b - t) * v);
    }

    /**
     * Paints the floor of one castle in a world: the floor, the places of the four panthers and the name of the
     * player. A castle is measured in six parts each way, as in the pictures of the worlds.
     */
    private static void paintCastle(Graphics2D g2, World world, Skin skin, Rectangle2D r, double cell, Color player,
                                    String name, List<Point2D> slots, boolean raised) {
        Color col = player == null ? c(0x9CA3AF) : player;
        float line = (float) Math.max(1, cell * 0.035);
        g2.setColor(world == World.COMIC ? light(col, 0.72) : skin.castleFloor());
        g2.fill(r);
        g2.setColor(skin.castleEdge());
        g2.setStroke(new BasicStroke(world == World.COMIC ? line * 1.6f : line));
        g2.draw(r);
        double pad = cell * 0.6;
        Color nameColor;
        Color padFill;
        Color padEdge;
        Color padInner;
        String shown = name;
        boolean mono = false;
        switch (world) {
            case JUNGLE -> {
                // A clearing of sand in the grass, with an uneven edge.
                Random rnd = new Random((long) (r.getX() * 7 + r.getY()));
                Path2D clearing = new Path2D.Double();
                for (int k = 0; k < 18; k++) {
                    double a = 2 * Math.PI * k / 18;
                    double x = r.getCenterX() + (2.45 + 0.25 * rnd.nextDouble()) * r.getWidth() / 6 * Math.cos(a);
                    double y = r.getCenterY() + r.getHeight() / 24 + (2.3 + 0.25 * rnd.nextDouble()) * r.getHeight() / 6
                            * Math.sin(a);
                    if (k == 0) {
                        clearing.moveTo(x, y);
                    } else {
                        clearing.lineTo(x, y);
                    }
                }
                clearing.closePath();
                g2.setColor(c(0xD2AE78));
                g2.fill(clearing);
                g2.setColor(c(0x9A7A48));
                g2.draw(clearing);
                nameColor = c(0x5B3A1C);
                padFill = c(0xB9BDAF);
                padEdge = c(0x6F7466);
                padInner = c(0xD3D7CB);
            }
            case SPACE -> {
                Path2D deck = eight(r, 0.7, 0.75, 5.3, 5.55, 0.8);
                g2.setColor(c(0x232E55));
                g2.fill(deck);
                g2.setColor(c(0x4A5C96));
                g2.draw(deck);
                g2.setColor(new Color(120, 150, 230, 56));
                for (double y : new double[]{1.9, 3.15, 4.4}) {
                    g2.draw(new Line2D.Double(r.getX() + 0.7 * r.getWidth() / 6, r.getY() + y * r.getHeight() / 6,
                            r.getX() + 5.3 * r.getWidth() / 6, r.getY() + y * r.getHeight() / 6));
                }
                g2.draw(new Line2D.Double(r.getCenterX(), r.getY() + 0.75 * r.getHeight() / 6, r.getCenterX(),
                        r.getY() + 5.55 * r.getHeight() / 6));
                nameColor = light(col, 0.55);
                padFill = Theme.alpha(col, 0.22);
                padEdge = col;
                padInner = null;
                shown = name.toUpperCase(Locale.ROOT);
            }
            case HAIFA -> {
                // The courtyard: paving stones, a lawn with two paths that cross, and the small building at the back.
                double u = r.getWidth() / 6;
                double v = r.getHeight() / 6;
                g2.setColor(c(0xD6CAB0));
                for (double y = 1.2; y < 5.8; y += .75) {
                    g2.draw(new Line2D.Double(r.getX() + .3 * u, r.getY() + y * v, r.getX() + 5.7 * u, r.getY() + y * v));
                }
                for (double x = .75; x < 5.8; x += .75) {
                    g2.draw(new Line2D.Double(r.getX() + x * u, r.getY() + .3 * v, r.getX() + x * u, r.getY() + 5.7 * v));
                }
                Path2D lawn = eight(r, 0.75, 1.75, 5.25, 5.35, 0.25);
                g2.setColor(c(0x86C96F));
                g2.fill(lawn);
                g2.setColor(c(0x5E9F4B));
                g2.draw(lawn);
                g2.setColor(c(0xEDE4CF));
                g2.fill(part(r, 2.7, 1.75, 3.3, 5.35));
                g2.fill(part(r, 0.75, 3.2, 5.25, 3.75));
                g2.setColor(c(0xB9AB8C));
                g2.draw(part(r, 2.7, 1.75, 3.3, 5.35));
                g2.draw(part(r, 0.75, 3.2, 5.25, 3.75));
                if (!raised) {
                    // The building seen from above: its roof with the color of the player.
                    g2.setColor(c(0xE5E7EB));
                    g2.fill(part(r, 1.25, .5, 4.75, 1.15));
                    g2.setColor(INK);
                    g2.draw(part(r, 1.25, .5, 4.75, 1.15));
                    g2.setColor(col);
                    g2.fill(part(r, 1.37, .6, 4.63, 1.05));
                    g2.setColor(INK);
                    g2.draw(part(r, 1.37, .6, 4.63, 1.05));
                }
                nameColor = c(0x5B4A2A);
                padFill = c(0xF7F1E2);
                padEdge = c(0xB9AB8C);
                padInner = light(col, 0.72);
            }
            case NIGHT -> {
                g2.setColor(c(0x221C52));
                g2.fill(part(r, 0.75, 1.7, 5.25, 5.5));
                g2.setColor(c(0x3A3378));
                g2.draw(part(r, 0.75, 1.7, 5.25, 5.5));
                // The yellow stripes at the front edge of the roof.
                g2.setColor(Theme.alpha(c(0xFDE047), 0.7));
                g2.setStroke(new BasicStroke(line * 1.5f));
                for (int k = 0; k < 8; k++) {
                    g2.draw(new Line2D.Double(r.getX() + (.95 + .5 * k) * r.getWidth() / 6, r.getY() + 5.5 * r.getHeight() / 6,
                            r.getX() + (1.25 + .5 * k) * r.getWidth() / 6, r.getY() + 5.2 * r.getHeight() / 6));
                }
                g2.setStroke(new BasicStroke(line));
                nameColor = light(col, 0.5);
                padFill = Theme.alpha(col, 0.2);
                padEdge = col;
                padInner = null;
                shown = name.toUpperCase(Locale.ROOT);
            }
            case COMIC -> {
                // Dots in the color of the player, as on a page of a comic.
                g2.setColor(Theme.alpha(col, 0.45));
                double d = cell * 0.17;
                for (int i = 0; i < 13; i++) {
                    for (int j = 0; j < 13; j++) {
                        g2.fill(new Ellipse2D.Double(r.getX() + (0.5 + 0.4 * i) * r.getWidth() / 6 - d / 2,
                                r.getY() + (0.5 + 0.4 * j) * r.getHeight() / 6 - d / 2, d, d));
                    }
                }
                nameColor = INK;
                padFill = Color.WHITE;
                padEdge = INK;
                padInner = light(col, 0.5);
                shown = name.toUpperCase(Locale.ROOT) + "!";
            }
            case CODE -> {
                // An editor window: the strip of the line numbers, the tab with the file, and lines of code.
                Color tone = light(col, 0.45);
                g2.setColor(c(0x1E293B));
                g2.fill(part(r, 0.3, 0.5, 1.0, 5.7));
                g2.fill(part(r, 1.0, 0.55, 3.9, 1.3));
                g2.setColor(tone);
                g2.draw(part(r, 1.0, 0.55, 3.9, 1.3));
                Random rnd = new Random((long) (r.getX() + 3 * r.getY()));
                double u = r.getWidth() / 6;
                double v = r.getHeight() / 6;
                g2.setFont(new Font(Font.MONOSPACED, Font.PLAIN, (int) Math.max(7, Math.round(cell * 0.26))));
                Color[] inks = {tone, c(0xF472B6), c(0xFDE047), c(0x94A3B8), tone};
                for (int k = 0; k < 9; k++) {
                    double y = 1.62 + 0.45 * k;
                    double x = 1.25 + (k % 4 == 1 || k % 4 == 2 ? 0.4 : 0);
                    g2.setColor(c(0x64748B));
                    String number = String.valueOf(k + 1);
                    g2.drawString(number, (float) (r.getX() + 0.65 * u - g2.getFontMetrics().stringWidth(number) / 2.0),
                            (float) (r.getY() + (y + 0.2) * v));
                    int words = 1 + rnd.nextInt(3);
                    for (int i = 0; i < words; i++) {
                        double w = 0.5 + 0.9 * rnd.nextDouble();
                        if (x + w > 5.5) {
                            break;
                        }
                        g2.setColor(Theme.alpha(inks[rnd.nextInt(inks.length)], 0.9));
                        g2.fill(new Rectangle2D.Double(r.getX() + x * u, r.getY() + y * v, w * u, 0.15 * v));
                        x += w + 0.18;
                    }
                }
                nameColor = tone;
                padFill = c(0x0F172A);
                padEdge = tone;
                padInner = Theme.alpha(col, 0.3);
                shown = name + ".java";
                mono = true;
            }
            case REEF -> {
                // Sand with ripples; the places of the panthers are open shells.
                g2.setColor(c(0xD2BC84));
                for (double y : new double[]{1.9, 2.9, 3.9, 4.9}) {
                    Path2D ripple = new Path2D.Double();
                    for (int i = 0; i < 9; i++) {
                        double px = r.getX() + (.6 + i * .6) * r.getWidth() / 6;
                        double py = r.getY() + (y + .08 * Math.sin(i * 1.7 + y)) * r.getHeight() / 6;
                        if (i == 0) {
                            ripple.moveTo(px, py);
                        } else {
                            ripple.lineTo(px, py);
                        }
                    }
                    g2.draw(ripple);
                }
                nameColor = c(0x7A5A22);
                padFill = c(0xFFF7E6);
                padEdge = c(0xB79E63);
                padInner = light(col, 0.5);
                shown = name.toUpperCase(Locale.ROOT);
            }
            case LAVA -> {
                Path2D rock = eight(r, 0.55, 0.9, 5.45, 5.4, 0.25);
                g2.setColor(c(0x2F2323));
                g2.fill(rock);
                g2.setColor(c(0x1C1212));
                g2.draw(rock);
                // Cracks with lava in the rock.
                g2.setColor(Theme.alpha(c(0xF97316), 0.8));
                g2.setStroke(new BasicStroke(line * 1.2f));
                for (double[] crack : new double[][]{{1.1, 1.7}, {3.6, 2.9}, {1.6, 4.6}, {4.2, 4.7}, {2.6, 1.9}}) {
                    g2.draw(new Line2D.Double(r.getX() + crack[0] * r.getWidth() / 6, r.getY() + crack[1] * r.getHeight() / 6,
                            r.getX() + (crack[0] + .7) * r.getWidth() / 6, r.getY() + (crack[1] + .35) * r.getHeight() / 6));
                }
                g2.setStroke(new BasicStroke(line));
                nameColor = light(col, 0.5);
                padFill = c(0x463636);
                padEdge = light(col, 0.4);
                padInner = null;
                shown = name.toUpperCase(Locale.ROOT);
            }
            default -> {
                // Frozen Den: a rink of clear ice.
                Path2D rink = eight(r, 0.7, 1.75, 5.3, 5.4, 0.3);
                g2.setColor(c(0xCBEAFA));
                g2.fill(rink);
                g2.setColor(c(0x7FBFE0));
                g2.draw(rink);
                // The marks of skates on the rink.
                g2.setColor(Theme.alpha(Color.WHITE, 0.9));
                g2.setStroke(new BasicStroke(line * 1.4f));
                for (double[] mark : new double[][]{{1.2, 2.9}, {3.4, 4.9}, {4.0, 2.7}, {1.5, 5.0}}) {
                    g2.draw(new Line2D.Double(r.getX() + mark[0] * r.getWidth() / 6, r.getY() + mark[1] * r.getHeight() / 6,
                            r.getX() + (mark[0] + .9) * r.getWidth() / 6, r.getY() + (mark[1] - .5) * r.getHeight() / 6));
                }
                g2.setStroke(new BasicStroke(line));
                // Dark letters with a touch of the player's color: the frozen ground is pale.
                nameColor = Theme.mix(c(0x0B2E4A), Theme.mix(c(0x1E5A82), col, 0.65), 0.6);
                padFill = c(0xEAF7FF);
                padEdge = col;
                padInner = light(col, 0.78);
                shown = name.toUpperCase(Locale.ROOT);
            }
        }
        if (!raised) {
            paintWallBand(g2, world, skin, r, cell, player);
        }
        // The four places of the panthers.
        for (Point2D slot : slots) {
            Ellipse2D ring = new Ellipse2D.Double(slot.getX() - pad, slot.getY() - pad, 2 * pad, 2 * pad);
            g2.setColor(padFill);
            g2.fill(ring);
            g2.setColor(padEdge);
            g2.setStroke(new BasicStroke(world == World.CODE ? line : line * 1.3f, BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_ROUND, 10f, world == World.CODE ? new float[]{5f, 3f} : null, 0f));
            g2.draw(ring);
            g2.setStroke(new BasicStroke(line));
            double in = pad * 0.62;
            if (padInner != null) {
                g2.setColor(padInner);
                g2.fill(new Ellipse2D.Double(slot.getX() - in, slot.getY() - in, 2 * in, 2 * in));
            } else {
                g2.setColor(light(col, 0.45));
                g2.setStroke(new BasicStroke(line * 0.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                        new float[]{3f, 3f}, 0f));
                g2.draw(new Ellipse2D.Double(slot.getX() - in * 0.9, slot.getY() - in * 0.9, 1.8 * in, 1.8 * in));
                g2.setStroke(new BasicStroke(line));
            }
        }
        if (raised && (world == World.HAIFA || world == World.NIGHT || world == World.COMIC)) {
            // In the 3D view of these worlds the name stands on a sign of the castle.
            return;
        }
        // The name of the player on the floor, behind the upper places.
        float size = (float) Math.max(11, cell * (mono ? 0.4 : 0.52));
        Font font = mono ? new Font(Font.MONOSPACED, Font.BOLD, Math.round(size)) : Theme.Fonts.comicFont(size, shown);
        // In the Code world the name stands on the tab of its file and never reaches past it.
        g2.setFont(world == World.CODE ? Theme.Fonts.fit(g2, shown, font, r.getWidth() * 2.6 / 6, 5)
                : Theme.Fonts.fit(g2, shown, font, r.getWidth() * 0.62, 9));
        FontMetrics fm = g2.getFontMetrics();
        double baseline = r.getY() + (world == World.CODE ? 1.14 : world == World.HAIFA ? 1.55 : 1.42) * r.getHeight() / 6;
        double x = world == World.CODE ? r.getX() + 2.45 * r.getWidth() / 6 - fm.stringWidth(shown) / 2.0
                : r.getCenterX() - fm.stringWidth(shown) / 2.0;
        // Every name stands on a thin edge of the opposite tone, so it can be read on the ground of every world:
        // dark letters on a light edge, light letters on a dark one. The comic world keeps its thick white edge.
        double tone = (0.299 * nameColor.getRed() + 0.587 * nameColor.getGreen() + 0.114 * nameColor.getBlue()) / 255;
        int reach = world == World.COMIC ? 2 : 1;
        g2.setColor(world == World.COMIC ? Color.WHITE : tone < 0.55 ? new Color(255, 255, 255, 150)
                : new Color(16, 12, 34, 170));
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dy = -reach; dy <= reach; dy++) {
                if (dx != 0 || dy != 0) {
                    g2.drawString(shown, (float) x + dx, (float) baseline + dy);
                }
            }
        }
        g2.setColor(nameColor);
        g2.drawString(shown, (float) x, (float) baseline);
    }

    /**
     * Paints the wall of a castle as it looks from above: a band along the edge of the castle, with the gate open in
     * the middle of the front. On the 3D board the standing wall is built on this band.
     */
    private static void paintWallBand(Graphics2D g2, World world, Skin skin, Rectangle2D r, double cell, Color player) {
        Color[] colors = wall(world, player);
        double in = BoardPanel.Scenery.WALL_INSET * cell;
        double k = BoardPanel.Scenery.WALL_THICKNESS * cell;
        double l = r.getX() + in;
        double t = r.getY() + in;
        double rr = r.getMaxX() - in;
        double b = r.getMaxY() - in;
        double gate = skin.gate() ? (rr - l) * 0.135 : 0;
        double mid = (l + rr) / 2;
        List<Rectangle2D> parts = new ArrayList<>();
        parts.add(new Rectangle2D.Double(l, t, rr - l, k));
        parts.add(new Rectangle2D.Double(l, t + k, k, b - t - 2 * k));
        parts.add(new Rectangle2D.Double(rr - k, t + k, k, b - t - 2 * k));
        if (gate > 0) {
            parts.add(new Rectangle2D.Double(l, b - k, mid - gate - l, k));
            parts.add(new Rectangle2D.Double(mid + gate, b - k, rr - mid - gate, k));
        } else {
            parts.add(new Rectangle2D.Double(l, b - k, rr - l, k));
        }
        g2.setStroke(new BasicStroke((float) Math.max(1, cell * 0.03)));
        for (Rectangle2D part : parts) {
            g2.setColor(colors[0]);
            g2.fill(part);
            g2.setColor(world == World.COMIC ? INK : colors[1]);
            g2.draw(part);
            // The pieces of the wall: a line across it at every half square.
            boolean across = part.getWidth() >= part.getHeight();
            double length = across ? part.getWidth() : part.getHeight();
            for (double at = cell / 2; at < length - 1; at += cell / 2) {
                if (across) {
                    g2.draw(new Line2D.Double(part.getX() + at, part.getY(), part.getX() + at, part.getMaxY()));
                } else {
                    g2.draw(new Line2D.Double(part.getX(), part.getY() + at, part.getMaxX(), part.getY() + at));
                }
            }
        }
    }

    // ------------------------------------------------------------------ around the board

    /**
     * @param cols  how many squares the board is wide
     * @param rows  how many squares it is high
     * @param world a world other than Classic
     * @return the outline of the piece of ground the board stands on, in board units, around the board
     */
    static List<double[]> island(int cols, int rows, World world) {
        Skin skin = skin(world);
        List<double[]> outline = new ArrayList<>();
        double cx = cols / 2.0;
        double cy = rows / 2.0;
        if (skin.round()) {
            Random rnd = new Random(world.ordinal() * 7L + 3);
            int n = 32;
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * k / n;
                double wobble = 1 + 0.9 * (rnd.nextDouble() - 0.5) / 4;
                double cos = Math.cos(a);
                double sin = Math.sin(a);
                outline.add(new double[]{cx + (cx + 2.0) * wobble * Math.signum(cos) * Math.pow(Math.abs(cos), 0.42),
                        cy + (cy + 2.0) * wobble * Math.signum(sin) * Math.pow(Math.abs(sin), 0.42)});
            }
            return outline;
        }
        double m = 1.9;
        double cut = world == World.SPACE ? 2.4 : world == World.COMIC ? 0 : 0.8;
        double l = -m;
        double t = -m;
        double r = cols + m;
        double b = rows + m + (world == World.HAIFA ? 0.4 : 0);
        if (cut == 0) {
            outline.add(new double[]{l, t});
            outline.add(new double[]{r, t});
            outline.add(new double[]{r, b});
            outline.add(new double[]{l, b});
        } else {
            double[][] at = {{l + cut, t}, {r - cut, t}, {r, t + cut}, {r, b - cut}, {r - cut, b}, {l + cut, b},
                    {l, b - cut}, {l, t + cut}};
            outline.addAll(List.of(at));
        }
        return outline;
    }

    /**
     * Paints the piece of ground the board stands on, under the board: its sides in the 3D view, then its top.
     *
     * @param g2     where to paint
     * @param p      places a point of the board on the screen
     * @param cols   how many squares the board is wide
     * @param rows   how many squares it is high
     * @param world  a world other than Classic
     * @param raised {@code true} in the 3D view, where the ground has sides
     * @param z      the height of its top, under the body of the board
     */
    static void paintIsland(Graphics2D g2, BoardPanel.Home.Projection p, int cols, int rows, World world,
                            boolean raised, double z) {
        Skin skin = skin(world);
        List<double[]> outline = island(cols, rows, world);
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int n = outline.size();
        if (raised) {
            double deep = world == World.NIGHT ? 4.2 : world == World.SPACE ? 0.7 : world == World.CODE ? 0.4 : 1.7;
            Random rnd = new Random(world.ordinal() + 11L);
            double[] low = new double[n];
            for (int i = 0; i < n; i++) {
                low[i] = skin.round() ? deep * (0.7 + 0.6 * rnd.nextDouble()) : deep;
            }
            // Every side; the top is painted after them and covers the ones at the back.
            for (int i = 0; i < n; i++) {
                double[] a = outline.get(i);
                double[] b = outline.get((i + 1) % n);
                Point2D ta = p.at(a[0], a[1], z);
                Point2D tb = p.at(b[0], b[1], z);
                Point2D la = p.at(a[0], a[1], z - low[i]);
                Point2D lb = p.at(b[0], b[1], z - low[(i + 1) % n]);
                if (ta == null || tb == null || la == null || lb == null) {
                    continue;
                }
                Path2D side = new Path2D.Double();
                side.moveTo(ta.getX(), ta.getY());
                side.lineTo(tb.getX(), tb.getY());
                side.lineTo(lb.getX(), lb.getY());
                side.lineTo(la.getX(), la.getY());
                side.closePath();
                g.setColor(skin.islandSide());
                g.fill(side);
                g.setColor(INK);
                g.draw(side);
            }
        }
        Path2D top = new Path2D.Double();
        for (int i = 0; i < n; i++) {
            Point2D at = p.at(outline.get(i)[0], outline.get(i)[1], z);
            if (at == null) {
                g.dispose();
                return;
            }
            if (i == 0) {
                top.moveTo(at.getX(), at.getY());
            } else {
                top.lineTo(at.getX(), at.getY());
            }
        }
        top.closePath();
        g.setColor(skin.islandTop());
        g.fill(top);
        g.setColor(INK);
        g.draw(top);
        if (skin.rim() != null && !skin.round()) {
            g.setColor(Theme.alpha(skin.rim(), 0.8));
            g.setStroke(new BasicStroke(2.4f));
            g.draw(top);
        }
        g.dispose();
    }

    /**
     * Paints what is behind the board in a world: the ground of the flat view, or the sky and the far things of the
     * 3D view.
     *
     * @param g2     where to paint
     * @param w      the width of the board's part of the screen
     * @param h      its height
     * @param world  a world other than Classic
     * @param raised {@code true} in the 3D view
     */
    static void paintBackdrop(Graphics2D g2, int w, int h, World world, boolean raised) {
        Skin skin = skin(world);
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(new RoundRectangle2D.Double(0, 0, w, h, 26, 26));
        if (!raised) {
            g.setColor(skin.ground());
            g.fillRect(0, 0, w, h);
            g.dispose();
            return;
        }
        g.setPaint(new GradientPaint(0, 0, skin.skyTop(), 0, h, skin.skyBottom()));
        g.fillRect(0, 0, w, h);
        Random rnd = new Random(world.ordinal() * 31L + 7);
        double horizon = h * 0.36;
        switch (world) {
            case JUNGLE -> {
                hills(g, w, h, horizon, c(0x3FA35B), c(0x2F8F4B), rnd);
                g.setColor(c(0x2F8F4B));
                g.fillRect(0, (int) (horizon + h * 0.08), w, h);
            }
            case SPACE -> {
                stars(g, w, h, rnd, 150, Color.WHITE);
                // A planet with a ring.
                double r = Math.min(w, h) * 0.06;
                double px = w * 0.16;
                double py = h * 0.14;
                g.setColor(c(0xF59E0B));
                g.fill(new Ellipse2D.Double(px - r, py - r, 2 * r, 2 * r));
                g.setColor(c(0xFDE68A));
                g.setStroke(new BasicStroke(3f));
                g.draw(new Ellipse2D.Double(px - r * 1.8, py - r * 0.45, r * 3.6, r * 0.9));
                g.setColor(c(0xE5E7EB));
                g.fill(new Ellipse2D.Double(w * 0.52, h * 0.07, r * 0.5, r * 0.5));
            }
            case HAIFA -> {
                hills(g, w, h, horizon, c(0x9BD08A), c(0x8CC878), rnd);
                g.setColor(c(0x8CC878));
                g.fillRect(0, (int) (horizon + h * 0.08), w, h);
                // Clouds.
                g.setColor(Color.WHITE);
                for (double[] cloud : new double[][]{{0.2, 0.1}, {0.62, 0.16}, {0.85, 0.08}}) {
                    for (int k = 0; k < 3; k++) {
                        g.fill(new Ellipse2D.Double(w * cloud[0] + k * 22 - 20, h * cloud[1] - (k == 1 ? 9 : 0), 44, 26));
                    }
                }
            }
            case NIGHT -> {
                stars(g, w, h * 0.5, rnd, 70, c(0xE9D5FF));
                skyline(g, w, h, horizon + h * 0.1, c(0x15102E), c(0xFDE68A), rnd, false);
            }
            case COMIC -> {
                skyline(g, w, h, horizon + h * 0.06, c(0xB9A6F0), INK, rnd, true);
                // Dots over the lower part, as on a page of a comic.
                g.setColor(new Color(36, 32, 58, 34));
                for (double y = horizon + h * 0.1; y < h; y += 16) {
                    for (double x = (y % 32 == 0 ? 0 : 8); x < w; x += 16) {
                        g.fill(new Ellipse2D.Double(x, y, 4, 4));
                    }
                }
            }
            case CODE -> {
                // Lines of code in the dark, in dim green.
                g.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
                String[] lines = {"class Panther {", "  roll();", "  move(panther);", "  if (six) rollAgain();", "}",
                        "void chomp() {", "  sendHome(other);", "}", "git commit", "while (!home) {", "  step++;", "}"};
                for (int i = 0; i < 46; i++) {
                    g.setColor(new Color(34, 197, 94, 40 + rnd.nextInt(70)));
                    g.drawString(lines[rnd.nextInt(lines.length)], rnd.nextInt(Math.max(1, w - 60)),
                            20 + rnd.nextInt(Math.max(1, h - 30)));
                }
            }
            case REEF -> {
                // Beams of light from above, far rocks, bubbles.
                for (double[] beam : new double[][]{{0.12, 0.06}, {0.36, 0.1}, {0.62, 0.05}, {0.84, 0.09}}) {
                    Path2D light = new Path2D.Double();
                    light.moveTo(w * beam[0], 0);
                    light.lineTo(w * (beam[0] + beam[1]), 0);
                    light.lineTo(w * (beam[0] + beam[1]) + 150, h);
                    light.lineTo(w * beam[0] - 60, h);
                    light.closePath();
                    g.setColor(new Color(125, 211, 252, 26));
                    g.fill(light);
                }
                hills(g, w, h, horizon - h * 0.08, c(0x0E4A73), c(0x082C47), rnd);
                g.setColor(new Color(186, 230, 253, 170));
                g.setStroke(new BasicStroke(2f));
                for (int i = 0; i < 50; i++) {
                    double d = 4 + rnd.nextInt(10);
                    g.draw(new Ellipse2D.Double(rnd.nextInt(Math.max(1, w)), rnd.nextInt(Math.max(1, h)), d, d));
                }
            }
            case LAVA -> {
                // Volcanoes on the horizon and a glow under them.
                for (double[] cone : new double[][]{{0.22, 0.2, 0.3}, {0.7, 0.26, 0.36}}) {
                    Path2D mountain = new Path2D.Double();
                    mountain.moveTo(w * (cone[0] - cone[2] / 2), horizon + h * 0.14);
                    mountain.lineTo(w * (cone[0] - 0.03), horizon + h * 0.14 - h * cone[1]);
                    mountain.lineTo(w * (cone[0] + 0.03), horizon + h * 0.14 - h * cone[1]);
                    mountain.lineTo(w * (cone[0] + cone[2] / 2), horizon + h * 0.14);
                    mountain.closePath();
                    g.setColor(c(0x2A1414));
                    g.fill(mountain);
                    g.setColor(c(0xFB923C));
                    g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Double(w * cone[0], horizon + h * 0.14 - h * cone[1], w * (cone[0] - 0.02),
                            horizon + h * 0.14 - h * cone[1] * 0.45));
                }
                g.setPaint(new GradientPaint(0, (float) (horizon + h * 0.14), c(0x7C2D12), 0, h, c(0xF97316)));
                g.fillRect(0, (int) (horizon + h * 0.14), w, h);
            }
            default -> {
                // Frozen Den: the northern lights and white mountains.
                for (int band = 0; band < 3; band++) {
                    Path2D lights = new Path2D.Double();
                    double y0 = h * (0.06 + 0.07 * band);
                    lights.moveTo(0, y0);
                    for (int x = 0; x <= w; x += 40) {
                        lights.lineTo(x, y0 + 16 * Math.sin(x / 90.0 + band * 1.7));
                    }
                    lights.lineTo(w, y0 + 46);
                    lights.lineTo(0, y0 + 46);
                    lights.closePath();
                    g.setColor(new Color(band == 1 ? 0x67E8F9 : 0x86EFAC, false));
                    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.22f));
                    g.fill(lights);
                }
                g.setComposite(AlphaComposite.SrcOver);
                for (double[] peak : new double[][]{{0.1, 0.2}, {0.3, 0.14}, {0.52, 0.22}, {0.74, 0.15}, {0.93, 0.19}}) {
                    Path2D mountain = new Path2D.Double();
                    mountain.moveTo(w * (peak[0] - 0.16), horizon + h * 0.1);
                    mountain.lineTo(w * peak[0], horizon + h * 0.1 - h * peak[1]);
                    mountain.lineTo(w * (peak[0] + 0.16), horizon + h * 0.1);
                    mountain.closePath();
                    g.setColor(c(0xEAF6FF));
                    g.fill(mountain);
                    g.setColor(c(0x9CCDE6));
                    g.setStroke(new BasicStroke(1.5f));
                    g.draw(mountain);
                }
                g.setColor(c(0x2E7FB5));
                g.fillRect(0, (int) (horizon + h * 0.1), w, h);
            }
        }
        g.dispose();
    }

    private static void hills(Graphics2D g, int w, int h, double horizon, Color far, Color near, Random rnd) {
        for (int layer = 0; layer < 2; layer++) {
            Path2D hill = new Path2D.Double();
            double base = horizon + h * 0.05 * layer;
            hill.moveTo(0, h);
            hill.lineTo(0, base);
            for (int x = 0; x <= w + 80; x += 80) {
                hill.quadTo(x - 40, base - 26 - rnd.nextInt(30), x, base - rnd.nextInt(16));
            }
            hill.lineTo(w, h);
            hill.closePath();
            g.setColor(layer == 0 ? far : near);
            g.fill(hill);
        }
    }

    private static void stars(Graphics2D g, double w, double h, Random rnd, int count, Color color) {
        for (int i = 0; i < count; i++) {
            double d = 1 + rnd.nextInt(3);
            g.setColor(Theme.alpha(color, 0.4 + 0.6 * rnd.nextDouble()));
            g.fill(new Ellipse2D.Double(rnd.nextDouble() * w, rnd.nextDouble() * h, d, d));
        }
    }

    private static void skyline(Graphics2D g, int w, int h, double base, Color body, Color windows, Random rnd,
                                boolean drawn) {
        Color[] faces = {c(0xF9A8D4), c(0x93C5FD), c(0xC4B5FD), c(0x86EFAC), c(0xFDBA74)};
        for (double x = 0; x < w; ) {
            double wide = 30 + rnd.nextInt(50);
            double tall = 40 + rnd.nextInt((int) Math.max(1, h * 0.2));
            Rectangle2D tower = new Rectangle2D.Double(x, base - tall, wide, tall + h);
            g.setColor(drawn ? faces[rnd.nextInt(faces.length)] : body);
            g.fill(tower);
            if (drawn) {
                g.setColor(INK);
                g.setStroke(new BasicStroke(2f));
                g.draw(tower);
            }
            g.setColor(drawn ? Theme.alpha(Color.WHITE, 0.8) : Theme.alpha(windows, 0.75));
            for (double wy = base - tall + 8; wy < base - 6; wy += 12) {
                for (double wx = x + 6; wx < x + wide - 8; wx += 10) {
                    if (rnd.nextDouble() < 0.45) {
                        g.fill(new Rectangle2D.Double(wx, wy, 5, 6));
                    }
                }
            }
            x += wide + (drawn ? 0 : 3);
        }
        g.setColor(drawn ? c(0xDFF1FF) : dark(body, 0.2));
        g.fillRect(0, (int) base, w, h);
    }

    // ------------------------------------------------------------------ the weather

    /**
     * Paints the weather behind the board: nothing of it is drawn over the board or the panthers, because the board
     * is painted after it.
     *
     * @param g2      where to paint
     * @param w       the width of the board's part of the screen
     * @param h       its height
     * @param kind    the weather
     * @param seconds the time, for the fall of the drops and the flakes
     */
    static void paintWeather(Graphics2D g2, int w, int h, Weather kind, double seconds) {
        paintWeather(g2, w, h, kind, seconds, null);
    }

    /** How many rings of puddles lie along the two edges beside a board seen from above. */
    private static final int EDGE_RINGS = 46;

    /**
     * A ring of a puddle beside a board seen from above.
     *
     * @param shape the ring
     * @param alpha how strong it is painted, 0 to 255: a ring fades as it grows
     */
    record EdgeRing(Ellipse2D shape, int alpha) {
    }

    /**
     * The rings of the puddles around a board seen from above. The ground shows there only as a narrow edge at the
     * two sides of the board, so the rings are as small as that edge asks: every one of them is whole, and they lie
     * all along the edge.
     *
     * @param w       the width of the picture
     * @param h       the height of the picture
     * @param seconds the time, which makes the rings grow and fade
     * @param covered what the board covers of the picture
     * @return the rings to paint now
     */
    static List<EdgeRing> edgeRings(int w, int h, double seconds, java.awt.geom.Rectangle2D covered) {
        List<EdgeRing> rings = new ArrayList<>();
        Random rnd = new Random(23);
        double left = covered.getMinX();
        double right = w - covered.getMaxX();
        for (int i = 0; i < EDGE_RINGS; i++) {
            double phase = (seconds * 1.4 + rnd.nextDouble()) % 1.0;
            boolean atLeft = rnd.nextBoolean();
            double edge = atLeft ? left : right;
            // The widest ring that still has a little room at both of its sides.
            double most = Math.max(3, edge / 2 - 3.5);
            double rx = most * (0.35 + 0.65 * phase);
            double room = Math.max(0, edge - 2 * most - 6);
            double x = (atLeft ? 0 : covered.getMaxX()) + 3 + most + room * rnd.nextDouble();
            double y = h * (0.03 + 0.95 * rnd.nextDouble());
            Ellipse2D ring = new Ellipse2D.Double(x - rx, y - rx * 0.42, 2 * rx, rx * 0.84);
            if (whole(ring, w, h, covered)) {
                rings.add(new EdgeRing(ring, (int) (170 * (1 - phase))));
            }
        }
        return rings;
    }

    /**
     * Paints the weather around a board that is seen from above. Such a board covers nearly all of its picture, so
     * only a narrow edge of the weather shows: every drop, flake and ring that the board would cut is left out, and
     * what shows around the board is whole.
     *
     * @param g2      the graphics
     * @param w       the width of the picture
     * @param h       the height of the picture
     * @param kind    the weather
     * @param seconds the time, which moves the drops and the flakes
     * @param covered what the board covers of the picture, or {@code null} for a board in 3D, which has the sky
     *                around it
     */
    static void paintWeather(Graphics2D g2, int w, int h, Weather kind, double seconds,
                             java.awt.geom.Rectangle2D covered) {
        if (kind == Weather.OFF) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(new RoundRectangle2D.Double(0, 0, w, h, 26, 26));
        Random rnd = new Random(17);
        if (kind == Weather.SNOW) {
            g.setColor(new Color(255, 255, 255, 36));
            g.fillRect(0, 0, w, h);
            for (int i = 0; i < 130 * (covered == null ? 1 : 4); i++) {
                double speed = 22 + rnd.nextInt(30);
                double x = (rnd.nextDouble() * w + 14 * Math.sin(seconds * 0.8 + i)) % w;
                double y = (rnd.nextDouble() * h + seconds * speed) % h;
                double d = 2.5 + rnd.nextInt(4);
                g.setColor(new Color(255, 255, 255, 170 + rnd.nextInt(80)));
                Ellipse2D flake = new Ellipse2D.Double(x, y, d, d);
                if (whole(flake, w, h, covered)) {
                    g.fill(flake);
                }
            }
            g.dispose();
            return;
        }
        boolean storm = kind == Weather.STORM;
        // The gray tone of a rainy day, a light one: the picture under it keeps its colors.
        g.setColor(new Color(40, 50, 70, storm ? 60 : 38));
        g.fillRect(0, 0, w, h);
        double flash = storm ? flash(seconds) : 0;
        if (flash > 0) {
            paintBolt(g, w, h, seconds, flash);
        }
        // A small picture, as on a phone, has less room and less way to fall: fewer drops, and slower ones, so the
        // rain looks there as it does in a large picture.
        double small = Math.min(1, h / SMALL_PICTURE);
        double room = Math.min(1, (double) w * h / (SMALL_PICTURE * SMALL_PICTURE));
        // Around a board seen from above only a narrow edge shows: more drops fall, so it still reads as rain.
        int drops = (int) Math.round((storm ? 260 : 150) * (covered == null ? 1 : 4) * room);
        double slant = storm ? 0.32 : 0.16;
        g.setStroke(new BasicStroke(storm ? 1.8f : 1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < drops; i++) {
            double speed = ((storm ? 620 : 420) + rnd.nextInt(160)) * small;
            double length = (12 + rnd.nextInt(14)) * Math.max(0.7, small);
            double y = (rnd.nextDouble() * h + seconds * speed) % (h + 40) - 20;
            double x = (rnd.nextDouble() * (w + 120) - 60 - y * slant + w) % (w + 120) - 60;
            g.setColor(new Color(200, 225, 255, 90 + rnd.nextInt(90)));
            Line2D drop = new Line2D.Double(x, y, x - length * slant, y + length);
            if (whole(drop, w, h, covered)) {
                g.draw(drop);
            }
        }
        g.setStroke(new BasicStroke(1.3f));
        if (covered != null) {
            for (EdgeRing ring : edgeRings(w, h, seconds, covered)) {
                g.setColor(new Color(220, 235, 255, ring.alpha()));
                g.draw(ring.shape());
            }
            g.dispose();
            return;
        }
        // Rings in the puddles on the ground in front of the board.
        for (int i = 0; i < 14; i++) {
            double phase = (seconds * 1.4 + rnd.nextDouble()) % 1.0;
            double rx = 6 + 18 * phase;
            double x = rnd.nextDouble() * w;
            double y = h * (0.86 + 0.13 * rnd.nextDouble());
            g.setColor(new Color(220, 235, 255, (int) (150 * (1 - phase))));
            Ellipse2D ring = new Ellipse2D.Double(x - rx, y - rx * 0.3, 2 * rx, rx * 0.6);
            if (whole(ring, w, h, covered)) {
                g.draw(ring);
            }
        }
        g.dispose();
    }

    /**
     * Paints the weather on a board that is seen from above: the rain or the snow falls over the board, and the
     * rain leaves rings of small puddles on it. It is light, so the squares and the panthers stay easy to read,
     * and nothing of it is painted outside the board.
     *
     * @param g2      the graphics
     * @param board   the part of the picture the board covers
     * @param kind    the weather
     * @param seconds the time, which moves the drops, the flakes and the rings
     */
    static void paintWeatherOnBoard(Graphics2D g2, java.awt.geom.Rectangle2D board, Weather kind, double seconds) {
        if (kind == Weather.OFF || board == null || board.isEmpty()) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.clip(board);
        double x0 = board.getX();
        double y0 = board.getY();
        double w = board.getWidth();
        double h = board.getHeight();
        // The same share of drops for every size of board.
        double room = Math.max(0.35, Math.min(1.6, w * h / (700.0 * 700.0)));
        double small = Math.min(1, h / SMALL_PICTURE);
        Random rnd = new Random(29);
        if (kind == Weather.SNOW) {
            int flakes = (int) Math.round(90 * room);
            for (int i = 0; i < flakes; i++) {
                double speed = (20 + rnd.nextInt(26)) * Math.max(0.6, small);
                double x = x0 + (rnd.nextDouble() * w + 12 * Math.sin(seconds * 0.8 + i) + w) % w;
                double y = y0 + (rnd.nextDouble() * h + seconds * speed) % h;
                double d = 2.5 + rnd.nextInt(4);
                g.setColor(new Color(255, 255, 255, 120 + rnd.nextInt(70)));
                g.fill(new Ellipse2D.Double(x, y, d, d));
            }
            g.dispose();
            return;
        }
        boolean storm = kind == Weather.STORM;
        // The rings of the puddles lie on the board, so they are painted first, under the falling drops.
        g.setStroke(new BasicStroke(1.3f));
        int rings = (int) Math.round((storm ? 22 : 14) * room);
        for (int i = 0; i < rings; i++) {
            double phase = (seconds * 1.3 + rnd.nextDouble()) % 1.0;
            double r = 4 + 15 * phase;
            double x = x0 + rnd.nextDouble() * w;
            double y = y0 + rnd.nextDouble() * h;
            g.setColor(new Color(220, 235, 255, (int) (120 * (1 - phase))));
            g.draw(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
        }
        int drops = (int) Math.round((storm ? 150 : 90) * room);
        double slant = storm ? 0.32 : 0.16;
        g.setStroke(new BasicStroke(storm ? 1.7f : 1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < drops; i++) {
            double speed = ((storm ? 620 : 420) + rnd.nextInt(160)) * small;
            double length = (12 + rnd.nextInt(14)) * Math.max(0.7, small);
            double y = (rnd.nextDouble() * h + seconds * speed) % (h + 40) - 20;
            double x = (rnd.nextDouble() * (w + 120) - 60 - y * slant + w) % (w + 120) - 60;
            g.setColor(new Color(205, 228, 255, 70 + rnd.nextInt(70)));
            g.draw(new Line2D.Double(x0 + x, y0 + y, x0 + x - length * slant, y0 + y + length));
        }
        g.dispose();
    }

    /** A picture lower than this many pixels is a small one: its rain is slower and has fewer drops. */
    static final double SMALL_PICTURE = 560.0;

    /**
     * The thunderbolt of a thunderstorm at the moment of a flash: a soft light over the picture and a thin bolt
     * that branches on its way down from the top of the sky. It is the same bolt for the whole flash, and a new
     * one for the next flash.
     *
     * @param g       the graphics
     * @param w       the width of the picture
     * @param h       the height of the picture
     * @param seconds the time, which chooses the bolt
     * @param bright  how bright the lightning is right now, from 0 to 1
     */
    private static void paintBolt(Graphics2D g, int w, int h, double seconds, double bright) {
        Random bolt = new Random(strike(seconds) * 7919L + 13);
        double size = Math.max(0.6, h / 700.0);
        double x = w * (0.15 + 0.7 * bolt.nextDouble());
        double y = 0;
        Path2D path = new Path2D.Double();
        path.moveTo(x, y);
        Path2D branch = new Path2D.Double();
        while (y < h * 0.46) {
            x += (bolt.nextDouble() - 0.5) * 44 * size;
            y += (14 + bolt.nextDouble() * 22) * size;
            path.lineTo(x, y);
            if (bolt.nextDouble() < 0.26) {
                branch.moveTo(x, y);
                branch.lineTo(x + (bolt.nextDouble() - 0.5) * 84 * size, y + (22 + bolt.nextDouble() * 30) * size);
            }
        }
        g.setColor(new Color(255, 255, 255, (int) Math.round(44 * bright)));
        g.fillRect(0, 0, w, h);
        g.setStroke(new BasicStroke((float) (6.4 * size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(190, 200, 255, (int) Math.round(90 * bright)));
        g.draw(path);
        g.setStroke(new BasicStroke((float) (2.2 * size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 255, 255, (int) Math.round(235 * bright)));
        g.draw(path);
        g.setStroke(new BasicStroke((float) (1.3 * size), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(branch);
    }

    /**
     * @param part    a drop, a flake or a ring of the weather
     * @param w       the width of the picture
     * @param h       the height of the picture
     * @param covered what the board covers of the picture, or {@code null}
     * @return {@code true} if all of the part shows: around a board seen from above it lies inside the picture and
     *         the board does not cut it; without such a board every part is painted
     */
    private static boolean whole(java.awt.Shape part, int w, int h, java.awt.geom.Rectangle2D covered) {
        if (covered == null) {
            return true;
        }
        java.awt.geom.Rectangle2D box = part.getBounds2D();
        java.awt.geom.Rectangle2D room = new java.awt.geom.Rectangle2D.Double(box.getX() - 2, box.getY() - 2,
                box.getWidth() + 4, box.getHeight() + 4);
        return room.getMinX() >= 0 && room.getMinY() >= 0 && room.getMaxX() <= w && room.getMaxY() <= h
                && !room.intersects(covered);
    }

    /** How long the flash of a lightning lasts, in seconds. */
    static final double FLASH = 0.45;

    /**
     * @param seconds the time
     * @return how bright the lightning of a thunderstorm is right now, from 0 (none) to 1 (the flash itself): full,
     *         a short dip, bright again, then fading out within 0.45 seconds
     */
    static double flash(double seconds) {
        double since = lightningAt(seconds);
        return since < 0.05 ? 1 : since < 0.09 ? 0.15 : since < 0.2 ? 0.8
                : since < FLASH ? 0.8 * (1 - (since - 0.2) / 0.25) : 0;
    }

    /** A thunderstorm has lightning and thunder this often, in seconds. */
    static final double LIGHTNING_EVERY = 18.0;

    /**
     * @param seconds the time
     * @return the number of the last lightning: it grows by one with every strike
     */
    static long strike(double seconds) {
        return (long) Math.floor(seconds / LIGHTNING_EVERY);
    }

    /**
     * @param seconds the time
     * @return how many seconds ago the last lightning struck
     */
    static double lightningAt(double seconds) {
        return seconds % LIGHTNING_EVERY;
    }

    // ------------------------------------------------------------------ a capture

    /**
     * @param world the world of the board
     * @return the key of the word a capture shouts in that world, or {@code null} on the classic board, where a
     *         capture shouts its usual words
     */
    static String captureWord(World world) {
        return world == World.CLASSIC ? null : "world.capture." + world.name();
    }

    /**
     * @param world  a world other than Classic
     * @param player the color of the player of a castle, or {@code null} for a free corner
     * @return the colors of that castle's wall in the 3D view: its top, then its sides
     */
    static Color[] wall(World world, Color player) {
        Skin skin = skin(world);
        Color col = player == null ? c(0x9CA3AF) : player;
        Color top = skin.wallTop() != null ? skin.wallTop() : light(col, 0.45);
        Color side = skin.wallSide() != null ? skin.wallSide() : col;
        return new Color[]{top, side};
    }
}
