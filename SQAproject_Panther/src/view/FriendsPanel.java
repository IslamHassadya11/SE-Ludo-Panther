package view;

import model.PlayerAccounts;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.Locale;

/**
 * The friends page of a logged-in player. The player card stays on top. Under it are three boxes: My friends (every
 * friend on a light blue plate with where the friend is, and Invite for a friend who is online), Add a friend (a
 * username and Add, and under it the requests of other players with Accept and No) and Invites (who invited the
 * player to a room, with Join and Later). Long lists are turned in pages.
 */
public final class FriendsPanel extends Widgets.Background {

    /**
     * Receives what the player does on the friends page.
     */
    public interface Listener {

        /** Back was pressed. */
        void friendsClosed();

        /** Shop, on the player card, was pressed. */
        void friendsShopChosen();

        /** Edit, on the player card, was pressed. */
        void friendsEditChosen();

        /** Log out, on the player card, was pressed. */
        void friendsLogOutChosen();

        /**
         * Add was pressed.
         *
         * @param username the typed username
         */
        void friendAddRequested(String username);

        /**
         * A request was answered.
         *
         * @param name   the player who asked
         * @param accept {@code true} for Accept, {@code false} for No
         */
        void friendRequestAnswered(String name, boolean accept);

        /**
         * Invite was pressed on a friend.
         *
         * @param name the friend
         */
        void friendInviteRequested(String name);

        /**
         * Join was pressed on an invitation.
         *
         * @param invite the invitation
         */
        void inviteJoinRequested(PlayerAccounts.Invite invite);

        /**
         * Later was pressed on an invitation.
         *
         * @param invite the invitation
         */
        void inviteLaterChosen(PlayerAccounts.Invite invite);
    }

    /** How many friends one page of My friends shows. */
    static final int FRIENDS_A_PAGE = 4;
    /** How many invitations the Invites box shows. */
    static final int INVITES_SHOWN = 2;

    private static final Color KEY_PURPLE = new Color(0x8B5CF6);
    private static final Color KEY_PURPLE_END = new Color(0xB79CFF);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final PlayerParts.PlayerCard card = new PlayerParts.PlayerCard();
    private final JPanel plates = new JPanel(new GridLayout(FRIENDS_A_PAGE, 1, 0, 6));
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JLabel count = PlayerParts.label(" ", 12f, true, Theme.textMuted());
    private final Widgets.TextField username = new Widgets.TextField(12, Assets.Texts.get("friends.typeName"));
    private final Widgets.Button add = PlayerParts.key(Assets.Texts.get("friends.add"), KEY_PURPLE, KEY_PURPLE_END,
            13f);
    private final Widgets.Paragraph message = new Widgets.Paragraph(" ", Theme.Fonts.baseFont(11.5f, true),
            Theme.textMuted(), 190);
    private final JPanel requestHolder = new JPanel(new BorderLayout());
    private final JPanel inviteRows = new JPanel(new GridBagLayout());
    private PlayerAccounts.Friends friends = new PlayerAccounts.Friends(List.of(), List.of(), List.of());
    private Listener listener;

