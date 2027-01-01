package view;

import model.PlayerAccounts;
import model.Shop;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * My items of a logged-in player, opened with the My items key of the profile page: everything the player owns
 * from the Panther Shop, in four cards side by side (panthers, dice, worlds, emotes). A card shows one of its
 * things large, with its name, and the things of the card small under it, four on a page; pressing a small one
 * shows it large. A thing that can be put in use has a Use key, and the thing in use has a pill that takes it off
 * again; an emote is simply in the emote list. A card with nothing in it says where things come from.
 */
public final class MyItemsPanel extends Widgets.Background {

    /**
     * Receives what the player does on My items.
     */
    public interface Listener {

        /** Back was pressed. */
        void myItemsClosed();

        /**
         * Use was pressed, or the pill of the thing in use.
         *
         * @param item the thing
         * @param on   {@code true} to put it in use, {@code false} to take it off
         */
        void myItemsLookChosen(Shop.Item item, boolean on);
    }

    /** How many small things one page of a card shows. */
    static final int SMALL_A_PAGE = 4;

    /** The cards, in the order they stand. */
    private static final Shop.Category[] ORDER = {Shop.Category.PANTHERS, Shop.Category.DICE, Shop.Category.BOARDS,
            Shop.Category.EMOTES};

    private static final Color PINK = new Color(0xEC4899);

    private final Widgets.Button back = Widgets.PageLayout.backButton();
    private final Map<Shop.Category, Card> cards = new EnumMap<>(Shop.Category.class);
    private Optional<Shop.Item> look = Optional.empty();
    private Listener listener;

    /**
     * Builds the page; its cards are empty until a player is shown.
     */
    public MyItemsPanel() {
        super(new GridBagLayout());
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setOpaque(false);
        JLabel line = PlayerParts.label(Assets.Texts.get("myItems.line"), 14f, true, Theme.text());
        line.setHorizontalAlignment(SwingConstants.CENTER);
        content.add(line, BorderLayout.NORTH);
        JPanel grid = new JPanel(new GridLayout(1, ORDER.length, 10, 0));
        grid.setOpaque(false);
        Color[][] colors = {{new Color(0xA78BFA), new Color(0x7C3AED)}, {new Color(0x67E8F9), new Color(0x0891B2)},
                {new Color(0x86EFAC), new Color(0x16A34A)}, {new Color(0xF9A8D4), PINK}};
        for (int i = 0; i < ORDER.length; i++) {
            Card card = new Card(ORDER[i], colors[i][0], colors[i][1]);
            cards.put(ORDER[i], card);
            grid.add(card);
        }
        content.add(grid, BorderLayout.CENTER);
        PlayerParts.page(this, back, Assets.Texts.get("myItems.title"), content);
        back.addActionListener(e -> tell(Listener::myItemsClosed));
    }

    /**
     * @param listener receives what the player does
     */
    public void setListener(Listener listener) {
        this.listener = listener;
    }

    private void tell(Consumer<Listener> what) {
        if (listener != null) {
            what.accept(listener);
        }
    }

    /**
     * Shows the things of a player. The thing each card showed large stays large if the player still owns it;
     * otherwise the thing in use is shown large, or the first one.
     *
     * @param profile the profile of the player
     */
    public void show(PlayerAccounts.Profile profile) {
        look = profile.look();
        Map<Shop.Category, List<Shop.Item>> owned = new EnumMap<>(Shop.Category.class);
        for (Shop.Category category : ORDER) {
            owned.put(category, new ArrayList<>());
        }
        for (String id : profile.owned()) {
            Shop.find(id).ifPresent(item -> owned.get(item.category()).add(item));
        }
        for (Shop.Category category : ORDER) {
            cards.get(category).show(owned.get(category));
        }
    }

    // ------------------------------------------------------------------ for the tests

    /**
     * @param category a card
     * @return the short names of the small things on the page of the card, in their order
     */
    List<String> shownIds(Shop.Category category) {
        Card card = cards.get(category);
        int from = card.pager.page() * SMALL_A_PAGE;
        return card.items.subList(from, Math.min(card.items.size(), from + SMALL_A_PAGE)).stream().map(Shop.Item::id)
                .toList();
    }

    /**
     * @param category a card
     * @return the short name of the thing the card shows large, or empty if the card has nothing
     */
    Optional<String> largeId(Shop.Category category) {
        return Optional.ofNullable(cards.get(category).large).map(Shop.Item::id);
    }

    /**
     * @param category a card
     * @return the words beside the name of the large thing: the Use key, the pill of the thing in use, or where
     *         the thing is; the words of an empty card if the card has nothing
     */
    String stateText(Shop.Category category) {
        return cards.get(category).stateText;
    }

