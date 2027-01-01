package model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The helper panther: ready answers to the questions of a player about the rules and the screens of the game. The
 * answers are not made up by the program; they are read from a text file, one file for a language, so the team can
 * change every word without changing the code. A question the player types is matched with the answers by the words
 * it holds; a question no answer fits gets the answer that tells the player whom to write to.
 *
 * <p>The file has one block for each answer: a name in square brackets, then lines that start with {@code keys:},
 * {@code ready:}, {@code live:} and {@code answer:}. Lines that start with {@code #} are notes.
 */
public final class Helper {

    /**
     * One ready answer.
     *
     * @param name   the name of the answer in the file
     * @param keys   the words and short phrases that lead to it, as they are compared
     * @param ready  the question as it stands on a ready key, or an empty text
     * @param answer what the panther says
     * @param live   {@code true} if the panther first says what is happening in the match
     */
    public record Entry(String name, List<String> keys, String ready, String answer, boolean live) {

        /** Makes the list unmodifiable. */
        public Entry {
            keys = List.copyOf(keys);
        }
    }

    /**
     * What the panther says to a question.
     *
     * @param text  the answer
     * @param known {@code true} if a ready answer fitted the question; {@code false} for the answer that says to
     *              try other words or to write to the team
     */
    public record Reply(String text, boolean known) {
    }

    private static final String GREETING = "greeting";
    private static final String FALLBACK = "fallback";

    private final List<Entry> entries;
    private final String greeting;
    private final String fallback;

    private Helper(List<Entry> entries, String greeting, String fallback) {
        this.entries = List.copyOf(entries);
        this.greeting = greeting;
        this.fallback = fallback;
    }

    /**
     * Reads the answers from the lines of a helper file.
     *
     * @param lines the lines of the file
     * @return the helper with these answers; a file with no answers gives a helper that only knows its last answer
     */
    public static Helper parse(List<String> lines) {
        List<Entry> entries = new ArrayList<>();
        String greeting = "";
        String fallback = "";
        String name = null;
        List<String> keys = new ArrayList<>();
        String ready = "";
        String answer = "";
        boolean live = false;
        List<String> all = new ArrayList<>(lines == null ? List.of() : lines);
        // A last, empty block closes the block before it.
        all.add("[]");
        for (String raw : all) {
            String line = raw == null ? "" : raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                if (name != null && !answer.isEmpty()) {
                    if (name.equals(GREETING)) {
                        greeting = answer;
                    } else if (name.equals(FALLBACK)) {
                        fallback = answer;
                    } else {
                        entries.add(new Entry(name, keys, ready, answer, live));
                    }
                }
                name = line.substring(1, line.length() - 1).strip();
                keys = new ArrayList<>();
                ready = "";
                answer = "";
                live = false;
                continue;
            }
            int colon = line.indexOf(':');
            if (name == null || colon < 0) {
                continue;
            }
            String what = line.substring(0, colon).strip().toLowerCase(Locale.ROOT);
            String value = line.substring(colon + 1).strip();
            switch (what) {
                case "keys" -> {
                    for (String key : value.split(",")) {
                        String plain = plain(key);
                        if (!plain.isEmpty()) {
                            keys.add(plain);
                        }
                    }
                }
                case "ready" -> ready = value;
                case "answer" -> answer = value;
                case "live" -> live = value.equalsIgnoreCase("yes");
                default -> {
                    // A line this version does not know is left out.
                }
            }
        }
        return new Helper(entries, greeting, fallback);
    }

    /**
     * @return what the panther says when the talk opens, or an empty text if the file has none
     */
    public String greeting() {
        return greeting;
    }

    /**
     * @return the questions of the ready keys, in the order of the file
     */
    public List<String> readyQuestions() {
        List<String> questions = new ArrayList<>();
        for (Entry entry : entries) {
            if (!entry.ready().isEmpty()) {
                questions.add(entry.ready());
            }
        }
        return List.copyOf(questions);
    }

    /**
     * @return every ready answer, in the order of the file
     */
    public List<Entry> entries() {
        return entries;
    }

    /**
     * Answers a question.
     *
     * @param question  what the player typed, or the words of a ready key
     * @param situation what is happening in the match right now, in the words of the game, or {@code null} outside
     *                  a match; an answer marked live starts with it
     * @return the answer that fits best, or the last answer if none fits
     */
    public Reply reply(String question, String situation) {
        String asked = plain(question);
        Entry best = null;
        int bestScore = 0;
        for (Entry entry : entries) {
            int score = plain(entry.ready()).equals(asked) && !asked.isEmpty() ? 1000 : score(asked, entry);
            if (score > bestScore) {
                bestScore = score;
                best = entry;
            }
        }
        if (best == null) {
            return new Reply(fallback, false);
        }
        boolean now = best.live() && situation != null && !situation.isBlank();
        return new Reply(now ? situation.strip() + " " + best.answer() : best.answer(), true);
    }

    /**
     * How well an answer fits a question: a key that stands in the question as it is counts most, the more words it
     * has the more; a key whose words all stand somewhere in the question counts a little.
     */
    private static int score(String asked, Entry entry) {
        if (asked.isEmpty()) {
            return 0;
        }
        String padded = " " + asked + " ";
        List<String> words = List.of(asked.split(" "));
        int score = 0;
        for (String key : entry.keys()) {
            String[] parts = key.split(" ");
            if (padded.contains(" " + key + " ")) {
                score += 2 * parts.length + 1;
            } else if (parts.length > 1 && words.containsAll(List.of(parts))) {
                score += parts.length;
            }
        }
        return score;
    }

    /**
     * @param text a text
     * @return the text as it is compared: small letters, no marks above or under the letters of Hebrew and Arabic,
     *         no punctuation, one space between the words
     */
    static String plain(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (char ch : text.toLowerCase(Locale.ROOT).toCharArray()) {
            boolean mark = ch >= '\u0591' && ch <= '\u05C7' || ch >= '\u064B' && ch <= '\u0652' || ch == '\u0640';
            if (mark || ch == '\'' || ch == '\u2019') {
                continue;
            }
            out.append(Character.isLetterOrDigit(ch) ? ch : ' ');
        }
        return out.toString().strip().replaceAll(" +", " ");
    }
}
