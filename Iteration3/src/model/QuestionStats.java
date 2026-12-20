package model;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How the players answer the questions of the bank, for the administrator: how often each question was answered, how
 * often right, and which wrong answer is chosen most. It shows which questions and which topics are hard.
 * <ul>
 *     <li>Only answers of people count. What a computer opponent answers, what the computer guesses for an absent player
 *         and what happens in a test game is never recorded; the game controller sees to that.</li>
 *     <li>No names are kept: the statistics are about the questions, not about the players.</li>
 *     <li>A question is recognised by a fingerprint of its English text and answers, not by its number, because the
 *         numbers change when the bank is replaced. A question whose text or answers were edited is a new question
 *         here and starts from zero.</li>
 *     <li>The file {@code data/question-stats.dat} is encrypted like the activity log ({@link FileProtection#encrypt}).
 *         A file that was changed or damaged is not trusted: the statistics then start again.</li>
 * </ul>
 */
public final class QuestionStats {

    /** The file inside the data folder. */
    static final String FILE = "question-stats.dat";
    /** The first bytes of the file, which also say which version of its format it is. */
    private static final byte[] HEADER = "PLQS1".getBytes(StandardCharsets.US_ASCII);

    /**
     * The answers one question was given.
     *
     * @param question the question
     * @param picks    how often each of its four answers was chosen, in the order of the answers
     */
    public record Result(Question question, List<Integer> picks) {

        /**
         * Keeps an unmodifiable copy of the numbers.
         */
        public Result {
            picks = List.copyOf(picks);
        }

        /**
         * @return how often the question was answered
         */
        public int answered() {
            return picks.stream().mapToInt(Integer::intValue).sum();
        }

        /**
         * @return how often it was answered right
         */
        public int right() {
            return picks.get(question.correctIndex());
        }

        /**
         * @return how many of 100 answers were right, or -1 if the question was never answered
         */
        public int percentRight() {
            return percent(right(), answered());
        }

        /**
         * @return the index of the wrong answer that was chosen most (the first one of equals), or -1 if no wrong answer
         *         was ever chosen
         */
        public int commonMistake() {
            int most = -1;
            for (int i = 0; i < picks.size(); i++) {
                if (i != question.correctIndex() && picks.get(i) > 0 && (most < 0 || picks.get(i) > picks.get(most))) {
                    most = i;
                }
            }
            return most;
        }
    }

    /**
     * Answers added up, for a topic or for the whole bank.
     *
     * @param answered how many answers were given
     * @param right    how many of them were right
     */
    public record Total(int answered, int right) {

        /**
         * @return how many of 100 answers were right, or -1 if there are none
         */
        public int percentRight() {
            return percent(right, answered);
        }
    }

    private final Path file;
    private final SecureRandom random = new SecureRandom();
    /** How often each answer was chosen, by the fingerprint of the question. */
    private final Map<String, int[]> picks = new TreeMap<>();

    /**
     * Reads the statistics of earlier runs.
     *
     * @param dataDirectory the data folder of the game (created with the first answer)
     */
    public QuestionStats(Path dataDirectory) {
        this.file = dataDirectory.resolve(FILE);
        load();
    }

    /**
     * Counts one answer of a person and saves the statistics. Never throws: if they cannot be saved, they last until the
     * program is closed.
     *
     * @param question    the question that was answered
     * @param chosenIndex the index of the chosen answer, 0–3
     * @return {@code true} if the answer was saved
     */
    public synchronized boolean record(Question question, int chosenIndex) {
        if (chosenIndex < 0 || chosenIndex >= Question.ANSWER_COUNT) {
            return false;
        }
        picks.computeIfAbsent(fingerprint(question), k -> new int[Question.ANSWER_COUNT])[chosenIndex]++;
        return save();
    }

    /**
     * @param questions questions of the bank
     * @return the result of each question, in the same order; a question that was never answered has only zeros
     */
    public synchronized List<Result> results(Collection<Question> questions) {
        List<Result> results = new ArrayList<>();
        for (Question question : questions) {
            int[] counts = picks.getOrDefault(fingerprint(question), new int[Question.ANSWER_COUNT]);
            List<Integer> list = new ArrayList<>();
            for (int count : counts) {
                list.add(count);
            }
            results.add(new Result(question, list));
        }
        return results;
    }

    /**
     * @param results the results of some questions
     * @return all their answers added up
     */
    public static Total total(Collection<Result> results) {
        return new Total(results.stream().mapToInt(Result::answered).sum(),
                results.stream().mapToInt(Result::right).sum());
    }

    /**
     * @param results the results of the questions
     * @return the answers of every topic added up, for the topics that have at least one answer
     */
    public static Map<Question.Topic, Total> byTopic(Collection<Result> results) {
        Map<Question.Topic, Total> topics = new EnumMap<>(Question.Topic.class);
        for (Question.Topic topic : Question.Topic.values()) {
            Total total = total(results.stream().filter(r -> r.question().topic() == topic).toList());
            if (total.answered() > 0) {
                topics.put(topic, total);
            }
        }
        return topics;
    }

    /**
     * @return {@code part} of {@code whole} in percent, rounded, or -1 if {@code whole} is 0
     */
    private static int percent(int part, int whole) {
        return whole == 0 ? -1 : (int) Math.round(100.0 * part / whole);
    }

    /**
     * @return a fingerprint of the English text, the answers and which one is right; nothing can be read from it
     */
    private static String fingerprint(Question question) {
        String all = question.text() + '\n' + String.join("\n", question.answers()) + '\n' + question.correctIndex();
        return HexFormat.of().formatHex(FileProtection.sha256(all.getBytes(StandardCharsets.UTF_8)), 0, 16);
    }

    // ------------------------------------------------------------------ the file

    /**
     * Reads the file. A missing, changed or damaged file leaves the statistics empty.
     */
    private void load() {
        try {
            if (!Files.exists(file)) {
                return;
            }
            byte[] plain = FileProtection.decrypt(Files.readAllBytes(file), key(), HEADER)
                    .orElseThrow(() -> new IOException("The question statistics were changed outside the game"));
            for (String line : new String(plain, StandardCharsets.UTF_8).split("\n")) {
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split(" ");
                int[] counts = new int[Question.ANSWER_COUNT];
                for (int i = 0; i < counts.length; i++) {
                    counts[i] = Math.max(0, Integer.parseInt(parts[i + 1]));
                }
                picks.put(parts[0], counts);
            }
        } catch (IOException | RuntimeException damaged) {
            picks.clear();
        }
    }

    /**
     * Saves the statistics, encrypted, replacing the file in one step.
     */
    private boolean save() {
        StringBuilder text = new StringBuilder();
        picks.forEach((id, counts) -> {
            text.append(id);
            for (int count : counts) {
                text.append(' ').append(count);
            }
            text.append('\n');
        });
        try {
            FileProtection.writeBytes(file, FileProtection.encrypt(text.toString().getBytes(StandardCharsets.UTF_8),
                    key(), HEADER, random));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * @return the key of the file, made from the program's own secret
     */
    private static SecretKey key() {
        return new SecretKeySpec(FileProtection.sealKey("question-stats"), "AES");
    }
}
