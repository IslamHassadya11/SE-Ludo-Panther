package view;

import model.Achievements;
import model.Game;
import model.PlayedGame;
import model.PlayerAccounts;
import model.PlayerReport;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import javax.swing.text.JTextComponent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the pages of a logged-in player: what the profile page and the friends page show for a player, the keys
 * they pass on, the pages of a long list of friends, and the Edit window.
 */
class PlayerPagesTest {

    private static final PlayerAccounts.Profile ISLAM = new PlayerAccounts.Profile("Islam", 6620, 1240, 5, 2,
            LocalDate.of(2026, 12, 1), List.of("Fahid", "Rami"), 0x2EE66B);

    private static PlayedGame game(PlayedGame.Mode mode, int place, int right, int wrong, int chomps, int home,
                                   int streak, int lifelines) {
        return new PlayedGame(LocalDate.of(2026, 12, 20), Game.Level.MEDIUM, mode, place, 4, List.of(right),
                List.of(wrong), chomps, 1, home, 3, streak, lifelines, 1500, mode == PlayedGame.Mode.COMPUTER);
    }

    private static final List<PlayedGame> GAMES = List.of(
            game(PlayedGame.Mode.CLASSIC, 1, 3, 1, 2, 4, 3, 1),
            game(PlayedGame.Mode.CLASSIC, 3, 1, 3, 1, 2, 1, 0),
            game(PlayedGame.Mode.TEAMS, 1, 2, 0, 5, 4, 2, 0),
            game(PlayedGame.Mode.TEAMS, 2, 0, 0, 0, 1, 0, 1),
            game(PlayedGame.Mode.CHAOS, 4, 0, 2, 0, 0, 0, 0));

    private static PlayerAccounts.Friends friends(int count) {
        List<PlayerAccounts.Friend> list = new ArrayList<>();
        PlayerAccounts.Presence[] where = {PlayerAccounts.Presence.GAME, PlayerAccounts.Presence.MENU,
                PlayerAccounts.Presence.ROOM, PlayerAccounts.Presence.OFFLINE};
        for (int i = 0; i < count; i++) {
            list.add(new PlayerAccounts.Friend("Friend" + i, 0x3D9BFF, where[Math.min(i, 3)],
                    i == 0 ? Game.Level.HARD : null));
        }
        return new PlayerAccounts.Friends(list, List.of("Noa", "Adam"),
                List.of(new PlayerAccounts.Invite("Friend1", 0x3D9BFF, "4821", Game.Level.MEDIUM, 2, 4)));
    }

