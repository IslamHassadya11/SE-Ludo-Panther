package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Excel workbooks (.xlsx) used to import and export the questions and the game history (FR-57, FR-58,
 * FR-65–68): a workbook the game writes is read back unchanged, a workbook made by Excel itself is read correctly, and
 * a file that is not a workbook is refused with its reason.
 */
class SpreadsheetTest {

    @TempDir
    Path dir;

    /**
     * A file name that ends with .xlsx is an Excel workbook, whatever the letter case; any other name is a CSV file.
     * The question files follow the same choice.
     */
    @Test
    void theFileNameDecidesTheKindOfFile() {
        assertAll(
                () -> assertTrue(Spreadsheet.isExcel(dir.resolve("questions.xlsx"))),
                () -> assertTrue(Spreadsheet.isExcel(dir.resolve("QUESTIONS.XLSX"))),
                () -> assertFalse(Spreadsheet.isExcel(dir.resolve("questions.csv"))),
                () -> assertFalse(Spreadsheet.isExcel(dir.resolve("questions.xls"))),
                () -> assertInstanceOf(QuestionFileCreator.Excel.class,
                        QuestionFileCreator.forFile(dir.resolve("q.xlsx"))),
                () -> assertInstanceOf(QuestionFileCreator.Csv.class,
                        QuestionFileCreator.forFile(dir.resolve("q.csv"))),
                () -> assertInstanceOf(ExcelQuestionFile.class,
                        new QuestionFileCreator.Excel().createFile(dir.resolve("q.xlsx"))));
    }

    /**
     * Every question of the game, saved to an Excel workbook, comes back exactly as it was saved, with its
     * explanations of the wrong answers.
     */
    @Test
    void questionsSavedToExcelComeBackUnchanged() throws IOException {
        List<Question> questions = QuestionBank.DefaultQuestions.all();
        Path file = dir.resolve("questions_Panther.xlsx");
        new QuestionFileCreator.Excel().save(file, questions);
        QuestionFile.Contents read = new QuestionFileCreator.Excel().load(file);
        assertTrue(read.problems().isEmpty());
        assertEquals(questions.size(), read.questions().size());
        for (int i = 0; i < questions.size(); i++) {
            Question a = questions.get(i);
            Question b = read.questions().get(i);
            assertEquals(a.text(), b.text());
            assertEquals(a.answers(), b.answers());
            assertEquals(a.correctIndex(), b.correctIndex());
            assertEquals(a.explanation(), b.explanation());
            assertEquals(a.whyWrong(), b.whyWrong());
            assertEquals(a.level(), b.level());
            assertEquals(a.topic(), b.topic());
        }
    }

    /**
     * Commas, quotes, line breaks, the signs &amp; &lt; &gt;, Hebrew, Arabic and Russian letters, numbers with leading
     * zeros and empty cells between full ones are kept letter for letter in a workbook.
     */
    @Test
    void workbookKeepsEveryCellAsWritten() throws IOException {
        List<List<String>> rows = List.of(
                List.of("id", "text", "note"),
                List.of("007", "One, \"two\"\nthree", "A & B < C > D"),
                List.of("2", "מה עושה ה-Model? ما هو Model؟ Что делает Model?", ""),
                List.of("3", "", "after an empty cell"));
        Path file = dir.resolve("cells.xlsx");
        Spreadsheet.write(file, "Test", rows);
        List<List<String>> read = Spreadsheet.read(file);
        assertEquals(rows.get(0), read.get(0));
        assertEquals(rows.get(1), read.get(1));
        assertEquals(List.of("2", "מה עושה ה-Model? ما هو Model؟ Что делает Model?"), read.get(2),
                "an empty cell at the end of a row is not kept");
        assertEquals(rows.get(3), read.get(3));
    }

