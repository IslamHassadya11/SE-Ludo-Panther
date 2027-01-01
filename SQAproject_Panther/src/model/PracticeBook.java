package model;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Properties;

/**
 * My questions: what the player of this computer met in Practice. For every practice question it remembers how the
 * last answer went, so the page can show how many questions of a topic were met, how many were answered right, and
 * the questions that were answered wrong last time, to practice them again.
 * <ul>
 *     <li>A question is recognised by its text and its answers, not by its number, because the numbers change when
 *         the bank is replaced.</li>
 *     <li>Only Practice writes here; the games on the board are not counted.</li>
 *     <li>The file {@code data/practice-book.properties} holds no name and nothing secret. A file that cannot be read
 *         is ignored: the book then starts empty.</li>
 * </ul>
 */
public final class PracticeBook {

    /** The file inside the data folder. */
    static final String FILE = "practice-book.properties";
    private static final String RIGHT = "R";
    private static final String WRONG = "W";

    /**
     * How the player stands in one topic.
     *
     * @param topic the topic
     * @param all   how many practice questions the topic has
     * @param met   how many of them the player answered at least once
     * @param right how many of them were answered right the last time
     */
    public record TopicCount(Question.Topic topic, int all, int met, int right) {

        /**
         * @return the share of the questions of the topic that were met, from 0 to 1
         */
        public double share() {
            return all == 0 ? 0 : (double) met / all;
        }
    }

    private final Path file;
    private final Properties answers = new Properties();

    /**
     * Opens the book of a data folder.
     *
     * @param folder the data folder
     */
    public PracticeBook(Path folder) {
        this.file = Objects.requireNonNull(folder).resolve(FILE);
        if (Files.isRegularFile(file)) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                answers.load(in);
            } catch (IOException | IllegalArgumentException ex) {
                answers.clear();
            }
        }
    }

    /**
     * @param question a question
     * @return the sign the book knows it by
     */
    static String sign(Question question) {
        return Integer.toHexString((question.text() + '\n' + String.join("\n", question.answers())).hashCode());
    }

    /**
     * Remembers how a practice question was answered and saves the book.
     *
     * @param question the question
     * @param right    {@code true} if the answer was right
     */
    public synchronized void record(Question question, boolean right) {
        answers.setProperty(sign(question), right ? RIGHT : WRONG);
        try {
            Files.createDirectories(file.getParent());
            try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                answers.store(out, "Panther Ludo: my practice questions");
            }
        } catch (IOException ex) {
            // The book of this visit stays in memory; Practice goes on.
        }
    }

    /**
     * @param bank the practice questions
     * @return how the player stands in every topic, in the order of the topics
     */
    public synchronized List<TopicCount> topics(Collection<Question> bank) {
        List<TopicCount> counts = new ArrayList<>();
        for (Question.Topic topic : Question.Topic.values()) {
            int all = 0;
            int met = 0;
            int right = 0;
            for (Question question : bank) {
                if (question.topic() != topic) {
                    continue;
                }
                all++;
                String last = answers.getProperty(sign(question));
                if (last != null) {
                    met++;
                }
                if (RIGHT.equals(last)) {
                    right++;
                }
            }
            counts.add(new TopicCount(topic, all, met, right));
        }
        return counts;
    }

    /**
     * @param bank the practice questions
     * @return the questions that were answered wrong the last time, in the order of the bank
     */
    public synchronized List<Question> wrong(Collection<Question> bank) {
        return bank.stream().filter(q -> WRONG.equals(answers.getProperty(sign(q)))).toList();
    }
}
