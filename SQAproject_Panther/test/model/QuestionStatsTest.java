package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the question statistics: counting, the most common mistake, the totals per topic, and the file.
 */
class QuestionStatsTest {

    @TempDir
    Path dir;

    private static Question question(int id, String text, Question.Topic topic) {
        return new Question(id, text, List.of("one", "two", "three", "four"), 1, "Because.", Game.Level.EASY, topic);
    }

    private final Question agile = question(1, "A question about agile?", Question.Topic.AGILE);
    private final Question mvc = question(2, "A question about MVC?", Question.Topic.MVC);

    /**
     * Right and wrong answers are counted per question; the wrong answer that was chosen most is the common mistake.
     */
    @Test
    void countsAnswersAndTheCommonMistake() {
        QuestionStats stats = new QuestionStats(dir);
        for (int choice : new int[]{1, 3, 3, 0}) {
            assertTrue(stats.record(agile, choice));
        }
        QuestionStats.Result result = stats.results(List.of(agile)).get(0);
        assertEquals(List.of(1, 1, 0, 2), result.picks());
        assertEquals(4, result.answered());
        assertEquals(1, result.right());
        assertEquals(25, result.percentRight());
        assertEquals(3, result.commonMistake());
        assertFalse(stats.record(agile, 4), "there is no fifth answer");
    }

    /**
     * A question nobody answered has no share of right answers and no common mistake, and its topic is left out.
     */
    @Test
    void anUnansweredQuestionHasNoShare() {
        QuestionStats stats = new QuestionStats(dir);
        stats.record(mvc, 1);
        List<QuestionStats.Result> results = stats.results(List.of(agile, mvc));
        assertEquals(-1, results.get(0).percentRight());
        assertEquals(-1, results.get(0).commonMistake());
        assertEquals(-1, results.get(1).commonMistake(), "it was only answered right");
        assertEquals(Map.of(Question.Topic.MVC, new QuestionStats.Total(1, 1)), QuestionStats.byTopic(results));
        assertEquals(new QuestionStats.Total(1, 1), QuestionStats.total(results));
    }

    /**
     * The statistics are still there after a restart, also when the question got another number; a question whose answers
     * were edited starts from zero.
     */
    @Test
    void survivesARestartAndANewNumber() {
        new QuestionStats(dir).record(agile, 1);
        QuestionStats again = new QuestionStats(dir);
        assertEquals(1, again.results(List.of(agile.withId(77))).get(0).answered());
        Question edited = new Question(1, agile.text(), List.of("one", "two", "three", "five"), 1, "Because.",
                Game.Level.EASY, Question.Topic.AGILE);
        assertEquals(0, again.results(List.of(edited)).get(0).answered());
    }

    /**
     * The file tells nothing outside the game, and a changed file is not trusted.
     */
    @Test
    void theFileIsEncryptedAndChecked() throws IOException {
        QuestionStats stats = new QuestionStats(dir);
        stats.record(agile, 1);
        Path file = dir.resolve(QuestionStats.FILE);
        byte[] bytes = Files.readAllBytes(file);
        assertFalse(new String(bytes, StandardCharsets.ISO_8859_1).contains("agile"));
        bytes[bytes.length - 1] ^= 1;
        Files.write(file, bytes);
        assertEquals(0, new QuestionStats(dir).results(List.of(agile)).get(0).answered());
    }
}
