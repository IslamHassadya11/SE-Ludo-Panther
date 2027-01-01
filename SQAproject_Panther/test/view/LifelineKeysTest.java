package view;

import model.Game;
import model.Player;
import model.Question;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.button;
import static view.ComponentFinder.find;

/**
 * Tests of the lifelines on the screen: the Extra settings row of the New Game screen switches them on, and the
 * question window shows the three round keys, takes two answers away, shows the votes and brings the next question.
 */
class LifelineKeysTest {

    private static final Question FIRST = new Question(1, "Which MVC part reacts to the player?",
            List.of("Model", "View", "Controller", "Router"), 2, "The Controller.", Game.Level.EASY, Question.Topic.MVC);
    private static final Question SECOND = new Question(2, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model.", Game.Level.EASY, Question.Topic.MVC);

    @AfterEach
    void closeWindows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (Window window : Window.getWindows()) {
                window.dispose();
            }
        });
    }

    /**
     * What the question window asks of the match, kept here: which lifelines are left, and what each one did.
     */
    private static final class Help implements Popups.Question.Lifelines {
        final Set<Game.Lifeline> left = EnumSet.allOf(Game.Lifeline.class);
        final List<Game.Lifeline> used = new ArrayList<>();
        Set<Integer> hidden = Set.of();
        List<Integer> votes = List.of();
        Question question = FIRST;

        @Override
        public Set<Game.Lifeline> left() {
            return left;
        }

        @Override
        public void use(Game.Lifeline lifeline) {
            used.add(lifeline);
            left.remove(lifeline);
            switch (lifeline) {
                case FIFTY_FIFTY -> hidden = Set.of(0, 3);
                case ASK_THE_PANTHER -> votes = List.of(0, 30, 70, 0);
                case SKIP -> {
                    question = SECOND;
                    hidden = Set.of();
                    votes = List.of();
                }
            }
        }

        @Override
        public Set<Integer> hiddenAnswers() {
            return hidden;
        }

        @Override
        public List<Integer> votes() {
            return votes;
        }

        @Override
        public Question question() {
            return question;
        }
    }

    /**
     * @return the question window that is open now, waiting for it to come up
     */
    private static JDialog openWindow(Component last) throws Exception {
        for (int tries = 0; tries < 200; tries++) {
            JDialog[] found = new JDialog[1];
            SwingUtilities.invokeAndWait(() -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog dialog && dialog.isShowing() && dialog != last) {
                        found[0] = dialog;
                    }
                }
            });
            if (found[0] != null) {
                return found[0];
            }
            Thread.sleep(25);
        }
        throw new AssertionError("no question window");
    }

    private static <T> T onScreen(java.util.concurrent.Callable<T> read) throws Exception {
        Object[] out = new Object[1];
        Exception[] problem = new Exception[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                out[0] = read.call();
            } catch (Exception e) {
                problem[0] = e;
            }
        });
        if (problem[0] != null) {
            throw problem[0];
        }
        @SuppressWarnings("unchecked")
        T value = (T) out[0];
        return value;
    }

    private static Popups.Question.LifelineKey key(JDialog dialog, Game.Lifeline lifeline) {
        return find(dialog, Popups.Question.LifelineKey.class).stream().filter(k -> k.lifeline() == lifeline).findFirst()
                .orElseThrow();
    }

    /**
     * The window of a match with lifelines has the three round keys; 50:50 takes two answers away, Ask the panther
     * writes the votes on the answers that are left, a used key is off, and Skip shows the next question in a new
     * window with the keys that are left.
     */
    @Test
    void theQuestionWindowUsesTheLifelines() throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Help help = new Help();
        List<Integer> chosen = new ArrayList<>();
        boolean[] closed = {false};
        Player player = AllScreensTest.testGame(Game.Level.MEDIUM).currentPlayer();
        JPanel parent = new JPanel();
        SwingUtilities.invokeLater(() -> Popups.Question.show(parent, player, FIRST, -1, new Popups.Question.Listener() {
            @Override
            public Game.Answer answerChosen(int index) {
                chosen.add(index);
                return new Game.Answer(player, SECOND, index, index == 0);
            }

            @Override
            public void questionClosed() {
                closed[0] = true;
            }
        }, help));
        JDialog first = openWindow(null);
        List<Popups.Question.LifelineKey> keys = onScreen(() -> find(first, Popups.Question.LifelineKey.class));
        assertAll(
                () -> assertEquals(3, keys.size()),
                () -> assertTrue(keys.stream().allMatch(AbstractButton::isEnabled)),
                () -> assertEquals(4, find(first, Popups.Question.AnswerButton.class).stream()
                        .filter(Component::isVisible).count()));

        onScreen(() -> {
            key(first, Game.Lifeline.FIFTY_FIFTY).doClick();
            return null;
        });
        List<Popups.Question.AnswerButton> answers = onScreen(() -> find(first, Popups.Question.AnswerButton.class));
        assertAll(
                () -> assertEquals(List.of(false, true, true, false), answers.stream().map(Component::isVisible).toList()),
                () -> assertFalse(key(first, Game.Lifeline.FIFTY_FIFTY).isEnabled(), "a used key is off"));

        onScreen(() -> {
            key(first, Game.Lifeline.ASK_THE_PANTHER).doClick();
            return null;
        });
        assertAll(
                () -> assertEquals(Assets.Texts.get("question.votes", 30), answers.get(1).votesText()),
                () -> assertEquals(Assets.Texts.get("question.votes", 70), answers.get(2).votesText()),
                () -> assertEquals("", answers.get(0).votesText(), "an answer that went away shows no votes"));

        // Skip: the first window closes and the second question comes with only Skip used up as well.
        SwingUtilities.invokeLater(() -> key(first, Game.Lifeline.SKIP).doClick());
        JDialog second = openWindow(first);
        List<Popups.Question.LifelineKey> after = onScreen(() -> find(second, Popups.Question.LifelineKey.class));
        assertAll(
                () -> assertEquals(List.of(Game.Lifeline.FIFTY_FIFTY, Game.Lifeline.ASK_THE_PANTHER, Game.Lifeline.SKIP),
                        help.used),
                () -> assertTrue(after.stream().noneMatch(AbstractButton::isEnabled), "all three are used now"),
                () -> assertTrue(AllScreensTest.shows(second, SECOND.text())),
                () -> assertEquals(4, find(second, Popups.Question.AnswerButton.class).stream()
                        .filter(Component::isVisible).count(), "the new question has all its answers"),
                () -> assertFalse(closed[0], "the question is not over after Skip"));

        // The answer and Continue end the question as always.
        onScreen(() -> {
            find(second, Popups.Question.AnswerButton.class).get(0).doClick();
            return null;
        });
        SwingUtilities.invokeLater(() -> button(second, Assets.Texts.get("common.continue").toUpperCase(Locale.ROOT))
                .doClick());
        for (int tries = 0; tries < 200 && !closed[0]; tries++) {
            Thread.sleep(25);
        }
        assertAll(
                () -> assertEquals(List.of(0), chosen),
                () -> assertTrue(closed[0]));
    }

    /**
     * The streak tag shows from two right answers in a row, with the number, and hides below that.
     */
    @Test
    void theStreakTagShowsFromTwoInARow() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Popups.Question.StreakTag tag = new Popups.Question.StreakTag();
        boolean hiddenAtFirst = !tag.isVisible();
        tag.display(1);
        boolean hiddenAtOne = !tag.isVisible();
        tag.display(3);
        String three = tag.text();
        boolean shownAtThree = tag.isVisible();
        tag.display(0);
        assertAll(
                () -> assertTrue(hiddenAtFirst),
                () -> assertTrue(hiddenAtOne),
                () -> assertTrue(shownAtThree),
                () -> assertEquals(Assets.Texts.get("question.streak", 3), three),
                () -> assertTrue(three.contains("3")),
                () -> assertFalse(tag.isVisible()),
                () -> assertEquals("", tag.text()));
    }

    /**
     * A question of a match without lifelines has no lifeline keys.
     */
    @Test
    void aPlainQuestionHasNoLifelineKeys() throws Exception {
        Player player = AllScreensTest.testGame(Game.Level.MEDIUM).currentPlayer();
        JPanel parent = new JPanel();
        SwingUtilities.invokeLater(() -> Popups.Question.show(parent, player, FIRST, -1, new Popups.Question.Listener() {
            @Override
            public Game.Answer answerChosen(int index) {
                return new Game.Answer(player, FIRST, index, index == 2);
            }

            @Override
            public void questionClosed() {
            }
        }));
        JDialog window = openWindow(null);
        assertTrue(onScreen(() -> find(window, Popups.Question.LifelineKey.class)).isEmpty());
    }

    /**
     * The Extra settings row of the New Game screen: Lifelines is Off until it is switched on, the choice is passed on
     * just before the match starts, and closing the additional content switches it off again.
     */
    @Test
    void newGamePassesTheLifelinesChoiceOn() {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        SetupPanel setup = new SetupPanel();
        List<String> told = new ArrayList<>();
        setup.setListener(new SetupPanel.Listener() {
            @Override
            public void startChosen(Game.Level level, List<Player.Setup> setups) {
                told.add("start");
            }

            @Override
            public void lifelinesChosen(boolean on) {
                told.add("lifelines " + on);
            }

            @Override
            public void setupClosed() {
            }

            @Override
            public List<Player.SetupProblem> setupProblems(List<Player.Setup> setups) {
                return Player.setupProblems(setups);
            }

            @Override
            public boolean isValidName(String name) {
                return Player.isValidName(name);
            }
        });
        List<JTextField> names = find(setup, JTextField.class);
        names.get(0).setText("Dana");
        names.get(1).setText("Omar");
        AbstractButton start = button(setup, Assets.Texts.get("setup.start"));
        Keys.Toggle additional = find(setup, Keys.Toggle.class).get(0);
        String name = Assets.Texts.get("setup.lifelines");
        AbstractButton on = find(setup, Keys.Chip.class).stream()
                .filter(k -> (name + ": " + Assets.Texts.get("settings.on")).equals(k.getAccessibleContext().getAccessibleName()))
                .findFirst().orElseThrow();
        start.doClick();
        additional.doClick();
        assertTrue(AllScreensTest.shows(setup, Assets.Texts.get("setup.extraSettings")));
        on.doClick();
        start.doClick();
        additional.doClick();
        start.doClick();
        assertEquals(List.of("lifelines false", "start", "lifelines true", "start", "lifelines false", "start"), told);
    }
}
