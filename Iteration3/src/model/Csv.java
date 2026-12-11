package model;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reading and writing comma-separated values (CSV), in one place for every CSV file of the game: the game history
 * ({@link GameHistory}), the question files ({@link CsvQuestionFile}) and the files a table is exported to or imported
 * from ({@link Spreadsheet}).
 * <ul>
 *     <li>Cells are separated by commas and rows by line breaks.</li>
 *     <li>A cell with a comma, a quote or a line break is written in quotes, and a quote inside it is doubled; such a
 *         cell is read back exactly as it was written.</li>
 * </ul>
 * The class only holds tools; no objects of it are created.
 */
final class Csv {

    /** The byte order mark that tells Excel a CSV file is UTF-8. */
    static final char BOM = '﻿';

    /**
     * Only static tools.
     */
    private Csv() {
    }

    /**
     * One row of a CSV text.
     *
     * @param line  the line of the text the row starts on, counted from 1; a quoted cell can make a row several lines
     *              long
     * @param cells the cells of the row
     */
    record Row(int line, List<String> cells) {
    }

    /**
     * Turns the bytes of a file into text, refusing anything that is not UTF-8.
     *
     * @param data the bytes of the file
     * @return the text
     * @throws CharacterCodingException if the bytes are not UTF-8 text
     */
    static String decode(byte[] data) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString();
    }

    /**
     * @param text the text of a CSV file
     * @return the text without the byte order mark at its start, if it has one
     */
    static String withoutBom(String text) {
        return !text.isEmpty() && text.charAt(0) == BOM ? text.substring(1) : text;
    }

    /**
     * Splits a CSV text into its rows. A cell in quotes may hold commas, line breaks and doubled quotes. A line with
     * nothing on it is a row with one empty cell.
     *
     * @param text the text, without a byte order mark
     * @return the rows in the order of the text, each with the line it starts on
     */
    static List<Row> rows(String text) {
        List<Row> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        int line = 1;
        int rowStart = 1;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        value.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    if (ch == '\n') {
                        line++;
                    }
                    value.append(ch);
                }
            } else if (ch == '"') {
                quoted = true;
            } else if (ch == ',') {
                row.add(value.toString());
                value.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(value.toString());
                value.setLength(0);
                rows.add(new Row(rowStart, row));
                row = new ArrayList<>();
                line++;
                rowStart = line;
            } else {
                value.append(ch);
            }
        }
        if (value.length() > 0 || !row.isEmpty()) {
            row.add(value.toString());
            rows.add(new Row(rowStart, row));
        }
        return rows;
    }

    /**
     * Splits one line of a CSV file into its cells.
     *
     * @param line one row, without its line break
     * @return the cells; a line with nothing on it is one empty cell
     */
    static List<String> cells(String line) {
        List<Row> rows = rows(line);
        if (rows.isEmpty()) {
            List<String> empty = new ArrayList<>();
            empty.add("");
            return empty;
        }
        return rows.get(0).cells();
    }

    /**
     * @param value the text of one cell, or {@code null} for an empty cell
     * @return the cell as it is written in a CSV file: in quotes, with its quotes doubled, if it holds a comma, a
     *         quote or a line break
     */
    static String cell(String value) {
        String v = value == null ? "" : value;
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            return '"' + v.replace("\"", "\"\"") + '"';
        }
        return v;
    }

    /**
     * @param cells the cells of one row
     * @return the row as one line of a CSV file, without a line break
     */
    static String line(List<String> cells) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(cell(cells.get(i)));
        }
        return out.toString();
    }

    /**
     * @param rows the rows of a table
     * @return the whole CSV text of a file: the byte order mark for Excel, then every row on its own line
     */
    static String text(List<List<String>> rows) {
        StringBuilder out = new StringBuilder().append(BOM);
        for (List<String> row : rows) {
            out.append(line(row)).append("\r\n");
        }
        return out.toString();
    }
}
