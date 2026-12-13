package model;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

/**
 * Factory Method pattern (NFR-21), the Product: one file of questions, whatever its format. The question bank keeps its
 * questions in an encrypted database ({@link DatabaseQuestionFile}); the admin imports and exports questions as a CSV file
 * that Excel can open ({@link CsvQuestionFile}) or as an Excel workbook ({@link ExcelQuestionFile}). Code that reads or writes questions works only with this interface;
 * which kind of file it gets is decided by a {@link QuestionFileCreator}.
 */
public interface QuestionFile {

    /**
     * Reads every question of the file.
     *
     * @return the questions that could be read, and a problem for every row that could not
     * @throws IOException if the file cannot be read at all
     */
    Contents read() throws IOException;

    /**
     * Writes these questions, replacing the whole file.
     *
     * @param questions the questions to keep in the file
     * @throws IOException if the file cannot be written
     */
    void write(Collection<Question> questions) throws IOException;

    /**
     * What was read from a file.
     *
     * @param questions the questions that could be read, in file order
     * @param problems  one entry for every row that could not be read, in file order
     */
    record Contents(List<Question> questions, List<RowProblem> problems) {

        /**
         * Keeps unchangeable copies.
         */
        public Contents {
            questions = List.copyOf(questions);
            problems = List.copyOf(problems);
        }
    }

    /**
     * One row of an imported file that is not a valid question; the admin sees its row number and what is wrong.
     *
     * @param row      the row number in the file, counting the heading as row 1, as Excel shows it
     * @param reason   what is wrong with the row
     * @param broken   for {@link Reason#INVALID_QUESTION}: every question rule the row breaks (FR-65)
     */
    record RowProblem(int row, Reason reason, List<Question.Problem> broken) {

        /**
         * Keeps an unchangeable copy.
         */
        public RowProblem {
            broken = List.copyOf(broken);
        }

        /**
         * Why a row could not be read.
         */
        public enum Reason {
            /** The row does not have one value for every column. */
            COLUMN_COUNT,
            /** The difficulty is not Easy, Medium or Hard. */
            UNKNOWN_LEVEL,
            /** The topic is not one of the course topics. */
            UNKNOWN_TOPIC,
            /** The correct answer is not a number from 1 to 4. */
            CORRECT_NOT_1_TO_4,
            /** The question breaks one or more question rules (FR-65). */
            INVALID_QUESTION
        }
    }

    /**
     * The chosen file is not a question file at all, so nothing in it can be imported.
     */
    final class NotAQuestionFileException extends IOException {

        private static final long serialVersionUID = 1L;

        private final Reason reason;

        /**
         * @param reason why the file is not a question file
         */
        public NotAQuestionFileException(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        /**
         * @return why the file is not a question file
         */
        public Reason reason() {
            return reason;
        }

        /**
         * Why a file is not a question file.
         */
        public enum Reason {
            /** The file has no rows. */
            EMPTY,
            /** The file is not UTF-8 text (for example an .xlsx file). */
            NOT_TEXT,
            /** The first row is not the heading of a question file. */
            WRONG_HEADING,
            /** The file is not an Excel workbook (.xlsx) that can be read. */
            NOT_SPREADSHEET
        }
    }
}
