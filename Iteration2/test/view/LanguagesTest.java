package view;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the four languages (FR-06): every text exists in English, Hebrew, Arabic and Russian, no translation is
 * empty, and every translation uses the same values ({0}, {1}, ...) as the English text, so no name or number goes
 * missing. Hebrew and Arabic are right to left; English and Russian are left to right.
 */
class LanguagesTest {

    /** Texts where a translation may leave out a value because the language says it in words ("one panther"). */
    private static final Set<String> WORDS_INSTEAD_OF_NUMBER = Set.of("awards.MOST_RUTHLESS.one",
            "awards.BIG_BRAIN.one", "awards.UNLUCKIEST.one", "awards.MARATHON.one", "over.nobodyFinished",
            "over.winsQuit");

    /**
     * Reads one language file.
     */
    private static Properties load(Assets.Texts.Language language) throws IOException {
        Properties p = new Properties();
        try (InputStream in = Assets.class.getResourceAsStream("texts_" + language.code() + ".properties")) {
            assertNotNull(in, "the file of " + language);
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p;
    }

    /**
     * The program has exactly these four languages.
     */
    @Test
    void fourLanguages() {
        assertEquals(List.of("en", "he", "ar", "ru"),
                Arrays.stream(Assets.Texts.Language.values()).map(Assets.Texts.Language::code).toList());
    }

    /**
     * Hebrew and Arabic are right to left; English and Russian are left to right.
     */
    @Test
    void readingDirections() {
        assertFalse(Assets.Texts.Language.ENGLISH.isRightToLeft());
        assertTrue(Assets.Texts.Language.HEBREW.isRightToLeft());
        assertTrue(Assets.Texts.Language.ARABIC.isRightToLeft());
        assertFalse(Assets.Texts.Language.RUSSIAN.isRightToLeft());
        assertEquals("Русский", Assets.Texts.Language.RUSSIAN.nativeName());
    }

    /**
     * Every English text is translated into every language, nothing is empty and nothing extra exists.
     */
    @Test
    void everyTextIsTranslated() throws IOException {
        Properties english = load(Assets.Texts.Language.ENGLISH);
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Properties other = load(language);
            assertEquals(english.stringPropertyNames(), other.stringPropertyNames(), language + " has the same texts");
            for (String key : english.stringPropertyNames()) {
                assertFalse(other.getProperty(key).isBlank(), language + " " + key + " is empty");
            }
        }
    }

    /**
     * Every translation uses the same values as the English text.
     */
    @Test
    void translationsKeepTheValues() throws IOException {
        Properties english = load(Assets.Texts.Language.ENGLISH);
        for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
            Properties other = load(language);
            for (String key : english.stringPropertyNames()) {
                if (WORDS_INSTEAD_OF_NUMBER.contains(key)) {
                    continue;
                }
                assertEquals(values(english.getProperty(key)), values(other.getProperty(key)), language + " " + key);
            }
        }
    }

    /**
     * The Russian texts are really Russian: most of them have Cyrillic letters.
     */
    @Test
    void russianTextsAreInRussian() throws IOException {
        Properties russian = load(Assets.Texts.Language.RUSSIAN);
        long cyrillic = russian.stringPropertyNames().stream()
                .filter(k -> russian.getProperty(k).chars().anyMatch(c -> Character.UnicodeBlock.of(c)
                        == Character.UnicodeBlock.CYRILLIC)).count();
        assertTrue(cyrillic > russian.size() * 0.8, cyrillic + " of " + russian.size());
    }

    /**
     * The values {0}, {1}, ... used in a text.
     */
    private static Set<String> values(String text) {
        Set<String> found = new TreeSet<>();
        Matcher m = Pattern.compile("\\{\\d}").matcher(text);
        while (m.find()) {
            found.add(m.group());
        }
        return found;
    }
}
