package view;

import javax.accessibility.AccessibleContext;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JToggleButton;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.table.JTableHeader;
import javax.swing.text.JTextComponent;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Reads aloud what is under the mouse pointer, like the narrator of a game: moving the mouse onto a button, a title,
 * a label, a text field, a choice, a row of a table or a panther on the board says what is written there. The pointer is
 * followed on every screen and in every window of the program.
 * <p>
 * It waits a moment on each thing, so sweeping the mouse across the screen does not read everything on the way, and it
 * reads each thing once until the pointer moves to something else. A click on a choice says its new state. While
 * reading aloud is off ({@link Speech#isOn()}) it says nothing. What is typed into a password field is never read.
 */
public final class HoverReader {

    /** How long the pointer must rest on something before it is read. */
    private static final int SETTLE_MILLIS = 200;
    /** The names of the fields in which the program's own painted components keep the words they show. */
    private static final String[] TEXT_FIELDS = {"text", "title", "label", "caption", "word"};

    /** What is under the pointer now: the component and the words read for it. */
    private record Spot(Component component, String text) {
    }

    /** What was read last (or is about to be read), or {@code null} while the pointer is on nothing readable. */
    private static Spot current;
    private static final Timer SETTLE = new Timer(SETTLE_MILLIS, e -> readCurrent());

    static {
        SETTLE.setRepeats(false);
    }

    /**
     * Only static methods; no objects of this class are created.
     */
    private HoverReader() {
    }

    /**
     * Starts following the mouse in the whole program. The program calls it once.
     */
    public static void install() {
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event instanceof MouseEvent mouse) {
                handle(mouse);
            }
        }, AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK);
    }

    /**
     * @param c a component
     * @return {@code true} if the pointer is on it now, so a click on it already had it read
     */
    static boolean isHovered(Component c) {
        Spot spot = current;
        return c != null && spot != null && SwingUtilities.isDescendingFrom(spot.component(), c);
    }

    /**
     * Follows one mouse event.
     */
    private static void handle(MouseEvent e) {
        if (!Speech.isOn()) {
            current = null;
            SETTLE.stop();
            return;
        }
        int id = e.getID();
        if (id == MouseEvent.MOUSE_CLICKED) {
            // A choice says its new state after the click has changed it.
            SwingUtilities.invokeLater(HoverReader::readAfterClick);
            return;
        }
        if (id != MouseEvent.MOUSE_MOVED && id != MouseEvent.MOUSE_ENTERED && id != MouseEvent.MOUSE_DRAGGED) {
            return;
        }
        Component source = e.getComponent();
        if (source == null || !source.isShowing()) {
            return;
        }
        Window window = source instanceof Window w ? w : SwingUtilities.getWindowAncestor(source);
        if (window == null) {
            return;
        }
        Point at = SwingUtilities.convertPoint(source, e.getPoint(), window);
        Spot spot = spotAt(window, at);
        if (spot == null) {
            // Nothing readable here: the next thing is read when the pointer gets to it.
            current = null;
            SETTLE.stop();
            return;
        }
        Spot before = current;
        if (before != null && before.component() == spot.component() && before.text().equals(spot.text())) {
            return;
        }
        current = spot;
        SETTLE.restart();
    }

    /**
     * Reads what the pointer rests on.
     */
    private static void readCurrent() {
        Spot spot = current;
        if (spot != null && Speech.isOn() && spot.component().isShowing()) {
            String text = spot.text();
            Speech.sayNow(() -> text);
        }
    }

    /**
     * After a click: a choice under the pointer (a toggle key or a two-word switch) says its new state.
     */
    private static void readAfterClick() {
        Spot spot = current;
        if (spot == null || !Speech.isOn()) {
            return;
        }
        Component c = spot.component();
        if (c instanceof JToggleButton || c instanceof Keys.TwoWay || c instanceof JComboBox) {
            String text = textOf(c, null);
            if (text != null && !text.isBlank()) {
                current = new Spot(c, text);
                SETTLE.stop();
                Speech.sayNow(() -> text);
            }
        }
    }

    // ------------------------------------------------------------------ finding what is under the pointer

    /**
     * @param window the window under the pointer
     * @param at     the pointer, in the window's coordinates
     * @return the readable thing under the pointer, or {@code null}
     */
    private static Spot spotAt(Window window, Point at) {
        Component deepest = deepestAt(window, at.x, at.y);
        for (Component c = deepest; c != null && !(c instanceof Window) && !(c instanceof JRootPane)
                && !(c instanceof JLayeredPane); c = c.getParent()) {
            if (!c.isShowing()) {
                continue;
            }
            Point local = SwingUtilities.convertPoint(window, at, c);
            String text = textOf(c, local);
            if (text != null && !Speech.clean(text).isEmpty()) {
                return new Spot(c, text);
            }
        }
        return null;
    }

    /**
     * Like {@link SwingUtilities#getDeepestComponentAt}, but it looks past the see-through glass pane of a window.
     */
    private static Component deepestAt(Container parent, int x, int y) {
        // In Swing the first child is the one on top.
        for (Component child : parent.getComponents()) {
            if (child == null || !child.isVisible()) {
                continue;
            }
            if (parent instanceof JRootPane root && child == root.getGlassPane()) {
                continue;
            }
            Point p = child.getLocation();
            if (child.contains(x - p.x, y - p.y)) {
                return child instanceof Container inner ? deepestAt(inner, x - p.x, y - p.y) : child;
            }
        }
        return parent;
    }

    /**
     * @param c     a component under the pointer
     * @param local the pointer in its coordinates, or {@code null} when the place does not matter
     * @return the words to read for it, or {@code null} if it shows nothing to read (then its parent is tried)
     */
    static String textOf(Component c, Point local) {
        if (c instanceof JTable table && local != null) {
            return cellOf(table, local);
        }
        if (c instanceof JTableHeader header && local != null) {
            int column = header.columnAtPoint(local);
            return column < 0 ? null : header.getTable().getColumnName(column);
        }
        if (c instanceof JList<?> list && local != null) {
            return itemOf(list, local);
        }
        if (c instanceof JTextComponent || c instanceof JComboBox) {
            return FocusReader.describe(c);
        }
        if (c instanceof Keys.TwoWay twoWay) {
            return twoWay.spoken();
        }
        if (c instanceof AbstractButton button) {
            String name = nameOf(button);
            if (name == null) {
                name = words(button.getText());
            }
            if (name == null) {
                name = words(button.getToolTipText());
            }
            if (name != null && button instanceof JToggleButton toggle
                    && toggle.getModel() instanceof JToggleButton.ToggleButtonModel) {
                name += ", " + Assets.Texts.get(toggle.isSelected() ? "read.chosen" : "read.notChosen");
            }
            if (name != null && !button.isEnabled()) {
                name += ", " + Assets.Texts.get("read.unavailable");
            }
            return name;
        }
        if (c instanceof JLabel label) {
            String text = words(label.getText());
            return text != null ? text : firstOf(nameOf(label), words(label.getToolTipText()));
        }
        if (!(c instanceof JComponent j)) {
            return null;
        }
        // A place with its own tip, such as a panther on the board.
        String tip = null;
        if (local != null) {
            tip = words(j.getToolTipText(new MouseEvent(j, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                    local.x, local.y, 0, false)));
        }
        if (tip == null) {
            tip = words(j.getToolTipText());
        }
        if (tip != null) {
            return tip;
        }
        if (c instanceof JScrollPane || c instanceof JViewport) {
            return null;
        }
        // The program's own painted parts (titles, paragraphs, pills) keep their words in a field.
        String painted = paintedText(c);
        if (painted != null) {
            return painted;
        }
        // A part that was given a name for screen readers; plain panels only when they were named on purpose.
        return c instanceof JPanel && !(c.getClass().getName().startsWith("view.")) ? null : nameOf(j);
    }

    /**
     * @return the cell of a table under the pointer, with the name of its column
     */
    private static String cellOf(JTable table, Point local) {
        int row = table.rowAtPoint(local);
        int column = table.columnAtPoint(local);
        if (row < 0 || column < 0) {
            return null;
        }
        Object value = table.getValueAt(row, column);
        Component shown = table.prepareRenderer(table.getCellRenderer(row, column), row, column);
        String text = shown instanceof JLabel label ? words(label.getText()) : null;
        if (text == null) {
            text = value == null ? null : words(String.valueOf(value));
        }
        String name = table.getColumnName(column);
        return text == null ? name : name == null || name.isBlank() ? text : name + ": " + text;
    }

    /**
     * @return the item of a list under the pointer
     */
    private static String itemOf(JList<?> list, Point local) {
        int index = list.locationToIndex(local);
        Rectangle cell = index < 0 ? null : list.getCellBounds(index, index);
        if (cell == null || !cell.contains(local)) {
            return null;
        }
        Object value = list.getModel().getElementAt(index);
        @SuppressWarnings({"unchecked", "rawtypes"})
        Component shown = ((javax.swing.ListCellRenderer) list.getCellRenderer())
                .getListCellRendererComponent(list, value, index, false, false);
        String text = shown instanceof JLabel label ? words(label.getText()) : null;
        if (text == null && value instanceof Assets.Texts.Language language) {
            text = language.nativeName();
        }
        return text != null ? text : value == null ? null : words(String.valueOf(value));
    }

    /**
     * @return the name a component was given for screen readers, or {@code null}
     */
    private static String nameOf(Component c) {
        AccessibleContext context = c.getAccessibleContext();
        return context == null ? null : words(context.getAccessibleName());
    }

    /**
     * @return the words a painted part of the program shows, kept in a field such as {@code text} or {@code title}
     */
    private static String paintedText(Component c) {
        for (Class<?> type = c.getClass(); type != null && type.getName().startsWith("view."); type = type.getSuperclass()) {
            for (String field : TEXT_FIELDS) {
                try {
                    Field f = type.getDeclaredField(field);
                    if (f.getType() == String.class) {
                        f.setAccessible(true);
                        String text = words((String) f.get(c));
                        // A lone letter is a symbol (the "i" of a note), not words.
                        if (text != null && Speech.clean(text).length() > 1) {
                            return text;
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Not in this class: try the next name.
                }
            }
            try {
                Method getter = type.getDeclaredMethod("getText");
                if (getter.getReturnType() == String.class) {
                    getter.setAccessible(true);
                    String text = words((String) getter.invoke(c));
                    if (text != null) {
                        return text;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // No words of its own.
            }
        }
        return null;
    }

    /**
     * @return the first text that is not {@code null}
     */
    private static String firstOf(String first, String second) {
        return first != null ? first : second;
    }

    /**
     * @return the text, or {@code null} if it has no words to read (empty, only spaces or only symbols)
     */
    private static String words(String text) {
        if (text == null) {
            return null;
        }
        String clean = Speech.clean(text);
        return clean.codePoints().anyMatch(Character::isLetterOrDigit) ? text : null;
    }
}
