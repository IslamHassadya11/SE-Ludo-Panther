package view;

import model.Game;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of REMATCH on the victory screen after an online match: the key counts the seconds down, the line under it
 * says how many players are ready, and both go when the rematch is no longer offered.
 */
class RematchTimerTest {

    @Test
    void rematchCountsDownAndSaysHowManyAreReady() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = AllScreensTest.testGame(Game.Level.EASY);
        GameOverPanel screen = new GameOverPanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1440, 900);
        frame.validate();
        screen.showResult(game.state());
        List<String> hidden = screen.rematchWords();
        screen.setRematchOffered(true);
        List<String> local = screen.rematchWords();
        screen.showRematchTimer(20, 1, 4);
        List<String> atStart = screen.rematchWords();
        screen.showRematchTimer(7, 3, 4);
        List<String> later = screen.rematchWords();
        BufferedImage picture = new BufferedImage(1440, 900, BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        screen.setRematchOffered(false);
        List<String> over = screen.rematchWords();
        screen.setRematchOffered(true);
        List<String> again = screen.rematchWords();
        assertAll(
                () -> assertEquals(List.of(), hidden),
                () -> assertEquals(List.of("Rematch", ""), local, "a match at one computer has no countdown"),
                () -> assertEquals(List.of("Rematch 0:20", "1 of 4 players ready"), atStart),
                () -> assertEquals(List.of("Rematch 0:07", "3 of 4 players ready"), later),
                () -> assertEquals(List.of(), over),
                () -> assertEquals(List.of("Rematch", ""), again, "the countdown does not come back by itself"));
    }
}