    /**
     * Builds the page; it is empty until a player is shown.
     */
    public FriendsPanel() {
        super(new GridBagLayout());
        add.setName("friendAdd");
        JPanel content = new JPanel(new GridBagLayout());
        content.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        content.add(card, c);
        c.gridy = 1;
        c.gridwidth = 1;
        c.fill = GridBagConstraints.BOTH;
        c.insets = new Insets(8, 0, 0, 6);
        content.add(myFriendsBox(), c);
        c.gridx = 1;
        content.add(addBox(), c);
        c.gridx = 2;
        c.insets = new Insets(8, 0, 0, 0);
        content.add(invitesBox(), c);
        PlayerParts.page(this, back, Assets.Texts.get("friends.title"), content);

        back.addActionListener(e -> tell(Listener::friendsClosed));
        card.shop.addActionListener(e -> tell(Listener::friendsShopChosen));
        // My items is a key of the profile page only.
        card.items.setVisible(false);
        card.edit.addActionListener(e -> tell(Listener::friendsEditChosen));
        card.logOut.addActionListener(e -> tell(Listener::friendsLogOutChosen));
        add.addActionListener(e -> {
            String name = username.getText().strip();
            if (!name.isEmpty()) {
                tell(l -> l.friendAddRequested(name));
            }
        });
        username.addActionListener(e -> add.doClick());
        pager.setOnTurn(this::showPlates);
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    /**
     * Connects the page to its controller.
     *
     * @param listener receives what the player does on this page
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    // ------------------------------------------------------------------ the three boxes

    private JComponent myFriendsBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("friends.mine"), new Color(0x22D3EE),
                new Color(0x3B82F6)) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(292, super.getPreferredSize().height);
            }
        };
        plates.setOpaque(false);
        box.add(plates, BorderLayout.CENTER);
        JPanel foot = new JPanel(new GridLayout(2, 1));
        foot.setOpaque(false);
        count.setHorizontalAlignment(SwingConstants.CENTER);
        foot.add(count);
        foot.add(pager);
        foot.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        box.add(foot, BorderLayout.PAGE_END);
        return box;
    }

    private JComponent addBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("friends.addTitle"), new Color(0xA78BFA),
                new Color(0x7C3AED)) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(292, super.getPreferredSize().height);
            }
        };
        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        column.add(PlayerParts.label(Assets.Texts.get("login.username"), 12.5f, true, PlayerParts.words()), c);
        c.gridy++;
        c.insets = new Insets(3, 0, 6, 0);
        column.add(Keys.raised(username, new Color(0xC4B5FD)), c);
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.LINE_END;
        c.insets = new Insets(0, 0, 0, 0);
        column.add(add, c);
        c.gridy++;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(4, 0, 2, 0);
        column.add(message, c);
        c.gridy++;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(2, 0, 4, 0);
        column.add(PlayerParts.comic(Assets.Texts.get("friends.requests"), 15f, PlayerParts.INK), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 0, 0);
        requestHolder.setOpaque(false);
        column.add(requestHolder, c);
        c.gridy++;
        c.weighty = 1;
        column.add(Box.createVerticalGlue(), c);
        box.add(column, BorderLayout.CENTER);
        return box;
    }

    private JComponent invitesBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("friends.invites"), new Color(0xF9A8D4),
                new Color(0xEC4899)) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(292, super.getPreferredSize().height);
            }
        };
        inviteRows.setOpaque(false);
        box.add(inviteRows, BorderLayout.CENTER);
        return box;
    }

    // ------------------------------------------------------------------ showing

    /**
     * Shows the player and the friends.
     *
     * @param profile the profile of the player
     * @param friends the friends, the requests and the invitations
     */
    public void show(PlayerAccounts.Profile profile, PlayerAccounts.Friends friends) {
        card.show(profile);
        this.friends = friends;
        pager.setPages((friends.friends().size() + FRIENDS_A_PAGE - 1) / FRIENDS_A_PAGE);
        count.setText(friends.friends().isEmpty() ? Assets.Texts.get("friends.none")
                : friends.friends().size() == 1 ? Assets.Texts.get("friends.countOne", friends.online())
                : Assets.Texts.get("friends.count", friends.friends().size(), friends.online()));
        showPlates();
        showRequest();
        showInvites();
        revalidate();
        repaint();
    }

    private void showPlates() {
        plates.removeAll();
        List<PlayerAccounts.Friend> all = friends.friends();
        int from = pager.page() * FRIENDS_A_PAGE;
        for (int i = from; i < Math.min(all.size(), from + FRIENDS_A_PAGE); i++) {
            plates.add(new Plate(all.get(i)));
        }
        for (int i = plates.getComponentCount(); i < FRIENDS_A_PAGE; i++) {
            plates.add(Box.createRigidArea(new Dimension(10, 46)));
        }
        plates.revalidate();
        plates.repaint();
    }

    private void showRequest() {
        requestHolder.removeAll();
        if (friends.requests().isEmpty()) {
            requestHolder.add(PlayerParts.label(Assets.Texts.get("friends.noRequests"), 11.5f, false,
                    Theme.textMuted()), BorderLayout.CENTER);
        } else {
            requestHolder.add(new Request(friends.requests().get(0), friends.requests().size() - 1),
                    BorderLayout.CENTER);
        }
        requestHolder.revalidate();
    }

    private void showInvites() {
        inviteRows.removeAll();
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        List<PlayerAccounts.Invite> invites = friends.invites();
        for (int i = 0; i < Math.min(INVITES_SHOWN, invites.size()); i++) {
            inviteRows.add(new InviteRow(invites.get(i), i > 0), c);
            c.gridy++;
        }
        if (invites.isEmpty()) {
            inviteRows.add(PlayerParts.label(Assets.Texts.get("friends.noInvites"), 11.5f, false, Theme.textMuted()),
                    c);
            c.gridy++;
        }
        c.weighty = 1;
        inviteRows.add(Box.createVerticalGlue(), c);
        inviteRows.revalidate();
    }

    /**
     * Says what happened to Add: the request was sent, or why it was not.
     *
     * @param text    what to tell the player
     * @param problem {@code true} for a problem, {@code false} for good news
     */
    public void showMessage(String text, boolean problem) {
        if (problem && text != null && !text.isBlank()) {
            // A problem is told in a card with the panther over the page, where it cannot be missed.
            message.setText(" ");
            MessageCard.show(this, Assets.Texts.get("problem.title").toUpperCase(java.util.Locale.ROOT), text, null,
                    null);
            return;
        }
        message.setForeground(PlayerParts.GREEN);
        message.setText(text);
        if (!problem) {
            username.setText("");
        }
    }

    /**
     * @param friend a friend
     * @return where the friend is, in the words of a plate
     */
    static String status(PlayerAccounts.Friend friend) {
        return switch (friend.presence()) {
            case GAME -> friend.level() == null ? Assets.Texts.get("friends.short.playing")
                    : Assets.Texts.get("friends.status.game", Assets.Texts.level(friend.level()));
            case ROOM -> Assets.Texts.get("friends.status.room");
            case MENU -> Assets.Texts.get("friends.status.menu");
            default -> Assets.Texts.get("friends.short.offline");
        };
    }

    /**
     * @param invite an invitation
     * @return its second line: the room, the level and how many players are in it
     */
    static String roomLine(PlayerAccounts.Invite invite) {
        return invite.level() == null
                ? Assets.Texts.get("friends.invite.roomPlain", invite.code(), invite.players(), invite.size())
                : Assets.Texts.get("friends.invite.room", invite.code(), Assets.Texts.level(invite.level()),
                invite.players(), invite.size());
    }

    /**
     * @return what the page says, for the tests and for reading aloud
     */
    public String shownText() {
        StringBuilder text = new StringBuilder(card.shown()).append(" | ").append(count.getText());
        for (Component plate : plates.getComponents()) {
            if (plate instanceof Plate) {
                text.append(" | ").append(plate.getAccessibleContext().getAccessibleName());
            }
        }
        for (Component part : requestHolder.getComponents()) {
            text.append(" | ").append(part instanceof JLabel label ? label.getText()
                    : part.getAccessibleContext().getAccessibleName());
        }
        for (Component row : inviteRows.getComponents()) {
            if (row instanceof InviteRow || row instanceof JLabel) {
                text.append(" | ").append(row instanceof JLabel label ? label.getText()
                        : row.getAccessibleContext().getAccessibleName());
            }
        }
        return text.toString();
    }

    /**
     * @return the key that turns My friends to its next page
     */
    AbstractButton nextPage() {
        return pager.next();
    }

    private static Icon dot(PlayerAccounts.Presence presence) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(PlayerProfilePanel.dot(presence));
                g2.fill(new Ellipse2D.Double(x, y, 9, 9));
                g2.setColor(Theme.alpha(PlayerParts.INK, 0.6));
                g2.setStroke(new BasicStroke(1f));
                g2.draw(new Ellipse2D.Double(x, y, 9, 9));
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return 10;
            }

