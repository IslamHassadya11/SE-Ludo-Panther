package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The chats between friends, as the Panther server keeps them. Two friends have one talk; each of them sees how many
 * of its lines are new, and may mute the other, which hides the new lines of that friend until the mute is taken off.
 * <p>This class keeps and hands out the lines. Whether the two players are friends, and whether a message may be
 * delivered at all ({@link ChatRules}, {@link ChatGuard}), is decided by the server before it calls {@link #add}.
 * <p>Everything is kept in the file {@code chats.txt} of the data folder of the accounts, one line a record. A talk
 * keeps its newest {@link #LINES_KEPT} lines. A file that cannot be read is ignored: the server then starts with
 * no chats.
 */
public final class FriendChats {

    /** How many lines of one talk the server keeps. */
    public static final int LINES_KEPT = 200;
    private static final String FILE = "chats.txt";

    /**
     * One line of a talk.
     *
     * @param number its number in the talk, from 1; a later line has a larger number
     * @param from   the name of who wrote it
     * @param time   when it was written, in milliseconds
     * @param text   what was written
     */
    public record Line(long number, String from, long time, String text) {
    }

    private static final class Talk {
        private final List<Line> lines = new ArrayList<>();
        private long lastNumber;
        /** For each of the two players, by the key of the name: the number of the last line the player has read. */
        private final Map<String, Long> read = new HashMap<>();
    }

    private final Path folder;
    private final Clock clock;
    /** The talks by the two names, in the order of the alphabet, with {@code |} between them. */
    private final Map<String, Talk> talks = new LinkedHashMap<>();
    /** For a player, by the key of the name: the keys of the friends the player muted. */
    private final Map<String, Set<String>> muted = new HashMap<>();

    /**
     * @param folder the data folder of the accounts
     */
    public FriendChats(Path folder) {
        this(folder, Clock.systemUTC());
    }

    /**
     * @param folder the data folder of the accounts
     * @param clock  tells the time
     */
    public FriendChats(Path folder, Clock clock) {
        this.folder = folder;
        this.clock = clock;
        load();
    }

    private static String key(String name) {
        return name == null ? "" : name.strip().toLowerCase(Locale.ROOT);
    }

    private static String pair(String one, String other) {
        String a = key(one);
        String b = key(other);
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    /**
     * Adds a line to the talk of two friends. The writer has read the talk up to this line.
     *
     * @param from who wrote
     * @param to   the friend
     * @param text the tidied message
     * @return the line as it is kept
     */
    public synchronized Line add(String from, String to, String text) {
        Talk talk = talks.computeIfAbsent(pair(from, to), k -> new Talk());
        Line line = new Line(++talk.lastNumber, from.strip(), clock.millis(), text);
        talk.lines.add(line);
        while (talk.lines.size() > LINES_KEPT) {
            talk.lines.remove(0);
        }
        talk.read.put(key(from), line.number());
        save();
        return line;
    }

    /**
     * Reads the talk of a player with a friend, and notes that the player has read it.
     *
     * @param reader the player who reads
     * @param friend the friend
     * @param after  the number of the last line the player has; 0 for the whole talk
     * @return the lines with a larger number, oldest first
     */
    public synchronized List<Line> read(String reader, String friend, long after) {
        Talk talk = talks.get(pair(reader, friend));
        if (talk == null) {
            return List.of();
        }
        List<Line> fresh = new ArrayList<>();
        for (Line line : talk.lines) {
            if (line.number() > after) {
                fresh.add(line);
            }
        }
        if (talk.read.getOrDefault(key(reader), 0L) < talk.lastNumber) {
            talk.read.put(key(reader), talk.lastNumber);
            save();
        }
        return fresh;
    }

    /**
     * @param reader a player
     * @param friend a friend of the player
     * @return how many lines of the friend the player has not read; 0 for a friend the player muted
     */
    public synchronized int unread(String reader, String friend) {
        if (isMuted(reader, friend)) {
            return 0;
        }
        Talk talk = talks.get(pair(reader, friend));
        if (talk == null) {
            return 0;
        }
        long seen = talk.read.getOrDefault(key(reader), 0L);
        int count = 0;
        for (Line line : talk.lines) {
            if (line.number() > seen && !key(line.from()).equals(key(reader))) {
                count++;
            }
        }
        return count;
    }

    /**
     * @param reader  a player
     * @param friends the friends of the player
     * @return how many lines of all of them the player has not read
     */
    public synchronized int unread(String reader, List<String> friends) {
        int count = 0;
        for (String friend : friends) {
            count += unread(reader, friend);
        }
        return count;
    }

    /**
     * Mutes a friend for a player, or takes the mute off. A muted friend can still write; the player is not told
     * about the new lines until the mute is taken off.
     *
     * @param owner  the player
     * @param friend the friend
     * @param on     {@code true} to mute
     */
    public synchronized void mute(String owner, String friend, boolean on) {
        Set<String> set = muted.computeIfAbsent(key(owner), k -> new HashSet<>());
        boolean changed = on ? set.add(key(friend)) : set.remove(key(friend));
        if (changed) {
            save();
        }
    }

    /**
     * @param owner  a player
     * @param friend a friend
     * @return {@code true} if the player muted the friend
     */
    public synchronized boolean isMuted(String owner, String friend) {
        Set<String> set = muted.get(key(owner));
        return set != null && set.contains(key(friend));
    }

    // ------------------------------------------------------------------ the file

    private static String hide(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String show(String hidden) {
        return new String(Base64.getUrlDecoder().decode(hidden), StandardCharsets.UTF_8);
    }

    private void load() {
        Path file = folder.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            for (String row : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = row.split(" ", -1);
                try {
                    switch (parts[0]) {
                        case "L" -> {
                            Talk talk = talks.computeIfAbsent(show(parts[1]), k -> new Talk());
                            Line line = new Line(Long.parseLong(parts[2]), show(parts[3]), Long.parseLong(parts[4]),
                                    show(parts[5]));
                            talk.lines.add(line);
                            talk.lastNumber = Math.max(talk.lastNumber, line.number());
                        }
                        case "R" -> talks.computeIfAbsent(show(parts[1]), k -> new Talk()).read.put(show(parts[2]),
                                Long.parseLong(parts[3]));
                        case "M" -> muted.computeIfAbsent(show(parts[1]), k -> new HashSet<>()).add(show(parts[2]));
                        default -> {
                            // A row of a kind this server does not know is left out.
                        }
                    }
                } catch (RuntimeException e) {
                    // A row that cannot be read is left out; the other rows stay.
                }
            }
        } catch (IOException e) {
            talks.clear();
            muted.clear();
        }
    }

    private void save() {
        List<String> rows = new ArrayList<>();
        for (Map.Entry<String, Talk> each : talks.entrySet()) {
            String pair = hide(each.getKey());
            for (Line line : each.getValue().lines) {
                rows.add("L " + pair + " " + line.number() + " " + hide(line.from()) + " " + line.time() + " "
                        + hide(line.text()));
            }
            for (Map.Entry<String, Long> seen : each.getValue().read.entrySet()) {
                rows.add("R " + pair + " " + hide(seen.getKey()) + " " + seen.getValue());
            }
        }
        for (Map.Entry<String, Set<String>> each : muted.entrySet()) {
            for (String friend : each.getValue()) {
                rows.add("M " + hide(each.getKey()) + " " + hide(friend));
            }
        }
        try {
            Files.createDirectories(folder);
            Path fresh = folder.resolve(FILE + ".new");
            Files.write(fresh, rows, StandardCharsets.UTF_8);
            Files.move(fresh, folder.resolve(FILE), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // The chats stay in the memory of the server; the next change writes the file again.
        }
    }
}
