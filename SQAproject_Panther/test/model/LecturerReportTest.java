package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the lecturer report and of the answer log it reads: the log keeps answers with their day and without a
 * player name, and the report counts them for a period by topic, question, level, week and player.
 */
class LecturerReportTest {

    @TempDir
    Path folder;

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static Question question(int id, Question.Topic topic, Game.Level level) {
        return new Question(id, "Question " + id + "?", List.of("first", "second", "third", "fourth"), 1,
                "The second.", level, topic);
    }

    private static final Question PATTERN = question(1, Question.Topic.DESIGN_PATTERNS, Game.Level.HARD);
    private static final Question OBSERVER = question(2, Question.Topic.DESIGN_PATTERNS, Game.Level.EASY);
    private static final Question SCRUM = question(3, Question.Topic.AGILE, Game.Level.MEDIUM);
    private static final Question NEVER = question(4, Question.Topic.REVIEWS, Game.Level.EASY);
    private static final List<Question> BANK = List.of(PATTERN, OBSERVER, SCRUM, NEVER);

    private static AnswerLog.Entry answer(LocalDate day, Question q, int chosen, String player) {
        return new AnswerLog.Entry(day, AnswerLog.fingerprint(q), q.topic(), q.level(), chosen,
                chosen == q.correctIndex(), AnswerLog.playerKey(player), Game.Mode.CLASSIC);
    }

    private static List<AnswerLog.Entry> log() {
        List<AnswerLog.Entry> log = new ArrayList<>();
        // Last semester: one old answer.
        log.add(answer(LocalDate.of(2026, 5, 4), SCRUM, 0, "Dana"));
        // This semester, before this month.
        log.add(answer(LocalDate.of(2026, 11, 3), PATTERN, 0, "Dana"));
        log.add(answer(LocalDate.of(2026, 11, 3), PATTERN, 0, "Omar"));
        log.add(answer(LocalDate.of(2026, 11, 10), PATTERN, 2, "Lina"));
        log.add(answer(LocalDate.of(2026, 11, 10), SCRUM, 0, "Dana"));
        // This month: a Tuesday with most of the answers.
        log.add(answer(LocalDate.of(2026, 12, 15), PATTERN, 1, "Dana"));
        log.add(answer(LocalDate.of(2026, 12, 15), OBSERVER, 1, "Omar"));
        log.add(answer(LocalDate.of(2026, 12, 15), SCRUM, 1, "Lina"));
        log.add(answer(LocalDate.of(2026, 12, 21), SCRUM, 1, "dana"));
        return log;
    }

    /**
     * The log writes an answer with its day and reads it back, and holds a key instead of the player's name.
     */
    @Test
    void theLogKeepsAnswersWithoutNames() throws Exception {
        AnswerLog log = new AnswerLog(folder);
        Player dana = new Game(Game.Level.EASY, GameFixtures.easyBoard(),
                List.of(new Player.Setup("Dana Levi", Player.Color.PRESETS.get(0)),
                        new Player.Setup("Omar", Player.Color.PRESETS.get(1))),
                new ScriptedDice(), GameFixtures.FIRST_IN_ORDER, java.time.Clock.systemUTC()).players().get(0);
        boolean written = log.record(new Game.Answer(dana, SCRUM, 2, false), Game.Mode.TEAMS, TODAY);
        Files.writeString(folder.resolve(AnswerLog.FILE), "a damaged line\n",
                java.nio.file.StandardOpenOption.APPEND);
        List<AnswerLog.Entry> entries = log.entries();
        String file = Files.readString(folder.resolve(AnswerLog.FILE));
        assertAll(
                () -> assertTrue(written),
                () -> assertEquals(1, entries.size(), "a damaged line is left out"),
                () -> assertEquals(new AnswerLog.Entry(TODAY, AnswerLog.fingerprint(SCRUM), Question.Topic.AGILE,
                        Game.Level.MEDIUM, 2, false, AnswerLog.playerKey("dana levi"), Game.Mode.TEAMS),
                        entries.get(0)),
                () -> assertFalse(file.contains("Dana"), "the name is not in the file"),
                () -> assertEquals(AnswerLog.playerKey("Dana Levi"), AnswerLog.playerKey("  dana levi ")),
                () -> assertNotEquals(AnswerLog.playerKey("Dana"), AnswerLog.playerKey("Omar")),
                () -> assertTrue(new AnswerLog(folder.resolve("nothing here")).entries().isEmpty()));
    }

