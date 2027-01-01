package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of Restore originals: the questions the game came with return exactly as they were, and the questions the
 * admin wrote or imported are kept or deleted, as the admin chose.
 */
class QuestionRestoreTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    @TempDir
    Path dir;

    /**
     * A question the admin writes.
     */
    private static Question own(String text) {
        return new Question(0, text, ANSWERS, 0, "The Model holds the rules.", Game.Level.EASY, Question.Topic.MVC,
                List.of(), Map.of());
    }

    /**
     * @return the question with that id
     */
    private static Question find(QuestionBank bank, int id) {
        return bank.questions().stream().filter(q -> q.id() == id).findFirst().orElseThrow();
    }

    /**
     * A bank the admin changed: the first question edited, its Hebrew emptied, one question deleted and two written.
     */
    private QuestionBank changedBank() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        Question first = bank.questions().get(0);
        Map<String, Question.Translation> withoutHebrew = new java.util.HashMap<>(first.translations());
        withoutHebrew.remove("he");
        bank.update(new Question(first.id(), "A text the admin wrote over the first question?", first.answers(),
                first.correctIndex(), first.explanation(), first.level(), first.topic(), first.whyWrong(),
                withoutHebrew));
        bank.delete(bank.questions().get(5).id());
        bank.add(own("Which part of MVC holds the rules of the game?"));
        bank.add(own("Which part of MVC shows the board to the players?"));
        return bank;
    }

    /**
     * The game's own questions come back as they were and the admin's questions stay, also after a restart.
     */
    @Test
    void restoreKeepsTheAdminsQuestionsWhenAsked() throws IOException {
        List<Question> originals = new QuestionBank(dir.resolve("fresh")).questions();
        assertEquals(QuestionBank.originalCount(), originals.size());
        QuestionBank bank = changedBank();
        assertEquals(2, bank.addedCount());
        assertEquals(originals.size() + 1, bank.questions().size());

        assertEquals(2, bank.restoreDefaults(true));
        for (QuestionBank read : List.of(bank, new QuestionBank(dir))) {
            assertEquals(originals, read.questions().subList(0, originals.size()), "the originals, as they were");
            assertEquals(originals.size() + 2, read.questions().size());
            assertEquals(2, read.addedCount());
            assertTrue(read.questions().stream()
                    .anyMatch(q -> q.text().equals("Which part of MVC shows the board to the players?")));
            assertTrue(read.questions().get(0).translations().containsKey("he"), "the emptied Hebrew is back");
        }
    }

    /**
     * The game's own questions come back as they were and the admin's questions are deleted.
     */
    @Test
    void restoreDeletesTheAdminsQuestionsWhenAsked() throws IOException {
        List<Question> originals = new QuestionBank(dir.resolve("fresh")).questions();
        QuestionBank bank = changedBank();
        assertEquals(2, bank.restoreDefaults(false));
        assertEquals(originals, bank.questions());
        assertEquals(originals, new QuestionBank(dir).questions());
        assertEquals(0, new QuestionBank(dir).addedCount());
        // Nothing to restore: the bank stays the same.
        assertEquals(0, bank.restoreDefaults(false));
        assertEquals(originals, bank.questions());
    }

    /**
     * A question the admin wrote is never taken for one of the game's, also when it got the number of a deleted
     * game question: it is kept under the next free number, and the game's question returns under its own.
     */
    @Test
    void anAdminQuestionWithTheNumberOfAGameQuestionIsKept() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        List<Question> originals = bank.questions();
        Question last = originals.get(originals.size() - 1);
        bank.delete(last.id());
        Question mine = bank.add(own("Which part of MVC connects the screens to the rules?"));
        assertEquals(last.id(), mine.id(), "the free number is used again");
        assertEquals(1, new QuestionBank(dir).addedCount());

        QuestionBank restarted = new QuestionBank(dir);
        assertEquals(1, restarted.restoreDefaults(true));
        assertEquals(last, find(restarted, last.id()));
        Question kept = find(restarted, last.id() + 1);
        assertEquals(mine.text(), kept.text());
        assertEquals(originals.size() + 1, restarted.questions().size());
        assertEquals(1, new QuestionBank(dir).addedCount());

        // Deleting it again: nothing of the admin is left.
        restarted.delete(kept.id());
        assertEquals(0, new QuestionBank(dir).addedCount());
    }

    /**
     * After Replace all questions of the bank are the admin's; Restore brings the game's questions back next to
     * them or in their place.
     */
    @Test
    void restoreAfterTheBankWasReplaced() throws IOException {
        QuestionBank bank = new QuestionBank(dir);
        List<Question> originals = bank.questions();
        List<Question> incoming = new java.util.ArrayList<>();
        for (Game.Level level : Game.Level.values()) {
            for (int i = 0; i < QuestionBank.MIN_PER_LEVEL; i++) {
                incoming.add(new Question(0, "An imported question, number " + i + " of level " + level + "?",
                        ANSWERS, 0, "The Model holds the rules.", level, Question.Topic.MVC, List.of(), Map.of()));
            }
        }
        QuestionBank.ImportPlan plan = bank.planImport(incoming, QuestionBank.ImportMode.REPLACE);
        assertEquals(incoming.size(), bank.importQuestions(plan));
        assertEquals(incoming.size(), new QuestionBank(dir).addedCount());

        assertEquals(incoming.size(), bank.restoreDefaults(true));
        assertEquals(originals, bank.questions().subList(0, originals.size()));
        assertEquals(originals.size() + incoming.size(), bank.questions().size());
        assertEquals(incoming.size(), bank.restoreDefaults(false));
        assertEquals(originals, new QuestionBank(dir).questions());
    }
}
