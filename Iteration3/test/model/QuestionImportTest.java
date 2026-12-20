package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of importing and exporting questions in the question bank (FR-65–68): what an import will do, adding and
 * replacing, duplicates, the minimum of questions, saving, and exporting.
 */
class QuestionImportTest {

    @TempDir
    Path dir;

    /**
     * Exporting the bank and importing the file again adds nothing: every question is a duplicate.
     */
    @Test
    void exportThenImportAddsNothing() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Path file = dir.resolve("export.csv");
        bank.export(new QuestionFileCreator.Csv(), file);
        List<Question> read = new QuestionFileCreator.Csv().load(file).questions();
        assertEquals(bank.questions().size(), read.size());
        QuestionBank.ImportPlan plan = bank.planImport(read, QuestionBank.ImportMode.ADD);
        assertTrue(plan.toAdd().isEmpty());
        assertEquals(read.size(), plan.duplicates());
    }

    /**
     * Adding gives new questions the next free ids and saves them, so they are there after a restart.
     */
    @Test
    void addingSavesNewQuestionsWithNextIds() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        int before = bank.questions().size();
        int maxId = bank.questions().stream().mapToInt(Question::id).max().orElseThrow();
        List<Question> incoming = List.of(question("A brand new question about Scrum?", Game.Level.EASY),
                question("Another brand new question about MVC?", Game.Level.HARD));
        int added = bank.importQuestions(bank.planImport(incoming, QuestionBank.ImportMode.ADD));
        assertEquals(2, added);
        assertEquals(before + 2, bank.questions().size());
        assertEquals(maxId + 2, bank.questions().stream().mapToInt(Question::id).max().orElseThrow());
        assertEquals(before + 2, new QuestionBank(dir).questions().size(), "saved at once (FR-68)");
    }

    /**
     * A question repeated in the file, or already in the bank in another letter case, is added only once.
     */
    @Test
    void duplicatesAreSkipped() {
        QuestionBank bank = new QuestionBank(dir);
        String existing = bank.questions().get(0).text();
        List<Question> incoming = List.of(question("A brand new question about Scrum?", Game.Level.EASY),
                question("  a BRAND new question about scrum?  ", Game.Level.EASY),
                question(existing.toUpperCase(), Game.Level.EASY));
        QuestionBank.ImportPlan plan = bank.planImport(incoming, QuestionBank.ImportMode.ADD);
        assertEquals(1, plan.toAdd().size());
        assertEquals(2, plan.duplicates());
    }

    /**
     * Replacing numbers the new bank from 1, and is allowed with at least 30 questions and 10 of each difficulty.
     */
    @Test
    void replacingRenumbersTheBank() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        List<Question> incoming = questions(10, 10, 10);
        QuestionBank.ImportPlan plan = bank.planImport(incoming, QuestionBank.ImportMode.REPLACE);
        assertEquals(QuestionBank.DeleteCheck.ALLOWED, plan.allowed());
        assertEquals(30, bank.importQuestions(plan));
        assertEquals(30, bank.questions().size());
        assertEquals(1, bank.questions().get(0).id());
        assertEquals(30, bank.questions().get(29).id());
    }

    /**
     * Replacing is refused with 29 questions, or with 9 of one difficulty, and the bank stays as it was (FR-67).
     */
    @Test
    void replacingBelowTheMinimumIsRefused() {
        QuestionBank bank = new QuestionBank(dir);
        int before = bank.questions().size();
        QuestionBank.ImportPlan tooFew = bank.planImport(questions(10, 10, 9), QuestionBank.ImportMode.REPLACE);
        assertEquals(QuestionBank.DeleteCheck.TOO_FEW_TOTAL, tooFew.allowed());
        QuestionBank.ImportPlan tooFewHard = bank.planImport(questions(11, 11, 9), QuestionBank.ImportMode.REPLACE);
        assertEquals(QuestionBank.DeleteCheck.TOO_FEW_AT_LEVEL, tooFewHard.allowed());
        assertThrows(IllegalStateException.class, () -> bank.importQuestions(tooFew));
        assertThrows(IllegalStateException.class, () -> bank.importQuestions(tooFewHard));
        assertEquals(before, bank.questions().size());
    }

    /**
     * Adding never checks the minimum: the bank only grows.
     */
    @Test
    void addingNeedsNoMinimum() {
        QuestionBank bank = new QuestionBank(dir);
        QuestionBank.ImportPlan plan = bank.planImport(List.of(question("Only one new question here?",
                Game.Level.HARD)), QuestionBank.ImportMode.ADD);
        assertEquals(QuestionBank.DeleteCheck.ALLOWED, plan.allowed());
    }

    /**
     * The export has the heading and one row per question, ordered by id.
     */
    @Test
    void exportWritesEveryQuestion() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Path file = dir.resolve("all.csv");
        bank.export(new QuestionFileCreator.Csv(), file);
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        assertTrue(lines.get(0).contains("id,level,topic,question,answer1,answer2,answer3,answer4,correct,explanation,"
                + "whyWrong1,whyWrong2,whyWrong3,whyWrong4,question_he,answer1_he"));
        assertTrue(lines.get(0).contains("whyWrong4_ru,question_es"), "Spanish comes after Russian");
        assertTrue(lines.get(0).endsWith("whyWrong3_es,whyWrong4_es"), "the translations come after the English columns");
        assertTrue(lines.get(1).startsWith("1,Easy,Agile,\"Your final project team agrees to show the lecturer a working piece of the system every two weeks, from the first month on. In Scrum, what is each of these two-week Sprints?\","), "a value with a comma is quoted");
        assertEquals(bank.questions().size(), new QuestionFileCreator.Csv().load(file).questions().size());
    }

    /**
     * While the bank's database cannot be read, nothing can be imported or exported, so it is not replaced.
     */
    @Test
    void unreadableBankRefusesImportAndExport() throws IOException {
        new QuestionBank(dir);
        Files.write(dir.resolve("questions.key"), new byte[]{1, 2, 3});
        QuestionBank bank = new QuestionBank(dir);
        assertFalse(bank.isAvailable());
        QuestionBank.ImportPlan plan = bank.planImport(List.of(question("A brand new question about Scrum?",
                Game.Level.EASY)), QuestionBank.ImportMode.ADD);
        assertThrows(IllegalStateException.class, () -> bank.importQuestions(plan));
        assertThrows(IllegalStateException.class, () -> bank.export(new QuestionFileCreator.Csv(), dir.resolve("x.csv")));
    }

    /**
     * A valid question with this text and difficulty.
     */
    private static Question question(String text, Game.Level level) {
        return new Question(0, text, List.of("One", "Two", "Three", "Four"), 0, "Because one.", level,
                Question.Topic.AGILE);
    }

    /**
     * Different questions: so many easy, medium and hard ones.
     */
    private static List<Question> questions(int easy, int medium, int hard) {
        List<Question> list = new ArrayList<>();
        int[] counts = {easy, medium, hard};
        for (Game.Level level : Game.Level.values()) {
            for (int i = 0; i < counts[level.ordinal()]; i++) {
                list.add(question("Imported " + level + " question number " + i + "?", level));
            }
        }
        return list;
    }
}
