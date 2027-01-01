package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A match that can be watched again: how it started and everything that was done in it, so the game can play it
 * again by itself with the same dice, questions and surprises. There are two kinds:
 * <ul>
 *     <li>a match at one computer, kept as the text of {@link SavedGame#tapeOf};</li>
 *     <li>a match of a room, kept as what the room told: its start and every action after it.</li>
 * </ul>
 * A replay is text ({@link #encode()}), so it is a small file and can be kept on the server of the game.
 */
public final class Replay {

    private static final String HEAD = "PLREPLAY1";
    private static final String LOCAL = "LOCAL";
    private static final String ROOM = "ROOM";
    /** The longest text of a replay that is read back from a packed line, in bytes. */
    private static final int LONGEST_TEXT = 4_000_000;

    /**
     * Something a room told during a match.
     *
     * @param millis when it came, in milliseconds after the start of the match
     * @param event  what the room told
     */
    public record Moment(long millis, RoomMessages.Event event) {
    }

    /** The text of a match at one computer, or {@code null} for a match of a room. */
    private final String savedText;
    private final SavedGame saved;
    /** What the room told, the start first; empty for a match at one computer. */
    private final List<Moment> room;

    private Replay(String savedText, SavedGame saved, List<Moment> room) {
        this.savedText = savedText;
        this.saved = saved;
        this.room = List.copyOf(room);
    }

    /**
     * @param game a match at one computer
     * @return its replay as it stands now; empty if the match does not keep its actions
     */
    public static Optional<Replay> ofGame(Game game) {
        return SavedGame.tapeOf(game).flatMap(text -> SavedGame.ofTape(text)
                .map(saved -> new Replay(text, saved, List.of())));
    }

    /**
     * @param moments what the room told, in its order; the first one is the start of the match
     * @return the replay of the match; empty if the first moment is not a start
     */
    public static Optional<Replay> ofRoom(List<Moment> moments) {
        if (moments.isEmpty() || moments.get(0).event().type() != RoomMessages.Type.START) {
            return Optional.empty();
        }
        return Optional.of(new Replay(null, null, moments));
    }

    /**
     * @param game a match at one computer
     * @return how many actions it kept so far; -1 if it does not keep its actions
     */
    public static int actionsSoFar(Game game) {
        return SavedGame.actionsOf(game);
    }

    /**
     * @return how many actions the match has: rolls, moves, answers and the windows that were closed
     */
    public int actions() {
        if (saved != null) {
            return saved.actions();
        }
        int count = 0;
        for (Moment each : room) {
            if (each.event().type() == RoomMessages.Type.COMMAND) {
                count++;
            }
        }
        return count;
    }

    /**
     * @return the replay as text
     */
    public String encode() {
        StringBuilder text = new StringBuilder(HEAD).append(' ').append(saved != null ? LOCAL : ROOM).append('\n');
        if (saved != null) {
            return text.append(savedText).toString();
        }
        for (Moment each : room) {
            text.append(each.millis()).append('\t').append(each.event().toLine()).append('\n');
        }
        return text.toString();
    }

    /**
     * @param text a text written by {@link #encode()}
     * @return the replay; empty if the text is not a replay
     */
    public static Optional<Replay> decode(String text) {
        int end = text.indexOf('\n');
        if (end < 0 || !text.startsWith(HEAD + " ")) {
            return Optional.empty();
        }
        String kind = text.substring(HEAD.length() + 1, end).strip();
        String rest = text.substring(end + 1);
        try {
            if (LOCAL.equals(kind)) {
                return SavedGame.ofTape(rest).map(saved -> new Replay(rest, saved, List.of()));
            }
            if (!ROOM.equals(kind)) {
                return Optional.empty();
            }
            List<Moment> moments = new ArrayList<>();
            for (String line : rest.split("\n")) {
                int tab = line.indexOf('\t');
                if (tab > 0) {
                    moments.add(new Moment(Long.parseLong(line.substring(0, tab)),
                            RoomMessages.Event.parse(line.substring(tab + 1))));
                }
            }
            return ofRoom(moments);
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * @return the replay as one short line of letters and digits: its text pressed small, to send it to the server
     *         of the game
     */
    public String pack() {
        try {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream zip = new java.util.zip.GZIPOutputStream(bytes)) {
                zip.write(encode().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            return java.util.Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    /**
     * @param packed a line written by {@link #pack()}
     * @return the replay; empty if the line is not a replay, or its text would be longer than a replay ever is
     */
    public static Optional<Replay> unpack(String packed) {
        try (java.util.zip.GZIPInputStream zip = new java.util.zip.GZIPInputStream(
                new java.io.ByteArrayInputStream(java.util.Base64.getDecoder().decode(packed.strip())))) {
            byte[] text = zip.readNBytes(LONGEST_TEXT + 1);
            if (text.length > LONGEST_TEXT) {
                return Optional.empty();
            }
            return decode(new String(text, java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException ex) {
            return Optional.empty();
        }
    }

    /**
     * Builds the match at its start, ready to be played again.
     *
     * @return the run of the replay
     * @throws IllegalStateException    if the match cannot be built
     * @throws IllegalArgumentException if the start of a room match cannot start a match
     */
    public Run run() {
        return new Run();
    }

    /**
     * One time a replay is played: the match at its start, and its actions handed out one by one. The screen of a
     * room match performs what it is handed, so everything looks as it looked when it was played.
     */
    public final class Run {

        private final SavedGame.Watching watching;
        private final OnlineMatch match;
        /** The number of the next action to hand out. */
        private int next;
        /** For a match of a room: the place in {@link #room} of the next moment. */
        private int place = 1;
        /** For a match of a room: how many actions were handed out or skipped. */
        private int commands;

        private Run() {
            if (saved != null) {
                watching = saved.watch();
                match = watching.match();
            } else {
                watching = null;
                match = new OnlineMatch(room.get(0).event());
            }
        }

        /**
         * @return the match
         */
        public OnlineMatch match() {
            return match;
        }

        /**
         * @return how many actions were handed out or skipped so far
         */
        public int position() {
            return saved != null ? next : commands;
        }

        /**
         * @return {@code true} once there is nothing left to hand out
         */
        public boolean isOver() {
            return saved != null ? next >= saved.actions() : place >= room.size();
        }

        /**
         * @return {@code true} if every action that was handed out has been performed, so the next one may follow
         */
        public boolean isSettled() {
            return saved != null ? watching.performed() == next : match.handled() == commands;
        }

        /**
         * @return how long after the one before it the next thing happened when the match was played, in
         *         milliseconds; 0 for the first one and at the end
         */
        public long gapMillis() {
            if (isOver()) {
                return 0;
            }
            if (saved != null) {
                return next == 0 ? 0 : Math.max(0, watching.millisOf(next) - watching.millisOf(next - 1));
            }
            return Math.max(0, room.get(place).millis() - room.get(place - 1).millis());
        }

        /**
         * Hands out the next thing of the match.
         *
         * @return what the screen of a room match must be given; empty if nothing must be given: the step was
         *         performed here (a player went out of an elimination match), or the replay is over
         * @throws IllegalStateException if the match does not take the step
         */
        public Optional<RoomMessages.Event> step() {
            if (isOver()) {
                return Optional.empty();
            }
            if (saved == null) {
                RoomMessages.Event event = room.get(place++).event();
                if (event.type() == RoomMessages.Type.COMMAND) {
                    commands++;
                }
                return Optional.of(event);
            }
            Optional<OnlineMatch.Command> command = watching.commandOf(next);
            if (command.isEmpty()) {
                watching.performNext();
                next++;
                return Optional.empty();
            }
            RoomMessages.Event event = new RoomMessages.Event(next, RoomMessages.Type.COMMAND, 0,
                    RoomMessages.values("c", command.get().encode()));
            next++;
            return Optional.of(event);
        }

        /**
         * Performs the first actions at once, without a screen, so the replay starts in the middle of the match.
         *
         * @param actions how many actions are skipped; more than the match has skips all of them
         * @throws IllegalStateException if the match does not take an action
         */
        public void skipTo(int actions) {
            while (!isOver() && position() < actions) {
                if (saved != null) {
                    watching.performNext();
                    next++;
                    continue;
                }
                RoomMessages.Event event = room.get(place++).event();
                switch (event.type()) {
                    case LEFT, AWAY -> match.setPresent(event.seat(), false);
                    case BACK -> match.setPresent(event.seat(), true);
                    case COMMAND -> {
                        commands++;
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
                        // Nothing else changes the match.
                    }
                }
            }
        }
    }
}