    /**
     * The profile page shows the card, the classic games in the rings and facts, the other modes, the lifelines, the
     * achievements with the newest and the next, and the first friends; its keys are passed on.
     */
    @Test
    void profilePage() {
        PlayerProfilePanel panel = new PlayerProfilePanel();
        List<String> calls = new ArrayList<>();
        panel.setListener(AllScreensTest.recorder(PlayerProfilePanel.Listener.class, calls));
        panel.show(ISLAM, new PlayerReport(GAMES, null), List.of(Achievements.Achievement.FIRST_BLOOD,
                Achievements.Achievement.PROFESSOR), friends(5));
        String text = panel.shownText();
        for (String name : List.of("playerShop", "playerItems", "playerEdit", "playerLogOut", "profileSeeAll",
                "profileReport", "profileAllFriends", "profileInvite")) {
            ComponentFinder.named(panel, name).doClick();
        }
        ComponentFinder.button(panel, Assets.Texts.get("common.back")).doClick();
        assertAll(
                () -> assertTrue(text.contains("ISLAM"), text),
                () -> assertTrue(text.contains(Assets.Texts.get("player.card.level", 14).toUpperCase()), text),
                () -> assertTrue(text.contains(Assets.Texts.get("player.card.xp", 120, 500, 15)), text),
                () -> assertTrue(text.contains(Assets.Texts.get("player.card.coins", "1,240")), text),
                () -> assertTrue(text.contains("50% " + Assets.Texts.get("profile.wonOf", 1, 2)),
                        "the rings count the classic games only: " + text),
                () -> assertTrue(text.contains("50% " + Assets.Texts.get("profile.rightAnswers")), text),
                () -> assertTrue(text.contains(" | 3 6 3 | "), "chomps, panthers home and best streak: " + text),
                () -> assertTrue(text.contains("TEAMS " + Assets.Texts.get("profile.of", 1, 2).toUpperCase()), text),
                () -> assertTrue(text.contains("CHAOS " + Assets.Texts.get("profile.of", 0, 1).toUpperCase()), text),
                () -> assertTrue(text.contains("COMPUTER " + Assets.Texts.get("profile.of", 0, 0).toUpperCase()), text),
                () -> assertTrue(text.contains(Assets.Texts.get("profile.unlocked", 2, 6)), text),
                () -> assertTrue(text.contains(Assets.Texts.get("achievement.PROFESSOR") + " | "
                        + Assets.Texts.get("achievement.UNTOUCHABLE")), "the newest and the next: " + text),
                () -> assertTrue(text.contains(Assets.Texts.get("profile.online", 3, 5)), text),
                () -> assertTrue(text.contains(Assets.Texts.get("profile.requests", 2)), text),
                () -> assertTrue(text.contains("Friend2: " + Assets.Texts.get("friends.short.online")), text),
                () -> assertFalse(text.contains("Friend3"), "only the first three friends are shown"),
                () -> assertEquals(List.of("profileShopChosen", "profileItemsChosen", "profileEditChosen",
                        "profileLogOutChosen",
                        "profileAchievementsChosen", "profileReportChosen", "profileFriendsChosen",
                        "profileFriendsChosen", "profileClosed"), calls));
    }

    private static PlayerAccounts.Profile owner(List<String> owned, List<String> look) {
        return new PlayerAccounts.Profile("Islam", 6620, 1240, 34, 13, LocalDate.of(2026, 12, 1), List.of(),
                0x2EE66B, owned, look, PlayerAccounts.Picture.CROWNED);
    }

    /**
     * My items shows what the player owns in four cards, each with one thing large: a thing that can be put in use
     * has Use, the thing in use has its pill, and an emote is in the emote list. Use and the pill are passed on,
     * and Back closes the page. A player who bought nothing has four empty cards.
     */
    @Test
    void myItemsShowsTheThingsOfThePlayerInFourCards() {
        MyItemsPanel panel = new MyItemsPanel();
        List<String> calls = new ArrayList<>();
        panel.setListener(new MyItemsPanel.Listener() {
            @Override
            public void myItemsClosed() {
                calls.add("closed");
            }

            @Override
            public void myItemsLookChosen(model.Shop.Item item, boolean on) {
                calls.add((on ? "on " : "off ") + item.id());
            }
        });
        panel.show(owner(List.of("panther-golden", "emote-roar", "dice-gold", "board-space"), List.of("dice-gold")));
        boolean worldsWorn = model.Shop.find("board-space").orElseThrow().isWorn();
        List<String> shown = new ArrayList<>();
        List<String> states = new ArrayList<>();
        for (model.Shop.Category category : List.of(model.Shop.Category.PANTHERS, model.Shop.Category.DICE,
                model.Shop.Category.BOARDS, model.Shop.Category.EMOTES)) {
            shown.add(panel.shownIds(category) + " " + panel.largeId(category).orElse("nothing"));
            states.add(panel.stateText(category));
        }
        ComponentFinder.named(panel, "itemsUse PANTHERS").doClick();
        ComponentFinder.named(panel, "itemsOn DICE").doClick();
        ComponentFinder.button(panel, Assets.Texts.get("common.back")).doClick();
        panel.show(ISLAM);
        assertAll(
                () -> assertEquals(List.of("[panther-golden] panther-golden", "[dice-gold] dice-gold",
                        "[board-space] board-space", "[emote-roar] emote-roar"), shown),
                () -> assertEquals(List.of(Assets.Texts.get("myItems.use"), ShopPanel.words("shop.inUse"),
                        Assets.Texts.get(worldsWorn ? "myItems.use" : "myItems.inWorlds"),
                        Assets.Texts.get("myItems.inEmotes")), states),
                () -> assertEquals(List.of("on panther-golden", "off dice-gold", "closed"), calls),
                () -> assertEquals(Optional.empty(), panel.largeId(model.Shop.Category.PANTHERS),
                        "a player who bought nothing has empty cards"),
                () -> assertEquals(List.of(), panel.shownIds(model.Shop.Category.DICE)),
                () -> assertEquals(Assets.Texts.get("myItems.empty"), panel.stateText(model.Shop.Category.EMOTES)));
    }

