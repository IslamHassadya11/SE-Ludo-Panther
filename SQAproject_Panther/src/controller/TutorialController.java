package controller;

import model.*;
import view.Assets;
import view.GamePanel;
import view.TutorialCard;

import java.awt.Rectangle;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

/**
 * The tutorial (round 2, F20): a short guided Medium game against a Rookie computer, in 12 steps. Every step puts the
 * board in the right place and chooses the next roll, so what the step explains really happens when you roll. The
 * step card offers Back, Next and Skip at any time. The tutorial game is a test game of the model, so it is never
 * saved to the game history and unlocks no achievements.
 */
final class TutorialController implements TutorialCard.Listener {

    /**
     * The steps, in order: what they show on the board, and where the spotlight is.
     */
    enum Step {
        /** The board, your castle and the turn order. */
        BOARD,
        /** Roll the dice (button or Space). */
        ROLL,
        /** A 6 brings a panther out of the castle. */
        SIX,
        /** Choose a panther: the arrow shows where it lands. */
        CHOOSE,
        /** Star and start squares are safe. */
        SAFE,
        /** Eating: land on an opponent (CHOMP!). */
        EAT,
        /** Question squares (Medium and Hard). */
        QUESTION,
        /** Surprise squares. */
        SURPRISE,
        /** The Boost die (Medium and Hard). */
        BOOST,
        /** The 60-second turn timer. */
        TIMER,
        /** The home lane and the center. */
        HOME_LANE,
        /** Bringing all four home: you win! */
        WIN
    }

    private final AppController app;
    private Game game;
    private Player you;
    private Player computer;
    private GamePanel screen;
    private TutorialCard card;
    private int step;

    /**
     * @param app the application controller
     */
    TutorialController(AppController app) {
        this.app = app;
    }

    /**
     * @return {@code true} while the tutorial is running
     */
    boolean isRunning() {
        return card != null;
    }

    /**
     * @param match a match
     * @return {@code true} if it is the tutorial's game
     */
    boolean isTutorial(Game match) {
        return match != null && match == game;
    }

    /**
     * Starts the tutorial: builds its game and shows the first step.
     *
     * @param gameScreen the game screen the tutorial is played on
     * @return the tutorial's game, for the game controller to run
     */
    Game start(GamePanel gameScreen) {
        stop();
        SecureRandom rng = new SecureRandom();
        Game.Level level = Game.Level.MEDIUM;
        List<Player.Setup> players = List.of(
                new Player.Setup(Assets.Texts.plain("tutorial.you"), color("Green")),
                new Player.Setup(Assets.Texts.plain("tutorial.computer"), color("Yellow"), ComputerPlayer.Skill.EASY));
        Board board = Board.build(level, Board.Seat.forPlayers(players.size()), rng);
        game = Game.testGame(level, board, players, Dice.forLevel(level, rng),
                new Dice.Boosted(rng, Dice.ULTRA_BOOST_FACES), QuestionBank.instance().newDeck(rng),
                () -> Surprise.draw(rng), rng, Clock.systemUTC());
        you = game.players().stream().filter(p -> p.computer().isEmpty()).findFirst().orElseThrow();
        computer = game.players().stream().filter(p -> p.computer().isPresent()).findFirst().orElseThrow();
        screen = gameScreen;
        step = 0;
        return game;
    }

    /**
     * Shows the first step, once the game screen is on screen.
     */
    void showFirstStep() {
        if (game == null) {
            return;
        }
        card = TutorialCard.over(screen, this);
        show();
    }

    /**
     * Moves a running tutorial to the game screen that replaced the old one, at the step it was on.
     *
     * @param gameScreen the new game screen
     */
    void moveTo(GamePanel gameScreen) {
        if (game == null || card == null) {
            return;
        }
        card.close();
        screen = gameScreen;
        card = TutorialCard.over(screen, this);
        show();
    }

    /**
     * Ends the tutorial and takes the card away.
     */
    void stop() {
        if (card != null) {
            card.close();
        }
        card = null;
    }

    @Override
    public void backChosen() {
        if (step > 0) {
            step--;
            show();
        }
    }

    @Override
    public void nextChosen() {
        if (step < Step.values().length - 1) {
            step++;
            show();
        } else {
            app.tutorialCompleted();
        }
    }

    @Override
    public void skipChosen() {
        app.tutorialSkipped();
    }

    /**
     * Puts the board in place for the step and shows its card with the spotlight.
     */
    private void show() {
        if (card == null || game == null || game.isOver()) {
            return;
        }
        Step shown = Step.values()[step];
        Rectangle spot = prepare(shown);
        String key = "tutorial." + shown.name();
        card.show(step + 1, Step.values().length, Assets.Texts.get(key + ".title"), Assets.Texts.get(key + ".text"),
                screen, spot);
    }

