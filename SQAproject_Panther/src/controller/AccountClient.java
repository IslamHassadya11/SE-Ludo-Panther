package controller;

import model.Achievements;
import model.Game;
import model.PlayedGame;
import model.PlayerAccounts;
import model.RoomMessages;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Talks to the Panther server about one player account: register, log in, log out, read the profile and report a
 * finished game. The password is sent only when registering and logging in, over the encrypted connection of the
 * server's address, and is never kept; after that only the key of the visit is sent.
 */
final class AccountClient {

    /**
     * A logged-in player: the key of the visit and the profile as the server last told it.
     *
     * @param token   the key of the visit
     * @param profile the profile
     */
    record Visit(String token, PlayerAccounts.Profile profile) {
    }

    /**
     * The server refused a request.
     */
    static final class Refused extends Exception {

        private final String reason;
        /** For a banned profile: when the ban ends, in milliseconds; 0 for a ban without an end; -1 otherwise. */
        private final long until;
        /** For a banned profile: who banned it, {@code admin}, {@code checker} or {@code leaving}. */
        private final String by;

        Refused(String reason) {
            this(reason, -1, "");
        }

        Refused(String reason, long until, String by) {
            super(reason);
            this.reason = reason;
            this.until = until;
            this.by = by;
        }

        /**
         * @return {@code true} if the server refused because the profile is banned
         */
        boolean isBan() {
            return "banned".equals(reason);
        }

        /**
         * @return when the ban ends, in milliseconds since 1970; 0 for a ban without an end
         */
        long until() {
            return until;
        }

        /**
         * @return who banned the profile: {@code admin}, {@code checker} or {@code leaving}
         */
        String by() {
            return by;
        }

        /**
         * @return why the server refused, in the words of {@link PlayerAccounts.Refusal} in small letters, or
         *         {@code no_accounts} for a server without accounts
         */
        String reason() {
            return reason;
        }
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(TIMEOUT).build();
    private final String server;

    /**
     * @param server the address of the Panther server
     */
    AccountClient(String server) {
        this.server = server.endsWith("/") ? server.substring(0, server.length() - 1) : server;
    }

    /**
     * Makes a new account and logs in.
     *
     * @param name     the name of the player
     * @param password the password; it is sent once and not kept here
     * @return the visit of the new player
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    Visit register(String name, char[] password) throws IOException, Refused {
        return visit(post("register", "name", name, "password", new String(password)));
    }

    /**
     * Logs in.
     *
     * @param name     the name of the player
     * @param password the password; it is sent once and not kept here
     * @return the visit of the player
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    Visit login(String name, char[] password) throws IOException, Refused {
        return visit(post("login", "name", name, "password", new String(password)));
    }

    /**
     * Reads the profile of a visit again.
     *
     * @param token the key of the visit
     * @return the visit with the profile as it is now
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown: the player must log in again
     */
    Visit profile(String token) throws IOException, Refused {
        return visit(post("profile", "token", token));
    }

    /**
     * Ends a visit. A server that cannot be reached forgets the visit by itself later.
     *
     * @param token the key of the visit
     */
    void logout(String token) {
        try {
            post("logout", "token", token);
        } catch (IOException | Refused e) {
            // The game forgets the key anyway.
        }
    }

    /**
     * The games of a player and the achievements they unlocked, as the server keeps them.
     *
     * @param games        the games, oldest first
     * @param achievements the achievements, in the order they were unlocked
     */
    record Played(List<PlayedGame> games, List<Achievements.Achievement> achievements) {
    }

