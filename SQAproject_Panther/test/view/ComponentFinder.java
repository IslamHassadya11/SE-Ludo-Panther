package view;

import javax.swing.AbstractButton;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

/**
 * Helpers of the screen tests: finding the parts of a screen without opening a window.
 */
final class ComponentFinder {

    /**
     * Only static helpers; no objects of this class are created.
     */
    private ComponentFinder() {
    }

    /**
     * Every component of a kind inside a container.
     */
    static <T> List<T> find(Container root, Class<T> type) {
        List<T> found = new ArrayList<>();
        for (Component c : root.getComponents()) {
            if (type.isInstance(c)) {
                found.add(type.cast(c));
            }
            if (c instanceof Container inner) {
                found.addAll(find(inner, type));
            }
        }
        return found;
    }

    /**
     * The button with this name; two buttons with the same words are told apart by their names.
     */
    static AbstractButton named(Container root, String name) {
        return find(root, AbstractButton.class).stream().filter(b -> name.equals(b.getName())).findFirst()
                .orElseThrow(() -> new AssertionError("no button named " + name));
    }

    /**
     * The button with these words.
     */
    static AbstractButton button(Container root, String text) {
        return find(root, AbstractButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("no button " + text));
    }
}