    /**
     * The numbers on top: answers, right answers, players, questions never asked, the busiest day and the most
     * improved topic, for the semester, the month and all time.
     */
    @Test
    void theNumbersOfAPeriod() {
        LecturerReport semester = new LecturerReport(log(), BANK, LecturerReport.Period.SEMESTER, TODAY);
        LecturerReport month = new LecturerReport(log(), BANK, LecturerReport.Period.MONTH, TODAY);
        LecturerReport all = new LecturerReport(log(), BANK, LecturerReport.Period.ALL, TODAY);
        assertAll(
                () -> assertEquals(LocalDate.of(2026, 10, 1), LecturerReport.Period.SEMESTER.start(TODAY)),
                () -> assertEquals(LocalDate.of(2025, 10, 1),
                        LecturerReport.Period.SEMESTER.start(LocalDate.of(2026, 1, 20))),
                () -> assertEquals(LocalDate.of(2026, 3, 1),
                        LecturerReport.Period.SEMESTER.start(LocalDate.of(2026, 5, 4))),
                () -> assertEquals(new LecturerReport.Count(8, 4), semester.total()),
                () -> assertEquals(50, semester.total().percentRight()),
                () -> assertEquals(new LecturerReport.Count(4, 4), month.total()),
                () -> assertEquals(new LecturerReport.Count(9, 4), all.total()),
                () -> assertEquals(3, semester.players(), "Dana and dana are one player"),
                () -> assertEquals(1, semester.neverAsked(), "only the Reviews question was never asked"),
                () -> assertEquals(Optional.of(DayOfWeek.TUESDAY), semester.busiestDay()),
                // Agile went from all wrong to all right; Design patterns only from none to two of three.
                () -> assertEquals(Optional.of(Question.Topic.AGILE), semester.mostImproved()),
                () -> assertEquals(Optional.empty(), month.mostImproved()),
                () -> assertEquals(Optional.empty(),
                        new LecturerReport(List.of(), BANK, LecturerReport.Period.ALL, TODAY).busiestDay()),
                () -> assertEquals(0, new LecturerReport.Count(0, 0).percentWrong()));
    }

    /**
     * Topics come hardest first, each names its most missed questions with the most common mistake, and the answers
     * are counted at each level.
     */
    @Test
    void topicsQuestionsAndLevels() {
        LecturerReport report = new LecturerReport(log(), BANK, LecturerReport.Period.SEMESTER, TODAY);
        Map<Question.Topic, LecturerReport.Count> topics = report.byTopic();
        List<LecturerReport.Missed> missed = report.mostMissed(Question.Topic.DESIGN_PATTERNS);
        assertAll(
                () -> assertEquals(new LecturerReport.Count(5, 2), topics.get(Question.Topic.DESIGN_PATTERNS)),
                () -> assertEquals(60, topics.get(Question.Topic.DESIGN_PATTERNS).percentWrong()),
                () -> assertEquals(new LecturerReport.Count(3, 2), topics.get(Question.Topic.AGILE)),
                () -> assertEquals(new LecturerReport.Count(0, 0), topics.get(Question.Topic.MVC)),
                () -> assertEquals(List.of(Question.Topic.DESIGN_PATTERNS, Question.Topic.AGILE),
                        report.hardestFirst().subList(0, 2)),
                () -> assertEquals(Question.Topic.values().length, report.hardestFirst().size()),
                () -> assertEquals(Question.Topic.DESIGN_PATTERNS, report.mostAskedFirst().get(0)),
                () -> assertEquals(1, missed.size(), "the Observer question was never missed"),
                () -> assertSame(PATTERN, missed.get(0).question()),
                () -> assertEquals(new LecturerReport.Count(4, 1), missed.get(0).count()),
                () -> assertEquals(0, missed.get(0).mistake(), "the first answer is the most common mistake"),
                () -> assertEquals(2, missed.get(0).mistakeTimes()),
                () -> assertEquals(new LecturerReport.Count(4, 1),
                        report.byLevel(Question.Topic.DESIGN_PATTERNS).get(Game.Level.HARD)),
                () -> assertEquals(new LecturerReport.Count(1, 1),
                        report.byLevel(Question.Topic.DESIGN_PATTERNS).get(Game.Level.EASY)),
                () -> assertEquals(new LecturerReport.Count(3, 2), report.byLevel(null).get(Game.Level.MEDIUM)));
    }

    /**
     * Week by week ends with the week of today, and the players are grouped by their share of right answers.
     */
    @Test
    void weeksAndPlayers() {
        LecturerReport report = new LecturerReport(log(), BANK, LecturerReport.Period.SEMESTER, TODAY);
        List<LecturerReport.Count> weeks = report.weekByWeek(null, LecturerReport.CLASS_WEEKS);
        List<LecturerReport.Count> topicWeeks = report.weekByWeek(Question.Topic.AGILE, LecturerReport.TOPIC_WEEKS);
        int[] groups = report.playersByShare();
        assertAll(
                () -> assertEquals(LecturerReport.CLASS_WEEKS, weeks.size()),
                () -> assertEquals(new LecturerReport.Count(1, 1), weeks.get(7), "16 to 22 December is this week"),
                () -> assertEquals(new LecturerReport.Count(3, 3), weeks.get(6), "15 December is the week before"),
                () -> assertEquals(new LecturerReport.Count(2, 0), weeks.get(1), "10 November, six weeks ago"),
                () -> assertEquals(new LecturerReport.Count(2, 0), weeks.get(0), "3 November, seven weeks ago"),
                () -> assertEquals(LecturerReport.TOPIC_WEEKS, topicWeeks.size()),
                () -> assertEquals(new LecturerReport.Count(1, 1), topicWeeks.get(5)),
                () -> assertEquals(new LecturerReport.Count(1, 1), topicWeeks.get(4)),
                // Dana 2 of 4, Omar 1 of 2, Lina 1 of 2: all three in 50 to 75 percent.
                () -> assertEquals(List.of(0, 0, 3, 0), java.util.Arrays.stream(groups).boxed().toList()));
    }
}
