package model;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * A table of text cells kept in a file that spreadsheet programs open: a CSV file or an Excel workbook (.xlsx). It is
 * used to import and export the questions and the game history.
 * <ul>
 *     <li>The kind of file is chosen by its name: {@code .xlsx} is an Excel workbook, anything else is CSV.</li>
 *     <li>CSV files are UTF-8 with a byte order mark (so Excel shows Hebrew, Arabic and Russian correctly), values with
 *         a comma, quote or line break are quoted (RFC 4180).</li>
 *     <li>Excel workbooks are written by the program itself (an .xlsx file is a ZIP of XML files): one sheet, a bold
 *         heading row that stays in view, column widths that fit the text, and the other cells kept as text so Excel
 *         does not change them. Reading takes the first sheet and understands shared and inline texts and
 *         numbers.</li>
 * </ul>
 */
public final class Spreadsheet {

    /** Largest part of a workbook that is read, so a broken or hostile file cannot fill the memory. */
    private static final int MAX_PART_BYTES = 64 * 1024 * 1024;
    private static final String MAIN_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String REL_NS = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String PACKAGE_REL_NS = "http://schemas.openxmlformats.org/package/2006/relationships";

    /**
     * Only static methods; no objects of this class are created.
     */
    private Spreadsheet() {
    }

