package view;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * The message card of ADDED!, EXPORTED! and the game history's messages: over the screen, which is dimmed, a card
 * with our message panther, a light green comic title, a line and the red close circle.
 */
final class MessageCard {

    /**
     * Only a static helper; no objects of this class are created.
     */
    private MessageCard() {
    }

    /**
     * Shows a message card over a screen: the panther, a light green comic title, a line and maybe a small line under
     * it, and the red close circle. It stays until it is closed with the circle, a click or Escape, or until the screen
     * is left.
     *
     * @param owner     the screen the card is shown over
     * @param titleText the comic title
     * @param line      the line under it
     * @param smallLine a small grey line under that, or {@code null}
     * @param onClose   runs when the card closes
     */
    static void show(JComponent owner, String titleText, String line, String smallLine, Runnable onClose) {
        show(owner, "images/panthers/message.png", titleText, line, smallLine, onClose);
    }

    /**
     * Shows a message card with a picture of its own in the place of the message panther, e.g. the green panther of
     * a new profile.
     *
     * @param owner     the screen the card is shown over
     * @param picture   the picture of the card, a path among the pictures of the game
     * @param titleText the comic title
     * @param line      the line under it
     * @param smallLine a small grey line under that, or {@code null}
     * @param onClose   runs when the card closes
     */
    static void show(JComponent owner, String picture, String titleText, String line, String smallLine,
                     Runnable onClose) {
        show(owner, picture, titleText, line, smallLine, onClose, null, null, null);
    }

    /**
     * Shows a card that asks something: beside the close circle it has two keys, one that does what the card
     * offers and one that leaves it for later. Either key closes the card.
     *
     * @param owner     a component of the screen the card stands over
     * @param picture   the picture of the panther on the card
     * @param titleText the title
     * @param line      what the card says
     * @param smallLine a smaller line under it, or {@code null}
     * @param onClose   runs when the card closes, or {@code null}
     * @param doText    the words of the key that does it, or {@code null} for a card with no keys
     * @param onDo      runs when that key is pressed
     * @param laterText the words of the key that leaves it for later
     * @return closes the card; it does nothing once the card is closed
     */
    static Runnable show(JComponent owner, String picture, String titleText, String line, String smallLine,
                         Runnable onClose, String doText, Runnable onDo, String laterText) {
        JRootPane root = owner.getRootPane();
        if (root == null) {
            return () -> { };
        }
        JPanel shade = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                g.setColor(new Color(10, 8, 30, 110));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
        };
        shade.setOpaque(false);
        JPanel card = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.Comic.inkColor());
                g2.fillRoundRect(6, 6, getWidth() - 6, getHeight() - 6, 22, 22);
                g2.setPaint(new GradientPaint(0, 0, Keys.face(), getWidth(), getHeight(),
                        Theme.mix(Theme.Brand.CYAN, Keys.face(), 0.14)));
                g2.fillRoundRect(0, 0, getWidth() - 6, getHeight() - 6, 22, 22);
                g2.setColor(Theme.Comic.inkColor());
                g2.setStroke(new BasicStroke(3f));
                g2.drawRoundRect(1, 1, getWidth() - 8, getHeight() - 8, 22, 22);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(BorderFactory.createEmptyBorder(24, 28, 30, 30));
        GridBagConstraints c = new GridBagConstraints();
        JComponent panther = new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                // The message panther (F28): our panther giving a thumbs up; the blue round panther if the picture
                // cannot be read.
                double size = Math.min(getWidth(), getHeight());
                java.awt.image.BufferedImage shown = Assets.Images.get(picture);
                if (shown == null) {
                    Theme.Panther.paintAvatar(g2, getWidth() / 2.0, getHeight() / 2.0, size * 0.92, Theme.Brand.BLUE,
                            0.6);
                } else {
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g2.drawImage(shown, (int) Math.round((getWidth() - size) / 2),
                            (int) Math.round((getHeight() - size) / 2), (int) Math.round(size), (int) Math.round(size),
                            null);
                }
                g2.dispose();
            }
        };
        panther.setPreferredSize(new Dimension(148, 148));
        c.gridx = 0;
        c.gridy = 0;
        c.gridheight = 3;
        c.insets = new Insets(0, 0, 0, 24);
        card.add(panther, c);
        Decor.ComicWord title = new Decor.ComicWord(titleText, 56f, AdminHomePanel.ADDED_GREEN);
        c.gridx = 1;
        c.gridheight = 1;
        c.anchor = GridBagConstraints.LINE_START;
        c.insets = new Insets(0, 0, 12, 0);
        card.add(title, c);
        Widgets.Paragraph text = new Widgets.Paragraph(line, Theme.Fonts.baseFont(20, true), Theme.text(), 430);
        c.gridy = 1;
        c.insets = new Insets(0, 0, 0, 0);
        card.add(text, c);
        if (smallLine != null) {
            JLabel problems = new JLabel(smallLine);
            problems.setFont(Theme.Fonts.baseFont(16, false));
            problems.setForeground(Theme.textMuted());
            c.gridy = 2;
            c.insets = new Insets(4, 0, 0, 0);
            card.add(problems, c);
        }
        Widgets.Button doKey = doText == null ? null : PlayerParts.key(doText, new Color(0x16A34A),
                new Color(0x34D399), 16f);
        Widgets.Button laterKey = doText == null ? null : PlayerParts.key(laterText, new Color(0x64748B),
                new Color(0x94A3B8), 16f);
        if (doKey != null) {
            doKey.setName("cardDo");
            laterKey.setName("cardLater");
            JPanel keys = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 10, 0));
            keys.setOpaque(false);
            keys.add(doKey);
            keys.add(laterKey);
            c.gridy = 3;
            c.insets = new Insets(16, 0, 0, 0);
            card.add(keys, c);
        }
        // The red close circle in the corner (F28).
        JButton close = new Decor.RedClose(38);
        GridBagConstraints corner = new GridBagConstraints();
        corner.gridx = 2;
        corner.gridy = 0;
        corner.anchor = GridBagConstraints.FIRST_LINE_END;
        corner.insets = new Insets(0, 14, 0, 0);
        card.add(close, corner);
        shade.add(card);
        Component before = root.getGlassPane();
        java.awt.event.HierarchyListener[] leaving = new java.awt.event.HierarchyListener[1];
        Runnable closeIt = () -> {
            owner.removeHierarchyListener(leaving[0]);
            if (onClose != null) {
                onClose.run();
            }
            if (root.getGlassPane() == shade) {
                shade.setVisible(false);
                root.setGlassPane(before);
                before.setVisible(false);
                root.repaint();
            }
        };
        // The card closes by itself when Question Management is left.
        leaving[0] = e -> {
            if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0 && !owner.isShowing()) {
                closeIt.run();
            }
        };
        owner.addHierarchyListener(leaving[0]);
        close.addActionListener(e -> closeIt.run());
        if (doKey != null) {
            doKey.addActionListener(e -> {
                closeIt.run();
                if (onDo != null) {
                    onDo.run();
                }
            });
            laterKey.addActionListener(e -> closeIt.run());
        }
        shade.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                closeIt.run();
            }
        });
        shade.registerKeyboardAction(e -> closeIt.run(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        Assets.Texts.applyOrientation(shade);
        root.setGlassPane(shade);
        shade.setVisible(true);
        close.requestFocusInWindow();
        return closeIt;
    }
}
