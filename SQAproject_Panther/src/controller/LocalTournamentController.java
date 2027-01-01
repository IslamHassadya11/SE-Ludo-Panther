package controller;

import model.Game;
import model.Player;
import model.QuestionBank;
import model.SavedGame;
import model.Tournament;
import view.Assets;
import view.LocalTournamentPanel;
import view.TournamentPanel;
import view.TournamentWinnerPanel;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The tournament at this computer: takes the players and the first games from its screen, keeps the tournament in
 * the model, shows the bracket, and starts the games one after another, each a match of one against one on the game
 * screen. When a match ends its winner moves on in the bracket. No server is needed, and the tournament lives as long
 * as the program is open.
 */
final class LocalTournamentController implements LocalTournamentPanel.Listener, TournamentPanel.Listener {

    /**
     * What the controller needs from the app around it.
     */
    interface Host {

        /** Opens the screen Tournament at this computer. */
        void showSetupScreen();

        /** Opens the bracket of the tournament at this computer. */
        void showBracketScreen();

        /** Opens the New Game screen, where the tournament was opened from. */
        void showNewGame();

        /** Opens the main menu. */
        void showMenu();

        /**
         * Asks a question with Yes and No.
         *
         * @param question the question
         * @return {@code true} if the players said yes
         */
        boolean confirm(String question);

        /**
         * Starts a match on the game screen.
         *
         * @param game the match
         */
        void play(Game game);

        /**
         * Shows the game-over screen of a game of the tournament that was played before, with its awards and its
         * recap.
         *
         * @param game the game
         */
        default void showFinished(Game game) {
        }

        /**
         * Shows the screen Tournament winner.
         */
        default void showWinnerScreen() {
        }

        /**
         * Says which stage of the tournament the game on the game screen is.
         *
         * @param stage Quarter final, Semi final or Final
         */
        default void showStage(String stage) {
        }

        /**
         * Tells the players why a match cannot start.
         *
         * @param problem what is wrong
         * @param fix     what to do about it
         */
        void explain(String problem, String fix);
    }

    private final Host host;
    private LocalTournamentPanel setup;
    private TournamentPanel bracket;
    /** The tournament, or {@code null} while none is played. */
    private Tournament cup;
    /** The players of the tournament by their names in small letters, as they were chosen on the screen. */
    private final Map<String, Player.Setup> players = new HashMap<>();
    /** The game of the tournament that is on the game screen, or -1, and its match. */
    private int playing = Tournament.NOBODY;
    private Game match;
    /** A line next to the key of the bracket, such as that a game was not played to the end. */
    private String notice = "";
    /** The games that were played, by their numbers, for the versus cards and Game recap. */
    private final Map<Integer, Game> played = new HashMap<>();
    /** The game that ended last and whose versus card was not shown yet, or nobody. */
    private int justPlayed = Tournament.NOBODY;
    /** The player who quit the game on the game screen, or {@code null}. */
    private Player quitter;
    /** {@code true} if the game that ended last was decided by a player who quit it. */
    private boolean endedByQuit;
    private TournamentWinnerPanel winner;

    /**
     * @param host    the app around this controller
     * @param setup   the screen Tournament at this computer
     * @param bracket the bracket of the tournament at this computer
     */
    LocalTournamentController(Host host, LocalTournamentPanel setup, TournamentPanel bracket) {
        this.host = host;
        onScreens(setup, bracket);
    }

    /**
     * Moves the controller to new screens (after the language or the look changed); a tournament that is being
     * played stays.
     *
     * @param newSetup   the new screen Tournament at this computer
     * @param newBracket the new bracket
     * @return this controller
     */
    LocalTournamentController onScreens(LocalTournamentPanel newSetup, TournamentPanel newBracket) {
        setup = newSetup;
        bracket = newBracket;
        setup.setListener(this);
        bracket.setListener(this);
        if (cup != null) {
            fill();
        }
        return this;
    }

    /**
     * Opens the screen Tournament at this computer with its defaults. A level whose questions cannot be read cannot
     * be chosen.
     */
    void open() {
        setup.reset();
        Set<Game.Level> playable = EnumSet.noneOf(Game.Level.class);
        for (Game.Level level : Game.Level.values()) {
            if (QuestionBank.instance().canPlay(level)) {
                playable.add(level);
            }
        }
        setup.setPlayableLevels(playable);
        host.showSetupScreen();
    }

    /**
     * @return {@code true} while a tournament is played at this computer
     */
    boolean isActive() {
        return cup != null;
    }

