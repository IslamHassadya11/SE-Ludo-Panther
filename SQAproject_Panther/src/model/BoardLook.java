package model;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The look the admin gave a board in the board editor: a color for a whole kind of squares (the plain squares, the
 * question squares, the surprise squares, the stars, the frame of the board), a color for single squares, and a
 * panther picture on single squares. It changes nothing in the rules: only how the board is drawn. A look is kept
 * as one short text beside the board it belongs to; a board without a look is drawn as the level draws it.
 *
 * @param kinds    the color of a kind of squares, as RGB; a kind without an entry keeps its own color
 * @param paints   the color of single squares, by the place of the square on the shared track
 * @param pictures the places on the shared track of the squares that carry a panther picture
 */
public record BoardLook(Map<Kind, Integer> kinds, Map<Integer, Integer> paints, Set<Integer> pictures) {

    /** A kind of squares that can get a color of its own. */
    public enum Kind {
        /** The plain squares of the track. */
        PLAIN('P'),
        /** The question squares. */
        QUESTION('Q'),
        /** The surprise squares. */
        SURPRISE('S'),
        /** The stars: the protected squares. */
        STAR('T'),
        /** The frame around the board. */
        FRAME('F');

        private final char sign;

        Kind(char sign) {
            this.sign = sign;
        }
    }

    /** The most single squares that can be painted or carry a picture: every square of the largest board. */
    public static final int MAX_SQUARES = 512;

    /** No look: the board is drawn as its level draws it. */
    public static final BoardLook NONE = new BoardLook(Map.of(), Map.of(), Set.of());

    /**
     * Copies what it is given, so a look never changes after it was made.
     */
    public BoardLook {
        EnumMap<Kind, Integer> kept = new EnumMap<>(Kind.class);
        kinds.forEach((kind, rgb) -> kept.put(kind, rgb & 0xFFFFFF));
        kinds = java.util.Collections.unmodifiableMap(kept);
        TreeMap<Integer, Integer> painted = new TreeMap<>();
        paints.forEach((place, rgb) -> {
            if (place >= 0 && place < MAX_SQUARES) {
                painted.put(place, rgb & 0xFFFFFF);
            }
        });
        paints = java.util.Collections.unmodifiableMap(painted);
        TreeSet<Integer> pictured = new TreeSet<>();
        for (int place : pictures) {
            if (place >= 0 && place < MAX_SQUARES) {
                pictured.add(place);
            }
        }
        pictures = java.util.Collections.unmodifiableSet(pictured);
    }

    /**
     * @return {@code true} if nothing of the board has a look of its own
     */
    public boolean isNone() {
        return kinds.isEmpty() && paints.isEmpty() && pictures.isEmpty();
    }

    /**
     * @param kind a kind of squares
     * @return the color the admin gave that kind, as RGB; empty if the kind keeps its own color
     */
    public Optional<Integer> kind(Kind kind) {
        return Optional.ofNullable(kinds.get(kind));
    }

    /**
     * @param place the place of a square on the shared track
     * @return the color the admin painted that square with, as RGB; empty if it was not painted
     */
    public Optional<Integer> paint(int place) {
        return Optional.ofNullable(paints.get(place));
    }

    /**
     * @param place the place of a square on the shared track
     * @return {@code true} if the square carries a panther picture
     */
    public boolean hasPicture(int place) {
        return pictures.contains(place);
    }

    /**
     * @param kind a kind of squares
     * @param rgb  its new color as RGB, or {@code null} to give the kind its own color back
     * @return this look with that kind changed
     */
    public BoardLook withKind(Kind kind, Integer rgb) {
        EnumMap<Kind, Integer> next = new EnumMap<>(Kind.class);
        next.putAll(kinds);
        if (rgb == null) {
            next.remove(kind);
        } else {
            next.put(kind, rgb);
        }
        return new BoardLook(next, paints, pictures);
    }

    /**
     * @param place   the place of a square on the shared track
     * @param rgb     the color to paint it with as RGB, or {@code null} for no paint
     * @param picture {@code true} to put a panther picture on it
     * @return this look with that square changed
     */
    public BoardLook withSquare(int place, Integer rgb, boolean picture) {
        if (place < 0 || place >= MAX_SQUARES) {
            return this;
        }
        TreeMap<Integer, Integer> painted = new TreeMap<>(paints);
        TreeSet<Integer> pictured = new TreeSet<>(pictures);
        if (rgb == null) {
            painted.remove(place);
        } else {
            painted.put(place, rgb);
        }
        if (picture) {
            pictured.add(place);
        } else {
            pictured.remove(place);
        }
        return new BoardLook(kinds, painted, pictured);
    }

    /**
     * @param squares how many squares the shared track of a board has
     * @return this look without the single squares that such a board does not have
     */
    public BoardLook fitting(int squares) {
        TreeMap<Integer, Integer> painted = new TreeMap<>(paints);
        painted.keySet().removeIf(place -> place >= squares);
        TreeSet<Integer> pictured = new TreeSet<>(pictures);
        pictured.removeIf(place -> place >= squares);
        return painted.size() == paints.size() && pictured.size() == pictures.size() ? this
                : new BoardLook(kinds, painted, pictured);
    }

    // ------------------------------------------------------------------ as a text

    /**
     * @return the look as one short text of letters, digits and the signs {@code . , : ;} only: the kinds, the
     *         painted squares and the pictures, with {@code ;} between the three; empty for no look
     */
    public String encode() {
        if (isNone()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        kinds.forEach((kind, rgb) -> text.append(text.isEmpty() ? "" : ".").append(kind.sign).append(hex(rgb)));
        text.append(';');
        boolean first = true;
        for (Map.Entry<Integer, Integer> paint : paints.entrySet()) {
            text.append(first ? "" : ",").append(paint.getKey()).append(':').append(hex(paint.getValue()));
            first = false;
        }
        text.append(';');
        first = true;
        for (int place : pictures) {
            text.append(first ? "" : ",").append(place);
            first = false;
        }
        return text.toString();
    }

    /**
     * Reads a look back. A text that is not a look gives no look, so a board whose look was damaged can still be
     * opened and played.
     *
     * @param text a text written by {@link #encode()}
     * @return the look
     */
    public static BoardLook decode(String text) {
        if (text == null || text.isBlank()) {
            return NONE;
        }
        try {
            String[] parts = text.strip().split(";", -1);
            EnumMap<Kind, Integer> kinds = new EnumMap<>(Kind.class);
            if (!parts[0].isEmpty()) {
                for (String one : parts[0].split("\\.")) {
                    for (Kind kind : Kind.values()) {
                        if (one.length() == 7 && one.charAt(0) == kind.sign) {
                            kinds.put(kind, Integer.parseInt(one.substring(1), 16));
                        }
                    }
                }
            }
            TreeMap<Integer, Integer> paints = new TreeMap<>();
            if (parts.length > 1 && !parts[1].isEmpty()) {
                for (String one : parts[1].split(",")) {
                    int colon = one.indexOf(':');
                    paints.put(Integer.parseInt(one.substring(0, colon)), Integer.parseInt(one.substring(colon + 1), 16));
                }
            }
            TreeSet<Integer> pictures = new TreeSet<>();
            if (parts.length > 2 && !parts[2].isEmpty()) {
                for (String one : parts[2].split(",")) {
                    pictures.add(Integer.parseInt(one));
                }
            }
            return new BoardLook(kinds, paints, pictures);
        } catch (RuntimeException damaged) {
            return NONE;
        }
    }

    private static String hex(int rgb) {
        return String.format(Locale.ROOT, "%06X", rgb & 0xFFFFFF);
    }
}
