package controller;

import model.Game;
import model.OnlineMatch;
import model.Player;
import model.QuestionBank;
import model.RoomMessages;
import view.Assets;
import view.OnlinePanel;
import view.Popups;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The controller of the online mode: friends on different computers meet in a room and play one match.
 * <ul>
 *     <li>On the Play Online screen it creates a room or joins one with its code, shows who is in the room, lets the
 *         host choose the level and start the match.</li>
 *     <li>It can also ask the room server for a match with anyone: the player chooses the number of players and the
 *         level, and the server brings together the players who chose the same. Such a room has no host; it starts
 *         by itself when it is full.</li>
 *     <li>When the host starts, it builds the same match as every other computer in the room ({@link OnlineMatch})
 *         and hands it to the game controller with its online side ({@link OnlinePlayController}).</li>
 *     <li>It passes on what the room sends, and tells the players when the connection is lost or the room is
 *         gone.</li>
 * </ul>
 * Talking to the room server takes time, so it is done in the background; everything that touches a screen runs on
 * the Swing event thread. A match at one computer never uses this controller and needs no internet.
 * <p>Singleton: the program has exactly one online controller.
 */
public final class OnlineController implements OnlinePanel.Listener {

    /**
     * One player in the room.
     */
    private static final class Member {
        private final String name;
        /** The panther color the player wishes for, or {@code null}. */
        private Player.Color wish;
        private boolean away;

        Member(String name, Player.Color wish) {
            this.name = name;
            this.wish = wish;
        }
    }

    /**
     * Receives what one room sends. After the room was left, what still arrives from it is ignored.
     */
    private final class Feed implements RoomClientController.Listener {

        private final RoomClientController source;

        Feed(RoomClientController source) {
            this.source = source;
        }

        @Override
        public void event(RoomMessages.Event event) {
            if (source == client) {
                handle(event);
            }
        }

        @Override
        public void connection(boolean connected) {
            if (source == client) {
                connectionChanged(connected);
            }
        }

        @Override
        public void roomGone() {
            if (source == client) {
                roomLost("online.problem.gone");
            }
        }
    }

    private static OnlineController uniqueInstance;

    /** The controllers this one works with; handed over by {@link #connect}. */
    private AppController app;
    private GameController games;

    private OnlinePanel screen;
    /** The room this computer is in, or {@code null}. */
    private RoomClientController client;
    /** The players in the room before the match, by seat. */
    private final Map<Integer, Member> members = new TreeMap<>();
    private Game.Level level = Game.Level.EASY;
    /** The online side of the running match, or {@code null} before the start. */
    private OnlinePlayController play;
    /** The name the player typed last, offered again the next time. */
    private String lastName = "";
    /** The panther color the player chose last; it is the wish this player enters a room with. */
    private Player.Color myColor = Player.Color.PRESETS.get(0);
    /** The color this computer last asked the room to note as its own, so it asks once. */
    private int settledColor = RoomClientController.NO_COLOR;
    /** Counts the tries to create or join, so the answer of an old try is ignored. */
    private int attempt;
    /** For a room of matched players: how many players it waits for. 0 for a room with a code. */
    private int matchSize;
    /** Starts a full room of matched players; each computer waits its turn, so one of them brings the questions. */
    private javax.swing.Timer matchStarter;
    /** Pause between the computers of a matched room before the next one tries to start it. */
    private static final int MATCH_START_STEP_MILLIS = 2500;

    /**
     * Use {@link #instance()}.
     */
    private OnlineController() {
    }

    /**
     * @return the one online controller of the program
     */
    public static synchronized OnlineController instance() {
        if (uniqueInstance == null) {
            uniqueInstance = new OnlineController();
        }
        return uniqueInstance;
    }

    /**
     * Hands this controller the controllers it works with. Called once by the application controller when it is
     * built.
     *
     * @param app   the application controller
     * @param games the game controller
     */
    void connect(AppController app, GameController games) {
        this.app = app;
        this.games = games;
    }

    /**
     * Connects the (re)built Play Online screen and shows on it where the player is: before a room, or in one.
     *
     * @param screen the Play Online screen
     */
    void setScreen(OnlinePanel screen) {
        this.screen = screen;
        screen.setListener(this);
        screen.setMyColor(myColor);
        showState();
    }

    /**
     * Prepares the Play Online screen before it is shown.
     */
    void open() {
        showState();
    }

    /**
     * @return {@code true} while this computer is in a room (before or during a match)
     */
    boolean isInRoom() {
        return client != null;
    }

    /**
     * Shows the page that fits: before a room, or in the room with its players and level.
     */
    private void showState() {
        if (client == null || play != null) {
            screen.showEntry(lastName);
        } else {
            screen.showRoom(client.code(), client.seat() == 0, matchSize);
            showRoom();
        }
    }

