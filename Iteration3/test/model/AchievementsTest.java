package model;

import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the achievements and the leaderboard (F24).
 */
class AchievementsTest {

    @TempDir
    Path folder;

    private static GameHistory.GameRecord game(int id, String... places) {
        return new GameHistory.GameRecord(id, Game.Level.EASY, LocalDateTime.of(2026, 12, 12, 10, 0), List.of(places),
                Duration.ofMinutes(20));
    }

    /**
     * The leaderboard counts the wins and the games of every name: most wins first, then the higher win rate.
     */
    @Test
    void theLeaderboardCountsWinsAndGames() {
        List<Achievements.Standing> rows = Achievements.leaderboard(List.of(game(1, "Islam", "Dana"),
                game(2, "Islam", "Omar"), game(3, "Omar", "Islam", "Dana"), game(4, "Dana", "Omar")));
        assertEquals(List.of("Islam", "Dana", "Omar"), rows.stream().map(Achievements.Standing::name).toList());
        assertEquals(new Achievements.Standing("Islam", 2, 3), rows.get(0));
        assertEquals(1.0 / 3, rows.get(1).winRate(), 1e-9);
        assertTrue(Achievements.leaderboard(List.of()).isEmpty());
    }

    /**
     * A finished Hard game unlocks Hard Core for its winner, once; the day it was unlocked is kept, and a quit game
     * unlocks nothing.
     */
    @Test
    void aFinishedGameUnlocksAchievementsOnce() {
        Achievements achievements = new Achievements(folder);
        Player.Color green = Player.Color.PRESETS.get(0);
        Player.Color other = Player.Color.PRESETS.get(2);
        Game quit = SavedGame.newGame(Game.Level.HARD, Game.Mode.CLASSIC,
                List.of(new Player.Setup("Dana", green), new Player.Setup("Omar", other)),
                QuestionBank.startingQuestions());
        quit.quit();
        assertTrue(achievements.record(quit, LocalDate.of(2026, 12, 11)).isEmpty());

        Game hard = Game.testGame(Game.Level.HARD, Board.build(Game.Level.HARD, new java.util.SplittableRandom(1)),
                List.of(new Player.Setup("Dana", green), new Player.Setup("Omar", other)),
                Dice.forLevel(Game.Level.HARD, new java.util.SplittableRandom(2)),
                new Dice.Boosted(new java.util.SplittableRandom(3), Dice.ULTRA_BOOST_FACES),
                new Question.Deck(QuestionBank.startingQuestions(), new java.util.SplittableRandom(4)),
                () -> Surprise.EXTRA_ROLL, new java.util.SplittableRandom(5), java.time.Clock.systemUTC());
        // A test game is never counted.
        hard.testControls().finishNow();
        assertTrue(achievements.record(hard, LocalDate.of(2026, 12, 12)).isEmpty());
        assertTrue(achievements.of("Dana").isEmpty());
        assertEquals(Set.of(), Set.copyOf(achievements.of("Nobody").keySet()));
        assertEquals(Map.of(), achievements.of("Omar"));

        Game played = SavedGame.newGame(Game.Level.HARD, Game.Mode.CLASSIC,
                List.of(new Player.Setup("Dana", green), new Player.Setup("Omar", other)),
                QuestionBank.startingQuestions());
        for (int i = 0; i < 20_000 && !played.isOver(); i++) {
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
        String winner = played.winner().orElseThrow().name();
        LocalDate day = LocalDate.of(2026, 12, 12);
        Map<String, Set<Achievements.Achievement>> now = achievements.record(played, day);
        assertTrue(now.get(winner).contains(Achievements.Achievement.HARD_CORE));
        assertEquals(day, achievements.of(winner).get(Achievements.Achievement.HARD_CORE));
        // The same achievement is not unlocked twice.
        Map<String, Set<Achievements.Achievement>> again = achievements.record(played, day.plusDays(1));
        assertFalse(again.getOrDefault(winner, Set.of()).contains(Achievements.Achievement.HARD_CORE));
        assertEquals(day, new Achievements(folder).of(winner).get(Achievements.Achievement.HARD_CORE));
    }
}
