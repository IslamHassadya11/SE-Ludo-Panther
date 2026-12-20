package model;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of a match saved to be continued later (F11).
 */
class SavedGameTest {

    @TempDir
    Path folder;

    private static Player.Color color(String name) {
        return Player.Color.PRESETS.stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    private static List<Player.Setup> players() {
        return List.of(new Player.Setup("Dana", color("Green")), new Player.Setup("Omar", color("Yellow")),
                new Player.Setup("Rami", color("Blue"), ComputerPlayer.Skill.EASY));
    }

    /**
     * Plays a number of actions, always the first one the game allows.
     */
    private static void play(Game game, int actions) {
        for (int i = 0; i < actions && !game.isOver(); i++) {
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> game.move(game.movablePieces().stream()
                        .max(Comparator.comparingInt(Piece::progress)).orElseThrow());
                case AWAITING_ANSWER -> game.answer(i % Question.ANSWER_COUNT);
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> {
                    return;
                }
            }
        }
    }

    /**
     * @return where every panther stands, who plays, the round and the phase
     */
    private static List<Object> picture(Game game) {
        List<Object> all = new ArrayList<>();
        for (Player player : game.players()) {
            all.add(player.name());
            player.pieces().forEach(piece -> all.add(piece.progress()));
            all.add(game.stats().squaresWalked(player));
        }
        all.add(game.currentPlayer().name());
        all.add(game.round());
        all.add(game.phase());
        all.add(game.lastRoll().map(Dice.Roll::toString).orElse(""));
        return all;
    }

    /**
     * A saved match comes back exactly as it was: the same panthers on the same squares, the same player to act, the
     * same round, and the same playing time.
     */
    @Test
    void aSavedMatchComesBackAsItWas() {
        Game game = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, players(),
                QuestionBank.startingQuestions());
        play(game, 70);
        assertFalse(game.isOver());
        Path file = folder.resolve(SavedGame.FILE_NAME);
        assertTrue(SavedGame.save(game, file));
        Duration playedBefore = game.elapsed();

        SavedGame saved = SavedGame.open(file).orElseThrow();
        Game again = saved.rebuild();
        assertEquals(picture(game), picture(again));
        assertTrue(again.elapsed().minus(playedBefore).abs().toSeconds() < 5);
        assertEquals(List.of("Dana", "Omar", "Rami"), saved.summary().players().stream().sorted().toList());
        assertEquals(Game.Level.MEDIUM, saved.summary().level());
    }

    /**
     * A continued match can be played on and saved again; it then comes back with everything played after it was
     * continued.
     */
    @Test
    void aContinuedMatchCanBeSavedAgain() {
        Game game = SavedGame.newGame(Game.Level.HARD, Game.Mode.CLASSIC, players(), QuestionBank.startingQuestions());
        play(game, 60);
        Path file = folder.resolve(SavedGame.FILE_NAME);
        assertTrue(SavedGame.save(game, file));
        Game continued = SavedGame.open(file).orElseThrow().rebuild();
        play(continued, 60);
        assertTrue(SavedGame.save(continued, file));
        assertEquals(picture(continued), picture(SavedGame.open(file).orElseThrow().rebuild()));
    }

    /**
     * A file that was changed by hand, or is not a saved match, is not opened.
     */
    @Test
    void aChangedFileIsNotOpened() throws Exception {
        Game game = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, players(), QuestionBank.startingQuestions());
        play(game, 20);
        Path file = folder.resolve(SavedGame.FILE_NAME);
        assertTrue(SavedGame.save(game, file));
        byte[] bytes = Files.readAllBytes(file);
        bytes[bytes.length - 3] ^= 0x10;
        Files.write(file, bytes);
        assertTrue(SavedGame.open(file).isEmpty());
        Files.writeString(file, "level=EASY");
        assertTrue(SavedGame.open(file).isEmpty());
        assertTrue(SavedGame.open(folder.resolve("none.dat")).isEmpty());
    }

    /**
     * The questions and answers of the match cannot be read in the file.
     */
    @Test
    void theFileDoesNotShowTheQuestions() throws Exception {
        List<Question> questions = QuestionBank.startingQuestions();
        Game game = SavedGame.newGame(Game.Level.MEDIUM, Game.Mode.CLASSIC, players(), questions);
        Path file = folder.resolve(SavedGame.FILE_NAME);
        assertTrue(SavedGame.save(game, file));
        String text = new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(text.contains(questions.get(0).text()));
        assertFalse(text.contains("Dana"));
    }

    /**
     * A match that was not made to be saved, or is over, cannot be saved; removing the file removes the save.
     */
    @Test
    void onlyARunningRecordedMatchIsSaved() {
        Game plain = new Game(Game.Level.EASY, Board.build(Game.Level.EASY, new java.util.SplittableRandom(1)),
                players(), Dice.forLevel(Game.Level.EASY, new java.util.SplittableRandom(2)),
                new java.util.SplittableRandom(3), java.time.Clock.systemUTC());
        Path file = folder.resolve(SavedGame.FILE_NAME);
        assertFalse(SavedGame.canSave(plain));
        assertFalse(SavedGame.save(plain, file));
        Game game = SavedGame.newGame(Game.Level.EASY, Game.Mode.CLASSIC, players(), QuestionBank.startingQuestions());
        assertTrue(SavedGame.canSave(game));
        assertTrue(SavedGame.save(game, file));
        assertTrue(SavedGame.exists(file));
        SavedGame.remove(file);
        assertFalse(SavedGame.exists(file));
        game.quit();
        assertFalse(SavedGame.save(game, file));
    }
}