    /**
     * Shows who is in the room and its level.
     */
    private void showRoom() {
        List<OnlinePanel.Member> shown = new ArrayList<>();
        Map<Integer, Player.Color> colors = colors();
        // A room of matched players has no host.
        members.forEach((seat, member) -> shown.add(new OnlinePanel.Member(member.name, seat == 0 && matchSize == 0,
                seat == client.seat(), member.away, colors.get(seat))));
        screen.setMembers(shown);
        screen.setLevel(level);
    }

    /**
     * @return the panther color every player in the room has now, by seat: decided from the wishes the same way the
     *         match will decide it when it starts, so the room already shows the colors of the game
     */
    private Map<Integer, Player.Color> colors() {
        List<Player.Color> wishes = new ArrayList<>();
        members.values().forEach(member -> wishes.add(member.wish));
        List<Player.Color> given = OnlineMatch.assignColors(wishes);
        Map<Integer, Player.Color> bySeat = new TreeMap<>();
        int i = 0;
        for (Integer seat : members.keySet()) {
            bySeat.put(seat, given.get(i++));
        }
        return bySeat;
    }

    /**
     * The player chose a panther color. Before a room it is the wish for the next room. In a room it must be easy to
     * tell apart from the colors of the others (FR-11): then the room is told, otherwise the screen says why not.
     */
    @Override
    public void colorChosen(Player.Color color) {
        if (client == null || play != null) {
            myColor = color;
            return;
        }
        Map<Integer, Player.Color> colors = colors();
        for (Map.Entry<Integer, Player.Color> other : colors.entrySet()) {
            if (other.getKey() != client.seat() && (other.getValue().rgb() == color.rgb()
                    || other.getValue().isTooSimilarTo(color))) {
                showRoom();
                screen.showRoomMessage(Assets.Texts.get("online.problem.color", members.get(other.getKey()).name),
                        true);
                return;
            }
        }
        myColor = color;
        settledColor = color.rgb();
        client.send("color", RoomMessages.values("color", String.valueOf(color.rgb())));
    }

    /**
     * If this player's wish was not granted (another player in the room had that color first), the room is asked to
     * note the color this player got instead, so it stays this player's color.
     */
    private void settleMyColor() {
        if (client == null || play != null) {
            return;
        }
        Member me = members.get(client.seat());
        Player.Color mine = colors().get(client.seat());
        if (me != null && mine != null && (me.wish == null || me.wish.rgb() != mine.rgb())
                && settledColor != mine.rgb()) {
            settledColor = mine.rgb();
            client.send("color", RoomMessages.values("color", String.valueOf(mine.rgb())));
        }
    }

    // ------------------------------------------------------------------ the Play Online screen

    /**
     * Create a Room: the room server opens a room and this player is its host.
     */
    @Override
    public void createRequested(String name) {
        if (!nameIsFine(name)) {
            return;
        }
        int color = myColor.rgb();
        enter(name, 0, Game.Level.EASY, server -> RoomClientController.create(server, name, color));
    }

    /**
     * Find a Match: the room server puts this player together with others who chose the same number of players and
     * the same level. Medium and Hard are played with the questions of one of the matched computers.
     */
    @Override
    public void matchRequested(String name, int players, Game.Level chosen) {
        if (!nameIsFine(name)) {
            return;
        }
        int color = myColor.rgb();
        enter(name, players, chosen, server -> RoomClientController.match(server, name, players, chosen.name(), color));
    }

    /**
     * Join Room: this player enters the room with the typed code.
     */
    @Override
    public void joinRequested(String code, String name) {
        if (!nameIsFine(name)) {
            return;
        }
        if (RoomMessages.tidyCode(code).length() != RoomMessages.CODE_LENGTH) {
            screen.showEntryMessage(Assets.Texts.get("online.problem.code"), true);
            return;
        }
        int color = myColor.rgb();
        enter(name, 0, Game.Level.EASY, server -> RoomClientController.join(server, code, name, color));
    }

    /**
     * @return {@code true} if the name follows the rules of a player name (FR-10); otherwise the screen says so
     */
    private boolean nameIsFine(String name) {
        if (Player.isValidName(name)) {
            return true;
        }
        screen.showEntryMessage(Assets.Texts.get("online.problem.name", Player.NAME_MAX_LENGTH), true);
        return false;
    }

    /**
     * A request to the room server that creates or joins a room.
     */
    private interface Entry {
        RoomClientController open(String server) throws IOException, RoomClientController.Refused;
    }

