package view;

import model.*;

import javax.swing.*;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.awt.*;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.geom.*;
import java.util.*;
import java.util.List; // java.util.List, not java.awt.List

/**
 * Every pop-up window of the program, each in its own nested class:
 * <ul>
 *     <li>{@link Question} and {@link Surprise}: the windows that open when a panther stops on a special square;</li>
 *     <li>{@link Remote}: lets an online match drive these two windows, so every computer in the room shows the
 *         same;</li>
 *     <li>{@link Rules}: the game rules;</li>
 *     <li>{@link QuestionEditor}: adding or editing a question in question management;</li>
 *     <li>{@link Message}: short messages, errors and yes/no questions.</li>
 * </ul>
 * The windows only display and report the choice; the model decides what an answer or event does. When the computer
 * plays for a player whose time ran out (TD-15), the question and surprise windows show the computer's choice and
 * continue by itself after a short pause.
 */
public final class Popups {

    /** Pause between the actions the computer plays for a player whose time ran out (TD-15). */
    public static final int AUTO_PLAY_DELAY_MILLIS = 1300;

    private static final int DIALOG_WIDTH = 620;
    private static final int BOX_WIDTH = 470;
    private static final int ANSWER_WIDTH = 250;
    /** The four answer keys are at least this high, so they look the same with short and long answers. */
    private static final int MIN_ANSWER_HEIGHT = 82;
    /** Color of a right answer in the explanation. */
    private static final Color RIGHT_GREEN = new Color(0x16A34A);
    /** Color of a wrong answer in the explanation: a pink red. */
    private static final Color WRONG_PINK = new Color(0xFF4F8B);

    /**
     * Only static helpers; no objects of this class are created.
     */
    private Popups() {
    }

    private static final Color NEON_CYAN = Theme.Brand.CYAN;
    private static final Color NEON_GREEN = new Color(0x39F08F);
    private static final Color NEON_RED = Theme.Brand.RED;

    /**
     * A modal pop-up over the game screen: only its own card, without the system title bar and its close button; every
     * pop-up closes with its own buttons.
     */
    static JDialog dialog(Component parent, String title) {
        Window owner = Widgets.ScreenFit.windowOf(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setUndecorated(true);
        dialog.setResizable(false);
        return dialog;
    }

    /**
     * Shows the window centered over the game and returns once it is closed. It always stays on the usable part of the
     * screen: on a small screen its content scrolls instead of disappearing under the taskbar.
     */
    static void open(JDialog dialog, JPanel content, Component parent) {
        dialog.setContentPane(Widgets.ScreenFit.wrapInScroll(content, Theme.surface()));
        Assets.Texts.applyOrientation(dialog);
        Widgets.ScreenFit.packAndPlace(dialog, parent);
        // Lines that wrap at the width they are given know their height only once they have it: measured again.
        dialog.validate();
        Widgets.ScreenFit.packAndPlace(dialog, parent);
        dialog.setVisible(true);
    }

    /**
     * Shows a window of which only its card is seen: the window itself is clear, so nothing of it stands behind the
     * round corners and the shadow of the card. Where the computer cannot make a window clear, the window has the
     * tone of the dimmed screen behind it.
     */
    static void openClear(JDialog dialog, JPanel content, Component parent) {
        GraphicsDevice device = dialog.getGraphicsConfiguration() == null
                ? GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                : dialog.getGraphicsConfiguration().getDevice();
        boolean clear = device.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        Color behind = clear ? new Color(0, 0, 0, 0) : Theme.background();
        JScrollPane scroll = Widgets.ScreenFit.wrapInScroll(content, behind);
        if (clear) {
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            dialog.getRootPane().setOpaque(false);
            dialog.setBackground(behind);
        }
        dialog.setContentPane(scroll);
        Assets.Texts.applyOrientation(dialog);
        Widgets.ScreenFit.packAndPlace(dialog, parent);
        dialog.validate();
        Widgets.ScreenFit.packAndPlace(dialog, parent);
        dialog.setVisible(true);
    }

    /**
     * Layout settings for one column of rows.
     */
    private static GridBagConstraints constraints() {
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(3, 0, 3, 0);
        return c;
    }

    /**
     * Runs an action once after a pause (used when the computer plays). While the game is read aloud the pause lasts
     * until the window was read, so the computer does not close it too early.
     */
    private static void runLater(int millis, Runnable action) {
        Timer timer = new Timer(millis, e -> {
            if (Speech.isBusy()) {
                ((Timer) e.getSource()).restart();
            } else {
                action.run();
            }
        });
        timer.setRepeats(false);
        timer.start();
    }

    /**
     * A label in the given font and color.
     */
    private static JLabel createLabel(String text, Font font, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        label.setForeground(color);
        return label;
    }

    /**
     * Lets an online match drive a question or surprise window. In a match at one computer a press on a button of the
     * window acts at once. In an online match every computer in the room shows the same window, so:
     * <ul>
     *     <li>a press is only sent to the room ({@code onAnswer}, {@code onClose}), and only from the computer of the
     *         player who must answer;</li>
     *     <li>the window changes when the room says so: {@link #answered} marks the answers, {@link #close} closes
     *         it. This way all computers show the same thing at the same step;</li>
     *     <li>on the other computers the window cannot be pressed, does not block the rest of the screen, and
     *         a line of text says who everyone is waiting for ({@link #setStatus}).</li>
     * </ul>
     */
    public static final class Remote {

        private final boolean mayPress;
        private final java.util.function.IntConsumer onAnswer;
        private final Runnable onClose;
        private java.util.function.Consumer<Game.Answer> showAnswer = answer -> { };
        private java.util.function.Consumer<String> showStatus = text -> { };
        private Runnable closeWindow = () -> { };
        /** Shows what the lifelines did to the question on screen; set by a question window with lifelines. */
        private Runnable showHelp = () -> { };
        private String status = "";
        private boolean open;
        private boolean answered;

        /**
         * @param mayPress {@code true} on the computer of the player who must answer or press OK
         * @param onAnswer called with the number of the answer that was pressed
         * @param onClose  called when Continue or OK was pressed
         */
        public Remote(boolean mayPress, java.util.function.IntConsumer onAnswer, Runnable onClose) {
            this.mayPress = mayPress;
            this.onAnswer = onAnswer;
            this.onClose = onClose;
        }

        /**
         * The room says the question was answered: the window marks the answers and explains them (FR-44).
         *
         * @param answer the answer, as the game judged it
         */
        public void answered(Game.Answer answer) {
            if (open && !answered) {
                answered = true;
                showAnswer.accept(answer);
            }
        }

        /**
         * The room says the player who answers used 50:50 or Ask the panther: the window takes the answers away or
         * shows the votes, and the key of that lifeline goes out.
         */
        public void helpChanged() {
            if (open && !answered) {
                showHelp.run();
            }
        }

        /**
         * The room says Continue or OK was pressed: the window closes.
         */
        public void close() {
            if (open) {
                open = false;
                closeWindow.run();
            }
        }

        /**
         * Shows who everyone is waiting for, under the question or the surprise.
         *
         * @param text the line of text, or an empty text for none
         */
        public void setStatus(String text) {
            String wanted = text == null ? "" : text;
            if (!wanted.equals(status)) {
                status = wanted;
                showStatus.accept(wanted);
            }
        }

        /**
         * @return {@code true} while the window is on screen
         */
        public boolean isOpen() {
            return open;
        }

        /**
         * @return {@code true} once the window shows the answer
         */
        public boolean isAnswered() {
            return answered;
        }

        /**
         * Connects a window that was just built. A window nobody at this computer may press does not block the
         * screen behind it, so its player can still open the rules or leave the match.
         */
        private void attach(JDialog dialog, java.util.function.Consumer<Game.Answer> showAnswer,
                            java.util.function.Consumer<String> showStatus, Runnable closed) {
            this.showAnswer = showAnswer;
            this.showStatus = showStatus;
            this.closeWindow = dialog::dispose;
            this.open = true;
            if (!mayPress) {
                dialog.setModalityType(Dialog.ModalityType.MODELESS);
            }
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            dialog.addWindowListener(new java.awt.event.WindowAdapter() {
                @Override
                public void windowClosed(java.awt.event.WindowEvent e) {
                    open = false;
                    closed.run();
                }
            });
            showStatus.accept(status);
        }
    }

    /**
     * @return the line of an online window that says who everyone is waiting for; it takes no room while empty
     */
    private static Widgets.Paragraph statusLine(int width) {
        Widgets.Paragraph line = new Widgets.Paragraph(" ", Theme.Fonts.SMALL, Theme.warning(), width);
        line.setVisible(false);
        return line;
    }

    /**
     * Shows a text in a status line and makes the window fit it.
     */
    private static void showStatus(JDialog dialog, Widgets.Paragraph line, String text) {
        line.setText(text.isEmpty() ? " " : text);
        if (line.isVisible() != !text.isEmpty()) {
            line.setVisible(!text.isEmpty());
            if (dialog.isDisplayable()) {
                dialog.pack();
                Widgets.ScreenFit.keepOnScreen(dialog);
            }
        }
    }

    /**
     * The question window (FR-42–44): the question with its level and four answers, visible to everyone at the
     * computer; only the current player answers and there is no time limit. After the answer the correct answer is
     * marked as correct and a wrong choice as wrong, a short note under the wrong choice says why it is wrong, and the
     * box under the answers shows the correct answer and why it is right. The window then waits for Continue.
     */
    public static final class Question {

        // The colors of the question window in the appearance in use: light on the light look; on the dark look a
        // dark window and dark raised keys, with the same shapes, sides and frames.

        /**
         * @return the letters of the question, the answers and the reasons
         */
        static Color letters() {
            return Keys.dark() ? Theme.text() : Theme.Comic.inkColor();
        }

        /**
         * @return the face of the speech box, the answer keys and the box of the explanation
         */
        static Color face() {
            return Keys.dark() ? new Color(0x1E1B3A) : Color.WHITE;
        }

        /**
         * Receives what happens in the question window.
         */
        public interface Listener {

            /**
             * The player picked an answer.
             *
             * @param index index of the chosen answer
             * @return the game's verdict on the answer
             */
            Game.Answer answerChosen(int index);

            /**
             * The player pressed Continue and the window has closed.
             */
            void questionClosed();

            /**
             * @return how many questions in a row the player who just answered has got right, this one included; from
             *         two on the window shows it
             */
            default int streak() {
                return 0;
            }
        }

        /**
         * The lifelines of the player who answers, in a match played with them: which ones are left, and what the
         * question looks like after one was used. See {@link Game.Lifeline}.
         */
        public interface Lifelines {

            /**
             * @return the lifelines this player can still use
             */
            Set<Game.Lifeline> left();

            /**
             * The player pressed the key of a lifeline.
             *
             * @param lifeline the lifeline to use on the question on screen
             */
            void use(Game.Lifeline lifeline);

            /**
             * @return the answers 50:50 took away (their indexes)
             */
            Set<Integer> hiddenAnswers();

            /**
             * @return the share of the votes of the panthers for every answer, in percent
             */
            List<Integer> votes();

            /**
             * @return the question on screen now: another one after Skip
             */
            model.Question question();
        }

        /**
         * Only static methods and helper parts; no objects of this class are created.
         */
        private Question() {
        }

        /**
         * Shows a question of a match played with lifelines: the three round keys stand on the line under the
         * question, and each works once for a player.
         *
         * @param parent     a component of the game screen
         * @param player     the player who answers
         * @param asked      the question
         * @param autoChoice the answer the computer picks for an absent player, or -1 for a human answer
         * @param listener   gets the chosen answer and is told when the window has closed
         * @param lifelines  the lifelines of this player, or {@code null} for a question without them
         */
        public static void show(Component parent, Player player, model.Question asked, int autoChoice,
                                Listener listener, Lifelines lifelines) {
            show(parent, player, asked, autoChoice, listener, null, lifelines);
        }

        /**
         * Shows a question and waits until the player has answered and pressed Continue.
         *
         * @param parent     a component of the game screen
         * @param player     the player who answers
         * @param question   the question
         * @param autoChoice the answer the computer picks for an absent player, or -1 for a human answer
         * @param listener   gets the chosen answer and is told when the window has closed
         */
        public static void show(Component parent, Player player, model.Question asked, int autoChoice,
                                Listener listener) {
            show(parent, player, asked, autoChoice, listener, null, null);
        }

        /**
         * Shows a question of an online match. The window is driven by the room: see {@link Remote}.
         *
         * @param parent   a component of the game screen
         * @param player   the player who answers
         * @param asked    the question
         * @param listener is told when the window has closed
         * @param remote   passes the presses to the room and changes the window when the room says so
         */
        public static void show(Component parent, Player player, model.Question asked, Listener listener,
                                Remote remote) {
            show(parent, player, asked, -1, listener, Objects.requireNonNull(remote), null);
        }

        /**
         * Shows a question of an online match that is played with lifelines. Every computer shows the three round
         * keys; only the player who answers can press them. A press goes to the room, and the window follows when
         * the room says the lifeline was used.
         *
         * @param parent    a component of the game screen
         * @param player    the player who answers
         * @param asked     the question
         * @param listener  is told when the window has closed
         * @param remote    passes the presses to the room and changes the window when the room says so
         * @param lifelines the lifelines of the player who answers, or {@code null} for a question without them
         */
        public static void show(Component parent, Player player, model.Question asked, Listener listener,
                                Remote remote, Lifelines lifelines) {
            show(parent, player, asked, -1, listener, Objects.requireNonNull(remote), lifelines);
        }

        /** The answer keys and Continue of the question window that is open in a match at one computer. */
        private static List<AnswerButton> openAnswers;
        private static AbstractButton openContinue;

        /**
         * Presses an answer of the question window that is open, as the player would; used for a phone that is the
         * controller of that player.
         *
         * @param index the number of the answer, from 0
         * @return {@code true} if a question window was open and that answer could be pressed
         */
        public static boolean pressAnswer(int index) {
            List<AnswerButton> answers = openAnswers;
            if (answers == null || index < 0 || index >= answers.size() || !answers.get(index).isVisible()
                    || !answers.get(index).isEnabled() || openContinue != null && openContinue.isVisible()) {
                return false;
            }
            answers.get(index).doClick();
            return true;
        }

        /**
         * Presses Continue of the question window that is open and shows its answer.
         *
         * @return {@code true} if Continue was there to press
         */
        public static boolean pressContinue() {
            AbstractButton key = openContinue;
            if (key == null || !key.isVisible()) {
                return false;
            }
            key.doClick();
            return true;
        }

        /**
         * Builds and shows the question window, for a match at one computer ({@code remote} is {@code null}) or for
         * an online match.
         */
        private static void show(Component parent, Player player, model.Question asked, int autoChoice,
                                 Listener listener, Remote remote, Lifelines help) {
            // The question, its answers and explanations in the language of the screen.
            model.Question question = Assets.Texts.question(asked);
            JDialog dialog = dialog(parent, Assets.Texts.get("question.title"));
            JPanel content = new NeonBox(new BorderLayout(16, 0));
            content.add(quizMaster(parent), BorderLayout.LINE_START);

            JPanel box = new SpeechBox();
            box.setOpaque(false);
            box.setLayout(new GridBagLayout());
            GridBagConstraints c = constraints();
            c.weightx = 0;
            box.add(questionHead(question), c);
            c.gridy++;
            c.insets = new Insets(6, 0, 4, 0);
            box.add(new Widgets.Paragraph(question.text(), Theme.Fonts.baseFont(19, true), letters(), BOX_WIDTH)
                    .setFlexible(false), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 10, 0);
            // Who answers and what it is worth; in a match with lifelines the three round keys stand on this line.
            JPanel lifelineKeys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
            lifelineKeys.setOpaque(false);
            int keysWidth = help == null ? 0 : Game.Lifeline.values().length * (LifelineKey.SIZE + 8) + 8;
            JPanel whoLine = new JPanel(new BorderLayout());
            whoLine.setOpaque(false);
            whoLine.add(new Widgets.Paragraph(Assets.Texts.get("question.who", player.name(), question.steps()),
                    Theme.Fonts.baseFont(14, true), Theme.textMuted(), BOX_WIDTH - keysWidth).setFlexible(false),
                    BorderLayout.CENTER);
            whoLine.add(lifelineKeys, BorderLayout.LINE_END);
            box.add(whoLine, c);

            // The four answers: raised white keys in a 2 × 2 grid. Why the chosen answer is wrong and why the correct one
            // is right are shown together in the box under the answers (FR-44).
            List<AnswerButton> buttons = new ArrayList<>();
            Explanation explanation = new Explanation();
            Keys.Push next = new Keys.Push(Assets.Texts.get("common.continue").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                    Theme.Brand.PINK, new Color(0x6D28D9), 21f);
            next.setVisible(false);
            java.util.function.Consumer<Game.Answer> reveal = answer -> {
                for (int j = 0; j < buttons.size(); j++) {
                    buttons.get(j).showResult(resultOf(j, answer));
                }
                String pop = Assets.Texts.get((answer.wasCorrect() ? "pop.right" : "pop.wrong")
                        + (1 + new Random().nextInt(3)));
                explanation.showStreak(answer.wasCorrect() ? listener.streak() : 0);
                explanation.show(pop, answer);
                next.putClientProperty(FocusReader.READ_BY_WINDOW, true);
                Speech.announce(() -> whyWrongText(answer) + "\n" + feedback(answer)
                        + (remote == null || remote.mayPress ? "\n" + Assets.Texts.get("read.continue") : ""));
                // In an online match only the player who answers gets Continue.
                next.setVisible(remote == null || remote.mayPress);
                dialog.getRootPane().setDefaultButton(next);
                // The explanation makes the window taller: it grows, then is moved (or made scrollable) so its
                // bottom with Continue never goes under the taskbar.
                dialog.pack();
                dialog.validate();
                dialog.pack();
                Widgets.ScreenFit.keepOnScreen(dialog);
                next.requestFocusInWindow();
            };
            java.util.function.IntConsumer answered = choice -> {
                if (help != null && help.hiddenAnswers().contains(choice)) {
                    return;
                }
                if (remote != null) {
                    if (remote.mayPress && !remote.answered) {
                        remote.onAnswer.accept(choice);
                    }
                    return;
                }
                if (next.isVisible()) {
                    return;
                }
                reveal.accept(listener.answerChosen(choice));
                if (autoChoice >= 0) {
                    runLater(2 * Popups.AUTO_PLAY_DELAY_MILLIS, next::doClick);
                }
            };
            c.gridy++;
            c.insets = new Insets(2, 0, 2, 0);
            box.add(answersGrid(question, buttons, answered), c);
            // The lifelines: 50:50 takes two answers away, the panthers put their votes on the answers that are left,
            // and Skip closes this question so the next one comes in its place.
            boolean[] skipped = {false};
            if (help != null) {
                Runnable showHelp = () -> {
                    for (int j = 0; j < buttons.size(); j++) {
                        buttons.get(j).setVisible(!help.hiddenAnswers().contains(j));
                        if (!help.votes().isEmpty() && buttons.get(j).isVisible()) {
                            buttons.get(j).showVotes(help.votes().get(j));
                        }
                    }
                    dialog.pack();
                    Widgets.ScreenFit.keepOnScreen(dialog);
                };
                java.util.Map<Game.Lifeline, LifelineKey> keys = new java.util.EnumMap<>(Game.Lifeline.class);
                if (remote != null) {
                    // An online match: the room says when a lifeline was used; the keys and the answers follow.
                    remote.showHelp = () -> {
                        keys.forEach((lifeline, key) -> key.setEnabled(remote.mayPress && !remote.answered
                                && help.left().contains(lifeline)));
                        showHelp.run();
                    };
                }
                for (Game.Lifeline lifeline : Game.Lifeline.values()) {
                    LifelineKey key = new LifelineKey(lifeline);
                    keys.put(lifeline, key);
                    key.setEnabled(help.left().contains(lifeline) && (remote == null || remote.mayPress));
                    key.addActionListener(e -> {
                        if (next.isVisible() || !help.left().contains(lifeline)) {
                            return;
                        }
                        if (remote != null) {
                            // The press goes to the room; nothing changes here before the room hands it back.
                            if (remote.mayPress && !remote.answered) {
                                help.use(lifeline);
                            }
                            return;
                        }
                        help.use(lifeline);
                        key.setEnabled(false);
                        Speech.announce(() -> Assets.Texts.get("question.lifeline." + lifeline.name()));
                        if (lifeline == Game.Lifeline.SKIP) {
                            skipped[0] = true;
                            dialog.dispose();
                        } else {
                            showHelp.run();
                        }
                    });
                    lifelineKeys.add(key);
                }
                // A question that already has a 50:50 or votes on it shows them from the start.
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (!help.hiddenAnswers().isEmpty() || !help.votes().isEmpty()) {
                        showHelp.run();
                    }
                });
            }
            if (autoChoice >= 0) {
                c.gridy++;
                box.add(new Widgets.Paragraph(player.isComputer() ? Assets.Texts.get("question.opponent", player.name())
                        : Assets.Texts.get("question.computer"), Theme.Fonts.SMALL, Theme.warning(), BOX_WIDTH), c);
                runLater(Popups.AUTO_PLAY_DELAY_MILLIS, () -> buttons.get(autoChoice).doClick());
            }
            Widgets.Paragraph status = statusLine(BOX_WIDTH);
            c.gridy++;
            box.add(status, c);
            c.gridy++;
            c.insets = new Insets(12, 0, 0, 0);
            box.add(explanation, c);
            c.gridy++;
            c.insets = new Insets(10, 0, 0, 0);
            c.fill = GridBagConstraints.NONE;
            c.anchor = GridBagConstraints.LINE_END;
            // Continue where reading ends.
            JPanel last = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
            last.setOpaque(false);
            last.add(next);
            box.add(last, c);
            content.add(box, BorderLayout.CENTER);
            JPanel shown = content;
            boolean mayAnswer = autoChoice < 0 && (remote == null || remote.mayPress);
            Runnable readQuestion = () -> Speech.announce(() -> spoken(player, asked, mayAnswer));
            readQuestion.run();
            bindAnswerKeys(content, buttons, mayAnswer);
            // No time limit and no way around the question: the window closes only through Continue (FR-42, FR-44).
            dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            if (remote != null) {
                next.addActionListener(e -> remote.onClose.run());
                remote.attach(dialog, reveal, text -> showStatus(dialog, status, text), listener::questionClosed);
                open(dialog, shown, parent);
                return;
            }
            next.addActionListener(e -> dialog.dispose());
            // A phone that is the controller of the player presses the keys of this window from afar.
            openAnswers = buttons;
            openContinue = next;
            try {
                open(dialog, shown, parent);
            } finally {
                openAnswers = null;
                openContinue = null;
            }
            if (skipped[0]) {
                // Skip: the next question of the same level, in a window of its own in the same place.
                show(parent, player, help.question(), autoChoice, listener, null, help);
                return;
            }
            listener.questionClosed();
        }

        /**
         * The box of the question window as a part of a screen, for Practice: the quiz master, the question in its
         * speech box, the four answers and, once an answer was given, the explanation. There is no player on it and no
         * Continue key; the screen has its own keys under the box.
         */
        static final class Card extends JPanel {

