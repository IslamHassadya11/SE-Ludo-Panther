package view;

import model.QuestionBank;
import model.QuestionFile;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The windows of importing and exporting questions in Question Management (FR-65–68):
 * <ul>
 *     <li>choosing the CSV file or Excel workbook to import, or where to save the export and in which of the two
 *         formats (also used for the game history);</li>
 *     <li>the import window: how many questions were read, how many are new, how many are already in the bank, and
 *         every row with an error (its row number and what is wrong), then whether to add the questions or replace
 *         the whole bank. Import is offered only when the model allows it: replacing is refused if fewer than 30
 *         questions, or fewer than 10 of one difficulty, would be left (FR-67).</li>
 * </ul>
 * The window only shows what the model worked out; the controller does the import.
 */
public final class ImportDialog extends JDialog {

    private final JLabel readCount = new JLabel();
    /** The three numbers of the file as tiles: new, already in the game, rows with problems (F28). */
    private final Tile newCount = new Tile(new Color(0x16A34A), new Color(0x22C55E));
    private final Tile duplicateCount = new Tile(Theme.Brand.INK, new Color(0x8B5CF6));
    private final Tile errorCount = new Tile(new Color(0xE11D48), new Color(0xF43F5E));
    private final JLabel refusal = new JLabel(" ");
    /** How to import, as two cards to choose from: add to the bank, or replace it. */
    private final ChoiceCard add = new ChoiceCard("+", Assets.Texts.get("import.add"),
            Assets.Texts.get("import.addNote"), true);
    private final ChoiceCard replace = new ChoiceCard("\u21BB", Assets.Texts.get("import.replace"),
            Assets.Texts.get("import.replaceRule", QuestionBank.MIN_TOTAL, QuestionBank.MIN_PER_LEVEL), false);
    /** ADD 1 QUESTION, green (F28); while Replace is chosen it says Import. */
    private final Keys.Push importButton = new Keys.Push(Assets.Texts.get("import.do").toUpperCase(java.util.Locale.ROOT),
            new Color(0x16A34A), new Color(0x34D399), new Color(0x0F7A35), 25f);
    private final Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner;
    private QuestionBank.ImportPlan plan;
    private QuestionBank.ImportPlan chosen;