    /**
     * Tells the server how a game ended for the player of a visit; the server keeps the game and decides the reward.
     *
     * @param token  the key of the visit
     * @param played the game as the player played it
     * @return the reward the server gave
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    PlayerAccounts.Reward reward(String token, PlayedGame played) throws IOException, Refused {
        Map<String, String> reply = post("reward", "token", token, "game", played.encode());
        return new PlayerAccounts.Reward(number(reply, "xp"), number(reply, "coins"),
                achievements(reply.getOrDefault("unlocked", "")));
    }

    /**
     * Reads the games the player of a visit played.
     *
     * @param token the key of the visit
     * @return the games and the achievements
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    Played games(String token) throws IOException, Refused {
        Map<String, String> reply = post("games", "token", token);
        List<PlayedGame> games = new ArrayList<>();
        for (String game : reply.getOrDefault("games", "").split("~")) {
            PlayedGame.decode(game).ifPresent(games::add);
        }
        List<Achievements.Achievement> unlocked = new ArrayList<>();
        for (String name : reply.getOrDefault("achievements", "").split(",")) {
            try {
                unlocked.add(Achievements.Achievement.valueOf(name));
            } catch (IllegalArgumentException e) {
                // A name this game does not know is left out.
            }
        }
        return new Played(List.copyOf(games), List.copyOf(unlocked));
    }

    /**
     * Says that the player is still there and where.
     *
     * @param token    the key of the visit
     * @param presence where the player is
     * @param level    the level of the game the player plays, or {@code null}
     * @return how many requests and how many invitations wait for the player
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    int[] ping(String token, PlayerAccounts.Presence presence, Game.Level level) throws IOException, Refused {
        Map<String, String> reply = post("ping", "token", token, "where", presence.name(), "level",
                level == null ? "" : level.name());
        return new int[]{number(reply, "requests"), number(reply, "invites"),
                reply.containsKey("chats") ? number(reply, "chats") : 0};
    }

    // ------------------------------------------------------------------ the chat with friends

    /**
     * One line of a talk with a friend.
     *
     * @param number its number in the talk; a later line has a larger number
     * @param mine   {@code true} if the player of the visit wrote it
     * @param time   when it was written, in milliseconds
     * @param text   what was written
     */
    record ChatLine(long number, boolean mine, long time, String text) {
    }

    /**
     * What the chat knows about one friend.
     *
     * @param name   the friend
     * @param unread how many lines of the friend are new
     * @param muted  {@code true} if the player muted the friend
     */
    record ChatFriend(String name, int unread, boolean muted) {
    }

    /**
     * Where the chats of the player stand.
     *
     * @param friends    every friend with the new lines and the mute
     * @param mutedUntil when the player may write again, in milliseconds; 0 if the player may write now
     */
    record ChatState(List<ChatFriend> friends, long mutedUntil) {
    }

    /**
     * Sends a message to a friend. The server judges it first.
     *
     * @param token the key of the visit
     * @param name  the friend
     * @param text  the message
     * @return the number the line got in the talk
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the two are not friends, the message has a bad word, or the player may not write now
     */
    long chatSend(String token, String name, String text) throws IOException, Refused {
        Map<String, String> reply = post("chat-send", "token", token, "name", name, "text", text);
        try {
            return Long.parseLong(reply.getOrDefault("number", "0"));
        } catch (NumberFormatException e) {
            throw new IOException("The server answered with a line the game cannot read", e);
        }
    }

    /**
     * Reads the new lines of the talk with a friend; the server then counts them as read.
     *
     * @param token the key of the visit
     * @param name  the friend
     * @param after the number of the last line the game has; 0 for the whole talk
     * @return the lines with a larger number, oldest first
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the two are not friends
     */
    List<ChatLine> chatRead(String token, String name, long after) throws IOException, Refused {
        Map<String, String> reply = post("chat-read", "token", token, "name", name, "after", Long.toString(after));
        try {
            List<ChatLine> lines = new ArrayList<>();
            for (String row : rows(reply.get("lines"))) {
                String[] parts = row.split(":", -1);
                lines.add(new ChatLine(Long.parseLong(parts[0]), "1".equals(parts[1]), Long.parseLong(parts[2]),
                        new String(java.util.Base64.getUrlDecoder().decode(parts[3]), StandardCharsets.UTF_8)));
            }
            return lines;
        } catch (RuntimeException e) {
            throw new IOException("The server answered with a talk the game cannot read", e);
        }
    }

    /**
     * Mutes a friend in the chat, or takes the mute off.
     *
     * @param token the key of the visit
     * @param name  the friend
     * @param on    {@code true} to mute
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the two are not friends
     */
    void chatMute(String token, String name, boolean on) throws IOException, Refused {
        post("chat-mute", "token", token, "name", name, "on", on ? "1" : "0");
    }

