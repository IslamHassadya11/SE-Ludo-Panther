package view;

import model.Game;
import model.Question;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static view.ComponentFinder.button;
import static view.ComponentFinder.find;

/**
 * Tests of the window in which the admin writes or changes a question. Its languages: English must be written, the
 * other languages are optional, each language keeps its own texts, and what is saved carries every language that was
 * written. Its look: the title on the ribbon, and the reason of each answer inside the card of that answer, where
 * the card of the correct answer holds the explanation. Skipped where no window can be made.
 */
class QuestionEditorTest {

    private static final Question EXISTING = new Question(7, "Which MVC part holds the rules?",
            List.of("Model", "View", "Controller", "Router"), 0, "The Model holds the rules.", Game.Level.MEDIUM,
            Question.Topic.MVC, List.of("", "It only shows.", "It only connects.", "There is no such part."),
            Map.of("he", new Question.Translation("איזה חלק של MVC מחזיק את החוקים?",
                    List.of("מודל", "תצוגה", "בקר", "נתב"), "המודל מחזיק את החוקים.", List.of())));

    private Popups.QuestionEditor editor;

    @AfterEach
    void close() {
        if (editor != null) {
            editor.dispose();
        }
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
    }

    /**
     * @return {@code true} (after opening the editor) if a window can be made here
     */
    private boolean open(Question existing) {
        if (GraphicsEnvironment.isHeadless()) {
            return false;
        }
        editor = new Popups.QuestionEditor(null, existing);
        return true;
    }

    /**
     * @return {@code true} if a paragraph of the window (shown or not yet) has these words
     */
    private boolean says(String words) {
        return find(editor, Widgets.Paragraph.class).stream().anyMatch(p -> p.getText().contains(words));
    }

    /** The question text, then the reason in the card of each of the four answers. */
    private List<JTextArea> areas() {
        return find(editor, JTextArea.class);
    }

    /**
     * Each language of the language key shows its own texts, and saving without a change returns the question with
     * its translations.
     */
    @Test
    void eachTabShowsItsOwnTexts() {
        if (!open(EXISTING)) {
            return;
        }
        assertEquals("Which MVC part holds the rules?", areas().get(0).getText());
        editor.showLanguage("he");
        assertEquals("איזה חלק של MVC מחזיק את החוקים?", areas().get(0).getText());
        assertEquals("מודל", find(editor, JTextField.class).get(0).getText());
        assertFalse(areas().get(0).getComponentOrientation().isLeftToRight(), "Hebrew is typed right to left");
        editor.showLanguage("es");
        assertEquals("", areas().get(0).getText(), "nothing written in Spanish yet");
        editor.showLanguage("en");
        assertTrue(areas().get(0).getComponentOrientation().isLeftToRight());
        editor.save();
        assertEquals(EXISTING, editor.result());
    }

    /**
     * A language that is written is saved with the question; one that is emptied is no longer part of it.
     */
    @Test
    void writtenLanguagesAreSaved() {
        if (!open(EXISTING)) {
            return;
        }
        editor.showLanguage("es");
        areas().get(0).setText("¿Qué parte de MVC contiene las reglas?");
        find(editor, JTextField.class).get(0).setText("Modelo");
        editor.showLanguage("he");
        areas().forEach(area -> area.setText(""));
        find(editor, JTextField.class).forEach(field -> field.setText(""));
        editor.save();
        Question saved = editor.result();
        assertNotNull(saved);
        assertEquals(java.util.Set.of("es"), saved.translations().keySet());
        assertEquals("¿Qué parte de MVC contiene las reglas?", saved.in("es").text());
        assertEquals(List.of("Modelo", "View", "Controller", "Router"), saved.in("es").answers());
        assertEquals(EXISTING.text(), saved.text());
    }

    /**
     * English must be written: a question with only another language is not saved, and English is shown with what is
     * missing.
     */
    @Test
    void englishIsRequired() {
        if (!open(null)) {
            return;
        }
        editor.showLanguage("es");
        areas().get(0).setText("¿Qué parte de MVC contiene las reglas?");
        editor.save();
        assertNull(editor.result());
        assertEquals("en", editor.shownLanguage(), "back on English");
        assertEquals("", areas().get(0).getText());
        assertTrue(says(Assets.Texts.get("editor.problem.NO_CORRECT_ANSWER")));
    }