            private final List<AnswerButton> buttons = new ArrayList<>();
            private final Explanation explanation = new Explanation();
            private boolean revealed;
            /** The window with the question and its answers, beside the quiz master. */
            private final JPanel questionBox = new SpeechBox();

            /**
             * @param parent   the screen the box stands on; its size decides the size of the quiz master
             * @param asked    the question
             * @param line     the line under the question
             * @param answered told the number of the answer that was pressed, once
             */
            Card(Component parent, model.Question asked, String line, java.util.function.IntConsumer answered) {
                super(new BorderLayout());
                setOpaque(false);
                model.Question question = Assets.Texts.question(asked);
                JPanel content = new NeonBox(new BorderLayout(16, 0));
                content.add(quizMaster(parent), BorderLayout.LINE_START);
                JPanel box = questionBox;
                box.setOpaque(false);
                box.setLayout(new GridBagLayout());
                GridBagConstraints c = constraints();
                c.weightx = 0;
                box.add(questionHead(question), c);
                c.gridy++;
                c.insets = new Insets(6, 0, 4, 0);
                box.add(new Widgets.Paragraph(question.text(), Theme.Fonts.baseFont(19, true), letters(), BOX_WIDTH)
                        .setFlexible(false), c);
                c.gridy++;
                c.insets = new Insets(0, 0, 10, 0);
                box.add(new Widgets.Paragraph(line, Theme.Fonts.baseFont(14, true), Theme.textMuted(), BOX_WIDTH)
                        .setFlexible(false), c);
                c.gridy++;
                c.insets = new Insets(2, 0, 2, 0);
                box.add(answersGrid(question, buttons, choice -> {
                    if (!revealed) {
                        answered.accept(choice);
                    }
                }), c);
                c.gridy++;
                c.insets = new Insets(12, 0, 0, 0);
                box.add(explanation, c);
                content.add(box, BorderLayout.CENTER);
                bindAnswerKeys(content, buttons, true);
                add(content, BorderLayout.CENTER);
                Speech.announce(() -> {
                    StringBuilder text = new StringBuilder(line).append('\n').append(question.text());
                    for (int i = 0; i < question.answers().size(); i++) {
                        text.append('\n').append(letter(i)).append(": ").append(question.answers().get(i));
                    }
                    return text.append('\n').append(Assets.Texts.get("read.answerKeys")).toString();
                });
            }

            /**
             * @return the window with the question and its answers, without the quiz master beside it
             */
            JComponent questionBox() {
                return questionBox;
            }

            /**
             * Shows which answer is right, which one was chosen, and the explanation.
             *
             * @param asked      the question of this box
             * @param chosen     the number of the chosen answer
             * @param resultLine the line under the comic shout
             */
            void reveal(model.Question asked, int chosen, String resultLine) {
                Game.Answer answer = new Game.Answer(null, asked, chosen, chosen == asked.correctIndex());
                revealed = true;
                for (int j = 0; j < buttons.size(); j++) {
                    buttons.get(j).showResult(resultOf(j, answer));
                }
                String pop = Assets.Texts.get((answer.wasCorrect() ? "pop.right" : "pop.wrong")
                        + (1 + new Random().nextInt(3)));
                explanation.show(pop, answer, resultLine);
                Speech.announce(() -> resultLine + "\n" + whyWrongText(answer) + "\n"
                        + Assets.Texts.question(asked).explanation());
                revalidate();
                repaint();
            }

            /**
             * @return the four answer keys, in the order of the answers
             */
            List<AnswerButton> buttons() {
                return List.copyOf(buttons);
            }

            /**
             * @return {@code true} once the answer was shown
             */
            boolean isRevealed() {
                return revealed;
            }
        }

        /**
         * The tag of a streak in the question window: ON FIRE! with the number of right answers in a row, white comic
         * letters with an ink line on an orange tag that leans a little, and a small flame. It shows from two right
         * answers in a row.
         */
        static final class StreakTag extends JLabel {

            /** From this many right answers in a row the tag shows. */
            static final int FROM = 2;
            private static final Color TAG = new Color(0xFF9F1C);
            private String text = "";

            StreakTag() {
                setVisible(false);
            }

            /**
             * @param count how many questions in a row were answered right; under {@link #FROM} the tag hides
             */
            void display(int count) {
                text = count >= FROM ? Assets.Texts.get("question.streak", count) : "";
                setVisible(count >= FROM);
                getAccessibleContext().setAccessibleName(text);
                revalidate();
                repaint();
            }

            /**
             * @return the words on the tag, or an empty text while it is hidden
             */
            String text() {
                return text;
            }

            @Override
            public Dimension getPreferredSize() {
                FontMetrics fm = getFontMetrics(Theme.Fonts.comicFont(18f, text));
                return new Dimension(fm.stringWidth(text) + 54, 44);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                Color ink = Theme.Brand.INK;
                g2.setFont(Theme.Fonts.comicFont(18f, text));
                FontMetrics fm = g2.getFontMetrics();
                double w = fm.stringWidth(text) + 20;
                double h = 28;
                double x = 4;
                double y = (getHeight() - h) / 2.0 + 3;
                // The small flame at the end of the tag: yellow at the tip, orange, then red.
                double fx = x + w + 12;
                double fy = y + 2;
                Path2D flame = new Path2D.Double();
                flame.moveTo(fx, fy - 11);
                flame.curveTo(fx + 11, fy - 2, fx + 9, fy + 9, fx, fy + 9);
                flame.curveTo(fx - 9, fy + 9, fx - 11, fy - 2, fx, fy - 11);
                g2.setPaint(new GradientPaint((float) fx, (float) (fy - 11), new Color(0xFFE066), (float) fx,
                        (float) (fy + 9), new Color(0xF0453B)));
                g2.fill(flame);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(flame);
                g2.rotate(Math.toRadians(-3), x + w / 2, y + h / 2);
                RoundRectangle2D tag = new RoundRectangle2D.Double(x, y, w, h, 14, 14);
                g2.setColor(TAG);
                g2.fill(tag);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(tag);
                // White letters with an ink line around them.
                // Laid out as a line of text, so the letters of Hebrew and Arabic stand in their order and join.
                Shape outline = new java.awt.font.TextLayout(text, g2.getFont(), g2.getFontRenderContext())
                        .getOutline(java.awt.geom.AffineTransform.getTranslateInstance(x + 10,
                                y + (h + fm.getAscent() - fm.getDescent()) / 2));
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(outline);
                g2.setColor(Color.WHITE);
                g2.fill(outline);
                g2.dispose();
            }
        }

        /**
         * The round key of a lifeline in the question window, with its short name in white: 50:50 in pink, Ask in
         * green, Skip in blue. Once used it is gray and cannot be pressed.
         */
        static final class LifelineKey extends JButton {

            /** The width and height of the round face. */
            static final int SIZE = 46;
            private static final Color FIFTY_FACE = new Color(0xE11D8F);
            private static final Color ASK_FACE = new Color(0x2BC862);
            private static final Color SKIP_FACE = new Color(0x3D7FE0);
            private final Game.Lifeline lifeline;

            /**
             * @param lifeline the lifeline this key uses
             */
            LifelineKey(Game.Lifeline lifeline) {
                this.lifeline = lifeline;
                String name = Assets.Texts.get("question.lifeline." + lifeline.name());
                setToolTipText(name);
                getAccessibleContext().setAccessibleName(name);
                setPreferredSize(new Dimension(SIZE, SIZE + 4));
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
            }

