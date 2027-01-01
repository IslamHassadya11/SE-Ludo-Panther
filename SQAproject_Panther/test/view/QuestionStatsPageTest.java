package view;

import model.Game;
import model.Question;
import model.QuestionStats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.JTable;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the question statistics page: it can be built and drawn in every language, with and without answers, and lists
 * the hardest question first.
 */
class QuestionStatsPageTest {

    private static QuestionStats.Result result(int id, Question.Topic topic, Integer... picks) {
        return new QuestionStats.Result(new Question(id, "Question number " + id + "?", List.of("one", "two", "three",
                "four"), 0, "Because.", Game.Level.EASY, topic), List.of(picks));
    }

    private static final List<QuestionStats.Result> RESULTS = List.of(result(1, Question.Topic.AGILE, 9, 1, 0, 0),
            result(2, Question.Topic.MVC, 1, 0, 3, 0), result(3, Question.Topic.REVIEWS, 0, 0, 0, 0));

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * The page opens in every language; without any answer it says so instead of showing an empty table.
     */
    @Test
    void thePageIsBuiltInEveryLanguage() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                Assets.Texts.setLanguage(language);
                for (List<QuestionStats.Result> results : List.of(RESULTS, List.of(RESULTS.get(2)))) {
                    QuestionStatsPage page = new QuestionStatsPage(null, results);
                    page.addNotify();
                    page.validate();
                    BufferedImage image = new BufferedImage(page.getWidth(), page.getHeight(), BufferedImage.TYPE_INT_RGB);
                    page.getContentPane().paint(image.createGraphics());
                    assertEquals(results == RESULTS, table(page.getContentPane()) != null, language.name());
                    page.dispose();
                }
            }
        });
    }

    /**
     * Only questions that were answered are listed, the one with the fewest right answers first; it is the chosen one,
     * and its card tells its most common mistake.
     */
    @Test
    void theHardestQuestionComesFirst() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            QuestionStatsPage page = new QuestionStatsPage(null, RESULTS);
            JTable table = table(page.getContentPane());
            assertEquals(2, table.getRowCount());
            assertEquals("#2  Question number 2?", table.getValueAt(0, 0));
            assertEquals(25, table.getValueAt(0, 3));
            assertTrue(ComponentFinder.find(page, QuestionStatsPage.QuestionCard.class).get(0).spoken()
                    .contains("three (3\u00d7)"));
            assertEquals(90, table.getValueAt(1, 3));
            page.dispose();
        });
    }

    private static JTable table(Container parent) {
        for (Component child : parent.getComponents()) {
            JTable found = child instanceof JTable t ? t : child instanceof Container c ? table(c) : null;
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