    /**
     * Asks the room server in the background, then shows the room or says what went wrong (NFR-07).
     *
     * @param name     the name of the player
     * @param waitsFor for a match with anyone: how many players it has; 0 for a room with a code
     * @param chosen   the level the room starts with
     * @param entry    the request to the room server
     */
    private void enter(String name, int waitsFor, Game.Level chosen, Entry entry) {
        if (client != null) {
            return;
        }
        lastName = name;
        int mine = ++attempt;
        screen.setBusy(true);
        Thread worker = new Thread(() -> {
            RoomClientController opened = null;
            String problem = null;
            try {
                opened = entry.open(RoomClientController.serverAddress());
            } catch (RoomClientController.Refused ex) {
                problem = "online.problem." + ex.reason();
            } catch (IOException ex) {
                problem = "online.problem.unreachable";
            }
            RoomClientController result = opened;
            String failed = problem;
            SwingUtilities.invokeLater(() -> entered(mine, result, failed, waitsFor, chosen));
        }, "room-enter");
        worker.setDaemon(true);
        worker.start();
    }

    /**
     * The room server answered a try to create or join.
     */
    private void entered(int tried, RoomClientController opened, String problem, int waitsFor, Game.Level chosen) {
        if (tried != attempt || client != null) {
            // The player went elsewhere meanwhile: a room that was opened for this try is left again.
            if (opened != null) {
                leaveInBackground(opened);
            }
            return;
        }
        screen.setBusy(false);
        if (opened == null) {
            screen.showEntryMessage(problemText(problem), true);
            return;
        }
        client = opened;
        play = null;
        members.clear();
        level = chosen;
        matchSize = waitsFor;
        settledColor = RoomClientController.NO_COLOR;
        screen.showRoom(opened.code(), opened.seat() == 0, matchSize);
        showRoom();
        opened.listen(new Feed(opened), SwingUtilities::invokeLater);
    }

    /**
     * @return the text of a problem, or a general text if the room server gave a reason this game does not know
     */
    private static String problemText(String key) {
        String text = Assets.Texts.get(key, Player.NAME_MAX_LENGTH);
        return text.endsWith(key) || text.isBlank() ? Assets.Texts.get("online.problem.unreachable") : text;
    }

    /**
     * The host chose the level. Medium and Hard need a readable question bank at the host's computer, because the
     * whole room plays with the host's questions.
     */
    @Override
    public void levelChosen(Game.Level chosen) {
        if (client == null || client.seat() != 0 || play != null || matchSize > 0) {
            return;
        }
        if (!QuestionBank.instance().canPlay(chosen)) {
            // The pressed key goes back to the level the room has.
            screen.setLevel(level);
            screen.showRoomMessage(Assets.Texts.get("online.problem.questions"), true);
            return;
        }
        client.send("level", RoomMessages.values("level", chosen.name()));
    }

    /**
     * The host pressed Start Game: the room gets the host's questions and starts the match for everyone.
     */
    @Override
    public void startRequested() {
        if (client == null || client.seat() != 0 || play != null || matchSize > 0
                || members.size() < Player.MIN_PLAYERS) {
            return;
        }
        if (!sendStart()) {
            screen.showRoomMessage(Assets.Texts.get("online.problem.questions"), true);
        }
    }

    /**
     * Asks the room to start the match with the questions of this computer.
     *
     * @return {@code false} if this computer cannot bring the questions the level needs (NFR-27)
     */
    private boolean sendStart() {
        QuestionBank bank = QuestionBank.instance();
        if (!bank.canPlay(level)) {
            return false;
        }
        try {
            String questions = bank.isAvailable() ? OnlineMatch.encodeQuestions(bank.questions()) : "";
            client.send("start", RoomMessages.values("questions", questions));
            return true;
        } catch (UncheckedIOException ex) {
            return false;
        }
    }

    /**
     * A room of matched players starts by itself when it is full. Every computer in it could bring the questions, so
     * they take turns: the first seat tries at once, the next one a moment later, and so on, until the room has
     * started. A computer that cannot read its question bank leaves it to the others.
     */
    private void startMatchWhenFull() {
        if (matchStarter != null) {
            matchStarter.stop();
            matchStarter = null;
        }
        if (client == null || play != null || matchSize == 0 || members.size() != matchSize) {
            return;
        }
        RoomClientController room = client;
        int turn = new ArrayList<>(members.keySet()).indexOf(room.seat());
        matchStarter = new javax.swing.Timer(Math.max(1, turn * MATCH_START_STEP_MILLIS), e -> {
            if (client == room && play == null && members.size() == matchSize) {
                sendStart();
            }
        });
        matchStarter.setRepeats(false);
        matchStarter.start();
    }

