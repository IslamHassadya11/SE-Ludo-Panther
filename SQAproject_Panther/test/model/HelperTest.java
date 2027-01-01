package model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The helper panther answers from its file: a question is matched with the ready answers by its words, a live answer
 * starts with what is happening in the match, and a question nothing fits gets the last answer.
 */
class HelperTest {

    private static Helper helper() {
        return Helper.parse(List.of(
                "# a note",
                "[greeting]",
                "answer: Hi!",
                "[fallback]",
                "answer: Write to the team.",
                "[moves.cannot]",
                "keys: why can't i move, cannot move, stuck",
                "ready: Why can't I move?",
                "live: yes",
                "answer: A panther in the castle needs a 6.",
                "[block]",
                "keys: block, double block",
                "answer: Two panthers on one square form a Double Block."));
    }

    /**
     * The file gives the greeting, the ready questions and the answers, without the notes.
     */
    @Test
    void theFileIsRead() {
        Helper helper = helper();
        assertAll(
                () -> assertEquals("Hi!", helper.greeting()),
                () -> assertEquals(List.of("Why can't I move?"), helper.readyQuestions()),
                () -> assertEquals(2, helper.entries().size()));
    }

    /**
     * A typed question finds its answer by the words it holds, whatever its capitals and its punctuation.
     */
    @Test
    void aTypedQuestionFindsItsAnswer() {
        Helper helper = helper();
        assertAll(
                () -> assertEquals("Two panthers on one square form a Double Block.",
                        helper.reply("What is a DOUBLE block??", null).text()),
                () -> assertTrue(helper.reply("i am stuck", null).known()),
                () -> assertEquals("A panther in the castle needs a 6.", helper.reply("Why can't I move?", null).text()));
    }

    /**
     * A live answer starts with what is happening in the match; outside a match it is the plain answer.
     */
    @Test
    void aLiveAnswerStartsWithTheMatch() {
        Helper helper = helper();
        assertEquals("You rolled 3. A panther in the castle needs a 6.",
                helper.reply("why cant i move", "You rolled 3.").text());
    }

    /**
     * A question no answer fits gets the last answer, and says that it was not known.
     */
    @Test
    void anUnknownQuestionGetsTheLastAnswer() {
        Helper.Reply reply = helper().reply("what is the weather in Haifa", null);
        assertAll(
                () -> assertEquals("Write to the team.", reply.text()),
                () -> assertFalse(reply.known()));
    }

    /**
     * Hebrew and Arabic questions are compared without their marks.
     */
    @Test
    void marksOfHebrewAndArabicAreLeftOut() {
        assertAll(
                () -> assertEquals("\u05e9\u05dc\u05d5\u05dd", Helper.plain("\u05e9\u05b8\u05c1\u05dc\u05d5\u05b9\u05dd")),
                () -> assertEquals("\u0646\u0645\u0631", Helper.plain("\u0646\u064e\u0645\u0650\u0631!")));
    }
}
