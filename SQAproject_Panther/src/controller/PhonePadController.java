package controller;

import model.Dice;
import model.Game;
import model.Piece;
import model.Player;
import model.Question;
import model.RoomMessages;
import view.Assets;
import view.Popups;

import javax.swing.SwingUtilities;
import javax.swing.Timer; // the Swing timer, not java.util.Timer
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Phones as controllers of the players of a match at one computer. For each player who wants it the Panther server
 * opens a pad with a code; the player opens the phone page with that code. During the match this class tells every
 * pad what its phone shows, and turns what a player pressed on the phone into the same press the player could make
 * on the computer: Roll Dice, a click on a panther, an answer, Continue, OK. The rules stay in the game: a press the
 * game does not allow now does nothing.
 */
final class PhonePadController implements Game.Listener {

    /** How many of the last game actions a phone lists. */
    private static final int ACTIONS_SHOWN = 6;

    /**
     * The phone of one player.
     */
    static final class Pad {
        private final String name;
        private final String server;
        private final String code;
        private final String key;
        private volatile boolean phoneConnected;
        private volatile boolean closed;
        private int pressesTaken;
        private String lastState = "";
        /** {@code true} while the phone shows the board and wants its picture. */
        private volatile boolean wantsBoard;
        /** What the picture of the board that was sent last looked like, to send only a board that changed. */
        private volatile int boardSent;

        private Pad(String name, String server, String code, String key) {
            this.name = name;
            this.server = server;
            this.code = code;
            this.key = key;
        }

        /** @return the name of the player */
        String name() {
            return name;
        }

        /** @return the code the phone joins with, as it is shown: three signs, a dash, three signs */
        String shownCode() {
            return code.length() == 6 ? code.substring(0, 3) + "-" + code.substring(3) : code;
        }

        /** @return the address the phone opens, with the code in it; this is what the QR code holds */
        String address() {
            return server + "/phone?c=" + code;
        }

        /** @return {@code true} while a phone is connected to this pad */
        boolean isPhoneConnected() {
            return phoneConnected;
        }
    }

    /**
     * What the presses on the phones do in the game; the game controller does it.
     */
    interface Presses {

        /** Roll Dice. */
        void roll();

        /**
         * A click on a panther.
         *
         * @param piece the panther
         */
        void piece(Piece piece);

        /** The notice in the middle of the board is clicked away. */
        void notice();
    }

    private final Supplier<String> address;
    private final Map<String, Pad> pads = new LinkedHashMap<>();
    /** Called on the screen thread when a phone connected or went away. */
    private Runnable onPhonesChanged = () -> { };
    private Game game;
    private Presses presses;
    /** Which players of the followed match can have a phone here: all of them, or in an online match this computer's. */
    private java.util.function.Predicate<Player> own = player -> true;
    private Game.Answer lastAnswer;
    private final List<String> actions = new ArrayList<>();
    /** Tells the pads once after a burst of game events. */
    private final Timer teller = new Timer(120, e -> tell());

    /**
     * @param address gives the address of the Panther server
     */
    PhonePadController(Supplier<String> address) {
        this.address = address;
        teller.setRepeats(false);
    }

    /**
     * @param listener called on the screen thread when a phone connected or went away
     */
    void onPhonesChanged(Runnable listener) {
        onPhonesChanged = listener == null ? () -> { } : listener;
    }

    /**
     * Opens a pad for a player at the Panther server; the answer comes later, on the screen thread.
     *
     * @param name the name of the player
     * @param then told the pad, or {@code null} if the server gave none
     */
    void open(String name, java.util.function.Consumer<Pad> then) {
        String server = address.get();
        background(() -> {
            Pad opened = null;
            try {
                Map<String, String> answer = RoomClientController.ask(server, "/pad/open",
                        RoomMessages.values("name", name));
                opened = new Pad(name, server, answer.get("code"), answer.get("key"));
            } catch (IOException | RoomClientController.Refused | RuntimeException ex) {
                // Without the server the player plays at the computer.
            }
            Pad pad = opened;
            SwingUtilities.invokeLater(() -> {
                if (pad != null) {
                    Pad old = pads.put(key(name), pad);
                    if (old != null) {
                        close(old);
                    }
                    listen(pad);
                }
                then.accept(pad);
            });
        });
    }

