package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The game logs this computer keeps: the log of every game that was played here ({@link GameRecord}), by the
 * number the game has in the game history, and the recordings: the parts of games the player marked with Record
 * game, from the moment the key was pressed to the moment it was pressed again.
 * <ul>
 *     <li>Each log is a small text file in the folder {@code game-logs} of the data folder.</li>
 *     <li>The recordings are lines of the file {@code recordings.txt} in that folder. A recording holds no video:
 *         it names a log and the two moments, so it is played again from the log.</li>
 *     <li>A file that cannot be read is treated as missing.</li>
 * </ul>
 */
public final class GameLogs {

    /**
     * A part of a game the player recorded.
     *
     * @param id    the number of the recording
     * @param label the number of its game, as the name of its log
     * @param from  where it starts, in milliseconds after the start of the game
     * @param to    where it ends, in milliseconds after the start of the game
     * @param made  when it was recorded, in milliseconds since 1970
     * @param about what the list of the recordings shows about it
     */
    public record Recording(int id, String label, long from, long to, long made, About about) {

        /**
         * A recording without its facts, as older versions kept it.
         */
        public Recording(int id, String label, long from, long to, long made) {
            this(id, label, from, to, made, About.NONE);
        }

        /**
         * @return how long the recording is, in seconds, at least 1
         */
        public long seconds() {
            return Math.max(1, (to - from) / 1000);
        }
    }

    /**
     * What the list of the recordings shows about a recording, and where its part of the game starts and ends.
     *
     * @param level     the level of the game
     * @param winner    the name of the winner, or an empty text if the game had none when it was recorded
     * @param stage     the stage of a tournament game such as Final, or an empty text
     * @param color     the color of the row, as RGB: the winner's, or the first player's
     * @param fromStep  the number of the first action of the recording in the replay of the game
     * @param toStep    the number of the action the recording ends before
     * @param moments   how many big moments the recording has
     * @param firstMoment the number of its first big moment among those of the game
     * @param online    the name the recording has on the server of the game, or an empty text if it is not there
     */
    public record About(Game.Level level, String winner, String stage, int color, int fromStep, int toStep,
                        int moments, int firstMoment, String online) {

        /** Nothing is known: a recording of an older version. */
        public static final About NONE = new About(Game.Level.EASY, "", "", 0x7C3AED, 0, Integer.MAX_VALUE, 0, 0, "");

        /**
         * @param name the name the recording got on the server, or an empty text once it is no longer there
         * @return the same facts with that name
         */
        public About withOnline(String name) {
            return new About(level, winner, stage, color, fromStep, toStep, moments, firstMoment, name);
        }
    }

    static final String FOLDER = "game-logs";
    static final String RECORDINGS = "recordings.txt";

    private final Path folder;

    /**
     * @param dataFolder the data folder of the game
     */
    public GameLogs(Path dataFolder) {
        this.folder = Objects.requireNonNull(dataFolder).resolve(FOLDER);
    }

    /**
     * @param label the number of a game as it is shown, such as 12 or A3
     * @return the file of its log
     */
    private Path fileOf(String label) {
        String safe = label.replaceAll("[^A-Za-z0-9-]", "");
        return folder.resolve("game-" + (safe.isEmpty() ? "x" : safe) + ".log");
    }

