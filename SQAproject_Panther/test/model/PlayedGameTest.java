package model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the record of one played game: what it takes from a real game, its line of text, the ranges of its numbers
 * and the achievements a list of games earns.
 */
class PlayedGameTest {

    private static PlayedGame game(Game.Level level, int place, List<Integer> right, int chomps, int eaten,
                                   int seconds) {
        return new PlayedGame(LocalDate.of(2026, 12, 27), level, PlayedGame.Mode.CLASSIC, place, 4, right, List.of(),
                chomps, eaten, 0, 0, 0, 0, seconds, false);
    }

    /**
     * A game played to the end gives every player a record: the winner has place 1 and all four panthers home, the
     * right answers are counted by topic, and the numbers agree with the statistics of the game.
     */
    @Test
    void takenFromARealGame() {
        Game played = SavedGame.newGame(Game.Level.HARD, Game.Mode.CLASSIC,
                List.of(new Player.Setup("Dana", GameFixtures.colorFor(Board.Seat.forPlayers(2).get(0))),
                        new Player.Setup("Omar", GameFixtures.colorFor(Board.Seat.forPlayers(2).get(1)))),
                QuestionBank.startingQuestions());
        for (int i = 0; i < 40_000 && !played.isOver(); i++) {
            switch (played.phase()) {
                case AWAITING_ROLL -> played.roll();
                case AWAITING_MOVE -> played.move(played.movablePieces().stream()
                        .max(java.util.Comparator.comparingInt(Piece::progress)).orElseThrow());
                case AWAITING_ANSWER -> played.answer(played.question().orElseThrow().correctIndex());
                case SHOWING_ANSWER -> played.continueAfterAnswer();
                case SHOWING_SURPRISE -> played.acknowledgeSurprise();
                case CHOOSING_VICTIM -> played.chooseVictim(played.victimChoices().iterator().next());
                case SHOWING_NOTICE -> played.acknowledgeNotice();
                default -> {
                }
            }
        }
        assertTrue(played.isOver());
        Player winner = played.winner().orElseThrow();
        Player loser = played.players().get(played.players().indexOf(winner) == 0 ? 1 : 0);
        LocalDate day = LocalDate.of(2026, 12, 27);
        PlayedGame won = PlayedGame.of(played, winner, day);
        PlayedGame lost = PlayedGame.of(played, loser, day);
        GameStats stats = played.stats();
        assertAll(
                () -> assertEquals(1, won.place()),
                () -> assertEquals(2, lost.place()),
                () -> assertTrue(won.won()),
                () -> assertEquals(4, won.home()),
                () -> assertEquals(2, won.players()),
                () -> assertEquals(Game.Level.HARD, won.level()),
                () -> assertEquals(PlayedGame.Mode.CLASSIC, won.mode()),
                () -> assertFalse(won.withComputer()),
                () -> assertEquals(stats.questionsRight(winner), won.rightAnswers()),
                () -> assertEquals(0, won.wrongAnswers(), "every answer was right"),
                () -> assertEquals(stats.questionsRight(winner), won.bestStreak()),
                () -> assertEquals(stats.captures(winner), won.chomps()),
                () -> assertEquals(stats.timesCaptured(loser), lost.eaten()),
                () -> assertEquals(stats.sixes(loser), lost.sixes()),
                () -> assertEquals(0, won.lifelines()),
                () -> assertEquals(day, won.day()));
    }