    /**
     * A workbook saved by Excel itself, which keeps its texts in a shared list, writes numbers and TRUE/FALSE as
     * values, and leaves out empty cells and rows, is read with every cell in its right place.
     */
    @Test
    void workbookMadeByExcelIsRead() throws IOException {
        Path file = dir.resolve("excel.xlsx");
        String sheet = """
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
                <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="s"><v>1</v></c></row>
                <row r="3"><c r="A3"><v>42.50</v></c><c r="B3" t="b"><v>1</v></c>
                <c r="C3" t="inlineStr"><is><t>inline</t></is></c></row>
                </sheetData></worksheet>""";
        String shared = """
                <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <si><t>first</t></si><si><r><t>sec</t></r><r><t>ond</t></r></si></sst>""";
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
            zip.write(sheet.getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("xl/sharedStrings.xml"));
            zip.write(shared.getBytes(StandardCharsets.UTF_8));
        }
        List<List<String>> read = Spreadsheet.read(file);
        assertEquals(3, read.size());
        assertEquals(List.of("first", "", "second"), read.get(0));
        assertEquals(List.of(), read.get(1), "the missing row 2 is an empty row");
        assertEquals(List.of("42.5", "TRUE", "inline"), read.get(2));
    }

    /**
     * A file named .xlsx that is not a workbook (here plain text, and a ZIP without a sheet) is refused as not a
     * workbook, and an import of questions from it is refused as not a spreadsheet, so nothing is imported.
     */
    @Test
    void fileThatIsNotAWorkbookIsRefused() throws IOException {
        Path text = dir.resolve("text.xlsx");
        Files.writeString(text, "id,level,topic\n1,Easy,MVC\n");
        Spreadsheet.UnreadableException e = assertThrows(Spreadsheet.UnreadableException.class,
                () -> Spreadsheet.read(text));
        assertEquals(Spreadsheet.UnreadableException.Reason.NOT_WORKBOOK, e.reason());

        Path noSheet = dir.resolve("nosheet.xlsx");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("readme.txt"));
            zip.write("hello".getBytes(StandardCharsets.UTF_8));
        }
        Files.write(noSheet, bytes.toByteArray());
        assertThrows(Spreadsheet.UnreadableException.class, () -> Spreadsheet.read(noSheet));

        QuestionFile.NotAQuestionFileException q = assertThrows(QuestionFile.NotAQuestionFileException.class,
                () -> new QuestionFileCreator.Excel().load(text));
        assertEquals(QuestionFile.NotAQuestionFileException.Reason.NOT_SPREADSHEET, q.reason());
    }

    /**
     * A CSV file that is not text in UTF-8, for example an old Excel .xls file renamed to .csv, is refused as not
     * text.
     */
    @Test
    void csvThatIsNotTextIsRefused() throws IOException {
        Path file = dir.resolve("old.csv");
        Files.write(file, new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1,
                0x1A, (byte) 0xE1, (byte) 0xFF, (byte) 0xFE});
        Spreadsheet.UnreadableException e = assertThrows(Spreadsheet.UnreadableException.class,
                () -> Spreadsheet.read(file));
        assertEquals(Spreadsheet.UnreadableException.Reason.NOT_TEXT, e.reason());
    }

    /**
     * Columns are named as in Excel (A to Z, then AA, AB, ...), and a cell name such as AB12 gives back its column.
     */
    @Test
    void columnsAreNamedAsInExcel() {
        assertAll(
                () -> assertEquals("A", Spreadsheet.columnName(0)),
                () -> assertEquals("Z", Spreadsheet.columnName(25)),
                () -> assertEquals("AA", Spreadsheet.columnName(26)),
                () -> assertEquals("AB", Spreadsheet.columnName(27)),
                () -> assertEquals(0, Spreadsheet.columnIndex("A1")),
                () -> assertEquals(27, Spreadsheet.columnIndex("AB12")));
        for (int i = 0; i < 200; i++) {
            assertEquals(i, Spreadsheet.columnIndex(Spreadsheet.columnName(i)));
        }
    }

    /**
     * The game history exported to an Excel workbook and to a CSV file is imported on another computer with every
     * game; importing the same file a second time adds nothing, and every game is counted as already there.
     */
    @Test
    void historyExportedToExcelAndCsvIsImportedOnce() throws IOException {
        GameHistory history = new GameHistory(dir.resolve("first"));
        history.append(new GameHistory.GameRecord(1, Game.Level.EASY, LocalDateTime.of(2026, 11, 1, 10, 0, 0),
                List.of("Dana", "Omer"), Duration.ofMinutes(7)));
        history.append(new GameHistory.GameRecord(2, Game.Level.HARD, LocalDateTime.of(2026, 11, 2, 18, 30, 5),
                List.of("ליאור", "Омер", "سارة"), Duration.ofMinutes(31).plusSeconds(4)));
        for (String name : List.of("history_Panther.xlsx", "history_Panther.csv")) {
            Path file = dir.resolve(name);
            assertEquals(2, history.export(file));
            GameHistory other = new GameHistory(dir.resolve("other-" + name));
            assertEquals(new GameHistory.ImportResult(2, 0, 0), other.importFrom(file), name);
            assertEquals(history.readAll().games(), other.readAll().games(), name);
            assertEquals(new GameHistory.ImportResult(0, 2, 0), other.importFrom(file), name + " again");
        }
    }

    /**
     * A workbook whose first row is not the heading of the history, and a file that is not a workbook, are refused
     * as not a game history, and the history does not change.
     */
    @Test
    void wrongFileIsNotImportedIntoTheHistory() throws IOException {
        GameHistory history = new GameHistory(dir.resolve("history"));
        Path questions = dir.resolve("questions.xlsx");
        new QuestionFileCreator.Excel().save(questions, QuestionBank.DefaultQuestions.all());
        assertThrows(GameHistory.NotAHistoryFileException.class, () -> history.importFrom(questions));
        Path text = dir.resolve("text.xlsx");
        Files.writeString(text, "not a workbook");
        assertThrows(GameHistory.NotAHistoryFileException.class, () -> history.importFrom(text));
        assertTrue(history.readAll().games().isEmpty());
    }
}
