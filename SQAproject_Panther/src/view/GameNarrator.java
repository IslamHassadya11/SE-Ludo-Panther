package view;

import model.Dice;
import model.Game;
import model.Move;
import model.Piece;
import model.Player;
import model.Square;

import java.time.Duration;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Observer pattern (NFR-21): tells a match in words for players who cannot see the board (accessibility). It listens to
 * the same events as the game screen and reads them aloud with {@link Speech}: whose turn it is, the roll, which
 * panthers can move and where to, every move, capture and notice, and the result. The question and surprise windows read
 * themselves ({@link Popups}). While reading aloud is off, nothing is said.
 */
final class GameNarrator implements Game.Listener {

    private final Game.State game;
    /** Says whether the player who must act now plays at this computer. */
    private final BooleanSupplier here;

    /**
     * @param game the match to tell
     * @param here says whether the player who must act now plays at this computer (always, outside an online match)
     */
    GameNarrator(Game.State game, BooleanSupplier here) {
        this.game = game;
        this.here = here;
    }

    /**
     * Reads how the match starts: who begins and which keys play the game.
     */
    void begin() {
        Player first = game.currentPlayer();
        boolean opening = game.lastRoll().isEmpty();
        Speech.say(() -> (opening ? Assets.Texts.firstPlayer(first) : Assets.Texts.turnStarted(first, false, false)) + " "
                + Assets.Texts.get("read.gameKeys"));
    }

    @Override
    public void turnStarted(Player player, boolean extraRoll) {
        boolean bonus = game.nextRollIsBonus();
        Speech.say(() -> Assets.Texts.turnStarted(player, extraRoll, bonus));
    }

    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        List<Move> moves = game.phase() == Game.Phase.AWAITING_MOVE ? game.legalMoves() : List.of();
        boolean chooses = !player.isComputer() && here.getAsBoolean();
        Supplier<String> text = () -> {
            StringBuilder said = new StringBuilder(Assets.Texts.get("pop.got", player.name(), roll.step()));
            if (roll.hasMultiplier()) {
                said.append(' ').append(Assets.Texts.get("read.steps", roll.trackSteps()));
            }
            if (moves.size() == 1 && !player.isComputer()) {
                said.append(' ').append(Assets.Texts.get("game.forced"));
            } else if (moves.size() > 1 && chooses) {
                said.append(' ').append(choices(moves));
            }
            return said.toString();
        };
        if (chooses) {
            // The player pressed a key: the answer comes at once.
            Speech.sayNow(text);
        } else {
            Speech.say(text);
        }
    }

    @Override
    public void pieceMoved(Move.Result result) {
        List<Player> ranking = game.ranking();
        Speech.say(() -> Assets.Texts.move(result, ranking));
    }

    @Override
    public void chaosStarted(Game.Chaos event, int round) {
        Speech.say(() -> Assets.Texts.get("chaos.log", round, Assets.Texts.get("chaos." + event.name())));
    }

    @Override
    public void chaosEnded() {
        Speech.say(() -> Assets.Texts.get("chaos.ended"));
    }

    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        Speech.say(() -> Assets.Texts.notice(notice));
    }

    @Override
    public void victimRequested(Game.SurpriseEvent event) {
        if (event.player().isComputer() || !here.getAsBoolean()) {
            Speech.say(() -> Assets.Texts.chooseVictim(event.player()));
            return;
        }
        List<Piece> order = BoardPanel.inKeyOrder(event.victims());
        Speech.say(() -> {
            StringBuilder text = new StringBuilder(Assets.Texts.get("read.chooseVictim", event.player().name()));
            for (Piece piece : order) {
                text.append(' ').append(Assets.Texts.get("read.victim",
                        BoardPanel.keyOf(piece, order, game.currentPlayer()), piece.owner().name(), place(piece)));
            }
            return text.toString();
        });
    }

    @Override
    public void victimRolled(Piece victim, int stepRoll, int steps) {
        Speech.say(() -> Assets.Texts.victimRolled(victim, stepRoll, steps));
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        List<Player> order = List.copyOf(ranking);
        Speech.say(() -> {
            StringJoiner text = new StringJoiner(", ", Assets.Texts.gameOver() + " ", ".");
            for (int i = 0; i < order.size(); i++) {
                text.add(Assets.Texts.ordinal(i + 1) + " " + order.get(i).name());
            }
            return text.toString();
        });
    }

    /**
     * Reads where every panther of every player is (F3).
     */
    void readPositions() {
        Speech.sayNow(() -> {
            StringBuilder text = new StringBuilder();
            for (Player player : game.players()) {
                StringJoiner places = new StringJoiner(", ", player.name() + ": ", ". ");
                for (Piece piece : player.pieces()) {
                    places.add(piece.number() + " " + place(piece));
                }
                text.append(places);
            }
            return text.toString();
        });
    }

    /**
     * @param moves the moves the player can choose from
     * @return each panther with its key, where it stands, where it would go and what waits there
     */
    private String choices(List<Move> moves) {
        StringBuilder text = new StringBuilder(Assets.Texts.get("read.choose"));
        for (Move move : moves) {
            text.append(' ').append(Assets.Texts.get("read.choice", move.piece().number(), place(move.piece()),
                    goal(move)));
        }
        return text.toString();
    }

    /**
     * @return where a panther stands: in the castle, home, or on which square of its way
     */
    private static String place(Piece piece) {
        if (piece.isInCastle()) {
            return Assets.Texts.get("board.inCastle");
        }
        return piece.isFinished() ? Assets.Texts.get("board.home")
                : Assets.Texts.get("read.square", piece.progress() + 1, piece.path().size());
    }

    /**
     * @return the square a move leads to, with what is special about it: home, a capture, a question, a surprise or a
     *         safe square
     */
    private String goal(Move move) {
        Square square = move.destination();
        if (move.to() == move.piece().lastIndex()) {
            return Assets.Texts.get("board.home");
        }
        String goal = Assets.Texts.get("read.square", move.to() + 1, move.piece().path().size());
        if (!square.isProtected()) {
            for (Player player : game.players()) {
                long there = player.pieces().stream().filter(p -> p.isOnBoard() && p.currentSquare() == square).count();
                if (player != move.piece().owner() && there == 1) {
                    goal += ", " + Assets.Texts.get("read.captures", player.name());
                }
            }
        }
        return switch (square.type()) {
            case QUESTION -> goal + ", " + Assets.Texts.get("rules.legend.QUESTION").replace("(?)", "").strip() + " "
                    + Assets.Texts.level(square.questionLevel());
            case SURPRISE -> goal + ", " + Assets.Texts.get("status.surprise");
            case STAR, START -> goal + ", " + Assets.Texts.get("pop.safe");
            default -> goal;
        };
    }
}