    /**
     * A game survives its line of text; a text that is not a game gives nothing; numbers out of range are brought
     * into range and missing topics count as zero.
     */
    @Test
    void lineOfTextAndRanges() {
        PlayedGame game = new PlayedGame(LocalDate.of(2026, 12, 27), Game.Level.MEDIUM, PlayedGame.Mode.CHAOS, 3, 4,
                List.of(1, 2, 3, 4, 5, 6, 7, 8), List.of(0, 1, 0, 1, 0, 1, 0, 1), 5, 6, 2, 9, 4, 1, 1234, true);
        PlayedGame wild = new PlayedGame(LocalDate.of(2026, 12, 27), Game.Level.EASY, PlayedGame.Mode.CLASSIC, 99, 50,
                List.of(5000, -3), null, -1, 100_000, 9, 3, 2, 99, -5, false);
        assertAll(
                () -> assertEquals(Optional.of(game), PlayedGame.decode(game.encode())),
                () -> assertFalse(game.encode().contains(" ")),
                () -> assertEquals(36, game.rightAnswers()),
                () -> assertEquals(4, game.wrongAnswers()),
                () -> assertEquals(Optional.empty(), PlayedGame.decode("not a game")),
                () -> assertEquals(Optional.empty(), PlayedGame.decode(null)),
                () -> assertEquals(Optional.empty(), PlayedGame.decode(game.encode().replace("MEDIUM", "GIANT"))),
                () -> assertEquals(4, wild.place()),
                () -> assertEquals(4, wild.players()),
                () -> assertEquals(List.of(999, 0, 0, 0, 0, 0, 0, 0), wild.right()),
                () -> assertEquals(8, wild.wrong().size()),
                () -> assertEquals(0, wild.chomps()),
                () -> assertEquals(999, wild.eaten()),
                () -> assertEquals(4, wild.home()),
                () -> assertEquals(Game.Lifeline.values().length, wild.lifelines()),
                () -> assertEquals(0, wild.seconds()),
                () -> assertEquals(LocalDate.of(2027, 1, 1), game.on(LocalDate.of(2027, 1, 1)).day()));
    }

    /**
     * The achievements follow the rules of the game: a panther eaten, ten right answers in one game, a win without
     * being eaten, a quick win, a Hard win, and every topic answered right over all the games.
     */
    @Test
    void achievementsOfAListOfGames() {
        List<Integer> none = List.of();
        PlayedGame quiet = game(Game.Level.EASY, 2, none, 0, 2, 2000);
        PlayedGame chomp = game(Game.Level.EASY, 3, none, 1, 2, 2000);
        PlayedGame professor = game(Game.Level.EASY, 4, List.of(4, 6), 0, 1, 2000);
        PlayedGame clean = game(Game.Level.MEDIUM, 1, none, 0, 0, 2000);
        PlayedGame quick = game(Game.Level.MEDIUM, 1, none, 0, 3, 899);
        PlayedGame slowWin = game(Game.Level.MEDIUM, 1, none, 0, 3, 900);
        PlayedGame hard = game(Game.Level.HARD, 1, none, 0, 3, 2000);
        PlayedGame hardLost = game(Game.Level.HARD, 2, none, 0, 3, 100);
        PlayedGame firstTopics = game(Game.Level.EASY, 2, List.of(1, 1, 1, 1, 0, 0, 0, 0), 0, 1, 2000);
        PlayedGame lastTopics = game(Game.Level.EASY, 2, List.of(0, 0, 0, 0, 1, 1, 1, 1), 0, 1, 2000);
        assertAll(
                () -> assertEquals(Set.of(), PlayedGame.achievements(List.of())),
                () -> assertEquals(Set.of(), PlayedGame.achievements(List.of(quiet, slowWin, hardLost, firstTopics))),
                () -> assertEquals(Set.of(Achievements.Achievement.FIRST_BLOOD),
                        PlayedGame.achievements(List.of(quiet, chomp))),
                () -> assertEquals(Set.of(Achievements.Achievement.PROFESSOR),
                        PlayedGame.achievements(List.of(professor))),
                () -> assertEquals(Set.of(Achievements.Achievement.UNTOUCHABLE),
                        PlayedGame.achievements(List.of(clean))),
                () -> assertEquals(Set.of(Achievements.Achievement.SPEEDY), PlayedGame.achievements(List.of(quick))),
                () -> assertEquals(Set.of(Achievements.Achievement.HARD_CORE), PlayedGame.achievements(List.of(hard))),
                () -> assertEquals(Set.of(Achievements.Achievement.ALL_TOPICS),
                        PlayedGame.achievements(List.of(firstTopics, lastTopics))));
    }
}
