package controller;

import model.OnlineMatch;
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
 * It is started with {@code java -cp PantherLudo.jar controller.RoomServerController [port] [address]} and needs only Java itself.
 * It stores nothing on disk: no accounts, no passwords, and a room is forgotten when its match is over.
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
        void add(RoomMessages.Type type, int seat, Map<String, String> data) {
            events.add(new RoomMessages.Event(events.size(), type, seat, data));
            changed.signalAll();
        }

        /** @return how many seats are taken by players who have not left. Call with the lock held. */
        int players() {
            return (int) seats.stream().filter(s -> !s.left).count();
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
    private final SecureRandom random = new SecureRandom();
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
        InetSocketAddress where = address == null || address.isBlank() ? new InetSocketAddress(port)
                : new InetSocketAddress(address, port);
        http = HttpServer.create(where, 0);
        http.createContext("/", this::handle);
        http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        http.start();
        janitor.scheduleWithFixedDelay(this::tidy, 2, 2, TimeUnit.SECONDS);
    }

    /**
     * Starts the room server and keeps it running.
     *
     * @param args the port (default {@value #DEFAULT_PORT}) and the address to listen on (default: every address)
     * @throws IOException if the port cannot be opened
     */
    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        String address = args.length > 1 ? args[1] : null;
        RoomServerController server = new RoomServerController(address, port);
        System.out.println("Panther Ludo room server, version " + RoomMessages.VERSION + ", listening on "
                + (address == null ? "every address" : address) + ", port " + server.port());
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
            if (!"POST".equals(exchange.getRequestMethod())) {
                reply = new Reply(OK, "Panther Ludo room server, version " + RoomMessages.VERSION + ". Rooms now: "
                        + roomCount() + "\n");
            } else {
                Map<String, String> request = RoomMessages.decode(readBody(exchange));
                reply = switch (path) {
                    case "/create" -> create(request);
                    case "/join" -> join(request);
                    case "/match" -> match(request);
                    case "/poll" -> poll(request);
                    case "/send" -> send(request);
                    default -> Reply.error(BAD_REQUEST, "unknown");
                };
            }
        } catch (RuntimeException ex) {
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
                if (room.matchSize == size) {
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
        room.lock.lock();
        try {
            int number = seatOf(room, request.get("token"));
            if (number < 0 || from < 0) {
                return Reply.error(GONE, "unknown");
            }
            Seat seat = room.seats.get(number);
            seen(room, number);
            seat.waiting++;
            try {
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(POLL_WAIT_MILLIS);
                while (room.events.size() <= from) {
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
                case "leave" -> leave(room, number);
                default -> Reply.error(BAD_REQUEST, "unknown");
            };
        } finally {
            room.lock.unlock();
        }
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
        if (room.started || room.matchSize == 0 && seat != 0) {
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
        room.add(RoomMessages.Type.START, seat, RoomMessages.values(
                "seed", String.valueOf(random.nextLong()),
                "level", room.level,
                "players", RoomMessages.encode(players),
                "colors", RoomMessages.encode(colors),
                "away", String.join(",", away),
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
        room.add(RoomMessages.Type.COMMAND, seat, RoomMessages.values(
                "c", request.getOrDefault("c", ""),
                "n", request.get("n"),
                "salt", String.valueOf(random.nextLong()),
                "h", request.getOrDefault("h", "")));
        return Reply.ok("ok", "1");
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

    // ------------------------------------------------------------------ housekeeping

    /**
     * Runs every two seconds: notices players whose connection is lost, and removes rooms nobody uses any more.
     */
    private void tidy() {
        try {
            long now = System.currentTimeMillis();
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
        } catch (RuntimeException ex) {
            // Housekeeping must never stop; the next run tries again.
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
            if (room.endedAt == 0 && (room.closed || room.players() == 0)) {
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