    /**
     * A card shows four small things on a page. The card opens on the page of the thing in use and shows that
     * thing large; pressing a small one shows it large; the pager turns to the other things.
     */
    @Test
    void aCardOfMyItemsHasPagesOfFourSmallThings() {
        List<String> panthers = model.Shop.items().stream()
                .filter(item -> item.category() == model.Shop.Category.PANTHERS).map(model.Shop.Item::id).limit(6)
                .toList();
        assertEquals(6, panthers.size(), "the shop sells at least six panthers");
        MyItemsPanel panel = new MyItemsPanel();
        panel.show(owner(panthers, List.of()));
        List<String> firstPage = panel.shownIds(model.Shop.Category.PANTHERS);
        Optional<String> firstLarge = panel.largeId(model.Shop.Category.PANTHERS);
        ComponentFinder.named(panel, "itemsSmall " + panthers.get(2)).doClick();
        Optional<String> pressed = panel.largeId(model.Shop.Category.PANTHERS);
        panel.nextOf(model.Shop.Category.PANTHERS).doClick();
        List<String> secondPage = panel.shownIds(model.Shop.Category.PANTHERS);
        MyItemsPanel inUse = new MyItemsPanel();
        inUse.show(owner(panthers, List.of(panthers.get(5))));
        assertAll(
                () -> assertEquals(panthers.subList(0, 4), firstPage),
                () -> assertEquals(Optional.of(panthers.get(0)), firstLarge),
                () -> assertEquals(Optional.of(panthers.get(2)), pressed),
                () -> assertEquals(panthers.subList(4, 6), secondPage),
                () -> assertEquals(Optional.of(panthers.get(2)), panel.largeId(model.Shop.Category.PANTHERS),
                        "turning the page keeps the large thing"),
                () -> assertEquals(panthers.subList(4, 6), inUse.shownIds(model.Shop.Category.PANTHERS),
                        "the card opens on the page of the thing in use"),
                () -> assertEquals(Optional.of(panthers.get(5)), inUse.largeId(model.Shop.Category.PANTHERS)));
    }

