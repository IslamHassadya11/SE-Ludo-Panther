package model;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The rules of what may be written in a chat: the chat with friends and the chat of an online match. The server
 * applies them to every message before anybody else sees it, so a changed game cannot go around them.
 * <ul>
 *     <li>A message is tidied first: signs that are not shown are taken out, rows of spaces become one space, and a
 *         message longer than {@link #MAX_LENGTH} signs is cut.</li>
 *     <li>A message with a bad word is not delivered. The words are looked for in English, Hebrew, Arabic, Russian
 *         and Spanish, also when they are hidden: written in capitals, with marks above the letters, with digits
 *         or signs in place of letters, with a letter repeated many times, or with dots and spaces between the
 *         letters.</li>
 * </ul>
 * This class only judges a text; who wrote it and what happens to a writer of many bad words is kept by
 * {@link ChatGuard}.
 */
public final class ChatRules {

    /** The longest message, in signs. */
    public static final int MAX_LENGTH = 200;

    /**
     * Words that are bad as a whole word only: a longer word that holds one of them is an ordinary word (a class is
     * no bad word). Words that name an animal or a thing as well are left out, so an honest message is not stopped.
     */
    private static final Set<String> WHOLE_WORDS = asCompared(
            // English
            "ass", "asshole", "bastard", "bitch", "cock", "cunt", "dick", "fag", "fuck", "fucker", "fucking", "fuk",
            "fck", "idiot", "moron", "motherfucker", "nigga", "nigger", "prick", "pussy", "retard", "shit", "shitty",
            "slut", "stfu", "whore",
            // Spanish
            "cabrón", "coño", "culo", "gilipollas", "hijodeputa", "hijoputa", "idiota", "imbécil", "joder",
            "maricón", "mierda", "pendejo", "puta", "puto",
            // Russian
            "бля", "блять", "блядь", "гандон", "говно", "дебил", "долбоёб", "жопа", "ебать", "идиот", "мудак",
            "пидор", "пизда", "сука", "сучка", "хуй", "шлюха",
            // Hebrew
            "בןזונה", "זונה", "זין", "חרא", "טמבל", "כוסאמק", "מזדיין", "מטומטם", "מניאק", "שרמוטה", "אידיוט",
            "דפוק", "מפגר", "תזדיין",
            // Arabic
            "أحمق", "حقير", "خرا", "زب", "شرموطة", "عاهرة", "غبي", "قحبة", "كس", "منيك");

    /**
     * Words that are bad wherever they stand inside a word: this finds a bad word with letters put in front of it or
     * behind it, and with a letter repeated. Only words that no ordinary word holds are here.
     */
    private static final List<java.util.regex.Pattern> ANYWHERE = anywhere("fuck", "shit", "bitch", "cunt", "nigger",
            "whore", "mierda", "joder", "пизд", "хуй", "бляд", "שרמוט", "כוסאמ", "شرموط", "قحب", "منيك");

    private static Set<String> asCompared(String... words) {
        java.util.Set<String> set = new java.util.HashSet<>();
        for (String word : words) {
            set.add(String.join("", words(word)));
        }
        return Set.copyOf(set);
    }

    private static List<java.util.regex.Pattern> anywhere(String... words) {
        List<java.util.regex.Pattern> patterns = new ArrayList<>();
        for (String word : words) {
            // Every letter may be repeated; a letter that is double in the word is there twice at least.
            int[] signs = String.join("", words(word)).codePoints().toArray();
            StringBuilder pattern = new StringBuilder();
            for (int i = 0; i < signs.length; ) {
                int run = 1;
                while (i + run < signs.length && signs[i + run] == signs[i]) {
                    run++;
                }
                pattern.append(java.util.regex.Pattern.quote(new String(Character.toChars(signs[i]))))
                        .append(run > 1 ? "{" + run + ",}" : "+");
                i += run;
            }
            patterns.add(java.util.regex.Pattern.compile(pattern.toString()));
        }
        return List.copyOf(patterns);
    }

    private ChatRules() {
    }

    /**
     * Tidies a message before it is judged and kept.
     *
     * @param raw the message as it was typed; may be {@code null}
     * @return the message without signs that are not shown, with single spaces, without spaces at its ends, and no
     *         longer than {@link #MAX_LENGTH} signs; an empty text for a message with nothing to show
     */
    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder kept = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < raw.length(); ) {
            int sign = raw.codePointAt(i);
            i += Character.charCount(sign);
            int type = Character.getType(sign);
            if (Character.isWhitespace(sign) || Character.isSpaceChar(sign)) {
                space = kept.length() > 0;
                continue;
            }
            // Signs that steer a screen or hide in a text are no part of a message.
            if (type == Character.CONTROL || type == Character.FORMAT || type == Character.PRIVATE_USE
                    || type == Character.SURROGATE || type == Character.UNASSIGNED) {
                continue;
            }
            if (space) {
                kept.append(' ');
                space = false;
            }
            kept.appendCodePoint(sign);
        }
        String text = kept.toString();
        if (text.codePointCount(0, text.length()) > MAX_LENGTH) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX_LENGTH)).stripTrailing();
        }
        return text;
    }

    /**
     * @param text a message
     * @return {@code true} if it holds a bad word, plain or hidden
     */
    public static boolean isBad(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        // Letters that were written apart, as in "f u c k" or "f.u.c.k", are read as one word too.
        StringBuilder singles = new StringBuilder();
        for (String word : words(text)) {
            if (isBadWord(word)) {
                return true;
            }
            word = squeezed(word);
            if (word.codePointCount(0, word.length()) == 1) {
                singles.append(word);
            } else {
                if (isBadWord(singles.toString())) {
                    return true;
                }
                singles.setLength(0);
            }
        }
        return isBadWord(singles.toString());
    }

    private static boolean isBadWord(String word) {
        if (word.isEmpty()) {
            return false;
        }
        if (WHOLE_WORDS.contains(word) || WHOLE_WORDS.contains(squeezed(word))) {
            return true;
        }
        for (java.util.regex.Pattern bad : ANYWHERE) {
            if (bad.matcher(word).find()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The words of a message as they are compared with the bad words.
     *
     * @param text a message
     * @return its words in small letters, without marks above or under the letters, and with the letters that
     *         digits and signs stand for
     */
    static List<String> words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        List<String> words = new ArrayList<>();
        // The letters of the word that is being read, and for each of them whether it was written as a sign.
        List<Integer> letters = new ArrayList<>();
        List<Boolean> signs = new ArrayList<>();
        for (int i = 0; i <= plain.length(); ) {
            int sign = i < plain.length() ? plain.codePointAt(i) : ' ';
            i += Character.charCount(sign);
            int type = Character.getType(sign);
            if (type == Character.NON_SPACING_MARK || type == Character.ENCLOSING_MARK
                    || type == Character.COMBINING_SPACING_MARK || sign == 0x0640) {
                // Accents, the points of Hebrew, the marks of Arabic and the line that stretches an Arabic word.
                continue;
            }
            if (Character.isLetter(sign)) {
                letters.add(sameLetter(sign));
                signs.add(false);
            } else if (letterFor(sign) != 0) {
                letters.add(letterFor(sign));
                signs.add(true);
            } else {
                addWord(letters, signs, words);
            }
        }
        return words;
    }

    /**
     * Ends the word that is being read. A row of digits and signs with no letter in it is a number, not a word; and
     * signs at the end of a word, as the "!" of "hi!", are no part of it.
     */
    private static void addWord(List<Integer> letters, List<Boolean> signs, List<String> words) {
        int from = 0;
        int to = letters.size();
        while (to > from && signs.get(to - 1)) {
            to--;
        }
        if (from < to) {
            StringBuilder word = new StringBuilder();
            for (int i = from; i < to; i++) {
                word.appendCodePoint(letters.get(i));
            }
            if (signs.subList(from, to).contains(Boolean.FALSE)) {
                words.add(word.toString());
            }
        }
        letters.clear();
        signs.clear();
    }

    /**
     * @return the letter as it is compared: the forms of one Arabic letter are one letter, and a Hebrew letter at
     *         the end of a word is the letter itself
     */
    private static int sameLetter(int letter) {
        return switch (letter) {
            case 'ة' -> 'ه';
            case 'ى' -> 'ي';
            case 'ך' -> 'כ';
            case 'ם' -> 'מ';
            case 'ן' -> 'נ';
            case 'ף' -> 'פ';
            case 'ץ' -> 'צ';
            default -> letter;
        };
    }

    /**
     * @return the letter a digit or a sign is written for inside a word, or 0 for a sign that ends a word
     */
    private static int letterFor(int sign) {
        return switch (sign) {
            case '0' -> 'o';
            case '1', '!', '|' -> 'i';
            case '3' -> 'e';
            case '4', '@' -> 'a';
            case '5', '$' -> 's';
            case '7', '+' -> 't';
            case '8' -> 'b';
            case '*' -> 'u';
            default -> 0;
        };
    }

    /**
     * @return the word with a letter that is repeated three times or more written once, as in "shiiiit"; a letter
     *         written twice stays, as in "ass"
     */
    private static String squeezed(String word) {
        StringBuilder out = new StringBuilder();
        int[] signs = word.codePoints().toArray();
        for (int i = 0; i < signs.length; ) {
            int run = 1;
            while (i + run < signs.length && signs[i + run] == signs[i]) {
                run++;
            }
            out.appendCodePoint(signs[i]);
            if (run == 2) {
                out.appendCodePoint(signs[i]);
            }
            i += run;
        }
        return out.toString();
    }
}
