package view;

import org.junit.jupiter.api.Test;

import javax.swing.AbstractButton;
import javax.swing.JFrame;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The two chat windows and their keys: Chat with friends over the Profile screen, and the game chat of an online
 * match. The windows show what they are given and pass on what the player asks for.
 */
class ChatWindowsTest {

    private static Component named(Container root, String name) {
        for (Component part : root.getComponents()) {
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

    private static AbstractButton key(Container root, String name) {
        Component found = named(root, name);
        assertNotNull(found, "the key " + name);
        return (AbstractButton) found;
    }

    /** Records what the chat with friends asks for. */
    private static final class Asked implements FriendsChatWindow.Listener {
        private final List<String> calls = new ArrayList<>();

        @Override
        public void chatFriendChosen(String name) {
            calls.add("chosen " + name);
        }

        @Override
        public void chatSendRequested(String name, String text) {
            calls.add("send " + name + ": " + text);
        }

        @Override
        public void chatMuteRequested(String name, boolean on) {
            calls.add("mute " + name + " " + on);
        }

        @Override
        public void chatInviteRequested(String name) {
            calls.add("invite " + name);
        }

        @Override
        public void chatReportRequested(String name, int rgb) {
            calls.add("report " + name);
        }

        @Override
        public void chatClosed() {
            calls.add("closed");
        }
    }

    /**
     * The count of new lines is hidden at 0, shows the number, and says "9+" from ten on.
     */
    @Test
    void theCountOfNewLines() {
        ChatParts.CountBadge count = new ChatParts.CountBadge();
        assertFalse(count.isVisible());
        count.show(3);
        assertTrue(count.isVisible());
        assertEquals(3, count.number());
        count.show(25);
        assertEquals(25, count.number());
        count.show(0);
        assertFalse(count.isVisible());
        count.show(-4);
        assertEquals(0, count.number());
    }

    /**
     * Chat with friends: the friends stand in the list, a click on one asks for the talk, the talk shows its lines,
     * SEND passes the message with the friend on, and the keys Invite to room, Mute and Report pass their friend on.
     * A muted friend has the key Unmute.
     */
    @Test
    void chatWithFriendsPassesOnWhatThePlayerAsks() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Asked asked = new Asked();
            FriendsChatWindow window = new FriendsChatWindow(asked);
            JFrame frame = new JFrame();
            frame.setSize(1366, 768);
            window.open(frame);
            Container layers = frame.getLayeredPane();
            window.showFriends(List.of(new FriendsChatWindow.Friend("Omar", 0x22C55E, true, 0, false),
                    new FriendsChatWindow.Friend("Zed", 0x3B82F6, false, 2, true)));
            assertTrue(window.isOpen());
            assertEquals(0, window.lineCount());
            key(layers, "chatFriend.Omar").doClick();
            window.showTalk("Omar", List.of(new FriendsChatWindow.Said(false, "Good game yesterday!"),
                    new FriendsChatWindow.Said(true, "Thanks! Rematch tonight?")));
            window.addLines("Zed", List.of(new FriendsChatWindow.Said(false, "a line of another talk")));
            window.addLines("omar", List.of(new FriendsChatWindow.Said(false, "Yes.")));
            assertEquals(3, window.lineCount());
            assertEquals("Omar", window.chosen());
            JTextField field = ComponentFinder.find(layers, JTextField.class).get(0);
            key(layers, "chatSend").doClick();
            field.setText("I will be there.");
            key(layers, "chatSend").doClick();
            window.showNote("The message was not sent: it has a bad word.", true);
            assertEquals("The message was not sent: it has a bad word.", window.noteText());
            assertEquals("I will be there.", field.getText(), "a message that was stopped stays in the field");
            window.messageSent();
            assertEquals("", field.getText());
            assertEquals("", window.noteText());
            key(layers, "chatInvite").doClick();
            key(layers, "chatMute").doClick();
            key(layers, "chatReport").doClick();
            assertEquals(Assets.Texts.get("chat.mute"), key(layers, "chatMute").getText());
            window.showTalk("Zed", List.of());
            assertEquals(Assets.Texts.get("chat.unmute"), key(layers, "chatMute").getText());
            assertEquals(Assets.Texts.get("chat.muted.note", "Zed"), window.noteText());
            key(layers, "chatMute").doClick();
            // A friend who is no friend any more leaves the list, and the talk with them closes.
            window.showFriends(List.of(new FriendsChatWindow.Friend("Omar", 0x22C55E, true, 0, false)));
            assertEquals(null, window.chosen());
            key(layers, "chatClose").doClick();
            assertFalse(window.isOpen());
            assertEquals(List.of("chosen Omar", "send Omar: I will be there.", "invite Omar", "mute Omar true",
                    "report Omar", "mute Zed false", "closed"), asked.calls);
            frame.dispose();
        });
    }

    /**
     * The game chat shows the lines of the match with their writers, passes a message on, keeps a stopped message
     * in the field with the reason above it, and tells when it is closed.
     */
    @Test
    void theGameChatShowsTheLinesAndPassesAMessageOn() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> calls = new ArrayList<>();
            GameChatWindow window = new GameChatWindow(new GameChatWindow.Listener() {
                @Override
                public void gameChatSendRequested(String text) {
                    calls.add("send " + text);
                }

                @Override
                public void gameChatClosed() {
                    calls.add("closed");
                }
            });
            JFrame frame = new JFrame();
            frame.setSize(1366, 768);
            window.add("Islam", 0x22C55E, "Good luck!");
            window.add("Fahid", 0x3B82F6, "You too. שלום <b>x</b> " + "a".repeat(120));
            window.open(frame);
            Container layers = frame.getLayeredPane();
            JTextField field = ComponentFinder.find(layers, JTextField.class).get(0);
            key(layers, "chatSend").doClick();
            field.setText("Nice roll.");
            key(layers, "chatSend").doClick();
            window.showNote("Wait a moment before the next message.", true);
            List<ChatParts.Words> words = ComponentFinder.find(layers, ChatParts.Words.class);
            assertAll(
                    () -> assertTrue(window.isOpen()),
                    () -> assertEquals(2, window.lineCount()),
                    () -> assertEquals("Nice roll.", field.getText()),
                    () -> assertEquals("Wait a moment before the next message.", window.noteText()),
                    () -> assertEquals(2, words.size()),
                    () -> assertTrue(words.get(1).text().contains("<b>x</b>"), "the words are shown as written"),
                    () -> assertTrue(words.get(1).getPreferredSize().width <= 302, "a long word is broken"),
                    () -> assertTrue(words.get(1).getPreferredSize().height > words.get(0).getPreferredSize().height));
            window.messageSent();
            assertEquals("", field.getText());
            window.close();
            window.close();
            assertFalse(window.isOpen());
            assertEquals(List.of("send Nice roll.", "closed"), calls);
            frame.dispose();
        });
    }

    /**
     * The Game chat key of the game screen shows only when the match offers a chat, with the count of new lines; the
     * Chat with friends key of the Profile screen carries its count too.
     */
    @Test
    void theKeysOfTheChatsAndTheirCounts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GamePanel game = new GamePanel();
            List<String> calls = new ArrayList<>();
            game.setListener(AllScreensTest.recorder(GamePanel.Listener.class, calls));
            AbstractButton chat = key(game, "gameChat");
            assertFalse(chat.getParent().isVisible(), "a game at this computer has no chat");
            game.offerGameChat(true);
            game.showNewChatLines(2);
            assertTrue(chat.getParent().isVisible());
            assertEquals(2, game.newChatLines());
            chat.doClick();
            assertTrue(calls.contains("gameChatRequested"));
            game.offerGameChat(false);
            assertEquals(0, game.newChatLines());

            PlayerProfilePanel profile = new PlayerProfilePanel();
            List<String> asked = new ArrayList<>();
            profile.setListener(AllScreensTest.recorder(PlayerProfilePanel.Listener.class, asked));
            profile.showNewChatLines(4);
            assertEquals(4, profile.newChatLines());
            key(profile, "profileChat").doClick();
            assertEquals(List.of("profileChatChosen"), asked);
        });
    }
}
