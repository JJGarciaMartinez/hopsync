package hopsync.desktop.screens.sheets;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.util.UIScale;
import hopsync.core.manifest.ConfigRoot;
import hopsync.core.pack.ConfigMode;
import hopsync.desktop.i18n.Messages;
import hopsync.desktop.kit.ButtonStyle;
import hopsync.desktop.kit.Fonts;
import hopsync.desktop.kit.Icons;
import hopsync.desktop.kit.Palette;
import hopsync.desktop.screens.FileChoosers;
import hopsync.desktop.screens.pack.PlanSummary;
import hopsync.desktop.store.Sheet;
import hopsync.desktop.store.UiAction;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.BoxLayout;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.Locale;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * "Agregar configs" for a pack the player created: the files and folders found in the pack's game folder (the
 * top-level entries of {@code config/} and the few files of the game folder HopSync allows), more picked from the
 * computer, each with how it is installed once ticked. Nothing leaves the game folder: the picked ones are copied
 * into the pack.
 */
public final class AddConfigsView extends JPanel implements SheetParts.SheetView {
    private static final int LIST_HEIGHT = 80;
    private static final int MODE_WIDTH = 170;
    private static final int ROW_ARC = 12;

    private final Consumer<UiAction> dispatch;
    private final JLabel title = SheetParts.title("");
    private final JLabel intro = new JLabel();
    private final JPanel body = new TrackingColumn();
    private final JPanel bottom = new JPanel(new BorderLayout());
    private final JTextField search = new JTextField();
    private Sheet.AddConfigs shown;
    private boolean rendering;

