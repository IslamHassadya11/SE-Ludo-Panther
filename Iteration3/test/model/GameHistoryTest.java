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
     * A damaged row is skipped and counted, the others still load (NFR-26).
     */
    @Test
    void damagedRowIsSkipped() throws Exception {
        GameHistory history = new GameHistory(folder);
        history.append(record(1, LocalDateTime.of(2026, 11, 1, 10, 0, 0)));
        Path file = folder.resolve(GameHistory.FILE_NAME);
        Files.writeString(file, Files.readString(file) + "this,is,not,a,game\n");
        GameHistory.ReadResult records = history.readAll();
        assertEquals(1, records.games().size());
        assertEquals(1, records.unreadableRows());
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
        assertEquals(1, game.gameId());
        assertEquals(Game.Level.HARD, game.level());
        assertEquals(LocalDateTime.of(2026, 10, 19, 12, 1, 0), game.finishedAt());
        assertEquals(List.of("Mor", "Noy", "Safa", "Muhammed"), game.placeNames());
        assertEquals(Duration.ofHours(1).plusMinutes(5).plusSeconds(4), game.duration());
    }

    /**
     * A game that was quit is not finished, so it is never saved to the history (FR-56).
     */
    @Test
    void quitGameIsNotSaved() {
        Game game = TestGames.game(new ScriptedTestDice(), Board.Seat.TOP_LEFT, Board.Seat.BOTTOM_RIGHT);
        TestGames.player(game, Board.Seat.BOTTOM_RIGHT).pieces().get(0).setProgress(10);
        game.quit();
        assertThrows(IllegalStateException.class, () -> GameHistory.GameRecord.of(7, game, LocalDateTime.now()));
    }
}
