package view;

import model.Settings;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The file window of the game, for every place that opens or saves a file: the folder with its path on top, the
 * places at the side, the folders and files as a list with pages, the file name, and the kinds of files as keys. A
 * long list turns its pages; nothing is dragged.
 */
public final class FileWindow {

    /**
     * A kind of file the window offers: its short name on the key, and the endings of such files.
     *
     * @param label      the name on the key, such as CSV
     * @param extensions the endings, without the dot, in small letters; the first one is given to a saved file
     */
    public record Kind(String label, List<String> extensions) {

        /**
         * @param label      the name on the key
         * @param extensions the endings, without the dot
         */
        public Kind(String label, String... extensions) {
            this(label, List.of(extensions));
        }

        boolean fits(Path file) {
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
            return extensions.stream().anyMatch(e -> name.endsWith("." + e));
        }
    }

    /** How many folders and files stand on one page of the list. */
    static final int PER_PAGE = 6;

    private static final Color INK = new Color(0x1B1838);
    private static final Color[] PLACE_COLORS = {new Color(0x38BDF8), new Color(0xA78BFA), new Color(0x34D399),
            new Color(0xF472B6), new Color(0xFBBF24)};

    /**
     * Only static windows; no objects of this class are created.
     */
    private FileWindow() {
    }

    /**
     * Asks which file to open.
     *
     * @param parent a component of the screen
     * @param title  what the file is for, read aloud with the window
     * @param kinds  the kinds of files that can be opened; all of them are shown at first
     * @return the chosen file, or empty if the window was cancelled
     */
    public static Optional<Path> open(Component parent, String title, List<Kind> kinds) {
        return show(parent, title, kinds, 0, null);
    }

    /**
     * Asks which file of one kind to open.
     *
     * @param parent    a component of the screen
     * @param title     what the file is for
     * @param kind      the short name of the kind of file
     * @param extension the ending of such files, without the dot
     * @return the chosen file, or empty if the window was cancelled
     */
    public static Optional<Path> open(Component parent, String title, String kind, String extension) {
        return open(parent, title, List.of(new Kind(kind, extension)));
    }

    /**
     * Asks where to save a file and as which kind. A name without the ending of the chosen kind gets it, and an
     * existing file is replaced only after a question.
     *
     * @param parent    a component of the screen
     * @param title     what the file is for
     * @param suggested the suggested file name, with or without an ending
     * @param kinds     the kinds the file can be saved as
     * @param first     the number of the kind that is chosen when the window opens
     * @return the file to write, or empty if the window was cancelled
     */
    public static Optional<Path> save(Component parent, String title, String suggested, List<Kind> kinds,
                                      int first) {
        return show(parent, title, kinds, first, suggested);
    }

    /**
     * Asks where to save a file of one kind.
     *
     * @param parent    a component of the screen
     * @param title     what the file is for
     * @param kind      the short name of the kind of file
     * @param extension the ending of such files, without the dot
     * @param suggested the suggested file name
     * @return the file to write, or empty if the window was cancelled
     */
    public static Optional<Path> save(Component parent, String title, String kind, String extension,
                                      String suggested) {
        return save(parent, title, suggested, List.of(new Kind(kind, extension)), 0);
    }

    private static Optional<Path> show(Component parent, String title, List<Kind> kinds, int first,
                                       String suggested) {
        boolean saving = suggested != null;
        JDialog dialog = SaveWindows.dialog(parent, title);
        float s = SaveWindows.scale(parent);
        Pane pane = new Pane(dialog, kinds, first, suggested, s);
        SaveWindows.show(dialog, parent, pane, pane.go, () -> pane.chosen = null,
                Assets.Texts.get(saving ? "file.saveTitle" : "file.choose") + ". " + title);
        return Optional.ofNullable(pane.chosen);
    }

    /** The folder the window opened in the last time, so the next window starts there. */
    private static Path lastFolder;

    /**
     * The card of the file window. The automated tests reach it to choose a file the way a person would.
     */
    public static final class Pane extends Keys.StripedCard {

        private final JDialog dialog;
        private final List<Kind> kinds;
        private final boolean saving;
        private final float s;
        private final Crumbs crumbs = new Crumbs();
        private final JPanel rows = new JPanel();
        private final JLabel pageLabel = new JLabel(" ", SwingConstants.CENTER);
        private final PagerKey before = new PagerKey(false);
        private final PagerKey after = new PagerKey(true);
        private final Widgets.TextField name;
        private final JLabel hint = new JLabel(" ");
        private final List<Chip> chips = new ArrayList<>();
        private final List<PlaceRow> places = new ArrayList<>();
        private final Keys.Push go;
        private Path folder;
        private List<Path> entries = List.of();
        private int page;
        /** The kind chosen with the keys: when opening, -1 shows every kind. */
        private int kind;
        private Path chosen;

