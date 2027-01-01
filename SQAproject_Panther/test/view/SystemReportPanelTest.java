package view;

import model.AnswerLog;
import model.Game;
import model.GameHistory;
import model.GameLog;
import model.Question;
import model.SystemReport;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the system report screen: the six numbers on top, the keys of the periods and the two pages, the sentence
 * about what is played most, the rows that go to a file, and the pictures of its pages.
 */
class SystemReportPanelTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static SystemReport report() {
        List<GameLog.Entry> games = List.of(
                new GameLog.Entry(LocalDate.parse("2026-12-15"), Game.Level.MEDIUM, GameHistory.Mode.CLASSIC, true,
                        860, false, List.of(AnswerLog.playerKey("Dana"), AnswerLog.playerKey("Omar"))),
                new GameLog.Entry(LocalDate.parse("2026-12-15"), Game.Level.MEDIUM, GameHistory.Mode.CLASSIC, true,
                        860, true, List.of(AnswerLog.playerKey("Dana"), AnswerLog.playerKey("Lina"))),
                new GameLog.Entry(LocalDate.parse("2026-12-21"), Game.Level.HARD, GameHistory.Mode.CLASSIC, false,
                        200, false, List.of(AnswerLog.playerKey("Omar"), AnswerLog.playerKey("Lina"))));
        Question q = new Question(1, "Question 1?", List.of("first", "second", "third", "fourth"), 1, "The second.",
                Game.Level.MEDIUM, Question.Topic.AGILE);
        List<AnswerLog.Entry> answers = List.of(new AnswerLog.Entry(LocalDate.parse("2026-12-15"),
                        AnswerLog.fingerprint(q), q.topic(), q.level(), 1, true, AnswerLog.playerKey("Dana"),
                        Game.Mode.CLASSIC),
                new AnswerLog.Entry(LocalDate.parse("2026-12-15"), AnswerLog.fingerprint(q), q.topic(), q.level(), 0,
                        false, AnswerLog.playerKey("Omar"), Game.Mode.CLASSIC));
        return new SystemReport(games, answers, List.of(q), SystemReport.Period.LAST_30_DAYS, TODAY);
    }

    /**
     * The numbers and the sentence come from the report, and the keys choose a period and a page.
     */
    @Test
    void theScreenShowsTheReportAndItsKeysChoose() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        List<Object> seen = new ArrayList<>();
        List<SystemReport.Period> asked = new ArrayList<>();
        List<String> closed = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            SystemReportPanel panel = new SystemReportPanel();
            panel.setListener(new SystemReportPanel.Listener() {
                @Override
                public void reportClosed() {
                    closed.add("closed");
                }

                @Override
                public void periodChosen(SystemReport.Period period) {
                    asked.add(period);
                }
            });
            panel.showReport(report());
            seen.add(panel.numbers().stream().map(n -> n[0] + " " + n[1]).toList());
            seen.add(panel.kindLine());
            seen.add(panel.page());
            panel.pills().get(2).doClick();
            panel.pills().get(4).doClick();
            seen.add(panel.page());
            seen.add(panel.rows());
            seen.add(panel.pictures().size());
            seen.add(AllScreensTest.hasDrawing(panel.pictures().get(1)));
            seen.add(panel.serverWords());
            panel.showServer(23, 0);
            seen.add(panel.serverWords());
        });
        @SuppressWarnings("unchecked")
        List<List<String>> rows = (List<List<String>>) seen.get(4);
        assertAll(
                () -> assertEquals(List.of("3 games played", "3 players", "1 online games", "2 questions asked",
                        "50% answered right", "10:40 average game time"), seen.get(0)),
                () -> assertEquals("Medium is played most. Hard games are left early most often.", seen.get(1)),
                () -> assertEquals(1, seen.get(2)),
                () -> assertEquals(List.of(SystemReport.Period.ALL), asked),
                () -> assertEquals(2, seen.get(3)),
                () -> assertEquals(List.of("System report", "Last 30 days"), rows.get(0)),
                () -> assertTrue(rows.contains(List.of("Medium", "2", "2", "0", "14:20"))),
                () -> assertTrue(rows.contains(List.of("Hard", "1", "0", "1", "03:20"))),
                () -> assertTrue(rows.contains(List.of("Questions in the bank", "1"))),
                () -> assertEquals(2, seen.get(5)),
                () -> assertEquals(true, seen.get(6)),
                () -> assertEquals(List.of("no answer", "no answer"), seen.get(7),
                        "before the Panther server answered"),
                () -> assertEquals(List.of("23", "0"), seen.get(8), "registered profiles and server problems"),
                () -> assertEquals("14:20", SystemReportPanel.clock(860)));
    }
}
