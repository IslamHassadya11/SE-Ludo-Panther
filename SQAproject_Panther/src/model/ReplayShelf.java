package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The recordings the server of the game keeps for its players, so a player finds them on every computer. A
 * recording is small: the packed text of a {@link Replay} and a line of facts for the list. Every player may keep
 * {@value #MOST} of them. Each player has a folder of their own, named after the profile; each recording is one
 * file in it, with the facts on its first line and the replay on the second.
 */
public final class ReplayShelf {

    /** How many recordings the server keeps for one player. */
    public static final int MOST = 5;
    /** The longest packed replay the server takes, in characters. */
    public static final int LONGEST = 400_000;
    /** The longest line of facts the server takes, in characters. */
    public static final int LONGEST_FACTS = 600;
    static final String FOLDER = "replays";

    /**
     * A recording on the shelf.
     *
     * @param name  the name the server gave it
     * @param facts the line of facts its owner sent with it
     */
    public record Kept(String name, String facts) {
    }

    private final Path folder;

    /**
     * @param accountsFolder the folder of the server that holds the profiles
     */
    public ReplayShelf(Path accountsFolder) {
        this.folder = Objects.requireNonNull(accountsFolder).resolve(FOLDER);
    }

    private Path folderOf(String player) {
        String safe = player.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_\\-\\p{L}]", "_");
        return folder.resolve(safe.isEmpty() ? "_" : safe);
    }

    private static boolean isName(String name) {
        return name != null && name.matches("r[0-9]{1,18}");
    }

    /**
     * Keeps a recording for a player.
     *
     * @param player the name of the profile
     * @param facts  one line of facts for the list
     * @param packed the packed replay, as {@link Replay#pack()} writes it
     * @param now    the moment, in milliseconds since 1970; the name of the recording comes from it
     * @return the name the recording got; empty if the player keeps {@value #MOST} already, the replay is too long
     *         or is not a replay, or the file cannot be written
     */
    public synchronized Optional<String> put(String player, String facts, String packed, long now) {
        if (packed == null || packed.length() > LONGEST || facts == null || facts.length() > LONGEST_FACTS
                || facts.contains("\n") || list(player).size() >= MOST || Replay.unpack(packed).isEmpty()) {
            return Optional.empty();
        }
        try {
            Path mine = folderOf(player);
            Files.createDirectories(mine);
            long number = now;
            while (Files.exists(mine.resolve("r" + number + ".txt"))) {
                number++;
            }
            Files.writeString(mine.resolve("r" + number + ".txt"), facts + "\n" + packed.strip() + "\n",
                    StandardCharsets.UTF_8);
            return Optional.of("r" + number);
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * @param player the name of a profile
     * @return the recordings the server keeps for that player, the newest first
     */
    public synchronized List<Kept> list(String player) {
        List<Kept> all = new ArrayList<>();
        Path mine = folderOf(player);
        if (!Files.isDirectory(mine)) {
            return all;
        }
        try (java.util.stream.Stream<Path> files = Files.list(mine)) {
            for (Path file : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".txt") && isName(name.substring(0, name.length() - 4))) {
                    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                    all.add(new Kept(name.substring(0, name.length() - 4), lines.isEmpty() ? "" : lines.get(0)));
                }
            }
        } catch (IOException | RuntimeException ex) {
            return all;
        }
        return all;
    }

    /**
     * @param player the name of a profile
     * @param name   the name of one of its recordings
     * @return the packed replay; empty if the player has no such recording
     */
    public synchronized Optional<String> get(String player, String name) {
        if (!isName(name)) {
            return Optional.empty();
        }
        try {
            Path file = folderOf(player).resolve(name + ".txt");
            if (!Files.isRegularFile(file)) {
                return Optional.empty();
            }
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            return lines.size() < 2 ? Optional.empty() : Optional.of(lines.get(1));
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * Takes a recording off the shelf.
     *
     * @param player the name of a profile
     * @param name   the name of one of its recordings
     * @return {@code true} if it was there and is gone now
     */
    public synchronized boolean drop(String player, String name) {
        if (!isName(name)) {
            return false;
        }
        try {
            return Files.deleteIfExists(folderOf(player).resolve(name + ".txt"));
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * @param facts the facts of a recording
     * @return the facts as one line, for {@link #put}
     */
    public static String factsLine(Map<String, String> facts) {
        return RoomMessages.encode(facts);
    }
}