    public AddConfigsView(Consumer<UiAction> dispatch) {
        super(new BorderLayout(0, UIScale.scale(16)));
        this.dispatch = dispatch;
        setOpaque(false);
        bottom.setOpaque(false);
        intro.setForeground(Palette.textSecondary());

        JPanel header = SheetParts.column();
        SheetParts.stack(header, 0, title);
        SheetParts.stack(header, 6, intro);
        search.putClientProperty(FlatClientProperties.PLACEHOLDER_TEXT, Messages.get("addConfigs.search"));
        search.putClientProperty(FlatClientProperties.TEXT_FIELD_LEADING_ICON,
            Icons.get(Icons.Glyph.SEARCH, 14, Palette.textFaint()));
        search.getAccessibleContext().setAccessibleName(Messages.get("addConfigs.search"));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refreshList(); }
            @Override public void removeUpdate(DocumentEvent e) { refreshList(); }
            @Override public void changedUpdate(DocumentEvent e) { refreshList(); }
        });
        SheetParts.stack(header, 14, search);
        JScrollPane scroll = new JScrollPane(body, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setPreferredSize(new Dimension(UIScale.scale(SheetParts.CONTENT_WIDTH), UIScale.scale(LIST_HEIGHT)));
        add(header, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
    }

    public void render(Sheet.AddConfigs sheet, String packName) {
        if (sheet.equals(shown)) return;
        rendering = true;
        try {
            shown = sheet;
            title.setText(Messages.get("addConfigs.title", packName));
            intro.setText(SheetParts.wrap(Messages.get("addConfigs.intro"), SheetParts.CONTENT_WIDTH));
            fillList(sheet);
            bottom.removeAll();
            JButton cancel = SheetParts.button("sheet.cancel", ButtonStyle.SECONDARY, dispatch, new UiAction.CloseSheet());
            JButton pick = new JButton(Messages.get("addConfigs.pick"));
            ButtonStyle.apply(pick, ButtonStyle.SECONDARY);
            pick.setIcon(Icons.get(Icons.Glyph.FILE));
            pick.setEnabled(!sheet.saving());
            pick.addActionListener(e -> {
                List<Path> paths = FileChoosers.chooseConfigs(this);
                if (!paths.isEmpty()) dispatch.accept(new UiAction.ConfigPathsPicked(sheet.packId(), paths));
            });
            int count = sheet.picked().size();
            JButton add = new JButton(count == 0 ? Messages.get("addConfigs.add") : Messages.get("addConfigs.addCount", count));
            ButtonStyle.apply(add, ButtonStyle.PRIMARY);
            add.addActionListener(e -> dispatch.accept(new UiAction.ConfirmAddConfigs(sheet.packId())));
            add.setEnabled(sheet.canAdd());
            // One row at any width: "pick from the computer" on the left, the decision on the right
            JPanel left = new JPanel(new BorderLayout());
            left.setOpaque(false);
            left.add(pick, BorderLayout.WEST);
            JPanel footer = new JPanel(new BorderLayout());
            footer.setOpaque(false);
            footer.add(left, BorderLayout.WEST);
            footer.add(SheetParts.footer(cancel, add), BorderLayout.EAST);
            bottom.add(footer, BorderLayout.CENTER);
            revalidate();
            repaint();
        } finally {
            rendering = false;
        }
    }

    /** Forgets the last sheet, so opening it again starts from its own state. */
    public void reset() {
        shown = null;
        search.setText("");
    }

    private void refreshList() {
        if (shown == null || rendering) return;
        rendering = true;
        try {
            fillList(shown);
        } finally {
            rendering = false;
        }
    }

    private void fillList(Sheet.AddConfigs sheet) {
        body.removeAll();
        String query = search.getText().trim().toLowerCase(Locale.ROOT);
        List<Sheet.AddConfigs.Candidate> matching = sheet.candidates().stream()
            .filter(c -> c.name().toLowerCase(Locale.ROOT).contains(query)).toList();
        if (sheet.scanning() && sheet.candidates().isEmpty()) {
            SheetParts.stack(body, 0, SheetParts.hint(Messages.get("addConfigs.scanning")));
        } else if (sheet.candidates().isEmpty()) {
            SheetParts.stack(body, 0, SheetParts.hint(Messages.get("addConfigs.none")));
        } else if (matching.isEmpty()) {
            SheetParts.stack(body, 0, SheetParts.hint(Messages.get("addConfigs.noMatch", search.getText().trim())));
        }
        List<Sheet.AddConfigs.Candidate> picked = matching.stream().filter(Sheet.AddConfigs.Candidate::picked).toList();
        List<Sheet.AddConfigs.Candidate> available = matching.stream().filter(c -> !c.picked()).toList();
        addGroup("addConfigs.group.picked", picked, sheet.saving());
        addGroup("addConfigs.group.available", available, sheet.saving());
        if (sheet.error() != null) {
            SheetParts.stack(body, 12, SheetParts.notice(Messages.get("addConfigs.failed",
                Messages.failure(sheet.error())), Palette.error()));
        }
        body.revalidate();
        body.repaint();
    }

    private void addGroup(String key, List<Sheet.AddConfigs.Candidate> group, boolean saving) {
        if (group.isEmpty()) return;
        JLabel heading = new JLabel(Messages.get(key, group.size()).toUpperCase(Locale.ROOT));
        heading.setForeground(Palette.textFaint());
        heading.putClientProperty(FlatClientProperties.STYLE, "font: -2 semibold");
        SheetParts.stack(body, body.getComponentCount() == 0 ? 0 : 14, heading);
        for (Sheet.AddConfigs.Candidate candidate : group) {
            SheetParts.stack(body, 6, row(candidate, saving));
        }
    }

    /** A card: the tick, what it is, its size, and how it is installed in a column that keeps the row's height. */
    private JPanel row(Sheet.AddConfigs.Candidate candidate, boolean saving) {
        boolean on = candidate.picked();
        JCheckBox box = new JCheckBox("", on);
        box.setOpaque(false);
        box.setEnabled(!saving);
        box.getAccessibleContext().setAccessibleName(candidate.name());
        box.addActionListener(e -> {
            if (!rendering) dispatch.accept(new UiAction.ToggleConfigCandidate(candidate.key()));
        });
        JLabel kind = new JLabel(Icons.get(candidate.folder() ? Icons.Glyph.FOLDER : Icons.Glyph.FILE, 16,
            Palette.textSecondary()));
        JLabel name = new JLabel(candidate.folder() ? candidate.name() + "/" : candidate.name());
        name.setFont(new Font(Fonts.MONO_FAMILY, Font.PLAIN, name.getFont().getSize() - 1));
        name.setMinimumSize(new Dimension(0, 0));
        String where = candidate.root() == ConfigRoot.GAME ? Messages.get("mods.configs.gameFolder") + " · " : "";
        JLabel detail = new JLabel(where + (candidate.folder()
            ? Messages.get("offers.detail.files", candidate.files(), PlanSummary.formatBytes(candidate.bytes()))
            : PlanSummary.formatBytes(candidate.bytes())));
        detail.setForeground(Palette.textSecondary());

        JPanel mode = new JPanel(new BorderLayout());
        mode.setOpaque(false);
        mode.setPreferredSize(new Dimension(UIScale.scale(MODE_WIDTH), UIScale.scale(32)));
        if (on) mode.add(modePicker(candidate), BorderLayout.CENTER);

        JPanel row = new JPanel(new GridBagLayout()) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int arc = UIScale.scale(ROW_ARC);
                g2.setColor(on ? Palette.raised() : Palette.well());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
                g2.setColor(on ? Palette.action() : Palette.line());
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, arc, arc);
                g2.dispose();
            }

            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));
        int gap = UIScale.scale(10);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.anchor = GridBagConstraints.CENTER;
        c.insets = new Insets(0, 0, 0, gap);
        row.add(box, c);
        row.add(kind, c);
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        row.add(name, c);
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        row.add(detail, c);
        c.insets = new Insets(0, 0, 0, 0);
        row.add(mode, c);
        return row;
    }

    /** A game file is always optional: only the label shows. */
    private JComponent modePicker(Sheet.AddConfigs.Candidate candidate) {
        if (candidate.root() == ConfigRoot.GAME) {
            JLabel fixed = new JLabel(Messages.get("mods.configs.mode.optional"));
            fixed.setForeground(Palette.update());
            return fixed;
        }
        JComboBox<ConfigMode> modes = new JComboBox<>(ConfigMode.values());
        modes.setSelectedItem(candidate.mode());
        modes.setRenderer(new DefaultListCellRenderer() {
            @Override
            public java.awt.Component getListCellRendererComponent(javax.swing.JList<?> list, Object value, int index,
                                                                   boolean selected, boolean focus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focus);
                label.setText(Messages.get(switch ((ConfigMode) value) {
                    case IF_MISSING -> "mods.configs.mode.ifMissing";
                    case ALWAYS -> "mods.configs.mode.always";
                    case OPTIONAL -> "mods.configs.mode.optional";
                }));
                return label;
            }
        });
        modes.getAccessibleContext().setAccessibleName(Messages.get("addConfigs.mode", candidate.name()));
        modes.addActionListener(e -> {
            if (!rendering && modes.getSelectedItem() != candidate.mode()) {
                dispatch.accept(new UiAction.SetCandidateMode(candidate.key(), (ConfigMode) modes.getSelectedItem()));
            }
        });
        return modes;
    }

    @Override
    public JComponent footer() {
        return bottom;
    }

    /** A column that is as wide as the scroll pane showing it, so long rows shrink instead of scrolling sideways. */
    private static final class TrackingColumn extends JPanel implements Scrollable {
        TrackingColumn() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return UIScale.scale(16);
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return visible.height;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