        Pane(JDialog dialog, List<Kind> kinds, int first, String suggested, float s) {
            super(new GridBagLayout(), true, false, new Insets(px(18, s), px(26, s), px(20, s), px(26, s)));
            this.dialog = dialog;
            this.kinds = List.copyOf(kinds);
            this.saving = suggested != null;
            this.s = s;
            this.kind = saving ? Math.max(0, Math.min(kinds.size() - 1, first)) : -1;
            name = new Widgets.TextField(24, Assets.Texts.get("file.file"));
            name.setFont(Theme.Fonts.baseFont(px(14, s), true));
            go = new Keys.Push(Assets.Texts.get(saving ? "file.save" : "file.open").toUpperCase(Locale.ROOT),
                    new Color(0x16A34A), new Color(0x34D399), new Color(0x0F7A35), 20 * s);
            build();
            Path start = lastFolder != null && Files.isDirectory(lastFolder) ? lastFolder : home("Documents");
            if (saving) {
                name.setText(withoutEnding(suggested));
            }
            enter(Files.isDirectory(start) ? start : Path.of(System.getProperty("user.home")));
        }

        private void build() {
            GridBagConstraints c = new GridBagConstraints();
            c.gridx = 0;
            c.gridy = 0;
            c.gridwidth = 2;
            c.fill = GridBagConstraints.HORIZONTAL;
            add(SaveWindows.ribbon(Assets.Texts.get(saving ? "file.saveTitle" : "file.choose"), new Color(0x2563EB),
                    Theme.Brand.CYAN, s), c);

            // Up, the path, New folder.
            JPanel top = new JPanel(new BorderLayout(px(8, s), 0));
            top.setOpaque(false);
            SmallKey up = new SmallKey(Assets.Texts.get("file.up"), Theme.Brand.BLUE, s);
            up.addActionListener(e -> {
                if (folder.getParent() != null) {
                    enter(folder.getParent());
                }
            });
            SmallKey newFolder = new SmallKey(Assets.Texts.get("file.newFolder"), new Color(0x8B5CF6), s);
            newFolder.addActionListener(e -> makeFolder());
            top.add(up, BorderLayout.LINE_START);
            top.add(crumbs, BorderLayout.CENTER);
            top.add(newFolder, BorderLayout.LINE_END);
            c.gridy++;
            c.insets = new Insets(px(2, s), 0, px(10, s), 0);
            add(top, c);

            // The places at the side.
            Frame placesBox = new Frame();
            placesBox.setLayout(new BoxLayout(placesBox, BoxLayout.Y_AXIS));
            placesBox.setBorder(BorderFactory.createEmptyBorder(px(8, s), px(8, s), px(8, s), px(8, s)));
            JLabel placesTitle = new JLabel(Assets.Texts.get("file.places").toUpperCase(Locale.ROOT));
            placesTitle.setFont(Theme.Fonts.comicFont(14 * s, placesTitle.getText()).deriveFont(Font.ITALIC));
            placesTitle.setForeground(Keys.dark() ? new Color(0xC4B5FD) : new Color(0x7C3AED));
            placesTitle.setBorder(BorderFactory.createEmptyBorder(0, px(4, s), px(4, s), px(10, s)));
            placesBox.add(placesTitle);
            Path[] targets = {home("Desktop"), home("Documents"), home("Downloads"), Settings.programDirectory(), null};
            String[] names = {"desktop", "documents", "downloads", "game", "computer"};
            for (int i = 0; i < targets.length; i++) {
                Path target = targets[i] == null ? root() : targets[i];
                if (!Files.isDirectory(target)) {
                    continue;
                }
                PlaceRow place = new PlaceRow(Assets.Texts.get("file.place." + names[i]), PLACE_COLORS[i], target, s);
                place.addActionListener(e -> enter(target));
                places.add(place);
                placesBox.add(place);
            }
            placesBox.add(Box.createVerticalGlue());
            c.gridy++;
            c.gridwidth = 1;
            c.weightx = 0;
            c.fill = GridBagConstraints.BOTH;
            c.insets = new Insets(0, 0, 0, px(10, s));
            add(placesBox, c);

            // The list: its head, its rows and its pages.
            Frame listBox = new Frame();
            listBox.setLayout(new BorderLayout());
            listBox.setBorder(BorderFactory.createEmptyBorder(px(6, s), px(8, s), px(6, s), px(8, s)));
            listBox.add(new ListHead(s), BorderLayout.NORTH);
            rows.setOpaque(false);
            rows.setLayout(new GridLayout(PER_PAGE, 1, 0, px(2, s)));
            // Always the height of a full page, so the window keeps its size from folder to folder.
            Dimension full = new Dimension(px(440, s), PER_PAGE * px(36, s) + (PER_PAGE - 1) * px(2, s));
            rows.setPreferredSize(full);
            rows.setMinimumSize(full);
            listBox.add(rows, BorderLayout.CENTER);
            JPanel pager = new JPanel(new FlowLayout(FlowLayout.CENTER, px(10, s), 0));
            pager.setOpaque(false);
            pageLabel.setFont(Theme.Fonts.baseFont(px(12, s), true));
            pageLabel.setForeground(Popups.Question.letters());
            before.addActionListener(e -> showPage(page - 1));
            after.addActionListener(e -> showPage(page + 1));
            pager.add(before);
            pager.add(pageLabel);
            pager.add(after);
            listBox.add(pager, BorderLayout.SOUTH);
            c.gridx = 1;
            c.weightx = 1;
            c.insets = new Insets(0, 0, 0, 0);
            add(listBox, c);

            // The file name and the kinds of files.
            JPanel fileRow = new JPanel(new BorderLayout(px(8, s), 0));
            fileRow.setOpaque(false);
            fileRow.add(small(Assets.Texts.get("file.file")), BorderLayout.LINE_START);
            fileRow.add(name, BorderLayout.CENTER);
            JPanel kindKeys = new JPanel(new FlowLayout(FlowLayout.TRAILING, px(6, s), 0));
            kindKeys.setOpaque(false);
            kindKeys.add(small(Assets.Texts.get(saving ? "file.saveAs" : "file.show")));
            if (!saving && kinds.size() > 1) {
                addChip(kindKeys, allKinds(), -1);
            }
            if (saving && kinds.size() > 1) {
                // Saving in one of several kinds: the kind is chosen in a drop-down list, in the look of the other
                // lists of the game, and can be changed there as long as the window is open. The keys of the
                // kinds stay as they were for whoever chooses without the mouse; they are not shown.
                JPanel unseen = new JPanel();
                String[] labels = new String[kinds.size()];
                for (int i = 0; i < kinds.size(); i++) {
                    labels[i] = kinds.get(i).label();
                    addChip(unseen, labels[i], i);
                }
                JComboBox<String> list = new JComboBox<>(labels);
                list.setName("fileKinds");
                list.setFont(Theme.Fonts.baseFont(13f * s, true));
                list.setSelectedIndex(kind);
                HistoryPanel.stylePill(list);
                list.addActionListener(e -> {
                    if (list.getSelectedIndex() >= 0 && list.getSelectedIndex() != kind) {
                        kind = list.getSelectedIndex();
                        enter(folder);
                    }
                });
                kindList = list;
                kindKeys.add(list);
            } else {
                for (int i = 0; i < kinds.size(); i++) {
                    if (saving || kinds.size() > 1 || i == 0) {
                        addChip(kindKeys, kinds.get(i).label(), saving || kinds.size() > 1 ? i : -1);
                    }
                }
            }
            fileRow.add(kindKeys, BorderLayout.LINE_END);
            c.gridx = 0;
            c.gridy++;
            c.gridwidth = 2;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.insets = new Insets(px(10, s), 0, 0, 0);
            add(fileRow, c);

            // What will happen, Cancel and Open or Save.
            JPanel last = new JPanel(new BorderLayout(px(10, s), 0));
            last.setOpaque(false);
            hint.setFont(Theme.Fonts.baseFont(px(12, s), true));
            hint.setForeground(Theme.textMuted());
            last.add(hint, BorderLayout.CENTER);
            BoardEditorPanel.WhiteKey cancel = new BoardEditorPanel.WhiteKey(Assets.Texts.get("common.cancel"));
            cancel.addActionListener(e -> dialog.dispose());
            JPanel keys = new JPanel(new FlowLayout(FlowLayout.TRAILING, px(10, s), 0));
            keys.setOpaque(false);
            keys.add(cancel);
            keys.add(go);
            last.add(keys, BorderLayout.LINE_END);
            c.gridy++;
            c.insets = new Insets(px(12, s), 0, 0, 0);
            add(last, c);

            go.addActionListener(e -> approve());
            crumbs.onChosen = this::enter;
            name.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent e) {
                    refreshHint();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent e) {
                    refreshHint();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent e) {
                    refreshHint();
                }
            });
        }

        /** The drop-down list of the kinds a file can be saved as, or {@code null} where keys choose the kind. */
        private JComboBox<String> kindList;

        private void addChip(JPanel row, String label, int index) {
            Chip chip = new Chip(label, saving ? new Color(0xFECDD3) : new Color(0xA5F3FC), s);
            chip.index = index;
            chip.addActionListener(e -> {
                kind = index;
                if (kindList != null && index >= 0) {
                    kindList.setSelectedIndex(index);
                }
                enter(folder);
            });
            chips.add(chip);
            row.add(chip);
        }

        private String allKinds() {
            String all = kinds.get(0).label();
            for (int i = 1; i < kinds.size(); i++) {
                all = Assets.Texts.get("file.and", all, kinds.get(i).label());
            }
            return all;
        }

        private JLabel small(String text) {
            JLabel label = new JLabel(text);
            label.setFont(Theme.Fonts.baseFont(px(13, s), true));
            label.setForeground(Popups.Question.letters());
            return label;
        }

        // -------------------------------------------------------------- the folder on screen

        private boolean shown(Path file) {
            if (Files.isDirectory(file)) {
                return true;
            }
            return kind < 0 ? kinds.stream().anyMatch(k -> k.fits(file)) : kinds.get(kind).fits(file);
        }

        /**
         * Shows a folder: its folders first, then its files of the chosen kinds, each group in the order of the names.
         */
        void enter(Path target) {
            folder = target.toAbsolutePath().normalize();
            lastFolder = folder;
            List<Path> found = new ArrayList<>();
            try (Stream<Path> inside = Files.list(folder)) {
                inside.filter(p -> !p.getFileName().toString().startsWith(".")).filter(this::shown)
                        .forEach(found::add);
            } catch (IOException | RuntimeException e) {
                // A folder that cannot be read is shown empty.
            }
            found.sort(Comparator.comparing((Path p) -> !Files.isDirectory(p))
                    .thenComparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
            entries = found;
            crumbs.show(folder);
            for (PlaceRow place : places) {
                place.setChosen(place.target.equals(folder));
            }
            for (Chip chip : chips) {
                chip.setChosen(chip.index == kind || chips.size() == 1);
            }
            showPage(0);
            refreshHint();
        }

        private void showPage(int wanted) {
            int pages = Math.max(1, (entries.size() + PER_PAGE - 1) / PER_PAGE);
            page = Math.max(0, Math.min(pages - 1, wanted));
            rows.removeAll();
            String typed = name.getText().strip();
            for (int i = page * PER_PAGE; i < Math.min(entries.size(), (page + 1) * PER_PAGE); i++) {
                Path entry = entries.get(i);
                FileRow row = new FileRow(entry, s);
                row.setChosen(!Files.isDirectory(entry) && (entry.getFileName().toString().equals(typed)
                        || saving && withoutEnding(entry.getFileName().toString()).equals(typed)
                        && kind >= 0 && kinds.get(kind).fits(entry)));
                row.addMouseListener(new MouseAdapter() {
                    @Override
                    public void mousePressed(MouseEvent e) {
                        if (Files.isDirectory(entry)) {
                            if (e.getClickCount() >= 2) {
                                enter(entry);
                            }
                            return;
                        }
                        name.setText(saving ? withoutEnding(entry.getFileName().toString())
                                : entry.getFileName().toString());
                        showPage(page);
                        if (e.getClickCount() >= 2) {
                            approve();
                        }
                    }
                });
                rows.add(row);
            }
            if (entries.isEmpty()) {
                JLabel empty = new JLabel(Assets.Texts.get("file.empty"), SwingConstants.CENTER);
                empty.setFont(Theme.Fonts.baseFont(px(13, s), true));
                empty.setForeground(Theme.textMuted());
                rows.add(empty);
            }
            for (int i = rows.getComponentCount(); i < PER_PAGE; i++) {
                rows.add(Box.createGlue());
            }
            pageLabel.setText(Assets.Texts.get("file.page", page + 1, pages));
            before.setEnabled(page > 0);
            after.setEnabled(page < pages - 1);
            rows.revalidate();
            rows.repaint();
        }

        private void refreshHint() {
            if (folder == null) {
                // The window is still being built.
                return;
            }
            if (saving) {
                String typed = name.getText().strip();
                hint.setText(typed.isEmpty() ? Assets.Texts.get("file.typeName")
                        : Assets.Texts.get("file.willSave", target().getFileName(), folderName(folder)));
            } else {
                hint.setText(Assets.Texts.get("file.onlyShown", kind < 0 ? allKinds() : kinds.get(kind).label()));
            }
        }

        /**
         * @return the file the name in the field stands for: when saving, with the ending of the chosen kind
         */
        private Path target() {
            String typed = name.getText().strip();
            if (saving) {
                Kind as = kinds.get(kind);
                boolean hasEnding = as.extensions().stream()
                        .anyMatch(e -> typed.toLowerCase(Locale.ROOT).endsWith("." + e));
                return folder.resolve(hasEnding ? typed : withoutEnding(typed) + "." + as.extensions().get(0));
            }
            return folder.resolve(typed);
        }

        private String withoutEnding(String fileName) {
            String lower = fileName.toLowerCase(Locale.ROOT);
            for (Kind each : kinds) {
                for (String ending : each.extensions()) {
                    if (lower.endsWith("." + ending)) {
                        return fileName.substring(0, fileName.length() - ending.length() - 1);
                    }
                }
            }
            return fileName;
        }

        private void makeFolder() {
            String typed = JOptionPane.showInputDialog(this, Assets.Texts.get("file.newFolderAsk"),
                    Assets.Texts.get("file.newFolder"), JOptionPane.PLAIN_MESSAGE);
            if (typed == null || typed.isBlank()) {
                return;
            }
            try {
                enter(Files.createDirectory(folder.resolve(typed.strip())));
            } catch (IOException | RuntimeException e) {
                hint.setText(Assets.Texts.get("file.newFolderFailed"));
            }
        }

        // -------------------------------------------------------------- for a person and for the tests

        /**
         * Chooses a file the way a person would: goes to its folder and puts its name in the field. When saving, the
         * kind of its ending is chosen too.
         *
         * @param file the file
         */
        public void choose(Path file) {
            Path absolute = file.toAbsolutePath().normalize();
            if (saving) {
                for (int i = 0; i < kinds.size(); i++) {
                    if (kinds.get(i).fits(absolute)) {
                        kind = i;
                    }
                }
            }
            name.setText(saving ? withoutEnding(absolute.getFileName().toString())
                    : absolute.getFileName().toString());
            enter(absolute.getParent());
        }

        /**
         * Open or Save: takes the file of the name in the field and closes the window. Opening needs a file that is
         * there; saving over a file asks first.
         */
        public void approve() {
            if (name.getText().isBlank()) {
                hint.setText(Assets.Texts.get("file.typeName"));
                return;
            }
            Path file = target();
            if (!saving && !Files.isRegularFile(file)) {
                if (Files.isDirectory(file)) {
                    name.setText("");
                    enter(file);
                } else {
                    hint.setText(Assets.Texts.get("file.notFound"));
                }
                return;
            }
            if (saving && Files.exists(file)
                    && !Popups.Message.confirm(this, Assets.Texts.get("export.overwrite", file.getFileName()))) {
                return;
            }
            chosen = file;
            dialog.dispose();
        }

        /**
         * @return the folder on screen
         */
        Path folder() {
            return folder;
        }

        /**
         * @return the names of the folders and files on the page on screen
         */
        List<String> shownNames() {
            List<String> names = new ArrayList<>();
            for (Component row : rows.getComponents()) {
                if (row instanceof FileRow file) {
                    names.add(file.entry.getFileName().toString());
                }
            }
            return names;
        }

        /**
         * @return the line that says which page of how many is on screen
         */
        String pageText() {
            return pageLabel.getText();
        }

        /**
         * @return the line under the list: what is shown, or where the file will be saved
         */
        String hintText() {
            return hint.getText();
        }

        /**
         * @return the keys that turn the pages, back first
         */
        List<AbstractButton> pagerKeys() {
            return List.of(before, after);
        }

        /**
         * @return the keys of the kinds of files, in their order
         */
        List<AbstractButton> kindKeys() {
            return List.copyOf(chips);
        }

        /**
         * @return the file that was chosen, or {@code null}
         */
        Path chosen() {
            return chosen;
        }
    }

    // ------------------------------------------------------------------ helpers

    private static int px(double value, float s) {
        return (int) Math.round(value * s);
    }

    private static Path home(String folder) {
        return Path.of(System.getProperty("user.home"), folder);
    }

    private static Path root() {
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath();
        return home.getRoot() == null ? home : home.getRoot();
    }

    private static String folderName(Path folder) {
        return folder.getFileName() == null ? folder.toString() : folder.getFileName().toString();
    }

    /**
     * @param bytes the size of a file
     * @return the size in KB or MB, as the list shows it
     */
    static String sizeText(long bytes) {
        long kb = Math.max(1, Math.round(bytes / 1024.0));
        return kb < 1024 ? Assets.Texts.get("file.kb", kb)
                : Assets.Texts.get("file.mb", String.format(Locale.ROOT, "%.1f", kb / 1024.0));
    }

    // ------------------------------------------------------------------ the parts

    /**
     * A white box with an ink frame and round corners: the places and the list.
     */
    private static final class Frame extends JPanel {

        Frame() {
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, getWidth() - 3, getHeight() - 3, 12, 12);
            g2.setColor(Popups.Question.face());
            g2.fill(box);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(box);
            g2.dispose();
        }
    }

    /**
     * The path of the folder on screen as words with small arrows between them, in a white field. A click on a word
     * goes to that folder.
     */
    private static final class Crumbs extends JLabel {

        private final List<Path> steps = new ArrayList<>();
        private final List<Rectangle> spots = new ArrayList<>();
        private java.util.function.Consumer<Path> onChosen = p -> { };

        Crumbs() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    for (int i = 0; i < spots.size(); i++) {
                        if (spots.get(i).contains(e.getPoint())) {
                            onChosen.accept(steps.get(i));
                            return;
                        }
                    }
                }
            });
        }

        void show(Path folder) {
            steps.clear();
            for (Path step = folder; step != null; step = step.getParent()) {
                steps.add(0, step);
            }
            getAccessibleContext().setAccessibleName(folder.toString());
            setToolTipText(folder.toString());
            repaint();
        }

        private String word(int index) {
            Path step = steps.get(index);
            return step.getFileName() == null ? Assets.Texts.get("file.place.computer")
                    : step.getFileName().toString();
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(260, 34);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight() - 4;
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, h - 1, h, h));
            g2.setColor(Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, h, h));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2.2f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, h - 1, h, h));
            g2.setFont(Theme.Fonts.baseFont(13, true));
            FontMetrics fm = g2.getFontMetrics();
            // As many of the last folders of the path as fit the field.
            int from = steps.size() - 1;
            int width = fm.stringWidth(word(from));
            while (from > 0 && width + fm.stringWidth(word(from - 1)) + 22 < w - 36) {
                from--;
                width += fm.stringWidth(word(from)) + 22;
            }
            spots.clear();
            for (int i = 0; i < from; i++) {
                spots.add(new Rectangle());
            }
            int x = 16;
            float y = h / 2f + (fm.getAscent() - fm.getDescent()) / 2f;
            for (int i = from; i < steps.size(); i++) {
                String word = word(i);
                boolean last = i == steps.size() - 1;
                g2.setColor(last ? Popups.Question.letters() : Theme.textMuted());
                g2.drawString(word, x, y);
                spots.add(new Rectangle(x - 4, 0, fm.stringWidth(word) + 8, h));
                x += fm.stringWidth(word);
                if (!last) {
                    Path2D arrow = new Path2D.Double();
                    arrow.moveTo(x + 8, h / 2.0 - 4);
                    arrow.lineTo(x + 14, h / 2.0);
                    arrow.lineTo(x + 8, h / 2.0 + 4);
                    arrow.closePath();
                    g2.setColor(Theme.textMuted());
                    g2.fill(arrow);
                    x += 22;
                }
            }
            g2.dispose();
        }
    }

    /**
     * A small key with leaning comic capitals in one color: Up and New folder.
     */
    private static final class SmallKey extends JButton {

        private final Color color;
        private final float s;

        SmallKey(String text, Color color, float s) {
            super(text.toUpperCase(Locale.ROOT));
            this.color = color;
            this.s = s;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        public Dimension getPreferredSize() {
            Font font = Theme.Fonts.comicFont(15 * s, getText()).deriveFont(Font.ITALIC);
            return new Dimension(getFontMetrics(font).stringWidth(getText()) + px(32, s), 34);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int down = getModel().isPressed() ? 2 : 0;
            g2.setColor(Theme.mix(color, Color.BLACK, 0.6));
            g2.fill(new RoundRectangle2D.Double(1, 4, w - 2, 28, 12, 12));
            g2.setPaint(new GradientPaint(0, 0, Theme.mix(color, Color.WHITE, 0.7), 0, 30, color));
            g2.fill(new RoundRectangle2D.Double(1, 1 + down, w - 2, 28, 12, 12));
            g2.setFont(Theme.Fonts.comicFont(15 * s, getText()).deriveFont(Font.ITALIC));
            FontMetrics fm = g2.getFontMetrics();
            float x = (w - fm.stringWidth(getText())) / 2f;
            float y = 15 + down + (fm.getAscent() - fm.getDescent()) / 2f;
            g2.setColor(new Color(0, 0, 0, 90));
            g2.drawString(getText(), x + 1, y + 1.5f);
            g2.setColor(Color.WHITE);
            g2.drawString(getText(), x, y);
            g2.dispose();
        }
    }

    /**
     * A place at the side: a small square in its color and its name; the place on screen is light purple with an
     * ink frame.
     */
    private static final class PlaceRow extends JButton {

        private final Color color;
        private final Path target;
        private final float s;
        private boolean chosen;

        PlaceRow(String text, Color color, Path target, float s) {
            super(text);
            this.color = color;
            this.target = target.toAbsolutePath().normalize();
            this.s = s;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(LEFT_ALIGNMENT);
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.Fonts.baseFont(px(13, s), true));
            return new Dimension(Math.max(px(132, s), fm.stringWidth(getText()) + px(44, s)), px(36, s));
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            if (chosen) {
                RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 2.5, w - 3, h - 5, 10, 10);
                g2.setColor(Keys.dark() ? new Color(0x3B2F6B) : new Color(0xEDE9FE));
                g2.fill(box);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2f));
                g2.draw(box);
            }
            double size = px(12, s);
            double x = ltr ? px(12, s) : w - px(12, s) - size;
            RoundRectangle2D dot = new RoundRectangle2D.Double(x, (h - size) / 2, size, size, 4, 4);
            g2.setColor(color);
            g2.fill(dot);
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(dot);
            g2.setFont(Theme.Fonts.baseFont(px(13, s), true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Popups.Question.letters());
            g2.drawString(getText(), ltr ? px(32, s) : w - px(32, s) - fm.stringWidth(getText()),
                    h / 2f + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }

    /**
     * The head of the list: Name, Changed and Size in small capitals over an ink line.
     */
    private static final class ListHead extends JLabel {

        private final float s;

        ListHead(float s) {
            this.s = s;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(px(420, s), px(24, s));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setFont(Theme.Fonts.baseFont(px(10, s), true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Popups.Question.letters());
            String[] words = {Assets.Texts.get("file.col.name"), Assets.Texts.get("file.col.changed"),
                    Assets.Texts.get("file.col.size")};
            double[] at = {px(46, s), w * FileRow.CHANGED_AT, w - px(10, s)};
            for (int i = 0; i < words.length; i++) {
                String word = words[i].toUpperCase(Locale.ROOT);
                double x = i == 2 ? at[i] - fm.stringWidth(word) : at[i];
                g2.drawString(word, (float) (ltr ? x : w - x - fm.stringWidth(word)), h - 9f);
            }
            g2.setColor(INK);
            g2.fillRect(0, h - 3, w, 2);
            g2.dispose();
        }
    }

    /**
     * A folder or a file in the list: its picture, its name, when it was changed, and the size of a file. The chosen
     * file is light blue with an ink frame.
     */
    private static final class FileRow extends JLabel {

        /** Where the Changed column starts, as a share of the width. */
        static final double CHANGED_AT = 0.56;

        private final Path entry;
        private final boolean isFolder;
        private final String changed;
        private final String size;
        private final float s;
        private boolean chosen;

        FileRow(Path entry, float s) {
            this.entry = entry;
            this.s = s;
            this.isFolder = Files.isDirectory(entry);
            String when = "";
            String bytes = "";
            try {
                Instant time = Files.getLastModifiedTime(entry).toInstant();
                Locale locale = Locale.forLanguageTag(Assets.Texts.language().code());
                when = DateTimeFormatter.ofPattern(isFolder ? "d MMMM" : "d MMMM, HH:mm", locale)
                        .format(time.atZone(ZoneId.systemDefault()));
                bytes = isFolder ? "" : sizeText(Files.size(entry));
            } catch (IOException | RuntimeException e) {
                // A file that cannot be asked shows its name only.
            }
            changed = when;
            size = bytes;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(entry.getFileName() + " " + when + " " + bytes);
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(px(420, s), px(36, s));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            if (chosen) {
                RoundRectangle2D box = new RoundRectangle2D.Double(1.5, 1.5, w - 3, h - 4, 10, 10);
                g2.setColor(new Color(0x0EA5E9));
                g2.fill(new RoundRectangle2D.Double(1.5, 3.5, w - 3, h - 4, 10, 10));
                g2.setColor(Keys.dark() ? new Color(0x12384A) : new Color(0xE0F7FF));
                g2.fill(box);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(2.2f));
                g2.draw(box);
            }
            double ix = ltr ? px(12, s) : w - px(12, s) - px(24, s);
            double iy = (h - px(24, s)) / 2.0;
            if (isFolder) {
                // A folder: an orange box with its tab.
                g2.setColor(new Color(0xF59E0B));
                g2.fill(new RoundRectangle2D.Double(ix, iy + px(3, s), px(24, s), px(19, s), 5, 5));
                g2.fill(new RoundRectangle2D.Double(ix, iy, px(12, s), px(8, s), 4, 4));
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(new RoundRectangle2D.Double(ix, iy + px(3, s), px(24, s), px(19, s), 5, 5));
            } else {
                // A file: a white sheet with the ending on a green tag.
                RoundRectangle2D sheet = new RoundRectangle2D.Double(ix + px(2, s), iy - px(1, s), px(20, s),
                        px(26, s), 4, 4);
                g2.setColor(Color.WHITE);
                g2.fill(sheet);
                g2.setColor(INK);
                g2.setStroke(new BasicStroke(1.6f));
                g2.draw(sheet);
                String name = entry.getFileName().toString();
                int dot = name.lastIndexOf('.');
                String ending = dot < 0 ? "" : name.substring(dot + 1).toUpperCase(Locale.ROOT);
                if (ending.length() > 4) {
                    ending = ending.substring(0, 4);
                }
                g2.setColor(new Color(0x16A34A));
                g2.fill(new RoundRectangle2D.Double(ix + px(2, s), iy + px(15, s), px(20, s), px(10, s), 3, 3));
                g2.setFont(Theme.Fonts.baseFont(Math.max(6, px(6.5, s)), true));
                FontMetrics em = g2.getFontMetrics();
                g2.setColor(Color.WHITE);
                g2.drawString(ending, (float) (ix + px(12, s) - em.stringWidth(ending) / 2.0),
                        (float) (iy + px(20, s) + (em.getAscent() - em.getDescent()) / 2.0));
            }
            float y = h / 2f;
            g2.setFont(Theme.Fonts.baseFont(px(13, s), true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Popups.Question.letters());
            String name = entry.getFileName().toString();
            int room = (int) (w * CHANGED_AT) - px(54, s);
            while (fm.stringWidth(name) > room && name.length() > 4) {
                name = name.substring(0, name.length() - 2).stripTrailing() + "…";
            }
            float base = y + (fm.getAscent() - fm.getDescent()) / 2f;
            g2.drawString(name, ltr ? px(46, s) : w - px(46, s) - fm.stringWidth(name), base);
            g2.setFont(Theme.Fonts.baseFont(px(11, s), true));
            FontMetrics sm = g2.getFontMetrics();
            g2.setColor(Theme.textMuted());
            float small = y + (sm.getAscent() - sm.getDescent()) / 2f;
            double cx = w * CHANGED_AT;
            g2.drawString(changed, (float) (ltr ? cx : w - cx - sm.stringWidth(changed)), small);
            g2.setColor(Popups.Question.letters());
            g2.drawString(size, ltr ? w - px(10, s) - sm.stringWidth(size) : px(10, s), small);
            g2.dispose();
        }
    }

    /**
     * A round key that turns the page of the list.
     */
    private static final class PagerKey extends JButton {

        private final boolean ahead;

        PagerKey(boolean ahead) {
            this.ahead = ahead;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String name = Assets.Texts.get(ahead ? "file.nextPage" : "file.previousPage");
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(name);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(28, 28);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean on = isEnabled();
            g2.setColor(INK);
            g2.fill(new Ellipse2D.Double(2, 4, 23, 23));
            g2.setColor(on ? new Color(0xDDD6FE) : new Color(0xECEAF4));
            g2.fill(new Ellipse2D.Double(2, 2, 23, 23));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(1.8f));
            g2.draw(new Ellipse2D.Double(2, 2, 23, 23));
            boolean right = ahead == getComponentOrientation().isLeftToRight();
            g2.setColor(on ? INK : new Color(0xA9A3C6));
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(13.5 + (right ? -2 : 2), 9);
            arrow.lineTo(13.5 + (right ? 2.5 : -2.5), 13.5);
            arrow.lineTo(13.5 + (right ? -2 : 2), 18);
            g2.draw(arrow);
            g2.dispose();
        }
    }

    /**
     * A kind of file as a key: a white pill with an ink frame; the chosen one has a color.
     */
    private static final class Chip extends JButton {

        private final Color chosenFill;
        private final float s;
        private int index;
        private boolean chosen;

        Chip(String text, Color chosenFill, float s) {
            super(text);
            this.chosenFill = chosenFill;
            this.s = s;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setChosen(boolean chosen) {
            this.chosen = chosen;
            getAccessibleContext().setAccessibleDescription(chosen ? Assets.Texts.get("read.chosen") : null);
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.Fonts.baseFont(px(12, s), true));
            return new Dimension(fm.stringWidth(getText()) + px(28, s), 30);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            g2.setColor(INK);
            g2.fill(new RoundRectangle2D.Double(1, 3, w - 2, 26, 26, 26));
            g2.setColor(chosen ? chosenFill : Popups.Question.face());
            g2.fill(new RoundRectangle2D.Double(1, 1, w - 2, 26, 26, 26));
            g2.setColor(INK);
            g2.setStroke(new BasicStroke(2f));
            g2.draw(new RoundRectangle2D.Double(1, 1, w - 2, 26, 26, 26));
            g2.setFont(Theme.Fonts.baseFont(px(12, s), true));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(chosen ? INK : Popups.Question.letters());
            g2.drawString(getText(), (w - fm.stringWidth(getText())) / 2f, 14 + (fm.getAscent() - fm.getDescent()) / 2f);
            g2.dispose();
        }
    }
}