    /**
     * @param game a match
     * @return {@code true} if it is the game of the tournament that is on the game screen
     */
    boolean isGame(Game game) {
        return game != null && game == match;
    }

    /**
     * @param game the game of the tournament on the game screen
     * @return the player who is out if Quit Game is confirmed now: the person whose turn it is, or the person of
     *         the game when the computer is playing; empty for a game of two computers, which is only watched
     */
    java.util.Optional<Player> wouldQuit(Game game) {
        if (!isGame(game)) {
            return java.util.Optional.empty();
        }
        Player now = game.currentPlayer();
        if (now.computer().isEmpty()) {
            return java.util.Optional.of(now);
        }
        return game.players().stream().filter(player -> player.computer().isEmpty()).findFirst();
    }

    /**
     * Quit Game was confirmed in the game of the tournament: this player loses it and is out of the tournament.
     *
     * @param player the player who quits
     */
    void quitBy(Player player) {
        quitter = player;
    }

    /**
     * A match ended. If it was the game of the tournament and it was played to its end, its winner moves on. A game
     * a player quit is lost by that player, who is out of the tournament; the other player moves on. A watched game
     * of two computers that was closed is still to play.
     *
     * @param game the match that ended
     */
    void finished(Game game) {
        if (!isGame(game)) {
            return;
        }
        boolean decided = !game.wasQuitEarly() && cup.take(playing, game);
        if (!decided && quitter != null && game.players().size() == 2) {
            Tournament.Bout bout = cup.snapshot().bouts().get(playing);
            Player first = game.players().get(0);
            cup.score(playing, first.finishedCount(), game.players().get(1).finishedCount());
            // The names in a tournament differ, so the name says which of the two players quit.
            cup.leave(quitter.name().equals(first.name()) ? bout.a() : bout.b());
            decided = true;
            endedByQuit = true;
        } else {
            endedByQuit = false;
        }
        notice = decided ? "" : Assets.Texts.get("tournament.local.note.notPlayed");
        if (decided) {
            if (!endedByQuit) {
                // A game that was played to its end can be looked at again with Game recap.
                played.put(playing, game);
            }
            justPlayed = playing;
        }
        quitter = null;
        playing = Tournament.NOBODY;
        match = null;
    }

    /**
     * @return {@code true} if the game that ended last was decided by a player who quit it: it has no awards to
     *         show, so the way leads straight back to the bracket
     */
    boolean endedByQuit() {
        return endedByQuit && justPlayed != Tournament.NOBODY;
    }

    /**
     * Shows where the tournament stands after a game: its bracket with the versus card of the game that just ended
     * over it, or the screen Tournament winner once the final is won.
     */
    void showBracket() {
        if (cup == null) {
            return;
        }
        fill();
        int ended = justPlayed;
        justPlayed = Tournament.NOBODY;
        if (ended == Tournament.FINAL && cup.snapshot().champion().isPresent() && winner != null) {
            winner.show(cup.snapshot());
            host.showWinnerScreen();
            return;
        }
        host.showBracketScreen();
        if (ended != Tournament.NOBODY && hasVersus(ended)) {
            javax.swing.SwingUtilities.invokeLater(() -> openVersus(ended));
        }
    }

    /**
     * Gives the tournament its screen Tournament winner.
     *
     * @param screen the screen
     * @return this controller
     */
    LocalTournamentController withWinnerScreen(TournamentWinnerPanel screen) {
        winner = screen;
        screen.setListener(new TournamentWinnerPanel.Listener() {
            @Override
            public void winnerBracketChosen() {
                if (cup != null) {
                    fill();
                    host.showBracketScreen();
                }
            }

            @Override
            public void winnerNewChosen() {
                cup = null;
                players.clear();
                played.clear();
                open();
            }

            @Override
            public void winnerMenuChosen() {
                cup = null;
                players.clear();
                played.clear();
                host.showMenu();
            }
        });
        if (cup != null && cup.snapshot().champion().isPresent()) {
            screen.show(cup.snapshot());
        }
        return this;
    }

    /** @return {@code true} if the game has a versus card: it was played and both of its players are known. */
    private boolean hasVersus(int bout) {
        if (cup == null) {
            return false;
        }
        Tournament.Bout game = cup.snapshot().bouts().get(bout);
        return game.state() == Tournament.BoutState.DONE && game.a() != Tournament.NOBODY
                && game.b() != Tournament.NOBODY && game.winner() != Tournament.NOBODY;
    }

