package model;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Writes a report to a file: its numbers as a CSV file or an Excel workbook, or its pages as a PDF file. The kind of
 * file follows the ending of its name.
 */
public final class ReportFile {

    /**
     * One page of a report as a picture, for the PDF file.
     *
     * @param jpeg   the picture as a JPEG file
     * @param width  its width in pixels
     * @param height its height in pixels
     */
    public record Page(byte[] jpeg, int width, int height) {
    }

    /** The size of a PDF page: A4 lying on its side, in points. */
    private static final int PAGE_WIDTH = 842;
    private static final int PAGE_HEIGHT = 595;
    private static final int MARGIN = 24;

    /**
     * Only static helpers; no objects of this class are created.
     */
    private ReportFile() {
    }

    /**
     * Writes a report to a file of the kind its name ends with: .csv, .xlsx or .pdf.
     *
     * @param target the file to write
     * @param title  the title of the report, the name of the sheet of a workbook
     * @param rows   the numbers of the report, row by row
     * @param pages  the pages of the report as pictures
     * @throws IOException              if the file cannot be written
     * @throws IllegalArgumentException if the name ends with none of the three kinds
     */
    public static void write(Path target, String title, List<List<String>> rows, List<Page> pages)
            throws IOException {
        String name = target.getFileName().toString().toLowerCase(Locale.ROOT);
        if (target.toAbsolutePath().getParent() != null) {
            Files.createDirectories(target.toAbsolutePath().getParent());
        }
        if (name.endsWith(".csv")) {
            // The CSV text starts with the mark that lets Excel read Hebrew, Arabic and Russian letters.
            Files.writeString(target, Csv.text(rows), StandardCharsets.UTF_8);
        } else if (name.endsWith(".xlsx")) {
            Spreadsheet.write(target, title, rows);
        } else if (name.endsWith(".pdf")) {
            Files.write(target, pdf(pages));
        } else {
            throw new IllegalArgumentException("A report is saved as .csv, .xlsx or .pdf");
        }
    }

    /**
     * Builds a PDF file with one page for each picture; the picture fills the page inside its margins and keeps its
     * shape.
     *
     * @param pages the pictures
     * @return the bytes of the PDF file
     */
    static byte[] pdf(List<Page> pages) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        // Objects: 1 the catalog, 2 the list of pages, then for every page its page, its content and its picture.
        write(out, "%PDF-1.4\n");
        offsets.add(out.size());
        write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            kids.append(3 + i * 3).append(" 0 R ");
        }
        offsets.add(out.size());
        write(out, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + pages.size() + " >>\nendobj\n");
        for (int i = 0; i < pages.size(); i++) {
            Page page = pages.get(i);
            int pageId = 3 + i * 3;
            double scale = Math.min((PAGE_WIDTH - 2.0 * MARGIN) / page.width(),
                    (PAGE_HEIGHT - 2.0 * MARGIN) / page.height());
            double w = page.width() * scale;
            double h = page.height() * scale;
            String content = String.format(Locale.ROOT, "q %.2f 0 0 %.2f %.2f %.2f cm /Im0 Do Q\n", w, h,
                    (PAGE_WIDTH - w) / 2, (PAGE_HEIGHT - h) / 2);
            offsets.add(out.size());
            write(out, pageId + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + PAGE_WIDTH + " "
                    + PAGE_HEIGHT + "] /Contents " + (pageId + 1) + " 0 R /Resources << /XObject << /Im0 "
                    + (pageId + 2) + " 0 R >> >> >>\nendobj\n");
            offsets.add(out.size());
            write(out, (pageId + 1) + " 0 obj\n<< /Length " + content.length() + " >>\nstream\n" + content
                    + "endstream\nendobj\n");
            offsets.add(out.size());
            write(out, (pageId + 2) + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + page.width()
                    + " /Height " + page.height() + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode"
                    + " /Length " + page.jpeg().length + " >>\nstream\n");
            out.write(page.jpeg());
            write(out, "\nendstream\nendobj\n");
        }
        int table = out.size();
        StringBuilder xref = new StringBuilder("xref\n0 " + (offsets.size() + 1) + "\n0000000000 65535 f \n");
        for (int offset : offsets) {
            xref.append(String.format(Locale.ROOT, "%010d 00000 n \n", offset));
        }
        write(out, xref + "trailer\n<< /Size " + (offsets.size() + 1) + " /Root 1 0 R >>\nstartxref\n" + table
                + "\n%%EOF\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.ISO_8859_1));
    }
}