    private static String key(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * @param name the name of a player
     * @return the pad of that player, or {@code null}
     */
    Pad padOf(String name) {
        return pads.get(key(name));
    }

    /**
     * Closes the pad of a player: the player plays at the computer again.
     *
     * @param name the name of the player
     */
    void close(String name) {
        Pad pad = pads.remove(key(name));
        if (pad != null) {
            close(pad);
        }
    }

    /**
     * Closes every pad and stops following the match.
     */
    void closeAll() {
        detach();
        new ArrayList<>(pads.values()).forEach(this::close);
        pads.clear();
    }

    private void close(Pad pad) {
        pad.closed = true;
        background(() -> {
            try {
                RoomClientController.ask(pad.server, "/pad/close", RoomMessages.values("code", pad.code,
                        "key", pad.key));
            } catch (IOException | RoomClientController.Refused ex) {
                // The server removes a pad nobody asks for by itself.
            }
        });
    }

    /**
     * Reads what the phone of a pad presses, for as long as the pad is open.
     */
    private void listen(Pad pad) {
        background(() -> {
            int from = 0;
            while (!pad.closed) {
                try {
                    Map<String, String> answer = RoomClientController.ask(pad.server, "/pad/presses",
                            RoomMessages.values("code", pad.code, "key", pad.key, "from", String.valueOf(from),
                                    "phone", pad.phoneConnected ? "1" : "0"), Duration.ofSeconds(35));
                    boolean phone = "1".equals(answer.get("phone"));
                    String pressed = answer.getOrDefault("p", "");
                    from = Integer.parseInt(answer.getOrDefault("n", String.valueOf(from)));
                    SwingUtilities.invokeLater(() -> {
                        if (pad.closed) {
                            return;
                        }
                        if (phone != pad.phoneConnected) {
                            pad.phoneConnected = phone;
                            onPhonesChanged.run();
                            tellSoon();
                        }
                        for (String press : pressed.isEmpty() ? new String[0] : pressed.split(",")) {
                            pressed(pad, press);
                        }
                    });
                } catch (RoomClientController.Refused ex) {
                    // The server does not know the pad any more.
                    pad.closed = true;
                    SwingUtilities.invokeLater(() -> {
                        pad.phoneConnected = false;
                        onPhonesChanged.run();
                    });
                } catch (IOException | RuntimeException ex) {
                    try {
                        Thread.sleep(2000);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        });
    }

    private static void background(Runnable work) {
        Thread worker = new Thread(work, "phone-pad");
        worker.setDaemon(true);
        worker.start();
    }

    // ------------------------------------------------------------------ during the match

    /**
     * Follows a match: from now on the phones show it and their presses reach it.
     *
     * @param match   the match
     * @param presses what a press does in the game
     */
    void attach(Game match, Presses presses) {
        attach(match, presses, player -> true);
    }

    /** Gives the newest game actions as the game screen shows them: tag word, tag color, text. */
    private java.util.function.Supplier<List<String[]>> shownActions = List::of;
    /** Gives the board of the game screen as a picture, or {@code null} while there is none. */
    private java.util.function.Supplier<java.awt.image.BufferedImage> boardPicture = () -> null;
    /** A moving panther reaches its square a moment after the game says so: the board is sent once more then. */
    private final Timer boardLater = new Timer(900, e -> sendBoards());

    /**
     * Says where the phones get what the game screen shows: the game actions and the picture of the board.
     *
     * @param actions gives the newest game actions, oldest first: tag word, tag color, text
     * @param board   gives the board as a picture, or {@code null} while it is not on the screen
     */
    void showFrom(java.util.function.Supplier<List<String[]>> actions,
                  java.util.function.Supplier<java.awt.image.BufferedImage> board) {
        shownActions = actions == null ? List::of : actions;
        boardPicture = board == null ? () -> null : board;
    }

    /**
     * Sends the picture of the board to the phones that show the board now. A board that looks as it did when it
     * was sent last is not sent again.
     */
    private void sendBoards() {
        if (game == null) {
            return;
        }
        java.awt.image.BufferedImage picture = null;
        for (Pad pad : pads.values()) {
            if (pad.closed || !pad.wantsBoard) {
                continue;
            }
            if (picture == null) {
                picture = boardPicture.get();
                if (picture == null) {
                    return;
                }
            }
            java.awt.image.BufferedImage shown = picture;
            background(() -> {
                try {
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    javax.imageio.ImageIO.write(shown, "jpg", bytes);
                    byte[] file = bytes.toByteArray();
                    int looks = java.util.Arrays.hashCode(file);
                    if (looks == pad.boardSent) {
                        return;
                    }
                    RoomClientController.ask(pad.server, "/pad/picture", RoomMessages.values("code", pad.code,
                            "key", pad.key, "j", java.util.Base64.getUrlEncoder().encodeToString(file)));
                    pad.boardSent = looks;
                } catch (IOException | RoomClientController.Refused | RuntimeException ex) {
                    // The next change of the board is sent again.
                }
            });
        }
    }

    /**
     * Follows a match in which only some players sit at this computer: the phones of the others are not asked here.
     *
     * @param match   the match
     * @param presses what a press does in the game
     * @param own     says which players sit at this computer
     */
    void attach(Game match, Presses presses, java.util.function.Predicate<Player> own) {
        detach();
        game = match;
        this.own = own;
        this.presses = presses;
        lastAnswer = null;
        actions.clear();
        match.addListener(this);
        tellSoon();
    }

    /**
     * Stops following the match; the pads stay open.
     */
    void detach() {
        if (game != null) {
            game.removeListener(this);
        }
        game = null;
        presses = null;
        teller.stop();
    }

    /**
     * @return {@code true} if a phone is the controller of a player of the match that is followed
     */
    boolean hasPhones() {
        return game != null && pads.values().stream().anyMatch(pad -> !pad.closed);
    }

    /**
     * A press on a phone: done only if the game waits for exactly that from the player of that phone.
     */
    void pressed(Pad pad, String press) {
        if (press.startsWith("board")) {
            // The phone opened or closed its view of the board; any player may look at any time.
            pad.wantsBoard = press.endsWith("1");
            pad.boardSent = 0;
            if (pad.wantsBoard) {
                sendBoards();
            }
            return;
        }
        if (game == null || presses == null || game.isOver()) {
            return;
        }
        Player player = playerOf(pad);
        if (player == null || game.playerToAct() != player) {
            return;
        }
        String[] parts = press.split(" ");
        int number = -1;
        if (parts.length > 1) {
            try {
                number = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ex) {
                return;
            }
        }
        switch (parts[0]) {
            case "roll" -> {
                if (game.phase() == Game.Phase.AWAITING_ROLL) {
                    presses.roll();
                }
            }
            case "pick" -> {
                if (game.phase() == Game.Phase.AWAITING_MOVE) {
                    for (Piece piece : player.pieces()) {
                        if (piece.number() == number && game.movablePieces().contains(piece)) {
                            presses.piece(piece);
                            break;
                        }
                    }
                }
            }
            case "answer" -> {
                if (game.phase() == Game.Phase.AWAITING_ANSWER) {
                    Popups.Question.pressAnswer(number);
                }
            }
            case "continue" -> {
                if (game.phase() == Game.Phase.SHOWING_ANSWER) {
                    Popups.Question.pressContinue();
                }
            }
            case "ok" -> {
                if (game.phase() == Game.Phase.SHOWING_SURPRISE) {
                    Popups.Surprise.pressOk();
                } else if (game.phase() == Game.Phase.SHOWING_NOTICE) {
                    presses.notice();
                }
            }
            default -> {
                // A word the game does not know is no press.
            }
        }
    }

    private Player playerOf(Pad pad) {
        for (Player player : game.players()) {
            if (key(player.name()).equals(key(pad.name)) && own.test(player)) {
                return player;
            }
        }
        return null;
    }

    private void tellSoon() {
        teller.restart();
    }

    /**
     * Tells every pad what its phone shows now; a pad that shows it already is not told again.
     */
    private void tell() {
        if (game == null) {
            return;
        }
        sendBoards();
        for (Pad pad : pads.values()) {
            Player player = pad.closed ? null : playerOf(pad);
            if (player == null) {
                continue;
            }
            String state = RoomMessages.encode(stateFor(player));
            if (pad.wantsBoard) {
                // The board changed with the game: its picture goes out now and once more when the move ended.
                boardLater.setRepeats(false);
                boardLater.restart();
            }
            if (state.equals(pad.lastState)) {
                continue;
            }
            pad.lastState = state;
            background(() -> {
                try {
                    RoomClientController.ask(pad.server, "/pad/state", RoomMessages.values("code", pad.code,
                            "key", pad.key, "s", state));
                } catch (IOException | RoomClientController.Refused ex) {
                    // The next change is told again.
                    pad.lastState = "";
                }
            });
        }
    }

    /**
     * What the phone of a player shows now: who the player is, whose turn it is and what can be pressed, the dice,
     * the four panthers, an open question or notice, and the last game actions. The words are in the language of the
     * game.
     *
     * @param player the player of the phone
     * @return the named values of the page
     */
    Map<String, String> stateFor(Player player) {
        Map<String, String> state = new LinkedHashMap<>();
        Game.Phase phase = game.phase();
        Player actor = game.isOver() ? null : game.playerToAct();
        boolean mine = actor == player;
        state.put("name", player.name());
        state.put("color", hex(player.color().rgb()));
        state.put("walked", Assets.Texts.get("phone.walked", game.stats().squaresWalked(player),
                game.stats().captures(player)));
        StringBuilder others = new StringBuilder();
        for (Player other : game.players()) {
            if (other != player) {
                others.append(others.isEmpty() ? "" : ";").append(other.name()).append(':')
                        .append(hex(other.color().rgb())).append(':').append(other.finishedCount()).append('/')
                        .append(other.pieces().size()).append(':').append(game.stats().captures(other));
            }
        }
        state.put("others", others.toString());
        state.put("turn", mine ? "1" : "0");
        state.put("mine", mine ? "1" : "0");
        String phaseWord = game.isOver() ? "over" : switch (phase) {
            case AWAITING_ROLL -> "roll";
            case AWAITING_MOVE -> "pick";
            case AWAITING_ANSWER -> "question";
            case SHOWING_ANSWER -> "answered";
            case SHOWING_SURPRISE -> "surprise";
            case SHOWING_NOTICE -> "notice";
            default -> "wait";
        };
        state.put("phase", phaseWord);
        state.put("head", game.isOver() ? Assets.Texts.get("phone.over")
                : mine && phase == Game.Phase.AWAITING_MOVE ? Assets.Texts.get("phone.pickNow")
                : mine ? Assets.Texts.get("phone.yourTurn")
                : Assets.Texts.get("phone.turnOf", actor.name()).toUpperCase(Locale.ROOT));
        state.put("dice", game.lastRoll().map(roll -> roll.multiplier() == Dice.Roll.NO_MULTIPLIER
                ? String.valueOf(roll.step()) : roll.step() + "," + roll.multiplier()).orElse(""));
        StringBuilder panthers = new StringBuilder();
        for (Piece piece : player.pieces()) {
            boolean movable = mine && phase == Game.Phase.AWAITING_MOVE && game.movablePieces().contains(piece);
            String kind = movable ? "m" : piece.isFinished() ? "h" : piece.isInCastle() ? "c" : "s";
            String words = Assets.Texts.get(movable ? "phone.canMove" : piece.isFinished() ? "phone.home"
                    : piece.isInCastle() ? "phone.inCastle" : "phone.onTheWay");
            panthers.append(panthers.isEmpty() ? "" : ",").append(piece.number()).append(':').append(kind)
                    .append(':').append(words.replace(',', ' ').replace(':', ' '));
        }
        state.put("panthers", panthers.toString());
        String line = "";
        if (phase == Game.Phase.SHOWING_SURPRISE && game.surprise().isPresent()) {
            line = Assets.Texts.surpriseTitle(game.surprise().get().surprise()) + ": "
                    + Assets.Texts.surprise(game.surprise().get());
        } else if (phase == Game.Phase.SHOWING_NOTICE && game.notice().isPresent()) {
            line = Assets.Texts.notice(game.notice().get());
        } else if (!game.isOver()) {
            line = mine ? Assets.Texts.get(phase == Game.Phase.AWAITING_MOVE ? "phone.linePick" : "phone.lineRoll",
                    player.name()) : Assets.Texts.get("phone.lineWait", actor.name());
        }
        state.put("line", line);
        if ((phase == Game.Phase.AWAITING_ANSWER || phase == Game.Phase.SHOWING_ANSWER)
                && game.question().isPresent()) {
            Question question = Assets.Texts.question(game.question().get());
            state.put("ql", Assets.Texts.get("question.level", Assets.Texts.level(question.level()),
                    Assets.Texts.topic(question.topic())));
            state.put("q", question.text());
            state.put("who", Assets.Texts.get("phone.answers", actor.name()));
            for (int i = 0; i < question.answers().size(); i++) {
                state.put("a" + i, question.answers().get(i));
            }
            StringBuilder hidden = new StringBuilder();
            for (int index : game.hiddenAnswers()) {
                hidden.append(hidden.isEmpty() ? "" : ",").append(index);
            }
            state.put("hidden", hidden.toString());
            if (phase == Game.Phase.SHOWING_ANSWER && lastAnswer != null) {
                state.put("right", String.valueOf(question.correctIndex()));
                state.put("chosen", String.valueOf(lastAnswer.chosenIndex()));
                state.put("why", Assets.Texts.answered(lastAnswer) + " "
                        + Assets.Texts.get("question.explanation", question.explanation()));
            }
        }
        state.put("log", String.join("\n", actions));
        // The game actions as the game screen shows them: the word of the tag, its color, what happened.
        StringBuilder acts = new StringBuilder();
        for (String[] action : shownActions.get()) {
            if (action.length == 3) {
                acts.append(acts.isEmpty() ? "" : "\n").append(action[0].replace('\t', ' ')).append('\t')
                        .append(action[1]).append('\t').append(action[2].replace('\t', ' ').replace('\n', ' '));
            }
        }
        state.put("acts", acts.toString());
        state.put("dir", Assets.Texts.language().isRightToLeft() ? "rtl" : "ltr");
        state.put("lang", Assets.Texts.language().code());
        // The fixed words of the page, in the language of the game.
        for (String word : List.of("connected", "notConnected", "youAre", "roll", "pick", "bigBoard", "actions",
                "continue", "ok", "question", "step", "boost", "questionOnPc", "board", "close", "boardWait",
                "rolling", "noActions")) {
            state.put("t." + word, Assets.Texts.get("phone.t." + word));
        }
        return state;
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb & 0xFFFFFF);
    }

    private void acted(String what) {
        actions.add(what);
        while (actions.size() > ACTIONS_SHOWN) {
            actions.remove(0);
        }
        tellSoon();
    }

    @Override
    public void diceRolled(Player player, Dice.Roll roll) {
        acted(Assets.Texts.get("phone.log.rolled", player.name(), roll.multiplier() == Dice.Roll.NO_MULTIPLIER
                ? String.valueOf(roll.step()) : roll.step() + " \u00d7 " + roll.multiplier()));
    }

    @Override
    public void pieceMoved(model.Move.Result result) {
        tellSoon();
    }

    @Override
    public void noticeRaised(Game.TurnNotice notice) {
        tellSoon();
    }

    @Override
    public void turnStarted(Player player, boolean extraRoll) {
        tellSoon();
    }

    @Override
    public void questionAsked(Player player, Question question) {
        tellSoon();
    }

    @Override
    public void questionAnswered(Game.Answer answer) {
        lastAnswer = answer;
        acted(Assets.Texts.get(answer.wasCorrect() ? "phone.log.right" : "phone.log.wrong",
                answer.player().name()));
    }

    @Override
    public void lifelineUsed(Player player, Game.Lifeline lifeline) {
        tellSoon();
    }

    @Override
    public void surpriseDrawn(Game.SurpriseEvent event) {
        tellSoon();
    }

    @Override
    public void gameOver(List<Player> ranking, Duration duration) {
        tellSoon();
    }
}
