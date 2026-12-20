package model;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The game history (FR-08, FR-56, FR-69): every finished game is one row of the UTF-8 CSV file
 * {@value #FILE_NAME} in the data folder, and the next game ID is the highest saved ID plus one. Unfinished
 * games are never saved, so a game that is left gets the same ID again next time.
 * <p>The header row is copied exactly from the staff template, spelling included ({@code 4rd_place_name}), and must
 * never be changed:
 * <pre>{@value #HEADER}</pre>
 * Each finished game adds one row, for example
 * {@code 7,easy,31/10/2026; 16:39:45,Dana,Sam,,,00:12:31}. Missing places (games with 2 or 3 players) are empty.
 * <p>The file is replaced in one step (written to a temporary file first), so a crash while saving never damages the
 * games already recorded (NFR-24).
 * <p>Protection: {@value #FILE_NAME} stays a readable CSV in the template, and the game keeps its own encrypted master
 * copy, {@value #MASTER_FILE_NAME}. If {@value #FILE_NAME} was changed outside the game, it is put back from the master
 * copy, so a game typed in by hand is never shown or counted. The games of the additional game modes are kept only
 * encrypted, in {@value #ADDITIONAL_FILE_NAME}. Export and import still use normal CSV and Excel files.
 */
public final class GameHistory {

    /** Name of the history file in the data folder. */
    public static final String FILE_NAME = "history.csv";
    /** The encrypted master copy of the history file, which the history file is checked against and put back from. */
    public static final String MASTER_FILE_NAME = "history.dat";
    /**
     * The encrypted file of the games of the additional game modes: 2 vs 2, Elimination and games with the computer.
     */
    public static final String ADDITIONAL_FILE_NAME = "history_additional.dat";
    /** The readable file of the additional game modes of earlier versions; it is moved into the encrypted file once. */
    public static final String OLD_ADDITIONAL_FILE_NAME = "history_additional.csv";
    /** The staff template's header row. Do not correct its spelling or change the order. */
    public static final String HEADER = "gameID,difficulty,timestamp(DD/MM/YYYY; HH:MM:SS),1st_place_name,"
            + "2nd_place_name,3rd_place_name,4rd_place_name,game_duration(HH:MM:SS)";
    /**
     * The header of the file of the additional game modes: the columns of the staff's template, then the mode of the
     * game and the names of its computer players.
     */
    public static final String ADDITIONAL_HEADER = HEADER + ",mode,computer_players";

    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy; HH:mm:ss");
    /**
     * Reads the time with or without a space after the semicolon: the template's header has the space
     * ({@code 19/10/2026; 12:01:00}), its example row does not ({@code 19/10/2026;12:01:00}).
     */
    private static final DateTimeFormatter READ_TIMESTAMP = DateTimeFormatter.ofPattern("dd/MM/yyyy;[ ]HH:mm:ss");
    private static final int PLACES = 4;
    /** Header of the master copy of the history file. */
    private static final byte[] MASTER_HEADER = "PLHM1".getBytes(StandardCharsets.US_ASCII);
    /** Header of the file of the additional game modes. */
    private static final byte[] ADDITIONAL_FILE_HEADER = "PLHA1".getBytes(StandardCharsets.US_ASCII);

    private final Path file;
    /** The encrypted master copy of the history file (not used by the file of the additional game modes). */
    private final Path master;
    /** What was done last with a file that had been changed outside the game, until it is taken. */
    private FileProtection.Repair repair = FileProtection.Repair.NONE;
    /** {@code true} for the file of the additional game modes, with its two more columns. */
    private final boolean additional;

    /**
     * @param directory the data folder; the file is created there when the first game is saved
     */
    public GameHistory(Path directory) {
        this(directory, false);
    }

    /**
     * @param directory  the data folder
     * @param additional {@code true} for the file of the additional game modes, {@code false} for the course's file
     */
    public GameHistory(Path directory, boolean additional) {
        this.file = directory.resolve(additional ? ADDITIONAL_FILE_NAME : FILE_NAME);
        this.master = directory.resolve(MASTER_FILE_NAME);
        this.additional = additional;
    }

    /**
     * @return what the game did with a file of this history that had been changed outside the game since this was last
     *         asked, so it can be told once
     */
    public FileProtection.Repair takeRepair() {
        FileProtection.Repair done = repair;
        repair = FileProtection.Repair.NONE;
        return done;
    }

    /**
     * @return {@code true} for the file of the additional game modes
     */
    public boolean isAdditional() {
        return additional;
    }

    /**
     * @return the header of this file
     */
    private String header() {
        return additional ? ADDITIONAL_HEADER : HEADER;
    }

    /**
     * Reads the IDs in the first column and returns the highest plus one. Rows whose ID cannot be read are skipped,
     * so a hand-edited file does not stop the game from starting.
     *
     * @throws UncheckedIOException if the file exists but cannot be read
     */
    public int nextGameId() {
        int highest = 0;
        for (String line : readDataLines()) {
            String first = line.split(",", 2)[0].strip();
            try {
                highest = Math.max(highest, Integer.parseInt(first));
            } catch (NumberFormatException ignored) {
                // Not a game row (for example an empty line); it cannot hold a game ID.
            }
        }
        return highest + 1;
    }

    /**
     * Adds one row for the finished game; writes the header first if the file is new.
     *
     * @throws UncheckedIOException if the file cannot be written
     */
    public void append(GameRecord record) {
        List<String> lines = new ArrayList<>(readDataLines());
        lines.add(toRow(record, additional));
        writeDataLines(lines);
    }

    /**
     * Writes the header and these rows, replacing the file in one step.
     *
     * @throws UncheckedIOException if the file cannot be written
     */
    private void writeDataLines(List<String> dataLines) {
        StringBuilder text = new StringBuilder(header()).append(System.lineSeparator());
        for (String line : dataLines) {
            text.append(line).append(System.lineSeparator());
        }
        try {
            if (additional) {
                FileProtection.writeEncryptedText(file, text.toString(), "history-additional", ADDITIONAL_FILE_HEADER);
            } else {
                // The readable file first: if it cannot be written (open in another program), nothing changes.
                writeCsv(text.toString());
                FileProtection.writeEncryptedText(master, text.toString(), "history-master", MASTER_HEADER);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save the game history to " + file.getFileName(), e);
        }
    }

    /**
     * Writes the readable history file, replacing it in one step.
     */
    private void writeCsv(String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), FILE_NAME, ".tmp");
        Files.writeString(temp, text, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    // ------------------------------------------------------------------ export and import (CSV or Excel)

    /**
     * Exports the whole history to a CSV file or an Excel workbook (.xlsx), with the staff template's header and
     * columns, so it can be opened in Excel or imported again on another computer.
     *
     * @param target the file to write; its name decides the format
     * @return how many games were exported
     * @throws IOException          if the file cannot be written
     * @throws UncheckedIOException if the history cannot be read
     */
    public int export(Path target) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of(header().split(",")));
        List<String> lines = readDataLines();
        for (String line : lines) {
            rows.add(Csv.cells(line));
        }
        Spreadsheet.write(target, "Game history", rows);
        return lines.size();
    }

    /**
     * Imports the games of a history file (CSV or Excel, with the staff template's header, as {@link #export}
     * writes it) and adds them to this history in one step.
     * <ul>
     *     <li>A game that is already in the history (same level, end time, players and duration) is skipped.</li>
     *     <li>A new game whose ID is already taken gets the next free ID, so no two games share an ID.</li>
     *     <li>Rows that are not valid games are counted and left out; the good rows are still imported.</li>
     * </ul>
     *
     * @param source the file to read; its name decides the format
     * @return how many games were added, skipped as already there, and could not be read
     * @throws NotAHistoryFileException if the file is empty, cannot be read as a table, or its first row is not the
     *                                  history header
     * @throws IOException              if the file cannot be read
     * @throws UncheckedIOException     if this history cannot be read or written
     */
    public ImportResult importFrom(Path source) throws IOException {
        List<List<String>> rows;
        try {
            rows = new ArrayList<>(Spreadsheet.read(source));
        } catch (Spreadsheet.UnreadableException e) {
            throw new NotAHistoryFileException();
        }
        rows.removeIf(row -> row.stream().allMatch(String::isBlank));
        List<String> expected = Arrays.stream(header().split(",")).map(GameHistory::headingKey).toList();
        if (rows.isEmpty() || !rows.get(0).stream().map(GameHistory::headingKey).toList().equals(expected)) {
            throw new NotAHistoryFileException();
        }
        List<String> lines = new ArrayList<>(readDataLines());
        Set<String> known = new HashSet<>();
        Set<Integer> usedIds = new HashSet<>();
        for (String line : lines) {
            try {
                GameRecord record = fromRow(line);
                known.add(sameGameKey(record));
                usedIds.add(record.gameId());
            } catch (RuntimeException ignored) {
                // A damaged row of this history keeps its place but cannot be compared.
            }
        }
        int nextId = nextGameId();
        int added = 0;
        int duplicates = 0;
        int unreadable = 0;
        for (List<String> cells : rows.subList(1, rows.size())) {
            GameRecord record;
            try {
                record = fromCells(cells);
            } catch (RuntimeException e) {
                unreadable++;
                continue;
            }
            if (!known.add(sameGameKey(record))) {
                duplicates++;
                continue;
            }
            if (!usedIds.add(record.gameId())) {
                record = new GameRecord(nextId, record.level(), record.finishedAt(), record.placeNames(),
                        record.duration(), record.mode(), record.computers());
                usedIds.add(nextId);
            }
            nextId = Math.max(nextId, record.gameId() + 1);
            lines.add(toRow(record, additional));
            added++;
        }
        if (added > 0) {
            writeDataLines(lines);
        }
        return new ImportResult(added, duplicates, unreadable);
    }

    /**
     * A heading cell compared without letter case, spaces and the invisible mark some programs put first.
     */
    private static String headingKey(String cell) {
        return cell.replace("﻿", "").replace(" ", "").toLowerCase(Locale.ROOT);
    }

    /**
     * Two rows are the same game when everything but the ID is the same.
     */
    private static String sameGameKey(GameRecord record) {
        return record.level() + "|" + record.finishedAt() + "|" + String.join("|", record.placeNames()) + "|"
                + record.duration().getSeconds() + "|" + record.mode();
    }

    /**
     * What an import did.
     *
     * @param added      games added to the history
     * @param duplicates games skipped because they were already in it
     * @param unreadable rows that were not valid games
     */
    public record ImportResult(int added, int duplicates, int unreadable) {
    }

    /**
     * The chosen file is not a game history: it is empty, cannot be read, or its first row is not the history header.
     */
    public static final class NotAHistoryFileException extends IOException {

        private static final long serialVersionUID = 1L;

        /**
         * Creates the exception.
         */
        public NotAHistoryFileException() {
            super("Not a game history file");
        }
    }

    /**
     * Reads every saved game, newest first (FR-57). A missing file means no games yet. Rows that cannot be read (for
     * example after a hand edit) are skipped and counted, so the screen can report them (NFR-26).
     *
     * @return the games and the number of skipped rows
     * @throws UncheckedIOException if the file exists but cannot be read
     */
    public ReadResult readAll() {
        if (!additional && !Files.exists(file) && !Files.exists(master)) {
            // NFR-26: a missing history file is created with the staff header.
            try {
                Files.createDirectories(file.getParent());
                Files.write(file, List.of(header()), StandardCharsets.UTF_8);
            } catch (IOException ignored) {
                // A read-only folder: there is simply no history to show yet.
            }
        }
        List<GameRecord> records = new ArrayList<>();
        int skipped = 0;
        for (String line : readDataLines()) {
            try {
                records.add(fromRow(line));
            } catch (RuntimeException e) {
                skipped++;
            }
        }
        records.sort(Comparator.comparing(GameRecord::finishedAt).thenComparingInt(GameRecord::gameId).reversed());
        return new ReadResult(List.copyOf(records), skipped);
    }

    /**
     * Reads one CSV row written by {@link #toRow(GameRecord)}.
     *
     * @throws IllegalArgumentException (or another runtime exception) if the row is not valid
     */
    static GameRecord fromRow(String line) {
        List<String> cells = Csv.cells(line);
        if (cells.size() != 4 + PLACES && cells.size() != 6 + PLACES) {
            throw new IllegalArgumentException("Expected " + (4 + PLACES) + " columns, got " + cells.size());
        }
        return fromCells(cells);
    }

    /**
     * Reads the cells of one game row. A time or duration that Excel turned into a number (days since 30/12/1899, or a
     * part of a day) is understood too.
     *
     * @throws IllegalArgumentException (or another runtime exception) if the cells are not a valid game
     */
    static GameRecord fromCells(List<String> given) {
        List<String> cells = new ArrayList<>(given);
        if (cells.size() != 4 + PLACES && cells.size() != 6 + PLACES) {
            throw new IllegalArgumentException("Expected " + (4 + PLACES) + " columns, got " + cells.size());
        }
        int id = new java.math.BigDecimal(cells.get(0).strip()).intValueExact();
        Game.Level level = Game.Level.valueOf(cells.get(1).strip().toUpperCase(Locale.ROOT));
        LocalDateTime finishedAt = parseTime(cells.get(2).strip());
        List<String> names = new ArrayList<>();
        for (int place = 0; place < PLACES; place++) {
            String name = cells.get(3 + place).strip();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
        Mode mode = Mode.CLASSIC;
        List<String> computers = List.of();
        if (cells.size() == 6 + PLACES) {
            mode = Mode.valueOf(cells.get(4 + PLACES).strip().toUpperCase(Locale.ROOT));
            computers = Arrays.stream(cells.get(5 + PLACES).split(";")).map(String::strip)
                    .filter(name -> !name.isEmpty()).toList();
        }
        return new GameRecord(id, level, finishedAt, names, parseDuration(cells.get(3 + PLACES).strip()), mode,
                computers);
    }

    /**
     * @param text "DD/MM/YYYY; HH:MM:SS" (the space is optional), or an Excel date number
     * @return the time
     */
    private static LocalDateTime parseTime(String text) {
        try {
            return LocalDateTime.parse(text, READ_TIMESTAMP);
        } catch (java.time.format.DateTimeParseException e) {
            double days = Double.parseDouble(text);
            return LocalDateTime.of(1899, 12, 30, 0, 0).plusSeconds(Math.round(days * 86_400));
        }
    }

    /**
     * @param text "HH:MM:SS", or an Excel time number (a part of a day)
     * @return the duration
     */
    private static Duration parseDuration(String text) {
        String[] hms = text.split(":");
        if (hms.length == 3) {
            return Duration.ofHours(Long.parseLong(hms[0])).plusMinutes(Long.parseLong(hms[1]))
                    .plusSeconds(Long.parseLong(hms[2]));
        }
        if (hms.length == 1 && !text.isEmpty()) {
            return Duration.ofSeconds(Math.round(Double.parseDouble(text) * 86_400));
        }
        throw new IllegalArgumentException("Duration must be HH:MM:SS");
    }

    /**
     * The players who won the most games.
     *
     * @param games finished games
     * @param count how many players to return at most
     * @return the winners with the most wins first; players with the same number of wins in the order of their
     *         names
     */
    public static List<Winner> topWinners(List<GameRecord> games, int count) {
        Map<String, Integer> wins = new HashMap<>();
        for (GameRecord game : games) {
            for (String name : game.winners()) {
                if (!game.computers().contains(name)) {
                    wins.merge(name, 1, Integer::sum);
                }
            }
        }
        return wins.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(count)
                .map(entry -> new Winner(entry.getKey(), entry.getValue()))
                .toList();
    }

    /**
     * A player and the number of games that player won.
     *
     * @param name the name of the player
     * @param wins the number of games won
     */
    public record Winner(String name, int wins) {
    }

    /**
     * The saved games and how many rows had to be skipped (NFR-26).
     *
     * @param games          readable games, newest first
     * @param unreadableRows number of rows that could not be read
     */
    public record ReadResult(List<GameRecord> games, int unreadableRows) {
    }

    /**
     * Turns a record into one CSV row in the template's column order.
     *
     * @param record a finished game
     * @return the row, without a line break
     */
    static String toRow(GameRecord record) {
        return toRow(record, false);
    }

    /**
     * @param record     a game
     * @param additional {@code true} to add the mode and the computer players, as the file of the additional game
     *                   modes has them
     * @return the game as a row of the file
     */
    static String toRow(GameRecord record, boolean additional) {
        List<String> cells = new ArrayList<>();
        cells.add(Integer.toString(record.gameId()));
        cells.add(record.level().name().toLowerCase(Locale.ROOT));
        cells.add(TIMESTAMP.format(record.finishedAt()));
        for (int place = 0; place < PLACES; place++) {
            cells.add(place < record.placeNames().size() ? Csv.cell(record.placeNames().get(place)) : "");
        }
        cells.add(formatDuration(record.duration()));
        if (additional) {
            cells.add(record.mode().name());
            cells.add(Csv.cell(String.join(";", record.computers())));
        }
        return String.join(",", cells);
    }

    /**
     * All rows after the header; empty if the file does not exist yet.
     */
    private List<String> readDataLines() {
        try {
            return dataLines(additional ? readAdditional() : readCourseFile());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the game history " + file.getFileName(), e);
        }
    }

    /**
     * @return the text of the course's history file as the master copy keeps it; the readable file is put back if it
     *         was changed outside the game
     */
    private String readCourseFile() throws IOException {
        if (Files.exists(master)) {
            Optional<String> kept = FileProtection.readEncryptedText(master, "history-master", MASTER_HEADER);
            if (kept.isEmpty()) {
                // The master copy itself was changed, so neither file can be trusted: both are kept aside.
                FileProtection.keepAside(master);
                if (Files.exists(file)) {
                    FileProtection.keepAside(file);
                }
                repair = FileProtection.Repair.STARTED_AGAIN;
                return "";
            }
            if (!Files.exists(file) || !Files.readString(file, StandardCharsets.UTF_8).equals(kept.get())) {
                try {
                    writeCsv(kept.get());
                    repair = FileProtection.Repair.PUT_BACK;
                } catch (IOException openElsewhere) {
                    // It cannot be written now (for example it is open in another program); it is put back next time.
                }
            }
            return kept.get();
        }
        if (!Files.exists(file)) {
            return "";
        }
        // A history file without a master copy (of an earlier version, or put in the data folder by hand before the
        // first game): from now on it is protected.
        String text = Files.readString(file, StandardCharsets.UTF_8);
        FileProtection.writeEncryptedText(master, text, "history-master", MASTER_HEADER);
        return text;
    }

    /**
     * @return the text of the encrypted file of the additional game modes; a file changed outside the game is kept aside
     *         and a new history is started
     */
    private String readAdditional() throws IOException {
        if (Files.exists(file)) {
            Optional<String> text = FileProtection.readEncryptedText(file, "history-additional", ADDITIONAL_FILE_HEADER);
            if (text.isPresent()) {
                return text.get();
            }
            FileProtection.keepAside(file);
            repair = FileProtection.Repair.STARTED_AGAIN;
            return "";
        }
        Path old = file.resolveSibling(OLD_ADDITIONAL_FILE_NAME);
        if (!Files.exists(old)) {
            return "";
        }
        // The readable file of an earlier version is moved into the encrypted file once.
        String text = Files.readString(old, StandardCharsets.UTF_8);
        FileProtection.writeEncryptedText(file, text, "history-additional", ADDITIONAL_FILE_HEADER);
        Files.delete(old);
        return text;
    }

    /**
     * @return the rows of a history text: every line but the header, without empty lines
     */
    private static List<String> dataLines(String text) {
        List<String> lines = text.lines().toList();
        return lines.isEmpty() ? List.of() : lines.subList(1, lines.size()).stream()
                .filter(l -> !l.isBlank()).toList();
    }

    /**
     * Formats a duration as HH:MM:SS; hours keep counting past 24.
     */
    private static String formatDuration(Duration duration) {
        long seconds = Math.max(0, duration.getSeconds());
        return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
    }

    /**
     * How a game was played, as the file of the additional game modes keeps it.
     */
    public enum Mode {
        /** Every player for themselves, only people: the game of the course's file. */
        CLASSIC,
        /** 2 vs 2. */
        TEAMS,
        /** Elimination. */
        ELIMINATION,
        /** Every player for themselves, with one or more computer players. */
        COMPUTER;

        /**
         * @param game a game
         * @return how it is played
         */
        public static Mode of(Game game) {
            return of(game.state());
        }

        /**
         * @param game the state of a game
         * @return how it is played
         */
        public static Mode of(Game.State game) {
            return switch (game.mode()) {
                case TEAMS -> TEAMS;
                case ELIMINATION -> ELIMINATION;
                default -> game.players().stream().anyMatch(p -> p.computer().isPresent()) ? COMPUTER : CLASSIC;
            };
        }
    }

    /**
     * @param gameId     the number of a game in its file
     * @param additional {@code true} for a game of the additional game modes
     * @return the number as it is shown: A and the number for the additional game modes, the number alone otherwise
     */
    public static String label(int gameId, boolean additional) {
        return additional ? "A" + gameId : Integer.toString(gameId);
    }

    /**
     * One finished game, as it is saved in the history file (FR-56, FR-69). The fields follow the staff's CSV template:
     * game ID, difficulty, the time the game ended, the names of the 1st to 4th place, and the game duration. A game
     * of the additional game modes also keeps its mode and the names of its computer players.
     *
     * @param gameId     ascending number, starting at 1 (the staff template's {@code gameID})
     * @param level      difficulty of the game
     * @param finishedAt date and time the game ended
     * @param placeNames player names in ranking order, best first; 2 to 4 names
     * @param duration   time from pressing Start until the game ended (FR-54)
     * @param mode       how the game was played
     * @param computers  the names of its computer players
     */
    public record GameRecord(int gameId, Game.Level level, LocalDateTime finishedAt, List<String> placeNames,
                             Duration duration, Mode mode, List<String> computers) {

        /**
         * Checks the values and makes the name list unmodifiable.
         *
         * @throws IllegalArgumentException if the ID is not positive or there are not 2–4 names
         */
        public GameRecord {
            if (gameId < 1) {
                throw new IllegalArgumentException("Game IDs start at 1, got " + gameId);
            }
            if (placeNames.size() < 2 || placeNames.size() > 4) {
                throw new IllegalArgumentException("A game has 2 to 4 players, got " + placeNames.size());
            }
            placeNames = List.copyOf(placeNames);
            mode = mode == null ? Mode.CLASSIC : mode;
            computers = computers == null ? List.of() : List.copyOf(computers);
        }

        /**
         * A game of the course's file: classic, only people.
         */
        public GameRecord(int gameId, Game.Level level, LocalDateTime finishedAt, List<String> placeNames,
                          Duration duration) {
            this(gameId, level, finishedAt, placeNames, duration, Mode.CLASSIC, List.of());
        }

        /**
         * @return {@code true} for a game of the additional game modes, saved in their own file
         */
        public boolean isAdditional() {
            return mode != Mode.CLASSIC;
        }

        /**
         * @return the winners: the two players of the winning pair in 2 vs 2, the 1st place otherwise
         */
        public List<String> winners() {
            return mode == Mode.TEAMS && placeNames.size() == 4 ? placeNames.subList(0, 2) : placeNames.subList(0, 1);
        }

        /**
         * @param index the index of a name in {@link #placeNames()}
         * @return its place: in 2 vs 2 the winning pair shares 1st place and the other pair 2nd place
         */
        public int placeOf(int index) {
            return mode == Mode.TEAMS && placeNames.size() == 4 ? index < 2 ? 1 : 2 : index + 1;
        }

        /**
         * Builds the record of a game that has just ended.
         *
         * @param gameId     the ID shown during the game
         * @param game       the finished game
         * @param finishedAt when it ended
         * @return the record to save
         * @throws IllegalStateException if the game is not over yet or was quit (unfinished games are never saved,
         *                               FR-56)
         */
        public static GameRecord of(int gameId, Game game, LocalDateTime finishedAt) {
            if (!game.isOver() || game.wasQuitEarly()) {
                throw new IllegalStateException("Only finished games are saved to the history");
            }
            List<String> names = new ArrayList<>();
            for (Player player : game.ranking()) {
                names.add(player.name());
            }
            List<String> computers = game.players().stream().filter(p -> p.computer().isPresent())
                    .map(Player::name).toList();
            return new GameRecord(gameId, game.level(), finishedAt, names, game.elapsed(), Mode.of(game), computers);
        }
    }
}
