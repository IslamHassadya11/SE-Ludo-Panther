package controller;

import model.Game;
import model.OnlineMatch;
import model.Player;
import model.Question;
import model.QuestionFileCreator;
import model.RoomMessages;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Helpers for the tests of the online mode: the questions of the game, a START event made by hand, and a simple
 * player ("bot") that plays an online match through a room server without a screen.
 */
public final class OnlineTestBots {

    /**
     * Only static helpers; no objects of this class are created.
     */
    private OnlineTestBots() {
    }

    /**
     * @return the questions the game ships with
     */
    public static List<Question> questions() {
        try (InputStream in = Question.class.getResourceAsStream("/model/default_questions.csv")) {
            Path file = Files.createTempFile("online-test", ".csv");
            try {
                Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
                return new QuestionFileCreator.Csv().load(file).questions();
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /**
     * @param seed  the number the random choices start from
     * @param level the level of the match
     * @param names the players, sitting in the room seats 0, 1, …
     * @return a START event as the room server writes it
     */
    public static RoomMessages.Event start(long seed, Game.Level level, String... names) {
        java.util.Map<Integer, String> players = new java.util.LinkedHashMap<>();
        for (int i = 0; i < names.length; i++) {
            players.put(i, names[i]);
        }
        return new RoomMessages.Event(0, RoomMessages.Type.START, 0, RoomMessages.values(
                "seed", String.valueOf(seed),
                "level", level.name(),
                "players", OnlineMatch.encodePlayers(players),
                "away", "",
                "questions", OnlineMatch.encodeQuestions(questions())));
    }

    /**
     * The action a simple player takes now: it rolls, moves the first panther that can move, chooses the first
     * opponent panther, gives the first answer and presses every button it is shown.
     *
     * @param match the match
     * @return the action, or empty when the game is over
     */
    public static Optional<OnlineMatch.Command> nextAction(OnlineMatch match) {
        Game game = match.game();
        if (game.isOver()) {
            return Optional.empty();
        }
        return Optional.of(switch (game.phase()) {
            case AWAITING_ROLL -> new OnlineMatch.Command(OnlineMatch.Action.ROLL);
            case AWAITING_MOVE -> match.move(game.legalMoves().get(0).piece());
            case CHOOSING_VICTIM -> match.victim(game.victimChoices().iterator().next());
            case AWAITING_ANSWER -> new OnlineMatch.Command(OnlineMatch.Action.ANSWER, 0, 0);
            case SHOWING_ANSWER -> new OnlineMatch.Command(OnlineMatch.Action.CONTINUE);
            case SHOWING_SURPRISE -> new OnlineMatch.Command(OnlineMatch.Action.SURPRISE);
            case SHOWING_NOTICE -> new OnlineMatch.Command(OnlineMatch.Action.NOTICE);
            case GAME_OVER -> throw new IllegalStateException("The game is over");
        });
    }

    /**
     * A player without a screen: it sits in a room, builds the match when the host starts it, and sends the actions
     * of its own player (and of absent players, when it is the first seat still connected).
     */
    static final class Bot implements RoomClientController.Listener {

        final RoomClientController client;
        final List<RoomMessages.Event> events = new ArrayList<>();
        volatile OnlineMatch match;
        volatile boolean gone;
        /** The number of the last action this bot sent, so it sends one action per moment. */
        private int lastSent = -1;
        /** Set to stop this bot from acting (it only watches). */
        volatile boolean silent;
        /** After this many handled actions the bot stops acting, or -1 for never. */
        volatile int stopAfter = -1;

        Bot(RoomClientController client) {
            this.client = client;
            client.listen(this, Runnable::run);
        }

        @Override
        public synchronized void event(RoomMessages.Event event) {
            events.add(event);
            switch (event.type()) {
                case START -> match = new OnlineMatch(event);
                case COMMAND -> {
                    if (match != null) {
                        OnlineMatch.Command.parse(event.get("c")).ifPresent(command ->
                                match.perform(command, event.seat(), Long.parseLong(event.get("salt"))));
                    }
                }
                case LEFT, AWAY -> {
                    if (match != null) {
                        match.setPresent(event.seat(), false);
                    }
                }
                case BACK -> {
                    if (match != null) {
                        match.setPresent(event.seat(), true);
                    }
                }
                default -> {
                }
            }
            act();
            notifyAll();
        }

        /**
         * Sends the next action if this bot is the one who must send it.
         */
        private void act() {
            if (match == null || silent || match.handled() <= lastSent
                    || stopAfter >= 0 && match.handled() >= stopAfter) {
                return;
            }
            Player actor = match.game().isOver() ? null : match.game().playerToAct();
            if (actor == null || match.driverOf(actor) != client.seat()) {
                return;
            }
            nextAction(match).ifPresent(command -> {
                lastSent = match.handled();
                client.send("command", RoomMessages.values("c", command.encode(), "n", String.valueOf(match.handled()),
                        "h", match.digest()));
            });
        }

        @Override
        public void connection(boolean connected) {
        }

        @Override
        public synchronized void roomGone() {
            gone = true;
            notifyAll();
        }

        /**
         * Waits until something is true for this bot.
         *
         * @param condition what to wait for
         * @param millis    the longest wait
         * @return {@code true} if it became true in time
         */
        synchronized boolean await(java.util.function.BooleanSupplier condition, long millis) {
            long deadline = System.currentTimeMillis() + millis;
            while (!condition.getAsBoolean()) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) {
                    return false;
                }
                try {
                    wait(Math.min(left, 200));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return true;
        }

        /**
         * @return how many events of a type this bot has received
         */
        synchronized long count(RoomMessages.Type type) {
            return events.stream().filter(e -> e.type() == type).count();
        }

        /**
         * @return the digest of the match, read while no event is being handled
         */
        synchronized String digest() {
            return match.handled() + ":" + match.digest();
        }
    }
}