    /**
     * The friends page shows every friend with where they are, four on a page; Invite only for friends who are
     * online and not in a game; the first request with Accept and No; and the invitations with Join and Later.
     */
    @Test
    void friendsPage() {
        FriendsPanel panel = new FriendsPanel();
        List<String> calls = new ArrayList<>();
        panel.setListener(new FriendsPanel.Listener() {
            @Override
            public void friendsClosed() {
                calls.add("closed");
            }

            @Override
            public void friendsShopChosen() {
                calls.add("shop");
            }

            @Override
            public void friendsEditChosen() {
                calls.add("edit");
            }

            @Override
            public void friendsLogOutChosen() {
                calls.add("logOut");
            }

            @Override
            public void friendAddRequested(String username) {
                calls.add("add " + username);
            }

            @Override
            public void friendRequestAnswered(String name, boolean accept) {
                calls.add((accept ? "accept " : "no ") + name);
            }

            @Override
            public void friendInviteRequested(String name) {
                calls.add("invite " + name);
            }

            @Override
            public void inviteJoinRequested(PlayerAccounts.Invite invite) {
                calls.add("join " + invite.code());
            }

            @Override
            public void inviteLaterChosen(PlayerAccounts.Invite invite) {
                calls.add("later " + invite.from());
            }
        });
        panel.show(ISLAM, friends(6));
        String first = panel.shownText();
        long inviteKeys = ComponentFinder.find(panel, AbstractButton.class).stream()
                .filter(b -> b.getName() != null && b.getName().startsWith("invite ")).count();
        ComponentFinder.named(panel, "invite Friend2").doClick();
        ComponentFinder.find(panel, JTextComponent.class).get(0).setText("  Omar ");
        ComponentFinder.named(panel, "friendAdd").doClick();
        ComponentFinder.named(panel, "friendAccept").doClick();
        ComponentFinder.named(panel, "friendNo").doClick();
        ComponentFinder.named(panel, "join Friend1").doClick();
        ComponentFinder.named(panel, "later Friend1").doClick();
        panel.nextPage().doClick();
        String second = panel.shownText();
        panel.showMessage(Assets.Texts.get("friends.sent", "Omar"), false);
        assertAll(
                () -> assertTrue(first.contains(Assets.Texts.get("friends.count", 6, 3)), first),
                () -> assertTrue(first.contains("Friend0: " + Assets.Texts.get("friends.status.game",
                        Assets.Texts.level(Game.Level.HARD))), first),
                () -> assertTrue(first.contains("Friend1: " + Assets.Texts.get("friends.status.menu")), first),
                () -> assertTrue(first.contains("Friend2: " + Assets.Texts.get("friends.status.room")), first),
                () -> assertTrue(first.contains("Friend3: " + Assets.Texts.get("friends.short.offline")), first),
                () -> assertFalse(first.contains("Friend4"), "four friends on a page"),
                () -> assertEquals(2, inviteKeys, "a friend in a game or offline has no Invite key"),
                () -> assertTrue(first.contains(Assets.Texts.get("friends.wants", "Noa")), first),
                () -> assertTrue(first.contains(Assets.Texts.get("friends.invite.room", "4821",
                        Assets.Texts.level(Game.Level.MEDIUM), 2, 4)), first),
                () -> assertTrue(second.contains("Friend4") && second.contains("Friend5"), second),
                () -> assertFalse(second.contains("Friend0:"), second),
                () -> assertEquals("", ComponentFinder.find(panel, JTextComponent.class).get(0).getText(),
                        "good news empties the field"),
                () -> assertEquals(List.of("invite Friend2", "add Omar", "accept Noa", "no Noa", "join 4821",
                        "later Friend1"), calls));
    }

    /**
     * A player without friends, requests and invitations sees that in words.
     */
    @Test
    void friendsPageWithNobody() {
        FriendsPanel panel = new FriendsPanel();
        panel.show(ISLAM, new PlayerAccounts.Friends(List.of(), List.of(), List.of()));
        String text = panel.shownText();
        assertAll(
                () -> assertTrue(text.contains(Assets.Texts.get("friends.none")), text),
                () -> assertTrue(text.contains(Assets.Texts.get("friends.noRequests")), text),
                () -> assertTrue(text.contains(Assets.Texts.get("friends.noInvites")), text));
    }

