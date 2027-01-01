package controller;

import model.Game;
import model.RoomMessages;
import model.Tournament;

import java.io.IOException;
import java.util.Map;

/**
 * Talks to the room server about an online tournament: create one, join it, ask where it stands, start it, sit down
 * in the game that is ready for this player, watch a game that is being played, and leave. Every call waits for the
 * answer, so it is made away from the screen thread.
 */
final class TournamentClient {

    /**
     * The place of this computer in a tournament.
     *
     * @param server the address of the room server
     * @param code   the code of the tournament
     * @param me     the number of the player at this computer
     * @param token  the secret this computer shows with every request
     */
    record Place(String server, String code, int me, String token) {
    }

    /**
     * A game of the tournament that is being played, as a player who does not play in it can watch it.
     *
     * @param bout    the number of the game
     * @param room    the code of its room
     * @param key     the key to watch that room with; empty for a player of the game
     * @param started {@code true} if the game in that room has started
     * @param events  how many things happened in that room so far, for a watcher who comes in later
     */
    record Running(int bout, String room, String key, boolean started, int events) {
    }

    /**
     * Where a tournament stands, as the server told one of its players.
     *
     * @param bracket     the bracket
     * @param bout        the number of the game the player who asked plays in now, or -1
     * @param room        the code of the room of that game, or an empty text
     * @param mine        {@code true} if the player who asked plays in a game now
     * @param in          {@code true} if that player sat down in the room already
     * @param started     {@code true} if the game in that room has started
     * @param secondsLeft how long the player may still take to enter that game
     * @param games       every game that is being played
     */
    record State(Tournament.Snapshot bracket, int bout, String room, boolean mine, boolean in, boolean started,
                 int secondsLeft, java.util.List<Running> games) {

        /**
         * @return the games the player who asked can watch: the ones being played in which the player does not play
         */
        java.util.List<Running> watchable() {
            return games.stream().filter(game -> !game.key().isEmpty()).toList();
        }
    }

    /**
     * A new place together with the tournament as it stood when the place was given.
     *
     * @param place the place
     * @param state the tournament
     */
    record Entered(Place place, State state) {
    }

    private TournamentClient() {
    }

    /**
     * Opens a new tournament with this player as its host.
     *
     * @param server  the address of the room server
     * @param name    the name of the player
     * @param color   the color of the panther, as RGB
     * @param level   the level of all games
     * @param account the key of the visit of a logged-in player, or an empty text
     * @return the place of the player and the new tournament
     * @throws IOException                    if the server cannot be reached
     * @throws RoomClientController.Refused   if the server refused
     */
    static Entered create(String server, String name, int color, Game.Level level, String account)
            throws IOException, RoomClientController.Refused {
        return entered(server, RoomClientController.ask(server, "/tournament/create", RoomMessages.values(
                "v", String.valueOf(RoomMessages.VERSION), "name", name, "color", String.valueOf(color & 0xFFFFFF),
                "level", level.name(), "account", account == null ? "" : account)));
    }

    /**
     * Joins a tournament whose players are still coming in.
     *
     * @param server  the address of the room server
     * @param code    the code of the tournament
     * @param name    the name of the player
     * @param color   the color of the panther, as RGB
     * @param account the key of the visit of a logged-in player, or an empty text
     * @return the place of the player and the tournament
     * @throws IOException                    if the server cannot be reached
     * @throws RoomClientController.Refused   if the server refused
     */
    static Entered join(String server, String code, String name, int color, String account)
            throws IOException, RoomClientController.Refused {
        return entered(server, RoomClientController.ask(server, "/tournament/join", RoomMessages.values(
                "v", String.valueOf(RoomMessages.VERSION), "code", RoomMessages.tidyCode(code), "name", name,
                "color", String.valueOf(color & 0xFFFFFF), "account", account == null ? "" : account)));
    }

    private static Entered entered(String server, Map<String, String> answer) throws IOException {
        try {
            Place place = new Place(server, answer.get("code"), Integer.parseInt(answer.get("me")),
                    answer.get("token"));
            return new Entered(place, stateOf(answer));
        } catch (RuntimeException ex) {
            throw new IOException("The answer of the room server cannot be read", ex);
        }
    }

    /**
     * @param place the place of this computer
     * @return where the tournament stands now
     * @throws IOException                    if the server cannot be reached
     * @throws RoomClientController.Refused   if the tournament is gone or this player left it
     */
    static State state(Place place) throws IOException, RoomClientController.Refused {
        return stateOf(RoomClientController.ask(place.server(), "/tournament/state", own(place)));
    }

    /**
     * The host starts the tournament.
     *
     * @param place the place of this computer
     * @return the tournament after the start
     * @throws IOException                    if the server cannot be reached
     * @throws RoomClientController.Refused   if the server refused: not the host, or fewer than two players
     */
    static State start(Place place) throws IOException, RoomClientController.Refused {
        return stateOf(RoomClientController.ask(place.server(), "/tournament/start", own(place)));
    }

    /**
     * Sits down in the game that is ready for this player.
     *
     * @param place the place of this computer
     * @return the connection to the room of the game
     * @throws IOException                    if the server cannot be reached
     * @throws RoomClientController.Refused   if no game is ready for this player
     */
    static RoomClientController play(Place place) throws IOException, RoomClientController.Refused {
        Map<String, String> answer = RoomClientController.ask(place.server(), "/tournament/play", own(place));
        try {
            return RoomClientController.seat(place.server(), answer.get("code"),
                    Integer.parseInt(answer.get("seat")), answer.get("token"));
        } catch (RuntimeException ex) {
            throw new IOException("The answer of the room server cannot be read", ex);
        }
    }

    /**
     * @param place the place of this computer
     * @param game  a game being played in which this player does not play
     * @return the connection that reads the room of that game without a seat
     */
    static RoomClientController watch(Place place, Running game) {
        return RoomClientController.seat(place.server(), game.room(), -1, game.key());
    }

    /**
     * Leaves the tournament.
     *
     * @param place the place of this computer
     */
    static void leave(Place place) {
        try {
            RoomClientController.ask(place.server(), "/tournament/leave", own(place));
        } catch (IOException | RoomClientController.Refused ex) {
            // The server notices by itself that this player is gone.
        }
    }

    private static Map<String, String> own(Place place) {
        return RoomMessages.values("code", place.code(), "token", place.token());
    }

    private static State stateOf(Map<String, String> answer) throws IOException {
        Tournament.Snapshot bracket = Tournament.Snapshot.decode(answer.getOrDefault("t", ""))
                .orElseThrow(() -> new IOException("The answer of the room server cannot be read"));
        try {
            java.util.List<Running> games = new java.util.ArrayList<>();
            String told = answer.getOrDefault("games", "");
            for (String one : told.isEmpty() ? new String[0] : told.split(",")) {
                String[] fields = one.split(":", -1);
                games.add(new Running(Integer.parseInt(fields[0]), fields[1], fields[2], "1".equals(fields[3]),
                        Integer.parseInt(fields[4])));
            }
            return new State(bracket, Integer.parseInt(answer.getOrDefault("bout", "-1")),
                    answer.getOrDefault("room", ""), "1".equals(answer.get("mine")), "1".equals(answer.get("in")),
                    "1".equals(answer.get("started")), Integer.parseInt(answer.getOrDefault("left", "0")),
                    java.util.List.copyOf(games));
        } catch (RuntimeException ex) {
            throw new IOException("The answer of the room server cannot be read", ex);
        }
    }
}
