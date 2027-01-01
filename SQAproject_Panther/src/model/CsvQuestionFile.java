package model;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;

/**
 * Factory Method pattern (NFR-21), a concrete Product: questions in a CSV file that Excel and other spreadsheet
 * programs can open, for importing and exporting questions (FR-65–68).
 * <ul>
 *     <li>Row 1 is the heading {@link #HEADER}; every other row is one question.</li>
 *     <li>The difficulty is Easy, Medium or Hard; the topic is one of the course topics, written as on the screen
 *         (for example "Design patterns") or as in the program (for example {@code DESIGN_PATTERNS}); the correct
 *         answer is its number, 1 to 4.</li>
 *     <li>The next four columns say why each answer is wrong; the one of the correct answer stays empty. They may be
 *         left out.</li>
 *     <li>Then come the translations, ten columns per language in the order of {@link Question#LANGUAGES} (Hebrew,
 *         Arabic, Russian, Spanish): the question, the four answers, the explanation and why each answer is wrong,
 *         each heading ending with the language code, for example {@code question_he}. They may be left out, and a
 *         cell left empty is shown in English. A file written before Spanish was added has only the first three
 *         languages; it is still read.</li>
 *     <li>A value with a comma, a quote or a line break is written in quotes, with every quote doubled (RFC 4180).
 *         The file is UTF-8 and starts with a byte order mark, so Excel shows Hebrew, Arabic, Russian and Spanish
 *         correctly.</li>
 * </ul>
 * Reading never stops at a bad row: every bad row is reported with its row number and the reason, and the good rows
 * are still read. The id column is only for the admin's reference; the bank gives imported questions new ids.
 */
final class CsvQuestionFile implements QuestionFile {

    /** The columns of one translation: question, four answers, explanation, four explanations of wrong answers. */
    private static final List<String> TRANSLATION_FIELDS = List.of("question", "answer1", "answer2", "answer3",
            "answer4", "explanation", "whyWrong1", "whyWrong2", "whyWrong3", "whyWrong4");
    /** The heading row, which is also the order of the columns. */
    static final List<String> HEADER = heading();
    /** Columns without the four explanations of wrong answers, which may be left out. */
    private static final int REQUIRED_COLUMNS = 10;
    /** Columns of the English question, without the translations, which may be left out. */
    private static final int ENGLISH_COLUMNS = 14;

    /**
     * @return the English columns, then the ten columns of each translation
     */
    private static List<String> heading() {
        List<String> columns = new ArrayList<>(List.of("id", "level", "topic", "question", "answer1", "answer2",
                "answer3", "answer4", "correct", "explanation", "whyWrong1", "whyWrong2", "whyWrong3", "whyWrong4"));
        for (String language : Question.LANGUAGES) {
            for (String field : TRANSLATION_FIELDS) {
                columns.add(field + "_" + language);
            }
        }
        return List.copyOf(columns);
    }

    private final Path path;

    /**
     * @param path the CSV file
     */
    CsvQuestionFile(Path path) {
        this.path = path;
    }

    /**
     * Reads every question row.
     *
     * @return the valid questions (with id 0) and a problem for every bad row
     * @throws IOException                            if the file cannot be read
     * @throws QuestionFile.NotAQuestionFileException if the file is empty, is not UTF-8 text or its first row is not
     *                                                the heading
     */
    @Override
    public Contents read() throws IOException {
        String text;
        try {
            text = Csv.decode(Files.readAllBytes(path));
        } catch (CharacterCodingException e) {
            throw new QuestionFile.NotAQuestionFileException(QuestionFile.NotAQuestionFileException.Reason.NOT_TEXT);
        }
        return parse(text);
    }

