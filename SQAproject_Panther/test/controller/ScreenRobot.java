package controller;

import controller.AppController.Screen;
import view.Assets;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Drives the real screens for the automated screen test ({@link AutomatedScreenTest}), the way a player would: it finds buttons
 * by the words written on them in the current language, clicks them, types into fields, waits until the screen shows
 * the expected result and takes screenshots. Everything that touches a screen runs on the Swing event thread; the
 * robot itself runs on its own thread, so a window that waits for an answer (a question, a message) does not stop it.
 */
public final class ScreenRobot {

    /** How long a wait may take before the scenario fails. */
    private static final long TIMEOUT_MILLIS = 15_000;
    /** How often a wait looks again. */
    private static final long POLL_MILLIS = 60;

    private final Path screenshots;
    private final String prefix;
    private int shot;

    /**
     * @param screenshots folder for the screenshots (created if needed)
     * @param prefix      start of every screenshot name, for example the language code
     */
    ScreenRobot(Path screenshots, String prefix) {
        this.screenshots = screenshots;
        this.prefix = prefix;
    }

    /**
     * A wait ran out of time: the screen never showed what was expected.
     */
    static final class TimeoutException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /**
         * @param what what the robot waited for
         */
        TimeoutException(String what) {
            super("Waited " + TIMEOUT_MILLIS / 1000 + " s for: " + what);
        }
    }

    // ------------------------------------------------------------------ running on the Swing thread

    /**
     * Runs a step on the Swing event thread and waits until it is done.
     *
     * @param step what to do
     */
    void onScreen(Runnable step) {
        read(() -> {
            step.run();
            return null;
        });
    }

    /**
     * Reads something from the screens or the model on the Swing event thread.
     *
     * @param value what to read
     * @param <T>   its type
     * @return the value
     */
    <T> T read(Supplier<T> value) {
        if (SwingUtilities.isEventDispatchThread()) {
            return value.get();
        }
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<RuntimeException> error = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    result.set(value.get());
                } catch (RuntimeException e) {
                    error.set(e);
                }
            });
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
        if (error.get() != null) {
            throw error.get();
        }
        return result.get();
    }

    /**
     * Starts a step on the Swing event thread without waiting for it, for a click that opens a window which waits
     * for an answer.
     *
     * @param step what to do
     */
    void later(Runnable step) {
        SwingUtilities.invokeLater(step);
    }

    /**
     * Waits until a condition, checked on the Swing event thread, is true.
     *
     * @param what      what is waited for, for the failure message
     * @param condition the condition
     * @throws TimeoutException if it does not become true in time
     */
    void waitUntil(String what, BooleanSupplier condition) {
        long end = System.currentTimeMillis() + TIMEOUT_MILLIS;
        while (System.currentTimeMillis() < end) {
            if (read(condition::getAsBoolean)) {
                return;
            }
            pause(POLL_MILLIS);
        }
        throw new TimeoutException(what);
    }

    /**
     * Waits a moment, for example so an animation can finish.
     *
     * @param millis how long
     */
    void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Waits until all events on the Swing thread are handled and a short animation had time to finish.
     */
    void settle() {
        onScreen(() -> { });
        pause(300);
        onScreen(() -> { });
    }

    // ------------------------------------------------------------------ the screens

    /**
     * @return the program's window
     */
    JFrame frame() {
        return read(() -> AppController.instance().frame());
    }

    /**
     * Waits until a screen is on display.
     *
     * @param screen one of the screen names of {@link AppController}
     */
    void waitForScreen(Screen screen) {
        waitUntil("the screen " + screen, () -> screen == AppController.instance().currentScreen());
        settle();
    }

    /**
     * Clicks the button with these words, in any window on screen, once it is there and enabled. A button that draws
     * its words itself is found by its accessible name.
     *
     * @param text the words on the button, in the current language
     */
    void click(String text) {
        AtomicReference<AbstractButton> found = new AtomicReference<>();
        waitUntil("a button \"" + text + "\"", () -> {
            found.set(findButton(text).filter(AbstractButton::isEnabled).orElse(null));
            return found.get() != null;
        });
        later(() -> found.get().doClick());
        settle();
    }

    /**
     * Clicks the button with this name, once it is showing and enabled. Two buttons with the same words are told
     * apart by their names.
     *
     * @param name the name of the button
     */
    void clickNamed(String name) {
        AtomicReference<AbstractButton> found = new AtomicReference<>();
        waitUntil("a button named \"" + name + "\"", () -> {
            found.set(showing(AbstractButton.class).stream()
                    .filter(b -> name.equals(b.getName()) && b.isEnabled()).findFirst().orElse(null));
            return found.get() != null;
        });
        later(() -> found.get().doClick());
        settle();
    }

    /**
     * Clicks the button whose words are this text of the program.
     *
     * @param key    the key of the text
     * @param values values for the text
     */
    void clickText(String key, Object... values) {
        click(Assets.Texts.get(key, values));
    }

    /**
     * @param text the words on a button
     * @return {@code true} if a button with these words is on screen
     */
    boolean hasButton(String text) {
        return read(() -> findButton(text).isPresent());
    }

    /**
     * @param text the words on a button
     * @return {@code true} if that button is on screen and can be clicked
     */
    boolean isEnabled(String text) {
        return read(() -> findButton(text).map(AbstractButton::isEnabled).orElse(false));
    }

    /**
     * Types text into a field, replacing what was there.
     *
     * @param field the field
     * @param text  what to type
     */
    void type(JTextComponent field, String text) {
        onScreen(() -> {
            field.requestFocusInWindow();
            field.setText(text);
        });
        settle();
    }

    /**
     * @param type a kind of component
     * @param <T>  that kind
     * @return every component of that kind that is showing, in any window, in the order of the screen
     */
    <T extends Component> List<T> showing(Class<T> type) {
        return read(() -> {
            List<T> list = new ArrayList<>();
            for (Window window : Window.getWindows()) {
                if (window.isShowing()) {
                    collect(window, type, list);
                }
            }
            return list;
        });
    }

    /**
     * @param text words that should be on screen
     * @return {@code true} if a label, a text area, a paragraph, a button or a drawn part with this accessible name
     *         shows these words (in any letter case)
     */
    boolean showsText(String text) {
        String wanted = normalize(text);
        return read(() -> {
            for (Component c : showingAll()) {
                String shown = c instanceof JLabel l ? l.getText() : c instanceof JTextComponent t ? t.getText()
                        : c instanceof AbstractButton b ? b.getText()
                        : c instanceof view.Widgets.Paragraph p ? p.getText()
                        : c instanceof JComponent j && j.getAccessibleContext() != null
                        ? j.getAccessibleContext().getAccessibleName() : null;
                if (shown != null && normalize(shown).contains(wanted)) {
                    return true;
                }
            }
            return false;
        });
    }

    /**
     * @param title the title of a window
     * @return {@code true} if a dialog with this title is showing
     */
    boolean hasDialog(String title) {
        String wanted = normalize(title);
        return read(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w instanceof Dialog d && d.getTitle() != null
                        && normalize(d.getTitle()).contains(wanted)) {
                    return true;
                }
            }
            return false;
        });
    }

    /**
     * Closes every window except the program's own window: questions, surprises, messages and other pages a
     * scenario left open.
     */
    void closeExtraWindows() {
        onScreen(() -> {
            for (Window w : Window.getWindows()) {
                if (w.isShowing() && w != AppController.instance().frame()) {
                    w.dispose();
                }
            }
        });
        settle();
    }

    /**
     * Saves a picture of the program's window and every window on top of it.
     *
     * @param name what the picture shows
     * @return the file name of the picture, or empty if it could not be saved
     */
    String screenshot(String name) {
        String file = String.format("%s_%02d_%s.png", prefix, ++shot, name);
        try {
            BufferedImage image = read(() -> {
                JFrame frame = AppController.instance().frame();
                Rectangle bounds = frame.getBounds();
                BufferedImage picture = new BufferedImage(Math.max(1, bounds.width), Math.max(1, bounds.height),
                        BufferedImage.TYPE_INT_RGB);
                Graphics2D g = picture.createGraphics();
                frame.paint(g);
                for (Window w : Window.getWindows()) {
                    if (w != frame && w.isShowing()) {
                        Point at = w.getLocationOnScreen();
                        Point origin = frame.getLocationOnScreen();
                        Graphics2D part = (Graphics2D) g.create(at.x - origin.x, at.y - origin.y, w.getWidth(),
                                w.getHeight());
                        w.paint(part);
                        part.dispose();
                    }
                }
                g.dispose();
                return picture;
            });
            Files.createDirectories(screenshots);
            ImageIO.write(image, "png", screenshots.resolve(file).toFile());
            return file;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ helpers

    /**
     * The showing button with these words, if any.
     */
    private Optional<AbstractButton> findButton(String text) {
        String wanted = normalize(text);
        for (Component c : showingAll()) {
            if (c instanceof AbstractButton b && b.isShowing()) {
                String words = b.getText() == null || b.getText().isEmpty()
                        ? b.getAccessibleContext().getAccessibleName() : b.getText();
                if (words != null && normalize(words).equals(wanted)) {
                    return Optional.of(b);
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Every showing component of every window, the windows on top first.
     */
    private static List<Component> showingAll() {
        List<Component> list = new ArrayList<>();
        Window[] windows = Window.getWindows();
        for (int i = windows.length - 1; i >= 0; i--) {
            if (windows[i].isShowing()) {
                collect(windows[i], Component.class, list);
            }
        }
        return list;
    }

    /**
     * Adds every showing component of a kind inside a container to the list.
     */
    private static <T extends Component> void collect(Container root, Class<T> type, List<T> list) {
        for (Component c : root.getComponents()) {
            if (!c.isShowing()) {
                continue;
            }
            if (type.isInstance(c)) {
                list.add(type.cast(c));
            }
            if (c instanceof Container inner) {
                collect(inner, type, list);
            }
        }
    }

    /**
     * Words without the invisible direction marks and spaces at the ends, in lower case.
     */
    static String normalize(String text) {
        return text.replace("‏", "").replace("‎", "").strip().toLowerCase(Locale.ROOT);
    }
}
