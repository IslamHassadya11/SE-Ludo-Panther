package view;

import javax.swing.*;
import java.awt.*;
import java.util.Locale;

/**
 * The game chat of an online match: a window in the middle of the game screen, over a dim veil. Everyone at the
 * table sees what is written in it. Every line shows the picture and the name of its writer and the words in a
 * bubble; under the lines is the field a message is written in, with SEND.
 * <p>The window keeps the lines of the match while it is closed, so a player who opens it later reads what was
 * written. The server decides whether a message is delivered.
 */
public final class GameChatWindow {

    /** What the window asks of its controller. */
    public interface Listener {

        /**
         * SEND was pressed.
         *
         * @param text the message as it was typed
         */
        void gameChatSendRequested(String text);

        /** The window was closed. */
        void gameChatClosed();
    }

    private static final int WIDTH = 560;
    private static final int HEIGHT = 400;
    /** The most room the words of one line get. */
    private static final int BUBBLE = 300;

    private final Keys.StripedCard card = new Keys.StripedCard(new BorderLayout(0, 12), true, false,
            new Insets(16, 24, 20, 24));
    private final ChatParts.Veil veil;
    private final ChatParts.Talk talk = new ChatParts.Talk(Assets.Texts.get("game.chat.empty"));
    private final Widgets.TextField field = new Widgets.TextField(20, Assets.Texts.get("game.chat.write"));
    private final Keys.Push send = ChatParts.sendKey();
    private final JLabel note = new JLabel(" ", SwingConstants.CENTER);

    /**
     * @param listener who is told what the player asked for
     */
    public GameChatWindow(Listener listener) {
        veil = new ChatParts.Veil(card, listener::gameChatClosed);
        card.add(ChatParts.head(Assets.Texts.get("game.chat.title"), Assets.Texts.get("game.chat.line"),
                veil::close), BorderLayout.NORTH);
        card.add(talk, BorderLayout.CENTER);
        note.setFont(Theme.Fonts.baseFont(13, true));
        JPanel foot = ChatParts.clear(new BorderLayout(0, 2));
        foot.add(note, BorderLayout.NORTH);
        foot.add(ChatParts.writeRow(field, send), BorderLayout.CENTER);
        card.add(foot, BorderLayout.SOUTH);
        card.setPreferredSize(new Dimension(WIDTH, HEIGHT));
        send.addActionListener(e -> {
            String text = field.getText();
            if (!text.isBlank()) {
                listener.gameChatSendRequested(text);
            }
        });
        Assets.Texts.applyOrientation(card);
    }

    /**
     * Opens the window over the window of the game.
     *
     * @param over any part of the window of the game
     */
    public void open(Component over) {
        if (veil.open(over)) {
            field.requestFocusInWindow();
        }
    }

    /**
     * Closes the window; the listener is told.
     */
    public void close() {
        veil.close();
    }

    /**
     * @return {@code true} while the window is shown
     */
    public boolean isOpen() {
        return veil.isOpen();
    }

    /**
     * Adds a line under the others.
     *
     * @param name who wrote it
     * @param rgb  the color of the panther of the writer
     * @param text what was written
     */
    public void add(String name, int rgb, String text) {
        JPanel row = ChatParts.clear(new FlowLayout(FlowLayout.LEADING, 10, 0));
        row.add(new PlayerParts.Avatar(new Color(rgb), 32, true));
        JLabel who = PlayerParts.comic(name.toUpperCase(Locale.ROOT), 17f, Keys.dark() ? Color.WHITE : Theme.Brand.INK);
        // The names stand in one column, so the bubbles start under each other.
        who.setPreferredSize(new Dimension(Math.max(58, Math.min(120, who.getPreferredSize().width)), 30));
        row.add(who);
        // Every line has the same plain bubble: the picture and the name say who wrote it.
        row.add(ChatParts.bubble(text, false, BUBBLE));
        row.applyComponentOrientation(Assets.Texts.orientation());
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        talk.addRow(row);
    }

    /**
     * The message was delivered: the field is empty again.
     */
    public void messageSent() {
        field.setText("");
        showNote("", false);
        field.requestFocusInWindow();
    }

    /**
     * Says something above the field, e.g. why a message was not delivered.
     *
     * @param words the words, or an empty text to say nothing
     * @param error {@code true} for a problem, shown in red
     */
    public void showNote(String words, boolean error) {
        note.setText(words == null || words.isEmpty() ? " " : words);
        note.setForeground(error ? new Color(0xE11D48) : Theme.textMuted());
    }

    /**
     * @return what the note above the field says, or an empty text
     */
    String noteText() {
        return note.getText().strip();
    }

    /**
     * @return how many lines the chat shows
     */
    int lineCount() {
        return talk.lineCount();
    }
}
