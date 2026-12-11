package model;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;

/**
 * Factory Method pattern (NFR-21), a concrete Product: questions in an Excel workbook (.xlsx), for importing and
 * exporting questions (FR-65–68). The sheet has exactly the columns of the CSV file ({@link CsvQuestionFile#HEADER})
 * and is read by the same rules: every bad row is reported with its row number as Excel shows it, and the good rows
 * are still read.
 */
final class ExcelQuestionFile implements QuestionFile {

    private final Path path;

    /**
     * @param path the workbook
     */
    ExcelQuestionFile(Path path) {
        this.path = path;
    }

    /**
     * Reads every question row of the first sheet.
     *
     * @throws QuestionFile.NotAQuestionFileException if the file is not a readable workbook, is empty or its first
     *                                                row is not the heading
     * @throws IOException                            if the file cannot be read
     */
    @Override
    public Contents read() throws IOException {
        try {
            return CsvQuestionFile.fromCells(Spreadsheet.read(path));
        } catch (Spreadsheet.UnreadableException e) {
            throw new QuestionFile.NotAQuestionFileException(
                    QuestionFile.NotAQuestionFileException.Reason.NOT_SPREADSHEET);
        }
    }

    /**
     * Writes all questions with the heading to a one-sheet workbook, replacing the file in one step.
     */
    @Override
    public void write(Collection<Question> questions) throws IOException {
        Spreadsheet.write(path, "Questions", CsvQuestionFile.rowsOf(questions));
    }
}