    /**
     * Opens the versus card of a played game over the bracket; Game recap on it leads to the game-over screen of
     * that game.
     */
    private void openVersus(int bout) {
        if (!hasVersus(bout)) {
            return;
        }
        Game game = played.get(bout);
        if (bracket.showVersus(cup.snapshot(), bout, game != null) && game != null) {
            host.showFinished(game);
        }
    }

    /** @return the game that is played next, or -1 when the tournament is decided. */
    private int next() {
        return cup.snapshot().current();
    }

    private void fill() {
        Tournament.Snapshot now = cup.snapshot();
        int next = next();
        // Who plays next and who the champion is stand on the ribbons of the bracket; only a note about the last
        // game is passed as words.
        bracket.showLocal(now, next, notice);
    }

    // ------------------------------------------------------------------ the screen Tournament at this computer

    @Override
    public void localTournamentClosed() {
        host.showNewGame();
    }

    @Override
    public List<Player.SetupProblem> localTournamentProblems(List<Player.Setup> chosen) {
        return Tournament.drawProblems(chosen);
    }

    /**
     * Start tournament: the tournament is made with the chosen first games and its bracket shows.
     */
    @Override
    public void localTournamentStartRequested(Game.Level level, List<Player.Setup> inGames) {
        if (!Tournament.drawProblems(inGames).isEmpty()) {
            return;
        }
        if (!QuestionBank.instance().canPlay(level)) {
            host.explain(QuestionBank.instance().loadProblem().map(problem -> Assets.Texts.get("bank.problem."
                    + problem.name())).orElse(Assets.Texts.get("bank.easyOnly")), Assets.Texts.get("bank.easyOnly"));
            return;
        }
        List<Tournament.Entrant> entrants = new ArrayList<>();
        players.clear();
        for (Player.Setup player : inGames) {
            entrants.add(new Tournament.Entrant(player.trimmedName(), player.color().rgb(), false));
            players.put(player.trimmedName().toLowerCase(Locale.ROOT), player);
        }
        cup = Tournament.drawn(level, entrants);
        playing = Tournament.NOBODY;
        match = null;
        notice = "";
        played.clear();
        justPlayed = Tournament.NOBODY;
        showBracket();
    }

    // ------------------------------------------------------------------ the bracket

    /**
     * Back on the bracket: a tournament that is not decided closes only after the players agreed, since it is not
     * kept; then the main menu shows.
     */
    @Override
    public void tournamentClosed() {
        if (cup == null) {
            host.showMenu();
            return;
        }
        boolean decided = cup.snapshot().stage() == Tournament.Stage.DONE;
        if (decided || host.confirm(Assets.Texts.get("tournament.local.closeConfirm"))) {
            cup = null;
            players.clear();
            played.clear();
            host.showMenu();
        }
    }

    @Override
    public void tournamentQuitRequested() {
        tournamentClosed();
    }

    @Override
    public void tournamentBoutChosen(int bout) {
        openVersus(bout);
    }

    @Override
    public void tournamentStartRequested() {
        // The tournament at this computer starts on its own screen.
    }

    /**
     * Play next game: the two players of the next game play a match of one against one on the game screen. A game
     * of two computers is only watched, and starts after the players agreed to watch it.
     */
    @Override
    public void tournamentPlayRequested() {
        if (cup == null || next() < 0) {
            return;
        }
        Tournament.Snapshot now = cup.snapshot();
        int bout = next();
        List<Player.Setup> two = new ArrayList<>();
        for (int entrant : new int[]{now.bouts().get(bout).a(), now.bouts().get(bout).b()}) {
            two.add(players.get(now.entrants().get(entrant).name().toLowerCase(Locale.ROOT)));
        }
        if (SetupController.onlyComputers(two) && !host.confirm(Assets.Texts.get("setup.viewerConfirm"))) {
            return;
        }
        Game game;
        try {
            game = SavedGame.newGame(now.level(), Game.Mode.CLASSIC, false, false, two,
                    QuestionBank.instance().questions());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            host.explain(Assets.Texts.get("game.cannotStart", ex.getMessage()),
                    Assets.Texts.get("game.cannotStartFix"));
            return;
        }
        playing = bout;
        match = game;
        notice = "";
        quitter = null;
        host.play(game);
        host.showStage(TournamentPanel.roundName(bout));
    }

    @Override
    public void tournamentWatchRequested(int bout) {
        // Every game of the tournament at this computer is played on its game screen; there is nothing to watch.
    }
}
