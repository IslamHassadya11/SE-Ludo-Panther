package view;

import model.Board;
import model.Game;
import model.Piece;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the two ways to look at the board (from above and in 3D) and of the route of the panther that is about to
 * walk.
 */
class BoardViewsTest {

    @AfterEach
    void defaults() {
        BoardPanel.setBoardLook(BoardPanel.BoardLook.LIGHT);
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.FLAT);
        Theme.apply(Theme.Mode.LIGHT);
    }

    /**
     * Draws a board of 900 × 700 into a picture.
     */
    private static BufferedImage draw(BoardPanel board) {
        board.setSize(900, 700);
        BufferedImage picture = new BufferedImage(900, 700, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        board.paint(g);
        g.dispose();
        return picture;
    }

    /**
     * @return how many pixels two pictures of the same size differ in
     */
    private static int difference(BufferedImage one, BufferedImage other) {
        int count = 0;
        for (int y = 0; y < one.getHeight(); y += 3) {
            for (int x = 0; x < one.getWidth(); x += 3) {
                count += one.getRGB(x, y) != other.getRGB(x, y) ? 1 : 0;
            }
        }
        return count;
    }

    /**
     * In the 3D view the board is seen from the front and from above, as in the approved picture: a point of the
     * board keeps its place for flat shapes and for single points alike, height lifts a point up on the screen, far
     * squares are smaller than near ones, the place seen at a point of the screen is found again, the near corners
     * are the lowest, and the whole board fits the panel in its middle.
     */
    @Test
    void theRaisedCameraIsOneProjection() {
        BoardPanel.Camera camera = new BoardPanel.Camera();
        camera.setBoard(15, 15, 0.5);
        camera.setRaised(true);
        camera.fitToPanel(900, 700);
        assertTrue(camera.isRaised());
        Point2D point = camera.project(3, 11, 0);
        Rectangle2D byShape = camera.projectShape(new Rectangle2D.Double(3, 11, 0, 0), 0).getBounds2D();
        assertEquals(point.getX(), byShape.getX(), 1e-6);
        assertEquals(point.getY(), byShape.getY(), 1e-6);
        assertTrue(camera.project(3, 11, 1).getY() < point.getY(), "height lifts a point");
        double[] back = camera.onBoard(point.getX(), point.getY());
        assertEquals(3, back[0], 1e-6);
        assertEquals(11, back[1], 1e-6);
        assertTrue(camera.scaleAt(0, 15) > camera.scaleAt(15, 0), "the near corner is larger than the far one");
        // The near corners are lower on the screen than the far ones, so they are drawn last.
        double[][] corners = {{0, 0}, {15, 0}, {15, 15}, {0, 15}};
        for (double x : new double[]{0, 15}) {
            assertTrue(camera.project(x, 15, 0).getY() > camera.project(x, 0, 0).getY(), "the near side is lower");
            assertTrue(camera.depth(x, 15) > camera.depth(x, 0), "the near side is nearer");
        }
        // The whole board fits the panel, in its middle.
        double left = 900;
        double right = 0;
        for (double[] c : corners) {
            Point2D p = camera.project(c[0], c[1], 0);
            assertTrue(p.getX() >= 0 && p.getX() <= 900 && p.getY() >= 0 && p.getY() <= 700, p.toString());
            left = Math.min(left, p.getX());
            right = Math.max(right, p.getX());
        }
        assertEquals(left, 900 - right, 1.0, "the board is in the middle");
    }

    /**
     * Seen from above the camera is as before: no turn, and height does not move a point.
     */
    @Test
    void theFlatCameraLooksFromAbove() {
        BoardPanel.Camera camera = new BoardPanel.Camera();
        camera.setBoard(15, 15, 0.5);
        camera.fitToPanel(900, 700);
        assertFalse(camera.isRaised());
        assertEquals(camera.project(3, 11, 0), camera.project(3, 11, 2));
        AffineTransform plane = camera.planeTransform(0);
        assertEquals(0, plane.getShearX(), 1e-9);
        assertEquals(plane.getScaleX(), plane.getScaleY(), 1e-9);
    }

    /**
     * Every view draws the board in the light and the dark look, and the two views are different pictures.
     */
    @Test
    void everyViewDrawsTheBoard() {
        for (Theme.Mode look : Theme.Mode.values()) {
            Theme.apply(look);
            Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
            BoardPanel board = new BoardPanel();
            board.setGame(game.state());
            assertEquals(BoardPanel.ViewMode.FLAT, board.viewMode());
            BufferedImage flat = draw(board);
            board.setViewMode(BoardPanel.ViewMode.RAISED);
            BufferedImage raised = draw(board);
            assertTrue(difference(flat, raised) > 2000, "3D differs from 2D");

            board.setViewMode(null);
            assertEquals(BoardPanel.ViewMode.FLAT, board.viewMode());
        }
    }

    /**
     * A player who uses a panther of the Panther Shop sees the four panthers of that player on the board in its
     * finish: the board asks for the finish of every player whose panthers it paints, in both views, a name the
     * shop does not have and no finish at all paint the panther in the color of the player, and the statue in a
     * finish is another picture than the statue in the color of the player.
     */
    @Test
    void aPantherOfTheShopStandsOnTheBoardInItsFinish() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        for (BoardPanel.ViewMode view : new BoardPanel.ViewMode[]{BoardPanel.ViewMode.FLAT,
                BoardPanel.ViewMode.RAISED}) {
            BoardPanel board = new BoardPanel();
            board.setGame(game.state());
            board.setViewMode(view);
            java.util.Set<model.Player> asked = new java.util.HashSet<>();
            board.setPantherFinish(player -> {
                asked.add(player);
                return player == game.players().get(0) ? "panther-golden" : "panther-unicorn";
            });
            assertDoesNotThrow(() -> draw(board), view + ": a name the shop does not have paints the usual panther");
            assertEquals(new java.util.HashSet<>(game.players()), asked,
                    view + ": the finish of every player is asked for");
            board.setPantherFinish(null);
            assertDoesNotThrow(() -> draw(board));
        }
        BufferedImage finish = Assets.Images.get("images/shop/panther-golden.png");
        BufferedImage[] statues = new BufferedImage[3];
        for (int i = 0; i < statues.length; i++) {
            statues[i] = new BufferedImage(200, 220, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = statues[i].createGraphics();
            Theme.Panther.paintStatue(g, 100, 200, 180, new java.awt.Color(0x2EE66B), 0, 0, i == 0 ? null : finish);
            g.dispose();
        }
        assertNotNull(finish, "the shop has the picture of the golden panther");
        assertTrue(difference(statues[0], statues[1]) > 100, "the golden statue is another picture");
        assertEquals(0, difference(statues[1], statues[2]), "the same finish paints the same statue");
    }

    /**
     * After the roll and before the move the route of the only panther that can move is shown: from where it stands,
     * square by square, to where it lands. Before the roll no route is shown.
     */
    @Test
    void theRouteOfTheOnlyPantherThatCanMove() {
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        assertNull(board.routePiece(), "no route before the roll");
        Piece piece = game.currentPlayer().pieces().get(0);
        game.testControls().placePiece(piece, 10);
        game.roll();
        assertEquals(Game.Phase.AWAITING_MOVE, game.phase());
        assertEquals(1, game.legalMoves().size());
        assertSame(piece, board.routePiece());
        // The dice of the test game roll 3: the panther walks three squares.
        assertEquals(4, board.routePoints(piece).size());
        assertTrue(board.routePoints(game.players().get(1).pieces().get(0)).isEmpty(), "a panther that cannot move");
        for (BoardPanel.ViewMode mode : BoardPanel.ViewMode.values()) {
            board.setViewMode(mode);
            assertNotNull(draw(board));
        }
    }

    /**
     * @return the share of the pixels of a picture that are dark, from 0 to 1
     */
    private static double darkShare(BufferedImage picture) {
        int dark = 0;
        int all = 0;
        for (int y = 0; y < picture.getHeight(); y += 4) {
            for (int x = 0; x < picture.getWidth(); x += 4) {
                Color color = new Color(picture.getRGB(x, y), true);
                if (color.getAlpha() > 200) {
                    all++;
                    dark += color.getRed() + color.getGreen() + color.getBlue() < 300 ? 1 : 0;
                }
            }
        }
        return all == 0 ? 0 : dark / (double) all;
    }

    /**
     * The black board turns the pale parts of the board dark and keeps the colors: a white part becomes dark, a part
     * in a strong color stays as it is, and a see-through part stays see-through.
     */
    @Test
    void theBlackBoardKeepsTheColors() {
        BufferedImage light = new BufferedImage(3, 1, BufferedImage.TYPE_INT_ARGB);
        light.setRGB(0, 0, 0xFFFFFFFF);
        light.setRGB(1, 0, 0xFFFF1493);
        light.setRGB(2, 0, 0x00FFFFFF);
        BufferedImage black = BoardPanel.blackened(light);
        Color white = new Color(black.getRGB(0, 0));
        assertTrue(white.getRed() < 60 && white.getGreen() < 60 && white.getBlue() < 60, white.toString());
        assertEquals(0xFFFF1493, black.getRGB(1, 0), "a strong color stays");
        assertEquals(0, black.getRGB(2, 0) >>> 24, "see-through stays see-through");

        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        BufferedImage lightBoard = draw(board);
        BoardPanel.setBoardLook(BoardPanel.BoardLook.BLACK);
        BufferedImage blackBoard = draw(board);
        assertTrue(darkShare(blackBoard) > darkShare(lightBoard) + 0.2, "much more of the black board is dark");
        BoardPanel.setBoardLook(null);
        assertEquals(BoardPanel.BoardLook.LIGHT, BoardPanel.boardLook());
    }

    /**
     * The board has no setting of its own: it follows the appearance, light in the light one and dark in the dark one.
     */
    @Test
    void theBoardHasNoSettingOfItsOwn() {
        SettingsPanel settings = new SettingsPanel(true, true);
        String black = Assets.Texts.get("settings.board.BLACK");
        assertTrue(ComponentFinder.find(settings, javax.swing.AbstractButton.class).stream()
                .noneMatch(key -> black.equals(key.getText()) && key.getParent() != null));
    }

    /**
     * The Settings screen passes the look of the small map on.
     */
    @Test
    void settingsPassTheMinimapChoiceOn() {
        SettingsPanel settings = new SettingsPanel(true, true);
        java.util.List<String> told = new java.util.ArrayList<>();
        settings.setListener((SettingsPanel.Listener) java.lang.reflect.Proxy.newProxyInstance(
                SettingsPanel.Listener.class.getClassLoader(), new Class<?>[]{SettingsPanel.Listener.class},
                (proxy, method, args) -> {
                    if (args != null && args.length == 1 && args[0] instanceof Enum<?> choice) {
                        told.add(method.getName() + " " + choice.name());
                    }
                    return null;
                }));
        ComponentFinder.button(settings, Assets.Texts.get("settings.minimap.ROUND")).doClick();
        assertEquals(java.util.List.of("minimapChanged ROUND"), told);
    }

    /**
     * The small map is flat unless the round one is chosen, and no choice means the flat one.
     */
    @Test
    void theMinimapIsFlatUnlessRoundIsChosen() {
        assertEquals(BoardPanel.MinimapStyle.FLAT, BoardPanel.minimap());
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.ROUND);
        assertEquals(BoardPanel.MinimapStyle.ROUND, BoardPanel.minimap());
        BoardPanel.setMinimap(null);
        assertEquals(BoardPanel.MinimapStyle.FLAT, BoardPanel.minimap());
    }

    /**
     * In the 3D view the flat map stands in the top corner and the round map in the lower corner on the other side, and
     * neither is as wide as a fifth of the board area, so both stand clear of the board.
     */
    @Test
    void theTwoMinimapsStandInTheirOwnCorners() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        board.setViewMode(BoardPanel.ViewMode.RAISED);
        BufferedImage without = draw(board);
        int w = without.getWidth();
        int h = without.getHeight();
        BufferedImage flat = draw(board);
        BoardPanel.setMinimap(BoardPanel.MinimapStyle.ROUND);
        BufferedImage round = draw(board);
        // The middle of each map, by the size the board gives it.
        int flatX = w - 12 - (int) (Math.min(w, h) * 0.19 / 2);
        int flatY = 12 + (int) (Math.min(w, h) * 0.19 / 2);
        int roundX = 12 + (int) (Math.min(w, h) * 0.16 / 2);
        int roundY = h - 20 - (int) (Math.min(w, h) * 0.16 / 2);
        assertAll(
                () -> assertNotEquals(0, flat.getRGB(flatX, flatY) >>> 24, "the flat map covers its top corner"),
                () -> assertEquals(0, round.getRGB(flatX, flatY) >>> 24, "with the round map the top corner is free"),
                () -> assertNotEquals(0, round.getRGB(roundX, roundY) >>> 24, "the round map covers its lower corner"),
                () -> assertEquals(0, flat.getRGB(roundX, roundY) >>> 24, "with the flat map the lower corner is free"),
                () -> assertTrue(board.minimapSize() < Math.min(w, h) * 0.2, "the map stays small"));
    }

    /**
     * The home in the middle is a solid shape: every face is turned the same way round its outward side, and the home
     * is drawn into the 3D view, with its roof in the colors of the players.
     */
    @Test
    void theHomeStandsInTheMiddleOfThe3DView() {
        double[][] square = {{0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}};
        assertEquals(square[0], BoardPanel.Home.outward(square, new double[]{0, 0, 1})[0]);
        assertEquals(square[3], BoardPanel.Home.outward(square, new double[]{0, 0, -1})[0], "turned round");
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        double[] middle = BoardPanel.Home.place(game.state());
        assertTrue(middle[2] > 0);
        // A plain projection from straight above: the home covers the middle of a picture.
        BufferedImage picture = new BufferedImage(400, 400, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        BoardPanel.Home.paint(g, game.state(), (x, y, z) -> new java.awt.geom.Point2D.Double(200 + (x - middle[0])
                * 60, 200 + (y - middle[1]) * 60 - z * 30));
        g.dispose();
        assertTrue((picture.getRGB(200, 170) >>> 24) > 0, "the roof is drawn");
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        board.setViewMode(BoardPanel.ViewMode.RAISED);
        assertTrue(draw(board).getRGB(450, 350) != 0, "3D");
    }

    /**
     * Besides the home, a wall stands round each of the four castles, in pieces about one square long so each piece
     * is drawn in its turn between the panthers.
     */
    @Test
    void theCastlesHaveWalls() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        BufferedImage picture = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = picture.createGraphics();
        java.util.List<BoardPanel.Scenery.Item> items = BoardPanel.Scenery.standing(g, game.state(),
                (x, y, z) -> new Point2D.Double(x, y - z));
        g.dispose();
        Board board = game.state().board();
        int pieces = 0;
        for (Board.Seat seat : Board.Seat.values()) {
            Board.GridArea area = board.castleArea(seat);
            pieces += 2 * (int) Math.ceil(area.cols() - 2 * BoardPanel.Scenery.WALL_INSET)
                    + 2 * (int) Math.ceil(area.rows() - 2 * BoardPanel.Scenery.WALL_INSET
                    - 2 * BoardPanel.Scenery.WALL_THICKNESS);
        }
        assertEquals(1 + pieces, items.size(), "the home and the pieces of the walls");
    }
}
