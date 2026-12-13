package model;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.random.RandomGenerator;

/**
 * Singleton pattern (NFR-21): the one question bank of the program (FR-59–68). Every screen and every new game uses
 * the same instance, so an admin change is seen everywhere and the file is never written by two objects.
 * <ul>
 *     <li>On the first run it is filled with the {@link DefaultQuestions} and saved encrypted (NFR-34).</li>
 *     <li>Every add, edit and delete is saved at once (FR-68). If saving fails, the change is undone.</li>
 *     <li>A delete, or an edit that moves a question to another difficulty, is refused if fewer than 30 questions, or
 *         fewer than 10 of a difficulty, would remain (FR-67).</li>
 *     <li>If the file cannot be read the bank is "unavailable": games are Easy only (NFR-27) and nothing is saved, so
 *         the damaged file is not overwritten.</li>
 * </ul>
 * The bank is kept in one encrypted file (NFR-34), {@code data/questions.dat}, encrypted with AES-256-GCM, which hides
 * the questions and answers from anyone opening the file and detects any change to it. The 256-bit key is created
 * randomly the first time and kept in {@code data/questions.key} (S-03, TD-16), so no key is written in the program
 * code. Without that key, or after the file was changed by hand, the bank cannot be read. File layout: the bytes
 * {@code PQB1}, a fresh 12-byte nonce, then the encrypted question list with its 16-byte authentication tag; the
 * question list itself is a {@link Properties} text. The file is read and written through a
 * {@link QuestionFileCreator.Encrypted} (Factory Method pattern), see {@link EncryptedQuestionFile}.
 * <p>The admin can also import questions from a CSV file and export the whole bank to one (FR-65–68), through a
 * {@link QuestionFileCreator.Csv}.
 */
public final class QuestionBank {

    /** Fewest questions the bank may have (FR-59, FR-67). */
    public static final int MIN_TOTAL = 30;
    /** Fewest questions each difficulty may have (FR-59, FR-67). */
    public static final int MIN_PER_LEVEL = 10;
    /**
     * Where the database engine writes its messages: nowhere, so no log file appears next to the game. It must be a
     * public field of a public class for the engine to find it.
     */
    public static final java.io.OutputStream DATABASE_LOG = java.io.OutputStream.nullOutputStream();

    /** File name of the encrypted question bank inside the data folder. */
    private static final String BANK_FILE = "questions.dat";
    /** File name of the encryption key inside the data folder. */
    private static final String KEY_FILE = "questions.key";

    private final Path bankFile;
    /** Makes the encrypted file object of the bank (Factory Method pattern). */
    private final QuestionFileCreator bankFiles;

    private static QuestionBank uniqueInstance;

    private final List<Question> questions = new ArrayList<>();
    /** Why the bank cannot be used, or {@code null} when it works. */
    private UnreadableException.Reason loadProblem;

    /**
     * Loads the bank from its file, or creates the default bank on the first run.
     *
     * @param dataDirectory folder that holds the bank file and its key (created when saving)
     */
    QuestionBank(Path dataDirectory) {
        this.bankFile = dataDirectory.resolve(BANK_FILE);
        this.bankFiles = new QuestionFileCreator.Encrypted(dataDirectory.resolve(KEY_FILE));
        reload();
    }

