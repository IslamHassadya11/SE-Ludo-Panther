package controller;

import model.Game;
import model.Move;
import model.OnlineMatch;
import model.Piece;
import model.Player;
import model.Question;
import model.RoomMessages;
import view.Assets;
import view.GamePanel;
import view.Popups;

import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.random.RandomGenerator;

/**
 * The part of the game controller that plays an online match. In a match at one computer a press on Roll Dice goes
 * straight to the game. In an online match every computer in the room must show the same game, so:
 * <ul>
 *     <li>a press is <b>sent to the room</b>, and nothing changes yet;</li>
 *     <li>the room hands the action to every computer, in one order for all. Each computer performs it on its own
 *         game when its screen is ready for it (the dice have stopped, the window it belongs to is open);</li>
 *     <li>what nobody presses happens the same way: the only possible move (TD-05), closing a notice (FR-29) and the
 *         computer's play for an absent player (TD-15) are sent by one computer, the one of the player who must
 *         act, or, while that player is absent, the first one that is still connected.</li>
 * </ul>
 * The rules stay in the model: this class never decides what an action does, it only passes actions on.
 */
final class OnlinePlayController implements Game.Listener {

    /** How often waiting actions are looked at. */
    private static final int STEP_MILLIS = 40;
    /** An action whose moment never comes on this screen is performed anyway after this long. */
    private static final long STUCK_MILLIS = 30_000;
    /** An action this computer sent and that did not come back from the room is sent again after this long. */
    private static final long RESEND_MILLIS = 10_000;

    private final GameController table;
    private final OnlineMatch match;
    private final Game game;
    private final String roomCode;
    private final int seat;
    private final Consumer<Map<String, String>> sender;
    private final Runnable lostSync;
    /** What the room sent and this computer has not performed yet, in the order of the room. */
    private final Deque<RoomMessages.Event> waiting = new ArrayDeque<>();
    private final Timer stepper = new Timer(STEP_MILLIS, e -> step());
    /** Chooses the computer's answer to a question (it does not know the answer). */
    private final RandomGenerator rng = new SecureRandom();
    /** The number of the last action this computer sent; it sends one action for one moment. */
    private int lastSent = -1;
    /** When that action was sent. */
    private long sentAt;
    /** Since when the screen is ready for the next action (nothing moves, the right window is open). */
    private long settledSince = System.currentTimeMillis();
    /** Since when the first waiting action waits. */
    private long headSince = System.currentTimeMillis();
    /** The question window of the question that is being asked, or {@code null}. */
    private Popups.Remote question;
    /** The surprise window of the surprise that is being shown, or {@code null}. */
    private Popups.Remote surprise;
    /** The last answer the game judged, to show it again on a rebuilt screen. */
    private Game.Answer lastAnswer;
    private boolean stepping;
    private boolean stopped;

    /**
     * @param table    the game controller, which owns the game screen and the turn timer
     * @param match    the match as this computer builds it
     * @param roomCode the code of the room
     * @param seat     the seat of the player at this computer
     * @param sender   sends an action to the room
     * @param lostSync called once if this computer no longer shows the same game as the room
     */
    OnlinePlayController(GameController table, OnlineMatch match, String roomCode, int seat,
               Consumer<Map<String, String>> sender, Runnable lostSync) {
        this.table = table;
        this.match = match;
        this.game = match.game();
        this.roomCode = roomCode;
        this.seat = seat;
        this.sender = sender;
        this.lostSync = lostSync;
    }

    /**
     * Starts performing what the room sends.
     */
    void start() {
        game.addListener(this);
        stepper.start();
    }

    /**
     * Stops for good: the match is over or was left. Windows of the match that are still open are closed.
     */
    void stop() {
        stopped = true;
        stepper.stop();
        game.removeListener(this);
        closeWindows();
        if (chatWindow != null) {
            chatWindow.close();
        }
    }

    /**
     * Closes the question and surprise windows that are still open.
     */
    private void closeWindows() {
        if (question != null) {
            question.close();
        }
        if (surprise != null) {
            surprise.close();
        }
    }

    /**
     * @return the game of this match
     */
    Game game() {
        return game;
    }

    /**
     * @return the code of the room
     */
    String roomCode() {
        return roomCode;
    }

    /**
     * @param player a player of the game
     * @return {@code true} if that player plays at this computer
     */
    boolean isMine(Player player) {
        return match.seatOf(player) == seat;
    }

