package view;

import model.ComputerPlayer;
import model.DailyChallenge;
import model.Game;
import model.Player;
import model.QuestionBank;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import java.awt.Color;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Daily challenge screen and of the ghost on the board: the screen shows the task, the ghost, the days
 * in a row and the best tries of the day; only today can be played; its keys reach the listener; and the board keeps
 * the square the ghost floats over and paints with it.
 */
class DailyChallengePanelTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 27);

    private static Game game() {
        return DailyChallenge.build(DAY, new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Rival", Player.Color.PRESETS.get(3), ComputerPlayer.Skill.MEDIUM),
                QuestionBank.startingQuestions());
    }

    /**
     * The screen shows what it was given, Yesterday has no Play key, a result line comes and goes, and the three
     * keys reach the listener.
     */
    @Test
    void theScreenShowsTheDayAndItsKeysReachTheListener() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        DailyChallengePanel screen = new DailyChallengePanel();
        List<String> heard = new ArrayList<>();
        screen.setListener(new DailyChallengePanel.Listener() {
            @Override
            public void challengeClosed() {
                heard.add("closed");
            }

            @Override
            public void challengeDayChosen(boolean today) {
                heard.add(today ? "today" : "yesterday");
            }

            @Override
            public void challengePlayRequested() {
                heard.add("play");
            }
        });
        screen.show(DAY, true, game().state(), 9, List.of(false, false, true, true, true, true, true), 5,
                List.of(new DailyChallengePanel.Row("Rami", 8), new DailyChallengePanel.Row("Islam", 9),
                        new DailyChallengePanel.Row("Fahid", 10), new DailyChallengePanel.Row("Ghazal", 11)), "");
        List<String> today = screen.shownWords();
        int marked = screen.daysMarked();
        boolean playToday = ComponentFinder.named(screen, "challengePlay").isVisible();
        String noResult = screen.resultText();
        screen.showResult("Challenge done!", true);
        String result = screen.resultText();
        screen.showResult(null, true);
        String gone = screen.resultText();
        ComponentFinder.named(screen, "challengePlay").doClick();
        ComponentFinder.named(screen, "challengeYesterday").doClick();
        ComponentFinder.named(screen, "challengeToday").doClick();

        screen.show(DAY.minusDays(1), false, game().state(), -1, List.of(false, false, false, false, false, false,
                false), 1, List.of(), "Log in to be on this list and to get the coins.");
        List<String> yesterday = screen.shownWords();
        boolean playYesterday = ComponentFinder.named(screen, "challengePlay").isVisible();
        assertAll(
                () -> assertTrue(today.contains("BRING TWO PANTHERS HOME IN 12 ROLLS"), today.toString()),
                () -> assertTrue(today.contains("Medium board. Every question you answer right saves a roll.")),
                () -> assertTrue(today.contains("9 ROLLS")),
                () -> assertTrue(today.contains("5 days in a row")),
                () -> assertTrue(today.contains("Rami 8") && today.contains("Islam 9") && today.contains("Fahid 10")),
                () -> assertFalse(today.contains("Ghazal 11"), "three tries are listed"),
                () -> assertEquals(5, marked),
                () -> assertTrue(playToday),
                () -> assertEquals("", noResult),
                () -> assertEquals("Challenge done!", result),
                () -> assertEquals("", gone),
                () -> assertEquals(List.of("play", "yesterday", "today"), heard),
                () -> assertTrue(yesterday.contains("NO GHOST YET"), yesterday.toString()),
                () -> assertTrue(yesterday.contains("1 day in a row")),
                () -> assertTrue(yesterday.contains("Log in to be on this list and to get the coins.")),
                () -> assertFalse(playYesterday, "only today can be played"));
    }

    /**
     * The board keeps the square of the ghost, paints with it in both views, and the game screen without the
     * challenge has no ghost and no line in the top bar.
     */
    @Test
    void theGhostFloatsOverItsSquare() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Game game = game();
        GamePanel screen = new GamePanel();
        JFrame frame = new JFrame();
        frame.setContentPane(screen);
        frame.setSize(1280, 720);
        frame.validate();
        screen.bind(game.state(), 1);
        screen.setChallenge(true);
        model.Piece piece = game.players().get(0).pieces().get(0);
        model.Square square = piece.path().get(piece.progress() + 3);
        screen.boardPanel().setGhost(square, Color.GREEN);
        screen.setTopNote("Ghost: your best: 9 rolls. You: roll 1");
        model.Square kept = screen.boardPanel().ghostSquare();
        String note = screen.topNote();
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(1280, 720,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        screen.setBoardView(BoardPanel.ViewMode.RAISED);
        assertDoesNotThrow(() -> frame.paint(picture.getGraphics()));
        screen.setChallenge(false);
        assertAll(
                () -> assertSame(square, kept),
                () -> assertEquals("Ghost: your best: 9 rolls. You: roll 1", note),
                () -> assertNull(screen.boardPanel().ghostSquare(), "the ghost leaves with the challenge"),
                () -> assertNull(screen.topNote()));
    }
}
