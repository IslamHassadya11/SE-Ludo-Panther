package view;

import java.awt.Rectangle;
import java.awt.Component;
import javax.swing.JFrame;
import controller.PracticeController;
import model.Game;
import model.Practice;
import model.Question;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Practice screen with its controller: the question window stands on the screen, an answer marks its
 * step and the score, Skip changes the question without a step, the keys on top choose topic and level, and ten
 * answers end the round.
 */
class PracticeScreenTest {

    private static List<Question> bank() {
        List<Question> all = new ArrayList<>();
        int id = 1;
        for (Game.Level level : Game.Level.values()) {
            for (Question.Topic topic : List.of(Question.Topic.MVC, Question.Topic.AGILE)) {
                for (int i = 0; i < 6; i++) {
                    all.add(new Question(id, "Question " + id + "?", List.of("first", "second", "third", "fourth"), 1,
                            "The second.", level, topic));
                    id++;
                }
            }
        }
        return all;
    }

    private static void onScreenThread(Runnable work) throws Exception {
        SwingUtilities.invokeAndWait(work);
    }

    /**
     * An answer shows on its step and in the score and opens Next question; Skip brings another question and uses no
     * step.
     */
    @Test
    void answersMarkTheStepsAndSkipDoesNot() throws Exception {
        PracticePanel panel = new PracticePanel();
        PracticeController controller = new PracticeController(panel, () -> { });
        List<Object> seen = new ArrayList<>();
        onScreenThread(() -> {
            controller.start(bank());
            seen.add(panel.stepTexts());
            seen.add(panel.scoreText());
            seen.add(panel.card().buttons().size());
            seen.add(panel.nextKey().isEnabled());
            seen.add(panel.skipKey().isEnabled());
            Popups.Question.Card first = panel.card();
            panel.skipKey().doClick();
            seen.add(panel.card() != first);
            seen.add(panel.stepTexts().get(0));
            panel.card().buttons().get(1).doClick();
            seen.add(panel.stepTexts().get(0));
            seen.add(panel.scoreText());
            seen.add(panel.card().isRevealed());
            seen.add(panel.nextKey().isEnabled());
            seen.add(panel.skipKey().isEnabled());
            panel.nextKey().doClick();
            seen.add(panel.card().isRevealed());
            panel.card().buttons().get(0).doClick();
            seen.add(panel.stepTexts().subList(0, 3));
            seen.add(panel.scoreText());
        });
        assertAll(
                () -> assertEquals(List.of("1", "2", "3", "4", "5", "6", "7", "8", "9", "10"), seen.get(0)),
                () -> assertEquals(Assets.Texts.get("practice.score", 0, 0), seen.get(1)),
                () -> assertEquals(4, seen.get(2)),
                () -> assertEquals(false, seen.get(3), "Next question waits for an answer"),
                () -> assertEquals(true, seen.get(4)),
                () -> assertEquals(true, seen.get(5), "Skip brings another question"),
                () -> assertEquals("1", seen.get(6), "a skipped question is not a step"),
                () -> assertEquals("✓", seen.get(7)),
                () -> assertEquals(Assets.Texts.get("practice.score", 1, 0), seen.get(8)),
                () -> assertEquals(true, seen.get(9)),
                () -> assertEquals(true, seen.get(10)),
                () -> assertEquals(false, seen.get(11), "an answered question cannot be skipped"),
                () -> assertEquals(false, seen.get(12), "the next question is not answered yet"),
                () -> assertEquals(List.of("✓", "✗", "3"), seen.get(13)),
                () -> assertEquals(Assets.Texts.get("practice.score", 1, 1), seen.get(14)));
    }

