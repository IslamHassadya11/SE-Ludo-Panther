package model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The Panther Shop: the things a logged-in player can buy with panther coins. The Panther server sells from this
 * catalog and takes the price from it, so the game cannot name its own price. A panther is the panther of the board
 * in a special finish; a set of dice is a pair of dice in a material; a board is the badge of a world; an emote is
 * one more word for the emote clouds of online games. What a player buys is a badge on the shelf of the profile, and
 * one badge can be the look of the profile; an emote can be sent in online games.
 */
public final class Shop {

    /** The kinds of things in the shop, in the order of the tabs. */
    public enum Category {
        /** Panthers: the panther of the board in a special finish. */
        PANTHERS,
        /** Boards: the badge of a world. */
        BOARDS,
        /** Dice: a pair of dice in a material. */
        DICE,
        /** Emotes: words for the emote clouds of online games. */
        EMOTES
    }

    /** What the Show part of the filter lets through. */
    public enum Show {
        /** Every thing. */
        EVERYTHING,
        /** The things the player has coins for and does not own yet. */
        AFFORDABLE,
        /** The things the player does not own yet. */
        NOT_OWNED
    }

    /** The order of the things. */
    public enum Order {
        /** The cheapest thing first. */
        CHEAPEST,
        /** The newest thing first. */
        NEWEST
    }

    /**
     * One thing in the shop.
     *
     * @param id       its short name, as the server keeps it
     * @param category what kind of thing it is
     * @param price    its price in panther coins
     * @param rgb      its color: of the band of its card, and of the cloud of an emote
     * @param featured {@code true} if the Featured tab shows it
     */
    public record Item(String id, Category category, int price, int rgb, boolean featured) {

        /**
         * @return {@code true} if a player can put this thing in use; an emote is simply there once it is owned,
         *         and where the worlds are sold ({@link #IN_MATCH}) a world is simply open once it is owned
         */
        public boolean isWorn() {
            return category != Category.EMOTES && !(IN_MATCH && category == Category.BOARDS);
        }
    }

    /**
     * {@code false}: what a player buys is a badge of the profile and nothing bought shows in a match; every world
     * is free in Settings.
     * {@code true}: the panther and the dice a player has in use also show in the player's matches, and a world
     * other than Classic can be chosen in Settings once the player bought it.
     */
    public static final boolean IN_MATCH = false;

    /**
     * @param world the name of a world of the game, as in Settings (e.g. JUNGLE)
     * @return the short name of the thing of the shop that opens that world
     */
    public static String boardOf(String world) {
        return "board-" + world.toLowerCase(java.util.Locale.ROOT);
    }