    /**
     * Places the panthers and chooses the next roll for a step.
     *
     * @return the spotlight of the step, in the game screen's coordinates
     */
    private Rectangle prepare(Step shown) {
        Game.TestControls controls = game.testControls();
        controls.giveTurn(you);
        resetPanthers();
        Piece first = you.pieces().get(0);
        List<Square> path = first.path();
        return switch (shown) {
            case BOARD -> board(game.board().castleArea(you.seat()));
            case ROLL -> {
                controls.setNextRoll(6, 1);
                yield screen.spotOfDice();
            }
            case SIX -> {
                controls.setNextRoll(6, 1);
                yield board(game.board().castleArea(you.seat()));
            }
            case CHOOSE -> {
                controls.placePiece(first, 3);
                controls.placePiece(you.pieces().get(1), 9);
                controls.setNextRoll(4, 1);
                yield board(List.of(cell(path, 3), cell(path, 9), cell(path, 13)));
            }
            case SAFE -> {
                int star = firstIndex(path, 4, sq -> sq.type() == Square.Type.STAR);
                place(computer, path.get(star));
                controls.placePiece(first, star - 3);
                controls.setNextRoll(3, 1);
                yield board(List.of(cell(path, star - 3), cell(path, star)));
            }
            case EAT -> {
                int target = firstIndex(path, 6, sq -> sq.type() == Square.Type.REGULAR && onBothPaths(sq));
                place(computer, path.get(target));
                controls.placePiece(first, target - 3);
                controls.setNextRoll(3, 1);
                yield board(List.of(cell(path, target - 3), cell(path, target)));
            }
            case QUESTION -> {
                int target = firstIndex(path, 3, sq -> sq.type() == Square.Type.QUESTION);
                controls.placePiece(first, target - 2);
                controls.setNextRoll(2, 1);
                yield board(List.of(cell(path, target - 2), cell(path, target)));
            }
            case SURPRISE -> {
                int target = firstIndex(path, 3, sq -> sq.type() == Square.Type.SURPRISE);
                controls.placePiece(first, target - 2);
                controls.setNextRoll(2, 1);
                yield board(List.of(cell(path, target - 2), cell(path, target)));
            }
            case BOOST -> {
                controls.placePiece(first, 2);
                controls.setNextRoll(2, 2);
                yield screen.spotOfDice();
            }
            case TIMER -> screen.spotOfPlayerCard();
            case HOME_LANE -> {
                int lane = firstIndex(path, 1, sq -> sq.type() == Square.Type.HOME_LANE);
                controls.placePiece(first, lane - 2);
                controls.setNextRoll(3, 1);
                List<Board.GridPosition> cells = new ArrayList<>();
                for (int i = lane - 2; i < path.size(); i++) {
                    cells.add(cell(path, i));
                }
                yield board(cells);
            }
            case WIN -> {
                for (int i = 1; i < you.pieces().size(); i++) {
                    controls.placeHome(you.pieces().get(i));
                }
                controls.placePiece(first, first.lastIndex() - 3);
                controls.setNextRoll(3, 1);
                List<Board.GridPosition> cells = new ArrayList<>();
                for (int i = first.lastIndex() - 3; i < path.size(); i++) {
                    cells.add(cell(path, i));
                }
                yield board(cells);
            }
        };
    }

    /**
     * Sends every panther of both players back to its castle.
     */
    private void resetPanthers() {
        for (Player player : game.players()) {
            for (Piece piece : player.pieces()) {
                game.testControls().placePiece(piece, Piece.IN_CASTLE);
            }
        }
    }

    /**
     * Puts the computer's first panther on a square of the shared track.
     */
    private void place(Player player, Square square) {
        Piece piece = player.pieces().get(0);
        int index = piece.path().indexOf(square);
        if (index >= 0) {
            game.testControls().placePiece(piece, index);
        }
    }

    /**
     * @return {@code true} if both players walk over the square
     */
    private boolean onBothPaths(Square square) {
        return computer.pieces().get(0).path().contains(square);
    }

    /**
     * @return the first place on the path from a place on that matches, or the place itself if none does
     */
    private static int firstIndex(List<Square> path, int from, java.util.function.Predicate<Square> wanted) {
        for (int i = from; i < path.size() - 1; i++) {
            if (wanted.test(path.get(i))) {
                return i;
            }
        }
        return from;
    }

    /**
     * @return the grid cell of a place on a path
     */
    private static Board.GridPosition cell(List<Square> path, int index) {
        return path.get(Math.max(0, Math.min(path.size() - 1, index))).position();
    }

    /**
     * @return the spotlight around squares of the board, in the game screen's coordinates
     */
    private Rectangle board(List<Board.GridPosition> cells) {
        return screen.spotOnBoard(screen.boardPanel().spotOf(cells));
    }

    /**
     * @return the spotlight around a block of the board, in the game screen's coordinates
     */
    private Rectangle board(Board.GridArea area) {
        return screen.spotOnBoard(screen.boardPanel().spotOf(area));
    }

    /**
     * @return a ready-made color by its name
     */
    private static Player.Color color(String name) {
        return Player.Color.PRESETS.stream().filter(c -> c.name().equals(name)).findFirst()
                .orElse(Player.Color.PRESETS.get(0));
    }
}
