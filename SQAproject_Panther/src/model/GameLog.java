package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Every match that ended at this computer, one line for each, kept in the data folder for the system report: also the
 * matches that were left early, which the game history does not keep. The log holds no player names, only the short
 * keys of the players.
 */
public final class GameLog {

    /** The name of the file in the data folder. */
    public static final String FILE = "games.log";

    /**
     * One match.
     *
     * @param day      the day it ended
     * @param level    its level
     * @param mode     how it was played
     * @param finished {@code true} if it was played to the end, {@code false} if it was left early
     * @param seconds  how long it lasted
     * @param online   {@code true} for an online match
     * @param players  the keys of its players who are people
     */
    public record Entry(LocalDate day, Game.Level level, GameHistory.Mode mode, boolean finished, long seconds,
                        boolean online, List<String> players) {

        /**
         * Makes the list of players unmodifiable.
         */
        public Entry {
            players = List.copyOf(players);
        }
    }

    private final Path file;

    /**
     * @param dataDirectory the data folder of the game (created with the first match)
     */
    public GameLog(Path dataDirectory) {
        this.file = dataDirectory.resolve(FILE);
    }

    /**
     * Writes a match that just ended to the log. Never throws: a match that cannot be written is left out.
     *
     * @param game   the match
     * @param online {@code true} for an online match
     * @param day    the day
     * @return {@code true} if the match was written
     */
    public synchronized boolean record(Game game, boolean online, LocalDate day) {
        List<String> players = new ArrayList<>();
        for (Player player : game.players()) {
            if (!player.isComputer()) {
                players.add(AnswerLog.playerKey(player.name()));
            }
        }
        Duration time = game.elapsed();
        String line = String.join("|", day.toString(), game.level().name(), GameHistory.Mode.of(game).name(),
                game.wasQuitEarly() ? "0" : "1", Long.toString(time.toSeconds()), online ? "1" : "0",
                String.join(",", players));
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.writeString(file, line + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /**
     * @return every match of the log, oldest first; lines that cannot be read are left out
     */
    public synchronized List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        if (!Files.exists(file)) {
            return entries;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.strip().split("\\|", -1);
                if (parts.length != 7) {
                    continue;
                }
                try {
                    entries.add(new Entry(LocalDate.parse(parts[0]), Game.Level.valueOf(parts[1]),
                            GameHistory.Mode.valueOf(parts[2]), parts[3].equals("1"), Long.parseLong(parts[4]),
                            parts[5].equals("1"), parts[6].isEmpty() ? List.of() : List.of(parts[6].split(","))));
                } catch (RuntimeException e) {
                    // A damaged line: the other matches are still read.
                }
            }
        } catch (IOException e) {
            // A log that cannot be read is an empty log.
        }
        return entries;
    }
}
