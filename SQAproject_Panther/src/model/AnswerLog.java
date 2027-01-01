package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * The answers people gave, one line for each with its day, kept in the data folder for the reports. The log holds no
 * player names: a player is kept only as a short key made from the name, so the reports can count how many players
 * answered without knowing who they are.
 */
public final class AnswerLog {

    /** The name of the file in the data folder. */
    public static final String FILE = "answers.log";

    /**
     * One answer.
     *
     * @param day      the day it was given
     * @param question the fingerprint of the question, which stays the same while its text and answers stay the same
     * @param topic    the topic of the question
     * @param level    the difficulty of the question
     * @param chosen   the number of the chosen answer, from 0
     * @param right    {@code true} if it was the right answer
     * @param player   the key of the player who answered
     * @param mode     how the match was played
     */
    public record Entry(LocalDate day, String question, Question.Topic topic, Game.Level level, int chosen,
                        boolean right, String player, Game.Mode mode) {
    }

    private final Path file;

    /**
     * @param dataDirectory the data folder of the game (created with the first answer)
     */
    public AnswerLog(Path dataDirectory) {
        this.file = dataDirectory.resolve(FILE);
    }

    /**
     * @param question a question
     * @return its fingerprint: the same for the same text, answers and right answer
     */
    public static String fingerprint(Question question) {
        String all = question.text() + '\n' + String.join("\n", question.answers()) + '\n' + question.correctIndex();
        return HexFormat.of().formatHex(FileProtection.sha256(all.getBytes(StandardCharsets.UTF_8)), 0, 8);
    }

    /**
     * @param name the name of a player
     * @return the key the log keeps instead of the name; the same for the same name, whatever the case of its letters
     */
    public static String playerKey(String name) {
        String plain = name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
        return HexFormat.of().formatHex(FileProtection.sha256(plain.getBytes(StandardCharsets.UTF_8)), 0, 5);
    }

    /**
     * Writes one answer of a person to the log. Never throws: an answer that cannot be written is left out.
     *
     * @param answer the answer
     * @param mode   how the match is played
     * @param day    the day
     * @return {@code true} if the answer was written
     */
    public synchronized boolean record(Game.Answer answer, Game.Mode mode, LocalDate day) {
        Question question = answer.question();
        String line = String.join("|", day.toString(), fingerprint(question), question.topic().name(),
                question.level().name(), Integer.toString(answer.chosenIndex()), answer.wasCorrect() ? "1" : "0",
                playerKey(answer.player().name()), mode.name());
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * @return every answer of the log, oldest first; lines that cannot be read are left out
     */
    public synchronized List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        if (!Files.exists(file)) {
            return entries;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.strip().split("\\|");
                if (parts.length != 8) {
                    continue;
                }
                try {
                    entries.add(new Entry(LocalDate.parse(parts[0]), parts[1], Question.Topic.valueOf(parts[2]),
                            Game.Level.valueOf(parts[3]), Integer.parseInt(parts[4]), parts[5].equals("1"), parts[6],
                            Game.Mode.valueOf(parts[7])));
                } catch (RuntimeException e) {
                    // A damaged line: the other answers are still read.
                }
            }
        } catch (IOException e) {
            // A log that cannot be read is an empty log.
        }
        return entries;
    }
}
