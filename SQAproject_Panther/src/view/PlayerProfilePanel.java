package view;

import model.Achievements;
import model.PlayedGame;
import model.PlayerAccounts;
import model.PlayerReport;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The profile page of a logged-in player. The player card is on top: the round panther, the name, the level with its
 * bar, the coins with the Shop key, and Edit and Log out. Under it are three boxes: Stats (classic games with two
 * rings, the games won in the other modes with small bars, and the lifelines used), Achievements (how many are
 * unlocked, the newest and the next one, with See all and My report) and Friends (who is online, with All friends and
 * Invite).
 */
public final class PlayerProfilePanel extends Widgets.Background {

    /**
     * Receives what the player does on the profile page.
     */
    public interface Listener {

        /** Back was pressed. */
        void profileClosed();

        /** Shop was pressed. */
        void profileShopChosen();

        /** Edit was pressed. */
        void profileEditChosen();

        /** The admin pressed the key that sets the coins of the profile. */
        default void profileCoinsChosen() {
        }

        /** Log out was pressed. */
        void profileLogOutChosen();

        /** See all, under the achievements, was pressed. */
        void profileAchievementsChosen();

        /** My report was pressed. */
        void profileReportChosen();

        /** All friends or Invite was pressed. */
        void profileFriendsChosen();

        /** Chat with friends was pressed. */
        default void profileChatChosen() {
        }

        /** My items was pressed. */
        void profileItemsChosen();
    }

    /** How many friends the Friends box shows. */
    static final int FRIENDS_SHOWN = 3;

    private static final PlayedGame.Mode[] MORE_MODES = {PlayedGame.Mode.TEAMS, PlayedGame.Mode.ELIMINATION,
            PlayedGame.Mode.COMPUTER, PlayedGame.Mode.CHAOS};

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final PlayerParts.PlayerCard card = new PlayerParts.PlayerCard(true);
    private final PlayerParts.Ring wonRing = new PlayerParts.Ring(new Color(0xA78BFA));
    private final PlayerParts.Ring rightRing = new PlayerParts.Ring(new Color(0xA78BFA));
    private final PlayerParts.Fact chomps = new PlayerParts.Fact(Assets.Texts.get("profile.chomps"));
    private final PlayerParts.Fact home = new PlayerParts.Fact(Assets.Texts.get("profile.home"));
    private final PlayerParts.Fact streak = new PlayerParts.Fact(Assets.Texts.get("profile.streak"));
    /** The second page of the classic games: wins, losses, chomps and how often the player was eaten. */
    private final PlayerParts.Fact wins = new PlayerParts.Fact(Assets.Texts.get("profile.wins"));
    private final PlayerParts.Fact losses = new PlayerParts.Fact(Assets.Texts.get("profile.losses"));
    private final PlayerParts.Fact chompsAgain = new PlayerParts.Fact(Assets.Texts.get("profile.chomps"));
    private final PlayerParts.Fact eaten = new PlayerParts.Fact(Assets.Texts.get("profile.eaten"));
    private final PlayerParts.Pager statsPager = new PlayerParts.Pager();
    private static final Color GOOD = new Color(0x34D399);
    private static final Color BAD = new Color(0xFF4D6D);
    /** The classic games of the player on the page, for the two pages of the numbers. */
    private PlayerReport classicGames = new PlayerReport(List.of(), null);
    private final PlayerParts.Fact lifelines = new PlayerParts.Fact(Assets.Texts.get("profile.lifelinesUsed"));
    private final Map<PlayedGame.Mode, JLabel> modeCounts = new EnumMap<>(PlayedGame.Mode.class);
    private final Map<PlayedGame.Mode, PlayerParts.Bar> modeBars = new EnumMap<>(PlayedGame.Mode.class);
    private final JLabel unlocked = PlayerParts.label(" ", 12f, true, PlayerParts.words());
    private final PlayerParts.Bar unlockedBar = new PlayerParts.Bar(Theme.Brand.CYAN, new Color(0x8B5CF6), 12);
    private final Medals medals = new Medals();
    private final JLabel newest = PlayerParts.label(" ", 12.5f, true, PlayerParts.words());
    private final JLabel next = PlayerParts.label(" ", 12.5f, true, PlayerParts.words());
    private final JLabel online = PlayerParts.label(" ", 12.5f, true, PlayerParts.words());
    private final Widgets.PillLabel requests = new Widgets.PillLabel(" ", new Color(0xF59E0B));
    private final JPanel friendRows = new JPanel(new GridLayout(FRIENDS_SHOWN, 1, 0, 0));
    private final JButton seeAll = PlayerParts.pillKey(Assets.Texts.get("profile.seeAll"), new Color(0xFDBA74));
    private final JButton report = PlayerParts.pillKey(Assets.Texts.get("profile.reportOpen"), new Color(0xFDE047));
    private final JButton allFriends = PlayerParts.pillKey(Assets.Texts.get("profile.allFriends"),
            new Color(0x86EFAC));
    private final JButton invite = PlayerParts.pillKey(Assets.Texts.get("profile.invite"), new Color(0xF9A8D4));
    /** Opens the chat with friends. */
    private final JButton chat = PlayerParts.pillKey(Assets.Texts.get("chat.key"), new Color(0x7DD3FC));
    /** How many lines of the chats with friends are new. */
    private final ChatParts.CountBadge chatCount = new ChatParts.CountBadge();
    private Listener listener;

