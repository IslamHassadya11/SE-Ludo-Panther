package view;

import javax.swing.*;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Chat with friends: a window over the Profile screen. Where reading starts stands the box of the friends, each
 * with the friend's picture, whether the friend is online, and a gold count of new lines. Beside it stands the talk
 * with the chosen friend: the keys Invite to room, Mute and Report in its middle with a stripe line under them, the
 * lines of the talk, and the field a message is written in with SEND.
 * <p>The window only shows what the controller gives it and tells the controller what the player asked for. The
 * server decides whether a message is delivered.
 */
public final class FriendsChatWindow {

    /** What the window asks of its controller. */
    public interface Listener {

        /**
         * A friend was chosen in the list: the talk with the friend is wanted.
         *
         * @param name the friend
         */
        void chatFriendChosen(String name);

        /**
         * SEND was pressed.
         *
         * @param name the friend the message is for
         * @param text the message as it was typed
         */
        void chatSendRequested(String name, String text);

        /**
         * Mute or Unmute was pressed.
         *
         * @param name the friend
         * @param on   {@code true} to mute
         */
        void chatMuteRequested(String name, boolean on);

        /**
         * Invite to room was pressed.
         *
         * @param name the friend
         */
        void chatInviteRequested(String name);

        /**
         * Report was pressed.
         *
         * @param name the friend
         * @param rgb  the color of the panther of the friend
         */
        void chatReportRequested(String name, int rgb);

        /** The window was closed. */
        void chatClosed();
    }

    /**
     * A friend in the list.
     *
     * @param name   the friend
     * @param rgb    the color of the panther of the friend
     * @param online {@code true} while the friend is online
     * @param unread how many lines of the friend are new
     * @param muted  {@code true} if the player muted the friend
     */
    public record Friend(String name, int rgb, boolean online, int unread, boolean muted) {
    }

    /**
     * A line of the talk.
     *
     * @param mine {@code true} if the player of this computer wrote it
     * @param text what was written
     */
    public record Said(boolean mine, String text) {
    }

    private static final int WIDTH = 880;
    private static final int HEIGHT = 540;
    /** The most room the words of one line get. */
    private static final int BUBBLE = 330;

    private final Listener listener;
    private final Keys.StripedCard card = new Keys.StripedCard(new BorderLayout(0, 12), true, false,
            new Insets(14, 20, 18, 20));
    private final ChatParts.Veil veil;
    private final JPanel both = ChatParts.clear(new BorderLayout(16, 0));
    private final JPanel list = ChatParts.clear(new GridLayout(0, 1, 0, 8));
    private final JPanel talkPlace = ChatParts.clear(new BorderLayout());
    private final Widgets.TextField field = new Widgets.TextField(20, Assets.Texts.get("chat.write"));
    private final Keys.Push send = ChatParts.sendKey();
    private final JLabel note = new JLabel(" ", SwingConstants.CENTER);
    private ChatParts.Talk talk;
    private List<Friend> friends = List.of();
    private String chosen;
    private Color mine = Theme.Brand.PURPLE;