    /**
     * @param category a card
     * @return the key that turns the small things of the card one page ahead
     */
    AbstractButton nextOf(Shop.Category category) {
        return cards.get(category).pager.next();
    }

    // ------------------------------------------------------------------ the parts

    /**
     * One card: a box with the name of its kind of thing on a band. Inside stand the stage with the large thing,
     * its name with its key or pill, the row of small things, and the pager of the row.
     */
    private final class Card extends PlayerParts.BandBox {

        private final Shop.Category category;
        private final List<Shop.Item> items = new ArrayList<>();
        private final Stage stage = new Stage();
        private final JPanel nameRow = new JPanel(new BorderLayout(6, 0));
        private final JPanel small = new JPanel(new GridLayout(1, SMALL_A_PAGE, 6, 0));
        private final PlayerParts.Pager pager = new PlayerParts.Pager();
        private Shop.Item large;
        private String stateText = " ";

        Card(Shop.Category category, Color from, Color to) {
            super(Assets.Texts.get("myItems." + category.name()), from, to);
            this.category = category;
            JPanel body = new JPanel();
            body.setOpaque(false);
            body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
            stage.setAlignmentX(Component.CENTER_ALIGNMENT);
            body.add(stage);
            body.add(Box.createVerticalStrut(6));
            nameRow.setOpaque(false);
            nameRow.setPreferredSize(new Dimension(10, 36));
            nameRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
            body.add(nameRow);
            body.add(Box.createVerticalStrut(6));
            small.setOpaque(false);
            small.setMaximumSize(new Dimension(Integer.MAX_VALUE, Small.SIZE));
            body.add(small);
            body.add(Box.createVerticalStrut(6));
            JPanel foot = new JPanel(new BorderLayout());
            foot.setOpaque(false);
            foot.add(pager, BorderLayout.CENTER);
            foot.setPreferredSize(new Dimension(10, 24));
            foot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 24));
            body.add(foot);
            add(body, BorderLayout.CENTER);
            // The page keys of a card have the color of the card.
            pager.tint(to, to, Keys.dark() ? Theme.mix(from, Color.WHITE, 0.6) : Theme.mix(to, Color.BLACK, 0.7));
            pager.setOnTurn(this::fill);
            fill();
        }

        void show(List<Shop.Item> owned) {
            items.clear();
            items.addAll(owned);
            pager.setPages((items.size() + SMALL_A_PAGE - 1) / SMALL_A_PAGE);
            if (large == null || !items.contains(large)) {
                large = look.filter(items::contains).orElse(items.isEmpty() ? null : items.get(0));
                // The page that holds the large thing opens.
                pager.toPage(large == null ? 0 : items.indexOf(large) / SMALL_A_PAGE);
            }
            fill();
        }

        /**
         * Puts the large thing on the stage with its name and its key, and the small things of the page in the row.
         */
        private void fill() {
            stage.item = large;
            nameRow.removeAll();
            small.removeAll();
            if (large == null) {
                stateText = Assets.Texts.get("myItems.empty");
                JLabel words = PlayerParts.label("<html><div style='text-align:center'>" + stateText + "</div></html>",
                        12f, true, Theme.textMuted());
                words.setHorizontalAlignment(SwingConstants.CENTER);
                nameRow.add(words, BorderLayout.CENTER);
            } else {
                JLabel name = PlayerParts.comic(ShopPanel.nameOf(large), 18f, PlayerParts.INK);
                Font font = name.getFont();
                while (font.getSize2D() > 12f && getFontMetrics(font).stringWidth(name.getText()) > 128) {
                    font = font.deriveFont(font.getSize2D() - 1f);
                }
                name.setFont(font);
                nameRow.add(name, BorderLayout.LINE_START);
                JPanel holder = new JPanel(new GridBagLayout());
                holder.setOpaque(false);
                holder.add(state(large));
                nameRow.add(holder, BorderLayout.LINE_END);
            }
            int from = pager.page() * SMALL_A_PAGE;
            for (int i = from; i < from + SMALL_A_PAGE; i++) {
                small.add(new Small(this, i < items.size() ? items.get(i) : null));
            }
            Assets.Texts.applyOrientation(nameRow);
            Assets.Texts.applyOrientation(small);
            revalidate();
            repaint();
        }

        /**
         * @param item the large thing
         * @return what stands beside its name: the pill of the thing in use, the Use key, or where the thing is
         */
        private JComponent state(Shop.Item item) {
            String name = ShopPanel.nameOf(item);
            if (!item.isWorn()) {
                stateText = Assets.Texts.get(category == Shop.Category.EMOTES ? "myItems.inEmotes"
                        : "myItems.inWorlds");
                return PlayerParts.label(stateText, 11.5f, true, Theme.textMuted());
            }
            boolean on = look.map(item::equals).orElse(false);
            if (on) {
                stateText = ShopPanel.words("shop.inUse");
                ReportParts.Pill pill = new ReportParts.Pill(stateText, new Color(0xDDD6FE));
                pill.setChosen(true);
                pill.setFont(Theme.Fonts.baseFont(12f, true));
                pill.setName("itemsOn " + category.name());
                pill.setToolTipText(ShopPanel.words("myItems.onTip", name));
                pill.getAccessibleContext().setAccessibleName(pill.getToolTipText());
                pill.addActionListener(e -> tell(listener -> listener.myItemsLookChosen(item, false)));
                return pill;
            }
            stateText = Assets.Texts.get("myItems.use");
            Widgets.Button use = PlayerParts.key(stateText, new Color(0x60A5FA), new Color(0x2563EB), 13.5f);
            use.setName("itemsUse " + category.name());
            use.setToolTipText(ShopPanel.words("myItems.useTip", name));
            use.getAccessibleContext().setAccessibleName(use.getToolTipText());
            use.addActionListener(e -> tell(listener -> listener.myItemsLookChosen(item, true)));
            return use;
        }

        void showLarge(Shop.Item item) {
            large = item;
            fill();
        }
    }

    /**
     * The stage of a card: the large picture of a thing on a ground in its color, in an ink frame. A world fills
     * its stage. An empty stage has a dashed frame.
     */
    private static final class Stage extends JComponent {

        private Shop.Item item;

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(236, 196);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 196);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D face = new RoundRectangle2D.Double(1, 1, getWidth() - 2, getHeight() - 2, 12, 12);
            if (item == null) {
                g2.setColor(Keys.dark() ? Theme.surface() : new Color(0xFAF9FD));
                g2.fill(face);
                g2.setColor(new Color(0xBDB6DC));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                        new float[]{6f, 5f}, 0f));
                g2.draw(face);
                g2.dispose();
                return;
            }
            Color color = new Color(item.rgb());
            g2.setPaint(new GradientPaint(0, 0, Theme.mix(color, Color.WHITE, 0.08), 0, getHeight(),
                    Theme.mix(color, Color.WHITE, 0.34)));
            g2.fill(face);
            BufferedImage world = item.category() == Shop.Category.BOARDS
                    ? Assets.Images.get("images/shop/" + item.id() + ".jpg") : null;
            if (world != null) {
                Shape clip = g2.getClip();
                g2.clip(face);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                int side = Math.max(getWidth(), getHeight());
                g2.drawImage(world, (getWidth() - side) / 2, (getHeight() - side) / 2, side, side, null);
                g2.setClip(clip);
            } else {
                ShopArt.paint(g2, item, getWidth() / 2.0, getHeight() / 2.0, Math.min(getWidth(), getHeight()) - 28);
            }
            g2.setColor(PlayerParts.INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(face);
            g2.dispose();
        }
    }

    /**
     * One small thing of a card: its picture on a light plate; the one that is shown large has a pink frame.
     * Pressing it shows it large. An empty place has a dashed frame and cannot be pressed.
     */
    private static final class Small extends JButton {

        static final int SIZE = 54;

        private final Card card;
        private final Shop.Item item;

        Small(Card card, Shop.Item item) {
            this.card = card;
            this.item = item;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setPreferredSize(new Dimension(SIZE, SIZE));
            setEnabled(item != null);
            setFocusable(item != null);
            if (item != null) {
                setName("itemsSmall " + item.id());
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                setToolTipText(ShopPanel.nameOf(item));
                getAccessibleContext().setAccessibleName(getToolTipText());
                addActionListener(e -> card.showLarge(item));
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double side = Math.min(getWidth(), getHeight()) - 3;
            double x = (getWidth() - side) / 2;
            double y = (getHeight() - side) / 2;
            RoundRectangle2D face = new RoundRectangle2D.Double(x, y, side, side, 10, 10);
            boolean chosen = item != null && item.equals(card.large);
            g2.setColor(Keys.dark() ? Theme.surfaceHighlight() : chosen ? new Color(0xFDF2F8) : new Color(0xFAF9FD));
            g2.fill(face);
            if (item == null) {
                g2.setColor(new Color(0xBDB6DC));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f,
                        new float[]{5f, 4f}, 0f));
                g2.draw(face);
            } else {
                ShopArt.paint(g2, item, getWidth() / 2.0, getHeight() / 2.0, side - 8);
                g2.setColor(chosen ? PINK : PlayerParts.INK);
                g2.setStroke(new BasicStroke(chosen || isFocusOwner() ? 3f : 2f));
                g2.draw(face);
            }
            g2.dispose();
        }
    }
}
