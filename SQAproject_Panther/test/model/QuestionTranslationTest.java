package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the texts a question has in other languages when the admin writes them: what may be left empty, which
 * rules a written text follows, and that the bank keeps a question's translations exactly as they were saved.
 */
class QuestionTranslationTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    @TempDir
    Path dir;

    /**
     * A translation of some of the texts.
     */
    private static Question.Translation translation(String text, List<String> answers) {
        return new Question.Translation(text, answers, "", List.of());
    }

    /**
     * Every text of a translation may be left empty, and a written text follows the length rule of its English text.
     */
    @Test
    void aTranslationMayLeaveTextsEmpty() {
        assertTrue(Question.translationProblems(ANSWERS, translation("", List.of())).isEmpty());
        assertTrue(Question.translationProblems(ANSWERS,
                translation("¿Qué parte de MVC contiene las reglas?", List.of("Modelo", "Vista"))).isEmpty());
        assertEquals(List.of(Question.Problem.TEXT_LENGTH),
                Question.translationProblems(ANSWERS, translation("¿Qué?", List.of())));
        assertEquals(List.of(Question.Problem.TEXT_LENGTH),
                Question.translationProblems(ANSWERS, translation("x".repeat(Question.TEXT_MAX + 1), List.of())));
        assertEquals(List.of(Question.Problem.ANSWER_LENGTH), Question.translationProblems(ANSWERS,
                translation("", List.of("x".repeat(Question.ANSWER_MAX + 1)))));
        assertEquals(List.of(Question.Problem.EXPLANATION_LENGTH), Question.translationProblems(ANSWERS,
                new Question.Translation("", List.of(), "x".repeat(Question.EXPLANATION_MAX + 1), List.of())));
        assertEquals(List.of(Question.Problem.WHY_WRONG_LENGTH), Question.translationProblems(ANSWERS,
                new Question.Translation("", List.of(), "", List.of("", "x".repeat(Question.WHY_WRONG_MAX + 1)))));
    }

    /**
     * The four answers as they are shown, translated or English, must still differ.
     */
    @Test
    void theShownAnswersMustDiffer() {
        assertEquals(List.of(Question.Problem.ANSWERS_NOT_DIFFERENT),
                Question.translationProblems(ANSWERS, translation("", List.of("Vista", "vista"))));
        // The second answer is not translated, so its English text is shown next to an equal translation.
        assertEquals(List.of(Question.Problem.ANSWERS_NOT_DIFFERENT),
                Question.translationProblems(ANSWERS, translation("", List.of("View"))));
    }

    /**
     * The bank keeps the translations of a question the admin wrote exactly as they were saved: a new one is there
     * after the bank is read again, and one the admin emptied is gone even when the English texts did not change.
     */
    @Test
    void theBankKeepsTranslationsAsSaved() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Question.Translation spanish = translation("¿Una pregunta escrita por el administrador?", List.of());
        Question added = bank.add(new Question(0, "Which MVC part holds the rules of the game?", ANSWERS, 0,
                "The Model holds the rules.", Game.Level.EASY, Question.Topic.MVC, List.of(),
                Map.of("es", spanish)));
        Question reread = find(new QuestionBank(dir), added.id());
        assertEquals(Map.of("es", spanish), reread.translations());
        assertEquals("¿Una pregunta escrita por el administrador?", reread.in("es").text());
        assertEquals(added.text(), reread.in("he").text(), "Hebrew is shown in English");

        new QuestionBank(dir).update(reread.withTranslations(Map.of()));
        assertTrue(find(new QuestionBank(dir), added.id()).translations().isEmpty());
    }

    /**
     * A translation the admin empties stays empty for a question the game came with too, also after the game is
     * started again; the languages that were left alone are still there, and a translation that is written again is
     * kept.
     */
    @Test
    void anEmptiedTranslationOfABuiltInQuestionStaysEmpty() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Question first = bank.questions().get(0);
        assertTrue(first.translations().containsKey("he") && first.translations().containsKey("es"));
        Map<String, Question.Translation> withoutHebrew = new java.util.HashMap<>(first.translations());
        withoutHebrew.remove("he");
        bank.update(first.withTranslations(withoutHebrew));

        Question restarted = new QuestionBank(dir).questions().get(0);
        assertFalse(restarted.translations().containsKey("he"), "Hebrew stays empty after a restart");
        assertEquals(first.text(), restarted.in("he").text(), "and is shown in English");
        assertEquals(first.translations().get("es"), restarted.translations().get("es"));
        assertTrue(new QuestionBank(dir).questions().get(1).translations().containsKey("he"),
                "the other questions keep their Hebrew");

        Question.Translation mine = translation("שאלה שהמנהל כתב מחדש בעצמו?", List.of());
        Map<String, Question.Translation> again = new java.util.HashMap<>(restarted.translations());
        again.put("he", mine);
        new QuestionBank(dir).update(restarted.withTranslations(again));
        assertEquals(mine, new QuestionBank(dir).questions().get(0).translations().get("he"));
    }

    /**
     * @return the question with that id
     */
    private static Question find(QuestionBank bank, int id) {
        return bank.questions().stream().filter(q -> q.id() == id).findFirst().orElseThrow();
    }
}
