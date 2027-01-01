package model;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The messages between the game and the room server of an online match. Both sides use this class, so they always
 * agree on the format.
 * <ul>
 *     <li>A request and a reply are a list of named values, written like a web form
 *         ({@code name=value&name=value}, UTF-8).</li>
 *     <li>What happens in a room is a numbered list of {@link Event events}. The server writes one event per line;
 *         every computer in the room reads the same lines in the same order.</li>
 * </ul>
 * Only the standard library of Java is used, as in the rest of the game.
 */
public final class RoomMessages {

    /**
     * The version of these messages. A game and a room server with different versions do not play together, because
     * they could disagree about the rules. Version 4: the questions of a room also carry their Spanish texts.
     */
    public static final int VERSION = 4;

    /** The most players in one room, as in a match at one computer (FR-09). */
    public static final int MAX_PLAYERS = 4;
    /** The fewest players a match needs (FR-09). */
    public static final int MIN_PLAYERS = 2;
    /** Length of a room code. */
    public static final int CODE_LENGTH = 4;
    /** The letters and digits of a room code; without 0, O, 1, I and L, which are easy to mix up. */
    public static final String CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /**
     * Only static helpers; no objects of this class are created.
     */
    private RoomMessages() {
    }

    /**
     * What can happen in a room.
     */
    public enum Type {
        /** A player joined the room. Data: {@code name}, and {@code color} if the player wished for one. */
        JOINED,
        /** A player left the room for good (pressed Leave, or closed the game). */
        LEFT,
        /** The connection of a player is lost; the player may still return. */
        AWAY,
        /** A player whose connection was lost is back. */
        BACK,
        /** The host chose the level of the match. Data: {@code level}. */
        LEVEL,
        /** A player wishes for a panther color. Data: {@code color}, the RGB value as a number. */
        COLOR,
        /**
         * The match started. Data: {@code seed}, {@code level}, {@code players}, {@code colors} (the color wishes),
         * {@code away}, {@code questions}.
         */
        START,
        /** An action in the match. Data: {@code c} (the action), {@code n} (its number), {@code salt}. */
        COMMAND,
        /** The room was closed (the host left before the match started). */
        CLOSED,
        /** After a match: the player of this seat wants a rematch. */
        READY,
        /**
         * A rematch begins: the room is before a match again, with the players who wanted the rematch. Data:
         * {@code seats} (their seats, with commas between them).
         */
        REMATCH,
        /**
         * Before a match: a player says whether a phone is the controller. Data: {@code on}, 1 with a connected
         * phone and 0 at the computer.
         */
        PAD
    }

    /** After a match, how long the players have to say that they want a rematch, in seconds. */
    public static final int REMATCH_SECONDS = 20;

    /**
     * One thing that happened in a room.
     *
     * @param number the number of the event in the room, from 0
     * @param type   what happened
     * @param seat   the seat (0–3) of the player it is about, or -1
     * @param data   the named values of the event
     */
    public record Event(int number, Type type, int seat, Map<String, String> data) {

        /**
         * Makes the values unmodifiable.
         */
        public Event {
            data = Map.copyOf(data);
        }

        /**
         * @param name the name of a value
         * @return the value, or an empty text if the event does not have it
         */
        public String get(String name) {
            return data.getOrDefault(name, "");
        }

        /**
         * @return the event as one line of text
         */
        public String toLine() {
            return number + "\t" + type.name() + "\t" + seat + "\t" + encode(data);
        }

        /**
         * @param line a line written by {@link #toLine()}
         * @return the event
         * @throws IllegalArgumentException if the line is not an event
         */
        public static Event parse(String line) {
            // An event without values ends with its seat; the empty last part may have been cut off on the way.
            String[] parts = line.split("\t", -1);
            if (parts.length != 3 && parts.length != 4) {
                throw new IllegalArgumentException("Not an event: " + line);
            }
            return new Event(Integer.parseInt(parts[0]), Type.valueOf(parts[1]), Integer.parseInt(parts[2]),
                    decode(parts.length == 4 ? parts[3] : ""));
        }
    }

    /**
     * @param values named values
     * @return the values as one line, written like a web form
     */
    public static String encode(Map<String, String> values) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> value : values.entrySet()) {
            if (text.length() > 0) {
                text.append('&');
            }
            text.append(URLEncoder.encode(value.getKey(), StandardCharsets.UTF_8)).append('=')
                    .append(URLEncoder.encode(value.getValue(), StandardCharsets.UTF_8));
        }
        return text.toString();
    }

    /**
     * @param text a line written by {@link #encode}
     * @return the named values, in the order they were written
     */
    public static Map<String, String> decode(String text) {
        Map<String, String> values = new LinkedHashMap<>();
        if (text == null || text.isBlank()) {
            return values;
        }
        for (String pair : text.strip().split("&")) {
            int equals = pair.indexOf('=');
            if (equals < 0) {
                continue;
            }
            values.put(URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8),
                    URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
        }
        return values;
    }

    /**
     * @param text the lines of a poll reply
     * @return the events on these lines
     */
    public static List<Event> parseEvents(String text) {
        List<Event> events = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (!line.isBlank()) {
                events.add(Event.parse(line.replace("\r", "")));
            }
        }
        return events;
    }

    /**
     * @param namesAndValues a name, its value, the next name, its value, and so on
     * @return the names with their values, in this order
     */
    public static Map<String, String> values(String... namesAndValues) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            values.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return values;
    }

    /**
     * @param code a room code as the player typed it
     * @return the code in capital letters without spaces
     */
    public static String tidyCode(String code) {
        return code == null ? "" : code.strip().toUpperCase(java.util.Locale.ROOT).replace(" ", "");
    }
}
