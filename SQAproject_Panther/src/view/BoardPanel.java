package view;

import model.*;

import javax.swing.*;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.awt.*;
import java.awt.Shape;
import java.awt.event.*;
import java.awt.font.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List; // java.util.List, not java.awt.List
import java.util.function.Consumer;

/**
 * The board component (FR-04, FR-18, NFR-02): the flat 2D board seen from above. The board artwork ({@link BoardArt}) is
 * placed and scaled by the {@link Camera} so the whole board fits and never moves. On it stand the pieces ({@link Pieces}), which hop
 * during moves ({@link Pieces.MoveAnimation}); the LED frame lights up in the color of the player whose turn it is;
 * {@link Effects} adds light rings, comic bursts and particles; {@link Banner} shows messages in the middle.
 * <p>
 * It never decides which moves are legal — selectable pieces come from the model (FR-31). The camera and effects are
 * purely visual.
 */
public final class BoardPanel extends JPanel {

    /** Upper bound for a whole move animation, regardless of distance (NFR-13). */
    public static final int MAX_MOVE_ANIMATION_MILLIS = 900;


    /** Pixels per cell of the board artwork image. */
    /** What lies over a light world in dark mode: the night, dark and a little blue. */
    private static final Color NIGHT_OVER_WORLD = new Color(6, 9, 34, 178);
    private static final double ART_CELL = 80;

    private final Camera view = new Camera();
    private final Pieces pieces = new Pieces();
    private final Pieces.MoveAnimation animation = new Pieces.MoveAnimation();
    private final Effects effects = new Effects();
    private Game.State game;
    private Consumer<Piece> onPieceClicked = p -> { };
    /** The message in the middle of the board, or {@code null}. */
    private Banner banner;

    private boolean effectsOn = true;

    private BufferedImage art;
    private Game.State artGame;
    /** How many squares of the board a test game had changed when the artwork was drawn. */
    private int artChanges;

    /** The highlighted piece under the mouse: its path is previewed on the board. */
    private Piece hover;
    private long lastFrame;
    /** {@code true} between a mouse press and its release, unless the press closed a message. */
    private boolean pressed;
    /**
     * Looking around in the 3D view: where the mouse was pressed or last dragged on the board away from a panther,
     * or {@code null}; and whether that press became a drag, which then is no click.
     */
    private Point lookFrom;
    private boolean looking;
    /** How far the mouse moves before a press becomes a drag, in pixels. */
    private static final int LOOK_START = 5;
    /** How far the board turns for one pixel of dragging, in radians. */
    private static final double LOOK_TURN = 0.008;