    /**
     * Reads where the chats of the player stand.
     *
     * @param token the key of the visit
     * @return every friend with the new lines and the mute, and until when the player may not write
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    ChatState chatState(String token) throws IOException, Refused {
        Map<String, String> reply = post("chat-state", "token", token);
        try {
            List<ChatFriend> friends = new ArrayList<>();
            for (String row : rows(reply.get("friends"))) {
                String[] parts = row.split(":", -1);
                friends.add(new ChatFriend(parts[0], Integer.parseInt(parts[1]), "1".equals(parts[2])));
            }
            return new ChatState(friends, Long.parseLong(reply.getOrDefault("until", "0")));
        } catch (RuntimeException e) {
            throw new IOException("The server answered with chats the game cannot read", e);
        }
    }

    /**
     * Reads the friends of the player, the requests and the invitations.
     *
     * @param token the key of the visit
     * @return what the friends page shows
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    PlayerAccounts.Friends friends(String token) throws IOException, Refused {
        Map<String, String> reply = post("friends", "token", token);
        try {
            List<PlayerAccounts.Friend> friends = new ArrayList<>();
            for (String row : rows(reply.get("friends"))) {
                String[] parts = row.split(":", -1);
                friends.add(new PlayerAccounts.Friend(parts[0], Integer.parseInt(parts[1], 16),
                        PlayerAccounts.Presence.valueOf(parts[2]),
                        parts[3].isEmpty() ? null : Game.Level.valueOf(parts[3])));
            }
            List<PlayerAccounts.Invite> invites = new ArrayList<>();
            for (String row : rows(reply.get("invites"))) {
                String[] parts = row.split(":", -1);
                invites.add(new PlayerAccounts.Invite(parts[0], Integer.parseInt(parts[1], 16), parts[2],
                        parts[3].isEmpty() ? null : Game.Level.valueOf(parts[3]), Integer.parseInt(parts[4]),
                        Integer.parseInt(parts[5])));
            }
            return new PlayerAccounts.Friends(friends, rows(reply.get("requests")), invites);
        } catch (RuntimeException e) {
            throw new IOException("The server answered with friends the game cannot read", e);
        }
    }

    private static List<String> rows(String text) {
        return text == null || text.isEmpty() ? List.of() : List.of(text.split(","));
    }

    /**
     * Asks another player to be a friend.
     *
     * @param token the key of the visit
     * @param name  the name of the other player
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void askFriend(String token, String name) throws IOException, Refused {
        post("ask", "token", token, "name", name);
    }

    /**
     * Answers a request to be friends.
     *
     * @param token  the key of the visit
     * @param name   the name of the player who asked
     * @param accept {@code true} to become friends
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void answerFriend(String token, String name, boolean accept) throws IOException, Refused {
        post("answer", "token", token, "name", name, "accept", accept ? "1" : "0");
    }

    /**
     * Invites a friend to an online room.
     *
     * @param token  the key of the visit
     * @param invite the invitation; its sender and color are not sent, the server knows them
     * @param friend the name of the friend
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void invite(String token, String friend, PlayerAccounts.Invite invite) throws IOException, Refused {
        post("invite", "token", token, "name", friend, "code", invite.code(), "level",
                invite.level() == null ? "" : invite.level().name(), "players", Integer.toString(invite.players()),
                "size", Integer.toString(invite.size()));
    }

    /**
     * Takes an invitation away.
     *
     * @param token the key of the visit
     * @param from  the name of the friend who invited
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void dropInvite(String token, String from) throws IOException, Refused {
        post("uninvite", "token", token, "from", from);
    }

    /**
     * Changes the color of the player's panther.
     *
     * @param token the key of the visit
     * @param rgb   the new color
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void recolor(String token, int rgb) throws IOException, Refused {
        post("color", "token", token, "color", String.format("%06X", rgb & 0xFFFFFF));
    }

    /**
     * Changes the panther picture of the player's profile.
     *
     * @param token   the key of the visit
     * @param picture the new picture
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void repicture(String token, PlayerAccounts.Picture picture) throws IOException, Refused {
        repicture(token, picture, "");
    }

    /**
     * Changes the panther picture of the player's profile; a picture only the admin can pick needs the key of the
     * admin's visit as well.
     *
     * @param token   the key of the visit
     * @param picture the new picture
     * @param admin   the key of the visit of the admin, or an empty text
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused: for a picture of the admin without the admin's visit, too
     */
    void repicture(String token, PlayerAccounts.Picture picture, String admin) throws IOException, Refused {
        post("picture", "token", token, "picture", picture.name(), "admin", admin == null ? "" : admin);
    }