    /**
     * The Edit window hands a picked color, a picked panther picture and the two passwords on, clears the fields, and
     * says what happened; it has the twelve colors of the game, Choose color for any color, and the ten pictures a player can pick (the golden one is the admin's).
     */
    @Test
    void editWindow() {
        List<String> calls = new ArrayList<>();
        PlayerEditWindow.Listener listener = new PlayerEditWindow.Listener() {
            @Override
            public void colorChosen(PlayerEditWindow.Pane pane, int rgb) {
                calls.add("color " + Integer.toHexString(rgb));
                pane.showColor(rgb);
            }

            @Override
            public void pictureChosen(PlayerEditWindow.Pane pane, PlayerAccounts.Picture picture) {
                calls.add("picture " + picture);
                pane.showPicture(picture);
            }

            @Override
            public void passwordChangeRequested(PlayerEditWindow.Pane pane, char[] current, char[] next) {
                calls.add("password " + new String(current) + " -> " + new String(next));
                pane.showMessage(Assets.Texts.get("player.edit.saved"), false);
            }
        };
        PlayerEditWindow.withPane(ISLAM, listener, pane -> {
            ComponentFinder.named(pane, "color Blue").doClick();
            ComponentFinder.named(pane, "picture CROWNED").doClick();
            List<JTextComponent> fields = ComponentFinder.find(pane, JTextComponent.class);
            fields.get(0).setText("long enough");
            fields.get(1).setText("a new password");
            ComponentFinder.named(pane, "playerEditSave").doClick();
            assertAll(
                    () -> assertEquals(List.of("color 3d9bff", "picture CROWNED",
                            "password long enough -> a new password"), calls),
                    () -> assertEquals("3D9BFF CROWNED", pane.chosenLook()),
                    () -> assertTrue(ComponentFinder.named(pane, "playerEditAnyColor").isEnabled(),
                            "any color can be picked"),
                    () -> assertEquals(10, ComponentFinder.find(pane, AbstractButton.class).stream()
                            .filter(b -> b.getName() != null && b.getName().startsWith("picture ")).count()),
                    () -> assertEquals("", fields.get(0).getText()),
                    () -> assertEquals("", fields.get(1).getText()),
                    () -> assertEquals(Assets.Texts.get("player.edit.saved"), pane.message()),
                    () -> assertEquals(12, ComponentFinder.find(pane, AbstractButton.class).stream()
                            .filter(b -> b.getName() != null && b.getName().startsWith("color ")).count()));
        });
    }

    /**
     * My report: the four numbers on top, the report of one level, the two pages with the practice key on the first
     * one only, the rows that leave as a file, two pictures for the PDF file, and Practice my weak topics with the
     * topic that needs practice most.
     */
    @Test
    void myReport() {
        MyReportPanel panel = new MyReportPanel();
        List<Object> calls = new ArrayList<>();
        panel.setListener(new MyReportPanel.Listener() {
            @Override
            public void myReportClosed() {
                calls.add("closed");
            }

            @Override
            public void practiceWeakTopics(model.Question.Topic topic) {
                calls.add(topic);
            }
        });
        List<PlayedGame> games = List.of(
                new PlayedGame(LocalDate.of(2026, 12, 1), Game.Level.EASY, PlayedGame.Mode.CLASSIC, 1, 4,
                        List.of(3, 1), List.of(1, 3), 2, 1, 4, 3, 2, 0, 1000, false),
                new PlayedGame(LocalDate.of(2026, 12, 2), Game.Level.HARD, PlayedGame.Mode.TEAMS, 2, 4,
                        List.of(2, 0), List.of(0, 0), 1, 0, 1, 1, 2, 1, 1000, false));
        panel.show(ISLAM, games);
        List<String[]> all = panel.numbers();
        List<List<String>> rows = panel.rows();
        AbstractButton practice = ComponentFinder.named(panel, "myReportPractice");
        boolean practiceOnPageOne = practice.isVisible();
        practice.doClick();
        panel.pills().get(5).doClick();
        int second = panel.page();
        boolean practiceOnPageTwo = practice.isVisible();
        panel.pills().get(3).doClick();
        List<String[]> hard = panel.numbers();
        ComponentFinder.button(panel, Assets.Texts.get("common.back")).doClick();
        assertAll(
                () -> assertEquals(6, panel.pills().size(), "four levels and two pages"),
                () -> assertEquals("2", all.get(0)[0]),
                () -> assertEquals("50%", all.get(1)[0]),
                () -> assertEquals("10", all.get(2)[0]),
                () -> assertEquals("60%", all.get(3)[0]),
                () -> assertTrue(practiceOnPageOne),
                () -> assertEquals(2, second),
                () -> assertFalse(practiceOnPageTwo),
                () -> assertEquals("1", hard.get(0)[0], "only the Hard game"),
                () -> assertEquals("0%", hard.get(1)[0]),
                () -> assertEquals("100%", hard.get(3)[0]),
                () -> assertTrue(rows.stream().anyMatch(row -> row.equals(List.of(
                        Assets.Texts.topic(model.Question.Topic.AGILE), "6", "5", "83%"))), rows.toString()),
                () -> assertTrue(rows.stream().anyMatch(row -> row.equals(List.of(
                        Assets.Texts.get("profile.chomps"), "3"))), rows.toString()),
                () -> assertEquals(2, panel.pictures().size()),
                () -> assertEquals(List.of(model.Question.Topic.MVC, "closed"), calls));
    }

