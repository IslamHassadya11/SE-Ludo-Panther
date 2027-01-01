package model;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the practice round: the topic and the level choose the questions, a round is ten answers, Skip changes the
 * question without using a step, and nothing can be answered twice.
 */
class PracticeTest {

    private static Question question(int id, Game.Level level, Question.Topic topic) {
        return new Question(id, "Question " + id + "?", List.of("first", "second", "third", "fourth"), 1, "The second.",
                level, topic);
    }

    private static List<Question> bank() {
        List<Question> all = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            all.add(question(i, Game.Level.EASY, Question.Topic.MVC));
        }
        for (int i = 7; i <= 9; i++) {
            all.add(question(i, Game.Level.EASY, Question.Topic.AGILE));
        }
        all.add(question(10, Game.Level.HARD, Question.Topic.AGILE));
        return all;
    }

    /**
     * The round asks only questions of the chosen topic and level, each once before one comes again, and a choice
     * without any question says so.
     */
    @Test
    void theChoiceDecidesTheQuestions() {
        Practice practice = new Practice(bank(), new SplittableRandom(5));
        Set<Integer> easy = new HashSet<>();
        for (int i = 0; i < 9; i++) {
            easy.add(practice.question().orElseThrow().id());
            practice.skip();
        }
        practice.choose(Question.Topic.AGILE, Game.Level.EASY);
        Set<Integer> agile = new HashSet<>();
        for (int i = 0; i < 3; i++) {
            agile.add(practice.question().orElseThrow().id());
            practice.skip();
        }
        practice.choose(Question.Topic.AGILE, Game.Level.HARD);
        int onlyOne = practice.question().orElseThrow().id();
        practice.skip();
        int stillTheOne = practice.question().orElseThrow().id();
        practice.choose(Question.Topic.REVIEWS, Game.Level.MEDIUM);
        assertAll(
                () -> assertEquals(Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9), easy, "all topics, Easy: nine questions, each once"),
                () -> assertEquals(Set.of(7, 8, 9), agile),
                () -> assertEquals(10, onlyOne),
                () -> assertEquals(10, stillTheOne, "the only question of a choice comes again"),
                () -> assertFalse(practice.hasQuestions()),
                () -> assertTrue(practice.question().isEmpty()),
                () -> assertEquals(Optional.of(Question.Topic.REVIEWS), practice.topic()),
                () -> assertEquals(Game.Level.MEDIUM, practice.level()));
    }

    /**
     * Ten answers make a round: right and wrong are counted, the round is over after the tenth, and a new round starts
     * from nothing.
     */
    @Test
    void tenAnswersMakeARound() {
        Practice practice = new Practice(bank(), new SplittableRandom(1));
        List<Boolean> verdicts = new ArrayList<>();
        for (int step = 0; step < Practice.STEPS; step++) {
            assertFalse(practice.isOver());
            verdicts.add(practice.answer(step % 3 == 0 ? 0 : 1));
            assertTrue(practice.isAnswered());
            practice.next();
        }
        List<Practice.Mark> marks = practice.marks();
        boolean over = practice.isOver();
        int right = practice.right();
        int wrong = practice.wrong();
        boolean noQuestion = practice.question().isEmpty();
        practice.restart();
        assertAll(
                () -> assertEquals(Practice.STEPS, marks.size()),
                () -> assertEquals(6, right),
                () -> assertEquals(4, wrong),
                () -> assertEquals(Practice.Mark.WRONG, marks.get(0)),
                () -> assertEquals(Practice.Mark.RIGHT, marks.get(1)),
                () -> assertEquals(verdicts.stream().map(v -> v ? Practice.Mark.RIGHT : Practice.Mark.WRONG).toList(), marks),
                () -> assertTrue(over),
                () -> assertTrue(noQuestion, "a round that is over has no question"),
                () -> assertTrue(practice.marks().isEmpty()),
                () -> assertFalse(practice.isOver()),
                () -> assertTrue(practice.question().isPresent()));
    }

    /**
     * Skip does not use a step, an answered question cannot be answered or skipped again, and Next needs an answer.
     */
    @Test
    void skipAndTheOrderOfThePresses() {
        Practice practice = new Practice(bank(), new SplittableRandom(2));
        int first = practice.question().orElseThrow().id();
        practice.skip();
        int second = practice.question().orElseThrow().id();
        assertAll(
                () -> assertNotEquals(first, second),
                () -> assertTrue(practice.marks().isEmpty(), "a skipped question is not a step"),
                () -> assertThrows(IllegalStateException.class, practice::next),
                () -> assertThrows(IllegalArgumentException.class, () -> practice.answer(4)));
        practice.answer(1);
        assertAll(
                () -> assertThrows(IllegalStateException.class, () -> practice.answer(1)),
                () -> assertThrows(IllegalStateException.class, practice::skip),
                () -> assertEquals(1, practice.right()));
    }
}
