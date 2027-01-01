package model;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.*;

/**
 * Factory Method pattern (NFR-21), a concrete Product: the question bank's own file, {@code data/questions.dat},
 * encrypted with AES-256-GCM (NFR-34), which hides the questions and answers from anyone opening the file and detects
 * any change to it. The 256-bit key is created randomly the first time and kept in {@code data/questions.key} (S-03,
 * TD-16), so no key is written in the program code. Without that key, or after the file was changed by hand, the file
 * cannot be read.
 * <p>File layout: the bytes {@code PQB1}, a fresh 12-byte nonce, then the encrypted question list with its 16-byte
 * authentication tag. The question list itself is a {@link Properties} text with {@code q.<n>.<field>} for every
 * field; the explanations of the wrong answers and the translations ({@code q.<n>.<language>.<field>}) are optional, so
 * files written before they existed are still read.
 */
final class EncryptedQuestionFile implements QuestionFile {

    /** The first bytes of the bank file; the encryption itself is done by {@link FileProtection} (NFR-34). */
    private static final byte[] FILE_HEADER = "PQB1".getBytes(StandardCharsets.US_ASCII);

    private final Path bankFile;
    private final Path keyFile;
    private final SecureRandom random = new SecureRandom();

    /**
     * @param bankFile the encrypted question file
     * @param keyFile  the file that holds its key (created with the first save)
     */
    EncryptedQuestionFile(Path bankFile, Path keyFile) {
        this.bankFile = bankFile;
        this.keyFile = keyFile;
    }

    /**
     * Decrypts and reads all questions.
     *
     * @return the questions in the file; an encrypted file has no row problems, it is either readable or not
     * @throws QuestionBank.UnreadableException if the key is missing, the file was changed or its content is not a
     *                                          question list
     * @throws IOException                      if the file cannot be read at all
     */
    @Override
    public Contents read() throws IOException {
        byte[] data = Files.readAllBytes(bankFile);
        Optional<SecretKey> key = FileProtection.readKey(keyFile);
        if (key.isEmpty()) {
            throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.KEY_MISSING);
        }
        if (!FileProtection.hasHeader(data, FILE_HEADER)) {
            throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.DAMAGED);
        }
        byte[] plain = FileProtection.decrypt(data, key.get(), FILE_HEADER)
                .orElseThrow(() -> new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.CHANGED));
        try {
            return new Contents(fromFileText(new String(plain, StandardCharsets.UTF_8)), List.of());
        } catch (IllegalArgumentException e) {
            throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.DAMAGED);
        }
    }

    /**
     * Encrypts and writes all questions, replacing the old file in one step so a crash cannot leave half a file.
     * Creates the data folder and the key on first use.
     *
     * @param questions the whole bank
     * @throws IOException if the file cannot be written, or the key file exists but cannot be read
     */
    @Override
    public void write(Collection<Question> questions) throws IOException {
        Files.createDirectories(bankFile.toAbsolutePath().getParent());
        SecretKey key = FileProtection.readKey(keyFile).orElse(null);
        if (key == null) {
            if (Files.exists(keyFile)) {
                throw new QuestionBank.UnreadableException(QuestionBank.UnreadableException.Reason.KEY_MISSING);
            }
            key = FileProtection.createKey(keyFile, random);
        }
        byte[] plain = toFileText(questions).getBytes(StandardCharsets.UTF_8);
        FileProtection.writeBytes(bankFile, FileProtection.encrypt(plain, key, FILE_HEADER, random));
    }

    /**
     * Writes the questions as {@link Properties} text: {@code q.<n>.<field>} for every field.
     */
    static String toFileText(Collection<Question> questions) {
        Properties p = new Properties();
        int n = 0;
        for (Question q : questions) {
            String k = "q." + n + ".";
            p.setProperty(k + "id", String.valueOf(q.id()));
            p.setProperty(k + "text", q.text());
            for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                p.setProperty(k + "answer" + i, q.answers().get(i));
                if (!q.whyWrong(i).isEmpty()) {
                    p.setProperty(k + "whyWrong" + i, q.whyWrong(i));
                }
            }
            p.setProperty(k + "correct", String.valueOf(q.correctIndex()));
            p.setProperty(k + "explanation", q.explanation());
            p.setProperty(k + "level", q.level().name());
            p.setProperty(k + "topic", q.topic().name());
            for (Map.Entry<String, Question.Translation> entry : q.translations().entrySet()) {
                String t = k + entry.getKey() + ".";
                Question.Translation translation = entry.getValue();
                p.setProperty(t + "text", translation.text());
                p.setProperty(t + "explanation", translation.explanation());
                for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                    p.setProperty(t + "answer" + i, translation.answers().get(i));
                    p.setProperty(t + "whyWrong" + i, translation.whyWrong().get(i));
                }
            }
            n++;
        }
        p.setProperty("count", String.valueOf(n));
        StringWriter writer = new StringWriter();
        try {
            p.store(writer, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return writer.toString();
    }

    /**
     * Reads the text written by {@link #toFileText(Collection)}.
     *
     * @throws IllegalArgumentException if a field is missing or invalid
     */
    static List<Question> fromFileText(String text) {
        Properties p = new Properties();
        try {
            p.load(new StringReader(text));
        } catch (IOException e) {
            throw new IllegalArgumentException(e);
        }
        int count = Integer.parseInt(requiredProperty(p, "count"));
        List<Question> questions = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            String k = "q." + n + ".";
            List<String> answers = new ArrayList<>();
            List<String> whyWrong = new ArrayList<>();
            for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                answers.add(requiredProperty(p, k + "answer" + i));
                whyWrong.add(p.getProperty(k + "whyWrong" + i, ""));
            }
            Map<String, Question.Translation> translations = new HashMap<>();
            for (String language : Question.LANGUAGES) {
                String t = k + language + ".";
                List<String> translatedAnswers = new ArrayList<>();
                List<String> translatedWhyWrong = new ArrayList<>();
                for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                    translatedAnswers.add(p.getProperty(t + "answer" + i, ""));
                    translatedWhyWrong.add(p.getProperty(t + "whyWrong" + i, ""));
                }
                translations.put(language, new Question.Translation(p.getProperty(t + "text", ""), translatedAnswers,
                        p.getProperty(t + "explanation", ""), translatedWhyWrong));
            }
            questions.add(new Question(Integer.parseInt(requiredProperty(p, k + "id")), requiredProperty(p, k + "text"),
                    answers, Integer.parseInt(requiredProperty(p, k + "correct")), requiredProperty(p, k + "explanation"),
                    Game.Level.valueOf(requiredProperty(p, k + "level")),
                    Question.Topic.valueOf(requiredProperty(p, k + "topic")), whyWrong, translations));
        }
        return questions;
    }

    /**
     * A property that must be present.
     */
    private static String requiredProperty(Properties p, String key) {
        String value = p.getProperty(key);
        if (value == null) {
            throw new IllegalArgumentException("Missing " + key);
        }
        return value;
    }
}