    /**
     * @param owner    the admin window
     * @param fileName name of the chosen file
     * @param contents what was read from it
     * @param planner  works out what an import would do in each mode
     */
    private ImportDialog(Window owner, String fileName, QuestionFile.Contents contents,
                         Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner) {
        super(owner, Assets.Texts.get("import.title"), ModalityType.APPLICATION_MODAL);
        this.planner = planner;
        setUndecorated(true);
        if (Theme.Phone.upright(owner)) {
            buildForPhone(owner, fileName, contents);
            return;
        }
        // A card with the pink-purple-cyan stripe along its top, an ink frame and a hard shadow (F28).
        Keys.StripedCard content = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(16, 40, 28, 40));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(4, 0, 4, 0);
        // The title on a blue ribbon with cut ends (F28).
        AchievementsPage.Ribbon ribbon = new AchievementsPage.Ribbon(Assets.Texts.get("import.title")
                .toUpperCase(java.util.Locale.ROOT), new Color(0x2F5BEA), new Color(0x38BDF8));
        ribbon.setPreferredSize(new Dimension(420, 64));
        content.add(ribbon, c);
        // The file: its icon (Excel or CSV), its name and how many rows it has.
        JLabel file = label(fileName, Theme.text(), Theme.Fonts.baseFont(21, true));
        file.setIcon(new FileIcon(fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx"), 1.3));
        file.setIconTextGap(10);
        file.getAccessibleContext().setAccessibleName(Assets.Texts.get("import.file", fileName));
        style(readCount, Theme.textMuted());
        readCount.setFont(Theme.Fonts.baseFont(16, false));
        readCount.setText(Assets.Texts.get("import.rows", contents.questions().size() + contents.problems().size()));
        JPanel fileRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        fileRow.setOpaque(false);
        fileRow.add(file);
        fileRow.add(readCount);
        c.gridy++;
        c.insets = new Insets(8, 0, 4, 0);
        content.add(fileRow, c);
        // The three numbers, side by side.
        JPanel tiles = new JPanel(new GridLayout(1, 3, 24, 0));
        tiles.setOpaque(false);
        tiles.add(newCount);
        tiles.add(duplicateCount);
        tiles.add(errorCount);
        errorCount.show(contents.problems().size(), Assets.Texts.get("import.tile.errors"),
                Assets.Texts.get("import.errors", contents.problems().size()));
        c.gridy++;
        c.insets = new Insets(14, 0, 10, 0);
        content.add(tiles, c);
        c.insets = new Insets(4, 0, 4, 0);
        if (!contents.problems().isEmpty()) {
            c.gridy++;
            c.insets = new Insets(10, 0, 2, 0);
            JLabel heading = label(Assets.Texts.get("import.problems").toUpperCase(java.util.Locale.ROOT),
                    new Color(0xE11D48), Theme.Fonts.comicFont(32f));
            content.add(heading, c);
            c.gridy++;
            c.insets = new Insets(2, 0, 4, 0);
            content.add(problemList(contents.problems()), c);
            c.gridy++;
            c.insets = new Insets(0, 0, 4, 0);
            content.add(label(Assets.Texts.get("import.skipNote"), Theme.textMuted(), Theme.Fonts.baseFont(15, false)), c);
        }

        c.gridy++;
        c.insets = new Insets(16, 0, 8, 0);
        content.add(label(Assets.Texts.get("import.how").toUpperCase(java.util.Locale.ROOT), new Color(0x2F5BEA),
                Theme.Fonts.comicFont(26f)), c);
        // Two cards side by side: the chosen one has a blue frame, a soft blue face and a check (F28 style).
        ButtonGroup group = new ButtonGroup();
        JPanel choices = new JPanel(new GridLayout(1, 2, 20, 0));
        choices.setOpaque(false);
        for (ChoiceCard mode : List.of(add, replace)) {
            group.add(mode);
            mode.addActionListener(e -> update());
            choices.add(mode);
        }
        c.gridy++;
        c.insets = new Insets(0, 0, 4, 0);
        content.add(choices, c);
        refusal.setForeground(Theme.error());
        refusal.setFont(Theme.Fonts.baseFont(17, true));
        c.gridy++;
        content.add(refusal, c);

        c.gridy++;
        c.insets = new Insets(12, 0, 0, 0);
        content.add(buttonsRow(), c);

        update();
        // Esc counts as Cancel.
        content.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "cancel");
        content.getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        JPanel holder = new JPanel(new BorderLayout());
        holder.setBackground(Theme.surface());
        holder.add(content);
        setContentPane(Widgets.ScreenFit.wrapInScroll(holder, Theme.surface()));
        Assets.Texts.applyOrientation(this);
        pack();
        setMinimumSize(new Dimension(Math.max(520, getWidth()), getHeight()));
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /**
     * @param problems the rows of the file that cannot be imported
     * @return a list that says for each of these rows what is wrong with it
     */
    /**
     * Builds the window for a phone held upright, as in the approved phone screen: as large as the phone, the back
     * key at the top, the title on its blue ribbon, the file on its card, the three numbers side by side, the
     * problems on their card, how to import, and CANCEL and the green key along the bottom.
     *
     * @param owner    the admin screen
     * @param fileName the name of the file that was read
     * @param contents what was read from it
     */
    private void buildForPhone(Window owner, String fileName, QuestionFile.Contents contents) {
        int side = Theme.Phone.SIDE;
        JPanel root = new Widgets.Background(new BorderLayout(0, 12));
        root.setBorder(BorderFactory.createEmptyBorder(Theme.Phone.TOP + 1, side, Theme.Phone.BOTTOM, side));
        JPanel north = new JPanel(new GridBagLayout());
        north.setOpaque(false);
        GridBagConstraints n = new GridBagConstraints();
        n.gridx = 0;
        n.weightx = 1;
        n.anchor = GridBagConstraints.LINE_START;
        Widgets.Button back = Widgets.PageLayout.backButton();
        back.setPhoneLook(Keys.PhoneLook.TAG, Keys.PhoneLook.BLUE);
        back.addActionListener(e -> dispose());
        north.add(back, n);
        Decor.Ribbon ribbon = new Decor.Ribbon(Assets.Texts.get("import.title").toUpperCase(java.util.Locale.ROOT),
                22f);
        ribbon.setPhoneLook(Keys.PhoneLook.BLUE);
        n.anchor = GridBagConstraints.CENTER;
        n.insets = new Insets(12, 0, 0, 0);
        north.add(ribbon, n);
        root.add(north, BorderLayout.NORTH);

        JPanel column = new JPanel(new GridBagLayout());
        column.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        // The file: its icon, its name and, under the name, how many rows it has.
        Keys.PhoneCard fileCard = new Keys.PhoneCard(new BorderLayout(12, 0));
        JLabel icon = new JLabel(new FileIcon(fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx"), 1.15));
        fileCard.add(icon, BorderLayout.LINE_START);
        JPanel names = new JPanel(new GridLayout(0, 1, 0, 1));
        names.setOpaque(false);
        JLabel file = label(fileName, Theme.text(), Theme.Fonts.baseFont(15, true));
        file.getAccessibleContext().setAccessibleName(Assets.Texts.get("import.file", fileName));
        names.add(file);
        readCount.setForeground(Theme.textMuted());
        readCount.setFont(Theme.Fonts.baseFont(12, false));
        // Under the name, the count stands alone: without the dot that comes before it beside the name.
        readCount.setText(Assets.Texts.get("import.rows", contents.questions().size() + contents.problems().size())
                .replaceFirst("^\\s*\u00b7\\s*", ""));
        names.add(readCount);
        fileCard.add(names, BorderLayout.CENTER);
        column.add(fileCard, c);
        // The three numbers, side by side.
        JPanel tiles = new JPanel(new GridLayout(1, 3, 10, 0));
        tiles.setOpaque(false);
        for (Tile tile : List.of(newCount, duplicateCount, errorCount)) {
            tile.setPhone();
            tiles.add(tile);
        }
        errorCount.show(contents.problems().size(), Assets.Texts.get("import.tile.errors"),
                Assets.Texts.get("import.errors", contents.problems().size()));
        c.insets = new Insets(14, 0, 0, 0);
        column.add(tiles, c);
        if (!contents.problems().isEmpty()) {
            Keys.PhoneCard problemCard = new Keys.PhoneCard(new GridBagLayout());
            GridBagConstraints p = new GridBagConstraints();
            p.gridx = 0;
            p.weightx = 1;
            p.fill = GridBagConstraints.HORIZONTAL;
            Decor.ComicTitle heading = new Decor.ComicTitle(Assets.Texts.get("import.problems")
                    .toUpperCase(java.util.Locale.ROOT), 24f);
            heading.setPhoneLook(true);
            heading.setPhoneColor(new Color(0xE11D48));
            p.fill = GridBagConstraints.NONE;
            p.anchor = GridBagConstraints.LINE_START;
            problemCard.add(heading, p);
            p.fill = GridBagConstraints.HORIZONTAL;
            for (QuestionFile.RowProblem problem : contents.problems()) {
                String reason = reason(problem);
                String shown = reason.isEmpty() ? reason : reason.substring(0, 1)
                        .toUpperCase(java.util.Locale.forLanguageTag(Assets.Texts.language().code()))
                        + reason.substring(1);
                ProblemRow row = new ProblemRow(Assets.Texts.get("import.rowNumber", problem.row()), shown);
                row.setPhone();
                row.getAccessibleContext().setAccessibleName(rowProblem(problem));
                p.insets = new Insets(8, 0, 0, 0);
                problemCard.add(row, p);
            }
            p.insets = new Insets(10, 0, 0, 0);
            problemCard.add(new Widgets.Paragraph(Assets.Texts.get("import.skipNote"), Theme.Fonts.baseFont(12, false),
                    Theme.textMuted(), 340).setFlexible(true), p);
            c.insets = new Insets(Theme.Phone.GAP, 0, 0, 0);
            column.add(problemCard, c);
        }
        // How to import: add to the bank or replace it, one card under the other.
        Keys.PhoneCard howCard = new Keys.PhoneCard(new GridBagLayout());
        GridBagConstraints h = new GridBagConstraints();
        h.gridx = 0;
        h.weightx = 1;
        h.fill = GridBagConstraints.HORIZONTAL;
        // As on the computer: the heading in purple comic letters.
        Decor.ComicTitle how = new Decor.ComicTitle(Assets.Texts.get("import.how").toUpperCase(java.util.Locale.ROOT),
                20f);
        how.setPhoneLook(true);
        how.setPhoneColor(Theme.Brand.PURPLE);
        JPanel howRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        howRow.setOpaque(false);
        howRow.add(how);
        howCard.add(howRow, h);
        ButtonGroup group = new ButtonGroup();
        for (ChoiceCard mode : List.of(add, replace)) {
            group.add(mode);
            mode.setPhone();
            mode.addActionListener(e -> update());
            h.insets = new Insets(8, 0, 0, 0);
            howCard.add(mode, h);
        }
        refusal.setForeground(Theme.error());
        refusal.setFont(Theme.Fonts.baseFont(13, true));
        h.insets = new Insets(6, 0, 0, 0);
        howCard.add(refusal, h);
        c.insets = new Insets(Theme.Phone.GAP, 0, 4, 0);
        column.add(howCard, c);
        JScrollPane scroll = new JScrollPane(Popups.phoneRoom(owner, column));
        // The scroll bar in the look of the game.
        Decor.RibbonScrollBar.on(scroll);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setPreferredSize(new Dimension(100, 100));
        root.add(scroll, BorderLayout.CENTER);

        JPanel keys = new JPanel(new GridBagLayout());
        keys.setOpaque(false);
        GridBagConstraints k = new GridBagConstraints();
        k.fill = GridBagConstraints.HORIZONTAL;
        k.weightx = 1;
        Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel").toUpperCase(java.util.Locale.ROOT),
                Color.WHITE, Color.WHITE, Color.WHITE, 20f);
        cancel.setPhoneLook(Keys.PhoneLook.BIG, Keys.PhoneLook.GREY);
        cancel.addActionListener(e -> dispose());
        importButton.setPhoneLook(Keys.PhoneLook.BIG, Keys.PhoneLook.GREEN);
        importButton.addActionListener(e -> {
            chosen = plan;
            dispose();
        });
        cancel.setPreferredSize(new Dimension(100, Keys.PhoneLook.BIG.full()));
        importButton.setPreferredSize(new Dimension(140, Keys.PhoneLook.BIG.full()));
        keys.add(cancel, k);
        k.weightx = 1.4;
        k.insets = new Insets(0, 10, 0, 0);
        keys.add(importButton, k);
        root.add(keys, BorderLayout.SOUTH);

        update();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("ESCAPE"), "cancel");
        root.getActionMap().put("cancel", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                dispose();
            }
        });
        setContentPane(root);
        Assets.Texts.applyOrientation(this);
        setBounds(owner.getBounds());
    }

    private static JScrollPane problemList(List<QuestionFile.RowProblem> problems) {
        JPanel rows = new JPanel();
        rows.setOpaque(false);
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        for (QuestionFile.RowProblem problem : problems) {
            String reason = reason(problem);
            // The reason starts with a capital letter on its own row.
            String shown = reason.isEmpty() ? reason
                    : reason.substring(0, 1).toUpperCase(java.util.Locale.forLanguageTag(Assets.Texts.language().code())) + reason.substring(1);
            ProblemRow row = new ProblemRow(Assets.Texts.get("import.rowNumber", problem.row()), shown);
            row.getAccessibleContext().setAccessibleName(rowProblem(problem));
            rows.add(row);
            rows.add(Box.createVerticalStrut(8));
        }
        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(rows, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(top, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        // Up to four rows at once; more rows scroll.
        scroll.setPreferredSize(new Dimension(780, Math.min(4, problems.size()) * (ProblemRow.HEIGHT + 8)));
        return scroll;
    }

    /**
     * @return the row with Cancel and Import
     */
    private JPanel buttonsRow() {
        Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel").toUpperCase(java.util.Locale.ROOT),
                Color.WHITE, Color.WHITE, new Color(0xD9D3F0), 25f);
        cancel.setLetterColor(Theme.Comic.inkColor());
        cancel.addActionListener(e -> dispose());
        importButton.addActionListener(e -> {
            chosen = plan;
            dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 16, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(importButton);
        return buttons;
    }

    /**
     * Shows what an import would do and lets the admin choose how to import.
     *
     * @param parent   a component of the admin screen
     * @param fileName name of the chosen file
     * @param contents what was read from it
     * @param planner  works out what an import would do in each mode
     * @return the import the admin confirmed, or empty if cancelled
     */
    public static Optional<QuestionBank.ImportPlan> show(Component parent, String fileName,
                                                         QuestionFile.Contents contents,
                                                         Function<QuestionBank.ImportMode, QuestionBank.ImportPlan> planner) {
        ImportDialog dialog = new ImportDialog(Widgets.ScreenFit.windowOf(parent), fileName, contents, planner);
        // The screen behind the window is dimmed while it is open (F28).
        JRootPane root = parent == null ? null : SwingUtilities.getRootPane(parent);
        Component glass = root == null ? null : root.getGlassPane();
        JComponent shade = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(new Color(10, 8, 30, 110));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        if (root != null) {
            root.setGlassPane(shade);
            shade.setVisible(true);
        }
        try {
            dialog.setVisible(true);
        } finally {
            if (root != null) {
                shade.setVisible(false);
                root.setGlassPane(glass);
            }
        }
        return Optional.ofNullable(dialog.chosen);
    }

    /**
     * Asks which CSV file to import.
     *
     * @param parent a component of the admin screen
     * @return the chosen file, or empty if cancelled
     */
    public static Optional<Path> chooseImportFile(Component parent) {
        return chooseFileToOpen(parent, Assets.Texts.get("import.chooseTitle"));
    }

    /**
     * Asks where to save the exported questions, as CSV or Excel.
     *
     * @param parent a component of the admin screen
     * @return the file to write, or empty if cancelled
     */
    public static Optional<Path> chooseExportFile(Component parent) {
        return chooseFileToSave(parent, Assets.Texts.get("export.chooseTitle"), Assets.Texts.get("export.defaultName"));
    }

    /**
     * Asks which CSV file or Excel workbook to import. The chooser shows both kinds at first, and each kind alone on
     * request.
     *
     * @param parent a component of the screen
     * @param title  the title of the chooser
     * @return the chosen file, or empty if cancelled
     */
    public static Optional<Path> chooseFileToOpen(Component parent, String title) {
        JFileChooser chooser = new JFileChooser();
        FileNameExtensionFilter both = new FileNameExtensionFilter(Assets.Texts.get("import.files"), "csv", "xlsx");
        chooser.addChoosableFileFilter(both);
        chooser.addChoosableFileFilter(csvFilter());
        chooser.addChoosableFileFilter(excelFilter());
        chooser.setFileFilter(both);
        chooser.setDialogTitle(title);
        return chooser.showOpenDialog(parent) == JFileChooser.APPROVE_OPTION
                ? Optional.of(chooser.getSelectedFile().toPath()) : Optional.empty();
    }

    /**
     * Asks where to save an export, as a CSV file or an Excel workbook. The kind follows the chosen file type; a name
     * without an extension gets the one of that type. Replacing an existing file is asked first.
     *
     * @param parent      a component of the screen
     * @param title       the title of the chooser
     * @param defaultName the suggested file name, ending in .csv
     * @return the file to write, or empty if cancelled
     */
    public static Optional<Path> chooseFileToSave(Component parent, String title, String defaultName) {
        JFileChooser chooser = new JFileChooser();
        chooser.setAcceptAllFileFilterUsed(false);
        FileNameExtensionFilter csv = csvFilter();
        FileNameExtensionFilter excel = excelFilter();
        chooser.addChoosableFileFilter(csv);
        chooser.addChoosableFileFilter(excel);
        chooser.setFileFilter(csv);
        chooser.setDialogTitle(title);
        chooser.setSelectedFile(new File(defaultName));
        // Choosing the other file type changes the extension of the suggested name.
        chooser.addPropertyChangeListener(JFileChooser.FILE_FILTER_CHANGED_PROPERTY, e -> {
            File current = chooser.getSelectedFile();
            String name = current != null ? current.getName() : defaultName;
            chooser.setSelectedFile(new File(withExtension(name, e.getNewValue() == excel ? "xlsx" : "csv")));
        });
        if (chooser.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) {
            return Optional.empty();
        }
        File file = chooser.getSelectedFile();
        boolean excelChosen = chooser.getFileFilter() == excel;
        String lower = file.getName().toLowerCase(java.util.Locale.ROOT);
        if (!file.getName().contains(".") || (excelChosen && lower.endsWith(".csv"))) {
            file = new File(file.getParentFile(), withExtension(file.getName(), excelChosen ? "xlsx" : "csv"));
        }
        if (file.exists() && !Popups.Message.confirm(parent, Assets.Texts.get("export.overwrite", file.getName()))) {
            return Optional.empty();
        }
        return Optional.of(file.toPath());
    }

    /**
     * @return the name with this extension instead of its own (.csv or .xlsx)
     */
    static String withExtension(String name, String extension) {
        String base = name.replaceFirst("(?i)\\.(csv|xlsx)$", "");
        return base + "." + extension;
    }

    /**
     * @param problem a row that could not be read
     * @return its row number and what is wrong, in the player's language
     */
    public static String rowProblem(QuestionFile.RowProblem problem) {
        return Assets.Texts.get("import.row", problem.row(), reason(problem));
    }

    /**
     * @param problem a row that could not be read
     * @return what is wrong with it, in the player's language
     */
    static String reason(QuestionFile.RowProblem problem) {
        return problem.reason() == QuestionFile.RowProblem.Reason.INVALID_QUESTION
                ? String.join(" ", problem.broken().stream().map(p -> Assets.Texts.get("editor.problem." + p.name(),
                model.Question.TEXT_MIN, model.Question.TEXT_MAX, model.Question.ANSWER_MAX,
                model.Question.EXPLANATION_MAX)).toList())
                : Assets.Texts.get("import.reason." + problem.reason().name());
    }

    /**
     * Works out the import for the chosen mode and shows what it would do.
     */
    private void update() {
        plan = planner.apply(replace.isSelected() ? QuestionBank.ImportMode.REPLACE : QuestionBank.ImportMode.ADD);
        int adding = plan.toAdd().size();
        newCount.show(adding, Assets.Texts.get(replace.isSelected() ? "import.tile.replace"
                : adding == 1 ? "import.tile.newOne" : "import.tile.new"), Assets.Texts.get(replace.isSelected()
                ? "import.willReplace" : "import.new", adding));
        // The green key says what it does: ADD 1 QUESTION, ADD 5 QUESTIONS; Import while the bank is replaced.
        importButton.setText((replace.isSelected() ? Assets.Texts.get("import.do") : adding == 1
                ? Assets.Texts.get("import.addOne") : Assets.Texts.get("import.addMany", adding))
                .toUpperCase(java.util.Locale.ROOT));
        importButton.revalidate();
        duplicateCount.show(plan.duplicates(), Assets.Texts.get("import.tile.duplicates"),
                Assets.Texts.get("import.duplicates", plan.duplicates()));
        boolean allowed = plan.allowed() == QuestionBank.DeleteCheck.ALLOWED && !plan.toAdd().isEmpty();
        refusal.setText(plan.allowed() == QuestionBank.DeleteCheck.TOO_FEW_TOTAL
                ? Assets.Texts.get("import.tooFewTotal", QuestionBank.MIN_TOTAL)
                : plan.allowed() == QuestionBank.DeleteCheck.TOO_FEW_AT_LEVEL
                ? Assets.Texts.get("import.tooFewLevel", QuestionBank.MIN_PER_LEVEL)
                : plan.toAdd().isEmpty() ? Assets.Texts.get("import.nothingNew") : " ");
        importButton.setEnabled(allowed);
    }

    /**
     * Font and color of a count line.
     */
    private static void style(JLabel label, Color color) {
        label.setFont(Theme.Fonts.BOLD);
        label.setForeground(color);
    }

    /**
     * A label in a color and font.
     */
    private static JLabel label(String text, Color color, Font font) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(font);
        return label;
    }

    /**
     * @return the file type of CSV files
     */
    private static FileNameExtensionFilter csvFilter() {
        return new FileNameExtensionFilter(Assets.Texts.get("import.csvFiles"), "csv");
    }

    /**
     * @return the file type of Excel workbooks
     */
    private static FileNameExtensionFilter excelFilter() {
        return new FileNameExtensionFilter(Assets.Texts.get("import.excelFiles"), "xlsx");
    }

    /**
     * One number of the file as a tile: the number large in its color, a few words under it, on a soft tint. Its
     * accessible name is the whole sentence, as screen readers read it.
     */
    static final class Tile extends JComponent {

        private final Color color;
        private final Color shadow;
        private int number;
        private String words = "";

        /**
         * @param color  the color of the number
         * @param shadow the color of the hard shadow under the tile
         */
        /** {@code true} on a phone held upright: a smaller tile in the look of the approved phone screen. */
        private boolean phone;

        Tile(Color color, Color shadow) {
            this.color = color;
            this.shadow = shadow;
            setPreferredSize(new Dimension(250, 128));
        }

        /**
         * Gives the tile the look of the approved phone screen: white, an ink frame, a lilac shadow, the number in
         * comic letters and its name under it.
         */
        void setPhone() {
            phone = true;
            setPreferredSize(new Dimension(80, 78 + Keys.PHONE_SHADOW));
        }

        /**
         * @param shown    the number
         * @param caption  the words under it
         * @param sentence the whole sentence, for screen readers
         */
        void show(int shown, String caption, String sentence) {
            number = shown;
            words = caption;
            getAccessibleContext().setAccessibleName(sentence);
            setToolTipText(sentence);
            repaint();
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            if (phone) {
                Keys.paintPhoneCard(g2, w, h);
                String n = String.valueOf(number);
                Font big = Keys.PhoneLook.comic(32f, n, 1);
                g2.setFont(big);
                FontMetrics fm = g2.getFontMetrics();
                float x = (w - fm.stringWidth(n)) / 2f;
                float y = 15 + fm.getAscent() * 0.86f;
                g2.setColor(Keys.PhoneLook.LILAC);
                g2.drawString(n, x + 2, y + 2);
                g2.setColor(Keys.dark() && color.equals(Theme.Brand.INK) ? Keys.text() : shadow);
                g2.drawString(n, x, y);
                Font small = Theme.Fonts.fit(g2, words, Theme.Fonts.baseFont(12, true), w - 14, 9f);
                g2.setFont(small);
                FontMetrics sm = g2.getFontMetrics();
                g2.setColor(Keys.text());
                String shown = Assets.Texts.directional(words);
                g2.drawString(shown, (w - sm.stringWidth(shown)) / 2f, h - Keys.PHONE_SHADOW - 14);
                g2.dispose();
                return;
            }
            java.awt.geom.RoundRectangle2D tile = new java.awt.geom.RoundRectangle2D.Double(2, 2, w - 9, h - 9, 14, 14);
            // A hard shadow in the tile's color, then a white face with an ink frame (F28).
            g2.setColor(shadow);
            g2.fill(new java.awt.geom.RoundRectangle2D.Double(7, 7, w - 9, h - 9, 14, 14));
            g2.setColor(Keys.face());
            g2.fill(tile);
            g2.setColor(Theme.Comic.inkColor());
            g2.setStroke(new BasicStroke(2.5f));
            g2.draw(tile);
            String n = String.valueOf(number);
            g2.setFont(Theme.Fonts.comicFont(56f));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Keys.dark() && color.equals(Theme.Brand.INK) ? Keys.text() : color);
            g2.drawString(n, (w - 7 - fm.stringWidth(n)) / 2f, h * 0.5f);
            Font small = Theme.Fonts.fit(g2, words, Theme.Fonts.baseFont(19, true), w - 24, 10f);
            g2.setFont(small);
            FontMetrics sm = g2.getFontMetrics();
            g2.setColor(Keys.text());
            String shown = Assets.Texts.directional(words);
            g2.drawString(shown, (w - 7 - sm.stringWidth(shown)) / 2f, h * 0.76f);
            g2.dispose();
        }
    }

    /**
     * One way to import, as a card to choose: a round sign, the name and a short line; the chosen card has a blue
     * frame, a soft blue face and a check in its corner.
     */
    static final class ChoiceCard extends JToggleButton {

        private final String sign;
        private final String line;

        ChoiceCard(String sign, String name, String line, boolean chosen) {
            super(name, chosen);
            this.sign = sign;
            this.line = line;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(line);
            getAccessibleContext().setAccessibleDescription(line);
            setPreferredSize(new Dimension(390, 112));
        }

        /** {@code true} on a phone held upright: smaller, one card under the other. */
        private boolean phone;

        /**
         * Makes the card fit a phone held upright: a smaller sign and smaller words.
         */
        void setPhone() {
            phone = true;
            setPreferredSize(new Dimension(100, 86));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            boolean on = isSelected();
            Color blue = new Color(0x2F5BEA);
            int w = getWidth();
            int h = getHeight();
            java.awt.geom.RoundRectangle2D card = new java.awt.geom.RoundRectangle2D.Double(2, 2, w - 5, h - 5, 16, 16);
            g2.setColor(on ? Theme.mix(blue, Keys.face(), 0.10) : Keys.face());
            g2.fill(card);
            g2.setColor(on ? blue : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.35));
            g2.setStroke(new BasicStroke(on ? 3f : 1.8f));
            g2.draw(card);
            // The round sign.
            double d = phone ? 34 : 46;
            double inset = phone ? 12 : 18;
            double cx = ltr ? inset + d / 2 : w - inset - d / 2;
            double cy = h / 2.0;
            g2.setColor(on ? blue : Theme.mix(Theme.Brand.LIGHT_PURPLE, Keys.face(), 0.3));
            g2.fill(new java.awt.geom.Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
            g2.setColor(on ? Color.WHITE : Keys.text());
            g2.setFont(Theme.Fonts.able(Theme.Fonts.baseFont(phone ? 20 : 26, true), sign));
            FontMetrics sm = g2.getFontMetrics();
            g2.drawString(sign, (float) (cx - sm.stringWidth(sign) / 2.0),
                    (float) (cy + (sm.getAscent() - sm.getDescent()) / 2.0));
            // The name and the line.
            double gapAfter = phone ? 10 : 16;
            double room = phone ? 34 : 40;
            double textX = ltr ? inset + d + gapAfter : inset + room;
            double width = w - d - inset - gapAfter - inset - room;
            Font name = Theme.Fonts.fit(g2, getText(), Theme.Fonts.baseFont(phone ? 15 : 18, true), width, 11f);
            g2.setFont(name);
            g2.setColor(Keys.text());
            String shownName = Assets.Texts.directional(getText());
            int nameWidth = g2.getFontMetrics().stringWidth(shownName);
            g2.drawString(shownName, (float) (ltr ? textX : w - inset - d - gapAfter - nameWidth),
                    (float) (cy - (phone ? 16 : 14)));
            int lineSize = phone ? 12 : 13;
            java.util.List<String> lines = wrap(g2, line, Theme.Fonts.baseFont(lineSize, false), width);
            g2.setFont(Theme.Fonts.baseFont(lineSize, false));
            g2.setColor(Theme.textMuted());
            float y = (float) (cy + (phone ? 2 : 6));
            for (String each : lines.subList(0, Math.min(3, lines.size()))) {
                String shown = Assets.Texts.directional(each);
                int lw = g2.getFontMetrics().stringWidth(shown);
                g2.drawString(shown, (float) (ltr ? textX : w - inset - d - gapAfter - lw), y);
                y += phone ? 14 : 16;
            }
            if (on) {
                // The check in the corner.
                double r = phone ? 10 : 13;
                double kx = ltr ? w - 14 - r : 14 + r;
                double ky = (phone ? 10 : 14) + r;
                g2.setColor(blue);
                g2.fill(new java.awt.geom.Ellipse2D.Double(kx - r, ky - r, 2 * r, 2 * r));
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                java.awt.geom.Path2D tick = new java.awt.geom.Path2D.Double();
                tick.moveTo(kx - 6, ky);
                tick.lineTo(kx - 1.5, ky + 5);
                tick.lineTo(kx + 6.5, ky - 5);
                g2.draw(tick);
            }
            g2.dispose();
        }

        /**
         * @return the words cut into lines that fit the width
         */
        private static java.util.List<String> wrap(Graphics2D g2, String text, Font font, double width) {
            FontMetrics fm = g2.getFontMetrics(font);
            java.util.List<String> lines = new java.util.ArrayList<>();
            StringBuilder line = new StringBuilder();
            for (String word : text.split(" ")) {
                String tried = line.isEmpty() ? word : line + " " + word;
                if (fm.stringWidth(tried) > width && !line.isEmpty()) {
                    lines.add(line.toString());
                    line = new StringBuilder(word);
                } else {
                    line = new StringBuilder(tried);
                }
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
            }
            return lines;
        }
    }

    /**
     * One row of the file that cannot be imported: its number in red, then what is wrong, on a soft pink row.
     */
    static final class ProblemRow extends JComponent {

        /** The height of a row. */
        static final int HEIGHT = 46;
        private final String number;
        private final String reason;

        /** {@code true} on a phone held upright: a lower row with smaller words. */
        private boolean phone;

        ProblemRow(String number, String reason) {
            this.number = number;
            this.reason = reason;
            setPreferredSize(new Dimension(780, HEIGHT));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, HEIGHT));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setToolTipText(reason);
        }

        /**
         * Makes the row fit a phone held upright, as in the approved phone screen.
         */
        void setPhone() {
            phone = true;
            setPreferredSize(new Dimension(100, 34));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        }

        @Override
        public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override
                    public javax.accessibility.AccessibleRole getAccessibleRole() {
                        return javax.accessibility.AccessibleRole.LABEL;
                    }
                };
            }
            return accessibleContext;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            boolean ltr = getComponentOrientation().isLeftToRight();
            int w = getWidth();
            int h = getHeight();
            java.awt.geom.RoundRectangle2D row = new java.awt.geom.RoundRectangle2D.Double(1, 1, w - 2, h - 2, 10, 10);
            g2.setColor(Keys.dark() ? Theme.mix(new Color(0xF43F5E), Keys.face(), 0.18) : new Color(0xFFF1F3));
            g2.fill(row);
            g2.setColor(new Color(0xF9A8B8));
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(row);
            int size = phone ? 13 : 17;
            float edge = phone ? 11f : 16f;
            g2.setFont(Theme.Fonts.baseFont(size, true));
            FontMetrics fm = g2.getFontMetrics();
            float base = (h + fm.getAscent() - fm.getDescent()) / 2f;
            int numberWidth = phone ? fm.stringWidth(number) : Math.max(fm.stringWidth(number), 60);
            int between = phone ? 8 : 18;
            g2.setColor(new Color(0xE11D48));
            g2.drawString(number, ltr ? edge : w - edge - fm.stringWidth(number), base);
            Font text = Theme.Fonts.fit(g2, reason, Theme.Fonts.baseFont(size, false),
                    w - numberWidth - between - 2 * edge, 9f);
            g2.setFont(text);
            g2.setColor(Keys.text());
            String shown = Assets.Texts.directional(reason);
            int shownWidth = g2.getFontMetrics().stringWidth(shown);
            g2.drawString(shown, ltr ? edge + numberWidth + between : w - edge - numberWidth - between - shownWidth,
                    base);
            g2.dispose();
        }
    }

    /**
     * The icon of the file being read: an Excel sheet (green, with an X) or a CSV sheet (grey, with lines).
     */
    static final class FileIcon implements Icon {

        private final boolean excel;
        private final double size;

        FileIcon(boolean excel) {
            this(excel, 1);
        }

        /**
         * @param excel {@code true} for an Excel sheet, {@code false} for a CSV sheet
         * @param size  how large, 1 for the normal size
         */
        FileIcon(boolean excel, double size) {
            this.excel = excel;
            this.size = size;
        }

        @Override
        public void paintIcon(Component c, Graphics g, int left, int top) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(left, top);
            g2.scale(size, size);
            int x = 0;
            int y = 0;
            java.awt.geom.Path2D sheet = new java.awt.geom.Path2D.Double();
            sheet.moveTo(x + 2, y + 1);
            sheet.lineTo(x + 18, y + 1);
            sheet.lineTo(x + 25, y + 8);
            sheet.lineTo(x + 25, y + 31);
            sheet.lineTo(x + 2, y + 31);
            sheet.closePath();
            g2.setColor(excel ? new Color(0x1D9A50) : new Color(0xD7DCE6));
            g2.fill(sheet);
            g2.setColor(Theme.Brand.INK);
            g2.setStroke(new BasicStroke(1.6f));
            g2.draw(sheet);
            g2.drawLine(x + 18, y + 1, x + 18, y + 8);
            g2.drawLine(x + 18, y + 8, x + 25, y + 8);
            if (excel) {
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g2.drawLine(x + 8, y + 13, x + 19, y + 26);
                g2.drawLine(x + 19, y + 13, x + 8, y + 26);
            } else {
                g2.setColor(new Color(0x6B7280));
                for (int line = 0; line < 4; line++) {
                    g2.fillRect(x + 6, y + 12 + line * 5, 15, 2);
                }
            }
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return (int) Math.ceil(27 * size);
        }

        @Override
        public int getIconHeight() {
            return (int) Math.ceil(33 * size);
        }
    }
}
