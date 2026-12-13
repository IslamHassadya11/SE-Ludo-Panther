package model;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.util.*;

/**
 * Factory Method pattern (NFR-21), a concrete Product: the question bank's database (NFR-34). The questions are kept in
 * an embedded Apache Derby database in the folder {@code data/questions-db}, inside the game itself, so nothing has to
 * be installed. The database is encrypted with AES-256 by Derby; its boot password is made from the bank's random key
 * in {@code data/questions.key} (S-03, TD-16), so no password is written in the program code, and without that key the
 * database cannot be opened.
 * <p>Tables:
 * <ul>
 *     <li>{@code QUESTIONS}: one row per question: its ID, difficulty, topic, text, four answers, the number of the
 *         correct answer, the explanation and why each wrong answer is wrong;</li>
 *     <li>{@code TRANSLATIONS}: the Hebrew, Arabic and Russian texts of a question, one row per question and
 *         language, linked to its question (deleted with it);</li>
 *     <li>{@code BANK_SEAL}: a seal (HMAC-SHA-256 with the bank's key) of all the questions, so a change made outside
 *         the game, for example with a database tool, is detected.</li>
 * </ul>
 * Every write replaces all the rows in one transaction, so a crash cannot leave half a bank. The database is opened
 * for each read or write and closed right after, so a second copy of the game on the same computer can use it too.
 */
final class DatabaseQuestionFile implements QuestionFile {

    /** What the seal of the questions is made for. */
    private static final byte[] SEAL_PURPOSE = "Panther Ludo question database".getBytes(StandardCharsets.UTF_8);
    /** Derby's message state when the boot password is wrong. */
    private static final String WRONG_PASSWORD = "XBM06";

    static {
        // Derby writes no log file next to the game; its messages go to the stream of the question bank.
        if (System.getProperty("derby.stream.error.field") == null) {
            System.setProperty("derby.stream.error.field", QuestionBank.class.getName() + ".DATABASE_LOG");
        }
    }

    private final Path folder;
    private final Path keyFile;
    private final SecureRandom random = new SecureRandom();

    /**
     * @param folder  the folder of the database
     * @param keyFile the file that holds the bank's key (created with the first write)
     */
    DatabaseQuestionFile(Path folder, Path keyFile) {
        this.folder = folder;
        this.keyFile = keyFile;
    }

    /**
     * @param folder a folder
     * @return {@code true} if that folder holds a Derby database
     */
    static boolean exists(Path folder) {
        return Files.exists(folder.resolve("service.properties"));
    }

