package dev.aether.launcher;

import javax.imageio.ImageIO;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSliderUI;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Image;
import java.awt.Insets;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Aether Launcher: a premium Minecraft launcher with modern UI and vertical navigation. */
public final class LauncherApp {

    /* ── palette ─────────────────────────────────────────────────────────── */
    private static final Color BG = new Color(0x061528);
    private static final Color CARD = new Color(0xC10A2138, true);
    private static final Color CARD_HI = new Color(0xE0122D4A, true);
    private static final Color BORDER = new Color(0x3C5C7A);
    private static final Color FIELD = new Color(0xD00A1A2C, true);
    private static final Color TEXT = new Color(0xF1F6FC);
    private static final Color MUTED = new Color(0xAFC1D5);
    private static final Color DIM = new Color(0x7892AE);
    /** Aether's glacial blue accent, sampled from the supplied launcher references. */
    private static final Color ACCENT = new Color(0x087AC4);
    private static final Color ACCENT_DEEP = new Color(0x07528A);
    /** Status indicators - teal for OK, coral for error, amber for warning. */
    private static final Color STATUS_OK = new Color(0x35CF83);
    private static final Color STATUS_ERROR = new Color(0xED6672);
    private static final Color STATUS_WARNING = new Color(0xF0B45D);
    /** Convenience aliases used across the UI. */
    private static final Color OK = STATUS_OK;
    private static final Color RED = STATUS_ERROR;
    private static final Color ORANGE = STATUS_WARNING;
    private static final String VERSION = "2.1.0";

    private static final int HEADER = 78;
    private static final int FOOTER = 0;
    private static final int WINDOW_WIDTH = 1105;
    private static final int WINDOW_HEIGHT = 694;

    private final Path gameDir;
    private final LauncherConfig config;
    private final GameInstall install;
    private final GameProcess game = new GameProcess();
    private final ServerStore servers;

    private JFrame frame;
    private final CardLayout cards = new CardLayout();
    private final JPanel pageHost = new JPanel(cards);
    private final Map<String, NavLink> navButtons = new LinkedHashMap<>();

    private JComboBox<JavaHomes.Java> javaCombo;
    private JSlider memory;
    private JLabel memoryValue;
    private JTextField memoryField;
    private JTextField widthField;
    private JTextField heightField;
    private JTextField usernameField;
    private JTextField jvmArgsField;
    private ToggleSwitch safeMode;
    private JComboBox<String> rendererMode;
    private GlowButton playButton;
    private RoundedButton stopButton;
    private JLabel homeStatus;
    private JLabel statusLabel;
    private JLabel statusDot;
    private JLabel accountName;
    private JLabel accountChipName;
    private JTextArea logArea;
    private JPanel serverList;
    private JTextField serverAddress;
    private JLabel serverSubtitle;
    private JPanel advancedRows;
    private JLabel javaSummary;
    private JLabel modsSummary;
    private JLabel currentVersionLabel;

    private Point dragOffset;
    private BufferedImage launcherBackdrop;

    private LauncherApp(Path gameDir) {
        this.gameDir = gameDir;
        this.config = LauncherConfig.load(gameDir.resolve(LauncherConfig.FILE_NAME));
        this.install = new GameInstall(gameDir);
        this.servers = new ServerStore(gameDir);
    }

    public static void main(String[] args) throws Exception {
        Path gameDir = resolveGameDir(args);
        if (hasFlag(args, "--selftest")) {
            selfTest(gameDir);
            return;
        }
        if (hasFlag(args, "--launch")) {
            launchFromCommandLine(gameDir);
            return;
        }
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        SwingUtilities.invokeLater(() -> {
            LauncherApp app = new LauncherApp(gameDir);
            app.build(true);
        });
    }

    /* ── start-up helpers ────────────────────────────────────────────────── */