    /**
     * @param listener who is told what the player asked for
     */
    public FriendsChatWindow(Listener listener) {
        this.listener = listener;
        veil = new ChatParts.Veil(card, listener::chatClosed);
        card.add(ChatParts.head(Assets.Texts.get("chat.friends.title"), Assets.Texts.get("chat.friends.line"),
                veil::close), BorderLayout.NORTH);

        // The friends, in the green box of the Friends box of the Profile screen.
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("chat.friends.box"), new Color(0x34D399),
                new Color(0x0D9488));
        list.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JPanel listTop = ChatParts.clear(new BorderLayout());
        listTop.add(list, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(listTop, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        Decor.RibbonScrollBar.on(scroll);
        box.add(scroll, BorderLayout.CENTER);
        box.setPreferredSize(new Dimension(250, 10));
        both.add(box, BorderLayout.LINE_START);
        both.add(talkPlace, BorderLayout.CENTER);
        card.add(both, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(WIDTH, HEIGHT));

        note.setFont(Theme.Fonts.baseFont(13, true));
        send.addActionListener(e -> {
            String text = field.getText();
            if (chosen != null && !text.isBlank()) {
                listener.chatSendRequested(chosen, text);
            }
        });
        showTalkBox();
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
     * @param rgb the color of the panther of the player of this computer, for the picture beside the player's lines
     */
    public void setMyColor(int rgb) {
        mine = new Color(rgb);
    }

    /**
     * Shows the friends. The friend who was chosen stays chosen.
     *
     * @param friends the friends, in the order to list them
     */
    public void showFriends(List<Friend> friends) {
        this.friends = List.copyOf(friends);
        list.removeAll();
        for (Friend friend : this.friends) {
            list.add(new FriendRow(friend));
        }
        Assets.Texts.applyOrientation(list);
        list.revalidate();
        list.repaint();
        if (chosen != null && chosenFriend() == null) {
            chosen = null;
            showTalkBox();
        } else if (chosen != null) {
            showTools();
        }
    }

    /**
     * @return the friend whose talk is shown, or {@code null} while none is chosen
     */
    public String chosen() {
        return chosen;
    }

    private Friend chosenFriend() {
        for (Friend friend : friends) {
            if (friend.name().equalsIgnoreCase(chosen)) {
                return friend;
            }
        }
        return null;
    }

    /**
     * Shows the talk with a friend from its first line.
     *
     * @param name  the friend
     * @param lines the lines of the talk, oldest first
     */
    public void showTalk(String name, List<Said> lines) {
        chosen = name;
        showTalkBox();
        addLines(name, lines);
        list.repaint();
        field.requestFocusInWindow();
    }

    /**
     * Adds new lines under the talk that is shown.
     *
     * @param name  the friend the lines belong to; lines of another talk are left out
     * @param lines the new lines, oldest first
     */
    public void addLines(String name, List<Said> lines) {
        Friend friend = chosenFriend();
        if (talk == null || friend == null || !friend.name().equalsIgnoreCase(name)) {
            return;
        }
        for (Said said : lines) {
            JPanel row = ChatParts.clear(new FlowLayout(said.mine() ? FlowLayout.TRAILING : FlowLayout.LEADING, 8, 0));
            JComponent face = new PlayerParts.Avatar(said.mine() ? mine : new Color(friend.rgb()), 28, true);
            JComponent words = ChatParts.bubble(said.text(), said.mine(), BUBBLE);
            if (said.mine()) {
                row.add(words);
                row.add(face);
            } else {
                row.add(face);
                row.add(words);
            }
            row.applyComponentOrientation(Assets.Texts.orientation());
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            talk.addRow(row);
        }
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
     * Says something under the talk, e.g. why a message was not delivered.
     *
     * @param words the words, or an empty text to say nothing
     * @param error {@code true} for a problem, shown in red
     */
    public void showNote(String words, boolean error) {
        note.setText(words == null || words.isEmpty() ? " " : words);
        note.setForeground(error ? new Color(0xE11D48) : Theme.textMuted());
    }

    /**
     * @return what the note under the talk says, or an empty text
     */
    String noteText() {
        return note.getText().strip();
    }

    /**
     * @return how many lines the talk shows
     */
    int lineCount() {
        return talk == null ? 0 : talk.lineCount();
    }

    private JPanel tools = ChatParts.clear(new FlowLayout(FlowLayout.CENTER, 8, 0));

    /** The keys of the talk: Invite to room, Mute or Unmute, and Report. */
    private void showTools() {
        Friend friend = chosenFriend();
        tools.removeAll();
        if (friend == null) {
            return;
        }
        JButton invite = PlayerParts.pillKey(Assets.Texts.get("profile.invite"), new Color(0xF9A8D4));
        invite.setName("chatInvite");
        invite.addActionListener(e -> listener.chatInviteRequested(friend.name()));
        JButton mute = PlayerParts.pillKey(Assets.Texts.get(friend.muted() ? "chat.unmute" : "chat.mute"),
                new Color(0xC6CAD6));
        mute.setName("chatMute");
        mute.addActionListener(e -> listener.chatMuteRequested(friend.name(), !friend.muted()));
        JButton report = PlayerParts.pillKey(Assets.Texts.get("chat.report"), new Color(0xFDE047));
        report.setName("chatReport");
        report.addActionListener(e -> listener.chatReportRequested(friend.name(), friend.rgb()));
        tools.add(invite);
        tools.add(mute);
        tools.add(report);
        tools.applyComponentOrientation(Assets.Texts.orientation());
        tools.revalidate();
        tools.repaint();
        if (friend.muted() && noteText().isEmpty()) {
            showNote(Assets.Texts.get("chat.muted.note", friend.name()), false);
        }
    }

    /** Builds the box of the talk for the chosen friend, or the box that asks to choose one. */
    private void showTalkBox() {
        talkPlace.removeAll();
        Friend friend = chosenFriend();
        showNote("", false);
        if (friend == null) {
            talk = null;
            PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("chat.friends.title"),
                    new Color(0xC4B5FD), new Color(0x7C3AED));
            JLabel words = new JLabel(Assets.Texts.get(friends.isEmpty() ? "chat.friends.none" : "chat.friends.pick"),
                    SwingConstants.CENTER);
            words.setFont(Theme.Fonts.baseFont(15, true));
            words.setForeground(Theme.textMuted());
            box.add(words, BorderLayout.CENTER);
            talkPlace.add(box, BorderLayout.CENTER);
        } else {
            // The talk with the chosen friend, in a box that carries the friend's name and color.
            Color color = new Color(friend.rgb());
            PlayerParts.BandBox box = new PlayerParts.BandBox(friend.name(), Theme.mix(color, Color.WHITE, 0.55),
                    color);
            tools = ChatParts.clear(new FlowLayout(FlowLayout.CENTER, 8, 0));
            tools.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            showTools();
            JPanel toolsAndLine = ChatParts.clear(new BorderLayout());
            toolsAndLine.add(tools, BorderLayout.CENTER);
            JPanel under = ChatParts.clear(new BorderLayout());
            under.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            under.add(ScreenTabs.neonLine(), BorderLayout.CENTER);
            toolsAndLine.add(under, BorderLayout.SOUTH);
            talk = new ChatParts.Talk(Assets.Texts.get("chat.friends.empty"));
            JPanel foot = ChatParts.clear(new BorderLayout(0, 2));
            foot.setBorder(BorderFactory.createEmptyBorder(2, 12, 10, 12));
            foot.add(note, BorderLayout.NORTH);
            foot.add(ChatParts.writeRow(field, send), BorderLayout.CENTER);
            JPanel inside = ChatParts.clear(new BorderLayout(0, 0));
            inside.add(toolsAndLine, BorderLayout.NORTH);
            inside.add(talk, BorderLayout.CENTER);
            inside.add(foot, BorderLayout.SOUTH);
            box.add(inside, BorderLayout.CENTER);
            talkPlace.add(box, BorderLayout.CENTER);
        }
        Assets.Texts.applyOrientation(talkPlace);
        talkPlace.revalidate();
        talkPlace.repaint();
    }

    /** A friend in the list: the friend's picture, the name, online or not, and how many lines are new. */
    private final class FriendRow extends JButton {

        private final Friend friend;

        FriendRow(Friend friend) {
            this.friend = friend;
            setName("chatFriend." + friend.name());
            setLayout(new BorderLayout(10, 0));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            Color color = new Color(friend.rgb());
            add(new PlayerParts.Avatar(color, 38, true), BorderLayout.LINE_START);
            JPanel texts = ChatParts.clear(new GridLayout(2, 1, 0, 0));
            texts.add(PlayerParts.comic(friend.name().toUpperCase(Locale.ROOT), 18f,
                    Keys.dark() ? Color.WHITE : Theme.Brand.INK));
            String where = Assets.Texts.get(friend.muted() ? "chat.muted" : friend.online() ? "chat.online"
                    : "chat.offline");
            texts.add(PlayerParts.label(where, 12f, true, friend.online() && !friend.muted() ? new Color(0x16A34A)
                    : Theme.textMuted()));
            add(texts, BorderLayout.CENTER);
            ChatParts.CountBadge count = new ChatParts.CountBadge();
            count.show(friend.unread());
            JPanel end = ChatParts.clear(new GridBagLayout());
            end.add(count);
            add(end, BorderLayout.LINE_END);
            getAccessibleContext().setAccessibleName(friend.name() + ", " + where);
            addActionListener(e -> listener.chatFriendChosen(friend.name()));
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(super.getPreferredSize().width, 56);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean open = friend.name().equalsIgnoreCase(chosen);
            Color color = new Color(friend.rgb());
            java.awt.geom.RoundRectangle2D round = new java.awt.geom.RoundRectangle2D.Double(1.5, 1.5,
                    getWidth() - 3, getHeight() - 3, 18, 18);
            g2.setColor(open ? Theme.alpha(color, Keys.dark() ? 0.26 : 0.18) : Keys.face());
            g2.fill(round);
            g2.setColor(open ? color : Theme.alpha(Theme.Comic.inkColor(), Keys.dark() ? 1.0 : 0.55));
            g2.setStroke(new BasicStroke(open ? 2.6f : 1.6f));
            g2.draw(round);
            g2.dispose();
        }
    }

    /**
     * @return the friends the list shows, in their order
     */
    List<Friend> friends() {
        return new ArrayList<>(friends);
    }
}
