package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the report files: the numbers of a report go to a CSV file and to an Excel workbook that can be read back,
 * its pages go to a PDF file with one page for each picture, and another ending is refused.
 */
class ReportFileTest {

    @TempDir
    Path folder;

    private static final List<List<String>> ROWS = List.of(List.of("Topic", "Answers", "Right"),
            List.of("Design patterns", "330", "38%"), List.of("נושא, עם פסיק", "12", "50%"));
    private static final List<ReportFile.Page> PAGES = List.of(new ReportFile.Page(new byte[]{1, 2, 3, 4, 5}, 1600, 1000),
            new ReportFile.Page(new byte[]{9, 8, 7}, 800, 1000));

    /**
     * The CSV file and the workbook hold the same rows, also with Hebrew letters and a comma inside a cell.
     */
    @Test
    void theNumbersGoToCsvAndExcel() throws Exception {
        Path csv = folder.resolve("report.csv");
        Path excel = folder.resolve("deep/er/report.xlsx");
        ReportFile.write(csv, "Lecturer report", ROWS, PAGES);
        ReportFile.write(excel, "Lecturer report", ROWS, PAGES);
        String text = Files.readString(csv, StandardCharsets.UTF_8);
        assertAll(
                () -> assertTrue(text.startsWith("\uFEFF"), "Excel needs the mark to read the letters"),
                () -> assertEquals(ROWS, Csv.rows(Csv.withoutBom(text)).stream().map(Csv.Row::cells).toList()),
                () -> assertEquals(ROWS, Spreadsheet.read(excel)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReportFile.write(folder.resolve("report.txt"), "x", ROWS, PAGES)));
    }

    /**
     * The PDF file has one page for each picture, lying on its side, with the picture's own size and bytes in it.
     */
    @Test
    void thePagesGoToPdf() throws Exception {
        Path pdf = folder.resolve("report.pdf");
        ReportFile.write(pdf, "Lecturer report", ROWS, PAGES);
        byte[] bytes = Files.readAllBytes(pdf);
        String text = new String(bytes, StandardCharsets.ISO_8859_1);
        int table = Integer.parseInt(text.substring(text.indexOf("startxref") + 10, text.indexOf("%%EOF")).strip());
        assertAll(
                () -> assertTrue(text.startsWith("%PDF-1.4")),
                () -> assertTrue(text.contains("/Count 2")),
                () -> assertEquals(2, text.split("/Type /Page /Parent", -1).length - 1),
                () -> assertTrue(text.contains("/MediaBox [0 0 842 595]")),
                () -> assertTrue(text.contains("/Width 1600 /Height 1000")),
                () -> assertTrue(text.contains("/Width 800 /Height 1000")),
                () -> assertTrue(text.contains("/Filter /DCTDecode /Length 5 >>\nstream\n\u0001\u0002\u0003\u0004\u0005")),
                () -> assertTrue(text.startsWith("xref", table), "the table of the file is where the file says"),
                () -> assertTrue(text.strip().endsWith("%%EOF")));
    }
}
