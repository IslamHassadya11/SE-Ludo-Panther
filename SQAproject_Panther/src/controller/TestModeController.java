package controller;

import model.*;
import model.Game.TestControls.Outcome;
import view.*;

import java.util.List;

/**
 * The controller of the admin's test mode (NFR-30). The admin opens it with Test &amp; Debug Game on the main menu;
 * the setup screen then builds a test game ({@link Game#testGame}), and while that game is on screen the
 * {@link TestPanel} lets the admin choose the next roll, put panthers on squares, ask a question, show a surprise or
 * end the game. Every choice of the panel is a {@link TestChoice} (Template Method pattern): it goes through the game's
 * test controls, which check it, and a choice the game refused is explained in the panel.
 * <ul>
 *     <li>Only the logged-in admin can open the test mode, and the controls exist only in a test game, never in a
 *         normal game.</li>
 *     <li>A test game is never saved to the game history.</li>
 * </ul>
 * Singleton: the program has exactly one test-mode controller.
 */
public final class TestModeController implements TestPanel.Listener, BoardEditorController.Host {

    private static TestModeController uniqueInstance;

    /** The controllers this one works with; handed over by {@link #connect}. */
    private AppController app;
    private AdminController admins;
    private GameController games;

    private Game game;
    private TestPanel panel;
    private GamePanel gameScreen;
    /** The board editor, which takes the place of the test panel while it is open. */
    private BoardEditorController editor;
    /** {@code true} if the next test game opens with the board editor, because the admin chose it on the menu. */
    private boolean startInEditor;

    /**
     * Use {@link #instance()}.
     */
    private TestModeController() {
    }