    /**
     * The three keys on top are Topic, Level and My questions. A topic and a level chosen on the card of Topic or
     * Level start a round, and ten answers end the round; New round starts again.
     */
    @Test
    void theKeysChooseAndTenAnswersEndTheRound() throws Exception {
        PracticePanel panel = new PracticePanel();
        List<Object> asked = new ArrayList<>();
        PracticeController controller = new PracticeController(panel, () -> asked.add("left"));
        List<Object> seen = new ArrayList<>();
        onScreenThread(() -> {
            controller.start(bank());
            // Topic, Level and My questions. The card that Topic and Level open tells the controller what was
            // chosen; here the choice is given to it directly.
            List<AbstractButton> keys = panel.choiceKeys();
            seen.add(keys.size());
            controller.practiceChosen(Question.Topic.AGILE, Game.Level.HARD);
            for (int i = 0; i < Practice.STEPS; i++) {
                panel.card().buttons().get(1).doClick();
                panel.nextKey().doClick();
            }
            seen.add(panel.card() == null);
            seen.add(panel.nextKey().getText());
            seen.add(panel.skipKey().isEnabled());
            seen.add(panel.scoreText());
            panel.nextKey().doClick();
            seen.add(panel.card() != null);
            seen.add(panel.scoreText());
        });
        assertAll(
                () -> assertEquals(3, seen.get(0)),
                () -> assertEquals(true, seen.get(1), "after ten answers there is no question"),
                () -> assertEquals(Assets.Texts.get("practice.newRound"), seen.get(2)),
                () -> assertEquals(false, seen.get(3)),
                () -> assertEquals(Assets.Texts.get("practice.score", 10, 0), seen.get(4)),
                () -> assertEquals(true, seen.get(5), "New round brings a question again"),
                () -> assertEquals(Assets.Texts.get("practice.score", 0, 0), seen.get(6)));
    }
    /**
     * A wrong answer opens the explanations, and the card of the question then needs more height than a window of
     * 1366 by 768 has. The header card keeps its whole height and Next question stays inside the window: only the
     * card of the question is given less room, where it is drawn smaller.
     */
    @Test
    void anAnsweredQuestionNeverSqueezesTheHeaderOrCutsTheKeys() throws Exception {
        PracticePanel panel = new PracticePanel();
        PracticeController controller = new PracticeController(panel, () -> { });
        List<Question> long1 = new ArrayList<>();
        for (int id = 1; id <= 12; id++) {
            long1.add(new Question(id, "A question with enough words to take two lines on the card of the question, "
                    + "number " + id + "?", List.of("a first answer that is long enough for two lines",
                    "a second answer that is long enough for two lines", "a third answer of some length",
                    "a fourth answer of some length"), 1, "The second answer is the right one, and this explanation "
                    + "is long enough to go on to a second line under the answers.", Game.Level.EASY,
                    Question.Topic.MVC));
        }
        int[] seen = new int[6];
        onScreenThread(() -> {
            JFrame frame = new JFrame();
            frame.setUndecorated(true);
            frame.setContentPane(panel);
            frame.setSize(1366, 768);
            frame.setVisible(true);
            controller.start(long1);
            panel.card().buttons().get(0).doClick();
            frame.validate();
            frame.validate();
            Component header = panel.headerCard();
            // The place of the header in the group of the header, the question and the keys.
            seen[0] = header.getHeight();
            seen[1] = header.getPreferredSize().height;
            Rectangle next = SwingUtilities.convertRectangle(panel.nextKey().getParent(), panel.nextKey().getBounds(),
                    panel);
            seen[2] = next.y + next.height;
            seen[3] = panel.getHeight();
            Component place = panel.card();
            while (!(place.getParent() instanceof FitPane)) {
                place = place.getParent();
            }
            seen[4] = place.getParent().getHeight();
            seen[5] = panel.card().getPreferredSize().height;
            frame.dispose();
        });
        assertAll(
                () -> assertEquals(seen[1], seen[0], "the header card keeps its whole height"),
                () -> assertTrue(seen[2] <= seen[3], "Next question is inside the window: " + seen[2] + " of " + seen[3]),
                () -> assertTrue(seen[4] > 0 && seen[4] <= seen[5], "the card of the question takes the room that is left"));
    }
}
