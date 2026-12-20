package view;

import model.ActivityLog;
import model.Game;
import model.Question;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Activity Log page: the filter keys group the entries, the date key and the search find them by their
 * days and words, and every entry is shown as cards: a question whole or with what an edit changed, a login with the
 * wrong passwords before it, an import with the questions it added.
 */
class ActivityLogPageTest {

    private static final Question OLD = new Question(7, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model holds the rules.", Game.Level.MEDIUM,
            Question.Topic.MVC);
    private static final Question NEW = new Question(7, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Dispatcher <new>"), 0, "The Model holds the rules.",
            Game.Level.HARD, Question.Topic.MVC);

    @TempDir
    Path dir;

    @AfterEach
    void english() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * A log with a login, a test game, an import, and an added, an edited and a deleted question; newest first.
     */
    private List<ActivityLog.Entry> entries() {
        ActivityLog log = new ActivityLog(dir);
        log.record(ActivityLog.Kind.LOGIN);
        log.record(ActivityLog.Kind.TEST_GAME, "HARD", 3);
        log.record(ActivityLog.Kind.QUESTIONS_IMPORTED, 12, "questions.csv");
        log.recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, OLD);
        log.recordQuestion(ActivityLog.Kind.QUESTION_EDITED, OLD, NEW);
        log.recordQuestion(ActivityLog.Kind.QUESTION_DELETED, NEW, null);
        return log.entries();
    }

    /**
     * Every kind of entry belongs to one filter group, and a filter key shows only its group.
     */
    @Test
    void theFilterKeysGroupTheEntries() {
        for (ActivityLog.Kind kind : ActivityLog.Kind.values()) {
            assertNotEquals(ActivityLogPage.Filter.ALL, ActivityLogPage.groupOf(kind), kind.name());
        }
        List<ActivityLog.Entry> entries = entries();
        assertEquals(6, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "").size());
        assertEquals(3, ActivityLogPage.matching(entries, ActivityLogPage.Filter.QUESTIONS, "").size());
        assertEquals(List.of(ActivityLog.Kind.LOGIN), ActivityLogPage.matching(entries,
                ActivityLogPage.Filter.ACCOUNT, "").stream().map(ActivityLog.Entry::kind).toList());
        assertEquals(List.of(ActivityLog.Kind.QUESTIONS_IMPORTED), ActivityLogPage.matching(entries,
                ActivityLogPage.Filter.FILES, null).stream().map(ActivityLog.Entry::kind).toList());
        assertEquals(List.of(ActivityLog.Kind.TEST_GAME), ActivityLogPage.matching(entries,
                ActivityLogPage.Filter.OTHER, " ").stream().map(ActivityLog.Entry::kind).toList());
    }

    /**
     * The search finds entries by the words of their event or details, in upper or lower case, inside the chosen group.
     */
    @Test
    void theSearchFindsEntriesByTheirWords() {
        List<ActivityLog.Entry> entries = entries();
        assertEquals(List.of(ActivityLog.Kind.QUESTIONS_IMPORTED), ActivityLogPage.matching(entries,
                ActivityLogPage.Filter.ALL, "QUESTIONS.CSV").stream().map(ActivityLog.Entry::kind).toList());
        assertEquals(3, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "mvc part").size());
        assertEquals(1, ActivityLogPage.matching(entries, ActivityLogPage.Filter.QUESTIONS, "deleted").size());
        assertTrue(ActivityLogPage.matching(entries, ActivityLogPage.Filter.ACCOUNT, "mvc").isEmpty());
        assertTrue(ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "nothing like this").isEmpty());
    }

    /**
     * The table says only the number of a question; the search still finds the question by its words.
     */
    @Test
    void theTableNamesAQuestionByItsNumber() {
        List<ActivityLog.Entry> entries = entries();
        assertEquals("Question 7", ActivityLogPage.details(entries.get(1)));
        assertEquals("Question 7 edited", ActivityLogPage.heading(entries.get(1)));
        assertEquals("Question 7 deleted", ActivityLogPage.heading(entries.get(0)));
        assertEquals("Question 7 added", ActivityLogPage.heading(entries.get(2)));
        assertEquals(ActivityLogPage.event(entries.get(5)), ActivityLogPage.heading(entries.get(5)));
    }

    /**
     * The date key shows only the entries of its days, and the search finds an entry by its date, written in several
     * ways.
     */
    @Test
    void entriesAreFoundByTheirDate() {
        List<ActivityLog.Entry> entries = entries();
        java.time.LocalDate today = entries.get(0).time().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        ActivityLogPage.DateRange onlyToday = ActivityLogPage.DateRange.today(today);
        assertEquals(6, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "", onlyToday).size());
        assertEquals(6, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "",
                ActivityLogPage.DateRange.lastWeek(today)).size());
        assertEquals(6, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "",
                ActivityLogPage.DateRange.thisMonth(today)).size());
        assertTrue(ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "",
                ActivityLogPage.DateRange.today(today.minusDays(1))).isEmpty(), "nothing happened yesterday");
        assertEquals(3, ActivityLogPage.matching(entries, ActivityLogPage.Filter.QUESTIONS, "",
                new ActivityLogPage.DateRange(today.minusDays(3), null)).size(), "an open end");
        assertTrue(ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "",
                new ActivityLogPage.DateRange(null, today.minusDays(1))).isEmpty());

        for (String pattern : new String[]{"dd/MM/uuuu", "d/M/uuuu", "uuuu-MM-dd", "d MMM uuuu", "dd.MM.uuuu"}) {
            String typed = java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.ENGLISH).format(today);
            assertEquals(6, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, typed).size(), typed);
        }
        assertTrue(ActivityLogPage.matching(entries, ActivityLogPage.Filter.ALL, "31/02/1999").isEmpty());
        assertEquals(java.util.Optional.of(java.time.LocalDate.of(2026, 12, 18)), ActivityLogPage.day(" 18/12/2026 "));
        assertTrue(ActivityLogPage.day("18 December").isEmpty());
        assertTrue(ActivityLogPage.day("").isEmpty());
    }

    /**
     * @return the cards of an entry as text, each card as its title and its rows
     */
    private static List<String> cardTexts(ActivityLog.Entry entry, List<ActivityLog.Entry> all, int page, int at) {
        return ActivityLogPage.cards(entry, all, page, at, null).stream()
                .map(card -> card.title() + " " + card.lines()).toList();
    }

    /**
     * An edited question is shown as it was before and as it is after, one card under the other, with only the
     * parts that changed, marked and bold, and under them a yellow card that says who edited it and when.
     */
    @Test
    void anEditedQuestionShowsWhatChanged() {
        List<ActivityLog.Entry> entries = entries();
        List<ActivityLogPage.Card> cards = ActivityLogPage.cards(entries.get(1), entries, 0, 0, null);
        assertEquals(List.of("BEFORE", "AFTER", "EDITED BY"), cards.stream().map(ActivityLogPage.Card::title).toList());
        // Two parts changed: the fourth answer and the level.
        assertEquals(List.of("Answer D: Router", "Level: " + Assets.Texts.level(Game.Level.MEDIUM)), cards.get(0).lines());
        assertEquals(List.of("Answer D: Dispatcher <new>", "Level: " + Assets.Texts.level(Game.Level.HARD)),
                cards.get(1).lines());
        assertEquals(List.of("Answer D", "Level"), cards.get(0).marked());
        assertEquals(List.of("Answer D", "Level"), cards.get(1).marked());
        assertEquals("By: Admin", cards.get(2).lines().get(0));
        assertTrue(cards.get(2).lines().get(1).startsWith("When: "));
        assertEquals(List.of("By", "When"), cards.get(2).marked());
    }

    /**
     * An added question is shown whole on two pages: the question with each answer on its own row, the correct one
     * tagged, and the explanations. The question, the correct answer, the level, the topic, who and when are marked;
     * the wrong answers are not. A deleted question is shown the same way.
     */
    @Test
    void anAddedOrDeletedQuestionIsShownOnTwoPages() {
        List<ActivityLog.Entry> entries = entries();
        ActivityLogPage.Card added = ActivityLogPage.cards(entries.get(2), entries, 0, 0, null).get(0);
        assertEquals("ADDED", added.title());
        assertEquals(List.of("Question: Which MVC part holds the rules?", "Answer A: Model", "Answer B: View",
                "Answer C: Controller", "Answer D: Router", "Level: " + Assets.Texts.level(Game.Level.MEDIUM),
                "Topic: " + Assets.Texts.topic(Question.Topic.MVC), "By: Admin"), added.lines().subList(0, 8));
        assertEquals(List.of("Question", "Answer A", "Level", "Topic", "By", "When"), added.marked());
        assertEquals(List.of("Answer A"), added.correct());
        assertEquals(List.of("1 Question", "2 Explanations", "Next ›"), added.keyWords());

        ActivityLogPage.Card explanations = ActivityLogPage.cards(entries.get(2), entries, 1, 0, null).get(0);
        assertEquals(List.of("Why A is correct: The Model holds the rules.", "Why B is wrong: ", "Why C is wrong: ",
                "Why D is wrong: "), explanations.lines());
        assertEquals(List.of("Why A is correct"), explanations.marked());
        assertEquals(List.of("Why A is correct"), explanations.correct());
        assertEquals(List.of("‹ Back", "1 Question", "2 Explanations"), explanations.keyWords());

        ActivityLogPage.Card deleted = ActivityLogPage.cards(entries.get(0), entries, 0, 0, null).get(0);
        assertEquals("DELETED", deleted.title());
        assertEquals("Answer D: Dispatcher <new>", deleted.lines().get(4));
        assertEquals(List.of("Question", "Answer A", "Level", "Topic", "By", "When"), deleted.marked());
    }

    /**
     * A login says who, when and how many wrong passwords came right before it; a failed login says which try it was
     * and for how long the login was locked. An entry that was recorded without a name says "Admin".
     */
    @Test
    void aLoginShowsTheWrongPasswordsBeforeIt() {
        ActivityLog log = new ActivityLog(dir);
        log.record(ActivityLog.Kind.LOGIN);
        log.record(ActivityLog.Kind.LOGOUT);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 0);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 30);
        log.record(ActivityLog.Kind.LOGIN);
        List<ActivityLog.Entry> entries = log.entries();
        ActivityLogPage.Card login = ActivityLogPage.cards(entries.get(0), entries, 0, 0, null).get(0);
        assertEquals("LOGGED IN", login.title());
        assertEquals("Who: Admin", login.lines().get(0));
        assertTrue(login.lines().get(2).startsWith("Before that: 2 wrong passwords, the last at "), login.lines().toString());
        assertEquals(List.of("Who", "When", "Before that"), login.marked());
        assertEquals("Before that: No wrong password", ActivityLogPage.cards(entries.get(4), entries, 0, 0, null).get(0)
                .lines().get(2));

        ActivityLogPage.Card second = ActivityLogPage.cards(entries.get(1), entries, 0, 0, null).get(0);
        assertEquals("FAILED LOGIN", second.title());
        assertEquals(List.of("Tries: Wrong try number 2", "Result: Login locked for 30 seconds"),
                second.lines().subList(1, 3));
        assertEquals(List.of("When", "Tries", "Result"), second.marked());
        ActivityLogPage.Card first = ActivityLogPage.cards(entries.get(2), entries, 0, 0, null).get(0);
        assertEquals(List.of("Tries: Wrong try number 1", "Result: No wait"), first.lines().subList(1, 3));
        assertTrue(cardTexts(entries.get(3), entries, 0, 0).get(0).startsWith("LOGGED OUT [Who: Admin, When: "));
    }

    /**
     * An import shows its file, how many questions it added, who and when, and under it every question it added in a
     * card of its own, one at a time, with its explanations on a second page.
     */
    @Test
    void anImportShowsItsQuestionsOneAtATime() {
        ActivityLog log = new ActivityLog(dir);
        Question other = new Question(9, "Which pattern gives a class only one instance?",
                List.of("Observer", "Factory", "Strategy", "Singleton"), 3, "Singleton gives a class one instance.",
                Game.Level.EASY, Question.Topic.MVC, List.of("It tells about changes.", "It creates many.",
                "It swaps a way of working.", ""));
        log.recordImport(ActivityLog.Kind.QUESTIONS_IMPORTED, "questions.csv", List.of(OLD, other));
        List<ActivityLog.Entry> entries = log.entries();
        assertEquals("2 questions added from questions.csv", ActivityLogPage.details(entries.get(0)));
        List<ActivityLogPage.Card> cards = ActivityLogPage.cards(entries.get(0), entries, 0, 1, null);
        assertEquals(List.of("IMPORTED", "QUESTION 9"), cards.stream().map(ActivityLogPage.Card::title).toList());
        assertEquals(List.of("File: questions.csv", "Result: 2 questions added to the bank", "By: Admin"),
                cards.get(0).lines().subList(0, 3));
        assertEquals(List.of("File", "Result", "By", "When"), cards.get(0).marked());
        assertEquals(List.of("‹", "2 of 2", "›", "Explanations"), cards.get(1).keyWords());
        assertEquals("Answer D: Singleton", cards.get(1).lines().get(4));
        assertEquals(List.of("Answer D"), cards.get(1).correct());
        assertEquals("QUESTION 7", ActivityLogPage.cards(entries.get(0), entries, 0, 0, null).get(1).title());
        assertEquals("QUESTION 9", ActivityLogPage.cards(entries.get(0), entries, 0, 99, null).get(1).title(),
                "never past the last question");
        ActivityLogPage.Card why = ActivityLogPage.cards(entries.get(0), entries, 1, 1, null).get(1);
        assertEquals(List.of("Why A is wrong: It tells about changes.", "Why B is wrong: It creates many.",
                "Why C is wrong: It swaps a way of working.", "Why D is correct: Singleton gives a class one instance."),
                why.lines());
        // The search finds the import by a question it added.
        assertEquals(1, ActivityLogPage.matching(entries, ActivityLogPage.Filter.FILES, "only one instance").size());
        // An import recorded without its questions (an older log) shows its first card only.
        assertEquals(1, ActivityLogPage.cards(entries().stream().filter(e -> e.kind()
                == ActivityLog.Kind.QUESTIONS_IMPORTED).findFirst().orElseThrow(), entries, 0, 0, null).size());
    }

    /**
     * Every kind of entry has cards, in every language, and each card has a title and at least one row.
     */
    @Test
    void everyKindOfEntryHasACard() {
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Assets.Texts.setLanguage(language);
            ActivityLog log = new ActivityLog(dir.resolve(language.code()));
            for (ActivityLog.Kind kind : ActivityLog.Kind.values()) {
                log.record(kind, 3, "file.csv");
            }
            List<ActivityLog.Entry> entries = log.entries();
            for (ActivityLog.Entry entry : entries) {
                List<ActivityLogPage.Card> cards = ActivityLogPage.cards(entry, entries, 0, 0, null);
                assertFalse(cards.isEmpty(), entry.kind().name());
                for (ActivityLogPage.Card card : cards) {
                    assertFalse(card.title().isBlank(), entry.kind().name());
                    assertFalse(card.title().startsWith("activity."), language + " " + card.title());
                    assertFalse(card.lines().isEmpty(), entry.kind().name());
                    assertTrue(card.getPreferredSize().height > 40, entry.kind().name());
                }
                assertNotNull(ActivityLogPage.tagColor(entry.kind()));
            }
        }
    }

    /**
     * A text on the marker wraps at the width of its card, so a long question is never cut.
     */
    @Test
    void aLongTextWraps() {
        ActivityLogPage.Marked oneLine = new ActivityLogPage.Marked("Router", Theme.Fonts.baseFont(14.5f, true),
                java.awt.Color.BLACK, java.awt.Color.YELLOW, 300);
        ActivityLogPage.Marked many = new ActivityLogPage.Marked("word ".repeat(40), Theme.Fonts.baseFont(14.5f, true),
                java.awt.Color.BLACK, java.awt.Color.YELLOW, 300);
        assertTrue(many.getPreferredSize().height >= 3 * oneLine.getPreferredSize().height);
        assertEquals(300, many.getPreferredSize().width);
        java.awt.image.BufferedImage picture = new java.awt.image.BufferedImage(300, 200,
                java.awt.image.BufferedImage.TYPE_INT_ARGB);
        many.setSize(many.getPreferredSize());
        java.awt.Graphics2D g = picture.createGraphics();
        many.paint(g);
        g.dispose();
        assertEquals(java.awt.Color.YELLOW.getRGB(), picture.getRGB(3, 6), "the marker is behind the line");
    }

    /**
     * The log shows the username of a login in the table and on the cards, also for what was done after that login,
     * and the search finds the name. A failed login shows no name.
     */
    @Test
    void theLogShowsWhoDidIt() {
        ActivityLog log = new ActivityLog(dir);
        log.record(ActivityLog.Kind.LOGIN_FAILED, 30);
        log.record(ActivityLog.Kind.LOGIN, "islam");
        log.recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, NEW);
        log.record(ActivityLog.Kind.LOGOUT);
        List<ActivityLog.Entry> entries = log.entries();
        assertEquals("islam", ActivityLogPage.details(entries.get(2), entries), "the login");
        assertEquals("islam", ActivityLogPage.details(entries.get(0), entries), "the logout after it");
        assertEquals("Who: islam", ActivityLogPage.cards(entries.get(2), entries, 0, 0, null).get(0).lines().get(0));
        assertTrue(cardTexts(entries.get(1), entries, 0, 0).get(0).contains("By: islam"),
                cardTexts(entries.get(1), entries, 0, 0).toString());
        ActivityLogPage.Card failed = ActivityLogPage.cards(entries.get(3), entries, 0, 0, null).get(0);
        assertEquals("FAILED LOGIN", failed.title());
        assertEquals(List.of("When", "Tries", "Result"), failed.marked());
        assertEquals(1, ActivityLogPage.matching(entries, ActivityLogPage.Filter.ACCOUNT, "ISLAM").size());
    }

    /**
     * The log opens with no line chosen. A line opens its cards in a window over the log with the heading of the
     * entry, and closing the window leaves the log as it was.
     */
    @Test
    void aLineOpensItsCardsInAWindowOverTheLog() throws Exception {
        ActivityLog log = new ActivityLog(dir);
        log.record(ActivityLog.Kind.LOGIN, "islam");
        log.recordQuestion(ActivityLog.Kind.QUESTION_ADDED, null, NEW);
        List<ActivityLog.Entry> entries = log.entries();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            java.lang.reflect.Constructor<ActivityLogPage> maker;
            ActivityLogPage page;
            try {
                maker = ActivityLogPage.class.getDeclaredConstructor(java.awt.Window.class, List.class);
                maker.setAccessible(true);
                page = maker.newInstance(new javax.swing.JFrame(), entries);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            javax.swing.JTable table = TestComponents.find(page, javax.swing.JTable.class).get(0);
            assertEquals(2, table.getRowCount());
            assertEquals(-1, table.getSelectedRow(), "no line is chosen when the log opens");
            assertFalse(page.showsCards());
            page.openCards(entries.get(0));
            assertTrue(page.showsCards());
            assertEquals("QUESTION 7 ADDED", page.cardsHeading());
            assertEquals(1, TestComponents.find((java.awt.Container) page.getGlassPane(), ActivityLogPage.Card.class).size());
            page.closeCards();
            assertFalse(page.showsCards());
            page.openCards(entries.get(1));
            assertEquals("LOGGED IN", page.cardsHeading());
            page.dispose();
        });
    }

    /**
     * Restoring the original questions is written in the log with what happened to the admin's own questions, and
     * it is found under Files.
     */
    @Test
    void restoringTheOriginalsIsInTheLog() {
        ActivityLog log = new ActivityLog(dir);
        log.record(ActivityLog.Kind.QUESTIONS_RESTORED, 3, "KEPT");
        log.record(ActivityLog.Kind.QUESTIONS_RESTORED, 2, "DELETED");
        List<ActivityLog.Entry> entries = log.entries();
        assertEquals(2, entries.size());
        List<String> details = entries.stream().map(ActivityLogPage::details).toList();
        assertTrue(details.contains("3 own questions kept"), details.toString());
        assertTrue(details.contains("2 own questions deleted"), details.toString());
        assertEquals("Original questions restored", ActivityLogPage.event(entries.get(0)));
        assertEquals(ActivityLogPage.Filter.FILES, ActivityLogPage.groupOf(entries.get(0).kind()));
    }

    /**
     * On the dark look the cards of a line take the bright color of their kind, as the tags do: the green of a correct
     * answer for an added question, yellow for a login, red for a failed one.
     */
    @Test
    void theDarkCardsTakeTheBrightColors() {
        assertEquals(new java.awt.Color(0x22C55E), ActivityLogPage.bright(new java.awt.Color(0xCFF7DD)));
        assertEquals(new java.awt.Color(0xE0A800), ActivityLogPage.bright(new java.awt.Color(0xFDE68A)));
        assertEquals(new java.awt.Color(0xF43F5E), ActivityLogPage.bright(new java.awt.Color(0xFDA4AF)));
        assertEquals(new java.awt.Color(0x8B5CF6), ActivityLogPage.bright(new java.awt.Color(0xC4B5FD)));
    }
}
