package controller;

import model.ComputerPlayer;
import model.DailyChallenge;
import model.Game;
import model.Piece;
import model.Player;
import model.PlayerAccounts;
import model.Question;
import view.Assets;
import view.BoardPanel;
import view.DailyChallengePanel;
import view.GamePanel;
import view.Theme;

import javax.swing.SwingUtilities;
import java.awt.Color;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The daily challenge: fills the Daily challenge screen, starts the game of the day on the game screen, shows the
 * ghost of the player's best try next to the player, ends the game when the task is done or the rolls are used up,
 * keeps the best try at this computer and tells the Panther server about a finished try of a logged-in player.
 */
final class DailyChallengeController implements DailyChallengePanel.Listener, Game.Listener {

    /**
     * What the controller needs from the app around it.
     */
    interface Host {

        /**
         * Shows the game of the day on the game screen.
         *
         * @param game the game of the day
         * @return the game screen that shows it
         */
        GamePanel play(Game game);

        /** Opens the Daily challenge screen. */
        void showChallengeScreen();

        /** Opens the main menu. */
        void showMenu();
    }

    private final Host host;
    private DailyChallengePanel panel;
    private final PlayerAccountController account;
    private final DailyChallenge.Store store;
    private final Supplier<Collection<Question>> questions;
    private final Clock clock;
    /** {@code true} while the screen shows today, {@code false} for yesterday. */
    private boolean today = true;
    /** What the server said about the shown day, or {@code null}. */
    private PlayerAccounts.ChallengeDay served;
    private String note = "";
    private Game game;
    private DailyChallenge.Run run;
    private DailyChallenge.Best ghost;
    private LocalDate playedDay;
    private GamePanel gamePanel;
    private boolean ended;

    /**
     * @param host      the app around the controller
     * @param panel     the Daily challenge screen
     * @param account   the logged-in player, if any
     * @param dataDir   the data folder of the game, where the best tries are kept
     * @param questions gives the questions of the question bank
     * @param clock     tells the day; the day of the challenge changes at 00:00 UTC
     */
    DailyChallengeController(Host host, DailyChallengePanel panel, PlayerAccountController account, Path dataDir,
                             Supplier<Collection<Question>> questions, Clock clock) {
        this.host = host;
        this.panel = panel;
        this.account = account;
        this.store = new DailyChallenge.Store(dataDir);
        this.questions = questions;
        this.clock = clock;
        panel.setListener(this);
    }

    /**
     * The Daily challenge screen was rebuilt (a new language or appearance): the new one is used from now on.
     *
     * @param screen the new screen
     * @return this controller
     */
    DailyChallengeController onScreen(DailyChallengePanel screen) {
        panel = screen;
        screen.setListener(this);
        if (opened) {
            // The new screen shows the day that was open, as the old one did.
            fill();
        }
        return this;
    }

    /** {@code true} once the screen was opened, so a screen that replaces it is filled as well. */
    private boolean opened;

    /**
     * @return today, by the clock of the challenge
     */
    private LocalDate now() {
        return LocalDate.now(clock);
    }

    /**
     * Opens the Daily challenge screen on today.
     */
    void open() {
        opened = true;
        today = true;
        panel.showResult(null, true);
        refresh();
        host.showChallengeScreen();
    }

    /**
     * Fills the screen for the chosen day: at once from this computer, then with the list of the Panther server.
     */
    private void refresh() {
        served = null;
        note = account.isLoggedIn() ? "" : Assets.Texts.get("challenge.logIn");
        fill();
        if (!account.isLoggedIn()) {
            return;
        }
        boolean asked = today;
        account.call((client, token) -> client.challengeDay(token, asked ? 0 : 1), (day, problem) -> {
            if (asked != today) {
                return;
            }
            served = day;
            note = day == null ? Assets.Texts.get("challenge.offline") : "";
            fill();
        });
    }

    private void fill() {
        LocalDate day = today ? now() : now().minusDays(1);
        Game preview = DailyChallenge.build(day, you(), rival(), questions.get());
        int best = store.best(day).map(DailyChallenge.Best::rolls).orElse(-1);
        List<Boolean> week = store.week(now());
        int streak = store.streak(now());
        List<DailyChallengePanel.Row> rows = List.of();
        if (served != null) {
            rows = served.best().stream().map(row -> new DailyChallengePanel.Row(row.name(), row.rolls())).toList();
            // The days of a logged-in player follow the account, also from another computer.
            if (served.week().size() == 7 && served.streak() >= streak) {
                week = served.week();
                streak = served.streak();
            }
            if (best < 0) {
                best = served.mine();
            }
        }
        panel.show(day, today, preview.state(), best, week, streak, rows, note);
    }

    /**
     * @return the player of the challenge: the logged-in player with the color of the profile, or You in green
     */
    private Player.Setup you() {
        return account.profile()
                .map(profile -> new Player.Setup(profile.name(), Player.Color.of(profile.color())))
                .orElseGet(() -> new Player.Setup(Assets.Texts.plain("tutorial.you"), Player.Color.PRESETS.get(0)));
    }

