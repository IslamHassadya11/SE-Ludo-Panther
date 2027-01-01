package view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the print window of the game: Print gives the chosen printer and the number of copies, Cancel gives
 * nothing, the window opens on the printer the computer usually uses, and the copies stay between one and the most.
 */
class PrintWindowTest {

    private static final List<String> PRINTERS = List.of("Office printer", "Lab printer", "Home printer");

    /**
     * Opens the print window and, once it is on the screen, lets the test press its keys.
     *
     * @param usual the place of the printer the computer usually uses
     * @param keys  what the test does in the open window
     * @return what the window gave back
     */
    private static Optional<PrintWindow.Choice> open(int usual, Consumer<Container> keys) throws Exception {
        Assets.Texts.setLanguage(Assets.Texts.Language.ENGLISH);
        Object[] result = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            Timer timer = new Timer(200, null);
            timer.addActionListener(e -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog dialog && dialog.isShowing() && named(dialog, "printGo") != null) {
                        timer.stop();
                        keys.accept(dialog);
                        return;
                    }
                }
            });
            timer.start();
            result[0] = PrintWindow.ask(new JPanel(), "My report", null, 2, PRINTERS, usual);
            timer.stop();
        });
        @SuppressWarnings("unchecked")
        Optional<PrintWindow.Choice> choice = (Optional<PrintWindow.Choice>) result[0];
        return choice;
    }

    private static Component named(Container box, String name) {
        for (Component part : box.getComponents()) {
            if (name.equals(part.getName())) {
                return part;
            }
            if (part instanceof Container inner) {
                Component found = named(inner, name);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void press(Container window, String name) {
        ((AbstractButton) named(window, name)).doClick();
    }

    /**
     * Print gives the printer chosen in the list and the copies counted with the plus key.
     */
    @Test
    void printGivesTheChosenPrinterAndCopies() throws Exception {
        Optional<PrintWindow.Choice> choice = open(0, window -> {
            ((JComboBox<?>) named(window, "printers")).setSelectedIndex(1);
            press(window, "printMore");
            press(window, "printMore");
            press(window, "printGo");
        });
        assertEquals(new PrintWindow.Choice(1, 3), choice.orElseThrow());
    }

    /**
     * Cancel gives nothing, whatever was chosen before it.
     */
    @Test
    void cancelGivesNothing() throws Exception {
        Optional<PrintWindow.Choice> choice = open(0, window -> {
            press(window, "printMore");
            press(window, "printCancel");
        });
        assertTrue(choice.isEmpty());
    }

    /**
     * The window opens on the printer the computer usually uses, with one copy.
     */
    @Test
    void theWindowOpensOnTheUsualPrinterWithOneCopy() throws Exception {
        Optional<PrintWindow.Choice> choice = open(2, window -> press(window, "printGo"));
        assertEquals(new PrintWindow.Choice(2, 1), choice.orElseThrow());
    }

    /**
     * The copies stay between one and the most: the minus key is off at one copy, and the plus key stops at the
     * most copies.
     */
    @Test
    void theCopiesStayBetweenOneAndTheMost() throws Exception {
        boolean[] lessAtOne = new boolean[1];
        Optional<PrintWindow.Choice> choice = open(0, window -> {
            lessAtOne[0] = named(window, "printLess").isEnabled();
            for (int i = 0; i < PrintWindow.MOST_COPIES + 5; i++) {
                press(window, "printMore");
            }
            press(window, "printGo");
        });
        assertFalse(lessAtOne[0], "one copy cannot go lower");
        assertEquals(PrintWindow.MOST_COPIES, choice.orElseThrow().copies());
    }
}
