package view;

import model.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the question window after an answer (FR-44):
 * <ul>
 *     <li>the correct answer is marked as correct and the player's wrong answer as wrong; the others fade;</li>
 *     <li>under the player's wrong answer a short note says why it is wrong;</li>
 *     <li>under all the answers the box shows the correct answer and why it is right.</li>
 * </ul>
 */
class AnswerFeedbackTest {

    private static final Question QUESTION = new Question(1, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model keeps the rules.", Game.Level.EASY,
            Question.Topic.MVC, List.of("", "The View only shows the data.", "", "A router is not part of MVC."));

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * A player of a game, for the answers.
     */
    private static Player player() {
        Board board = Board.build(Game.Level.EASY, new SplittableRandom(1));
        Game game = new Game(Game.Level.EASY, board, List.of(new Player.Setup("Islam", Player.Color.PRESETS.get(0)),
                new Player.Setup("Rami", Player.Color.PRESETS.get(2))), () -> Dice.Roll.stepOnly(1),
                new SplittableRandom(2), Clock.systemUTC());
        return game.players().get(0);
    }

    /**
     * @return the answer of choice {@code index}
     */
    private static Game.Answer answer(int index) {
        return new Game.Answer(player(), QUESTION, index, index == QUESTION.correctIndex());
    }

    /**
     * After a wrong answer the correct answer is marked correct, the chosen one wrong and the other two fade.
     */
    @Test
    void wrongAnswerMarksCorrectAndWrong() {
        Game.Answer wrong = answer(1);
        assertEquals(Popups.Question.AnswerButton.RIGHT, Popups.Question.resultOf(0, wrong));
        assertEquals(Popups.Question.AnswerButton.WRONG, Popups.Question.resultOf(1, wrong));
        assertEquals(Popups.Question.AnswerButton.OTHER, Popups.Question.resultOf(2, wrong));
        assertEquals(Popups.Question.AnswerButton.OTHER, Popups.Question.resultOf(3, wrong));
    }

    /**
     * After a right answer only that answer is marked; nothing is marked wrong.
     */
    @Test
    void rightAnswerMarksOnlyTheCorrectOne() {
        Game.Answer right = answer(0);
        assertEquals(Popups.Question.AnswerButton.RIGHT, Popups.Question.resultOf(0, right));
        for (int i = 1; i < 4; i++) {
            assertEquals(Popups.Question.AnswerButton.OTHER, Popups.Question.resultOf(i, right));
        }
    }

    /**
     * The answer buttons carry the words of their mark: "CORRECT" and "YOUR ANSWER"; faded answers have none.
     */
    @Test
    void answerButtonsShowTheirMarks() {
        Popups.Question.AnswerButton correct = new Popups.Question.AnswerButton("A.  Model");
        Popups.Question.AnswerButton chosen = new Popups.Question.AnswerButton("B.  View");
        Popups.Question.AnswerButton other = new Popups.Question.AnswerButton("C.  Controller");
        assertEquals(Popups.Question.AnswerButton.NONE, correct.result());
        assertEquals("", correct.markText(), "no mark before the answer");
        correct.showResult(Popups.Question.AnswerButton.RIGHT);
        chosen.showResult(Popups.Question.AnswerButton.WRONG);
        other.showResult(Popups.Question.AnswerButton.OTHER);
        assertEquals(Assets.Texts.get("question.mark.correct"), correct.markText());
        assertEquals(Assets.Texts.get("question.mark.wrong"), chosen.markText());
        assertEquals("", other.markText());
        assertEquals(Popups.Question.AnswerButton.WRONG, chosen.result());
        assertEquals("A.  Model", correct.getAccessibleContext().getAccessibleName(), "the answer keeps its name");
    }

    /**
     * Under the wrong answer: why exactly that answer is wrong.
     */
    @Test
    void noteUnderTheWrongAnswerSaysWhy() {
        assertEquals("Why \"View\" is wrong: The View only shows the data.", Popups.Question.whyWrongNote(answer(1)));
        assertEquals("Why \"Router\" is wrong: A router is not part of MVC.", Popups.Question.whyWrongNote(answer(3)));
    }

    /**
     * A wrong answer the admin did not explain still gets a short note.
     */
    @Test
    void unexplainedWrongAnswerStillGetsANote() {
        assertEquals("\"Controller\" is not the right answer here.", Popups.Question.whyWrongNote(answer(2)));
    }

    /**
     * A right answer has no note under it.
     */
    @Test
    void rightAnswerHasNoNote() {
        assertEquals("", Popups.Question.whyWrongNote(answer(0)));
    }

    /**
     * The note component is hidden until a wrong answer is chosen, then shows its text.
     */
    @Test
    void noteComponentAppearsOnlyWhenShown() {
        Popups.Question.WhyWrongNote note = new Popups.Question.WhyWrongNote();
        assertFalse(note.isVisible());
        note.show(Popups.Question.whyWrongNote(answer(1)));
        assertTrue(note.isVisible());
        assertTrue(note.text().contains("The View only shows the data."));
    }

    /**
     * Under all the answers: whether it was right, the correct answer and why it is right; the "why wrong" is not
     * repeated there, it stands under the wrong answer.
     */
    @Test
    void boxUnderTheAnswersExplainsTheCorrectAnswer() {
        String text = Popups.Question.feedback(answer(1));
        int verdict = text.indexOf("Not quite, Islam.");
        int correct = text.indexOf("Correct answer: Model");
        int why = text.indexOf("Why: The Model keeps the rules.");
        assertTrue(verdict >= 0 && correct > verdict && why > correct, text);
        assertFalse(text.contains("The View only shows the data."), text);
    }

    /**
     * A right answer explains why it is right too.
     */
    @Test
    void rightAnswerExplainsItself() {
        String text = Popups.Question.feedback(answer(0));
        assertTrue(text.startsWith("Right, Islam!"), text);
        assertTrue(text.contains("The Model keeps the rules."));
    }

    /**
     * In Russian the marks, the note and the box are shown in Russian.
     */
    @Test
    void feedbackInRussian() {
        Assets.Texts.setLanguage(Assets.Texts.Language.RUSSIAN);
        assertEquals("Почему «Router» неверно: A router is not part of MVC.", Popups.Question.whyWrongNote(answer(3)));
        assertTrue(Popups.Question.feedback(answer(3)).contains("Правильный ответ: Model"));
        Popups.Question.AnswerButton chosen = new Popups.Question.AnswerButton("D.  Router");
        chosen.showResult(Popups.Question.AnswerButton.WRONG);
        assertEquals("ВАШ ОТВЕТ", chosen.markText());
    }

    /**
     * Every language has its own words for the marks.
     */
    @Test
    void marksInEveryLanguage() {
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            assertNotEquals("question.mark.correct", Assets.Texts.get("question.mark.correct"), language.name());
            assertNotEquals(Assets.Texts.get("question.mark.correct"), Assets.Texts.get("question.mark.wrong"));
        }
    }
}
