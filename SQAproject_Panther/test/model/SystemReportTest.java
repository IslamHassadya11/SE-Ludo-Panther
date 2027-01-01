package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the system report and of the game log it reads: the log keeps every match that ended, also one that was
 * left early, without player names; the report counts matches by level and mode, by week and by day, with the players,
 * the online matches and the answers of the same period.
 */
class SystemReportTest {

    @TempDir
    Path folder;

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static GameLog.Entry game(String day, Game.Level level, GameHistory.Mode mode, boolean finished,
                                      long seconds, boolean online, String... players) {
        return new GameLog.Entry(LocalDate.parse(day), level, mode, finished, seconds, online,
                List.of(players).stream().map(AnswerLog::playerKey).toList());
    }

    private static List<GameLog.Entry> games() {
        return List.of(
                game("2026-05-04", Game.Level.EASY, GameHistory.Mode.CLASSIC, true, 400, false, "Dana", "Omar"),
                game("2026-11-03", Game.Level.MEDIUM, GameHistory.Mode.CLASSIC, true, 900, false, "Dana", "Omar"),
                game("2026-12-15", Game.Level.MEDIUM, GameHistory.Mode.CLASSIC, false, 300, true, "Dana", "Lina"),
                game("2026-12-15", Game.Level.HARD, GameHistory.Mode.CLASSIC, false, 100, false, "Omar", "Lina"),
                game("2026-12-15", Game.Level.HARD, GameHistory.Mode.TEAMS, true, 1200, true, "Dana", "Omar", "Lina",
                        "Noa"),
                game("2026-12-21", Game.Level.EASY, GameHistory.Mode.COMPUTER, true, 600, false, "dana"));
    }

    private static final Question SCRUM = new Question(1, "Question 1?", List.of("first", "second", "third", "fourth"),
            1, "The second.", Game.Level.MEDIUM, Question.Topic.AGILE);
    private static final Question OTHER = new Question(2, "Question 2?", List.of("first", "second", "third", "fourth"),
            1, "The second.", Game.Level.EASY, Question.Topic.MVC);

    private static List<AnswerLog.Entry> answers() {
        return List.of(
                new AnswerLog.Entry(LocalDate.parse("2026-11-03"), AnswerLog.fingerprint(SCRUM), SCRUM.topic(),
                        SCRUM.level(), 0, false, AnswerLog.playerKey("Dana"), Game.Mode.CLASSIC),
                new AnswerLog.Entry(LocalDate.parse("2026-12-15"), AnswerLog.fingerprint(SCRUM), SCRUM.topic(),
                        SCRUM.level(), 1, true, AnswerLog.playerKey("Lina"), Game.Mode.CLASSIC),
                new AnswerLog.Entry(LocalDate.parse("2026-12-15"), AnswerLog.fingerprint(SCRUM), SCRUM.topic(),
                        SCRUM.level(), 2, false, AnswerLog.playerKey("Omar"), Game.Mode.CLASSIC));
    }

    /**
     * The log writes a match with its day and reads it back: a match that was left early too, without names, and
     * without the computer players.
     */
    @Test
    void theLogKeepsEveryMatchThatEnded() throws Exception {
        GameLog log = new GameLog(folder);
        Game quit = new Game(Game.Level.EASY, GameFixtures.easyBoard(),
                List.of(new Player.Setup("Dana Levi", Player.Color.PRESETS.get(0)),
                        new Player.Setup("CPU", Player.Color.PRESETS.get(1), ComputerPlayer.Skill.EASY)),
                new ScriptedDice(), GameFixtures.FIRST_IN_ORDER, new GameFixtures.MutableClock());
        quit.quit();
        boolean written = log.record(quit, true, TODAY);
        Files.writeString(folder.resolve(GameLog.FILE), "not a match\n", java.nio.file.StandardOpenOption.APPEND);
        List<GameLog.Entry> entries = log.entries();
        String file = Files.readString(folder.resolve(GameLog.FILE));
        assertAll(
                () -> assertTrue(written),
                () -> assertEquals(1, entries.size(), "a damaged line is left out"),
                () -> assertEquals(new GameLog.Entry(TODAY, Game.Level.EASY, GameHistory.Mode.COMPUTER, false, 0, true,
                        List.of(AnswerLog.playerKey("Dana Levi"))), entries.get(0)),
                () -> assertFalse(file.contains("Dana"), "the name is not in the file"),
                () -> assertTrue(new GameLog(folder.resolve("nothing")).entries().isEmpty()));
    }

