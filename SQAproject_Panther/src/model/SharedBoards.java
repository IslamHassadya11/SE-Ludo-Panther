package model;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The boards the Panther server keeps for short share codes. The share code of a board holds the whole board and is
 * long; the server keeps it and hands out a short code of six signs in its place, which a friend types in Import.
 * The same board always gets the same short code. The boards are kept in a file of the server's data folder.
 */
public final class SharedBoards {

    /** How many signs a short code has. */
    public static final int CODE_LENGTH = 6;
    /** The most boards the server keeps. */
    public static final int MOST = 5000;
    /** The longest share code the server takes. */
    public static final int LONGEST = 6000;
    /** The name of the file in the data folder. */
    public static final String FILE = "shared-boards.txt";

    private final Path file;
    private final RandomGenerator random;
    /** The share code of each short code, in the order they were made. */
    private final Map<String, String> byShort = new LinkedHashMap<>();
    private final Map<String, String> byLong = new LinkedHashMap<>();

    /**
     * @param folder the data folder of the server
     */
    public SharedBoards(Path folder) {
        this(folder, new SecureRandom());
    }

    /**
     * @param folder the data folder of the server
     * @param random chooses the signs of new short codes
     */
    public SharedBoards(Path folder, RandomGenerator random) {
        this.file = folder.resolve(FILE);
        this.random = random;
        try {
            if (Files.exists(file)) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    int space = line.indexOf(' ');
                    if (space == CODE_LENGTH && line.length() > space + 1) {
                        byShort.put(line.substring(0, space), line.substring(space + 1));
                        byLong.put(line.substring(space + 1), line.substring(0, space));
                    }
                }
            }
        } catch (IOException e) {
            // A file that cannot be read starts an empty list; the boards of the players are their own files.
        }
    }

    /**
     * @param typed a code as it was typed
     * @return the code in capital letters without spaces and dashes
     */
    public static String tidy(String typed) {
        return typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
    }

    /**
     * @param typed a code as it was typed
     * @return {@code true} if it has the form of a short code: six signs of the code alphabet
     */
    public static boolean looksShort(String typed) {
        String code = tidy(typed);
        return code.length() == CODE_LENGTH
                && code.chars().allMatch(sign -> RoomMessages.CODE_ALPHABET.indexOf(sign) >= 0);
    }

    /**
     * Keeps a board and gives its short code.
     *
     * @param shareCode the share code of the board
     * @return the short code; empty if the text is not a share code of a board, or the board cannot be kept
     */
    public synchronized Optional<String> put(String shareCode) {
        String code = tidy(shareCode);
        if (code.isEmpty() || code.length() > LONGEST) {
            return Optional.empty();
        }
        try {
            BoardDesign.fromShareCode(code, "shared");
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        String known = byLong.get(code);
        if (known != null) {
            return Optional.of(known);
        }
        if (byShort.size() >= MOST) {
            return Optional.empty();
        }
        String made;
        do {
            StringBuilder signs = new StringBuilder();
            for (int i = 0; i < CODE_LENGTH; i++) {
                signs.append(RoomMessages.CODE_ALPHABET.charAt(random.nextInt(RoomMessages.CODE_ALPHABET.length())));
            }
            made = signs.toString();
        } while (byShort.containsKey(made));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, made + " " + code + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            return Optional.empty();
        }
        byShort.put(made, code);
        byLong.put(code, made);
        return Optional.of(made);
    }

    /**
     * @param shortCode a short code as it was typed
     * @return the share code of the board it stands for, if the server keeps one
     */
    public synchronized Optional<String> get(String shortCode) {
        return Optional.ofNullable(byShort.get(tidy(shortCode)));
    }

    /**
     * @return how many boards are kept
     */
    public synchronized int count() {
        return byShort.size();
    }
}
