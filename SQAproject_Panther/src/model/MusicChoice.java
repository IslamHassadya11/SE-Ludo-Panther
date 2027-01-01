package model;

import java.util.Optional;

/**
 * The music choice of one player, as it is kept on a computer under the player's name: where the music comes from,
 * whether the songs play in random order, whether a song repeats, and the song that was playing.
 *
 * @param source  the name of the source of the music
 * @param shuffle {@code true} for random order
 * @param repeat  {@code true} if the song repeats
 * @param song    the file name of the song that was playing, or an empty text if none was
 */
public record MusicChoice(String source, boolean shuffle, boolean repeat, String song) {

    /** What stands between the parts of a kept choice. */
    private static final String BETWEEN = "|";

    /**
     * Creates a choice; a missing source or song becomes an empty text.
     */
    public MusicChoice {
        source = source == null ? "" : source;
        song = song == null ? "" : song;
    }

    /**
     * @return the choice as one line of text for the settings file
     */
    public String encode() {
        return source + BETWEEN + shuffle + BETWEEN + repeat + BETWEEN + song;
    }

    /**
     * Reads a choice back from its line of text.
     *
     * @param kept the line as {@link #encode()} wrote it
     * @return the choice, or empty if the line is missing or is not a whole choice (a player who never chose)
     */
    public static Optional<MusicChoice> decode(String kept) {
        if (kept == null) {
            return Optional.empty();
        }
        String[] parts = kept.split("\\|", -1);
        if (parts.length < 4) {
            return Optional.empty();
        }
        return Optional.of(new MusicChoice(parts[0], "true".equals(parts[1]), "true".equals(parts[2]), parts[3]));
    }
}
