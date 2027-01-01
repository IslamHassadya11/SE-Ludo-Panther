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

    /**
     * The achievements file is encrypted, so an achievement cannot be given by hand: a readable file of an earlier
     * version is moved into it once, and a file changed outside the game is kept aside and not used, which is told
     * once.
     */
    @Test
    void theAchievementsFileIsEncrypted() throws Exception {
        java.nio.file.Files.writeString(folder.resolve(Achievements.OLD_FILE_NAME), "dana.HARD_CORE=2026-12-12\n");
        Achievements achievements = new Achievements(folder);
        assertEquals(LocalDate.of(2026, 12, 12), achievements.of("Dana").get(Achievements.Achievement.HARD_CORE));
        assertFalse(java.nio.file.Files.exists(folder.resolve(Achievements.OLD_FILE_NAME)));
        Path file = folder.resolve(Achievements.FILE_NAME);
        assertFalse(new String(java.nio.file.Files.readAllBytes(file), java.nio.charset.StandardCharsets.ISO_8859_1)
                .contains("dana"), "encrypted");
        assertEquals(LocalDate.of(2026, 12, 12), new Achievements(folder).of("Dana")
                .get(Achievements.Achievement.HARD_CORE));
        assertEquals(FileProtection.Repair.NONE, achievements.takeRepair());

        byte[] data = java.nio.file.Files.readAllBytes(file);
        data[data.length - 1] ^= 1;
        java.nio.file.Files.write(file, data);
        assertTrue(achievements.of("Dana").isEmpty());
        assertTrue(java.nio.file.Files.exists(folder.resolve(Achievements.FILE_NAME + ".damaged")));
        assertEquals(FileProtection.Repair.STARTED_AGAIN, achievements.takeRepair());
        assertEquals(FileProtection.Repair.NONE, achievements.takeRepair(), "told once");
    }

    /**
     * Plays a match to its end, every panther the furthest one and every answer right.
     */
    private static Game playToTheEnd(Game game) {
        for (int i = 0; i < 40_000 && !game.isOver(); i++) {
            switch (game.phase()) {
                case AWAITING_ROLL -> game.roll();
                case AWAITING_MOVE -> game.move(game.movablePieces().stream()
                        .max(java.util.Comparator.comparingInt(Piece::progress)).orElseThrow());
                case AWAITING_ANSWER -> game.answer(game.question().orElseThrow().correctIndex());
                case SHOWING_ANSWER -> game.continueAfterAnswer();
                case SHOWING_SURPRISE -> game.acknowledgeSurprise();
                case CHOOSING_VICTIM -> game.chooseVictim(game.victimChoices().iterator().next());
                case SHOWING_NOTICE -> game.acknowledgeNotice();
                default -> {
                }
            }
        }
        assertTrue(game.isOver());
        return game;
    }

    /**
     * Computer players are not on the leaderboard, and in 2 vs 2 both players of the winning pair get the win.
     */
    @Test
    void theLeaderboardLeavesComputersOutAndCountsBothWinnersOfAPair() {
        LocalDateTime when = LocalDateTime.of(2026, 12, 20, 10, 0);
        GameHistory.GameRecord pairs = new GameHistory.GameRecord(1, Game.Level.EASY, when,
                List.of("Islam", "Fahid", "Rami", "Ghazal"), Duration.ofMinutes(20), GameHistory.Mode.TEAMS, List.of());
        GameHistory.GameRecord computer = new GameHistory.GameRecord(2, Game.Level.EASY, when,
                List.of("CPU 1", "Islam"), Duration.ofMinutes(10), GameHistory.Mode.COMPUTER, List.of("CPU 1"));
        List<Achievements.Standing> rows = Achievements.leaderboard(List.of(pairs, computer));
        // Fahid won his only game, so he is above Islam, who won one of two.
        assertEquals(new Achievements.Standing("Fahid", 1, 1), rows.get(0));
        assertEquals(new Achievements.Standing("Islam", 1, 2), rows.get(1));
        assertTrue(rows.stream().noneMatch(row -> row.name().equals("CPU 1")), "no computer on the leaderboard");
        assertEquals(0, rows.stream().filter(row -> row.name().equals("Rami")).findFirst().orElseThrow().wins());
    }

    /**
     * A computer player unlocks nothing.
     */
    @Test
    void computersGetNoAchievements() {
        Achievements achievements = new Achievements(folder);
        List<Player.Color> colors = Player.Color.PRESETS;
        Game withComputer = playToTheEnd(SavedGame.newGame(Game.Level.HARD, Game.Mode.CLASSIC,
                List.of(new Player.Setup("Dana", colors.get(0)),
                        new Player.Setup("CPU 1", colors.get(2), ComputerPlayer.Skill.values()[0])),
                QuestionBank.startingQuestions()));
        Map<String, Set<Achievements.Achievement>> now = achievements.record(withComputer, LocalDate.of(2026, 12, 20));
        assertFalse(now.containsKey("CPU 1"), "a computer player unlocks nothing");
        assertTrue(achievements.of("CPU 1").isEmpty());
    }

    /**
     * In a 2 vs 2 match both players of the winning pair unlock what a winner unlocks (Hard Core in a Hard match).
     */
    @Test
    void bothWinnersOfAPairGetTheAchievementOfAWinner() {
        List<Player.Color> colors = Player.Color.PRESETS;
        Game pairs = playToTheEnd(SavedGame.newGame(Game.Level.HARD, Game.Mode.TEAMS,
                List.of(new Player.Setup("Islam", colors.get(0)), new Player.Setup("Rami", colors.get(2)),
                        new Player.Setup("Fahid", colors.get(0)), new Player.Setup("Ghazal", colors.get(2))),
                QuestionBank.startingQuestions()));
        assertEquals(2, pairs.winners().size(), "both players of the winning pair have won");
        Map<String, Set<Achievements.Achievement>> team = new Achievements(folder.resolve("pairs"))
                .record(pairs, LocalDate.of(2026, 12, 20));
        for (Player winner : pairs.winners()) {
            assertTrue(team.get(winner.name()).contains(Achievements.Achievement.HARD_CORE), winner.name());
        }
    }
}
