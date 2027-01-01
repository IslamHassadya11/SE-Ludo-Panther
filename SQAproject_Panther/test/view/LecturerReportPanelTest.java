package view;

import model.AnswerLog;
import model.Game;
import model.LecturerReport;
import model.Question;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the lecturer report screen: the six numbers on top, the keys of the periods and the two pages, the rows
 * that go to a file, and the pictures of its pages.
 */
class LecturerReportPanelTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 22);

    private static Question question(int id, Question.Topic topic) {
        return new Question(id, "Question " + id + "?", List.of("first", "second", "third", "fourth"), 1,
                "The second.", Game.Level.MEDIUM, topic);
    }

    private static final Question PATTERN = question(1, Question.Topic.DESIGN_PATTERNS);
    private static final Question SCRUM = question(2, Question.Topic.AGILE);

    private static LecturerReport report(LecturerReport.Period period) {
        List<AnswerLog.Entry> log = new ArrayList<>();
        Object[][] answers = {{"2026-12-08", PATTERN, 0, "Dana"}, {"2026-12-08", PATTERN, 0, "Omar"},
                {"2026-12-15", PATTERN, 1, "Dana"}, {"2026-12-15", SCRUM, 1, "Omar"}, {"2026-12-15", SCRUM, 1, "Lina"}};
        for (Object[] a : answers) {
            Question q = (Question) a[1];
            log.add(new AnswerLog.Entry(LocalDate.parse((String) a[0]), AnswerLog.fingerprint(q), q.topic(),
                    q.level(), (int) a[2], (int) a[2] == q.correctIndex(), AnswerLog.playerKey((String) a[3]),
                    Game.Mode.CLASSIC));
        }
        return new LecturerReport(log, List.of(PATTERN, SCRUM, question(3, Question.Topic.REVIEWS)), period, TODAY);
    }

    /**
     * The numbers on top come from the report, the hardest topic is chosen first, and the keys choose a period and
     * a page.
     */
    @Test
    void theScreenShowsTheReportAndItsKeysChoose() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        List<Object> seen = new ArrayList<>();
        List<LecturerReport.Period> asked = new ArrayList<>();
        SwingUtilities.invokeAndWait(() -> {
            LecturerReportPanel panel = new LecturerReportPanel();
            panel.setListener(new LecturerReportPanel.Listener() {
                @Override
                public void reportClosed() {
                }

                @Override
                public void periodChosen(LecturerReport.Period period) {
                    asked.add(period);
                }

                @Override
                public void statisticsRequested() {
                }

                @Override
                public void logoutRequested() {
                }
            });
            panel.showReport(report(LecturerReport.Period.SEMESTER));
            seen.add(panel.numbers().stream().map(n -> n[0] + " " + n[1]).toList());
            seen.add(panel.topic());
            seen.add(panel.page());
            // The keys: three periods, then the two pages.
            panel.pills().get(1).doClick();
            panel.pills().get(4).doClick();
            seen.add(panel.page());
            panel.chooseTopic(Question.Topic.AGILE);
            seen.add(panel.topic());
            seen.add(panel.rows());
            List<BufferedImage> pictures = panel.pictures();
            seen.add(pictures.size());
            seen.add(pictures.get(0).getWidth() + "x" + pictures.get(0).getHeight());
            seen.add(AllScreensTest.hasDrawing(pictures.get(1)));
        });
        @SuppressWarnings("unchecked")
        List<List<String>> rows = (List<List<String>>) seen.get(5);
        assertAll(
                () -> assertEquals(List.of("5 answers given", "60% answered right", "3 players who answered",
                        "1 questions never asked", "Design patterns most improved topic", "Tuesday busiest day"),
                        seen.get(0)),
                () -> assertEquals(Question.Topic.DESIGN_PATTERNS, seen.get(1), "the hardest topic is shown first"),
                () -> assertEquals(1, seen.get(2)),
                () -> assertEquals(List.of(LecturerReport.Period.MONTH), asked),
                () -> assertEquals(2, seen.get(3)),
                () -> assertEquals(Question.Topic.AGILE, seen.get(4)),
                () -> assertEquals(List.of("Lecturer report", "This semester"), rows.get(0)),
                () -> assertTrue(rows.contains(List.of("Design patterns", "3", "1", "67%"))),
                () -> assertTrue(rows.contains(List.of("Design patterns", "Question 1?", "3", "67%", "first", "2"))),
                () -> assertTrue(rows.contains(List.of("Medium", "5", "3", "60%"))),
                () -> assertEquals(2, seen.get(6), "one picture for each page"),
                () -> assertEquals("1600x1000", seen.get(7)),
                () -> assertEquals(true, seen.get(8)));
    }
}