    /**
     * @param file a file name
     * @return {@code true} for an Excel workbook (.xlsx)
     */
    public static boolean isExcel(Path file) {
        return file.getFileName() != null
                && file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".xlsx");
    }

    /**
     * Reads every row of a CSV file or of the first sheet of an Excel workbook. Row {@code i} of the result is row
     * {@code i + 1} of the file, as Excel numbers it; an empty row is an empty list.
     *
     * @param file the file
     * @return the rows, each a list of cell texts
     * @throws UnreadableException if the file is not UTF-8 text (CSV) or not a readable workbook (.xlsx)
     * @throws IOException         if the file cannot be read
     */
    public static List<List<String>> read(Path file) throws IOException {
        return isExcel(file) ? readWorkbook(file) : readCsv(Files.readAllBytes(file));
    }

    /**
     * Writes rows to a CSV file or an Excel workbook (chosen by the file name), replacing the file in one step.
     *
     * @param file      the file
     * @param sheetName the name of the sheet in a workbook
     * @param rows      the rows; the first one is the heading
     * @throws IOException if the file cannot be written
     */
    public static void write(Path file, String sheetName, List<List<String>> rows) throws IOException {
        byte[] data = isExcel(file) ? workbookBytes(sheetName, rows) : csvText(rows).getBytes(StandardCharsets.UTF_8);
        Path absolute = file.toAbsolutePath();
        if (absolute.getParent() != null) {
            Files.createDirectories(absolute.getParent());
        }
        Path temporary = Files.createTempFile(absolute.getParent(), "export", ".tmp");
        try {
            Files.write(temporary, data);
            Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    // ------------------------------------------------------------------ CSV

    /**
     * Reads the rows of CSV data.
     *
     * @throws UnreadableException if the data is not UTF-8 text
     */
    static List<List<String>> readCsv(byte[] data) throws UnreadableException {
        String text;
        try {
            text = Csv.decode(data);
        } catch (CharacterCodingException e) {
            throw new UnreadableException(UnreadableException.Reason.NOT_TEXT);
        }
        List<List<String>> rows = new ArrayList<>();
        for (Csv.Row row : Csv.rows(Csv.withoutBom(text))) {
            // An empty row is an empty list, as the rows of an Excel sheet are.
            boolean empty = row.cells().size() == 1 && row.cells().get(0).isEmpty();
            rows.add(empty ? new ArrayList<>() : row.cells());
        }
        return rows;
    }

    /**
     * @return the rows as CSV text with a byte order mark and Windows line ends, which Excel opens best
     */
    static String csvText(List<List<String>> rows) {
        return Csv.text(rows);
    }

    // ------------------------------------------------------------------ Excel: writing

    /**
     * Builds an Excel workbook with one sheet.
     */
    static byte[] workbookBytes(String sheetName, List<List<String>> rows) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            part(zip, "[Content_Types].xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">\
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>\
                    <Default Extension="xml" ContentType="application/xml"/>\
                    <Override PartName="/xl/workbook.xml" \
                    ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>\
                    <Override PartName="/xl/worksheets/sheet1.xml" \
                    ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>\
                    <Override PartName="/xl/styles.xml" \
                    ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>\
                    </Types>""");
            part(zip, "_rels/.rels", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
                    <Relationship Id="rId1" \
                    Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" \
                    Target="xl/workbook.xml"/></Relationships>""");
            part(zip, "xl/workbook.xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" \
                    xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">\
                    <sheets><sheet name="%s" sheetId="1" r:id="rId1"/></sheets></workbook>"""
                    .formatted(escape(sheetTitle(sheetName))));
            part(zip, "xl/_rels/workbook.xml.rels", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">\
                    <Relationship Id="rId1" \
                    Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" \
                    Target="worksheets/sheet1.xml"/>\
                    <Relationship Id="rId2" \
                    Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" \
                    Target="styles.xml"/></Relationships>""");
            // Styles: 0 normal, 1 the heading (bold white on purple), 2 text cells that Excel keeps as typed.
            part(zip, "xl/styles.xml", """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">\
                    <fonts count="2"><font><sz val="11"/><name val="Calibri"/></font>\
                    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>\
                    <fills count="3"><fill><patternFill patternType="none"/></fill>\
                    <fill><patternFill patternType="gray125"/></fill>\
                    <fill><patternFill patternType="solid"><fgColor rgb="FF8B5CF6"/><bgColor indexed="64"/>\
                    </patternFill></fill></fills>\
                    <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>\
                    <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>\
                    <cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>\
                    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>\
                    <xf numFmtId="49" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/></cellXfs>\
                    <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>\
                    </styleSheet>""");
            part(zip, "xl/worksheets/sheet1.xml", sheetXml(rows));
        }
        return bytes.toByteArray();
    }

    /**
     * The XML of the sheet: the heading row stays in view, columns fit their text, small whole numbers are numbers
     * and everything else is text.
     */
    private static String sheetXml(List<List<String>> rows) {
        int columns = rows.stream().mapToInt(List::size).max().orElse(0);
        StringBuilder xml = new StringBuilder("""
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" \
                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""");
        xml.append("<sheetViews><sheetView workbookViewId=\"0\">")
                .append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                .append("</sheetView></sheetViews>");
        if (columns > 0) {
            xml.append("<cols>");
            for (int c = 0; c < columns; c++) {
                int longest = 6;
                for (List<String> row : rows) {
                    if (c < row.size() && row.get(c) != null) {
                        longest = Math.max(longest, row.get(c).length());
                    }
                }
                xml.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"")
                        .append(Math.min(60, longest + 3)).append("\" customWidth=\"1\"/>");
            }
            xml.append("</cols>");
        }
        xml.append("<sheetData>");
        for (int r = 0; r < rows.size(); r++) {
            xml.append("<row r=\"").append(r + 1).append("\">");
            List<String> row = rows.get(r);
            for (int c = 0; c < row.size(); c++) {
                String value = row.get(c) == null ? "" : row.get(c);
                String ref = columnName(c) + (r + 1);
                if (r > 0 && value.matches("-?(0|[1-9][0-9]{0,8})")) {
                    xml.append("<c r=\"").append(ref).append("\"><v>").append(value).append("</v></c>");
                } else {
                    xml.append("<c r=\"").append(ref).append("\" s=\"").append(r == 0 ? 1 : 2)
                            .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(escape(value))
                            .append("</t></is></c>");
                }
            }
            xml.append("</row>");
        }
        xml.append("</sheetData></worksheet>");
        return xml.toString();
    }

    /**
     * Adds one part (file) to the workbook.
     */
    private static void part(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /**
     * @param index column index from 0
     * @return its Excel name: A, B, ..., Z, AA, AB, ...
     */
    static String columnName(int index) {
        StringBuilder name = new StringBuilder();
        for (int n = index + 1; n > 0; n = (n - 1) / 26) {
            name.insert(0, (char) ('A' + (n - 1) % 26));
        }
        return name.toString();
    }

    /**
     * @param name a column name such as "AB" (letters only)
     * @return its index from 0
     */
    static int columnIndex(String name) {
        int index = 0;
        for (char ch : name.toCharArray()) {
            if (ch < 'A' || ch > 'Z') {
                break;
            }
            index = index * 26 + (ch - 'A' + 1);
        }
        return index - 1;
    }

    /**
     * A sheet name Excel accepts: at most 31 characters, without : \ / ? * [ ].
     */
    private static String sheetTitle(String name) {
        String clean = (name == null || name.isBlank() ? "Sheet1" : name).replaceAll("[:\\\\/?*\\[\\]]", " ");
        return clean.length() > 31 ? clean.substring(0, 31) : clean;
    }

    /**
     * Escapes a text for XML and leaves out characters XML does not allow.
     */
    private static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> {
                    if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') {
                        out.append(ch);
                    }
                }
            }
        }
        return out.toString();
    }

    // ------------------------------------------------------------------ Excel: reading

    /**
     * Reads the first sheet of an Excel workbook.
     *
     * @throws UnreadableException if the file is not a workbook the program can read
     */
    private static List<List<String>> readWorkbook(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile(), StandardCharsets.UTF_8)) {
            List<String> shared = new ArrayList<>();
            ZipEntry sharedEntry = zip.getEntry("xl/sharedStrings.xml");
            if (sharedEntry != null) {
                Document strings = parse(zip, sharedEntry);
                NodeList items = strings.getElementsByTagNameNS(MAIN_NS, "si");
                for (int i = 0; i < items.getLength(); i++) {
                    shared.add(textOf((Element) items.item(i)));
                }
            }
            ZipEntry sheet = zip.getEntry(firstSheetPath(zip));
            if (sheet == null) {
                throw new UnreadableException(UnreadableException.Reason.NOT_WORKBOOK);
            }
            return rowsOf(parse(zip, sheet), shared);
        } catch (ZipException | SAXException | ParserConfigurationException | RuntimeException e) {
            throw new UnreadableException(UnreadableException.Reason.NOT_WORKBOOK);
        }
    }

    /**
     * Finds the part of the workbook's first sheet through the workbook and its relationships.
     */
    private static String firstSheetPath(ZipFile zip) throws IOException, SAXException,
            ParserConfigurationException {
        String fallback = "xl/worksheets/sheet1.xml";
        ZipEntry workbook = zip.getEntry("xl/workbook.xml");
        ZipEntry rels = zip.getEntry("xl/_rels/workbook.xml.rels");
        if (workbook == null || rels == null) {
            return fallback;
        }
        NodeList sheets = parse(zip, workbook).getElementsByTagNameNS(MAIN_NS, "sheet");
        if (sheets.getLength() == 0) {
            return fallback;
        }
        String id = ((Element) sheets.item(0)).getAttributeNS(REL_NS, "id");
        NodeList links = parse(zip, rels).getElementsByTagNameNS(PACKAGE_REL_NS, "Relationship");
        for (int i = 0; i < links.getLength(); i++) {
            Element link = (Element) links.item(i);
            if (link.getAttribute("Id").equals(id)) {
                String target = link.getAttribute("Target");
                return target.startsWith("/") ? target.substring(1) : "xl/" + target;
            }
        }
        return fallback;
    }

    /**
     * The rows of a sheet: row {@code i} of the list is row {@code i + 1} of the sheet.
     */
    private static List<List<String>> rowsOf(Document sheet, List<String> shared) {
        List<List<String>> rows = new ArrayList<>();
        NodeList rowNodes = sheet.getElementsByTagNameNS(MAIN_NS, "row");
        for (int r = 0; r < rowNodes.getLength(); r++) {
            Element row = (Element) rowNodes.item(r);
            int number = row.hasAttribute("r") ? Integer.parseInt(row.getAttribute("r")) : rows.size() + 1;
            while (rows.size() < number - 1) {
                rows.add(new ArrayList<>());
            }
            List<String> cells = new ArrayList<>();
            NodeList cellNodes = row.getElementsByTagNameNS(MAIN_NS, "c");
            for (int c = 0; c < cellNodes.getLength(); c++) {
                Element cell = (Element) cellNodes.item(c);
                int column = cell.hasAttribute("r") ? columnIndex(cell.getAttribute("r")) : cells.size();
                while (cells.size() < column) {
                    cells.add("");
                }
                cells.add(valueOf(cell, shared));
            }
            while (!cells.isEmpty() && cells.get(cells.size() - 1).isEmpty()) {
                cells.remove(cells.size() - 1);
            }
            rows.add(cells);
        }
        return rows;
    }

    /**
     * The text of one cell: a shared or inline text, TRUE/FALSE, or a number written without needless zeros.
     */
    private static String valueOf(Element cell, List<String> shared) {
        String type = cell.getAttribute("t");
        if (type.equals("inlineStr")) {
            NodeList inline = cell.getElementsByTagNameNS(MAIN_NS, "is");
            return inline.getLength() == 0 ? "" : textOf((Element) inline.item(0));
        }
        NodeList values = cell.getElementsByTagNameNS(MAIN_NS, "v");
        String value = values.getLength() == 0 ? "" : values.item(0).getTextContent();
        switch (type) {
            case "s" -> {
                int index = Integer.parseInt(value.strip());
                return index >= 0 && index < shared.size() ? shared.get(index) : "";
            }
            case "b" -> {
                return value.strip().equals("1") ? "TRUE" : "FALSE";
            }
            case "str", "e" -> {
                return value;
            }
            default -> {
                try {
                    return value.isBlank() ? "" : new BigDecimal(value.strip()).stripTrailingZeros().toPlainString();
                } catch (NumberFormatException e) {
                    return value;
                }
            }
        }
    }

    /**
     * Joins the texts ({@code t}) of a shared or inline text, leaving out the phonetic hints ({@code rPh}).
     */
    private static String textOf(Element item) {
        StringBuilder text = new StringBuilder();
        NodeList parts = item.getElementsByTagNameNS(MAIN_NS, "t");
        for (int i = 0; i < parts.getLength(); i++) {
            Node part = parts.item(i);
            if (part.getParentNode() != null && "rPh".equals(part.getParentNode().getLocalName())) {
                continue;
            }
            text.append(part.getTextContent());
        }
        return text.toString();
    }

    /**
     * Parses one XML part of the workbook safely: no document types, no outside entities, limited size.
     */
    private static Document parse(ZipFile zip, ZipEntry entry) throws IOException, SAXException,
            ParserConfigurationException {
        byte[] data;
        try (InputStream in = zip.getInputStream(entry)) {
            data = in.readNBytes(MAX_PART_BYTES + 1);
        }
        if (data.length > MAX_PART_BYTES) {
            throw new UnreadableException(UnreadableException.Reason.NOT_WORKBOOK);
        }
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(null);
        return builder.parse(new ByteArrayInputStream(data));
    }

    /**
     * The chosen file cannot be read as a table.
     */
    public static final class UnreadableException extends IOException {

        private static final long serialVersionUID = 1L;

        private final Reason reason;

        /**
         * @param reason why the file cannot be read
         */
        public UnreadableException(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }

        /**
         * @return why the file cannot be read
         */
        public Reason reason() {
            return reason;
        }

        /**
         * Why a file cannot be read as a table.
         */
        public enum Reason {
            /** A CSV file that is not UTF-8 text (for example an old .xls file). */
            NOT_TEXT,
            /** An .xlsx file that is not a workbook the program can read. */
            NOT_WORKBOOK
        }
    }
}