    /**
     * @return the player who plays at this computer
     */
    Optional<Player> mine() {
        return match.playerAt(seat);
    }

    /**
     * @param roomSeat a seat of the room
     * @return {@code true} if a player of the match sits there and has not left or lost the connection
     */
    boolean isSeatPresent(int roomSeat) {
        return match.playerAt(roomSeat).map(player -> !match.isAbsent(player)).orElse(false);
    }

    /** Sends an emote to the room; set by the controller of the room. */
    private Consumer<String> emoteSender = key -> { };

    /**
     * @param emoteSender sends an emote of the player at this computer to the room
     */
    void setEmoteSender(Consumer<String> emoteSender) {
        this.emoteSender = emoteSender;
    }

    /**
     * The player at this computer picked an emote: it is sent to the room, which hands it to everyone.
     *
     * @param key the short name of the emote
     */
    void sendEmote(String key) {
        if (!stopped) {
            emoteSender.accept(key);
        }
    }

    // ------------------------------------------------------------------ the game chat

    /**
     * Sends a message to the game chat of the room and hears what the server did with it.
     */
    interface ChatSender {

        /**
         * @param text the message
         * @param then gets an empty text when the message was delivered, otherwise why it was not, and the time
         *             the writer may write again in milliseconds, or 0
         */
        void send(String text, java.util.function.BiConsumer<String, Long> then);
    }

    /** One line of the game chat. */
    private record ChatLine(String name, int rgb, String text) {
    }

    /** Sends to the game chat of the room; {@code null} for a watcher and for a recording. */
    private ChatSender chatSender;
    /** The lines of the game chat of this match, oldest first. */
    private final java.util.List<ChatLine> chatLines = new java.util.ArrayList<>();
    /** The window of the game chat while it is open. */
    private view.GameChatWindow chatWindow;
    /** How many lines came while the window was closed. */
    private int newChatLines;

    /**
     * @param chatSender sends a message of the player at this computer to the game chat of the room
     */
    void setChatSender(ChatSender chatSender) {
        this.chatSender = chatSender;
    }

    /**
     * @return {@code true} if the player at this computer can write in the game chat
     */
    boolean hasChat() {
        return chatSender != null;
    }

    /**
     * @return how many lines of the game chat came while its window was closed
     */
    int newChatLines() {
        return newChatLines;
    }

    /**
     * Opens the game chat over the game screen, with every line of the match so far.
     *
     * @param over the game screen
     */
    void openChat(java.awt.Component over) {
        if (stopped || chatSender == null || chatWindow != null) {
            return;
        }
        view.GameChatWindow window = new view.GameChatWindow(new view.GameChatWindow.Listener() {
            @Override
            public void gameChatSendRequested(String text) {
                sendChat(text);
            }

            @Override
            public void gameChatClosed() {
                chatWindow = null;
            }
        });
        for (ChatLine line : chatLines) {
            window.add(line.name(), line.rgb(), line.text());
        }
        chatWindow = window;
        newChatLines = 0;
        if (table.panel() != null) {
            table.panel().showNewChatLines(0);
        }
        window.open(over);
    }

    private void sendChat(String text) {
        view.GameChatWindow window = chatWindow;
        chatSender.send(text, (problem, until) -> {
            if (window != chatWindow || window == null) {
                return;
            }
            if (problem.isEmpty()) {
                window.messageSent();
            } else {
                window.showNote(chatProblem(problem, until), true);
            }
        });
    }

    /**
     * @param problem why the server did not deliver a message
     * @param until   when the writer may write again, in milliseconds, or 0
     * @return the words the writer is told
     */
    static String chatProblem(String problem, long until) {
        if ("chat_muted".equals(problem) && until > 0) {
            return Assets.Texts.get("player.problem.chat_muted", java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .format(java.time.Instant.ofEpochMilli(until).atZone(java.time.ZoneId.systemDefault())));
        }
        String words = "player.problem." + problem;
        return Assets.Texts.get(Assets.Texts.contains(words) ? words : "player.problem.offline");
    }