    /**
     * @return the one test-mode controller of the program
     */
    public static synchronized TestModeController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new TestModeController();
        }
        return uniqueInstance;
    }

    /**
     * Hands this controller the controllers it works with. Called once by the application controller when it is
     * built.
     *
     * @param app    the application controller
     * @param admins the controller of the admin, who knows whether the admin is logged in
     * @param games  the game controller, which owns the turn timer
     */
    void connect(AppController app, AdminController admins, GameController games) {
        this.app = app;
        this.admins = admins;
        this.games = games;
        this.editor = new BoardEditorController(admins.admin(), new BoardLibrary(Settings.dataDirectory()), this);
    }

    /**
     * The admin chose Test &amp; Debug Game on the main menu: the setup screen opens for a test game. Nothing happens
     * for a guest.
     */
    void openSetup() {
        if (!admins.admin().isAdmin()) {
            return;
        }
        app.openTestSetup();
    }

    /**
     * Shows the test panel next to a test game that has just started. Nothing happens for a normal game.
     *
     * @param screen the game screen
     * @param match  the match that has just started
     */
    void attach(GamePanel screen, Game match) {
        detach();
        if (!match.isTestGame()) {
            return;
        }
        game = match;
        gameScreen = screen;
        panel = new TestPanel(match.state(), this);
        screen.setTestControls(panel);
        timerChanged(games.turnTimer(), games.isTimerOn(), games.isTestPaused());
        if (startInEditor) {
            // The admin came through Board editor on the menu: the editor is open from the start.
            startInEditor = false;
            editorChosen();
        }
    }

    /**
     * The admin chose Board editor on the main menu: the setup screen opens for a test game, and the editor opens as
     * soon as that game starts. Nothing happens for a guest.
     */
    void openEditorSetup() {
        if (!admins.admin().isAdmin()) {
            return;
        }
        startInEditor = true;
        app.openTestSetup();
    }

    /**
     * Editor in the Board box of the test panel: the board editor takes the place of the test panel.
     */
    @Override
    public void editorChosen() {
        if (game == null || gameScreen == null || !admins.admin().isAdmin()) {
            return;
        }
        editor.open(gameScreen, game);
    }

    /**
     * Test panel in the board editor: the test panel comes back.
     */
    @Override
    public void showTestPanel() {
        if (panel == null) {
            return;
        }
        editor.close();
        gameScreen.setTestControls(panel);
    }

    /**
     * Play it in the board editor: the test game is left and a normal match starts on the board, with the same
     * players.
     */
    @Override
    public void play(BoardDesign design, List<Player.Setup> setups) {
        app.playOnBoard(design, setups);
    }

    /**
     * The board editor asks the Panther server for a short share code of a board.
     */
    @Override
    public void shortCodeFor(String shareCode, java.util.function.Consumer<String> then) {
        app.playerAccount().shortBoardCode(shareCode, then);
    }

    /**
     * The board editor asks the Panther server for the board of a short share code.
     */
    @Override
    public void shareCodeOf(String shortCode, java.util.function.Consumer<String> then) {
        app.playerAccount().boardOfShortCode(shortCode, then);
    }

    /**
     * @return the controller of the board editor
     */
    BoardEditorController editor() {
        return editor;
    }

    /**
     * Removes the test panel, when the test game ends or is left.
     */
    void detach() {
        editor.close();
        if (panel != null) {
            panel.close();
            gameScreen.setTestControls(null);
        }
        panel = null;
        game = null;
        gameScreen = null;
    }

    /**
     * @return the test panel on screen, or {@code null}
     */
    TestPanel panel() {
        return panel;
    }

    @Override
    public boolean nextRollChosen(int step, int multiplier) {
        return new TestChoice.NextRoll(step, multiplier, gameScreen, games).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean placeChosen(Piece piece, int progress) {
        return new TestChoice.Place(piece, progress).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean homeChosen(Piece piece) {
        return new TestChoice.PlaceHome(piece).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean squareChosen(Square square, Square.Type type, Game.Level questionLevel) {
        return new TestChoice.ChangeSquare(square, type, questionLevel).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean moveChosen(Piece piece, int steps) {
        return new TestChoice.MovePanther(piece, steps).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean questionChosen(Game.Level difficulty, Question.Topic topic) {
        return new TestChoice.AskQuestion(difficulty, topic).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean surpriseChosen(Surprise surprise) {
        return new TestChoice.ShowSurprise(surprise).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean finishChosen() {
        return new TestChoice.Finish().carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean timerSwitched(boolean on) {
        return new TestChoice.TimerChange(() -> games.setTestTimerOn(on)).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean turnTimeChosen(int seconds) {
        return new TestChoice.TimerChange(() -> games.setTestTurnSeconds(seconds))
                .carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean timeLeftChosen(int seconds) {
        return new TestChoice.TimerChange(() -> games.setTestSecondsLeft(seconds))
                .carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean timerPauseChosen(boolean pause) {
        return new TestChoice.TimerChange(() -> games.setTestPaused(pause)).carryOut(game, panel, admins.admin());
    }

    @Override
    public boolean timeOutChosen() {
        return new TestChoice.TimerChange(games::testTimeOutNow).carryOut(game, panel, admins.admin());
    }

    /**
     * Shows the countdown of the turn on the test panel, if a test game is running.
     *
     * @param timer  the countdown of the current turn
     * @param on     {@code true} if the turn timer is on
     * @param paused {@code true} if the admin paused it
     */
    void timerChanged(Game.TurnTimer timer, boolean on, boolean paused) {
        if (panel != null) {
            panel.showTimer(timer.remainingSeconds(), timer.limitSeconds(), on, paused, timer.isUrgent());
        }
    }

    // ------------------------------------------------------------------ the choices of the admin

    /**
     * Template Method pattern (NFR-21): the controller of one choice of the admin on the test panel of a test game
     * (NFR-30). Every choice is carried out with the same steps, in the same order, by the final template method
     * {@link #carryOut(Game, TestPanel, Admin)}:
     * <ol>
     *     <li>a test game must be running and the admin must still be logged in; this is the same for every
     *         choice;</li>
     *     <li>{@link #isAllowed(Game, TestPanel)}: may this choice be made now? (a hook; by default every choice
     *         may);</li>
     *     <li>{@link #apply(Game)}: the choice itself is passed to the game, which checks it by its rules and answers
     *         whether it was carried out;</li>
     *     <li>{@link #explainRefusal(TestPanel, Outcome)}: if the game refused the choice, the panel
     *         explains it (a hook; by default the general explanation).</li>
     * </ol>
     * A subclass writes only what differs: what the choice does and, if it needs them, its own check and its own
     * explanation. It cannot skip the check of the admin, change the order of the steps or forget to explain a refusal.
     * The test-mode controller creates one choice for every button of the test panel.
     */
    abstract static class TestChoice {

        /**
         * The template method: carries out this choice with the fixed steps.
         *
         * @param game  the test game on screen, or {@code null} if there is none
         * @param panel the test panel next to it, or {@code null} if there is none
         * @param admin the admin account, which knows whether the admin is logged in
         * @return {@code true} if the game accepted the choice
         */
        final boolean carryOut(Game game, TestPanel panel, Admin admin) {
            if (game == null || game.isOver() || !game.isTestGame() || !admin.isAdmin()) {
                if (panel != null) {
                    panel.showRefused();
                }
                return false;
            }
            if (!isAllowed(game, panel)) {
                return false;
            }
            Outcome outcome = apply(game);
            if (!outcome.isDone()) {
                explainRefusal(panel, outcome);
            }
            return outcome.isDone();
        }

        /**
         * A hook: may this choice be made now? A subclass that answers no also tells the panel why.
         *
         * @param game  the running test game
         * @param panel the test panel
         * @return {@code true} to go on; the default allows every choice
         */
        protected boolean isAllowed(Game game, TestPanel panel) {
            return true;
        }

        /**
         * The step every choice writes itself: passes the choice to the game.
         *
         * @param game the running test game
         * @return what the game answered: carried out, or why not
         */
        protected abstract Outcome apply(Game game);

        /**
         * A hook: explains in the panel why the game refused the choice. The default gives the general explanation.
         *
         * @param panel   the test panel
         * @param refusal why the game refused the choice
         */
        protected void explainRefusal(TestPanel panel, Outcome refusal) {
            panel.showRefused();
        }

        // ------------------------------------------------------------------ the choices of the test panel

        /**
         * SET: the chosen roll is rolled at once, through the normal Roll of the game screen (with the dice
         * animation), as soon as the board is still. Refused if the game does not wait for a roll now.
         */
        static final class NextRoll extends TestChoice {

            private final int step;
            private final int multiplier;
            private final GamePanel screen;
            private final GameController games;

            /**
             * @param step       step-die value, 1–6
             * @param multiplier Boost or UltraBoost value, or 0 when the level has no such die
             * @param screen     the game screen, which shows the roll
             * @param games      the game controller, which rolls the dice
             */
            NextRoll(int step, int multiplier, GamePanel screen, GameController games) {
                this.step = step;
                this.multiplier = multiplier;
                this.screen = screen;
                this.games = games;
            }

            @Override
            protected Outcome apply(Game game) {
                if (game.phase() != Game.Phase.AWAITING_ROLL) {
                    return Outcome.NOT_NOW;
                }
                Outcome outcome = game.testControls().setNextRoll(step, multiplier);
                if (outcome.isDone()) {
                    // Right after the click, so the log shows SET before the roll.
                    javax.swing.SwingUtilities.invokeLater(() -> screen.runWhenIdle(games::rollRequested));
                }
                return outcome;
            }
        }

        /**
         * PUT: a panther is put on a square of its path or back in its castle, with no effect of the square.
         */
        static final class Place extends TestChoice {

            private final Piece piece;
            private final int progress;

            /**
             * @param piece    the panther to put somewhere else
             * @param progress the square of its path, or {@link Piece#IN_CASTLE}
             */
            Place(Piece piece, int progress) {
                this.piece = piece;
                this.progress = progress;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().placePiece(piece, progress);
            }
        }

        /**
         * MOVE: a panther moves by the rules of the game. MOVE plays a turn, so it is allowed only for a panther of the
         * player whose turn it is; for another panther the panel says whose turn it is.
         */
        /**
         * Puts a panther at home, as if it had walked all the way.
         */
        static final class PlaceHome extends TestChoice {

            private final Piece piece;

            /**
             * @param piece the panther
             */
            PlaceHome(Piece piece) {
                this.piece = piece;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().placeHome(piece);
            }
        }

        /**
         * Changes a square of the board to another kind.
         */
        static final class ChangeSquare extends TestChoice {

            private final Square square;
            private final Square.Type type;
            private final Game.Level questionLevel;

            /**
             * @param square        the square
             * @param type          its new kind
             * @param questionLevel the difficulty of a question square, or {@code null}
             */
            ChangeSquare(Square square, Square.Type type, Game.Level questionLevel) {
                this.square = square;
                this.type = type;
                this.questionLevel = questionLevel;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().changeSquare(square, type, questionLevel);
            }

            @Override
            protected void explainRefusal(TestPanel panel, Outcome refusal) {
                if (refusal == Outcome.DOES_NOT_FIT) {
                    panel.showSquareFixed();
                } else {
                    panel.showRefused();
                }
            }
        }

        static final class MovePanther extends TestChoice {

            private final Piece piece;
            private final int steps;

            /**
             * @param piece the panther to move
             * @param steps squares to move: positive forward, negative back
             */
            MovePanther(Piece piece, int steps) {
                this.piece = piece;
                this.steps = steps;
            }

            @Override
            protected boolean isAllowed(Game game, TestPanel panel) {
                if (piece.owner() != game.currentPlayer()) {
                    panel.showNotOnTurn(game.currentPlayer());
                    return false;
                }
                return true;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().movePiece(piece, steps);
            }
        }

        /**
         * ASK: a question of a difficulty and a topic is asked now. If the bank has no such question, the panel says
         * so.
         */
        static final class AskQuestion extends TestChoice {

            private final Game.Level difficulty;
            private final Question.Topic topic;

            /**
             * @param difficulty the difficulty of the question
             * @param topic      the topic of the question, or {@code null} for any topic
             */
            AskQuestion(Game.Level difficulty, Question.Topic topic) {
                this.difficulty = difficulty;
                this.topic = topic;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().askQuestion(difficulty, topic);
            }

            @Override
            protected void explainRefusal(TestPanel panel, Outcome refusal) {
                if (refusal == Outcome.NO_SUCH_QUESTION) {
                    panel.showNoQuestion(difficulty, topic);
                } else {
                    super.explainRefusal(panel, refusal);
                }
            }
        }

        /**
         * SHOW: a surprise is shown now.
         */
        static final class ShowSurprise extends TestChoice {

            private final Surprise surprise;

            /**
             * @param surprise the surprise to show
             */
            ShowSurprise(Surprise surprise) {
                this.surprise = surprise;
            }

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().drawSurprise(surprise);
            }
        }

        /**
         * End the game now.
         */
        static final class Finish extends TestChoice {

            @Override
            protected Outcome apply(Game game) {
                return game.testControls().finishNow();
            }
        }

        /**
         * A change of the turn timer: on or off, the length of a turn, the time left, pause, or TIME OUT NOW. The game
         * controller owns the timer, so the choice names what it shall do.
         */
        static final class TimerChange extends TestChoice {

            private final Runnable change;

            /**
             * @param change what the game controller shall do with the turn timer
             */
            TimerChange(Runnable change) {
                this.change = change;
            }

            @Override
            protected Outcome apply(Game game) {
                change.run();
                return Outcome.DONE;
            }
        }
    }
}