    /**
     * Builds the page; it is empty until a player is shown.
     */
    public PlayerProfilePanel() {
        super(new GridBagLayout());
        seeAll.setName("profileSeeAll");
        report.setName("profileReport");
        allFriends.setName("profileAllFriends");
        invite.setName("profileInvite");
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
        c.weightx = 1.9;
        content.add(statsBox(), c);
        c.gridx = 1;
        c.weightx = 1.1;
        content.add(achievementsBox(), c);
        c.gridx = 2;
        c.weightx = 1;
        c.insets = new Insets(8, 0, 0, 0);
        // The last column: the friends, and under them the yellow card that opens the player's own report.
        JPanel last = new JPanel(new GridBagLayout());
        last.setOpaque(false);
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = 0;
        l.weightx = 1;
        l.weighty = 1;
        l.fill = GridBagConstraints.BOTH;
        last.add(friendsBox(), l);
        l.gridy = 1;
        l.weighty = 0;
        l.insets = new Insets(8, 0, 0, 0);
        last.add(reportBox(), l);
        content.add(last, c);
        PlayerParts.page(this, back, Assets.Texts.get("profile.player.title"), content);
        // Log out stands on the line of the title, at its end.
        GridBagConstraints end = new GridBagConstraints();
        end.gridx = 0;
        end.gridy = 0;
        end.anchor = GridBagConstraints.LINE_END;
        end.insets = new Insets(0, 0, 0, 6);
        content.getParent().add(card.logOut, end);
        // Log out stands right above Edit: as wide as Edit and at the same place across, so the four keys are one
        // column.
        java.awt.event.ComponentAdapter above = new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                standLogOutAboveEdit();
            }

