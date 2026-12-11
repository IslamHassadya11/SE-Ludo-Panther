package controller;

import model.Admin;
import model.Settings;
import view.Widgets;

import java.awt.Component;
import java.awt.Container;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * One data folder of its own for the controller tests, so they never read or change the players' games, questions or
 * admin account. It must be chosen before any controller (or the question bank) is first used, because they read the
 * data folder once; every controller test calls {@link #prepare()} first. It also builds the application controller,
 * which connects the controllers to each other, as the program does when it starts.
 */
final class ControllerTestData {

    /** The admin account of the tests. */
    static final String ADMIN_NAME = "unittest";
    /** Its password. */
    static final String ADMIN_PASSWORD = "panther-unit-test-2026";

    private static Path folder;

    /**
     * Only static helpers; no objects of this class are created.
     */
    private ControllerTestData() {
    }

    /**
     * Chooses a new empty data folder for this test run (once), creates the admin account in it and connects the
     * controllers.
     */
    static synchronized void prepare() {
        if (folder != null) {
            return;
        }
        try {
            folder = Files.createTempDirectory("panther-controller-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Settings.useDataDirectoryForThisRun(folder);
        new Admin(folder).createAccount(ADMIN_NAME, ADMIN_PASSWORD.toCharArray(), ADMIN_PASSWORD.toCharArray());
        AppController.instance();
    }

    /**
     * @param part a screen or a part of one
     * @param text the text to look for
     * @return {@code true} if a paragraph inside the component shows exactly this text
     */
    static boolean shows(Container part, String text) {
        for (Component child : part.getComponents()) {
            if (child instanceof Widgets.Paragraph paragraph && text.equals(paragraph.getText())) {
                return true;
            }
            if (child instanceof Container inner && shows(inner, text)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Logs the admin in.
     */
    static void logIn() {
        prepare();
        if (!AdminController.instance().admin().login(ADMIN_NAME, ADMIN_PASSWORD.toCharArray()).isSuccess()) {
            throw new IllegalStateException("The test admin could not log in");
        }
    }

    /**
     * Continues as a guest.
     */
    static void logOut() {
        prepare();
        AdminController.instance().admin().enterAsGuest();
    }
}