    /**
     * A player of the room wrote in the game chat: the line is kept for the match and shown in the chat window; while
     * the window is closed the Game chat key counts it.
     *
     * @param fromSeat the seat of the writer
     * @param text     what was written, after the server judged it
     */
    void chatReceived(int fromSeat, String text) {
        if (stopped) {
            return;
        }
        match.playerAt(fromSeat).ifPresent(player -> {
            ChatLine line = new ChatLine(player.name(), view.Theme.colorOf(player.color()).getRGB(), text);
            chatLines.add(line);
            if (chatWindow != null) {
                chatWindow.add(line.name(), line.rgb(), line.text());
            } else if (chatSender != null) {
                newChatLines++;
                if (table.panel() != null) {
                    table.panel().showNewChatLines(newChatLines);
                }
            }
        });
    }

    /**
     * A player of the room sent an emote: it shows on the game screen for a few seconds. An emote changes nothing in
     * the game.
     *
     * @param fromSeat the seat of the player who sent it
     * @param key      the short name of the emote
     */
    void emoteReceived(int fromSeat, String key) {
        if (stopped || table.panel() == null) {
            return;
        }
        match.playerAt(fromSeat).ifPresent(player -> table.panel().showEmote(player, key));
    }

    /**
     * @param player a player of the game
     * @return {@code true} if that player left or lost the connection, so the computer plays for them (TD-15)
     */
    boolean isAbsent(Player player) {
        return match.isAbsent(player);
    }

    /**
     * @return the text of the Roll Dice button while a player at another computer must act
     */
    String waitingText() {
        return game.isOver() ? " " : Assets.Texts.get("online.waitingFor", game.playerToAct().name());
    }

    // ------------------------------------------------------------------ from the room

    /**
     * The room sent something. It is performed in the order it arrived, as soon as the screen is ready for it.
     *
     * @param event what happened in the room
     */
    void receive(RoomMessages.Event event) {
        if (stopped) {
            return;
        }
        if (waiting.isEmpty()) {
            headSince = System.currentTimeMillis();
        }
        waiting.add(event);
        step();
    }

    /**
     * Runs every {@value #STEP_MILLIS} ms: performs the waiting actions the screen is ready for, then sends the
     * action this computer is responsible for, if there is one.
     */
    private void step() {
        if (stopped || stepping || table.panel() == null) {
            return;
        }
        stepping = true;
        try {
            long now = System.currentTimeMillis();
            while (!stopped && !waiting.isEmpty()
                    && (isReadyFor(waiting.peek()) || now - headSince > STUCK_MILLIS)) {
                RoomMessages.Event event = waiting.poll();
                headSince = now;
                perform(event);
            }
            if (!stopped) {
                showWhoIsAwaited();
                drive();
            }
        } catch (RuntimeException ex) {
            // The match cannot go on at this computer; the others continue without it. The error itself is shown
            // like every unexpected error (NFR-24).
            reportLostSync();
            throw ex;
        } finally {
            stepping = false;
        }
    }

    /**
     * @return {@code true} if the screen can show this action now: no dice or panther is moving, and the window the
     *         action belongs to has been opened
     */
    private boolean isReadyFor(RoomMessages.Event event) {
        if (event.type() != RoomMessages.Type.COMMAND || game.isOver()) {
            return true;
        }
        Optional<OnlineMatch.Command> command = OnlineMatch.Command.parse(event.get("c"));
        if (command.isEmpty() || !command.get().action().changesGame()) {
            return true;
        }
        return !table.panel().isBusy() && windowIsOpen();
    }

    /**
     * @return {@code true} unless the game waits in a question or surprise window that this screen has not opened yet
     */
    private boolean windowIsOpen() {
        return switch (game.phase()) {
            case AWAITING_ANSWER, SHOWING_ANSWER -> question != null;
            case SHOWING_SURPRISE -> surprise != null;
            default -> true;
        };
    }

    /**
     * Performs one event of the room on this computer.
     */
    private void perform(RoomMessages.Event event) {
        switch (event.type()) {
            case LEFT, AWAY -> presenceChanged(event, false);
            case BACK -> presenceChanged(event, true);
            case COMMAND -> command(event);
            default -> {
                // Joining, the level and the start belong to the room before the match.
            }
        }
    }

    /**
     * A player left, lost the connection or is back: everyone is told, and the computer plays for a player who is
     * not there (TD-15).
     */
    private void presenceChanged(RoomMessages.Event event, boolean present) {
        Optional<Player> player = match.playerAt(event.seat());
        if (player.isEmpty() || match.isAbsent(player.get()) == !present && event.type() != RoomMessages.Type.LEFT) {
            return;
        }
        match.setPresent(event.seat(), present);
        String name = player.get().name();
        String key = switch (event.type()) {
            case LEFT -> "online.left";
            case AWAY -> "online.lost";
            default -> "online.back";
        };
        if (!game.isOver()) {
            table.panel().showPresence(player.get(), Assets.Texts.get(key + ".title", name),
                    Assets.Texts.get(key + ".text", name), !present);
        }
        settledSince = System.currentTimeMillis();
        table.onlineChanged();
    }

