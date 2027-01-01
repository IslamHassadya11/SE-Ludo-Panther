package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the questions the activity log keeps: an edit is recorded with the question as it was and as it became, an
 * added or deleted question whole, and all of it is still there when the log is read again.
 */
class ActivityLogQuestionTest {

    private static final Question OLD = new Question(7, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model holds the rules.", Game.Level.MEDIUM,
            Question.Topic.MVC);
    private static final Question NEW = new Question(7, "Which part of MVC holds the rules of the game?",
            List.of("Model", "View", "Controller", "Router"), 0, "x".repeat(Question.EXPLANATION_MAX),
            Game.Level.HARD, Question.Topic.MVC);

    @TempDir
    Path dir;

    private ActivityLog log() {
        return new ActivityLog(dir, Clock.fixed(Instant.parse("2026-12-14T09:30:00Z"), ZoneOffset.UTC));
    }

    /**
     * An edit keeps the question before and after, whole, also after the log is read again from its file.
     */
    @Test
    void anEditKeepsBeforeAndAfter() {
        assertTrue(log().recordQuestion(ActivityLog.Kind.QUESTION_EDITED, OLD, NEW));
        ActivityLog.Entry entry = log().entries().get(0);
        assertEquals(ActivityLog.Kind.QUESTION_EDITED, entry.kind());
        assertEquals("7", entry.value(0));
        assertEquals(NEW.text(), entry.value(1));
        assertEquals(ActivityLog.QuestionSnapshot.of(OLD), entry.before().orElseThrow());
        assertEquals(ActivityLog.QuestionSnapshot.of(NEW), entry.after().orElseThrow());
        assertEquals(Question.EXPLANATION_MAX, entry.after().orElseThrow().explanation().length(),
                "a long explanation is kept whole");
        assertEquals("HARD", entry.after().orElseThrow().level());
    }

