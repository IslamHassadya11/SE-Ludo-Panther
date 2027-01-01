package model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of what the games of a player add up to: games won, right answers by topic, the strongest and the weakest
 * topic, places, modes, the favorite, and the report of one level.
 */
class PlayerReportTest {

    private static PlayedGame game(Game.Level level, PlayedGame.Mode mode, int place, List<Integer> right,
                                   List<Integer> wrong, int chomps, int streak) {
        return new PlayedGame(LocalDate.of(2026, 12, 27), level, mode, place, 4, right, wrong, chomps, 2, 3, 5, streak,
                1, 1500, mode == PlayedGame.Mode.COMPUTER);
    }

    private static final List<PlayedGame> GAMES = List.of(
            // Agile 3 of 4, MVC 1 of 3
            game(Game.Level.EASY, PlayedGame.Mode.CLASSIC, 1, List.of(3, 1), List.of(1, 2), 2, 3),
            // Agile 1 of 1, Design patterns 0 of 2
            game(Game.Level.MEDIUM, PlayedGame.Mode.CLASSIC, 3, List.of(1), List.of(0, 0, 2), 0, 1),
            game(Game.Level.MEDIUM, PlayedGame.Mode.TEAMS, 1, List.of(), List.of(), 1, 0),
            game(Game.Level.MEDIUM, PlayedGame.Mode.TEAMS, 2, List.of(), List.of(), 0, 0),
            game(Game.Level.HARD, PlayedGame.Mode.COMPUTER, 4, List.of(0, 2), List.of(), 4, 2));

    /**
     * The whole report: 2 of 5 won, 7 of 12 right, the topics best first, the places, and what the player did on the
     * board.
     */
    @Test
    void allLevels() {
        PlayerReport report = new PlayerReport(GAMES, null);
        assertAll(
                () -> assertEquals(new PlayerReport.Share(2, 5), report.won()),
                () -> assertEquals(40, report.won().percent()),
                () -> assertEquals(new PlayerReport.Share(7, 12), report.right()),
                () -> assertEquals(new PlayerReport.Share(4, 5), report.topic(Question.Topic.AGILE)),
                () -> assertEquals(new PlayerReport.Share(3, 5), report.topic(Question.Topic.MVC)),
                () -> assertEquals(new PlayerReport.Share(0, 2), report.topic(Question.Topic.DESIGN_PATTERNS)),
                () -> assertEquals(List.of(Question.Topic.AGILE, Question.Topic.MVC, Question.Topic.DESIGN_PATTERNS),
                        report.topicsBestFirst(), "topics nobody asked about are left out"),
                () -> assertEquals(Optional.of(Question.Topic.AGILE), report.strongest()),
                () -> assertEquals(Optional.of(Question.Topic.DESIGN_PATTERNS), report.weakest()),
                () -> assertEquals(List.of(2, 1, 1, 1), report.places()),
                () -> assertEquals(7, report.chomps()),
                () -> assertEquals(10, report.eaten()),
                () -> assertEquals(15, report.home()),
                () -> assertEquals(25, report.sixes()),
                () -> assertEquals(3, report.bestStreak()),
                () -> assertEquals(5, report.lifelines()),
                () -> assertEquals(GAMES.subList(2, 5), report.last(3)),
                () -> assertEquals(3, report.numberOfFirstOfLast(3)),
                () -> assertEquals(1, report.numberOfFirstOfLast(10)));
    }

    /**
     * The modes: games won of games played in each, the favorite with its level, and where the player wins most.
     */
    @Test
    void modes() {
        PlayerReport report = new PlayerReport(GAMES, null);
        assertAll(
                () -> assertEquals(new PlayerReport.Share(1, 2), report.mode(PlayedGame.Mode.CLASSIC)),
                () -> assertEquals(new PlayerReport.Share(1, 2), report.mode(PlayedGame.Mode.TEAMS)),
                () -> assertEquals(new PlayerReport.Share(0, 1), report.mode(PlayedGame.Mode.COMPUTER)),
                () -> assertEquals(new PlayerReport.Share(0, 0), report.mode(PlayedGame.Mode.CHAOS)),
                () -> assertEquals(Optional.of(Map.entry(PlayedGame.Mode.CLASSIC, Game.Level.EASY)), report.favorite(),
                        "two ways were played equally often: the first one, with its first level"),
                () -> assertEquals(Optional.of(PlayedGame.Mode.CLASSIC), report.bestAt()));
    }

    /**
     * A report of one level looks only at the games of that level; a report without games is empty everywhere.
     */
    @Test
    void oneLevelAndNoGames() {
        PlayerReport medium = new PlayerReport(GAMES, Game.Level.MEDIUM);
        PlayerReport none = new PlayerReport(List.of(), null);
        assertAll(
                () -> assertEquals(3, medium.games().size()),
                () -> assertEquals(new PlayerReport.Share(1, 3), medium.won()),
                () -> assertEquals(new PlayerReport.Share(1, 3), medium.right()),
                () -> assertEquals(Optional.of(Map.entry(PlayedGame.Mode.TEAMS, Game.Level.MEDIUM)), medium.favorite()),
                () -> assertEquals(Optional.of(PlayedGame.Mode.TEAMS), medium.bestAt()),
                () -> assertEquals(0, none.won().percent()),
                () -> assertEquals(Optional.empty(), none.strongest()),
                () -> assertEquals(Optional.empty(), none.weakest()),
                () -> assertEquals(Optional.empty(), none.favorite()),
                () -> assertEquals(Optional.empty(), none.bestAt()),
                () -> assertEquals(List.of(0, 0, 0, 0), none.places()),
                () -> assertEquals(0, none.bestStreak()));
    }
}