    /**
     * An action of the match: the model performs it if it is allowed now, and the screen follows.
     */
    private void command(RoomMessages.Event event) {
        String theirs = event.get("h");
        if (!theirs.isEmpty() && !theirs.equals(match.digest())) {
            reportLostSync();
            return;
        }
        Optional<OnlineMatch.Command> parsed = OnlineMatch.Command.parse(event.get("c"));
        Player actor = game.isOver() ? null : game.playerToAct();
        long salt = parseLong(event.get("salt"));
        // A text that is not an action still counts, so every computer keeps the same count.
        OnlineMatch.Command command = parsed.orElse(new OnlineMatch.Command(OnlineMatch.Action.AUTO_OFF, -1, 0));
        boolean performed = match.perform(command, event.seat(), salt);
        settledSince = System.currentTimeMillis();
        if (!performed) {
            return;
        }
        switch (command.action()) {
            case AUTO_ON -> table.computerPlays(actor, true);
            case AUTO_OFF -> table.computerPlays(actor, false);
            case CONTINUE -> {
                if (question != null) {
                    question.close();
                }
                question = null;
            }
            case SURPRISE -> {
                if (surprise != null) {
                    surprise.close();
                }
                surprise = null;
            }
            default -> {
            }
        }
        if (command.action().changesGame()) {
            table.playerActed();
        }
    }

