package controller;

import model.RoomMessages;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * The connection of one game to its room on the room server ({@link RoomServerController}).
 * <ul>
 *     <li>{@link #create} opens a new room, {@link #join} enters a room with its code, and {@link #match} enters a
 *         room of players who want the same kind of match. They wait for the answer of the server, so they are
 *         called away from the screen's own thread.</li>
 *     <li>{@link #listen} starts reading what happens in the room, in the background. Every event is handed to the
 *         listener exactly once and in order.</li>
 *     <li>{@link #send} sends something to the room, in the background and in the order of the calls. If the
 *         connection fails, it tries again by itself.</li>
 * </ul>
 * Only the HTTP client of Java itself is used. The messages are ordinary web requests, so they also pass through
 * company and campus networks.
 */
public final class RoomClientController {

    /** The address of the room server of Panther Ludo. */
    public static final String DEFAULT_SERVER = "https://pantherludo4.islamhassadya.com";
    /**
     * The name of the Java setting that names another room server, e.g.
     * {@code -Dpantherludo.server=http://localhost:8090} (for testing).
     */
    public static final String SERVER_SETTING = "pantherludo.server";

    /** Stands for "no wish for a color": the player gets a free color of the game. */
    public static final int NO_COLOR = -1;

    /** How long opening a connection may take. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(8);
    /** How long a short request (create, join, send) may take. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(12);
    /** How long a "what is new?" request may take: the wait of the server and some time for the way. */
    private static final Duration POLL_TIMEOUT = Duration.ofMillis(RoomServerController.POLL_WAIT_MILLIS + 12_000);
    /** Pause before a failed request is tried again. */
    private static final long RETRY_MILLIS = 1_200;
    /** How long {@link #leave()} waits for the server to hear that this player leaves. */
    private static final long LEAVE_WAIT_MILLIS = 2_500;

    private static final int OK = 200;
    private static final int BAD_REQUEST = 400;
    private static final int REFUSED = 409;
    private static final int GONE = 410;

    /**
     * Receives what happens in the room.
     */
    public interface Listener {

        /**
         * Something happened in the room.
         *
         * @param event the event; events arrive in the order of their numbers
         */
        void event(RoomMessages.Event event);

        /**
         * The connection to the room server was lost or is back.
         *
         * @param connected {@code true} if the server can be reached again
         */
        void connection(boolean connected);

        /**
         * The room does not exist any more for this player (it was closed, or the player was away too long).
         */
        void roomGone();

        /**
         * A player of the room sent an emote during the match.
         *
         * @param seat the seat of that player
         * @param key  the short name of the emote
         */
        default void emote(int seat, String key) {
        }

        /**
         * A player of the room wrote in the game chat.
         *
         * @param seat the seat of the player
         * @param text what the player wrote, after the server judged it
         */
        default void chat(int seat, String text) {
        }
    }

    /**
     * The room server refused a request.
     */
    public static final class Refused extends Exception {

        private final String reason;

        /**
         * @param reason the reason the server gave: {@code unknown} (no such room), {@code full}, {@code started},
         *               {@code sameName}, {@code name}, {@code version}, {@code busy}
         */
        public Refused(String reason) {
            super("The room server refused: " + reason);
            this.reason = reason;
        }

        /**
         * @return the reason the server gave
         */
        public String reason() {
            return reason;
        }
    }

    private final HttpClient http;
    private final String server;
    private final String code;
    private final int seat;
    private final String token;
    private final ExecutorService sender = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "room-sender");
        thread.setDaemon(true);
        return thread;
    });
    private volatile boolean stopped;
    private Thread reader;

    private RoomClientController(HttpClient http, String server, String code, int seat, String token) {
        this.http = http;
        this.server = server;
        this.code = code;
        this.seat = seat;
        this.token = token;
    }

    /**
     * Gives the key of the visit of the player who is logged in at this computer, or an empty text for a guest. A
     * seat taken with it belongs to that profile on the server.
     */
    private static volatile java.util.function.Supplier<String> accountKey = () -> "";

    /**
     * @param key gives the key of the visit of the logged-in player, or an empty text for a guest
     */
    static void setAccountKey(java.util.function.Supplier<String> key) {
        accountKey = key;
    }

    /**
     * @return the address of the room server: {@link #DEFAULT_SERVER}, unless the Java setting
     *         {@link #SERVER_SETTING} names another one
     */
    public static String serverAddress() {
        String chosen = System.getProperty(SERVER_SETTING, "").strip();
        String address = chosen.isEmpty() ? DEFAULT_SERVER : chosen;
        return address.endsWith("/") ? address.substring(0, address.length() - 1) : address;
    }

    /**
     * Opens a new room; this player is its host.
     *
     * @param server the address of the room server
     * @param name   the name of the player
     * @return the connection to the new room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    public static RoomClientController create(String server, String name) throws IOException, Refused {
        return create(server, name, NO_COLOR);
    }

    /**
     * Opens a new room; this player is its host and wishes for a panther color.
     *
     * @param server the address of the room server
     * @param name   the name of the player
     * @param color  the RGB value of the color the player wishes for, or {@link #NO_COLOR}
     * @return the connection to the new room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    public static RoomClientController create(String server, String name, int color) throws IOException, Refused {
        return enter(server, "/create", RoomMessages.values("name", name, "color", colorText(color),
                "v", String.valueOf(RoomMessages.VERSION), "account", accountKey.get()));
    }

    /**
     * Enters a room that has not started yet.
     *
     * @param server the address of the room server
     * @param code   the code of the room
     * @param name   the name of the player
     * @return the connection to the room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused (see {@link Refused#reason()})
     */
    public static RoomClientController join(String server, String code, String name) throws IOException, Refused {
        return join(server, code, name, NO_COLOR);
    }

    /**
     * Enters a room that has not started yet, with a wish for a panther color.
     *
     * @param server the address of the room server
     * @param code   the code of the room
     * @param name   the name of the player
     * @param color  the RGB value of the color the player wishes for, or {@link #NO_COLOR}
     * @return the connection to the room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused (see {@link Refused#reason()})
     */
    public static RoomClientController join(String server, String code, String name, int color) throws IOException, Refused {
        return enter(server, "/join", RoomMessages.values("code", RoomMessages.tidyCode(code), "name", name,
                "color", colorText(color), "v", String.valueOf(RoomMessages.VERSION), "account", accountKey.get()));
    }

    /**
     * Enters a room of players who do not know each other but want the same match: the same number of players and
     * the same level. The room starts when it is full.
     *
     * @param server the address of the room server
     * @param name   the name of the player
     * @param size   how many players the match has, 2 to 4
     * @param level  the level of the match: {@code EASY}, {@code MEDIUM} or {@code HARD}
     * @return the connection to the room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused (see {@link Refused#reason()})
     */
    public static RoomClientController match(String server, String name, int size, String level) throws IOException, Refused {
        return match(server, name, size, level, NO_COLOR);
    }

    /**
     * Enters a room of players who want the same match, with a wish for a panther color.
     *
     * @param server the address of the room server
     * @param name   the name of the player
     * @param size   how many players the match has, 2 to 4
     * @param level  the level of the match: {@code EASY}, {@code MEDIUM} or {@code HARD}
     * @param color  the RGB value of the color the player wishes for, or {@link #NO_COLOR}
     * @return the connection to the room
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused (see {@link Refused#reason()})
     */
    public static RoomClientController match(String server, String name, int size, String level, int color)
            throws IOException, Refused {
        return enter(server, "/match", RoomMessages.values("name", name, "size", String.valueOf(size), "level", level,
                "color", colorText(color), "v", String.valueOf(RoomMessages.VERSION), "account", accountKey.get()));
    }

    /**
     * @return a color wish as the room server reads it: the number, or an empty text for no wish
     */
    private static String colorText(int color) {
        return color < 0 ? "" : String.valueOf(color);
    }

    /**
     * Sends a create, join or match request and builds the connection from the answer.
     */
    private static RoomClientController enter(String server, String path, Map<String, String> request)
            throws IOException, Refused {
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT).build();
        HttpResponse<String> response;
        try {
            response = post(http, server, path, request, REQUEST_TIMEOUT);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the room server", ex);
        }
        Map<String, String> answer = answerOf(response);
        if (response.statusCode() != OK) {
            throw new Refused(answer.getOrDefault("error", "unknown"));
        }
        try {
            return new RoomClientController(http, server, answer.get("code"), Integer.parseInt(answer.get("seat")),
                    answer.get("token"));
        } catch (RuntimeException ex) {
            throw new IOException("The answer of the room server cannot be read", ex);
        }
    }

    /**
     * Sends one request that is not about a seat of a room (a request about a tournament) and reads its answer.
     *
     * @param server  the address of the room server
     * @param path    the path of the request
     * @param request the named values of the request
     * @return the named values of the answer
     * @throws IOException if the server cannot be reached or the answer is not from a room server
     * @throws Refused     if the server refused
     */
    static Map<String, String> ask(String server, String path, Map<String, String> request)
            throws IOException, Refused {
        return ask(server, path, request, REQUEST_TIMEOUT);
    }

    /**
     * As {@link #ask(String, String, Map)}, for a request the server may hold for a while before it answers.
     *
     * @param server  the address of the room server
     * @param path    the path of the request
     * @param request the named values of the request
     * @param timeout how long to wait for the answer
     * @return the named values of the answer
     * @throws IOException if the server cannot be reached or the answer is not from a room server
     * @throws Refused     if the server refused
     */
    static Map<String, String> ask(String server, String path, Map<String, String> request, Duration timeout)
            throws IOException, Refused {
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT).build();
        HttpResponse<String> response;
        try {
            response = post(http, server, path, request, timeout);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the room server", ex);
        }
        Map<String, String> answer = answerOf(response);
        if (response.statusCode() != OK) {
            throw new Refused(answer.getOrDefault("error", "unknown"));
        }
        return answer;
    }

    /**
     * The connection to a room in which the server already gave this computer a seat (a game of a tournament), or
     * that this computer only watches.
     *
     * @param server the address of the room server
     * @param code   the code of the room
     * @param seat   the seat of this computer, or -1 to watch only
     * @param token  the secret of that seat, or the key of the room for a watcher
     * @return the connection; it reads what happens in the room once {@link #listen} is called
     */
    public static RoomClientController seat(String server, String code, int seat, String token) {
        HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT).build();
        return new RoomClientController(http, server, code, seat, token);
    }

    /**
     * @return the named values of an answer, or none if the answer is not from a room server (for example an error
     *         page of the network)
     */
    private static Map<String, String> answerOf(HttpResponse<String> response) throws IOException {
        try {
            Map<String, String> answer = RoomMessages.decode(response.body());
            if (response.statusCode() == OK && !answer.containsKey("code")) {
                throw new IOException("Not a room server");
            }
            return answer;
        } catch (IllegalArgumentException ex) {
            if (response.statusCode() == OK) {
                throw new IOException("Not a room server", ex);
            }
            return new LinkedHashMap<>();
        }
    }

    /**
     * @return the code of the room, e.g. {@code PX4K}
     */
    public String code() {
        return code;
    }

    /**
     * @return the seat of this player in the room; seat 0 is the host
     */
    public int seat() {
        return seat;
    }

    /**
     * Starts reading what happens in the room, from its first event.
     *
     * @param listener gets the events
     * @param runner   runs every call to the listener (for a screen: on the thread of the screen)
     */
    public synchronized void listen(Listener listener, Executor runner) {
        if (reader != null) {
            return;
        }
        reader = new Thread(() -> read(listener, runner), "room-reader");
        reader.setDaemon(true);
        reader.start();
    }

    /**
     * Asks the server again and again what is new, until the room is left or gone.
     */
    private void read(Listener listener, Executor runner) {
        int next = 0;
        // The number of the last emote this game saw; "new" until the server told the number of the newest one, so
        // emotes that were sent before this game listened are not shown.
        String emoteMark = "new";
        // The number of the last line of the game chat this game has. A game that comes back to the room is told the
        // lines the room still keeps.
        String chatMark = "-1";
        boolean connected = true;
        while (!stopped) {
            try {
                HttpResponse<String> response = post(http, server, "/poll", RoomMessages.values("code", code, "token", token,
                        "from", String.valueOf(next), "es", emoteMark, "cs", chatMark), POLL_TIMEOUT);
                if (stopped) {
                    return;
                }
                if (response.statusCode() == GONE) {
                    runner.execute(listener::roomGone);
                    return;
                }
                if (response.statusCode() != OK) {
                    throw new IOException("Unexpected answer " + response.statusCode());
                }
                // The lines that start with "!" are the emotes and the game chat; the others are the events of the
                // room.
                StringBuilder eventLines = new StringBuilder();
                List<String[]> emotes = new ArrayList<>();
                List<String[]> chatLines = new ArrayList<>();
                for (String line : response.body().split("\n")) {
                    if (line.startsWith("!c ")) {
                        String[] parts = line.split(" ");
                        if (parts.length == 4) {
                            chatLines.add(parts);
                        }
                    } else if (line.startsWith("!t ")) {
                        chatMark = line.substring(3).strip();
                    } else if (line.startsWith("!e ")) {
                        String[] parts = line.split(" ");
                        if (parts.length == 4) {
                            emotes.add(parts);
                        }
                    } else if (line.startsWith("!s ")) {
                        emoteMark = line.substring(3).strip();
                    } else if (!line.isEmpty()) {
                        eventLines.append(line).append('\n');
                    }
                }
                List<RoomMessages.Event> events = RoomMessages.parseEvents(eventLines.toString());
                if (!connected) {
                    connected = true;
                    runner.execute(() -> listener.connection(true));
                }
                for (RoomMessages.Event event : events) {
                    if (event.number() == next) {
                        next++;
                        runner.execute(() -> listener.event(event));
                    }
                }
                for (String[] emote : emotes) {
                    try {
                        int seat = Integer.parseInt(emote[2]);
                        String key = emote[3];
                        runner.execute(() -> listener.emote(seat, key));
                    } catch (NumberFormatException ignored) {
                        // A line that is no emote is left out.
                    }
                }
                for (String[] line : chatLines) {
                    try {
                        int seat = Integer.parseInt(line[2]);
                        String text = new String(java.util.Base64.getUrlDecoder().decode(line[3]),
                                java.nio.charset.StandardCharsets.UTF_8);
                        runner.execute(() -> listener.chat(seat, text));
                    } catch (IllegalArgumentException ignored) {
                        // A line that is no line of the chat is left out.
                    }
                }
            } catch (IOException | IllegalArgumentException ex) {
                if (stopped) {
                    return;
                }
                if (connected) {
                    connected = false;
                    runner.execute(() -> listener.connection(false));
                }
                pause();
            } catch (InterruptedException ex) {
                return;
            }
        }
    }

    /**
     * Sends a message to the game chat of the room and tells what the server did with it. The server judges every
     * message: one with a bad word is not delivered.
     *
     * @param text   the message
     * @param runner runs the answer, e.g. on the screen thread
     * @param then   gets an empty text when the message was delivered; otherwise why it was not:
     *               {@code chat_bad_words}, {@code chat_muted}, {@code chat_too_fast}, {@code chat_empty}, or
     *               {@code offline} when the server gave no answer; with it the time the writer may write again,
     *               in milliseconds, or 0
     */
    public void sendChat(String text, Executor runner, java.util.function.BiConsumer<String, Long> then) {
        if (stopped) {
            return;
        }
        Map<String, String> request = new LinkedHashMap<>(RoomMessages.values("code", code, "token", token, "kind",
                "chat", "t", text));
        sender.execute(() -> {
            String problem = "offline";
            long until = 0;
            try {
                HttpResponse<String> response = post(http, server, "/send", request, REQUEST_TIMEOUT);
                if (response.statusCode() == OK) {
                    problem = "";
                } else if (response.statusCode() == REFUSED || response.statusCode() == BAD_REQUEST) {
                    Map<String, String> reply = RoomMessages.decode(response.body());
                    problem = reply.getOrDefault("error", "offline");
                    try {
                        until = Long.parseLong(reply.getOrDefault("until", "0"));
                    } catch (NumberFormatException e) {
                        until = 0;
                    }
                }
            } catch (IOException | IllegalArgumentException e) {
                problem = "offline";
            } catch (InterruptedException e) {
                return;
            }
            String told = problem;
            long when = until;
            runner.execute(() -> then.accept(told, when));
        });
    }

    /**
     * Sends something to the room, after everything sent before. A failed connection is tried again until the server
     * answers; an answer that refuses the message ends it (for an action of the match this means another action took
     * its place, which the room will show).
     *
     * @param kind   {@code level}, {@code color}, {@code start}, {@code command} or {@code emote}
     * @param values the values of the message
     */
    public void send(String kind, Map<String, String> values) {
        if (stopped) {
            return;
        }
        Map<String, String> request = new LinkedHashMap<>(RoomMessages.values("code", code, "token", token, "kind", kind));
        request.putAll(values);
        sender.execute(() -> {
            while (!stopped) {
                try {
                    int status = post(http, server, "/send", request, REQUEST_TIMEOUT).statusCode();
                    if (status == OK || status == BAD_REQUEST || status == REFUSED || status == GONE) {
                        // The room server answered: it took the message or refused it.
                        return;
                    }
                    // Anything else is an answer of the network on the way (for example "server not reachable").
                    pause();
                } catch (IOException ex) {
                    pause();
                } catch (InterruptedException ex) {
                    return;
                }
            }
        });
    }

    /**
     * Leaves the room for good and stops reading it. The server is told once; this waits a short moment for that, so
     * it also works when the program is closing.
     */
    public void leave() {
        if (stopped) {
            return;
        }
        stopped = true;
        sender.shutdownNow();
        synchronized (this) {
            if (reader != null) {
                reader.interrupt();
            }
        }
        if (seat < 0) {
            // A watcher has no seat to give back.
            return;
        }
        CountDownLatch told = new CountDownLatch(1);
        Thread goodbye = new Thread(() -> {
            try {
                post(http, server, "/send", RoomMessages.values("code", code, "token", token, "kind", "leave"),
                        Duration.ofMillis(LEAVE_WAIT_MILLIS));
            } catch (IOException | InterruptedException ex) {
                // The server notices by itself that this player is gone.
            } finally {
                told.countDown();
            }
        }, "room-goodbye");
        goodbye.setDaemon(true);
        goodbye.start();
        try {
            told.await(LEAVE_WAIT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Waits before a failed request is tried again.
     */
    private void pause() {
        try {
            Thread.sleep(RETRY_MILLIS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            stopped = true;
        }
    }

    /**
     * Sends one request and waits for its answer.
     */
    private static HttpResponse<String> post(HttpClient http, String server, String path, Map<String, String> values,
                                             Duration timeout) throws IOException, InterruptedException {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(server + path)).timeout(timeout)
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                    .header("User-Agent", "PantherLudo/" + RoomMessages.VERSION)
                    .POST(HttpRequest.BodyPublishers.ofString(RoomMessages.encode(values), StandardCharsets.UTF_8)).build();
        } catch (IllegalArgumentException ex) {
            throw new IOException("The address of the room server is not valid: " + server, ex);
        }
        return http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