    /**
     * A translation that breaks a rule is not saved: its language is shown with the problem under the language's
     * name.
     */
    @Test
    void aWrongTranslationIsExplained() {
        if (!open(EXISTING)) {
            return;
        }
        editor.showLanguage("ru");
        find(editor, JTextField.class).get(0).setText("x".repeat(Question.ANSWER_MAX + 1));
        editor.showLanguage("en");
        editor.save();
        assertNull(editor.result());
        assertEquals("ru", editor.shownLanguage(), "the language of the wrong translation is shown");
        assertTrue(says("Русский"));
        assertTrue(says(Assets.Texts.get("editor.problem.ANSWER_TOO_LONG").replace("{2}", String.valueOf(Question.ANSWER_MAX))));
    }

    /**
     * The language key lists the five languages of the game, English first, and choosing one shows its texts.
     */
    @Test
    void theLanguageKeyListsTheLanguages() {
        if (!open(EXISTING)) {
            return;
        }
        @SuppressWarnings("unchecked")
        JComboBox<Assets.Texts.Language> key = find(editor, JComboBox.class).stream()
                .filter(combo -> combo.getItemAt(0) instanceof Assets.Texts.Language).findFirst().orElseThrow();
        assertEquals(Assets.Texts.Language.values().length, key.getItemCount());
        assertEquals("en", key.getItemAt(0).code());
        assertEquals("en", ((Assets.Texts.Language) key.getSelectedItem()).code());
        for (int i = 0; i < key.getItemCount(); i++) {
            if (key.getItemAt(i).code().equals("he")) {
                key.setSelectedIndex(i);
            }
        }
        assertEquals("he", editor.shownLanguage());
        assertEquals("איזה חלק של MVC מחזיק את החוקים?", areas().get(0).getText());
    }

    /**
     * The title stands on the ribbon: EDIT QUESTION with the number of the question on its sticker, ADD QUESTION
     * without a sticker.
     */
    @Test
    void theTitleIsOnTheRibbon() {
        if (!open(EXISTING)) {
            return;
        }
        Decor.RibbonTitle title = find(editor, Decor.RibbonTitle.class).get(0);
        assertEquals("EDIT QUESTION", title.text());
        assertEquals("#7", title.sticker());
        assertTrue(title.getPreferredSize().width > 300);
        editor.dispose();
        open(null);
        Decor.RibbonTitle added = find(editor, Decor.RibbonTitle.class).get(0);
        assertEquals("ADD QUESTION", added.text());
        assertNull(added.sticker());
    }

    /**
     * The reason of each answer is written in the card of that answer: the card of the correct answer holds the
     * explanation, the others why they are wrong. Marking another answer correct moves the explanation into its
     * card, brings the reason of the answer that is wrong again back, and is saved that way.
     */
    @Test
    void theExplanationIsInTheCardOfTheCorrectAnswer() {
        if (!open(EXISTING)) {
            return;
        }
        assertEquals(5, areas().size(), "the question and four reasons, no separate explanation");
        assertEquals("The Model holds the rules.", areas().get(1).getText());
        assertEquals("It only shows.", areas().get(2).getText());
        assertEquals("There is no such part.", areas().get(4).getText());

        editor.markCorrect(2);
        assertEquals("The Model holds the rules.", areas().get(3).getText(), "the explanation moved to answer C");
        assertEquals("", areas().get(1).getText(), "answer A has no reason yet");
        assertEquals("It only shows.", areas().get(2).getText());
        areas().get(1).setText("The Model is not the part that connects.");
        editor.markCorrect(0);
        assertEquals("The Model holds the rules.", areas().get(1).getText(), "and back again");
        assertEquals("It only connects.", areas().get(3).getText(), "the reason of answer C is back");

        editor.markCorrect(2);
        assertEquals("The Model is not the part that connects.", areas().get(1).getText(), "what was typed is kept");
        editor.save();
        Question saved = editor.result();
        assertNotNull(saved);
        assertEquals(2, saved.correctIndex());
        assertEquals("The Model holds the rules.", saved.explanation());
        assertEquals("The Model is not the part that connects.", saved.whyWrong(0));
        assertEquals("It only shows.", saved.whyWrong(1));
        assertEquals("", saved.whyWrong(2), "the correct answer has no reason of being wrong");
    }
}