    /**
     * @return the number in a text, or 0 if it is not a number
     */
    private static long parseLong(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /**
     * Tells the controller of the room, once, that this computer cannot follow the match any more.
     */
    private void reportLostSync() {
        if (!stopped) {
            stopped = true;
            stepper.stop();
            lostSync.run();
        }
    }

    /**
     * The game judged an answer: the question window marks the answers and explains them (FR-44).
     */
    @Override
    public void questionAnswered(Game.Answer answer) {
        lastAnswer = answer;
        if (question != null) {
            question.answered(answer);
        }
    }

    // ------------------------------------------------------------------ what this computer sends by itself

    /**
     * Sends what happens without a press, if this computer is the one responsible for the player who must act:
     * <ul>
     *     <li>closing a notice after it was shown long enough (FR-29);</li>
     *     <li>the only possible move, after a short pause (TD-05);</li>
     *     <li>the computer's play for a player whose time ran out or who is absent (TD-15), with the same pauses
     *         as in a match at one computer.</li>
     * </ul>
     */
    private void drive() {
        if (game.isOver() || !waiting.isEmpty() || awaitsOwnAction()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (table.panel().isBusy() || !windowIsOpen()) {
            settledSince = now;
            return;
        }
        Player actor = game.playerToAct();
        if (match.driverOf(actor) != seat) {
            return;
        }
        long waited = now - settledSince;
        boolean computer = table.computerActs();
        boolean computerMoves = computer && waited >= Popups.AUTO_PLAY_DELAY_MILLIS;
        boolean computerCloses = computer && waited >= 2L * Popups.AUTO_PLAY_DELAY_MILLIS;
        switch (game.phase()) {
            case SHOWING_NOTICE -> {
                if (waited >= GamePanel.NOTICE_DISPLAY_MILLIS) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.NOTICE));
                }
            }
            case AWAITING_MOVE -> {
                if (game.legalMoves().size() == 1) {
                    if (waited >= GameController.AUTO_MOVE_DELAY_MILLIS) {
                        send(match.move(game.legalMoves().get(0).piece()));
                    }
                } else if (computerMoves) {
                    send(match.move(Move.chooseMove(game.legalMoves(), game.players()).piece()));
                }
            }
            case AWAITING_ROLL -> {
                if (computerMoves) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.ROLL));
                }
            }
            case CHOOSING_VICTIM -> {
                if (computerMoves) {
                    send(match.victim(Move.chooseVictim(game.surprise().orElseThrow().victims())));
                }
            }
            case AWAITING_ANSWER -> {
                if (computerMoves) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.ANSWER,
                            Question.computerAnswer(game.question().orElseThrow(), rng), 0));
                }
            }
            case SHOWING_ANSWER -> {
                if (computerCloses) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.CONTINUE));
                }
            }
            case SHOWING_SURPRISE -> {
                if (computerCloses) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.SURPRISE));
                }
            }
            default -> {
            }
        }
    }

    /**
     * @return {@code true} while an action this computer sent has not come back from the room yet. If it does not come
     *         back for a long time it may have been lost on the way, so it may be sent again; the room keeps only one
     *         action for one moment, so sending twice does no harm.
     */
    private boolean awaitsOwnAction() {
        if (lastSent >= match.handled() && System.currentTimeMillis() - sentAt > RESEND_MILLIS) {
            lastSent = match.handled() - 1;
        }
        return lastSent >= match.handled();
    }

    /**
     * Sends an action to the room. It carries the number of the moment it is for, so the room keeps only one action
     * for one moment, and a short text of the game as this computer sees it, so the others can notice a difference.
     */
    private void send(OnlineMatch.Command command) {
        int number = Math.max(match.handled(), lastSent + 1);
        lastSent = number;
        sentAt = System.currentTimeMillis();
        sender.accept(RoomMessages.values("c", command.encode(), "n", String.valueOf(number),
                "h", number == match.handled() ? match.digest() : ""));
    }

    // ------------------------------------------------------------------ what the player at this computer presses

    /**
     * @return {@code true} if a press of the player at this computer can be sent now: the player who must act plays
     *         here, nothing is still on its way and nothing is moving
     */
    private boolean mayPress() {
        return !stopped && !game.isOver() && isMine(game.playerToAct()) && waiting.isEmpty() && !awaitsOwnAction();
    }

    /**
     * Roll Dice was pressed. While the computer plays for the player at this computer, the button says "Play
     * Myself" and gives the control back (TD-15).
     */
    void rollPressed() {
        if (!mayPress()) {
            return;
        }
        if (table.computerActs()) {
            send(match.control(OnlineMatch.Action.AUTO_OFF, game.playerToAct()));
        } else if (game.phase() == Game.Phase.AWAITING_ROLL && !table.panel().isBusy()) {
            send(new OnlineMatch.Command(OnlineMatch.Action.ROLL));
        }
    }

    /**
     * A panther was clicked: a move (FR-31) or the opponent panther of the "move an opponent back" surprise (FR-49).
     * A click while the computer plays for this player also takes the control back.
     *
     * @param piece the clicked panther
     */
    void piecePressed(Piece piece) {
        if (!mayPress() || table.panel().isBusy()) {
            return;
        }
        boolean move = game.phase() == Game.Phase.AWAITING_MOVE && game.movablePieces().contains(piece);
        boolean victim = game.phase() == Game.Phase.CHOOSING_VICTIM && game.victimChoices().contains(piece);
        if (!move && !victim) {
            return;
        }
        if (table.computerActs()) {
            send(match.control(OnlineMatch.Action.AUTO_OFF, game.playerToAct()));
        }
        send(move ? match.move(piece) : match.victim(piece));
    }

    /**
     * The notice in the middle of the board was clicked away by the player it is about.
     */
    void noticePressed() {
        if (mayPress() && game.phase() == Game.Phase.SHOWING_NOTICE) {
            send(new OnlineMatch.Command(OnlineMatch.Action.NOTICE));
        }
    }

    /**
     * The turn time of the player at this computer ran out: the computer plays the rest of this turn (TD-15).
     */
    void timeRanOut() {
        if (mayPress()) {
            send(match.control(OnlineMatch.Action.AUTO_ON, game.playerToAct()));
        }
    }

    // ------------------------------------------------------------------ the question and surprise windows

    /**
     * Opens the question window (FR-42). The player who answers presses in it; on the other computers it shows who
     * everyone is waiting for.
     *
     * @param player the player who answers
     * @param asked  the question
     */
    void showQuestion(Player player, Question asked) {
        Popups.Remote remote = new Popups.Remote(isMine(player),
                choice -> {
                    if (mayPress() && game.phase() == Game.Phase.AWAITING_ANSWER) {
                        send(new OnlineMatch.Command(OnlineMatch.Action.ANSWER, choice, 0));
                    }
                },
                () -> {
                    if (mayPress() && game.phase() == Game.Phase.SHOWING_ANSWER) {
                        send(new OnlineMatch.Command(OnlineMatch.Action.CONTINUE));
                    }
                });
        question = remote;
        settledSince = System.currentTimeMillis();
        showWhoIsAwaited();
        table.panel().showQuestion(player, asked, table, remote, game.hasLifelines() ? lifelinesOf(player) : null);
    }

    /**
     * @param player the player who answers
     * @return the lifelines of that player for the question window of an online match: read from the game, and used
     *         by sending the press to the room
     */
    private Popups.Question.Lifelines lifelinesOf(Player player) {
        return new Popups.Question.Lifelines() {
            @Override
            public java.util.Set<Game.Lifeline> left() {
                return game.lifelinesLeft(player);
            }

            @Override
            public void use(Game.Lifeline lifeline) {
                if (mayPress() && game.phase() == Game.Phase.AWAITING_ANSWER) {
                    send(new OnlineMatch.Command(OnlineMatch.Action.LIFELINE, lifeline.ordinal(), 0));
                }
            }

            @Override
            public java.util.Set<Integer> hiddenAnswers() {
                return game.hiddenAnswers();
            }

            @Override
            public java.util.List<Integer> votes() {
                return game.votes();
            }

            @Override
            public Question question() {
                return game.question().orElseThrow();
            }
        };
    }

    /**
     * The room performed a lifeline of the player who answers. After 50:50 and Ask the panther the window on screen
     * follows; after Skip it closes, and the next question comes in a window of its own.
     */
    @Override
    public void lifelineUsed(Player player, Game.Lifeline lifeline) {
        if (stopped || question == null) {
            return;
        }
        if (lifeline != Game.Lifeline.SKIP) {
            question.helpChanged();
            return;
        }
        Popups.Remote old = question;
        question = null;
        old.close();
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (!stopped && question == null && game.phase() == Game.Phase.AWAITING_ANSWER
                    && game.question().isPresent()) {
                showQuestion(player, game.question().get());
            }
        });
    }

    /**
     * Opens the surprise window (FR-47). The player it is for presses OK; on the other computers it shows who
     * everyone is waiting for.
     *
     * @param event the drawn event
     */
    void showSurprise(Game.SurpriseEvent event) {
        Popups.Remote remote = new Popups.Remote(isMine(game.playerToAct()), choice -> { },
                () -> {
                    if (mayPress() && game.phase() == Game.Phase.SHOWING_SURPRISE) {
                        send(new OnlineMatch.Command(OnlineMatch.Action.SURPRISE));
                    }
                });
        surprise = remote;
        settledSince = System.currentTimeMillis();
        showWhoIsAwaited();
        table.panel().showSurprise(event, table, remote);
    }

    /**
     * The game screen was rebuilt (a new language or appearance) and its open windows went with the old one: the
     * window the game is waiting in is opened again.
     */
    void screenRebuilt() {
        javax.swing.SwingUtilities.invokeLater(() -> {
            if (stopped || game.isOver()) {
                return;
            }
            Game.Phase phase = game.phase();
            boolean inQuestion = phase == Game.Phase.AWAITING_ANSWER || phase == Game.Phase.SHOWING_ANSWER;
            if (inQuestion && question != null && !question.isOpen() && game.question().isPresent()) {
                Game.Answer shown = phase == Game.Phase.SHOWING_ANSWER ? lastAnswer : null;
                // The window of the player who answers blocks until it closes, so the answer is marked first.
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (shown != null && question != null) {
                        question.answered(shown);
                    }
                });
                showQuestion(game.playerToAct(), game.question().get());
            } else if (phase == Game.Phase.SHOWING_SURPRISE && surprise != null && !surprise.isOpen()
                    && game.surprise().isPresent()) {
                showSurprise(game.surprise().get());
            }
        });
    }

    /**
     * Says in the open window who everyone is waiting for: the computer, or the player at another computer.
     */
    private void showWhoIsAwaited() {
        if (game.isOver()) {
            return;
        }
        Player actor = game.playerToAct();
        boolean computer = table.computerActs();
        if (question != null && question.isOpen()) {
            question.setStatus(computer ? Assets.Texts.get("question.computer")
                    : isMine(actor) ? ""
                    : Assets.Texts.get(question.isAnswered() ? "online.waitContinue" : "online.waitAnswer",
                    actor.name()));
        }
        if (surprise != null && surprise.isOpen()) {
            surprise.setStatus(computer ? Assets.Texts.get("online.computerOk", actor.name())
                    : isMine(actor) ? "" : Assets.Texts.get("online.waitOk", actor.name()));
        }
    }
}