    /**
     * Changes the password of the player.
     *
     * @param token   the key of the visit
     * @param current the password of now; sent once and not kept here
     * @param next    the new password; sent once and not kept here
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void changePassword(String token, char[] current, char[] next) throws IOException, Refused {
        post("password", "token", token, "password", new String(current), "next", new String(next));
    }

    /**
     * Tells the server that the player finished the daily challenge of today.
     *
     * @param token the key of the visit
     * @param rolls the rolls the try took
     * @return the coins the server gave for it
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    int challengeDone(String token, int rolls) throws IOException, Refused {
        return number(post("challenge", "token", token, "rolls", Integer.toString(rolls)), "coins");
    }

    /**
     * Reads the daily challenge of today or yesterday as the server knows it.
     *
     * @param token    the key of the visit of the player who asks, or {@code null} for a guest
     * @param daysBack 0 for today, 1 for yesterday
     * @return the best tries of that day, and what the player who asks did
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server has no accounts
     */
    PlayerAccounts.ChallengeDay challengeDay(String token, int daysBack) throws IOException, Refused {
        Map<String, String> reply = post("challenges", "token", token == null ? "" : token, "back",
                Integer.toString(daysBack));
        try {
            List<PlayerAccounts.ChallengeRow> best = new ArrayList<>();
            for (String row : rows(reply.get("best"))) {
                String[] parts = row.split(":", -1);
                best.add(new PlayerAccounts.ChallengeRow(parts[0], Integer.parseInt(parts[1], 16),
                        Integer.parseInt(parts[2])));
            }
            List<Boolean> week = new ArrayList<>();
            for (char done : reply.getOrDefault("week", "").toCharArray()) {
                week.add(done == '1');
            }
            return new PlayerAccounts.ChallengeDay(best, number(reply, "mine"), number(reply, "streak"), week);
        } catch (RuntimeException e) {
            throw new IOException("The server answered with a challenge the game cannot read", e);
        }
    }

    /**
     * Buys a thing of the shop with the coins of the player.
     *
     * @param token the key of the visit
     * @param item  the short name of the thing
     * @return the visit with the profile after the purchase
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    Visit buy(String token, String item) throws IOException, Refused {
        return visit(post("buy", "token", token, "item", item));
    }

    /**
     * Puts a thing the player owns in use, or takes it out of use.
     *
     * @param token the key of the visit
     * @param item  the short name of the thing
     * @param on    {@code true} to put it in use
     * @return the visit with the profile after the change
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    Visit use(String token, String item, boolean on) throws IOException, Refused {
        return visit(post("use", "token", token, "item", item, "on", on ? "1" : "0"));
    }

    /**
     * Reads the online leaderboard.
     *
     * @param most how many rows at most
     * @return the players with the most experience points, the first one on top
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server has no accounts
     */
    List<PlayerAccounts.Standing> leaderboard(int most) throws IOException, Refused {
        return leaderboard(null, PlayerAccounts.Board.EVERYBODY, PlayerAccounts.Period.ALL, most);
    }

    /**
     * Reads the online leaderboard of everybody or of the friends of a player, for a week, a month, a year or all
     * time.
     *
     * @param token  the key of the visit of the player who asks, or {@code null} for a guest
     * @param board  which players to list
     * @param period the time that counts
     * @param most   how many rows at most
     * @return the players, the one with the most experience points on top
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server has no accounts
     */
    List<PlayerAccounts.Standing> leaderboard(String token, PlayerAccounts.Board board,
                                              PlayerAccounts.Period period, int most) throws IOException, Refused {
        return leaderboard(token, board, period, most, true);
    }

