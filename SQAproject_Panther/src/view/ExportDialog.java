package view;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.Optional;

/**
 * The export window of Question Management, in the design of the import window: the title on its ribbon, the name of
 * the file with its icon and how many questions it will hold, the number of questions of each level as tiles, and the
 * format to save in as two cards to choose from, an Excel workbook or a CSV file. EXPORT then asks where to save.
 * The window only shows what the controller gives it.
 */
public final class ExportDialog extends JDialog {

    /** The two formats, as cards: the chosen one has a blue frame and a soft blue face. */
    private final ImportDialog.ChoiceCard excel = new ImportDialog.ChoiceCard("X", Assets.Texts.get("export.excel"),
            Assets.Texts.get("export.excelNote"), true);
    private final ImportDialog.ChoiceCard csv = new ImportDialog.ChoiceCard("C", Assets.Texts.get("export.csv"),
            Assets.Texts.get("export.csvNote"), false);
    private final JLabel file = new JLabel();
    /** {@code true} for Excel, {@code false} for CSV, or {@code null} while nothing was confirmed. */
    private Boolean chosen;

    /**
     * @param owner  the admin window
     * @param easy   how many Easy questions the bank has
     * @param medium how many Medium questions
     * @param hard   how many Hard questions
     */
    private ExportDialog(Window owner, int easy, int medium, int hard) {
        super(owner, Assets.Texts.get("export.title"), ModalityType.APPLICATION_MODAL);
        setUndecorated(true);
        int total = easy + medium + hard;
        Keys.StripedCard content = new Keys.StripedCard(new GridBagLayout(), true, false, new Insets(18, 44, 30, 44));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(4, 0, 4, 0);
        AchievementsPage.Ribbon ribbon = new AchievementsPage.Ribbon(Assets.Texts.get("export.title")
                .toUpperCase(java.util.Locale.ROOT), new Color(0x2F5BEA), new Color(0x38BDF8));
        ribbon.setPreferredSize(new Dimension(420, 64));
        content.add(ribbon, c);
        // The file: its icon, its name and how many questions it will hold.
        file.setFont(Theme.Fonts.baseFont(21, true));
        file.setForeground(Theme.text());
        file.setIconTextGap(10);
        JLabel count = new JLabel(Assets.Texts.get("export.count", total));
        count.setFont(Theme.Fonts.baseFont(16, false));
        count.setForeground(Theme.textMuted());
        JPanel fileRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 0));
        fileRow.setOpaque(false);
        fileRow.add(file);
        fileRow.add(count);
        c.gridy++;
        c.insets = new Insets(14, 0, 6, 0);
        content.add(fileRow, c);
        // The three levels, side by side.
        JPanel tiles = new JPanel(new GridLayout(1, 3, 26, 0));
        tiles.setOpaque(false);
        Object[][] levels = {{easy, "level.EASY", new Color(0x16A34A), new Color(0x22C55E)},
                {medium, "level.MEDIUM", new Color(0xC28A00), new Color(0xFFD23F)},
                {hard, "level.HARD", new Color(0xE11D48), new Color(0xF43F5E)}};
        for (Object[] level : levels) {
            ImportDialog.Tile tile = new ImportDialog.Tile((Color) level[2], (Color) level[3]);
            String name = Assets.Texts.get((String) level[1]);
            tile.show((Integer) level[0], name, name + ": " + level[0]);
            tiles.add(tile);
        }
        c.gridy++;
        c.insets = new Insets(18, 0, 22, 0);
        content.add(tiles, c);
        // The format, as two cards.
        c.gridy++;
        c.insets = new Insets(0, 0, 10, 0);
        JLabel saveAs = new JLabel(Assets.Texts.get("export.saveAs").toUpperCase(java.util.Locale.ROOT));
        saveAs.setFont(Theme.Fonts.comicFont(26f));
        saveAs.setForeground(new Color(0x2F5BEA));
        content.add(saveAs, c);
        excel.setPicture(new ImportDialog.FileIcon(true, 1.5));
        csv.setPicture(new ImportDialog.FileIcon(false, 1.5));
        ButtonGroup group = new ButtonGroup();
        JPanel choices = new JPanel(new GridLayout(1, 2, 22, 0));
        choices.setOpaque(false);
        for (ImportDialog.ChoiceCard card : List.of(excel, csv)) {
            group.add(card);
            card.addActionListener(e -> showFile());
            choices.add(card);
        }
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        content.add(choices, c);
        JLabel note = new JLabel(Assets.Texts.get("export.note"));
        note.setFont(Theme.Fonts.baseFont(15, false));
        note.setForeground(Theme.textMuted());
        c.gridy++;
        c.insets = new Insets(4, 0, 8, 0);
        content.add(note, c);
        // Cancel and Export.
        Keys.Push cancel = new Keys.Push(Assets.Texts.get("common.cancel").toUpperCase(java.util.Locale.ROOT),
                Color.WHITE, Color.WHITE, new Color(0xD9D3F0), 25f);
        cancel.setLetterColor(Theme.Comic.inkColor());
        cancel.addActionListener(e -> dispose());
        Keys.Push export = new Keys.Push(Assets.Texts.get("export.do", total).toUpperCase(java.util.Locale.ROOT),
                new Color(0x16A34A), new Color(0x34D399), new Color(0x0F7A35), 25f);
        export.addActionListener(e -> {
            chosen = excel.isSelected();
            dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 18, 0));
        buttons.setOpaque(false);
        buttons.add(cancel);
        buttons.add(export);
        c.gridy++;
        c.insets = new Insets(18, 0, 0, 0);
        content.add(buttons, c);
        showFile();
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
        setMinimumSize(new Dimension(Math.max(560, getWidth()), getHeight()));
        Widgets.ScreenFit.placeOver(this, owner);
    }

    /**
     * Shows the name of the file in the chosen format, with its icon.
     */
    private void showFile() {
        boolean xlsx = excel.isSelected();
        file.setText(ImportDialog.withExtension(Assets.Texts.get("export.defaultName"), xlsx ? "xlsx" : "csv"));
        file.setIcon(new ImportDialog.FileIcon(xlsx, 1.3));
    }

    /**
     * Shows the export window over the admin screen, which is dimmed meanwhile.
     *
     * @param parent a component of the admin screen
     * @param easy   how many Easy questions the bank has
     * @param medium how many Medium questions
     * @param hard   how many Hard questions
     * @return {@code true} to save as an Excel workbook, {@code false} as a CSV file, or empty if cancelled
     */
    public static Optional<Boolean> show(Component parent, int easy, int medium, int hard) {
        ExportDialog dialog = new ExportDialog(Widgets.ScreenFit.windowOf(parent), easy, medium, hard);
        ImportDialog.showDimmed(parent, dialog);
        return Optional.ofNullable(dialog.chosen);
    }
}
