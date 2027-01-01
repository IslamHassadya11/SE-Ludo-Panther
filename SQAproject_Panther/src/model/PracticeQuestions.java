package model;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The questions of Practice: 200 questions, 25 on each of the eight topics, at the three levels.
 * <p>They are a set of their own, apart from the questions of the game: the admin's question bank, the daily
 * challenge and the reports are not touched by them, and a change of the bank does not change Practice.
 * <p>They are data, not code: the file {@code practice_questions.dat} next to this class holds them with their
 * translations, encrypted in the same way as the starting questions of the game, so nobody reads the correct answers
 * by opening the game's JAR. The team changes them with the same tool as the starting questions.
 */
public final class PracticeQuestions {

    /** The encrypted file with the practice questions, next to this class. */
    static final String FILE = "practice_questions.dat";
    /** The ids of the practice questions start here, far above the ids of the question bank. */
    static final int FIRST_ID = 100_001;

    private static List<Question> loaded;

    /**
     * Only a static list; no objects of this class are created.
     */
    private PracticeQuestions() {
    }

    /**
     * @return the practice questions, read once and kept; the list cannot be changed
     * @throws IllegalStateException if the file of the practice questions is missing from the program, was
     *                               changed, or a row of it is not a valid question
     */
    public static synchronized List<Question> all() {
        if (loaded == null) {
            loaded = read();
        }
        return loaded;
    }

    private static List<Question> read() {
        QuestionFile.Contents contents;
        try (InputStream in = PracticeQuestions.class.getResourceAsStream(FILE)) {
            if (in == null) {
                throw new IllegalStateException("The practice questions are missing: " + FILE);
            }
            contents = CsvQuestionFile.parse(Csv.decode(QuestionBank.DefaultQuestions.decrypt(in.readAllBytes())));
        } catch (IOException e) {
            throw new IllegalStateException("The practice questions cannot be read: " + FILE, e);
        }
        if (!contents.problems().isEmpty()) {
            throw new IllegalStateException("The practice questions have invalid rows: " + contents.problems());
        }
        List<Question> numbered = new ArrayList<>();
        int id = FIRST_ID;
        for (Question question : contents.questions()) {
            numbered.add(question.withId(id++));
        }
        return List.copyOf(numbered);
    }
}
