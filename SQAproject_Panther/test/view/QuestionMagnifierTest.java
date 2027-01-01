package view;

import model.Game;
import model.Question;
import model.QuestionStats;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.find;

/**
 * Tests of the Question Magnifier of the statistics page: the search and the topic choose the questions of the table,
 * the hardest first, and the card of a question tells its answers with how often each was picked and the most common
 * mistake.
 */
class QuestionMagnifierTest {

    private static final List<String> ANSWERS = List.of("Model", "View", "Controller", "Router");

    private static QuestionStats.Result result(int id, String text, Question.Topic topic, int... picks) {
        Question question = new Question(id, text, ANSWERS, 0, "Because of the rules.", Game.Level.MEDIUM, topic);
        return new QuestionStats.Result(question, List.of(picks[0], picks[1], picks[2], picks[3]));
    }

    private static final QuestionStats.Result EASY_ONE = result(1, "Which MVC part holds the rules?",
            Question.Topic.MVC, 9, 1, 0, 0);
    private static final QuestionStats.Result HARD_ONE = result(2, "Which MVC part draws the screen?",
            Question.Topic.MVC, 1, 2, 5, 0);
    private static final QuestionStats.Result OTHER_TOPIC = result(3, "What does a sprint review show?",
            Question.Topic.AGILE, 4, 0, 0, 0);
    private static final List<QuestionStats.Result> ASKED = List.of(EASY_ONE, HARD_ONE, OTHER_TOPIC);

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * Without a search or a topic every question is listed, the one that was answered right least often first.
     */
    @Test
    void theHardestQuestionComesFirst() {
        assertEquals(List.of(HARD_ONE, EASY_ONE, OTHER_TOPIC), QuestionStatsPage.matching(ASKED, "", null));
        assertEquals(List.of(HARD_ONE, EASY_ONE, OTHER_TOPIC), QuestionStatsPage.matching(ASKED, null, null));
    }

    /**
     * The search finds a question by words of its text or by its number, in upper or lower case, and the topic keeps
     * only the questions of that topic.
     */
    @Test
    void theSearchAndTheTopicChooseTheQuestions() {
        assertAll(
                () -> assertEquals(List.of(HARD_ONE), QuestionStatsPage.matching(ASKED, "DRAWS", null)),
                () -> assertEquals(List.of(OTHER_TOPIC), QuestionStatsPage.matching(ASKED, "#3", null)),
                () -> assertEquals(List.of(HARD_ONE, EASY_ONE), QuestionStatsPage.matching(ASKED, " mvc ", null)),
                () -> assertEquals(List.of(OTHER_TOPIC), QuestionStatsPage.matching(ASKED, "", Question.Topic.AGILE)),
                () -> assertTrue(QuestionStatsPage.matching(ASKED, "mvc", Question.Topic.AGILE).isEmpty()),
                () -> assertTrue(QuestionStatsPage.matching(ASKED, "nothing like this", null).isEmpty()));
    }

    /**
     * The card of a question tells every answer with how often it was picked and the most common mistake; a question
     * nobody got wrong says so, and without a question the card says that none matches.
     */
    @Test
    void theCardTellsTheAnswersAndTheMostCommonMistake() {
        QuestionStatsPage.QuestionCard card = new QuestionStatsPage.QuestionCard();
        card.show(HARD_ONE);
        String spoken = card.spoken();
        assertTrue(spoken.startsWith("Which MVC part draws the screen?"), spoken);
        assertTrue(spoken.contains("A: Model, 1×") && spoken.contains("C: Controller, 5×"), spoken);
        assertTrue(QuestionStatsPage.QuestionCard.mistakeLine(HARD_ONE).contains("Controller"), spoken);
        assertEquals(Assets.Texts.get("stats.noMistake"), QuestionStatsPage.QuestionCard.mistakeLine(OTHER_TOPIC));
        card.show(null);
        assertEquals(Assets.Texts.get("stats.none"), card.spoken());
    }

    /**
     * The page opens with the hardest question on the card, and is built in every language. Skipped where no window
     * can be made.
     */
    @Test
    void thePageOpensWithTheHardestQuestionOnTheCard() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            QuestionStatsPage page = new QuestionStatsPage(null, ASKED);
            try {
                QuestionStatsPage.QuestionCard card = find(page, QuestionStatsPage.QuestionCard.class).get(0);
                assertTrue(card.spoken().contains("Controller"), language.name());
            } finally {
                page.dispose();
            }
        }
    }
}
