package view;

import model.Game;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import javax.swing.JScrollBar;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the side panel of the game screen in windows of different heights: it never scrolls and has no pages.
 * In a high window the dice stand above the Roll button and every part shows; in a low window the dice stand
 * beside the button; in the smallest window the game actions and the music bar leave and the turn order stays.
 */
class GameScreenSmallWindowTest {

    private static GamePanel screenIn(int width, int height) {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.MEDIUM);
        GamePanel screen = new GamePanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(width, height);
        screen.bind(game.state(), 1);
        try {
            // On the Swing thread, so no timer of the screen changes its parts in the middle of the layout. Twice:
            // the first time the side panel puts the dice in their place, the second time everything stands.
            SwingUtilities.invokeAndWait(() -> {
                layOut(frame);
                layOut(frame);
            });
        } catch (InterruptedException | java.lang.reflect.InvocationTargetException e) {
            throw new IllegalStateException(e);
        }
        return screen;
    }

    /** Lays out a component and everything in it (a window that is not shown does not do it by itself). */
    private static void layOut(Component c) {
        c.doLayout();
        if (c instanceof Container container) {
            for (Component child : container.getComponents()) {
                layOut(child);
            }
        }
    }

    /**
     * In a high window the dice stand above the Roll button and the game actions, the turn order and the music bar
     * all show.
     */
    @Test
    void aHighWindowShowsEverythingWithTheDiceAboveTheButton() {
        GamePanel screen = screenIn(1920, 1040);
        assertAll(
                () -> assertFalse(screen.diceBeside()),
                () -> assertEquals(List.of("log", "turnOrder", "music"), screen.lowerPart().shown()));
    }

    /**
     * In a window of 1280 by 720 the dice stand beside the Roll button, so the game actions, the turn order and
     * the music bar still show, with no pages and no scroll bar.
     */
    @Test
    void aLowWindowPutsTheDiceBesideTheButton() {
        GamePanel screen = screenIn(1280, 720);
        long scrollBars = ComponentFinder.find(screen, JScrollBar.class).stream().filter(JScrollBar::isShowing).count();
        long pagers = ComponentFinder.find(screen.lowerPart(), PlayerParts.Pager.class).size();
        assertAll(
                () -> assertTrue(screen.diceBeside()),
                () -> assertEquals(List.of("log", "turnOrder", "music"), screen.lowerPart().shown()),
                () -> assertEquals(0, scrollBars),
                () -> assertEquals(0, pagers));
    }

    /**
     * In the smallest window the game allows, 1024 by 640, the turn order stays whole and the game actions keep their
     * place above it; the music bar gives its room to them.
     */
    @Test
    void theSmallestWindowKeepsTheTurnOrder() {
        GamePanel screen = screenIn(1024, 640);
        assertAll(
                () -> assertTrue(screen.diceBeside()),
                () -> assertTrue(screen.lowerPart().shown().contains("turnOrder")),
                () -> assertFalse(screen.lowerPart().shown().contains("music")));
    }
}