    /**
     * Leave Room: back to the page before a room.
     */
    @Override
    public void leaveRequested() {
        leaveRoom();
        screen.showEntry(lastName);
    }

    /**
     * Back: the room is left and the main menu returns.
     */
    @Override
    public void onlineClosed() {
        attempt++;
        leaveRoom();
        app.showMenu();
    }

    // ------------------------------------------------------------------ what the room sends

    /**
     * Something happened in the room. Before the match it changes the Play Online screen; during the match it is
     * passed to the online side of the game.
     */
    private void handle(RoomMessages.Event event) {
        if (play != null) {
            play.receive(event);
            return;
        }
        switch (event.type()) {
            case JOINED -> members.put(event.seat(), new Member(event.get("name"),
                    OnlineMatch.colorOf(event.get("color"))));
            case COLOR -> {
                Member member = members.get(event.seat());
                if (member != null) {
                    member.wish = OnlineMatch.colorOf(event.get("color"));
                }
            }
            case LEFT -> members.remove(event.seat());
            case AWAY, BACK -> {
                Member member = members.get(event.seat());
                if (member != null) {
                    member.away = event.type() == RoomMessages.Type.AWAY;
                }
            }
            case LEVEL -> {
                try {
                    level = Game.Level.valueOf(event.get("level"));
                } catch (IllegalArgumentException ex) {
                    // A level this game does not know is ignored.
                }
            }
            case CLOSED -> {
                roomLost("online.problem.closed");
                return;
            }
            case START -> {
                startMatch(event);
                return;
            }
            default -> {
            }
        }
        showRoom();
        settleMyColor();
        startMatchWhenFull();
    }

    /**
     * The host started: this computer builds the same match as all the others and opens the game screen.
     */
    private void startMatch(RoomMessages.Event start) {
        OnlineMatch match;
        try {
            match = new OnlineMatch(start);
        } catch (RuntimeException ex) {
            roomLost("online.problem.start");
            return;
        }
        RoomClientController room = client;
        play = new OnlinePlayController(games, match, room.code(), room.seat(), values -> room.send("command", values),
                () -> roomLost("online.problem.sync"));
        if (!app.startOnlineMatch(play)) {
            play = null;
            leaveRoom();
            screen.showEntry(lastName);
        }
    }

    /**
     * The connection to the room server was lost or is back.
     */
    private void connectionChanged(boolean connected) {
        if (play != null) {
            games.connectionChanged(connected);
        } else if (client != null) {
            if (connected) {
                showRoom();
            } else {
                screen.showRoomMessage(Assets.Texts.get("online.connectionLost"), true);
            }
        }
    }

    /**
     * This computer is no longer part of the room: it was closed, the player was away too long, or the match can no
     * longer be followed. A running match ends here (it is not saved), and a window says why (NFR-07).
     *
     * @param reason the key of the text that says why
     */
    private void roomLost(String reason) {
        boolean inMatch = play != null;
        if (inMatch) {
            games.stop();
            games.endOnline();
        }
        leaveRoom();
        screen.showEntry(lastName);
        if (inMatch) {
            app.showMenu();
            Popups.Message.error(app.frame(), Assets.Texts.get(reason), Assets.Texts.get("online.problem.fix"));
        } else {
            screen.showEntryMessage(Assets.Texts.get(reason), true);
        }
    }

    // ------------------------------------------------------------------ leaving

    /**
     * The player at this computer quit the running online match: it goes on for the others, and the computer plays
     * for this player (TD-15).
     */
    void leaveMatch() {
        games.stop();
        games.endOnline();
        leaveRoom();
    }

    /**
     * The online match is over: its room is not needed any more.
     */
    void matchEnded() {
        if (play != null) {
            games.endOnline();
            leaveRoom();
        }
    }

    /**
     * Leaves the room, if this computer is in one. The room server is told in the background.
     */
    void leaveRoom() {
        RoomClientController room = client;
        client = null;
        play = null;
        matchSize = 0;
        if (matchStarter != null) {
            matchStarter.stop();
            matchStarter = null;
        }
        members.clear();
        if (room != null) {
            leaveInBackground(room);
        }
    }

    /**
     * The program is closing: the room is told before the program ends, so the others see at once that this player
     * left.
     */
    void leaveBeforeExit() {
        RoomClientController room = client;
        client = null;
        play = null;
        if (room != null) {
            room.leave();
        }
    }

    /**
     * Tells the room server that this player leaves, without making the screen wait.
     */
    private static void leaveInBackground(RoomClientController room) {
        Thread worker = new Thread(room::leave, "room-leave");
        worker.setDaemon(true);
        worker.start();
    }
}