    private static Path resolveGameDir(String[] args) throws Exception {
        String given = valueOf(args, "--game-dir");
        if (given != null) {
            return Paths.get(given).toAbsolutePath().normalize();
        }
        try {
            Path location = Paths.get(LauncherApp.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path parent = Files.isRegularFile(location) ? location.getParent() : location;
            if (parent != null && Files.isDirectory(parent.resolve("lib"))) {
                return parent.toAbsolutePath().normalize();
            }
        } catch (Exception ignored) {
            // Fall through to the working directory.
        }
        return Paths.get("").toAbsolutePath().normalize();
    }

    private static String valueOf(String[] args, String flag) {
        for (int i = 0; i < args.length - 1; i++) {
            if (flag.equals(args[i])) {
                return args[i + 1];
            }
        }
        return null;
    }

    private static boolean hasFlag(String[] args, String flag) {
        for (String arg : args) {
            if (flag.equals(arg)) {
                return true;
            }
        }
        return false;
    }

    private static void selfTest(Path gameDir) {
        System.out.println("Aether Launcher " + VERSION);
        System.out.println("game dir   : " + gameDir);
        GameInstall install = new GameInstall(gameDir);
        List<String> problems = install.problems();
        System.out.println("problems   : " + (problems.isEmpty() ? "none" : problems));
        System.out.println("warnings   : " + (install.warnings().isEmpty() ? "none" : install.warnings()));
        System.out.println("mods       : " + install.modCount() + " (aether jar: " + install.aetherMod() + ")");
        List<JavaHomes.Java> runtimes = JavaHomes.detect();
        System.out.println("runtimes   : " + runtimes.size());
        for (JavaHomes.Java runtime : runtimes) {
            System.out.println("  - " + runtime.label() + "  @ " + runtime.home);
        }
        JavaHomes.Java java = JavaHomes.best(runtimes, 21);
        if (java == null) {
            System.out.println("result     : FAIL (no Java 17+ runtime found)");
            System.exit(2);
        }
        LauncherConfig config = LauncherConfig.load(gameDir.resolve(LauncherConfig.FILE_NAME));
        List<String> command = GameProcess.command(java.executable(), gameDir, config.heapMb,
            config.width, config.height, config.username, config.safeMode, config.renderer,
            GameProcess.splitArguments(config.extraJvm), GameProcess.splitArguments(config.extraGame));
        System.out.println("command    : " + GameProcess.redactedCommand(command));
        System.out.println("result     : " + (problems.isEmpty() ? "OK" : "FAIL"));
        System.exit(problems.isEmpty() ? 0 : 1);
    }

    /** Starts a session through the same command builder the launch button uses, without the window. */
    private static void launchFromCommandLine(Path gameDir) throws Exception {
        LauncherConfig config = LauncherConfig.load(gameDir.resolve(LauncherConfig.FILE_NAME));
        int minimumJava = "vulkan".equals(config.renderer) ? 25 : 17;
        JavaHomes.Java java = JavaHomes.best(JavaHomes.detect(), minimumJava);
        if (java == null || java.major < minimumJava) {
            System.out.println("[launcher] no Java " + minimumJava + "+ runtime found");
            System.exit(2);
        }
        new GameInstall(gameDir).selectRenderer(config.renderer);
        List<String> command = GameProcess.command(java.executable(), gameDir, config.heapMb,
            config.width, config.height, config.username, config.safeMode, config.renderer,
            GameProcess.splitArguments(config.extraJvm), GameProcess.splitArguments(config.extraGame));
        System.out.println("[launcher] Aether Launcher " + VERSION + " — " + gameDir);
        System.out.println("[launcher] launching: " + GameProcess.redactedCommand(command));
        GameProcess game = new GameProcess();
        game.start(command, gameDir, new GameProcess.Listener() {
            @Override
            public void line(String line) {
                System.out.println(line);
            }

            @Override
            public void exited(int code) {
                System.out.println("[launcher] game exited with code " + code);
            }
        });
        while (game.running()) {
            Thread.sleep(250);
        }
        System.out.println("[launcher] session finished");
        System.exit(0);
    }

    /* ── window ──────────────────────────────────────────────────────────── */

    private void build(boolean visible) {
        frame = new JFrame("Aether Launcher");
        frame.setUndecorated(true);
        frame.setBackground(BG);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.setMinimumSize(new Dimension(900, 600));

        JPanel root = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                if (launcherBackdrop == null) launcherBackdrop = loadBackdrop();
                if (launcherBackdrop != null) {
                    double scale = Math.max(getWidth() / (double) launcherBackdrop.getWidth(), getHeight() / (double) launcherBackdrop.getHeight());
                    int w = (int) Math.ceil(launcherBackdrop.getWidth() * scale);
                    int h = (int) Math.ceil(launcherBackdrop.getHeight() * scale);
                    g.drawImage(launcherBackdrop, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
                    g.setColor(new Color(2, 12, 28, 74));
                    g.fillRect(0, 0, getWidth(), getHeight());
                } else {
                    g.setPaint(new GradientPaint(0, 0, new Color(0x0C2947), 0, getHeight(), BG));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                g.dispose();
            }
        };
        root.setBackground(BG);
        root.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        root.add(buildHeader(), BorderLayout.NORTH);

        JPanel centre = new JPanel(new BorderLayout());
        centre.setOpaque(false);
        centre.setBorder(BorderFactory.createEmptyBorder(0, 30, 12, 30));
        pageHost.setOpaque(false);
        pageHost.add(buildHomePage(), "home");
        pageHost.add(buildServersPage(), "servers");
        pageHost.add(buildSettingsPage(), "settings");
        pageHost.add(buildAboutPage(), "about");
        pageHost.add(buildLogsPage(), "logs");
        centre.add(pageHost, BorderLayout.CENTER);
        root.add(centre, BorderLayout.CENTER);

        frame.setContentPane(root);
        frame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        frame.setLocationRelativeTo(null);
        setIcon(frame);

        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                shutdown();
            }
        });

        refreshInstallState();
        refreshServers();
        appendLog("[launcher] Aether Launcher " + VERSION + " — " + gameDir);
        showPage("home");
        if (visible) {
            frame.setVisible(true);
        } else {
            frame.pack();
            frame.setSize(WINDOW_WIDTH, WINDOW_HEIGHT);
        }
    }

    private void shutdown() {
        captureSettings();
        config.save(gameDir.resolve(LauncherConfig.FILE_NAME));
        game.stop();
        frame.dispose();
        System.exit(0);
    }

    /* ── header ──────────────────────────────────────────────────────────── */

    private JPanel buildHeader() {
        JPanel bar = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setColor(new Color(4, 15, 30, 224));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(28, 83, 126, 130));
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
                g.dispose();
            }
        };
        bar.setPreferredSize(new Dimension(10, HEADER));
        bar.setMinimumSize(new Dimension(10, HEADER));
        bar.setMaximumSize(new Dimension(32767, HEADER));
        bar.setBorder(BorderFactory.createEmptyBorder(8, 32, 8, 24));

        JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 9, 0));
        brand.setOpaque(false);
        brand.setBorder(BorderFactory.createEmptyBorder(11, 0, 0, 0));
        JLabel logoMark = new JLabel();
        ImageIcon logoIcon = loadLogo(42);
        if (logoIcon != null) logoMark.setIcon(logoIcon);
        brand.add(logoMark);
        JLabel brandName = label("Aether", TEXT, Font.BOLD, 21);
        brand.add(brandName);

        JPanel nav = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 4));
        nav.setOpaque(false);
        navLink("home", "⌂   Home");
        navLink("servers", "▦   Servers");
        navLink("settings", "⚙   Settings");
        navLink("about", "ⓘ   About");
        nav.add(navButtons.get("home"));
        nav.add(navButtons.get("servers"));
        nav.add(navButtons.get("settings"));
        nav.add(navButtons.get("about"));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.setOpaque(false);
        right.add(windowButton(false));
        right.add(windowButton(true));

        bar.add(brand, BorderLayout.WEST);
        bar.add(nav, BorderLayout.CENTER);
        bar.add(right, BorderLayout.EAST);

        bar.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                dragOffset = event.getPoint();
            }
        });
        bar.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseDragged(MouseEvent event) {
                if (dragOffset != null) {
                    Point onScreen = event.getLocationOnScreen();
                    frame.setLocation(onScreen.x - dragOffset.x, onScreen.y - dragOffset.y);
                }
            }
        });
        return bar;
    }

    private BufferedImage loadBackdrop() {
        try (InputStream is = getClass().getResourceAsStream("/moonlit-background.png")) {
            return is == null ? null : ImageIO.read(is);
        } catch (IOException ignored) { return null; }
    }

    private String displayName() {
        String name = config.username == null ? "" : config.username.trim();
        return name.isEmpty() ? "Player" : name;
    }


    private NavLink navLink(String page, String text) {
        NavLink link = new NavLink(text);
        link.addActionListener(event -> showPage(page));
        navButtons.put(page, link);
        return link;
    }

    private JButton windowButton(boolean close) {
        JButton button = new JButton() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (getModel().isRollover()) {
                    g.setColor(close ? new Color(0x3A1B1C) : CARD_HI);
                    g.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
                }
                g.setColor(close ? (getModel().isRollover() ? new Color(0xF2777B) : MUTED) : MUTED);
                g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int cx = getWidth() / 2;
                int cy = getHeight() / 2;
                if (close) {
                    g.drawLine(cx - 5, cy - 5, cx + 5, cy + 5);
                    g.drawLine(cx + 5, cy - 5, cx - 5, cy + 5);
                } else {
                    g.drawLine(cx - 5, cy + 0, cx + 5, cy + 0);
                }
                g.dispose();
            }
        };
        button.setPreferredSize(new Dimension(40, 32));
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> {
            if (close) {
                shutdown();
            } else {
                frame.setState(JFrame.ICONIFIED);
            }
        });
        return button;
    }

    private void showPage(String page) {
        if ("servers".equals(page)) {
            refreshServers();
        }
        cards.show(pageHost, page);
        pageHost.revalidate();
        pageHost.repaint();
        frame.repaint();
        for (Map.Entry<String, NavLink> entry : navButtons.entrySet()) {
            entry.getValue().setActive(entry.getKey().equals(page));
        }
    }

    /* ── home ────────────────────────────────────────────────────────────── */

    private enum LaunchState { READY, PREPARING, LAUNCHING, RUNNING }

    private LaunchState launchState = LaunchState.READY;
    private String currentVersion = "1.8.9";

    private JPanel buildHomePage() {
        JPanel page = new JPanel(new GridBagLayout());
        page.setOpaque(false);
        JPanel hero = new JPanel();
        hero.setOpaque(false);
        hero.setLayout(new BoxLayout(hero, BoxLayout.Y_AXIS));

        JLabel logo = new JLabel();
        ImageIcon icon = loadLogo(132);
        if (icon != null) logo.setIcon(icon);
        logo.setAlignmentX(Component.CENTER_ALIGNMENT);
        hero.add(logo);
        hero.add(Box.createVerticalStrut(4));

        JLabel title = label("<html>Aether <span style='color:#168FE0'>Client</span></html>", TEXT, Font.PLAIN, 44);
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        title.setHorizontalAlignment(JLabel.CENTER);
        hero.add(title);
        hero.add(Box.createVerticalStrut(10));

        JPanel strap = new JPanel(new FlowLayout(FlowLayout.CENTER, 18, 0));
        strap.setOpaque(false);
        JPanel ruleA = new JPanel(); ruleA.setBackground(new Color(174, 202, 225, 165)); ruleA.setPreferredSize(new Dimension(42, 1));
        JPanel ruleB = new JPanel(); ruleB.setBackground(new Color(174, 202, 225, 165)); ruleB.setPreferredSize(new Dimension(42, 1));
        strap.add(ruleA);
        JLabel tagline = label("A  PERFORMANCE-FOCUSED  MINECRAFT  CLIENT", new Color(0xE4EFF9), Font.PLAIN, 11);
        tagline.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        strap.add(tagline); strap.add(ruleB);
        hero.add(strap);
        hero.add(Box.createVerticalStrut(38));

        RoundedButton version = new RoundedButton("1.8.9 (Fabric)   ▾", new Color(0x80203F5D, true), new Color(0x805B8AB3, true), TEXT, 10, 19);
        version.setPreferredSize(new Dimension(260, 44));
        version.setFont(font(Font.BOLD, 14));
        version.setToolTipText("Fabric client profile");
        version.addActionListener(event -> showPage("settings"));
        version.setAlignmentX(Component.CENTER_ALIGNMENT);
        hero.add(version);
        hero.add(Box.createVerticalStrut(10));

        rendererMode = new DarkCombo<>();
        rendererMode.addItem("OpenGL");
        rendererMode.addItem("Vulkan");
        rendererMode.setSelectedIndex("vulkan".equals(config.renderer) ? 1 : 0);
        rendererMode.setVisible(false);
        JPanel rendererSwitch = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        rendererSwitch.setOpaque(false);
        rendererSwitch.setBorder(BorderFactory.createLineBorder(new Color(0x705B8AB3), 1, true));
        NavLink openGl = new NavLink("OpenGL");
        NavLink vulkan = new NavLink("Vulkan");
        openGl.setActive(rendererMode.getSelectedIndex() == 0);
        vulkan.setActive(rendererMode.getSelectedIndex() == 1);
        openGl.addActionListener(event -> { rendererMode.setSelectedIndex(0); openGl.setActive(true); vulkan.setActive(false); });
        vulkan.addActionListener(event -> { rendererMode.setSelectedIndex(1); openGl.setActive(false); vulkan.setActive(true); });
        rendererSwitch.add(openGl);
        rendererSwitch.add(vulkan);
        rendererSwitch.setPreferredSize(new Dimension(224, 38));
        rendererSwitch.setMaximumSize(new Dimension(224, 38));
        rendererSwitch.setAlignmentX(Component.CENTER_ALIGNMENT);
        hero.add(rendererSwitch);
        hero.add(Box.createVerticalStrut(16));

        JPanel launchRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        launchRow.setOpaque(false);

        playButton = new GlowButton("▶   Launch");
        playButton.setPreferredSize(new Dimension(220, 48));
        playButton.addActionListener(event -> launch());
        launchRow.add(playButton);
        hero.add(launchRow);

        homeStatus = label("Ready to launch", new Color(0xBDD0E2), Font.PLAIN, 12);
        homeStatus.setAlignmentX(Component.CENTER_ALIGNMENT);
        homeStatus.setHorizontalAlignment(JLabel.CENTER);
        homeStatus.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        hero.add(homeStatus);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 1; gbc.weighty = 1;
        gbc.anchor = GridBagConstraints.CENTER; gbc.insets = new Insets(12, 0, 0, 0);
        page.add(hero, gbc);
        return page;
    }

    private JPanel buildLaunchSection() {
        JPanel panel = new JPanel(new BorderLayout(12, 0));
        panel.setOpaque(false);
        panel.setMaximumSize(new Dimension(560, 280));
        panel.setMinimumSize(new Dimension(360, 200));

        // Version selector at top
        JPanel versionBar = new JPanel(new BorderLayout(8, 0));
        versionBar.setOpaque(false);
        JLabel versionLabel = label(currentVersion, TEXT, Font.BOLD, 13);
        versionBar.add(versionLabel, BorderLayout.WEST);
        JButton versionBtn = new RoundedButton("▾", CARD_HI, null, MUTED, 5, 0);
        versionBtn.setContentAreaFilled(false);
        versionBtn.setBorderPainted(false);
        versionBtn.setFocusPainted(false);
        versionBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        versionBar.add(versionBtn, BorderLayout.EAST);

        // Launch button - prominent but constrained
        playButton = new GlowButton("LAUNCH");
        playButton.setPreferredSize(new Dimension(360, 52));
        playButton.setMaximumSize(new Dimension(360, 52));
        playButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        playButton.addActionListener(event -> launch());

        // Launch state display
        homeStatus = new JLabel("Ready to launch");
        homeStatus.setForeground(MUTED);
        homeStatus.setFont(font(Font.PLAIN, 11));
        homeStatus.setAlignmentX(Component.CENTER_ALIGNMENT);

        // Version bar + launch button in a vertical stack
        JPanel leftColumn = new JPanel();
        leftColumn.setOpaque(false);
        leftColumn.setLayout(new BoxLayout(leftColumn, BoxLayout.Y_AXIS));
        leftColumn.add(versionBar);
        leftColumn.add(Box.createRigidArea(new Dimension(0, 20)));
        leftColumn.add(playButton);

        JPanel rightColumn = new JPanel();
        rightColumn.setOpaque(false);
        rightColumn.setLayout(new BoxLayout(rightColumn, BoxLayout.Y_AXIS));
        rightColumn.add(homeStatus);

        JPanel combined = new JPanel(new BorderLayout(0, 8));
        combined.setOpaque(false);
        combined.add(leftColumn, BorderLayout.CENTER);
        combined.add(rightColumn, BorderLayout.LINE_END);

        panel.add(versionBar, BorderLayout.NORTH);
        panel.add(combined, BorderLayout.CENTER);

        return panel;
    }

    private JPanel buildNewsCard() {
        JPanel card = new JPanel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setClip(new java.awt.geom.RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), 14, 14));
                BufferedImage art = banner();
                if (art != null) {
                    double scale = Math.max(getWidth() / (double) art.getWidth(),
                        getHeight() / (double) art.getHeight());
                    int w = (int) Math.ceil(art.getWidth() * scale);
                    int h = (int) Math.ceil(art.getHeight() * scale);
                    g.drawImage(art, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
                } else {
                    // Fallback gradient
                    g.setPaint(new GradientPaint(0, 0, new Color(0x0C2947), 0, getHeight(), BG));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                g.setPaint(new GradientPaint(0, 0, new Color(10, 6, 8, 88), 0, getHeight(),
                    new Color(8, 3, 5, 214)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        card.setOpaque(false);
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(20, 24, 16, 24));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 160));
        card.setMinimumSize(new Dimension(360, 120));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(label("Aether Launcher " + VERSION, TEXT, Font.BOLD, 18), BorderLayout.WEST);
        head.add(label(today(), new Color(0xE6E7EA), Font.PLAIN, 11), BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        JPanel copy = new JPanel();
        copy.setOpaque(false);
        copy.setLayout(new BoxLayout(copy, BoxLayout.Y_AXIS));
        copy.setBorder(BorderFactory.createEmptyBorder(8, 0, 0, 0));
        copy.add(line("OneConfig is back on this install, running on Ornithe's intermediary generation 2."));
        copy.add(Box.createVerticalStrut(6));
        copy.add(line("The module screen opens on Right Ctrl and now lists every module with its state."));
        copy.add(Box.createVerticalStrut(6));
        copy.add(line("Servers reads the same servers.dat the game uses, so both lists stay in step."));
        card.add(copy, BorderLayout.CENTER);

        JPanel author = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        author.setOpaque(false);
        author.add(new SkinHead(20));
        author.add(label("Posted by Aether Team", new Color(0xE6E7EA), Font.PLAIN, 11));
        card.add(author, BorderLayout.SOUTH);
        return card;
    }

    private JLabel line(String text) {
        JLabel label = label("<html><body style='width:560px'>" + text + "</body></html>",
            new Color(0xE8E9EC), Font.PLAIN, 12);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private String today() {
        return java.time.LocalDate.now().toString();
    }

    private BufferedImage banner() {
        try {
            InputStream is = getClass().getResourceAsStream("/banner.png");
            if (is != null) {
                return ImageIO.read(is);
            }
        } catch (Exception e) {
            // Ignore
        }
        return null;
    }

    private ImageIcon loadLogo(int size) {
        try {
            InputStream is = getClass().getResourceAsStream("/aether-emblem.png");
            if (is == null) return null;
            BufferedImage source = ImageIO.read(is);
            if (source == null) return null;
            // Crop the artwork from its black presentation canvas and use luminance as alpha.
            int left = source.getWidth(), top = source.getHeight(), right = 0, bottom = 0;
            for (int y = 0; y < source.getHeight(); y++) for (int x = 0; x < source.getWidth(); x++) {
                int rgb = source.getRGB(x, y);
                int bright = Math.max((rgb >> 16) & 255, Math.max((rgb >> 8) & 255, rgb & 255));
                if (bright > 145) { left = Math.min(left, x); top = Math.min(top, y); right = Math.max(right, x); bottom = Math.max(bottom, y); }
            }
            if (right <= left || bottom <= top) return null;
            int pad = Math.max(12, (right - left) / 24);
            left = Math.max(0, left - pad); top = Math.max(0, top - pad);
            right = Math.min(source.getWidth() - 1, right + pad); bottom = Math.min(source.getHeight() - 1, bottom + pad);
            BufferedImage mark = new BufferedImage(right - left + 1, bottom - top + 1, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < mark.getHeight(); y++) for (int x = 0; x < mark.getWidth(); x++) {
                int rgb = source.getRGB(left + x, top + y);
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                int alpha = Math.max(r, Math.max(g, b));
                alpha = alpha < 12 ? 0 : Math.max(0, alpha - 8);
                mark.setRGB(x, y, (alpha << 24) | (rgb & 0x00FFFFFF));
            }
            BufferedImage highResolution = new BufferedImage(size * 2, size * 2, BufferedImage.TYPE_INT_ARGB);
            Graphics2D resize = highResolution.createGraphics();
            resize.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            resize.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            resize.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            resize.drawImage(mark, 0, 0, size * 2, size * 2, null);
            resize.dispose();
            return new ImageIcon(highResolution) {
                @Override public int getIconWidth() { return size; }
                @Override public int getIconHeight() { return size; }
                @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                    Graphics2D target = (Graphics2D) graphics.create();
                    target.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    target.drawImage(highResolution, x, y, size, size, component);
                    target.dispose();
                }
            };
        } catch (Exception e) {
            // Ignore
        }
        return null;
    }

    private JPanel buildStatusColumn() {
        RoundedPanel column = new RoundedPanel(CARD, null, 12);
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        column.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        column.setMaximumSize(new Dimension(280, 320));
        column.setMinimumSize(new Dimension(240, 260));

        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(new GlyphLabel(Glyph.PERSON, 14, new Color(0xD6D8DC)));
        head.add(label("Client status", TEXT, Font.BOLD, 13));
        column.add(head);
        column.add(Box.createVerticalStrut(10));

        javaSummary = statusRow(column, Glyph.CPU, "Java runtime", "detecting…");
        modsSummary = statusRow(column, Glyph.CUBE, "Mods", "—");
        statusRow(column, Glyph.FOLDER, "Game folder", shorten(gameDir.toString(), 32));

        column.add(Box.createVerticalGlue());

        // Status pill
        RoundedPanel pill = new RoundedPanel(new Color(0x2A1417), new Color(0x4B2226), 10);
        pill.setLayout(new BorderLayout());
        pill.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        pill.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        pill.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel pillText = new JPanel();
        pillText.setOpaque(false);
        pillText.setLayout(new BoxLayout(pillText, BoxLayout.Y_AXIS));
        pillText.add(label("Ready to play!", TEXT, Font.BOLD, 12));
        pillText.add(label("Offline profile · " + displayName(), MUTED, Font.PLAIN, 10));
        pill.add(pillText, BorderLayout.CENTER);
        JComponent check = new GlyphLabel(Glyph.CHECK, 16, ACCENT);
        pill.add(check, BorderLayout.EAST);
        column.add(pill);

        return column;
    }

    private JLabel statusRow(JPanel column, int glyph, String caption, String value) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setPreferredSize(new Dimension(220, 36));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        row.add(new GlyphLabel(glyph, 13, DIM), BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(label(caption, MUTED, Font.PLAIN, 10));
        JLabel valueLabel = label(value, new Color(0xE2E3E6), Font.BOLD, 11);
        text.add(valueLabel);
        row.add(text, BorderLayout.CENTER);
        column.add(row);
        column.add(Box.createVerticalStrut(6));
        return valueLabel;
    }

    /* ── servers ─────────────────────────────────────────────────────────── */

    private JPanel buildServersPage() {
        JPanel page = new JPanel(new BorderLayout(0, 24));
        page.setOpaque(false);

        // Header with subtle accent line
        JPanel header = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(0x0C2947), 0, getHeight(), new Color(0x07192D)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 40));
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
                g.dispose();
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(36, 24, 8, 24));

        JPanel titleBlock = new JPanel(); titleBlock.setOpaque(false); titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        titleBlock.add(label("Servers", TEXT, Font.BOLD, 34));
        serverSubtitle = label("Browse and connect to your favorite servers.", MUTED, Font.PLAIN, 15);
        titleBlock.add(serverSubtitle);
        header.add(titleBlock, BorderLayout.WEST);

        // Add server form at top-right
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        tools.setOpaque(false);
        RoundedButton sync = new RoundedButton("⟳  Sync with in-game", CARD_HI, BORDER, TEXT, 10, 14);
        sync.setIconKind(Glyph.REFRESH);
        sync.setToolTipText("Sync with in-game");
        sync.addActionListener(event -> {
            refreshServers();
            int count = servers.load().size();
            sync.setToolTipText("Synced " + count + " server" + (count == 1 ? "" : "s") + " from " + servers.file());
            appendLog("[servers] synced " + count + " entries from " + servers.file().toAbsolutePath());
        });
        tools.add(sync);
        serverAddress = field("", 260);
        serverAddress.setText("Server address…");
        serverAddress.setForeground(MUTED);
        serverAddress.setPreferredSize(new Dimension(300, 46));
        serverAddress.setToolTipText("Search saved servers or enter an address to add");
        serverAddress.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) {
                if ("Server address…".equals(serverAddress.getText())) { serverAddress.setText(""); serverAddress.setForeground(TEXT); }
            }
            @Override public void focusLost(java.awt.event.FocusEvent e) {
                if (serverAddress.getText().trim().isEmpty()) { serverAddress.setText("Server address…"); serverAddress.setForeground(MUTED); }
            }
        });
        serverAddress.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void changed() { refreshServers(); }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { changed(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { changed(); }
        });
        tools.add(serverAddress);
        RoundedButton add = new RoundedButton("＋  Add", new Color(0xB90A5B96, true), BORDER, Color.WHITE, 10, 14);
        add.setToolTipText("Add address to servers.dat");
        add.addActionListener(event -> addServer());
        tools.add(add);
        header.add(tools, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        // Server list
        JPanel listContainer = new JPanel(new BorderLayout());
        listContainer.setOpaque(false);
        listContainer.setBorder(BorderFactory.createEmptyBorder(0, 24, 0, 24));

        serverList = new JPanel();
        serverList.setOpaque(false);
        serverList.setLayout(new BoxLayout(serverList, BoxLayout.Y_AXIS));
        JScrollPane scroll = new JScrollPane(serverList);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        scroll.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(6, 10));
        listContainer.add(scroll, BorderLayout.CENTER);
        page.add(listContainer, BorderLayout.CENTER);

        updateServerEmptyState();
        return page;
    }

    private void updateServerEmptyState() {
        if (serverList.getComponentCount() == 0) {
            JPanel empty = new JPanel();
            empty.setOpaque(false);
            empty.setLayout(new BoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setBorder(BorderFactory.createEmptyBorder(32, 2, 0, 2));
            JLabel title = label("No servers yet", TEXT, Font.BOLD, 14);
            title.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel hint = label("Add one above, or sync with in-game to read servers.dat.", MUTED, Font.PLAIN, 11);
            hint.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.add(title);
            empty.add(Box.createVerticalStrut(4));
            empty.add(hint);
            serverList.add(empty);
        }
    }

    private void addServer() {
        String address = serverAddress.getText() == null ? "" : serverAddress.getText().trim();
        if ("Server address…".equals(address)) address = "";
        String name = address;
        if (address.isEmpty()) {
            appendLog("[servers] add failed: address is empty");
            return;
        }
        if (servers.add(name, address)) {
            appendLog("[servers] added " + name + " to servers.dat");
            serverAddress.setText("");
            refreshServers();
        } else {
            appendLog("[servers] could not write servers.dat");
        }
    }

    private void refreshServers() {
        if (serverList == null) {
            return;
        }
        serverList.removeAll();
        List<ServerStore.Entry> entries = servers.load();
        if (serverSubtitle != null) {
            serverSubtitle.setText(entries.size() + " saved in-game server" + (entries.size() == 1 ? "" : "s")
                + "  ·  " + servers.file().getFileName());
        }
        if (entries.isEmpty()) {
            updateServerEmptyState();
        } else {
            JPanel grid = new JPanel(new GridLayout(0, 3, 20, 20));
            grid.setOpaque(false);
            for (ServerStore.Entry entry : entries) {
                String query = serverAddress == null ? "" : serverAddress.getText().trim().toLowerCase(Locale.ROOT);
                if ("server address…".equals(query)) query = "";
                if (query.isEmpty() || entry.name.toLowerCase(Locale.ROOT).contains(query) || entry.ip.toLowerCase(Locale.ROOT).contains(query)) grid.add(serverCard(entry));
            }
            grid.setAlignmentX(Component.LEFT_ALIGNMENT);
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 200));
            serverList.add(grid);
            serverList.add(Box.createVerticalGlue());
        }
        serverList.revalidate();
        serverList.repaint();
    }

    private JPanel serverCard(ServerStore.Entry entry) {
        JPanel card = new JPanel(new BorderLayout()) {
            private boolean hover;

            {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent event) {
                        hover = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent event) {
                        hover = false;
                        repaint();
                    }

                    @Override
                    public void mouseClicked(MouseEvent event) {
                        launchInto(entry.ip);
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
            }
        };
        card.setOpaque(false);
        card.setMaximumSize(new Dimension(520, 148));
        card.setMinimumSize(new Dimension(240, 108));
        card.setPreferredSize(new Dimension(300, 132));
        card.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel name = label(entry.name, TEXT, Font.BOLD, 19);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel ip = label(entry.ip, new Color(0xD0DFEF), Font.PLAIN, 12);
        ip.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(Box.createVerticalGlue());
        text.add(label("●  Saved Server", new Color(0x45D18A), Font.BOLD, 15));
        text.add(Box.createVerticalStrut(54));
        text.add(name);
        text.add(Box.createVerticalStrut(2));
        text.add(ip);
        card.add(text, BorderLayout.WEST);
        card.add(new GlyphLabel(Glyph.PLAY, 16, Color.WHITE), BorderLayout.EAST);
        MouseAdapter activate = new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) { launchInto(entry.ip); }
        };
        card.addMouseListener(activate);
        for (Component child : card.getComponents()) attachServerClick(child, activate);
        return card;
    }

    private void attachServerClick(Component component, MouseAdapter listener) {
        component.addMouseListener(listener);
        if (component instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) component).getComponents()) {
                attachServerClick(child, listener);
            }
        }
    }

    private void launchInto(String address) {
        window().launch(address);
    }

    /* ── settings ────────────────────────────────────────────────────────── */

    private JPanel buildSettingsPage() {
        JPanel page = new JPanel(new BorderLayout(0, 24));
        page.setOpaque(false);

        // Header
        JPanel header = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setPaint(new GradientPaint(0, 0, new Color(0x0C2947), 0, getHeight(), new Color(0x07192D)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 40));
                g.fillRect(0, getHeight() - 1, getWidth(), 1);
                g.dispose();
            }
        };
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(12, 24, 6, 24));
        JPanel settingsTitle = new JPanel(); settingsTitle.setOpaque(false); settingsTitle.setLayout(new BoxLayout(settingsTitle, BoxLayout.Y_AXIS));
        settingsTitle.add(label("Settings", TEXT, Font.BOLD, 32));
        settingsTitle.add(label("Configure your game and launcher.", MUTED, Font.PLAIN, 14));
        header.add(settingsTitle, BorderLayout.WEST);
        RoundedButton reset = new RoundedButton("Reset to defaults", new Color(0x30233E52, true),
            new Color(0x705B8AB3), new Color(0xDCEAF7), 9, 12);
        reset.setPreferredSize(new Dimension(164, 38));
        reset.addActionListener(event -> resetSettings());
        header.add(reset, BorderLayout.EAST);

        page.add(header, BorderLayout.NORTH);

        // Settings card - compact card-based layout
        RoundedPanel card = new RoundedPanel(CARD, null, 14);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(16, 20, 20, 20));

        // Java runtime selection
        javaCombo = new DarkCombo<>();
        javaCombo.setPreferredSize(new Dimension(320, 42));
        javaCombo.setFont(font(Font.PLAIN, 13));
        javaCombo.setRenderer(new DarkCellRenderer());
        List<JavaHomes.Java> runtimes = JavaHomes.detect();
        for (JavaHomes.Java runtime : runtimes) {
            javaCombo.addItem(runtime);
            if (!config.javaHome.isEmpty() && runtime.home.toString().equals(config.javaHome)) {
                javaCombo.setSelectedItem(runtime);
            }
        }
        if (javaCombo.getSelectedItem() == null) {
            JavaHomes.Java best = JavaHomes.best(runtimes, 21);
            if (best != null) {
                javaCombo.setSelectedItem(best);
            }
        }
        card.add(settingsRow(Glyph.CPU, "Java runtime", "The JVM the game starts on", javaCombo, false));

        // Memory allocation row
        memory = new JSlider(512, 8192, Math.max(512, Math.min(8192, config.heapMb)));
        memory.setOpaque(false);
        memory.setUI(new DarkSliderUI(memory));
        memory.setPreferredSize(new Dimension(380, 32));
        memoryField = field(Integer.toString(memory.getValue()), 88);
        memoryField.setPreferredSize(new Dimension(88, 40));
        memoryField.setMinimumSize(new Dimension(88, 40));
        memoryValue = label("", TEXT, Font.BOLD, 11);
        memory.addChangeListener(event -> {
            memoryField.setText(Integer.toString(memory.getValue()));
        });
        memoryField.addActionListener(event -> applyMemoryText());
        memoryField.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent event) {
                applyMemoryText();
            }
        });
        JPanel ramRow = new JPanel(new GridBagLayout());
        ramRow.setOpaque(false);
        JLabel ramTitle = label("RAM Allocation", TEXT, Font.BOLD, 16);
        ramTitle.setPreferredSize(new Dimension(180, 28));
        GridBagConstraints ramLabel = new GridBagConstraints();
        ramLabel.gridx = 0; ramLabel.gridy = 0; ramLabel.anchor = GridBagConstraints.WEST;
        ramLabel.insets = new Insets(0, 0, 0, 18);
        ramRow.add(ramTitle, ramLabel);
        GridBagConstraints ramSlider = new GridBagConstraints();
        ramSlider.gridx = 1; ramSlider.gridy = 0; ramSlider.weightx = 1;
        ramSlider.fill = GridBagConstraints.HORIZONTAL; ramSlider.insets = new Insets(0, 0, 0, 14);
        ramRow.add(memory, ramSlider);
        GridBagConstraints ramValue = new GridBagConstraints();
        ramValue.gridx = 2; ramValue.gridy = 0; ramValue.anchor = GridBagConstraints.EAST;
        ramValue.insets = new Insets(0, 0, 0, 8);
        ramRow.add(memoryField, ramValue);
        GridBagConstraints ramUnit = new GridBagConstraints();
        ramUnit.gridx = 3; ramUnit.gridy = 0; ramUnit.anchor = GridBagConstraints.EAST;
        ramRow.add(label("MB", MUTED, Font.BOLD, 11), ramUnit);
        ramRow.setPreferredSize(new Dimension(980, 64));
        ramRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        ramRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(ramRow);

        // Resolution row
        widthField = field(Integer.toString(config.width), 104);
        heightField = field(Integer.toString(config.height), 104);
        widthField.setPreferredSize(new Dimension(104, 40));
        heightField.setPreferredSize(new Dimension(104, 40));
        JPanel resolutionRow = new JPanel(new GridBagLayout());
        resolutionRow.setOpaque(false);
        JLabel resolutionTitle = label("Resolution", TEXT, Font.BOLD, 16);
        resolutionTitle.setPreferredSize(new Dimension(180, 28));
        GridBagConstraints resolutionLabel = new GridBagConstraints();
        resolutionLabel.gridx = 0; resolutionLabel.gridy = 0; resolutionLabel.anchor = GridBagConstraints.WEST;
        resolutionLabel.insets = new Insets(0, 0, 0, 18);
        resolutionRow.add(resolutionTitle, resolutionLabel);
        JPanel resolutionControls = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        resolutionControls.setOpaque(false);
        resolutionControls.add(widthField);
        resolutionControls.add(label("×", DIM, Font.PLAIN, 10));
        resolutionControls.add(heightField);
        RoundedButton presets = new RoundedButton("Presets", new Color(0x30233E52, true), BORDER, new Color(0xDCEAF7), 8, 12);
        presets.setPreferredSize(new Dimension(96, 40));
        presets.addActionListener(event -> showPresets(presets));
        resolutionControls.add(presets);
        GridBagConstraints resolutionFields = new GridBagConstraints();
        resolutionFields.gridx = 1; resolutionFields.gridy = 0; resolutionFields.weightx = 1;
        resolutionFields.fill = GridBagConstraints.HORIZONTAL;
        resolutionRow.add(resolutionControls, resolutionFields);
        resolutionRow.setPreferredSize(new Dimension(980, 64));
        resolutionRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        resolutionRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(resolutionRow);

        // Offline profile
        usernameField = field(displayName(), 260);
        usernameField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void sync() {
                String name = usernameField.getText() == null ? "" : usernameField.getText().trim();
                if (name.isEmpty()) {
                    name = "Player";
                }
                if (accountName != null) {
                    accountName.setText(name);
                }
                if (accountChipName != null) {
                    accountChipName.setText(name);
                }
            }

            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                sync();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                sync();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                sync();
            }
        });
        card.add(settingsRow(Glyph.PERSON, "Offline profile", "The name the game runs under.", usernameField, false));

        // Safe mode toggle
        safeMode = new ToggleSwitch(config.safeMode);
        card.add(settingsRow(Glyph.SHIELD, "Safe mode", "Start without Aether's modules and saved configuration.", safeMode, false));

        // Advanced options (collapsable)
        advancedRows = new JPanel();
        advancedRows.setOpaque(false);
        advancedRows.setLayout(new BoxLayout(advancedRows, BoxLayout.Y_AXIS));
        jvmArgsField = field(config.extraJvm == null ? "" : config.extraJvm, 320);
        advancedRows.add(settingsRow(Glyph.TERMINAL, "Extra JVM arguments", "Appended to the launch command.", jvmArgsField, false));
        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actionRow.setOpaque(false);
        RoundedButton verify = new RoundedButton("Verify files", CARD_HI, null, new Color(0xDDDEE2), 6, 14);
        verify.addActionListener(event -> refreshInstallState(true));
        RoundedButton repair = new RoundedButton("Repair", CARD_HI, null, new Color(0xDDDEE2), 6, 14);
        repair.addActionListener(event -> repair());
        RoundedButton folder = new RoundedButton("Open game folder", CARD_HI, null, new Color(0xDDDEE2), 6, 14);
        folder.addActionListener(event -> openPath(gameDir));
        actionRow.add(verify);
        actionRow.add(repair);
        actionRow.add(folder);
        advancedRows.add(actionRow);
        advancedRows.setVisible(false);
        card.add(advancedRows);

        // Stack with glue and scroll
        JPanel stack = new ScrollablePanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        stack.add(card);
        stack.add(Box.createVerticalGlue());
        JScrollPane scroll = new JScrollPane(stack);
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setOpaque(false);
        scroll.setOpaque(false);
        scroll.getVerticalScrollBar().setUI(new DarkScrollBarUI());
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(6, 10));
        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.add(scroll, BorderLayout.CENTER);
        page.add(body, BorderLayout.CENTER);
        return page;
    }

    private JPanel settingsNavButton(String text, Runnable action, boolean selected) {
        RoundedButton button = new RoundedButton(text, selected ? new Color(0xB00B4B7E, true) : new Color(0x30213D52, true),
            selected ? new Color(0x885EA3CF, true) : null, selected ? Color.WHITE : new Color(0xD9E6F2), 10, 18);
        button.setHorizontalAlignment(JButton.LEFT);
        button.setPreferredSize(new Dimension(164, 46));
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.addActionListener(event -> action.run());
        JPanel holder = new JPanel(new BorderLayout()); holder.setOpaque(false); holder.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        holder.setMaximumSize(new Dimension(Integer.MAX_VALUE, 54));
        holder.add(button, BorderLayout.CENTER);
        return holder;
    }

    private void applyMemoryText() {
        try {
            int value = Integer.parseInt(memoryField.getText().trim());
            value = Math.max(512, Math.min(8192, value));
            memory.setValue(value);
            memoryField.setText(Integer.toString(value));
        } catch (RuntimeException notANumber) {
            memoryField.setText(Integer.toString(memory.getValue()));
        }
    }

    private void scrollSettingsTo(JScrollPane scroll, JPanel stack, JComponent target) {
        if (target == null) return;
        SwingUtilities.invokeLater(() -> {
            Point location = SwingUtilities.convertPoint(target, 0, 0, stack);
            scroll.getVerticalScrollBar().setValue(Math.max(0, location.y - 14));
            target.requestFocusInWindow();
        });
    }

    private void showPresets(JComponent anchor) {
        JPopupMenu menu = new JPopupMenu();
        menu.setBackground(CARD_HI);
        menu.setBorder(BorderFactory.createLineBorder(BORDER));
        int[][] sizes = {{854, 480}, {1280, 720}, {1600, 900}, {1920, 1080}};
        for (int[] size : sizes) {
            JButton item = new JButton(size[0] + " × " + size[1]);
            item.setBackground(CARD_HI);
            item.setForeground(new Color(0xDDDEE2));
            item.setFont(font(Font.PLAIN, 11));
            item.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            item.setContentAreaFilled(false);
            item.setFocusPainted(false);
            item.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            item.addActionListener(event -> {
                widthField.setText(Integer.toString(size[0]));
                heightField.setText(Integer.toString(size[1]));
                menu.setVisible(false);
            });
            menu.add(item);
        }
        menu.show(anchor, 0, anchor.getHeight() + 4);
    }

    private void resetSettings() {
        if (memory != null) {
            memory.setValue(2048);
            memoryField.setText("2048");
        }
        if (widthField != null) {
            widthField.setText("854");
            heightField.setText("480");
        }
        if (usernameField != null) {
            usernameField.setText("Player");
        }
        if (jvmArgsField != null) {
            jvmArgsField.setText("");
        }
        if (safeMode != null) {
            safeMode.setSelected(false);
        }
        appendLog("[settings] reset to defaults");
    }

    /** One icon-led settings row: glyph, title, description, and the control on the right. */
    private JPanel settingsRow(int glyph, String title, String description, JComponent control, boolean last) {
        JPanel row = new JPanel(new BorderLayout(16, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(12, 0, 12, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));

        JPanel left = new JPanel(new BorderLayout(10, 0));
        left.setOpaque(false);
        JPanel glyphHolder = new JPanel(new BorderLayout());
        glyphHolder.setOpaque(false);
        glyphHolder.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        glyphHolder.add(new GlyphLabel(glyph, 15, new Color(0xC9CBD0)), BorderLayout.NORTH);
        glyphHolder.setPreferredSize(new Dimension(22, 22));
        left.add(glyphHolder, BorderLayout.WEST);

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(label(title, TEXT, Font.BOLD, 18));
        JLabel sub = label(description, MUTED, Font.PLAIN, 14);
        sub.setBorder(BorderFactory.createEmptyBorder(2, 0, 0, 0));
        text.add(sub);
        left.add(text, BorderLayout.CENTER);
        row.add(left, BorderLayout.WEST);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        right.setOpaque(false);
        right.add(control);
        row.add(right, BorderLayout.EAST);

        JPanel wrapped = new JPanel(new BorderLayout());
        wrapped.setOpaque(false);
        wrapped.setMaximumSize(new Dimension(Integer.MAX_VALUE, 100));
        wrapped.add(row, BorderLayout.CENTER);
        if (!last) {
            JPanel divider = new JPanel();
            divider.setBackground(new Color(0x2A2023));
            divider.setPreferredSize(new Dimension(8, 1));
            wrapped.add(divider, BorderLayout.SOUTH);
        }
        return wrapped;
    }

    /* ── about ───────────────────────────────────────────────────────────── */

    private JPanel buildAboutPage() {
        JPanel page = new JPanel(new BorderLayout(16, 0));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JPanel brandHero = new JPanel(new BorderLayout(12, 0));
        brandHero.setOpaque(false);
        JLabel aboutLogo = new JLabel();
        ImageIcon aboutMark = loadLogo(72);
        if (aboutMark != null) aboutLogo.setIcon(aboutMark);
        brandHero.add(aboutLogo, BorderLayout.WEST);
        JPanel brandCopy = new JPanel();
        brandCopy.setOpaque(false);
        brandCopy.setLayout(new BoxLayout(brandCopy, BoxLayout.Y_AXIS));
        JLabel title = label("<html>Aether <span style='color:#168FE0'>Client</span></html>", TEXT, Font.PLAIN, 30);
        brandCopy.add(title);
        brandCopy.add(Box.createVerticalStrut(3));
        brandCopy.add(label("A PERFORMANCE-FOCUSED MINECRAFT CLIENT", new Color(0xD9E9F8), Font.BOLD, 11));
        brandHero.add(brandCopy, BorderLayout.CENTER);
        brandHero.setMaximumSize(new Dimension(Integer.MAX_VALUE, 80));
        left.add(brandHero);
        left.add(Box.createVerticalStrut(10));
        JLabel description = label("<html><body style='width:440px'>Aether Client is a lightweight, performance-focused Minecraft client built for PvP and competitive play. It combines useful mods and optimizations with a clean launcher and regular updates.</body></html>", new Color(0xD0DEEC), Font.PLAIN, 14);
        description.setMaximumSize(new Dimension(620, 56));
        description.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(description);
        left.add(Box.createVerticalStrut(14));

        JPanel launcherHead = sectionHead("Launcher", Glyph.SPARK);
        left.add(launcherHead);
        left.add(Box.createVerticalStrut(8));

        RoundedPanel launcherCard = new RoundedPanel(CARD, null, 12);
        launcherCard.setLayout(new GridLayout(1, 4, 6, 0));
        launcherCard.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        launcherCard.add(stat("Version", VERSION));
        launcherCard.add(stat("Channel", "stable"));
        launcherCard.add(stat("Locale", Locale.getDefault().toLanguageTag()));
        launcherCard.add(stat("Java", javaVersionShort()));
        launcherCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
        launcherCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(launcherCard);
        left.add(Box.createVerticalStrut(14));

        left.add(sectionHead("System", Glyph.CPU));
        left.add(Box.createVerticalStrut(8));
        RoundedPanel systemCard = new RoundedPanel(CARD, null, 12);
        systemCard.setLayout(new BoxLayout(systemCard, BoxLayout.Y_AXIS));
        systemCard.setBorder(BorderFactory.createEmptyBorder(9, 12, 9, 12));
        systemCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        systemCard.add(systemRow(Glyph.CPU, "Processor", System.getProperty("os.arch") + " · " + Runtime.getRuntime().availableProcessors() + " threads"));
        systemCard.add(Box.createVerticalStrut(7));
        systemCard.add(systemRow(Glyph.RAM, "Memory", memorySummary()));
        systemCard.add(Box.createVerticalStrut(7));
        systemCard.add(systemRow(Glyph.MONITOR, "Operating system", System.getProperty("os.name") + " " + System.getProperty("os.version")));
        systemCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 132));
        left.add(systemCard);
        left.add(Box.createVerticalGlue());

        JPanel right = new JPanel();
        right.setOpaque(false);
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        right.setPreferredSize(new Dimension(350, 10));

        right.add(sectionHead("Resources", Glyph.FOLDER));
        right.add(Box.createVerticalStrut(8));
        RoundedPanel resources = new RoundedPanel(CARD, null, 12);
        resources.setLayout(new BoxLayout(resources, BoxLayout.Y_AXIS));
        resources.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        resources.add(wideButton("Game folder", () -> openPath(gameDir)));
        resources.add(Box.createVerticalStrut(6));
        resources.add(wideButton("Launcher settings", () -> showPage("settings")));
        resources.setAlignmentX(Component.LEFT_ALIGNMENT);
        resources.setMaximumSize(new Dimension(Integer.MAX_VALUE, 104));
        right.add(resources);
        right.add(Box.createVerticalStrut(16));

        right.add(sectionHead("Logs", Glyph.TERMINAL));
        right.add(Box.createVerticalStrut(8));
        RoundedPanel logs = new RoundedPanel(CARD, null, 12);
        logs.setLayout(new GridLayout(1, 2, 6, 0));
        logs.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        logs.add(wideButton("Logs folder", () -> openPath(logDirectory())));
        logs.add(wideButton("Latest log", () -> openPath(install.latestLog())));
        logs.setAlignmentX(Component.LEFT_ALIGNMENT);
        logs.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        right.add(logs);
        right.add(Box.createVerticalStrut(6));
        JPanel consoleLink = wideButton("Open launcher console", () -> showPage("logs"));
        consoleLink.setAlignmentX(Component.LEFT_ALIGNMENT);
        right.add(consoleLink);
        right.add(Box.createVerticalGlue());
        JPanel columns = new JPanel(new GridLayout(1, 2, 36, 0));
        columns.setOpaque(false);
        columns.add(left);
        columns.add(right);
        page.add(columns, BorderLayout.CENTER);

        return page;
    }

    private JPanel sectionHead(String text, int glyph) {
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(new GlyphLabel(glyph, 14, new Color(0xD6D8DC)));
        head.add(label(text, TEXT, Font.BOLD, 15));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        return head;
    }

    private JPanel stat(String caption, String value) {
        JPanel block = new JPanel();
        block.setOpaque(false);
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.add(label(caption, new Color(0xE2E3E6), Font.BOLD, 13));
        block.add(Box.createVerticalStrut(2));
        block.add(label(value, MUTED, Font.PLAIN, 12));
        return block;
    }

    private JPanel systemRow(int glyph, String caption, String value) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        row.add(new GlyphLabel(glyph, 14, new Color(0xC9CBD0)), BorderLayout.WEST);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(label(caption, TEXT, Font.BOLD, 12));
        text.add(Box.createVerticalStrut(1));
        text.add(label(value, MUTED, Font.PLAIN, 11));
        row.add(text, BorderLayout.CENTER);
        return row;
    }

    /** Major build only: the full build string overflows a quarter-width stat card. */
    private static String javaVersionShort() {
        String version = System.getProperty("java.version");
        if (version == null) {
            return "unknown";
        }
        int second = version.indexOf('.', version.indexOf('.') + 1);
        return second > 0 ? version.substring(0, second) : version;
    }

    private String memorySummary() {
        long bytes = Runtime.getRuntime().maxMemory();
        try {
            java.lang.management.OperatingSystemMXBean bean = java.lang.management.ManagementFactory
                .getOperatingSystemMXBean();
            if (bean instanceof com.sun.management.OperatingSystemMXBean) {
                bytes = ((com.sun.management.OperatingSystemMXBean) bean).getTotalMemorySize();
            }
        } catch (RuntimeException ignored) {
            // Fall back to the heap limit.
        }
        return String.format(Locale.ROOT, "%.1f GB total", bytes / 1073741824.0);
    }

    private JPanel wideButton(String text, Runnable action) {
        RoundedButton button = new RoundedButton(text, CARD_HI, null, new Color(0xE0E1E4), 7, 12);
        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        button.addActionListener(event -> action.run());
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        holder.setPreferredSize(new Dimension(10, 30));
        holder.add(button, BorderLayout.CENTER);
        return holder;
    }

    /* ── logs ────────────────────────────────────────────────────────────── */

    private JPanel buildLogsPage() {
        JPanel page = new JPanel(new BorderLayout(0, 16));
        page.setOpaque(false);
        page.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(label("Console", TEXT, Font.BOLD, 30), BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.setOpaque(false);
        RoundedButton back = new RoundedButton("Back", CARD_HI, null, MUTED, 6, 12);
        back.addActionListener(event -> showPage("about"));
        RoundedButton clear = new RoundedButton("Clear", CARD_HI, null, MUTED, 6, 12);
        clear.addActionListener(event -> logArea.setText(""));
        RoundedButton open = new RoundedButton("Open latest.log", CARD_HI, null, new Color(0xDDDEE2), 6, 12);
        open.addActionListener(event -> openPath(install.latestLog()));
        buttons.add(back);
        buttons.add(clear);
        buttons.add(open);
        header.add(buttons, BorderLayout.EAST);
        page.add(header, BorderLayout.NORTH);

        RoundedPanel console = new RoundedPanel(FIELD, BORDER, 10);
        console.setLayout(new BorderLayout());
        console.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        console.add(logScroll(), BorderLayout.CENTER);
        page.add(console, BorderLayout.CENTER);
        return page;
    }

    private JScrollPane logScroll() {
        if (logArea == null) {
            logArea = new JTextArea();
            logArea.setEditable(false);
            logArea.setBackground(FIELD);
            logArea.setForeground(new Color(0xB6BAC2));
            logArea.setCaretColor(TEXT);
            logArea.setFont(mono(11));
            logArea.setMargin(new Insets(2, 2, 2, 2));
        }
        JScrollPane scroll = new JScrollPane(logArea);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(FIELD);
        scroll.setBackground(FIELD);
        JScrollBar bar = scroll.getVerticalScrollBar();
        bar.setUI(new DarkScrollBarUI());
        bar.setPreferredSize(new Dimension(8, 10));
        bar.setBackground(FIELD);
        return scroll;
    }

    /* ── footer ──────────────────────────────────────────────────────────── */

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                Graphics2D g = (Graphics2D) graphics.create();
                g.setPaint(new GradientPaint(0, getHeight(), new Color(0x140D0F), 0, 0, new Color(0x090607)));
                g.fillRect(0, 0, getWidth(), getHeight());
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setFont(font(Font.PLAIN, 10));
                g.setColor(DIM);
                FontMetrics fm = g.getFontMetrics();
                String note = "Not affiliated with Mojang Studios.";
                g.drawString(note, getWidth() - 20 - fm.stringWidth(note),
                    (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
                g.dispose();
            }
        };
        footer.setBackground(new Color(0x0C0C0D));
        footer.setPreferredSize(new Dimension(10, FOOTER));
        footer.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0x1C1E21)),
            BorderFactory.createEmptyBorder(0, 20, 0, 20)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        JLabel mark = new JLabel();
        ImageIcon icon = loadLogo(16);
        if (icon != null) {
            mark.setIcon(icon);
        } else {
            mark.setText("A");
            mark.setForeground(ACCENT);
            mark.setFont(font(Font.BOLD, 11));
        }
        left.add(mark);
        left.add(label(VERSION, MUTED, Font.PLAIN, 9));
        left.add(Box.createHorizontalStrut(10));
        statusDot = new JLabel("●");
        statusDot.setForeground(OK);
        statusDot.setFont(font(Font.PLAIN, 7));
        statusLabel = label("Ready", DIM, Font.PLAIN, 9);
        left.add(statusDot);
        left.add(statusLabel);
        footer.add(left, BorderLayout.WEST);

        return footer;
    }

    /* ── behaviour ───────────────────────────────────────────────────────── */

    private LauncherApp window() {
        return this;
    }

    private void refreshInstallState() {
        refreshInstallState(false);
    }

    private void refreshInstallState(boolean announce) {
        List<String> problems = install.problems();
        List<String> warnings = install.warnings();
        Color color;
        String text;
        if (!problems.isEmpty()) {
            color = RED;
            text = problems.get(0);
        } else if (!warnings.isEmpty()) {
            color = ORANGE;
            text = warnings.get(0);
        } else {
            color = OK;
            text = "Ready · " + install.modCount() + " mods";
        }
        if (homeStatus != null) {
            homeStatus.setText(problems.isEmpty() ? "Ready to launch" : "Installation needs repair");
            homeStatus.setForeground(problems.isEmpty() ? MUTED : RED);
        }
        if (statusDot != null) {
            statusDot.setForeground(color);
        }
        if (statusLabel != null) {
            statusLabel.setText(text);
        }
        JavaHomes.Java runtime = javaCombo != null && javaCombo.getSelectedItem() != null
            ? (JavaHomes.Java) javaCombo.getSelectedItem()
            : JavaHomes.best(JavaHomes.detect(), 21);
        if (javaSummary != null) {
            javaSummary.setText(runtime == null ? "none found" : runtime.label());
        }
        if (modsSummary != null) {
            modsSummary.setText(install.modCount() + " loaded");
        }
        if (announce) {
            appendLog("[verify] " + (problems.isEmpty() ? "no blocking problems" : String.join("; ", problems)));
            for (String warning : warnings) {
                appendLog("[verify] warning: " + warning);
            }
            appendLog("[verify] " + install.modCount() + " mods, aether jar: " + install.aetherMod());
        }
    }

    private void repair() {
        List<String> problems = install.problems();
        if (!problems.isEmpty()) {
            appendLog("[repair] cannot repair missing runtime files: " + String.join("; ", problems));
            JOptionPane.showMessageDialog(frame,
                "The runtime files are missing:\n" + String.join("\n", problems)
                    + "\n\nRe-run scripts/build-dist.sh to rebuild the install.",
                "Nothing to repair", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String copied = install.repairFromBuild(repoRoot());
        if (copied == null) {
            appendLog("[repair] no built Fabric client jar found beside the Aether repository");
            JOptionPane.showMessageDialog(frame,
                "No built Aether jar was found.\nRun ./gradlew build first, then Repair again.",
                "Nothing to copy", JOptionPane.INFORMATION_MESSAGE);
        } else {
            appendLog("[repair] copied " + copied + " into mods/");
        }
        refreshInstallState(true);
    }

    private Path repoRoot() {
        Path parent = gameDir.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("aether-fabric"))) {
            return parent;
        }
        Path candidate = gameDir;
        for (int depth = 0; depth < 3 && candidate != null; depth++) {
            if (Files.isDirectory(candidate.resolve("aether-fabric"))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        return gameDir;
    }

    private void launch() {
        launch(null);
    }

    private void launch(String server) {
        captureSettings();
        config.save(gameDir.resolve(LauncherConfig.FILE_NAME));

        List<String> problems = install.problems();
        if (!problems.isEmpty()) {
            appendLog("[launch] blocked: " + String.join("; ", problems));
            JOptionPane.showMessageDialog(frame,
                "Cannot start the game:\n" + String.join("\n", problems),
                "Installation problem", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JavaHomes.Java runtime = javaCombo == null ? null : (JavaHomes.Java) javaCombo.getSelectedItem();
        int minimumJava = rendererMode != null && rendererMode.getSelectedIndex() == 1 ? 25 : 17;
        if (runtime == null || runtime.major < minimumJava) {
            appendLog("[launch] blocked: no Java runtime selected");
            JOptionPane.showMessageDialog(frame,
                "This renderer requires Java " + minimumJava + "+. Install a compatible runtime and reopen the launcher.",
                "Java missing", JOptionPane.ERROR_MESSAGE);
            return;
        }

        List<String> extraGame = new ArrayList<>();
        if (server != null && !server.trim().isEmpty()) {
            extraGame.add("--server");
            extraGame.add(server.trim());
        }

        String selectedRenderer = rendererMode != null && rendererMode.getSelectedIndex() == 1 ? "vulkan" : "opengl";
        String activeRenderer;
        try {
            activeRenderer = install.selectRenderer(selectedRenderer);
        } catch (IOException rendererFailure) {
            appendLog("[launch] renderer selection failed: " + rendererFailure.getMessage());
            JOptionPane.showMessageDialog(frame, rendererFailure.getMessage(), "Renderer unavailable", JOptionPane.ERROR_MESSAGE);
            return;
        }
        config.renderer = selectedRenderer;
        config.save(gameDir.resolve(LauncherConfig.FILE_NAME));
        appendLog("[launch] renderer: " + activeRenderer);
        List<String> command = GameProcess.command(runtime.executable(), gameDir, memory.getValue(),
            parseSize(widthField.getText(), config.width), parseSize(heightField.getText(), config.height),
            usernameField.getText(), safeMode.isSelected(), selectedRenderer,
            GameProcess.splitArguments(jvmArgsField.getText()), extraGame);

        appendLog("[launch] " + runtime.label());
        appendLog("[launch] " + GameProcess.redactedCommand(command));
        playButton.setEnabled(false);
        if (stopButton != null) {
            stopButton.setEnabled(true);
            stopButton.setVisible(true);
        }
        setStatus("Starting…", ACCENT);

        try {
            game.start(command, gameDir, new GameProcess.Listener() {
                @Override
                public void line(String line) {
                    appendLog(line);
                }

                @Override
                public void exited(int code) {
                    SwingUtilities.invokeLater(() -> {
                        playButton.setEnabled(true);
                        if (stopButton != null) {
                            stopButton.setEnabled(false);
                            stopButton.setVisible(false);
                        }
                        setStatus(code == 0 ? "Closed" : "Exited (" + code + ")", code == 0 ? MUTED : RED);
                        appendLog("[launch] game process exited with code " + code);
                    });
                }
            });
        } catch (IOException failure) {
            appendLog("[launch] failed: " + failure.getMessage());
            playButton.setEnabled(true);
            if (stopButton != null) {
                stopButton.setEnabled(false);
                stopButton.setVisible(false);
            }
            setStatus("Launch failed", RED);
            JOptionPane.showMessageDialog(frame, "Could not start the game:\n" + failure.getMessage(),
                "Launch failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void stopGame() {
        game.stop();
        appendLog("[launch] stop requested");
    }

    private void setStatus(String text, Color color) {
        if (statusLabel != null) statusLabel.setText(text);
        if (statusDot != null) statusDot.setForeground(color);
        if (homeStatus != null) {
            homeStatus.setText(text);
            homeStatus.setForeground(color);
        }
    }

    private void captureSettings() {
        if (memory == null) {
            return;
        }
        config.heapMb = memory.getValue();
        config.width = parseSize(widthField.getText(), config.width);
        config.height = parseSize(heightField.getText(), config.height);
        config.username = usernameField.getText() == null ? "Player" : usernameField.getText().trim();
        config.extraJvm = jvmArgsField == null ? "" : jvmArgsField.getText().trim();
        config.safeMode = safeMode.isSelected();
        config.renderer = rendererMode != null && rendererMode.getSelectedIndex() == 1 ? "vulkan" : "opengl";
        JavaHomes.Java runtime = (JavaHomes.Java) javaCombo.getSelectedItem();
        config.javaHome = runtime == null ? "" : runtime.home.toString();
    }

    private void appendLog(String line) {
        if (line == null || logArea == null) {
            return;
        }
        Runnable append = () -> {
            logArea.append(line);
            logArea.append("\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        };
        if (SwingUtilities.isEventDispatchThread()) {
            append.run();
        } else {
            SwingUtilities.invokeLater(append);
        }
    }

    static class ScrollablePanel extends JPanel implements javax.swing.Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(java.awt.Rectangle visible, int orientation, int direction) { return 24; }
        @Override public int getScrollableBlockIncrement(java.awt.Rectangle visible, int orientation, int direction) {
            return Math.max(24, (orientation == javax.swing.SwingConstants.VERTICAL ? visible.height : visible.width) - 24);
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    static class RoundedPanel extends JPanel {
        private final Color fill;
        private final Color edge;
        private final int radius;

        RoundedPanel(Color fill, Color edge, int radius) {
            this.fill = fill;
            this.edge = edge;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0, 0, pale(fill, 0.05f), 0, getHeight(), fill));
            g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            // A hairline highlight keeps the corner reading as a bevel instead of a flat box.
            g.setColor(new Color(255, 255, 255, 8));
            g.drawRoundRect(0, 0, getWidth() - 3, getHeight() - 3, radius, radius);
            if (edge != null) {
                g.setColor(edge);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static final class NavLink extends JButton {
        private boolean active;

        NavLink(String text) {
            super(text);
            setForeground(MUTED);
            setFont(font(Font.BOLD, 17));
            setBorder(BorderFactory.createEmptyBorder(13, 22, 13, 22));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setActive(boolean value) {
            active = value;
            setForeground(value ? Color.WHITE : new Color(0xD6E3F1));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (active || getModel().isRollover()) {
                g.setColor(active ? new Color(0xB00A67A8, true) : new Color(0x553C6F9A, true));
                g.fillRoundRect(1, 3, getWidth() - 2, getHeight() - 6, 24, 24);
                if (active) { g.setColor(new Color(85, 178, 238, 125)); g.drawRoundRect(1, 3, getWidth() - 3, getHeight() - 7, 24, 24); }
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    static final class GlowButton extends JButton {
        GlowButton(String text) {
            super(text);
            setForeground(Color.WHITE);
            setFont(font(Font.BOLD, 20));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            boolean hover = getModel().isRollover() && isEnabled();

            // Outer glow
            for (int i = 4; i >= 1; i--) {
                g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), hover ? 10 : 6));
                g.fillRoundRect(-i, -i, w + i * 2, h + i * 2, 14 + i * 2, 14 + i * 2);
            }
            Color top = isEnabled() ? (hover ? new Color(0x1497EA) : new Color(0x087BC6)) : new Color(0x1A3044);
            Color bottom = isEnabled() ? (hover ? new Color(0x086BAE) : ACCENT_DEEP) : new Color(0x13273A);
            Color mid = isEnabled() ? (hover ? new Color(0x0B83D0) : new Color(0x086EB4)) : new Color(0x162C40);
            g.setPaint(new java.awt.LinearGradientPaint(0, 0, 0, h, new float[]{0f, 0.55f, 1f},
                new Color[]{top, mid, bottom}));
            g.fillRoundRect(0, 0, w, h, 16, 16);
            // A soft sheen across the top half, so the red reads as a lit surface, not a flat block.
            g.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 25), 0, h * 0.55f,
                new Color(255, 255, 255, 0)));
            g.fillRoundRect(0, 0, w, (int) (h * 0.55f), 16, 16);
            g.setColor(new Color(255, 255, 255, 38));
            g.drawRoundRect(0, 0, w - 1, h - 1, 16, 16);
            g.setColor(isEnabled() ? Color.WHITE : MUTED);
            g.setFont(getFont());
            FontMetrics fm = g.getFontMetrics();
            int textX = (w - fm.stringWidth(getText())) / 2;
            int textY = (h - fm.getHeight()) / 2 + fm.getAscent();
            g.drawString(getText(), textX, textY);
            g.dispose();
        }
    }

    static final class RoundedButton extends JButton {
        private final Color background;
        private final Color edge;
        private final Color textColor;
        private final int radius;

        RoundedButton(String text, Color background, Color edge, Color textColor, int radius, int padding) {
            super(text);
            this.background = background;
            this.edge = edge;
            this.textColor = textColor;
            this.radius = radius;
            setForeground(textColor);
            setFont(font(Font.BOLD, 12));
            setBorder(BorderFactory.createEmptyBorder(6, padding + (iconKind > 0 ? 12 : 0), 6, padding));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        int iconKind = -1;

        void setIconKind(int kind) {
            iconKind = kind;
            setBorder(BorderFactory.createEmptyBorder(6, 30, 6, 12));
            setHorizontalAlignment(JButton.LEFT);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = background;
            if (!isEnabled()) {
                fill = new Color(0x1A1B1E);
            } else if (getModel().isRollover()) {
                fill = background.brighter();
            }
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), radius, radius);
            if (edge != null) {
                g.setColor(edge);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, radius, radius);
            }
            if (iconKind > 0) {
                Graphics2D iconG = (Graphics2D) g.create();
                iconG.translate(10, (getHeight() - 12) / 2f);
                Glyph.paint(iconG, iconKind, 12, isEnabled() ? textColor : DIM);
                iconG.dispose();
            }
            g.dispose();
            setForeground(isEnabled() ? textColor : DIM);
            super.paintComponent(graphics);
        }
    }

    /** Icon-only square button. */
    static final class IconButton extends JButton {
        private final int kind;
        private final int size;

        IconButton(int kind, int size) {
            this.kind = kind;
            this.size = size;
            setPreferredSize(new Dimension(36, 36));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            boolean hover = getModel().isRollover();
            g.setPaint(new GradientPaint(0, 0, hover ? new Color(0x3A1F22) : new Color(0x1E1416),
                0, getHeight(), hover ? new Color(0x221316) : CARD));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 8, 8);
            g.setColor(new Color(255, 255, 255, 10));
            g.drawRoundRect(0, 0, getWidth() - 3, getHeight() - 3, 8, 8);
            g.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            Glyph.paint(g, kind, size, new Color(0xD6D8DC));
            g.dispose();
        }
    }

    static final class ToggleSwitch extends JComponent {
        private boolean on;

        ToggleSwitch(boolean on) {
            this.on = on;
            setPreferredSize(new Dimension(40, 24));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    ToggleSwitch.this.on = !ToggleSwitch.this.on;
                    repaint();
                    for (java.awt.event.ActionListener listener : getListeners(java.awt.event.ActionListener.class)) {
                        listener.actionPerformed(new java.awt.event.ActionEvent(
                            ToggleSwitch.this, java.awt.event.ActionEvent.ACTION_PERFORMED, "toggle"));
                    }
                }
            });
        }

        boolean isSelected() {
            return on;
        }

        void setSelected(boolean selected) {
            on = selected;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(on ? ACCENT : new Color(0x2C2325));
            g.fillRoundRect(0, 2, getWidth(), getHeight() - 6, getHeight(), getHeight());
            int knob = getHeight() - 8;
            int x = on ? getWidth() - knob - 4 : 4;
            g.setColor(Color.WHITE);
            g.fillOval(x, 4, knob, knob);
            g.dispose();
        }
    }

    /** Checkbox with a painted green tick, used for "Show advanced". */
    static final class Check extends JComponent {
        private final String text;
        private boolean checked;
        private final List<java.awt.event.ActionListener> listeners = new ArrayList<>();

        Check(String text, boolean checked) {
            this.text = text;
            this.checked = checked;
            setPreferredSize(new Dimension(130, 28));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    Check.this.checked = !Check.this.checked;
                    repaint();
                    for (java.awt.event.ActionListener listener : listeners) {
                        listener.actionPerformed(new java.awt.event.ActionEvent(
                            Check.this, java.awt.event.ActionEvent.ACTION_PERFORMED, "check"));
                    }
                }
            });
        }

        boolean isChecked() {
            return checked;
        }

        void addActionListener(java.awt.event.ActionListener listener) {
            listeners.add(listener);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int box = 16;
            int y = (getHeight() - box) / 2;
            g.setColor(checked ? ACCENT : new Color(0x241B1D));
            g.fillRoundRect(0, y, box, box, 4, 4);
            if (!checked) {
                g.setColor(new Color(0x3A3D42));
                g.drawRoundRect(0, y, box - 1, box - 1, 4, 4);
            } else {
                g.translate(3, y + 3);
                Glyph.paint(g, Glyph.CHECK, 12, Color.WHITE);
                g.translate(-3, -(y + 3));
            }
            g.setColor(TEXT);
            g.setFont(font(Font.PLAIN, 11));
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, box + 8, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }

    static final class DarkSliderUI extends BasicSliderUI {
        DarkSliderUI(JSlider slider) {
            super(slider);
        }

        @Override
        public void paintTrack(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int height = 4;
            int y = trackRect.y + (trackRect.height - height) / 2;
            g.setColor(new Color(0x263B50));
            g.fillRoundRect(trackRect.x, y, trackRect.width, height, height, height);
            int filled = thumbRect.x + thumbRect.width / 2 - trackRect.x;
            g.setColor(ACCENT);
            g.fillRoundRect(trackRect.x, y, Math.max(height, filled), height, height, height);
            g.dispose();
        }

        @Override
        public void paintThumb(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.WHITE);
            g.fillOval(thumbRect.x + 2, thumbRect.y + 2, thumbRect.width - 4, thumbRect.height - 4);
            g.dispose();
        }
    }

    static final class DarkScrollBarUI extends BasicScrollBarUI {
        @Override
        protected void configureScrollBarColors() {
            thumbColor = new Color(0x33363C);
            trackColor = BG;
        }

        @Override
        protected JButton createDecreaseButton(int orientation) {
            return zeroButton();
        }

        @Override
        protected JButton createIncreaseButton(int orientation) {
            return zeroButton();
        }

        private JButton zeroButton() {
            JButton button = new JButton();
            button.setPreferredSize(new Dimension(0, 0));
            button.setMinimumSize(new Dimension(0, 0));
            button.setMaximumSize(new Dimension(0, 0));
            return button;
        }

        @Override
        protected void paintThumb(Graphics g, JComponent component, java.awt.Rectangle bounds) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(thumbColor);
            g2.fillRoundRect(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2, 6, 6);
            g2.dispose();
        }

        @Override
        protected void paintTrack(Graphics g, JComponent component, java.awt.Rectangle bounds) {
            g.setColor(trackColor);
            g.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
        }
    }

    static final class DarkCombo<T> extends JComboBox<T> {
        DarkCombo() {
            setBackground(FIELD);
            setForeground(TEXT);
            setOpaque(false);
            setUI(new javax.swing.plaf.basic.BasicComboBoxUI() {
                @Override
                protected JButton createArrowButton() {
                    JButton arrow = new JButton() {
                        @Override
                        protected void paintComponent(Graphics g) {
                            Graphics2D g2 = (Graphics2D) g.create();
                            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                                RenderingHints.VALUE_ANTIALIAS_ON);
                            g2.setColor(MUTED);
                            int cx = getWidth() / 2;
                            int cy = getHeight() / 2 - 1;
                            g2.drawLine(cx - 4, cy - 2, cx, cy + 2);
                            g2.drawLine(cx, cy + 2, cx + 4, cy - 2);
                            g2.dispose();
                        }
                    };
                    arrow.setPreferredSize(new Dimension(22, 16));
                    arrow.setContentAreaFilled(false);
                    arrow.setBorderPainted(false);
                    arrow.setFocusPainted(false);
                    return arrow;
                }

                @Override
                public void paintCurrentValueBackground(Graphics g, java.awt.Rectangle bounds,
                                                        boolean hasFocus) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(FIELD);
                    g2.fillRoundRect(bounds.x, bounds.y, bounds.width, bounds.height, 7, 7);
                    g2.setColor(BORDER);
                    g2.drawRoundRect(bounds.x, bounds.y, bounds.width - 1, bounds.height - 1, 7, 7);
                    g2.dispose();
                }
            });
        }
    }

    static final class DarkCellRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean selected, boolean focused) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, selected, focused);
            label.setBackground(selected ? ACCENT_DEEP : new Color(0x0C2035));
            label.setForeground(selected ? Color.WHITE : TEXT);
            label.setOpaque(true);
            label.setBorder(BorderFactory.createEmptyBorder(7, 11, 7, 11));
            label.setFont(font(Font.PLAIN, 13));
            return label;
        }
    }

    /* ── glyph painting ──────────────────────────────────────────────────── */

    private static final class GlyphLabel extends JComponent {
        private final int kind;
        private final Color color;

        GlyphLabel(int kind, int size, Color color) {
            this.kind = kind;
            this.color = color;
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int size = Math.min(getWidth(), getHeight());
            g.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
            Glyph.paint(g, kind, size, color);
            g.dispose();
        }
    }

    /** A blocky player head, standing in for a skin render. */
    private static final class SkinHead extends JComponent {
        SkinHead(int size) {
            setPreferredSize(new Dimension(size, size));
            setMinimumSize(new Dimension(size, size));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0x2A2C31));
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 4, 4);
            g.setColor(new Color(0x8B5E3C));
            g.fillRect(2, 2, getWidth() - 4, getHeight() - 4);
            g.setColor(new Color(0x3A2A20));
            g.fillRect(2, 2, getWidth() - 4, getHeight() / 3);
            g.setColor(new Color(0x1B1B1F));
            g.fillRect(getWidth() / 3, getHeight() / 2, getWidth() / 6, getHeight() / 8);
            g.fillRect(getWidth() / 2, getHeight() / 2, getWidth() / 6, getHeight() / 8);
            g.dispose();
        }
    }

    /* ── utility methods ─────────────────────────────────────────────────── */

    private static Color pale(Color color, float factor) {
        int r = Math.min(255, Math.max(0, (int) (color.getRed() + 255 * factor)));
        int g = Math.min(255, Math.max(0, (int) (color.getGreen() + 255 * factor)));
        int b = Math.min(255, Math.max(0, (int) (color.getBlue() + 255 * factor)));
        return new Color(r, g, b);
    }

    private static Font font(int style, int size) {
        return new Font("Inter", style, size);
    }

    private static Font mono(int size) {
        return new Font("Consolas", Font.PLAIN, size);
    }

    private static JLabel label(String text, Color color, int fontStyle, int fontSize) {
        JLabel label = new JLabel(text);
        label.setForeground(color);
        label.setFont(font(fontStyle, fontSize));
        return label;
    }

    private static JLabel label(String text, Font font) {
        JLabel label = new JLabel(text);
        label.setFont(font);
        return label;
    }

    private static String shorten(String s, int max) {
        if (s.length() <= max) return s;
        return s.substring(0, max - 1) + "\u2026";
    }

    private static int parseSize(String text, int fallback) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private Path logDirectory() {
        return gameDir.resolve("logs");
    }

    private JTextField field(String text, int width) {
        JTextField field = new JTextField(text) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(FIELD);
                g.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
                g.setColor(BORDER);
                g.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 9, 9);
                g.dispose();
                super.paintComponent(graphics);
            }
        };
        field.setBackground(FIELD);
        field.setForeground(TEXT);
        field.setCaretColor(ACCENT);
        field.setOpaque(false);
        field.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        field.setFont(font(Font.PLAIN, 11));
        field.setPreferredSize(new Dimension(width, 36));
        field.setMinimumSize(new Dimension(width, 36));
        return field;
    }

    private void setIcon(JFrame frame) {
        try {
            BufferedImage img = ImageIO.read(getClass().getResourceAsStream("/logo.png"));
            if (img != null) {
                frame.setIconImage(img);
            }
        } catch (Exception e) {
            // Ignore - icon is optional
        }
    }

    private void openPath(Path path) {
        if (path == null) return;
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(path.toFile());
            } else {
                JOptionPane.showMessageDialog(frame, "Cannot open " + path,
                    "Desktop not supported", JOptionPane.WARNING_MESSAGE);
            }
        } catch (Exception e) {
            appendLog("[open] failed: " + e.getMessage());
            JOptionPane.showMessageDialog(frame, "Could not open " + path,
                "Open failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void paintServerBackdrop(Graphics2D g, int w, int h, String name) {
        // Simple gradient backdrop based on the server name hash
        int hash = name == null ? 0 : name.hashCode();
        Color c1 = new Color(0x0C2947);
        Color c2 = new Color(0x251F23);
        g.setPaint(new GradientPaint(0, 0, c1, w, h, c2));
        g.fillRect(0, 0, w, h);
        // Subtle accent tint
        g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 15));
        g.fillRect(0, 0, w, h);
    }

    /* ── Glyph icon constants and painter ────────────────────────────────── */

    static final class Glyph {
        static final int PERSON = 0;
        static final int CPU = 1;
        static final int CUBE = 2;
        static final int FOLDER = 3;
        static final int CHECK = 4;
        static final int REFRESH = 5;
        static final int PLAY = 6;
        static final int SHIELD = 7;
        static final int TERMINAL = 8;
        static final int SPARK = 9;
        static final int RAM = 10;
        static final int MONITOR = 11;

        static void paint(Graphics2D g, int kind, int size, Color color) {
            g.setColor(color);
            g.setStroke(new BasicStroke(Math.max(1, size / 10f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case PERSON: {
                    int r = size / 4;
                    g.drawOval(size / 2 - r, size / 4 - r, r * 2, r * 2);
                    g.drawArc(size / 4, size / 2, size / 2, size / 3, 0, 180);
                    break;
                }
                case CPU: {
                    int pad = size / 6;
                    g.drawRoundRect(pad, pad, size - 2 * pad, size - 2 * pad, 3, 3);
                    g.drawLine(size / 2, pad, size / 2, 0);
                    g.drawLine(size / 2, size - pad, size / 2, size);
                    g.drawLine(pad, size / 2, 0, size / 2);
                    g.drawLine(size - pad, size / 2, size, size / 2);
                    break;
                }
                case CUBE: {
                    int pad = size / 6;
                    g.drawRoundRect(pad, pad, size - 2 * pad, size - 2 * pad, 3, 3);
                    g.drawLine(pad, size / 2, size - pad, size / 2);
                    g.drawLine(size / 2, pad, size / 2, size - pad);
                    break;
                }
                case FOLDER: {
                    int pad = size / 8;
                    g.drawRoundRect(pad, size / 3, size - 2 * pad, size / 2, 3, 3);
                    g.drawLine(pad, size / 3, size / 3, size / 4);
                    g.drawLine(size / 3, size / 4, size / 2, size / 4);
                    break;
                }
                case CHECK: {
                    int s = size / 4;
                    g.drawLine(s, size / 2, size / 2, size - s);
                    g.drawLine(size / 2, size - s, size - s, s);
                    break;
                }
                case REFRESH: {
                    g.drawArc(size / 6, size / 6, size * 2 / 3, size * 2 / 3, 30, 300);
                    g.drawLine(size * 2 / 3 + size / 6, size / 6, size * 2 / 3 + size / 6 + 2, size / 6 + 4);
                    break;
                }
                case PLAY: {
                    int[] xs = {size / 3, size - size / 4, size / 3};
                    int[] ys = {size / 4, size / 2, size - size / 4};
                    g.fillPolygon(xs, ys, 3);
                    break;
                }
                case SHIELD: {
                    int[] xs = {size / 2, size / 4, size / 4, size / 2, size * 3 / 4, size * 3 / 4};
                    int[] ys = {size / 8, size / 3, size * 5 / 8, size - size / 8, size * 5 / 8, size / 3};
                    g.drawPolygon(xs, ys, 6);
                    break;
                }
                case TERMINAL: {
                    int pad = size / 6;
                    g.drawRoundRect(pad, pad, size - 2 * pad, size - 2 * pad, 3, 3);
                    g.drawLine(pad + 2, size / 2, size / 2, size / 2 + 2);
                    g.drawLine(size / 2, size / 2 + 2, size - pad - 2, size / 2);
                    break;
                }
                case SPARK: {
                    int c = size / 2;
                    g.drawLine(c, 0, c, size);
                    g.drawLine(0, c, size, c);
                    g.drawLine(size / 4, size / 4, 3 * size / 4, 3 * size / 4);
                    g.drawLine(3 * size / 4, size / 4, size / 4, 3 * size / 4);
                    break;
                }
                case RAM: {
                    int pad = size / 8;
                    g.drawRoundRect(pad, size / 3, size - 2 * pad, size / 3, 2, 2);
                    g.drawLine(size / 2, size / 3 + 2, size / 2, size * 2 / 3 - 2);
                    break;
                }
                case MONITOR: {
                    int pad = size / 8;
                    g.drawRoundRect(pad, pad, size - 2 * pad, size * 2 / 3, 3, 3);
                    g.drawLine(size / 2, size * 2 / 3 + pad, size / 2, size - pad);
                    g.drawLine(size / 4, size - pad, 3 * size / 4, size - pad);
                    break;
                }
                default: {
                    g.fillOval(size / 4, size / 4, size / 2, size / 2);
                    break;
                }
            }
        }
    }
}