    /**
     * Creates an empty board view.
     */
    public BoardPanel() {
        // Transparent: the screen's background shows around the board.
        setOpaque(false);
        setPreferredSize(new Dimension(680, 680));
        setToolTipText("");
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                pressed = true;
                pressedAt = e.getPoint();
                // In a test game any panther can be taken and dropped on another square.
                dragged = testEdits != null && !animation.isRunning()
                        && SwingUtilities.isLeftMouseButton(e) ? pieces.pieceAt(e.getPoint(), false) : null;
                dragAt = null;
                // In the 3D view a press on the board away from the panthers can become a drag that looks around.
                looking = false;
                lookFrom = viewMode == ViewMode.RAISED && banner == null && dragged == null
                        && SwingUtilities.isLeftMouseButton(e) && clickablePieceAt(e) == null ? e.getPoint() : null;
                if (lookFrom != null && e.getClickCount() == 2) {
                    // A double click puts the 3D view back as it was: from the front, the whole board.
                    lookFrom = null;
                    view.resetLook();
                    view.setZoom(1);
                    repaint();
                }
                if (banner != null) {
                    // A click closes the message; a message that holds the game lets it continue at once.
                    Banner closed = banner;
                    banner = null;
                    repaint();
                    if (closed.onClose() != null) {
                        pressed = false;
                        closed.onClose().run();
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                Piece drop = dragged;
                dragged = null;
                if (drop != null && dragAt != null && testEdits != null) {
                    dragAt = null;
                    pressed = false;
                    repaint();
                    dropPanther(drop, e.getPoint());
                    return;
                }
                dragAt = null;
                lookFrom = null;
                if (looking) {
                    // The press was a drag that looked around: it is no click.
                    looking = false;
                    pressed = false;
                    setCursor(Cursor.getDefaultCursor());
                    return;
                }

                if (pressed) {
                    Piece piece = clickablePieceAt(e);
                    if (piece != null) {
                        // Once chosen, the landing ring goes away; the move itself lights up its squares.
                        hover = null;
                        onPieceClicked.accept(piece);
                    } else if (testEdits != null && SwingUtilities.isLeftMouseButton(e)) {
                        Square square = squareAt(e.getPoint());
                        if (square != null) {
                            testEdits.squareClicked(square);
                        }
                    }
                }
                pressed = false;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragged != null && (dragAt != null || pressedAt.distance(e.getPoint()) > 6)) {
                    dragAt = e.getPoint();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    repaint();
                } else if (lookFrom != null && (looking || lookFrom.distance(e.getPoint()) > LOOK_START)) {
                    // The 3D board is dragged: sideways turns it around its middle. The height of the eye stays,
                    // so the board never tips; the wheel zooms and a double click puts the view back.
                    looking = true;
                    view.look((e.getX() - lookFrom.x) * LOOK_TURN, 0);
                    lookFrom = e.getPoint();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    repaint();
                }
            }

            @Override
            public void mouseWheelMoved(java.awt.event.MouseWheelEvent e) {
                // The wheel is the zoom keys: away from the player comes nearer.
                if (e.getWheelRotation() != 0) {
                    zoom(e.getWheelRotation() < 0);
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                hover = clickablePieceAt(e);
                boolean takeable = hover == null && testEdits != null
                        && pieces.pieceAt(e.getPoint(), false) != null;
                setCursor(Cursor.getPredefinedCursor(hover != null ? Cursor.HAND_CURSOR
                        : takeable ? Cursor.MOVE_CURSOR : Cursor.DEFAULT_CURSOR));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                hover = null;
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    // ------------------------------------------------------------------ match

    /** The free room around the flat board, in squares, as every screen shows it. */
    static final double ROOMY = 0.4;
    /** A smaller free room around the flat board, which lets the many small squares of a big board be a bit bigger. */
    static final double SNUG = 0.1;

    /**
     * Sets how much free room is kept around the flat board. With less room the board is drawn a bit bigger in the
     * same panel; nothing around the panel moves.
     *
     * @param room the room, in squares: {@link #ROOMY} or {@link #SNUG}
     */
    void setRoomAround(double room) {
        view.setRoom(room);
        revalidate();
        repaint();
    }

    /**
     * @param game match to display, or {@code null}
     */
    public void setGame(Game.State game) {
        animation.stop();
        banner = null;
        effects.clear();
        pieces.clear();
        art = null;
        this.game = game;
        if (game != null) {
            view.setBoard(game.board().cols(), game.board().rows(), BoardArt.MARGIN);
            Theme.Motion.subscribe(this);
        } else {
            Theme.Motion.unsubscribe(this);
        }
        repaint();
    }

    /**
     * @param pieces some panthers
     * @return the panthers in the order of their keys: by corner, then by number
     */
    static List<Piece> inKeyOrder(java.util.Collection<Piece> pieces) {
        return pieces.stream().sorted(java.util.Comparator.comparing((Piece p) -> p.owner().seat())
                .thenComparingInt(Piece::number)).toList();
    }

    /**
     * The key that chooses a panther. Panthers of the current player have their own number; when opponent panthers can be
     * chosen (a surprise), several could have the same number, so they are counted from 1.
     *
     * @param piece      a panther
     * @param selectable the panthers that can be chosen now
     * @param current    the player whose turn it is
     * @return the number of its key, or 0 if it has none
     */
    static int keyOf(Piece piece, java.util.Collection<Piece> selectable, Player current) {
        if (!selectable.contains(piece)) {
            return 0;
        }
        if (selectable.stream().allMatch(p -> p.owner() == current)) {
            return piece.number();
        }
        int key = inKeyOrder(selectable).indexOf(piece) + 1;
        return key <= 9 ? key : 0;
    }

    /**
     * @param movable pieces to highlight and accept clicks for
     */
    public void setSelectablePieces(Set<Piece> movable) {
        pieces.setSelectable(movable);
    }

    /**
     * @param handler called when a highlighted piece is clicked
     */
    public void setOnPieceClicked(Consumer<Piece> handler) {
        this.onPieceClicked = handler;
    }

    /**
     * @return {@code true} while a move animation is running
     */
    public boolean isAnimating() {
        return animation.isRunning();
    }

    /**
     * Animates an applied move as hops; afterwards shows light rings and comic bursts for captures, releases and
     * finishes.
     *
     * @param move     the applied move
     * @param captured pieces captured on the landing square
     * @param onDone   called when the animation ends
     */
    public void animateMove(Move move, List<Piece> captured, Runnable onDone) {
        List<Square> squares = move.traversedSquares();
        if (squares.isEmpty()) {
            onDone.run();
            return;
        }
        animation.start(move, captured, () -> {
            pieces.pieceLanded(move.piece());
            Square landing = squares.get(squares.size() - 1);
            Point2D at = Pieces.centerOf(landing);
            Player mover = move.piece().owner();
            Color moverColor = Theme.neonOf(mover.color());
            for (Piece victim : captured) {
                effects.addRing(at, Theme.neonOf(victim.owner().color()), true);
                // The eaten panther flies back to its castle.
                pieces.flyBackToCastle(victim, at);
            }
            if (move.piece().isFinished() || move.from() == Piece.IN_CASTLE) {
                effects.addRing(at, moverColor, move.piece().isFinished());
            }
            if (effectsOn) {
                showLandingEffect(move, captured, landing, at, moverColor);
            }
            onDone.run();
        });
    }

    /**
     * Pops up a comic burst (a star with big letters, particles) in the middle of the board, e.g. "Let's go!" when a
     * match starts. Does nothing while effects are switched off.
     *
     * @param text    the big word
     * @param caption small line under it, or {@code null}
     * @param color   accent color
     */
    public void comicBurst(String text, String caption, Color color) {
        if (effectsOn) {
            effects.addBurst(text, caption, color, null);
        }
    }

    /**
     * Pops up a comic burst over a player's castle, e.g. "NOPE!" when that player cannot move.
     *
     * @param text    the big word
     * @param caption small line under it, or {@code null}
     * @param player  the player whose castle it pops over
     */
    public void comicBurst(String text, String caption, Player player) {
        if (effectsOn && game != null) {
            Board.GridArea castle = game.board().castleArea(player.seat());
            Point2D at = new Point2D.Double(castle.col() + castle.cols() / 2.0, castle.row() + castle.rows() / 2.0);
            effects.addBurst(text, caption, Theme.neonOf(player.color()), at);
        }
    }

    /**
     * The comic word for where a piece landed: an eaten opponent (KAPOW!, CHOMP!…), a panther home or a finished
     * player's place, leaving the castle (DEPLOY!), a protected square (SHIELD!) or a question square (QUIZ!).
     */
    private void showLandingEffect(Move move, List<Piece> captured, Square landing, Point2D at, Color color) {
        Player mover = move.piece().owner();
        if (!captured.isEmpty()) {
            // In a world the world decides how a capture looks: its burst, its word and its bits that fly. Without
            // a world a capture looks as always.
            Worlds.World world = Worlds.current();
            String word = Worlds.captureWord(world);
            effects.addBurst(Assets.Texts.get(word != null ? word : "pop.eat" + (1 + RANDOM.nextInt(5))),
                    Assets.Texts.get("board.burst.ate", mover.name(), captured.get(0).owner().name()), color, at,
                    word != null ? world : null);
            effects.markCapture();
        } else if (move.piece().isFinished()) {
            int place = game.ranking().indexOf(mover) + 1;
            String word = mover.hasFinishedAll() && place > 1 ? Assets.Texts.get("pop.place", Assets.Texts.ordinal(place))
                    : Assets.Texts.get("board.burst.home");
            effects.addBurst(word, mover.name(), color, at);
        } else if (move.from() == Piece.IN_CASTLE) {
            effects.addBurst(Assets.Texts.get("pop.deploy"), mover.name(), color, at);
        } else if (landing.type() == Square.Type.STAR || landing.type() == Square.Type.START) {
            effects.addBurst(Assets.Texts.get("pop.shield"), Assets.Texts.get("pop.safe"), color, at);
        } else if (landing.type() == Square.Type.QUESTION) {
            effects.addBurst(Assets.Texts.get("pop.quiz"), Assets.Texts.get("level." + landing.questionLevel().name()), color, at);
        }
    }

    private static final Random RANDOM = new Random();

    /**
     * The comic message with the player's panther "speaking" it.
     *
     * @param title   heading
     * @param text    explanation
     * @param color   accent color
     * @param millis  how long the message stays
     * @param onClose run when it is clicked away, or {@code null}
     * @param icon    icon name (see {@link Theme#drawIcon}), or {@code null}
     * @param speaker the color of the panther avatar that speaks, or {@code null} (then the icon speaks)
     */
    public void showBanner(String title, String text, Color color, int millis, Runnable onClose, String icon,
                           Color speaker) {
        banner = new Banner(title, text, color, System.nanoTime(), millis, onClose, icon, speaker);
        repaint();
    }

    /**
     * Removes the message in the middle of the board, if any.
     */
    public void hideBanner() {
        banner = null;
        repaint();
    }

    // ------------------------------------------------------------------ look

    /**
     * @param on {@code false} to switch off comic bursts and particles
     */
    public void setEffectsOn(boolean on) {
        this.effectsOn = on;
        if (!on) {
            effects.clearBursts();
        }
    }

    // ------------------------------------------------------------------ mouse helpers

    @Override
    public String getToolTipText(MouseEvent event) {
        Piece piece = pieces.pieceAt(event.getPoint(), false);
        if (piece == null) {
            return null;
        }
        Player owner = piece.owner();
        String where = Assets.Texts.get(piece.isInCastle() ? "board.inCastle"
                : piece.isFinished() ? "board.home" : "board.onBoard");
        return Assets.Texts.get("board.pieceTip", owner.name(), piece.number(), Assets.Texts.color(owner.color()), where);
    }

    /**
     * @param piece a panther
     * @return where it was last painted and can be clicked, or {@code null} if it is not on the screen
     */
    Shape pieceArea(Piece piece) {
        return pieces.hitAreas.get(piece);
    }

    /**
     * Finds the highlighted piece under the mouse, if any; clicks elsewhere are ignored.
     */
    private Piece clickablePieceAt(MouseEvent e) {
        return animation.isRunning() ? null : pieces.pieceAt(e.getPoint(), true);
    }

    // ------------------------------------------------------------------ painting

    @Override
    protected void paintComponent(Graphics g) {
        if (game == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : (now - lastFrame) / 1e9;
        lastFrame = now;
        view.fitToPanel(getWidth(), getHeight());
        paintWorldBehind(g2);
        if (Worlds.isOn() && Worlds.weather() == Worlds.Weather.STORM && Theme.Motion.shake()) {
            // A very small shake of the board on the thunder.
            double seconds = Theme.Motion.secondsSinceStart();
            double shake = Worlds.flash(seconds);
            if (shake > 0) {
                g2.translate(Math.sin(seconds * 95) * 2.2 * shake, Math.cos(seconds * 71) * 1.6 * shake);
            }
        }
        paintSurface(g2);
        if (view.isRaised()) {
            Scenery.paintRaisedSquares(g2, game, view::project, art, ART_CELL);
        }
        paintLedFrame(g2);
        paintCurrentCastle(g2);
        effects.paintRings(g2, view);
        paintPathPreview(g2);
        List<Scenery.Item> standing = List.of();
        if (view.isRaised()) {
            standing = Scenery.standing(g2, game, view::project);
        }
        pieces.paint(g2, game, view, animation, standing);
        if (Worlds.isOn() && !view.isRaised()) {
            // Seen from above, the weather falls on the board too: drops or flakes over it and rings of puddles.
            double m = BoardArt.MARGIN;
            Point2D from = view.project(-m, -m, 0);
            Point2D to = view.project(game.board().cols() + m, game.board().rows() + m, 0);
            Worlds.paintWeatherOnBoard(g2, new Rectangle2D.Double(Math.min(from.getX(), to.getX()),
                    Math.min(from.getY(), to.getY()), Math.abs(to.getX() - from.getX()),
                    Math.abs(to.getY() - from.getY())), Worlds.weather(), Theme.Motion.secondsSinceStart());
        }
        paintGhost(g2);
        paintDraggedPanther(g2);
        effects.paintBursts(g2, view, getWidth(), getHeight(), dt);
        paintMinimap(g2);
        if (banner != null && !banner.paint(g2, new Rectangle2D.Double(0, 0, getWidth(), getHeight()))) {
            banner = null;
        }
        g2.dispose();
    }

    /**
     * What a world shows behind the board: its ground or sky, the weather, and the piece of ground the board stands
     * on. The board is painted after it, so nothing of it covers the board or the panthers. Without a world and
     * without weather nothing is painted here.
     */
    private void paintWorldBehind(Graphics2D g2) {
        if (!Worlds.isOn()) {
            return;
        }
        Worlds.World world = Worlds.current();
        Board board = game.board();
        if (view.isRaised()) {
            // The 3D world of the picture: its sky and far things, then the ground with everything around the board.
            WorldScenes.paintSky(g2, getWidth(), getHeight(), world);
            if (world != Worlds.World.CLASSIC) {
                WorldScenes.paintAround(g2, view::project, board.cols(), board.rows(), world);
            }
        } else if (world != Worlds.World.CLASSIC) {
            Worlds.paintBackdrop(g2, getWidth(), getHeight(), world, false);
            Worlds.paintIsland(g2, view::project, board.cols(), board.rows(), world, false, 0);
        }
        double now = Theme.Motion.secondsSinceStart();
        if (WorldScenes.night() && world != Worlds.World.CLASSIC && !Worlds.daySkin(world).dark()) {
            // Night over a light world: the sky and everything around the board go dark and a little blue, and a
            // few small lights come on.
            g2.setColor(NIGHT_OVER_WORLD);
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (view.isRaised()) {
                WorldScenes.paintNightLights(g2, getWidth(), getHeight(), world, now);
            }
        }
        // The weather falls over the world and behind the board; the board is painted again every frame of a match,
        // so the drops and the flakes move.
        java.awt.geom.Rectangle2D covered = null;
        if (!view.isRaised()) {
            // Seen from above the board covers nearly all of its picture: the weather shows whole around it.
            double m = BoardArt.MARGIN;
            Point2D from = view.project(-m, -m, 0);
            Point2D to = view.project(board.cols() + m, board.rows() + m, 0);
            covered = new java.awt.geom.Rectangle2D.Double(Math.min(from.getX(), to.getX()),
                    Math.min(from.getY(), to.getY()), Math.abs(to.getX() - from.getX()),
                    Math.abs(to.getY() - from.getY()));
        }
        Worlds.paintWeather(g2, getWidth(), getHeight(), Worlds.weather(), now, covered);
        if (Worlds.weather() == Worlds.Weather.STORM) {
            // Thunder with every lightning: once for each strike, while this board is the one that is shown.
            long strike = Worlds.strike(now);
            if (lastStrike >= 0 && strike != lastStrike && isShowing()) {
                Assets.Sound.play(Assets.Sound.Effect.THUNDER);
            }
            lastStrike = strike;
        } else {
            lastStrike = -1;
        }
        if (view.isRaised()) {
            WorldScenes.paintLabel(g2, getWidth(), getHeight(), world, getComponentOrientation().isLeftToRight());
        }
    }

    /** The number of the last lightning this board saw in a thunderstorm, or -1 outside a thunderstorm. */
    private long lastStrike = -1;

    /**
     * The board artwork, placed by the camera.
     */
    private void paintSurface(Graphics2D g2) {
        ensureArt();
        if (view.isRaised()) {
            paintSlab(g2);
            paintRaisedSurface(g2);
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double m = BoardArt.MARGIN;
        AffineTransform t = view.planeTransform(0);
        t.translate(-m, -m);
        t.scale(1 / ART_CELL, 1 / ART_CELL);
        g.drawImage(art, t, null);
        g.dispose();
    }

    /** The artwork as it is seen in the 3D view, kept until the view or the artwork changes. */
    private BufferedImage raisedPicture;
    private String raisedKey;
    private int raisedLeft;
    private int raisedTop;
    /** The artwork at its full size, at half and at a quarter, for the near and the far parts of the 3D board. */
    private int[][] artLevels;
    private int[] artLevelWidths;
    private BufferedImage artLevelsOf;

    /**
     * The artwork on the top of the board in the 3D view: every point of the screen shows the point of the artwork
     * that lies there on the board, so far squares are smaller, as in the agreed picture.
     */
    private void paintRaisedSurface(Graphics2D g2) {
        Board board = game.board();
        double m = BoardArt.MARGIN;
        double[][] corners = {{-m, -m}, {board.cols() + m, -m}, {board.cols() + m, board.rows() + m},
                {-m, board.rows() + m}};
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (double[] c : corners) {
            Point2D at = view.project(c[0], c[1], 0);
            minX = Math.min(minX, at.getX());
            minY = Math.min(minY, at.getY());
            maxX = Math.max(maxX, at.getX());
            maxY = Math.max(maxY, at.getY());
        }
        int left = (int) Math.floor(Math.max(0, minX)) - 1;
        int top = (int) Math.floor(Math.max(0, minY)) - 1;
        int w = (int) Math.ceil(Math.min(getWidth(), maxX)) + 2 - left;
        int h = (int) Math.ceil(Math.min(getHeight(), maxY)) + 2 - top;
        if (w <= 0 || h <= 0) {
            return;
        }
        String key = left + ":" + top + ":" + w + ":" + h + ":" + view.project(0, 0, 0) + ":"
                + view.project(board.cols(), board.rows(), 0) + ":" + System.identityHashCode(art);
        if (raisedPicture == null || !key.equals(raisedKey)) {
            raisedPicture = seenFromTheEye(left, top, w, h);
            raisedKey = key;
            raisedLeft = left;
            raisedTop = top;
        }
        g2.drawImage(raisedPicture, raisedLeft, raisedTop, null);
    }

    /**
     * @return the part of the screen from (left, top), w wide and h high, with the artwork as the eye of the 3D view
     *         sees it lying on the board
     */
    private BufferedImage seenFromTheEye(int left, int top, int w, int h) {
        if (artLevelsOf != art) {
            artLevels = new int[3][];
            artLevelWidths = new int[3];
            BufferedImage level = art;
            for (int i = 0; i < 3; i++) {
                if (i > 0) {
                    BufferedImage half = new BufferedImage(Math.max(1, level.getWidth() / 2),
                            Math.max(1, level.getHeight() / 2), BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = half.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(level, 0, 0, half.getWidth(), half.getHeight(), null);
                    g.dispose();
                    level = half;
                }
                artLevelWidths[i] = level.getWidth();
                artLevels[i] = level.getRGB(0, 0, level.getWidth(), level.getHeight(), null, 0, level.getWidth());
            }
            artLevelsOf = art;
        }
        double m = BoardArt.MARGIN;
        int[] out = new int[w * h];
        for (int y = 0; y < h; y++) {
            double[] a = view.onBoard(left, top + y + 0.5);
            double[] b = view.onBoard(left + w, top + y + 0.5);
            if (a == null || b == null) {
                continue;
            }
            // Along one line of the screen the board runs evenly, and every square on it is the same size.
            double squarePixels = w / Math.max(1e-6, Math.hypot(b[0] - a[0], b[1] - a[1]));
            int levelIndex = squarePixels > ART_CELL * 0.7 ? 0 : squarePixels > ART_CELL * 0.35 ? 1 : 2;
            int[] pixels = artLevels[levelIndex];
            int width = artLevelWidths[levelIndex];
            int height = pixels.length / width;
            double cell = ART_CELL / (1 << levelIndex);
            double x = (a[0] + m) * cell - 0.5;
            double v = (a[1] + m) * cell - 0.5;
            double stepX = (b[0] - a[0]) * cell / w;
            double stepV = (b[1] - a[1]) * cell / w;
            x += stepX / 2;
            v += stepV / 2;
            for (int i = 0; i < w; i++, x += stepX, v += stepV) {
                if (x <= -1 || v <= -1 || x >= width || v >= height) {
                    continue;
                }
                int x0 = (int) Math.floor(x);
                int y0 = (int) Math.floor(v);
                double fx = x - x0;
                double fy = v - y0;
                double alpha = 0;
                double red = 0;
                double green = 0;
                double blue = 0;
                for (int k = 0; k < 4; k++) {
                    int px = x0 + (k & 1);
                    int py = y0 + (k >> 1);
                    if (px < 0 || py < 0 || px >= width || py >= height) {
                        continue;
                    }
                    int argb = pixels[py * width + px];
                    double weight = ((k & 1) == 0 ? 1 - fx : fx) * ((k >> 1) == 0 ? 1 - fy : fy) * (argb >>> 24);
                    alpha += weight;
                    red += weight * ((argb >> 16) & 0xFF);
                    green += weight * ((argb >> 8) & 0xFF);
                    blue += weight * (argb & 0xFF);
                }
                if (alpha < 1) {
                    continue;
                }
                out[y * w + i] = (int) Math.min(255, Math.round(alpha)) << 24 | (int) (red / alpha) << 16
                        | (int) (green / alpha) << 8 | (int) (blue / alpha);
            }
        }
        BufferedImage picture = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        picture.setRGB(0, 0, w, h, out, 0, w);
        return picture;
    }

    /**
     * The panther whose route is shown after the roll and before the move: the one under the mouse, or, when only one
     * panther can move, that one.
     *
     * @return the panther, or {@code null} while no route is shown
     */
    Piece routePiece() {
        if (game == null || animation.isRunning() || game.phase() != Game.Phase.AWAITING_MOVE) {
            return null;
        }
        if (hover != null) {
            return hover;
        }
        List<Move> moves = game.legalMoves();
        return moves.size() == 1 ? moves.get(0).piece() : null;
    }

    /**
     * @param walker a panther that can move now
     * @return the middle of every square it will walk, from where it stands to where it lands, in board units; empty
     *         if it cannot move or does not change its place
     */
    List<Point2D> routePoints(Piece walker) {
        Move move = game.legalMoves().stream().filter(m -> m.piece() == walker).findFirst().orElse(null);
        if (move == null || move.traversedSquares().isEmpty()) {
            return List.of();
        }
        Point3 start = Pieces.restingPlace(game, walker);
        List<Point2D> points = new ArrayList<>();
        points.add(new Point2D.Double(start.x(), start.y()));
        for (Square square : move.traversedSquares()) {
            Point2D next = Pieces.centerOf(square);
            if (!next.equals(points.get(points.size() - 1))) {
                points.add(next);
            }
        }
        return points;
    }

    /**
     * The looks of the small map of the 3D view.
     */
    public enum MinimapStyle {
        /** The whole board, small and flat, in the top corner. */
        FLAT,
        /** A round window in the lower corner that follows the panther of the player on turn, seen from close. */
        ROUND
    }

    private static MinimapStyle minimap = MinimapStyle.FLAT;

    /**
     * @param style the look of the small map from now on, on every board; {@code null} for the flat one
     */
    public static void setMinimap(MinimapStyle style) {
        minimap = style == null ? MinimapStyle.FLAT : style;
    }

    /**
     * @return the look of the small map
     */
    public static MinimapStyle minimap() {
        return minimap;
    }

    /**
     * @return the panther the round map follows: the one that walks or is about to walk; otherwise the one of the
     *         player on turn that is furthest along the track, or the player's first panther while none is on the board
     */
    private Piece followedPiece() {
        // The panther that walks, or the one that is about to walk, comes first: the map follows the move.
        if (animation.isRunning() && animation.movingPiece() != null) {
            return animation.movingPiece();
        }
        Piece next = routePiece();
        if (next != null) {
            return next;
        }
        Player player = game.isOver() ? game.players().get(0) : game.currentPlayer();
        return player.pieces().stream().filter(Piece::isOnBoard).max(Comparator.comparingInt(Piece::progress))
                .orElse(player.pieces().get(0));
    }

    /** How much of the board the round map shows across while it follows a panther from close. */
    private static final double MAP_CLOSE = 0.57;
    /** How long the round map shows the whole board after the dice is rolled, in seconds. */
    private static final double MAP_OVERVIEW_SECONDS = 1.3;
    /** How fast the round map glides to where it should look: the time of one third of the way, in seconds. */
    private static final double MAP_GLIDE = 0.22;
    /** Where the round map looks now, in squares of the board, and how much of the board it shows across. */
    private double mapX;
    private double mapY;
    private double mapSpan = MAP_CLOSE;
    /** {@code false} until the round map looked somewhere for the first time. */
    private boolean mapLooks;
    private long mapMovedAt;
    /** Until when the round map shows the whole board, as a time of {@link System#nanoTime()}. */
    private long mapOverviewUntil;
    /** Draws the board again while the round map glides, so the gliding is seen. */
    private final javax.swing.Timer mapGlide = new javax.swing.Timer(30, e -> repaint());

    /**
     * The dice was rolled: the round map zooms out to the whole board for a moment, so the players see where
     * everybody stands, and then zooms in again on the panther that moves.
     */
    public void showWholeMap() {
        mapOverviewUntil = System.nanoTime() + (long) (MAP_OVERVIEW_SECONDS * 1e9);
        if (isShowing() && minimap == MinimapStyle.ROUND && viewMode != ViewMode.FLAT) {
            mapGlide.start();
        }
    }

    /**
     * Moves the look of the round map a step toward where it should be. On the screen it glides there smoothly; in a
     * picture that is drawn once it is there at once.
     *
     * @param x    where it should look, in squares of the board
     * @param y    where it should look, in squares of the board
     * @param span how much of the board it should show across
     */
    private void glideMap(double x, double y, double span) {
        long now = System.nanoTime();
        if (!mapLooks || !isShowing()) {
            mapX = x;
            mapY = y;
            mapSpan = span;
            mapLooks = true;
            mapMovedAt = now;
            return;
        }
        double passed = Math.min(0.1, (now - mapMovedAt) / 1e9);
        mapMovedAt = now;
        double share = 1 - Math.exp(-passed / MAP_GLIDE);
        mapX += (x - mapX) * share;
        mapY += (y - mapY) * share;
        mapSpan += (span - mapSpan) * share;
        boolean there = Math.abs(x - mapX) < 0.01 && Math.abs(y - mapY) < 0.01 && Math.abs(span - mapSpan) < 0.002;
        if (there) {
            mapX = x;
            mapY = y;
            mapSpan = span;
        }
        if (!there || now < mapOverviewUntil) {
            if (!mapGlide.isRunning()) {
                mapGlide.start();
            }
        } else {
            mapGlide.stop();
        }
    }

    /**
     * @param piece a panther
     * @return where the minimap shows it: where it is right now while it walks, otherwise where it stands, so the
     *         map follows every move
     */
    private Point3 placeOnMap(Piece piece) {
        if (animation.isRunning() && animation.movingPiece() == piece) {
            return animation.currentPosition(game.board());
        }
        return Pieces.restingPlace(game, piece);
    }

    /**
     * @param piece a panther
     * @return the way it goes on the board: from the square it left to the one it hops to while it walks, otherwise
     *         the way of its next step
     */
    private Point2D wayOnMap(Piece piece) {
        if (animation.isRunning() && animation.movingPiece() == piece) {
            Point2D next = animation.nextSquareCenter(game.board());
            Point2D trail = animation.trailSquare(game.board());
            if (next.distance(trail) > 0.01) {
                return new Point2D.Double(next.getX() - trail.getX(), next.getY() - trail.getY());
            }
        }
        return Pieces.walkDirection(game, piece);
    }


    /**
     * Lets players use a panther of the Panther Shop: from now on the four panthers of a player stand on the board
     * in the finish this gives for the player.
     *
     * @param finishOf gives the short name of the panther of the shop a player has in use, or {@code null} for the
     *                 panther in the player's color
     */
    public void setPantherFinish(java.util.function.Function<Player, String> finishOf) {
        pieces.finish = finishOf == null ? player -> null : finishOf;
        repaint();
    }

    /**
     * @return the side of the minimap in pixels; both looks are small enough to stand clear of the board
     */
    double minimapSize() {
        double share = minimap == MinimapStyle.ROUND ? 0.16 : 0.19;
        return Math.max(96, Math.min(190, Math.min(getWidth(), getHeight()) * share));
    }

    /**
     * The minimap of the 3D view, with the route of the panther that is about to walk and every panther as its round
     * face. Flat, it is the whole board in the top corner, next to the card of the player on turn. Round, it stands in
     * the lower corner and shows the board from close around the panther of the player on turn: that panther is a
     * white arrow that points the way it goes, every other panther has a white and an ink ring, and a white frame with
     * an ink line stands on its ink shadow.
     */
    private void paintMinimap(Graphics2D g2) {
        if (viewMode == ViewMode.FLAT || art == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double d = minimapSize();
        // Every size of the agreed minimap is for a map 240 across.
        double k = d / 240;
        double frame = 6 * k + 4 * k;
        boolean round = minimap == MinimapStyle.ROUND;
        boolean leftToRight = getComponentOrientation().isLeftToRight();
        // Flat: the top corner where reading ends. Round: the lower corner where reading starts.
        double x = leftToRight == round ? 12 + frame : getWidth() - 12 - frame - d;
        double y = round ? getHeight() - 12 - frame - 7 * k - d : 12 + frame;
        Shape window = round ? new Ellipse2D.Double(x, y, d, d) : new RoundRectangle2D.Double(x, y, d, d, 18, 18);
        Board board = game.board();
        double m = BoardArt.MARGIN;
        double full = Math.max(board.cols(), board.rows()) + 2 * m;
        Piece followed = followedPiece();
        // From a point of the board to its place on the map; and the way the arrow points on the map.
        AffineTransform map = new AffineTransform();
        Point2D you = null;
        double arrowTurn = 0;
        if (round) {
            Point3 focus = placeOnMap(followed);
            // After the roll and before the panther walks the map shows the whole board; otherwise it looks at the
            // panther from close. It glides between the two, and from one player to the next.
            boolean overview = System.nanoTime() < mapOverviewUntil && !animation.isRunning();
            glideMap(overview ? board.cols() / 2.0 : focus.x(), overview ? board.rows() / 2.0 : focus.y(),
                    overview ? 1 : MAP_CLOSE);
            double unit = d / (full * mapSpan);
            // Never so near the edge of the board that the map would show past it.
            double reach = d / 2 / unit;
            double viewX = Math.max(-m + reach, Math.min(board.cols() + m - reach, mapX));
            double viewY = Math.max(-m + reach, Math.min(board.rows() + m - reach, mapY));
            map.translate(x + d / 2, y + d / 2);
            map.scale(unit, unit);
            map.translate(-viewX, -viewY);
            you = map.transform(new Point2D.Double(focus.x(), focus.y()), null);
            Point2D ahead = map.deltaTransform(wayOnMap(followed), null);
            arrowTurn = Math.atan2(ahead.getY(), ahead.getX());
        } else {
            double unit = d / full;
            map.translate(x + (d - board.cols() * unit) / 2, y + (d - board.rows() * unit) / 2);
            map.scale(unit, unit);
        }
        double unit = Math.sqrt(Math.abs(map.getDeterminant()));
        Color ink = Theme.Brand.INK;
        if (round) {
            // The white frame with its ink line, standing on its ink shadow.
            g.setColor(ink);
            g.fill(new Ellipse2D.Double(x - frame, y - frame + 7 * k, d + 2 * frame, d + 2 * frame));
            g.fill(new Ellipse2D.Double(x - frame, y - frame, d + 2 * frame, d + 2 * frame));
            g.setColor(Color.WHITE);
            g.fill(new Ellipse2D.Double(x - 6 * k, y - 6 * k, d + 12 * k, d + 12 * k));
        }
        Shape clip = g.getClip();
        g.clip(window);
        g.setColor(darkBoard() ? new Color(0x1E1836) : new Color(0xF3F0FB));
        g.fill(window);
        AffineTransform place = new AffineTransform(map);
        place.translate(-m, -m);
        place.scale(1 / ART_CELL, 1 / ART_CELL);
        g.drawImage(art, place, null);

        // The route of the panther that is about to walk.
        Piece walker = routePiece();
        List<Point2D> route = walker == null ? List.of() : routePoints(walker);
        if (route.size() >= 2) {
            Path2D line = new Path2D.Double();
            for (int i = 0; i < route.size(); i++) {
                Point2D at = map.transform(route.get(i), null);
                if (i == 0) {
                    line.moveTo(at.getX(), at.getY());
                } else {
                    line.lineTo(at.getX(), at.getY());
                }
            }
            Color color = routeColor(Theme.colorOf(walker.owner().color()));
            g.setStroke(new BasicStroke((float) (12.2 * k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Theme.alpha(color, 0.55));
            g.draw(line);
            g.setStroke(new BasicStroke((float) Math.max(1.6, 2.7 * k), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f,
                    new float[]{(float) Math.max(3, 6 * k), (float) Math.max(3, 5 * k)}, 0f));
            g.setColor(Color.WHITE);
            g.draw(line);
            // The ring where it lands: white inside, the player's color, an ink line around it.
            Point2D end = map.transform(route.get(route.size() - 1), null);
            double r = 10.2 * k;
            g.setColor(ink);
            g.fill(new Ellipse2D.Double(end.getX() - r - 1.7 * k, end.getY() - r - 1.7 * k, 2 * (r + 1.7 * k),
                    2 * (r + 1.7 * k)));
            g.setColor(color);
            g.fill(new Ellipse2D.Double(end.getX() - r, end.getY() - r, 2 * r, 2 * r));
            double inner = r - 4.1 * k;
            g.setColor(Theme.mix(Color.WHITE, color, 0.6));
            g.fill(new Ellipse2D.Double(end.getX() - inner, end.getY() - inner, 2 * inner, 2 * inner));
        }

        // Every panther as its round face; those of the player on turn on top. On the round map each face has a white
        // ring and an ink ring, and the followed panther is the arrow instead.
        Player onTurn = game.isOver() ? null : game.currentPlayer();
        double badge = round ? 28.5 * k : Math.max(13, unit * 1.3);
        for (int pass = 0; pass < 2; pass++) {
            for (Player player : game.players()) {
                if ((player == onTurn) != (pass == 1)) {
                    continue;
                }
                for (Piece piece : player.pieces()) {
                    if (piece == followed && round) {
                        continue;
                    }
                    Point3 at = placeOnMap(piece);
                    Point2D on = map.transform(new Point2D.Double(at.x(), at.y()), null);
                    if (round) {
                        double ring = badge / 2 + 2.5 * k;
                        g.setColor(ink);
                        g.fill(new Ellipse2D.Double(on.getX() - ring - 2 * k, on.getY() - ring - 2 * k,
                                2 * (ring + 2 * k), 2 * (ring + 2 * k)));
                        g.setColor(Color.WHITE);
                        g.fill(new Ellipse2D.Double(on.getX() - ring, on.getY() - ring, 2 * ring, 2 * ring));
                    }
                    Theme.Panther.paintAvatar(g, on.getX(), on.getY(), round ? badge : pass == 1 ? badge * 1.2 : badge,
                            Theme.colorOf(player.color()), 0);
                }
            }
        }
        if (round) {
            // You: a white arrow with an ink line that points the way you go.
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(12.2 * k, 0);
            arrow.lineTo(-10.9 * k, 10.9 * k);
            arrow.lineTo(-5.4 * k, 0);
            arrow.lineTo(-10.9 * k, -10.9 * k);
            arrow.closePath();
            AffineTransform stand = AffineTransform.getTranslateInstance(you.getX(), you.getY());
            stand.rotate(arrowTurn);
            Shape shape = stand.createTransformedShape(arrow);
            g.setColor(Color.WHITE);
            g.fill(shape);
            g.setColor(ink);
            g.setStroke(new BasicStroke((float) Math.max(1.8, 2.4 * k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }
        g.setClip(clip);
        if (!round) {
            // The flat map: a white ring inside a dark frame, like the keys of the game.
            g.setStroke(new BasicStroke(6f));
            g.setColor(ink);
            g.draw(window);
            g.setStroke(new BasicStroke(2.4f));
            g.setColor(Color.WHITE);
            g.draw(window);
        }
        g.dispose();
    }

    // ------------------------------------------------------------------ board look

    /**
     * The looks of the board itself.
     */
    public enum BoardLook {
        /** The light board. */
        LIGHT,
        /** The black board: the pale parts of the board are dark, the colors of the players stay. */
        BLACK
    }

    /** The square the ghost of the daily challenge floats over, or {@code null} for no ghost. */
    private Square ghostSquare;
    private Color ghostColor = Color.GRAY;

    /**
     * Shows the ghost of the daily challenge: a shaded panther with a halo that floats over a square, where the
     * panther of the player's best try stood at this moment of the try.
     *
     * @param square the square the ghost floats over, or {@code null} for no ghost
     * @param color  the color of the player
     */
    public void setGhost(Square square, Color color) {
        if (ghostSquare != square) {
            ghostSquare = square;
            ghostColor = color;
            repaint();
        }
    }

    /**
     * @return the square the ghost floats over, or {@code null} while there is no ghost
     */
    public Square ghostSquare() {
        return ghostSquare;
    }

    /**
     * Paints the ghost: the panther statue of the player in pale colors, see-through, a little above its square, with
     * a light halo over its head.
     */
    private void paintGhost(Graphics2D g2) {
        if (ghostSquare == null) {
            return;
        }
        double x = ghostSquare.position().col() + 0.5;
        double y = ghostSquare.position().row() + 0.5;
        double floating = 0.32 + 0.07 * Math.sin(Theme.Motion.secondsSinceStart() * 2.2);
        Point2D base = view.project(x, y, floating);
        double scale = view.scaleAt(x, y);
        double height = 0.9 * (view.isRaised() ? 1.55 : 1.3) * scale;
        double baseY = view.isRaised() ? base.getY() + height * 0.07 : base.getY() + height * 0.36 - floating * scale;
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        Theme.Panther.paintStatue(g, base.getX(), baseY, height, Theme.mix(ghostColor, Color.WHITE, 0.35), 0, 0);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.9f));
        // The halo: a light ring over the head.
        double ringW = height * 0.5;
        double ringH = height * 0.14;
        java.awt.geom.Ellipse2D ring = new java.awt.geom.Ellipse2D.Double(base.getX() - ringW / 2,
                baseY - height - ringH * 0.9, ringW, ringH);
        g.setStroke(new BasicStroke((float) Math.max(2, height * 0.05)));
        g.setColor(new Color(0xFFF3B0));
        g.draw(ring);
        g.setStroke(new BasicStroke((float) Math.max(1, height * 0.018)));
        g.setColor(new Color(0xD4A017));
        g.draw(ring);
        g.dispose();
    }

    private static BoardLook boardLook = BoardLook.LIGHT;
    /** Which look the artwork in {@link #art} was painted in. */
    private BoardLook artLook;
    /** Which world the artwork in {@link #art} was painted in. */
    private Worlds.World artWorld;
    /** Whether the artwork in {@link #art} was painted for the 3D view, where the walls and the signs stand. */
    private boolean artRaised;

    /**
     * @return {@code true} if the special squares stand on the black board now: the black board was chosen, or the
     *         world of the board is a dark one
     */
    static boolean darkBoard() {
        Worlds.World world = Worlds.current();
        return world == Worlds.World.CLASSIC ? boardLook == BoardLook.BLACK : Worlds.skin(world).dark();
    }

    /**
     * @param look the look of every board from now on
     */
    public static void setBoardLook(BoardLook look) {
        boardLook = look == null ? BoardLook.LIGHT : look;
    }

    /**
     * @return the look of the board
     */
    public static BoardLook boardLook() {
        return boardLook;
    }

    /**
     * Paints the artwork of the board again when the match or the look of the board changed.
     */
    private void ensureArt() {
        Worlds.World world = Worlds.current();
        boolean raised = view.isRaised();
        if (art == null || artGame != game || artLook != boardLook || artWorld != world || artRaised != raised
                || artChanges != game.board().changes()) {
            artChanges = game.board().changes();
            art = BoardArt.render(game, ART_CELL);
            if (darkBoard()) {
                art = keepMiddle(art, blackened(art), game.board().centerArea(), ART_CELL);
            }
            if (world != Worlds.World.CLASSIC) {
                // The frame, the plain squares and the castles of the world, over those of the board.
                Worlds.dress(art, game, ART_CELL, world, raised);
            }
            artRaised = raised;
            artGame = game;
            artLook = boardLook;
            artWorld = world;
        }
    }

    /**
     * @param light  the artwork of the light board
     * @param black  the same artwork as a black board
     * @param middle the home in the middle of the board
     * @param cell   how wide a square is in the artwork
     * @return the black board with the home in the middle as on the light board, in the clear colors of the players
     */
    static BufferedImage keepMiddle(BufferedImage light, BufferedImage black, Board.GridArea middle, double cell) {
        int x0 = (int) Math.round((BoardArt.MARGIN + middle.col()) * cell);
        int y0 = (int) Math.round((BoardArt.MARGIN + middle.row()) * cell);
        int x1 = Math.min(black.getWidth(), (int) Math.round((BoardArt.MARGIN + middle.col() + middle.cols()) * cell));
        int y1 = Math.min(black.getHeight(), (int) Math.round((BoardArt.MARGIN + middle.row() + middle.rows()) * cell));
        for (int y = Math.max(0, y0); y < y1; y++) {
            for (int x = Math.max(0, x0); x < x1; x++) {
                black.setRGB(x, y, light.getRGB(x, y));
            }
        }
        return black;
    }

    /**
     * @param picture the artwork of the light board
     * @return the same artwork as a black board: every pale, almost colorless part is turned dark, every dark,
     *         almost colorless part (the names in the castles) is turned light so it can be read, and everything with
     *         a color of its own (the players' tiles, the icons) keeps it
     */
    static BufferedImage blackened(BufferedImage picture) {
        BufferedImage dark = new BufferedImage(picture.getWidth(), picture.getHeight(), BufferedImage.TYPE_INT_ARGB);
        float[] hsb = new float[3];
        for (int y = 0; y < picture.getHeight(); y++) {
            for (int x = 0; x < picture.getWidth(); x++) {
                int argb = picture.getRGB(x, y);
                Color.RGBtoHSB(argb >> 16 & 0xFF, argb >> 8 & 0xFF, argb & 0xFF, hsb);
                if (hsb[2] < 0.36f || hsb[1] < 0.18f && hsb[2] < 0.55f) {
                    // Dark words on the pale board become light words on the black board.
                    float lightness = Math.max(0.45f, 1 - hsb[2]);
                    dark.setRGB(x, y, argb & 0xFF000000 | Color.HSBtoRGB(hsb[0], 0.04f, lightness) & 0xFFFFFF);
                    continue;
                }
                // The paler and the less colored a part is, the more it is turned over to the dark violet of the
                // agreed black board, a lighter part darker; a soft color (a lane) becomes deep; a strong color stays.
                float pale = Math.max(0, Math.min(1, (1 - hsb[1] * 3.2f) * hsb[2] * 1.35f));
                float soft = (1 - pale) * Math.max(0, Math.min(1, (0.75f - hsb[1]) / 0.35f));
                float keep = 1 - pale - soft;
                float night = Math.max(0.09f, Math.min(0.3f, 0.267f - (hsb[2] - 0.87f) * 1.3f));
                float brightness = hsb[2] * keep + night * pale + hsb[2] * 0.55f * soft;
                float strength = hsb[1] * keep + 0.54f * pale + Math.min(1, hsb[1] * 2.2f) * soft;
                float turn = 0.69f - hsb[0];
                turn -= Math.round(turn);
                int rgb = Color.HSBtoRGB(hsb[0] + turn * pale, strength, brightness);
                dark.setRGB(x, y, argb & 0xFF000000 | rgb & 0xFFFFFF);
            }
        }
        return dark;
    }

    /**
     * The night sky (F2): a soft green glow of the aurora high on one side, purple on the other, and small stars.
     *
     * @param w      the width of the sky
     * @param bottom how far down the glow reaches
     */
    static void paintAurora(Graphics2D g2, double w, double bottom) {
        double t = Theme.Motion.secondsSinceStart();
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double sway = Math.sin(t * 0.25) * w * 0.02;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w * 0.3 + sway, bottom * 0.12), (float) (w * 0.42),
                new float[]{0f, 0.55f, 1f}, new Color[]{new Color(46, 230, 140, 120), new Color(30, 200, 170, 45),
                new Color(30, 200, 170, 0)}));
        g.fill(new Rectangle2D.Double(0, 0, w, bottom));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(w * 0.85 - sway, bottom * 0.2), (float) (w * 0.35),
                new float[]{0f, 1f}, new Color[]{new Color(155, 107, 255, 95), new Color(155, 107, 255, 0)}));
        g.fill(new Rectangle2D.Double(0, 0, w, bottom));
        java.util.Random stars = new java.util.Random(11);
        for (int i = 0; i < 60; i++) {
            double x = stars.nextDouble() * w;
            double y = stars.nextDouble() * bottom * 0.8;
            double twinkle = 0.4 + 0.6 * Math.abs(Math.sin(t * 0.8 + i));
            g.setColor(new Color(255, 255, 255, (int) (150 * twinkle)));
            double r = 1 + stars.nextDouble() * 1.4;
            g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
        }
        g.dispose();
    }

    /** Where the mouse was pressed; a release far from there was a drag. */
    private Point pressedAt;

    /**
     * What the board tells the admin's test panel in a test game: a panther dropped somewhere, a square clicked.
     */
    public interface TestEdits {

        /**
         * @param piece    the panther the admin took
         * @param square   the square it was dropped on: a square of the board, the home square of its path when it
         *                 was dropped on the home in the middle, or {@code null} off the track
         * @param inCastle {@code true} if it was dropped in its own castle
         */
        void pantherDropped(Piece piece, Square square, boolean inCastle);

        /**
         * @param square the square the admin clicked
         */
        void squareClicked(Square square);
    }

    /** The test panel in a test game, or {@code null}. */
    private TestEdits testEdits;
    /** The panther the admin is taking across the board in a test game, or {@code null}. */
    private Piece dragged;
    /** Where the mouse is while a panther is taken, or {@code null} before it moved. */
    private Point dragAt;

    /**
     * @param edits the test panel of a test game, or {@code null}: then panthers cannot be taken and squares clicked
     */
    public void setTestEdits(TestEdits edits) {
        testEdits = edits;
        dragged = null;
        dragAt = null;
    }

    /**
     * @param point a point of the panel
     * @return the place of the board under it, in squares, or {@code null} above the horizon
     */
    private Point2D boardPointAt(Point point) {
        if (game == null) {
            return null;
        }
        if (view.isRaised()) {
            double[] at = view.onBoard(point.x, point.y);
            return at == null ? null : new Point2D.Double(at[0], at[1]);
        }
        return view.flatPoint(point.x, point.y);
    }

    /**
     * @param point a point of the panel
     * @return the square of the board under it, or {@code null}
     */
    Square squareAt(Point point) {
        Point2D at = boardPointAt(point);
        if (at == null) {
            return null;
        }
        int row = (int) Math.floor(at.getY());
        int col = (int) Math.floor(at.getX());
        for (Square square : game.board().squares()) {
            if (square.position().row() == row && square.position().col() == col) {
                return square;
            }
        }
        return null;
    }

    private static boolean inside(Board.GridArea area, int row, int col) {
        return row >= area.row() && row < area.row() + area.rows() && col >= area.col() && col < area.col() + area.cols();
    }

    /**
     * Tells the test panel where the admin dropped a panther: on a square, in the home in the middle, or in its castle.
     */
    private void dropPanther(Piece piece, Point point) {
        Point2D at = boardPointAt(point);
        if (at == null) {
            testEdits.pantherDropped(piece, null, false);
            return;
        }
        int row = (int) Math.floor(at.getY());
        int col = (int) Math.floor(at.getX());
        Board board = game.board();
        if (inside(board.castleArea(piece.owner().seat()), row, col)) {
            testEdits.pantherDropped(piece, null, true);
        } else if (inside(board.centerArea(), row, col)) {
            testEdits.pantherDropped(piece, piece.path().get(piece.lastIndex()), false);
        } else {
            testEdits.pantherDropped(piece, squareAt(point), false);
        }
    }

    /**
     * Draws the panther the admin is taking under the mouse, and lights up the square under it.
     */
    private void paintDraggedPanther(Graphics2D g2) {
        if (dragged == null || dragAt == null) {
            return;
        }
        Color color = Theme.colorOf(dragged.owner().color());
        Square under = squareAt(dragAt);
        if (under != null) {
            int r = under.position().row();
            int c = under.position().col();
            Path2D cell = new Path2D.Double();
            Point2D a = view.project(c, r, 0);
            cell.moveTo(a.getX(), a.getY());
            for (double[] corner : new double[][]{{c + 1, r}, {c + 1, r + 1}, {c, r + 1}}) {
                Point2D p = view.project(corner[0], corner[1], 0);
                cell.lineTo(p.getX(), p.getY());
            }
            cell.closePath();
            g2.setColor(Theme.alpha(color, 0.35));
            g2.fill(cell);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(cell);
        }
        double size = Math.max(36, view.scale() * 1.5);
        Graphics2D ghost = (Graphics2D) g2.create();
        ghost.setComposite(AlphaComposite.SrcOver.derive(0.85f));
        Theme.Panther.paintStatue(ghost, dragAt.x, dragAt.y + size * 0.25, size, color, 0, 0);
        ghost.dispose();
    }

    /**
     * @param player a player's color
     * @return the color of that player's route line, landing ring and LAND HERE sign: for green the green of the
     *         agreed pictures, and the same change for every other color
     */
    static Color routeColor(Color player) {
        return Theme.mix(player, Color.BLACK, 0.85);
    }

    /**
     * The home in the middle of the board, the place every panther wants to reach, as a solid shape: a two-step base,
     * purple below and white above, with a thin line in each player's color along the side that player's lane comes
     * from; on it a tall roof with one face for each side in that side's color; and a small gold crown on top. The same
     * home stands in the 3D view, which gives the projection that places its points.
     */
    static final class Home {

        /**
         * Places a point of the board on the screen.
         */
        interface Projection {

            /**
             * @param x across the board, in board units
             * @param y down the board, in board units
             * @param z height above the board, in board units
             * @return where the point is seen, or {@code null} if it cannot be seen (behind the eye)
             */
            Point2D at(double x, double y, double z);
        }

        /** Where the light comes from, for the shading of the faces. */
        private static final double[] LIGHT = normalized(-6, 8, 14);

        private Home() {
        }

        private static double[] normalized(double x, double y, double z) {
            double length = Math.sqrt(x * x + y * y + z * z);
            return new double[]{x / length, y / length, z / length};
        }

        /**
         * @param game the match
         * @return the middle of the home and half its width, in board units
         */
        static double[] place(Game.State game) {
            Board.GridArea area = game.board().centerArea();
            return new double[]{area.col() + area.cols() / 2.0, area.row() + area.rows() / 2.0,
                    Math.min(area.cols(), area.rows()) / 2.0};
        }

        /**
         * @param game the match
         * @param roof {@code true} for the colors of the roof, {@code false} for the thin lines on the base
         * @return the color of each side of the home: left, right, top, bottom of the board, the color of the player
         *         whose lane comes from that side
         */
        private static Color[] sides(Game.State game, boolean roof) {
            Board board = game.board();
            Board.GridArea area = board.centerArea();
            int midRow = area.row() + area.rows() / 2;
            int midCol = area.col() + area.cols() / 2;
            Color[] colors = new Color[4];
            for (Board.Seat seat : Board.Seat.values()) {
                List<Square> path = board.pathFor(seat);
                Board.GridPosition finish = path.get(path.size() - 1).position();
                int dr = finish.row() - midRow;
                int dc = finish.col() - midCol;
                int side = dc < 0 ? 0 : dc > 0 ? 1 : dr < 0 ? 2 : 3;
                Player player = BoardArt.playerAt(game, seat);
                Color chosen = player == null ? null : Theme.colorOf(player.color());
                colors[side] = roof ? Scenery.roofColor(chosen) : Scenery.wallColor(chosen);
            }
            for (int i = 0; i < 4; i++) {
                if (colors[i] == null) {
                    colors[i] = roof ? Scenery.roofColor(null) : Scenery.wallColor(null);
                }
            }
            return colors;
        }

        /**
         * Paints the home.
         *
         * @param g2   the graphics
         * @param game the match
         * @param p    the projection of the view
         */
        static void paint(Graphics2D g2, Game.State game, Projection p) {
            double[] at = place(game);
            double cx = at[0];
            double cy = at[1];
            double half = at[2];
            double low = half * 0.09;
            double step = low + half * 0.07;
            Color[] lines = sides(game, false);
            Color[] roofs = sides(game, true);
            Graphics2D g = (Graphics2D) g2.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            // Which way round a face seen from outside is drawn on the screen: the top of the base is always seen.
            // Every face is turned the same way round its outward side first (see outward).
            Path2D top = face(p, outward(new double[][]{{cx - half * 0.98, cy - half * 0.98, low},
                    {cx + half * 0.98, cy - half * 0.98, low}, {cx + half * 0.98, cy + half * 0.98, low},
                    {cx - half * 0.98, cy + half * 0.98, low}}, new double[]{0, 0, 1}));
            if (top == null) {
                g.dispose();
                return;
            }
            double front = Math.signum(area(top));
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            // A flat base: a purple step, and a wide white step on it with a thin line in each player's color along
            // its side.
            box(g, p, front, cx, cy, half * 0.98, 0, low, new Color(0x5B2BBF), null, false);
            box(g, p, front, cx, cy, half * 0.88, low, step, new Color(0xF5F3FF), lines, true);
            roof(g, p, front, cx, cy, half * 0.74, step, step + half * 0.62, roofs);
            crown(g, p, cx, cy, step + half * 0.62, half * 0.22);
            g.dispose();
        }

        /**
         * @return how many pixels a length of the board is seen as at a place, measured upward
         */
        private static double screenSize(Projection p, double x, double y, double z, double length) {
            Point2D a = p.at(x, y, z);
            Point2D b = p.at(x, y, z + length);
            return a == null || b == null ? 0 : a.distance(b);
        }

        /**
         * @return the face as a shape on the screen, or {@code null} if one of its corners cannot be seen
         */
        private static Path2D face(Projection p, double[][] corners) {
            Path2D shape = new Path2D.Double();
            for (int i = 0; i < corners.length; i++) {
                Point2D at = p.at(corners[i][0], corners[i][1], corners[i][2]);
                if (at == null) {
                    return null;
                }
                if (i == 0) {
                    shape.moveTo(at.getX(), at.getY());
                } else {
                    shape.lineTo(at.getX(), at.getY());
                }
            }
            shape.closePath();
            return shape;
        }

        /**
         * @param corners the corners of a face
         * @param normal  the way the face looks, away from the shape
         * @return the corners in the order that turns the same way around the outward side as every other face, so
         *         the faces seen from outside are all drawn the same way round on the screen
         */
        static double[][] outward(double[][] corners, double[] normal) {
            double[] a = corners[0];
            double[] b = corners[1];
            double[] c = corners[2];
            double ux = b[0] - a[0];
            double uy = b[1] - a[1];
            double uz = b[2] - a[2];
            double vx = c[0] - a[0];
            double vy = c[1] - a[1];
            double vz = c[2] - a[2];
            double nx = uy * vz - uz * vy;
            double ny = uz * vx - ux * vz;
            double nz = ux * vy - uy * vx;
            if (nx * normal[0] + ny * normal[1] + nz * normal[2] >= 0) {
                return corners;
            }
            double[][] turned = new double[corners.length][];
            for (int i = 0; i < corners.length; i++) {
                turned[i] = corners[corners.length - 1 - i];
            }
            return turned;
        }

        /**
         * @return twice the area of a shape on the screen, with a sign that says which way round it is drawn
         */
        private static double area(Path2D shape) {
            double sum = 0;
            double[] c = new double[6];
            double firstX = 0;
            double firstY = 0;
            double lastX = 0;
            double lastY = 0;
            boolean first = true;
            for (java.awt.geom.PathIterator it = shape.getPathIterator(null); !it.isDone(); it.next()) {
                int type = it.currentSegment(c);
                if (type == java.awt.geom.PathIterator.SEG_CLOSE) {
                    continue;
                }
                if (first) {
                    firstX = c[0];
                    firstY = c[1];
                    first = false;
                } else {
                    sum += lastX * c[1] - c[0] * lastY;
                }
                lastX = c[0];
                lastY = c[1];
            }
            return sum + lastX * firstY - firstX * lastY;
        }

        /**
         * Fills a face that is seen from outside in its color, shaded by how it faces the light. No outline, as in the
         * agreed pictures.
         */
        private static void paintFace(Graphics2D g, Projection p, double front, double[][] corners, double[] normal,
                                      Color color) {
            Path2D shape = face(p, outward(corners, normal));
            if (shape == null || Math.signum(area(shape)) != front) {
                return;
            }
            double light = normal[0] * LIGHT[0] + normal[1] * LIGHT[1] + normal[2] * LIGHT[2];
            // The face keeps its color where the light falls on it, and turns up to a quarter darker away from it.
            g.setColor(Theme.mix(color, Color.BLACK, 0.74 + 0.26 * Math.max(0, Math.min(1, light / 0.8))));
            g.fill(shape);
            g.draw(shape);
        }

        /**
         * One step of the base: a flat box; the white one has a thin line in each side's color along its sides.
         */
        private static void box(Graphics2D g, Projection p, double front, double cx, double cy, double half, double z0,
                                double z1, Color color, Color[] lines, boolean lined) {
            double l = cx - half;
            double r = cx + half;
            double t = cy - half;
            double b = cy + half;
            // The four sides.
            double[][][] sides = {
                    {{l, b, z0}, {l, t, z0}, {l, t, z1}, {l, b, z1}},
                    {{r, t, z0}, {r, b, z0}, {r, b, z1}, {r, t, z1}},
                    {{l, t, z0}, {r, t, z0}, {r, t, z1}, {l, t, z1}},
                    {{r, b, z0}, {l, b, z0}, {l, b, z1}, {r, b, z1}}};
            double[][] normals = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}};
            for (int i = 0; i < 4; i++) {
                paintFace(g, p, front, sides[i], normals[i], color);
                if (lined) {
                    // The thin line in the color of the player whose lane comes from this side.
                    double[][] band = new double[4][];
                    double lo = z0 + (z1 - z0) * 0.12;
                    double hi = z0 + (z1 - z0) * 0.84;
                    for (int k = 0; k < 4; k++) {
                        band[k] = new double[]{sides[i][k][0], sides[i][k][1], k < 2 ? lo : hi};
                    }
                    Path2D line = face(p, outward(band, normals[i]));
                    if (line != null && Math.signum(area(line)) == front) {
                        g.setColor(lines[i]);
                        g.fill(line);
                    }
                }
            }
            paintFace(g, p, front, new double[][]{{l, t, z1}, {r, t, z1}, {r, b, z1}, {l, b, z1}},
                    new double[]{0, 0, 1}, color);
        }

        /**
         * The roof: a pyramid with one face toward each side of the board, in that side's color.
         */
        private static void roof(Graphics2D g, Projection p, double front, double cx, double cy, double half,
                                 double z0, double apex, Color[] colors) {
            double l = cx - half;
            double r = cx + half;
            double t = cy - half;
            double b = cy + half;
            double rise = apex - z0;
            double[] tip = {cx, cy, apex};
            double[][][] faces = {
                    {{l, b, z0}, {l, t, z0}, tip},
                    {{r, t, z0}, {r, b, z0}, tip},
                    {{l, t, z0}, {r, t, z0}, tip},
                    {{r, b, z0}, {l, b, z0}, tip}};
            double[][] normals = {normalized(-rise, 0, half), normalized(rise, 0, half), normalized(0, -rise, half),
                    normalized(0, rise, half)};
            for (int i = 0; i < 4; i++) {
                paintFace(g, p, front, faces[i], normals[i], colors[i]);
            }
        }

        /**
         * The 3D gold crown on the tip of the roof, as in the agreed picture of the home (F5): a round gold band seen
         * a little from above, with its dark inside showing at the top, six points standing on its rim with a gold
         * ball on each tip, and small jewels on the front of the band; shaded, without black outlines.
         */
        private static void crown(Graphics2D g, Projection p, double cx, double cy, double apex, double radius) {
            Point2D foot = p.at(cx, cy, apex);
            double r = screenSize(p, cx, cy, apex, radius);
            if (foot == null || r < 3) {
                return;
            }
            double x = foot.getX();
            double ry = r * 0.34;
            double bottom = foot.getY() - r * 0.15;
            double top = bottom - r * 0.78;
            Color light = new Color(0xFFE38A);
            Color gold = new Color(0xF2B723);
            Color deep = new Color(0x9A6A0E);
            Color inside = new Color(0x6B4708);
            // The points at the back first, behind the band.
            int count = 6;
            for (int pass = 0; pass < 2; pass++) {
                for (int k = 0; k < count; k++) {
                    double a = k * 2 * Math.PI / count + Math.PI / count;
                    boolean back = Math.sin(a) < 0;
                    if (back != (pass == 0)) {
                        continue;
                    }
                    double bx = x + Math.cos(a) * r;
                    double by = top + Math.sin(a) * ry;
                    double half = r * 0.36;
                    double tipX = x + Math.cos(a) * r * 0.92;
                    double tipY = by - r * 0.95;
                    Path2D point = new Path2D.Double();
                    point.moveTo(bx - half * Math.abs(Math.sin(a)) - half * 0.4, by);
                    point.quadTo(tipX - half * 0.2, tipY + r * 0.35, tipX, tipY);
                    point.quadTo(tipX + half * 0.2, tipY + r * 0.35, bx + half * Math.abs(Math.sin(a)) + half * 0.4, by);
                    point.closePath();
                    double shade = (Math.cos(a) + 1) / 2;
                    g.setPaint(new GradientPaint((float) (bx - half), (float) tipY, back ? Theme.mix(gold, deep, 0.45)
                            : Theme.mix(light, gold, shade), (float) (bx + half), (float) by, back ? deep
                            : Theme.mix(gold, deep, shade * 0.8)));
                    g.fill(point);
                    double ball = r * 0.13;
                    g.setPaint(new java.awt.RadialGradientPaint(new Point2D.Double(tipX - ball * 0.4, tipY - ball * 0.4),
                            (float) (ball * 1.6), new float[]{0f, 1f}, new Color[]{new Color(0xFFF4C2),
                            back ? deep : gold}));
                    g.fill(new Ellipse2D.Double(tipX - ball, tipY - ball, 2 * ball, 2 * ball));
                }
                if (pass == 0) {
                    // The dark inside of the crown, seen from above, then the band in front of it.
                    g.setColor(inside);
                    g.fill(new Ellipse2D.Double(x - r, top - ry, 2 * r, 2 * ry));
                    Path2D band = new Path2D.Double();
                    band.moveTo(x - r, top);
                    band.lineTo(x - r, bottom);
                    band.append(new java.awt.geom.Arc2D.Double(x - r, bottom - ry, 2 * r, 2 * ry, 180, 180,
                            java.awt.geom.Arc2D.OPEN), true);
                    band.lineTo(x + r, top);
                    band.append(new java.awt.geom.Arc2D.Double(x - r, top - ry, 2 * r, 2 * ry, 0, -180,
                            java.awt.geom.Arc2D.OPEN), true);
                    band.closePath();
                    g.setPaint(new java.awt.LinearGradientPaint((float) (x - r), 0f, (float) (x + r), 0f,
                            new float[]{0f, 0.35f, 0.7f, 1f}, new Color[]{gold, light, gold, deep}));
                    g.fill(band);
                    // A bright rim along the top of the band.
                    g.setStroke(new BasicStroke((float) Math.max(1, r * 0.08), BasicStroke.CAP_ROUND,
                            BasicStroke.JOIN_ROUND));
                    g.setColor(new Color(0xFFF0B0));
                    g.draw(new java.awt.geom.Arc2D.Double(x - r, top - ry, 2 * r, 2 * ry, 180, 180,
                            java.awt.geom.Arc2D.OPEN));
                    // The jewels on the front of the band.
                    Color[] jewels = {new Color(0xE0245E), new Color(0x22C55E), new Color(0x2E9BFF)};
                    for (int j = 0; j < 3; j++) {
                        double a = Math.PI * (0.3 + j * 0.2);
                        double jx = x + Math.cos(a) * r * 0.75;
                        double jy = (top + bottom) / 2 + Math.sin(a) * ry * 0.9;
                        double size = r * 0.16;
                        g.setColor(jewels[j]);
                        g.fill(new Ellipse2D.Double(jx - size, jy - size * 0.8, 2 * size, 1.6 * size));
                        g.setColor(new Color(255, 255, 255, 170));
                        g.fill(new Ellipse2D.Double(jx - size * 0.45, jy - size * 0.55, size * 0.5, size * 0.4));
                    }
                }
            }
        }

        /**
         * A box with straight sides standing on the board, without outlines, as the castle walls and the raised
         * squares are in the agreed pictures: the sides in one color, a little darker on the sides that face left or
         * right, and the top in a color of its own.
         *
         * @param side the color of its sides
         * @param lid  the color of its top, or {@code null} to draw only the sides, under a top that is a picture
         * @param open the sides not to draw, where the next piece of the same wall goes on: 1 left, 2 right, 4 top,
         *             8 bottom of the board
         */
        static void block(Graphics2D g2, Projection p, double l, double t, double r, double b, double z0, double z1,
                          Color side, Color lid, int open) {
            Path2D top = face(p, outward(new double[][]{{l, t, z1}, {r, t, z1}, {r, b, z1}, {l, b, z1}},
                    new double[]{0, 0, 1}));
            if (top == null) {
                return;
            }
            double front = Math.signum(area(top));
            Graphics2D g = (Graphics2D) g2.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setStroke(new BasicStroke(1f));
            double[][][] sides = {
                    {{l, b, z0}, {l, t, z0}, {l, t, z1}, {l, b, z1}},
                    {{r, t, z0}, {r, b, z0}, {r, b, z1}, {r, t, z1}},
                    {{l, t, z0}, {r, t, z0}, {r, t, z1}, {l, t, z1}},
                    {{r, b, z0}, {l, b, z0}, {l, b, z1}, {r, b, z1}}};
            double[][] normals = {{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}};
            for (int i = 0; i < 4; i++) {
                if ((open & (1 << i)) == 0) {
                    flat(g, p, front, sides[i], normals[i], i < 2 ? Theme.mix(side, Color.BLACK, 0.97) : side);
                }
            }
            if (lid != null) {
                flat(g, p, front, new double[][]{{l, t, z1}, {r, t, z1}, {r, b, z1}, {l, b, z1}},
                        new double[]{0, 0, 1}, lid);
            }
            g.dispose();
        }

        /**
         * Fills a face that is seen from outside in one color, edged in the same color so the pieces of a wall meet
         * without a seam.
         */
        private static void flat(Graphics2D g, Projection p, double front, double[][] corners, double[] normal,
                                 Color color) {
            Path2D shape = face(p, outward(corners, normal));
            if (shape == null || Math.signum(area(shape)) != front) {
                return;
            }
            g.setColor(color);
            g.fill(shape);
            g.draw(shape);
        }

        /**
         * Lays a part of a picture flat on the board at a height, as its place is seen: in a few pieces, so a large
         * near square narrows toward its far side.
         *
         * @param image the picture
         * @param sx    the left of the part of the picture
         * @param sy    its top
         * @param sw    its width
         * @param sh    its height
         */
        static void picture(Graphics2D g2, Projection p, BufferedImage image, double sx, double sy, double sw, double sh,
                            double l, double t, double r, double b, double z) {
            Point2D a = p.at(l, t, z);
            Point2D c = p.at(r, b, z);
            if (a == null || c == null) {
                return;
            }
            int parts = a.distance(c) > 90 ? 4 : 1;
            Graphics2D g = (Graphics2D) g2.create();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Shape before = g.getClip();
            for (int i = 0; i < parts; i++) {
                for (int j = 0; j < parts; j++) {
                    double x0 = l + (r - l) * i / parts;
                    double x1 = l + (r - l) * (i + 1) / parts;
                    double y0 = t + (b - t) * j / parts;
                    double y1 = t + (b - t) * (j + 1) / parts;
                    Point2D o = p.at(x0, y0, z);
                    Point2D ax = p.at(x1, y0, z);
                    Point2D ay = p.at(x0, y1, z);
                    Point2D far = p.at(x1, y1, z);
                    if (o == null || ax == null || ay == null || far == null) {
                        continue;
                    }
                    Path2D piece = new Path2D.Double();
                    piece.moveTo(o.getX(), o.getY());
                    piece.lineTo(ax.getX(), ax.getY());
                    piece.lineTo(far.getX(), far.getY());
                    piece.lineTo(ay.getX(), ay.getY());
                    piece.closePath();
                    double pw = sw / parts;
                    double ph = sh / parts;
                    AffineTransform at = new AffineTransform((ax.getX() - o.getX()) / pw, (ax.getY() - o.getY()) / pw,
                            (ay.getX() - o.getX()) / ph, (ay.getY() - o.getY()) / ph, o.getX(), o.getY());
                    at.translate(-(sx + pw * i), -(sy + ph * j));
                    g.setClip(before);
                    java.awt.geom.Area area = new java.awt.geom.Area(piece);
                    area.add(new java.awt.geom.Area(new BasicStroke(0.8f).createStrokedShape(piece)));
                    g.clip(area);
                    g.drawImage(image, at, null);
                }
            }
            g.dispose();
        }
    }

    /**
     * What stands up from the board in the 3D view besides the panthers, as in the agreed pictures: the home, a low
     * wall in the player's color around each castle (grey around a free corner), and the question and surprise squares
     * as small raised blocks. The flat 2D board has none of it.
     */
    static final class Scenery {

        /** How high a castle wall stands, how thick it is and how far in from the edge of the castle, in squares. */
        static final double WALL_HEIGHT = 0.36;
        static final double WALL_THICKNESS = 0.26;
        static final double WALL_INSET = 0.08;
        /** How high a question or surprise square stands above the board, in squares. */
        static final double BLOCK_HEIGHT = 0.22;
        /** How far a raised square floats over the board, and how much of its square it covers. */
        static final double BLOCK_GAP = 0.04;
        static final double BLOCK_WIDE = 0.78;

        /**
         * The colors the agreed pictures show for the players' colors that are in them (green, yellow, blue): the top
         * of a castle wall, and the roof of the home.
         */
        private static final int[][] AGREED = {
                {0x2EE66B, 0x16A34A, 0x2E9E57},
                {0xFFD23F, 0xCA8A04, 0xB08D2A},
                {0x3D9BFF, 0x2563EB, 0x2E7DD7}};

        /**
         * @param chosen a player's color, or {@code null} for a free corner
         * @return the color of the castle wall of that player: the agreed color for the colors of the agreed pictures,
         *         and for every other color the same change (stronger and darker); grey for a free corner
         */
        static Color wallColor(Color chosen) {
            return agreed(chosen, 1, new Color(0x9CA3AF), 1.2f, 0.7f);
        }

        /**
         * @param chosen a player's color, or {@code null} for a free corner
         * @return the color of that player's side of the roof of the home
         */
        static Color roofColor(Color chosen) {
            return agreed(chosen, 2, new Color(0x9A9AB0), 1f, 0.72f);
        }

        private static Color agreed(Color chosen, int column, Color free, float stronger, float darker) {
            if (chosen == null) {
                return free;
            }
            for (int[] row : AGREED) {
                if ((chosen.getRGB() & 0xFFFFFF) == row[0]) {
                    return new Color(row[column]);
                }
            }
            float[] hsb = Color.RGBtoHSB(chosen.getRed(), chosen.getGreen(), chosen.getBlue(), null);
            return Color.getHSBColor(hsb[0], Math.min(1, hsb[1] * stronger), hsb[2] * darker);
        }

        /**
         * Something that stands on the board at a place, drawn in its turn among the panthers, far things first.
         *
         * @param x     across the board, in board units
         * @param y     down the board, in board units
         * @param paint draws it
         */
        record Item(double x, double y, Runnable paint) {
        }

        private Scenery() {
        }

        /**
         * @return the home and the castle walls, the walls cut in pieces one square long so each piece stands in the
         *         right order between the panthers
         */
        static List<Item> standing(Graphics2D g2, Game.State game, Home.Projection p) {
            List<Item> items = new ArrayList<>();
            double[] middle = Home.place(game);
            items.add(new Item(middle[0], middle[1], () -> Home.paint(g2, game, p)));
            Board board = game.board();
            for (Board.Seat seat : Board.Seat.values()) {
                Board.GridArea area = board.castleArea(seat);
                if (area == null) {
                    continue;
                }
                Player player = BoardArt.playerAt(game, seat);
                // The top of the wall is lit; its sides are a little darker.
                Color own = wallColor(player == null ? null : Theme.colorOf(player.color()));
                Color color = boardLook == BoardLook.BLACK ? Theme.mix(own, Color.WHITE, 0.96)
                        : Theme.mix(own, Color.BLACK, 0.91);
                double l = area.col() + WALL_INSET;
                double t = area.row() + WALL_INSET;
                double r = area.col() + area.cols() - WALL_INSET;
                double b = area.row() + area.rows() - WALL_INSET;
                double k = WALL_THICKNESS;
                Worlds.World world = Worlds.current();
                if (world != Worlds.World.CLASSIC) {
                    // What stands in the castle in this world: its walls and gate and the things of the world.
                    WorldScenes.castle(items, g2, p, board.cols(), board.rows(), world, area.col(), area.row(),
                            area.cols(), player == null ? null : Theme.colorOf(player.color()),
                            player == null ? Assets.Texts.get("board.freeCorner") : player.name());
                    continue;
                }
                // The walls along the top and the bottom run across the castle; the side walls fit between them.
                wall(items, g2, p, color, l, t, r, t + k, true);
                wall(items, g2, p, color, l, b - k, r, b, true);
                wall(items, g2, p, color, l, t + k, l + k, b - k, false);
                wall(items, g2, p, color, r - k, t + k, r, b - k, false);
            }
            return items;
        }

        /**
         * Adds one wall, in pieces about one square long.
         */
        private static void wall(List<Item> items, Graphics2D g2, Home.Projection p, Color color, double l, double t,
                                 double r, double b, boolean across) {
            double length = across ? r - l : b - t;
            int parts = Math.max(1, (int) Math.ceil(length));
            for (int i = 0; i < parts; i++) {
                double from = i * length / parts;
                double to = (i + 1) * length / parts;
                double x0 = across ? l + from : l;
                double x1 = across ? l + to : r;
                double y0 = across ? t : t + from;
                double y1 = across ? b : t + to;
                // Where the next piece goes on, there is no side to draw.
                int open = (i > 0 ? (across ? 1 : 4) : 0) | (i < parts - 1 ? (across ? 2 : 8) : 0);
                items.add(new Item((x0 + x1) / 2, (y0 + y1) / 2,
                        () -> Home.block(g2, p, x0, y0, x1, y1, 0, WALL_HEIGHT, Theme.mix(color, Color.BLACK, 0.83),
                                color, open)));
            }
        }

        /**
         * The question and surprise squares, raised as in the agreed pictures: a small white block that floats just
         * over its square, with the picture of the square on its top.
         *
         * @param art    the artwork of the board, from which the picture of each square is taken
         * @param cell   how many pixels of the artwork one square is
         */
        static void paintRaisedSquares(Graphics2D g2, Game.State game, Home.Projection p, BufferedImage art,
                                       double cell) {
            Color side = darkBoard() ? new Color(0x2B2748) : new Color(0xE0DCE8);
            for (Square square : game.board().sharedTrack()) {
                if (square.type() != Square.Type.QUESTION
                        && square.type() != Square.Type.SURPRISE) {
                    continue;
                }
                Board.GridPosition at = square.position();
                double in = (1 - BLOCK_WIDE) / 2;
                double l = at.col() + in;
                double t = at.row() + in;
                double r = at.col() + 1 - in;
                double b = at.row() + 1 - in;
                Home.block(g2, p, l, t, r, b, BLOCK_GAP, BLOCK_GAP + BLOCK_HEIGHT, side, null, 0);
                // The picture of the square, a little smaller than on the board.
                double edge = 0.055;
                Home.picture(g2, p, art, (BoardArt.MARGIN + at.col() + edge) * cell,
                        (BoardArt.MARGIN + at.row() + edge) * cell, (1 - 2 * edge) * cell, (1 - 2 * edge) * cell, l, t, r,
                        b, BLOCK_GAP + BLOCK_HEIGHT);
            }
        }
    }

    /**
     * The body of the board in the 3D view, as in the agreed picture: the slab under the artwork, and under it a
     * darker base that stands out a little on every side. No outlines; each side has its own shade.
     */
    private void paintSlab(Graphics2D g2) {
        Board board = game.board();
        double m = BoardArt.MARGIN;
        double out = BASE_OUT;
        double low = -Camera.SLAB;
        Graphics2D g = (Graphics2D) g2.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Worlds.World world = Worlds.current();
        if (world != Worlds.World.CLASSIC) {
            // The body of the board and its base in the colors of the world.
            Worlds.Skin skin = Worlds.skin(world);
            box(g, -m - out, -m - out, board.cols() + m + out, board.rows() + m + out, low - BASE_DEEP, low,
                    Worlds.dark(skin.baseSide(), 0.12), skin.baseSide(), skin.baseTop());
            box(g, -m, -m, board.cols() + m, board.rows() + m, low, 0, Worlds.dark(skin.slabSide(), 0.12),
                    skin.slabSide(), null);
            g.dispose();
            return;
        }
        boolean dark = boardLook == BoardLook.BLACK;
        // The base: its sides, then its top; the slab stands on it.
        box(g, -m - out, -m - out, board.cols() + m + out, board.rows() + m + out, low - BASE_DEEP, low,
                dark ? new Color(0x130C30) : new Color(0x45209C),
                dark ? new Color(0x160E36) : new Color(0x4820A2),
                dark ? new Color(0x1C1244) : new Color(0x582AB9));
        box(g, -m, -m, board.cols() + m, board.rows() + m, low, 0,
                dark ? new Color(0x2B1E66) : new Color(0x6A45CA),
                dark ? new Color(0x30226E) : new Color(0x6F48D2), null);
        g.dispose();
    }

    /** How far the base stands out under the slab of the 3D board, and how deep it is, in board units. */
    private static final double BASE_OUT = 0.3;
    private static final double BASE_DEEP = 0.4;

    /**
     * One box of the body of the 3D board: the sides that face the viewer, and its top.
     *
     * @param leftSide  the color of a side seen on the left of the nearest corner
     * @param rightSide the color of a side seen on the right of it
     * @param lid       the color of the top, or {@code null} for no top (the artwork lies there)
     */
    private void box(Graphics2D g, double l, double t, double r, double b, double z0, double z1, Color leftSide,
                     Color rightSide, Color lid) {
        double[][] corners = {{l, t}, {r, t}, {r, b}, {l, b}};
        double middle = view.depth((l + r) / 2, (t + b) / 2);
        for (int i = 0; i < corners.length; i++) {
            double[] a = corners[i];
            double[] c = corners[(i + 1) % corners.length];
            // A side faces the viewer when its middle is nearer than the middle of the board.
            if (view.depth((a[0] + c[0]) / 2, (a[1] + c[1]) / 2) <= middle) {
                continue;
            }
            Point2D topA = view.project(a[0], a[1], z1);
            Point2D topC = view.project(c[0], c[1], z1);
            Path2D face = new Path2D.Double();
            face.moveTo(topA.getX(), topA.getY());
            face.lineTo(topC.getX(), topC.getY());
            Point2D lowC = view.project(c[0], c[1], z0);
            Point2D lowA = view.project(a[0], a[1], z0);
            face.lineTo(lowC.getX(), lowC.getY());
            face.lineTo(lowA.getX(), lowA.getY());
            face.closePath();
            // Seen from the front left: a side that runs down to the right on the screen is on the left.
            boolean onLeft = (topC.getX() - topA.getX()) * (topC.getY() - topA.getY()) > 0;
            Color color = onLeft ? leftSide : rightSide;
            g.setColor(color);
            g.fill(face);
            g.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(face);
        }
        if (lid != null) {
            Path2D top = new Path2D.Double();
            for (int i = 0; i < corners.length; i++) {
                Point2D at = view.project(corners[i][0], corners[i][1], z1);
                if (i == 0) {
                    top.moveTo(at.getX(), at.getY());
                } else {
                    top.lineTo(at.getX(), at.getY());
                }
            }
            top.closePath();
            g.setColor(lid);
            g.fill(top);
        }
    }

    /**
     * The ways to look at the board.
     */
    public enum ViewMode {
        /** The flat board seen from above. */
        FLAT,
        /** The 3D board: a thick slab seen from the front left and from above, with the panthers standing on it. */
        RAISED
    }

    private ViewMode viewMode = ViewMode.FLAT;
    /** The 3D board stays still, seen from the front as the 2D board, and does not turn with the turn (Round 12). */
    private static final boolean STILL_3D = true;
    /**
     * @return the camera of this board: how it is looked at
     */
    Camera camera() {
        return view;
    }

    /**
     * The zoom keys beside the board (F1): nearer or further, in every view.
     *
     * @param nearer {@code true} for +, {@code false} for -
     */
    public void zoom(boolean nearer) {
        view.setZoom(view.zoom() * (nearer ? 1.12 : 1 / 1.12));
        repaint();
    }

    /**
     * @param mode how the board is looked at from now on
     */
    public void setViewMode(ViewMode mode) {
        viewMode = mode == null ? ViewMode.FLAT : mode;
        view.setRaised(viewMode != ViewMode.FLAT);
        repaint();
    }

    /**
     * @param cells squares of the board
     * @return the area of the screen that shows them, in this panel's coordinates
     */
    public Rectangle spotOf(java.util.Collection<Board.GridPosition> cells) {
        view.fitToPanel(getWidth(), getHeight());
        Rectangle2D around = null;
        for (Board.GridPosition cell : cells) {
            for (double[] corner : new double[][]{{0, 0}, {1, 0}, {0, 1}, {1, 1}}) {
                Point2D at = view.project(cell.col() + corner[0], cell.row() + corner[1], 0);
                Rectangle2D dot = new Rectangle2D.Double(at.getX(), at.getY(), 0.01, 0.01);
                around = around == null ? dot : around.createUnion(dot);
            }
        }
        return around == null ? new Rectangle() : around.getBounds();
    }

    /**
     * @param area a block of squares, such as a castle
     * @return the area of the screen that shows it, in this panel's coordinates
     */
    public Rectangle spotOf(Board.GridArea area) {
        java.util.List<Board.GridPosition> corners = java.util.List.of(new Board.GridPosition(area.row(), area.col()),
                new Board.GridPosition(area.row() + area.rows() - 1, area.col() + area.cols() - 1));
        return spotOf(corners);
    }

    /**
     * @return how the board is looked at
     */
    public ViewMode viewMode() {
        return viewMode;
    }

    /**
     * Running LED lights around the board with a glowing frame, in one steady color during the game; after the game
     * they show every player's color.
     */
    private void paintLedFrame(Graphics2D g2) {
        if (Worlds.current() != Worlds.World.CLASSIC) {
            // A world has its own frame.
            return;
        }
        Board board = game.board();
        double inset = 0.2;
        Rectangle2D strip = new Rectangle2D.Double(-inset, -inset, board.cols() + 2 * inset,
                board.rows() + 2 * inset);
        int core = view.scale() > 40 ? 3 : 2;
        if (game.isOver()) {
            Color[] palette = game.players().stream().map(p -> Theme.neonOf(p.color())).toArray(Color[]::new);
            paintLedStrip(g2, strip, 0.5, core, palette, 0.06);
            return;
        }
        // One steady color for the frame and its lights: the board does not change color from turn to turn (the
        // player card and the glowing pieces show whose turn it is).
        // The board editor can give the frame a color of its own.
        Color steady = board.look().kind(model.BoardLook.Kind.FRAME).map(Color::new).orElse(Theme.neonPurple());
        Shape frame = view.projectShape(new RoundRectangle2D.Double(-0.38, -0.38,
                board.cols() + 0.76, board.rows() + 0.76, 0.6, 0.6), 0);
        Theme.Glow.paintGlowStroke(g2, frame, steady, 2.4f, 0.7);
        paintLedStrip(g2, strip, 0.42, core, new Color[]{steady}, 0.12);
    }

    /**
     * @param board    the board
     * @param edge     how far outside the board the ring runs
     * @param distance how far along the ring, from the top-left corner going right
     * @return the point of the ring at that distance, in board units
     */
    private static double[] around(Board board, double edge, double distance) {
        double w = board.cols() + 2 * edge;
        double h = board.rows() + 2 * edge;
        double d = distance;
        if (d < w) {
            return new double[]{-edge + d, -edge};
        }
        if (d < w + h) {
            return new double[]{board.cols() + edge, -edge + d - w};
        }
        if (d < 2 * w + h) {
            return new double[]{board.cols() + edge - (d - w - h), board.rows() + edge};
        }
        return new double[]{-edge, board.rows() + edge - (d - 2 * w - h)};
    }

    /**
     * LEDs along a rectangle of the board, each placed by the camera (a chasing light runs around).
     */
    private void paintLedStrip(Graphics2D g2, Rectangle2D r, double spacing, int core, Color[] palette, double speed) {
        double w = r.getWidth();
        double h = r.getHeight();
        double perimeter = 2 * (w + h);
        int count = Math.max(8, (int) (perimeter / spacing));
        double t = Theme.Motion.secondsSinceStart() * speed;
        for (int i = 0; i < count; i++) {
            double d = perimeter * i / count;
            double x;
            double y;
            if (d < w) {
                x = r.getX() + d;
                y = r.getY();
            } else if (d < w + h) {
                x = r.getMaxX();
                y = r.getY() + (d - w);
            } else if (d < 2 * w + h) {
                x = r.getMaxX() - (d - w - h);
                y = r.getMaxY();
            } else {
                x = r.getX();
                y = r.getMaxY() - (d - 2 * w - h);
            }
            double phase = ((double) i / count - t) % 1.0;
            if (phase < 0) {
                phase += 1;
            }
            double wave = Math.pow(Math.max(0, Math.cos(phase * 2 * Math.PI * 3)), 6);
            Point2D p = view.project(x, y, 0);
            Theme.Glow.paintLed(g2, p.getX(), p.getY(), core, palette[(i / 6) % palette.length], 0.22 + 0.78 * wave);
        }
    }

    /**
     * Pulsing glow around the castle of the player whose turn it is.
     */
    private void paintCurrentCastle(Graphics2D g2) {
        if (game.isOver()) {
            return;
        }
        Player current = game.currentPlayer();
        Board.GridArea area = game.board().castleArea(current.seat());
        double pad = 0.12;
        Shape outer = view.projectShape(new RoundRectangle2D.Double(area.col() + pad,
                area.row() + pad, area.cols() - 2 * pad, area.rows() - 2 * pad, 0.7, 0.7), 0);
        Theme.Glow.paintGlowStroke(g2, outer, Theme.neonOf(current.color()), 2.4f, 0.4 + 0.6 * Theme.Motion.pulse(0.9));
    }

    /**
     * While a player chooses a panther: shows where the panther under the mouse would go, a glowing line along its path
     * ending in an arrow head and a ring on the square where it would land. Once a panther is chosen it disappears.
     */
    private void paintPathPreview(Graphics2D g2) {
        Piece walker = routePiece();
        List<Point2D> points = walker == null ? List.of() : routePoints(walker);
        if (points.size() < 2) {
            return;
        }
        Color color = Theme.neonOf(walker.owner().color());
        Point2D end = points.get(points.size() - 1);
        Point2D before = points.get(points.size() - 2);
        // The arrow head is the end of the line: its tip is on the landing square and the line stops at its base, so
        // the line never runs through the head.
        double dx = end.getX() - before.getX();
        double dy = end.getY() - before.getY();
        double last = Math.hypot(dx, dy);
        double ux = dx / last;
        double uy = dy / last;
        double headLength = Math.min(0.46, last * 0.8);
        double headHalf = headLength * 0.62;
        double baseX = end.getX() - ux * headLength;
        double baseY = end.getY() - uy * headLength;
        Path2D path = new Path2D.Double();
        path.moveTo(points.get(0).getX(), points.get(0).getY());
        for (int i = 1; i < points.size() - 1; i++) {
            path.lineTo(points.get(i).getX(), points.get(i).getY());
        }
        // A little under the head's base, so no gap shows between the line and the head.
        path.lineTo(baseX + ux * headLength * 0.15, baseY + uy * headLength * 0.15);
        Theme.Glow.paintGlowStroke(g2, view.projectShape(path, 0.03), color, 3.2f, 0.9);
        Path2D head = new Path2D.Double();
        head.moveTo(end.getX(), end.getY());
        head.lineTo(baseX - uy * headHalf, baseY + ux * headHalf);
        head.lineTo(baseX + uy * headHalf, baseY - ux * headHalf);
        head.closePath();
        Shape headShape = view.projectShape(head, 0.03);
        Theme.Glow.paintGlowStroke(g2, headShape, color, 1.6f, 1);
        g2.setColor(color);
        g2.fill(headShape);
        double r = 0.42 + 0.06 * Theme.Motion.pulse(1.6);
        Theme.Glow.paintGlowStroke(g2, view.projectShape(new Ellipse2D.Double(end.getX() - r, end.getY() - r, 2 * r, 2 * r), 0.03),
                color, 2.6f, 1);
    }

    /**
     * A point on or above the board, in board units.
     *
     * @param x board x
     * @param y board y
     * @param z height
     */
    record Point3(double x, double y, double z) {
    }

    // ------------------------------------------------------------------ banner

    /**
     * A message that pops up in the middle of the board (for example "Dana can't move" with the reason), fades in,
     * stays for a while and fades out.
     *
     * @param title          heading
     * @param text           explanation
     * @param color          accent color
     * @param startMillis    {@link System#nanoTime()} when it appeared
     * @param durationMillis how long it stays
     * @param onClose        run when it is clicked away, or {@code null}
     */
    private record Banner(String title, String text, Color color, long startMillis, int durationMillis, Runnable onClose,
                          String icon, Color speaker) {

        private static final double FADE_IN = 180;
        private static final double FADE_OUT = 320;
        /** The room kept between the panel and the edges of the board. */
        private static final double EDGE = 8;

        /** From this brightness on (0 to 1) a color is too pale to be read on the balloon. */
        private static final double PALE = 0.55;

        /**
         * Paints the message as a comic panel: a yellow caption strip ("Meanwhile, on the board…"), the player's
         * panther speaking in a speech balloon with the comic title and the explanation, and the icon with "Click to
         * continue" under it. A short message (only a title) is just the panther and its balloon. It pops in.
         *
         * @return {@code false} once its time is over
         */
        boolean paint(Graphics2D g2, Rectangle2D area) {
            double age = (System.nanoTime() - startMillis) / 1e6;
            if (age >= durationMillis) {
                return false;
            }
            double alpha = Math.max(0, Math.min(1, Math.min(age / FADE_IN, (durationMillis - age) / FADE_OUT)));
            double pop = age < 260 ? 1 - Math.pow(2, -9 * age / 260) * Math.cos(age / 260 * 3.2 * Math.PI) * 0.6 : 1;
            boolean full = text != null && !text.isBlank();
            // The panel is never laid out narrower than its words need: over a small board it is drawn smaller as a
            // whole (see below), so its balloon never becomes a narrow column of single words.
            double width = Math.max(full ? 380 : 300, Math.min(area.getWidth() * 0.86, full ? 600 : 470));
            double pad = 18;
            double speakerSize = full ? 100 : 84;
            String heading = Assets.Texts.directional(title.toUpperCase(Locale.ROOT));
            Font textFont = Theme.Fonts.baseFont(16, false);
            FontMetrics fm = g2.getFontMetrics(textFont);
            boolean rtl = !Assets.Texts.orientation().isLeftToRight();
            double balloonX = pad + speakerSize + 22;
            double balloonW = width - balloonX - pad;
            List<String> lines = full ? wrap(fm, text, balloonW - 30) : List.of();
            Font titleFont = Theme.Fonts.fit(g2, heading, Theme.Fonts.comicFont(full ? 32f : 34f, heading),
                    balloonW - 30, 24);
            FontMetrics tm = g2.getFontMetrics(titleFont);
            // A heading that is still too long goes on two (or more) lines, each in the reading direction.
            List<String> titleLines = wrap(tm, heading, balloonW - 30);
            double titleH = titleLines.size() * tm.getHeight();
            double balloonH = 14 + titleH + (lines.isEmpty() ? 0 : 4 + lines.size() * fm.getHeight()) + 12;
            double strip = full ? 40 : 0;
            double body = Math.max(speakerSize, balloonH);
            double height = strip + pad + body + (full ? 42 : 0) + pad;
            Graphics2D g = (Graphics2D) g2.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) alpha));
            // The board keeps its colors behind a message, also behind one that holds the game.
            // On a small board the whole panel is made smaller until it fits on the board with its shadow, so the
            // parts of the screen around the board never cover it.
            double fit = Math.min(1, Math.min((area.getWidth() - 2 * EDGE) / (width + 7),
                    (area.getHeight() - 2 * EDGE) / (height + 9)));
            fit = Math.max(0.2, fit);
            g.translate(area.getCenterX(), area.getCenterY());
            g.rotate(-0.012);
            g.scale(pop * fit, pop * fit);
            Frame frame = new Frame(-width / 2, -height / 2, width, height, strip, pad, rtl);
            double x = frame.x();
            double y = frame.y();
            paintPanel(g, frame);

            // The speaker: the player's panther, or the icon (e.g. the game bot).
            double sy = y + strip + pad + body / 2;
            double sx = rtl ? x + width - pad - speakerSize / 2 : x + pad + speakerSize / 2;
            if (speaker != null) {
                Theme.Panther.paintAvatar(g, sx, sy, speakerSize, speaker, 0.3);
            } else if (icon != null) {
                Theme.drawIcon(g, icon, sx, sy, speakerSize);
            }

            // The speech balloon with its tail pointing at the speaker.
            double by = y + strip + pad + (body - balloonH) / 2;
            double left = rtl ? x + pad : x + balloonX;
            paintBalloon(g, new RoundRectangle2D.Double(left, by, balloonW, balloonH, 30, 30), sy, rtl);
            // The heading is in the color of the player; a pale color, as of the White panther, would not show on
            // the pale balloon, so it is drawn in the dark ink.
            Color headingColor = Theme.mix(color, Theme.Brand.INK, 0.85);
            g.setColor(Theme.luminance(headingColor) > PALE ? Theme.Brand.INK : headingColor);
            double baseline = paintLines(g, titleLines, titleFont, tm, left + balloonW / 2, by + 12 + tm.getAscent(),
                    false);
            g.setColor(Theme.Brand.INK);
            paintLines(g, lines, textFont, fm, left + balloonW / 2, baseline + tm.getDescent() + 4 + fm.getAscent(),
                    true);
            if (full) {
                paintBottomRow(g, frame, y + strip + pad + body + 8);
            }
            g.dispose();
            return true;
        }

        /**
         * Where the comic panel of the message is and how it is divided.
         *
         * @param x      the left edge of the panel
         * @param y      the top edge of the panel
         * @param width  the width of the panel
         * @param height the height of the panel
         * @param strip  the height of the yellow caption strip along the top, 0 for a short message
         * @param pad    the room between the frame and the parts
         * @param rtl    {@code true} in Hebrew and Arabic
         */
        private record Frame(double x, double y, double width, double height, double strip, double pad, boolean rtl) {
        }

        /**
         * Paints the comic panel: its hard shadow, the background with halftone dots for the comic print look, the
         * yellow caption strip with its caption (only a full message has one) and the ink frame.
         */
        private void paintPanel(Graphics2D g, Frame f) {
            double x = f.x();
            double y = f.y();
            double width = f.width();
            double height = f.height();
            double strip = f.strip();
            boolean full = strip > 0;
            Color ink = Theme.Brand.INK;
            RoundRectangle2D box = new RoundRectangle2D.Double(x, y, width, height, 14, 14);
            g.setColor(ink);
            g.fill(AffineTransform.getTranslateInstance(7, 9).createTransformedShape(box));
            g.setColor(Theme.mode() == Theme.Mode.LIGHT ? Theme.mix(color, Color.WHITE, 0.12) : Theme.surface());
            g.fill(box);
            Shape clip = g.getClip();
            g.clip(box);
            // Halftone dots on the panel background, for the comic print look.
            g.setColor(Theme.alpha(color, 0.18));
            for (double dy = y + strip + 4; dy < y + height; dy += 12) {
                for (double dx = x + 4; dx < x + width; dx += 12) {
                    g.fill(new Ellipse2D.Double(dx, dy, 3, 3));
                }
            }
            if (full) {
                g.setColor(Theme.Brand.GOLD);
                g.fill(new Rectangle2D.Double(x, y, width, strip));
            }
            g.setClip(clip);
            g.setColor(ink);
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (full) {
                g.draw(new Line2D.Double(x, y + strip, x + width, y + strip));
                String caption = Assets.Texts.directional(Assets.Texts.get("banner.caption").toUpperCase(Locale.ROOT));
                g.setFont(Theme.Fonts.comicFont(22f, caption));
                FontMetrics cm = g.getFontMetrics();
                double captionX = f.rtl() ? x + width - f.pad() - cm.stringWidth(caption) : x + f.pad();
                g.drawString(caption, (float) captionX, (float) (y + (strip + cm.getAscent() - cm.getDescent()) / 2));
            }
            g.draw(box);
        }

        /**
         * Paints the speech balloon with its tail pointing at the speaker.
         *
         * @param g       where to paint
         * @param balloon the body of the balloon
         * @param sy      the height of the speaker's middle
         * @param rtl     {@code true} in Hebrew and Arabic, where the speaker is on the other side
         */
        private static void paintBalloon(Graphics2D g, RoundRectangle2D balloon, double sy, boolean rtl) {
            double left = balloon.getX();
            double balloonW = balloon.getWidth();
            double edge = rtl ? left + balloonW - 2 : left + 2;
            double tip = rtl ? left + balloonW + 18 : left - 18;
            Path2D tail = new Path2D.Double();
            tail.moveTo(edge, sy - 12);
            tail.lineTo(tip, sy + 4);
            tail.lineTo(edge, sy + 10);
            tail.closePath();
            Area shape = new Area(balloon);
            shape.add(new Area(tail));
            g.setColor(Theme.mode() == Theme.Mode.LIGHT ? Color.WHITE : new Color(0xFFFBF0));
            g.fill(shape);
            g.setColor(Theme.Brand.INK);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }

        /**
         * Paints lines of text one under the other, each in the middle, in the color that is set.
         *
         * @param g         where to paint
         * @param lines     the lines
         * @param font      their font
         * @param metrics   the measures of the font
         * @param cx        the middle of the lines
         * @param baseline  the baseline of the first line
         * @param stepAfter {@code true} to move down one line after the last line too
         * @return the baseline after the lines
         */
        private static double paintLines(Graphics2D g, List<String> lines, Font font, FontMetrics metrics, double cx,
                                         double baseline, boolean stepAfter) {
            g.setFont(font);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                g.drawString(line, (float) (cx - metrics.stringWidth(line) / 2.0), (float) baseline);
                if (stepAfter || i < lines.size() - 1) {
                    baseline += metrics.getHeight();
                }
            }
            return baseline;
        }

