package model;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The questions of Practice: 200 questions of their own, 25 for each topic, kept apart from the questions of the
 * game.
 */
class PracticeQuestionsTest {

    /**
     * There are 200 practice questions, 25 for each of the eight topics, and in each topic 9 are Easy, 8 Medium and
     * 8 Hard.
     */
    @Test
    void twentyFiveQuestionsForEachTopicInThreeLevels() {
        List<Question> all = PracticeQuestions.all();
        Map<Question.Topic, int[]> counts = new EnumMap<>(Question.Topic.class);
        for (Question each : all) {
            counts.computeIfAbsent(each.topic(), topic -> new int[Game.Level.values().length])[each.level()
                    .ordinal()]++;
        }
        assertEquals(200, all.size());
        assertEquals(Question.Topic.values().length, counts.size(), "every topic has practice questions");
        for (Map.Entry<Question.Topic, int[]> topic : counts.entrySet()) {
            int[] byLevel = topic.getValue();
            assertAll(topic.getKey().name(),
                    () -> assertEquals(9, byLevel[Game.Level.EASY.ordinal()]),
                    () -> assertEquals(8, byLevel[Game.Level.MEDIUM.ordinal()]),
                    () -> assertEquals(8, byLevel[Game.Level.HARD.ordinal()]));
        }
    }

    /**
     * Every practice question is complete: four different answers, one of them right, an explanation, and all its
     * texts in Hebrew, Arabic, Russian and Spanish too.
     */
    @Test
    void everyQuestionIsCompleteInFiveLanguages() {
        for (Question each : PracticeQuestions.all()) {
            assertAll("question " + each.id(),
                    () -> assertFalse(each.text().isBlank()),
                    () -> assertEquals(4, each.answers().size()),
                    () -> assertEquals(4, new HashSet<>(each.answers()).size(), "four different answers"),
                    () -> assertTrue(each.correctIndex() >= 0 && each.correctIndex() < 4),
                    () -> assertFalse(each.explanation().isBlank()),
                    () -> assertEquals(Set.copyOf(Question.LANGUAGES), each.translations().keySet()));
        }
    }

    /**
     * The practice questions have numbers of their own, from {@link PracticeQuestions#FIRST_ID} on, so none of them
     * is taken for a question of the game, and no question of the game is among them.
     */
    @Test
    void practiceQuestionsAreNotTheQuestionsOfTheGame() {
        List<Question> all = PracticeQuestions.all();
        Set<Integer> ids = new HashSet<>();
        for (Question each : all) {
            ids.add(each.id());
        }
        Set<String> ofTheGame = new HashSet<>();
        for (Question each : QuestionBank.instance().questions()) {
            ofTheGame.add(each.text());
        }
        assertAll(
                () -> assertEquals(all.size(), ids.size(), "every practice question has its own number"),
                () -> assertTrue(ids.stream().allMatch(id -> id >= PracticeQuestions.FIRST_ID)),
                () -> assertTrue(all.stream().noneMatch(each -> ofTheGame.contains(each.text()))));
    }
}