    /**
     * @return the question bank of the program, loaded from the {@code data} folder the first time it is needed
     */
    public static synchronized QuestionBank instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new QuestionBank(Settings.dataDirectory());
        }
        return uniqueInstance;
    }

    /**
     * Reads the file again (or creates the default bank if there is none yet).
     */
    public synchronized void reload() {
        questions.clear();
        loadProblem = null;
        try {
            if (fileExists()) {
                questions.addAll(bankFiles.load(bankFile).questions());
                addMissingWhyWrong();
                addMissingTranslations();
            } else {
                List<Question> defaults = DefaultQuestions.all();
                writeFile(defaults);
                questions.addAll(defaults);
            }
        } catch (UnreadableException e) {
            loadProblem = e.reason();
        } catch (IOException e) {
            loadProblem = UnreadableException.Reason.DAMAGED;
        }
        if (loadProblem == null && Arrays.stream(Game.Level.values()).anyMatch(l -> count(l) == 0)) {
            loadProblem = UnreadableException.Reason.DAMAGED;
        }
        if (loadProblem != null) {
            questions.clear();
        }
    }

    /**
     * @return {@code true} if the bank was read and Medium and Hard games can be played (NFR-27)
     */
    public synchronized boolean isAvailable() {
        return loadProblem == null;
    }

    /**
     * @return why the bank cannot be used, or empty if it works
     */
    public synchronized Optional<UnreadableException.Reason> loadProblem() {
        return Optional.ofNullable(loadProblem);
    }

    /**
     * @param level a game level
     * @return {@code true} if that level can be played: Easy always, Medium and Hard only with a readable bank
     */
    public boolean canPlay(Game.Level level) {
        return level == Game.Level.EASY || isAvailable();
    }

    /**
     * @return all questions, ordered by id (FR-63)
     */
    public synchronized List<Question> questions() {
        return questions.stream().sorted(Comparator.comparingInt(Question::id)).toList();
    }

    /**
     * @param level a difficulty
     * @return how many questions have that difficulty
     */
    public synchronized int count(Game.Level level) {
        return (int) questions.stream().filter(q -> q.level() == level).count();
    }

    /**
     * A copy of the bank for one game (FR-45, FR-68): admin changes made during the game are used from the next game.
     *
     * @param rng random source for the shuffling
     * @return a new deck
     */
    public synchronized Question.Deck newDeck(RandomGenerator rng) {
        return new Question.Deck(List.copyOf(questions), rng);
    }

    /**
     * Adds a question with the next free id and saves the bank (FR-65, FR-68).
     *
     * @param draft the new question; its id is ignored
     * @return the saved question with its id
     * @throws IOException if the bank cannot be saved (the question is then not added)
     */
    public synchronized Question add(Question draft) throws IOException {
        requireAvailable();
        int nextId = questions.stream().mapToInt(Question::id).max().orElse(0) + 1;
        Question added = draft.withId(nextId);
        questions.add(added);
        saveOrUndo(() -> questions.remove(added));
        return added;
    }

    /**
     * Replaces the question with the same id and saves the bank (FR-66, FR-68).
     *
     * @param changed the edited question
     * @throws IOException              if the bank cannot be saved (the old question is then kept)
     * @throws IllegalArgumentException if no question has that id
     * @throws IllegalStateException    if the new difficulty would leave the old one with fewer than 10 questions
     */
    public synchronized void update(Question changed) throws IOException {
        requireAvailable();
        int index = indexOf(changed.id());
        Question old = questions.get(index);
        if (old.level() != changed.level() && count(old.level()) - 1 < MIN_PER_LEVEL) {
            throw new IllegalStateException(DeleteCheck.TOO_FEW_AT_LEVEL.name());
        }
        // The editor changes the English texts only. If none of the texts changed (for example only the level or the
        // topic did), the translations still fit and are kept; otherwise they no longer match and the English is shown.
        if (changed.translations().isEmpty() && old.text().equals(changed.text())
                && old.answers().equals(changed.answers()) && old.correctIndex() == changed.correctIndex()
                && old.explanation().equals(changed.explanation()) && old.whyWrong().equals(changed.whyWrong())) {
            changed = changed.withTranslations(old.translations());
        }
        questions.set(index, changed);
        saveOrUndo(() -> questions.set(index, old));
    }

    /**
     * @param id a question id
     * @return whether that question may be deleted (FR-67)
     */
    public synchronized DeleteCheck deleteProblem(int id) {
        Question q = questions.get(indexOf(id));
        if (questions.size() - 1 < MIN_TOTAL) {
            return DeleteCheck.TOO_FEW_TOTAL;
        }
        if (count(q.level()) - 1 < MIN_PER_LEVEL) {
            return DeleteCheck.TOO_FEW_AT_LEVEL;
        }
        return DeleteCheck.ALLOWED;
    }

    /**
     * Deletes a question and saves the bank (FR-67, FR-68). The screen asks for confirmation first.
     *
     * @param id the question to delete
     * @throws IOException           if the bank cannot be saved (the question is then kept)
     * @throws IllegalStateException if the delete is not allowed (see {@link #deleteProblem(int)})
     */
    public synchronized void delete(int id) throws IOException {
        requireAvailable();
        DeleteCheck check = deleteProblem(id);
        if (check != DeleteCheck.ALLOWED) {
            throw new IllegalStateException(check.name());
        }
        int index = indexOf(id);
        Question removed = questions.remove(index);
        saveOrUndo(() -> questions.add(index, removed));
    }

    /**
     * Saves the bank; if that fails, undoes the change that was just made in memory.
     */
    private void saveOrUndo(Runnable undo) throws IOException {
        try {
            writeFile(questions);
        } catch (IOException e) {
            undo.run();
            throw e;
        }
    }

    /**
     * Position of a question in the list.
     */
    private int indexOf(int id) {
        for (int i = 0; i < questions.size(); i++) {
            if (questions.get(i).id() == id) {
                return i;
            }
        }
        throw new IllegalArgumentException("No question with id " + id);
    }

    /**
     * Changes are refused while the bank file cannot be read, so it is not overwritten.
     */
    private void requireAvailable() {
        if (loadProblem != null) {
            throw new IllegalStateException("The question bank cannot be read: " + loadProblem);
        }
    }

    /**
     * @return {@code true} if a bank file exists (on the very first start it does not)
     */
    private boolean fileExists() {
        return Files.exists(bankFile);
    }

    /**
     * Encrypts and writes all questions through the bank's file creator (NFR-34).
     *
     * @param questions the whole bank
     * @throws IOException if the file cannot be written
     */
    private void writeFile(Collection<Question> questions) throws IOException {
        bankFiles.save(bankFile, questions);
    }

    /**
     * A bank file written before the wrong answers had explanations: every default question that is still unchanged
     * gets the explanations of its wrong answers, and the bank is saved once. Questions the admin wrote or changed are
     * left as they are.
     */
    private void addMissingWhyWrong() throws IOException {
        Map<String, Question> defaults = new HashMap<>();
        for (Question q : DefaultQuestions.all()) {
            defaults.put(q.text(), q);
        }
        boolean changed = false;
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            Question original = defaults.get(q.text());
            if (q.whyWrong().stream().allMatch(String::isEmpty) && original != null
                    && original.answers().equals(q.answers()) && original.correctIndex() == q.correctIndex()) {
                questions.set(i, q.withWhyWrong(original.whyWrong()));
                changed = true;
            }
        }
        if (changed) {
            writeFile(questions);
        }
    }

    /**
     * A bank file written before the questions were translated: every default question that is still unchanged gets
     * its Hebrew, Arabic and Russian texts, and the bank is saved once. Questions the admin wrote or changed are left
     * as they are.
     */
    private void addMissingTranslations() throws IOException {
        Map<String, Question> defaults = new HashMap<>();
        for (Question q : DefaultQuestions.all()) {
            defaults.put(q.text(), q);
        }
        boolean changed = false;
        for (int i = 0; i < questions.size(); i++) {
            Question q = questions.get(i);
            Question original = defaults.get(q.text());
            if (q.translations().isEmpty() && original != null && !original.translations().isEmpty()
                    && original.answers().equals(q.answers()) && original.correctIndex() == q.correctIndex()) {
                questions.set(i, q.withTranslations(original.translations()));
                changed = true;
            }
        }
        if (changed) {
            writeFile(questions);
        }
    }

    // ------------------------------------------------------------------ import and export (FR-65–68)

    /**
     * Works out what importing these questions would do, without changing anything, so the admin sees it first.
     * A question whose text is already in the bank (or earlier in the same file) is a duplicate and is skipped.
     *
     * @param incoming the questions read from the file
     * @param mode     add them to the bank, or replace the whole bank with them
     * @return the questions that would be added, the duplicates skipped and whether the import is allowed
     */
    public synchronized ImportPlan planImport(List<Question> incoming, ImportMode mode) {
        Set<String> seen = new HashSet<>();
        if (mode == ImportMode.ADD) {
            questions.forEach(q -> seen.add(key(q)));
        }
        List<Question> toAdd = new ArrayList<>();
        int duplicates = 0;
        for (Question q : incoming) {
            if (seen.add(key(q))) {
                toAdd.add(q);
            } else {
                duplicates++;
            }
        }
        DeleteCheck allowed = DeleteCheck.ALLOWED;
        if (mode == ImportMode.REPLACE) {
            if (toAdd.size() < MIN_TOTAL) {
                allowed = DeleteCheck.TOO_FEW_TOTAL;
            } else if (Arrays.stream(Game.Level.values())
                    .anyMatch(l -> toAdd.stream().filter(q -> q.level() == l).count() < MIN_PER_LEVEL)) {
                allowed = DeleteCheck.TOO_FEW_AT_LEVEL;
            }
        }
        return new ImportPlan(mode, toAdd, duplicates, allowed);
    }

    /**
     * Imports the questions of a plan and saves the bank once (FR-68). Added questions get the next free ids; a
     * replaced bank is numbered from 1. If saving fails, the bank stays as it was.
     *
     * @param plan a plan made by {@link #planImport(List, ImportMode)}
     * @return how many questions were added
     * @throws IOException           if the bank cannot be saved
     * @throws IllegalStateException if the plan is not allowed (too few questions would remain) or the bank cannot be
     *                               read
     */
    public synchronized int importQuestions(ImportPlan plan) throws IOException {
        requireAvailable();
        if (plan.allowed() != DeleteCheck.ALLOWED) {
            throw new IllegalStateException(plan.allowed().name());
        }
        List<Question> before = new ArrayList<>(questions);
        int nextId = plan.mode() == ImportMode.REPLACE ? 1
                : questions.stream().mapToInt(Question::id).max().orElse(0) + 1;
        if (plan.mode() == ImportMode.REPLACE) {
            questions.clear();
        }
        for (Question q : plan.toAdd()) {
            questions.add(q.withId(nextId++));
        }
        saveOrUndo(() -> {
            questions.clear();
            questions.addAll(before);
        });
        return plan.toAdd().size();
    }

    /**
     * Writes every question of the bank to a file the admin chose, ordered by id.
     *
     * @param creator makes the file object of the chosen format (for example {@link QuestionFileCreator.Csv})
     * @param target  the file to write
     * @throws IOException           if the file cannot be written
     * @throws IllegalStateException if the bank cannot be read
     */
    public synchronized void export(QuestionFileCreator creator, Path target) throws IOException {
        requireAvailable();
        creator.save(target, questions());
    }

    /**
     * Two questions with the same text, ignoring letter case and spaces at the ends, are the same question.
     */
    private static String key(Question q) {
        return q.text().strip().toLowerCase(Locale.ROOT);
    }

    /**
     * How an import treats the questions already in the bank.
     */
    public enum ImportMode {
        /** The imported questions are added to the bank. */
        ADD,
        /** The bank is replaced by the imported questions. */
        REPLACE
    }

    /**
     * What an import will do.
     *
     * @param mode       add or replace
     * @param toAdd      the questions that will be added, in file order
     * @param duplicates questions skipped because the same question is already in the bank or earlier in the file
     * @param allowed    {@link DeleteCheck#ALLOWED}, or why replacing would leave too few questions (FR-67)
     */
    public record ImportPlan(ImportMode mode, List<Question> toAdd, int duplicates, DeleteCheck allowed) {

        /**
         * Keeps an unchangeable copy.
         */
        public ImportPlan {
            toAdd = List.copyOf(toAdd);
        }
    }

    /**
     * The bank file exists but cannot be used: missing key, changed or damaged file (NFR-27, NFR-34).
     */
    public static final class UnreadableException extends IOException {

        private static final long serialVersionUID = 1L;

        private final Reason reason;

        /**
         * @param reason why the bank cannot be used; the screens show it in the player's language
         */
        public UnreadableException(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        /**
         * @return why the bank cannot be used
         */
        public Reason reason() {
            return reason;
        }

        /**
         * Why a question bank cannot be used.
         */
        public enum Reason {
            /** The key file is missing or damaged, so the bank cannot be decrypted. */
            KEY_MISSING,
            /** The bank was changed outside the program: the AES-GCM check failed (NFR-34). */
            CHANGED,
            /** The file is not a question bank or its content is broken. */
            DAMAGED
        }
    }

    /**
     * Whether a question may be removed from its difficulty (FR-67).
     */
    public enum DeleteCheck {
        /** The question may be deleted. */
        ALLOWED,
        /** Fewer than 30 questions would remain. */
        TOO_FEW_TOTAL,
        /** Fewer than 10 questions of that difficulty would remain. */
        TOO_FEW_AT_LEVEL
    }

    /**
     * The questions the bank starts with on the very first run (FR-59): 81 questions. 36 of them, 12 per difficulty,
     * are about Agile, MVC, design patterns, quality assurance and software design; 27 are about architectural patterns
     * (5 easy, 10 medium, 12 hard); and 18, two of each difficulty per topic, are about requirements, reviews and
     * maintenance. All 81 are also in questions_Panther.xlsx. They are data, not code: the
     * file {@code default_questions.csv} next to this class holds them with their Hebrew, Arabic and Russian texts, in
     * the same table as a question file the admin exports ({@link CsvQuestionFile}). After that first run the questions
     * live only in the encrypted bank file and the admin can change them.
     */
    static final class DefaultQuestions {

        /** The file with the starting questions, next to this class. */
        private static final String FILE = "default_questions.csv";

        /**
         * Only a static list; no objects of this class are created.
         */
        private DefaultQuestions() {
        }

        /**
         * @return the starting questions with ids 1, 2, 3, ...
         * @throws IllegalStateException if the file of the starting questions is missing from the program or a row
         *                               of it is not a valid question
         */
        static List<Question> all() {
            QuestionFile.Contents contents;
            try (java.io.InputStream in = QuestionBank.class.getResourceAsStream(FILE)) {
                if (in == null) {
                    throw new IllegalStateException("The starting questions are missing: " + FILE);
                }
                contents = CsvQuestionFile.parse(Csv.decode(in.readAllBytes()));
            } catch (IOException e) {
                throw new IllegalStateException("The starting questions cannot be read: " + FILE, e);
            }
            if (!contents.problems().isEmpty()) {
                throw new IllegalStateException("The starting questions have invalid rows: " + contents.problems());
            }
            List<Question> numbered = new ArrayList<>();
            int id = 1;
            for (Question q : contents.questions()) {
                numbered.add(q.withId(id++));
            }
            return numbered;
        }
    }
}