    /**
     * Asks for a leaderboard with or without the additional game modes.
     *
     * @param token      the visit, or {@code null} for a guest
     * @param board      which players to list
     * @param period     the time that counts
     * @param most       how many rows at most
     * @param additional {@code false} to count only the classic games
     * @return the players, best first
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server has no accounts
     */
    List<PlayerAccounts.Standing> leaderboard(String token, PlayerAccounts.Board board,
                                              PlayerAccounts.Period period, int most, boolean additional)
            throws IOException, Refused {
        Map<String, String> reply = post("leaderboard", "most", Integer.toString(most), "board", board.name(),
                "period", period.name(), "modes", additional ? "all" : "classic", "token", token == null ? "" : token);
        try {
            List<PlayerAccounts.Standing> standings = new ArrayList<>();
            for (String row : rows(reply.get("rows"))) {
                String[] parts = row.split(":", -1);
                standings.add(new PlayerAccounts.Standing(parts[0], Integer.parseInt(parts[1], 16),
                        Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
            }
            return List.copyOf(standings);
        } catch (RuntimeException e) {
            throw new IOException("The server answered with a leaderboard the game cannot read", e);
        }
    }

    private static Set<Achievements.Achievement> achievements(String names) {
        Set<Achievements.Achievement> set = EnumSet.noneOf(Achievements.Achievement.class);
        for (String name : names.split(",")) {
            try {
                set.add(Achievements.Achievement.valueOf(name));
            } catch (IllegalArgumentException e) {
                // A name this game does not know is left out.
            }
        }
        return set;
    }

    private static int number(Map<String, String> reply, String name) throws IOException {
        try {
            return Integer.parseInt(reply.getOrDefault(name, ""));
        } catch (NumberFormatException e) {
            throw new IOException("The server answered without " + name);
        }
    }

    private static PlayerAccounts.Picture picture(String name) {
        try {
            return name == null ? PlayerAccounts.Picture.PANTHER : PlayerAccounts.Picture.valueOf(name);
        } catch (IllegalArgumentException e) {
            // A picture this game does not know: the panther of the game.
            return PlayerAccounts.Picture.PANTHER;
        }
    }

    private static Visit visit(Map<String, String> reply) throws IOException {
        try {
            String friends = reply.getOrDefault("friends", "");
            return new Visit(reply.get("token"), new PlayerAccounts.Profile(reply.get("name"), number(reply, "xp"),
                    number(reply, "coins"), number(reply, "games"), number(reply, "wins"),
                    LocalDate.parse(reply.getOrDefault("joined", "")),
                    friends.isEmpty() ? List.of() : List.of(friends.split(",")),
                    Integer.parseInt(reply.getOrDefault("color", "3D9BFF"), 16), rows(reply.get("owned")),
                    rows(reply.get("using")), picture(reply.get("picture"))));
        } catch (RuntimeException e) {
            throw new IOException("The server answered with a profile the game cannot read", e);
        }
    }

    /**
     * Two numbers of the server for the system report of the admin.
     *
     * @return how many profiles are registered, and how many requests ended in an unexpected error since the server
     *         started
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server keeps no profiles
     */
    int[] stats() throws IOException, Refused {
        Map<String, String> reply = post("stats");
        try {
            return new int[]{Integer.parseInt(reply.get("profiles")), Integer.parseInt(reply.get("problems"))};
        } catch (NumberFormatException e) {
            throw new IOException("The server answered with numbers the game cannot read", e);
        }
    }

    /**
     * Asks the server to keep a board and give a short share code for it.
     *
     * @param shareCode the share code of the board
     * @return the short code of six signs
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server keeps no boards, or the text is not a share code of a board
     */
    String shortBoardCode(String shareCode) throws IOException, Refused {
        return post("board-put", "code", shareCode).getOrDefault("short", "");
    }

    /**
     * Asks the server for the board of a short share code.
     *
     * @param shortCode the short code
     * @return the share code of the board
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server does not know the code
     */
    String boardOfShortCode(String shortCode) throws IOException, Refused {
        return post("board-get", "short", shortCode).getOrDefault("code", "");
    }

    private Map<String, String> post(String what, String... namesAndValues) throws IOException, Refused {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(server + "/account/" + what)).timeout(TIMEOUT)
                    .header("Content-Type", "application/x-www-form-urlencoded; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(RoomMessages.encode(values), StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException e) {
            throw new IOException("The address of the server is not an address", e);
        }
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted", e);
        }
        Map<String, String> reply = RoomMessages.decode(response.body());
        if (response.statusCode() != 200) {
            String reason = reply.getOrDefault("error", "unknown").toLowerCase(Locale.ROOT);
            long until = -1;
            try {
                until = Long.parseLong(reply.getOrDefault("until", "-1"));
            } catch (NumberFormatException e) {
                until = -1;
            }
            throw new Refused(reason, until, reply.getOrDefault("by", ""));
        }
        return reply;
    }