    /**
     * An added question is kept as it is after, a deleted one as it was before.
     */
    @Test
    void addedAndDeletedQuestionsAreKeptWhole() {
        log().recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, NEW);
        log().recordQuestion(ActivityLog.Kind.QUESTION_DELETED, OLD, null);
        List<ActivityLog.Entry> entries = log().entries();
        ActivityLog.Entry deleted = entries.get(0);
        ActivityLog.Entry added = entries.get(1);
        assertEquals(ActivityLog.QuestionSnapshot.of(OLD), deleted.before().orElseThrow());
        assertTrue(deleted.after().isEmpty());
        assertTrue(added.before().isEmpty());
        assertEquals(ActivityLog.QuestionSnapshot.of(NEW), added.after().orElseThrow());
    }

    /**
     * Without a question before and without one after there is nothing to record.
     */
    @Test
    void nothingIsRecordedWithoutAQuestion() {
        assertFalse(log().recordQuestion(ActivityLog.Kind.QUESTION_EDITED, null, null), "nothing to record");
    }

    /**
     * Entries of other kinds, and question entries recorded without the question, have no question to show.
     */
    @Test
    void otherEntriesHaveNoQuestion() {
        log().record(ActivityLog.Kind.LOGIN);
        log().record(ActivityLog.Kind.QUESTION_EDITED, 3, "An entry of an older log");
        log().record(ActivityLog.Kind.QUESTIONS_IMPORTED, 12, "questions.csv");
        for (ActivityLog.Entry entry : log().entries()) {
            assertTrue(entry.before().isEmpty(), entry.kind().name());
            assertTrue(entry.after().isEmpty(), entry.kind().name());
        }
    }

    /**
     * A question is kept with why each wrong answer is wrong; the correct answer has no such reason.
     */
    @Test
    void theReasonsAreKept() {
        Question withReasons = new Question(9, "Which pattern gives a class only one instance?",
                List.of("Observer", "Factory", "Strategy", "Singleton"), 3, "Singleton gives a class one instance.",
                Game.Level.EASY, Question.Topic.MVC, List.of("It tells about changes.", "It creates many.",
                "It swaps a way of working.", ""));
        log().recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, withReasons);
        ActivityLog.QuestionSnapshot kept = log().entries().get(0).after().orElseThrow();
        assertAll(
                () -> assertEquals("It tells about changes.", kept.whyWrong(0)),
                () -> assertEquals("It swaps a way of working.", kept.whyWrong(2)),
                () -> assertEquals("", kept.whyWrong(3)),
                () -> assertEquals("", kept.whyWrong(7), "no such answer"),
                () -> assertEquals(ActivityLog.QuestionSnapshot.of(withReasons), kept));
    }

    /**
     * An entry of a log from before the reasons were kept is still read: the question without reasons.
     */
    @Test
    void anEntryWithoutReasonsIsStillRead() {
        ActivityLog.QuestionSnapshot old = ActivityLog.QuestionSnapshot.of(OLD);
        List<String> values = new java.util.ArrayList<>(List.of("7", OLD.text(), "B"));
        values.add(old.text());
        values.addAll(old.answers());
        values.add("0");
        values.add(old.explanation());
        values.add(old.level());
        values.add(old.topic());
        ActivityLog.Entry entry = new ActivityLog.Entry(Instant.parse("2026-12-10T08:00:00Z"),
                ActivityLog.Kind.QUESTION_DELETED, values);
        ActivityLog.QuestionSnapshot read = entry.before().orElseThrow();
        assertEquals(old.text(), read.text());
        assertEquals(old.answers(), read.answers());
        assertTrue(read.whyWrong().isEmpty());
        assertEquals("", read.whyWrong(1));
        assertTrue(entry.after().isEmpty());
    }

    /**
     * An import is recorded with the questions it added, each with its number, also after the log is read again.
     */
    @Test
    void anImportKeepsItsQuestions() {
        Question second = new Question(8, "Which part of MVC shows the board to the players?",
                List.of("Model", "View", "Controller", "Router"), 1, "The View shows.", Game.Level.EASY,
                Question.Topic.MVC);
        assertTrue(log().recordImport(ActivityLog.Kind.QUESTIONS_IMPORTED, "questions.csv", List.of(OLD, second)));
        ActivityLog.Entry entry = log().entries().get(0);
        assertAll(
                () -> assertEquals("2", entry.value(0)),
                () -> assertEquals("questions.csv", entry.value(1)),
                () -> assertEquals(List.of(7, 8), entry.imported().stream().map(ActivityLog.Numbered::number).toList()),
                () -> assertEquals(ActivityLog.QuestionSnapshot.of(second), entry.imported().get(1).question()),
                () -> assertTrue(entry.before().isEmpty() && entry.after().isEmpty()));
    }

    /**
     * Only the first questions of a very large import are kept whole, and the entry still says how many there were.
     */
    @Test
    void aVeryLargeImportKeepsOnlyItsFirstQuestions() {
        List<Question> many = new java.util.ArrayList<>();
        for (int i = 0; i < ActivityLog.MAX_IMPORTED_KEPT + 20; i++) {
            many.add(new Question(100 + i, "Imported question number " + i + " of a large file?",
                    List.of("Model", "View", "Controller", "Router"), 0, "The Model holds the rules.",
                    Game.Level.EASY, Question.Topic.MVC));
        }
        log().recordImport(ActivityLog.Kind.BANK_REPLACED, "large.xlsx", many);
        ActivityLog.Entry large = log().entries().get(0);
        assertEquals(String.valueOf(many.size()), large.value(0));
        assertEquals(ActivityLog.MAX_IMPORTED_KEPT, large.imported().size());
        assertEquals(100, large.imported().get(0).number());
    }

    /**
     * An import that was recorded without its questions, and an entry of another kind, have no imported questions.
     */
    @Test
    void anEntryWithoutAnImportHasNoImportedQuestions() {
        log().record(ActivityLog.Kind.QUESTIONS_IMPORTED, 12, "older.csv");
        assertTrue(log().entries().get(0).imported().isEmpty());
        log().recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, OLD);
        assertTrue(log().entries().get(0).imported().isEmpty());
    }

    /**
     * The wrong logins right before an entry are the failed logins since the last thing that was not a failed or
     * blocked login.
     */
    @Test
    void theWrongLoginsBeforeAnEntry() {
        ActivityLog log = log();
        log.record(ActivityLog.Kind.LOGIN_FAILED, 0);
        log.record(ActivityLog.Kind.LOGIN);
        log.record(ActivityLog.Kind.LOGOUT);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 0);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 30);
        log.record(ActivityLog.Kind.LOGIN_BLOCKED, 12);
        log.record(ActivityLog.Kind.LOGIN);
        List<ActivityLog.Entry> entries = log.entries();
        assertAll(
                () -> assertEquals(2, ActivityLog.failedBefore(entries, entries.get(0)).size(),
                        "the blocked try is not a wrong one"),
                () -> assertEquals("30", ActivityLog.failedBefore(entries, entries.get(0)).get(0).value(0),
                        "newest first"),
                () -> assertEquals(1, ActivityLog.failedBefore(entries, entries.get(2)).size()),
                () -> assertTrue(ActivityLog.failedBefore(entries, entries.get(4)).isEmpty(),
                        "a logout has none before it"),
                () -> assertEquals(1, ActivityLog.failedBefore(entries, entries.get(5)).size()),
                () -> assertTrue(ActivityLog.failedBefore(entries, entries.get(6)).isEmpty()),
                () -> assertTrue(ActivityLog.failedBefore(List.of(), entries.get(0)).isEmpty()));
    }

    /**
     * Who made an entry is the user of the login it belongs to: the username of that login, of a new account, or the
     * new name after the username was changed. A failed login has no user, and an entry from before a login that was
     * recorded without a name has none either.
     */
    @Test
    void anEntryBelongsToTheUserOfItsLogin() {
        ActivityLog log = log();
        log.record(ActivityLog.Kind.LOGIN);
        log.record(ActivityLog.Kind.LOGOUT);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 0);
        log.record(ActivityLog.Kind.LOGIN, "islam");
        log.recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, NEW);
        log.record(ActivityLog.Kind.USERNAME_CHANGED, "fahid");
        log.record(ActivityLog.Kind.PASSWORD_CHANGED);
        log.record(ActivityLog.Kind.LOGOUT);
        List<ActivityLog.Entry> entries = log.entries();
        assertAll(
                () -> assertEquals("fahid", ActivityLog.actor(entries, entries.get(0)).orElse(""),
                        "the logout after the change"),
                () -> assertEquals("fahid", ActivityLog.actor(entries, entries.get(1)).orElse("")),
                () -> assertEquals("islam", ActivityLog.actor(entries, entries.get(2)).orElse(""),
                        "the change was made by the old name"),
                () -> assertEquals("islam", ActivityLog.actor(entries, entries.get(3)).orElse(""), "the question"),
                () -> assertEquals("islam", ActivityLog.actor(entries, entries.get(4)).orElse(""), "the login itself"),
                () -> assertTrue(ActivityLog.actor(entries, entries.get(5)).isEmpty(), "a failed login has no user"),
                () -> assertEquals("", entries.get(5).value(1), "no name is kept for a failed login"),
                () -> assertTrue(ActivityLog.actor(entries, entries.get(6)).isEmpty(), "recorded without a name"),
                () -> assertTrue(ActivityLog.actor(entries, entries.get(7)).isEmpty(), "recorded without a name"),
                () -> assertTrue(ActivityLog.actor(List.of(), entries.get(1)).isEmpty(), "not in the list"));
    }
}