    /**
     * The numbers on top and the rows by level and mode, for the last thirty days and for all time.
     */
    @Test
    void theNumbersAndTheRows() {
        SystemReport month = new SystemReport(games(), answers(), List.of(SCRUM, OTHER),
                SystemReport.Period.LAST_30_DAYS, TODAY);
        SystemReport all = new SystemReport(games(), answers(), List.of(SCRUM, OTHER), SystemReport.Period.ALL, TODAY);
        SystemReport semester = new SystemReport(games(), answers(), List.of(SCRUM, OTHER),
                SystemReport.Period.SEMESTER, TODAY);
        Map<SystemReport.Kind, SystemReport.Row> rows = month.byKind();
        assertAll(
                () -> assertEquals(LocalDate.of(2026, 11, 23), SystemReport.Period.LAST_30_DAYS.start(TODAY)),
                () -> assertEquals(new SystemReport.Row(4, 2, 2200), month.total()),
                () -> assertEquals(550, month.total().averageSeconds()),
                () -> assertEquals(2, month.total().leftEarly()),
                () -> assertEquals(6, all.total().games()),
                () -> assertEquals(5, semester.total().games()),
                () -> assertEquals(4, month.players(), "Dana and dana are one player"),
                () -> assertEquals(2, month.onlineGames()),
                () -> assertEquals(new LecturerReport.Count(2, 1), month.answers()),
                () -> assertEquals(new LecturerReport.Count(3, 1), all.answers()),
                () -> assertEquals(new LecturerReport.Count(2, 1), month.answersByLevel().get(Game.Level.MEDIUM)),
                () -> assertEquals(new SystemReport.Row(1, 0, 300), rows.get(SystemReport.Kind.MEDIUM)),
                () -> assertEquals(new SystemReport.Row(1, 0, 100), rows.get(SystemReport.Kind.HARD)),
                () -> assertEquals(new SystemReport.Row(1, 1, 1200), rows.get(SystemReport.Kind.TEAMS),
                        "a 2 vs 2 match counts as 2 vs 2, whatever its level"),
                () -> assertEquals(new SystemReport.Row(1, 1, 600), rows.get(SystemReport.Kind.COMPUTER)),
                () -> assertEquals(new SystemReport.Row(0, 0, 0), rows.get(SystemReport.Kind.ELIMINATION)),
                () -> assertEquals(0, new SystemReport.Row(0, 0, 0).averageSeconds()),
                () -> assertEquals(Optional.of(SystemReport.Kind.MEDIUM), all.playedMost()),
                () -> assertEquals(Optional.of(SystemReport.Kind.HARD), all.leftEarlyMost()),
                () -> assertEquals(2, month.questionsInBank()),
                () -> assertEquals(1, month.neverAsked()),
                () -> assertEquals(Optional.of(Question.Topic.AGILE), month.hardestTopic()));
    }

    /**
     * Matches week by week and day by day, and a report without matches has no busiest day and no hardest topic.
     */
    @Test
    void weeksDaysAndAnEmptyReport() {
        SystemReport report = new SystemReport(games(), answers(), List.of(SCRUM, OTHER), SystemReport.Period.ALL,
                TODAY);
        SystemReport empty = new SystemReport(List.of(), List.of(), List.of(SCRUM), SystemReport.Period.ALL, TODAY);
        List<Integer> weeks = report.gamesByWeek();
        assertAll(
                () -> assertEquals(SystemReport.WEEKS, weeks.size()),
                () -> assertEquals(1, weeks.get(7), "21 December is in the week of today"),
                () -> assertEquals(3, weeks.get(6), "15 December is the week before"),
                () -> assertEquals(1, weeks.get(0), "3 November, seven weeks ago"),
                () -> assertEquals(3, report.gamesByDay().get(DayOfWeek.TUESDAY) - 1,
                        "three matches on 15 December and one on 3 November"),
                () -> assertEquals(Optional.of(DayOfWeek.TUESDAY), report.busiestDay()),
                () -> assertEquals(Optional.empty(), empty.busiestDay()),
                () -> assertEquals(Optional.empty(), empty.hardestTopic()),
                () -> assertEquals(Optional.empty(), empty.playedMost()),
                () -> assertEquals(Optional.empty(), empty.leftEarlyMost()),
                () -> assertEquals(0, empty.players()));
    }
}