    /**
     * @return the rival: a computer player in the first ready-made color that is easy to tell from the player's
     */
    private Player.Setup rival() {
        Player.Color mine = you().color();
        // Red first, as the rival of the concept; then the other ready-made colors.
        Player.Color color = java.util.stream.Stream.concat(java.util.stream.Stream.of(Player.Color.PRESETS.get(3)),
                        Player.Color.PRESETS.stream())
                .filter(preset -> !preset.isTooSimilarTo(mine)).findFirst().orElse(Player.Color.PRESETS.get(3));
        return new Player.Setup(Assets.Texts.plain("challenge.rival"), color, ComputerPlayer.Skill.MEDIUM);
    }

    @Override
    public void challengeClosed() {
        host.showMenu();
    }

    @Override
    public void challengeDayChosen(boolean today) {
        if (this.today != today) {
            this.today = today;
            refresh();
        }
    }

    @Override
    public void challengePlayRequested() {
        playedDay = now();
        game = DailyChallenge.build(playedDay, you(), rival(), questions.get());
        run = new DailyChallenge.Run(game);
        ghost = store.best(playedDay).orElse(null);
        ended = false;
        game.addListener(this);
        gamePanel = host.play(game);
        showGhost();
    }

    /**
     * @param match a match
     * @return {@code true} if it is the game of the daily challenge
     */
    boolean isChallenge(Game match) {
        return match != null && match == game;
    }

    /**
     * @return the game of the try that is being played, or {@code null}
     */
    Game game() {
        return game;
    }

    /**
     * @return the try that is being played, if any
     */
    Optional<DailyChallenge.Run> run() {
        return Optional.ofNullable(game == null ? null : run);
    }

    /**
     * Shows the ghost over the square where the leading panther of the best try stood after as many rolls as the
     * player rolled now, and the line of the top bar.
     */
    private void showGhost() {
        if (gamePanel == null || game == null) {
            return;
        }
        BoardPanel board = gamePanel.boardPanel();
        int roll = run.rolls();
        if (ghost == null) {
            board.setGhost(null, Color.GRAY);
            gamePanel.setTopNote(Assets.Texts.get("challenge.youPill", Math.max(1, run.counted() + 1),
                    DailyChallenge.ROLL_LIMIT));
            return;
        }
        Piece piece = run.player().pieces().get(0);
        // Before the first roll the ghost stands where the best try stood after its first roll.
        int place = ghost.ghostAt(Math.max(1, roll));
        board.setGhost(place < 0 || place >= piece.path().size() ? null : piece.path().get(place),
                Theme.colorOf(run.player().color()));
        gamePanel.setTopNote(Assets.Texts.get("challenge.ghostPill", ghost.rolls(), Math.max(1, roll)));
    }

    /**
     * After every step of the game: the ghost moves on, and the game ends once the task is done or the rolls are
     * used up and the game waits for the next roll.
     */
    private void stepDone() {
        showGhost();
        SwingUtilities.invokeLater(this::endIfOver);
    }

    /**
     * Ends the game of the challenge if the try is over and the game waits for a roll.
     */
    void endIfOver() {
        if (game != null && !ended && run.isOver() && game.phase() == Game.Phase.AWAITING_ROLL) {
            ended = true;
            game.testControls().finishNow();
        }
    }

    @Override
    public void diceRolled(Player player, model.Dice.Roll roll) {
        stepDone();
    }

    @Override
    public void pieceMoved(model.Move.Result result) {
        stepDone();
    }

    @Override
    public void turnStarted(Player player, boolean extraRoll) {
        stepDone();
    }

    @Override
    public void questionAnswered(Game.Answer answer) {
        stepDone();
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        ended = true;
    }

    /**
     * The game of the challenge left the game screen: a finished try is kept if it is the best of the day, a
     * logged-in player's try goes to the Panther server, and the Daily challenge screen opens with the result.
     *
     * @param match the game that ended
     */
    void finished(Game match) {
        if (!isChallenge(match)) {
            return;
        }
        DailyChallenge.Run played = run;
        LocalDate day = playedDay;
        boolean quit = match.wasQuitEarly() && !played.isOver();
        if (gamePanel != null) {
            gamePanel.setChallenge(false);
        }
        game = null;
        gamePanel = null;
        today = true;
        if (quit) {
            panel.showResult(null, true);
        } else if (played.isDone()) {
            boolean best = store.keep(day, played);
            String text = Assets.Texts.get("challenge.done.title") + " "
                    + Assets.Texts.get("challenge.done.text", played.counted())
                    + (best ? " " + Assets.Texts.get("challenge.done.best") : "");
            panel.showResult(text, true);
            if (account.isLoggedIn()) {
                int rolls = played.counted();
                account.call((client, token) -> client.challengeDone(token, rolls), (coins, problem) -> {
                    if (coins != null && coins > 0) {
                        panel.showResult(text + " " + Assets.Texts.get("challenge.done.coins", coins), true);
                        account.refresh(ignored -> { });
                    }
                    refresh();
                });
            }
        } else {
            panel.showResult(Assets.Texts.get("challenge.failed.title") + ". "
                    + Assets.Texts.get("challenge.failed.text", DailyChallenge.ROLL_LIMIT), false);
        }
        refresh();
        host.showChallengeScreen();
    }
}