    /**
     * Keeps the log of a game.
     *
     * @param label  the number of the game as it is shown
     * @param record its log
     * @return {@code true} if it was kept
     */
    public synchronized boolean save(String label, GameRecord record) {
        try {
            Files.createDirectories(folder);
            Files.writeString(fileOf(label), record.encode(), StandardCharsets.UTF_8);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @param label the number of a game as it is shown
     * @return its log; empty if none is kept
     */
    public synchronized Optional<GameRecord> load(String label) {
        try {
            Path file = fileOf(label);
            return Files.isRegularFile(file) ? GameRecord.decode(Files.readString(file, StandardCharsets.UTF_8))
                    : Optional.empty();
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * Keeps a recording.
     *
     * @param label the number of its game; the log of that game is kept already
     * @param from  where it starts, in milliseconds after the start of the game
     * @param to    where it ends
     * @param now   the moment it was recorded, in milliseconds since 1970
     * @return the recording
     */
    public synchronized Recording addRecording(String label, long from, long to, long now) {
        return addRecording(label, from, to, now, About.NONE);
    }

    /**
     * Keeps a recording with what the list shows about it.
     *
     * @param label the number of its game; the log of that game is kept already
     * @param from  where it starts, in milliseconds after the start of the game
     * @param to    where it ends
     * @param now   the moment it was recorded, in milliseconds since 1970
     * @param about its facts
     * @return the recording
     */
    public synchronized Recording addRecording(String label, long from, long to, long now, About about) {
        List<Recording> all = new ArrayList<>(recordings());
        int id = all.stream().mapToInt(Recording::id).max().orElse(0) + 1;
        Recording made = new Recording(id, label, Math.min(from, to), Math.max(from, to), now, about);
        all.add(made);
        write(all);
        return made;
    }

    /**
     * Notes that a recording is kept on the server of the game, or no longer is.
     *
     * @param id   the number of the recording
     * @param name the name it has on the server, or an empty text
     */
    public synchronized void setOnline(int id, String name) {
        List<Recording> all = new ArrayList<>(recordings());
        for (int i = 0; i < all.size(); i++) {
            Recording each = all.get(i);
            if (each.id() == id) {
                all.set(i, new Recording(id, each.label(), each.from(), each.to(), each.made(),
                        each.about().withOnline(name)));
                write(all);
                return;
            }
        }
    }

    /**
     * @param label the number of a game as it is shown
     * @return the file of its replay
     */
    private Path replayOf(String label) {
        String name = fileOf(label).getFileName().toString();
        return folder.resolve(name.substring(0, name.length() - ".log".length()) + ".replay");
    }

    /**
     * Keeps the replay of a game, so a recording of it can be watched again.
     *
     * @param label  the number of the game as it is shown
     * @param replay its replay
     * @return {@code true} if it was kept
     */
    public synchronized boolean saveReplay(String label, Replay replay) {
        try {
            Files.createDirectories(folder);
            Files.writeString(replayOf(label), replay.encode(), StandardCharsets.UTF_8);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @param label the label of a game
     * @return how many bytes the replay of the game takes on this computer; 0 if it has none
     */
    public synchronized long replayBytes(String label) {
        try {
            Path file = replayOf(label);
            return Files.isRegularFile(file) ? Files.size(file) : 0;
        } catch (IOException ex) {
            return 0;
        }
    }

    /**
     * @param label the number of a game as it is shown
     * @return its replay; empty if none is kept or it cannot be read
     */
    public synchronized Optional<Replay> loadReplay(String label) {
        try {
            Path file = replayOf(label);
            return Files.isRegularFile(file) ? Replay.decode(Files.readString(file, StandardCharsets.UTF_8))
                    : Optional.empty();
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * Forgets a recording; the log of its game stays.
     *
     * @param id the number of the recording
     */
    public synchronized void deleteRecording(int id) {
        List<Recording> all = new ArrayList<>(recordings());
        if (all.removeIf(each -> each.id() == id)) {
            write(all);
        }
    }

    /**
     * @return the recordings, the newest first
     */
    public synchronized List<Recording> recordings() {
        List<Recording> all = new ArrayList<>();
        Path file = folder.resolve(RECORDINGS);
        if (!Files.isRegularFile(file)) {
            return all;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                Map<String, String> v = RoomMessages.decode(line);
                if (v.containsKey("id")) {
                    all.add(new Recording(Integer.parseInt(v.get("id")), v.get("label"), Long.parseLong(v.get("from")),
                            Long.parseLong(v.get("to")), Long.parseLong(v.get("made")), aboutOf(v)));
                }
            }
        } catch (IOException | RuntimeException ex) {
            return new ArrayList<>();
        }
        all.sort(Comparator.comparingInt(Recording::id).reversed());
        return all;
    }

    /**
     * @return the facts of a recording as its line keeps them; a line of an older version has none
     */
    private static About aboutOf(Map<String, String> v) {
        if (!v.containsKey("level")) {
            return About.NONE;
        }
        return new About(Game.Level.valueOf(v.get("level")), v.getOrDefault("winner", ""), v.getOrDefault("stage", ""),
                Integer.parseInt(v.getOrDefault("color", "0")), Integer.parseInt(v.getOrDefault("fromStep", "0")),
                Integer.parseInt(v.getOrDefault("toStep", String.valueOf(Integer.MAX_VALUE))),
                Integer.parseInt(v.getOrDefault("moments", "0")), Integer.parseInt(v.getOrDefault("firstMoment", "0")),
                v.getOrDefault("online", ""));
    }

    private void write(List<Recording> all) {
        List<String> lines = new ArrayList<>();
        for (Recording each : all) {
            About about = each.about();
            lines.add(RoomMessages.encode(RoomMessages.values("id", String.valueOf(each.id()), "label", each.label(),
                    "from", String.valueOf(each.from()), "to", String.valueOf(each.to()),
                    "made", String.valueOf(each.made()), "level", about.level().name(), "winner", about.winner(),
                    "stage", about.stage(), "color", String.valueOf(about.color()),
                    "fromStep", String.valueOf(about.fromStep()), "toStep", String.valueOf(about.toStep()),
                    "moments", String.valueOf(about.moments()), "firstMoment", String.valueOf(about.firstMoment()),
                    "online", about.online())));
        }
        try {
            Files.createDirectories(folder);
            Files.write(folder.resolve(RECORDINGS), lines, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            // The recording is lost; the game goes on.
        }
    }
}
