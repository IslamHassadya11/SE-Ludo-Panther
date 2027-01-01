package controller;

import model.OnlineMatch;
import model.PlayedGame;
import model.PlayerAccounts;
import model.RoomMessages;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The room server of the online mode: a small program that runs on one computer everyone can reach, so friends on
 * different computers can play one match.
 * <ul>
 *     <li>It keeps <b>rooms</b>. A player creates a room and gets its code; up to three friends join with that
 *         code.</li>
 *     <li>It also <b>matches</b> players who do not know each other: a player says how many players and which level
 *         they want, and the server puts everyone who chose the same into one room. That room starts when it is
 *         full.</li>
 *     <li>Each room has a numbered list of what happened in it ({@link RoomMessages.Event}). The server only adds to this
 *         list and hands it out; every game in the room reads the same list in the same order.</li>
 *     <li>The server does not know the rules of Panther Ludo. The games themselves play by the rules, through the
 *         same model as a match at one computer ({@link OnlineMatch}). For every action the server adds a random
 *         number, which the games use for the dice, so no player can know a roll in advance.</li>
 *     <li>A game asks "what is new in my room?" and the server answers as soon as something happens (or after
 *         {@value #POLL_WAIT_MILLIS} ms with nothing). This also tells the server which players are still
 *         connected.</li>
 * </ul>
 * It is started with {@code java -cp PantherLudo.jar controller.RoomServerController [port] [address] [data folder]}
 * and needs only Java itself. A room is forgotten when its match is over. The only thing the server keeps on disk is
 * the file of the player accounts ({@link PlayerAccounts}) in its data folder: names, salted password hashes, levels
 * and coins, never a password. Started without a data folder, it has no accounts and refuses to register or log in.
 */
public final class RoomServerController {

    /** The port the server listens on when none is given. */
    public static final int DEFAULT_PORT = 8090;
    /** How long the server holds a "what is new?" request when nothing happens. */
    static final long POLL_WAIT_MILLIS = 20_000;
    /** A player who has not asked for this long has lost the connection. */
    static final long AWAY_AFTER_MILLIS = 10_000;
    /** A player whose connection is lost for this long has left the room. */
    static final long LEFT_AFTER_MILLIS = 5 * 60_000;
    /** A room in which nothing happened for this long is removed. */
    static final long ROOM_IDLE_MILLIS = 2 * 60 * 60_000;
    /** A closed or empty room is kept this long, so the last messages still arrive. */
    static final long ROOM_LINGER_MILLIS = 60_000;
    /** The most rooms at one time. */
    static final int MAX_ROOMS = 500;
    /** The most seats one room ever hands out (players may leave before the start and others join). */
    static final int MAX_SEATS_EVER = 16;
    /** The most events one room keeps. */
    static final int MAX_EVENTS = 50_000;
    /** The longest request the server reads, in bytes (the questions of the host are the longest part). */
    static final int MAX_REQUEST_BYTES = 1024 * 1024;
    /** How many of the last games of a player the Players page of the admin gets. */
    static final int PLAYER_GAMES_SHOWN = 30;
    /** The longest player name, as in the game (FR-10). */
    static final int NAME_MAX_LENGTH = 10;

    /** The levels of the game, as the games name them. */
    private static final List<String> LEVELS = List.of("EASY", "MEDIUM", "HARD");

    /** HTTP status codes of the answers. */
    private static final int OK = 200;
    private static final int BAD_REQUEST = 400;
    private static final int REFUSED = 409;
    private static final int GONE = 410;

    /**
     * One seat of a room.
     */
    private static final class Seat {
        private final String name;
        private final String token;
        /** The panther color the player wishes for, as an RGB number, or an empty text. */
        private String color;
        private boolean left;
        private boolean away;
        private long lastSeen;
        /** How many "what is new?" requests of this seat are waiting now. */
        private int waiting;
        /** When this seat last sent an emote. */
        private long lastEmote;
        /** {@code true} if the player said that a phone is the controller. */
        private boolean phone;
        /** The profile the player sits here with, or {@code null} for a guest. */
        private String account;

        Seat(String name, String token, String color, long now) {
            this.name = name;
            this.token = token;
            this.color = color;
            this.lastSeen = now;
        }
    }

    /**
     * One room: its seats and the list of what happened in it.
     */
    private static final class Room {
        private final String code;
        private final ReentrantLock lock = new ReentrantLock();
        private final Condition changed = lock.newCondition();
        private final List<RoomMessages.Event> events = new ArrayList<>();
        private final List<Seat> seats = new ArrayList<>();
        /** For a room of matched players: how many players it waits for. 0 for a room that is joined with its code. */
        private final int matchSize;
        private String level;
        private boolean started;
        private boolean closed;
        /** How many actions of the match were accepted so far. */
        private int commands;
        private long lastActivity;
        /** When the room was closed or became empty, or 0. */
        private long endedAt;

        Room(String code, long now, int matchSize, String level) {
            this.code = code;
            this.lastActivity = now;
            this.matchSize = matchSize;
            this.level = level;
        }

        /** Adds an event to the list and wakes every waiting request. Call with the lock held. */
        /**
         * The emotes of the match: they are no events of the game, so a player who comes back later is not shown old
         * ones. Each has a number, the seat of its player and its short name.
         */
        private final List<String[]> emotes = new ArrayList<>();
        /** The number of the newest emote; -1 while there is none. */
        private int emoteNumber = -1;
        /**
         * The lines of the game chat: the number of the line, the seat of its writer and the words. Like the emotes
         * they are no events of the game.
         */
        private final List<String[]> chatLines = new ArrayList<>();
        /** The number of the newest line of the game chat; -1 while there is none. */
        private int chatNumber = -1;

        void add(RoomMessages.Type type, int seat, Map<String, String> data) {
            RoomMessages.Event event = new RoomMessages.Event(events.size(), type, seat, data);
            events.add(event);
            changed.signalAll();
            if (cup != null) {
                follow(event);
            }
            if (referee != null) {
                referee.follow(event);
            }
        }

        /** The checker of this room, on a server that keeps accounts; {@code null} otherwise. */
        private MatchReferee referee;

        /** @return the profile of a seat, or {@code null} for a guest or a seat nobody sits on. */
        private String accountOf(int seat) {
            return seat >= 0 && seat < seats.size() ? seats.get(seat).account : null;
        }

        /** @return the name a seat plays with, or an empty text for a seat nobody sits on. */
        private String nameOf(int seat) {
            return seat >= 0 && seat < seats.size() ? seats.get(seat).name : "";
        }

        /** After a match: the seats that want a rematch, and until when the others may say so too (0: nobody yet). */
        private final java.util.Set<Integer> readySeats = new java.util.TreeSet<>();
        private long rematchDeadline;
        /** {@code true} once a rematch began: any of its players may start it, with the questions they bring. */
        private boolean rematch;
        /** Whether the last match of this room was started with lifelines; a rematch is played the same way. */
        private boolean lifelines;
        /** For a room of a tournament game: the tournament it belongs to; {@code null} for every other room. */
        private Cup cup;
        /** The number of the game of the tournament that is played in this room. */
        private int bout;
        /** Who shows this key may read what happens in the room without a seat: the watchers of the tournament. */
        private String watchKey;
        /** The number of the tournament player of each seat. */
        private final List<Integer> entrantOfSeat = new ArrayList<>();
        /** The match as the server follows it, to know its result itself; {@code null} before the start. */
        private model.OnlineMatch match;
        /** How many panthers the player of each seat brought home. */
        private final int[] home = new int[2];
        /** The seat that won the game, or -1 while it is not over. */
        private int winnerSeat = -1;
        /** The seat whose turn it is, or -1 before the start. */
        private int turnSeat = -1;
        /** The right answers and the answered questions of the player of each seat. */
        private final int[] right = new int[2];
        private final int[] asked = new int[2];
        /** How many big moments of the match were told to the tournament already. */
        private int momentsTold;
        /** The seat of the first player who left before the game was over, or -1. */
        private int forfeitSeat = -1;

        /**
         * The room of a tournament game follows its own match: the server performs every action on its own copy of
         * the game, so the server itself knows how many panthers are home and who won. Call with the lock held.
         */
        private void follow(RoomMessages.Event event) {
            try {
                switch (event.type()) {
                    case START -> match = new model.OnlineMatch(event);
                    case COMMAND -> {
                        if (match != null) {
                            model.OnlineMatch.Command command = model.OnlineMatch.Command.parse(event.get("c"))
                                    .orElse(new model.OnlineMatch.Command(model.OnlineMatch.Action.AUTO_OFF, -1, 0));
                            match.perform(command, event.seat(), Long.parseLong(event.get("salt")));
                            for (int i = 0; i < home.length; i++) {
                                home[i] = match.playerAt(i).map(model.Player::finishedCount).orElse(0);
                                int seat = i;
                                match.playerAt(i).ifPresent(player -> {
                                    right[seat] = match.game().stats().questionsRight(player);
                                    asked[seat] = right[seat] + match.game().stats().questionsWrong(player);
                                });
                            }
                            turnSeat = match.game().isOver() ? -1 : match.seatOf(match.game().playerToAct());
                            if (winnerSeat < 0 && match.game().isOver()) {
                                winnerSeat = match.game().winner().map(match::seatOf).orElse(-1);
                            }
                        }
                    }
                    case LEFT -> {
                        if (match != null) {
                            match.setPresent(event.seat(), false);
                        }
                        if (winnerSeat < 0 && forfeitSeat < 0) {
                            forfeitSeat = event.seat();
                        }
                    }
                    case AWAY -> {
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
            } catch (RuntimeException ex) {
                // A game the server cannot follow is decided when a player leaves it.
                match = null;
            }
        }

        /** @return how many seats are taken by players who have not left. Call with the lock held. */
        int players() {
            return (int) seats.stream().filter(s -> !s.left).count();
        }
    }

    /** The most tournaments at one time. */
    static final int MAX_CUPS = 100;
    /** A player of a tournament who has not asked for this long has left it. */
    static final long CUP_LEFT_AFTER_MILLIS = 150_000;
    /** A finished tournament is kept this long, so everybody sees the champion. */
    static final long CUP_LINGER_MILLIS = 10 * 60_000;

    /**
     * One online tournament: its bracket, the secret of each of its players and the room of every game being played.
     */
    private static final class Cup {
        private final String code;
        private final ReentrantLock lock = new ReentrantLock();
        private final model.Tournament bracket;
        /** The secret each player shows with every request, by the number of the player. */
        private final List<String> tokens = new ArrayList<>();
        /** The account name of each player who is logged in, or an empty text. */
        private final List<String> accountNames = new ArrayList<>();
        private final List<Long> lastSeen = new ArrayList<>();
        /** The room of each game that is being played or was played, by the number of the game; else {@code null}. */
        private final Room[] roomOf = new Room[model.Tournament.BOUTS];
        /** When the room of each game was opened: the players have a limited time to enter it. */
        private final long[] readySince = new long[model.Tournament.BOUTS];
        private boolean prizeGiven;
        private long lastActivity;
        /** When the tournament was decided or became empty, or 0. */
        private long endedAt;

        Cup(String code, model.Game.Level level, long now) {
            this.code = code;
            this.bracket = new model.Tournament(level);
            this.lastActivity = now;
        }

        /** @return the number of the player with this secret who has not left, or -1. Call with the lock held. */
        int entrantOf(String token) {
            for (int i = 0; i < tokens.size(); i++) {
                if (tokens.get(i).equals(token) && !bracket.snapshot().entrants().get(i).left()) {
                    return i;
                }
            }
            return -1;
        }
    }

    /**
     * An answer to one request.
     */
    private record Reply(int status, String body) {

        static Reply ok(String... namesAndValues) {
            return new Reply(OK, RoomMessages.encode(RoomMessages.values(namesAndValues)));
        }

        static Reply error(int status, String reason) {
            return new Reply(status, RoomMessages.encode(RoomMessages.values("error", reason)));
        }
    }

    /** The rooms by code, oldest first, so players who wait longest are matched first. */
    private final Map<String, Room> rooms = new LinkedHashMap<>();
    /** How many requests ended in an unexpected error since the server started: the server problems of the report. */
    private final java.util.concurrent.atomic.AtomicInteger problems = new java.util.concurrent.atomic.AtomicInteger();
    /** The online tournaments, by their code. */
    private final Map<String, Cup> cups = new LinkedHashMap<>();
    private final SecureRandom random = new SecureRandom();
    /** The accounts of the players, or {@code null} on a server without accounts. */
    private final PlayerAccounts accounts;
    /** The boards kept for short share codes, in the data folder of the accounts; {@code null} without accounts. */
    private final model.SharedBoards sharedBoards;
    /** The reports, the cases of the checker and the bans; {@code null} on a server without accounts. */
    private final model.Moderation moderation;
    /** The chats between friends; {@code null} on a server without accounts. */
    private final model.FriendChats chats;
    /** Stops messages with bad words in every chat of this server, and mutes who writes them again and again. */
    private final model.ChatGuard chatGuard = new model.ChatGuard();
    /** The recordings the server keeps for its players. */
    private final model.ReplayShelf replays;
    /** The account of the admin on this server, for the admin inbox; {@code null} without accounts. */
    private final model.Admin admin;
    /** The keys of the visits of the admin that are open now. */
    private final java.util.Set<String> adminVisits = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** The coins of the accounts are checked against what the server gave this often, in seconds. */
    static final int COIN_CHECK_SECONDS = 120;
    private final HttpServer http;
    private final ScheduledExecutorService janitor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "room-janitor");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Starts a room server.
     *
     * @param address the address to listen on, or {@code null} for every address of this computer
     * @param port    the port, or 0 for any free port
     * @throws IOException if the port cannot be opened
     */
    public RoomServerController(String address, int port) throws IOException {
        this(address, port, null);
    }

    /**
     * Starts a room server that also keeps the accounts of the players.
     *
     * @param address  the address to listen on, or {@code null} for every address of this computer
     * @param port     the port, or 0 for any free port
     * @param accounts the accounts of the players, or {@code null} for a server without accounts
     * @throws IOException if the port cannot be opened
     */
    public RoomServerController(String address, int port, PlayerAccounts accounts) throws IOException {
        this.accounts = accounts;
        this.sharedBoards = accounts == null ? null : new model.SharedBoards(accounts.folder());
        this.moderation = accounts == null ? null : new model.Moderation(accounts.folder());
        this.chats = accounts == null ? null : new model.FriendChats(accounts.folder());
        this.replays = accounts == null ? null : new model.ReplayShelf(accounts.folder());
        this.admin = accounts == null ? null : new model.Admin(accounts.folder());
        if (admin != null) {
            admin.ensureDefaultAccount();
        }
        InetSocketAddress where = address == null || address.isBlank() ? new InetSocketAddress(port)
                : new InetSocketAddress(address, port);
        http = HttpServer.create(where, 0);
        http.createContext("/", this::handle);
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.start();
        janitor.scheduleWithFixedDelay(this::tidy, 2, 2, TimeUnit.SECONDS);
        if (moderation != null) {
            janitor.scheduleWithFixedDelay(this::checkCoins, COIN_CHECK_SECONDS, COIN_CHECK_SECONDS,
                    TimeUnit.SECONDS);
        }
    }

    /**
     * Starts the room server and keeps it running.
     *
     * @param args the port (default {@value #DEFAULT_PORT}) and the address to listen on (default: every address)
     * @throws IOException if the port cannot be opened
     */
    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        String address = args.length > 1 && !args[1].equals("-") ? args[1] : null;
        // The accounts are kept in the data folder; without one the server runs as before, without accounts.
        PlayerAccounts accounts = args.length > 2 ? new PlayerAccounts(java.nio.file.Path.of(args[2])) : null;
        RoomServerController server = new RoomServerController(address, port, accounts);
        System.out.println("Panther Ludo room server, version " + RoomMessages.VERSION + ", listening on "
                + (address == null ? "every address" : address) + ", port " + server.port()
                + (accounts == null ? ", without accounts" : ", accounts: " + accounts.count()));
    }

    /**
     * @return the port the server listens on
     */
    public int port() {
        return http.getAddress().getPort();
    }

    /**
     * Stops the server.
     */
    public void stop() {
        janitor.shutdownNow();
        http.stop(0);
    }

    /**
     * @return how many rooms exist now
     */
    public int roomCount() {
        synchronized (rooms) {
            return rooms.size();
        }
    }

    // ------------------------------------------------------------------ requests

    /**
     * Answers one request. Nothing a request contains can stop the server: a request it does not understand gets an
     * error answer.
     */
    private void handle(HttpExchange exchange) throws IOException {
        Reply reply;
        try {
            String path = exchange.getRequestURI().getPath();
            if (!"POST".equals(exchange.getRequestMethod()) && path.startsWith("/phone")) {
                // The page a phone opens to become the controller of a player, with its font and its pictures.
                servePhonePage(exchange, path);
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                reply = new Reply(OK, "Panther Ludo room server, version " + RoomMessages.VERSION + ". Rooms now: "
                        + roomCount() + "\n");
            } else {
                Map<String, String> request = RoomMessages.decode(readBody(exchange));
                reply = switch (path) {
                    case "/create" -> entered(request, create(request));
                    case "/join" -> entered(request, join(request));
                    case "/match" -> entered(request, match(request));
                    case "/poll" -> poll(request);
                    case "/send" -> send(request);
                    case "/pad/open", "/pad/join", "/pad/state", "/pad/presses", "/pad/poll", "/pad/press",
                         "/pad/close", "/pad/picture" -> pad(path.substring("/pad/".length()), request);
                    case "/tournament/create", "/tournament/join", "/tournament/state", "/tournament/start",
                         "/tournament/play", "/tournament/leave" ->
                            tournament(path.substring("/tournament/".length()), request);
                    case "/account/register", "/account/login", "/account/logout", "/account/profile",
                         "/account/reward", "/account/games", "/account/ping", "/account/friends", "/account/ask",
                         "/account/answer", "/account/invite", "/account/uninvite", "/account/color",
                         "/account/password", "/account/picture", "/account/leaderboard", "/account/buy", "/account/use",
                         "/account/challenge", "/account/challenges", "/account/stats", "/account/board-put",
                         "/account/board-get", "/account/report", "/account/bug", "/account/admin-login",
                         "/account/admin-inbox", "/account/admin-act", "/account/admin-log",
                         "/account/admin-picture", "/account/admin-players", "/account/admin-player",
                         "/account/admin-ban", "/account/admin-lift", "/account/admin-coins",
                         "/account/replay-put", "/account/replay-list",
                         "/account/replay-get", "/account/replay-drop", "/account/chat-send",
                         "/account/chat-read", "/account/chat-mute", "/account/chat-state" ->
                            account(path.substring("/account/".length()), request);
                    default -> Reply.error(BAD_REQUEST, "unknown");
                };
            }
        } catch (RuntimeException ex) {
            problems.incrementAndGet();
            reply = Reply.error(BAD_REQUEST, "bad");
        }
        byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    // ------------------------------------------------------------------ reports, the checker and the admin

    /**
     * Gives a new room its checker, on a server that keeps accounts.
     */
    private void watch(Room room) {
        if (moderation != null) {
            room.referee = new MatchReferee(moderation, room.code, room::accountOf, room::nameOf,
                    java.time.Clock.systemUTC());
        }
    }

    /**
     * A player took a seat. If the request carries the key of a visit, the seat belongs to that profile, so what
     * the checker sees there counts for the profile; a banned profile gets no seat.
     *
     * @param request the request that asked for the seat
     * @param reply   the answer to it
     * @return the answer, or a refusal for a banned profile
     */
    private Reply entered(Map<String, String> request, Reply reply) {
        if (accounts == null || reply.status() != OK) {
            return reply;
        }
        Optional<String> name = accounts.nameOf(request.get("account"));
        if (name.isEmpty()) {
            return reply;
        }
        Map<String, String> made = RoomMessages.decode(reply.body());
        Room room = room(made.get("code"));
        if (room == null) {
            return reply;
        }
        Optional<model.Moderation.Ban> ban = moderation.banOf(name.get());
        room.lock.lock();
        try {
            int seat = Integer.parseInt(made.getOrDefault("seat", "-1"));
            if (seat < 0 || seat >= room.seats.size()) {
                return reply;
            }
            if (ban.isPresent()) {
                leave(room, seat);
                return banned(ban.get());
            }
            room.seats.get(seat).account = name.get();
        } catch (NumberFormatException ex) {
            return reply;
        } finally {
            room.lock.unlock();
        }
        return reply;
    }

    /** @return the refusal of a banned player, with the moment the ban ends (0 for a ban without an end). */
    private static Reply banned(model.Moderation.Ban ban) {
        return new Reply(REFUSED, RoomMessages.encode(RoomMessages.values("error", "banned",
                "until", ban.isPermanent() ? "0" : String.valueOf(ban.until()), "by", ban.by())));
    }

    /**
     * Every {@value #COIN_CHECK_SECONDS} seconds: an account whose coins are not the coins the server itself gave
     * and took is a case of the checker, sure at 100%. The coins go back to what the server gave.
     */
    private void checkCoins() {
        try {
            for (PlayerAccounts.CoinGap gap : accounts.settleCoins()) {
                moderation.finding(gap.name(), model.Moderation.Reason.COINS, gap.has() + "|" + gap.given(), 1, "",
                        null);
            }
        } catch (RuntimeException ex) {
            problems.incrementAndGet();
        }
    }

    /**
     * Answers a report of a player or of a bug, and the requests of the admin inbox.
     *
     * @param what    which request
     * @param token   the key of the visit of the sender: a player for a report, the admin for the inbox
     * @param request the values of the request
     */
    /**
     * Answers what the page My recordings asks: keep a recording for the logged-in player, list the ones that are
     * kept, hand one out, or drop one. A player reaches only their own recordings.
     */
    private Reply replayRequest(String what, String token, Map<String, String> request) {
        Optional<String> player = accounts.nameOf(token);
        if (player.isEmpty()) {
            return Reply.error(REFUSED, "not_logged_in");
        }
        String name = request.getOrDefault("name", "");
        switch (what) {
            case "replay-put" -> {
                if (replays.list(player.get()).size() >= model.ReplayShelf.MOST) {
                    return Reply.error(REFUSED, "replays_full");
                }
                return replays.put(player.get(), request.getOrDefault("facts", ""), request.getOrDefault("replay", ""),
                                System.currentTimeMillis())
                        .map(made -> Reply.ok("name", made)).orElse(Reply.error(BAD_REQUEST, "replay"));
            }
            case "replay-list" -> {
                StringBuilder lines = new StringBuilder();
                for (model.ReplayShelf.Kept each : replays.list(player.get())) {
                    lines.append(each.name()).append('\t').append(each.facts()).append('\n');
                }
                return Reply.ok("replays", lines.toString(), "most", String.valueOf(model.ReplayShelf.MOST));
            }
            case "replay-get" -> {
                return replays.get(player.get(), name).map(packed -> Reply.ok("replay", packed))
                        .orElse(Reply.error(REFUSED, "unknown_replay"));
            }
            default -> {
                replays.drop(player.get(), name);
                return Reply.ok("ok", "1");
            }
        }
    }

    // ------------------------------------------------------------------ the chats

    /**
     * The chat between friends. Only two players who are friends can write to each other, and the server judges
     * every message before it keeps it: a message with a bad word is not delivered, and who writes such messages
     * again and again may not write for a while and is shown to the admin.
     *
     * @param what    {@code chat-send}, {@code chat-read}, {@code chat-mute} or {@code chat-state}
     * @param token   the key of the visit
     * @param request the values of the request
     * @return the answer
     */
    private Reply chatRequest(String what, String token, Map<String, String> request) {
        Optional<String> me = accounts.nameOf(token);
        if (me.isEmpty()) {
            return Reply.error(REFUSED, "not_logged_in");
        }
        if ("chat-state".equals(what)) {
            // For every friend: how many lines are new and whether the player muted the friend; and until when the
            // player may not write.
            List<String> rows = new ArrayList<>();
            for (String friend : accounts.friendNames(token)) {
                rows.add(friend + ":" + chats.unread(me.get(), friend) + ":" + (chats.isMuted(me.get(), friend)
                        ? "1" : "0"));
            }
            return Reply.ok("friends", String.join(",", rows), "until",
                    Long.toString(chatGuard.mutedUntil(me.get())));
        }
        Optional<String[]> pair = accounts.friendPair(token, request.getOrDefault("name", ""));
        if (pair.isEmpty()) {
            return Reply.error(REFUSED, "not_friends");
        }
        String friend = pair.get()[1];
        switch (what) {
            case "chat-send" -> {
                model.ChatGuard.Verdict verdict = chatGuard.judge(me.get(), request.getOrDefault("text", ""));
                if (!verdict.passed()) {
                    return refusedChat(verdict, me.get(), "", null);
                }
                model.FriendChats.Line line = chats.add(me.get(), friend, verdict.text());
                return Reply.ok("number", Long.toString(line.number()), "time", Long.toString(line.time()));
            }
            case "chat-read" -> {
                long after;
                try {
                    after = Long.parseLong(request.getOrDefault("after", "0"));
                } catch (NumberFormatException e) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
                List<String> rows = new ArrayList<>();
                for (model.FriendChats.Line line : chats.read(me.get(), friend, after)) {
                    rows.add(line.number() + ":" + (line.from().equalsIgnoreCase(me.get()) ? "1" : "0") + ":"
                            + line.time() + ":" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                            line.text().getBytes(StandardCharsets.UTF_8)));
                }
                return Reply.ok("lines", String.join(",", rows));
            }
            case "chat-mute" -> {
                chats.mute(me.get(), friend, "1".equals(request.get("on")));
                return Reply.ok("ok", "1");
            }
            default -> {
                return Reply.error(BAD_REQUEST, "unknown");
            }
        }
    }

    /**
     * Answers the writer of a message that was not delivered, and tells the admin when the writer was muted.
     *
     * @param verdict what the guard decided
     * @param writer  the name of the writer: a profile, or the name a guest plays with
     * @param room    the room the message was written in, or an empty text for the chat between friends
     * @param profile the profile of the writer, or {@code null} for a guest
     * @return the refusal, with the time the writer may write again when the writer is muted
     */
    private Reply refusedChat(model.ChatGuard.Verdict verdict, String writer, String room, String profile) {
        if (verdict.nowMuted() && moderation != null) {
            String proof = model.ChatGuard.STRIKES + "|" + model.ChatGuard.WINDOW.toMinutes() + "|"
                    + model.ChatGuard.MUTE.toMinutes();
            // Below 100%: the case waits for the admin, who decides; the writer is not banned by it.
            if (room.isEmpty() || profile != null) {
                moderation.finding(room.isEmpty() ? writer : profile, model.Moderation.Reason.BAD_WORDS, proof, 0.9,
                        room, null);
            } else {
                moderation.findingAboutGuest(writer, model.Moderation.Reason.BAD_WORDS, proof, room, null);
            }
        }
        String reason = switch (verdict.outcome()) {
            case EMPTY -> "chat_empty";
            case TOO_FAST -> "chat_too_fast";
            case MUTED -> "chat_muted";
            default -> "chat_bad_words";
        };
        return new Reply(REFUSED, RoomMessages.encode(RoomMessages.values("error", reason, "until",
                Long.toString(verdict.until()))));
    }

    private Reply moderationRequest(String what, String token, Map<String, String> request) {
        switch (what) {
            case "report" -> {
                Optional<String> from = accounts.nameOf(token);
                String about = request.getOrDefault("about", "").strip();
                model.Moderation.Reason reason;
                try {
                    reason = model.Moderation.Reason.valueOf(request.getOrDefault("reason", ""));
                } catch (IllegalArgumentException ex) {
                    return Reply.error(BAD_REQUEST, "reason");
                }
                if (about.isEmpty() || !reason.isReported()) {
                    return Reply.error(BAD_REQUEST, "report");
                }
                // The moves of the game come from the server's own copy of it, not from the sender.
                String log = null;
                Room room = room(request.get("code"));
                if (room != null) {
                    room.lock.lock();
                    try {
                        log = room.referee == null ? null : room.referee.log().orElse(null);
                        for (Seat seat : room.seats) {
                            if (seat.account != null && seat.name.equalsIgnoreCase(about)) {
                                about = seat.account;
                            }
                        }
                    } finally {
                        room.lock.unlock();
                    }
                }
                moderation.report(from.orElse(request.getOrDefault("name", "")), about, reason,
                        request.getOrDefault("words", ""), request.getOrDefault("code", ""), log);
                return Reply.ok("ok", "1");
            }
            case "bug" -> {
                byte[] picture = null;
                String sent = request.getOrDefault("picture", "");
                if (!sent.isEmpty()) {
                    try {
                        picture = java.util.Base64.getDecoder().decode(sent);
                    } catch (IllegalArgumentException ex) {
                        picture = null;
                    }
                }
                String words = request.getOrDefault("words", "").strip();
                if (words.isEmpty()) {
                    return Reply.error(BAD_REQUEST, "words");
                }
                String info = request.getOrDefault("info", "").strip();
                moderation.bug(accounts.nameOf(token).orElse(""), info.isEmpty() ? words : words + " [" + info + "]",
                        picture);
                return Reply.ok("ok", "1");
            }
            case "admin-login" -> {
                char[] password = request.getOrDefault("password", "").toCharArray();
                try {
                    model.Admin.LoginResult result;
                    synchronized (admin) {
                        result = admin.login(request.getOrDefault("name", ""), password);
                    }
                    if (!result.isSuccess()) {
                        return Reply.error(REFUSED, "wrong_login");
                    }
                    String visit = newToken();
                    adminVisits.add(visit);
                    return Reply.ok("token", visit);
                } finally {
                    java.util.Arrays.fill(password, '\0');
                }
            }
            default -> {
                if (!adminVisits.contains(token)) {
                    return Reply.error(REFUSED, "not_logged_in");
                }
            }
        }
        switch (what) {
            case "admin-inbox" -> {
                List<String> lines = new ArrayList<>();
                for (model.Moderation.Case each : moderation.cases()) {
                    Optional<model.Moderation.Ban> ban = each.about().isEmpty() ? Optional.empty()
                            : moderation.banOf(each.about());
                    lines.add(RoomMessages.encode(RoomMessages.values("id", String.valueOf(each.id()),
                            "kind", each.kind().name(), "time", String.valueOf(each.time()), "from", each.from(),
                            "about", each.about(), "reason", each.reason().name(), "words", each.words(),
                            "sure", String.valueOf(each.sure()), "room", each.room(),
                            "log", each.hasLog() ? "1" : "0", "pic", each.picture() ? "1" : "0",
                            "state", each.state().name(),
                            "until", ban.map(b -> b.isPermanent() ? "0" : String.valueOf(b.until())).orElse(""),
                            "by", ban.map(model.Moderation.Ban::by).orElse(""),
                            "color", accounts.colorOf(each.about()).map(c -> String.format("%06X", c)).orElse(""))));
                }
                return Reply.ok("cases", String.join("\n", lines));
            }
            case "admin-act" -> {
                int id;
                int days;
                try {
                    id = Integer.parseInt(request.getOrDefault("id", ""));
                    days = Integer.parseInt(request.getOrDefault("days", "0"));
                } catch (NumberFormatException ex) {
                    return Reply.error(BAD_REQUEST, "number");
                }
                Optional<model.Moderation.Case> found = moderation.cases().stream().filter(c -> c.id() == id)
                        .findFirst();
                if (found.isEmpty()) {
                    return Reply.error(REFUSED, "unknown");
                }
                String about = found.get().about();
                switch (request.getOrDefault("do", "")) {
                    case "ban" -> {
                        if (about.isEmpty() || !model.Moderation.BAN_DAYS.contains(days)) {
                            return Reply.error(BAD_REQUEST, "ban");
                        }
                        moderation.ban(about, days);
                        moderation.decide(id, model.Moderation.State.BANNED);
                    }
                    case "lift" -> {
                        moderation.lift(about);
                        moderation.decide(id, model.Moderation.State.LIFTED);
                    }
                    case "dismiss" -> moderation.decide(id, model.Moderation.State.DISMISSED);
                    default -> {
                        return Reply.error(BAD_REQUEST, "do");
                    }
                }
                return Reply.ok("ok", "1");
            }
            case "admin-players" -> {
                // Every profile for the Players page: where the player is, how often reported, and the ban.
                StringBuilder lines = new StringBuilder();
                for (PlayerAccounts.Managed each : accounts.everyone()) {
                    Optional<model.Moderation.Ban> ban = moderation.banOf(each.name());
                    long reports = moderation.casesAbout(each.name()).stream()
                            .filter(c -> c.kind() == model.Moderation.Kind.PLAYER).count();
                    lines.append(RoomMessages.encode(RoomMessages.values("name", each.name(),
                            "color", String.valueOf(each.color()), "level", String.valueOf(each.level()),
                            "games", String.valueOf(each.games()), "wins", String.valueOf(each.wins()),
                            "coins", String.valueOf(each.coins()), "joined", each.joined().toString(),
                            "presence", each.presence().name(), "reports", String.valueOf(reports),
                            "left", String.valueOf(moderation.leftInAll(each.name())),
                            "until", ban.map(b -> b.isPermanent() ? "0" : String.valueOf(b.until())).orElse(""),
                            "by", ban.map(model.Moderation.Ban::by).orElse(""),
                            "since", ban.map(b -> String.valueOf(b.since())).orElse("")))).append('\n');
                }
                return Reply.ok("players", lines.toString());
            }
            case "admin-player" -> {
                // One player: the reports and cases about them, and the games they played, the newest first.
                String name = request.getOrDefault("name", "");
                Optional<List<model.PlayedGame>> games = accounts.gamesOf(name);
                if (games.isEmpty()) {
                    return Reply.error(REFUSED, "unknown");
                }
                StringBuilder history = new StringBuilder();
                for (model.Moderation.Case each : moderation.casesAbout(name)) {
                    history.append(RoomMessages.encode(RoomMessages.values("time", String.valueOf(each.time()),
                            "kind", each.kind().name(), "reason", each.reason().name(), "from", each.from(),
                            "words", each.words(), "state", each.state().name()))).append('\n');
                }
                StringBuilder played = new StringBuilder();
                List<model.PlayedGame> all = games.get();
                for (int i = all.size() - 1; i >= Math.max(0, all.size() - PLAYER_GAMES_SHOWN); i--) {
                    model.PlayedGame game = all.get(i);
                    played.append(RoomMessages.encode(RoomMessages.values("day", game.day().toString(),
                            "level", game.level().name(), "place", String.valueOf(game.place()),
                            "players", String.valueOf(game.players()), "seconds", String.valueOf(game.seconds()),
                            "computer", game.withComputer() ? "1" : "0"))).append('\n');
                }
                return Reply.ok("history", history.toString(), "games", played.toString(),
                        "count", String.valueOf(all.size()));
            }
            case "admin-ban" -> {
                String name = request.getOrDefault("name", "");
                int days;
                try {
                    days = Integer.parseInt(request.getOrDefault("days", ""));
                } catch (NumberFormatException ex) {
                    return Reply.error(BAD_REQUEST, "number");
                }
                if (accounts.colorOf(name).isEmpty() || !model.Moderation.BAN_DAYS.contains(days)) {
                    return Reply.error(BAD_REQUEST, "ban");
                }
                moderation.ban(name, days);
                return Reply.ok("ok", "1");
            }
            case "admin-lift" -> {
                moderation.lift(request.getOrDefault("name", ""));
                return Reply.ok("ok", "1");
            }
            case "admin-coins" -> {
                // The admin sets the coins of a profile, to try out the shop.
                int coins;
                try {
                    coins = Integer.parseInt(request.getOrDefault("coins", ""));
                } catch (NumberFormatException ex) {
                    return Reply.error(BAD_REQUEST, "number");
                }
                if (!accounts.setCoins(request.getOrDefault("name", ""), coins)) {
                    return Reply.error(BAD_REQUEST, "coins");
                }
                return Reply.ok("ok", "1");
            }
            case "admin-log" -> {
                try {
                    return moderation.logOf(Integer.parseInt(request.getOrDefault("id", "")))
                            .map(log -> Reply.ok("log", log)).orElse(Reply.error(REFUSED, "unknown"));
                } catch (NumberFormatException ex) {
                    return Reply.error(BAD_REQUEST, "number");
                }
            }
            case "admin-picture" -> {
                try {
                    return moderation.pictureOf(Integer.parseInt(request.getOrDefault("id", "")))
                            .map(bytes -> Reply.ok("picture", java.util.Base64.getEncoder().encodeToString(bytes)))
                            .orElse(Reply.error(REFUSED, "unknown"));
                } catch (NumberFormatException ex) {
                    return Reply.error(BAD_REQUEST, "number");
                }
            }
            default -> {
                return Reply.error(BAD_REQUEST, "unknown");
            }
        }
    }

    // ------------------------------------------------------------------ accounts

    /**
     * Answers a request about a player account: register, log in, log out, the profile of a visit, the reward of a
     * finished game, or the games the player played. The password of a request is used once and wiped; an answer never holds it.
     *
     * @param what    which of them
     * @param request the values of the request
     */
    private Reply account(String what, Map<String, String> request) {
        if (accounts == null) {
            return Reply.error(REFUSED, "no_accounts");
        }
        String token = request.getOrDefault("token", "");
        if ("board-put".equals(what)) {
            // A board for a short share code: the server keeps the long code and gives six signs in its place.
            return sharedBoards.put(request.getOrDefault("code", ""))
                    .map(made -> Reply.ok("short", made)).orElse(Reply.error(REFUSED, "not_a_board"));
        }
        if ("board-get".equals(what)) {
            return sharedBoards.get(request.getOrDefault("short", ""))
                    .map(code -> Reply.ok("code", code)).orElse(Reply.error(REFUSED, "unknown_board"));
        }
        if ("stats".equals(what)) {
            // Two numbers for the system report of the admin; they tell nothing about any player.
            return Reply.ok("profiles", String.valueOf(accounts.count()), "problems", String.valueOf(problems.get()));
        }
        if (what.equals("report") || what.equals("bug") || what.startsWith("admin-")) {
            return moderationRequest(what, token, request);
        }
        if (what.startsWith("replay-")) {
            return replayRequest(what, token, request);
        }
        if (what.startsWith("chat-")) {
            return chatRequest(what, token, request);
        }
        switch (what) {
            case "register", "login" -> {
                char[] password = request.getOrDefault("password", "").toCharArray();
                try {
                    PlayerAccounts.Entry entry = what.equals("register")
                            ? accounts.register(request.getOrDefault("name", ""), password)
                            : accounts.login(request.getOrDefault("name", ""), password);
                    if (entry.isIn()) {
                        // A banned player gets no visit: the answer says until when the ban runs.
                        Optional<model.Moderation.Ban> ban = accounts.nameOf(entry.token()).flatMap(moderation::banOf);
                        if (ban.isPresent()) {
                            accounts.logout(entry.token());
                            return banned(ban.get());
                        }
                    }
                    return entry.isIn() ? profileReply(entry.token())
                            : Reply.error(REFUSED, entry.refusal().name().toLowerCase(java.util.Locale.ROOT));
                } finally {
                    java.util.Arrays.fill(password, '\0');
                }
            }
            case "logout" -> {
                accounts.logout(token);
                return Reply.ok("out", "1");
            }
            case "profile" -> {
                // A ban that began during a visit ends the visit the next time the profile is asked for.
                Optional<model.Moderation.Ban> ban = accounts.nameOf(token).flatMap(moderation::banOf);
                if (ban.isPresent()) {
                    accounts.logout(token);
                    return banned(ban.get());
                }
                return profileReply(token);
            }
            case "ping" -> {
                Optional<int[]> waiting = accounts.touch(token, presence(request.get("where")),
                        level(request.get("level")));
                // With the requests and the invitations: how many lines of the chats with friends are new.
                return waiting.isEmpty() ? Reply.error(REFUSED, "not_logged_in")
                        : Reply.ok("requests", Integer.toString(waiting.get()[0]), "invites",
                        Integer.toString(waiting.get()[1]), "chats", Integer.toString(accounts.nameOf(token)
                                .map(name -> chats.unread(name, accounts.friendNames(token))).orElse(0)));
            }
            case "friends" -> {
                Optional<PlayerAccounts.Friends> found = accounts.friends(token);
                if (found.isEmpty()) {
                    return Reply.error(REFUSED, "not_logged_in");
                }
                List<String> friends = new ArrayList<>();
                for (PlayerAccounts.Friend friend : found.get().friends()) {
                    friends.add(String.join(":", friend.name(), hex(friend.color()), friend.presence().name(),
                            friend.level() == null ? "" : friend.level().name()));
                }
                List<String> invites = new ArrayList<>();
                for (PlayerAccounts.Invite invite : found.get().invites()) {
                    invites.add(String.join(":", invite.from(), hex(invite.color()), invite.code(),
                            invite.level() == null ? "" : invite.level().name(), Integer.toString(invite.players()),
                            Integer.toString(invite.size())));
                }
                return Reply.ok("friends", String.join(",", friends), "requests",
                        String.join(",", found.get().requests()), "invites", String.join(",", invites));
            }
            case "ask" -> {
                return done(accounts.askFriend(token, request.getOrDefault("name", "")));
            }
            case "answer" -> {
                return done(accounts.answerFriend(token, request.getOrDefault("name", ""),
                        "1".equals(request.get("accept"))));
            }
            case "invite" -> {
                String code = request.getOrDefault("code", "").strip();
                if (code.isEmpty() || code.length() > 12 || !code.chars().allMatch(Character::isLetterOrDigit)) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
                return done(accounts.invite(token, request.getOrDefault("name", ""), code,
                        level(request.get("level")), number(request.get("players"), 1),
                        number(request.get("size"), 4)));
            }
            case "uninvite" -> {
                accounts.dropInvite(token, request.getOrDefault("from", ""));
                return Reply.ok("ok", "1");
            }
            case "color" -> {
                try {
                    return done(accounts.recolor(token, Integer.parseInt(request.getOrDefault("color", ""), 16)));
                } catch (NumberFormatException e) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
            }
            case "picture" -> {
                try {
                    PlayerAccounts.Picture picture = PlayerAccounts.Picture.valueOf(
                            request.getOrDefault("picture", ""));
                    // The picture of the admin is given only to a visit that also holds the admin's key.
                    if (picture.adminOnly() && !adminVisits.contains(request.getOrDefault("admin", ""))) {
                        return Reply.error(REFUSED, "admin_only");
                    }
                    return done(accounts.repicture(token, picture));
                } catch (IllegalArgumentException e) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
            }
            case "password" -> {
                char[] current = request.getOrDefault("password", "").toCharArray();
                char[] next = request.getOrDefault("next", "").toCharArray();
                try {
                    return done(accounts.changePassword(token, current, next));
                } finally {
                    java.util.Arrays.fill(current, '\0');
                    java.util.Arrays.fill(next, '\0');
                }
            }
            case "challenge" -> {
                Optional<Integer> coins = accounts.challengeDone(token, number(request.get("rolls"), -1));
                return coins.isEmpty() ? Reply.error(REFUSED, "not_logged_in")
                        : Reply.ok("coins", Integer.toString(coins.get()));
            }
            case "challenges" -> {
                PlayerAccounts.ChallengeDay day = accounts.challengeDay(token.isEmpty() ? null : token,
                        number(request.get("back"), 0), 5);
                List<String> rows = new ArrayList<>();
                for (PlayerAccounts.ChallengeRow row : day.best()) {
                    rows.add(String.join(":", row.name(), hex(row.color()), Integer.toString(row.rolls())));
                }
                StringBuilder week = new StringBuilder();
                day.week().forEach(done -> week.append(done ? '1' : '0'));
                return Reply.ok("best", String.join(",", rows), "mine", Integer.toString(day.mine()), "streak",
                        Integer.toString(day.streak()), "week", week.toString());
            }
            case "buy" -> {
                PlayerAccounts.Refusal refusal = accounts.buy(token, request.getOrDefault("item", ""));
                return refusal == null ? profileReply(token) : done(refusal);
            }
            case "use" -> {
                PlayerAccounts.Refusal refusal = accounts.use(token, request.getOrDefault("item", ""),
                        "1".equals(request.get("on")));
                return refusal == null ? profileReply(token) : done(refusal);
            }
            case "leaderboard" -> {
                List<String> rows = new ArrayList<>();
                PlayerAccounts.Board board;
                try {
                    board = PlayerAccounts.Board.valueOf(request.getOrDefault("board", "EVERYBODY"));
                } catch (IllegalArgumentException e) {
                    board = PlayerAccounts.Board.EVERYBODY;
                }
                PlayerAccounts.Period period;
                try {
                    period = PlayerAccounts.Period.valueOf(request.getOrDefault("period", "ALL"));
                } catch (IllegalArgumentException e) {
                    period = PlayerAccounts.Period.ALL;
                }
                // An older game does not say which games count: then every game counts, as before.
                boolean additional = !"classic".equals(request.getOrDefault("modes", "all"));
                for (PlayerAccounts.Standing row : accounts.leaderboard(token.isEmpty() ? null : token, board,
                        period, Math.min(100, number(request.get("most"), 20)), additional)) {
                    rows.add(String.join(":", row.name(), hex(row.color()), Integer.toString(row.xp()),
                            Integer.toString(row.wins()), Integer.toString(row.games())));
                }
                return Reply.ok("rows", String.join(",", rows));
            }
            case "games" -> {
                Optional<List<PlayedGame>> games = accounts.games(token);
                if (games.isEmpty()) {
                    return Reply.error(REFUSED, "not_logged_in");
                }
                return Reply.ok("games", String.join("~", games.get().stream().map(PlayedGame::encode).toList()),
                        "achievements", String.join(",", accounts.achievements(token).orElseThrow().stream()
                                .map(Enum::name).toList()));
            }
            default -> {
                // The game tells how it ended; the server brings every number into its range, uses its own day and
                // decides the reward by its own table.
                Optional<PlayedGame> played = PlayedGame.decode(request.get("game"));
                if (played.isEmpty()) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
                Optional<PlayerAccounts.Reward> reward = accounts.reward(token, played.get());
                if (reward.isEmpty()) {
                    return Reply.error(REFUSED, "not_logged_in");
                }
                return Reply.ok("xp", Integer.toString(reward.get().xp()), "coins",
                        Integer.toString(reward.get().coins()), "unlocked",
                        String.join(",", reward.get().unlocked().stream().map(Enum::name).toList()));
            }
        }
    }

    /**
     * @param refusal why the accounts refused, or {@code null}
     * @return the answer: done, or the reason in small letters
     */
    private static Reply done(PlayerAccounts.Refusal refusal) {
        return refusal == null ? Reply.ok("ok", "1")
                : Reply.error(REFUSED, refusal.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static String hex(int rgb) {
        return String.format("%06X", rgb & 0xFFFFFF);
    }

    private static int number(String text, int otherwise) {
        try {
            return Integer.parseInt(text == null ? "" : text.strip());
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    private static model.Game.Level level(String name) {
        try {
            return name == null || name.isBlank() ? null : model.Game.Level.valueOf(name.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static PlayerAccounts.Presence presence(String name) {
        try {
            return name == null || name.isBlank() ? PlayerAccounts.Presence.MENU
                    : PlayerAccounts.Presence.valueOf(name.strip());
        } catch (IllegalArgumentException e) {
            return PlayerAccounts.Presence.MENU;
        }
    }

    /**
     * @param token the key of a visit
     * @return the profile of its player with the key, or that the key is unknown
     */
    private Reply profileReply(String token) {
        Optional<PlayerAccounts.Profile> found = accounts.profile(token);
        if (found.isEmpty()) {
            return Reply.error(REFUSED, "not_logged_in");
        }
        PlayerAccounts.Profile profile = found.get();
        return Reply.ok("token", token, "name", profile.name(), "xp", Integer.toString(profile.xp()), "coins",
                Integer.toString(profile.coins()), "games", Integer.toString(profile.games()), "wins",
                Integer.toString(profile.wins()), "joined", profile.joined().toString(), "friends",
                String.join(",", profile.friends()), "color", hex(profile.color()), "owned",
                String.join(",", profile.owned()), "using", String.join(",", profile.using()), "picture",
                profile.picture().name());
    }

    /**
     * @return the text of a request; a request that is too long is cut off (and then not understood)
     */
    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            return new String(in.readNBytes(MAX_REQUEST_BYTES), StandardCharsets.UTF_8);
        }
    }

    /**
     * A player creates a room and takes its first seat, as the host.
     */
    private Reply create(Map<String, String> request) {
        if (!String.valueOf(RoomMessages.VERSION).equals(request.get("v"))) {
            return Reply.error(REFUSED, "version");
        }
        String name = tidyName(request.get("name"));
        if (name.isEmpty()) {
            return Reply.error(REFUSED, "name");
        }
        return open(name, tidyColor(request.get("color")), 0, "EASY");
    }

    /**
     * Opens a new room with its first player in seat 0.
     *
     * @param name      the name of that player
     * @param color     the color that player wishes for, or an empty text
     * @param matchSize for a room of matched players: how many players it waits for; 0 for a room with a code
     * @param level     the level the room starts with
     */
    private Reply open(String name, String color, int matchSize, String level) {
        long now = System.currentTimeMillis();
        Room room;
        synchronized (rooms) {
            if (rooms.size() >= MAX_ROOMS) {
                return Reply.error(REFUSED, "busy");
            }
            String code;
            do {
                code = newCode();
            } while (rooms.containsKey(code));
            room = new Room(code, now, matchSize, level);
            watch(room);
            rooms.put(code, room);
        }
        Seat seat = new Seat(name, newToken(), color, now);
        room.lock.lock();
        try {
            room.seats.add(seat);
            room.add(RoomMessages.Type.JOINED, 0, RoomMessages.values("name", name, "color", color));
        } finally {
            room.lock.unlock();
        }
        return Reply.ok("code", room.code, "seat", "0", "token", seat.token);
    }

    /**
     * A player wants to play with anyone: the server puts them into a waiting room of players who chose the same
     * number of players and the same level, or opens a new one. The room that waited longest is filled first. A room
     * in which a player already has this name is skipped, because names in one match must differ (FR-10).
     */
    private Reply match(Map<String, String> request) {
        if (!String.valueOf(RoomMessages.VERSION).equals(request.get("v"))) {
            return Reply.error(REFUSED, "version");
        }
        String name = tidyName(request.get("name"));
        if (name.isEmpty()) {
            return Reply.error(REFUSED, "name");
        }
        String level = request.getOrDefault("level", "");
        int size = Integer.parseInt(request.getOrDefault("size", "0"));
        if (size < RoomMessages.MIN_PLAYERS || size > RoomMessages.MAX_PLAYERS || !LEVELS.contains(level)) {
            return Reply.error(BAD_REQUEST, "bad");
        }
        String color = tidyColor(request.get("color"));
        List<Room> waiting = new ArrayList<>();
        synchronized (rooms) {
            for (Room room : rooms.values()) {
                if (room.matchSize == size && room.cup == null) {
                    waiting.add(room);
                }
            }
        }
        for (Room room : waiting) {
            room.lock.lock();
            try {
                if (!room.started && !room.closed && room.level.equals(level) && room.players() < size
                        && room.seats.size() < MAX_SEATS_EVER && !hasName(room, name)) {
                    return sit(room, name, color);
                }
            } finally {
                room.lock.unlock();
            }
        }
        return open(name, color, size, level);
    }

    /**
     * Gives a player the next seat of a room. Call with the lock held.
     */
    private Reply sit(Room room, String name, String color) {
        long now = System.currentTimeMillis();
        Seat seat = new Seat(name, newToken(), color, now);
        room.seats.add(seat);
        room.lastActivity = now;
        int number = room.seats.size() - 1;
        room.add(RoomMessages.Type.JOINED, number, RoomMessages.values("name", name, "color", color));
        return Reply.ok("code", room.code, "seat", String.valueOf(number), "token", seat.token);
    }

    /**
     * @return {@code true} if a player who has not left the room has this name (upper/lower case does not count).
     *         Call with the lock held.
     */
    private static boolean hasName(Room room, String name) {
        for (Seat taken : room.seats) {
            if (!taken.left && taken.name.toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A player joins a room that has not started yet.
     */
    private Reply join(Map<String, String> request) {
        if (!String.valueOf(RoomMessages.VERSION).equals(request.get("v"))) {
            return Reply.error(REFUSED, "version");
        }
        String name = tidyName(request.get("name"));
        if (name.isEmpty()) {
            return Reply.error(REFUSED, "name");
        }
        Room room = room(request.get("code"));
        if (room == null) {
            return Reply.error(GONE, "unknown");
        }
        room.lock.lock();
        try {
            // A room of matched players has no code to tell: it is filled by the server only.
            if (room.closed || room.matchSize > 0) {
                return Reply.error(GONE, "unknown");
            }
            if (room.started) {
                return Reply.error(REFUSED, "started");
            }
            if (room.players() >= RoomMessages.MAX_PLAYERS || room.seats.size() >= MAX_SEATS_EVER) {
                return Reply.error(REFUSED, "full");
            }
            if (hasName(room, name)) {
                return Reply.error(REFUSED, "sameName");
            }
            return sit(room, name, tidyColor(request.get("color")));
        } finally {
            room.lock.unlock();
        }
    }

    /**
     * "What is new in my room?": answers with the events from the given number on, as soon as there is at least one,
     * or with nothing after {@value #POLL_WAIT_MILLIS} ms.
     */
    private Reply poll(Map<String, String> request) {
        Room room = room(request.get("code"));
        if (room == null) {
            return Reply.error(GONE, "unknown");
        }
        int from = Integer.parseInt(request.getOrDefault("from", "0"));
        // A game that knows emotes says the number of the last one it saw. The first time it says "new": it is told
        // the number of the newest emote and none of the older ones.
        String emoteMark = request.get("es");
        boolean wantsEmotes = emoteMark != null;
        int seenEmote = "new".equals(emoteMark) ? Integer.MAX_VALUE : number(emoteMark, -1);
        // A game that knows the game chat says the number of the last line it has; a game that does not know the
        // chat says nothing and is sent no lines.
        String chatMark = request.get("cs");
        boolean wantsChat = chatMark != null;
        int seenChat = number(chatMark, -1);
        room.lock.lock();
        try {
            int number = seatOf(room, request.get("token"));
            // A watcher of a tournament shows the key of the room instead of the secret of a seat, and only reads.
            boolean watcher = number < 0 && room.watchKey != null && room.watchKey.equals(request.get("token"));
            if (number < 0 && !watcher || from < 0) {
                return Reply.error(GONE, "unknown");
            }
            Seat seat = watcher ? new Seat("", "", "", System.currentTimeMillis()) : room.seats.get(number);
            if (!watcher) {
                seen(room, number);
            }
            seat.waiting++;
            try {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(POLL_WAIT_MILLIS);
                while (room.events.size() <= from && !(wantsEmotes && room.emoteNumber > seenEmote)
                        && !(wantsChat && room.chatNumber > seenChat)) {
                    long left = deadline - System.nanoTime();
                    if (left <= 0 || !awaitChange(room, left)) {
                        break;
                    }
                }
            } finally {
                seat.waiting--;
                seat.lastSeen = System.currentTimeMillis();
            }
            StringBuilder lines = new StringBuilder();
            for (int i = from; i < room.events.size(); i++) {
                lines.append(room.events.get(i).toLine()).append('\n');
            }
            if (wantsEmotes) {
                // After the events: the emotes the game has not seen, and the number of the newest one.
                for (String[] emote : room.emotes) {
                    if (Integer.parseInt(emote[0]) > seenEmote) {
                        lines.append("!e ").append(emote[0]).append(' ').append(emote[1]).append(' ')
                                .append(emote[2]).append('\n');
                    }
                }
                lines.append("!s ").append(room.emoteNumber).append('\n');
            }
            if (wantsChat) {
                // The lines of the game chat the game does not have yet, and the number of the newest one.
                for (String[] line : room.chatLines) {
                    if (Integer.parseInt(line[0]) > seenChat) {
                        lines.append("!c ").append(line[0]).append(' ').append(line[1]).append(' ').append(line[2])
                                .append('\n');
                    }
                }
                lines.append("!t ").append(room.chatNumber).append('\n');
            }
            return new Reply(OK, lines.toString());
        } finally {
            room.lock.unlock();
        }
    }

    /**
     * Waits until something is added to the room. Call with the lock held.
     *
     * @return {@code false} if the wait was interrupted
     */
    private static boolean awaitChange(Room room, long nanos) {
        try {
            room.changed.awaitNanos(nanos);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * A player sends something to the room: the level, the start, an action of the match, or that they leave.
     */
    private Reply send(Map<String, String> request) {
        Room room = room(request.get("code"));
        if (room == null) {
            return Reply.error(GONE, "unknown");
        }
        room.lock.lock();
        try {
            int number = seatOf(room, request.get("token"));
            if (number < 0 || room.closed) {
                return Reply.error(GONE, "unknown");
            }
            if (room.events.size() >= MAX_EVENTS) {
                return Reply.error(REFUSED, "full");
            }
            String kind = request.getOrDefault("kind", "");
            if (!"leave".equals(kind)) {
                seen(room, number);
            }
            room.lastActivity = System.currentTimeMillis();
            return switch (kind) {
                case "level" -> level(room, number, request);
                case "color" -> color(room, number, request);
                case "start" -> start(room, number, request);
                case "command" -> command(room, number, request);
                case "emote" -> emote(room, number, request);
                case "chat" -> chat(room, number, request);
                case "rematch" -> rematch(room, number);
                case "pad" -> pad(room, number, request);
                case "leave" -> leave(room, number);
                default -> Reply.error(BAD_REQUEST, "unknown");
            };
        } finally {
            room.lock.unlock();
        }
    }

    /** How many lines of the game chat a room keeps for a player who comes back. */
    private static final int CHAT_LINES_KEPT = 60;

    /**
     * A player wrote in the game chat: after the server judged the message, it is handed to everyone in the room,
     * beside the events of the game. A message with a bad word is not delivered and its writer is told so. Call
     * with the lock held.
     */
    private Reply chat(Room room, int seat, Map<String, String> request) {
        if (!room.started) {
            return Reply.error(REFUSED, "notAllowed");
        }
        Seat sender = room.seats.get(seat);
        // A player with a profile is judged by the profile, so a mute follows the player into every chat; a guest
        // by the room and the seat.
        String writer = sender.account != null ? sender.account : "guest " + room.code + " " + seat;
        model.ChatGuard.Verdict verdict = chatGuard.judge(writer, request.getOrDefault("t", ""));
        if (!verdict.passed()) {
            return refusedChat(verdict, sender.account != null ? sender.account : sender.name, room.code,
                    sender.account);
        }
        room.chatNumber++;
        room.chatLines.add(new String[]{Integer.toString(room.chatNumber), Integer.toString(seat),
                java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                        verdict.text().getBytes(StandardCharsets.UTF_8))});
        if (room.chatLines.size() > CHAT_LINES_KEPT) {
            room.chatLines.remove(0);
        }
        room.changed.signalAll();
        return Reply.ok("ok", "1");
    }

    /** A player may send an emote this often, in milliseconds. */
    private static final long EMOTE_PAUSE_MILLIS = 1200;
    /** How many emotes a room remembers for the players who ask a moment later. */
    private static final int EMOTES_KEPT = 20;

    /**
     * A player sent an emote during the match: it is handed to everyone in the room, beside the events of the game.
     * Call with the lock held.
     */
    private static Reply emote(Room room, int seat, Map<String, String> request) {
        String key = request.getOrDefault("e", "");
        if (!room.started || key.isEmpty() || key.length() > 24
                || !key.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == '-')) {
            return Reply.error(REFUSED, "notAllowed");
        }
        Seat sender = room.seats.get(seat);
        long now = System.currentTimeMillis();
        if (now - sender.lastEmote < EMOTE_PAUSE_MILLIS) {
            return Reply.error(REFUSED, "tooFast");
        }
        sender.lastEmote = now;
        room.emoteNumber++;
        room.emotes.add(new String[]{Integer.toString(room.emoteNumber), Integer.toString(seat), key});
        if (room.emotes.size() > EMOTES_KEPT) {
            room.emotes.remove(0);
        }
        room.changed.signalAll();
        return Reply.ok("ok", "1");
    }

    /**
     * The host chose the level. Call with the lock held.
     */
    private static Reply level(Room room, int seat, Map<String, String> request) {
        String level = request.getOrDefault("level", "");
        if (seat != 0 || room.started || room.matchSize > 0 || !LEVELS.contains(level)) {
            return Reply.error(REFUSED, "notAllowed");
        }
        room.level = level;
        room.add(RoomMessages.Type.LEVEL, seat, RoomMessages.values("level", level));
        return Reply.ok("ok", "1");
    }

    /**
     * A player wishes for a panther color, before the match starts. The server only passes the wish on: the games
     * decide, all in the same way, who gets which color when two wishes clash (see OnlineMatch). Call with the lock
     * held.
     */
    private static Reply color(Room room, int seat, Map<String, String> request) {
        String color = tidyColor(request.get("color"));
        if (room.started || color.isEmpty()) {
            return Reply.error(REFUSED, "notAllowed");
        }
        room.seats.get(seat).color = color;
        room.add(RoomMessages.Type.COLOR, seat, RoomMessages.values("color", color));
        return Reply.ok("ok", "1");
    }

    /**
     * The match starts: the server chooses the number all the games start their random choices from, and lists the
     * players in seat order. In a room with a code only the host starts it. A room of matched players has no host: it
     * starts when it is full, and the game of any of its players may bring the questions for it (the first one
     * counts). Call with the lock held.
     */
    private Reply start(Room room, int seat, Map<String, String> request) {
        // A room with a code is started by its host; a rematch by any of its players, as a matched room is.
        if (room.started || room.matchSize == 0 && seat != 0 && !room.rematch) {
            return Reply.error(REFUSED, "notAllowed");
        }
        if (room.players() < RoomMessages.MIN_PLAYERS) {
            return Reply.error(REFUSED, "alone");
        }
        if (room.matchSize > 0 && room.players() != room.matchSize) {
            return Reply.error(REFUSED, "notFull");
        }
        Map<String, String> players = new LinkedHashMap<>();
        Map<String, String> colors = new LinkedHashMap<>();
        List<String> away = new ArrayList<>();
        for (int i = 0; i < room.seats.size(); i++) {
            Seat player = room.seats.get(i);
            if (!player.left) {
                players.put(String.valueOf(i), player.name);
                if (!player.color.isEmpty()) {
                    colors.put(String.valueOf(i), player.color);
                }
                if (player.away) {
                    away.add(String.valueOf(i));
                }
            }
        }
        room.started = true;
        if (!room.rematch) {
            room.lifelines = "1".equals(request.get("lifelines"));
        }
        room.add(RoomMessages.Type.START, seat, RoomMessages.values(
                "seed", String.valueOf(random.nextLong()),
                "level", room.level,
                "players", RoomMessages.encode(players),
                "colors", RoomMessages.encode(colors),
                "away", String.join(",", away),
                "lifelines", room.lifelines ? "1" : "",
                "questions", request.getOrDefault("questions", "")));
        System.out.println("Room " + room.code + ": match started, " + players.size() + " players, " + room.level);
        return Reply.ok("ok", "1");
    }

    /**
     * An action of the match. It is accepted only if it carries the number of the next action, so two games can
     * never add two actions for the same moment (the second one is refused). Call with the lock held.
     */
    private Reply command(Room room, int seat, Map<String, String> request) {
        if (!room.started) {
            return Reply.error(REFUSED, "notStarted");
        }
        if (!String.valueOf(room.commands).equals(request.get("n"))) {
            return Reply.error(REFUSED, "late");
        }
        room.commands++;
        // An action of the match shows that it is not over: nobody is waiting for a rematch.
        room.readySeats.clear();
        room.rematchDeadline = 0;
        room.add(RoomMessages.Type.COMMAND, seat, RoomMessages.values(
                "c", request.getOrDefault("c", ""),
                "n", request.get("n"),
                "salt", String.valueOf(random.nextLong()),
                "h", request.getOrDefault("h", "")));
        return Reply.ok("ok", "1");
    }

    /**
     * Before the match a player says whether a phone is the controller, so the others see how everybody plays. The
     * room is told only when it changes. Call with the lock held.
     */
    private static Reply pad(Room room, int seat, Map<String, String> request) {
        if (room.started) {
            return Reply.error(REFUSED, "notAllowed");
        }
        boolean on = "1".equals(request.get("on"));
        Seat sender = room.seats.get(seat);
        if (sender.phone != on) {
            sender.phone = on;
            room.add(RoomMessages.Type.PAD, seat, RoomMessages.values("on", on ? "1" : "0"));
        }
        return Reply.ok("ok", "1");
    }

    /**
     * After a match a player wants a rematch. The first one opens a short time in which the others can say so too.
     * When everybody who is still in the room wants it, or the time is over and at least two do, the rematch begins.
     * Call with the lock held.
     */
    private static Reply rematch(Room room, int seat) {
        if (!room.started || room.cup != null) {
            return Reply.error(REFUSED, "notAllowed");
        }
        long now = System.currentTimeMillis();
        if (room.readySeats.add(seat)) {
            if (room.rematchDeadline == 0) {
                room.rematchDeadline = now + RoomMessages.REMATCH_SECONDS * 1000L;
            }
            room.add(RoomMessages.Type.READY, seat, Map.of());
        }
        beginRematchIfDue(room, now);
        return Reply.ok("ok", "1");
    }

    /**
     * Begins the rematch of a room if it is due: the players who did not want it leave the room, the room is before
     * a match again, and one of its players starts it. Call with the lock held.
     */
    private static void beginRematchIfDue(Room room, long now) {
        if (room.rematchDeadline == 0 || !room.started) {
            return;
        }
        List<Integer> here = new ArrayList<>();
        List<Integer> ready = new ArrayList<>();
        for (int i = 0; i < room.seats.size(); i++) {
            if (!room.seats.get(i).left) {
                here.add(i);
                if (room.readySeats.contains(i)) {
                    ready.add(i);
                }
            }
        }
        boolean timeOver = now >= room.rematchDeadline;
        if (ready.size() >= RoomMessages.MIN_PLAYERS && (ready.size() == here.size() || timeOver)) {
            for (int seat : here) {
                if (!ready.contains(seat)) {
                    leave(room, seat);
                }
            }
            room.started = false;
            room.commands = 0;
            room.rematch = true;
            room.readySeats.clear();
            room.rematchDeadline = 0;
            StringBuilder seats = new StringBuilder();
            for (int seat : ready) {
                seats.append(seats.isEmpty() ? "" : ",").append(seat);
            }
            room.add(RoomMessages.Type.REMATCH, ready.get(0), RoomMessages.values("seats", seats.toString()));
            System.out.println("Room " + room.code + ": rematch, " + ready.size() + " players");
        } else if (timeOver) {
            // Too few wanted it in time: the room forgets the wish.
            room.readySeats.clear();
            room.rematchDeadline = 0;
        }
    }

    /**
     * A player leaves for good. If the host of a room with a code leaves before the match started, the room is
     * closed; a room of matched players goes on waiting for others. Call with the lock held.
     */
    private static Reply leave(Room room, int number) {
        Seat seat = room.seats.get(number);
        if (!seat.left) {
            seat.left = true;
            room.add(RoomMessages.Type.LEFT, number, Map.of());
            if (number == 0 && !room.started && room.matchSize == 0) {
                room.closed = true;
                room.add(RoomMessages.Type.CLOSED, number, Map.of());
            }
        }
        return Reply.ok("ok", "1");
    }

    /**
     * Notes that a seat is connected; if its connection was lost, the room is told that the player is back. Call with
     * the lock held.
     */
    private static void seen(Room room, int number) {
        Seat seat = room.seats.get(number);
        seat.lastSeen = System.currentTimeMillis();
        if (seat.away && !seat.left) {
            seat.away = false;
            room.add(RoomMessages.Type.BACK, number, Map.of());
        }
    }

    /**
     * @return the seat that has this token and has not left, or -1. Call with the lock held.
     */
    private static int seatOf(Room room, String token) {
        for (int i = 0; i < room.seats.size(); i++) {
            Seat seat = room.seats.get(i);
            if (!seat.left && seat.token.equals(token)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * @return the room with this code, or {@code null}
     */
    private Room room(String code) {
        synchronized (rooms) {
            return rooms.get(RoomMessages.tidyCode(code));
        }
    }

    // ------------------------------------------------------------------ phones as controllers

    /** A pad whose computer has not asked for this long is removed. */
    static final long PAD_IDLE_MILLIS = 10 * 60_000;
    /** The most pads at one time. */
    static final int MAX_PADS = 2000;
    /** A phone that has not asked for this long is not connected any more. */
    static final long PHONE_AWAY_MILLIS = 30_000;
    /** The most bytes of the picture of the board a computer may send for its phone. */
    static final int MAX_PAD_PICTURE_BYTES = 400 * 1024;

    /**
     * One phone used as the controller of one player. The computer of the game opens the pad and gets a code; the
     * phone joins with the code. The computer tells the pad what the phone should show, and the phone tells the pad
     * what the player pressed. The server only passes both on: the rules stay in the game.
     */
    private static final class Pad {
        private final String code;
        /** The secret of the computer of the game. */
        private final String key;
        /** The secret of the phone that joined, or {@code null}. */
        private String token;
        private final ReentrantLock lock = new ReentrantLock();
        private final Condition changed = lock.newCondition();
        /** What the phone should show, and how many times it changed. */
        private String state = "";
        private int stateNumber;
        /** What the player pressed on the phone, in order. */
        private final List<String> presses = new ArrayList<>();
        private long computerSeen;
        private long phoneSeen;
        /** The board of the game as a picture file, for the phone that asked to see it; none until one came. */
        private byte[] picture = new byte[0];
        /** How many times the picture changed. */
        private int pictureNumber;

        Pad(String code, String key, long now) {
            this.code = code;
            this.key = key;
            this.computerSeen = now;
        }

        boolean phoneConnected(long now) {
            return token != null && now - phoneSeen < PHONE_AWAY_MILLIS;
        }
    }

    private final Map<String, Pad> pads = new LinkedHashMap<>();

    /**
     * Answers a request about a phone used as a controller.
     *
     * @param what    open (the computer of the game opens a pad), join (a phone joins with the code), state (the
     *                computer says what the phone shows), presses (the computer asks what was pressed), poll (the
     *                phone asks what to show), press (the phone says what was pressed), picture (the computer
     *                sends the board as a picture) or close
     * @param request the values of the request
     */
    private Reply pad(String what, Map<String, String> request) {
        long now = System.currentTimeMillis();
        if ("open".equals(what)) {
            Pad pad;
            synchronized (pads) {
                if (pads.size() >= MAX_PADS) {
                    return Reply.error(REFUSED, "busy");
                }
                String code;
                do {
                    code = newCode() + newCode().substring(0, 2);
                } while (pads.containsKey(code));
                pad = new Pad(code, newToken(), now);
                pads.put(code, pad);
            }
            return Reply.ok("code", pad.code, "key", pad.key);
        }
        Pad pad;
        synchronized (pads) {
            // The code is shown with a dash in its middle: typed with or without it, it is the same code.
            pad = pads.get(RoomMessages.tidyCode(request.getOrDefault("code", "")).replace("-", ""));
        }
        if (pad == null) {
            return Reply.error(GONE, "unknown");
        }
        pad.lock.lock();
        try {
            if ("join".equals(what)) {
                // The phone that joined last is the controller: a player can change phones or open the page again.
                pad.token = newToken();
                pad.phoneSeen = now;
                pad.changed.signalAll();
                return Reply.ok("code", pad.code, "token", pad.token);
            }
            boolean computer = pad.key.equals(request.get("key"));
            boolean phone = pad.token != null && pad.token.equals(request.get("token"));
            if (!computer && !phone) {
                return Reply.error(GONE, "unknown");
            }
            if (computer) {
                pad.computerSeen = now;
            } else {
                pad.phoneSeen = now;
            }
            switch (what) {
                case "state" -> {
                    if (!computer) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    String state = request.getOrDefault("s", "");
                    if (!state.equals(pad.state)) {
                        pad.state = state;
                        pad.stateNumber++;
                        pad.changed.signalAll();
                    }
                    return Reply.ok("code", pad.code, "phone", pad.phoneConnected(now) ? "1" : "0");
                }
                case "picture" -> {
                    if (!computer) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    byte[] file;
                    try {
                        file = java.util.Base64.getUrlDecoder().decode(request.getOrDefault("j", ""));
                    } catch (IllegalArgumentException ex) {
                        return Reply.error(BAD_REQUEST, "bad");
                    }
                    // Only a JPEG picture of a sensible size is kept; the phone gets nothing else under this name.
                    if (file.length < 4 || file.length > MAX_PAD_PICTURE_BYTES || (file[0] & 0xFF) != 0xFF
                            || (file[1] & 0xFF) != 0xD8) {
                        return Reply.error(BAD_REQUEST, "bad");
                    }
                    pad.picture = file;
                    pad.pictureNumber++;
                    // The phone that waits is told at once that a new picture of the board is there.
                    pad.stateNumber++;
                    pad.changed.signalAll();
                    return Reply.ok("code", pad.code, "b", String.valueOf(pad.pictureNumber));
                }
                case "presses" -> {
                    if (!computer) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    int from = number(request.get("from"), 0);
                    boolean connected = "1".equals(request.get("phone"));
                    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(POLL_WAIT_MILLIS);
                    // Until something was pressed, or a phone came or went.
                    while (pad.presses.size() <= from
                            && pad.phoneConnected(System.currentTimeMillis()) == connected) {
                        long left = deadline - System.nanoTime();
                        if (left <= 0) {
                            break;
                        }
                        try {
                            pad.changed.awaitNanos(Math.min(left, TimeUnit.SECONDS.toNanos(2)));
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    pad.computerSeen = System.currentTimeMillis();
                    StringBuilder pressed = new StringBuilder();
                    for (int i = Math.max(0, from); i < pad.presses.size(); i++) {
                        pressed.append(pressed.isEmpty() ? "" : ",").append(pad.presses.get(i));
                    }
                    return Reply.ok("code", pad.code, "n", String.valueOf(pad.presses.size()),
                            "p", pressed.toString(),
                            "phone", pad.phoneConnected(System.currentTimeMillis()) ? "1" : "0");
                }
                case "poll" -> {
                    if (!phone) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    int seen = number(request.get("v"), -1);
                    String mine = pad.token;
                    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(POLL_WAIT_MILLIS);
                    while (pad.stateNumber == seen && mine.equals(pad.token)) {
                        long left = deadline - System.nanoTime();
                        if (left <= 0) {
                            break;
                        }
                        try {
                            pad.changed.awaitNanos(left);
                        } catch (InterruptedException ex) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    if (!mine.equals(pad.token)) {
                        // Another phone took this pad over.
                        return Reply.error(GONE, "unknown");
                    }
                    pad.phoneSeen = System.currentTimeMillis();
                    return Reply.ok("code", pad.code, "v", String.valueOf(pad.stateNumber), "s", pad.state,
                            "b", String.valueOf(pad.pictureNumber));
                }
                case "press" -> {
                    if (!phone) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    String press = request.getOrDefault("p", "");
                    // A press is a short word with a number: roll, pick 2, answer 1, continue, ok.
                    if (press.isEmpty() || press.length() > 24
                            || !press.chars().allMatch(c -> c >= 'a' && c <= 'z' || c >= '0' && c <= '9' || c == ' ')
                            || pad.presses.size() >= 20_000) {
                        return Reply.error(BAD_REQUEST, "bad");
                    }
                    pad.presses.add(press);
                    pad.changed.signalAll();
                    return Reply.ok("code", pad.code);
                }
                case "close" -> {
                    if (!computer) {
                        return Reply.error(REFUSED, "notAllowed");
                    }
                    pad.token = null;
                    pad.changed.signalAll();
                    synchronized (pads) {
                        pads.remove(pad.code);
                    }
                    return Reply.ok("code", pad.code);
                }
                default -> {
                    return Reply.error(BAD_REQUEST, "unknown");
                }
            }
        } finally {
            pad.lock.unlock();
        }
    }

    /**
     * @return how many phone pads exist now
     */
    public int padCount() {
        synchronized (pads) {
            return pads.size();
        }
    }

    /** The parts of the phone page, read from the program once. */
    private final Map<String, byte[]> phoneFiles = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Sends the page a phone opens, its font, the logo or the round panther of a color. Nothing a phone asks for can
     * reach another file: the page has exactly these parts.
     */
    private void servePhonePage(HttpExchange exchange, String path) throws IOException {
        byte[] body;
        String type;
        boolean fresh = false;
        try {
            switch (path) {
                case "/phone", "/phone/" -> {
                    body = phoneFiles.computeIfAbsent("page", k -> resource("/controller/phonepad.html"));
                    type = "text/html; charset=utf-8";
                }
                case "/phone/font" -> {
                    // The comic letters: Bangers, and for Hebrew, Arabic and Russian the comic font the game
                    // itself uses for them. Nothing but these four files can be asked for.
                    String asked = exchange.getRequestURI().getQuery();
                    String file = "l=he".equals(asked) ? "Karantina-Bold.ttf" : "l=ar".equals(asked)
                            ? "Lalezar-Regular.ttf" : "l=ru".equals(asked) ? "Rubik-Black.ttf" : "Bangers-Regular.ttf";
                    body = phoneFiles.computeIfAbsent("font " + file, k -> resource("/view/fonts/" + file));
                    type = "font/ttf";
                }
                case "/phone/board" -> {
                    // The board of the game as the computer sent it, only for the phone that joined that pad.
                    body = padPicture(exchange.getRequestURI().getQuery());
                    type = body.length == 0 ? "" : "image/jpeg";
                    fresh = true;
                }
                case "/phone/logo" -> {
                    body = phoneFiles.computeIfAbsent("logo", k -> view.PhonePictures.logo());
                    type = "image/png";
                }
                case "/phone/avatar" -> {
                    String query = exchange.getRequestURI().getQuery();
                    String hex = query != null && query.matches("c=[0-9A-Fa-f]{6}") ? query.substring(2) : "2EE66B";
                    body = phoneFiles.computeIfAbsent("avatar " + hex.toUpperCase(Locale.ROOT),
                            k -> view.PhonePictures.avatar(Integer.parseInt(hex, 16)));
                    type = "image/png";
                }
                default -> {
                    body = "Not found\n".getBytes(StandardCharsets.UTF_8);
                    type = "";
                }
            }
        } catch (RuntimeException ex) {
            problems.incrementAndGet();
            body = "Not found\n".getBytes(StandardCharsets.UTF_8);
            type = "";
        }
        boolean found = !type.isEmpty() && body.length > 0;
        exchange.getResponseHeaders().set("Content-Type", found ? type : "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", found && !fresh && !type.startsWith("text/html")
                ? "max-age=86400" : "no-store");
        exchange.sendResponseHeaders(found ? OK : 404, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    /**
     * @param query the query of the request: the code of the pad and the secret of the phone that joined it
     * @return the picture of the board the computer sent for that pad, or no bytes if the pad or the secret is not
     *         right or no picture came yet
     */
    private byte[] padPicture(String query) {
        Map<String, String> asked = RoomMessages.decode(query == null ? "" : query);
        Pad pad;
        synchronized (pads) {
            pad = pads.get(RoomMessages.tidyCode(asked.getOrDefault("c", "")).replace("-", ""));
        }
        if (pad == null) {
            return new byte[0];
        }
        pad.lock.lock();
        try {
            if (pad.token == null || !pad.token.equals(asked.get("t"))) {
                return new byte[0];
            }
            pad.phoneSeen = System.currentTimeMillis();
            return pad.picture;
        } finally {
            pad.lock.unlock();
        }
    }

    /**
     * @return the bytes of a file of the program, or no bytes if it is not there
     */
    private static byte[] resource(String name) {
        try (InputStream in = RoomServerController.class.getResourceAsStream(name)) {
            return in == null ? new byte[0] : in.readAllBytes();
        } catch (IOException ex) {
            return new byte[0];
        }
    }

    // ------------------------------------------------------------------ tournaments

    /**
     * Answers a request about an online tournament: create one, join it, ask where it stands, start it, sit down in
     * the game that is ready for the player, or leave it.
     *
     * @param what    which of them
     * @param request the values of the request
     */
    private Reply tournament(String what, Map<String, String> request) {
        if ("create".equals(what) || "join".equals(what)) {
            if (!String.valueOf(RoomMessages.VERSION).equals(request.get("v"))) {
                return Reply.error(REFUSED, "version");
            }
            String name = tidyName(request.get("name"));
            if (name.isEmpty()) {
                return Reply.error(REFUSED, "name");
            }
            String color = tidyColor(request.get("color"));
            int rgb = color.isEmpty() ? 0x2EE66B : Integer.parseInt(color);
            // A logged-in player is noted by name, so the prize of the champion finds the account at the end.
            String account = accounts == null ? "" : accounts.nameOf(request.get("account")).orElse("");
            if (!account.isEmpty()) {
                // A banned profile plays no tournament either.
                Optional<model.Moderation.Ban> ban = moderation.banOf(account);
                if (ban.isPresent()) {
                    return banned(ban.get());
                }
            }
            Cup cup;
            if ("create".equals(what)) {
                String level = request.getOrDefault("level", "MEDIUM");
                if (!LEVELS.contains(level)) {
                    return Reply.error(BAD_REQUEST, "bad");
                }
                synchronized (rooms) {
                    if (cups.size() >= MAX_CUPS) {
                        return Reply.error(REFUSED, "busy");
                    }
                    String code;
                    do {
                        code = newCode();
                    } while (rooms.containsKey(code) || cups.containsKey(code));
                    cup = new Cup(code, model.Game.Level.valueOf(level), System.currentTimeMillis());
                    cups.put(code, cup);
                }
            } else {
                cup = cup(request.get("code"));
                if (cup == null) {
                    return Reply.error(GONE, "unknown");
                }
            }
            cup.lock.lock();
            try {
                model.Tournament.Joined joined = cup.bracket.join(name, rgb);
                if (joined.refusal() != null) {
                    return Reply.error(REFUSED, switch (joined.refusal()) {
                        case FULL -> "full";
                        case STARTED -> "started";
                        case NAME_TAKEN -> "sameName";
                        default -> "name";
                    });
                }
                String token = newToken();
                cup.tokens.add(token);
                cup.accountNames.add(account);
                cup.lastSeen.add(System.currentTimeMillis());
                cup.lastActivity = System.currentTimeMillis();
                System.out.println("Tournament " + cup.code + ": " + cup.bracket.snapshot().present() + " players");
                return Reply.ok("code", cup.code, "me", String.valueOf(joined.entrant()), "token", token,
                        "t", cup.bracket.snapshot().encode());
            } finally {
                cup.lock.unlock();
            }
        }
        Cup cup = cup(request.get("code"));
        if (cup == null) {
            return Reply.error(GONE, "unknown");
        }
        cup.lock.lock();
        try {
            int me = cup.entrantOf(request.get("token"));
            if (me < 0) {
                return Reply.error(GONE, "unknown");
            }
            long now = System.currentTimeMillis();
            cup.lastSeen.set(me, now);
            cup.lastActivity = now;
            switch (what) {
                case "start" -> {
                    Optional<model.Tournament.Refusal> refused = cup.bracket.start(me);
                    if (refused.isPresent()) {
                        return Reply.error(REFUSED, switch (refused.get()) {
                            case TOO_FEW -> "alone";
                            case STARTED -> "started";
                            default -> "notAllowed";
                        });
                    }
                    System.out.println("Tournament " + cup.code + ": started");
                    settle(cup, now);
                    return stateReply(cup, me, now);
                }
                case "leave" -> {
                    cup.bracket.leave(me);
                    settle(cup, now);
                    return Reply.ok("ok", "1");
                }
                case "play" -> {
                    settle(cup, now);
                    model.Tournament.Snapshot bracket = cup.bracket.snapshot();
                    int current = bracket.boutOf(me);
                    if (current < 0 || cup.roomOf[current] == null) {
                        return Reply.error(REFUSED, "notYours");
                    }
                    Room room = cup.roomOf[current];
                    room.lock.lock();
                    try {
                        int seat = room.entrantOfSeat.indexOf(me);
                        if (seat >= 0) {
                            // The player sat down already (the game asks again after a lost answer): the same seat.
                            Seat mine = room.seats.get(seat);
                            return mine.left ? Reply.error(REFUSED, "notYours")
                                    : Reply.ok("code", room.code, "seat", String.valueOf(seat), "token", mine.token);
                        }
                        model.Tournament.Entrant entrant = bracket.entrants().get(me);
                        room.entrantOfSeat.add(me);
                        Reply sat = sit(room, entrant.name(), String.valueOf(entrant.color()));
                        // The seat of a logged-in player belongs to the profile, as in every room: the checker,
                        // the reports and the leaving count of this game then know whose seat it is.
                        String account = me < cup.accountNames.size() ? cup.accountNames.get(me) : "";
                        if (!account.isEmpty() && !room.seats.isEmpty()) {
                            room.seats.get(room.seats.size() - 1).account = account;
                        }
                        return sat;
                    } finally {
                        room.lock.unlock();
                    }
                }
                default -> {
                    settle(cup, now);
                    return stateReply(cup, me, now);
                }
            }
        } finally {
            cup.lock.unlock();
        }
    }

    /**
     * @return where the tournament stands, for one of its players: the bracket; the game this player plays in now
     *         with its room, whether the player sat down in it and how long the player may still take to enter it;
     *         and every game being played with the key and the place to watch it from. Call with the lock of the
     *         tournament held.
     */
    private Reply stateReply(Cup cup, int me, long now) {
        model.Tournament.Snapshot bracket = cup.bracket.snapshot();
        List<String> values = new ArrayList<>(List.of("code", cup.code, "me", String.valueOf(me),
                "t", bracket.encode()));
        int mine = bracket.boutOf(me);
        List<String> running = new ArrayList<>();
        for (int bout : bracket.playing()) {
            Room room = cup.roomOf[bout];
            if (room == null) {
                continue;
            }
            room.lock.lock();
            try {
                if (bout == mine) {
                    int seat = room.entrantOfSeat.indexOf(me);
                    values.addAll(List.of("bout", String.valueOf(bout), "room", room.code, "mine", "1",
                            "in", seat >= 0 && !room.seats.get(seat).left ? "1" : "0",
                            "started", room.started ? "1" : "0",
                            "left", String.valueOf(Math.max(0, model.Tournament.ENTER_SECONDS
                                    - (now - cup.readySince[bout]) / 1000))));
                }
                // Every game can be watched by the players who do not play in it.
                running.add(String.join(":", String.valueOf(bout), room.code, bout == mine ? "" : room.watchKey,
                        room.started ? "1" : "0", String.valueOf(room.events.size())));
            } finally {
                room.lock.unlock();
            }
        }
        values.addAll(List.of("games", String.join(",", running)));
        return Reply.ok(values.toArray(String[]::new));
    }

    /**
     * Brings a tournament up to date: players who stopped asking have left, every game being played gets its room,
     * its score, whose turn it is, its answers, its big moments and its result are taken from the room, a player
     * who left a game or did not enter it in time loses it, and the champion gets the prize. Call with the lock of
     * the tournament held.
     */
    private void settle(Cup cup, long now) {
        for (int i = 0; i < cup.tokens.size(); i++) {
            if (now - cup.lastSeen.get(i) > CUP_LEFT_AFTER_MILLIS) {
                cup.bracket.leave(i);
            }
        }
        // A decided game can make the next ones ready at once, so this is repeated until nothing changes.
        for (int round = 0; round <= model.Tournament.BOUTS; round++) {
            boolean decided = false;
            for (int current : cup.bracket.snapshot().playing()) {
                decided |= settleBout(cup, current, now);
            }
            if (!decided) {
                break;
            }
        }
        model.Tournament.Snapshot bracket = cup.bracket.snapshot();
        if (bracket.stage() == model.Tournament.Stage.DONE && !cup.prizeGiven) {
            cup.prizeGiven = true;
            int champion = bracket.bouts().get(model.Tournament.FINAL).winner();
            if (champion >= 0) {
                System.out.println("Tournament " + cup.code + ": the champion is decided");
                String account = cup.accountNames.get(champion);
                if (accounts != null && !account.isEmpty()) {
                    accounts.prize(account, model.Tournament.CHAMPION_COINS, model.Tournament.CHAMPION_ITEM);
                }
            }
        }
        if (cup.endedAt == 0 && (bracket.stage() == model.Tournament.Stage.DONE || bracket.present() == 0)) {
            cup.endedAt = now;
        }
    }

    /**
     * Brings one game of a tournament that is being played up to date from its room.
     *
     * @return {@code true} if the game was decided now
     */
    private boolean settleBout(Cup cup, int current, long now) {
        if (cup.roomOf[current] == null) {
            Room room;
            synchronized (rooms) {
                String code;
                do {
                    code = newCode();
                } while (rooms.containsKey(code) || cups.containsKey(code));
                room = new Room(code, now, 2, cup.bracket.snapshot().level().name());
                watch(room);
                room.cup = cup;
                room.bout = current;
                room.watchKey = newToken();
                rooms.put(code, room);
            }
            cup.roomOf[current] = room;
            cup.readySince[current] = now;
        }
        model.Tournament.Bout bout = cup.bracket.snapshot().bouts().get(current);
        Room room = cup.roomOf[current];
        room.lock.lock();
        try {
            int seatA = room.entrantOfSeat.indexOf(bout.a());
            int seatB = room.entrantOfSeat.indexOf(bout.b());
            cup.bracket.score(current, seatA < 0 ? 0 : room.home[seatA], seatB < 0 ? 0 : room.home[seatB]);
            cup.bracket.answers(current, seatA < 0 ? 0 : room.right[seatA], seatA < 0 ? 0 : room.asked[seatA],
                    seatB < 0 ? 0 : room.right[seatB], seatB < 0 ? 0 : room.asked[seatB]);
            cup.bracket.turn(current, room.turnSeat >= 0 && room.turnSeat < room.entrantOfSeat.size()
                    ? room.entrantOfSeat.get(room.turnSeat) : model.Tournament.NOBODY);
            if (room.match != null) {
                // The big moments of the game go into the log of the tournament, each once.
                List<model.Game.BigMoment> moments = room.match.game().bigMoments();
                for (; room.momentsTold < moments.size(); room.momentsTold++) {
                    model.Game.BigMoment moment = moments.get(room.momentsTold);
                    model.Tournament.Happening kind = switch (moment.kind()) {
                        case FIRST_BLOOD -> model.Tournament.Happening.FIRST_BLOOD;
                        case EATEN -> model.Tournament.Happening.EATEN;
                        case HOME -> model.Tournament.Happening.HOME;
                        case THREE_SIXES -> model.Tournament.Happening.THREE_SIXES;
                        default -> null;
                    };
                    int whoSeat = room.match.seatOf(moment.player());
                    int otherSeat = moment.other() == null ? -1 : room.match.seatOf(moment.other());
                    if (kind != null && whoSeat >= 0 && whoSeat < room.entrantOfSeat.size()) {
                        cup.bracket.moment(current, kind, room.entrantOfSeat.get(whoSeat),
                                otherSeat >= 0 && otherSeat < room.entrantOfSeat.size()
                                        ? room.entrantOfSeat.get(otherSeat) : model.Tournament.NOBODY, moment.round());
                    }
                }
            }
            if (room.winnerSeat >= 0 && room.winnerSeat < room.entrantOfSeat.size()) {
                cup.bracket.decide(current, room.entrantOfSeat.get(room.winnerSeat), false);
            } else if (room.forfeitSeat >= 0 && room.forfeitSeat < room.entrantOfSeat.size()) {
                int gone = room.entrantOfSeat.get(room.forfeitSeat);
                cup.bracket.decide(current, gone == bout.a() ? bout.b() : bout.a(), true);
            } else if (!room.started && now - cup.readySince[current] > model.Tournament.ENTER_SECONDS * 1000L) {
                // The time to enter is over: the player who sat down moves on; if neither did, the first one.
                boolean inA = seatA >= 0 && !room.seats.get(seatA).left;
                boolean inB = seatB >= 0 && !room.seats.get(seatB).left;
                cup.bracket.decide(current, inB && !inA ? bout.b() : bout.a(), true);
            }
            boolean decided = cup.bracket.snapshot().bouts().get(current).state()
                    != model.Tournament.BoutState.PLAYING;
            if (decided && room.seats.isEmpty() && room.endedAt == 0) {
                // The game was decided without anybody sitting down: its room is not needed any more.
                room.endedAt = now;
            }
            return decided;
        } finally {
            room.lock.unlock();
        }
    }

    /**
     * @return the tournament with this code, or {@code null}
     */
    private Cup cup(String code) {
        synchronized (rooms) {
            return cups.get(RoomMessages.tidyCode(code == null ? "" : code));
        }
    }

    /**
     * @return how many tournaments exist now
     */
    public int tournamentCount() {
        synchronized (rooms) {
            return cups.size();
        }
    }

    // ------------------------------------------------------------------ housekeeping

    /**
     * Runs every two seconds: notices players whose connection is lost, and removes rooms nobody uses any more.
     */
    private void tidy() {
        try {
            tidyAt(System.currentTimeMillis());
        } catch (RuntimeException ex) {
            // Housekeeping must never stop; the next run tries again.
        }
    }

    /**
     * One run of the housekeeping: the rooms, then the tournaments.
     *
     * @param now the time to judge by, in milliseconds
     */
    void tidyAt(long now) {
        List<Room> all;
        synchronized (rooms) {
            all = new ArrayList<>(rooms.values());
        }
        for (Room room : all) {
            if (tidy(room, now)) {
                synchronized (rooms) {
                    rooms.remove(room.code);
                }
            }
        }
        tidyTournaments(now);
        // A pad whose computer stopped asking is not needed any more.
        synchronized (pads) {
            pads.values().removeIf(pad -> now - pad.computerSeen > PAD_IDLE_MILLIS);
        }
    }

    /**
     * Brings every tournament up to date and removes the ones nobody needs any more.
     *
     * @param now the time to judge by, in milliseconds
     */
    void tidyTournaments(long now) {
        List<Cup> all;
        synchronized (rooms) {
            all = new ArrayList<>(cups.values());
        }
        for (Cup cup : all) {
            boolean remove;
            cup.lock.lock();
            try {
                settle(cup, now);
                remove = cup.endedAt != 0 && now - cup.endedAt > CUP_LINGER_MILLIS
                        || now - cup.lastActivity > ROOM_IDLE_MILLIS;
            } finally {
                cup.lock.unlock();
            }
            if (remove) {
                synchronized (rooms) {
                    cups.remove(cup.code);
                }
            }
        }
    }

    /**
     * @return {@code true} if the room can be removed
     */
    private static boolean tidy(Room room, long now) {
        room.lock.lock();
        try {
            for (int i = 0; i < room.seats.size(); i++) {
                Seat seat = room.seats.get(i);
                if (seat.left || seat.waiting > 0) {
                    continue;
                }
                long silent = now - seat.lastSeen;
                if (!seat.away && silent > AWAY_AFTER_MILLIS) {
                    seat.away = true;
                    room.add(RoomMessages.Type.AWAY, i, Map.of());
                }
                if (seat.away && silent > LEFT_AFTER_MILLIS) {
                    leave(room, i);
                }
            }
            beginRematchIfDue(room, now);
            // The room of a tournament game waits for its two players: it is not empty before one of them sat down.
            boolean waitsForPlayers = room.cup != null && room.seats.isEmpty();
            if (room.endedAt == 0 && (room.closed || room.players() == 0 && !waitsForPlayers)) {
                room.endedAt = now;
            }
            return room.endedAt != 0 && now - room.endedAt > ROOM_LINGER_MILLIS
                    || now - room.lastActivity > ROOM_IDLE_MILLIS;
        } finally {
            room.lock.unlock();
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * @return a new room code, e.g. {@code PX4K}
     */
    private String newCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < RoomMessages.CODE_LENGTH; i++) {
            code.append(RoomMessages.CODE_ALPHABET.charAt(random.nextInt(RoomMessages.CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    /**
     * @return a new secret a game shows with every request, so nobody else can act for its seat
     */
    private String newToken() {
        byte[] bytes = new byte[16];
        random.nextBytes(bytes);
        StringBuilder token = new StringBuilder();
        for (byte b : bytes) {
            token.append(String.format("%02x", b));
        }
        return token.toString();
    }

    /**
     * @return the color as an RGB number between 0 and 16777215, or an empty text if it is missing or not such a
     *         number
     */
    private static String tidyColor(String color) {
        try {
            int rgb = Integer.parseInt(color == null ? "" : color.strip());
            return rgb >= 0 && rgb <= 0xFFFFFF ? String.valueOf(rgb) : "";
        } catch (NumberFormatException ex) {
            return "";
        }
    }

    /**
     * @return the name without surrounding spaces, or an empty text if it is not a player name of the game (FR-10):
     *         1 to {@value #NAME_MAX_LENGTH} letters, digits or spaces
     */
    private static String tidyName(String name) {
        if (name == null) {
            return "";
        }
        String tidy = name.strip();
        boolean allowed = tidy.codePoints().allMatch(c -> Character.isLetterOrDigit(c) || c == ' ');
        return allowed && tidy.codePointCount(0, tidy.length()) <= NAME_MAX_LENGTH ? tidy : "";
    }
}