    /** The catalog, the newest thing first: twenty panthers, fifteen dice, fifteen emotes and nine boards. */
    private static final List<Item> ITEMS = List.of(
            new Item("panther-golden", Category.PANTHERS, 800, 0xB8860B, true),
            new Item("panther-galaxy", Category.PANTHERS, 800, 0x6D28D9, true),
            new Item("panther-chrome", Category.PANTHERS, 800, 0x64748B, true),
            new Item("panther-ghost", Category.PANTHERS, 800, 0x38BDF8, true),
            new Item("dice-gold", Category.DICE, 400, 0xE3A91E, true),
            new Item("dice-royal", Category.DICE, 400, 0x8B4DE0, true),
            new Item("emote-roar", Category.EMOTES, 150, 0xF97316, true),
            new Item("emote-ggwp", Category.EMOTES, 150, 0x6366F1, true),
            new Item("panther-ice", Category.PANTHERS, 600, 0x0EA5E9, false),
            new Item("panther-lava", Category.PANTHERS, 600, 0xEA580C, false),
            new Item("panther-emerald", Category.PANTHERS, 600, 0x059669, false),
            new Item("panther-ruby", Category.PANTHERS, 600, 0xBE123C, false),
            new Item("panther-rosegold", Category.PANTHERS, 600, 0xDB7093, false),
            new Item("panther-obsidian", Category.PANTHERS, 600, 0x312E81, false),
            new Item("panther-rainbow", Category.PANTHERS, 500, 0xDB2777, false),
            new Item("panther-sunset", Category.PANTHERS, 400, 0xF97316, false),
            new Item("panther-ocean", Category.PANTHERS, 400, 0x0891B2, false),
            new Item("panther-toxic", Category.PANTHERS, 400, 0x65A30D, false),
            new Item("panther-snow", Category.PANTHERS, 400, 0x94A3B8, false),
            new Item("panther-ember", Category.PANTHERS, 400, 0xC2410C, false),
            new Item("panther-amethyst", Category.PANTHERS, 500, 0x7C3AED, false),
            new Item("panther-copper", Category.PANTHERS, 500, 0xB45309, false),
            new Item("panther-candy", Category.PANTHERS, 500, 0xEC4899, false),
            new Item("panther-midnight", Category.PANTHERS, 500, 0x1E3A8A, false),
            new Item("dice-ruby", Category.DICE, 400, 0xD9243F, false),
            new Item("dice-emerald", Category.DICE, 400, 0x1FA868, false),
            new Item("dice-sapphire", Category.DICE, 400, 0x3B7BE8, false),
            new Item("dice-candy", Category.DICE, 300, 0xF070A8, false),
            new Item("dice-midnight", Category.DICE, 300, 0x1B1740, false),
            new Item("dice-ice", Category.DICE, 300, 0x9CCDE6, false),
            new Item("dice-lava", Category.DICE, 300, 0x2F2323, false),
            new Item("dice-chrome", Category.DICE, 300, 0x8E9AAC, false),
            new Item("dice-neon", Category.DICE, 300, 0x1A0A36, false),
            new Item("dice-jungle", Category.DICE, 300, 0x8FB548, false),
            new Item("dice-galaxy", Category.DICE, 400, 0x2B1B6B, false),
            new Item("dice-ghost", Category.DICE, 300, 0x9DB7D6, false),
            new Item("dice-copper", Category.DICE, 300, 0xC8703C, false),
            new Item("emote-lucky", Category.EMOTES, 150, 0x22C55E, false),
            new Item("emote-thanks", Category.EMOTES, 150, 0x3B82F6, false),
            new Item("emote-hurry", Category.EMOTES, 150, 0xEF4444, false),
            new Item("emote-meow", Category.EMOTES, 150, 0xEC4899, false),
            new Item("emote-brb", Category.EMOTES, 150, 0x8B5CF6, false),
            new Item("emote-ez", Category.EMOTES, 150, 0x14B8A6, false),
            new Item("emote-glhf", Category.EMOTES, 150, 0xEAB308, false),
            new Item("emote-whoops", Category.EMOTES, 150, 0xF43F5E, false),
            new Item("emote-noway", Category.EMOTES, 150, 0x0EA5E9, false),
            new Item("emote-soclose", Category.EMOTES, 150, 0xD946EF, false),
            new Item("emote-rematch", Category.EMOTES, 150, 0x84CC16, false),
            new Item("emote-wellplayed", Category.EMOTES, 150, 0x0D9488, false),
            new Item("emote-myturn", Category.EMOTES, 150, 0xB45309, false),
            new Item("board-jungle", Category.BOARDS, 500, 0x15803D, false),
            new Item("board-space", Category.BOARDS, 500, 0x4338CA, false),
            new Item("board-haifa", Category.BOARDS, 500, 0x1D4ED8, false),
            new Item("board-night", Category.BOARDS, 500, 0x7E22CE, false),
            new Item("board-comic", Category.BOARDS, 500, 0xDC2626, false),
            new Item("board-code", Category.BOARDS, 500, 0x16A34A, false),
            new Item("board-reef", Category.BOARDS, 500, 0x0891B2, false),
            new Item("board-lava", Category.BOARDS, 500, 0xEA580C, false),
            new Item("board-frozen", Category.BOARDS, 500, 0x38BDF8, false));

    private Shop() {
    }

    /**
     * @return every thing in the shop, the newest first
     */
    public static List<Item> items() {
        return ITEMS;
    }

    /**
     * @param id the short name of a thing
     * @return the thing, or empty if the shop has none with that name
     */
    public static Optional<Item> find(String id) {
        return ITEMS.stream().filter(item -> item.id().equals(id)).findFirst();
    }

    /**
     * The things one view of the shop shows.
     *
     * @param category the tab, or {@code null} for the Featured tab
     * @param search   what was typed into Search the shop; while it is not blank, every tab is searched
     * @param name     gives the name of a thing as the player reads it
     * @param show     the Show part of the filter
     * @param order    the Order part of the filter
     * @param coins    the coins of the player
     * @param owned    the short names of the things the player owns
     * @return the things, in the wanted order
     */
    public static List<Item> view(Category category, String search, Function<Item, String> name, Show show,
                                  Order order, int coins, Set<String> owned) {
        String wanted = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        List<Item> shown = new ArrayList<>();
        for (Item item : ITEMS) {
            boolean inTab = wanted.isEmpty() ? (category == null ? item.featured() : item.category() == category)
                    : name.apply(item).toLowerCase(Locale.ROOT).contains(wanted);
            boolean passes = switch (show) {
                case EVERYTHING -> true;
                case AFFORDABLE -> !owned.contains(item.id()) && item.price() <= coins;
                case NOT_OWNED -> !owned.contains(item.id());
            };
            if (inTab && passes) {
                shown.add(item);
            }
        }
        if (order == Order.CHEAPEST) {
            shown.sort(Comparator.comparingInt(Item::price));
        }
        return shown;
    }
}
