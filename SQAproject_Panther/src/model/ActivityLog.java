package model;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The admin activity log: what was done with the admin account and the questions, and when (security audit).
 * <ul>
 *     <li>It records logins, failed and blocked logins, log-outs, changes of the username or the password, a refused
 *         profile change, every question that is added, edited or deleted, imports and exports of questions and of the
 *         game history, and test games.</li>
 *     <li>It never records a password. It records the username of every login that succeeded, so the log can say who
 *         did something; an entry between a login and the next one was made by that login's user (see
 *         {@link #actor}). The name typed in a failed or blocked login is not recorded: it could be a password typed
 *         by mistake. A question that is added,
 *         edited, deleted or imported is recorded whole, so the log can show it.</li>
 *     <li>The file {@code data/admin-activity.dat} is encrypted with AES-256-GCM (see {@link FileProtection#encrypt}),
 *         with a key made from the program's own secret: outside the game it can be neither read nor changed. A file
 *         that was changed, replaced or damaged is kept aside as {@code admin-activity.dat.damaged}, and a new log
 *         starts with an entry that says so, so tampering is never silent.</li>
 *     <li>It keeps the newest {@value #MAX_ENTRIES} entries. It is saved after every entry, in one step (a crash never
 *         leaves half a file).</li>
 *     <li>Writing the log never stops the game: if the data folder cannot be written, the action itself still
 *         happens.</li>
 * </ul>
 * Each entry keeps only a kind and its values (numbers, a file name, a question); the screens put them into words in
 * the language of the player.
 */
public final class ActivityLog {

    /** The most entries the log keeps; older ones are dropped. */
    public static final int MAX_ENTRIES = 2000;
    /** The file of the log inside the data folder. */
    static final String FILE = "admin-activity.dat";
    /** The first bytes of the file, which also say which version of its format it is. */
    private static final byte[] HEADER = "PLAL1".getBytes(StandardCharsets.US_ASCII);
    /** The longest question text kept in an entry. */
    private static final int MAX_VALUE_LENGTH = 120;

    /**
     * What happened.
     */
    public enum Kind {
        /** The admin logged in. Value: the username. */
        LOGIN,
        /** A login with a wrong username or password. Value: seconds until the next try. */
        LOGIN_FAILED,
        /** A login tried during the wait after failed logins. Value: seconds left. */
        LOGIN_BLOCKED,
        /** A login was refused because the account file was changed outside the game. */
        LOGIN_TAMPERED,
        /** The admin logged out. */
        LOGOUT,
        /** The admin account was created on the first run. Value: the username. */
        ACCOUNT_CREATED,
        /** The username was changed. Value: the new username. */
        USERNAME_CHANGED,
        /** The password was changed. */
        PASSWORD_CHANGED,
        /** A change of the profile was refused because the current password was wrong. */
        PROFILE_REFUSED,
        /** A question was added. Values: its number, its text, then the question (see {@link Entry#after()}). */
        QUESTION_ADDED,
        /**
         * A question was edited. Values: its number, its text, then the question as it was and as it became (see
         * {@link Entry#before()} and {@link Entry#after()}).
         */
        QUESTION_EDITED,
        /** A question was deleted. Values: its number, its text, then the question (see {@link Entry#before()}). */
        QUESTION_DELETED,
        /** Questions were added from a file. Values: how many, the file name, then the questions (see {@link Entry#imported()}). */
        QUESTIONS_IMPORTED,
        /**
         * The whole bank was replaced by the questions of a file. Values: how many, the file name, then the questions
         * (see {@link Entry#imported()}).
         */
        BANK_REPLACED,
        /**
         * The questions the game came with were restored. Values: how many questions of the admin's own there were,
         * and KEPT or DELETED for what happened to them.
         */
        QUESTIONS_RESTORED,
        /** The bank was exported. Values: how many questions, the file name. */
        QUESTIONS_EXPORTED,
        /** Games were added to the history from a file. Values: how many, the file name. */
        HISTORY_IMPORTED,
        /** The game history was exported. Values: how many games, the file name. */
        HISTORY_EXPORTED,
        /** A test game was started. Values: the level ({@link Game.Level#name()}), how many players. */
        TEST_GAME,
        /** The log file had been changed or damaged outside the game, so a new log was started. */
        LOG_DAMAGED
    }

    /**
     * One thing that happened.
     *
     * @param time   when
     * @param kind   what
     * @param values the values of that kind of entry (see {@link Kind}); may be empty
     */
    public record Entry(Instant time, Kind kind, List<String> values) {

        /**
         * Keeps an unmodifiable copy of the values.
         */
        public Entry {
            Objects.requireNonNull(time);
            Objects.requireNonNull(kind);
            values = List.copyOf(values);
        }

        /**
         * @param index which value
         * @return that value, or an empty text if the entry has fewer values
         */
        public String value(int index) {
            return index < values.size() ? values.get(index) : "";
        }

        /**
         * @return the question as it was before it was edited or deleted; empty for any other entry, and for an entry
         *         that was recorded without the question
         */
        public Optional<QuestionSnapshot> before() {
            return value(SNAPSHOT_MARK).contains(BEFORE)
                    ? QuestionSnapshot.read(values, SNAPSHOT_MARK + 1, value(SNAPSHOT_MARK).contains(WITH_REASONS))
                    : Optional.empty();
        }

        /**
         * @return the question as it is after it was added or edited; empty for any other entry, and for an entry that
         *         was recorded without the question
         */
        public Optional<QuestionSnapshot> after() {
            boolean reasons = value(SNAPSHOT_MARK).contains(WITH_REASONS);
            int from = SNAPSHOT_MARK + 1
                    + (value(SNAPSHOT_MARK).contains(BEFORE) ? QuestionSnapshot.size(reasons) : 0);
            return value(SNAPSHOT_MARK).contains(AFTER) ? QuestionSnapshot.read(values, from, reasons)
                    : Optional.empty();
        }

        /**
         * @return the questions an import added, each with its number in the bank, in the order of the file: at most
         *         the first {@value #MAX_IMPORTED_KEPT}; empty for any other entry, and for an import that was
         *         recorded without its questions
         */
        public List<Numbered> imported() {
            List<Numbered> questions = new ArrayList<>();
            if (!value(SNAPSHOT_MARK).startsWith(IMPORTED)) {
                return questions;
            }
            int each = 1 + QuestionSnapshot.size(true);
            for (int from = SNAPSHOT_MARK + 1; from + each <= values.size(); from += each) {
                Optional<QuestionSnapshot> question = QuestionSnapshot.read(values, from + 1, true);
                try {
                    int number = Integer.parseInt(values.get(from));
                    question.ifPresent(q -> questions.add(new Numbered(number, q)));
                } catch (NumberFormatException e) {
                    return questions;
                }
            }
            return questions;
        }
    }

    /**
     * A question of the log with its number in the bank.
     *
     * @param number   the number of the question
     * @param question the question as it stood
     */
    public record Numbered(int number, QuestionSnapshot question) {
    }

    /** The most questions of one import the log keeps whole; the entry still says how many were imported. */
    public static final int MAX_IMPORTED_KEPT = 50;

    /** Where an entry about a question says which snapshots follow: {@link #BEFORE}, {@link #AFTER} or both. */
    private static final int SNAPSHOT_MARK = 2;
    private static final String BEFORE = "B";
    private static final String AFTER = "A";
    /** Added to the mark when the snapshots also hold why each wrong answer is wrong. */
    private static final String WITH_REASONS = "W";
    /** The mark of an import: the questions it added follow, each after its number. */
    private static final String IMPORTED = "I";

    /**
     * A question as it stood at one moment, kept in the log so an edit can be shown as "before" and "after" and a
     * deleted question can still be read.
     *
     * @param text         the question
     * @param answers      its four answers
     * @param correctIndex the index (0-3) of the correct answer
     * @param explanation  why the correct answer is right
     * @param level        the name of its difficulty level
     * @param topic        the name of its topic
     * @param whyWrong     for each answer why it is wrong (an empty text for the correct answer and for an answer
     *                     without a reason); empty for an entry that was recorded without the reasons
     */
    public record QuestionSnapshot(String text, List<String> answers, int correctIndex, String explanation,
                                   String level, String topic, List<String> whyWrong) {

        /** How many values of an entry hold one snapshot without the reasons. */
        static final int VALUES = 5 + Question.ANSWER_COUNT;

        /**
         * Keeps unmodifiable copies of the answers and the reasons.
         */
        public QuestionSnapshot {
            answers = List.copyOf(answers);
            whyWrong = List.copyOf(whyWrong);
        }

        /**
         * @param reasons {@code true} for a snapshot that also holds why each wrong answer is wrong
         * @return how many values of an entry hold such a snapshot
         */
        static int size(boolean reasons) {
            return VALUES + (reasons ? Question.ANSWER_COUNT : 0);
        }

        /**
         * @param index the index (0-3) of an answer
         * @return why that answer is wrong, or an empty text if the log has no reason for it
         */
        public String whyWrong(int index) {
            return index >= 0 && index < whyWrong.size() ? whyWrong.get(index) : "";
        }

        /**
         * @param question a question
         * @return the question as it stands now
         */
        public static QuestionSnapshot of(Question question) {
            List<String> reasons = new ArrayList<>();
            for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                reasons.add(i == question.correctIndex() ? "" : question.whyWrong(i));
            }
            return new QuestionSnapshot(question.text(), question.answers(), question.correctIndex(),
                    question.explanation(), question.level().name(), question.topic().name(), reasons);
        }

        /**
         * @return the snapshot as values of an entry
         */
        List<String> values() {
            List<String> values = new ArrayList<>();
            values.add(text);
            values.addAll(answers);
            values.add(String.valueOf(correctIndex));
            values.add(explanation);
            values.add(level);
            values.add(topic);
            for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                values.add(whyWrong(i));
            }
            return values;
        }

        /**
         * @param values  the values of an entry
         * @param from    where the snapshot starts
         * @param reasons {@code true} if the snapshot also holds why each wrong answer is wrong
         * @return the snapshot, or empty if the values do not hold one there
         */
        static Optional<QuestionSnapshot> read(List<String> values, int from, boolean reasons) {
            if (values.size() < from + size(reasons)) {
                return Optional.empty();
            }
            try {
                int answersEnd = from + 1 + Question.ANSWER_COUNT;
                List<String> why = reasons ? values.subList(from + VALUES, from + VALUES + Question.ANSWER_COUNT)
                        : List.of();
                return Optional.of(new QuestionSnapshot(values.get(from), values.subList(from + 1, answersEnd),
                        Integer.parseInt(values.get(answersEnd)), values.get(answersEnd + 1),
                        values.get(answersEnd + 2), values.get(answersEnd + 3), why));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
    }

    private final Path file;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /**
     * @param dataDirectory the data folder of the game (created with the first entry)
     */
    public ActivityLog(Path dataDirectory) {
        this(dataDirectory, Clock.systemUTC());
    }

    /**
     * @param dataDirectory the data folder of the game (created with the first entry)
     * @param clock         the time source of the entries (tests use a fixed one)
     */
    ActivityLog(Path dataDirectory, Clock clock) {
        this.file = dataDirectory.resolve(FILE);
        this.clock = clock;
    }

    /**
     * Records that something happened. Never throws: if the log cannot be saved, the action itself still counts.
     *
     * @param kind   what happened
     * @param values the values of that kind of entry (see {@link Kind})
     * @return {@code true} if the entry was saved
     */
    public synchronized boolean record(Kind kind, Object... values) {
        List<String> texts = new ArrayList<>();
        for (Object value : values) {
            texts.add(shortened(String.valueOf(value)));
        }
        return add(kind, texts);
    }

    /**
     * Records that a question was added, edited or deleted, with the whole question: as it was before an edit or a
     * deletion, and as it is after an addition or an edit. Never throws, like {@link #record}.
     *
     * @param kind   {@link Kind#QUESTION_ADDED}, {@link Kind#QUESTION_EDITED} or {@link Kind#QUESTION_DELETED}
     * @param before the question as it was, or {@code null} for a new question
     * @param after  the question as it is now, or {@code null} for a deleted question
     * @return {@code true} if the entry was saved
     */
    public synchronized boolean recordQuestion(Kind kind, Question before, Question after) {
        Question shown = after != null ? after : before;
        if (shown == null) {
            return false;
        }
        List<String> texts = new ArrayList<>();
        texts.add(String.valueOf(shown.id()));
        texts.add(shortened(shown.text()));
        texts.add((before != null ? BEFORE : "") + (after != null ? AFTER : "") + WITH_REASONS);
        for (Question question : new Question[]{before, after}) {
            if (question != null) {
                // The texts of a question are kept whole (the question's own rules limit their length).
                QuestionSnapshot.of(question).values().forEach(value -> texts.add(value.replaceAll("\\s+", " ").strip()));
            }
        }
        return add(kind, texts);
    }

    /**
     * Records that questions were imported from a file, with the questions the import added (at most the first
     * {@value #MAX_IMPORTED_KEPT} of them whole). Never throws, like {@link #record}.
     *
     * @param kind     {@link Kind#QUESTIONS_IMPORTED} or {@link Kind#BANK_REPLACED}
     * @param fileName the name of the file
     * @param added    the questions the import added, as they are in the bank now
     * @return {@code true} if the entry was saved
     */
    public synchronized boolean recordImport(Kind kind, String fileName, List<Question> added) {
        List<String> texts = new ArrayList<>();
        texts.add(String.valueOf(added.size()));
        texts.add(shortened(fileName));
        texts.add(IMPORTED);
        for (Question question : added.subList(0, Math.min(MAX_IMPORTED_KEPT, added.size()))) {
            texts.add(String.valueOf(question.id()));
            QuestionSnapshot.of(question).values().forEach(value -> texts.add(value.replaceAll("\\s+", " ").strip()));
        }
        return add(kind, texts);
    }

    /**
     * Who made an entry: the username of the login it belongs to. That is the username of the entry itself for a
     * login or a new account, and otherwise the username of the nearest earlier login, new account or change of the
     * username.
     *
     * @param newestFirst the entries of the log, newest first (see {@link #entries()})
     * @param entry       an entry of that list
     * @return the username, or empty if the log does not hold it (an entry that was recorded without it, a failed
     *         login, or an entry that is not in the list)
     */
    public static Optional<String> actor(List<Entry> newestFirst, Entry entry) {
        Kind kind = entry.kind();
        if (kind == Kind.LOGIN_FAILED || kind == Kind.LOGIN_BLOCKED || kind == Kind.LOGIN_TAMPERED
                || kind == Kind.LOG_DAMAGED) {
            return Optional.empty();
        }
        if ((kind == Kind.LOGIN || kind == Kind.ACCOUNT_CREATED) && !entry.value(0).isEmpty()) {
            return Optional.of(entry.value(0));
        }
        int at = place(newestFirst, entry);
        for (int i = at + 1; at >= 0 && i < newestFirst.size(); i++) {
            Entry earlier = newestFirst.get(i);
            Kind was = earlier.kind();
            if (was == Kind.LOGIN || was == Kind.ACCOUNT_CREATED || was == Kind.USERNAME_CHANGED) {
                // The nearest of them decides: one that was recorded without a name leaves the user unknown.
                return earlier.value(0).isEmpty() ? Optional.empty() : Optional.of(earlier.value(0));
            }
        }
        return Optional.empty();
    }

    /**
     * @return where an entry stands in the list, or -1. The entry itself first: two entries of the same moment and
     *         kind are equal, but not the same place.
     */
    private static int place(List<Entry> newestFirst, Entry entry) {
        for (int i = 0; i < newestFirst.size(); i++) {
            if (newestFirst.get(i) == entry) {
                return i;
            }
        }
        return newestFirst.indexOf(entry);
    }

    /**
     * The wrong logins right before an entry: every failed login between it and the event before them that was not
     * a failed or blocked login.
     *
     * @param newestFirst the entries of the log, newest first (see {@link #entries()})
     * @param entry       an entry of that list
     * @return those failed logins, newest first; empty if there were none or the entry is not in the list
     */
    public static List<Entry> failedBefore(List<Entry> newestFirst, Entry entry) {
        List<Entry> failed = new ArrayList<>();
        int at = place(newestFirst, entry);
        if (at < 0) {
            return failed;
        }
        for (int i = at + 1; i < newestFirst.size(); i++) {
            Kind kind = newestFirst.get(i).kind();
            if (kind == Kind.LOGIN_FAILED) {
                failed.add(newestFirst.get(i));
            } else if (kind != Kind.LOGIN_BLOCKED) {
                break;
            }
        }
        return failed;
    }

    /**
     * @param value a value of an entry
     * @return the value on one line, cut to the length a line of the log shows
     */
    private static String shortened(String value) {
        String text = value.replaceAll("\\s+", " ").strip();
        return text.length() > MAX_VALUE_LENGTH ? text.substring(0, MAX_VALUE_LENGTH - 1) + "…" : text;
    }

    /**
     * Adds an entry with these values and saves the log.
     */
    private boolean add(Kind kind, List<String> texts) {
        try {
            List<Entry> entries = new ArrayList<>(readOrRestart());
            entries.add(new Entry(clock.instant(), kind, texts));
            if (entries.size() > MAX_ENTRIES) {
                entries = new ArrayList<>(entries.subList(entries.size() - MAX_ENTRIES, entries.size()));
            }
            write(entries);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * @return every entry, newest first. If the file was changed or damaged outside the game, it is kept aside and a new
     *         log is started with a {@link Kind#LOG_DAMAGED} entry.
     */
    public synchronized List<Entry> entries() {
        try {
            List<Entry> entries = new ArrayList<>(readOrRestart());
            Collections.reverse(entries);
            return entries;
        } catch (IOException e) {
            return List.of();
        }
    }

    // ------------------------------------------------------------------ the file

    /**
     * @return the entries of the file, oldest first: none if there is no file yet, or a new log that says the old one
     *         was damaged
     */
    private List<Entry> readOrRestart() throws IOException {
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            return read(Files.readAllBytes(file));
        } catch (IOException | RuntimeException damaged) {
            // Changed, replaced or broken outside the game: keep it for whoever investigates, and say so in a new log.
            Files.move(file, file.resolveSibling(FILE + ".damaged"), StandardCopyOption.REPLACE_EXISTING);
            List<Entry> restarted = List.of(new Entry(clock.instant(), Kind.LOG_DAMAGED, List.of()));
            write(restarted);
            return restarted;
        }
    }

    /**
     * @return the entries of the file content, oldest first
     * @throws IOException if the content is not a log of this game or was changed
     */
    private static List<Entry> read(byte[] data) throws IOException {
        byte[] plain = FileProtection.decrypt(data, key(), HEADER)
                .orElseThrow(() -> new IOException("The activity log was changed outside the game"));
        List<Entry> entries = new ArrayList<>();
        for (String line : new String(plain, StandardCharsets.UTF_8).split("\n")) {
            if (line.isEmpty()) {
                continue;
            }
            String[] parts = line.split("\t", -1);
            List<String> values = new ArrayList<>();
            for (int i = 2; i < parts.length; i++) {
                values.add(URLDecoder.decode(parts[i], StandardCharsets.UTF_8));
            }
            entries.add(new Entry(Instant.ofEpochMilli(Long.parseLong(parts[0])), Kind.valueOf(parts[1]), values));
        }
        return entries;
    }

    /**
     * Saves the entries, encrypted, replacing the file in one step.
     */
    private void write(List<Entry> entries) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Entry entry : entries) {
            text.append(entry.time().toEpochMilli()).append('\t').append(entry.kind().name());
            for (String value : entry.values()) {
                text.append('\t').append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
            text.append('\n');
        }
        FileProtection.writeBytes(file, FileProtection.encrypt(text.toString().getBytes(StandardCharsets.UTF_8), key(),
                HEADER, random));
    }

    /**
     * @return the key of the log, made from the program's own secret
     */
    private static SecretKey key() {
        return new SecretKeySpec(FileProtection.sealKey("admin-activity-log"), "AES");
    }
}
