package view;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPasswordField;
import javax.swing.JToggleButton;
import javax.swing.text.JTextComponent;
import java.awt.Component;
import java.awt.Container;
import java.awt.KeyboardFocusManager;
import java.awt.event.KeyEvent;

/**
 * Reads the control that has the keyboard focus (accessibility): moving with Tab through any screen or window says the
 * name of each button, choice and text field, and changing a choice says the new one. The program installs it once; while
 * {@link Speech} is off it says nothing. What is typed into a password field is never read.
 */
public final class FocusReader {

    /** A control with this client property is not read right after its window was announced (the window reads it). */
    static final String READ_BY_WINDOW = "panther.readByWindow";

    /**
     * Only static methods; no objects of this class are created.
     */
    private FocusReader() {
    }

    /**
     * Starts listening to the keyboard focus of the whole program.
     *
     * @param onToggle run when F2 is pressed on any screen: it switches reading aloud on or off
     */
    public static void install(Runnable onToggle) {
        KeyboardFocusManager manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        manager.addPropertyChangeListener("focusOwner", e -> {
            if (e.getNewValue() instanceof Component focused) {
                read(focused);
            }
        });
        manager.addKeyEventDispatcher(e -> {
            if (e.getID() == KeyEvent.KEY_PRESSED && e.getKeyCode() == KeyEvent.VK_F2) {
                onToggle.run();
                return true;
            }
            if (e.getID() == KeyEvent.KEY_RELEASED && Speech.isOn() && isChoice(e.getComponent())
                    && changesChoice(e.getKeyCode())) {
                Component choice = e.getComponent();
                Speech.sayNow(() -> describe(choice));
            }
            return false;
        });
    }

    private static boolean isChoice(Component c) {
        return c instanceof JToggleButton || c instanceof JComboBox;
    }

    private static boolean changesChoice(int key) {
        return key == KeyEvent.VK_SPACE || key == KeyEvent.VK_UP || key == KeyEvent.VK_DOWN || key == KeyEvent.VK_LEFT
                || key == KeyEvent.VK_RIGHT;
    }

    /**
     * Reads a control that just got the focus: at once, or after the announcement of a window that just opened.
     */
    private static void read(Component focused) {
        if (!Speech.isOn() || HoverReader.isHovered(focused)) {
            // A control clicked with the mouse was already read when the mouse came onto it.
            return;
        }
        if (!Speech.justAnnounced()) {
            Speech.sayNow(() -> describe(focused));
        } else if (!(focused instanceof JComponent c && c.getClientProperty(READ_BY_WINDOW) != null)) {
            Speech.say(() -> describe(focused));
        }
    }

    /**
     * @param c a control
     * @return what it is called and what it is, such as "Player 1, name, text field", or an empty text for something that
     *         is not a control
     */
    static String describe(Component c) {
        AccessibleContext context = c.getAccessibleContext();
        if (context == null) {
            return "";
        }
        String name = context.getAccessibleName();
        if ((name == null || name.isBlank()) && c instanceof JComponent j) {
            name = j.getToolTipText();
        }
        String called = name == null || name.isBlank() ? "" : name + ", ";
        if (c instanceof JPasswordField) {
            return called + Assets.Texts.get("read.password");
        }
        if (c instanceof JTextComponent text) {
            return called + Assets.Texts.get("read.textField") + (text.getText().isBlank() ? "" : ": " + text.getText());
        }
        if (c instanceof JComboBox<?> box) {
            Object chosen = box.getSelectedItem();
            String value = chosen instanceof Assets.Texts.Language language ? language.nativeName()
                    : String.valueOf(chosen);
            return called + Assets.Texts.get("read.list") + ": " + value;
        }
        if (c instanceof JToggleButton toggle) {
            return called + Assets.Texts.get(toggle.isSelected() ? "read.chosen" : "read.notChosen");
        }
        if (c instanceof AbstractButton) {
            return called + Assets.Texts.get("read.button");
        }
        return context.getAccessibleRole() == AccessibleRole.TABLE ? called + Assets.Texts.get("read.table") : "";
    }

    /**
     * Gives the focus to the first control of a screen, so a player who uses the keyboard starts at its beginning.
     *
     * @param screen the screen
     * @return {@code true} if it has a control that took the focus
     */
    public static boolean focusFirst(Container screen) {
        for (Component child : screen.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            boolean control = child instanceof AbstractButton || child instanceof JTextComponent
                    || child instanceof JComboBox;
            if (control && child.isEnabled() && child.isFocusable()) {
                return child.requestFocusInWindow();
            }
            if (child instanceof Container inner && focusFirst(inner)) {
                return true;
            }
        }
        return false;
    }
}
