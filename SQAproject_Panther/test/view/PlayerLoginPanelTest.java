package view;

import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the login screen of a player: Log in and Register hand the typed name and password on, the green row
 * switches between the two, and a problem is shown without leaving the screen.
 */
class PlayerLoginPanelTest {

    private final List<String> calls = new ArrayList<>();

    private PlayerLoginPanel panel() {
        PlayerLoginPanel panel = new PlayerLoginPanel();
        panel.setListener(new PlayerLoginPanel.Listener() {
            @Override
            public void playerLoginRequested(String username, char[] password) {
                calls.add("login " + username + " " + new String(password));
            }

            @Override
            public void playerRegisterRequested(String username, char[] password) {
                calls.add("register " + username + " " + new String(password));
            }

            @Override
            public void playerLoginCancelled() {
                calls.add("back");
            }
        });
        return panel;
    }

    private static void type(PlayerLoginPanel panel, String name, String password) {
        List<JTextComponent> fields = ComponentFinder.find(panel, JTextComponent.class);
        fields.get(0).setText(name);
        // The password, and the field in which a new password is typed a second time.
        for (int i = 1; i < fields.size(); i++) {
            fields.get(i).setText(password);
        }
    }

    /**
     * Log in hands the name without its spaces and the password on; the green row turns the screen into Register and
     * back; Back is passed on.
     */
    @Test
    void logInRegisterAndBack() {
        PlayerLoginPanel panel = panel();
        AbstractButton go = ComponentFinder.named(panel, "playerLoginGo");
        AbstractButton other = ComponentFinder.named(panel, "playerLoginOther");
        String firstKey = go.getText();
        String firstOther = other.getText();
        type(panel, "  Dana ", "long enough");
        go.doClick();
        other.doClick();
        boolean registering = panel.isRegistering();
        String secondKey = go.getText();
        String secondOther = other.getText();
        type(panel, "Omar", "another one");
        go.doClick();
        other.doClick();
        ComponentFinder.button(panel, Assets.Texts.get("common.back")).doClick();
        assertAll(
                () -> assertEquals(Assets.Texts.get("player.login.title"), firstKey),
                () -> assertEquals(Assets.Texts.get("player.login.register"), firstOther),
                () -> assertTrue(registering),
                () -> assertEquals(Assets.Texts.get("player.login.register"), secondKey),
                () -> assertEquals(Assets.Texts.get("player.login.title"), secondOther),
                () -> assertFalse(panel.isRegistering(), "the green row leads back to Log in"),
                () -> assertEquals(List.of("login Dana long enough", "register Omar another one", "back"), calls));
    }

    /**
     * A new profile asks for its password twice: when the second one is different nothing is sent, and the same
     * two passwords are sent as one.
     */
    @Test
    void aNewPasswordIsTypedTwice() {
        PlayerLoginPanel panel = panel();
        ComponentFinder.named(panel, "playerLoginOther").doClick();
        AbstractButton go = ComponentFinder.named(panel, "playerLoginGo");
        List<JTextComponent> fields = ComponentFinder.find(panel, JTextComponent.class);
        fields.get(0).setText("Omar");
        fields.get(1).setText("another one");
        fields.get(2).setText("another 0ne");
        go.doClick();
        List<String> afterTheSlip = List.copyOf(calls);
        type(panel, "Omar", "another one");
        go.doClick();
        assertAll(
                () -> assertEquals(List.of(), afterTheSlip, "two different passwords send nothing"),
                () -> assertEquals(List.of("register Omar another one"), calls));
    }

    /**
     * While the server is asked the keys wait; a problem frees them again and the password field is empty, because
     * the password was handed on and cleared.
     */
    @Test
    void busyAndProblem() {
        PlayerLoginPanel panel = panel();
        AbstractButton go = ComponentFinder.named(panel, "playerLoginGo");
        type(panel, "Dana", "long enough");
        go.doClick();
        String left = ComponentFinder.find(panel, JTextComponent.class).get(1).getText();
        panel.setBusy(true);
        boolean waiting = go.isEnabled();
        panel.showProblem(Assets.Texts.get("player.problem.wrong_login"));
        assertAll(
                () -> assertEquals("", left),
                () -> assertFalse(waiting),
                () -> assertTrue(go.isEnabled()),
                () -> assertEquals("Dana", ComponentFinder.find(panel, JTextComponent.class).get(0).getText(),
                        "the name stays for the next try"));
    }
}