            /**
             * @return the lifeline of this key
             */
            Game.Lifeline lifeline() {
                return lifeline;
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean on = isEnabled();
                boolean down = on && getModel().isArmed();
                double d = SIZE - 4;
                double x = (getWidth() - d) / 2.0;
                double y = down ? 4 : 1;
                Color ink = Theme.Brand.INK;
                Color face = !on ? (Keys.dark() ? new Color(0x4A4566) : new Color(0xD9D5E6)) : switch (lifeline) {
                    case FIFTY_FIFTY -> FIFTY_FACE;
                    case ASK_THE_PANTHER -> ASK_FACE;
                    case SKIP -> SKIP_FACE;
                };
                // The ink shadow the key stands on, then its face with an ink line.
                g2.setColor(ink);
                g2.fill(new Ellipse2D.Double(x, 4, d, d));
                g2.setColor(face);
                g2.fill(new Ellipse2D.Double(x, y, d, d));
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(2.4f));
                g2.draw(new Ellipse2D.Double(x, y, d, d));
                // Its short name in white comic letters, as small as it needs to be to fit the face.
                String text = Assets.Texts.get("question.lifelineKey." + lifeline.name());
                g2.setFont(Theme.Fonts.fit(g2, text, Theme.Fonts.comicFont(14f, text), d - 8, 8));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(on ? Color.WHITE : Keys.dark() ? new Color(0x8A85A6) : new Color(0x9A95B0));
                g2.drawString(text, (float) (getWidth() / 2.0 - fm.stringWidth(text) / 2.0),
                        (float) (y + d / 2 + (fm.getAscent() - fm.getDescent()) / 2.0));
                g2.dispose();
            }
        }

        /** What the page of one question of the review leads to. */
        private enum ReviewStep {
            /** CLOSE: the review ends. */
            CLOSE,
            /** ALL QUESTIONS: back to the list. */
            LIST,
            /** NEXT QUESTION: the page of the next question. */
            NEXT
        }

        /**
         * The review of the questions of a finished match (Round 11, option B). First every question of the match in
         * one list, as in the Round 4 review: its topic and level, MISSED! or NAILED IT!, the question, what the player
         * said and the right answer. A click on a question opens it on its own page, in the look of the question window:
         * its four answers with CORRECT and YOUR ANSWER, and why. ALL QUESTIONS goes back to the list, NEXT QUESTION to
         * the next question, and CLOSE ends the review.
         *
         * @param parent  a component of the screen the review is opened from
         * @param answers the answers of the match, in the order they were given
         */
        public static void review(Component parent, List<Game.Answer> answers) {
            if (answers.isEmpty()) {
                return;
            }
            int shown = -1;
            while (true) {
                if (shown < 0) {
                    shown = reviewList(parent, answers);
                    if (shown < 0) {
                        return;
                    }
                }
                switch (reviewOne(parent, answers.get(shown), shown + 1, answers.size())) {
                    case CLOSE -> {
                        return;
                    }
                    case LIST -> shown = -1;
                    case NEXT -> shown = shown + 1 < answers.size() ? shown + 1 : -1;
                }
            }
        }

        /** How wide a question of the review list is. */
        private static final int REVIEW_ROW_WIDTH = 580;
        /** How high the list may get before it scrolls. */
        private static final int REVIEW_LIST_HEIGHT = 500;

        /**
         * Shows the list of the questions of the match and waits until a question is chosen or the window is closed.
         *
         * @return the place of the chosen question in the list, or -1 when the window was closed
         */
        private static int reviewList(Component parent, List<Game.Answer> answers) {
            int[] chosen = {-1};
            JDialog dialog = dialog(parent, Assets.Texts.get("review.title"));
            NeonBox content = new NeonBox(new BorderLayout(16, 0));
            content.add(quizMaster(parent), BorderLayout.LINE_START);
            SpeechBox box = new SpeechBox();
            box.setLayout(new GridBagLayout());
            GridBagConstraints c = constraints();
            c.anchor = GridBagConstraints.LINE_START;
            JPanel head = new JPanel(new FlowLayout(FlowLayout.LEADING, 12, 0));
            head.setOpaque(false);
            head.add(new Decor.Ribbon(Assets.Texts.get("review.title").toUpperCase(Locale.ROOT), 20f));
            long right = answers.stream().filter(Game.Answer::wasCorrect).count();
            head.add(Keys.pill(Assets.Texts.get("review.rightCount", right), new Color(0xBBF7D0)));
            head.add(Keys.pill(Assets.Texts.get("review.missedCount", answers.size() - right),
                    new Color(0xFECDD3)));
            box.add(head, c);
            c.gridy++;
            c.insets = new Insets(6, 2, 8, 0);
            String line = Assets.Texts.get("review.listLine", answers.size());
            box.add(new Widgets.Paragraph(line, Theme.Fonts.baseFont(14, true), Theme.textMuted(), REVIEW_ROW_WIDTH), c);

            JPanel list = new JPanel(new GridBagLayout());
            list.setOpaque(false);
            GridBagConstraints l = constraints();
            l.weightx = 1;
            for (int i = 0; i < answers.size(); i++) {
                int index = i;
                l.gridy = i;
                l.insets = new Insets(i == 0 ? 2 : 10, 2, 2, 8);
                ReviewRow row = new ReviewRow(answers.get(i), () -> {
                    chosen[0] = index;
                    dialog.dispose();
                });
                list.add(row, l);
            }
            // The list keeps the window's height: a long match scrolls.
            JScrollPane scroll = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                    ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER) {
                @Override
                public Dimension getPreferredSize() {
                    Dimension inside = list.getPreferredSize();
                    return new Dimension(inside.width + 16, Math.min(inside.height + 4, REVIEW_LIST_HEIGHT));
                }
            };
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            scroll.getVerticalScrollBar().setUnitIncrement(24);
            c.gridy++;
            c.insets = new Insets(0, 0, 0, 0);
            box.add(scroll, c);

            Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT),
                    Theme.Brand.BLUE, Theme.Brand.CYAN, new Color(0x1D6FD1), 21f);
            close.addActionListener(e -> dialog.dispose());
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
            keys.setOpaque(false);
            keys.add(close);
            c.gridy++;
            c.insets = new Insets(14, 0, 0, 0);
            box.add(keys, c);
            content.add(box, BorderLayout.CENTER);
            dialog.getRootPane().setDefaultButton(close);
            Speech.announce(() -> Assets.Texts.get("review.title") + ". " + line);
            open(dialog, content, parent);
            return chosen[0];
        }

        /**
         * Shows one answered question of the review on its own page and waits until its window is closed.
         *
         * @param parent a component of the screen the review is opened from
         * @param answer the answer to show
         * @param number its number in the match, from 1
         * @param count  how many questions the match had
         * @return what was pressed: ALL QUESTIONS, NEXT QUESTION or CLOSE
         */
        private static ReviewStep reviewOne(Component parent, Game.Answer answer, int number, int count) {
            model.Question question = Assets.Texts.question(answer.question());
            JDialog dialog = dialog(parent, Assets.Texts.get("review.title"));
            NeonBox content = new NeonBox(new BorderLayout(16, 0));
            content.add(quizMaster(parent), BorderLayout.LINE_START);
            SpeechBox box = new SpeechBox();
            box.setLayout(new GridBagLayout());
            GridBagConstraints c = constraints();
            box.add(questionHead(question, Assets.Texts.get("review.title")), c);
            c.gridy++;
            c.insets = new Insets(6, 0, 4, 0);
            box.add(new Widgets.Paragraph(question.text(), Theme.Fonts.baseFont(19, true), letters(), BOX_WIDTH), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 10, 0);
            box.add(new Widgets.Paragraph(Assets.Texts.get("review.count", number, count),
                    Theme.Fonts.baseFont(14, true), Theme.textMuted(), BOX_WIDTH), c);

            // The four answers as they stood after the answer was given; they cannot be pressed.
            List<AnswerButton> buttons = new ArrayList<>();
            c.gridy++;
            c.insets = new Insets(2, 0, 2, 0);
            box.add(answersGrid(question, buttons, choice -> { }), c);
            for (int j = 0; j < buttons.size(); j++) {
                buttons.get(j).showResult(resultOf(j, answer));
                buttons.get(j).setFocusable(false);
            }
            Explanation explanation = new Explanation();
            explanation.show(reviewShout(answer), answer, reviewLine(answer));
            c.gridy++;
            c.insets = new Insets(12, 0, 0, 0);
            box.add(explanation, c);

            boolean last = number == count;
            ReviewStep[] step = {ReviewStep.CLOSE};
            Keys.Push all = new Keys.Push(Assets.Texts.get("review.allQuestions").toUpperCase(Locale.ROOT),
                    Theme.Brand.PINK, new Color(0xFF8FC8), new Color(0xC0267E), 21f);
            Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT),
                    Theme.Brand.BLUE, Theme.Brand.CYAN, new Color(0x1D6FD1), 21f);
            Keys.Push next = new Keys.Push(Assets.Texts.get("review.next").toUpperCase(Locale.ROOT),
                    Theme.Brand.PURPLE, Theme.Brand.PINK, new Color(0x6D28D9), 21f);
            // ALL QUESTIONS at the start of the line, CLOSE and NEXT QUESTION at its end.
            JPanel keys = new JPanel(new BorderLayout());
            keys.setOpaque(false);
            keys.add(all, BorderLayout.LINE_START);
            JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 12, 0));
            end.setOpaque(false);
            end.add(close);
            if (!last) {
                end.add(next);
            }
            keys.add(end, BorderLayout.LINE_END);
            c.gridy++;
            c.insets = new Insets(10, 0, 0, 0);
            box.add(keys, c);
            content.add(box, BorderLayout.CENTER);
            all.addActionListener(e -> {
                step[0] = ReviewStep.LIST;
                dialog.dispose();
            });
            close.addActionListener(e -> dialog.dispose());
            next.addActionListener(e -> {
                step[0] = ReviewStep.NEXT;
                dialog.dispose();
            });
            dialog.getRootPane().setDefaultButton(last ? close : next);
            Speech.announce(() -> reviewSpoken(answer, number, count));
            open(dialog, content, parent);
            return step[0];
        }

        /**
         * One question of the review list: its topic and level on pills, MISSED! or NAILED IT! and a round key at the
         * other end, the question, and what the player said with the right answer beside it (one under the other when
         * they are long). A line in green or red runs down its start. A click, Enter or Space opens the question.
         */
        static final class ReviewRow extends JPanel {

            private final boolean right;

            /**
             * @param answer the answer of the match
             * @param opens  opens the question on its own page
             */
            ReviewRow(Game.Answer answer, Runnable opens) {
                super(new GridBagLayout());
                this.right = answer.wasCorrect();
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(10, 18, 12, 14));
                model.Question question = Assets.Texts.question(answer.question());
                GridBagConstraints c = constraints();
                c.weightx = 1;
                c.insets = new Insets(0, 0, 0, 0);
                JPanel top = new JPanel(new BorderLayout(8, 0));
                top.setOpaque(false);
                JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
                pills.setOpaque(false);
                pills.add(Keys.pill(Assets.Texts.topic(question.topic()), Theme.topicColor(question.topic())));
                pills.add(Keys.pill(Assets.Texts.level(question.level()), switch (question.level()) {
                    case EASY -> Keys.ComicLook.EASY;
                    case MEDIUM -> Keys.ComicLook.MEDIUM;
                    case HARD -> Keys.ComicLook.HARD;
                }));
                top.add(pills, BorderLayout.LINE_START);
                JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
                end.setOpaque(false);
                String shout = reviewShout(answer);
                JLabel tag = new JLabel(shout);
                tag.setFont(Theme.Fonts.comicFont(19f, shout));
                tag.setForeground(right ? new Color(0x16A34A) : new Color(0xE11D48));
                tag.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
                end.add(tag);
                end.add(new OpenKey());
                top.add(end, BorderLayout.LINE_END);
                add(top, c);
                c.gridy++;
                c.insets = new Insets(6, 2, 8, 0);
                add(new Widgets.Paragraph(question.text(), Theme.Fonts.baseFont(16, true), letters(),
                        REVIEW_ROW_WIDTH - 40), c);
                c.gridy++;
                c.insets = new Insets(0, 0, 0, 0);
                String name = answer.player().name();
                String said = Assets.Texts.get("review.said", name, question.answers().get(answer.chosenIndex()));
                String correct = Assets.Texts.get("review.rightAnswer", question.correctAnswer());
                // Side by side when both fit; one under the other for long answers.
                FontMetrics fm = getFontMetrics(Theme.Fonts.baseFont(14, true));
                int half = (REVIEW_ROW_WIDTH - 50) / 2 - 30;
                boolean beside = fm.stringWidth(said) <= half && fm.stringWidth(correct) <= half;
                JPanel lines = new JPanel(right || beside ? new GridLayout(1, right ? 1 : 2, 10, 0)
                        : new GridLayout(2, 1, 0, 6));
                lines.setOpaque(false);
                lines.add(new ReviewStrip(said, right));
                if (!right) {
                    lines.add(new ReviewStrip(correct, true));
                }
                add(lines, c);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setFocusable(true);
                getAccessibleContext().setAccessibleName(shout + " " + question.text() + ". " + said
                        + (right ? "" : ". " + correct));
                addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override
                    public void mouseClicked(java.awt.event.MouseEvent e) {
                        opens.run();
                    }
                });
                InputMap keys = getInputMap(JComponent.WHEN_FOCUSED);
                keys.put(KeyStroke.getKeyStroke("ENTER"), "open");
                keys.put(KeyStroke.getKeyStroke("SPACE"), "open");
                getActionMap().put("open", new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        opens.run();
                    }
                });
                addFocusListener(new java.awt.event.FocusAdapter() {
                    @Override
                    public void focusGained(java.awt.event.FocusEvent e) {
                        repaint();
                    }

                    @Override
                    public void focusLost(java.awt.event.FocusEvent e) {
                        repaint();
                    }
                });
            }

            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(Math.max(REVIEW_ROW_WIDTH, size.width), size.height);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth() - 5;
                int h = getHeight() - 5;
                g2.setColor(Theme.alpha(new Color(0x7C3AED), 0.12));
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(3, 4, w, h, 16, 16));
                java.awt.geom.RoundRectangle2D card = new java.awt.geom.RoundRectangle2D.Double(0.5, 0.5, w, h, 16, 16);
                g2.setColor(Keys.face());
                g2.fill(card);
                Shape clip = g2.getClip();
                g2.clip(card);
                g2.setColor(right ? new Color(0x22C55E) : new Color(0xF43F5E));
                g2.fillRect(getComponentOrientation().isLeftToRight() ? 0 : w - 5, 0, 6, h + 1);
                g2.setClip(clip);
                g2.setColor(isFocusOwner() ? Theme.Brand.PURPLE : new Color(0xDDD6FE));
                g2.setStroke(new BasicStroke(isFocusOwner() ? 2.2f : 1.4f));
                g2.draw(card);
                g2.dispose();
            }
        }

        /**
         * What the player said, or the right answer: a soft strip, red or green, with a colored line at its start.
         */
        private static final class ReviewStrip extends JComponent {

            private final String text;
            private final boolean good;

            ReviewStrip(String text, boolean good) {
                this.text = (good ? "\u2713  " : "\u2717  ") + text;
                this.good = good;
                setPreferredSize(new Dimension(200, 32));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean ltr = getComponentOrientation().isLeftToRight();
                int w = getWidth();
                int h = getHeight();
                java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Double(0, 0, w, h, 10, 10);
                g2.setColor(good ? new Color(0xECFDF5) : new Color(0xFFF1F2));
                g2.fill(shape);
                g2.setClip(shape);
                g2.setColor(good ? new Color(0x10B981) : new Color(0xF43F5E));
                g2.fillRect(ltr ? 0 : w - 4, 0, 4, h);
                g2.setClip(null);
                g2.setColor(good ? new Color(0x047857) : new Color(0xBE123C));
                String shown = Assets.Texts.directional(text);
                g2.setFont(Theme.Fonts.fit(g2, shown, Theme.Fonts.baseFont(14, true), w - 24, 11f));
                FontMetrics fm = g2.getFontMetrics();
                float y = (h + fm.getAscent() - fm.getDescent()) / 2f;
                int drawn = Theme.Fonts.mixedWidth(g2, shown);
                Theme.Fonts.drawMixed(g2, shown, ltr ? 14 : w - 14 - drawn, y);
                g2.dispose();
            }
        }

        /** The round key at the end of a question of the review list, that opens it. */
        private static final class OpenKey extends JComponent {

            OpenKey() {
                setPreferredSize(new Dimension(30, 30));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                java.awt.geom.Ellipse2D circle = new java.awt.geom.Ellipse2D.Double(1, 1, 27, 27);
                g2.setColor(new Color(0xEDE9FE));
                g2.fill(circle);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(circle);
                java.awt.geom.Path2D arrow = new java.awt.geom.Path2D.Double();
                arrow.moveTo(9, 12);
                arrow.lineTo(14.5, 18);
                arrow.lineTo(20, 12);
                g2.setColor(Theme.Brand.PURPLE);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(arrow);
                g2.dispose();
            }
        }

        /**
         * @param answer an answer of a finished match
         * @return the comic shout of the review: that the player got it, or missed it
         */
        static String reviewShout(Game.Answer answer) {
            return Assets.Texts.get(answer.wasCorrect() ? "review.shout.right" : "review.shout.wrong");
        }

        /**
         * @param answer an answer of a finished match
         * @return the line under the shout: who got the question right or missed it
         */
        static String reviewLine(Game.Answer answer) {
            return Assets.Texts.get(answer.wasCorrect() ? "review.right" : "review.wrong", answer.player().name());
        }

        /**
         * @param answer an answer of a finished match
         * @param number its number in the match, from 1
         * @param count  how many questions the match had
         * @return the review of the question as it is read aloud
         */
        static String reviewSpoken(Game.Answer answer, int number, int count) {
            model.Question question = Assets.Texts.question(answer.question());
            return Assets.Texts.get("review.count", number, count) + '\n' + question.text() + '\n'
                    + reviewLine(answer) + '\n' + whyWrongText(answer) + '\n'
                    + Assets.Texts.get("question.correctAnswer", question.correctAnswer()) + '\n'
                    + Assets.Texts.get("question.explanation", question.explanation());
        }

        /**
         * @param player    the player who answers
         * @param asked     the question
         * @param mayAnswer {@code true} if a person at this computer answers
         * @return the question as it is read aloud: who answers, the question and its four answers with their letters
         */
        static String spoken(Player player, model.Question asked, boolean mayAnswer) {
            model.Question question = Assets.Texts.question(asked);
            StringBuilder text = new StringBuilder(Assets.Texts.questionAsked(player, asked)).append('\n')
                    .append(question.text());
            for (int i = 0; i < question.answers().size(); i++) {
                text.append('\n').append(letter(i)).append(": ").append(question.answers().get(i));
            }
            return text.append('\n').append(mayAnswer ? Assets.Texts.get("read.answerKeys") : "").toString();
        }

        /**
         * Lets the keyboard answer: A to D or 1 to 4 press the answers, F4 reads the window again.
         */
        private static void bindAnswerKeys(JPanel content, List<AnswerButton> buttons, boolean mayAnswer) {
            InputMap keys = content.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
            for (int i = 0; i < buttons.size(); i++) {
                AnswerButton button = buttons.get(i);
                button.putClientProperty(FocusReader.READ_BY_WINDOW, true);
                if (!mayAnswer) {
                    continue;
                }
                String name = "answer" + i;
                keys.put(KeyStroke.getKeyStroke(letter(i)), name);
                keys.put(KeyStroke.getKeyStroke(String.valueOf(i + 1)), name);
                keys.put(KeyStroke.getKeyStroke("NUMPAD" + (i + 1)), name);
                content.getActionMap().put(name, new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent e) {
                        button.doClick();
                    }
                });
            }
            keys.put(KeyStroke.getKeyStroke("F4"), "readAgain");
            content.getActionMap().put("readAgain", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    Speech.repeat();
                }
            });
        }

        /**
         * @param parent a component of the game screen
         * @return the Quiz Master panther that stands beside the question box, which speaks for it. On a low screen
         *         (or with Windows display scaling) it is smaller, so the whole window with its answers fits on the
         *         screen
         */
        private static JLabel quizMaster(Component parent) {
            Rectangle screen = Widgets.ScreenFit.usableArea(Widgets.ScreenFit.windowOf(parent));
            int masterSize = (int) Math.round(190 * Math.max(0.55, Math.min(1, screen.height / 950.0)));
            JLabel master = new JLabel(Theme.iconOf("quiz_master", masterSize));
            master.setVerticalAlignment(SwingConstants.BOTTOM);
            return master;
        }

        /**
         * @param question the question, in the language of the screen
         * @return the line above the question: "Question" and the tag with its level and topic
         */
        private static JPanel questionHead(model.Question question) {
            // "Question" on a pink and blue ribbon, without its colon.
            return questionHead(question, Assets.Texts.get("question.label").replace(":", ""));
        }

        /**
         * @param question the question, in the language of the screen
         * @param label    the word on the ribbon
         * @return the line above the question: the ribbon and the tag with the question's level and topic
         */
        private static JPanel questionHead(model.Question question, String label) {
            JPanel head = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
            head.setOpaque(false);
            head.add(new Decor.Ribbon(label.toUpperCase(Locale.ROOT), 20f));
            head.add(new LevelTag(Assets.Texts.get("question.level", Assets.Texts.level(question.level()),
                    Assets.Texts.topic(question.topic())), Theme.questionColor(question.level())));
            return head;
        }

        /**
         * @param question the question, in the language of the screen
         * @param buttons  the list the answer buttons are added to, in the order of the answers
         * @param answered told the number of the answer whose button was pressed
         * @return the four answers as raised white keys in a 2 × 2 grid
         */
        private static JPanel answersGrid(model.Question question, List<AnswerButton> buttons,
                                          java.util.function.IntConsumer answered) {
            // One under the other, 11 apart; each as high as its own answer needs.
            JPanel answers = new JPanel(new GridBagLayout());
            answers.setOpaque(false);
            for (int i = 0; i < question.answers().size(); i++) {
                int choice = i;
                AnswerButton button = new AnswerButton((char) ('A' + i) + ".  " + question.answers().get(i));
                GridBagConstraints a = new GridBagConstraints();
                a.gridx = i % 2;
                a.gridy = (i / 2) * 2;
                a.weightx = 1;
                a.fill = GridBagConstraints.BOTH;
                a.insets = new Insets(6, 6, 2, 6);
                answers.add(button, a);
                button.addActionListener(e -> answered.accept(choice));
                buttons.add(button);
            }
            return answers;
        }

        /**
         * The feedback under all the answers (FR-44): whether the answer was right, then the correct answer and why it
         * is right. Why a wrong answer is wrong is shown under that answer itself ({@link #whyWrongNote}).
         *
         * @param answer the given answer
         * @return the lines of the feedback
         */
        static String feedback(Game.Answer answer) {
            model.Question question = Assets.Texts.question(answer.question());
            return Assets.Texts.answered(answer)
                    + '\n' + Assets.Texts.get("question.correctAnswer", question.correctAnswer())
                    + '\n' + Assets.Texts.get("question.explanation", question.explanation());
        }

        /**
         * The short note under the player's wrong answer (FR-44): why that answer is wrong, as the question explains
         * it, or, if the admin wrote no explanation for that answer, that it is not the right one.
         *
         * @param answer the given answer
         * @return the note, or an empty text for a right answer
         */
        static String whyWrongNote(Game.Answer answer) {
            if (answer.wasCorrect()) {
                return "";
            }
            model.Question question = Assets.Texts.question(answer.question());
            String chosen = question.answers().get(answer.chosenIndex());
            String why = question.whyWrong(answer.chosenIndex());
            return why.isEmpty() ? Assets.Texts.get("question.whyWrongMissing", chosen)
                    : Assets.Texts.get("question.whyWrong", chosen, why);
        }

        /**
         * Why the player's wrong answer is wrong (FR-44), without a heading: the question's own explanation for that
         * answer, or, if the admin wrote none, that it is not the right one.
         *
         * @param answer the given answer
         * @return the text, or an empty text for a right answer
         */
        static String whyWrongText(Game.Answer answer) {
            if (answer.wasCorrect()) {
                return "";
            }
            model.Question question = Assets.Texts.question(answer.question());
            String why = question.whyWrong(answer.chosenIndex());
            return why.isEmpty() ? Assets.Texts.get("question.whyWrongMissing",
                    question.answers().get(answer.chosenIndex())) : why;
        }

        /**
         * @param index index of an answer
         * @return its letter, A to D
         */
        static String letter(int index) {
            return String.valueOf((char) ('A' + index));
        }

        /**
         * How an answer is marked once the player answered: the correct answer as correct (green), the player's wrong
         * answer as wrong (red), the others faded.
         *
         * @param index  index of an answer
         * @param answer the given answer
         * @return {@link AnswerButton#RIGHT}, {@link AnswerButton#WRONG} or {@link AnswerButton#OTHER}
         */
        static int resultOf(int index, Game.Answer answer) {
            if (index == answer.question().correctIndex()) {
                return AnswerButton.RIGHT;
            }
            return index == answer.chosenIndex() ? AnswerButton.WRONG : AnswerButton.OTHER;
        }

        /**
         * The light window of the question: pink to blue with comic dots behind the Quiz Master, in a thick pink and
         * blue frame between two ink lines.
         */
        static final class NeonBox extends JPanel {

            /**
             * @param layout layout of the content
             */
            NeonBox(LayoutManager layout) {
                super(layout);
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(22, 22, 22, 24));
            }

            /** {@code false} for a plain window without the pink dots, as the awards page (F23). */
            private boolean dots = true;

            /**
             * Leaves out the pink dots in the corner.
             *
             * @return this window
             */
            NeonBox withoutDots() {
                dots = false;
                return this;
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                // A window from pink to blue, light on the light look and deep on the dark look, with pink comic dots
                // that fade from the corner behind the Quiz Master, in a thick pink and blue frame between two ink
                // lines.
                boolean dark = Keys.dark();
                g2.setPaint(new GradientPaint(0, 0, dark ? new Color(0x24102E) : new Color(0xFFF1FA), w, h,
                        dark ? new Color(0x0C1B30) : new Color(0xE6F7FF)));
                g2.fillRect(0, 0, w, h);
                for (double yy = 10; dots && yy < h; yy += 16) {
                    for (double xx = 10 + ((int) (yy / 16) % 2) * 8; xx < w; xx += 16) {
                        double near = Math.max(0, 1 - Math.hypot(xx / w, yy / h) * 1.3);
                        if (near <= 0) {
                            continue;
                        }
                        g2.setColor(new Color(236, 72, 153, (int) ((dark ? 46 : 70) * near)));
                        g2.fill(new java.awt.geom.Ellipse2D.Double(xx - 3 * near - 1, yy - 3 * near - 1, 6 * near + 2,
                                6 * near + 2));
                    }
                }
                g2.setPaint(new GradientPaint(0, 0, Theme.Brand.PINK, w, h, new Color(0x38BDF8)));
                g2.setStroke(new BasicStroke(12f));
                g2.drawRect(6, 6, w - 12, h - 12);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3f));
                g2.drawRect(1, 1, w - 3, h - 3);
                g2.drawRect(12, 12, w - 25, h - 25);
                g2.dispose();
            }
        }
        /**
         * The question box: a white speech bubble with an ink outline, a hard shadow and a small tail pointing at the
         * Quiz Master.
         */
        static final class SpeechBox extends JPanel {

            /**
             * Creates an empty speech box.
             */
            SpeechBox() {
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(18, 34, 18, 22));
            }

            @Override
            public void doLayout() {
                boolean rtl = !getComponentOrientation().isLeftToRight();
                setBorder(BorderFactory.createEmptyBorder(18, rtl ? 22 : 34, 18, rtl ? 34 : 22));
                super.doLayout();
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                boolean rtl = !getComponentOrientation().isLeftToRight();
                double x = rtl ? 4 : 16;
                double w = getWidth() - 20;
                java.awt.geom.RoundRectangle2D body = new java.awt.geom.RoundRectangle2D.Double(x, 4, w, getHeight() - 8,
                        24, 24);
                double ty = Math.min(150, getHeight() * 0.35);
                java.awt.geom.Path2D tail = new java.awt.geom.Path2D.Double();
                double edge = rtl ? x + w : x;
                double tip = rtl ? x + w + 14 : x - 14;
                tail.moveTo(edge, ty - 12);
                tail.lineTo(tip, ty);
                tail.lineTo(edge, ty + 12);
                tail.closePath();
                java.awt.geom.Area shape = new java.awt.geom.Area(body);
                shape.add(new java.awt.geom.Area(tail));
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(java.awt.geom.AffineTransform.getTranslateInstance(5, 6).createTransformedShape(shape));
                g2.setColor(face());
                g2.fill(shape);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(shape);
                g2.dispose();
            }
        }
        /**
         * The small colored tag with the question's level and topic.
         */
        static final class LevelTag extends JComponent {

            private final String text;
            private final Color color;

            /**
             * @param text  the tag text
             * @param color the difficulty color
             */
            LevelTag(String text, Color color) {
                this.text = text;
                this.color = color;
                FontMetrics fm = getFontMetrics(Theme.Fonts.baseFont(13, true));
                setPreferredSize(new Dimension(fm.stringWidth(text) + 22 + Theme.textSlack(fm, text), 26));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1, 2, getWidth() - 2,
                        getHeight() - 4, getHeight() - 4, getHeight() - 4);
                g2.setColor(Theme.mix(Theme.Comic.candyColor(color), Color.WHITE, 0.3));
                g2.fill(pill);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.8f));
                g2.draw(pill);
                g2.setFont(Theme.Fonts.baseFont(13, true));
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(Theme.Comic.inkColor());
                g2.drawString(text, 11f, (float) (getHeight() / 2.0 + (fm.getAscent() - fm.getDescent()) / 2.0));
                g2.dispose();
            }
        }
        /**
         * One answer: a white key raised on a blue side, with an ink outline; all four keys have the same height and
         * the words sit in their middle. After answering, the correct answer turns green with a "✓ CORRECT" mark and the
         * player's wrong choice pink-red with a "✗ YOUR ANSWER" mark, both with black text so it reads well; the other
         * answers fade.
         */
        static final class AnswerButton extends JButton {

            static final int NONE = 0;
            static final int RIGHT = 1;
            static final int WRONG = 2;
            static final int OTHER = 3;
            private int state = NONE;
            /** The answer's text, drawn by itself so Hebrew and Arabic wrap correctly. */
            private final Widgets.Paragraph label;
            /** The mark at the top of the correct answer and of the player's wrong answer. */
            private final Mark mark = new Mark();
            /** The share of the votes of the panthers for this answer, under its words once the panthers were asked. */
            private final JLabel votes = new JLabel();

            /** The letter of the answer in its circle, or 0 for a key without one. */
            private final char letter;

            /**
             * An answer key with its letter: white with an ink line on a lilac shadow, the letter in a circle where
             * reading starts and the answer after it.
             *
             * @param text   the answer
             * @param letter its letter
             */
            AnswerButton(String text, char letter) {
                super();
                this.letter = letter;
                label = new Widgets.Paragraph(text, Theme.Fonts.baseFont(14, true), letters(), ANSWER_WIDTH);
                label.setFlexible(true);
                mark.setVisible(false);
                setLayout(new GridBagLayout());
                GridBagConstraints k = new GridBagConstraints();
                k.gridx = 0;
                k.gridy = 0;
                k.gridheight = 2;
                k.insets = new Insets(0, 0, 0, 10);
                add(Box.createRigidArea(new Dimension(30, 30)), k);
                k.gridx = 1;
                k.gridheight = 1;
                k.weightx = 1;
                k.anchor = GridBagConstraints.LINE_START;
                k.insets = new Insets(0, 0, 2, 0);
                add(mark, k);
                k.gridy = 1;
                k.insets = new Insets(0, 0, 0, 0);
                k.fill = GridBagConstraints.HORIZONTAL;
                add(label, k);
                getAccessibleContext().setAccessibleName(letter + ". " + text);
                setForeground(letters());
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setRolloverEnabled(true);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setBorder(BorderFactory.createEmptyBorder(10, 12, 10 + 3, 12));
                addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
            }

            /**
             * @param text the answer
             */
            AnswerButton(String text) {
                super();
                letter = 0;
                label = new Widgets.Paragraph(text, Theme.Fonts.baseFont(16, true), letters(), ANSWER_WIDTH)
                        .setCentered(true);
                // The words wrap at the width the key really gets, so the key is always as high as its lines and
                // its CORRECT or YOUR ANSWER tag together.
                label.setFlexible(true);
                mark.setVisible(false);
                // The mark and the words in the middle of the key.
                setLayout(new GridBagLayout());
                GridBagConstraints k = new GridBagConstraints();
                k.gridx = 0;
                k.gridy = 0;
                k.insets = new Insets(0, 0, 5, 0);
                add(mark, k);
                k.gridy = 1;
                k.insets = new Insets(0, 0, 0, 0);
                k.weightx = 1;
                k.fill = GridBagConstraints.HORIZONTAL;
                add(label, k);
                votes.setVisible(false);
                votes.setFont(Theme.Fonts.baseFont(13, true));
                votes.setForeground(Keys.dark() ? Theme.neonPurple() : Theme.Brand.DEEP_PURPLE);
                k.gridy = 2;
                k.insets = new Insets(4, 0, 0, 0);
                k.fill = GridBagConstraints.NONE;
                add(votes, k);
                // The words are drawn by the label, so screen readers get them from the accessible name.
                getAccessibleContext().setAccessibleName(text);
                setForeground(letters());
                setContentAreaFilled(false);
                setBorderPainted(false);
                setFocusPainted(false);
                setOpaque(false);
                setRolloverEnabled(true);
                setHorizontalAlignment(SwingConstants.CENTER);
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
                addActionListener(e -> Assets.Sound.play(Assets.Sound.Effect.CLICK));
            }

            /**
             * Every answer is as wide as the longest one could be, so the four answers form an even 2 × 2 grid in
             * every language, whatever the length of their texts.
             */
            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                Insets in = getInsets();
                if (letter != 0) {
                    return new Dimension(120, Math.max(size.height, 30 + in.top + in.bottom));
                }
                // With CORRECT or YOUR ANSWER on it the key is a little taller, so the tag never touches its edge.
                int room = mark.isVisible() ? 20 : 0;
                return new Dimension(ANSWER_WIDTH + in.left + in.right, Math.max(size.height + room,
                        MIN_ANSWER_HEIGHT));
            }

            /**
             * Shows how many of the panthers voted for this answer (the lifeline Ask the panther).
             *
             * @param percent the share of the votes, 0 to 100
             */
            void showVotes(int percent) {
                votes.setText(Assets.Texts.get("question.votes", percent));
                votes.setVisible(true);
                getAccessibleContext().setAccessibleDescription(votes.getText());
                revalidate();
                repaint();
            }

            /**
             * @return the votes shown on this answer, or an empty text if the panthers were not asked
             */
            String votesText() {
                return votes.isVisible() ? votes.getText() : "";
            }

            /**
             * Colors the button after the answer.
             *
             * @param state {@link #RIGHT}, {@link #WRONG} or {@link #OTHER}
             */
            void showResult(int state) {
                this.state = state;
                setForeground(state == RIGHT || state == WRONG ? Color.BLACK
                        : Keys.dark() ? new Color(0x6E6888) : new Color(0x9A90B8));
                label.setForeground(getForeground());
                setCursor(Cursor.getDefaultCursor());
                if (state == RIGHT || state == WRONG) {
                    mark.display(state == RIGHT);
                    getAccessibleContext().setAccessibleDescription(mark.text());
                }
                revalidate();
                repaint();
            }

            /**
             * @return how the answer is marked: {@link #NONE} before the answer, then {@link #RIGHT}, {@link #WRONG} or
             *         {@link #OTHER}
             */
            int result() {
                return state;
            }

            /**
             * @return the words of the mark on this answer, or an empty text if it has none
             */
            String markText() {
                return mark.isVisible() ? mark.text() : "";
            }

            /**
             * Paints the answer key with its letter: green when it is the correct answer, pink red when it was the
             * wrong answer chosen, faded when it is another answer.
             */
            private void paintAnswerKey(Graphics2D g2) {
                boolean dark = Keys.dark();
                Color ink = Theme.Comic.inkColor();
                Color line = state == RIGHT ? new Color(0x16A34A) : state == WRONG ? new Color(0xE11D48) : ink;
                Color shadow = state == RIGHT ? new Color(0x86EFAC) : state == WRONG ? new Color(0xFDA4AF)
                        : Keys.ComicLook.LILAC;
                Color fill = state == RIGHT ? new Color(0xECFDF5) : state == WRONG ? new Color(0xFFF1F2)
                        : getModel().isRollover() && state == NONE ? new Color(0xF5F3FF) : face();
                Composite before = g2.getComposite();
                if (state == OTHER) {
                    g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
                }
                double w = getWidth() - 2.5;
                double h = getHeight() - 3 - 2.5;
                g2.setColor(shadow);
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(1.25, 1.25 + 3, w, h, 24, 24));
                java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.25, 1.25, w, h, 24,
                        24);
                g2.setColor(dark && state != RIGHT && state != WRONG ? face() : fill);
                g2.fill(face);
                g2.setColor(line);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(face);
                // The letter in its circle: filled with the color of the result once the answer is known.
                double r = 15;
                boolean ltr = getComponentOrientation().isLeftToRight();
                double cx = ltr ? getInsets().left + r : getWidth() - getInsets().right - r;
                double cy = 1.25 + h / 2;
                java.awt.geom.Ellipse2D ball = new java.awt.geom.Ellipse2D.Double(cx - r + 1.25, cy - r + 1.25,
                        2 * r - 2.5, 2 * r - 2.5);
                boolean marked = state == RIGHT || state == WRONG;
                g2.setColor(marked ? line : dark ? face() : Color.WHITE);
                g2.fill(ball);
                g2.setColor(line);
                g2.draw(ball);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                Font font = Theme.Fonts.baseFont(15, true);
                g2.setFont(font);
                String l = String.valueOf(letter);
                FontMetrics fm = g2.getFontMetrics();
                g2.setColor(marked ? Color.WHITE : letters());
                g2.drawString(l, (float) (cx - fm.stringWidth(l) / 2.0), (float) (cy - new java.awt.font.TextLayout(l,
                        font, g2.getFontRenderContext()).getBounds().getCenterY()));
                g2.setComposite(before);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (letter != 0) {
                    paintAnswerKey(g2);
                    g2.dispose();
                    super.paintComponent(g);
                    return;
                }
                boolean hover = state == NONE && getModel().isRollover();
                java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(4, 3, getWidth() - 8,
                        getHeight() - 11, 22, 22);
                java.awt.geom.RoundRectangle2D side = new java.awt.geom.RoundRectangle2D.Double(4, 8, getWidth() - 8,
                        getHeight() - 11, 22, 22);
                // The same raised key on both looks; on the dark look its face is dark and a faded key is dimmer.
                boolean dark = Keys.dark();
                Color top = state == RIGHT ? new Color(0x86EFAC) : state == WRONG ? new Color(0xFDA4AF)
                        : state == OTHER ? (dark ? new Color(0x1A1830) : new Color(0xF3F0FA))
                        : hover ? (dark ? new Color(0x22334A) : new Color(0xE0F7FF)) : face();
                Color under = state == RIGHT ? new Color(0x16A34A) : state == WRONG ? new Color(0xE11D48)
                        : state == OTHER ? (dark ? new Color(0x2A2845) : new Color(0xC9C2DC)) : new Color(0x38BDF8);
                Color line = state == OTHER ? (dark ? new Color(0x3A3A5E) : new Color(0xB5ADCB))
                        : Theme.Comic.inkColor();
                g2.setColor(under);
                g2.fill(side);
                g2.setColor(line);
                g2.setStroke(new BasicStroke(2.4f));
                g2.draw(side);
                g2.setColor(top);
                g2.fill(face);
                g2.setColor(line);
                g2.draw(face);
                g2.dispose();
                super.paintComponent(g);
            }

            /**
             * The small white tag at the top of a marked answer: a drawn check mark and "CORRECT", or a drawn cross and
             * "YOUR ANSWER" (the drawn signs look the same in every font and language).
             */
            static final class Mark extends JComponent {

                private static final int HEIGHT = 22;
                private final Font font = Theme.Fonts.baseFont(12, true);
                private boolean correct;
                private String text = " ";

                /**
                 * Creates a hidden mark.
                 */
                Mark() {
                    setOpaque(false);
                }

                /**
                 * Shows the mark of the correct answer or of the player's wrong answer.
                 *
                 * @param right {@code true} for the correct answer
                 */
                void display(boolean right) {
                    correct = right;
                    text = Assets.Texts.get(right ? "question.mark.correct" : "question.mark.wrong");
                    setVisible(true);
                    revalidate();
                    repaint();
                }

                /**
                 * @return the words of the mark
                 */
                String text() {
                    return text;
                }

                @Override
                public Dimension getPreferredSize() {
                    // Two pixels above and under the tag, so its outline is whole and never cut by the key.
                    return new Dimension(getFontMetrics(font).stringWidth(text) + HEIGHT + 22, HEIGHT + 4);
                }

                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    FontMetrics fm = g2.getFontMetrics(font);
                    String shown = Assets.Texts.directional(text);
                    double w = fm.stringWidth(shown) + HEIGHT + 18;
                    double x = (getWidth() - w) / 2;
                    g2.translate(0, 2);
                    RoundRectangle2D pill = new RoundRectangle2D.Double(x, 0, w, HEIGHT, HEIGHT, HEIGHT);
                    g2.setColor(Color.WHITE);
                    g2.fill(pill);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(1.6f));
                    g2.draw(pill);
                    Color neon = correct ? new Color(0x16A34A) : new Color(0xE11D48);
                    boolean rtl = !getComponentOrientation().isLeftToRight();
                    double cx = rtl ? x + w - HEIGHT / 2.0 - 3 : x + HEIGHT / 2.0 + 3;
                    double cy = HEIGHT / 2.0;
                    g2.setColor(neon);
                    g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D sign = new Path2D.Double();
                    if (correct) {
                        sign.moveTo(cx - 5, cy);
                        sign.lineTo(cx - 1.5, cy + 4);
                        sign.lineTo(cx + 5.5, cy - 4.5);
                    } else {
                        sign.moveTo(cx - 4.5, cy - 4.5);
                        sign.lineTo(cx + 4.5, cy + 4.5);
                        sign.moveTo(cx + 4.5, cy - 4.5);
                        sign.lineTo(cx - 4.5, cy + 4.5);
                    }
                    g2.draw(sign);
                    g2.setFont(font);
                    g2.setColor(Theme.Comic.inkColor());
                    double tx = rtl ? x + 9 : x + HEIGHT + 6;
                    g2.drawString(shown, (float) tx, (float) ((HEIGHT + fm.getAscent() - fm.getDescent()) / 2.0));
                    g2.dispose();
                }
            }
        }

        /**
         * The short note under the player's wrong answer (FR-44): why that answer is wrong, in a dark card with a red
         * neon edge and a small tip pointing up at the answer. It is hidden until a wrong answer is chosen, then fades
         * in.
         */
        static final class WhyWrongNote extends JPanel {

            private final Widgets.Paragraph text = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(14, false),
                    new Color(0xFFD9DF), ANSWER_WIDTH - 10);
            private float alpha;
            private final Timer fade = new Timer(16, e -> step());

            /**
             * Creates the hidden note.
             */
            WhyWrongNote() {
                super(new BorderLayout());
                setOpaque(false);
                setVisible(false);
                setBorder(BorderFactory.createEmptyBorder(16, 14, 10, 14));
                add(text, BorderLayout.CENTER);
            }

            /**
             * Fades the note in.
             *
             * @param note why the answer is wrong
             */
            void show(String note) {
                text.setText(note);
                alpha = 0;
                setVisible(true);
                fade.start();
            }

            /**
             * @return the words of the note
             */
            String text() {
                return text.getText();
            }

            /**
             * Moves the fade-in one frame on.
             */
            private void step() {
                alpha = Math.min(1, alpha + 0.08f);
                if (alpha >= 1) {
                    fade.stop();
                }
                repaint();
            }

            @Override
            protected void paintChildren(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                super.paintChildren(g2);
                g2.dispose();
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                RoundRectangle2D body = new RoundRectangle2D.Double(2, 8, getWidth() - 4, getHeight() - 10, 16, 16);
                Path2D tip = new Path2D.Double();
                double mid = getWidth() / 2.0;
                tip.moveTo(mid - 9, 9);
                tip.lineTo(mid, 0);
                tip.lineTo(mid + 9, 9);
                tip.closePath();
                Area shape = new Area(body);
                shape.add(new Area(tip));
                g2.setColor(new Color(40, 10, 28, 235));
                g2.fill(shape);
                g2.setColor(Theme.alpha(NEON_RED, 0.12));
                g2.fill(shape);
                Theme.Glow.paintGlowStroke(g2, shape, NEON_RED, 1.4f, 0.7);
                g2.dispose();
            }
        }

        /**
         * The explanation that pops up under the answers (FR-44), in one white box with an ink frame and a hard shadow
         * in the color of the result: green for a right answer, a pink red for a wrong one. At the top a comic shout and what happens to the panther; for a wrong answer then why that answer is
         * wrong (red label); under a thin black line why the correct answer is right (green label). Each row has a round
         * mark (✗ or ✓). The box fades and slides in.
         */
        static final class Explanation extends JPanel {


            private final JLabel shout = new JLabel(" ");
            private final Widgets.Paragraph result = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(15, true),
                    letters(), 2 * ANSWER_WIDTH - 50);
            /** The same line in a narrower column, shown while the streak tag stands at the end of the strip. */
            private final Widgets.Paragraph resultBesideTag = new Widgets.Paragraph(" ",
                    Theme.Fonts.baseFont(15, true), letters(), 2 * ANSWER_WIDTH - 200);
            /** The tag of a streak of right answers, at the end of the strip with the comic shout. */
            private final StreakTag streak = new StreakTag();
            private final Reason wrong = new Reason(false);
            private final JComponent line = new JComponent() {
                @Override
                public Dimension getPreferredSize() {
                    return new Dimension(10, 2);
                }

                @Override
                protected void paintComponent(Graphics g) {
                    g.setColor(Keys.dark() ? new Color(0x3A3A5E) : Theme.Comic.inkColor());
                    g.fillRect(0, 0, getWidth(), 2);
                }
            };
            private final Reason right = new Reason(true);
            private Color color = NEON_GREEN;
            private float alpha;
            private final Timer fade = new Timer(16, e -> step());

            /**
             * Creates the hidden explanation.
             */
            Explanation() {
                super(new GridBagLayout());
                setOpaque(false);
                setVisible(false);
                setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
                JPanel words = new JPanel(new FlowLayout(FlowLayout.LEADING, 14, 0));
                words.setOpaque(false);
                // The comic letters lean to the right; the extra room keeps the last letter whole.
                shout.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 12));
                words.add(shout);
                words.add(result);
                words.add(resultBesideTag);
                resultBesideTag.setVisible(false);
                // The strip: the shout and the line where reading starts, the streak tag at its other end.
                JPanel head = new JPanel(new BorderLayout());
                head.setOpaque(false);
                head.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
                head.add(words, BorderLayout.CENTER);
                JPanel tagBox = new JPanel(new GridBagLayout());
                tagBox.setOpaque(false);
                tagBox.add(streak);
                head.add(tagBox, BorderLayout.LINE_END);
                GridBagConstraints c = new GridBagConstraints();
                c.gridx = 0;
                c.gridy = 0;
                c.weightx = 1;
                c.fill = GridBagConstraints.HORIZONTAL;
                add(head, c);
                c.gridy++;
                add(wrong, c);
                c.gridy++;
                c.insets = new Insets(0, 14, 0, 14);
                add(line, c);
                c.gridy++;
                c.insets = new Insets(0, 0, 0, 0);
                add(right, c);
            }

            /**
             * Shows the streak tag at the end of the strip, or hides it.
             *
             * @param count how many questions in a row were answered right; under two the tag hides
             */
            void showStreak(int count) {
                streak.display(count);
                result.setVisible(!streak.isVisible());
                resultBesideTag.setVisible(streak.isVisible());
            }

            /**
             * Fades the explanation in.
             *
             * @param pop    the comic shout
             * @param answer the given answer
             */

            void show(String pop, Game.Answer answer) {
                show(pop, answer, Assets.Texts.answered(answer));
            }

            /**
             * Fades the explanation in with a result line of its own.
             *
             * @param pop        the comic shout
             * @param answer     the given answer
             * @param resultLine the line under the shout
             */
            void show(String pop, Game.Answer answer, String resultLine) {
                boolean correct = answer.wasCorrect();
                color = correct ? RIGHT_GREEN : WRONG_PINK;
                shout.setFont(Theme.Fonts.comicFont(30f, pop));
                shout.setForeground(color);
                shout.setText(Assets.Texts.directional(pop));
                result.setText(resultLine);
                resultBesideTag.setText(resultLine);
                model.Question question = Assets.Texts.question(answer.question());
                wrong.setVisible(!correct);
                line.setVisible(!correct);
                if (!correct) {
                    wrong.show(Assets.Texts.get("question.whyWrongLabel", letter(answer.chosenIndex())),
                            whyWrongText(answer));
                }
                right.show(Assets.Texts.get("question.whyRightLabel", letter(question.correctIndex())),
                        question.explanation());
                alpha = 0;
                setVisible(true);
                fade.start();
            }

            /**
             * Moves the fade-in one frame on.
             */
            private void step() {
                alpha = Math.min(1, alpha + 0.08f);
                if (alpha >= 1) {
                    fade.stop();
                }
                repaint();
            }

            @Override
            protected void paintChildren(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                g2.translate(0, (1 - alpha) * 14);
                super.paintChildren(g2);
                g2.dispose();
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
                g2.translate(0, (1 - alpha) * 14);
                double w = getWidth() - 4;
                double h = getHeight() - 8;
                // A white box with a hard shadow under it in the color of the result.
                g2.setColor(color);
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(2, 6, w, h, 16, 16));
                java.awt.geom.RoundRectangle2D card = new java.awt.geom.RoundRectangle2D.Double(2, 2, w, h, 16, 16);
                g2.setColor(face());
                g2.fill(card);
                // The top row with the shout has a light wash of the result's color and a line under it.
                int headBottom = getComponent(0).getHeight();
                Shape clip = g2.getClip();
                g2.clip(card);
                g2.setColor(Theme.alpha(color, 0.16));
                g2.fillRect(0, 0, getWidth(), headBottom + 2);
                g2.setColor(Theme.alpha(color, 0.9));
                g2.fillRect(0, headBottom + 1, getWidth(), 2);
                g2.setClip(clip);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.6f));
                g2.draw(card);
                g2.dispose();
            }

            /**
             * One reason: a round mark (✗ red or ✓ green), a colored label ("Why D is wrong") and the text.
             */
            private static final class Reason extends JPanel {

                private final boolean right;
                private final JLabel label = new JLabel(" ");
                private final Widgets.Paragraph text = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(15, false),
                        letters(), 2 * ANSWER_WIDTH - 30);

                /**
                 * @param right {@code true} for why the correct answer is right
                 */
                Reason(boolean right) {
                    super(new BorderLayout(12, 0));
                    this.right = right;
                    setOpaque(false);
                    setBorder(BorderFactory.createEmptyBorder(10, 14, 12, 14));
                    JComponent mark = new JComponent() {
                        @Override
                        public Dimension getPreferredSize() {
                            return new Dimension(26, 26);
                        }

                        @Override
                        protected void paintComponent(Graphics g) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            g2.setColor(right ? NEON_GREEN : NEON_RED);
                            g2.fill(new java.awt.geom.Ellipse2D.Double(1, 1, 24, 24));
                            g2.setColor(Theme.Comic.inkColor());
                            g2.setStroke(new BasicStroke(1.8f));
                            g2.draw(new java.awt.geom.Ellipse2D.Double(1, 1, 24, 24));
                            g2.setColor(new Color(0x0B0918));
                            g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                            if (right) {
                                g2.draw(new java.awt.geom.Line2D.Double(7.5, 13.5, 11.5, 17.5));
                                g2.draw(new java.awt.geom.Line2D.Double(11.5, 17.5, 18.5, 8.5));
                            } else {
                                g2.draw(new java.awt.geom.Line2D.Double(8.5, 8.5, 17.5, 17.5));
                                g2.draw(new java.awt.geom.Line2D.Double(17.5, 8.5, 8.5, 17.5));
                            }
                            g2.dispose();
                        }
                    };
                    JPanel markBox = new JPanel(new BorderLayout());
                    markBox.setOpaque(false);
                    markBox.add(mark, BorderLayout.NORTH);
                    label.setFont(Theme.Fonts.baseFont(15, true));
                    label.setForeground(Keys.dark() ? (right ? new Color(0x4ADE80) : new Color(0xFF6B8A))
                            : right ? new Color(0x15803D) : new Color(0xBE123C));
                    JPanel words = new JPanel(new BorderLayout(0, 2));
                    words.setOpaque(false);
                    words.add(label, BorderLayout.NORTH);
                    words.add(text, BorderLayout.CENTER);
                    add(markBox, BorderLayout.LINE_START);
                    add(words, BorderLayout.CENTER);
                }

                /**
                 * @param heading the colored label
                 * @param reason  the text under it
                 */
                void show(String heading, String reason) {
                    label.setText(Assets.Texts.directional(heading));
                    text.setText(reason);
                }
            }
        }
    }

    /**
     * The surprise window (FR-47): the event and what it does; it is applied when OK is pressed.
     */
    public static final class Surprise {

        /**
         * Receives what happens in the surprise window.
         */
        public interface Listener {

            /**
             * OK was pressed (or the window was closed) and the window has closed.
             */
            void surpriseClosed();
        }

        /**
         * Only static methods and helper parts; no objects of this class are created.
         */
        private Surprise() {
        }

        /**
         * Shows a surprise event and waits until OK is pressed (FR-47).
         *
         * @param parent   a component of the game screen
         * @param event    the drawn event
         * @param auto     {@code true} if the computer plays for an absent player: the window closes by itself
         * @param listener is told when the window has closed
         */
        public static void show(Component parent, Game.SurpriseEvent event, boolean auto, Listener listener) {
            show(parent, event, auto, listener, null);
        }

        /**
         * Shows a surprise event of an online match. The window is driven by the room: see {@link Remote}.
         *
         * @param parent   a component of the game screen
         * @param event    the drawn event
         * @param listener is told when the window has closed
         * @param remote   passes the press on OK to the room and closes the window when the room says so
         */
        public static void show(Component parent, Game.SurpriseEvent event, Listener listener, Remote remote) {
            show(parent, event, false, listener, Objects.requireNonNull(remote));
        }

        /**
         * Builds and shows the surprise window, for a match at one computer ({@code remote} is {@code null}) or for
         * an online match.
         */
        /** OK of the surprise window that is open in a match at one computer. */
        private static AbstractButton openOk;

        /**
         * Presses OK of the surprise window that is open, as the player would; used for a phone that is the
         * controller of that player.
         *
         * @return {@code true} if a surprise window was open
         */
        public static boolean pressOk() {
            AbstractButton key = openOk;
            if (key == null) {
                return false;
            }
            key.doClick();
            return true;
        }

        private static void show(Component parent, Game.SurpriseEvent event, boolean auto, Listener listener,
                                 Remote remote) {
            JDialog dialog = dialog(parent, Assets.Texts.get("surprise.heading"));
            JPanel content = new ComicPanel(new GridBagLayout(), Theme.pantherGold());
            GridBagConstraints c = constraints();
            c.anchor = GridBagConstraints.CENTER;
            c.fill = GridBagConstraints.NONE;
            Widgets.Button ok = new Widgets.Button(Assets.Texts.get("common.ok"), Theme.neonPurple(), true);
            content.add(new BurstLabel(Assets.Texts.get("surprise.heading"), Theme.Brand.PINK, 340, 170, 50f), c);
            c.gridy++;
            JLabel chest = new JLabel(Theme.iconOf("tile_surprise", 120));
            ((ComicPanel) content).addRaysBehind(chest);
            content.add(chest, c);
            c.gridy++;
            c.insets = new Insets(8, 0, 4, 0);
            // The sticker: BONUS! EXTRA ROLL and the like.
            String name = event.surprise().name();
            String caption = Assets.Texts.get("pop." + name) + " " + Assets.Texts.surpriseTitle(event.surprise());
            content.add(new CaptionBox(caption), c);
            c.gridy++;
            c.insets = new Insets(12, 0, 14, 0);
            content.add(new Widgets.Paragraph(Assets.Texts.surprise(event), Theme.Fonts.baseFont(17, false),
                        Theme.text(), DIALOG_WIDTH - 80).setCentered(true), c);
            c.gridy++;
            c.insets = new Insets(4, 0, 0, 0);
            content.add(ok, c);
            dialog.getRootPane().setDefaultButton(ok);
            ok.putClientProperty(FocusReader.READ_BY_WINDOW, true);
            // After the move that led here was read.
            boolean mayPress = !auto && (remote == null || remote.mayPress);
            Speech.announceNext(() -> Assets.Texts.surpriseTitle(event.surprise()) + ". " + Assets.Texts.surprise(event)
                    + (mayPress ? "\n" + Assets.Texts.get("read.continue") : ""));
            if (remote != null) {
                // In an online match only the player the surprise is for gets OK; the others see who they wait for.
                Widgets.Paragraph status = statusLine(DIALOG_WIDTH - 80).setCentered(true);
                c.gridy++;
                content.add(status, c);
                ok.setVisible(remote.mayPress);
                ok.addActionListener(e -> remote.onClose.run());
                remote.attach(dialog, answer -> { }, text -> showStatus(dialog, status, text),
                        listener::surpriseClosed);
                open(dialog, content, parent);
                return;
            }
            ok.addActionListener(e -> dialog.dispose());
            // Closing the window counts as OK: the event happens in any case.
            dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            if (auto) {
                runLater(2 * Popups.AUTO_PLAY_DELAY_MILLIS, ok::doClick);
            }
            openOk = ok;
            try {
                open(dialog, content, parent);
            } finally {
                openOk = null;
            }
            listener.surpriseClosed();
        }

        /**
         * The window background in the Panther Ludo style: the game's own aurora background with the blue and pink
         * swooshes and floating icons, comic sunburst rays turning slowly behind the art (the Quiz Master, the chest) and
         * a thick ink frame.
         */
        static final class ComicPanel extends Widgets.Background {

            private final Color accent;
            private JComponent star;

            /**
             * @param layout layout of the content
             * @param accent color of the rays
             */
            ComicPanel(LayoutManager layout, Color accent) {
                super(layout);
                this.accent = accent;
                setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
            }

            /**
             * @param component the art the sunburst rays shine from
             */
            void addRaysBehind(JComponent component) {
                this.star = component;
            }

            @Override
            public void removeNotify() {
                Theme.Motion.unsubscribe(this);
                super.removeNotify();
            }

            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (star != null && star.isShowing()) {
                    Point p = SwingUtilities.convertPoint(star.getParent(), star.getX() + star.getWidth() / 2,
                            star.getY() + star.getHeight() / 2, this);
                    double radius = Math.max(getWidth(), getHeight());
                    double turn = Theme.Motion.secondsSinceStart() * 0.12;
                    int rays = 18;
                    boolean light = Theme.mode() == Theme.Mode.LIGHT;
                    Color[] colors = {Theme.alpha(Theme.Comic.candyColor(accent), light ? 0.22 : 0.18),
                            Theme.alpha(Theme.Brand.PINK, light ? 0.16 : 0.14)};
                    for (int i = 0; i < rays; i++) {
                        double a0 = turn + i * 2 * Math.PI / rays;
                        double a1 = a0 + Math.PI / rays;
                        java.awt.geom.Path2D ray = new java.awt.geom.Path2D.Double();
                        ray.moveTo(p.x, p.y);
                        ray.lineTo(p.x + Math.cos(a0) * radius, p.y + Math.sin(a0) * radius);
                        ray.lineTo(p.x + Math.cos(a1) * radius, p.y + Math.sin(a1) * radius);
                        ray.closePath();
                        g2.setPaint(new RadialGradientPaint(p, (float) radius * 0.7f, new float[]{0f, 1f},
                                new Color[]{colors[i % 2], Theme.alpha(colors[i % 2], 0)}));
                        g2.fill(ray);
                    }
                }
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(4f));
                g2.drawRect(2, 2, getWidth() - 4, getHeight() - 4);
                g2.dispose();
            }
        }
        /**
         * A comic burst with a word in it.
         */
        static final class BurstLabel extends JComponent {

            private final String text;
            private final Color color;
            private final float size;

            /**
             * @param text   the word
             * @param color  fill color
             * @param width  width in pixels
             * @param height height in pixels
             * @param size   font size
             */
            BurstLabel(String text, Color color, int width, int height, float size) {
                this.text = Assets.Texts.directional(text);
                this.color = color;
                this.size = size;
                setPreferredSize(new Dimension(width, height));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Theme.Comic.paintBurst((Graphics2D) g, getWidth() / 2.0 - 3, getHeight() / 2.0 - 4, getWidth() - 14,
                        getHeight() - 16, color, text, size, -0.06);
            }
        }
        /**
         * A white, slightly tilted comic caption box.
         */
        static final class CaptionBox extends JComponent {

            private final String text;
            private final Font font;

            /**
             * @param text the caption
             */
            CaptionBox(String text) {
                this.text = Assets.Texts.directional(text.toUpperCase(Locale.ROOT));
                this.font = Theme.Fonts.comicFont(28f, this.text);
                FontMetrics fm = getFontMetrics(font);
                setPreferredSize(new Dimension(fm.stringWidth(this.text) + 60 + Theme.textSlack(fm, this.text),
                        fm.getHeight() + 28));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.rotate(-0.025, getWidth() / 2.0, getHeight() / 2.0);
                FontMetrics fm = g2.getFontMetrics(font);
                double w = fm.stringWidth(text) + 36;
                double h = fm.getHeight() + 10;
                double x = (getWidth() - w) / 2;
                double y = (getHeight() - h) / 2;
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new Rectangle.Double(x + 5, y + 6, w, h));
                g2.setColor(Theme.Comic.comicPaper());
                g2.fill(new Rectangle.Double(x, y, w, h));
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3f));
                g2.draw(new Rectangle.Double(x, y, w, h));
                g2.setFont(font);
                g2.drawString(text, (float) (x + 18), (float) (y + 5 + fm.getAscent()));
                g2.dispose();
            }
        }
    }

    /**
     * The Rules window (FR-07): a modal window with the scrollable {@link RulesPanel} and a Close button. It is opened
     * from the game screen and from Settings. Because it is modal, {@link #show(Component)} returns only after the
     * window is closed, which lets the game controller pause the turn timer meanwhile (FR-30).
     * <p>The window is 900×620 pixels, so it fits the smallest supported screen of 1280×720 (NFR-01).
     */
    public static final class Rules extends JDialog {

        /** Says whether the tutorial can be started from the Rules window now, or {@code null}. */
        private static java.util.function.BooleanSupplier tutorialStarter;
        /** Starts the tutorial. */
        private static Runnable tutorialStart = () -> { };
        /** Says whether the tutorial was already played to its end. */
        private static java.util.function.BooleanSupplier tutorialDone = () -> false;

        /**
         * Lets the Rules window offer START THE TUTORIAL (round 2), or REVISIT THE TUTORIAL once it was done.
         *
         * @param canStart says whether the tutorial can be started now (not while a game is being played)
         * @param start    starts it
         * @param done     says whether the tutorial was already played to its last step
         */
        public static void offerTutorial(java.util.function.BooleanSupplier canStart, Runnable start,
                                         java.util.function.BooleanSupplier done) {
            tutorialStarter = canStart;
            tutorialStart = start;
            tutorialDone = done;
        }

        /**
         * The stripe colors from one side of the window to the other, for the band along its top.
         */
        private static final class StripeIcon implements Icon {

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g;
                g2.setPaint(new LinearGradientPaint(0, 0, c.getWidth(), 0, new float[]{0f, 0.5f, 1f}, Keys.STRIPE));
                g2.fillRect(x, y, c.getWidth(), getIconHeight());
            }

            @Override
            public int getIconWidth() {
                return 2000;
            }

            @Override
            public int getIconHeight() {
                return 10;
            }
        }

        /**
         * Builds the window: title, scrollable rules and a Close button (Esc also closes).
         */
        private Rules(Window owner, Game.Level level) {
            super(owner, Assets.Texts.get("rules.window"), ModalityType.APPLICATION_MODAL);
            // A pop-up card without the system title bar; Close and Esc close it.
            setUndecorated(true);
            JPanel root = new JPanel(new BorderLayout());
            // The thick ink frame of the cards of the game, and the stripe colors along the top.
            root.setBackground(Decor.face());
            root.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(Theme.Comic.inkColor(), 4),
                    BorderFactory.createMatteBorder(10, 0, 0, 0, new StripeIcon())));

            JPanel header = new JPanel();
            header.setOpaque(false);
            header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
            Widgets.Title title = new Widgets.Title(Assets.Texts.get("rules.title"), 30);
            title.setAlignmentX(Component.CENTER_ALIGNMENT);
            header.add(title);
            // A short stripe line under the title.
            JPanel line = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            line.setOpaque(false);
            line.add(new Keys.Underline(150));
            header.add(line);
            if (level != null) {
                // During a match only the rules of its level are shown, so the window says which level that is.
                JLabel forLevel = new JLabel(Assets.Texts.get("rules.forLevel", Assets.Texts.level(level)));
                forLevel.setFont(Theme.Fonts.BOLD);
                forLevel.setForeground(Theme.questionColor(level));
                forLevel.setAlignmentX(Component.CENTER_ALIGNMENT);
                forLevel.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
                header.add(forLevel);
            }
            root.add(header, BorderLayout.NORTH);

            JScrollPane scroll = new JScrollPane(new RulesPanel(level));
            scroll.setBorder(BorderFactory.createEmptyBorder());
            scroll.getViewport().setBackground(Theme.background());
            scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
            root.add(scroll, BorderLayout.CENTER);

            Keys.Push close = new Keys.Push(Assets.Texts.get("common.close").toUpperCase(Locale.ROOT), Theme.Brand.PURPLE,
                    Theme.Brand.PINK, new Color(0x6D28D9), 20f);
            close.addActionListener(e -> dispose());
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.TRAILING, 14, 6));
            footer.setOpaque(false);
            // The tutorial can be started from here too, while no game is being played (round 2).
            if (tutorialStarter != null && tutorialStarter.getAsBoolean()) {
                String words = tutorialDone.getAsBoolean() ? "tutorial.revisit" : "tutorial.start";
                Keys.Push tutorial = new Keys.Push(Assets.Texts.get(words).toUpperCase(Locale.ROOT),
                        Theme.Brand.LIGHT_PURPLE, Theme.Brand.BLUE, new Color(0x1D4ED8), 20f);
                tutorial.addActionListener(e -> {
                    dispose();
                    tutorialStart.run();
                });
                footer.add(tutorial);
            }
            footer.add(close);
            root.add(footer, BorderLayout.SOUTH);

            // Esc closes the window, like the Close button.
            root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
            root.getActionMap().put("close", new AbstractAction() {

                @Override
                public void actionPerformed(ActionEvent e) {
                    dispose();
                }
            });

            setContentPane(root);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            setSize(new Dimension(900, 620));
            Assets.Texts.applyOrientation(this);
            // Over the game's window, on its monitor; on a small screen the window becomes smaller (the rules scroll).
            Widgets.ScreenFit.placeOver(this, owner);
            getRootPane().setDefaultButton(close);
        }

        /**
         * Opens the Rules window over the given screen and waits until the player closes it.
         *
         * @param parent any component of the window the rules belong to
         */

        public static void show(Component parent) {
            show(parent, null);
        }

        /**
         * Opens the Rules window for one level and waits until the player closes it. Only the rules that apply on that
         * level are shown: on Easy there are no question or surprise squares and no multiplier die, so they are not
         * explained.
         *
         * @param parent any component of the window the rules belong to
         * @param level  the level of the running match, or {@code null} for the rules of every level
         */
        public static void show(Component parent, Game.Level level) {
            // Settings passes the main window itself: it is its own owner, so the rules open on its monitor.
            Rules window = new Rules(Widgets.ScreenFit.windowOf(parent), level);
            Speech.announce(() -> spoken(level));
            window.setVisible(true);
            // Closing the window also ends the reading of the rules.
            if (Speech.isOn()) {
                Speech.stop();
            }
        }

        /**
         * @param level the level of the running match, or {@code null} for the rules of every level
         * @return the rules as they are read aloud
         */
        static String spoken(Game.Level level) {
            List<String> parts = new ArrayList<>(List.of("goal.p1", "goal.p2", "turns.p1"));
            parts.addAll(level == null ? List.of("dice.p1", "dice.p2") : switch (level) {
                case EASY -> List.of("dice.p1");
                case MEDIUM -> List.of("dice.medium");
                case HARD -> List.of("dice.hard");
            });
            parts.addAll(List.of("six.p1", "six.p2", "moving.p1", "moving.p2", "capture.p1", "capture.p2", "block.p1",
                    "block.p2", level == Game.Level.EASY ? "home.easy" : "home.p1", "home.p2"));
            if (level != Game.Level.EASY) {
                parts.addAll(List.of("question.p1", "question.p2", "surprise.p1", "surprise.p2"));
            }
            StringBuilder text = new StringBuilder(Assets.Texts.get("rules.title"));
            for (String part : parts) {
                text.append('\n').append(Assets.Texts.get("rules." + part).replace("&bull;", " "));
            }
            return text.toString();
        }

        /**
         * The content of the Rules window (FR-07): every rule as a short text with a picture beside it, plus a legend of
         * all square types (FR-18). The texts follow the SRS; rules that only apply on Medium and Hard (questions,
         * surprises, the multiplier die) say so.
         * <p>To change a rule text, edit its {@code rules.*} entries in the language files; the constructor only lists
         * the rules in order with the picture to show.
         */
        private static final class RulesPanel extends JPanel implements Scrollable {

            /** Width of the text column, in pixels; HTML labels wrap at this width. */
            private static final int TEXT_WIDTH = 520;
            /**
             * @return where rows start: at the left, or at the right in Hebrew and Arabic
             */
            private static float start() {
                return Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
            }

            /** The level whose rules are shown, or {@code null} for every level. */
            private final Game.Level level;
            /** How many rules have a card so far; it chooses the color of the next band. */
            private int sections;

            /**
             * Builds the whole rules page.
             *
             * @param level the level of the running match, or {@code null} to explain every level
             */
            RulesPanel(Game.Level level) {
                this.level = level;
                setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
                setBackground(Theme.background());
                setOpaque(true);
                setBorder(BorderFactory.createEmptyBorder(22, 22, 18, 22));
                // A level without question and surprise squares: those rules are left out.
                boolean specialSquares = level == null || level.questionSquares() > 0 || level.surpriseSquares() > 0;

                section("goal", RulePicture.Kind.GOAL);
                section("turns", RulePicture.Kind.TURN_ORDER);
                section("dice", RulePicture.Kind.DICE, diceText());
                section("six", RulePicture.Kind.SIX);
                section("moving", RulePicture.Kind.MOVE);
                section("capture", RulePicture.Kind.CAPTURE);
                section("block", RulePicture.Kind.BLOCK);
                section("home", RulePicture.Kind.HOME, homeText());

                RuleCard squares = new RuleCard(Assets.Texts.get("rules.squares"), sections++);
                JPanel holder = new JPanel(new BorderLayout());
                holder.setOpaque(false);
                holder.setBorder(BorderFactory.createEmptyBorder(8, 22, 4, 22));
                holder.add(legend(specialSquares), BorderLayout.CENTER);
                squares.add(holder, BorderLayout.CENTER);
                squares.setAlignmentX(start());
                add(squares);
                add(Box.createVerticalStrut(14));

                if (specialSquares) {
                    section("question", RulePicture.Kind.QUESTION);
                    section("surprise", RulePicture.Kind.SURPRISE);
                }
                section("timer", RulePicture.Kind.TIMER);
            }

            /**
             * @return the dice rule of the shown level, or {@code null} for the text that explains every level
             */
            private String diceText() {
                if (level == null) {
                    return null;
                }
                return switch (level) {
                    case EASY -> Assets.Texts.get("rules.dice.p1");
                    case MEDIUM -> Assets.Texts.get("rules.dice.medium");
                    case HARD -> Assets.Texts.get("rules.dice.hard");
                };
            }

            /**
             * @return the home rule of the shown level, or {@code null} for the text that explains every level
             */
            private String homeText() {
                if (level == null) {
                    return null;
                }
                return switch (level) {
                    case EASY -> Assets.Texts.get("rules.home.easy") + "<br><br>" + Assets.Texts.get("rules.home.p2");
                    case MEDIUM, HARD -> null;
                };
            }

            /**
             * Adds one rule with its usual texts {@code rules.<key>.p1} and {@code rules.<key>.p2}.
             */
            private void section(String key, RulePicture.Kind picture) {
                section(key, picture, null);
            }

            /**
             * Adds one rule: heading on top, picture on the side, text next to it. The texts are
             * {@code rules.<key>.title}, {@code rules.<key>.p1} and {@code rules.<key>.p2} in the language files; simple
             * HTML such as {@code <b>} and {@code <br>} is allowed in them. While a match runs, the heading of a rule
             * that only some levels have leaves out the "(Medium and Hard)" note ({@code rules.<key>.titleShort}).
             *
             * @param key     name of the rule in the language files
             * @param picture drawing that illustrates it
             * @param body    the text to show instead of the usual two paragraphs, or {@code null}
             */
            private void section(String key, RulePicture.Kind picture, String body) {
                String shortTitle = "rules." + key + ".titleShort";
                String title = Assets.Texts.get(level != null && Assets.Texts.contains(shortTitle) ? shortTitle
                        : "rules." + key + ".title");
                JPanel row = new JPanel(new BorderLayout(18, 0));
                row.setOpaque(false);
                row.setAlignmentX(start());
                row.setBorder(BorderFactory.createEmptyBorder(6, 22, 0, 26));
                JPanel pictureHolder = new JPanel(new BorderLayout());
                pictureHolder.setOpaque(false);
                pictureHolder.add(new RulePicture(picture, level), BorderLayout.NORTH);
                row.add(pictureHolder, BorderLayout.LINE_START);
                row.add(text(body != null ? body : Assets.Texts.get("rules." + key + ".p1") + "<br><br>"
                                + Assets.Texts.get("rules." + key + ".p2")), BorderLayout.CENTER);
                // Every rule on its own card, under a band in blue, yellow or pink, one after the other.
                RuleCard card = new RuleCard(title, sections++);
                card.add(row, BorderLayout.CENTER);
                card.setAlignmentX(start());
                add(card);
                add(Box.createVerticalStrut(14));
            }

            /**
             * The card of one rule: white with an ink frame and a hard shadow, and a band across its top in blue,
             * yellow or pink with the title in white comic letters.
             */
            private static final class RuleCard extends JPanel {
                /** Height of the band with the title. */
                private static final int BAND = 46;
                /** The two colors of each band, in turn. */
                private static final Color[][] BANDS = {{new Color(0x38D5F8), new Color(0x0EA5E9)},
                        {new Color(0xFFD23F), new Color(0xF59E0B)}, {new Color(0xFF7AC0), new Color(0xEC4899)}};
                private final Color[] band;
                /**
                 * @param title the title of the rule
                 * @param index the place of the rule on the page; it chooses the color of the band
                 */
                RuleCard(String title, int index) {
                    super(new BorderLayout(0, 8));
                    band = BANDS[index % BANDS.length];
                    setOpaque(false);
                    setBorder(BorderFactory.createEmptyBorder(0, 0, 18, 0));
                    String words = title.toUpperCase(Locale.ROOT);
                    JComponent heading = new JComponent() {
                        @Override
                        protected void paintComponent(Graphics g) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                            Font f = Theme.Fonts.comicFont(25f, words);
                            FontMetrics fm = g2.getFontMetrics(f);
                            Theme.Comic.outlinedText(g2, words, f, (getWidth() - 6) / 2.0,
                                    (BAND + fm.getAscent() - fm.getDescent()) / 2.0 + 1, Color.WHITE, 4f);
                            g2.dispose();
                        }
                    };
                    heading.setPreferredSize(new Dimension(10, BAND + 2));
                    add(heading, BorderLayout.NORTH);
                }

                @Override
                protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    double w = getWidth() - 8;
                    double h = getHeight() - 8;
                    RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, w, h, 20, 20);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.fill(new RoundRectangle2D.Double(6, 7, w, h, 20, 20));
                    g2.setColor(Decor.face());
                    g2.fill(face);
                    Shape clip = g2.getClip();
                    g2.clip(face);
                    g2.setPaint(new GradientPaint(0, 0, band[0], (float) w, 0, band[1]));
                    g2.fill(new java.awt.geom.Rectangle2D.Double(1.5, 1.5, w, BAND));
                    g2.setColor(Theme.Comic.inkColor());
                    g2.fill(new java.awt.geom.Rectangle2D.Double(1.5, 1.5 + BAND, w, 2.5));
                    g2.setClip(clip);
                    g2.setColor(Theme.Comic.inkColor());
                    g2.setStroke(new BasicStroke(2.6f));
                    g2.draw(face);
                    g2.dispose();
                }
            }

            /**
             * Legend of the square types with their icons (FR-18), in two columns.
             *
             * @param specialSquares {@code false} on Easy, whose board has no question or surprise squares
             */
            private JComponent legend(boolean specialSquares) {
                List<Square.Type> types = new ArrayList<>(List.of(Square.Type.REGULAR, Square.Type.START, Square.Type.STAR,
                        Square.Type.ARROW, Square.Type.HOME_LANE, Square.Type.FINISH));
                if (specialSquares) {
                    types.add(Square.Type.QUESTION);
                    types.add(Square.Type.SURPRISE);
                }
                JPanel grid = new JPanel(new CenteredRows(4, 12));
                grid.setOpaque(false);
                grid.setAlignmentX(start());
                for (Square.Type type : types) {
                    grid.add(legendCard(type));
                }
                grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
                return grid;
            }

            /**
             * Rows of equal cards, a fixed number in a row, in reading order. A last row with fewer cards stands
             * in the middle, so two cards under four are not left at one side.
             */
            private static final class CenteredRows implements LayoutManager {

                private final int inRow;
                private final int gap;

                CenteredRows(int inRow, int gap) {
                    this.inRow = inRow;
                    this.gap = gap;
                }

                @Override
                public void addLayoutComponent(String name, Component part) {
                }

                @Override
                public void removeLayoutComponent(Component part) {
                }

                private Dimension cell(Container parent) {
                    int wide = 0;
                    int high = 0;
                    for (Component part : parent.getComponents()) {
                        Dimension size = part.getPreferredSize();
                        wide = Math.max(wide, size.width);
                        high = Math.max(high, size.height);
                    }
                    return new Dimension(wide, high);
                }

                @Override
                public Dimension preferredLayoutSize(Container parent) {
                    Dimension cell = cell(parent);
                    int count = parent.getComponentCount();
                    int rows = (count + inRow - 1) / inRow;
                    int columns = Math.min(inRow, Math.max(1, count));
                    Insets in = parent.getInsets();
                    return new Dimension(in.left + in.right + columns * cell.width + (columns - 1) * gap,
                            in.top + in.bottom + rows * cell.height + Math.max(0, rows - 1) * gap);
                }

                @Override
                public Dimension minimumLayoutSize(Container parent) {
                    return preferredLayoutSize(parent);
                }

                @Override
                public void layoutContainer(Container parent) {
                    int count = parent.getComponentCount();
                    if (count == 0) {
                        return;
                    }
                    Insets in = parent.getInsets();
                    int room = parent.getWidth() - in.left - in.right;
                    int rows = (count + inRow - 1) / inRow;
                    // The cards share the width as in a grid of full rows.
                    int wide = (room - (inRow - 1) * gap) / inRow;
                    int high = (parent.getHeight() - in.top - in.bottom - (rows - 1) * gap) / rows;
                    boolean ltr = parent.getComponentOrientation().isLeftToRight();
                    for (int i = 0; i < count; i++) {
                        int row = i / inRow;
                        int inThisRow = Math.min(inRow, count - row * inRow);
                        int rowWide = inThisRow * wide + (inThisRow - 1) * gap;
                        int from = in.left + (room - rowWide) / 2;
                        int place = i % inRow;
                        int x = ltr ? from + place * (wide + gap) : from + rowWide - wide - place * (wide + gap);
                        parent.getComponent(i).setBounds(x, in.top + row * (high + gap), wide, high);
                    }
                }
            }

            /**
             * @param type a kind of square
             * @return the color of its small card: the color the square has on the board, and blue for the two squares
             *         that take the color of a player
             */
            private static Color legendColor(Square.Type type) {
                return switch (type) {
                    case START -> new Color(0x34D399);
                    case STAR -> new Color(0xFFD23F);
                    case ARROW -> RulePicture.SquareIcon.ARROW_SAMPLE;
                    case HOME_LANE -> RulePicture.SquareIcon.LANE_SAMPLE;
                    case FINISH -> new Color(0xF97316);
                    case QUESTION -> new Color(0xFACC15);
                    case SURPRISE -> new Color(0xFF4FB8);
                    default -> new Color(0x8B5CF6);
                };
            }

            /**
             * One legend entry as a small card, built like a card of the shop: the name on a band in the color of the
             * square, the square big in the middle, and its meaning under it, from {@code rules.legend.<TYPE>} in
             * the language files.
             */
            private static JComponent legendCard(Square.Type type) {
                Color tone = legendColor(type);
                PlayerParts.BandBox card = new PlayerParts.BandBox(Assets.Texts.get("rules.legend." + type.name()), tone,
                        Theme.mix(tone, Color.BLACK, 0.25));
                JPanel inside = new JPanel();
                inside.setOpaque(false);
                inside.setLayout(new BoxLayout(inside, BoxLayout.Y_AXIS));
                Icon small = new RulePicture.SquareIcon(type);
                double times = 1.9;
                JLabel picture = new JLabel(new Icon() {
                    @Override
                    public void paintIcon(Component c, Graphics g, int x, int y) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        g2.translate(x, y);
                        g2.scale(times, times);
                        small.paintIcon(c, g2, 0, 0);
                        g2.dispose();
                    }

                    @Override
                    public int getIconWidth() {
                        return (int) Math.round(small.getIconWidth() * times);
                    }

                    @Override
                    public int getIconHeight() {
                        return (int) Math.round(small.getIconHeight() * times);
                    }
                });
                picture.setAlignmentX(Component.CENTER_ALIGNMENT);
                inside.add(Box.createVerticalStrut(8));
                inside.add(picture);
                inside.add(Box.createVerticalStrut(8));
                JLabel words = new JLabel("<html><div style='text-align:center;width:118px'>"
                        + Assets.Texts.get("rules.legend." + type.name() + ".meaning") + "</div></html>");
                words.setFont(Theme.Fonts.baseFont(12.5f, true));
                words.setForeground(Theme.text());
                words.setAlignmentX(Component.CENTER_ALIGNMENT);
                inside.add(words);
                inside.add(Box.createVerticalGlue());
                card.add(inside, BorderLayout.CENTER);
                card.setPreferredSize(new Dimension(190, 204));
                return card;
            }

            /**
             * A section heading.
             */
            private static JLabel heading(String value) {
                JLabel label = new JLabel(value);
                label.setFont(Theme.Fonts.HEADING);
                label.setForeground(Theme.neonCyan());
                label.setAlignmentX(start());
                // A little room on the right: bold text can be a pixel wider than measured, which would clip the last
                // letter.
                label.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 6));
                return label;
            }

            /**
             * A paragraph that wraps at the text-column width.
             */
            private JComponent text(String html) {
                return new Widgets.Paragraph(html, Theme.Fonts.BASE, Theme.text(), TEXT_WIDTH);
            }

            // ------------------------------------------------------------------ Scrollable: scroll vertically only

            @Override
            public Dimension getPreferredScrollableViewportSize() {
                return getPreferredSize();
            }

            @Override
            public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
                return 24;
            }

            @Override
            public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
                return Math.max(24, visibleRect.height - 48);
            }

            @Override
            public boolean getScrollableTracksViewportWidth() {
                return true;
            }

            @Override
            public boolean getScrollableTracksViewportHeight() {
                return false;
            }
        }

        /**
         * A small drawing that explains one rule in the Rules window (FR-07). Every picture is painted with Java 2D from
         * the
         * same panther pieces and square styles as the real board, so it always matches the current dark or light theme and
         * needs no image files.
         * <p>Each {@link Kind} has its own {@code paint...} method below. Coordinates are in pixels inside a
         * {@value #WIDTH}×{@value #HEIGHT} box.
         */
        private static final class RulePicture extends JComponent {

            /** Width of every picture in pixels. */
            static final int WIDTH = 240;
            /** Height of every picture in pixels. */
            static final int HEIGHT = 130;
            /** The pictures are drawn a fifth larger than their drawing size. */
            private static final double SCALE = 1.2;

            /** Sample player colors used in the pictures. */
            private static final Player.Color GREEN = Player.Color.PRESETS.get(0);
            private static final Player.Color YELLOW = Player.Color.PRESETS.get(1);
            private static final Player.Color BLUE = Player.Color.PRESETS.get(2);
            private static final Player.Color RED = Player.Color.PRESETS.get(3);

            /** Size of one board square in the pictures. */
            private static final double TILE = 30;

            /**
             * The rule a picture explains.
             */
            enum Kind {
                /** Castle → track → center: bring all four panthers home. */
                GOAL,
                /** Four corners with a clockwise arrow. */
                TURN_ORDER,
                /** Step die and multiplier die with the step formula. */
                DICE,
                /** A 6 lets a panther leave the castle onto its start square. */
                SIX,
                /** A panther moves forward by the roll. */
                MOVE,
                /** Landing on a lone opponent sends it back to its castle. */
                CAPTURE,
                /** Two panthers on one square stop an opponent. */
                BLOCK,
                /** Own arrow → home lane → center, exact roll needed. */
                HOME,
                /** A question card with four answers. */
                QUESTION,
                /** A surprise square bursting. */
                SURPRISE,
                /** The countdown ring of the inactivity timer. */
                TIMER
            }

            private final Kind kind;
            /** The level whose rules are shown, or {@code null} for every level. */
            private final Game.Level level;

            /**
             * @param kind  which rule to draw
             * @param level the level whose rules are shown, or {@code null} for every level
             */
            RulePicture(Kind kind, Game.Level level) {
                this.kind = kind;
                this.level = level;
                setOpaque(false);
                Dimension size = new Dimension((int) (WIDTH * SCALE), (int) (HEIGHT * SCALE));
                setPreferredSize(size);
                setMinimumSize(size);
                setMaximumSize(size);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g2.scale(SCALE, SCALE);
                // A light comic card behind every picture, with faint violet dots, an ink frame and a hard shadow.
                RoundRectangle2D card = new RoundRectangle2D.Double(1.5, 1.5, WIDTH - 6, HEIGHT - 6, 18, 18);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(4.5, 4.5, WIDTH - 6, HEIGHT - 6, 18, 18));
                g2.setPaint(new GradientPaint(0, 0, new Color(0xFFF7FC), WIDTH, HEIGHT, new Color(0xEEF9FF)));
                g2.fill(card);
                Shape clip = g2.getClip();
                g2.clip(card);
                for (double yy = 8; yy < HEIGHT; yy += 11) {
                    for (double xx = 8 + (yy % 22 == 8 ? 0 : 5.5); xx < WIDTH; xx += 11) {
                        g2.setColor(new Color(124, 58, 237, 18));
                        g2.fill(new Ellipse2D.Double(xx - 1.4, yy - 1.4, 2.8, 2.8));
                    }
                }
                g2.setClip(clip);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(card);
                switch (kind) {
                    case GOAL -> paintGoal(g2);
                    case TURN_ORDER -> paintTurnOrder(g2);
                    case DICE -> paintDice(g2);
                    case SIX -> paintSix(g2);
                    case MOVE -> paintMove(g2);
                    case CAPTURE -> paintCapture(g2);
                    case BLOCK -> paintBlock(g2);
                    case HOME -> paintHome(g2);
                    case QUESTION -> paintQuestion(g2);
                    case SURPRISE -> paintSurprise(g2);
                    case TIMER -> paintTimer(g2);
                }
                g2.dispose();
            }

            // ------------------------------------------------------------------ one method per picture

            /**
             * Castle with panthers, a few squares and the golden center.
             */
            private void paintGoal(Graphics2D g2) {
                castle(g2, 14, 30, 62, 62, GREEN, 3);
                for (int i = 0; i < 3; i++) {
                    tile(g2, 86 + i * TILE, 50, Theme.surfaceHighlight());
                }
                // The center of the board: four colored triangles meeting in the middle.
                double cx = 206;
                double cy = 65;
                double r = 26;
                Player.Color[] corners = {GREEN, YELLOW, BLUE, RED};
                for (int i = 0; i < 4; i++) {
                    Path2D triangle = new Path2D.Double();
                    triangle.moveTo(cx, cy);
                    triangle.lineTo(cx + r * Math.cos(Math.PI / 4 + i * Math.PI / 2 + Math.PI),
                            cy + r * Math.sin(Math.PI / 4 + i * Math.PI / 2 + Math.PI));
                    triangle.lineTo(cx + r * Math.cos(Math.PI / 4 + (i + 1) * Math.PI / 2 + Math.PI),
                            cy + r * Math.sin(Math.PI / 4 + (i + 1) * Math.PI / 2 + Math.PI));
                    triangle.closePath();
                    g2.setColor(Theme.mix(Theme.neonOf(corners[i]), Theme.deepBackground(), 0.6));
                    g2.fill(triangle);
                }
                Theme.Glow.paintHalo(g2, cx, cy, 20, Theme.pantherGold(), 0.8);
                piece(g2, cx, cy - 2, 24, GREEN);
                curvedArrow(g2, 46, 26, cx, 34, -26, Theme.pantherGold());
            }

            /**
             * One panther in each corner, numbered in clockwise order.
             */
            private void paintTurnOrder(Graphics2D g2) {
                double cx = WIDTH / 2.0;
                double cy = HEIGHT / 2.0;
                // A ring of arrows going clockwise.
                g2.setColor(Theme.alpha(Theme.neonCyan(), 0.8));
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 4; i++) {
                    double start = 90 - i * 90 - 18;
                    g2.draw(new Arc2D.Double(cx - 34, cy - 34, 68, 68, start, -54, Arc2D.OPEN));
                    double end = Math.toRadians(start - 54);
                    arrowHead(g2, cx + 34 * Math.cos(end), cy - 34 * Math.sin(end), end - Math.PI / 2,
                            Theme.neonCyan());
                }
                // One panther in each corner, in clockwise seat order starting top-left.
                piece(g2, cx - 76, cy - 34, 34, GREEN);
                piece(g2, cx + 76, cy - 34, 34, YELLOW);
                piece(g2, cx + 76, cy + 32, 34, BLUE);
                piece(g2, cx - 76, cy + 32, 34, RED);
                label(g2, "1", cx - 100, cy - 44, Theme.text());
                label(g2, "2", cx + 100, cy - 44, Theme.text());
                label(g2, "3", cx + 100, cy + 22, Theme.text());
                label(g2, "4", cx - 100, cy + 22, Theme.text());
            }

            /**
             * Step die × multiplier die with the worked formula.
             */
            private void paintDice(Graphics2D g2) {
                if (level != null && !level.hasMultiplierDie()) {
                    // Only the step die, its number is the number of steps.
                    die(g2, 16, 24, 44, 4, Theme.neonPurple());
                    label(g2, Assets.Texts.get("rules.pic.fourSteps"), 76, 52, Theme.pantherGold());
                    smallText(g2, Assets.Texts.get("rules.pic.easyDice"), 16, 100);
                    return;
                }
                die(g2, 16, 24, 44, 4, Theme.neonPurple());
                label(g2, "×", 68, 52, Theme.text());
                numberDie(g2, 84, 24, 44, "3");
                label(g2, "4 × (3 − 1)", 140, 42, Theme.text());
                label(g2, Assets.Texts.get("rules.pic.eightSteps"), 140, 66, Theme.pantherGold());
                if (level == null) {
                    smallText(g2, Assets.Texts.get("rules.pic.easyDice"), 16, 100);
                }
                smallText(g2, Assets.Texts.get("rules.pic.otherDice"), 16, 118);
            }

            /**
             * A 6 brings a panther from the castle onto its start square.
             */
            private void paintSix(Graphics2D g2) {
                die(g2, 14, 14, 40, 6, Theme.neonPurple());
                castle(g2, 14, 62, 56, 56, GREEN, 1);
                tile(g2, 92, 74, Theme.mix(Theme.neonOf(GREEN), Theme.surfaceHighlight(), 0.38));
                centeredText(g2, "#", 92 + TILE / 2, 74 + TILE / 2);
                piece(g2, 92 + TILE / 2, 74 + TILE / 2 - 4, 26, GREEN);
                curvedArrow(g2, 52, 74, 96, 76, -22, Theme.pantherGold());
                label(g2, Assets.Texts.get("rules.pic.plusRoll"), 150, 40, Theme.pantherGold());
                smallText(g2, Assets.Texts.get("rules.pic.thirdSix"), 136, 100);
                smallText(g2, Assets.Texts.get("rules.pic.cancelled"), 136, 116);
            }

            /**
             * A panther moves four squares for a roll of 4.
             */
            private void paintMove(Graphics2D g2) {
                double y = 70;
                for (int i = 0; i < 6; i++) {
                    tile(g2, 20 + i * (TILE + 4), y, Theme.surfaceHighlight());
                }
                die(g2, 96, 12, 34, 4, Theme.neonPurple());
                // Ghost of the start position, real panther after four steps.
                ghost(g2, 20 + TILE / 2, y + TILE / 2 - 4, 26, BLUE);
                piece(g2, 20 + 4 * (TILE + 4) + TILE / 2, y + TILE / 2 - 4, 26, BLUE);
                curvedArrow(g2, 20 + TILE / 2, y - 2, 20 + 4 * (TILE + 4) + TILE / 2, y - 2, -24, Theme.neonCyan());
                smallText(g2, "1   2   3   4", 62, 120);
            }

            /**
             * A green panther lands on a red one, which flies back to its castle.
             */
            private void paintCapture(Graphics2D g2) {
                double y = 78;
                for (int i = 0; i < 4; i++) {
                    tile(g2, 14 + i * (TILE + 4), y, Theme.surfaceHighlight());
                }
                castle(g2, 176, 14, 50, 50, RED, 1);
                ghost(g2, 14 + TILE / 2, y + TILE / 2 - 4, 26, GREEN);
                piece(g2, 14 + 3 * (TILE + 4) + TILE / 2, y + TILE / 2 - 4, 26, GREEN);
                curvedArrow(g2, 14 + TILE / 2, y - 2, 14 + 3 * (TILE + 4) + TILE / 2 - 6, y - 4, -22, Theme.neonCyan());
                // The captured red panther flies back to its castle.
                curvedArrow(g2, 14 + 3 * (TILE + 4) + TILE / 2 + 10, y + 4, 182, 54, -20, Theme.error());
            }

            /**
             * Two blue panthers form a block; the red panther must stop before it.
             */
            private void paintBlock(Graphics2D g2) {
                double y = 74;
                for (int i = 0; i < 5; i++) {
                    tile(g2, 18 + i * (TILE + 12), y, Theme.surfaceHighlight());
                }
                double blockX = 18 + 3 * (TILE + 12) + TILE / 2;
                piece(g2, blockX - 5, y + TILE / 2 - 8, 24, BLUE);
                piece(g2, blockX + 5, y + TILE / 2 - 2, 24, BLUE);
                piece(g2, 18 + TILE / 2, y + TILE / 2 - 4, 26, RED);
                curvedArrow(g2, 18 + TILE / 2, y - 2, blockX - 26, y - 2, -24, Theme.neonCyan());
                cross(g2, blockX, y - 24, 9);
                smallText(g2, Assets.Texts.get("rules.pic.block"), 18, 122);
            }

            /**
             * A panther in its home lane needs exactly 2 to reach the center.
             */
            private void paintHome(Graphics2D g2) {
                double y = 50;
                Color lane = Theme.laneColor(Theme.colorOf(GREEN));
                tile(g2, 12, y, Theme.mix(Theme.neonOf(GREEN), Theme.surfaceHighlight(), 0.28));
                arrowHead(g2, 12 + TILE / 2 + 7, y + TILE / 2, 0, Theme.neonOf(GREEN));
                for (int i = 0; i < 5; i++) {
                    tile(g2, 12 + (i + 1) * (TILE + 2), y, lane);
                }
                double homeX = 12 + 6 * (TILE + 2) + TILE / 2;
                Theme.Glow.paintHalo(g2, homeX, y + TILE / 2, 22, Theme.pantherGold(), 0.8);
                g2.setColor(Theme.pantherGold());
                g2.fill(new Ellipse2D.Double(homeX - 6, y + TILE / 2 - 6, 12, 12));
                double pieceX = 12 + 4 * (TILE + 2) + TILE / 2;
                piece(g2, pieceX, y + TILE / 2 - 4, 26, GREEN);
                curvedArrow(g2, pieceX, y - 2, homeX, y - 2, -18, Theme.pantherGold());
                die(g2, pieceX + 4, 92, 26, 2, Theme.pantherGold());
                smallText(g2, Assets.Texts.get("rules.pic.exactly"), 64, 110);
            }

            /**
             * A question square with a four-answer card.
             */
            private void paintQuestion(Graphics2D g2) {
                // The same question tile as on the board (here in the medium-question color).
                BoardPanel.BoardArt.NeonTiles.paint(g2, BoardPanel.BoardArt.NeonTiles.Kind.QUESTION, 18 + TILE / 2,
                        50 + TILE / 2, TILE + 4, Theme.questionColor(Game.Level.MEDIUM));
                RoundRectangle2D card = new RoundRectangle2D.Double(66, 10, 160, 86, 14, 14);
                g2.setColor(Theme.surface());
                g2.fill(card);
                Theme.Glow.paintGlowStroke(g2, card, Theme.neonCyan(), 1.4f, 0.4);
                smallText(g2, Assets.Texts.get("rules.pic.question"), 78, 30);
                String[] answers = {"A", "B", "C", "D"};
                for (int i = 0; i < 4; i++) {
                    double x = 78 + (i % 2) * 72;
                    double y = 40 + (i / 2) * 26;
                    RoundRectangle2D option = new RoundRectangle2D.Double(x, y, 64, 20, 10, 10);
                    g2.setColor(i == 1 ? Theme.alpha(Theme.neonOf(GREEN), 0.35) : Theme.surfaceHighlight());
                    g2.fill(option);
                    smallText(g2, answers[i], x + 28, y + 15);
                }
                smallText(g2, Assets.Texts.get("rules.pic.rightWrong"), 66, 116);
            }

            /**
             * A surprise square bursting with light.
             */
            private void paintSurprise(Graphics2D g2) {
                double cx = WIDTH / 2.0;
                double cy = HEIGHT / 2.0 - 4;
                // Rays bursting out of the "!" square.
                g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Color[] rays = {Theme.pantherGold(), Theme.neonPurple(), Theme.neonCyan()};
                for (int i = 0; i < 12; i++) {
                    double a = i * Math.PI / 6;
                    g2.setColor(rays[i % rays.length]);
                    g2.draw(new Line2D.Double(cx + 26 * Math.cos(a), cy + 26 * Math.sin(a),
                            cx + (i % 2 == 0 ? 46 : 38) * Math.cos(a), cy + (i % 2 == 0 ? 46 : 38) * Math.sin(a)));
                }
                // The same gift tile as on the board.
                BoardPanel.BoardArt.NeonTiles.paint(g2, BoardPanel.BoardArt.NeonTiles.Kind.SURPRISE, cx, cy, TILE + 6, null);
                smallText(g2, Assets.Texts.get("rules.pic.events"), cx - 70, 122);
            }

            /**
             * The countdown ring and the two timer limits.
             */
            private void paintTimer(Graphics2D g2) {
                double cx = 70;
                double cy = 62;
                double r = 38;
                g2.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.setColor(Theme.alpha(Theme.warning(), 0.2));
                g2.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
                Theme.Glow.paintGlowStroke(g2, new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 90, 360 * 0.6, Arc2D.OPEN),
                        Theme.warning(), 6f, 0.6);
                Theme.Panther.paintAvatar(g2, cx, cy, 48, Theme.colorOf(BLUE), 0.2);
                smallText(g2, "0:18", cx - 14, cy + r + 20);
                label(g2, Assets.Texts.get("rules.pic.idle30"), 130, 48, Theme.warning());
                smallText(g2, Assets.Texts.get("rules.pic.countdown"), 130, 66);
                label(g2, Assets.Texts.get("rules.pic.idle60"), 130, 92, Theme.error());
                smallText(g2, Assets.Texts.get("rules.pic.computer"), 130, 110);
            }

            // ------------------------------------------------------------------ drawing helpers

            /**
             * One board square with its top-left corner at (x, y).
             */
            private static void tile(Graphics2D g2, double x, double y, Color fill) {
                RoundRectangle2D square = new RoundRectangle2D.Double(x, y, TILE, TILE, 7, 7);
                g2.setColor(fill.equals(Theme.surfaceHighlight()) ? Color.WHITE : fill);
                g2.fill(square);
                g2.setStroke(new BasicStroke(1.8f));
                g2.setColor(Theme.Comic.inkColor());
                g2.draw(square);
            }

            /**
             * A castle in a player's color with some panthers still inside.
             */
            private static void castle(Graphics2D g2, double x, double y, double w, double h, Player.Color color,
                                           int pieces) {
                RoundRectangle2D box = new RoundRectangle2D.Double(x, y, w, h, 14, 14);
                g2.setColor(Theme.Comic.inkColor());
                g2.fill(new RoundRectangle2D.Double(x + 2.5, y + 3, w, h, 14, 14));
                g2.setColor(Theme.mix(Theme.colorOf(color), Color.WHITE, 0.55));
                g2.fill(box);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
                for (int i = 0; i < pieces; i++) {
                    double px = x + w / 2 + (pieces == 1 ? 0 : (i % 2 == 0 ? -w / 4.5 : w / 4.5));
                    double py = y + h / 2 + (pieces <= 2 ? 0 : (i < 2 ? -h / 5 : h / 5));
                    piece(g2, px, py - 2, Math.min(w, h) * (pieces == 1 ? 0.5 : 0.36), color);
                }
            }

            /**
             * The same 3D panther piece as on the board.
             */
            private static void piece(Graphics2D g2, double cx, double cy, double size, Player.Color color) {
                Theme.Panther.paintFigure(g2, cx, cy + size * 0.42, size * 0.85, Theme.colorOf(color), 1);
            }

            /**
             * A faded panther showing where a piece was before it moved.
             */
            private static void ghost(Graphics2D g2, double cx, double cy, double size, Player.Color color) {
                Graphics2D faded = (Graphics2D) g2.create();
                faded.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.35f));
                piece(faded, cx, cy, size, color);
                faded.dispose();
            }

            /**
             * A step die showing {@code value} pips.
             */
            private static void die(Graphics2D g2, double x, double y, double size, int value, Color accent) {
                RoundRectangle2D face = new RoundRectangle2D.Double(x, y, size, size, size * 0.27, size * 0.27);
                comicFace(g2, face, new Color(0x7C3AED));
                int[][] pips = {{}, {4}, {0, 8}, {0, 4, 8}, {0, 2, 6, 8}, {0, 2, 4, 6, 8}, {0, 2, 3, 5, 6, 8}};
                double pip = size / 6.5;
                g2.setColor(Theme.Comic.inkColor());
                for (int cell : pips[value]) {
                    double px = x + size / 6.0 + (cell % 3) * (size / 3.0);
                    double py = y + size / 6.0 + (cell / 3) * (size / 3.0);
                    g2.fill(new Ellipse2D.Double(px - pip / 2, py - pip / 2, pip, pip));
                }
            }

            /**
             * The Boost / UltraBoost die, which shows a number instead of pips.
             */
            private static void numberDie(Graphics2D g2, double x, double y, double size, String value) {
                RoundRectangle2D face = new RoundRectangle2D.Double(x, y, size, size, size * 0.27, size * 0.27);
                comicFace(g2, face, new Color(0xD97706));
                g2.setFont(Theme.Fonts.comicFont((float) (size * 0.6), value));
                g2.setColor(Theme.Comic.inkColor());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(value, (float) (x + (size - fm.stringWidth(value)) / 2),
                        (float) (y + (size + fm.getAscent() - fm.getDescent()) / 2));
            }

            /**
             * A white die face raised on a colored side, with an ink outline.
             */
            private static void comicFace(Graphics2D g2, RoundRectangle2D face, Color side) {
                RoundRectangle2D under = new RoundRectangle2D.Double(face.getX(), face.getY() + 4, face.getWidth(),
                        face.getHeight(), face.getArcWidth(), face.getArcHeight());
                g2.setColor(side);
                g2.fill(under);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(under);
                g2.setColor(Color.WHITE);
                g2.fill(face);
                g2.setColor(Theme.Comic.inkColor());
                g2.draw(face);
            }

            /**
             * A dashed curved arrow from (x1, y1) to (x2, y2); a negative {@code bend} bows it upwards.
             */
            private static void curvedArrow(Graphics2D g2, double x1, double y1, double x2, double y2, double bend,
                                            Color color) {
                double mx = (x1 + x2) / 2;
                double my = (y1 + y2) / 2 + bend;
                Path2D curve = new Path2D.Double();
                curve.moveTo(x1, y1);
                curve.quadTo(mx, my, x2, y2);
                // An ink dashed line with the colored one on it.
                float[] dashes = {7f, 6f};
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, dashes, 0f));
                g2.draw(curve);
                Color light = Theme.mix(color, Color.WHITE, 0.15);
                g2.setColor(light);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, dashes, 0f));
                g2.draw(curve);
                // The tip points along the last part of the curve.
                arrowHead(g2, x2, y2, Math.atan2(y2 - my, x2 - mx), light);
            }

            /**
             * A filled triangular arrow tip at (x, y) pointing in direction {@code angle} (radians, 0 = right).
             */
            private static void arrowHead(Graphics2D g2, double x, double y, double angle, Color color) {
                double size = 8;
                Polygon tip = new Polygon();
                tip.addPoint((int) Math.round(x + size * Math.cos(angle)), (int) Math.round(y + size * Math.sin(angle)));
                tip.addPoint((int) Math.round(x + size * Math.cos(angle + 2.4)),
                        (int) Math.round(y + size * Math.sin(angle + 2.4)));
                tip.addPoint((int) Math.round(x + size * Math.cos(angle - 2.4)),
                        (int) Math.round(y + size * Math.sin(angle - 2.4)));
                g2.setColor(color);
                g2.fill(tip);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(tip);
            }

            /**
             * A red "not allowed" cross.
             */
            private static void cross(Graphics2D g2, double cx, double cy, double r) {
                g2.setColor(Theme.error());
                g2.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.draw(new Line2D.Double(cx - r, cy - r, cx + r, cy + r));
                g2.draw(new Line2D.Double(cx - r, cy + r, cx + r, cy - r));
            }

            /**
             * Comic text with an ink outline and its baseline at (x, y); text in the color of the screen's text is white.
             */
            private static void label(Graphics2D g2, String text, double x, double y, Color color) {
                Font f = Theme.Fonts.comicFont(19f, text);
                FontMetrics fm = g2.getFontMetrics(f);
                Color fill = color.equals(Theme.text()) ? Color.WHITE : color;
                Theme.Comic.outlinedText(g2, text, f, x + fm.stringWidth(text) / 2.0, y, fill, 3.2f);
            }

            /**
             * Small caption text (12 pt, NFR-03) with its baseline at (x, y).
             */
            private static void smallText(Graphics2D g2, String text, double x, double y) {
                g2.setFont(Theme.Fonts.baseFont(12, true));
                g2.setColor(Theme.Comic.inkColor());
                g2.drawString(text, (float) x, (float) y);
            }

            /**
             * Bold square symbol such as "#", "?" or "!" centered on (cx, cy).
             */
            private static void centeredText(Graphics2D g2, String text, double cx, double cy) {
                g2.setFont(Theme.Fonts.baseFont(16, true));
                g2.setColor(Theme.text());
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(text, (float) (cx - fm.stringWidth(text) / 2.0),
                        (float) (cy + (fm.getAscent() - fm.getDescent()) / 2.0));
            }

            /**
             * One square of the board as a small icon, for the legend in the Rules window (FR-18). It copies the look of
             * {@code BoardPanel.BoardBackgroundPainter} so players recognize the squares: "#" for start, a gold star, a
             * colored arrow, the
             * colored home lane, the golden center, "?" for questions and "!" for surprises.
             */
            static final class SquareIcon implements Icon {

                private static final int SIZE = 34;
                /** Color used for the start square in the legend. */
                private static final Player.Color SAMPLE = Player.Color.PRESETS.get(0);
                /** Color of the arrow in the legend: cyan, so it reads as "the color of a player", not as green. */
                static final Color ARROW_SAMPLE = new Color(0x22D3EE);
                /** Color of the home lane in the legend: blue, for the same reason. */
                static final Color LANE_SAMPLE = new Color(0x3D9BFF);

                private final Square.Type type;

                /**
                 * @param type the kind of square to draw
                 */
                SquareIcon(Square.Type type) {
                    this.type = type;
                }

                @Override
                public void paintIcon(Component c, Graphics g, int x, int y) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.translate(x, y);
                    Color seat = type == Square.Type.ARROW ? ARROW_SAMPLE
                            : type == Square.Type.HOME_LANE ? LANE_SAMPLE : Theme.neonOf(SAMPLE);
                    if (type == Square.Type.SURPRISE || type == Square.Type.QUESTION || type == Square.Type.START) {
                        // Exactly the tiles of the board: the gift, the "?" and the "#" in their neon colors.
                        BoardPanel.BoardArt.NeonTiles.Kind kind = type == Square.Type.SURPRISE
                                ? BoardPanel.BoardArt.NeonTiles.Kind.SURPRISE : type == Square.Type.QUESTION
                                ? BoardPanel.BoardArt.NeonTiles.Kind.QUESTION : BoardPanel.BoardArt.NeonTiles.Kind.START;
                        Color accent = type == Square.Type.QUESTION ? Theme.questionColor(Game.Level.MEDIUM) : seat;
                        BoardPanel.BoardArt.NeonTiles.paint(g2, kind, SIZE / 2.0, SIZE / 2.0, SIZE - 4, accent);
                        g2.dispose();
                        return;
                    }
                    RoundRectangle2D tile = new RoundRectangle2D.Double(1, 1, SIZE - 2, SIZE - 2, 8, 8);
                    Color fill = switch (type) {
                        case START -> Theme.mix(seat, Theme.surfaceHighlight(), 0.38);
                        case ARROW -> Theme.mix(seat, Theme.surfaceHighlight(), 0.28);
                        case HOME_LANE -> Theme.laneColor(seat);
                        case FINISH -> Theme.deepBackground();
                        default -> Theme.surfaceHighlight();
                    };
                    g2.setColor(fill);
                    g2.fill(tile);
                    g2.setStroke(new BasicStroke(1f));
                    g2.setColor(Theme.gridColor());
                    g2.draw(tile);
                    double cx = SIZE / 2.0;
                    double cy = SIZE / 2.0;
                    switch (type) {
                        case START -> {
                            Theme.Glow.paintGlowStroke(g2, tile, seat, 1.4f, 0.5);
                            symbol(g2, "#");
                        }
                        case STAR -> star(g2, cx, cy);
                        case ARROW -> {
                            Polygon arrow = new Polygon();
                            arrow.addPoint((int) (cx + 9), (int) cy);
                            arrow.addPoint((int) (cx - 7), (int) (cy - 9));
                            arrow.addPoint((int) (cx - 7), (int) (cy + 9));
                            g2.setColor(seat);
                            g2.fill(arrow);
                        }
                        case HOME_LANE -> Theme.Glow.paintGlowStroke(g2, tile, seat, 1f, 0.25);
                        case FINISH -> {
                            Theme.Glow.paintHalo(g2, cx, cy, 14, Theme.pantherGold(), 0.9);
                            g2.setColor(Theme.pantherGold());
                            g2.fill(new Ellipse2D.Double(cx - 5, cy - 5, 10, 10));
                        }
                        case QUESTION -> symbol(g2, "?");
                        case SURPRISE -> symbol(g2, "!");
                        default -> {
                        }
                    }
                    g2.dispose();
                }

                /**
                 * Draws #, ? or ! in the middle of the icon.
                 */
                private static void symbol(Graphics2D g2, String text) {
                    g2.setFont(Theme.Fonts.baseFont(17, true));
                    g2.setColor(Theme.text());
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(text, (SIZE - fm.stringWidth(text)) / 2f, (SIZE + fm.getAscent() - fm.getDescent()) / 2f);
                }

                /**
                 * Five-pointed gold star, as on the protected star squares.
                 */
                private static void star(Graphics2D g2, double cx, double cy) {
                    Polygon star = new Polygon();
                    for (int i = 0; i < 10; i++) {
                        double radius = i % 2 == 0 ? 11 : 5;
                        double angle = -Math.PI / 2 + i * Math.PI / 5;
                        star.addPoint((int) Math.round(cx + radius * Math.cos(angle)),
                                (int) Math.round(cy + radius * Math.sin(angle)));
                    }
                    g2.setColor(Theme.starColor());
                    g2.fill(star);
                }

                @Override
                public int getIconWidth() {
                    return SIZE;
                }

                @Override
                public int getIconHeight() {
                    return SIZE;
                }
            }
        }
    }

    /**
     * The window in which the admin writes a new question or changes an existing one (FR-65, FR-66): question text, four
     * answers with the correct one marked, why each wrong answer is wrong, explanation, difficulty and topic. Save is accepted only when the model finds
     * no problem ({@link model.Question#problems}); otherwise every problem is listed in the window (NFR-07, NFR-25).
     * <p>A key at the top of the window, where reading ends, opens the list of languages and switches the texts
     * between English and the other languages of the game. English must be written; every other language is
     * optional, and a text that is left empty in it is shown in English. The correct answer, the level and the topic
     * are the same in every language.
     * <p>It is a white card with a soft purple wash at its top. The title stands in white comic letters on the
     * pink-purple-cyan ribbon, and the number of an edited question on a yellow sticker at its corner. Under it are
     * the level as three round keys in the level colors and the topic as a round drop-down, then the question, then
     * the four answers as cards, two beside two. Each answer card has the round letter key that marks the correct
     * answer, the answer, and in a tinted band under it the reason: pink with "why it is wrong", or green with "why
     * it is correct" in the card of the correct answer, where the explanation of the question is written. Cancel and
     * Save are big keys of the same size.
     */
    public static final class QuestionEditor extends JDialog {

        /** The room between the frame of the card and its parts. */
        private static final int PAD = 30;

        private final JTextArea text = area(2);
        private final List<Widgets.TextField> answers = new ArrayList<>();
        /** The round letter key before each answer; the pressed one marks the correct answer. */
        private final List<Keys.Chip> correct = new ArrayList<>();
        /**
         * The reason in the band of each answer card: why the answer is wrong, or, in the card of the correct
         * answer, the explanation of the question (FR-44).
         */
        private final List<JTextArea> reasons = new ArrayList<>();
        /** The four answer cards, which show which answer is the correct one. */
        private final List<AnswerCard> cards = new ArrayList<>();
        /** The three level keys, Easy, Medium and Hard. */
        private final java.util.Map<Game.Level, Keys.Chip> level = new java.util.EnumMap<>(Game.Level.class);
        private final JComboBox<model.Question.Topic> topic = new JComboBox<>(model.Question.Topic.values());
        private final Widgets.Paragraph problems = new Widgets.Paragraph(" ", Theme.Fonts.BASE, Theme.error(), 900);
        private final int id;
        private model.Question result;
        /** The code of English, the language every question must be written in. */
        private static final String ENGLISH = "en";
        /** Where the explanation is among the texts of a language; the four reasons follow it. */
        private static final int EXPLANATION = 1 + model.Question.ANSWER_COUNT;
        /** What was typed in each language, by language code: question, four answers, explanation, four reasons. */
        private final java.util.Map<String, String[]> textsByLanguage = new java.util.LinkedHashMap<>();
        /** The key that opens the list of languages. */
        private final JComboBox<Assets.Texts.Language> languageKey = new JComboBox<>(Assets.Texts.Language.values());
        /** The language whose texts are in the fields now. */
        private String shownLanguage = ENGLISH;
        /** The index (0-3) of the answer that is marked correct, or -1 while none is. */
        private int correctIndex = -1;
        /** {@code true} while the window itself moves the language key, so the move is not taken for a choice. */
        private boolean showing;

        /**
         * @param owner    the admin screen
         * @param existing the question to edit, or {@code null} for a new one
         */
        QuestionEditor(Window owner, model.Question existing) {
            super(owner, Assets.Texts.get(existing == null ? "editor.addTitle" : "editor.editTitle"),
                    ModalityType.APPLICATION_MODAL);
            this.id = existing == null ? 0 : existing.id();
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                textsByLanguage.put(language.code(), emptyTexts());
            }
            JPanel content = new EditorCard(new GridBagLayout());
            content.setBorder(BorderFactory.createEmptyBorder(22, PAD, 24 + EditorCard.SHADOW, PAD + EditorCard.SHADOW));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            c.insets = new Insets(0, 0, 0, 0);
            content.add(titleRow(existing), c);

            // The level as three round keys in the level colors, the topic as a round drop-down.
            c.gridy++;
            c.insets = new Insets(12, 0, 2, 0);
            content.add(levelAndTopicRow(), c);

            c.gridy++;
            c.insets = new Insets(10, 0, 6, 0);
            content.add(heading(Assets.Texts.get("editor.cap.question"), Assets.Texts.get("editor.hint.question",
                    model.Question.TEXT_MIN, model.Question.TEXT_MAX)), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 4, 0);
            text.getAccessibleContext().setAccessibleName(Assets.Texts.get("editor.cap.question"));
            content.add(Keys.raised(scroll(text), Theme.Brand.PURPLE), c);

            c.gridy++;
            c.insets = new Insets(12, 0, 6, 0);
            content.add(heading(Assets.Texts.get("editor.cap.answers"), Assets.Texts.get("editor.hint.answers",
                    model.Question.ANSWER_MAX)), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 4, 0);
            content.add(answerCards(), c);

            c.gridy++;
            c.insets = new Insets(8, 0, 0, 0);
            problems.setFont(Theme.Fonts.BASE);
            problems.setForeground(Theme.error());
            content.add(problems, c);

            c.gridy++;
            c.insets = new Insets(12, 0, 0, 0);
            content.add(buttonsRow(), c);

            if (existing != null) {
                showQuestion(existing);
            }

            showCorrect();
            getRootPane().setDefaultButton(null);
            setContentPane(Widgets.ScreenFit.wrapInScroll(content, Theme.surface()));
            Assets.Texts.applyOrientation(this);
            // The fields follow the language that is typed in them, not the language of the screen.
            showTexts();
            pack();
            setMinimumSize(new Dimension(Math.min(1040, getWidth()), getHeight()));
            Widgets.ScreenFit.placeOver(this, owner);
        }

        /**
         * @return the top of the window: the title on its ribbon in the middle, and the language key at the end
         *         where reading ends
         */
        private JPanel titleRow(model.Question existing) {
            String words = Assets.Texts.get(existing == null ? "editor.addTitle" : "editor.editTitle")
                    .toUpperCase(java.util.Locale.ROOT);
            Decor.RibbonTitle title = new Decor.RibbonTitle(words, 40f, existing == null ? null : "#" + existing.id());
            JPanel middle = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
            middle.setOpaque(false);
            middle.add(title);

            languageKey.setRenderer(new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                                                              boolean focus) {
                    Assets.Texts.Language language = (Assets.Texts.Language) value;
                    // English says in the open list that it must be written.
                    String shown = language.nativeName() + (index >= 0 && language.code().equals(ENGLISH)
                            ? "  (" + Assets.Texts.get("editor.required") + ")" : "");
                    // The closed box of English needs no sign of its own: the globe stands beside the box.
                    signOf = index < 0 && language.code().equals(ENGLISH) ? null : language;
                    javax.swing.JLabel row = (javax.swing.JLabel) super.getListCellRendererComponent(list, shown, index,
                            selected, focus);
                    // Room for the sign of the language where reading ends.
                    boolean ltr = list.getComponentOrientation().isLeftToRight();
                    java.awt.Insets in = row.getInsets();
                    row.putClientProperty(Keys.OWN_ROOM, Boolean.TRUE);
                    row.setBorder(javax.swing.BorderFactory.createEmptyBorder(index < 0 ? in.top : 7,
                            (index < 0 ? in.left : 12) + (ltr ? 0 : 34), index < 0 ? in.bottom : 7,
                            (index < 0 ? in.right : 12) + (ltr ? 34 : 0)));
                    return row;
                }

                /** The language of the row that is drawn. */
                private Assets.Texts.Language signOf;

                @Override
                protected void paintComponent(java.awt.Graphics g) {
                    super.paintComponent(g);
                    if (signOf == null) {
                        return;
                    }
                    // The globe for English and the flag for every other language, as in Settings.
                    java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                    g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                            java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                    double fit = Math.min(1, (getHeight() - 4) / 20.0);
                    g2.translate(getComponentOrientation().isLeftToRight() ? getWidth() - 20 : 20, getHeight() / 2.0);
                    g2.scale(fit, fit);
                    Decor.paintLanguageSign(g2, signOf, 0, 0, getForeground(),
                            Keys.dark() ? new Color(0xE5E7EB) : Theme.Comic.inkColor());
                    g2.dispose();
                }
            });
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                if (language.code().equals(ENGLISH)) {
                    languageKey.setSelectedItem(language);
                }
            }
            Keys.pill(languageKey, Theme.Brand.PURPLE, Keys.dark() ? new Color(0x3B2A5C) : new Color(0xEDE4FF));
            languageKey.setPreferredSize(new Dimension(244, 38 + Keys.DEPTH));
            languageKey.setToolTipText(Assets.Texts.get("editor.languageNote"));
            languageKey.getAccessibleContext().setAccessibleName(Assets.Texts.get("editor.language"));
            languageKey.addActionListener(e -> {
                if (!showing && languageKey.getSelectedItem() instanceof Assets.Texts.Language chosen) {
                    showLanguage(chosen.code());
                }
            });
            JPanel keyBox = new JPanel(new BorderLayout(8, 0));
            keyBox.setOpaque(false);
            keyBox.add(new JLabel(new GlobeIcon()), BorderLayout.LINE_START);
            keyBox.add(languageKey, BorderLayout.CENTER);
            JPanel end = new JPanel(new BorderLayout());
            end.setOpaque(false);
            end.add(keyBox, BorderLayout.NORTH);
            // The same room on the other side keeps the title in the middle of the window.
            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);
            row.add(Box.createHorizontalStrut(end.getPreferredSize().width), BorderLayout.LINE_START);
            row.add(middle, BorderLayout.CENTER);
            row.add(end, BorderLayout.LINE_END);
            return row;
        }

        /**
         * @return the four answers as cards, two beside two: in each the round letter key that marks the correct
         *         answer, the answer and, in the band under it, its reason
         */
        private JPanel answerCards() {
            JPanel grid = new JPanel(new GridLayout(2, 2, 14, 12));
            grid.setOpaque(false);
            ButtonGroup group = new ButtonGroup();
            for (int i = 0; i < model.Question.ANSWER_COUNT; i++) {
                int index = i;
                String letter = String.valueOf((char) ('A' + i));
                Keys.Chip mark = new Keys.Chip(letter, new Color(0x4ADE80), new Color(0x16A34A));
                mark.setToolTipText(Assets.Texts.get("editor.correct"));
                mark.getAccessibleContext().setAccessibleName(Assets.Texts.get("editor.correct") + " " + letter);
                group.add(mark);
                correct.add(mark);
                Widgets.TextField answer = new Widgets.TextField(24, Assets.Texts.get("editor.answer", letter));
                answers.add(answer);
                JTextArea reason = area(2);
                reason.setFont(Theme.Fonts.baseFont(14, false));
                reasons.add(reason);
                AnswerCard card = new AnswerCard(mark, Keys.raised(answer, Theme.Brand.CYAN), scroll(reason));
                cards.add(card);
                grid.add(card);
                mark.addActionListener(e -> markCorrect(index));
            }
            return grid;
        }

        /**
         * The admin pressed a letter key: that answer is the correct one now. What was typed stays with what it is
         * about: the explanation moves into the card of the new correct answer, and the reason of an answer that is
         * wrong again comes back into its card.
         *
         * @param index the index (0-3) of the answer
         */
        void markCorrect(int index) {
            keepTyped();
            correctIndex = index;
            correct.get(index).setSelected(true);
            showTexts();
            showCorrect();
        }

        /**
         * @return ten empty texts: question, four answers, explanation, four reasons
         */
        private static String[] emptyTexts() {
            String[] texts = new String[2 + 2 * model.Question.ANSWER_COUNT];
            java.util.Arrays.fill(texts, "");
            return texts;
        }

        /**
         * Keeps what is in the fields as the texts of the language that is shown. The band of the correct answer
         * holds the explanation; the bands of the other answers hold why each is wrong.
         */
        private void keepTyped() {
            String[] texts = textsByLanguage.get(shownLanguage);
            texts[0] = text.getText();
            for (int i = 0; i < model.Question.ANSWER_COUNT; i++) {
                texts[1 + i] = answers.get(i).getText();
                if (i == correctIndex) {
                    texts[EXPLANATION] = reasons.get(i).getText();
                } else {
                    texts[EXPLANATION + 1 + i] = reasons.get(i).getText();
                }
            }
        }

        /**
         * Puts the texts of the language that is shown into the fields.
         */
        private void showTexts() {
            String[] texts = textsByLanguage.get(shownLanguage);
            boolean rightToLeft = java.util.Arrays.stream(Assets.Texts.Language.values())
                    .anyMatch(l -> l.code().equals(shownLanguage) && l.isRightToLeft());
            ComponentOrientation direction = rightToLeft ? ComponentOrientation.RIGHT_TO_LEFT
                    : ComponentOrientation.LEFT_TO_RIGHT;
            text.setText(texts[0]);
            text.putClientProperty(Assets.Texts.KEEPS_DIRECTION, Boolean.TRUE);
            text.setComponentOrientation(direction);
            for (int i = 0; i < model.Question.ANSWER_COUNT; i++) {
                answers.get(i).setText(texts[1 + i]);
                answers.get(i).putClientProperty(Assets.Texts.KEEPS_DIRECTION, Boolean.TRUE);
                answers.get(i).setComponentOrientation(direction);
                // Show the start of long texts, not their end.
                answers.get(i).setCaretPosition(0);
                reasons.get(i).setText(i == correctIndex ? texts[EXPLANATION] : texts[EXPLANATION + 1 + i]);
                reasons.get(i).putClientProperty(Assets.Texts.KEEPS_DIRECTION, Boolean.TRUE);
                reasons.get(i).setComponentOrientation(direction);
                reasons.get(i).setCaretPosition(0);
            }
        }

        /**
         * Shows the texts of another language in the fields, after keeping the ones that were there. Hebrew and Arabic
         * are typed from right to left.
         *
         * @param code the code of the language to show
         */
        void showLanguage(String code) {
            keepTyped();
            shownLanguage = code;
            showing = true;
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                if (language.code().equals(code)) {
                    languageKey.setSelectedItem(language);
                }
            }
            showing = false;
            showTexts();
        }

        /**
         * @return the code of the language whose texts are in the fields
         */
        String shownLanguage() {
            return shownLanguage;
        }

        /**
         * @param code the code of a language other than English
         * @return what was typed in that language, as a translation
         */
        private model.Question.Translation translation(String code) {
            String[] texts = textsByLanguage.get(code);
            return new model.Question.Translation(texts[0],
                    List.of(texts).subList(1, 1 + model.Question.ANSWER_COUNT), texts[1 + model.Question.ANSWER_COUNT],
                    List.of(texts).subList(2 + model.Question.ANSWER_COUNT, 2 + 2 * model.Question.ANSWER_COUNT));
        }

        /**
         * @return the question that was saved, or {@code null} if nothing was saved (yet)
         */
        model.Question result() {
            return result;
        }

        /**
         * @return the row with the level as three round keys in the level colors and the topic as a round drop-down
         */
        private JPanel levelAndTopicRow() {
            JPanel choices = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
            choices.setOpaque(false);
            choices.add(caption(Assets.Texts.get("editor.level")));
            ButtonGroup levels = new ButtonGroup();
            for (Game.Level lv : Game.Level.values()) {
                Keys.Chip key = new Keys.Chip(Assets.Texts.level(lv), Theme.levelKey(lv), Theme.levelKeySide(lv));
                levels.add(key);
                level.put(lv, key);
                choices.add(key);
            }
            level.get(Game.Level.EASY).setSelected(true);
            topic.setRenderer(renderer());
            Keys.pill(topic, Theme.Brand.PURPLE, Keys.dark() ? new Color(0x3B2A5C) : new Color(0xEDE4FF));
            topic.setPreferredSize(new Dimension(220, 40 + Keys.DEPTH));
            choices.add(Box.createHorizontalStrut(16));
            choices.add(caption(Assets.Texts.get("editor.topic")));
            choices.add(topic);
            return choices;
        }

        /**
         * @return the row with Cancel and Save, big keys of the same size, and before them, in small letters, what
         *         the languages are for
         */
        private JPanel buttonsRow() {
            Keys.Push save = new Keys.Push(Assets.Texts.get("common.save"), Theme.Brand.PURPLE, Theme.Brand.PINK,
                    new Color(0x6D28D9), 22f);
            Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel"), Theme.Brand.BLUE,
                    Theme.Brand.CYAN, new Color(0x1D6FD1), 22f);
            Dimension same = new Dimension(Math.max(170, Math.max(save.getPreferredSize().width,
                    cancel.getPreferredSize().width)), save.getPreferredSize().height);
            save.setPreferredSize(same);
            cancel.setPreferredSize(same);
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 14, 0));
            buttons.setOpaque(false);
            buttons.add(cancel);
            buttons.add(save);
            save.addActionListener(e -> save());
            cancel.addActionListener(e -> dispose());
            JPanel row = new JPanel(new BorderLayout(16, 0));
            row.setOpaque(false);
            Widgets.Paragraph languageNote = new Widgets.Paragraph(Assets.Texts.get("editor.languageNote"),
                    Theme.Fonts.SMALL, Theme.textMuted(), 480);
            row.add(languageNote, BorderLayout.CENTER);
            row.add(buttons, BorderLayout.LINE_END);
            return row;
        }

        /**
         * Fills the fields with a question that is being edited.
         *
         * @param existing the question to edit
         */
        private void showQuestion(model.Question existing) {
            // The texts of every language wait behind the language key; the English ones are the question itself.
            String[] english = textsByLanguage.get(ENGLISH);
            english[0] = existing.text();
            for (int i = 0; i < model.Question.ANSWER_COUNT; i++) {
                english[1 + i] = existing.answers().get(i);
                english[EXPLANATION + 1 + i] = existing.whyWrong(i);
            }
            english[EXPLANATION] = existing.explanation();
            existing.translations().forEach((code, t) -> {
                if (textsByLanguage.containsKey(code)) {
                    String[] texts = textsByLanguage.get(code);
                    texts[0] = t.text();
                    for (int i = 0; i < model.Question.ANSWER_COUNT; i++) {
                        texts[1 + i] = t.answers().get(i);
                        texts[2 + model.Question.ANSWER_COUNT + i] = t.whyWrong().get(i);
                    }
                    texts[1 + model.Question.ANSWER_COUNT] = t.explanation();
                }
            });
            correctIndex = existing.correctIndex();
            correct.get(correctIndex).setSelected(true);
            showTexts();
            level.get(existing.level()).setSelected(true);
            topic.setSelectedItem(existing.topic());
        }

        /**
         * Opens the editor and waits until it is closed.
         *
         * @param parent   a component of the admin screen
         * @param existing the question to edit, or {@code null} to write a new one
         * @return the saved question (id 0 for a new one; the bank gives it its id), or empty if cancelled
         */
        public static Optional<model.Question> show(Component parent, model.Question existing) {
            QuestionEditor dialog = new QuestionEditor(Widgets.ScreenFit.windowOf(parent), existing);
            dialog.setVisible(true);
            return Optional.ofNullable(dialog.result);
        }

        /**
         * Checks the input with the model's rules; closes the window only if there is no problem.
         */
        void save() {
            // English is checked first; its texts are the question itself.
            if (!shownLanguage.equals(ENGLISH)) {
                showLanguage(ENGLISH);
            }
            keepTyped();
            String[] english = textsByLanguage.get(ENGLISH);
            List<String> typed = answers.stream().map(JTextField::getText).toList();
            int chosen = correctIndex;
            Game.Level l = Game.Level.EASY;
            for (java.util.Map.Entry<Game.Level, Keys.Chip> key : level.entrySet()) {
                if (key.getValue().isSelected()) {
                    l = key.getKey();
                }
            }
            model.Question.Topic t = (model.Question.Topic) topic.getSelectedItem();
            String explanation = english[EXPLANATION];
            List<String> why = List.of(english).subList(EXPLANATION + 1, EXPLANATION + 1 + model.Question.ANSWER_COUNT);
            List<model.Question.Problem> found = model.Question.problems(text.getText(), typed, chosen,
                    explanation, l, t, why);
            if (!found.isEmpty()) {
                StringBuilder message = new StringBuilder();
                found.forEach(p -> message.append("• ").append(Assets.Texts.get("editor.problem." + p.name(),
                        model.Question.TEXT_MIN, model.Question.TEXT_MAX, model.Question.ANSWER_MAX, model.Question.EXPLANATION_MAX)).append('\n'));
                problems.setText(message.toString().strip());
                pack();
                Widgets.ScreenFit.keepOnScreen(this);
                return;
            }
            // Every other language is optional: only what was written in it is checked and kept.
            java.util.Map<String, model.Question.Translation> translations = new java.util.LinkedHashMap<>();
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                if (language.code().equals(ENGLISH)) {
                    continue;
                }
                model.Question.Translation translation = translation(language.code());
                if (translation.isEmpty()) {
                    continue;
                }
                List<model.Question.Problem> wrong = model.Question.translationProblems(typed, translation);
                if (!wrong.isEmpty()) {
                    StringBuilder message = new StringBuilder(language.nativeName()).append(":\n");
                    wrong.forEach(p -> message.append("• ").append(Assets.Texts.get(
                            p == model.Question.Problem.ANSWER_LENGTH ? "editor.problem.ANSWER_TOO_LONG"
                                    : "editor.problem." + p.name(), model.Question.TEXT_MIN, model.Question.TEXT_MAX,
                            model.Question.ANSWER_MAX, model.Question.EXPLANATION_MAX)).append('\n'));
                    showLanguage(language.code());
                    problems.setText(message.toString().strip());
                    pack();
                    Widgets.ScreenFit.keepOnScreen(this);
                    return;
                }
                translations.put(language.code(), translation);
            }
            result = new model.Question(id, text.getText(), typed, chosen, explanation, l, t, why,
                    translations);
            dispose();
        }

        /**
         * Shows which answer is the correct one: its card is green and its band says "why it is correct"; the bands
         * of the other cards are pink and say "why it is wrong".
         */
        private void showCorrect() {
            for (int i = 0; i < cards.size(); i++) {
                boolean right = i == correctIndex;
                String letter = String.valueOf((char) ('A' + i));
                cards.get(i).showCorrect(right);
                reasons.get(i).getAccessibleContext().setAccessibleName(Assets.Texts.get(
                        right ? "editor.whyCorrect" : "editor.whyWrong", letter, right ? model.Question.EXPLANATION_MAX
                                : model.Question.WHY_WRONG_MAX));
            }
        }

        /**
         * Shows levels and topics by their translated names.
         */
        private static ListCellRenderer<Object> renderer() {
            return new DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean selected,
                                                              boolean focus) {
                    Object shown = value instanceof Game.Level lv ? Assets.Texts.level(lv)
                            : value instanceof model.Question.Topic tp ? Assets.Texts.topic(tp) : value;
                    return super.getListCellRendererComponent(list, shown, index, selected, focus);
                }
            };
        }

        /**
         * A multi-line text field that wraps words.
         */
        private static JTextArea area(int rows) {
            JTextArea area = new JTextArea(rows, 40);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            area.setFont(Theme.Fonts.BASE);
            area.setBackground(Keys.face());
            area.setForeground(Keys.text());
            area.setCaretColor(Keys.text());
            area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
            return area;
        }

        /**
         * Puts a text area in a dark rounded frame, like the face of a key.
         */
        private static JScrollPane scroll(JTextArea area) {
            JScrollPane pane = new JScrollPane(area);
            pane.setBorder(BorderFactory.createLineBorder(Keys.outline(Theme.Brand.PURPLE), 2, true));
            pane.getViewport().setBackground(Keys.face());
            return pane;
        }

        /**
         * Heading of a part of the window: dark comic letters.
         */
        private static JLabel caption(String value) {
            JLabel label = new JLabel(value);
            label.setFont(Theme.Fonts.comicFont(19f, value));
            label.setForeground(Keys.text());
            return label;
        }

        /**
         * @param name the name of a part of the window
         * @param hint what to write there, in a few words
         * @return the name in dark comic letters, and after it the hint in small grey letters
         */
        private static JPanel heading(String name, String hint) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            row.setOpaque(false);
            row.add(caption(name));
            row.add(Box.createHorizontalStrut(12));
            JLabel small = new JLabel(hint);
            small.setFont(Theme.Fonts.baseFont(13, false));
            small.setForeground(Theme.textMuted());
            row.add(small);
            return row;
        }

        /**
         * The card of the window: a white face with a soft purple wash at its top, a dark frame and a hard shadow.
         */
        private static final class EditorCard extends JPanel {

            /** How far the hard shadow falls. */
            static final int SHADOW = 7;

            /**
             * @param layout the layout of the card's parts
             */
            EditorCard(LayoutManager layout) {
                super(layout);
                setOpaque(false);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                double w = getWidth() - SHADOW - 3;
                double h = getHeight() - SHADOW - 3;
                Color ink = Theme.Comic.inkColor();
                g2.setColor(ink);
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(1.5 + SHADOW, 1.5 + SHADOW, w, h, 22, 22));
                java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, w, h, 22, 22);
                Color top = Keys.dark() ? Theme.mix(Theme.Brand.PURPLE, Keys.face(), 0.16) : new Color(0xF5F0FF);
                g2.setPaint(new GradientPaint(0, 0, top, 0, 170, Keys.face()));
                g2.fill(face);
                g2.setColor(ink);
                g2.setStroke(new BasicStroke(3f));
                g2.draw(face);
                g2.dispose();
            }
        }

        /**
         * One answer in the window: a card with the round letter key and the answer, and under them a tinted band
         * with a comic tag and the reason. The band is pink and its tag says "why it is wrong"; in the card of the
         * correct answer the frame and the band are green and the tag says "why it is correct".
         */
        private static final class AnswerCard extends JPanel {

            private final JPanel band = new JPanel(new BorderLayout(0, 6));
            private final WhyTag tag = new WhyTag();
            private boolean right;

            /**
             * @param mark   the round letter key of the answer
             * @param answer the field of the answer
             * @param reason the field of its reason
             */
            AnswerCard(JComponent mark, JComponent answer, JComponent reason) {
                super(new BorderLayout());
                setOpaque(false);
                setBorder(BorderFactory.createEmptyBorder(3, 3, 3 + Keys.DEPTH, 3));
                JPanel top = new JPanel(new BorderLayout(10, 0));
                top.setOpaque(false);
                top.setBorder(BorderFactory.createEmptyBorder(9, 10, 9, 10));
                JPanel markBox = new JPanel(new BorderLayout());
                markBox.setOpaque(false);
                markBox.add(mark, BorderLayout.NORTH);
                top.add(markBox, BorderLayout.LINE_START);
                top.add(answer, BorderLayout.CENTER);
                add(top, BorderLayout.NORTH);
                band.setOpaque(false);
                band.setBorder(BorderFactory.createEmptyBorder(9, 10, 10, 10));
                JPanel tagRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
                tagRow.setOpaque(false);
                tagRow.add(tag);
                band.add(tagRow, BorderLayout.NORTH);
                band.add(reason, BorderLayout.CENTER);
                add(band, BorderLayout.CENTER);
            }

            /**
             * @param correct {@code true} if this is the card of the correct answer
             */
            void showCorrect(boolean correct) {
                right = correct;
                tag.showCorrect(correct);
                repaint();
            }

            /**
             * @return {@code true} if the card shows the correct answer
             */
            boolean isCorrect() {
                return right;
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color line = right ? new Color(0x15803D) : Theme.Comic.inkColor();
                double w = getWidth() - 3;
                double h = getHeight() - Keys.DEPTH - 3;
                g2.setColor(line);
                g2.fill(new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5 + Keys.DEPTH, w, h, 18, 18));
                java.awt.geom.RoundRectangle2D face = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5, w, h, 18, 18);
                g2.setColor(Keys.face());
                g2.fill(face);
                // The band of the reason, tinted to the end of the card.
                Shape clip = g2.getClip();
                g2.clip(face);
                Color tint = right ? new Color(0xDCFCE7) : new Color(0xFFE4EC);
                g2.setColor(Keys.dark() ? Theme.mix(tint, Keys.face(), 0.18) : tint);
                g2.fillRect(0, band.getY(), getWidth(), getHeight());
                g2.setColor(line);
                g2.fillRect(0, band.getY() - 1, getWidth(), 2);
                g2.setClip(clip);
                g2.setColor(line);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(face);
                g2.dispose();
            }
        }

        /**
         * The comic tag over a reason: a red pill with a cross and "why it is wrong", or a green pill with a tick
         * and "why it is correct".
         */
        private static final class WhyTag extends JComponent {

            private boolean right;

            /**
             * @param correct {@code true} for the tag of the correct answer
             */
            void showCorrect(boolean correct) {
                right = correct;
                getAccessibleContext();
                revalidate();
                repaint();
            }

            /**
             * @return the words on the tag
             */
            String words() {
                return Assets.Texts.get(right ? "editor.tag.correct" : "editor.tag.wrong");
            }

            @Override
            public Dimension getPreferredSize() {
                String words = words();
                return new Dimension(getFontMetrics(Theme.Fonts.comicFont(16f, words)).stringWidth(words) + 46, 26);
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                String words = words();
                boolean leftToRight = getComponentOrientation().isLeftToRight();
                java.awt.geom.RoundRectangle2D pill = new java.awt.geom.RoundRectangle2D.Double(1, 1, getWidth() - 2,
                        getHeight() - 2, getHeight(), getHeight());
                g2.setColor(right ? new Color(0x22C55E) : new Color(0xF43F5E));
                g2.fill(pill);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2f));
                g2.draw(pill);
                // The mark where reading starts: a tick for the correct answer, a cross for a wrong one.
                double mx = leftToRight ? 17 : getWidth() - 17;
                double my = getHeight() / 2.0;
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.geom.Path2D mark = new java.awt.geom.Path2D.Double();
                if (right) {
                    mark.moveTo(mx - 5, my);
                    mark.lineTo(mx - 1.5, my + 4);
                    mark.lineTo(mx + 5.5, my - 4.5);
                } else {
                    mark.moveTo(mx - 4, my - 4);
                    mark.lineTo(mx + 4, my + 4);
                    mark.moveTo(mx + 4, my - 4);
                    mark.lineTo(mx - 4, my + 4);
                }
                g2.draw(mark);
                Font font = Theme.Fonts.comicFont(16f, words);
                g2.setFont(font);
                FontMetrics fm = g2.getFontMetrics();
                double room = getWidth() - 30;
                double x = (leftToRight ? 28 : 2) + (room - fm.stringWidth(words)) / 2.0 - (leftToRight ? 4 : -4);
                g2.drawString(words, (float) x, (getHeight() + fm.getAscent() - fm.getDescent()) / 2f);
                g2.dispose();
            }
        }

        /**
         * The small globe before the language key: a round outline with a meridian and two lines of latitude.
         */
        private static final class GlobeIcon implements Icon {

            @Override
            public int getIconWidth() {
                return 24;
            }

            @Override
            public int getIconHeight() {
                return 24;
            }

            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0x7DD3FC));
                g2.fillOval(x + 2, y + 2, 20, 20);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(1.8f));
                g2.drawOval(x + 2, y + 2, 20, 20);
                g2.setStroke(new BasicStroke(1.3f));
                g2.drawOval(x + 8, y + 2, 8, 20);
                g2.drawLine(x + 3, y + 9, x + 21, y + 9);
                g2.drawLine(x + 3, y + 15, x + 21, y + 15);
                g2.dispose();
            }
        }
    }

    /**
     * Standard dialogs in the chosen language. Error dialogs always say what went wrong and what to do (NFR-07).
     * Long texts are wrapped, Hebrew and Arabic dialogs are laid out right to left, and the buttons (Yes, No, OK) are the
     * game's own neon buttons, so they look like the rest of the app.
     */
    public static final class Message {

        /** Width at which dialog texts wrap. */
        private static final int WIDTH = 440;

        /**
         * Only static helpers; no objects of this class are created.
         */
        private Message() {
        }

        /**
         * @param parent  owner component
         * @param problem what went wrong
         * @param fix     what the user can do about it
         */
        public static void error(Component parent, String problem, String fix) {
            show(parent, problem + "\n\n" + fix, Assets.Texts.get("common.problem"), JOptionPane.ERROR_MESSAGE,
                    new Object[]{Assets.Texts.get("common.ok")});
        }

        /**
         * Shown for unexpected failures instead of crashing (NFR-24).
         *
         * @param parent owner component
         * @param error  the failure
         */
        public static void unexpectedError(Component parent, Throwable error) {
            error(parent, Assets.Texts.get("common.unexpected", error.getMessage()), Assets.Texts.get("common.unexpectedFix"));
        }

        /**
         * @param parent  owner component
         * @param message information to show
         */
        public static void info(Component parent, String message) {
            show(parent, message, Assets.Texts.get("app.window"), JOptionPane.INFORMATION_MESSAGE,
                    new Object[]{Assets.Texts.get("common.ok")});
        }

        /**
         * Asks a question with answers of its own on the buttons.
         *
         * @param parent   owner component
         * @param question the question
         * @param answers  the words on the buttons, in order; Esc counts as the last one
         * @return the index of the pressed button, or -1 if the window was closed
         */
        public static int choose(Component parent, String question, String... answers) {
            return show(parent, question, Assets.Texts.get("common.confirm"), JOptionPane.WARNING_MESSAGE, answers);
        }

        /**
         * @param parent   owner component
         * @param question yes/no question
         * @return {@code true} if the user confirmed
         */
        public static boolean confirm(Component parent, String question) {
            Object[] options = {Assets.Texts.get("common.yes"), Assets.Texts.get("common.no")};
            return show(parent, question, Assets.Texts.get("common.confirm"), JOptionPane.WARNING_MESSAGE, options) == 0;
        }

        /**
         * Shows a modern pop-up card: the light comic card of the question window, a round badge (! for a problem, ? for a
         * question, i for information), the first paragraph as a big heading, the rest as text, and gradient buttons
         * like the main menu. It has no system title bar; it closes with its buttons (Esc counts as the last one).
         *
         * @return the index of the pressed button, or -1 if the dialog was closed
         */
        private static int show(Component parent, String text, String title, int type, Object[] options) {
            String heading = text;
            String body = "";
            // The first paragraph is the heading (Hebrew and Arabic lines may start with an invisible direction mark).
            String[] parts = text.split("\n\u200f?\n", 2);
            if (parts.length == 2) {
                heading = parts[0];
                body = parts[1].replace("\u200f", "").strip();
            }
            Color accent = type == JOptionPane.ERROR_MESSAGE ? Theme.Brand.RED
                    : type == JOptionPane.WARNING_MESSAGE ? new Color(0xFFC83D) : NEON_CYAN;
            String symbol = type == JOptionPane.ERROR_MESSAGE ? "!" : type == JOptionPane.WARNING_MESSAGE ? "?" : "i";

            Window owner = parent == null ? null : parent instanceof Window w ? w
                    : SwingUtilities.getWindowAncestor(parent);
            JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
            dialog.setUndecorated(true);
            Question.NeonBox card = new Question.NeonBox(new BorderLayout(18, 0));
            card.setBorder(BorderFactory.createEmptyBorder(28, 30, 26, 30));
            card.add(new Badge(symbol, accent), BorderLayout.LINE_START);

            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
            float start = Assets.Texts.language().isRightToLeft() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT;
            // Dark ink on the light card; white letters on the dark card of the dark appearance, so they can be read.
            boolean dark = Theme.mode() == Theme.Mode.DARK;
            Widgets.Paragraph big = new Widgets.Paragraph(heading, Theme.Fonts.baseFont(21, true),
                    dark ? Color.WHITE : Theme.Comic.inkColor(), WIDTH);
            big.setAlignmentX(start);
            texts.add(big);
            if (!body.isEmpty()) {
                texts.add(Box.createVerticalStrut(8));
                Widgets.Paragraph small = new Widgets.Paragraph(body, Theme.Fonts.baseFont(16, false),
                        dark ? new Color(0xECE8F8) : Theme.Comic.inkColor(), WIDTH);
                small.setAlignmentX(start);
                texts.add(small);
            }
            texts.add(Box.createVerticalStrut(20));
            int[] chosen = {-1};
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
            buttons.setOpaque(false);
            buttons.setAlignmentX(start);
            Color[][] colors = {{Theme.Brand.PURPLE, Theme.Brand.PINK}, {Theme.Brand.BLUE, Theme.Brand.CYAN}};
            Widgets.Button first = null;
            for (int i = 0; i < options.length; i++) {
                int index = i;
                Widgets.Button button = new Widgets.Button(String.valueOf(options[i]), colors[Math.min(i, 1)][0], true);
                button.setGradient(colors[Math.min(i, 1)][0], colors[Math.min(i, 1)][1]);
                button.setFont(Theme.Fonts.baseFont(17, true));
                button.setBorder(BorderFactory.createEmptyBorder(10, 34, 10, 34));
                button.addActionListener(e -> {
                    chosen[0] = index;
                    dialog.dispose();
                });
                buttons.add(button);
                if (first == null) {
                    first = button;
                }
            }
            texts.add(buttons);
            card.add(texts, BorderLayout.CENTER);
            // Esc counts as the last button (No / OK).
            card.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "close");
            card.getActionMap().put("close", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    chosen[0] = options.length == 1 ? 0 : options.length - 1;
                    dialog.dispose();
                }
            });
            dialog.setContentPane(Widgets.ScreenFit.wrapInScroll(card, Theme.surface()));
            Assets.Texts.applyOrientation(dialog);
            dialog.getRootPane().setDefaultButton(first);
            Widgets.ScreenFit.packAndPlace(dialog, parent);
            Speech.announce(() -> text);
            dialog.setVisible(true);
            return chosen[0];
        }

        /**
         * The round badge of a pop-up message: a glowing colored disc with a big symbol.
         */
        private static final class Badge extends JComponent {

            private static final int SIZE = 64;
            private final String symbol;
            private final Color color;

            /**
             * @param symbol "!", "?" or "i"
             * @param color  the disc color
             */
            Badge(String symbol, Color color) {
                this.symbol = symbol;
                this.color = color;
                setPreferredSize(new Dimension(SIZE + 8, SIZE + 8));
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                double cx = getWidth() / 2.0;
                double cy = SIZE / 2.0 + 4;
                Theme.Glow.paintHalo(g2, cx, cy, SIZE * 0.85, color, 0.55);
                java.awt.geom.Ellipse2D disc = new java.awt.geom.Ellipse2D.Double(cx - SIZE / 2.0, cy - SIZE / 2.0,
                        SIZE, SIZE);
                g2.setPaint(new GradientPaint(0, (float) (cy - SIZE / 2.0), Theme.mix(color, Color.WHITE, 0.7), 0,
                        (float) (cy + SIZE / 2.0), color));
                g2.fill(disc);
                g2.setColor(Theme.mix(color, Color.WHITE, 0.5));
                g2.setStroke(new BasicStroke(2f));
                g2.draw(disc);
                Font font = Theme.Fonts.comicFont(40f);
                java.awt.font.TextLayout layout = new java.awt.font.TextLayout(symbol, font, g2.getFontRenderContext());
                java.awt.geom.Rectangle2D b = layout.getBounds();
                g2.setColor(new Color(0x0B1033));
                layout.draw(g2, (float) (cx - b.getCenterX()), (float) (cy - b.getCenterY()));
                g2.dispose();
            }
        }
    }
}