    // ------------------------------------------------------------------ reports and the admin inbox

    /**
     * One report or one case of the checker, as the admin inbox gets it from the server.
     *
     * @param item        the case
     * @param bannedUntil when the ban of its player ends, in milliseconds; 0 for a ban without an end; -1 if the
     *                    player is not banned now
     * @param bannedBy    who banned: {@code admin}, {@code checker} or {@code leaving}; empty if not banned
     * @param color       the color of the panther of its player as RGB, or -1 if the player has no profile
     */
    record InboxItem(model.Moderation.Case item, long bannedUntil, String bannedBy, int color) {
    }

    /**
     * Sends a report of a player.
     *
     * @param token  the key of the visit of the sender, or an empty text for a guest
     * @param name   the name the sender plays with
     * @param about  the name of the reported player
     * @param reason why
     * @param words  what the sender wrote; may be empty
     * @param code   the code of the room it happened in
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused the report
     */
    void report(String token, String name, String about, model.Moderation.Reason reason, String words, String code)
            throws IOException, Refused {
        post("report", "token", token == null ? "" : token, "name", name, "about", about, "reason", reason.name(),
                "words", words, "code", code == null ? "" : code);
    }

    /**
     * Sends a report of a bug.
     *
     * @param token   the key of the visit of the sender, or an empty text for a guest
     * @param words   what went wrong
     * @param info    what the game adds by itself: its version, the screen, the window, the mode and the language
     * @param picture the picture of the game window as JPEG bytes, or {@code null} for none
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused the report
     */
    void bug(String token, String words, String info, byte[] picture) throws IOException, Refused {
        post("bug", "token", token == null ? "" : token, "words", words, "info", info, "picture",
                picture == null ? "" : java.util.Base64.getEncoder().encodeToString(picture));
    }

    /**
     * Logs the admin in at the server, for the admin inbox.
     *
     * @param name     the username of the admin
     * @param password the password; sent once
     * @return the key of the visit of the admin
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server does not know this admin
     */
    String adminLogin(String name, char[] password) throws IOException, Refused {
        return post("admin-login", "name", name, "password", new String(password)).getOrDefault("token", "");
    }

    /**
     * @param token the key of the visit of the admin
     * @return the reports and the cases of the checker, the newest first
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    List<InboxItem> adminInbox(String token) throws IOException, Refused {
        Map<String, String> reply = post("admin-inbox", "token", token);
        List<InboxItem> items = new ArrayList<>();
        try {
            for (String line : reply.getOrDefault("cases", "").split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                Map<String, String> v = RoomMessages.decode(line);
                model.Moderation.Case item = new model.Moderation.Case(Integer.parseInt(v.get("id")),
                        model.Moderation.Kind.valueOf(v.get("kind")), Long.parseLong(v.get("time")),
                        v.getOrDefault("from", ""), v.getOrDefault("about", ""),
                        model.Moderation.Reason.valueOf(v.get("reason")), v.getOrDefault("words", ""),
                        Double.parseDouble(v.getOrDefault("sure", "0")), v.getOrDefault("room", ""),
                        "1".equals(v.get("log")), "1".equals(v.get("pic")),
                        model.Moderation.State.valueOf(v.get("state")));
                String until = v.getOrDefault("until", "");
                String color = v.getOrDefault("color", "");
                items.add(new InboxItem(item, until.isEmpty() ? -1 : Long.parseLong(until), v.getOrDefault("by", ""),
                        color.isEmpty() ? -1 : Integer.parseInt(color, 16)));
            }
        } catch (RuntimeException e) {
            throw new IOException("The server answered with an inbox the game cannot read", e);
        }
        return items;
    }

    /**
     * The admin decides about a case.
     *
     * @param token the key of the visit of the admin
     * @param id    the number of the case
     * @param what  {@code ban}, {@code lift} or {@code dismiss}
     * @param days  for a ban: how many days, 0 for a ban without an end
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void adminAct(String token, int id, String what, int days) throws IOException, Refused {
        post("admin-act", "token", token, "id", Integer.toString(id), "do", what, "days", Integer.toString(days));
    }

    /**
     * @param token the key of the visit of the admin
     * @param id    the number of a case
     * @return the moves of the game that are kept with the case, as the text of a game log
     * @throws IOException if the server cannot be reached
     * @throws Refused     if no log is kept with it
     */
    String adminLog(String token, int id) throws IOException, Refused {
        return post("admin-log", "token", token, "id", Integer.toString(id)).getOrDefault("log", "");
    }

