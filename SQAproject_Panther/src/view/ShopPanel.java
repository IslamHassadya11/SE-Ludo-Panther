package view;

import model.PlayerAccounts;
import model.Shop;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Panther Shop. The purple bar on top holds Search the shop, the Filter key (its list opens under it) and the
 * coins of the player. Under it are five tabs (Featured, Panthers, Boards, Dice, Emotes) and the things as cards,
 * eight on a page, each with the panther coin at its price and Buy; a thing the player owns says Owned, and the one
 * that is the look of the profile says On profile. A panther is the panther of the board in its finish, dice are a
 * 3D die in its material, a board is the badge of a world, an emote is its word on its cloud. Long lists are turned
 * in pages. A guest can look at everything; buying needs a profile.
 */
public final class ShopPanel extends Widgets.Background {

    /**
     * Receives what the player does in the shop.
     */
    public interface Listener {

        /** Back was pressed. */
        void shopClosed();

        /**
         * Buy was pressed on a thing.
         *
         * @param item the thing
         */
        void shopBuyRequested(Shop.Item item);

        /**
         * Owned was pressed on a thing (put it in use) or In use was pressed (take it out of use).
         *
         * @param item the thing
         * @param on   {@code true} to put it in use
         */
        void shopUseRequested(Shop.Item item, boolean on);
    }

    /** How many things one page shows. */
    static final int ITEMS_A_PAGE = 8;

    private static final Color INK = PlayerParts.INK;

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Widgets.TextField search = new Widgets.TextField(26, Assets.Texts.get("shop.search"));
    /** The Filter key, the same key as on the page of the players: what to show (everything, what the player can
     *  afford, what is not owned yet) and the order (cheapest first, newest first). */
    private final FilterKey filter = new FilterKey(Assets.Texts.get("shop.filter"), "shopFilter", List.of(
            new FilterKey.Part(Assets.Texts.get("shop.filter.show"),
                    java.util.Arrays.stream(Shop.Show.values()).map(each -> "shopShow " + each.name()).toList(),
                    java.util.Arrays.stream(Shop.Show.values())
                            .map(each -> Assets.Texts.get("shop.filter." + each.name())).toList(),
                    () -> shown().ordinal(), place -> choose(Shop.Show.values()[place], sorted())),
            new FilterKey.Part(Assets.Texts.get("shop.filter.order"),
                    java.util.Arrays.stream(Shop.Order.values()).map(each -> "shopOrder " + each.name()).toList(),
                    java.util.Arrays.stream(Shop.Order.values())
                            .map(each -> Assets.Texts.get("shop.filter." + each.name())).toList(),
                    () -> sorted().ordinal(), place -> choose(shown(), Shop.Order.values()[place]))));
    private final JLabel coins = new JLabel("0");
    /** The tabs; the Featured tab has no kind. */
    private final Map<Shop.Category, Tab> tabs = new EnumMap<>(Shop.Category.class);
    private final Tab featuredTab = new Tab(Assets.Texts.get("shop.tab.featured"), null);
    private final JPanel grid = new JPanel(new GridLayout(2, 4, 10, 10));
    private final PlayerParts.Pager pager = new PlayerParts.Pager();
    private final JLabel count = PlayerParts.label(" ", 12f, true, Theme.textMuted());
    private final JLabel message = PlayerParts.label(" ", 12.5f, true, Theme.textMuted());
    private Shop.Category category;
    private Shop.Show show = Shop.Show.EVERYTHING;
    private Shop.Order order = Shop.Order.NEWEST;
    private PlayerAccounts.Profile profile;
    private List<Shop.Item> shown = List.of();
    private Listener listener;