    /**
     * Writes all questions with the heading, replacing the file in one step.
     *
     * @param questions the questions to export
     * @throws IOException if the file cannot be written
     */
    @Override
    public void write(Collection<Question> questions) throws IOException {
        String out = Csv.text(rowsOf(questions));
        Path absolute = path.toAbsolutePath();
        if (absolute.getParent() != null) {
            Files.createDirectories(absolute.getParent());
        }
        Path temporary = Files.createTempFile(absolute.getParent(), "questions", ".tmp");
        try {
            Files.writeString(temporary, out, StandardCharsets.UTF_8);
            Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Turns the text of a CSV file into questions and row problems.
     *
     * @param text the whole file
     * @return what could be read
     * @throws QuestionFile.NotAQuestionFileException if the text is empty or its first row is not the heading
     */
    static Contents parse(String text) throws QuestionFile.NotAQuestionFileException {
        return contents(Csv.rows(Csv.withoutBom(text)), false);
    }

    /**
     * The heading and one row per question, in the column order of {@link #HEADER}: the same table in a CSV file and
     * in an Excel workbook.
     *
     * @param questions the questions
     * @return the heading row, then one row per question
     */
    static List<List<String>> rowsOf(Collection<Question> questions) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(HEADER);
        for (Question q : questions) {
            List<String> row = new ArrayList<>();
            row.add(String.valueOf(q.id()));
            row.add(q.level().displayName());
            row.add(topicName(q.topic()));
            row.add(q.text());
            row.addAll(q.answers());
            row.add(String.valueOf(q.correctIndex() + 1));
            row.add(q.explanation());
            for (int i = 0; i < Question.ANSWER_COUNT; i++) {
                row.add(q.whyWrong(i));
            }
            for (String language : Question.LANGUAGES) {
                Question.Translation t = q.translations().getOrDefault(language,
                        new Question.Translation("", List.of(), "", List.of()));
                row.add(t.text());
                row.addAll(t.answers());
                row.add(t.explanation());
                row.addAll(t.whyWrong());
            }
            rows.add(row);
        }
        return rows;
    }

    /**
     * Turns the rows of a spreadsheet (an Excel sheet) into questions and row problems, by the same rules as a CSV
     * file. Row {@code i} of the list is row {@code i + 1} of the sheet. Empty cells at the end of a row are left out
     * by spreadsheets, so shorter rows are filled up to the width of the heading.
     *
     * @param cells the rows of the sheet
     * @return what could be read
     * @throws QuestionFile.NotAQuestionFileException if the sheet is empty or its first row is not the heading
     */
    static Contents fromCells(List<List<String>> cells) throws QuestionFile.NotAQuestionFileException {
        List<Csv.Row> rows = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            rows.add(new Csv.Row(i + 1, new ArrayList<>(cells.get(i))));
        }
        return contents(rows, true);
    }

    /**
     * Checks the heading and reads every other row.
     *
     * @param pad {@code true} to fill short rows up to the width of the heading (spreadsheets leave out empty cells)
     */
    private static Contents contents(List<Csv.Row> rows, boolean pad) throws QuestionFile.NotAQuestionFileException {
        rows = new ArrayList<>(rows);
        rows.removeIf(row -> row.cells().stream().allMatch(v -> v == null || v.isBlank()));
        if (rows.isEmpty()) {
            throw new QuestionFile.NotAQuestionFileException(QuestionFile.NotAQuestionFileException.Reason.EMPTY);
        }
        List<String> heading = rows.get(0).cells().stream().map(h -> h.strip().toLowerCase(Locale.ROOT)).toList();
        List<String> expected = HEADER.stream().map(h -> h.toLowerCase(Locale.ROOT)).toList();
        if (!isKnownHeading(heading, expected)) {
            throw new QuestionFile.NotAQuestionFileException(QuestionFile.NotAQuestionFileException.Reason.WRONG_HEADING);
        }
        List<Question> questions = new ArrayList<>();
        List<RowProblem> problems = new ArrayList<>();
        int columns = heading.size();
        for (Csv.Row row : rows.subList(1, rows.size())) {
            List<String> values = row.cells();
            if (pad) {
                values = new ArrayList<>(values);
                while (values.size() < columns) {
                    values.add("");
                }
                while (values.size() > columns && values.get(values.size() - 1).isBlank()) {
                    values.remove(values.size() - 1);
                }
            }
            readRow(values, row.line(), columns, questions, problems);
        }
        return new Contents(questions, problems);
    }

