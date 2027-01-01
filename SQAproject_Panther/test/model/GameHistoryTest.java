package model;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the game history file in the course's CSV format (FR-56, FR-57, FR-69, NFR-26).
 */
class GameHistoryTest {

    @TempDir
    Path folder;

    /**
     * @return a finished-game record with the given ID and end time
     */
    private static GameHistory.GameRecord record(int id, LocalDateTime when) {
        return new GameHistory.GameRecord(id, Game.Level.MEDIUM, when, List.of("Dana", "Omer", "Lior"),
                Duration.ofMinutes(12).plusSeconds(5));
    }

    /**
     * Saved games come back newest first, with their places, and the next ID follows the highest one.
     */
    @Test
    void savedGamesComeBackNewestFirst() {
        GameHistory history = new GameHistory(folder);
        assertEquals(1, history.nextGameId(), "no file yet");
        history.append(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0)));
        history.append(record(2, LocalDateTime.of(2026, 11, 2, 10, 0, 0)));
        GameHistory.ReadResult records = history.readAll();
        assertEquals(2, records.games().size());
        assertEquals(2, records.games().get(0).gameId());
        assertEquals(List.of("Dana", "Omer", "Lior"), records.games().get(0).placeNames());
        assertEquals(0, records.unreadableRows());
        assertEquals(3, history.nextGameId());
    }

    /**
     * The players with the most wins come first; with the same number of wins the names decide, and only as many
     * players as asked for are returned.
     */
    @Test
    void topWinnersAreCountedAndOrdered() {
        LocalDateTime when = LocalDateTime.of(2026, 11, 1, 10, 0, 0);
        Duration time = Duration.ofMinutes(5);
        List<GameHistory.GameRecord> games = List.of(
                new GameHistory.GameRecord(1, Game.Level.EASY, when, List.of("Omer", "Dana"), time),
                new GameHistory.GameRecord(2, Game.Level.EASY, when, List.of("Dana", "Omer"), time),
                new GameHistory.GameRecord(3, Game.Level.HARD, when, List.of("Omer", "Lior"), time),
                new GameHistory.GameRecord(4, Game.Level.HARD, when, List.of("Lior", "Dana"), time),
                new GameHistory.GameRecord(5, Game.Level.HARD, when, List.of("Avi", "Dana"), time));
        assertEquals(List.of(new GameHistory.Winner("Omer", 2), new GameHistory.Winner("Avi", 1),
                new GameHistory.Winner("Dana", 1)), GameHistory.topWinners(games, 3));
        assertEquals(1, GameHistory.topWinners(games, 1).size());
        assertTrue(GameHistory.topWinners(List.of(), 3).isEmpty());
    }

    /**
     * A damaged row of a history file put in the data folder by hand is skipped and counted, the others still load
     * (NFR-26).
     */
    @Test
    void damagedRowIsSkipped() throws Exception {
        Files.writeString(folder.resolve(GameHistory.FILE_NAME), GameHistory.HEADER + "\n"
                + GameHistory.toRow(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0))) + "\nthis,is,not,a,game\n");
        GameHistory.ReadResult records = new GameHistory(folder).readAll();
        assertEquals(1, records.games().size());
        assertEquals(1, records.unreadableRows());
    }

    /**
     * history.csv stays the readable CSV of the template, and the game keeps an encrypted master copy of it: a game
     * typed in by hand is taken out again and the file is put back, and this is told once.
     */
    @Test
    void aHistoryFileChangedByHandIsPutBack() throws Exception {
        GameHistory history = new GameHistory(folder);
        history.append(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0)));
        Path file = folder.resolve(GameHistory.FILE_NAME);
        String saved = Files.readString(file);
        assertTrue(saved.startsWith(GameHistory.HEADER), "still the readable CSV of the template");
        assertEquals(FileProtection.Repair.NONE, history.takeRepair());
        Files.writeString(file, saved + "2,easy,02/11/2026; 10:00:00,Omer,Dana,,,00:05:00\n");
        assertEquals(1, history.readAll().games().size());
        assertEquals(saved, Files.readString(file));
        assertEquals(FileProtection.Repair.PUT_BACK, history.takeRepair());
        assertEquals(FileProtection.Repair.NONE, history.takeRepair(), "told once");
    }

    /**
     * A history file that was deleted is put back from the master copy.
     */
    @Test
    void aDeletedHistoryFileIsPutBack() throws Exception {
        GameHistory history = new GameHistory(folder);
        history.append(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0)));
        Path file = folder.resolve(GameHistory.FILE_NAME);
        String saved = Files.readString(file);
        Files.delete(file);
        assertEquals(2, history.nextGameId());
        assertEquals(saved, Files.readString(file));
        assertEquals(FileProtection.Repair.PUT_BACK, history.takeRepair());
    }

    /**
     * A master copy changed outside the game starts a new history, with both files kept aside.
     */
    @Test
    void aChangedMasterCopyStartsANewHistory() throws Exception {
        GameHistory history = new GameHistory(folder);
        history.append(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0)));
        Path master = folder.resolve(GameHistory.MASTER_FILE_NAME);
        byte[] data = Files.readAllBytes(master);
        data[data.length - 1] ^= 1;
        Files.write(master, data);
        assertTrue(history.readAll().games().isEmpty());
        assertTrue(Files.exists(folder.resolve(GameHistory.MASTER_FILE_NAME + ".damaged")));
        assertTrue(Files.exists(folder.resolve(GameHistory.FILE_NAME + ".damaged")));
        assertEquals(FileProtection.Repair.STARTED_AGAIN, history.takeRepair());
        assertEquals(1, history.nextGameId());
    }

    /**
     * The history of the additional game modes is kept only encrypted. A readable file of an earlier version is moved
     * into it once; a file changed outside the game is kept aside and a new history is started.
     */
    @Test
    void theAdditionalHistoryIsEncrypted() throws Exception {
        GameHistory.GameRecord game = new GameHistory.GameRecord(1, Game.Level.EASY,
                LocalDateTime.of(2026, 12, 20, 11, 0), List.of("Islam", "CPU 1"), Duration.ofMinutes(9),
                GameHistory.Mode.COMPUTER, List.of("CPU 1"));
        Files.writeString(folder.resolve(GameHistory.OLD_ADDITIONAL_FILE_NAME),
                GameHistory.ADDITIONAL_HEADER + "\n" + GameHistory.toRow(game, true) + "\n");
        GameHistory additional = new GameHistory(folder, true);
        assertEquals(1, additional.readAll().games().size());
        assertFalse(Files.exists(folder.resolve(GameHistory.OLD_ADDITIONAL_FILE_NAME)), "moved into the encrypted file");
        Path file = folder.resolve(GameHistory.ADDITIONAL_FILE_NAME);
        assertFalse(new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1)
                .contains("Islam"), "encrypted");
        assertEquals(FileProtection.Repair.NONE, additional.takeRepair());

        byte[] data = Files.readAllBytes(file);
        data[data.length - 1] ^= 1;
        Files.write(file, data);
        assertTrue(additional.readAll().games().isEmpty());
        assertTrue(Files.exists(folder.resolve(GameHistory.ADDITIONAL_FILE_NAME + ".damaged")));
        assertEquals(FileProtection.Repair.STARTED_AGAIN, additional.takeRepair());
        assertEquals(FileProtection.Repair.NONE, additional.takeRepair(), "told once");
    }

    /**
     * The example row of the course's CSV template, written without a space after the semicolon of the time, is read
     * like a row the game wrote itself (FR-69).
     */
    @Test
    void templateExampleRowIsRead() throws Exception {
        Files.writeString(folder.resolve(GameHistory.FILE_NAME), GameHistory.HEADER + "\n"
                + "1,hard,19/10/2026;12:01:00 ,Mor,Noy,Safa,Muhammed,01:05:04\n");
        GameHistory.ReadResult records = new GameHistory(folder).readAll();
        assertEquals(0, records.unreadableRows());
        GameHistory.GameRecord game = records.games().get(0);
        assertAll(
                () -> assertEquals(1, game.gameId()),
                () -> assertEquals(Game.Level.HARD, game.level()),
                () -> assertEquals(LocalDateTime.of(2026, 10, 19, 12, 1, 0), game.finishedAt()),
                () -> assertEquals(List.of("Mor", "Noy", "Safa", "Muhammed"), game.placeNames()),
                () -> assertEquals(Duration.ofHours(1).plusMinutes(5).plusSeconds(4), game.duration()));
    }

    /**
     * A game that was quit is not finished, so it is never saved to the history (FR-56).
     */
    @Test
    void quitGameIsNotSaved() {
        Game game = GameFixtures.game(new ScriptedDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        GameFixtures.player(game, Board.Seat.BOTTOM_RIGHT).pieces().get(0).setProgress(10);
        game.quit();
        assertThrows(IllegalStateException.class, () -> GameHistory.GameRecord.of(7, game, LocalDateTime.now()));
    }

    /**
     * The games of the additional game modes have a file of their own, with the columns of the template, the mode and
     * the computer players; the course's file keeps exactly the template's columns and only its own games.
     */
    @Test
    void theAdditionalGameModesHaveAFileOfTheirOwn() throws Exception {
        GameHistory course = new GameHistory(folder);
        GameHistory additional = withAPairsGameAndAComputerGame();
        course.append(record(1, LocalDateTime.of(2026, 12, 20, 11, 10, 0)));
        assertEquals(GameHistory.HEADER, Files.readAllLines(folder.resolve(GameHistory.FILE_NAME)).get(0));
        Path exported = folder.resolve("additional.csv");
        additional.export(exported);
        assertEquals(GameHistory.ADDITIONAL_HEADER, Files.readAllLines(exported).get(0).replace("\uFEFF", ""));
        assertEquals(1, course.readAll().games().size(), "the course's file has only its own game");
        assertFalse(course.readAll().games().get(0).isAdditional());
        assertEquals(2, additional.nextGameId() - 1, "the additional file counts its own games");
    }

    /**
     * A game of an additional mode comes back with its mode, its winners and its computer players: in 2 vs 2 both
     * players of the winning pair are 1st and the others 2nd.
     */
    @Test
    void aGameOfAnAdditionalModeComesBackWhole() throws Exception {
        List<GameHistory.GameRecord> read = withAPairsGameAndAComputerGame().readAll().games();
        assertEquals(2, read.size());
        GameHistory.GameRecord back = read.get(1);
        assertAll(
                () -> assertEquals(GameHistory.Mode.TEAMS, back.mode()),
                () -> assertTrue(back.isAdditional()),
                () -> assertEquals(List.of("Islam", "Fahid"), back.winners()),
                () -> assertEquals(List.of(1, 1, 2, 2),
                        List.of(back.placeOf(0), back.placeOf(1), back.placeOf(2), back.placeOf(3))),
                () -> assertEquals(List.of("CPU 1"), read.get(0).computers()));
    }

    /**
     * The number of a game of the additional modes is shown with an A.
     */
    @Test
    void theNumberOfAnAdditionalGameIsShownWithAnA() {
        assertEquals("A2", GameHistory.label(2, true));
        assertEquals("2", GameHistory.label(2, false));
    }

    /**
     * The history of the additional game modes with two games: a 2 vs 2 game and, an hour later, a game against the
     * computer.
     */
    private GameHistory withAPairsGameAndAComputerGame() throws Exception {
        GameHistory additional = new GameHistory(folder, true);
        LocalDateTime when = LocalDateTime.of(2026, 12, 20, 11, 10, 0);
        additional.append(new GameHistory.GameRecord(additional.nextGameId(), Game.Level.MEDIUM, when,
                List.of("Islam", "Fahid", "Rami", "Ghazal"), Duration.ofMinutes(26), GameHistory.Mode.TEAMS, List.of()));
        additional.append(new GameHistory.GameRecord(additional.nextGameId(), Game.Level.EASY, when.plusHours(1),
                List.of("Islam", "CPU 1"), Duration.ofMinutes(12), GameHistory.Mode.COMPUTER, List.of("CPU 1")));
        return additional;
    }

    /**
     * Export and import keep the two files apart: a file of the additional game modes comes back into that file, and
     * the course's file cannot be imported as one of the additional modes, nor the other way round.
     */
    @Test
    void exportAndImportKeepTheTwoFilesApart() throws Exception {
        GameHistory additional = new GameHistory(folder, true);
        additional.append(new GameHistory.GameRecord(1, Game.Level.HARD, LocalDateTime.of(2026, 12, 20, 10, 20),
                List.of("Ghazal", "Rami", "Islam", "Fahid"), Duration.ofMinutes(16), GameHistory.Mode.ELIMINATION,
                List.of()));
        Path exported = folder.resolve("additional.csv");
        assertEquals(1, additional.export(exported));
        Path other = Files.createDirectory(folder.resolve("other"));
        GameHistory.ImportResult result = new GameHistory(other, true).importFrom(exported);
        assertEquals(1, result.added());
        assertEquals(GameHistory.Mode.ELIMINATION, new GameHistory(other, true).readAll().games().get(0).mode());
        assertThrows(GameHistory.NotAHistoryFileException.class, () -> new GameHistory(other).importFrom(exported));
        new GameHistory(folder).append(record(1, LocalDateTime.of(2026, 12, 20, 9, 0)));
        Path course = folder.resolve("course.csv");
        new GameHistory(folder).export(course);
        assertThrows(GameHistory.NotAHistoryFileException.class, () -> new GameHistory(other, true).importFrom(course));
    }

    /**
     * The mode of a match: classic for people only, vs Computer with a computer player, and 2 vs 2 or Elimination by
     * the mode chosen.
     */
    @Test
    void theModeOfAMatch() {
        List<Player.Color> colors = Player.Color.PRESETS;
        List<Question> questions = QuestionBank.startingQuestions();
        assertEquals(GameHistory.Mode.CLASSIC, GameHistory.Mode.of(SavedGame.newGame(Game.Level.EASY,
                Game.Mode.CLASSIC, List.of(new Player.Setup("A", colors.get(0)), new Player.Setup("B", colors.get(1))),
                questions)));
        assertEquals(GameHistory.Mode.COMPUTER, GameHistory.Mode.of(SavedGame.newGame(Game.Level.EASY,
                Game.Mode.CLASSIC, List.of(new Player.Setup("A", colors.get(0)),
                        new Player.Setup("B", colors.get(1), ComputerPlayer.Skill.values()[0])), questions)));
        assertEquals(GameHistory.Mode.TEAMS, GameHistory.Mode.of(SavedGame.newGame(Game.Level.EASY, Game.Mode.TEAMS,
                List.of(new Player.Setup("A", colors.get(0)), new Player.Setup("B", colors.get(1)),
                        new Player.Setup("C", colors.get(0)), new Player.Setup("D", colors.get(1))), questions)));
    }
}
