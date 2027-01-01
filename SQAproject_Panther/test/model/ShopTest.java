package model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests of the Panther Shop: the catalog, what a tab, the search and the filter show, and buying and using things on
 * the server with the coins of a player.
 */
class ShopTest {

    @TempDir
    Path folder;

    private static List<String> ids(List<Shop.Item> items) {
        return items.stream().map(Shop.Item::id).toList();
    }

    /**
     * Every thing has its own short name and a price; the shop has twenty panthers, fifteen dice, fifteen emotes and
     * nine boards; the Featured tab shows the featured things, a tab its kind, the search every tab; the filter
     * leaves out what is owned or too expensive, and the order is by price or newest first.
     */
    @Test
    void catalogTabsSearchAndFilter() {
        List<Shop.Item> all = Shop.items();
        Set<String> names = new HashSet<>(ids(all));
        List<Shop.Item> featured = Shop.view(null, "", Shop.Item::id, Shop.Show.EVERYTHING, Shop.Order.NEWEST, 0,
                Set.of());
        List<Shop.Item> dice = Shop.view(Shop.Category.DICE, " ", Shop.Item::id, Shop.Show.EVERYTHING,
                Shop.Order.CHEAPEST, 0, Set.of());
        List<Shop.Item> search = Shop.view(Shop.Category.DICE, "GOLD", Shop.Item::id, Shop.Show.EVERYTHING,
                Shop.Order.CHEAPEST, 0, Set.of());
        List<Shop.Item> affordable = Shop.view(Shop.Category.PANTHERS, "", Shop.Item::id, Shop.Show.AFFORDABLE,
                Shop.Order.CHEAPEST, 450, Set.of("panther-sunset"));
        List<Shop.Item> notOwned = Shop.view(Shop.Category.DICE, "", Shop.Item::id, Shop.Show.NOT_OWNED,
                Shop.Order.NEWEST, 0, Set.of("dice-gold"));
        java.util.Map<Shop.Category, Long> perKind = all.stream().collect(java.util.stream.Collectors
                .groupingBy(Shop.Item::category, java.util.stream.Collectors.counting()));
        assertAll(
                () -> assertEquals(all.size(), names.size(), "every thing has its own short name"),
                () -> assertTrue(all.stream().allMatch(item -> item.price() > 0)),
                () -> assertEquals(java.util.Map.of(Shop.Category.PANTHERS, 20L, Shop.Category.DICE, 15L,
                        Shop.Category.EMOTES, 15L, Shop.Category.BOARDS, 9L), perKind),
                () -> assertEquals(8, featured.size(), "the featured things fill one page"),
                () -> assertTrue(featured.stream().allMatch(Shop.Item::featured)),
                () -> assertEquals("panther-golden", featured.get(0).id(), "the newest first"),
                () -> assertTrue(dice.stream().allMatch(item -> item.category() == Shop.Category.DICE)),
                () -> assertEquals("dice-galaxy", dice.get(dice.size() - 1).id(), "the dearest dice last"),
                () -> assertEquals(List.of("dice-gold", "panther-rosegold", "panther-golden"), ids(search),
                        "the search looks in every tab"),
                () -> assertEquals(List.of("panther-ocean", "panther-toxic", "panther-snow", "panther-ember"),
                        ids(affordable), "400 coins or less, without the one that is owned"),
                () -> assertFalse(ids(notOwned).contains("dice-gold")),
                () -> assertEquals(Optional.empty(), Shop.find("no-such-thing")),
                () -> assertTrue(Shop.find("panther-golden").orElseThrow().isWorn()),
                () -> assertEquals(!Shop.IN_MATCH, Shop.find("board-jungle").orElseThrow().isWorn(),
                        "the badge of a world can be the look of the profile; where the worlds are sold a world "
                                + "is simply open once it is owned"),
                () -> assertFalse(Shop.find("emote-roar").orElseThrow().isWorn()),
                () -> assertEquals("board-jungle", Shop.boardOf("JUNGLE")));
    }

    /**
     * The server sells a thing for its own price when the player has the coins, once; one thing the player owns is
     * the look of the profile, and making another one the look takes the first off; an emote is never a look; the
     * color and the panther picture of the profile are the player's own and stay as they are; all of it survives a
     * new start of the server.
     */
    @Test
    void buyingAndUsingOnTheServer() {
        PlayerAccounts server = new PlayerAccounts(folder, 1000, new SecureRandom(), Clock.systemUTC());
        String dana = server.register("Dana", "long enough for all".toCharArray()).token();
        int colorAtFirst = server.profile(dana).orElseThrow().color();
        PlayerAccounts.Refusal poor = server.buy(dana, "panther-sunset");
        server.prize("Dana", 1000, null);
        int rich = server.profile(dana).orElseThrow().coins();
        PlayerAccounts.Refusal bought = server.buy(dana, "panther-sunset");
        PlayerAccounts.Refusal again = server.buy(dana, "panther-sunset");
        PlayerAccounts.Refusal unknown = server.buy(dana, "panther-unicorn");
        PlayerAccounts.Refusal notMine = server.use(dana, "panther-golden", true);
        PlayerAccounts.Refusal emote = server.use(dana, "emote-roar", true);
        PlayerAccounts.Refusal used = server.use(dana, "panther-sunset", true);
        PlayerAccounts.Profile wearing = server.profile(dana).orElseThrow();
        server.buy(dana, "dice-gold");
        server.use(dana, "dice-gold", true);
        server.recolor(dana, 0x2EE66B);
        server.repicture(dana, PlayerAccounts.Picture.CROWNED);
        PlayerAccounts restarted = new PlayerAccounts(folder, 1000, new SecureRandom(), Clock.systemUTC());
        PlayerAccounts.Profile later = restarted.profile(restarted.login("Dana", "long enough for all".toCharArray()).token())
                .orElseThrow();
        assertAll(
                () -> assertEquals(PlayerAccounts.Refusal.NOT_ENOUGH_COINS, poor),
                () -> assertEquals(1000, rich),
                () -> assertNull(bought),
                () -> assertEquals(PlayerAccounts.Refusal.ALREADY_OWNED, again),
                () -> assertEquals(PlayerAccounts.Refusal.UNKNOWN_ITEM, unknown),
                () -> assertEquals(PlayerAccounts.Refusal.NOT_OWNED, notMine),
                () -> assertEquals(PlayerAccounts.Refusal.UNKNOWN_ITEM, emote, "an emote is not a look"),
                () -> assertNull(used),
                () -> assertEquals(rich - 400, wearing.coins()),
                () -> assertEquals(colorAtFirst, wearing.color(), "a bought panther does not change the color"),
                () -> assertEquals(PlayerAccounts.Picture.PANTHER, wearing.picture()),
                () -> assertEquals(List.of("panther-sunset"), wearing.using()),
                () -> assertEquals(Optional.of(Shop.find("panther-sunset").orElseThrow()), wearing.look()),
                () -> assertEquals(List.of("panther-sunset", "dice-gold"), later.owned()),
                () -> assertEquals(Shop.IN_MATCH ? List.of("panther-sunset", "dice-gold") : List.of("dice-gold"),
                        later.using(), "one thing is the look of the profile; where the things in use show in a "
                                + "match, one thing of each kind is in use"),
                () -> assertEquals(0x2EE66B, later.color()),
                () -> assertEquals(PlayerAccounts.Picture.CROWNED, later.picture()),
                () -> assertEquals(rich - 400 - 400, later.coins()),
                () -> assertEquals(PlayerAccounts.Refusal.NOT_LOGGED_IN, server.buy("no such key", "dice-gold")));
    }
}