    /**
     * @param token the key of the visit of the admin
     * @param id    the number of a case
     * @return the picture that is kept with the case, as JPEG bytes
     * @throws IOException if the server cannot be reached
     * @throws Refused     if no picture is kept with it
     */
    byte[] adminPicture(String token, int id) throws IOException, Refused {
        try {
            return java.util.Base64.getDecoder().decode(post("admin-picture", "token", token, "id",
                    Integer.toString(id)).getOrDefault("picture", ""));
        } catch (IllegalArgumentException e) {
            throw new IOException("The server answered with a picture the game cannot read", e);
        }
    }

    /**
     * A recording the server keeps for the logged-in player.
     *
     * @param name  the name the server gave it
     * @param facts what the list of the recordings shows about it
     */
    record KeptReplay(String name, Map<String, String> facts) {
    }

    /**
     * What the server keeps of the recordings of a player.
     *
     * @param replays the recordings, the newest first
     * @param most    how many the server keeps at most for one player
     */
    record KeptReplays(List<KeptReplay> replays, int most) {
    }

    /**
     * Keeps a recording on the server for the logged-in player.
     *
     * @param token  the key of the visit
     * @param facts  what the list shows about it
     * @param packed the replay, as {@link model.Replay#pack()} writes it
     * @return the name the server gave the recording
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server keeps as many as it may for this player, or the key is unknown
     */
    String replayPut(String token, Map<String, String> facts, String packed) throws IOException, Refused {
        return post("replay-put", "token", token, "facts", RoomMessages.encode(facts), "replay", packed)
                .getOrDefault("name", "");
    }

    /**
     * @param token the key of the visit
     * @return the recordings the server keeps for the logged-in player
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    KeptReplays replayList(String token) throws IOException, Refused {
        Map<String, String> reply = post("replay-list", "token", token);
        List<KeptReplay> all = new ArrayList<>();
        for (String line : reply.getOrDefault("replays", "").split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0) {
                all.add(new KeptReplay(line.substring(0, tab), RoomMessages.decode(line.substring(tab + 1))));
            }
        }
        int most;
        try {
            most = Integer.parseInt(reply.getOrDefault("most", "5"));
        } catch (NumberFormatException e) {
            most = 5;
        }
        return new KeptReplays(all, most);
    }

    /**
     * @param token the key of the visit
     * @param name  the name of a recording of the logged-in player
     * @return the packed replay
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the player has no such recording
     */
    String replayGet(String token, String name) throws IOException, Refused {
        return post("replay-get", "token", token, "name", name).getOrDefault("replay", "");
    }