            @Override
            public int getIconHeight() {
                return 10;
            }
        };
    }

    /**
     * One friend on a light blue plate: the round panther, the name in comic letters, a dot with where the friend
     * is, and Invite while the friend is online and not in a game. A friend who is offline is pale.
     */
    private final class Plate extends JPanel {

        private final boolean offline;

        Plate(PlayerAccounts.Friend friend) {
            super(new BorderLayout(8, 0));
            offline = friend.presence() == PlayerAccounts.Presence.OFFLINE;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 9, 8, 8));
            Color color = new Color(friend.color());
            add(new PlayerParts.Avatar(offline ? Theme.mix(color, Color.WHITE, 0.45) : color, 32, false),
                    BorderLayout.LINE_START);
            JPanel words = new JPanel(new GridLayout(2, 1));
            words.setOpaque(false);
            JLabel name = PlayerParts.comic(friend.name(), 16f, PlayerParts.INK);
            JLabel where = PlayerParts.label(status(friend), 11f, true, PlayerParts.words());
            where.setIcon(dot(friend.presence()));
            where.setIconTextGap(5);
            if (offline) {
                name.setForeground(new Color(0x9A96B5));
                where.setForeground(new Color(0x9A96B5));
            }
            words.add(name);
            words.add(where);
            add(words, BorderLayout.CENTER);
            if (friend.presence() == PlayerAccounts.Presence.MENU
                    || friend.presence() == PlayerAccounts.Presence.ROOM) {
                Widgets.Button invite = PlayerParts.key(Assets.Texts.get("profile.invite"), KEY_PURPLE,
                        KEY_PURPLE_END, 12f);
                invite.setBorder(BorderFactory.createEmptyBorder(6, 12, 7, 12));
                invite.setName("invite " + friend.name());
                invite.addActionListener(e -> tell(l -> l.friendInviteRequested(friend.name())));
                JPanel holder = new JPanel(new GridBagLayout());
                holder.setOpaque(false);
                holder.add(invite);
                add(holder, BorderLayout.LINE_END);
            }
            getAccessibleContext().setAccessibleName(friend.name() + ": " + status(friend));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color blue = new Color(0x38BDF8);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 6, 12, 12);
            g2.setColor(offline ? new Color(0xB9B5D0) : blue);
            g2.fill(new RoundRectangle2D.Double(1.5, 4.5, getWidth() - 3, getHeight() - 6, 12, 12));
            g2.setColor(offline ? (Keys.dark() ? new Color(0x2E2C48) : new Color(0xF5F4FA))
                    : Theme.mix(blue, Decor.face(), Keys.dark() ? 0.25 : 0.16));
            g2.fill(face);
            g2.setColor(offline ? new Color(0x8E8AA8) : PlayerParts.INK);
            g2.setStroke(new BasicStroke(1.9f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * The first request in a light purple box with a dashed frame, with Accept and No under it, and how many more
     * requests wait.
     */
    private final class Request extends JPanel {

        Request(String name, int more) {
            super(new GridBagLayout());
            setOpaque(false);
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, new Color(0x8B5CF6), true);
            box.setLayout(new BorderLayout(8, 0));
            box.setBorder(BorderFactory.createEmptyBorder(6, 9, 6, 9));
            box.add(new PlayerParts.Avatar(new Color(0xA472F5), 26, false), BorderLayout.LINE_START);
            box.add(PlayerParts.label(Assets.Texts.get("friends.wants", name), 12f, true, PlayerParts.words()),
                    BorderLayout.CENTER);
            add(box, c);
            Widgets.Button accept = PlayerParts.key(Assets.Texts.get("friends.accept"), KEY_PURPLE, KEY_PURPLE_END,
                    12.5f);
            accept.setName("friendAccept");
            accept.addActionListener(e -> tell(l -> l.friendRequestAnswered(name, true)));
            PlayerParts.WhiteKey no = new PlayerParts.WhiteKey(Assets.Texts.get("friends.no"));
            no.setName("friendNo");
            no.addActionListener(e -> tell(l -> l.friendRequestAnswered(name, false)));
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
            keys.setOpaque(false);
            if (more > 0) {
                keys.add(PlayerParts.label(Assets.Texts.get("friends.more", more), 11f, true, Theme.textMuted()));
            }
            keys.add(accept);
            keys.add(no);
            c.gridy = 1;
            c.insets = new Insets(6, 0, 0, 0);
            add(keys, c);
            getAccessibleContext().setAccessibleName(Assets.Texts.get("friends.wants", name));
        }
    }

    /**
     * One invitation: the round panther of the friend, who invites in comic letters, the room in a line under it,
     * and Join and Later.
     */
    private final class InviteRow extends JPanel {

        private final boolean line;

        InviteRow(PlayerAccounts.Invite invite, boolean line) {
            super(new GridBagLayout());
            this.line = line;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(line ? 8 : 0, 0, 8, 0));
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridheight = 2;
            c.anchor = GridBagConstraints.PAGE_START;
            add(new PlayerParts.Avatar(new Color(invite.color()), 34, false), c);
            c.gridx = 1;
            c.gridheight = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(0, 8, 0, 0);
            String who = Assets.Texts.get("friends.invitesYou", invite.from());
            add(PlayerParts.comic(who, 15f, PlayerParts.INK), c);
            c.gridy = 1;
            Widgets.Paragraph room = new Widgets.Paragraph(roomLine(invite), Theme.Fonts.baseFont(11.5f, true),
                    PlayerParts.words(), 170);
            add(room, c);
            Widgets.Button join = PlayerParts.key(Assets.Texts.get("friends.join"), new Color(0x16A34A),
                    new Color(0x34D399), 12.5f);
            join.setName("join " + invite.from());
            join.addActionListener(e -> tell(l -> l.inviteJoinRequested(invite)));
            Widgets.Button later = PlayerParts.key(Assets.Texts.get("friends.later"), new Color(0x2563EB),
                    new Color(0x38BDF8), 12.5f);
            later.setName("later " + invite.from());
            later.addActionListener(e -> tell(l -> l.inviteLaterChosen(invite)));
            JPanel keys = new JPanel(new GridLayout(1, 2, 6, 0));
            keys.setOpaque(false);
            keys.add(join);
            keys.add(later);
            c.gridx = 0;
            c.gridy = 2;
            c.gridwidth = 2;
            c.insets = new Insets(6, 0, 0, 0);
            add(keys, c);
            getAccessibleContext().setAccessibleName(who.toUpperCase(Locale.ROOT) + " " + roomLine(invite));
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (line) {
                g.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.14));
                g.fillRect(0, 0, getWidth(), 1);
            }
        }
    }
}
