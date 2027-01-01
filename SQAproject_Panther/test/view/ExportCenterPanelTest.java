package view;

import org.junit.jupiter.api.Test;

import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Export and Import center: the six cards with the kinds of file that go out and come in, the one
 * OPEN key of each card and what it tells, Back, the line under the cards, and that the screen fits a small
 * window in every language.
 */
class ExportCenterPanelTest {

    /** Keeps what the screen tells its listener. */
    private static final class Heard implements ExportCenterPanel.Listener {
        private final List<String> said = new ArrayList<>();

        @Override
        public void exportCenterClosed() {
            said.add("closed");
        }

        @Override
        public void exportCenterChosen(ExportCenterPanel.Thing thing) {
            said.add(thing.name());
        }
    }

    private static ExportCenterPanel screen(Heard heard) {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        ExportCenterPanel screen = new ExportCenterPanel();
        screen.setListener(heard);
        return screen;
    }

    /**
     * Questions, boards and the game history go out and come in, so their cards show their kinds of file twice,
     * under two tags; a report only goes out, so its card shows its kinds once, under one tag.
     */
    @Test
    void aCardShowsWhatGoesOutAndWhatComesIn() {
        ExportCenterPanel screen = screen(new Heard());
        assertEquals(List.of("Questions", "CSV", "EXCEL", "CSV", "EXCEL"),
                screen.textsOf(ExportCenterPanel.Thing.QUESTIONS));
        assertEquals(List.of("Boards", "FILE", "CODE", "FILE", "CODE"), screen.textsOf(ExportCenterPanel.Thing.BOARDS));
        assertEquals(List.of("Game history", "CSV", "EXCEL", "CSV", "EXCEL"),
                screen.textsOf(ExportCenterPanel.Thing.HISTORY));
        assertEquals(List.of("Player reports", "PDF", "EXCEL", "CSV"), screen.textsOf(ExportCenterPanel.Thing.PLAYERS));
        assertEquals(List.of("Lecturer report", "PDF", "EXCEL", "CSV"),
                screen.textsOf(ExportCenterPanel.Thing.LECTURER));
        assertEquals(List.of("System report", "PDF", "EXCEL", "CSV"), screen.textsOf(ExportCenterPanel.Thing.SYSTEM));
        for (ExportCenterPanel.Thing thing : ExportCenterPanel.Thing.values()) {
            assertEquals(thing.comesIn() ? 2 : 1, screen.tagsOf(thing), thing.name());
        }
    }

    /**
     * Every card has one OPEN key, and pressing it tells where to go; Back tells that the center was closed.
     */
    @Test
    void openTellsWhereToGoAndBackCloses() {
        Heard heard = new Heard();
        ExportCenterPanel screen = screen(heard);
        List<String> expected = new ArrayList<>();
        for (ExportCenterPanel.Thing thing : ExportCenterPanel.Thing.values()) {
            assertEquals("OPEN", screen.keyOf(thing).getText());
            assertTrue(screen.keyOf(thing).isEnabled());
            screen.keyOf(thing).doClick();
            expected.add(thing.name());
        }
        assertEquals(expected, heard.said);
        ComponentFinder.button(screen, Assets.Texts.get("common.back")).doClick();
        assertEquals("closed", heard.said.get(heard.said.size() - 1));
    }

    /**
     * The line under the cards is empty at first and shows what was written.
     */
    @Test
    void theLineUnderTheCardsSaysWhatWasWritten() {
        ExportCenterPanel screen = screen(new Heard());
        assertEquals(" ", screen.noteText());
        screen.showNote("player_reports.pdf was saved.", true);
        assertEquals("player_reports.pdf was saved.", screen.noteText());
        screen.showNote(null, true);
        assertEquals(" ", screen.noteText());
    }

    /**
     * The whole screen fits a window of 1280 by 720 in every language, so nothing has to be scrolled: where it
     * needs more room it is drawn smaller, never under FitPane.SMALLEST of its size.
     */
    @Test
    void theScreenFitsASmallWindowInEveryLanguage() {
        try {
            for (Assets.Texts.Language language : Assets.Texts.Language.values()) {
                Assets.Texts.setLanguage(language);
                Dimension needs = new ExportCenterPanel().getPreferredSize();
                assertTrue(needs.width * FitPane.SMALLEST <= 1264 && needs.height * FitPane.SMALLEST <= 690,
                        language + " needs " + needs);
            }
        } finally {
            Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        }
    }
}
