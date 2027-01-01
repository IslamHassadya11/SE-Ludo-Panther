package model;

import java.util.List;
import org.junit.jupiter.api.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests of the class {@link Question}: the rules a question must follow (FR-65) and the steps of an answer
 * (FR-43). Test IDs UT-Q-01 to UT-Q-12 of the tests document (iteration3_tests_Panther).
 */
class QuestionRulesTest {

    private static final String TEXT = "What is a Sprint in Scrum?";
    private static final List<String> ANSWERS = List.of("A short fixed period of work", "A daily meeting",
            "A bug report", "A test plan");
    private static final String EXPLANATION = "A Sprint is a time box of one to four weeks.";

    private static List<Question.Problem> problems(String text, List<String> answers, int correct, String explanation) {
        return Question.problems(text, answers, correct, explanation, Game.Level.EASY, Question.Topic.AGILE);
    }

    /**
     * UT-Q-01: a question that follows every rule has no problem (FR-65).
     */
    @Test
    void goodQuestionHasNoProblem() {
        assertTrue(problems(TEXT, ANSWERS, 0, EXPLANATION).isEmpty());
    }

    /**
     * UT-Q-02: a text of 9 characters is too short; 10 is enough (FR-65).
     */
    @Test
    void textOfTenCharactersIsTheMinimum() {
        assertEquals(List.of(Question.Problem.TEXT_LENGTH), problems("123456789", ANSWERS, 0, EXPLANATION));
        assertTrue(problems("1234567890", ANSWERS, 0, EXPLANATION).isEmpty());
    }

    /**
     * UT-Q-03: a text of 300 characters is accepted; 301 is too long (FR-65).
     */
    @Test
    void textOfThreeHundredCharactersIsTheMaximum() {
        assertTrue(problems("x".repeat(300), ANSWERS, 0, EXPLANATION).isEmpty());
        assertEquals(List.of(Question.Problem.TEXT_LENGTH), problems("x".repeat(301), ANSWERS, 0, EXPLANATION));
    }

    /**
     * UT-Q-04: a question needs exactly four answers (FR-65).
     */
    @Test
    void threeAnswersAreNotEnough() {
        assertTrue(problems(TEXT, ANSWERS.subList(0, 3), 0, EXPLANATION).contains(Question.Problem.ANSWER_LENGTH));
    }

    /**
     * UT-Q-05: an empty answer, or one of 101 characters, is refused (FR-65).
     */
    @Test
    void answerLengthLimits() {
        assertTrue(problems(TEXT, List.of("", "B", "C", "D"), 0, EXPLANATION).contains(Question.Problem.ANSWER_LENGTH));
        assertTrue(problems(TEXT, List.of("a".repeat(101), "B", "C", "D"), 0, EXPLANATION)
                .contains(Question.Problem.ANSWER_LENGTH));
        assertTrue(problems(TEXT, List.of("a".repeat(100), "B", "C", "D"), 0, EXPLANATION).isEmpty());
    }

    /**
     * UT-Q-06: two answers that differ only in upper and lower case are the same answer (FR-65).
     */
    @Test
    void answersMustBeDifferent() {
        assertEquals(List.of(Question.Problem.ANSWERS_NOT_DIFFERENT),
                problems(TEXT, List.of("Scrum", "scrum", "Kanban", "XP"), 0, EXPLANATION));
    }

    /**
     * UT-Q-07: the correct answer must be one of the four (FR-65).
     */
    @Test
    void correctAnswerMustBeOneOfTheFour() {
        assertEquals(List.of(Question.Problem.NO_CORRECT_ANSWER), problems(TEXT, ANSWERS, 4, EXPLANATION));
        assertEquals(List.of(Question.Problem.NO_CORRECT_ANSWER), problems(TEXT, ANSWERS, -1, EXPLANATION));
    }

    /**
     * UT-Q-08: the explanation must have 1 to 300 characters (FR-65).
     */
    @Test
    void explanationLengthLimits() {
        assertEquals(List.of(Question.Problem.EXPLANATION_LENGTH), problems(TEXT, ANSWERS, 0, " "));
        assertEquals(List.of(Question.Problem.EXPLANATION_LENGTH), problems(TEXT, ANSWERS, 0, "e".repeat(301)));
    }

    /**
     * UT-Q-09: a question needs a level and a topic (FR-65).
     */
    @Test
    void levelAndTopicAreNeeded() {
        List<Question.Problem> found = Question.problems(TEXT, ANSWERS, 0, EXPLANATION, null, null);
        assertEquals(List.of(Question.Problem.NO_LEVEL, Question.Problem.NO_TOPIC), found);
    }

    /**
     * UT-Q-10: a question that breaks a rule cannot be created (FR-65).
     */
    @Test
    void invalidQuestionCannotBeCreated() {
        assertThrows(IllegalArgumentException.class, () -> new Question(1, "short", ANSWERS, 0, EXPLANATION,
                Game.Level.EASY, Question.Topic.AGILE));
    }

    /**
     * UT-Q-11: a right or wrong answer moves 1, 2 or 3 steps for an easy, medium or hard question (FR-43).
     */
    @Test
    void stepsFollowTheLevel() {
        int[] expected = {1, 2, 3};
        Game.Level[] levels = {Game.Level.EASY, Game.Level.MEDIUM, Game.Level.HARD};
        for (int i = 0; i < 3; i++) {
            Question q = new Question(1, TEXT, ANSWERS, 0, EXPLANATION, levels[i], Question.Topic.AGILE);
            assertEquals(expected[i], q.steps(), levels[i].name());
        }
    }

    /**
     * UT-Q-12: spaces around the text and answers are removed, and the correct answer is the marked one (FR-65).
     */
    @Test
    void spacesAreRemovedAndCorrectAnswerIsKept() {
        Question q = new Question(1, "  " + TEXT + "  ", List.of(" A ", "B", "C", "D"), 2, EXPLANATION,
                Game.Level.MEDIUM, Question.Topic.MVC);
        assertEquals(TEXT, q.text());
        assertEquals("A", q.answers().get(0));
        assertEquals("C", q.correctAnswer());
    }
}