    /**
     * Builds the shop for a guest; {@link #show} shows it for a player.
     */
    public ShopPanel() {
        super(new GridBagLayout());
        JPanel content = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                RoundRectangle2D box = new RoundRectangle2D.Double(1, 1, getWidth() - 6, getHeight() - 6, 14, 14);
                g2.setColor(Theme.alpha(Theme.Comic.inkColor(), 0.25));
                g2.fill(new RoundRectangle2D.Double(5, 5, getWidth() - 6, getHeight() - 6, 14, 14));
                g2.setColor(Theme.mode() == Theme.Mode.LIGHT ? new Color(0xFBFAFF) : Theme.surfaceHighlight());
                g2.fill(box);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(box);
                g2.dispose();
            }
        };
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(2, 2, 10, 7));
        content.add(bar(), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setOpaque(false);
        body.setBorder(BorderFactory.createEmptyBorder(8, 10, 0, 10));
        body.add(tabRow(), BorderLayout.NORTH);
        grid.setOpaque(false);
        body.add(grid, BorderLayout.CENTER);
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.CENTER, 14, 0));
        foot.setOpaque(false);
        foot.add(pager);
        foot.add(count);
        foot.add(message);
        body.add(foot, BorderLayout.SOUTH);
        content.add(body, BorderLayout.CENTER);
        PlayerParts.page(this, back, Assets.Texts.get("menu.shop"), content);

        back.addActionListener(e -> {
            if (listener != null) {
                listener.shopClosed();
            }
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });
        pager.setOnTurn(this::showPage);
        chooseTab(null);
        show(null);
    }

    private JComponent bar() {
        JPanel bar = new JPanel(new BorderLayout(10, 0)) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Shape clip = g2.getClip();
                g2.clip(new RoundRectangle2D.Double(0, 0, getWidth(), getHeight() + 14, 13, 13));
                g2.setPaint(new GradientPaint(0, 0, new Color(0xA78BFA), getWidth(), 0, new Color(0x7C3AED)));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.setClip(clip);
                g2.setColor(Theme.Comic.inkColor());
                g2.fillRect(0, getHeight() - 2, getWidth(), 2);
                g2.dispose();
            }
        };
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(8, 12, 10, 12));
        search.setName("shopSearch");
        bar.add(search, BorderLayout.CENTER);
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        end.setOpaque(false);
        end.add(filter);
        coins.setFont(Theme.Fonts.baseFont(14.5f, true));
        coins.setForeground(INK);
        coins.setIcon(Theme.iconOf("panther_coin", 20));
        coins.setIconTextGap(6);
        coins.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 12));
        end.add(new Pill(coins));
        bar.add(end, BorderLayout.LINE_END);
        return bar;
    }

    private JComponent tabRow() {
        JPanel row = new JPanel(new GridLayout(1, 5, 8, 0));
        row.setOpaque(false);
        featuredTab.setName("shopTab FEATURED");
        featuredTab.addActionListener(e -> chooseTab(null));
        row.add(featuredTab);
        for (Shop.Category each : Shop.Category.values()) {
            Tab tab = new Tab(Assets.Texts.get("shop.tab." + each.name()), each);
            tab.setName("shopTab " + each.name());
            tab.addActionListener(e -> chooseTab(each));
            tabs.put(each, tab);
            row.add(tab);
        }
        return row;
    }

    /**
     * Connects the shop to its controller.
     *
     * @param listener receives what the player does in the shop
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /**
     * Shows the shop for a player, or for a guest.
     *
     * @param profile the profile of the logged-in player, or {@code null} for a guest
     */
    public void show(PlayerAccounts.Profile profile) {
        this.profile = profile;
        coins.setText(profile == null ? Assets.Texts.get("shop.guestCoins")
                : String.format(Locale.ROOT, "%,d", profile.coins()));
        refresh();
    }

    /**
     * Says what happened to a purchase, or that a guest must log in to buy.
     *
     * @param text    what to tell the player
     * @param problem {@code true} for a problem, {@code false} for good news
     */
    public void showMessage(String text, boolean problem) {
        if (problem && text != null && !text.isBlank()) {
            // A problem is told in a card with the panther over the shop, where it cannot be missed.
            message.setText(" ");
            MessageCard.show(this, Assets.Texts.get("problem.title").toUpperCase(java.util.Locale.ROOT), text, null,
                    null);
            return;
        }
        message.setForeground(PlayerParts.GREEN);
        message.setText(text);
    }

    private void chooseTab(Shop.Category chosen) {
        category = chosen;
        featuredTab.setChosen(chosen == null);
        tabs.forEach((each, tab) -> tab.setChosen(each == chosen));
        refresh();
    }

    private void choose(Shop.Show wanted, Shop.Order sorted) {
        show = wanted;
        order = sorted;
        refresh();
    }

    /** @return what the filter shows now */
    private Shop.Show shown() {
        return show;
    }

    /** @return the order the filter sorts in now */
    private Shop.Order sorted() {
        return order;
    }

    /**
     * @param item a thing of the shop
     * @return its name as the player reads it
     */
    static String nameOf(Shop.Item item) {
        return words("shop.item." + item.id());
    }

    /**
     * The words of the shop. Where the things in use also show in a match ({@link Shop#IN_MATCH}), a line that has
     * other words there (In use, a world and not its badge) is read from the key with ".match" at its end.
     *
     * @param key    the key of the words
     * @param values values for {@code {0}}, {@code {1}}, ...
     * @return the words in the current language
     */
    public static String words(String key, Object... values) {
        if (Shop.IN_MATCH) {
            String there = Assets.Texts.get(key + ".match", values);
            if (!there.endsWith(key + ".match")) {
                return there;
            }
        }
        return Assets.Texts.get(key, values);
    }

    private Set<String> owned() {
        return profile == null ? Set.of() : new HashSet<>(profile.owned());
    }

    private void refresh() {
        shown = Shop.view(category, search.getText(), ShopPanel::nameOf, show, order,
                profile == null ? 0 : profile.coins(), owned());
        pager.setPages((shown.size() + ITEMS_A_PAGE - 1) / ITEMS_A_PAGE);
        count.setText(shown.isEmpty() ? Assets.Texts.get("shop.nothing")
                : Assets.Texts.get("shop.count", Shop.items().size()));
        showPage();
    }

    private void showPage() {
        grid.removeAll();
        int from = pager.page() * ITEMS_A_PAGE;
        for (int i = from; i < Math.min(shown.size(), from + ITEMS_A_PAGE); i++) {
            grid.add(new Card(shown.get(i)));
        }
        for (int i = grid.getComponentCount(); i < ITEMS_A_PAGE; i++) {
            grid.add(Box.createRigidArea(new Dimension(150, 132)));
        }
        grid.revalidate();
        grid.repaint();
    }

    /**
     * @return the short names of the things on the page, in their order
     */
    List<String> shownIds() {
        int from = pager.page() * ITEMS_A_PAGE;
        return shown.subList(from, Math.min(shown.size(), from + ITEMS_A_PAGE)).stream().map(Shop.Item::id).toList();
    }

    /**
     * @return the words under the cards: how many things the shop has, or why the tab is empty
     */
    String countText() {
        return count.getText();
    }

    /**
     * @return the coins on the bar, as they are shown
     */
    String coinsText() {
        return coins.getText();
    }

    /**
     * Picks a choice of the filter, as its list does.
     *
     * @param wanted what to show
     * @param sorted in which order
     */
    void filter(Shop.Show wanted, Shop.Order sorted) {
        choose(wanted, sorted);
    }

    /**
     * @return the key that turns the cards to the next page
     */
    AbstractButton nextPage() {
        return pager.next();
    }

    /**
     * @param item a thing
     * @return what its key says: Buy, Owned or In use
     */
    String stateOf(Shop.Item item) {
        if (profile != null && profile.using().contains(item.id())) {
            return words("shop.inUse");
        }
        return owned().contains(item.id()) ? Assets.Texts.get("shop.owned") : Assets.Texts.get("shop.buy");
    }

    // ------------------------------------------------------------------ the parts

    /**
     * A white pill with an ink frame around a part of the bar.
     */
    private static final class Pill extends JPanel {

        Pill(JComponent part) {
            super(new BorderLayout());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            add(part, BorderLayout.CENTER);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double h = getHeight() - 3;
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, h, h);
            g2.setColor(Color.WHITE);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * One tab: a white key with an ink frame and a small picture of its kind; the chosen one is purple.
     */
    private static final class Tab extends JButton {

        private final Shop.Category kind;
        private boolean chosen;

        Tab(String text, Shop.Category kind) {
            super(text.toUpperCase(Locale.ROOT));
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.comicFont(16f, getText()));
            setBorder(BorderFactory.createEmptyBorder(7, 30, 9, 8));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            setForeground(chosen ? Color.WHITE : INK);
            repaint();
        }

        boolean isChosen() {
            return chosen;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double h = getHeight() - 6;
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, h, h);
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1.5, 4.5, getWidth() - 3, h, h, h));
            if (chosen) {
                g2.setPaint(new GradientPaint(0, 0, new Color(0xA78BFA), 0, (float) h, new Color(0x7C3AED)));
            } else {
                g2.setColor(Color.WHITE);
            }
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            // The small picture before the words.
            FontMetrics fm = g2.getFontMetrics(getFont());
            double textW = fm.stringWidth(getText());
            boolean ltr = getComponentOrientation().isLeftToRight();
            double middle = (getWidth() + 22) / 2.0;
            double ix = ltr ? middle - textW / 2 - 24 : middle + textW / 2 + 6;
            double iy = 1.5 + h / 2;
            if (kind == null) {
                Path2D star = new Path2D.Double();
                for (int i = 0; i < 10; i++) {
                    double r = i % 2 == 0 ? 8 : 3.6;
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    double x = ix + 9 + Math.cos(a) * r;
                    double y = iy + Math.sin(a) * r;
                    if (i == 0) {
                        star.moveTo(x, y);
                    } else {
                        star.lineTo(x, y);
                    }
                }
                star.closePath();
                g2.setColor(new Color(0xFACC15));
                g2.fill(star);
            } else if (kind == Shop.Category.PANTHERS) {
                Theme.Panther.paintAvatar(g2, ix + 9, iy, 18, PlayerParts.GREEN, 0);
            } else if (kind == Shop.Category.DICE) {
                paintDie(g2, ix + 9, iy, 15, new Color(0xBBF7D0));
            } else if (kind == Shop.Category.EMOTES) {
                g2.setColor(new Color(0xFACC15));
                g2.fill(new Ellipse2D.Double(ix, iy - 9, 18, 18));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new Ellipse2D.Double(ix, iy - 9, 18, 18));
                g2.fill(new Ellipse2D.Double(ix + 5, iy - 4, 2.4, 2.4));
                g2.fill(new Ellipse2D.Double(ix + 10.6, iy - 4, 2.4, 2.4));
                g2.draw(new java.awt.geom.Arc2D.Double(ix + 4.5, iy - 4, 9, 9, 200, 140, java.awt.geom.Arc2D.OPEN));
            } else {
                // A small board: four colored corners.
                Color[] corners = {new Color(0x86EFAC), new Color(0x93C5FD), new Color(0xFDE68A), new Color(0xFCA5A5)};
                for (int i = 0; i < 4; i++) {
                    g2.setColor(corners[i]);
                    g2.fill(new java.awt.geom.Rectangle2D.Double(ix + (i % 2) * 9, iy - 9 + (i / 2) * 9, 9, 9));
                }
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new RoundRectangle2D.Double(ix, iy - 9, 18, 18, 4, 4));
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * Draws a die seen from above its corner: the top and two sides in a color, with pips on each.
     */
    static void paintDie(Graphics2D g2, double cx, double cy, double size, Color body) {
        double half = size / 2;
        double rise = size * 0.28;
        Path2D top = new Path2D.Double();
        top.moveTo(cx - half, cy - half + rise);
        top.lineTo(cx, cy - half - rise * 0.2);
        top.lineTo(cx + half, cy - half + rise);
        top.lineTo(cx, cy - half + 2 * rise + rise * 0.2);
        top.closePath();
        Path2D left = new Path2D.Double();
        left.moveTo(cx - half, cy - half + rise);
        left.lineTo(cx, cy - half + 2.2 * rise);
        left.lineTo(cx, cy + half + rise * 0.6);
        left.lineTo(cx - half, cy + half - rise * 0.6);
        left.closePath();
        Path2D right = new Path2D.Double();
        right.moveTo(cx + half, cy - half + rise);
        right.lineTo(cx, cy - half + 2.2 * rise);
        right.lineTo(cx, cy + half + rise * 0.6);
        right.lineTo(cx + half, cy + half - rise * 0.6);
        right.closePath();
        g2.setColor(Theme.mix(body, Color.WHITE, 0.75));
        g2.fill(top);
        g2.setColor(body);
        g2.fill(left);
        g2.setColor(Theme.mix(body, Color.BLACK, 0.85));
        g2.fill(right);
        g2.setColor(INK);
        g2.setStroke(new BasicStroke((float) Math.max(1.2, size * 0.035), BasicStroke.CAP_ROUND,
                BasicStroke.JOIN_ROUND));
        g2.draw(top);
        g2.draw(left);
        g2.draw(right);
        if (size >= 30) {
            double pip = size * 0.085;
            Color dots = Theme.mix(body, Color.BLACK, 0.45);
            g2.setColor(dots);
            g2.fill(new Ellipse2D.Double(cx - pip, cy - half + rise - pip * 0.6, pip * 2, pip * 1.3));
            for (double[] spot : new double[][]{{-0.32, 0.12}, {-0.18, 0.5}, {0.2, 0.1}, {0.32, 0.32}, {0.25, 0.55}}) {
                g2.fill(new Ellipse2D.Double(cx + spot[0] * size - pip * 0.7, cy + spot[1] * size - pip, pip * 1.4,
                        pip * 2));
            }
        }
    }

    /**
     * One thing as a card: its name on a band in its color, its picture, the panther coin with the price, and its
     * key: Buy, Owned or In use.
     */
    private final class Card extends JPanel {

        private final Shop.Item item;
        private final Color color;

        Card(Shop.Item item) {
            super(new BorderLayout());
            this.item = item;
            this.color = new Color(item.rgb());
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(96, 8, 9, 8));
            JLabel price = PlayerParts.label(String.format(Locale.ROOT, "%,d", item.price()), 14f, true, INK);
            price.setIcon(Theme.iconOf("panther_coin", 20));
            price.setIconTextGap(5);
            add(price, BorderLayout.LINE_START);
            add(key(), BorderLayout.LINE_END);
            setPreferredSize(new Dimension(170, 136));
            getAccessibleContext().setAccessibleName(nameOf(item) + ", " + item.price() + ", " + stateOf(item));
        }

        private JComponent key() {
            boolean mine = owned().contains(item.id());
            boolean inUse = profile != null && profile.using().contains(item.id());
            if (!mine) {
                Widgets.Button buy = PlayerParts.key(Assets.Texts.get("shop.buy"), new Color(0x2563EB),
                        new Color(0x38BDF8), 13f);
                buy.setBorder(BorderFactory.createEmptyBorder(5, 16, 6, 16));
                buy.setName("buy " + item.id());
                buy.addActionListener(e -> {
                    if (listener != null) {
                        listener.shopBuyRequested(item);
                    }
                });
                return buy;
            }
            StatePill pill = new StatePill(words(inUse ? "shop.inUse" : "shop.owned"),
                    inUse ? new Color(0xDDD6FE) : new Color(0xDCFCE7), inUse ? new Color(0x4C1D95)
                    : new Color(0x166534));
            pill.setName((inUse ? "inUse " : "owned ") + item.id());
            if (item.isWorn()) {
                pill.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                pill.setToolTipText(words(inUse ? "shop.inUseTip" : "shop.ownedTip"));
                pill.addActionListener(e -> {
                    if (listener != null) {
                        listener.shopUseRequested(item, !inUse);
                    }
                });
            } else {
                pill.setEnabled(false);
            }
            return pill;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            Color band = Theme.mix(color, Color.BLACK, 0.8);
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 7, 12, 12);
            g2.setColor(band);
            g2.fill(new RoundRectangle2D.Double(1.5, 5.5, w - 3, h - 7, 12, 12));
            g2.setColor(Color.WHITE);
            g2.fill(face);
            Shape clip = g2.getClip();
            g2.clip(face);
            // The band with the name, and the picture on a soft light of the thing's color.
            g2.setColor(band);
            g2.fillRect(0, 0, w, 26);
            g2.setPaint(new GradientPaint(0, 26, Theme.mix(color, Color.WHITE, 0.22), w / 2f, 26, Color.WHITE, true));
            g2.fillRect(0, 26, w, 64);
            g2.setColor(INK);
            g2.fillRect(0, 25, w, 2);
            g2.setClip(clip);
            String name = nameOf(item).toUpperCase(Locale.ROOT);
            Font font = Theme.Fonts.comicFont(15f, name);
            FontMetrics fm = g2.getFontMetrics(font);
            if (fm.stringWidth(name) > w - 14) {
                font = font.deriveFont((float) (font.getSize2D() * (w - 14) / fm.stringWidth(name)));
                fm = g2.getFontMetrics(font);
            }
            Theme.Comic.outlinedText(g2, name, font, w / 2.0, 1.5 + (25 + fm.getAscent() - fm.getDescent()) / 2.0,
                    Color.WHITE, 2.4f);
            ShopArt.paint(g2, item, w / 2.0, 58, 60);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * Owned or In use on a card: a light pill with an ink frame.
     */
    private static final class StatePill extends JButton {

        private final Color fill;

        StatePill(String text, Color fill, Color letters) {
            super(text.toUpperCase(Locale.ROOT));
            this.fill = fill;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(Theme.Fonts.baseFont(11f, true));
            setForeground(letters);
            setBorder(BorderFactory.createEmptyBorder(5, 11, 5, 11));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double h = getHeight() - 3;
            RoundRectangle2D face = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, h, h, h);
            g2.setColor(fill);
            g2.fill(face);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(face);
            g2.setFont(getFont());
            g2.setColor(getForeground());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(getText(), (float) ((getWidth() - fm.stringWidth(getText())) / 2.0),
                    (float) (1.5 + (h + fm.getAscent() - fm.getDescent()) / 2.0));
            g2.dispose();
        }
    }
}
