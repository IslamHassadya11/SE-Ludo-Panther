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
        /** {@code true} if the player said that a phone is the controller. */
        private boolean phone;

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

        @Override
        public void emote(int seat, String key) {
            if (source == client && play != null) {
                play.emoteReceived(seat, key);
            }
        }

        @Override
        public void chat(int seat, String text) {
            if (source == client && play != null) {
                play.chatReceived(seat, text);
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
    /** {@code true} if the room of this computer is the room of a tournament game: it has no rematch. */
    private boolean tournamentRoom;
    /** After a match: {@code true} while the players of the room can still want a rematch. */
    private boolean rematchOpen;
    /** The seats that want the rematch, as the room told. */
    private final java.util.Set<Integer> readySeats = new java.util.TreeSet<>();
    /** {@code true} once the player at this computer pressed Rematch. */
    private boolean iAmReady;
    /** Until when the players can want the rematch, in milliseconds. */
    private long rematchUntil;
    /** Counts the seconds of the rematch down on the victory screen. */
    private final javax.swing.Timer rematchClock = new javax.swing.Timer(250, e -> rematchTick());
    /** After the time is over, how long this computer still waits for the room to begin the rematch. */
    private static final long REMATCH_GRACE_MILLIS = 5000;
    /** {@code true} if the host of this room chose to play with lifelines. */
    private boolean lifelines;
    /** {@code true} while this computer only watches the game of its room: a game of a tournament. */
    private boolean watching;
    /** What the room told since the match on screen started, the start first: the replay of the match. */
    private final List<model.Replay.Moment> tape = new ArrayList<>();
    /** When the match on screen started, in milliseconds since 1970. */
    private long tapeStart;
    /** For a watcher who came in later: how many things had happened in the room when the watching began. */
    private int watchFrom;
    /** What the room told a watcher who came in later, kept until all of it has arrived. */
    private final List<RoomMessages.Event> backlog = new ArrayList<>();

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
        // A logged-in player comes in with the name and the panther color of the profile.
        if (client == null) {
            app.playerAccount().profile().ifPresent(profile -> {
                lastName = profile.name();
                myColor = Player.Color.of(profile.color());
                screen.setMyColor(myColor);
            });
        }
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
        lifelines = false;
        matchSize = waitsFor;
        settledColor = RoomClientController.NO_COLOR;
        screen.showRoom(opened.code(), opened.seat() == 0, matchSize);
        showRoom();
        opened.listen(new Feed(opened), SwingUtilities::invokeLater);
        app.onlineRoomOpened();
    }

    /**
     * Enters the room of a tournament game. A player of the game sits in it: the game starts by itself once both
     * players are in, with the questions of one of them. Everybody else only watches it.
     *
     * @param opened    the connection to the room
     * @param chosen    the level of the tournament
     * @param onlyWatch {@code true} to watch the game without playing in it
     * @param oldEvents for a watcher: how many things had happened in the room already; 0 for a player
     */
    void openTournamentRoom(RoomClientController opened, Game.Level chosen, boolean onlyWatch, int oldEvents) {
        attempt++;
        leaveRoom();
        client = opened;
        play = null;
        members.clear();
        level = chosen;
        matchSize = 2;
        settledColor = RoomClientController.NO_COLOR;
        watching = onlyWatch;
        tournamentRoom = true;
        watchFrom = onlyWatch ? Math.max(0, oldEvents) : 0;
        opened.listen(new Feed(opened), SwingUtilities::invokeLater);
    }

    /**
     * @return {@code true} while this computer only watches the game of its room
     */
    boolean isWatching() {
        return client != null && watching;
    }

    /**
     * @return {@code true} while a match of the room of this computer is on the game screen
     */
    boolean isInMatch() {
        return play != null;
    }

    /**
     * The host chose Lifelines On or Off on the page of the room.
     */
    @Override
    public void lifelinesChosen(boolean on) {
        lifelines = on;
    }

    /**
     * Create tournament on the Play Online screen: a new online tournament with this player as its host.
     */
    @Override
    public void tournamentCreateRequested(String name, Game.Level chosen) {
        if (nameIsFine(name)) {
            lastName = name;
            app.tournament().create(name, myColor.rgb(), chosen, problem -> screen.showEntryMessage(problem, true));
        }
    }

    /**
     * Join tournament on the Play Online screen: this player enters the tournament with the typed code.
     */
    @Override
    public void tournamentJoinRequested(String code, String name) {
        if (!nameIsFine(name)) {
            return;
        }
        if (RoomMessages.tidyCode(code).length() != RoomMessages.CODE_LENGTH) {
            screen.showEntryMessage(Assets.Texts.get("online.problem.code"), true);
            return;
        }
        lastName = name;
        app.tournament().join(code, name, myColor.rgb(), problem -> screen.showEntryMessage(problem, true));
    }

    /**
     * @return the room of this computer as an invitation for a friend: its code, its level and how many players are
     *         in it; empty while this computer is in no room, in a room of matched players, or in a match
     */
    java.util.Optional<model.PlayerAccounts.Invite> roomForInvite() {
        if (client == null || play != null || matchSize > 0) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new model.PlayerAccounts.Invite("", 0, client.code(), level,
                Math.max(1, members.size()), RoomMessages.MAX_PLAYERS));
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
            // Lifelines are the choice of the host of a room with a code, and belong to the levels with questions.
            boolean withLifelines = lifelines && matchSize == 0 && level != Game.Level.EASY;
            client.send("start", RoomMessages.values("questions", questions, "lifelines", withLifelines ? "1" : ""));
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
     * How a player of the room plays, for the Connect your phone screen.
     *
     * @param name  the name of the player
     * @param color the panther color of the player in the room
     * @param mine  {@code true} for the player at this computer
     * @param phone {@code true} if the player said that a phone is the controller
     */
    record PhoneRow(String name, Player.Color color, boolean mine, boolean phone) {
    }

    /**
     * Phones on the room page: the Connect your phone screen opens for the player at this computer.
     */
    @Override
    public void roomPhonesChosen() {
        if (isBeforeMatch()) {
            app.openOnlinePhone();
        }
    }

    /**
     * @return {@code true} while this computer is in a room whose match has not started, as a player
     */
    boolean isBeforeMatch() {
        return client != null && play == null && !watching && !rematchOpen && members.containsKey(client.seat());
    }

    /**
     * @return the players of the room and how each of them plays, in the order of their seats; empty without a room
     */
    List<PhoneRow> phoneRows() {
        List<PhoneRow> rows = new ArrayList<>();
        if (client == null) {
            return rows;
        }
        Map<Integer, Player.Color> colors = colors();
        members.forEach((seat, member) -> rows.add(new PhoneRow(member.name, colors.get(seat),
                seat == client.seat(), member.phone)));
        return rows;
    }

    /**
     * @return the code of the room of this computer, or an empty text
     */
    String roomCode() {
        return client == null ? "" : client.code();
    }

    /**
     * @return the level of the room of this computer
     */
    Game.Level roomLevel() {
        return level;
    }

    /**
     * Tells the room whether a phone is the controller of the player at this computer; the room is told only before
     * the match and only when it changes.
     *
     * @param on {@code true} with a connected phone
     */
    void tellPhone(boolean on) {
        if (!isBeforeMatch()) {
            return;
        }
        Member me = members.get(client.seat());
        if (me.phone != on) {
            client.send("pad", RoomMessages.values("on", on ? "1" : "0"));
        }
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
            tape.add(new model.Replay.Moment(System.currentTimeMillis() - tapeStart, event));
            play.receive(event);
            return;
        }
        if (watching && watchFrom > 0) {
            // A watcher who came in later is told everything that happened so far: it is kept until all of it is
            // here, and then the game is brought to where it stands now without playing it over.
            backlog.add(event);
            if (event.number() >= watchFrom - 1) {
                List<RoomMessages.Event> old = new ArrayList<>(backlog);
                backlog.clear();
                watchFrom = 0;
                catchUp(old);
            }
            return;
        }
        switch (event.type()) {
            case READY -> {
                if (rematchOpen && readySeats.add(event.seat())) {
                    // The room gives the others its own time from the first wish on.
                    rematchUntil = Math.max(rematchUntil,
                            System.currentTimeMillis() + RoomMessages.REMATCH_SECONDS * 1000L);
                    rematchTick();
                }
                return;
            }
            case REMATCH -> {
                beginRematch(event);
                return;
            }
            case JOINED -> members.put(event.seat(), new Member(event.get("name"),
                    OnlineMatch.colorOf(event.get("color"))));
            case COLOR -> {
                Member member = members.get(event.seat());
                if (member != null) {
                    member.wish = OnlineMatch.colorOf(event.get("color"));
                }
            }
            case PAD -> {
                Member member = members.get(event.seat());
                if (member != null) {
                    member.phone = "1".equals(event.get("on"));
                }
            }
            case LEFT -> {
                members.remove(event.seat());
                readySeats.remove(event.seat());
            }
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
                startMatch(event, List.of());
                return;
            }
            default -> {
            }
        }
        if (rematchOpen) {
            // After a match the victory screen is on view, not the room: only its line of ready players follows.
            rematchTick();
            return;
        }
        showRoom();
        app.onlinePhonesChanged();
        if (!watching) {
            settleMyColor();
            startMatchWhenFull();
        }
    }

    // ------------------------------------------------------------------ the rematch after an online match

    /**
     * @return {@code true} while the players of the room of this computer can still want a rematch
     */
    boolean isRematchOpen() {
        return rematchOpen && client != null;
    }

    /**
     * Rematch on the victory screen after an online match: the room is told that this player wants it.
     */
    void rematchRequested() {
        if (isRematchOpen() && !iAmReady) {
            iAmReady = true;
            client.send("rematch", Map.of());
        }
    }

    /**
     * The player went away from the victory screen: the room is left, and with it the rematch.
     */
    void rematchAbandoned() {
        if (rematchOpen) {
            endRematch();
            leaveRoom();
        }
    }

    /**
     * Shows the seconds that are left and how many players are ready; when the time is over and the room did not
     * begin a rematch, the room is left.
     */
    private void rematchTick() {
        if (!rematchOpen || client == null) {
            rematchClock.stop();
            return;
        }
        long left = rematchUntil - System.currentTimeMillis();
        if (left < (iAmReady ? -REMATCH_GRACE_MILLIS : 0)) {
            endRematch();
            leaveRoom();
            return;
        }
        app.onlineRematchChanged((int) Math.max(0, (left + 999) / 1000), readySeats.size(), members.size());
    }

    private void endRematch() {
        rematchOpen = false;
        rematchClock.stop();
        readySeats.clear();
        iAmReady = false;
        app.onlineRematchChanged(-1, 0, 0);
    }

    /**
     * The room begins the rematch: the players who wanted it are in the room before a match again. One of them
     * brings the questions and starts; they take turns as in a room of matched players, the first seat at once.
     */
    private void beginRematch(RoomMessages.Event event) {
        java.util.Set<Integer> seats = new java.util.TreeSet<>();
        for (String seat : event.get("seats").split(",")) {
            try {
                seats.add(Integer.parseInt(seat.strip()));
            } catch (NumberFormatException ex) {
                // A seat that is not a number is no seat.
            }
        }
        boolean mine = client != null && seats.contains(client.seat());
        endRematch();
        if (!mine) {
            leaveRoom();
            return;
        }
        members.keySet().retainAll(seats);
        RoomClientController room = client;
        int turn = new ArrayList<>(members.keySet()).indexOf(room.seat());
        if (matchStarter != null) {
            matchStarter.stop();
        }
        matchStarter = new javax.swing.Timer(Math.max(1, turn * MATCH_START_STEP_MILLIS), e -> {
            if (client == room && play == null) {
                sendStart();
            }
        });
        matchStarter.setRepeats(false);
        matchStarter.start();
    }

    /**
     * Brings a watcher who came in later up to date. What happened before the start is handled as usual. The actions
     * of the match so far are performed on the game without the screen, up to the last moment the game did not wait
     * in a question or surprise window; the few actions after that moment are shown like every new action, so the
     * window they belong to opens.
     *
     * @param old everything the room told so far, in its order
     */
    private void catchUp(List<RoomMessages.Event> old) {
        int startAt = -1;
        for (int i = 0; i < old.size(); i++) {
            if (old.get(i).type() == RoomMessages.Type.START) {
                startAt = i;
                break;
            }
        }
        if (startAt < 0) {
            old.forEach(this::handle);
            return;
        }
        old.subList(0, startAt).forEach(this::handle);
        List<RoomMessages.Event> after = old.subList(startAt + 1, old.size());
        int silent = 0;
        try {
            OnlineMatch trial = new OnlineMatch(old.get(startAt));
            for (int i = 0; i < after.size(); i++) {
                perform(trial, after.get(i));
                Game.Phase phase = trial.game().phase();
                if (phase != Game.Phase.AWAITING_ANSWER && phase != Game.Phase.SHOWING_ANSWER
                        && phase != Game.Phase.SHOWING_SURPRISE) {
                    silent = i + 1;
                }
            }
        } catch (RuntimeException ex) {
            roomLost("online.problem.start");
            return;
        }
        startMatch(old.get(startAt), after.subList(0, silent));
        for (RoomMessages.Event event : after.subList(silent, after.size())) {
            if (play != null) {
                tape.add(new model.Replay.Moment(System.currentTimeMillis() - tapeStart, event));
                play.receive(event);
            }
        }
    }

    /**
     * Performs one thing the room told on a match, without a screen: an action of the match, or a player who left,
     * lost the connection or is back.
     */
    private static void perform(OnlineMatch match, RoomMessages.Event event) {
        switch (event.type()) {
            case LEFT, AWAY -> match.setPresent(event.seat(), false);
            case BACK -> match.setPresent(event.seat(), true);
            case COMMAND -> {
                long salt;
                try {
                    salt = Long.parseLong(event.get("salt"));
                } catch (NumberFormatException ex) {
                    salt = 0;
                }
                match.perform(OnlineMatch.Command.parse(event.get("c"))
                        .orElse(new OnlineMatch.Command(OnlineMatch.Action.AUTO_OFF, -1, 0)), event.seat(), salt);
            }
            default -> {
            }
        }
    }

    /**
     * The host started: this computer builds the same match as all the others and opens the game screen.
     *
     * @param start what the room told about the start
     * @param done  for a watcher who came in later: what happened in the match so far; empty for everybody else
     */
    private void startMatch(RoomMessages.Event start, List<RoomMessages.Event> done) {
        OnlineMatch match;
        tape.clear();
        tapeStart = System.currentTimeMillis();
        tape.add(new model.Replay.Moment(0, start));
        for (RoomMessages.Event event : done) {
            tape.add(new model.Replay.Moment(0, event));
        }
        try {
            match = new OnlineMatch(start);
            // For a watcher who came in later: what was played already, performed without the screen.
            for (RoomMessages.Event event : done) {
                perform(match, event);
            }
        } catch (RuntimeException ex) {
            roomLost("online.problem.start");
            return;
        }
        RoomClientController room = client;
        boolean onlyWatches = watching;
        // A watcher sends nothing: no action of the match and no emote.
        play = new OnlinePlayController(games, match, room.code(), room.seat(), values -> {
            if (!onlyWatches) {
                room.send("command", values);
            }
        }, () -> roomLost("online.problem.sync"));
        play.setEmoteSender(key -> {
            if (!onlyWatches) {
                room.send("emote", RoomMessages.values("e", key));
            }
        });
        if (!onlyWatches) {
            play.setChatSender((text, then) -> room.sendChat(text, javax.swing.SwingUtilities::invokeLater, then));
        }
        if (!app.startOnlineMatch(play)) {
            play = null;
            leaveRoom();
            screen.showEntry(lastName);
        }
    }

    /**
     * @return the replay of the online match on screen as it stands now; empty if no match was started
     */
    java.util.Optional<model.Replay> replay() {
        return model.Replay.ofRoom(tape);
    }

    /**
     * @return how many actions the room told since the match on screen started
     */
    int tapeActions() {
        int count = 0;
        for (model.Replay.Moment each : tape) {
            if (each.event().type() == RoomMessages.Type.COMMAND) {
                count++;
            }
        }
        return count;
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
            OnlinePlayController over = play;
            games.endOnline();
            if (watching || tournamentRoom || client == null) {
                leaveRoom();
                return;
            }
            // The players stay in the room for a moment: whoever presses Rematch in time plays again.
            play = null;
            members.keySet().removeIf(seat -> !over.isSeatPresent(seat));
            readySeats.clear();
            iAmReady = false;
            rematchOpen = members.size() >= RoomMessages.MIN_PLAYERS;
            if (!rematchOpen) {
                leaveRoom();
                return;
            }
            rematchUntil = System.currentTimeMillis() + RoomMessages.REMATCH_SECONDS * 1000L;
            rematchClock.start();
            rematchTick();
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
        watching = false;
        tournamentRoom = false;
        if (rematchOpen) {
            endRematch();
        }
        watchFrom = 0;
        backlog.clear();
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
