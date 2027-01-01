package controller;

import model.Game;
import model.Practice;
import model.PracticeBook;
import model.Question;
import view.Assets;
import view.PracticeBookPanel;
import view.PracticePanel;
import view.TutorialCard;

import java.util.Collection;
import java.util.List;
import java.util.SplittableRandom;
import java.util.random.RandomGenerator;

/**
 * Runs Practice: takes what the player presses on the Practice screen to the {@link Practice} round and shows the
 * round on the screen again. It also keeps My questions ({@link PracticeBook}) up to date with every answer, shows
 * its page, and runs the short tutorial of the Practice screen.
 */
public final class PracticeController implements PracticePanel.Listener, PracticeBookPanel.Listener,
        TutorialCard.Listener {

    /** The parts of the Practice screen the tutorial shows, in the order of its steps. */
    private static final List<PracticePanel.Part> TUTORIAL = List.of(PracticePanel.Part.CHOICES,
            PracticePanel.Part.QUESTION, PracticePanel.Part.SCORE);
    /** The width of the words on the tutorial card here: narrow, so the card stands beside the question. */
    private static final int TUTORIAL_TEXT_WIDTH = 250;

    private final PracticePanel panel;
    private final Runnable leave;
    private final RandomGenerator rng;
    private Practice practice;
    private Collection<Question> bank = List.of();
    /** My questions and its page, or {@code null} where Practice runs without them. */
    private PracticeBook book;
    private PracticeBookPanel bookPanel;
    private Runnable showBook = () -> { };
    private Runnable showPractice = () -> { };
    private TutorialCard tutorial;
    private int tutorialStep;

    /**
     * @param panel the Practice screen
     * @param leave opens the screen Back leads to
     */
    public PracticeController(PracticePanel panel, Runnable leave) {
        this(panel, leave, new SplittableRandom());
    }

    /**
     * @param panel the Practice screen
     * @param leave opens the screen Back leads to
     * @param rng   decides the order of the questions
     */
    PracticeController(PracticePanel panel, Runnable leave, RandomGenerator rng) {
        this.panel = panel;
        this.leave = leave;
        this.rng = rng;
        panel.setListener(this);
    }

    /**
     * Starts a new round with all topics at the Easy level.
     *
     * @param questions the questions to practice with
     */
    public void start(Collection<Question> questions) {
        bank = List.copyOf(questions);
        practice = new Practice(questions, rng);
        showRound();
    }

    /**
     * Goes on with the round of another controller on this screen. The screens are built anew when the language or
     * the look changes, and the round that was open must come back as it was, with its marks and its question.
     *
     * @param before the controller of the screen that was replaced, or {@code null}
     */
    void goOnFrom(PracticeController before) {
        if (before == null || before.practice == null) {
            return;
        }
        bank = before.bank;
        practice = before.practice;
        showRound();
        if (practice.isAnswered()) {
            panel.showAnswer(practice.chosenAnswer(), practice.marks());
        }
    }

    /**
     * Gives Practice its book of My questions and the page that shows it.
     *
     * @param myQuestions  the book
     * @param page         the page My questions
     * @param openBook     shows that page
     * @param openPractice shows the Practice screen again
     */
    public void useBook(PracticeBook myQuestions, PracticeBookPanel page, Runnable openBook, Runnable openPractice) {
        book = myQuestions;
        bookPanel = page;
        showBook = openBook;
        showPractice = openPractice;
        page.setListener(this);
    }

    /**
     * Shows the tutorial of the Practice screen: three steps over the screen, from its first.
     */
    public void showTutorial() {
        endTutorial();
        tutorial = TutorialCard.over(panel, this, TUTORIAL_TEXT_WIDTH);
        tutorialStep = 0;
        showTutorialStep();
    }

    /**
     * @return {@code true} while the tutorial of the Practice screen is showing
     */
    boolean isTutorialShowing() {
        return tutorial != null;
    }

    private void showTutorialStep() {
        int number = tutorialStep + 1;
        panel.spotlight(tutorial, number, TUTORIAL.size(), Assets.Texts.get("practice.tutorial." + number + ".title"),
                Assets.Texts.get("practice.tutorial." + number + ".text"), TUTORIAL.get(tutorialStep));
    }

    private void endTutorial() {
        if (tutorial != null) {
            tutorial.close();
            tutorial = null;
        }
    }

    @Override
    public void backChosen() {
        if (tutorial != null && tutorialStep > 0) {
            tutorialStep--;
            showTutorialStep();
        }
    }

    @Override
    public void nextChosen() {
        if (tutorial == null) {
            return;
        }
        if (tutorialStep == TUTORIAL.size() - 1) {
            endTutorial();
        } else {
            tutorialStep++;
            showTutorialStep();
        }
    }

    @Override
    public void skipChosen() {
        endTutorial();
    }

    /**
     * @return the round that is practiced now, or {@code null} before the first one
     */
    Practice practice() {
        return practice;
    }

    private void showRound() {
        panel.showRound(practice.topic(), practice.level(), practice.marks(), practice.question(), practice.isOver());
        if (practice.isOnlyChosen()) {
            panel.showAgainRound();
        }
        if (tutorial != null) {
            // The question changed under the tutorial: its light follows the new one.
            javax.swing.SwingUtilities.invokeLater(() -> {
                if (tutorial != null) {
                    showTutorialStep();
                }
            });
        }
    }

    /**
     * The player went to another screen through a tab: the steps that explain Practice close with its screen.
     */
    void screenLeft() {
        endTutorial();
    }

    @Override
    public void practiceLeft() {
        endTutorial();
        leave.run();
    }

    @Override
    public void practiceBookChosen() {
        if (book == null || bookPanel == null) {
            return;
        }
        endTutorial();
        bookPanel.show(book.topics(bank), book.wrong(bank));
        showBook.run();
    }

    @Override
    public void bookLeft() {
        showPractice.run();
    }

    @Override
    public void bookTopicChosen(Question.Topic topic) {
        if (practice == null) {
            return;
        }
        practice.choose(topic, practice.level());
        // The level of the round is the first one this topic has questions at, from the level chosen before.
        for (Game.Level level : Game.Level.values()) {
            if (!practice.hasQuestions()) {
                practice.choose(topic, level);
            }
        }
        showRound();
        showPractice.run();
    }

    @Override
    public void bookAgainChosen() {
        if (practice == null || book == null) {
            return;
        }
        List<Question> wrong = book.wrong(bank);
        if (wrong.isEmpty()) {
            return;
        }
        practice.chooseOnly(wrong);
        showRound();
        showPractice.run();
    }

    @Override
    public void practiceChosen(Question.Topic topic, Game.Level level) {
        if (practice == null) {
            return;
        }
        practice.choose(topic, level);
        showRound();
    }

    @Override
    public void practiceAnswered(int choice) {
        if (practice == null || practice.isAnswered() || practice.question().isEmpty()) {
            return;
        }
        Question asked = practice.question().orElseThrow();
        boolean right = practice.answer(choice);
        if (book != null) {
            book.record(asked, right);
        }
        panel.showAnswer(choice, practice.marks());
    }

    @Override
    public void practiceSkipped() {
        if (practice == null || practice.isAnswered() || practice.question().isEmpty()) {
            return;
        }
        practice.skip();
        showRound();
    }

    @Override
    public void practiceNext() {
        if (practice == null) {
            return;
        }
        if (practice.isOver()) {
            practice.restart();
        } else if (practice.isAnswered()) {
            practice.next();
        } else {
            return;
        }
        showRound();
    }
}