    /**
     * A heading the game reads: the required columns only, the English columns, or the English columns followed by the
     * complete columns of the first one, two, ... translations (so a file written before a language was added is still
     * read).
     *
     * @param heading  the heading of the file, in lower case
     * @param expected {@link #HEADER} in lower case
     * @return {@code true} if the file has one of these headings
     */
    private static boolean isKnownHeading(List<String> heading, List<String> expected) {
        if (heading.equals(expected.subList(0, REQUIRED_COLUMNS))) {
            return true;
        }
        int size = heading.size();
        boolean wholeLanguages = size >= ENGLISH_COLUMNS && size <= expected.size()
                && (size - ENGLISH_COLUMNS) % TRANSLATION_FIELDS.size() == 0;
        return wholeLanguages && heading.equals(expected.subList(0, size));
    }

    /**
     * Reads one question row: adds the question, or the reason it cannot be read.
     */
    private static void readRow(List<String> row, int rowNumber, int columns, List<Question> questions,
                                List<RowProblem> problems) {
        if (row.size() != columns) {
            problems.add(new RowProblem(rowNumber, RowProblem.Reason.COLUMN_COUNT, List.of()));
            return;
        }
        Optional<Game.Level> level = parseLevel(row.get(1));
        if (level.isEmpty()) {
            problems.add(new RowProblem(rowNumber, RowProblem.Reason.UNKNOWN_LEVEL, List.of()));
            return;
        }
        Optional<Question.Topic> topic = parseTopic(row.get(2));
        if (topic.isEmpty()) {
            problems.add(new RowProblem(rowNumber, RowProblem.Reason.UNKNOWN_TOPIC, List.of()));
            return;
        }
        int correct;
        try {
            correct = Integer.parseInt(row.get(8).strip()) - 1;
        } catch (NumberFormatException e) {
            correct = -1;
        }
        if (correct < 0 || correct >= Question.ANSWER_COUNT) {
            problems.add(new RowProblem(rowNumber, RowProblem.Reason.CORRECT_NOT_1_TO_4, List.of()));
            return;
        }
        List<String> answers = row.subList(4, 8);
        List<String> whyWrong = columns > REQUIRED_COLUMNS ? row.subList(10, 14) : List.of();
        List<Question.Problem> broken = Question.problems(row.get(3), answers, correct, row.get(9), level.get(),
                topic.get(), whyWrong);
        if (!broken.isEmpty()) {
            problems.add(new RowProblem(rowNumber, RowProblem.Reason.INVALID_QUESTION, broken));
            return;
        }
        Map<String, Question.Translation> translations = new HashMap<>();
        int languagesInFile = columns > ENGLISH_COLUMNS ? (columns - ENGLISH_COLUMNS) / TRANSLATION_FIELDS.size() : 0;
        int at = ENGLISH_COLUMNS;
        for (String language : Question.LANGUAGES.subList(0, languagesInFile)) {
            translations.put(language, new Question.Translation(row.get(at), row.subList(at + 1, at + 5),
                    row.get(at + 5), row.subList(at + 6, at + 10)));
            at += TRANSLATION_FIELDS.size();
        }
        questions.add(new Question(0, row.get(3), answers, correct, row.get(9), level.get(), topic.get(), whyWrong,
                translations));
    }

    /**
     * @param value Easy, Medium or Hard, in any letter case
     * @return the difficulty, or empty if it is none of them
     */
    static Optional<Game.Level> parseLevel(String value) {
        String v = value == null ? "" : value.strip();
        for (Game.Level level : Game.Level.values()) {
            if (level.name().equalsIgnoreCase(v) || level.displayName().equalsIgnoreCase(v)) {
                return Optional.of(level);
            }
        }
        return Optional.empty();
    }

    /**
     * @param value a topic as on the screen ("Design patterns"), as in the program ({@code DESIGN_PATTERNS}), or with
     *              spaces or underscores in any letter case
     * @return the topic, or empty if it is not a course topic
     */
    static Optional<Question.Topic> parseTopic(String value) {
        String v = value == null ? "" : value.strip().replace(' ', '_').replace('-', '_');
        for (Question.Topic topic : Question.Topic.values()) {
            if (topic.name().equalsIgnoreCase(v)) {
                return Optional.of(topic);
            }
        }
        return Optional.empty();
    }

    /**
     * @param topic a course topic
     * @return its name as written in the file, for example "Design patterns" or "MVC"
     */
    static String topicName(Question.Topic topic) {
        if (topic == Question.Topic.MVC) {
            return "MVC";
        }
        String words = topic.name().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