    /**
     * Reads all the questions, ordered by ID.
     *
     * @return the questions; a database has no row problems, it is either readable or not
     * @throws QuestionBank.UnreadableException if the key is missing or wrong, the questions were changed outside the
     *                                          game or the database is damaged
     * @throws IOException                      if the database cannot be opened at all
     */
    @Override
    public Contents read() throws IOException {
        SecretKey key = FileProtection.readKey(keyFile)
                .orElseThrow(() -> new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.KEY_MISSING));
        if (!exists(folder)) {
            throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.DAMAGED);
        }
        try (Connection c = open(key, false)) {
            List<Question> questions = readQuestions(c);
            String seal = readSeal(c);
            if (seal == null || !MessageDigest.isEqual(seal.getBytes(StandardCharsets.US_ASCII),
                    sealOf(key, questions).getBytes(StandardCharsets.US_ASCII))) {
                throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.CHANGED);
            }
            return new Contents(questions, List.of());
        } catch (SQLException e) {
            throw unreadable(e);
        } catch (IllegalArgumentException e) {
            throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.DAMAGED);
        } finally {
            close();
        }
    }

    /**
     * Replaces all the questions in one transaction. Creates the data folder, the key and the encrypted database on
     * first use.
     *
     * @param questions the whole bank
     * @throws IOException if the database cannot be written, or the key file exists but cannot be read
     */
    @Override
    public void write(Collection<Question> questions) throws IOException {
        Files.createDirectories(folder.toAbsolutePath().getParent());
        SecretKey key = FileProtection.readKey(keyFile).orElse(null);
        if (key == null) {
            if (Files.exists(keyFile)) {
                throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.KEY_MISSING);
            }
            key = FileProtection.createKey(keyFile, random);
        }
        boolean create = !exists(folder);
        try (Connection c = open(key, create)) {
            if (create) {
                createTables(c);
            }
            c.setAutoCommit(false);
            try {
                replaceAll(c, questions);
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw unreadable(e);
        } finally {
            close();
        }
    }

    // ------------------------------------------------------------------ opening and closing

    /**
     * Opens the database with the boot password made from the key; a new database is created encrypted.
     */
    private Connection open(SecretKey key, boolean create) throws SQLException {
        String url = "jdbc:derby:" + folder.toAbsolutePath() + ";bootPassword=" + bootPassword(key);
        if (create) {
            url += ";create=true;dataEncryption=true;encryptionAlgorithm=AES/CBC/NoPadding;encryptionKeyLength=256";
        }
        return DriverManager.getConnection(url);
    }

    /**
     * Closes the database, so its files are not locked while the game does not use it.
     */
    private void close() {
        try {
            DriverManager.getConnection("jdbc:derby:" + folder.toAbsolutePath() + ";shutdown=true").close();
        } catch (SQLException e) {
            // Derby always answers a shutdown with an exception (state 08006); there is nothing more to do.
        }
    }

    /**
     * @return the boot password of the database: hexadecimal digits made from the bank's key with HMAC-SHA-256
     */
    private static String bootPassword(SecretKey key) {
        byte[] mac = FileProtection.hmac(key.getEncoded(), "Panther Ludo database boot password"
                .getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(mac);
    }

    /**
     * @return why a database error makes the bank unreadable
     */
    private static QuestionBank.UnreadableException unreadable(SQLException e) {
        // Derby puts the reason after its "failed to start" error, as the cause or the next exception.
        for (SQLException next = e; next != null; next = next.getNextException()) {
            for (Throwable t = next; t != null; t = t.getCause()) {
                if (t instanceof SQLException s && WRONG_PASSWORD.equals(s.getSQLState())) {
                    return new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.KEY_MISSING);
                }
            }
        }
        QuestionBank.UnreadableException damaged =
                new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.DAMAGED);
        damaged.initCause(e);
        return damaged;
    }

    // ------------------------------------------------------------------ tables

    /**
     * Creates the three tables of a new database.
     */
    private static void createTables(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.executeUpdate("CREATE TABLE QUESTIONS ("
                    + "ID INT NOT NULL PRIMARY KEY, "
                    + "LEVEL VARCHAR(10) NOT NULL, "
                    + "TOPIC VARCHAR(30) NOT NULL, "
                    + "TEXT VARCHAR(300) NOT NULL, "
                    + "ANSWER1 VARCHAR(100) NOT NULL, ANSWER2 VARCHAR(100) NOT NULL, "
                    + "ANSWER3 VARCHAR(100) NOT NULL, ANSWER4 VARCHAR(100) NOT NULL, "
                    + "CORRECT SMALLINT NOT NULL CHECK (CORRECT BETWEEN 1 AND 4), "
                    + "EXPLANATION VARCHAR(300) NOT NULL, "
                    + "WHY_WRONG1 VARCHAR(300), WHY_WRONG2 VARCHAR(300), "
                    + "WHY_WRONG3 VARCHAR(300), WHY_WRONG4 VARCHAR(300))");
            s.executeUpdate("CREATE TABLE TRANSLATIONS ("
                    + "QUESTION_ID INT NOT NULL REFERENCES QUESTIONS(ID) ON DELETE CASCADE, "
                    + "LANGUAGE CHAR(2) NOT NULL, "
                    + "TEXT VARCHAR(1000), "
                    + "ANSWER1 VARCHAR(400), ANSWER2 VARCHAR(400), ANSWER3 VARCHAR(400), ANSWER4 VARCHAR(400), "
                    + "EXPLANATION VARCHAR(1000), "
                    + "WHY_WRONG1 VARCHAR(1000), WHY_WRONG2 VARCHAR(1000), "
                    + "WHY_WRONG3 VARCHAR(1000), WHY_WRONG4 VARCHAR(1000), "
                    + "PRIMARY KEY (QUESTION_ID, LANGUAGE))");
            s.executeUpdate("CREATE TABLE BANK_SEAL (SEAL VARCHAR(100) NOT NULL)");
        }
    }

    /**
     * Deletes every row and inserts the questions, their translations and the new seal.
     */
    private void replaceAll(Connection c, Collection<Question> questions) throws SQLException, IOException {
        try (Statement s = c.createStatement()) {
            s.executeUpdate("DELETE FROM TRANSLATIONS");
            s.executeUpdate("DELETE FROM QUESTIONS");
            s.executeUpdate("DELETE FROM BANK_SEAL");
        }
        try (PreparedStatement q = c.prepareStatement("INSERT INTO QUESTIONS VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)");
             PreparedStatement t = c.prepareStatement("INSERT INTO TRANSLATIONS VALUES (?,?,?,?,?,?,?,?,?,?,?,?)")) {
            for (Question question : questions) {
                int i = 1;
                q.setInt(i++, question.id());
                q.setString(i++, question.level().name());
                q.setString(i++, question.topic().name());
                q.setString(i++, question.text());
                for (String answer : question.answers()) {
                    q.setString(i++, answer);
                }
                q.setInt(i++, question.correctIndex() + 1);
                q.setString(i++, question.explanation());
                for (int a = 0; a < Question.ANSWER_COUNT; a++) {
                    q.setString(i++, emptyToNull(question.whyWrong(a)));
                }
                q.addBatch();
                for (Map.Entry<String, Question.Translation> entry : question.translations().entrySet()) {
                    Question.Translation tr = entry.getValue();
                    int j = 1;
                    t.setInt(j++, question.id());
                    t.setString(j++, entry.getKey());
                    t.setString(j++, tr.text());
                    for (String answer : tr.answers()) {
                        t.setString(j++, answer);
                    }
                    t.setString(j++, tr.explanation());
                    for (String why : tr.whyWrong()) {
                        t.setString(j++, emptyToNull(why));
                    }
                    t.addBatch();
                }
            }
            q.executeBatch();
            t.executeBatch();
        }
        SecretKey key = FileProtection.readKey(keyFile).orElseThrow();
        try (PreparedStatement s = c.prepareStatement("INSERT INTO BANK_SEAL VALUES (?)")) {
            s.setString(1, sealOf(key, List.copyOf(questions)));
            s.executeUpdate();
        }
    }

    /**
     * Reads every question with its translations, ordered by ID.
     */
    private static List<Question> readQuestions(Connection c) throws SQLException {
        Map<Integer, Map<String, Question.Translation>> translations = new HashMap<>();
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT * FROM TRANSLATIONS")) {
            while (r.next()) {
                Question.Translation tr = new Question.Translation(r.getString("TEXT"), four(r, "ANSWER"),
                        r.getString("EXPLANATION"), four(r, "WHY_WRONG"));
                translations.computeIfAbsent(r.getInt("QUESTION_ID"), k -> new TreeMap<>())
                        .put(r.getString("LANGUAGE").strip(), tr);
            }
        }
        List<Question> questions = new ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT * FROM QUESTIONS ORDER BY ID")) {
            while (r.next()) {
                int id = r.getInt("ID");
                questions.add(new Question(id, r.getString("TEXT"), four(r, "ANSWER"), r.getInt("CORRECT") - 1,
                        r.getString("EXPLANATION"), Game.Level.valueOf(r.getString("LEVEL")),
                        Question.Topic.valueOf(r.getString("TOPIC")), four(r, "WHY_WRONG"),
                        translations.getOrDefault(id, Map.of())));
            }
        }
        return questions;
    }

    /**
     * @return the seal saved with the questions, or {@code null} if there is none
     */
    private static String readSeal(Connection c) throws SQLException {
        try (Statement s = c.createStatement();
             ResultSet r = s.executeQuery("SELECT SEAL FROM BANK_SEAL")) {
            return r.next() ? r.getString(1) : null;
        }
    }

    /**
     * @return the seal of these questions: HMAC-SHA-256 with the bank's key over their full text in a fixed order
     */
    private static String sealOf(SecretKey key, List<Question> questions) {
        List<Question> byId = new ArrayList<>(questions);
        byId.sort(Comparator.comparingInt(Question::id));
        byte[] text = QuestionFileCreator.Csv.toText(byId).getBytes(StandardCharsets.UTF_8);
        byte[] data = new byte[SEAL_PURPOSE.length + text.length];
        System.arraycopy(SEAL_PURPOSE, 0, data, 0, SEAL_PURPOSE.length);
        System.arraycopy(text, 0, data, SEAL_PURPOSE.length, text.length);
        return Base64.getEncoder().encodeToString(FileProtection.hmac(key.getEncoded(), data));
    }

    /**
     * @return the four columns NAME1 to NAME4 of the current row, with an empty text for a missing value
     */
    private static List<String> four(ResultSet r, String name) throws SQLException {
        List<String> values = new ArrayList<>(Question.ANSWER_COUNT);
        for (int i = 1; i <= Question.ANSWER_COUNT; i++) {
            String v = r.getString(name + i);
            values.add(v == null ? "" : v);
        }
        return values;
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }
}