    /**
     * The Panther Shop: a guest sees the things and Log in instead of coins; a player sees the coins, Owned and In
     * use; tabs, search and filter choose the cards, eight on a page; Buy, Owned and In use are passed on.
     */
    @Test
    void pantherShop() {
        ShopPanel panel = new ShopPanel();
        List<String> calls = new ArrayList<>();
        panel.setListener(new ShopPanel.Listener() {
            @Override
            public void shopClosed() {
                calls.add("closed");
            }

            @Override
            public void shopBuyRequested(model.Shop.Item item) {
                calls.add("buy " + item.id());
            }

            @Override
            public void shopUseRequested(model.Shop.Item item, boolean on) {
                calls.add((on ? "use " : "rest ") + item.id());
            }
        });
        String guestCoins = panel.coinsText();
        List<String> featured = panel.shownIds();
        panel.show(new PlayerAccounts.Profile("Islam", 0, 1240, 0, 0, LocalDate.of(2026, 12, 1), List.of(), 0x4B5563,
                List.of("panther-galaxy", "dice-gold", "emote-roar"), List.of("panther-galaxy")));
        String golden = panel.stateOf(model.Shop.find("panther-golden").orElseThrow());
        String gold = panel.stateOf(model.Shop.find("dice-gold").orElseThrow());
        String shadow = panel.stateOf(model.Shop.find("panther-galaxy").orElseThrow());
        ComponentFinder.named(panel, "buy panther-golden").doClick();
        ComponentFinder.named(panel, "owned dice-gold").doClick();
        ComponentFinder.named(panel, "inUse panther-galaxy").doClick();
        boolean roarIsAKey = ComponentFinder.named(panel, "owned emote-roar").isEnabled();
        ComponentFinder.named(panel, "shopTab PANTHERS").doClick();
        List<String> panthers = panel.shownIds();
        panel.nextPage().doClick();
        List<String> morePanthers = panel.shownIds();
        ComponentFinder.named(panel, "shopTab BOARDS").doClick();
        String boards = panel.countText();
        ComponentFinder.find(panel, JTextComponent.class).get(0).setText("gold");
        List<String> search = panel.shownIds();
        ComponentFinder.find(panel, JTextComponent.class).get(0).setText("");
        ComponentFinder.named(panel, "shopTab DICE").doClick();
        panel.filter(model.Shop.Show.NOT_OWNED, model.Shop.Order.CHEAPEST);
        List<String> dice = panel.shownIds();
        ComponentFinder.button(panel, Assets.Texts.get("common.back")).doClick();
        assertAll(
                () -> assertEquals(Assets.Texts.get("shop.guestCoins"), guestCoins),
                () -> assertEquals(8, featured.size()),
                () -> assertEquals("panther-golden", featured.get(0)),
                () -> assertEquals("1,240", panel.coinsText()),
                () -> assertEquals(Assets.Texts.get("shop.buy"), golden),
                () -> assertEquals(Assets.Texts.get("shop.owned"), gold),
                () -> assertEquals(ShopPanel.words("shop.inUse"), shadow),
                () -> assertFalse(roarIsAKey, "an emote is simply owned"),
                () -> assertEquals(8, panthers.size(), "eight things on a page"),
                () -> assertEquals(8, morePanthers.size(), "eight more of the twenty panthers on page 2"),
                () -> assertEquals(Assets.Texts.get("shop.count", model.Shop.items().size()), boards,
                        "the Boards tab has the badges of the worlds"),
                () -> assertEquals(List.of("panther-golden", "dice-gold", "panther-rosegold"), search),
                () -> assertFalse(dice.contains("dice-gold")),
                () -> assertEquals("dice-ghost", dice.get(dice.size() - 1),
                        "the cheapest dice fill the first page, in the order of the shop"),
                () -> assertEquals(List.of("buy panther-golden", "use dice-gold", "rest panther-galaxy", "closed"),
                        calls));
    }
}
