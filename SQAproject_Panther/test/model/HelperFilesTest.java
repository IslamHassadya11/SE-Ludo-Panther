package model;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The answers files of the helper panther, in English, Arabic and Hebrew, can be read, and each of them answers
 * its own ready questions and names the address to write to.
 */
class HelperFilesTest {

    private static Helper read(String code) throws IOException {
        // The files are read as the game reads them: from beside its classes.
        try (java.io.InputStream in = HelperFilesTest.class.getResourceAsStream("/view/help/helper_" + code
                + ".txt")) {
            if (in == null) {
                throw new IOException("No answers file for " + code);
            }
            return Helper.parse(List.of(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")));
        }
    }

    /**
     * Every file has a greeting, the same number of answers, four ready questions or more, and keys for each answer.
     */
    @Test
    void everyFileIsWhole() throws IOException {
        int answers = read("en").entries().size();
        for (String code : List.of("en", "ar", "he", "ru", "es")) {
            Helper helper = read(code);
            assertAll(code,
                    () -> assertFalse(helper.greeting().isBlank(), "a greeting"),
                    () -> assertEquals(answers, helper.entries().size(), "the same answers in every language"),
                    () -> assertTrue(helper.readyQuestions().size() >= 4, "four ready questions"),
                    () -> assertTrue(helper.entries().stream().noneMatch(entry -> entry.keys().isEmpty()),
                            "every answer has keys"));
        }
    }

    /**
     * A ready question gets its own answer, and a question nothing fits gets the answer with the address.
     */
    @Test
    void readyQuestionsAndTheLastAnswer() throws IOException {
        for (String code : List.of("en", "ar", "he", "ru", "es")) {
            Helper helper = read(code);
            for (Helper.Entry entry : helper.entries()) {
                if (!entry.ready().isEmpty()) {
                    assertTrue(helper.reply(entry.ready(), null).text().endsWith(entry.answer()), code + ": "
                            + entry.name());
                }
            }
            Helper.Reply unknown = helper.reply("zzzz qqqq", null);
            assertAll(code,
                    () -> assertFalse(unknown.known()),
                    () -> assertTrue(unknown.text().contains("islamhassadya11@gmail.com")));
        }
    }

    /**
     * Questions typed in Arabic and in Hebrew find their answers by their own words.
     */
    @Test
    void arabicAndHebrewQuestionsAreAnswered() throws IOException {
        Helper arabic = read("ar");
        Helper hebrew = read("he");
        assertAll(
                () -> assertEquals("block", name(arabic, "\u0645\u0627 \u0647\u0648 \u0627\u0644\u062d\u0627\u062c\u0632 "
                        + "\u0627\u0644\u0645\u0632\u062f\u0648\u062c\u061f")),
                () -> assertEquals("block", name(hebrew, "\u05de\u05d4 \u05d6\u05d4 \u05d7\u05e1\u05d9\u05de\u05d4 "
                        + "\u05db\u05e4\u05d5\u05dc\u05d4?")));
    }

    /**
     * Questions typed in Russian and in Spanish find their answers by their own words.
     */
    @Test
    void russianAndSpanishQuestionsAreAnswered() throws IOException {
        Helper russian = read("ru");
        Helper spanish = read("es");
        assertAll(
                () -> assertEquals("block", name(russian, "\u0447\u0442\u043e \u0442\u0430\u043a\u043e\u0435 "
                        + "\u0434\u0432\u043e\u0439\u043d\u043e\u0439 \u0431\u043b\u043e\u043a?")),
                () -> assertEquals("star", name(russian, "\u0447\u0442\u043e \u0434\u0435\u043b\u0430\u0435\u0442 "
                        + "\u0437\u0432\u0435\u0437\u0434\u0430?")),
                () -> assertEquals("block", name(spanish, "\u00bfQu\u00e9 es un bloqueo doble?")),
                () -> assertEquals("castle.leave", name(spanish, "\u00bfC\u00f3mo salgo del castillo?")));
    }

    private static String name(Helper helper, String question) {
        String answer = helper.reply(question, null).text();
        return helper.entries().stream().filter(entry -> entry.answer().equals(answer)).map(Helper.Entry::name)
                .findFirst().orElse("");
    }
}
