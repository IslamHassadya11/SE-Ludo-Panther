package view;

import model.Game;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JFrame;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the views of the board and of looking around in the 3D view. The game screen has two view keys, 2D and
 * 3D. Looking around: dragging the 3D board turns it around its middle and moves the eye up and down, the wheel is
 * the zoom keys, a double click puts the view back, and a drag is no click.
 */
class LookAroundViewTest {

    /**
     * The game screen has the view keys 2D and 3D and no other: 3D shows the board raised and is painted without
     * a problem, 2D shows it flat again.
     */
    @Test
    void theGameScreenHasTheViewKeys2DAnd3D() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        GamePanel screen = new GamePanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
        frame.validate();
        screen.bind(game.state(), 1);
        ComponentFinder.button(screen, "3D").doClick();
        BoardPanel.ViewMode raised = screen.boardPanel().viewMode();
        BufferedImage picture = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        ComponentFinder.button(screen, "2D").doClick();
        BoardPanel.ViewMode flat = screen.boardPanel().viewMode();
        long followKeys = ComponentFinder.find(screen, AbstractButton.class).stream()
                .filter(key -> "Follow".equals(key.getText())).count();
        assertAll(
                () -> assertEquals(BoardPanel.ViewMode.RAISED, raised),
                () -> assertEquals(BoardPanel.ViewMode.FLAT, flat),
                () -> assertEquals(2, BoardPanel.ViewMode.values().length),
                () -> assertEquals(0, followKeys));
    }

    /**
     * Looking around in the 3D view: a turn moves a corner of the board on the screen while the middle of the board
     * keeps its place, a point of the screen still leads back to its place on the board, a higher eye sees the far
     * side lower in the picture, the eye stops at a low and at a nearly top view, and the view goes back to the
     * agreed picture.
     */
    @Test
    void theCameraOfThe3DViewLooksAround() {
        BoardPanel.Camera camera = new BoardPanel.Camera();
        camera.setBoard(15, 15, 0.5);
        camera.setRaised(true);
        camera.fitToPanel(900, 700);
        Point2D middle = camera.project(7.5, 7.5, 0);
        Point2D corner = camera.project(0, 15, 0);
        Point2D far = camera.project(7.5, 0, 0);
        boolean freeAtFirst = camera.isLookFree();
        camera.look(Math.toRadians(90), 0);
        camera.fitToPanel(900, 700);
        Point2D middleTurned = camera.project(7.5, 7.5, 0);
        Point2D cornerTurned = camera.project(0, 15, 0);
        Point2D seen = camera.project(3, 11, 0);
        double[] back = camera.onBoard(seen.getX(), seen.getY());
        boolean nearSideNow = camera.depth(0, 7.5) != camera.depth(15, 7.5);
        camera.look(Math.toRadians(-90), Math.toRadians(20));
        camera.fitToPanel(900, 700);
        Point2D farFromAbove = camera.project(7.5, 0, 0);
        camera.look(0, Math.toRadians(500));
        camera.fitToPanel(900, 700);
        double top = camera.project(7.5, 0, 0).getY();
        camera.look(0, Math.toRadians(-500));
        camera.fitToPanel(900, 700);
        Point2D lowFar = camera.project(7.5, 0, 0);
        Point2D lowNear = camera.project(7.5, 15, 0);
        boolean free = camera.isLookFree();
        camera.resetLook();
        camera.fitToPanel(900, 700);
        Point2D cornerAgain = camera.project(0, 15, 0);
        assertAll(
                () -> assertFalse(freeAtFirst),
                () -> assertEquals(middle.getX(), middleTurned.getX(), 1e-6, "the middle keeps its place"),
                () -> assertEquals(middle.getY(), middleTurned.getY(), 1e-6),
                () -> assertTrue(corner.distance(cornerTurned) > 100, "a quarter turn moves the corner"),
                () -> assertEquals(3, back[0], 1e-6),
                () -> assertEquals(11, back[1], 1e-6),
                () -> assertTrue(nearSideNow, "after a quarter turn a side of the board is the near one"),
                () -> assertTrue(farFromAbove.getY() < far.getY(), "from higher the far side is further up"),
                () -> assertTrue(top < farFromAbove.getY(), "the eye rises further, and stops before the top view"),
                () -> assertTrue(lowFar.getY() < lowNear.getY(), "from low the far side is still above the near"),
                () -> assertTrue(lowNear.getY() - lowFar.getY() < 400, "from low the board is seen flat"),
                () -> assertTrue(free),
                () -> assertFalse(camera.isLookFree()),
                () -> assertEquals(corner.getX(), cornerAgain.getX(), 1e-6, "back as in the agreed picture"),
                () -> assertEquals(corner.getY(), cornerAgain.getY(), 1e-6));
    }

    private static java.awt.event.MouseEvent mouse(BoardPanel board, int kind, int x, int y, int clicks) {
        boolean down = kind != java.awt.event.MouseEvent.MOUSE_RELEASED;
        return new java.awt.event.MouseEvent(board, kind, System.currentTimeMillis(),
                down ? java.awt.event.InputEvent.BUTTON1_DOWN_MASK : 0, x, y, clicks, false,
                java.awt.event.MouseEvent.BUTTON1);
    }

    /**
     * On the board: dragging the 3D view turns it and is no click on a square; a double click puts it back with the
     * whole board; the wheel comes nearer and goes further like the zoom keys; the flat board is not turned.
     */
    @Test
    void draggingThe3DBoardLooksAround() {
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        BoardPanel board = new BoardPanel();
        board.setGame(game.state());
        board.setSize(900, 700);
        board.setViewMode(BoardPanel.ViewMode.RAISED);
        BufferedImage picture = new BufferedImage(900, 700, BufferedImage.TYPE_INT_RGB);
        board.paint(picture.getGraphics());
        boolean freeAtFirst = board.camera().isLookFree();
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_PRESSED, 30, 30, 1));
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_DRAGGED, 130, 60, 0));
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_RELEASED, 130, 60, 1));
        double turned = board.camera().orbit();
        assertDoesNotThrow(() -> board.paint(picture.getGraphics()));
        double zoomBefore = board.camera().zoom();
        board.dispatchEvent(new java.awt.event.MouseWheelEvent(board, java.awt.event.MouseEvent.MOUSE_WHEEL,
                System.currentTimeMillis(), 0, 400, 300, 0, false,
                java.awt.event.MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, -1));
        double nearer = board.camera().zoom();
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_PRESSED, 30, 30, 2));
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_RELEASED, 30, 30, 2));
        boolean freeAfterDoubleClick = board.camera().isLookFree();
        double zoomAfter = board.camera().zoom();
        board.setViewMode(BoardPanel.ViewMode.FLAT);
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_PRESSED, 30, 30, 1));
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_DRAGGED, 230, 30, 0));
        board.dispatchEvent(mouse(board, java.awt.event.MouseEvent.MOUSE_RELEASED, 230, 30, 1));
        assertAll(
                () -> assertFalse(freeAtFirst),
                () -> assertEquals(100 * 0.008, turned, 1e-9, "a hundred pixels sideways"),
                () -> assertTrue(nearer > zoomBefore, "the wheel away from the player comes nearer"),
                () -> assertFalse(freeAfterDoubleClick, "a double click puts the view back"),
                () -> assertEquals(1, zoomAfter, 1e-9, "with the whole board"),
                () -> assertFalse(board.camera().isLookFree(), "the flat board is not turned"));
    }
}
