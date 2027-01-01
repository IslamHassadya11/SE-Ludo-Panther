package model;

import java.util.*;
import java.util.random.RandomGenerator;

/**
 * A round of practice: questions one after another with no board and no dice. The player picks a topic (or all
 * topics) and a level; a round is {@link #STEPS} answered questions. Skip puts another question in place of the one
 * on screen and does not use up a step. No question comes twice before every question of the choice was asked.
 */
public final class Practice {

    /** How many questions are answered in one round. */
    public static final int STEPS = 10;

    /** How a step of the round ended. */
    public enum Mark {
        /** The question was answered right. */
        RIGHT,
        /** The question was answered wrong. */
        WRONG
    }

    private final List<Question> bank;
    private final RandomGenerator rng;
    private Question.Topic topic;
    private Game.Level level = Game.Level.EASY;
    /** The questions of the choice that were not asked yet, in the order they will be asked. */
    private final Deque<Question> waiting = new ArrayDeque<>();
    private final List<Mark> marks = new ArrayList<>();
    private Question question;
    private Integer chosen;
    /** The questions of a round of chosen questions, such as the ones answered wrong; {@code null} in a normal round. */
    private List<Question> only;

    /**
     * Starts with all topics at the Easy level.
     *
     * @param questions the questions to practice with
     * @param rng       decides the order of the questions
     */
    public Practice(Collection<Question> questions, RandomGenerator rng) {
        this.bank = List.copyOf(questions);
        this.rng = Objects.requireNonNull(rng);
        restart();
    }

    /**
     * Picks what to practice and starts a new round.
     *
     * @param topic the topic, or {@code null} for all topics
     * @param level the level of the questions
     */
    public void choose(Question.Topic topic, Game.Level level) {
        this.topic = topic;
        this.level = Objects.requireNonNull(level);
        this.only = null;
        restart();
    }

    /**
     * Starts a round of these questions only, whatever their topic and level: the ones to practice again.
     *
     * @param questions the questions of the round; at least one
     * @throws IllegalArgumentException if there is no question
     */
    public void chooseOnly(List<Question> questions) {
        if (questions.isEmpty()) {
            throw new IllegalArgumentException("No questions to practice");
        }
        this.only = List.copyOf(questions);
        restart();
    }

    /**
     * @return {@code true} while the round asks chosen questions only
     */
    public boolean isOnlyChosen() {
        return only != null;
    }

    /**
     * Starts a new round with the same topic and level.
     */
    public void restart() {
        marks.clear();
        waiting.clear();
        draw();
    }

    /**
     * Puts the next question of the choice on screen; when every one was asked, they are mixed again.
     */
    private void draw() {
        chosen = null;
        if (waiting.isEmpty()) {
            List<Question> fitting = new ArrayList<>(only != null ? only : bank.stream()
                    .filter(q -> q.level() == level && (topic == null || q.topic() == topic)).toList());
            for (int i = fitting.size() - 1; i > 0; i--) {
                Collections.swap(fitting, i, rng.nextInt(i + 1));
            }
            // The question that was just on screen does not come back right away if there is another one.
            if (fitting.size() > 1 && fitting.get(0).equals(question)) {
                Collections.swap(fitting, 0, fitting.size() - 1);
            }
            waiting.addAll(fitting);
        }
        question = waiting.poll();
    }

    /**
     * @return the chosen topic, or empty for all topics
     */
    public Optional<Question.Topic> topic() {
        return Optional.ofNullable(topic);
    }

    /**
     * @return the chosen level
     */
    public Game.Level level() {
        return level;
    }

    /**
     * @return the question on screen; empty when the round is over or no question fits the choice
     */
    public Optional<Question> question() {
        return isOver() ? Optional.empty() : Optional.ofNullable(question);
    }

    /**
     * @return {@code true} if the bank has a question of the chosen topic and level
     */
    public boolean hasQuestions() {
        return question != null;
    }

    /**
     * Answers the question on screen.
     *
     * @param choice the number of the chosen answer, from 0
     * @return {@code true} if it is the right answer
     * @throws IllegalStateException    if there is no question to answer, or it was answered already
     * @throws IllegalArgumentException if the question has no such answer
     */
    public boolean answer(int choice) {
        Question asked = question().orElseThrow(() -> new IllegalStateException("No question to answer"));
        if (chosen != null) {
            throw new IllegalStateException("This question was answered already");
        }
        if (choice < 0 || choice >= asked.answers().size()) {
            throw new IllegalArgumentException("No answer " + choice);
        }
        chosen = choice;
        boolean right = choice == asked.correctIndex();
        marks.add(right ? Mark.RIGHT : Mark.WRONG);
        return right;
    }

    /**
     * @return the answer chosen for the question on screen, or -1 while it was not answered
     */
    public int chosenAnswer() {
        return chosen == null ? -1 : chosen;
    }

    /**
     * @return {@code true} once the question on screen was answered
     */
    public boolean isAnswered() {
        return chosen != null;
    }

    /**
     * Puts another question in place of the one on screen. The step stays the same.
     *
     * @throws IllegalStateException if there is no question on screen, or it was answered already
     */
    public void skip() {
        if (question().isEmpty() || chosen != null) {
            throw new IllegalStateException("Nothing to skip");
        }
        draw();
    }

    /**
     * Goes on to the next question after an answer. After the last step of the round there is no next question:
     * the round is over.
     *
     * @throws IllegalStateException if the question on screen was not answered yet
     */
    public void next() {
        if (chosen == null) {
            throw new IllegalStateException("Answer or skip the question first");
        }
        draw();
    }

    /**
     * @return how each step of the round ended so far, in order
     */
    public List<Mark> marks() {
        return List.copyOf(marks);
    }

    /**
     * @return how many questions of the round were answered right
     */
    public int right() {
        return (int) marks.stream().filter(m -> m == Mark.RIGHT).count();
    }

    /**
     * @return how many questions of the round were answered wrong
     */
    public int wrong() {
        return marks.size() - right();
    }

    /**
     * @return {@code true} once every step of the round was answered and the player went on from the last one
     */
    public boolean isOver() {
        return marks.size() >= STEPS && chosen == null;
    }
}
