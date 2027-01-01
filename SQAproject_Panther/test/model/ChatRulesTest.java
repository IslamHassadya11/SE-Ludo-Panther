package model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The rules of what may be written in a chat: a message is tidied, and a message with a bad word is found in the
 * five languages of the game, also when the word is hidden, while honest messages pass.
 */
class ChatRulesTest {

    /**
     * Tidying takes out the signs that are not shown, makes rows of spaces one space, and cuts a long message.
     */
    @Test
    void aMessageIsTidied() {
        assertAll(
                () -> assertEquals("hi there you", ChatRules.clean("  hi \u200b  there\n\tyou  ")),
                () -> assertEquals("", ChatRules.clean(null)),
                () -> assertEquals("", ChatRules.clean(" \n\t\u200e ")),
                () -> assertEquals(ChatRules.MAX_LENGTH, ChatRules.clean("x".repeat(500)).length()),
                () -> assertEquals("שלום לכולם", ChatRules.clean("שלום   לכולם")),
                () -> assertEquals("<b>bold</b> & more", ChatRules.clean("<b>bold</b> & more"),
                        "signs of a page are kept as they were written"));
    }

    /**
     * Honest messages pass: words that only hold the letters of a bad word, numbers, names and ordinary words of the
     * other languages.
     */
    @Test
    void honestMessagesPass() {
        for (String text : List.of("finish it", "push it now", "good game", "class starts at 8", "room 455", "hi!",
                "assassin", "Scrum master", "computadora", "nice roll!!", "כוס מים", "ребята, удачи", "bass",
                "I pass", "1 2 3 go", "que disputa", "שלום לכולם", "مرحبا يا شباب", "analysis", "cocktail", "",
                "   ", "gg wp", "Good luck!", "You too. No mercy.")) {
            assertFalse(ChatRules.isBad(text), text);
        }
        assertFalse(ChatRules.isBad(null));
    }

    /**
     * Bad words are found in English, Spanish, Russian, Hebrew and Arabic.
     */
    @Test
    void badWordsAreFoundInTheFiveLanguages() {
        for (String text : List.of("fuck", "you idiot", "motherfucker", "mierda", "eres una puta", "coño", "сука",
                "хуй", "пиздец", "שרמוטה", "יא בן זונה", "כוסאמק", "شرموطة", "قحبة", "يا كس")) {
            assertTrue(ChatRules.isBad(text), text);
        }
    }

    /**
     * A hidden bad word is found too: capitals, marks above the letters, digits and signs for letters, a repeated
     * letter, dots and spaces between the letters, and a sign at the end.
     */
    @Test
    void hiddenBadWordsAreFound() {
        for (String text : List.of("FUCK you", "f u c k", "f.u.c.k", "fuuuuck", "fuuck", "sh1t", "$hit", "shiiit!",
                "b!tch", "you idiot!", "MIERDA", "ХУЙ тебе", "a$$hole", "f*ck", "niggger", "stfu", "wtfuckk",
                "شَرْمُوطَة", "שַׁרְמוּטָה")) {
            assertTrue(ChatRules.isBad(text), text);
        }
    }

    /**
     * The words of a message are compared in small letters, without marks, and a number is no word.
     */
    @Test
    void theWordsOfAMessageAsTheyAreCompared() {
        assertAll(
                () -> assertEquals(List.of("hello", "world"), ChatRules.words("Héllo, WORLD!")),
                () -> assertEquals(List.of("room"), ChatRules.words("room 455")),
                () -> assertEquals(List.of("shit"), ChatRules.words("$h1t")),
                () -> assertEquals(List.of("a", "b"), ChatRules.words("a.b")));
    }
}