            @Override
            public void componentMoved(java.awt.event.ComponentEvent e) {
                standLogOutAboveEdit();
            }
        };
        card.edit.addComponentListener(above);
        card.addComponentListener(above);

        back.addActionListener(e -> tell(Listener::profileClosed));
        card.shop.addActionListener(e -> tell(Listener::profileShopChosen));
        card.items.addActionListener(e -> tell(Listener::profileItemsChosen));
        card.edit.addActionListener(e -> tell(Listener::profileEditChosen));
        card.setCoins.addActionListener(e -> tell(Listener::profileCoinsChosen));
        card.logOut.addActionListener(e -> tell(Listener::profileLogOutChosen));
        seeAll.addActionListener(e -> tell(Listener::profileAchievementsChosen));
        report.addActionListener(e -> tell(Listener::profileReportChosen));
        allFriends.addActionListener(e -> tell(Listener::profileFriendsChosen));
        invite.addActionListener(e -> tell(Listener::profileFriendsChosen));
    }

    private void tell(java.util.function.Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    /** Gives Log out the width of Edit and the place of Edit across the page. */
    private void standLogOutAboveEdit() {
        Container line = card.logOut.getParent();
        if (line == null || !(line.getLayout() instanceof GridBagLayout layout) || card.edit.getWidth() <= 0
                || !card.edit.isShowing() && card.edit.getParent() == null) {
            return;
        }
        Rectangle edit = SwingUtilities.convertRectangle(card.edit.getParent(), card.edit.getBounds(), line);
        Insets in = line.getInsets();
        boolean leftToRight = line.getComponentOrientation().isLeftToRight();
        // The room between the key and the end of its line, on the side where lines end.
        int room = Math.max(0, leftToRight ? line.getWidth() - in.right - (edit.x + edit.width) : edit.x - in.left);
        GridBagConstraints at = layout.getConstraints(card.logOut);
        Dimension size = new Dimension(edit.width, card.logOut.getPreferredSize().height);
        Insets wanted = leftToRight ? new Insets(0, 0, 0, room) : new Insets(0, room, 0, 0);
        if (!wanted.equals(at.insets) || !size.equals(card.logOut.getPreferredSize())) {
            at.insets = wanted;
            layout.setConstraints(card.logOut, at);
            card.logOut.setPreferredSize(size);
            line.revalidate();
        }
    }

    /**
     * Shows or hides the key that sets the coins of the profile.
     *
     * @param admin {@code true} while the admin of the game is logged in at this computer
     */
    public void showAdminKeys(boolean admin) {
        card.setCoins.setVisible(admin);
    }

    /**
     * Shows a message card over the page.
     *
     * @param title the title of the card
     * @param line  what it says
     */
    public void showMessage(String title, String line) {
        MessageCard.show(this, title.toUpperCase(java.util.Locale.ROOT), line, null, null);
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

    private JComponent statsBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("profile.stats"), new Color(0xA78BFA),
                new Color(0x7C3AED));
        JPanel columns = new JPanel(new GridLayout(1, 2, 8, 0));
        columns.setOpaque(false);

        PlayerParts.SoftBox classic = new PlayerParts.SoftBox(Assets.Texts.get("profile.classic"),
                PlayerParts.PURPLE, false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        JPanel rings = new JPanel(new GridLayout(1, 2, 4, 0));
        rings.setOpaque(false);
        rings.add(wonRing);
        rings.add(rightRing);
        classic.add(rings, c);
        // The numbers stand on two pages in the same four lines: the first three lines hold a number of each page.
        c.insets = new Insets(7, 0, 0, 0);
        for (PlayerParts.Fact fact : new PlayerParts.Fact[]{chomps, home, streak, wins, losses, chompsAgain, eaten}) {
            c.gridy++;
            classic.add(fact, c);
        }
        wins.tint(GOOD);
        chompsAgain.tint(GOOD);
        losses.tint(BAD);
        eaten.tint(BAD);
        c.gridy++;
        c.weighty = 1;
        classic.add(Box.createVerticalGlue(), c);
        c.weighty = 0;
        c.gridy++;
        c.insets = new Insets(4, 0, 2, 0);
        statsPager.setPages(2);
        statsPager.setOnTurn(this::showStatsPage);
        classic.add(statsPager, c);
        columns.add(classic);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        PlayerParts.SoftBox more = new PlayerParts.SoftBox(Assets.Texts.get("profile.moreModes"), PlayerParts.TEAL,
                false);
        GridBagConstraints m = new GridBagConstraints();
        m.gridx = 0;
        m.gridy = 1;
        m.weightx = 1;
        m.fill = GridBagConstraints.HORIZONTAL;
        more.add(PlayerParts.label(Assets.Texts.get("profile.gamesWon").toUpperCase(java.util.Locale.ROOT), 9.5f,
                true, Theme.textMuted()), m);
        for (PlayedGame.Mode mode : MORE_MODES) {
            JPanel line = new JPanel(new BorderLayout());
            line.setOpaque(false);
            line.add(PlayerParts.label(Assets.Texts.get("profile.mode." + mode.name()), 13.5f, true,
                    PlayerParts.words()), BorderLayout.LINE_START);
            JLabel count = PlayerParts.comic(" ", 15f, new Color(0x22D3EE));
            modeCounts.put(mode, count);
            line.add(count, BorderLayout.LINE_END);
            PlayerParts.Bar bar = new PlayerParts.Bar(new Color(0x22D3EE), new Color(0x22D3EE), 9);
            modeBars.put(mode, bar);
            m.gridy++;
            m.insets = new Insets(8, 0, 0, 0);
            more.add(line, m);
            m.gridy++;
            m.insets = new Insets(1, 0, 0, 0);
            more.add(bar, m);
        }
        // The title and the lines keep to the top of the box when the box is taller than they need.
        m.gridy++;
        m.weighty = 1;
        more.add(Box.createVerticalGlue(), m);
        PlayerParts.SoftBox lines = new PlayerParts.SoftBox(Assets.Texts.get("profile.lifelines"), PlayerParts.GREEN,
                false);
        GridBagConstraints l = new GridBagConstraints();
        l.gridx = 0;
        l.gridy = 1;
        l.weightx = 1;
        l.fill = GridBagConstraints.HORIZONTAL;
        lines.add(lifelines, l);
        GridBagConstraints r = new GridBagConstraints();
        r.gridx = 0;
        r.gridy = 0;
        r.weightx = 1;
        r.weighty = 1;
        r.fill = GridBagConstraints.BOTH;
        right.add(more, r);
        r.gridy = 1;
        r.weighty = 0;
        r.insets = new Insets(6, 0, 0, 0);
        right.add(lines, r);
        columns.add(right);
        box.add(columns, BorderLayout.CENTER);
        return box;
    }

    private JComponent achievementsBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("achievements.title"),
                new Color(0xFDBA74), new Color(0xF97316));
        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(unlocked, BorderLayout.LINE_START);
        top.add(PlayerParts.label(Assets.Texts.get("profile.coinsEach", PlayerAccounts.ACHIEVEMENT_COINS), 11.5f,
                false, Theme.textMuted()), BorderLayout.LINE_END);
        column.add(top, c);
        c.gridy++;
        c.insets = new Insets(4, 0, 6, 0);
        column.add(unlockedBar, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 6, 0);
        column.add(medals, c);
        c.gridy++;
        column.add(named(Assets.Texts.get("profile.newest"), newest, PlayerParts.PINK), c);
        c.gridy++;
        column.add(named(Assets.Texts.get("profile.next"), next, PlayerParts.PURPLE), c);
        c.gridy++;
        c.weighty = 1;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.PAGE_START;
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        keys.setOpaque(false);
        keys.add(seeAll);
        // See all stands clear of the box above it.
        c.insets = new Insets(12, 0, 0, 0);
        column.add(keys, c);
        box.add(column, BorderLayout.CENTER);
        return box;
    }

    private static JComponent named(String caption, JLabel value, Color color) {
        PlayerParts.SoftBox box = new PlayerParts.SoftBox(null, color, false);
        box.setBorder(BorderFactory.createEmptyBorder(4, 9, 5, 9));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.anchor = GridBagConstraints.LINE_START;
        box.add(PlayerParts.label(caption.toUpperCase(java.util.Locale.ROOT), 9.5f, true,
                Keys.dark() ? Theme.mix(color, Color.WHITE, 0.6) : color), c);
        c.gridy = 1;
        box.add(value, c);
        return box;
    }

    /**
     * @return the yellow card of the player's own report: one line that says what the report holds, and the key
     *         that opens it, where the report is saved and printed
     */
    private JComponent reportBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("profile.myReport"), new Color(0xFDE047),
                new Color(0xF59E0B));
        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        JLabel line = new JLabel(Assets.Texts.get("profile.reportLine"), SwingConstants.CENTER);
        line.setFont(Theme.Fonts.baseFont(12f, false));
        line.setForeground(Theme.textMuted());
        column.add(line, c);
        c.gridy++;
        c.insets = new Insets(6, 0, 0, 0);
        column.add(report, c);
        box.add(column, BorderLayout.CENTER);
        return box;
    }

    private JComponent friendsBox() {
        PlayerParts.BandBox box = new PlayerParts.BandBox(Assets.Texts.get("friends.title"), new Color(0x34D399),
                new Color(0x0D9488));
        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        top.add(online, BorderLayout.LINE_START);
        requests.setFont(Theme.Fonts.baseFont(10.5f, true));
        JPanel pill = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        pill.setOpaque(false);
        pill.add(requests);
        top.add(pill, BorderLayout.LINE_END);
        column.add(top, c);
        c.gridy++;
        c.insets = new Insets(4, 0, 6, 0);
        friendRows.setOpaque(false);
        column.add(friendRows, c);
        c.gridy++;
        c.weighty = 1;
        c.fill = GridBagConstraints.NONE;
        c.anchor = GridBagConstraints.PAGE_START;
        c.insets = new Insets(0, 0, 0, 0);
        JPanel keys = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 0));
        keys.setOpaque(false);
        keys.add(allFriends);
        keys.add(invite);
        c.weighty = 0;
        column.add(keys, c);
        // The chat with friends opens from the Friends box; the gold count on its corner says how many lines are new.
        c.gridy++;
        c.weighty = 1;
        c.insets = new Insets(8, 0, 0, 0);
        chat.setName("profileChat");
        chat.setToolTipText(Assets.Texts.get("chat.tip"));
        chat.addActionListener(e -> tell(Listener::profileChatChosen));
        JPanel chatHolder = new JPanel(null) {
            @Override
            public Dimension getPreferredSize() {
                Dimension key = chat.getPreferredSize();
                return new Dimension(key.width + 14, key.height + 10);
            }

            @Override
            public void doLayout() {
                Dimension key = chat.getPreferredSize();
                chat.setBounds(7, 10, key.width, key.height);
                boolean leftToRight = getComponentOrientation().isLeftToRight();
                chatCount.setBounds(leftToRight ? 7 + key.width - 15 : 0, 0, 24, 26);
            }

            @Override
            public boolean isOptimizedDrawingEnabled() {
                // The count lies over the corner of the key.
                return false;
            }
        };
        chatHolder.setOpaque(false);
        chatHolder.add(chatCount);
        chatHolder.add(chat);
        column.add(chatHolder, c);
        box.add(column, BorderLayout.CENTER);
        return box;
    }

    /**
     * Shows on the Chat with friends key how many lines are new.
     *
     * @param count how many lines the player has not read; 0 shows no count
     */
    public void showNewChatLines(int count) {
        chatCount.show(count);
    }

    /**
     * @return how many new chat lines the key shows
     */
    int newChatLines() {
        return chatCount.number();
    }

    // ------------------------------------------------------------------ showing a player

    /**
     * Shows the page of the classic numbers the pager stands on. Page 1: the share of the games won and of the
     * right answers in the rings, then chomps, panthers home and the best streak. Page 2: wins against losses
     * and chomps against times eaten in the rings, then the four numbers behind them.
     */
    private void showStatsPage() {
        boolean second = statsPager.page() == 1;
        PlayerReport.Share won = classicGames.won();
        if (second) {
            int lost = won.whole() - won.part();
            int ate = classicGames.chomps();
            int wasEaten = classicGames.eaten();
            wonRing.set(won.share(), Assets.Texts.get("profile.winLoss", ratio(won.part(), lost)));
            rightRing.set(ate + wasEaten == 0 ? 0 : (double) ate / (ate + wasEaten),
                    Assets.Texts.get("profile.killDeath", ratio(ate, wasEaten)));
        } else {
            wonRing.set(won.share(), Assets.Texts.get("profile.wonOf", won.part(), won.whole()));
            rightRing.set(classicGames.right().share(), Assets.Texts.get("profile.rightAnswers"));
        }
        for (PlayerParts.Fact fact : new PlayerParts.Fact[]{chomps, home, streak}) {
            fact.setVisible(!second);
        }
        for (PlayerParts.Fact fact : new PlayerParts.Fact[]{wins, losses, chompsAgain, eaten}) {
            fact.setVisible(second);
        }
        revalidate();
        repaint();
    }

    /**
     * @param part  a count
     * @param other the count it is measured against
     * @return the first divided by the second with two decimals; the first itself when the second is zero
     */
    static String ratio(int part, int other) {
        return String.format(java.util.Locale.ROOT, "%.2f", other == 0 ? part : (double) part / other);
    }

    /**
     * Shows the days in a row of the daily challenge beside the coins.
     *
     * @param days how many days in a row the player finished the daily challenge
     */
    public void showDailyStreak(int days) {
        card.showStreak(days);
    }

    /**
     * Shows a player on the page.
     *
     * @param profile      the profile of the player
     * @param games        the report of every game the player played
     * @param achievements the achievements the player unlocked, in the order they were unlocked
     * @param friends      the friends of the player, or {@code null} while they are not known
     */
    public void show(PlayerAccounts.Profile profile, PlayerReport games, List<Achievements.Achievement> achievements,
                     PlayerAccounts.Friends friends) {
        card.show(profile);
        PlayerReport classic = new PlayerReport(games.games().stream()
                .filter(game -> game.mode() == PlayedGame.Mode.CLASSIC).toList(), null);
        classicGames = classic;
        chomps.set(classic.chomps());
        home.set(classic.home());
        streak.set(classic.bestStreak());
        wins.set(classic.won().part());
        losses.set(classic.won().whole() - classic.won().part());
        chompsAgain.set(classic.chomps());
        eaten.set(classic.eaten());
        showStatsPage();
        lifelines.set(games.lifelines());
        for (PlayedGame.Mode mode : MORE_MODES) {
            PlayerReport.Share share = games.mode(mode);
            JLabel count = modeCounts.get(mode);
            count.setText(Assets.Texts.get("profile.of", share.part(), share.whole()).toUpperCase(
                    java.util.Locale.ROOT));
            // The letters of the language of the game: the comic font has no letters for every script.
            count.setFont(Theme.Fonts.comicFont(15f, count.getText()));
            modeBars.get(mode).setShare(share.share());
        }
        int all = Achievements.Achievement.values().length;
        unlocked.setText(Assets.Texts.get("profile.unlocked", achievements.size(), all));
        unlockedBar.setShare((double) achievements.size() / all);
        medals.show(achievements);
        newest.setText(achievements.isEmpty() ? Assets.Texts.get("profile.none")
                : Assets.Texts.get("achievement." + achievements.get(achievements.size() - 1).name()));
        Achievements.Achievement ahead = null;
        for (Achievements.Achievement achievement : Achievements.Achievement.values()) {
            if (!achievements.contains(achievement)) {
                ahead = achievement;
                break;
            }
        }
        next.setText(ahead == null ? Assets.Texts.get("profile.allDone")
                : Assets.Texts.get("achievement." + ahead.name()));
        showFriends(friends);
        revalidate();
        repaint();
    }

    private void showFriends(PlayerAccounts.Friends friends) {
        friendRows.removeAll();
        if (friends == null) {
            online.setText(" ");
            requests.setVisible(false);
            return;
        }
        online.setText(Assets.Texts.get("profile.online", friends.online(), friends.friends().size()));
        requests.setVisible(!friends.requests().isEmpty());
        requests.setText(Assets.Texts.get(friends.requests().size() == 1 ? "profile.request" : "profile.requests",
                friends.requests().size()));
        List<PlayerAccounts.Friend> shown = new ArrayList<>(friends.friends());
        for (int i = 0; i < Math.min(FRIENDS_SHOWN, shown.size()); i++) {
            friendRows.add(new FriendRow(shown.get(i), i > 0));
        }
        if (shown.isEmpty()) {
            JLabel none = PlayerParts.label(Assets.Texts.get("friends.none"), 12f, false, Theme.textMuted());
            friendRows.add(none);
        }
    }

    /**
     * @return what the page says, for the tests and for reading aloud: the card, the rings, the modes, the
     *         achievements and the friends
     */
    public String shownText() {
        StringBuilder text = new StringBuilder(card.shown());
        text.append(" | ").append(wonRing.getAccessibleContext().getAccessibleName());
        text.append(" | ").append(rightRing.getAccessibleContext().getAccessibleName());
        text.append(" | ").append(chomps.shown()).append(' ').append(home.shown()).append(' ').append(streak.shown());
        for (PlayedGame.Mode mode : MORE_MODES) {
            text.append(" | ").append(mode.name()).append(' ').append(modeCounts.get(mode).getText());
        }
        text.append(" | ").append(lifelines.shown());
        text.append(" | ").append(unlocked.getText()).append(" | ").append(newest.getText()).append(" | ")
                .append(next.getText()).append(" | ").append(online.getText());
        if (requests.isVisible()) {
            text.append(" | ").append(requests.getText());
        }
        for (Component row : friendRows.getComponents()) {
            if (row instanceof FriendRow friend) {
                text.append(" | ").append(friend.getAccessibleContext().getAccessibleName());
            }
        }
        return text.toString();
    }

    /**
     * @param friend a friend
     * @return where the friend is, in short words: Playing now, Online or Offline
     */
    static String shortStatus(PlayerAccounts.Friend friend) {
        return Assets.Texts.get(switch (friend.presence()) {
            case GAME -> "friends.short.playing";
            case OFFLINE -> "friends.short.offline";
            default -> "friends.short.online";
        });
    }

    /**
     * @param presence where a friend is
     * @return the color of the dot before the words: orange in a game, green online, grey offline
     */
    static Color dot(PlayerAccounts.Presence presence) {
        return switch (presence) {
            case GAME -> new Color(0xF59E0B);
            case OFFLINE -> new Color(0xB8B5C8);
            default -> new Color(0x22C55E);
        };
    }

    /**
     * One friend in the Friends box: the round panther, the name, and a dot with where the friend is.
     */
    private static final class FriendRow extends JPanel {

        private final PlayerAccounts.Friend friend;
        private final boolean line;

        FriendRow(PlayerAccounts.Friend friend, boolean line) {
            super(new BorderLayout(8, 0));
            this.friend = friend;
            this.line = line;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(5, 0, 5, 0));
            add(new PlayerParts.Avatar(new Color(friend.color()), 30, false), BorderLayout.LINE_START);
            JPanel words = new JPanel(new GridLayout(2, 1));
            words.setOpaque(false);
            words.add(PlayerParts.label(friend.name(), 13f, true, PlayerParts.words()));
            JLabel status = PlayerParts.label(shortStatus(friend), 11f, true, Theme.textMuted());
            status.setIcon(new Icon() {
                @Override
                public void paintIcon(Component c, Graphics g, int x, int y) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(dot(friend.presence()));
                    g2.fill(new Ellipse2D.Double(x, y, 8, 8));
                    g2.dispose();
                }

                @Override
                public int getIconWidth() {
                    return 8;
                }

                @Override
                public int getIconHeight() {
                    return 8;
                }
            });
            status.setIconTextGap(5);
            words.add(status);
            add(words, BorderLayout.CENTER);
            getAccessibleContext().setAccessibleName(friend.name() + ": " + shortStatus(friend));
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (line) {
                g.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.14));
                g.fillRect(0, 0, getWidth(), 1);
            }
        }
    }

    /**
     * The row of medals: one round panther for every achievement, in its color once it is unlocked and grey with a
     * lock before.
     */
    private static final class Medals extends JComponent {

        private List<Achievements.Achievement> unlocked = List.of();

        Medals() {
            setPreferredSize(new Dimension(180, 34));
        }

        void show(List<Achievements.Achievement> unlocked) {
            this.unlocked = List.copyOf(unlocked);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Achievements.Achievement[] all = Achievements.Achievement.values();
            double size = Math.min(getHeight() - 2, (getWidth() - 4.0 * (all.length - 1)) / all.length);
            double step = (getWidth() - size) / Math.max(1, all.length - 1);
            boolean ltr = getComponentOrientation().isLeftToRight();
            for (int i = 0; i < all.length; i++) {
                double cx = size / 2 + step * (ltr ? i : all.length - 1 - i);
                double cy = getHeight() / 2.0;
                if (unlocked.contains(all[i])) {
                    Theme.Panther.paintAvatar(g2, cx, cy, size, AchievementsPage.PANTHERS[i], 0);
                } else {
                    g2.setColor(Keys.dark() ? new Color(0x34314F) : new Color(0xE4E2EC));
                    g2.fill(new Ellipse2D.Double(cx - size / 2, cy - size / 2, size, size));
                    AchievementsPage.AchievementCard.paintLock(g2, cx, cy, size * 0.42);
                }
            }
            g2.dispose();
        }
    }
}
