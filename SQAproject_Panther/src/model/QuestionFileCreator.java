package model;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Factory Method pattern (NFR-21), the Creator. Reading and writing questions is the same for every kind of file:
 * create the file object, then read it or write it. Only the kind of file differs, so each subclass decides it in
 * the factory method {@link #createFile(Path)}:
 * <ul>
 *     <li>{@link Csv} creates a {@link CsvQuestionFile} and {@link Excel} an {@link ExcelQuestionFile}, for importing
 *         and exporting questions (FR-65–68); {@link #forFile(Path)} picks one by the file name;</li>
 *     <li>{@link Database} creates a {@link DatabaseQuestionFile}, the question bank's own database (NFR-34);</li>
 *     <li>{@link Encrypted} creates an {@link EncryptedQuestionFile}, the question bank's encrypted file; a bank
 *         in such a file is moved into the database once.</li>
 * </ul>
 * The question bank and the admin screens call {@link #load(Path)} and {@link #save(Path, Collection)} and never name
 * a concrete file class, so a new file format needs only a new subclass.
 */
public abstract class QuestionFileCreator {

    /**
     * The factory method: makes the file object of this creator's format.
     *
     * @param path where the file is
     * @return a file object for that path
     */
    protected abstract QuestionFile createFile(Path path);

    /**
     * Reads every question of a file.
     *
     * @param path the file
     * @return the questions that could be read, and a problem for every row that could not
     * @throws IOException if the file cannot be read at all
     */
    public final QuestionFile.Contents load(Path path) throws IOException {
        return createFile(path).read();
    }

    /**
     * Writes questions to a file, replacing it.
     *
     * @param path      the file
     * @param questions the questions to write
     * @throws IOException if the file cannot be written
     */
    public final void save(Path path, Collection<Question> questions) throws IOException {
        createFile(path).write(questions);
    }

    /**
     * The creator for an import or export file chosen by the admin: an Excel workbook for a {@code .xlsx} file,
     * otherwise a CSV file.
     *
     * @param path the chosen file
     * @return the creator of that kind of file
     */
    public static QuestionFileCreator forFile(Path path) {
        return Spreadsheet.isExcel(path) ? new Excel() : new Csv();
    }

    /**
     * Concrete creator of CSV files that Excel can open, for import and export.
     */
    public static final class Csv extends QuestionFileCreator {

        @Override
        protected QuestionFile createFile(Path path) {
            return new CsvQuestionFile(path);
        }

        /**
         * The questions as the text of a CSV file, without writing a file. An online match uses it to hand the
         * questions of the host to the other computers of the room, so they never lie unprotected on a disk.
         *
         * @param questions the questions
         * @return the same text a CSV export of these questions has
         */
        public static String toText(Collection<Question> questions) {
            return model.Csv.text(CsvQuestionFile.rowsOf(questions));
        }

        /**
         * Reads questions from the text of a CSV file, without reading a file.
         *
         * @param text a text written by {@link #toText}
         * @return the questions, in the same order
         * @throws IOException if the text is not a question table
         */
        public static List<Question> fromText(String text) throws IOException {
            return CsvQuestionFile.parse(text).questions();
        }
    }

    /**
     * Concrete creator of Excel workbooks (.xlsx), for import and export.
     */
    public static final class Excel extends QuestionFileCreator {

        @Override
        protected QuestionFile createFile(Path path) {
            return new ExcelQuestionFile(path);
        }
    }

    /**
     * Concrete creator of the question bank's database (NFR-34), encrypted with the key kept next to it.
     */
    public static final class Database extends QuestionFileCreator {

        private final Path keyFile;

        /**
         * @param keyFile the file that holds the bank's key
         */
        public Database(Path keyFile) {
            this.keyFile = Objects.requireNonNull(keyFile);
        }

        @Override
        protected QuestionFile createFile(Path path) {
            return new DatabaseQuestionFile(path, keyFile);
        }
    }

    /**
     * Concrete creator of the question bank's encrypted file, which uses the key kept next to it. A bank in such a
     * file is moved into the database once.
     */
    public static final class Encrypted extends QuestionFileCreator {

        private final Path keyFile;

        /**
         * @param keyFile the file that holds the bank's encryption key
         */
        public Encrypted(Path keyFile) {
            this.keyFile = Objects.requireNonNull(keyFile);
        }

        @Override
        protected QuestionFile createFile(Path path) {
            return new EncryptedQuestionFile(path, keyFile);
        }
    }
}