        /**
         * Paints the row under the balloon of a full message: the icon when the speaker is a panther, and "Click to
         * continue" when the message waits for a click.
         */
        private void paintBottomRow(Graphics2D g, Frame f, double rowY) {
            double x = f.x();
            double width = f.width();
            double pad = f.pad();
            boolean rtl = f.rtl();
            if (icon != null && speaker != null) {
                Theme.drawIcon(g, icon, rtl ? x + width - pad - 20 : x + pad + 20, rowY + 17, 40);
            }
            if (onClose != null) {
                String click = Assets.Texts.get("banner.clickShort");
                g.setFont(Theme.Fonts.baseFont(15, true));
                FontMetrics km = g.getFontMetrics();
                g.setColor(Theme.text());
                g.drawString(click, (float) (rtl ? x + pad : x + width - pad - km.stringWidth(click)),
                        (float) (rowY + 17 + km.getAscent() / 2.0 - 2));
            }
        }

        /**
         * Breaks the text into lines that fit the width; line breaks in the text are kept.
         */
        private static List<String> wrap(FontMetrics fm, String text, double width) {
            List<String> lines = new ArrayList<>();
            if (text == null || text.isBlank()) {
                return lines;
            }
            for (String paragraph : text.split("\n")) {
                StringBuilder line = new StringBuilder();
                for (String word : paragraph.split(" ")) {
                    String candidate = line.isEmpty() ? word : line + " " + word;
                    if (fm.stringWidth(candidate) > width && !line.isEmpty()) {
                        lines.add(Assets.Texts.directional(line.toString()));
                        line = new StringBuilder(word);
                    } else {
                        line = new StringBuilder(candidate);
                    }
                }
                lines.add(Assets.Texts.directional(line.toString()));
            }
            return lines;
        }
    }

    // ------------------------------------------------------------------ effects

    /**
     * Short visual effects: light rings on the board (captures, pieces leaving the castle, pieces reaching home),
     * comic bursts with flying particles. Purely visual.
     */
    private static final class Effects {

        private static final double RING_MILLIS = 650;
        private static final double BURST_MILLIS = 1500;
        private static final double GRAVITY = 900;

        /** A light ring on the board. */
        private record Ring(Point2D at, Color color, long start, boolean big) {
        }

        /** A comic burst; {@code at} is a board point, or {@code null} for the middle of the panel. */
        private static final class Burst {
            final String text;
            final String caption;
            final Color color;
            final Point2D at;
            final long start = System.nanoTime();
            boolean spawned;
            /** The world whose own capture this burst shows, or {@code null} for the burst of always. */
            Worlds.World world;
            /** {@code true} for a capture, which shows what belongs to a capture alone in its world. */
            boolean capture;

            /**
             * @param text    the big comic word
             * @param caption the small text under it, or {@code null}
             * @param color   fill color
             * @param at      where on the board it pops up
             */
            Burst(String text, String caption, Color color, Point2D at) {
                this.text = text;
                this.caption = caption;
                this.color = color;
                this.at = at;
            }
        }

        /** One flying particle, in screen pixels. */
        private static final class Particle {
            double x;
            double y;
            double vx;
            double vy;
            double life;
            final double size;
            final Color color;

            /**
             * @param x     start x
             * @param y     start y
             * @param vx    speed to the right
             * @param vy    speed downward
             * @param size  diameter
             * @param color color
             */
            Particle(double x, double y, double vx, double vy, double size, Color color) {
                this.x = x;
                this.y = y;
                this.vx = vx;
                this.vy = vy;
                this.size = size;
                this.color = color;
                this.life = 1;
            }
        }

        private final List<Ring> rings = new ArrayList<>();
        private final List<Burst> bursts = new ArrayList<>();
        private final List<Particle> particles = new ArrayList<>();
        private final Random random = new Random();

        /**
         * @param at    board point
         * @param color ring color
         * @param big   larger ring (capture or finish)
         */
        void addRing(Point2D at, Color color, boolean big) {
            rings.add(new Ring(at, color, System.nanoTime(), big));
        }

        /**
         * @param text    big word
         * @param caption line under it, or {@code null}
         * @param color   accent color
         * @param at      board point, or {@code null} for the middle
         */
        void addBurst(String text, String caption, Color color, Point2D at) {
            // In a world every burst of the game takes the burst, the colors and the flying bits of that world.
            Worlds.World world = Worlds.current();
            addBurst(text, caption, color, at, WorldScenes.hasCapture(world) ? world : null);
        }

        /**
         * Marks the burst on screen as a capture, which shows what belongs to a capture alone in its world.
         */
        void markCapture() {
            bursts.forEach(burst -> burst.capture = true);
        }

        /**
         * @param text    big word
         * @param caption line under it, or {@code null}
         * @param color   accent color
         * @param at      board point, or {@code null} for the middle
         * @param world   the world whose look the burst takes, or {@code null} for the burst of always
         */
        void addBurst(String text, String caption, Color color, Point2D at, Worlds.World world) {
            bursts.clear();
            Burst burst = new Burst(text, caption, color, at);
            burst.world = world;
            bursts.add(burst);
        }

        /**
         * Removes everything.
         */
        void clear() {
            rings.clear();
            clearBursts();
        }

        /**
         * Removes bursts and particles.
         */
        void clearBursts() {
            bursts.clear();
            particles.clear();
        }

        /**
         * Paints the light rings on the board and drops finished ones.
         */
        void paintRings(Graphics2D g2, Camera view) {
            long now = System.nanoTime();
            Iterator<Ring> it = rings.iterator();
            while (it.hasNext()) {
                Ring ring = it.next();
                double p = (now - ring.start()) / 1e6 / RING_MILLIS;
                if (p >= 1) {
                    it.remove();
                    continue;
                }
                double radius = 0.3 + (ring.big() ? 1.4 : 0.8) * Theme.Motion.ease(p);
                double x = ring.at().getX();
                double y = ring.at().getY();
                Shape circle = view.projectShape(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2), 0);
                Theme.Glow.paintGlowStroke(g2, circle, ring.color(), 2f, 1 - p);
                int sparks = ring.big() ? 12 : 8;
                for (int i = 0; i < sparks; i++) {
                    double angle = i * 2 * Math.PI / sparks + p;
                    double sx = x + Math.cos(angle) * radius * 1.1;
                    double sy = y + Math.sin(angle) * radius * 1.1;
                    Point2D s = view.project(sx, sy, p * 0.8);
                    Theme.Glow.paintLed(g2, s.getX(), s.getY(), 2, ring.color(), 1 - p);
                }
            }
        }

        /**
         * Paints the comic bursts and particles (in screen space, above the board).
         */
        void paintBursts(Graphics2D g2, Camera view, int width, int height, double dt) {
            long now = System.nanoTime();
            Iterator<Burst> it = bursts.iterator();
            while (it.hasNext()) {
                Burst burst = it.next();
                double age = (now - burst.start) / 1e6;
                if (age >= BURST_MILLIS) {
                    it.remove();
                    continue;
                }
                Point2D c = burst.at == null
                        ? new Point2D.Double(width / 2.0, height / 2.0)
                        : view.project(burst.at.getX(), burst.at.getY(), 1.4);
                double radius = Math.max(70, Math.min(width, height) * 0.15);
                if (burst.world != null && burst.at != null) {
                    // The burst of a world pops up over its square, in the measure of the board there.
                    double unit = view.scaleAt(burst.at.getX(), burst.at.getY());
                    Point2D square = view.project(burst.at.getX(), burst.at.getY(), 0);
                    double wx = Math.max(unit * 2.7, Math.min(width - unit * 2.7, square.getX()));
                    double wy = Math.max(unit * 1.7, Math.min(height - unit * 2.4, square.getY() - 1.9 * unit));
                    paintBurst(g2, burst, wx, wy, unit, age);
                    continue;
                }
                if (burst.world != null) {
                    // A burst of a world for the whole board stands in its middle, as large as the usual one.
                    paintBurst(g2, burst, width / 2.0, height / 2.0, radius / 2.1, age);
                    continue;
                }
                // Keep the whole star inside the panel.
                double cx = Math.max(radius * 1.2, Math.min(width - radius * 1.2, c.getX()));
                double cy = Math.max(radius * 1.1, Math.min(height - radius * 1.1, c.getY()));
                if (!burst.spawned) {
                    burst.spawned = true;
                    spawn(cx, cy, burst.color, radius);
                }
                paintBurst(g2, burst, cx, cy, radius, age);
            }
            Iterator<Particle> pi = particles.iterator();
            while (pi.hasNext()) {
                Particle p = pi.next();
                p.vy += GRAVITY * dt;
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.life -= dt / 1.1;
                if (p.life <= 0) {
                    pi.remove();
                    continue;
                }
                g2.setColor(Theme.alpha(p.color, Math.min(1, p.life * 1.5)));
                double s = p.size * (0.5 + 0.5 * p.life);
                g2.fill(new Rectangle2D.Double(p.x - s / 2, p.y - s / 2, s, s * 0.6));
            }
        }

        /**
         * Throws confetti in the burst's color, gold and white.
         */
        private void spawn(double cx, double cy, Color color, double radius) {
            Color[] colors = {color, Theme.pantherGold(), Color.WHITE, Theme.neonCyan(), Theme.neonPurple()};
            for (int i = 0; i < 34; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double speed = 220 + random.nextDouble() * 420;
                particles.add(new Particle(cx + Math.cos(angle) * radius * 0.3, cy + Math.sin(angle) * radius * 0.3,
                        Math.cos(angle) * speed, Math.sin(angle) * speed - 260, 5 + random.nextDouble() * 7,
                        colors[i % colors.length]));
            }
        }

        /**
         * A spiky comic star in the player's color and gold, with outlined comic letters and a caption tag.
         */
        private static void paintBurst(Graphics2D g2, Burst burst, double cx, double cy, double radius, double age) {
            double pop = age < 260 ? elastic(age / 260) : 1;
            double alpha = age > BURST_MILLIS - 300 ? (BURST_MILLIS - age) / 300 : 1;
            Graphics2D g = (Graphics2D) g2.create();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, alpha)));
            g.translate(cx, cy);
            g.rotate(-0.06);
            g.scale(pop, pop);
            if (burst.world != null) {
                // The capture of the world, with the line of who ate whom on a tag under it; here the radius is the
                // measure of one square.
                WorldScenes.paintBurst(g, burst.world, burst.text, radius, age, burst.capture);
                paintCaption(g, burst.caption, radius * 1.25, radius * 0.75);
                g.dispose();
                return;
            }
            Random shape = new Random(burst.text.hashCode());
            // Speed lines behind the star.
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Theme.alpha(Color.BLACK, 0.55));
            for (int i = 0; i < 14; i++) {
                double a = i * Math.PI * 2 / 14 + 0.1;
                double r1 = radius * (1.08 + 0.1 * shape.nextDouble());
                double r2 = radius * (1.35 + 0.25 * shape.nextDouble());
                g.draw(new Line2D.Double(Math.cos(a) * r1, Math.sin(a) * r1, Math.cos(a) * r2, Math.sin(a) * r2));
            }
            Path2D outer = star(radius * 1.08, radius * 0.78, 18, shape);
            Path2D inner = star(radius, radius * 0.72, 18, new Random(burst.text.hashCode() + 1));
            g.setColor(Theme.alpha(Color.BLACK, 0.4));
            g.fill(AffineTransform.getTranslateInstance(6, 8).createTransformedShape(outer));
            g.setColor(Theme.mix(burst.color, Color.WHITE, 0.85));
            g.fill(outer);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(0, -radius * 0.2), (float) radius,
                    new float[]{0f, 0.6f, 1f}, new Color[]{new Color(0xFFF6B0), Theme.Brand.GOLD,
                    new Color(0xFF9F1C)}));
            g.fill(inner);
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(inner);
            // Halftone dots for the comic look.
            g.setColor(Theme.alpha(new Color(0xFF7A00), 0.25));
            Shape clip = g.getClip();
            g.clip(inner);
            double dot = Math.max(5, radius * 0.07);
            for (double y = -radius; y < radius; y += dot * 1.6) {
                for (double x = -radius; x < radius; x += dot * 1.6) {
                    if (x + y > radius * 0.2) {
                        g.fill(new Ellipse2D.Double(x, y, dot * 0.55, dot * 0.55));
                    }
                }
            }
            g.setClip(clip);
            paintComicText(g, burst.text, radius * 0.44, 0, radius * 0.14, Color.WHITE, radius * 1.6);
            paintCaption(g, burst.caption, radius, radius * 0.62);
            g.dispose();
        }

        /**
         * The small line under a burst on a cream tag; a long line goes on two lines.
         *
         * @param radius the measure of the burst the tag stands under
         * @param top    where the tag starts under the middle of the burst
         */
        private static void paintCaption(Graphics2D g, String caption, double radius, double top) {
            if (caption != null && !caption.isBlank()) {
                String upper = caption.toUpperCase(Locale.ROOT);
                Font font = Theme.Fonts.comicFont((float) Math.max(14, radius * 0.17), upper);
                FontMetrics fm = g.getFontMetrics(font);
                // A long caption goes on two lines instead of running off the tag; each line reads in its direction.
                List<String> captionLines = Banner.wrap(fm, upper, radius * 2.2);
                double w = 0;
                for (String line : captionLines) {
                    w = Math.max(w, fm.stringWidth(line));
                }
                w += 22;
                double h = captionLines.size() * fm.getHeight() + 6;
                double y = top;
                g.rotate(0.05);
                RoundRectangle2D tag = new RoundRectangle2D.Double(-w / 2, y, w, h, 6, 6);
                g.setColor(Theme.alpha(Color.BLACK, 0.4));
                g.fill(AffineTransform.getTranslateInstance(3, 4).createTransformedShape(tag));
                g.setColor(new Color(0xFFFBEA));
                g.fill(tag);
                g.setColor(Color.BLACK);
                g.setStroke(new BasicStroke(2.5f));
                g.draw(tag);
                g.setFont(font);
                double baseline = y + 3 + fm.getAscent();
                for (String line : captionLines) {
                    g.drawString(line, (float) (-fm.stringWidth(line) / 2.0), (float) baseline);
                    baseline += fm.getHeight();
                }
            }
        }


        /**
         * Big letters with a thick black outline and a drop shadow; shrinks to fit {@code maxWidth}.
         */
        private static void paintComicText(Graphics2D g, String text, double size, double x, double y, Color fill,
                                           double maxWidth) {
            String shown = Assets.Texts.directional(text.toUpperCase(Locale.ROOT));
            Font font = Theme.Fonts.comicFont((float) size, shown);
            TextLayout layout = new TextLayout(shown, font, g.getFontRenderContext());
            double w = layout.getBounds().getWidth();
            double scale = w > maxWidth ? maxWidth / w : 1;
            Shape outline = layout.getOutline(null);
            Rectangle2D b = outline.getBounds2D();
            AffineTransform t = AffineTransform.getTranslateInstance(x, y);
            t.scale(scale, scale);
            t.translate(-b.getCenterX(), -b.getCenterY());
            Shape letters = t.createTransformedShape(outline);
            g.setColor(Theme.alpha(Color.BLACK, 0.5));
            g.fill(AffineTransform.getTranslateInstance(4, 5).createTransformedShape(letters));
            g.setColor(Color.BLACK);
            g.setStroke(new BasicStroke((float) Math.max(4, size * 0.16), BasicStroke.CAP_ROUND,
                    BasicStroke.JOIN_ROUND));
            g.draw(letters);
            g.setPaint(new GradientPaint(0, (float) (y - size * 0.4), fill, 0, (float) (y + size * 0.4),
                    new Color(0xFFE27A)));
            g.fill(letters);
        }

        /**
         * A star outline with slightly random spikes.
         */
        private static Path2D star(double outer, double inner, int spikes, Random random) {
            Path2D p = new Path2D.Double();
            for (int i = 0; i < spikes * 2; i++) {
                double r = i % 2 == 0 ? outer * (0.86 + 0.14 * random.nextDouble()) : inner;
                double a = i * Math.PI / spikes - Math.PI / 2;
                double x = Math.cos(a) * r * 1.25;
                double y = Math.sin(a) * r * 0.9;
                if (i == 0) {
                    p.moveTo(x, y);
                } else {
                    p.lineTo(x, y);
                }
            }
            p.closePath();
            return p;
        }

        /**
         * @param t 0–1
         * @return a pop that overshoots and settles at 1
         */
        private static double elastic(double t) {
            return 1 - Math.pow(2, -9 * t) * Math.cos(t * 3.5 * Math.PI);
        }
    }

    // ------------------------------------------------------------------ pieces

    /**
     * Places and paints every piece (in castles, on squares and while hopping) as standing figures sorted from far to
     * near, highlights the pieces the model says may move (FR-31) and remembers where each piece was drawn so clicks
     * can be mapped back to pieces (min. 24 px, NFR-06).
     */
    private static final class Pieces {

        static final int MIN_HIT_SIZE = 24;

        private static final double FLY_MILLIS = 800;
        /** How long a square the piece passed keeps glowing (it fades slowly over this time). */
        private static final double GLOW_MILLIS = 2600;

        private final Map<Piece, Ellipse2D> hitAreas = new LinkedHashMap<>();
        /** Gives the panther of the Panther Shop a player has in use, by its short name, or {@code null}. */
        private java.util.function.Function<Player, String> finish = player -> null;

        /** @return the picture of the statue in the finish of a player, or {@code null} for the player's color. */
        private BufferedImage finishOf(Player owner) {
            String id = finish.apply(owner);
            return id == null ? null : Assets.Images.get("images/shop/" + id + ".png");
        }

        private Set<Piece> selectable = Set.of();
        /** Eaten panthers flying back to their castle: where they started and when. */
        private final Map<Piece, Object[]> flights = new HashMap<>();
        /** The move whose squares are being lit, and how many of its squares are lit already. */
        private Move litMove;
        private int litCount;
        /** Squares the moving piece passed (column, row, time in ms): they light up and fade slowly. */
        private final List<double[]> litSquares = new ArrayList<>();
        private Color trailColor = Color.WHITE;
        /** When each piece last landed, for its bounce. */
        private final Map<Piece, Long> landings = new HashMap<>();

        /**
         * @param piece the piece that just landed (it bounces)
         */
        void pieceLanded(Piece piece) {
            landings.put(piece, System.nanoTime());
        }

        /**
         * Starts the flight of an eaten piece from where it was eaten back to its castle.
         *
         * @param piece the eaten piece (already back in its castle in the model)
         * @param from  where it was eaten, in board units
         */
        void flyBackToCastle(Piece piece, Point2D from) {
            flights.put(piece, new Object[]{from, System.nanoTime()});
        }

        /** How high a statue stands in the 3D view, in squares, for a figure of size 1 (F1). */
        private static final double RAISED_STATUE = 1.55;

        /** One figure to draw this frame. */
        private record Figure(Piece piece, double x, double y, double z, double size, boolean active, double grow,
                              boolean moving, double dirX, double dirY) {

            /**
             * A figure that is not walking.
             *
             * @param piece  the piece
             * @param x      board x
             * @param y      board y
             * @param z      height above the board
             * @param size   figure size
             * @param active {@code true} if the piece belongs to the current player
             * @param grow   extra size of a highlighted piece
             */
            Figure(Piece piece, double x, double y, double z, double size, boolean active, double grow) {
                this(piece, x, y, z, size, active, grow, false, 0, 0);
            }
        }

        /**
         * @param pieces pieces to highlight and accept clicks for
         */
        void setSelectable(Set<Piece> pieces) {
            this.selectable = Set.copyOf(pieces);
        }

        /**
         * Forgets selection and hit areas, e.g. when a new match starts.
         */
        void clear() {
            selectable = Set.of();
            hitAreas.clear();
            flights.clear();
            litMove = null;
        }

        /**
         * @param game  the match
         * @param piece a piece
         * @return the direction (board units) this piece walks next; from the castle, toward its start square
         */
        static Point2D walkDirection(Game.State game, Piece piece) {
            List<Square> path = piece.path();
            Point2D from;
            Point2D to;
            if (piece.isInCastle()) {
                Board.GridArea castle = game.board().castleArea(piece.owner().seat());
                from = new Point2D.Double(castle.col() + castle.cols() / 2.0, castle.row() + castle.rows() / 2.0);
                to = centerOf(path.get(0));
            } else {
                int i = Math.max(0, Math.min(piece.progress(), path.size() - 2));
                from = centerOf(path.get(i));
                to = centerOf(path.get(i + 1));
            }
            double dx = to.getX() - from.getX();
            double dy = to.getY() - from.getY();
            return dx == 0 && dy == 0 ? new Point2D.Double(0, -1) : new Point2D.Double(dx, dy);
        }

        /**
         * @param square a square
         * @return its center in board units
         */
        static Point2D centerOf(Square square) {
            return new Point2D.Double(square.position().col() + 0.5, square.position().row() + 0.5);
        }

        /**
         * @param game  the match
         * @param piece a piece
         * @return where the piece stands when nothing moves (its castle slot or its square's center)
         */
        static Point3 restingPlace(Game.State game, Piece piece) {
            Square square = piece.currentSquare();
            if (square == null) {
                Point2D slot = BoardArt.castleSlot(game.board().castleArea(piece.owner().seat()), piece.number() - 1);
                return new Point3(slot.getX(), slot.getY(), 0);
            }
            Point2D c = centerOf(square);
            return new Point3(c.getX(), c.getY(), 0);
        }

        /**
         * @param point          a mouse position
         * @param onlySelectable {@code true} to ignore pieces that may not move now
         * @return the piece under that point whose middle is closest to it (so two panthers sharing a square can each be
         *         picked by clicking on it), or {@code null}
         */
        Piece pieceAt(Point point, boolean onlySelectable) {
            Piece found = null;
            double best = Double.MAX_VALUE;
            for (Map.Entry<Piece, Ellipse2D> entry : hitAreas.entrySet()) {
                Ellipse2D area = entry.getValue();
                if ((!onlySelectable || selectable.contains(entry.getKey())) && area.contains(point)) {
                    double distance = point.distance(area.getCenterX(), area.getCenterY());
                    if (distance < best) {
                        best = distance;
                        found = entry.getKey();
                    }
                }
            }
            return found;
        }

        /**
         * Paints all pieces.
         */
        void paint(Graphics2D g2, Game.State game, Camera view, MoveAnimation animation) {
            paint(g2, game, view, animation, null);
        }

        /**
         * Like {@link #paint(Graphics2D, Game.State, Camera, MoveAnimation)}, with the home in the middle of the board
         * painted among the panthers: after the ones behind it and before the ones in front of it.
         *
         * @param home paints the home, or {@code null} for a view without it
         */
        void paint(Graphics2D g2, Game.State game, Camera view, MoveAnimation animation, List<Scenery.Item> scenery) {
            hitAreas.clear();
            boolean highlight = !animation.isRunning();
            Piece moving = animation.movingPiece();
            List<Figure> figures = new ArrayList<>();
            Map<Square, List<Piece>> bySquare = new LinkedHashMap<>();
            addWaitingFigures(figures, bySquare, game, animation);
            addFiguresOnSquares(figures, bySquare, highlight);
            if (moving != null) {
                addMovingFigure(figures, g2, game, view, animation);
            }
            paintTrail(g2, view);
            // Floor marks first (shadows of hopping pieces, selection), then figures far to near.
            for (Figure f : figures) {
                paintFloorMark(g2, view, f);
            }
            figures.sort(Comparator.comparingDouble((Figure f) -> view.depth(f.x(), f.y()))
                    .thenComparingDouble(Figure::z));
            // The home and the castle walls stand in their turn between the figures, far things first.
            List<Scenery.Item> things = new ArrayList<>(scenery);
            things.sort(Comparator.comparingDouble((Scenery.Item t) -> view.depth(t.x(), t.y())));
            int next = 0;
            for (Figure f : figures) {
                double depth = view.depth(f.x(), f.y());
                while (next < things.size() && view.depth(things.get(next).x(), things.get(next).y()) < depth) {
                    things.get(next++).paint().run();
                }
                paintFigure(g2, view, f, game);
            }
            while (next < things.size()) {
                things.get(next++).paint().run();
            }
        }

        /**
         * Goes over every piece that is not moving now: a piece in its castle, or flying back to it after it was
         * eaten, becomes a figure at once; a piece on a square is noted under that square.
         *
         * @param figures   the figures to paint; the pieces in the castles are added
         * @param bySquare  for each square the pieces that stand on it; filled here
         * @param game      the game
         * @param animation the move that is being shown
         */
        private void addWaitingFigures(List<Figure> figures, Map<Square, List<Piece>> bySquare, Game.State game,
                                       MoveAnimation animation) {
            boolean highlight = !animation.isRunning();
            Piece moving = animation.movingPiece();
            for (Player player : game.players()) {
                for (Piece piece : player.pieces()) {
                    if (piece == moving) {
                        continue;
                    }
                    Object[] flight = flights.get(piece);
                    if (flight != null) {
                        double t = (System.nanoTime() - (long) flight[1]) / 1e6 / FLY_MILLIS;
                        if (t < 1 && piece.isInCastle()) {
                            Point2D from = (Point2D) flight[0];
                            Point3 to = restingPlace(game, piece);
                            double e = Theme.Motion.ease(t);
                            figures.add(new Figure(piece, from.getX() + (to.x() - from.getX()) * e,
                                    from.getY() + (to.y() - from.getY()) * e, Math.sin(Math.PI * t) * 3.2, 0.9,
                                    false, 1 + 0.3 * Math.sin(Math.PI * t)));
                            continue;
                        }
                        flights.remove(piece);
                    }
                    Square square = animation.isPendingCapture(piece)
                            ? animation.landingSquare() : piece.currentSquare();
                    if (square == null) {
                        Point3 slot = restingPlace(game, piece);
                        figures.add(new Figure(piece, slot.x(), slot.y(), 0, 0.98,
                                highlight && selectable.contains(piece), 1));
                    } else {
                        bySquare.computeIfAbsent(square, k -> new ArrayList<>()).add(piece);
                    }
                }
            }
        }

        /**
         * Adds the pieces that stand on squares: one piece fills its square, several share it side by side, smaller.
         *
         * @param figures   the figures to paint
         * @param bySquare  for each square the pieces that stand on it
         * @param highlight {@code true} if the pieces that may move are marked now
         */
        private void addFiguresOnSquares(List<Figure> figures, Map<Square, List<Piece>> bySquare, boolean highlight) {
            for (Map.Entry<Square, List<Piece>> entry : bySquare.entrySet()) {
                List<Piece> stack = entry.getValue();
                Board.GridPosition pos = entry.getKey().position();
                stack.sort((a, b) -> Boolean.compare(selectable.contains(a), selectable.contains(b)));
                int n = stack.size();
                int k = n == 1 ? 1 : n <= 4 ? 2 : 3;
                double d = k == 1 ? 0.9 : n == 2 ? 0.64 : k == 2 ? 0.56 : 0.4;
                for (int i = 0; i < n; i++) {
                    double x = pos.col() + ((i % k) + 0.5) / k;
                    double y = pos.row() + ((i / k % k) + 0.5) / k;
                    if (n == 2) {
                        // Two panthers side by side, a little apart, so each one is easy to click.
                        x = pos.col() + 0.5 + (i == 0 ? -0.28 : 0.28);
                        y = pos.row() + 0.55;
                    }
                    figures.add(new Figure(stack.get(i), x, y, 0, d, highlight && selectable.contains(stack.get(i)),
                            1));
                }
            }
        }

        /**
         * Adds the piece that is moving now, lights up the squares it has reached and, when it leaves its castle or
         * reaches the end, paints the puff in which it vanishes and appears.
         *
         * @param figures   the figures to paint
         * @param g2        where to paint
         * @param game      the game
         * @param view      the camera on the board
         * @param animation the move that is being shown
         */
        private void addMovingFigure(List<Figure> figures, Graphics2D g2, Game.State game, Camera view,
                                     MoveAnimation animation) {
            Piece moving = animation.movingPiece();
            Point3 pose = animation.currentPosition(game.board());
            double nowMs = System.nanoTime() / 1e6;
            trailColor = Theme.neonOf(moving.owner().color());
            Point2D next = animation.nextSquareCenter(game.board());
            // Every square of the path lights up as the panther reaches it, even when a long move passes several
            // squares in one frame; castle squares never light up.
            if (animation.move() != litMove) {
                litMove = animation.move();
                litCount = 0;
            }
            List<Square> path = animation.squares();
            int reached = animation.isRelease() ? 0 : animation.squaresReached();
            for (; litCount < reached; litCount++) {
                Board.GridPosition square = path.get(litCount).position();
                litSquares.add(new double[]{square.col(), square.row(), nowMs});
            }
            if (animation.isTeleport()) {
                // Leaving the castle or reaching the end: the panther vanishes in a puff of its color and appears
                // where it lands.
                double grow = animation.teleportScale();
                Point2D c = view.project(pose.x(), pose.y(), 0);
                Theme.Glow.paintHalo(g2, c.getX(), c.getY(), view.scale() * (1.1 - 0.5 * grow), trailColor,
                        0.9 * (1 - grow * 0.6));
                if (grow > 0.01) {
                    figures.add(new Figure(moving, pose.x(), pose.y(), 0, 0.9, false, grow, true,
                            next.getX() - pose.x(), next.getY() - pose.y() + 0.001));
                }
            } else {
                Point2D from = animation.trailSquare(game.board());
                figures.add(new Figure(moving, pose.x(), pose.y(), pose.z(), 0.9, false,
                        1 + 0.18 * pose.z() / 0.9, true, next.getX() - from.getX(), next.getY() - from.getY()));
            }
        }

        /**
         * The light the moving piece leaves behind: the path squares it stepped on glow and fade slowly.
         */
        private void paintTrail(Graphics2D g2, Camera view) {
            double now = System.nanoTime() / 1e6;
            // Every square the piece passed glows in its color and fades slowly, like in the prototype; the newest
            // one also sends up a soft beam of light.
            litSquares.removeIf(p -> now - p[2] > GLOW_MILLIS);
            for (int i = 0; i < litSquares.size(); i++) {
                double[] sq = litSquares.get(i);
                double life = 1 - (now - sq[2]) / GLOW_MILLIS;
                life = life * life * (3 - 2 * life);
                double pad = 0.05;
                Shape tile = view.projectShape(new RoundRectangle2D.Double(sq[0] + pad, sq[1] + pad, 1 - 2 * pad, 1 - 2 * pad,
                        0.25, 0.25), 0.02);
                g2.setColor(Theme.alpha(trailColor, 0.42 * life));
                g2.fill(tile);
                Theme.Glow.paintGlowStroke(g2, tile, Theme.mix(trailColor, Color.WHITE, 0.5), 1.6f, 0.85 * life);
                if (i == litSquares.size() - 1) {
                    Point2D foot = view.project(sq[0] + 0.5, sq[1] + 0.5, 0);
                    Point2D top = view.project(sq[0] + 0.5, sq[1] + 0.5, 0.9);
                    double bw = Math.max(6, view.scale() * 0.34);
                    g2.setPaint(new GradientPaint((float) foot.getX(), (float) foot.getY(),
                            Theme.alpha(trailColor, 0.45 * life), (float) top.getX(), (float) top.getY(),
                            Theme.alpha(trailColor, 0)));
                    g2.fill(new Rectangle2D.Double(foot.getX() - bw / 2, Math.min(top.getY(), foot.getY()), bw,
                            Math.abs(foot.getY() - top.getY())));
                }
            }
        }

        /**
         * The light under a piece: a pulsing ring when it can be clicked, a shadow under a hopping piece.
         */
        private void paintFloorMark(Graphics2D g2, Camera view, Figure f) {
            Color color = Theme.neonOf(f.piece().owner().color());
            if (f.z() > 0.01) {
                double r = f.size() * 0.4;
                g2.setColor(Theme.alpha(Color.BLACK, 0.3));
                g2.fill(view.projectShape(new Ellipse2D.Double(f.x() - r, f.y() - r, r * 2, r * 2), 0));
                return;
            }
            if (f.active()) {
                double r = f.size() * 0.55 + 0.05 * Theme.Motion.pulse(1.4);
                Point2D c = view.project(f.x(), f.y(), 0);
                Theme.Glow.paintHalo(g2, c.getX(), c.getY(), r * view.scale() * 1.2, color, 0.9);
                Theme.Glow.paintGlowStroke(g2, view.projectShape(new Ellipse2D.Double(f.x() - r, f.y() - r, r * 2, r * 2), 0),
                        Theme.text(), 2f, 0.9);
            }
        }

        /**
         * Draws one standing figure and remembers its click area.
         */
        private void paintFigure(Graphics2D g2, Camera view, Figure f, Game.State game) {
            Piece piece = f.piece();
            Player owner = piece.owner();
            double lift = f.active() ? 0.14 * Theme.Motion.pulse(1.4) : 0;
            Point2D base = view.project(f.x(), f.y(), f.z() + lift);
            double scale = view.scaleAt(f.x(), f.y());
            // In the 3D view a statue is as high as in the agreed picture, smaller the further away it stands.
            double height = f.size() * (view.isRaised() ? RAISED_STATUE : 1.3) * scale * f.grow();
            // Seen from straight above, the figure stands centered on its square, with its base inside the square, so
            // a panther on the outer row does not reach over the edge of the board. In the 3D view the middle of its
            // round base stands on the middle of its square.
            double baseY = view.isRaised() ? base.getY() + height * 0.07
                    : base.getY() + height * 0.36 - (f.active() ? lift * scale * 0.6 : 0);
            Color color = Theme.colorOf(owner.color());
            height = Math.min(height, 900);
            // Idle pieces breathe gently; a piece that just landed bounces (squash, then settle).
            double seed = owner.seat().quarterTurns() * 4 + piece.number();
            double squash = -0.025 * (0.5 + 0.5 * Math.sin(Theme.Motion.secondsSinceStart() * 2.2 + seed));
            Long landedAt = landings.get(piece);
            if (landedAt != null) {
                double p = (System.nanoTime() - landedAt) / 1e6 / 420.0;
                if (p < 1) {
                    squash = 0.22 * Math.exp(-5 * p) * Math.cos(p * 11);
                } else {
                    landings.remove(piece);
                }
            }
            if (f.moving()) {
                squash = 0;
            }
            // The panther looks the way it walks: the direction on the screen decides the mirror.
            Point2D dir = f.moving() ? new Point2D.Double(f.dirX(), f.dirY()) : walkDirection(game, piece);
            Point2D ahead = view.project(f.x() + dir.getX() * 0.3, f.y() + dir.getY() * 0.3, f.z());
            boolean left = ahead.getX() < base.getX() - 0.5;
            // The panther statue hops along its path, leaning the way it goes.
            double hop = f.moving() ? Math.abs(Math.sin(Theme.Motion.secondsSinceStart() * 10)) : 0;
            double tilt = f.moving() ? (left ? -0.1 : 0.1) * hop : 0;
            Theme.Panther.paintStatue(g2, base.getX(), baseY - hop * height * 0.12, height,
                    color, f.moving() ? -0.06 * hop : squash, tilt, finishOf(owner));
            Theme.paintSeatSymbol(g2, owner.seat(), base.getX(), baseY - height * 0.1, Math.max(9, height * 0.26));
            if (game.mode() == Game.Mode.TEAMS) {
                // In 2 vs 2 both partners play in their team's color, so each panther carries its player's name.
                paintNameTag(g2, owner.name(), base.getX(), baseY + 1, Math.max(9, Math.min(13, height * 0.2)), color);
            }
            int key = f.active() ? keyOf(piece, selectable, game.currentPlayer()) : 0;
            if (key > 0) {
                // The number badge: the panther can also be chosen with that key.
                paintBadge(g2, base.getX(), baseY - height - 4, key, Theme.neonOf(owner.color()));
            }
            double hit = Math.max(height * 0.85, MIN_HIT_SIZE);
            double cy = baseY - height * 0.45;
            hitAreas.remove(piece);
            hitAreas.put(piece, new Ellipse2D.Double(base.getX() - hit / 2, cy - hit / 2, hit, hit));
        }

        /**
         * The name of a panther's player on a small white tag under its base, with an ink line and the edge in the
         * player's color, for a 2 vs 2 match.
         *
         * @param g2    where to paint
         * @param name  the player's name
         * @param cx    the middle of the panther
         * @param top   the top of the tag
         * @param size  the size of the letters
         * @param color the player's color
         */
        private static void paintNameTag(Graphics2D g2, String name, double cx, double top, double size, Color color) {
            Font font = Theme.Fonts.baseFont((float) size, true);
            String shown = Assets.Texts.directional(name.length() > 9 ? name.substring(0, 8) + "\u2026" : name);
            FontMetrics fm = g2.getFontMetrics(font);
            double w = fm.stringWidth(shown) + size * 0.9;
            double h = fm.getAscent() + size * 0.35;
            java.awt.geom.RoundRectangle2D tag = new java.awt.geom.RoundRectangle2D.Double(cx - w / 2, top, w, h, h, h);
            g2.setColor(Color.WHITE);
            g2.fill(tag);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(tag);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(0.8f));
            g2.draw(tag);
            g2.setFont(font);
            g2.setColor(Theme.Brand.INK);
            g2.drawString(shown, (float) (cx - fm.stringWidth(shown) / 2.0),
                    (float) (top + (h + fm.getAscent() - fm.getDescent()) / 2.0));
        }

        /**
         * A round comic badge with the piece's number above a piece that may move.
         */
        private static void paintBadge(Graphics2D g2, double cx, double bottom, int number, Color color) {
            double r = 11;
            double cy = bottom - r;
            Ellipse2D circle = new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r);
            g2.setColor(new Color(0, 0, 0, 90));
            g2.fill(new Ellipse2D.Double(cx - r + 2, cy - r + 3, 2 * r, 2 * r));
            g2.setColor(color);
            g2.fill(circle);
            g2.setColor(Color.BLACK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(circle);
            String text = String.valueOf(number);
            g2.setFont(Theme.Fonts.comicFont(18f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (float) (cx - fm.stringWidth(text) / 2.0), (float) (cy + fm.getAscent() / 2.0 - 2));
        }

        /**
         * Hop animation of one move, square by square, finishing within one second regardless of distance (NFR-13).
         * The model has already applied the move; this class only decides where to draw the moving piece meanwhile.
         */
        static final class MoveAnimation {

            /** A panther leaving its castle or reaching its end vanishes and appears within this time. */
            static final double RELEASE_MILLIS = 560;

            private Move move;
            private List<Piece> captured = List.of();
            private long startNanos;
            private double millis;
            private Timer end;

            /**
             * @param move     the applied move
             * @param captured pieces captured on the landing square; they stay visible until the mover lands
             * @param onLanded called once the piece has landed
             */
            void start(Move move, List<Piece> captured, Runnable onLanded) {
                stop();
                int squares = move.traversedSquares().size();
                this.move = move;
                this.captured = List.copyOf(captured);
                this.millis = move.from() == Piece.IN_CASTLE || move.to() == move.piece().lastIndex() ? RELEASE_MILLIS
                        : durationMillis(squares);
                this.startNanos = System.nanoTime();
                end = new Timer((int) millis + 15, e -> {
                    stop();
                    onLanded.run();
                });
                end.setRepeats(false);
                end.start();
            }

            /**
             * @param squares number of squares to hop over
             * @return total animation time: ~130 ms per square, at least 260 ms, at most
             *         {@link BoardPanel#MAX_MOVE_ANIMATION_MILLIS}
             */
            static double durationMillis(int squares) {
                // Faster or slower as chosen in Settings (Animation speed); Off moves the panther at once.
                double speed = Theme.Motion.speed();
                return speed <= 0.01 ? 1 : (int) Math.round(Math.min(BoardPanel.MAX_MOVE_ANIMATION_MILLIS,
                        Math.max(260, squares * 130)) / speed);
            }

            /**
             * Cancels the animation without calling its completion callback.
             */
            void stop() {
                if (end != null) {
                    end.stop();
                }
                end = null;
                move = null;
                captured = List.of();
            }

            /**
             * @return {@code true} while a piece is hopping
             */
            boolean isRunning() {
                return move != null;
            }

            /**
             * @return the hopping piece, or {@code null}
             */
            Piece movingPiece() {
                return move == null ? null : move.piece();
            }

            /**
             * @param piece any piece
             * @return {@code true} if it was captured by this move and must still be drawn on the landing square
             */
            boolean isPendingCapture(Piece piece) {
                return captured.contains(piece);
            }

            /**
             * @return the square the moving piece lands on
             */
            Square landingSquare() {
                List<Square> squares = move.traversedSquares();
                return squares.get(squares.size() - 1);
            }

            /**
             * @return how far the animation is, from 0 to 1
             */
            private double progress() {
                return Math.min(1, (System.nanoTime() - startNanos) / 1e6 / millis);
            }

            /**
             * @param board the board (for the castle slot a released piece starts from)
             * @return where the moving piece is now, in board units, with the height of its hop
             */
            Point3 currentPosition(Board board) {
                List<Square> squares = move.traversedSquares();
                double progress = progress();
                if (isTeleport()) {
                    Point2D at = progress < 0.5 ? origin(board) : centerOf(squares.get(squares.size() - 1));
                    return new Point3(at.getX(), at.getY(), 0);
                }
                int n = squares.size();
                double f = progress * n;
                int segment = Math.min(n - 1, (int) f);
                double u = progress >= 1 ? 1 : f - segment;
                Point2D from = segment == 0 ? origin(board) : centerOf(squares.get(segment - 1));
                Point2D to = centerOf(squares.get(segment));
                double eased = Theme.Motion.ease(u);
                double hop = Math.sin(Math.PI * u);
                return new Point3(from.getX() + (to.getX() - from.getX()) * eased,
                        from.getY() + (to.getY() - from.getY()) * eased, hop * 0.9);
            }

            /**
             * @param board the board
             * @return the center of the square the piece is hopping to now
             */
            Point2D nextSquareCenter(Board board) {
                List<Square> squares = move.traversedSquares();
                int segment = Math.min(squares.size() - 1, (int) (progress() * squares.size()));
                return centerOf(squares.get(segment));
            }

            /**
             * @param board the board
             * @return the square the piece just left, for a fading light trail
             */
            Point2D trailSquare(Board board) {
                List<Square> squares = move.traversedSquares();
                int segment = Math.min(squares.size() - 1, (int) (progress() * squares.size()));
                return segment == 0 ? origin(board) : centerOf(squares.get(segment - 1));
            }

            /**
             * @return {@code true} if the moving piece is leaving its castle: it does not walk over the castle but
             *         vanishes there and appears on its start square
             */
            boolean isRelease() {
                return move != null && move.from() == Piece.IN_CASTLE;
            }

            /**
             * @return {@code true} if the moving piece does not walk but vanishes and appears: when it leaves its castle
             *         and when it reaches the end of its path
             */
            boolean isTeleport() {
                return isRelease() || move != null && move.to() == move.piece().lastIndex();
            }

            /**
             * @return the move being animated, or {@code null}
             */
            Move move() {
                return move;
            }

            /**
             * @return the squares the moving piece passes, in order, ending with the one it lands on
             */
            List<Square> squares() {
                return move.traversedSquares();
            }

            /**
             * @return how many squares of the path the piece has reached so far
             */
            int squaresReached() {
                int n = move.traversedSquares().size();
                return Math.min(n, (int) Math.floor(progress() * n) + 1);
            }

            /**
             * @return the size of a piece that vanishes and appears: it shrinks away where it was (1 to 0), stays hidden
             *         for a moment, then grows where it lands (0 to 1)
             */
            double teleportScale() {
                double p = progress();
                if (p < 0.4) {
                    return 1 - Theme.Motion.ease(p / 0.4);
                }
                return p < 0.55 ? 0 : Theme.Motion.ease((p - 0.55) / 0.45);
            }

            /**
             * Where the animation starts: the piece's castle slot when it is released, otherwise the square it leaves.
             */
            private Point2D origin(Board board) {
                Piece piece = move.piece();
                if (move.from() == Piece.IN_CASTLE) {
                    return BoardArt.castleSlot(board.castleArea(piece.owner().seat()), piece.number() - 1);
                }
                return centerOf(piece.path().get(move.from()));
            }
        }
    }

    /**
     * The camera that shows the flat board from above. Positions on the board are given in board units: one unit is one
     * grid cell, (0, 0) is the top-left corner of the grid and the height {@code z} is measured upward from the board
     * surface (seen from above it does not move a point). The whole board always fits the panel, centered; the board
     * never moves. Purely visual: the camera never changes the match.
     */
    public static final class Camera {

        /** Board size in units, including the frame around the grid. */
        private double boardWidth = 15;
        private double boardHeight = 15;
        private double margin;
        /** The free room kept around the flat board, in squares: {@link #ROOMY} or {@link #SNUG}. */
        private double room = ROOMY;

        // The current projection, recomputed by fit().
        private double scale = 1;
        private double centerX;
        private double centerY;
        /** {@code true} for the 3D view: the board is seen from the front and from above, far things smaller. */
        private boolean raised;

        /**
         * The eye of the 3D view, as in the approved picture of the 3D board seen from the front with more tilt
         * (Round 12), for a board that is 20 squares across with its frame: where the eye stands and the point it
         * looks at, measured from the middle of the board in squares to the right, upward and toward the viewer; and
         * how wide it sees from top to bottom.
         */
        private static final double[] EYE = {0, 22, 22};
        private static final double[] AIM = {0, 0, 0};
        private static final double FIELD = Math.toRadians(34);
        /** The height of the agreed picture for a width of 1. */
        private static final double PICTURE = 1000.0 / 1600.0;
        /** How much of the width of the picture the board with its base takes from top to bottom. */
        private static final double BOARD_TALL = 0.6;
        /**
         * How the agreed picture lies in the game screen of the agreed 3D board: 1250 wide over a board area that is
         * 1150 wide, starting 40 to the left of it, with its middle 381 above the bar under the board.
         */
        private static final double PICTURE_WIDE = 1250.0 / 1150.0;
        private static final double PICTURE_LEFT = -40.0 / 1250.0;
        private static final double PICTURE_ABOVE_BAR = 381.0 / 1250.0;
        /** The way the eye looks, the way to its right and the way up on the screen (right, upward, toward the viewer). */
        private static final double[] AHEAD = unit(AIM[0] - EYE[0], AIM[1] - EYE[1], AIM[2] - EYE[2]);
        private static final double[] RIGHT = unit(-AHEAD[2], 0, AHEAD[0]);
        private static final double[] UP = {RIGHT[1] * AHEAD[2] - RIGHT[2] * AHEAD[1],
                RIGHT[2] * AHEAD[0] - RIGHT[0] * AHEAD[2], RIGHT[0] * AHEAD[1] - RIGHT[1] * AHEAD[0]};
        /** How thick the slab of the board is in the 3D view, in board units. */
        static final double SLAB = 0.46;

        /** Where the eye of the 3D view stands for this board, and how far a length at distance 1 is on the screen. */
        private double eyeX;
        private double eyeY;
        private double eyeZ;
        private double focal = 1;
        /** How much nearer the view is than the whole board (1), with the zoom keys beside the board (F1). */
        private double zoom = 1;
        /** How high the eye of the agreed picture stands over the board, as an angle, and how far away it is. */
        private static final double TILT = Math.atan2(EYE[1], EYE[2]);
        private static final double EYE_FAR = Math.hypot(EYE[1], EYE[2]);
        /** The lowest and the highest the players can bring the eye of the 3D view. */
        private static final double TILT_LOW = Math.toRadians(20);
        private static final double TILT_HIGH = Math.toRadians(82);
        /**
         * The free look of the 3D view: how far the players turned the board around its middle, and how high they
         * brought the eye. Zero and the height of the agreed picture until they drag the board.
         */
        private double orbit;
        private double orbitCos = 1;
        private double orbitSin;
        private double tilt = TILT;
        /** The way the eye looks, the way to its right and the way up on the screen, for the height of the eye. */
        private double[] ahead = AHEAD;
        private double[] right = RIGHT;
        private double[] up = UP;

        /**
         * Turns the board of the 3D view around its middle and lifts or lowers the eye, as the players drag it.
         *
         * @param around how much further around, in radians
         * @param higher how much higher the eye goes, in radians; it stays between a low and a nearly top view
         */
        void look(double around, double higher) {
            orbit = Math.IEEEremainder(orbit + around, 2 * Math.PI);
            tilt = Math.max(TILT_LOW, Math.min(TILT_HIGH, tilt + higher));
            pose();
        }

        /**
         * Puts the 3D view back as in the agreed picture: seen from the front, at its usual height.
         */
        void resetLook() {
            orbit = 0;
            tilt = TILT;
            pose();
        }

        /**
         * @return {@code true} while the players have the board turned or the eye moved
         */
        boolean isLookFree() {
            return orbit != 0 || tilt != TILT;
        }

        /**
         * @return how far the board of the 3D view is turned around its middle, in radians
         */
        double orbit() {
            return orbit;
        }

        /** Works out the directions of the eye from its height. */
        private void pose() {
            double t = tilt;
            orbitCos = Math.cos(orbit);
            orbitSin = Math.sin(orbit);
            ahead = new double[]{0, -Math.sin(t), -Math.cos(t)};
            right = new double[]{1, 0, 0};
            up = new double[]{0, Math.cos(t), -Math.sin(t)};
        }

        private static double[] unit(double x, double y, double z) {
            double length = Math.sqrt(x * x + y * y + z * z);
            return new double[]{x / length, y / length, z / length};
        }

        /**
         * @param nearer how much nearer than the whole board, kept between 0.7 and 1.8
         */
        void setZoom(double nearer) {
            zoom = Math.max(0.7, Math.min(1.8, nearer));
        }

        /**
         * @param sx screen x
         * @param sy screen y
         * @return the place of the flat board at that point of the screen
         */
        Point2D flatPoint(double sx, double sy) {
            return new Point2D.Double(boardWidth / 2 + (sx - centerX) / scale, boardHeight / 2 + (sy - centerY) / scale);
        }

        /**
         * @return how much nearer the view is than the whole board
         */
        double zoom() {
            return zoom;
        }

        /**
         * @param on {@code true} for the 3D view, {@code false} for the flat board seen from above
         */
        void setRaised(boolean on) {
            raised = on;
        }

        /**
         * @return {@code true} in the 3D view
         */
        boolean isRaised() {
            return raised;
        }

        /**
         * @param cols   grid columns
         * @param rows   grid rows
         * @param margin frame width around the grid, in units
         */
        void setBoard(int cols, int rows, double margin) {
            this.boardWidth = cols;
            this.boardHeight = rows;
            this.margin = margin;
        }

        /**
         * @param room the free room kept around the flat board, in squares
         */
        void setRoom(double room) {
            this.room = room;
        }

        /**
         * Computes the scale so the whole board fits the panel: centered when seen from above; in the 3D view the
         * whole board with its frame and its slab fills the panel, in its middle.
         *
         * @param width  panel width
         * @param height panel height
         */
        void fitToPanel(int width, int height) {
            double halfW = boardWidth / 2 + margin;
            double halfH = boardHeight / 2 + margin;
            if (raised) {
                // The eye stands as far from the board as in the picture, for a board of any size.
                double size = (Math.max(boardWidth, boardHeight) + 2 * margin) / 20;
                if (STILL_3D) {
                    // The size and the place of the board are those of the agreed picture; a board the players
                    // turned or look at from another height keeps that size, and its middle keeps its place.
                    double turned = orbit;
                    double lifted = tilt;
                    orbit = 0;
                    tilt = TILT;
                    pose();
                    eyeX = 0;
                    eyeY = EYE[1] * size;
                    eyeZ = EYE[2] * size;
                    fitWholeRaised(width, height);
                    if (turned != 0 || lifted != TILT) {
                        // The middle of the board keeps its place while the view is turned.
                        double aroundX = boardWidth / 2;
                        double aroundY = boardHeight / 2;
                        Point2D middle = project(aroundX, aroundY, 0);
                        orbit = turned;
                        tilt = lifted;
                        pose();
                        eyeY = EYE_FAR * size * Math.sin(tilt);
                        eyeZ = EYE_FAR * size * Math.cos(tilt);
                        centerX = 0;
                        centerY = 0;
                        Point2D now = project(aroundX, aroundY, 0);
                        centerX = middle.getX() - now.getX();
                        centerY = middle.getY() - now.getY();
                        scale = scaleAt(boardWidth / 2, boardHeight / 2);
                    }
                    return;
                }
                eyeX = EYE[0] * size;
                eyeY = EYE[1] * size;
                eyeZ = EYE[2] * size;
                // The picture lies in the panel as in the agreed game screen, the board just above the bar under it;
                // it is less wide when the panel is not high enough for the board.
                double wide = Math.max(60, Math.min(width * PICTURE_WIDE, (height - 30) / BOARD_TALL));
                focal = wide * PICTURE / 2 / Math.tan(FIELD / 2) * zoom;
                centerX = width / 2.0 + (PICTURE_LEFT + 0.5 - 0.5 / PICTURE_WIDE) * wide;
                centerY = height - PICTURE_ABOVE_BAR * wide;
                scale = scaleAt(boardWidth / 2, boardHeight / 2);
                return;
            }
            double fitX = width / 2.0 / (halfW + room);
            double fitY = height / 2.0 / (halfH + room);
            scale = Math.max(1, Math.min(fitX, fitY)) * zoom;
            centerX = width / 2.0;
            centerY = height / 2.0;
        }

        /**
         * In the 3D view seen from the front: the whole board with its frame and its slab fills the panel, in its
         * middle, as large as the zoom keys make it.
         *
         * @param width  panel width
         * @param height panel height
         */
        private void fitWholeRaised(int width, int height) {
            focal = 1;
            centerX = 0;
            centerY = 0;
            double minX = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double minY = Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            for (double[] corner : new double[][]{{-margin, -margin}, {boardWidth + margin, -margin},
                    {-margin, boardHeight + margin}, {boardWidth + margin, boardHeight + margin}}) {
                for (double z : new double[]{0, -SLAB}) {
                    Point2D p = project(corner[0], corner[1], z);
                    minX = Math.min(minX, p.getX());
                    maxX = Math.max(maxX, p.getX());
                    minY = Math.min(minY, p.getY());
                    maxY = Math.max(maxY, p.getY());
                }
            }
            // The 3D board takes the same square as the 2D board, so the side panel beside it keeps its room.
            double side = Math.min(width, height);
            focal = Math.min(side * 0.97 / (maxX - minX), side * 0.95 / (maxY - minY)) * zoom;
            centerX = width / 2.0 - (minX + maxX) / 2 * focal;
            centerY = height / 2.0 - (minY + maxY) / 2 * focal;
            scale = scaleAt(boardWidth / 2, boardHeight / 2);
        }

        /**
         * @return screen pixels per board unit; in the 3D view, at the middle of the board
         */
        double scale() {
            return scale;
        }

        /**
         * @param x board x
         * @param y board y
         * @return screen pixels per board unit at that place of the board: in the 3D view far places are smaller
         */
        double scaleAt(double x, double y) {
            return raised ? focal / Math.max(0.01, ahead(x, y, 0)) : scale;
        }

        /**
         * @return the point of the board from the eye: to the right, upward, toward the viewer
         */
        private double[] fromEye(double x, double y, double z) {
            // Measured from the middle of the board, which the players may have turned.
            double u = x - boardWidth / 2;
            double v = y - boardHeight / 2;
            return new double[]{u * orbitCos - v * orbitSin - eyeX, z - eyeY, u * orbitSin + v * orbitCos - eyeZ};
        }

        /**
         * @return how far in front of the eye of the 3D view the point is
         */
        private double ahead(double x, double y, double z) {
            double[] d = fromEye(x, y, z);
            return d[0] * ahead[0] + d[1] * ahead[1] + d[2] * ahead[2];
        }

        /**
         * @param x board x
         * @param y board y
         * @param z height above the board (seen from above it does not move the point)
         * @return the screen point
         */
        Point2D project(double x, double y, double z) {
            if (raised) {
                double[] d = fromEye(x, y, z);
                double far = Math.max(0.01, d[0] * ahead[0] + d[1] * ahead[1] + d[2] * ahead[2]);
                return new Point2D.Double(centerX + focal * (d[0] * right[0] + d[1] * right[1] + d[2] * right[2]) / far,
                        centerY - focal * (d[0] * up[0] + d[1] * up[1] + d[2] * up[2]) / far);
            }
            return new Point2D.Double(centerX + (x - boardWidth / 2) * scale, centerY + (y - boardHeight / 2) * scale);
        }

        /**
         * The place on the board that is seen at a point of the screen in the 3D view.
         *
         * @param sx screen x
         * @param sy screen y
         * @return board x and y, or {@code null} above the horizon
         */
        double[] onBoard(double sx, double sy) {
            double across = (sx - centerX) / focal;
            double above = (centerY - sy) / focal;
            double dx = ahead[0] + right[0] * across + up[0] * above;
            double dy = ahead[1] + right[1] * across + up[1] * above;
            double dz = ahead[2] + right[2] * across + up[2] * above;
            if (dy > -1e-6) {
                return null;
            }
            double t = -eyeY / dy;
            double px = eyeX + t * dx;
            double pz = eyeZ + t * dz;
            // Turned back around the middle of the board.
            return new double[]{px * orbitCos + pz * orbitSin + boardWidth / 2,
                    -px * orbitSin + pz * orbitCos + boardHeight / 2};
        }

        /**
         * @param x board x
         * @param y board y
         * @return how near the point is to the viewer (larger is nearer); used to draw far things first
         */
        double depth(double x, double y) {
            if (raised) {
                return -ahead(x, y, 0);
            }
            return y - boardHeight / 2;
        }

        /**
         * Projects a flat shape lying on the plane at height {@code z}.
         *
         * @param shape shape in board units
         * @param z     height of the plane
         * @return the shape on the screen
         */
        Shape projectShape(Shape shape, double z) {
            if (!raised) {
                return planeTransform(z).createTransformedShape(shape);
            }
            // Far things are smaller, so every point of the outline is placed by itself; curves become short lines.
            Path2D seen = new Path2D.Double();
            double[] c = new double[6];
            for (java.awt.geom.PathIterator it = new java.awt.geom.FlatteningPathIterator(shape.getPathIterator(null),
                    0.01); !it.isDone(); it.next()) {
                int type = it.currentSegment(c);
                if (type == java.awt.geom.PathIterator.SEG_CLOSE) {
                    seen.closePath();
                    continue;
                }
                Point2D at = project(c[0], c[1], z);
                if (type == java.awt.geom.PathIterator.SEG_MOVETO) {
                    seen.moveTo(at.getX(), at.getY());
                } else {
                    seen.lineTo(at.getX(), at.getY());
                }
            }
            return seen;
        }

        /**
         * @param z height of the plane
         * @return the transform from board units on the plane at height {@code z} to the screen. Seen from above it is
         *         exact; in the 3D view, where far things are smaller, it is exact at the middle of the board only
         *         (use {@link #project} and {@link #projectShape} there)
         */
        AffineTransform planeTransform(double z) {
            if (raised) {
                // Exact at the middle of the board.
                double mx = boardWidth / 2;
                double my = boardHeight / 2;
                Point2D o = project(mx, my, z);
                Point2D ax = project(mx + 1, my, z);
                Point2D ay = project(mx, my + 1, z);
                AffineTransform t = new AffineTransform(ax.getX() - o.getX(), ax.getY() - o.getY(),
                        ay.getX() - o.getX(), ay.getY() - o.getY(), o.getX(), o.getY());
                t.translate(-mx, -my);
                return t;
            }
            AffineTransform t = AffineTransform.getTranslateInstance(centerX, centerY);
            t.scale(scale, scale);
            t.translate(-boardWidth / 2, -boardHeight / 2);
            return t;
        }
    }

    /**
     * Paints the flat artwork of the board surface — frame, castles, squares with their icons (FR-18) and the center —
     * into an image: the panther board, with tiles in the players' colors and neon icons on the special squares.
     * {@link BoardPanel} lays the image on the board.
     */
    public static final class BoardArt {

        /** Width of the frame around the grid, in cells. */
        static final double MARGIN = 0.6;

        private final Game.State game;
        /** Pixels per cell in the image. */
        private final double cell;

        /**
         * Use {@link #render}.
         *
         * @param game the match whose board is drawn
         * @param cell size of one grid cell in pixels
         */
        private BoardArt(Game.State game, double cell) {
            this.game = game;
            this.cell = cell;
        }

        /**
         * @param game the match
         * @param cell pixels per grid cell
         * @return the artwork; the grid's top-left corner is at ({@link #MARGIN}·cell, {@link #MARGIN}·cell)
         */
        static BufferedImage render(Game.State game, double cell) {
            Board board = game.board();
            int w = (int) Math.ceil((board.cols() + 2 * MARGIN) * cell);
            int h = (int) Math.ceil((board.rows() + 2 * MARGIN) * cell);
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = image.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            new BoardArt(game, cell).paint(g2, w, h);
            g2.dispose();
            return image;
        }

        /**
         * @param castle a castle area
         * @param index  piece slot 0–3 (2×2 arrangement)
         * @return the center of that slot, in board units
         */
        static Point2D castleSlot(Board.GridArea castle, int index) {
            double cx = castle.col() + castle.cols() / 2.0;
            double cy = castle.row() + castle.rows() / 2.0 + 0.32;
            double offset = 1.1;
            return new Point2D.Double(cx + (index % 2 == 0 ? -offset : offset), cy + (index < 2 ? -offset : offset));
        }

        /**
         * @param game the match
         * @param seat a corner
         * @return the player sitting there, or {@code null} for a free corner
         */
        static Player playerAt(Game.State game, Board.Seat seat) {
            return game.players().stream().filter(p -> p.seat() == seat).findFirst().orElse(null);
        }

        /**
         * @param game the match
         * @param seat a corner
         * @return LED color of the corner: its player's color, or a neutral tone when nobody sits there (TD-08)
         */
        static Color cornerColor(Game.State game, Board.Seat seat) {
            Player player = playerAt(game, seat);
            return player == null ? Theme.emptySeat() : Theme.neonOf(player.color());
        }

        // ------------------------------------------------------------------ geometry inside the image

        /**
         * @return the pixel area of a grid cell
         */
        private Rectangle2D rect(Board.GridPosition pos) {
            return new Rectangle2D.Double((MARGIN + pos.col()) * cell, (MARGIN + pos.row()) * cell, cell, cell);
        }

        /**
         * @return the pixel area of a block of grid cells
         */
        private Rectangle2D rect(Board.GridArea area) {
            return new Rectangle2D.Double((MARGIN + area.col()) * cell, (MARGIN + area.row()) * cell,
                    area.cols() * cell, area.rows() * cell);
        }

        /**
         * @return the pixel position of a piece's place in a castle
         */
        private Point2D slot(Board.GridArea area, int index) {
            Point2D p = castleSlot(area, index);
            return new Point2D.Double((MARGIN + p.getX()) * cell, (MARGIN + p.getY()) * cell);
        }

        // ------------------------------------------------------------------ painting

        /**
         * Draws the whole board picture: frame, squares, castles, home lanes and the center.
         */
        private void paint(Graphics2D g2, int w, int h) {
            Board board = game.board();
            RoundRectangle2D frame = new RoundRectangle2D.Double(0, 0, w, h, cell * 0.9, cell * 0.9);
            g2.setColor(Theme.deepBackground());
            g2.fill(frame);
            g2.setColor(Theme.gridColor());
            g2.setStroke(new BasicStroke((float) Math.max(1.2, cell * 0.04)));
            g2.draw(frame);

            for (Board.Seat seat : Board.Seat.values()) {
                paintCastle(g2, seat, board.castleArea(seat));
            }
            for (Square square : board.squares()) {
                if (square.type() != Square.Type.FINISH) {
                    paintSquare(g2, square);
                }
            }
            paintCenter(g2, board);
        }

        /**
         * Draws one castle in its owner's color with four empty slots and the color name; a corner without a player is
         * grey and says "Free corner".
         */
        private void paintCastle(Graphics2D g2, Board.Seat seat, Board.GridArea area) {
            Rectangle2D r = rect(area);
            double pad = cell * 0.12;
            RoundRectangle2D outer = new RoundRectangle2D.Double(r.getX() + pad, r.getY() + pad,
                    r.getWidth() - 2 * pad, r.getHeight() - 2 * pad, cell * 0.7, cell * 0.7);
            Color color = cornerColor(game, seat);
            g2.setColor(Theme.dim(color));
            g2.fill(outer);
            Theme.Glow.paintGlowStroke(g2, outer, color, 1.6f, 0.45);
            double inset = cell * 0.8;
            RoundRectangle2D den = new RoundRectangle2D.Double(r.getX() + inset, r.getY() + inset,
                    r.getWidth() - 2 * inset, r.getHeight() - 2 * inset, cell * 0.6, cell * 0.6);
            g2.setColor(Theme.alpha(Theme.deepBackground(), 0.75));
            g2.fill(den);
            for (int i = 0; i < Player.PIECES_PER_PLAYER; i++) {
                Point2D slot = slot(area, i);
                double d = cell * 1.05;
                g2.setColor(Theme.alpha(color, 0.35));
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new Ellipse2D.Double(slot.getX() - d / 2, slot.getY() - d / 2, d, d));
            }
            // The castle shows whose it is: the player's name (its color is already shown by the castle itself).
            Player owner = playerAt(game, seat);
            String label = owner == null ? Assets.Texts.get("board.freeCorner") : owner.name();
            g2.setFont(Theme.Fonts.fit(g2, label, Theme.Fonts.baseFont((float) Math.max(12, cell * 0.34), true),
                    den.getWidth() - 10, 12));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(owner == null ? Theme.textMuted() : Theme.text());
            g2.drawString(label, (float) (den.getCenterX() - fm.stringWidth(label) / 2.0),
                    (float) (den.getY() + fm.getAscent() + cell * 0.12));
            if (owner != null) {
                Theme.paintSeatSymbol(g2, seat, den.getCenterX(), den.getCenterY() + cell * 0.1, cell * 0.8);
            }
        }

        /** The places of the squares on the shared track, for the look of the board editor. */
        private final java.util.Map<Board.GridPosition, Integer> places = new java.util.HashMap<>();
        private Board placesOf;

        /**
         * @param square a square
         * @return its place on the shared track, or -1 for a square that is not on it (a home lane)
         */
        private int placeOnTrack(Square square) {
            Board board = game.board();
            if (placesOf != board || places.size() != board.sharedTrack().size()) {
                places.clear();
                int at = 0;
                for (Square each : board.sharedTrack()) {
                    places.put(each.position(), at++);
                }
                placesOf = board;
            }
            Integer place = places.get(square.position());
            return place == null ? -1 : place;
        }

        /**
         * @param look   the look of the board
         * @param square a square
         * @param place  its place on the shared track, or -1
         * @return the color the look gives the square, softened like the squares of the board; {@code null} if the
         *         square keeps its own color. The start squares, the arrows and the home lanes always keep the
         *         color of their player.
         */
        private static Color lookColor(model.BoardLook look, Square square, int place) {
            if (look.isNone() || place < 0) {
                return null;
            }
            model.BoardLook.Kind kind = switch (square.type()) {
                case REGULAR -> model.BoardLook.Kind.PLAIN;
                case QUESTION -> model.BoardLook.Kind.QUESTION;
                case SURPRISE -> model.BoardLook.Kind.SURPRISE;
                case STAR -> model.BoardLook.Kind.STAR;
                default -> null;
            };
            if (kind == null) {
                return null;
            }
            java.util.Optional<Integer> paint = look.paint(place);
            if (paint.isPresent()) {
                return Theme.mix(new Color(paint.get()), Theme.surfaceHighlight(), 0.72);
            }
            return look.kind(kind).map(rgb -> Theme.mix(new Color(rgb), Theme.surfaceHighlight(),
                    kind == model.BoardLook.Kind.STAR ? 0.6 : 0.55)).orElse(null);
        }

        /**
         * Draws one track or home-lane square with the look of its type (FR-18).
         */
        private void paintSquare(Graphics2D g2, Square square) {
            Rectangle2D r = rect(square.position());
            double inset = Math.max(1, cell * 0.05);
            RoundRectangle2D tile = new RoundRectangle2D.Double(r.getX() + inset, r.getY() + inset,
                    r.getWidth() - 2 * inset, r.getHeight() - 2 * inset, cell * 0.22, cell * 0.22);
            Color seatColor = square.owner() == null ? Theme.surfaceHighlight() : cornerColor(game, square.owner());
            Color fill = switch (square.type()) {
                case START -> Theme.mix(seatColor, Theme.surfaceHighlight(), 0.38);
                case ARROW -> Theme.mix(seatColor, Theme.surfaceHighlight(), 0.28);
                case HOME_LANE -> Theme.laneColor(seatColor);
                case QUESTION -> Theme.mix(Theme.questionColor(square.questionLevel()), Theme.surfaceHighlight(), 0.3);
                case SURPRISE -> Theme.mix(Theme.neonPurple(), Theme.surfaceHighlight(), 0.35);
                default -> Theme.surfaceHighlight();
            };
            // The look of the board editor: a color the admin gave this square or its kind.
            model.BoardLook look = game.board().look();
            int place = look.isNone() ? -1 : placeOnTrack(square);
            Color own = lookColor(look, square, place);
            g2.setColor(own == null ? fill : own);
            g2.fill(tile);
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(Theme.alpha(Color.WHITE, 0.06));
            g2.draw(tile);
            if (place >= 0 && look.hasPicture(place) && square.type() == Square.Type.REGULAR) {
                // A panther picture on a plain square, in the color the square was painted with.
                Theme.Panther.paintAvatar(g2, r.getCenterX(), r.getCenterY(), r.getWidth() * 0.78,
                        look.paint(place).map(Color::new).orElse(Theme.neonPurple()), 0.2);
            }
            if (paintNeonIcon(g2, square, r, seatColor)) {
                if (square.type() == Square.Type.QUESTION) {
                    Theme.paintLevelDots(g2, square.questionLevel(), r.getCenterX(), r.getMaxY() - cell * 0.17,
                            cell * 0.14);
                } else if (square.type() == Square.Type.START && playerAt(game, square.owner()) != null) {
                    Theme.paintSeatSymbol(g2, square.owner(), r.getMaxX() - cell * 0.24, r.getY() + cell * 0.24,
                            cell * 0.3);
                }
                return;
            }
            switch (square.type()) {
                case STAR -> paintStar(g2, r);
                case ARROW -> {
                    paintArrow(g2, square, r);
                    if (playerAt(game, square.owner()) != null) {
                        Theme.paintSeatSymbol(g2, square.owner(), r.getMaxX() - cell * 0.24, r.getY() + cell * 0.24,
                                cell * 0.3);
                    }
                }
                case HOME_LANE -> {
                    Theme.Glow.paintGlowStroke(g2, tile, seatColor, 1f, 0.25);
                    paintChevron(g2, square, r, seatColor);
                }
                default -> {
                }
            }
        }

        /**
         * The neon square icons: question (in the color of its difficulty, FR-42), surprise gift and "#" start in the
         * player's color.
         *
         * @return {@code false} if this square has no icon (the caller draws its plain look)
         */
        private boolean paintNeonIcon(Graphics2D g2, Square square, Rectangle2D r, Color seatColor) {
            double size = cell * 0.84;
            NeonTiles.Kind kind = switch (square.type()) {
                case QUESTION -> NeonTiles.Kind.QUESTION;
                case SURPRISE -> NeonTiles.Kind.SURPRISE;
                case START -> NeonTiles.Kind.START;
                default -> null;
            };
            if (kind == null) {
                return false;
            }
            Color accent = kind == NeonTiles.Kind.QUESTION ? Theme.questionColor(square.questionLevel())
                    : kind == NeonTiles.Kind.START ? seatColor : null;
            NeonTiles.paint(g2, kind, r.getCenterX(), r.getCenterY(), size, accent);
            return true;
        }

        /**
         * Two chevrons on a home-lane square, pointing to where the piece goes next.
         */
        private void paintChevron(Graphics2D g2, Square square, Rectangle2D r, Color color) {
            List<Square> path = game.board().pathFor(square.owner());
            int index = path.indexOf(square);
            if (index < 0 || index + 1 >= path.size()) {
                return;
            }
            Board.GridPosition next = path.get(index + 1).position();
            double dx = next.col() - square.position().col();
            double dy = next.row() - square.position().row();
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            double s = cell * 0.2;
            Path2D chevrons = new Path2D.Double();
            for (int k = 0; k < 2; k++) {
                double off = (k - 0.5) * s * 1.1;
                double tipX = cx + dx * (s + off);
                double tipY = cy + dy * (s + off);
                chevrons.moveTo(tipX - dx * s - dy * s, tipY - dy * s + dx * s);
                chevrons.lineTo(tipX, tipY);
                chevrons.lineTo(tipX - dx * s + dy * s, tipY - dy * s - dx * s);
            }
            Theme.Glow.paintGlowStroke(g2, chevrons, color, (float) Math.max(1.4, cell * 0.05), 0.5);
        }

        // ------------------------------------------------------------------ shared pieces of artwork

        /**
         * Draws the center: one colored triangle pointing at each home lane.
         */
        private void paintCenter(Graphics2D g2, Board board) {
            Board.GridArea area = board.centerArea();
            Rectangle2D r = rect(area);
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            int midRow = area.row() + area.rows() / 2;
            int midCol = area.col() + area.cols() / 2;
            for (Board.Seat seat : Board.Seat.values()) {
                List<Square> path = board.pathFor(seat);
                Board.GridPosition finish = path.get(path.size() - 1).position();
                int dr = finish.row() - midRow;
                int dc = finish.col() - midCol;
                Path2D triangle = new Path2D.Double();
                if (dc < 0) {
                    triangle.moveTo(r.getX(), r.getY());
                    triangle.lineTo(r.getX(), r.getMaxY());
                } else if (dc > 0) {
                    triangle.moveTo(r.getMaxX(), r.getY());
                    triangle.lineTo(r.getMaxX(), r.getMaxY());
                } else if (dr < 0) {
                    triangle.moveTo(r.getX(), r.getY());
                    triangle.lineTo(r.getMaxX(), r.getY());
                } else {
                    triangle.moveTo(r.getX(), r.getMaxY());
                    triangle.lineTo(r.getMaxX(), r.getMaxY());
                }
                triangle.lineTo(cx, cy);
                triangle.closePath();
                Color color = cornerColor(game, seat);
                g2.setColor(Theme.mix(color, Theme.deepBackground(), 0.6));
                g2.fill(triangle);
                Theme.Glow.paintGlowStroke(g2, triangle, color, 1.2f, 0.35);
            }
            Theme.Glow.paintHalo(g2, cx, cy, cell * 0.7, Theme.pantherGold(), 0.8);
        }

        /**
         * Draws the gold star of a protection square.
         */
        private void paintStar(Graphics2D g2, Rectangle2D r) {
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            double outer = cell * 0.36;
            double inner = outer * 0.45;
            Path2D star = new Path2D.Double();
            for (int i = 0; i < 10; i++) {
                double radius = i % 2 == 0 ? outer : inner;
                double angle = -Math.PI / 2 + i * Math.PI / 5;
                double x = cx + radius * Math.cos(angle);
                double y = cy + radius * Math.sin(angle);
                if (i == 0) {
                    star.moveTo(x, y);
                } else {
                    star.lineTo(x, y);
                }
            }
            star.closePath();
            Theme.Glow.paintHalo(g2, cx, cy, cell * 0.55, Theme.starColor(), 0.7);
            g2.setPaint(new GradientPaint((float) cx, (float) (cy - outer), Theme.mix(Theme.starColor(), Color.WHITE, 0.55),
                    (float) cx, (float) (cy + outer), Theme.starColor()));
            g2.fill(star);
        }

        /**
         * Draws an arrow square's arrow in its owner's color, pointing to where that owner turns.
         */
        private void paintArrow(Graphics2D g2, Square square, Rectangle2D r) {
            List<Square> path = game.board().pathFor(square.owner());
            Board.GridPosition next = path.get(path.indexOf(square) + 1).position();
            double dx = next.col() - square.position().col();
            double dy = next.row() - square.position().row();
            double cx = r.getCenterX();
            double cy = r.getCenterY();
            double s = cell * 0.3;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(cx + dx * s, cy + dy * s);
            arrow.lineTo(cx - dx * s - dy * s, cy - dy * s + dx * s);
            arrow.lineTo(cx - dx * s + dy * s, cy - dy * s - dx * s);
            arrow.closePath();
            Color color = cornerColor(game, square.owner());
            Theme.Glow.paintHalo(g2, cx, cy, cell * 0.5, color, 0.6);
            g2.setColor(color);
            g2.fill(arrow);
        }

        /**
         * The neon board square icons of the Panther Ludo art: a dark rounded tile with a glowing neon frame and a glowing
         * symbol — "?" (question), a gift (surprise), a checkered flag (finish) and "#"
         * (start, as in the game rules). They are drawn as shapes, so they stay sharp at any size and take any color.
         */
        public static final class NeonTiles {

            /** The icon kinds. */
            public enum Kind { QUESTION, SURPRISE, FINISH, START }

            private static final Color PINK = new Color(0xFF4FD8);
            private static final Color FLAG = new Color(0xA45CFF);

            /**
             * Only static helpers; no objects of this class are created.
             */
            private NeonTiles() {
            }

            /**
             * @param kind the icon
             * @return its own neon color (question and start squares take the color given to {@link #paint})
             */
            public static Color colorOf(Kind kind) {
                return switch (kind) {
                    case SURPRISE -> PINK;
                    case FINISH -> FLAG;
                    default -> Theme.Brand.CYAN;
                };
            }

            /**
             * Paints one icon.
             *
             * @param g      graphics
             * @param kind   which icon
             * @param cx     center x
             * @param cy     center y
             * @param size   width and height of the tile
             * @param accent the neon color of a question (its level) or start (its player) tile; {@code null} for the own
             *               color
             */
            public static void paint(Graphics2D g, Kind kind, double cx, double cy, double size, Color accent) {
                Color neon = accent != null && (kind == Kind.QUESTION || kind == Kind.START) ? accent : colorOf(kind);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                double s = size;
                double x = cx - s / 2;
                double y = cy - s / 2;
                RoundRectangle2D tile = new RoundRectangle2D.Double(x, y, s, s, s * 0.3, s * 0.3);
                // Outer glow, dark tile, neon frame.
                for (int i = 3; i >= 1; i--) {
                    g2.setColor(Theme.alpha(neon, 0.07 * (4 - i)));
                    g2.setStroke(new BasicStroke((float) (s * 0.05 * i), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(tile);
                }
                // Dark mode: a dark tile that the neon lights up. Light mode: a white tile with the symbol in its color.
                boolean light = Theme.mode() == Theme.Mode.LIGHT;
                g2.setPaint(light ? new GradientPaint((float) cx, (float) y, Color.WHITE, (float) cx, (float) (y + s),
                        new Color(0xF2F2F8)) : new GradientPaint((float) cx, (float) y, new Color(0x1B2350), (float) cx,
                        (float) (y + s), new Color(0x080B22)));
                g2.fill(tile);
                g2.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) (s * 0.6), new float[]{0f, 1f},
                        new Color[]{Theme.alpha(neon, 0.22), Theme.alpha(neon, 0)}));
                g2.fill(tile);
                g2.setColor(neon);
                g2.setStroke(new BasicStroke((float) Math.max(1, s * 0.045), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tile);
                g2.setColor(Theme.mix(neon, Color.WHITE, 0.4));
                g2.setStroke(new BasicStroke((float) Math.max(0.6, s * 0.015)));
                g2.draw(tile);
                Shape clip = g2.getClip();
                g2.clip(tile);
                switch (kind) {
                    case QUESTION -> glyph(g2, "?", cx, cy, s, neon);
                    case START -> glyph(g2, "#", cx, cy, s, neon);
                    case SURPRISE -> gift(g2, cx, cy, s);
                    case FINISH -> flag(g2, cx, cy, s);
                    default -> {
                    }
                }
                g2.setClip(clip);
                g2.dispose();
            }

            /**
             * A big glowing character.
             */
            private static void glyph(Graphics2D g2, String text, double cx, double cy, double s, Color neon) {
                Font font = Theme.Fonts.baseFont((float) Math.max(6, s * 0.66), true);
                java.awt.font.TextLayout layout = new java.awt.font.TextLayout(text, font, g2.getFontRenderContext());
                Rectangle2D b = layout.getBounds();
                Shape shape = layout.getOutline(AffineTransform.getTranslateInstance(cx - b.getCenterX(), cy - b.getCenterY()));
                glow(g2, shape, neon, s);
                // On the white tile of light mode the symbol keeps its full color, a little deeper so it reads well.
                g2.setColor(Theme.mode() == Theme.Mode.LIGHT ? Theme.mix(neon, Color.BLACK, 0.85) : Theme.mix(neon,
                        Color.WHITE, 0.55));
                g2.fill(shape);
            }

            /**
             * Draws a shape's outline with a soft neon glow around it.
             */
            private static void glow(Graphics2D g2, Shape shape, Color neon, double s) {
                for (int i = 3; i >= 1; i--) {
                    g2.setColor(Theme.alpha(neon, 0.16));
                    g2.setStroke(new BasicStroke((float) (s * 0.035 * i), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.draw(shape);
                }
            }

            /**
             * A pink gift box with a ribbon and a bow.
             */
            private static void gift(Graphics2D g2, double cx, double cy, double s) {
                Color body = new Color(0xFF8BE0);
                Color ribbon = new Color(0xD61E9C);
                double bw = s * 0.56;
                double bh = s * 0.32;
                double top = cy - s * 0.02;
                RoundRectangle2D box = new RoundRectangle2D.Double(cx - bw / 2, top, bw, bh, s * 0.05, s * 0.05);
                RoundRectangle2D lid = new RoundRectangle2D.Double(cx - bw * 0.56, top - s * 0.12, bw * 1.12, s * 0.13,
                        s * 0.05, s * 0.05);
                Area all = new Area(box);
                all.add(new Area(lid));
                glow(g2, all, PINK, s);
                g2.setPaint(new GradientPaint((float) cx, (float) top, body, (float) cx, (float) (top + bh),
                        Theme.mix(body, ribbon, 0.6)));
                g2.fill(box);
                g2.setColor(Theme.mix(body, Color.WHITE, 0.8));
                g2.fill(lid);
                g2.setColor(ribbon);
                g2.fill(new Rectangle2D.Double(cx - s * 0.045, lid.getY(), s * 0.09, bh + lid.getHeight()));
                // The bow: two loops.
                g2.setStroke(new BasicStroke((float) (s * 0.045), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double by = lid.getY();
                g2.setColor(Theme.mix(body, ribbon, 0.5));
                g2.draw(new Ellipse2D.Double(cx - s * 0.2, by - s * 0.13, s * 0.18, s * 0.13));
                g2.draw(new Ellipse2D.Double(cx + s * 0.02, by - s * 0.13, s * 0.18, s * 0.13));
            }

            /**
             * A waving checkered flag on a pole.
             */
            private static void flag(Graphics2D g2, double cx, double cy, double s) {
                double poleX = cx - s * 0.26;
                double top = cy - s * 0.3;
                g2.setColor(new Color(0xC9CFE8));
                g2.setStroke(new BasicStroke((float) (s * 0.04), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new Line2D.Double(poleX, top, poleX + s * 0.08, cy + s * 0.32));
                int cols = 5;
                int rows = 4;
                double fw = s * 0.52;
                double fh = s * 0.36;
                for (int r = 0; r < rows; r++) {
                    for (int c = 0; c < cols; c++) {
                        double u0 = (double) c / cols;
                        double u1 = (double) (c + 1) / cols;
                        double v0 = (double) r / rows;
                        double v1 = (double) (r + 1) / rows;
                        Path2D cell = new Path2D.Double();
                        cell.moveTo(fx(poleX, fw, u0, s), fy(top, fh, u0, v0, s));
                        cell.lineTo(fx(poleX, fw, u1, s), fy(top, fh, u1, v0, s));
                        cell.lineTo(fx(poleX, fw, u1, s), fy(top, fh, u1, v1, s));
                        cell.lineTo(fx(poleX, fw, u0, s), fy(top, fh, u0, v1, s));
                        cell.closePath();
                        g2.setColor((r + c) % 2 == 0 ? new Color(0xF4F6FF) : new Color(0x1D2A80));
                        g2.fill(cell);
                    }
                }
                g2.setColor(Theme.alpha(FLAG, 0.9));
                g2.fill(new Ellipse2D.Double(poleX - s * 0.04, top - s * 0.05, s * 0.08, s * 0.08));
            }

            /**
             * @return the x position of a point on the waving flag
             */
            private static double fx(double poleX, double fw, double u, double s) {
                return poleX + s * 0.02 + u * fw;
            }

            /**
             * @return the y position of a point on the waving flag
             */
            private static double fy(double top, double fh, double u, double v, double s) {
                return top + v * fh + Math.sin(u * Math.PI * 1.6) * s * 0.06 + u * s * 0.04;
            }
        }
    }
}