    /**
     * Takes a recording of the logged-in player off the server.
     *
     * @param token the key of the visit
     * @param name  the name of the recording
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    void replayDrop(String token, String name) throws IOException, Refused {
        post("replay-drop", "token", token, "name", name);
    }

    /**
     * A profile as the Players page of the admin lists it.
     *
     * @param name        the name of the profile
     * @param color       the color of its panther, as RGB
     * @param level       its level
     * @param games       how many games gave it a reward
     * @param wins        how many of them it won
     * @param coins       its coins
     * @param joined      the day it was made, as year-month-day
     * @param presence    where the player is now
     * @param reports     how many reports of players are about it
     * @param left        how many games it left before they were over
     * @param bannedUntil the end of its ban in milliseconds since 1970, 0 for a ban without an end, -1 for no ban
     * @param bannedBy    who banned it: admin, checker or leaving
     * @param bannedSince when its ban started, in milliseconds since 1970
     */
    record ManagedPlayer(String name, int color, int level, int games, int wins, int coins, String joined,
                         PlayerAccounts.Presence presence, int reports, int left, long bannedUntil, String bannedBy,
                         long bannedSince) {
    }

    /**
     * What the admin sees of one player: the reports and cases about them, and their last games.
     *
     * @param history the reports and cases, the newest first; each with time, kind, reason, from, words and state
     * @param games   the last games, the newest first; each with day, level, place, players, seconds and computer
     * @param played  how many games the player played in all
     */
    record PlayerFile(List<Map<String, String>> history, List<Map<String, String>> games, int played) {
    }

    /**
     * @param token the key of the visit of the admin
     * @return every profile, by name
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the key is unknown
     */
    List<ManagedPlayer> adminPlayers(String token) throws IOException, Refused {
        List<ManagedPlayer> all = new ArrayList<>();
        try {
            for (Map<String, String> v : lines(post("admin-players", "token", token).getOrDefault("players", ""))) {
                String until = v.getOrDefault("until", "");
                all.add(new ManagedPlayer(v.get("name"), Integer.parseInt(v.get("color")),
                        Integer.parseInt(v.get("level")), Integer.parseInt(v.get("games")),
                        Integer.parseInt(v.get("wins")), Integer.parseInt(v.get("coins")), v.getOrDefault("joined", ""),
                        PlayerAccounts.Presence.valueOf(v.get("presence")), Integer.parseInt(v.get("reports")),
                        Integer.parseInt(v.get("left")), until.isEmpty() ? -1 : Long.parseLong(until),
                        v.getOrDefault("by", ""), Long.parseLong(v.getOrDefault("since", "0").isEmpty() ? "0"
                        : v.getOrDefault("since", "0"))));
            }
        } catch (RuntimeException e) {
            throw new IOException("The server answered with players the game cannot read", e);
        }
        return all;
    }

    private static List<Map<String, String>> lines(String text) {
        List<Map<String, String>> all = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (!line.isBlank()) {
                all.add(RoomMessages.decode(line));
            }
        }
        return all;
    }

    /**
     * @param token the key of the visit of the admin
     * @param name  the name of a profile
     * @return the reports and cases about that player, and their last games
     * @throws IOException if the server cannot be reached
     * @throws Refused     if there is no such profile
     */
    PlayerFile adminPlayer(String token, String name) throws IOException, Refused {
        Map<String, String> reply = post("admin-player", "token", token, "name", name);
        int played;
        try {
            played = Integer.parseInt(reply.getOrDefault("count", "0"));
        } catch (NumberFormatException e) {
            played = 0;
        }
        return new PlayerFile(lines(reply.getOrDefault("history", "")), lines(reply.getOrDefault("games", "")),
                played);
    }

    /**
     * The admin bans a player.
     *
     * @param token the key of the visit of the admin
     * @param name  the name of the profile
     * @param days  how many days, 0 for a ban without an end
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    /**
     * The admin sets the panther coins of a profile.
     *
     * @param token the visit of the admin
     * @param name  the name of the profile
     * @param coins the new number of coins
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refuses
     */
    void adminCoins(String token, String name, int coins) throws IOException, Refused {
        post("admin-coins", "token", token, "name", name, "coins", Integer.toString(coins));
    }

    void adminBan(String token, String name, int days) throws IOException, Refused {
        post("admin-ban", "token", token, "name", name, "days", Integer.toString(days));
    }

    /**
     * The admin lifts the ban of a player.
     *
     * @param token the key of the visit of the admin
     * @param name  the name of the profile
     * @throws IOException if the server cannot be reached
     * @throws Refused     if the server refused
     */
    void adminLift(String token, String name) throws IOException, Refused {
        post("admin-lift", "token", token, "name", name);
    }
}
