package controller;

import model.*;
import view.*;

import javax.swing.*;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.awt.event.ActionEvent;
import java.time.Duration;
import java.util.*;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * The controller of the match on the game screen. It sits between the game screen and the {@link Game} model:
 * <ul>
 *     <li>passes Roll and piece clicks to the model, which decides whether they are legal (FR-20, FR-31, FR-49);</li>
 *     <li>opens the question and surprise windows when the model asks for them, and passes the answer and the OK
 *         back (FR-42–47);</li>
 *     <li>runs the turn timer: the countdown is shown for the whole turn, the players are warned after 30 idle
 *         seconds, and after 60 seconds the computer plays the rest of that one turn (unless someone presses "Play
 *         Myself"); the player's next turn gets a full countdown again (FR-30, TD-15). The timer can be switched off in
 *         Settings, and then the computer never plays;</li>
 *     <li>plays for every computer opponent of the match, as its skill decides ({@link ComputerPlayer}, Strategy
 *         pattern); nobody can take over the control of a computer opponent;</li>
 *     <li>plays a move by itself when there is no real choice (TD-05);</li>
 *     <li>keeps a notice in the middle of the board for a few seconds, or until it is clicked, then lets the game
 *         continue (FR-29, TD-10);</li>
 *     <li>pauses the timer while the Rules, question or surprise window is open (FR-30, FR-42);</li>
 *     <li>opens the game-over screen once the last move has finished animating (FR-55);</li>
 *     <li>plays the theme of the level and makes it more intense as panthers reach home;</li>
 *     <li>shows the admin's test panel next to a test game ({@link TestModeController}, NFR-30);</li>
 *     <li>in an online match, sends the players' actions to the room instead of to the model, and lets
 *         {@link OnlinePlayController} perform them when the room hands them back, so every computer shows the same game.</li>
 * </ul>
 * The controller listens to the model ({@link Game.Listener}) to know when to start or stop these timers. Windows are
 * opened only after the model call that asked for them has returned, so a window never runs inside a model method.
 * <p>Singleton: the program has exactly one game controller.
 */
public final class GameController implements GamePanel.Listener, Game.Listener, Popups.Question.Listener,
        Popups.Surprise.Listener {


    /** How often the inactivity timer is updated. */
    private static final int TICK_MILLIS = 100;
    /** Pause before the only possible move plays by itself, so players see which panther moves. */
    public static final int AUTO_MOVE_DELAY_MILLIS = 450;


    private static GameController uniqueInstance;

    /** The controllers this one works with; handed over by {@link #connect}. */
    private AppController app;
    private TestModeController testMode;

    private Game game;
    private int gameId;
    private GamePanel panel;
    private boolean timerEnabled;
    private Game.TurnTimer turnTimer = Game.TurnTimer.standard();
    private final Timer ticker = new Timer(TICK_MILLIS, e -> tick());
    private final RandomGenerator rng = new java.security.SecureRandom();
    private Timer noticeTimer;
    private Timer autoPlayTimer;
    /** System time of the previous tick, used to measure how much time really passed. */
    private long lastTickMillis;
    private boolean matchRunning;
    /**
     * {@code true} while the Rules window or Settings is open: the inactivity timer does not count then (FR-30), and
     * the computer's automatic actions wait until it is closed.
     */
    private boolean paused;
    /**
     * The players the computer plays for because their countdown ran out (TD-15): the current player, or an opponent
     * who must choose in this turn because their panther was moved back onto a surprise square. It only ever covers
     * this one turn: the next turn starts with a full countdown again, and without the turn timer the computer never
     * plays.
     */
    private final Set<Player> computerPlaysFor = new HashSet<>();
    /** Plays the only possible move after a short pause. */
    private Timer autoMoveTimer;
    /** {@code true} while the admin paused the countdown on the test panel (NFR-30). */
    private boolean testPaused;
    /** {@code true} while the match on screen is the tutorial. */
    private boolean tutorial;
    /** The online side of the match on screen, or {@code null} for a match at one computer. */
    private OnlinePlayController online;

    /**
     * Use {@link #instance()}.
     */
    private GameController() {
    }

    /**
     * @return the one game controller of the program
     */
    public static synchronized GameController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new GameController();
        }
        return uniqueInstance;
    }

    /**
     * Hands this controller the controllers it works with. Called once by the application controller when it is
     * built.
     *
     * @param app      the application controller
     * @param testMode the controller of the admin's test mode
     */
    void connect(AppController app, TestModeController testMode) {
        this.app = app;
        this.testMode = testMode;
    }

    /**
     * Shows a new match on the game screen, starts listening to it and starts the inactivity timer.
     *
     * @param game         the match to run
     * @param gameId       the ID this match will have in the game history, shown in the top bar
     * @param panel        the game screen that shows it
     * @param timerEnabled {@code false} if the turn timer is switched off in Settings
     */
    void start(Game game, int gameId, GamePanel panel, boolean timerEnabled) {
        stop();
        endOnline();
        tutorial = false;
        panel.setTutorial(false);
        this.game = game;
        this.gameId = gameId;
        this.panel = panel;
        this.timerEnabled = timerEnabled;
        showMatch();
    }

    /**
     * Shows the tutorial's game: without the test panel of the admin and without the turn timer, so the player can
     * read each step at ease.
     *
     * @param game   the tutorial's game
     * @param gameId the number shown in the top bar
     * @param panel  the game screen that shows it
     */
    void startTutorial(Game game, int gameId, GamePanel panel) {
        stop();
        endOnline();
        tutorial = true;
        panel.setTutorial(true);
        this.game = game;
        this.gameId = gameId;
        this.panel = panel;
        this.timerEnabled = false;
        showMatch();
    }

    /**
     * Shows an online match on the game screen. It always uses the turn timer, because a player who does not act
     * would otherwise keep the players at the other computers waiting.
     *
     * @param play   the online side of the match
     * @param gameId the ID this match will have in the game history of this computer
     * @param panel  the game screen that shows it
     */
    void startOnline(OnlinePlayController play, int gameId, GamePanel panel) {
        stop();
        endOnline();
        this.game = play.game();
        this.gameId = gameId;
        this.panel = panel;
        this.timerEnabled = true;
        this.online = play;
        tutorial = false;
        showMatch();
        play.start();
    }

    /**
     * Ends the online side of the match on screen (the match is over or was left).
     */
    void endOnline() {
        if (online != null) {
            online.stop();
            online = null;
        }
    }

    /**
     * @return {@code true} if the match on screen is an online match
     */
    boolean isOnline() {
        return online != null;
    }

    /**
     * @return the game screen of the match on screen
     */
    GamePanel panel() {
        return panel;
    }

    /**
     * Shows or hides the red bar that says the connection of the online match is lost.
     *
     * @param connected {@code true} if the room server can be reached
     */
    void connectionChanged(boolean connected) {
        if (matchRunning && online != null) {
            panel.setConnectionLost(!connected);
        }
    }

    /**
     * A player of the online match left, lost the connection or is back: the screen shows who plays now.
     */
    void onlineChanged() {
        if (matchRunning) {
            showWhoPlays();
            panel.onlineChanged();
            restartTimer();
        }
    }

    /**
     * The room of the online match says that the computer starts or stops playing for the player who must act
     * (TD-15): that player's time ran out, or the player pressed "Play Myself".
     *
     * @param player the player
     * @param plays  {@code true} if the computer plays for that player now
     */
    void computerPlays(Player player, boolean plays) {
        if (!matchRunning || player == null) {
            return;
        }
        if (plays) {
            computerPlaysFor.add(player);
            turnTimer.reset();
            panel.setComputerPlaying(computerActs());
            updateTimerDisplay();
            panel.showAutoPlay(player);
        } else {
            computerPlaysFor.remove(player);
            panel.setComputerPlaying(computerActs());
            panel.showBackInControl(player);
            restartTimer();
        }
    }

    /**
     * An action of the online match was performed: the idle count starts again (FR-30).
     */
    void playerActed() {
        if (matchRunning) {
            restartTimer();
        }
    }

    /**
     * The window was rebuilt and the old one is closed: an online match opens again the window its game waits in.
     */
    void oldScreenClosed() {
        if (matchRunning && online != null) {
            online.screenRebuilt();
        }
    }

    /**
     * Starts showing the current match on {@link #panel}.
     */
    private void showMatch() {
        turnTimer = Game.TurnTimer.standard();
        paused = false;
        testPaused = false;
        computerPlaysFor.clear();
        matchRunning = true;
        panel.setTutorial(tutorial);
        panel.setTimerEnabled(timerEnabled);
        panel.bind(game.state(), gameId);
        if (online != null) {
            OnlinePlayController play = online;
            panel.setOnline(play.roomCode(), () -> play.isMine(game.playerToAct()), play::waitingText);
        }
        game.addListener(this);
        turnTimer.reset();
        updateTimerDisplay();
        lastTickMillis = System.nanoTime();
        ticker.start();
        Assets.Sound.setIntensity(game.tension());
        if (!tutorial) {
            testMode.attach(panel, game);
        }
        if (online == null && game.phase() == Game.Phase.SHOWING_NOTICE) {
            // The window was rebuilt while a notice was shown: it still ends by itself.
            game.notice().ifPresent(this::noticeRaised);
        } else if (online == null && computerOpponentActs()) {
            // A computer opponent begins, or it was its turn when the window was rebuilt: nobody presses for it.
            showWhoPlays();
            updateTimerDisplay();
            if (hasOnlyMove()) {
                panel.runWhenIdle(this::scheduleAutoMove);
            } else {
                scheduleAutoPlay();
            }
        }
    }

    /**
     * Ends the match now (Quit Game was confirmed): only players who already finished keep a place, and the normal
     * game-over path shows the result.
     */
    void quitConfirmed() {
        runSafely(() -> {
            if (matchRunning && !game.isOver()) {
                stopTimer(noticeTimer);
                stopTimer(autoPlayTimer);
                stopTimer(autoMoveTimer);
                panel.hideNotice();
                game.quit();
            }
        });
    }

    /**
     * Moves the running match to a rebuilt game screen (after the theme or language changed): it continues where it
     * was, and the current player gets a fresh countdown.
     *
     * @param newPanel the rebuilt game screen
     */
    void moveToPanel(GamePanel newPanel) {
        stop();
        panel = newPanel;
        showMatch();
    }

    /**
     * Pauses or resumes the match, for example while Settings is open: the turn timer stops counting, and the
     * computer's automatic actions (playing for an absent player, the only possible move, closing a notice) wait.
     *
     * @param pause {@code true} to pause, {@code false} to go on
     */
    void setPaused(boolean pause) {
        paused = pause;
        lastTickMillis = System.nanoTime();
    }

    /**
     * @return {@code true} while the match is paused (see {@link #setPaused(boolean)})
     */
    boolean isPaused() {
        return paused;
    }

    /**
     * Stops all timers and stops listening; used when the match is left or has ended.
     */
    void stop() {
        boolean wasActive = matchRunning;
        matchRunning = false;
        ticker.stop();
        stopTimer(noticeTimer);
        stopTimer(autoPlayTimer);
        stopTimer(autoMoveTimer);
        if (wasActive) {
            game.removeListener(this);
            panel.unbind();
        }
        testMode.detach();
    }

    /**
     * @return the match on screen, or {@code null}
     */
    Game currentGame() {
        return matchRunning ? game : null;
    }

    /**
     * @return the ID this match will have in the game history
     */
    int gameId() {
        return gameId;
    }

    /**
     * @return {@code true} while the match is on screen and not yet over (used to ask "leave the game?")
     */
    boolean isRunning() {
        return matchRunning && !game.isOver();
    }

    /**
     * Handles the Roll Dice button and the Space key. Ignored while an animation is still running, so a double click
     * cannot roll twice. While the computer plays for the player who must act, the same button says "Play Myself":
     * the player takes back control of this turn (TD-15).
     */
    @Override
    public void rollRequested() {
        runSafely(() -> {
            if (!matchRunning || game.isOver()) {
                return;
            }
            if (online != null) {
                online.rollPressed();
                return;
            }
            if (computerOpponentActs()) {
                return;
            }
            if (computerActs()) {
                takeBackControl();
                return;
            }
            if (game.phase() == Game.Phase.AWAITING_ROLL && !panel.isBusy()) {
                game.roll();
            }
        });
    }

    /**
     * The absent player is back: the computer stops playing for them and their turn timer starts again (TD-15).
     */
    private void takeBackControl() {
        Player player = game.playerToAct();
        computerPlaysFor.remove(player);
        stopTimer(autoPlayTimer);
        panel.setComputerPlaying(false);
        panel.showBackInControl(player);
        restartTimer();
    }

    /**
     * Handles a click on a highlighted piece: a move (FR-31) or the opponent piece of the "move an opponent back"
     * surprise (FR-49). The model checks that the choice is legal.
     *
     * @param piece the clicked piece
     */
    @Override
    public void pieceClicked(Piece piece) {
        runSafely(() -> {
            if (!matchRunning || panel.isBusy()) {
                return;
            }
            if (online != null) {
                online.piecePressed(piece);
                return;
            }
            if (computerOpponentActs()) {
                return;
            }
            if (computerActs() && (game.movablePieces().contains(piece) || game.victimChoices().contains(piece))) {
                // A real click: the player is back and plays this move themselves.
                takeBackControl();
            }
            if (game.phase() == Game.Phase.AWAITING_MOVE && game.movablePieces().contains(piece)) {
                game.move(piece);
            } else if (game.phase() == Game.Phase.CHOOSING_VICTIM && game.victimChoices().contains(piece)) {
                game.chooseVictim(piece);
            }
        });
    }

    /**
     * Opens the Rules window (FR-07). The window is modal, so this method returns only after it is closed; the
     * inactivity timer is paused for that time (FR-30).
     */
    @Override
    public void rulesRequested() {
        if (!matchRunning) {
            app.showGameRules();
            return;
        }
        paused = true;
        try {
            panel.showRules();
        } finally {
            paused = false;
            lastTickMillis = System.nanoTime();
        }
    }

    /**
     * Quit Game or Esc: the application asks for confirmation, then the match ends without a winner (unless somebody
     * already finished).
     */
    @Override
    public void quitRequested() {
        app.quitGameRequested();
    }

    /**
     * Runs every {@value #TICK_MILLIS} ms. Time only counts while the player really has to act: not during
     * animations, notices, automatic moves, questions, surprises or while the match is paused (the Rules window,
     * Settings, or the question whether to quit or exit). An online match is never paused, because the players at
     * the other computers go on; when the time is out there, the room is told, and the computer starts to play when
     * the room hands that back.
     */
    private void tick() {
        long now = System.nanoTime();
        long elapsed = (now - lastTickMillis) / 1_000_000;
        lastTickMillis = now;
        // In an elimination match the game decides here whether the time of the next player has come; it does so only
        // while it waits for a roll, and tells the screens itself.
        if (matchRunning && online == null && game != null && !game.isOver()) {
            game.eliminateIfDue();
        }
        if (!matchRunning || !timerEnabled || game.isOver() || paused && online == null || testPaused
                || computerActs()) {
            return;
        }
        if (!playerMustAct() || online == null && Speech.isBusy()) {
            // The time does not run while the game is still reading the situation aloud.
            return;
        }
        boolean wasWarning = turnTimer.isWarning();
        turnTimer.tick(elapsed);
        if (!wasWarning && turnTimer.isWarning()) {
            panel.showTimeWarning(game.playerToAct());
        }
        updateTimerDisplay();
        if (turnTimer.isExpired()) {
            if (online != null) {
                online.timeRanOut();
            } else {
                timeRunOut();
            }
        }
    }

    /**
     * @return {@code true} if the current player has to do something now (roll, choose a move or a victim) and no
     *         animation or window is in the way
     */
    private boolean playerMustAct() {
        Game.Phase phase = game.phase();
        boolean mustAct = phase == Game.Phase.AWAITING_ROLL || phase == Game.Phase.CHOOSING_VICTIM
                || phase == Game.Phase.AWAITING_MOVE && !hasOnlyMove();
        return mustAct && !panel.isBusy();
    }

    /**
     * TD-15: the time of the player who must act is out, so the computer plays for that player for the rest of this
     * turn only.
     */
    private void timeRunOut() {
        Player player = game.playerToAct();
        computerPlaysFor.add(player);
        turnTimer.reset();
        panel.setComputerPlaying(true);
        updateTimerDisplay();
        panel.showAutoPlay(player);
        scheduleAutoPlay();
    }

    /**
     * @return {@code true} if the computer plays for the player who must act now: a computer opponent always, a person
     *         whose time ran out for the rest of the turn (TD-15). An opponent who must answer or choose in another
     *         player's turn acts themselves, even while the computer plays that turn. In an online match the computer
     *         also plays for a player who left or lost the connection.
     */
    boolean computerActs() {
        Player actor = game.playerToAct();
        return actor.isComputer() || computerPlaysFor.contains(actor) || online != null && online.isAbsent(actor);
    }

    /**
     * @return {@code true} if the player who must act now is a computer opponent, so no press counts for it
     */
    private boolean computerOpponentActs() {
        return game.playerToAct().isComputer();
    }

    /**
     * Shows whether the computer plays for the player who must act now; the Roll Dice button then says "Play Myself".
     */
    private void showWhoPlays() {
        panel.setComputerPlaying(computerActs(), computerOpponentActs());
    }

    // ------------------------------------------------------------------ the timer controls of the test panel (NFR-30)

    /**
     * Switches the turn timer of the running test game on or off.
     *
     * @param on {@code true} for on
     */
    void setTestTimerOn(boolean on) {
        timerEnabled = on;
        turnTimer.reset();
        lastTickMillis = System.nanoTime();
        panel.setTimerEnabled(on);
        updateTimerDisplay();
    }

    /**
     * Sets the length of every turn of the running test game.
     *
     * @param seconds seconds per turn
     */
    void setTestTurnSeconds(int seconds) {
        turnTimer.setLimitSeconds(seconds);
        updateTimerDisplay();
    }

    /**
     * Sets the time left in the current turn.
     *
     * @param seconds seconds left
     */
    void setTestSecondsLeft(int seconds) {
        turnTimer.setRemainingSeconds(seconds);
        updateTimerDisplay();
    }

    /**
     * Stops or continues the countdown.
     *
     * @param pause {@code true} to stop it
     */
    void setTestPaused(boolean pause) {
        testPaused = pause;
        lastTickMillis = System.nanoTime();
        updateTimerDisplay();
    }

    /**
     * Ends the time of the current turn now, so the computer plays it.
     *
     * @throws IllegalStateException if the player has nothing to do now (a question, a surprise or an animation is
     *                               on), or the computer already plays this turn
     */
    void testTimeOutNow() {
        if (!matchRunning || game.isOver() || computerActs() || !playerMustAct()) {
            throw new IllegalStateException("The player has nothing to do now");
        }
        timeRunOut();
    }

    /**
     * @return {@code true} if the turn timer is on
     */
    boolean isTimerOn() {
        return timerEnabled;
    }

    /**
     * @return {@code true} if the admin paused the countdown on the test panel
     */
    boolean isTestPaused() {
        return testPaused;
    }

    /**
     * @return the countdown of the current turn
     */
    Game.TurnTimer turnTimer() {
        return turnTimer;
    }

    /**
     * Shows the turn countdown, or that the computer plays for the current player.
     */
    private void updateTimerDisplay() {
        panel.showTurnTimer(turnTimer);
        testMode.timerChanged(turnTimer, timerEnabled, testPaused);
    }

    /**
     * A new turn always belongs to the player again, with a full countdown: the computer only plays after that
     * countdown runs out (TD-15). An extra roll within the same turn continues as before. Either way the idle count
     * starts again.
     */
    @Override
    public void turnStarted(Player player, boolean extraRoll) {
        if (!extraRoll) {
            computerPlaysFor.clear();
            stopTimer(autoPlayTimer);
        }
        showWhoPlays();
        restartTimer();
        scheduleAutoPlay();
    }

    /**
     * A roll is an action, so the idle count starts again. When exactly one panther can move, it moves by itself
     * (TD-05); when several can, also after a 6 that lets any castle panther out, the player chooses.
     */
    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        restartTimer();
        if (hasOnlyMove()) {
            panel.runWhenIdle(this::scheduleAutoMove);
        } else {
            scheduleAutoPlay();
        }
    }

    /**
     * @return {@code true} if exactly one panther can move now, so there is nothing to choose
     */
    private boolean hasOnlyMove() {
        return game.phase() == Game.Phase.AWAITING_MOVE && game.legalMoves().size() == 1;
    }

    /**
     * A move ends the automatic move that was waiting, and the music grows more intense as panthers reach home.
     */
    @Override
    public void pieceMoved(Move.Result result) {
        stopTimer(autoMoveTimer);
        Assets.Sound.setIntensity(game.tension());
    }

    /**
     * Plays the only possible move after a short pause, so players can see which panther moves (TD-05).
     */
    private void scheduleAutoMove() {
        if (online != null) {
            // In an online match one computer sends the move for all (see OnlinePlayController).
            return;
        }
        stopTimer(autoMoveTimer);
        autoMoveTimer = new Timer(AUTO_MOVE_DELAY_MILLIS, e -> runSafely(() -> {
            if (waitWhilePaused(e)) {
                return;
            }
            if (matchRunning && hasOnlyMove()) {
                game.move(game.legalMoves().get(0).piece());
            }
        }));
        autoMoveTimer.setRepeats(false);
        autoMoveTimer.start();
    }

    /**
     * Opens the question window once the move has been shown (FR-42). The computer answers only for a player it plays
     * for (TD-15).
     */
    @Override
    public void questionAsked(Player player, Question question) {
        afterAnimation(() -> {
            if (game.phase() != Game.Phase.AWAITING_ANSWER) {
                return;
            }
            showWhoPlays();
            if (online != null) {
                online.showQuestion(player, question);
                return;
            }
            // A computer opponent answers as well as its skill lets it; for an absent person the computer guesses.
            int autoChoice = !computerActs() ? -1 : player.computer()
                    .map(skill -> skill.strategy().chooseAnswer(question, rng))
                    .orElseGet(() -> Question.computerAnswer(question, rng));
            panel.showQuestion(player, question, autoChoice, this);
        });
    }

    /**
     * Counts the answer for the statistics of the administrator. Only what people answer counts: not the computer
     * opponents, not the computer's guess for an absent player and not a test game; in an online match every computer
     * counts the answers of its own player.
     */
    @Override
    public void questionAnswered(Game.Answer answer) {
        boolean ownAnswer = online == null || online.isMine(answer.player());
        if (ownAnswer && !computerActs() && !game.isTestGame()) {
            app.questionStats().record(answer.question(), answer.chosenIndex());
        }
    }

    /**
     * Opens the surprise window once the move has been shown; OK applies the event (FR-47). The computer presses OK
     * only for a player it plays for (TD-15).
     */
    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        afterAnimation(() -> {
            if (game.phase() != Game.Phase.SHOWING_SURPRISE) {
                return;
            }
            showWhoPlays();
            if (online != null) {
                online.showSurprise(event);
                return;
            }
            panel.showSurprise(event, computerActs(), this);
        });
    }

    /**
     * The player picked an answer in the question window: the game decides whether it is right (FR-43, FR-44).
     */
    @Override
    public Game.Answer answerChosen(int index) {
        return game.answer(index);
    }

    /**
     * The question window has closed: the idle count starts again and the answer moves the piece.
     */
    @Override
    public void questionClosed() {
        if (online != null || !matchRunning) {
            // In an online match the room already let the game continue.
            playerActed();
            return;
        }
        restartTimer();
        runSafely(() -> {
            if (matchRunning && game.phase() == Game.Phase.SHOWING_ANSWER) {
                game.continueAfterAnswer();
            }
        });
    }

    /**
     * The surprise window has closed: the idle count starts again and the event is applied (FR-47).
     */
    @Override
    public void surpriseClosed() {
        if (online != null || !matchRunning) {
            // In an online match the room already applied the event.
            playerActed();
            return;
        }
        restartTimer();
        runSafely(() -> {
            if (matchRunning && game.phase() == Game.Phase.SHOWING_SURPRISE) {
                game.acknowledgeSurprise();
            }
        });
    }

    /**
     * The player must click an opponent piece (FR-49); the computer chooses for an absent player.
     */
    @Override
    public void victimRequested(Game.SurpriseEvent event) {
        restartTimer();
        showWhoPlays();
        scheduleAutoPlay();
    }

    /**
     * While the computer plays for an absent player (TD-15): performs the next action the game waits for (roll, move
     * or choose an opponent piece) after a short pause, so everyone can follow it. Questions and surprises are
     * answered inside their windows.
     */
    private void scheduleAutoPlay() {
        if (online != null || !computerActs()) {
            // In an online match one computer sends the computer's play for all (see OnlinePlayController).
            return;
        }
        panel.runWhenIdle(() -> {
            stopTimer(autoPlayTimer);
            autoPlayTimer = new Timer(Popups.AUTO_PLAY_DELAY_MILLIS, e -> runSafely(() -> {
                if (waitWhilePaused(e) || !matchRunning || !computerActs()) {
                    return;
                }
                if (panel.isBusy()) {
                    // The screen still plays something (such as the opening of a new match): the computer acts once it
                    // is over, so its turn is never lost.
                    Timer timer = (Timer) e.getSource();
                    panel.runWhenIdle(timer::restart);
                    return;
                }
                switch (game.phase()) {
                    case AWAITING_ROLL -> game.roll();
                    case AWAITING_MOVE -> {
                        if (!hasOnlyMove()) {
                            game.move(computerMove().piece());
                        }
                    }
                    case CHOOSING_VICTIM -> game.chooseVictim(computerVictim());
                    default -> {
                    }
                }
            }));
            autoPlayTimer.setRepeats(false);
            autoPlayTimer.start();
        });
    }

    /**
     * @return the move of the computer: as the skill of a computer opponent decides, or the standard choice for an
     *         absent person (TD-15)
     */
    private Move computerMove() {
        List<Move> moves = game.legalMoves();
        return game.playerToAct().computer().map(skill -> skill.strategy().chooseMove(moves, game.level(), game.players(),
                rng))
                .orElseGet(() -> Move.chooseMove(moves, game.players()));
    }

    /**
     * @return the opponent panther the computer sends back, chosen like {@link #computerMove()}
     */
    private Piece computerVictim() {
        List<Piece> victims = game.surprise().orElseThrow().victims();
        return game.playerToAct().computer().map(skill -> skill.strategy().chooseVictim(victims, rng))
                .orElseGet(() -> Move.chooseVictim(victims));
    }

    /**
     * While the Rules window or Settings is open, an automatic action does not happen behind it: its timer starts
     * again, and the action is tried once more when the time is up. It also waits while the game is read aloud, so a
     * player who listens can follow every step of the computer.
     *
     * @param event the event of the timer that fired
     * @return {@code true} if the match is paused and the action must wait
     */
    private boolean waitWhilePaused(ActionEvent event) {
        if (!paused && !Speech.isBusy()) {
            return false;
        }
        ((Timer) event.getSource()).restart();
        return true;
    }

    /**
     * The players clicked the notice away: the game continues at once.
     */
    @Override
    public void noticeClosed() {
        runSafely(() -> {
            if (online != null) {
                if (matchRunning) {
                    online.noticePressed();
                }
                return;
            }
            stopTimer(noticeTimer);
            if (matchRunning && game.phase() == Game.Phase.SHOWING_NOTICE) {
                game.acknowledgeNotice();
            }
        });
    }

    /**
     * Keeps a notice in the middle of the board for a few seconds (FR-29, TD-10), then lets the game continue.
     */
    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        if (online != null) {
            // In an online match one computer closes the notice for all (see OnlinePlayController).
            return;
        }
        panel.runWhenIdle(() -> {
            stopTimer(noticeTimer);
            noticeTimer = new Timer(GamePanel.NOTICE_DISPLAY_MILLIS, e -> runSafely(() -> {
                if (waitWhilePaused(e)) {
                    return;
                }
                if (matchRunning && game.phase() == Game.Phase.SHOWING_NOTICE) {
                    game.acknowledgeNotice();
                }
            }));
            noticeTimer.setRepeats(false);
            noticeTimer.start();
        });
    }

    /**
     * Stops the timer and opens the game-over screen once the winning move has finished animating.
     */
    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        ticker.stop();
        computerPlaysFor.clear();
        panel.setComputerPlaying(false);
        updateTimerDisplay();
        panel.runWhenIdle(() -> {
            if (matchRunning) {
                app.matchFinished(game, gameId);
            }
        });
    }

    /**
     * Runs a task after the current animation, outside the model call that triggered it.
     */
    private void afterAnimation(Runnable task) {
        SwingUtilities.invokeLater(() -> panel.runWhenIdle(() -> SwingUtilities.invokeLater(() -> {
            if (matchRunning) {
                task.run();
            }
        })));
    }

    /**
     * The player just acted: the 60-second idle count starts again (FR-30).
     */
    private void restartTimer() {
        turnTimer.reset();
        lastTickMillis = System.nanoTime();
        updateTimerDisplay();
    }

    /**
     * Stops a Swing timer if it exists.
     */
    private static void stopTimer(Timer timer) {
        if (timer != null) {
            timer.stop();
        }
    }

    /**
     * Runs a player action and shows an error dialog instead of crashing if something unexpected goes wrong.
     */
    private void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            Popups.Message.unexpectedError(panel, ex);
        }
    }
}
