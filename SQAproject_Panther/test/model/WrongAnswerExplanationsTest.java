package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the explanations of wrong answers (FR-44, FR-65): one per wrong answer, none for the correct answer, at most
 * 300 characters, written for every question the game comes with, kept in the bank file, and added to an older bank
 * file.
 */
class WrongAnswerExplanationsTest {

    @TempDir
    Path dir;

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    /**
     * The correct answer never has a "why it is wrong", even if one is given.
     */
    @Test
    void correctAnswerHasNoWhyWrong() {
        Question q = new Question(1, "Which MVC part holds the rules?", ANSWERS, 2, "The Model.", Game.Level.EASY,
                Question.Topic.MVC, List.of("a", "b", "c", "d"));
        assertEquals("", q.whyWrong(2));
        assertEquals("a", q.whyWrong(0));
        assertEquals(List.of("a", "b", "", "d"), q.whyWrong());
    }

    /**
     * Missing, short and null explanations become empty entries, one per answer; spaces at the ends are removed.
     */
    @Test
    void explanationsAreOnePerAnswer() {
        Question q = new Question(1, "Which MVC part holds the rules?", ANSWERS, 0, "The Model.", Game.Level.EASY,
                Question.Topic.MVC, Arrays.asList(null, "  draws  "));
        assertEquals(List.of("", "draws", "", ""), q.whyWrong());
        assertEquals("", q.whyWrong(-1));
        assertEquals("", q.whyWrong(4));
        assertFalse(q.explainsEveryWrongAnswer());
        Question old = new Question(1, "Which MVC part holds the rules?", ANSWERS, 0, "The Model.", Game.Level.EASY,
                Question.Topic.MVC);
        assertEquals(List.of("", "", "", ""), old.whyWrong());
    }

    /**
     * 300 characters are allowed, 301 are not (boundary values).
     */
    @Test
    void lengthLimitIs300() {
        String ok = "x".repeat(Question.WHY_WRONG_MAX);
        String tooLong = "x".repeat(Question.WHY_WRONG_MAX + 1);
        assertTrue(Question.problems("Which MVC part holds the rules?", ANSWERS, 0, "The Model.", Game.Level.EASY,
                Question.Topic.MVC, List.of("", ok, "", "")).isEmpty());
        assertTrue(Question.problems("Which MVC part holds the rules?", ANSWERS, 0, "The Model.", Game.Level.EASY,
                Question.Topic.MVC, List.of("", tooLong, "", "")).contains(Question.Problem.WHY_WRONG_LENGTH));
        assertTrue(Question.problems("Which MVC part holds the rules?", ANSWERS, 0, "The Model.", Game.Level.EASY,
                Question.Topic.MVC, List.of(tooLong, "", "", "")).isEmpty(), "the correct answer's entry is not checked");
        assertThrows(IllegalArgumentException.class, () -> new Question(1, "Which MVC part holds the rules?", ANSWERS,
                0, "The Model.", Game.Level.EASY, Question.Topic.MVC, List.of("", tooLong, "", "")));
    }

    /**
     * Every question the game comes with explains every wrong answer, within the limit.
     */
    @Test
    void everyDefaultQuestionExplainsEveryWrongAnswer() {
        List<Question> defaults = QuestionBank.DefaultQuestions.all();
        assertEquals(85, defaults.size());
        for (Question q : defaults) {
            assertTrue(q.explainsEveryWrongAnswer(), "question " + q.id());
            assertEquals("", q.whyWrong(q.correctIndex()));
            for (String why : q.whyWrong()) {
                assertTrue(why.length() <= Question.WHY_WRONG_MAX, "question " + q.id());
            }
        }
    }

    /**
     * The explanations stay the same after an edit is saved and the bank is read again.
     */
    @Test
    void bankFileKeepsTheExplanations() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Question first = bank.questions().get(0);
        Question changed = first.withWhyWrong(List.of("w0", "w1", "w2", "w3"));
        bank.update(changed);
        Question reread = new QuestionBank(dir).questions().get(0);
        assertEquals(changed.whyWrong(), reread.whyWrong());
    }

    /**
     * An encrypted bank file written without explanations is moved into the database, and gets the explanations
     * for the questions the game came with; a question the admin changed keeps what it has.
     */
    @Test
    void olderBankFileGetsTheExplanations() throws IOException {
        List<Question> old = new ArrayList<>();
        for (Question q : QuestionBank.DefaultQuestions.all()) {
            old.add(q.withWhyWrong(List.of()));
        }
        Question edited = old.get(1);
        old.set(1, new Question(edited.id(), edited.text(), List.of("A", "B", "C", "D"), 0, "Changed.",
                edited.level(), edited.topic()));
        new QuestionFileCreator.Encrypted(dir.resolve("questions.key")).save(dir.resolve("questions.dat"), old);
        QuestionBank bank = new QuestionBank(dir);
        assertTrue(bank.isAvailable());
        assertTrue(bank.questions().get(0).explainsEveryWrongAnswer());
        assertFalse(bank.questions().get(1).explainsEveryWrongAnswer(), "the admin's own question is not changed");
        Question saved = new QuestionFileCreator.Database(dir.resolve("questions.key"))
                .load(dir.resolve("questions-db")).questions().get(0);
        assertTrue(saved.explainsEveryWrongAnswer(), "the database was saved with the explanations");
    }
}
