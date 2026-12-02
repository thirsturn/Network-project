import common.Config;
import http.HistoryClient;
import multicast.AnnouncementListener;
import tcp.ChatClient;
import tls.AuthClient;
import udp.StatusListener;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.Style;
import javax.swing.text.StyleConstants;
import javax.swing.text.StyledDocument;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.net.SocketException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Campus Collaboration Hub - Java Swing Desktop Client.
 *
 * Uses all five real Java networking modules directly (no web proxy/bridge):
 * 1. TLS Auth      - tls.AuthClient (port 5443)
 * 2. TCP Chat      - tcp.ChatClient (port 5000)
 * 3. UDP Presence  - udp.StatusListener (ephemeral port <- server port 5001)
 * 4. HTTP History  - http.HistoryClient (GET http://localhost:8080/messages)
 * 5. Multicast     - multicast.AnnouncementListener (230.0.0.1:5002)
 */
public class GuiClient extends JFrame {

    // Modern dark slate palette
    private static final Color BG_DARK = new Color(15, 23, 42);
    private static final Color BG_PANEL = new Color(30, 41, 59);
    private static final Color BG_INPUT = new Color(51, 65, 85);
    private static final Color BORDER_COLOR = new Color(71, 85, 105);
    private static final Color TEXT_PRIMARY = new Color(248, 250, 252);
    private static final Color TEXT_MUTED = new Color(148, 163, 184);
    private static final Color ACCENT_BLUE = new Color(56, 189, 248);
    private static final Color ACCENT_BLUE_BTN = new Color(14, 165, 233);
    private static final Color ACCENT_GREEN = new Color(34, 197, 94);
    private static final Color ACCENT_RED = new Color(239, 68, 68);
    private static final Color ACCENT_AMBER = new Color(245, 158, 11);
    private static final Color BANNER_BG = new Color(69, 45, 12);

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Pattern JSON_MSG_PATTERN = Pattern.compile(
            "\\{\\s*\"sender\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"\\s*,\\s*\"text\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"\\s*,\\s*\"timestamp\"\\s*:\\s*\"((?:\\\\.|[^\"])*)\"\\s*}"
    );

    // Networking components
    private final ChatClient chatClient;
    private StatusListener statusListener;
    private AnnouncementListener announcementListener;
    private int localUdpPort = -1;
    private String currentUsername = null;
    private final Set<String> onlineUsers = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    // Header & status pills
    private JLabel tlsBadge;
    private JLabel tcpBadge;
    private JLabel udpBadge;
    private JLabel multicastBadge;

    // Announcement banner
    private JPanel announcementBanner;
    private JLabel announcementBannerLabel;

    // Login / account bar
    private JTextField usernameField;
    private JPasswordField passwordField;
    private JButton loginButton;
    private JButton logoutButton;
    private JLabel loginStatusLabel;

    // Chat area
    private JTextPane chatPane;
    private StyledDocument chatDoc;
    private JTextField messageField;
    private JButton sendButton;

    // Right sidebar
    private DefaultListModel<String> onlineListModel;
    private DefaultListModel<String> announcementListModel;

    public GuiClient() {
        super("Campus Collaboration Hub");
        this.chatClient = new ChatClient(Config.DEFAULT_HOST, Config.CHAT_TCP_PORT);

        configureUiDefaults();
        buildLayout();
        wireChatCallbacks();
        startBackgroundListeners();
        setupWindowLifecycle();
    }

    private void configureUiDefaults() {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setSize(980, 660);
        setMinimumSize(new Dimension(780, 520));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_DARK);
        setLayout(new BorderLayout(0, 0));
    }

    private void buildLayout() {
        JPanel topWrapper = new JPanel();
        topWrapper.setLayout(new BoxLayout(topWrapper, BoxLayout.Y_AXIS));
        topWrapper.setBackground(BG_DARK);

        topWrapper.add(buildHeaderBar());
        topWrapper.add(buildLoginBar());
        topWrapper.add(buildAnnouncementBanner());

        add(topWrapper, BorderLayout.NORTH);

        // Center chat + right sidebar
        JSplitPane splitPane = new JSplitPane(
                JSplitPane.HORIZONTAL_SPLIT,
                buildChatPanel(),
                buildSidebarPanel()
        );
        splitPane.setResizeWeight(0.74);
        splitPane.setDividerSize(5);
        splitPane.setBorder(new EmptyBorder(10, 12, 12, 12));
        splitPane.setBackground(BG_DARK);
        add(splitPane, BorderLayout.CENTER);
    }

    private JPanel buildHeaderBar() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(BG_PANEL);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel titleGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        titleGroup.setOpaque(false);

        JLabel title = new JLabel("Campus Collaboration Hub");
        title.setFont(new Font("SansSerif", Font.BOLD, 16));
        title.setForeground(TEXT_PRIMARY);
        titleGroup.add(title);

        tlsBadge = createBadge("TLS :5443", false);
        tcpBadge = createBadge("TCP :5000", false);
        udpBadge = createBadge("UDP :--", false);
        multicastBadge = createBadge("Multicast :5002", false);

        titleGroup.add(tlsBadge);
        titleGroup.add(tcpBadge);
        titleGroup.add(udpBadge);
        titleGroup.add(multicastBadge);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        JButton historyBtn = createButton("History (HTTP)", BG_INPUT, TEXT_PRIMARY);
        historyBtn.addActionListener(e -> openHistoryDialog());

        JButton announceBtn = createButton("Admin Announce", new Color(180, 83, 9), TEXT_PRIMARY);
        announceBtn.addActionListener(e -> AnnouncementGui.openWindow(this));

        actions.add(historyBtn);
        actions.add(announceBtn);

        header.add(titleGroup, BorderLayout.WEST);
        header.add(actions, BorderLayout.EAST);
        return header;
    }

    private JPanel buildLoginBar() {
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        bar.setBackground(BG_DARK);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR));

        JLabel userLabel = new JLabel("Username:");
        userLabel.setForeground(TEXT_MUTED);
        userLabel.setFont(new Font("SansSerif", Font.PLAIN, 13));

        usernameField = createTextField(12);
        usernameField.setToolTipText("Demo users: alice, bob, kaveen");

        JLabel passLabel = new JLabel("Password:");
        passLabel.setForeground(TEXT_MUTED);
        passLabel.setFont(new Font("SansSerif", Font.PLAIN, 13));

        passwordField = new JPasswordField(12);
        styleInput(passwordField);
        passwordField.setToolTipText("alice/bob: password123 | kaveen: test123");

        loginButton = createButton("Login (TLS)", ACCENT_BLUE_BTN, Color.WHITE);
        logoutButton = createButton("Logout", new Color(185, 28, 28), Color.WHITE);
        logoutButton.setEnabled(false);

        loginStatusLabel = new JLabel("Not signed in  (Demo: alice/password123, bob/password123, kaveen/test123)");
        loginStatusLabel.setForeground(TEXT_MUTED);
        loginStatusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        loginButton.addActionListener(e -> performLogin());
        passwordField.addActionListener(e -> performLogin());
        logoutButton.addActionListener(e -> performLogout());

        bar.add(userLabel);
        bar.add(usernameField);
        bar.add(passLabel);
        bar.add(passwordField);
        bar.add(loginButton);
        bar.add(logoutButton);
        bar.add(loginStatusLabel);

        return bar;
    }

    private JPanel buildAnnouncementBanner() {
        announcementBanner = new JPanel(new BorderLayout(8, 0));
        announcementBanner.setBackground(BANNER_BG);
        announcementBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, ACCENT_AMBER),
                new EmptyBorder(7, 14, 7, 14)
        ));

        announcementBannerLabel = new JLabel("");
        announcementBannerLabel.setForeground(new Color(254, 243, 199));
        announcementBannerLabel.setFont(new Font("SansSerif", Font.BOLD, 13));

        JButton dismissBtn = createButton("Dismiss", BG_PANEL, TEXT_MUTED);
        dismissBtn.setBorder(new EmptyBorder(3, 8, 3, 8));
        dismissBtn.addActionListener(e -> announcementBanner.setVisible(false));

        announcementBanner.add(announcementBannerLabel, BorderLayout.CENTER);
        announcementBanner.add(dismissBtn, BorderLayout.EAST);
        announcementBanner.setVisible(false);
        return announcementBanner;
    }

    private JPanel buildChatPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(BG_PANEL);
        panel.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(10, 10, 10, 10)
        ));

        JLabel heading = new JLabel("Live Chat (TCP Port " + Config.CHAT_TCP_PORT + ")");
        heading.setForeground(ACCENT_BLUE);
        heading.setFont(new Font("SansSerif", Font.BOLD, 13));
        panel.add(heading, BorderLayout.NORTH);

        chatPane = new JTextPane();
        chatPane.setEditable(false);
        chatPane.setBackground(BG_DARK);
        chatPane.setForeground(TEXT_PRIMARY);
        chatPane.setFont(new Font("SansSerif", Font.PLAIN, 14));
        chatPane.setBorder(new EmptyBorder(8, 10, 8, 10));
        chatDoc = chatPane.getStyledDocument();

        JScrollPane scrollPane = new JScrollPane(chatPane);
        scrollPane.setBorder(new LineBorder(BORDER_COLOR, 1));
        scrollPane.getViewport().setBackground(BG_DARK);
        panel.add(scrollPane, BorderLayout.CENTER);

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setOpaque(false);

        messageField = createTextField(0);
        messageField.setEnabled(false);
        messageField.addActionListener(e -> sendCurrentMessage());

        sendButton = createButton("Send (TCP)", ACCENT_BLUE_BTN, Color.WHITE);
        sendButton.setEnabled(false);
        sendButton.addActionListener(e -> sendCurrentMessage());

        inputRow.add(messageField, BorderLayout.CENTER);
        inputRow.add(sendButton, BorderLayout.EAST);
        panel.add(inputRow, BorderLayout.SOUTH);

        appendStyled("[System] Welcome! Sign in with TLS above to join the TCP chat.\n", TEXT_MUTED, false, true);
        return panel;
    }

    private JPanel buildSidebarPanel() {
        JPanel sidebar = new JPanel(new GridLayout(2, 1, 0, 10));
        sidebar.setBackground(BG_DARK);
        sidebar.setPreferredSize(new Dimension(250, 0));

        // Online users card (UDP)
        JPanel onlineCard = new JPanel(new BorderLayout(0, 6));
        onlineCard.setBackground(BG_PANEL);
        onlineCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(10, 10, 10, 10)
        ));

        JLabel onlineHeading = new JLabel("Online Users (UDP)");
        onlineHeading.setForeground(ACCENT_GREEN);
        onlineHeading.setFont(new Font("SansSerif", Font.BOLD, 13));
        onlineCard.add(onlineHeading, BorderLayout.NORTH);

        onlineListModel = new DefaultListModel<>();
        JList<String> onlineList = new JList<>(onlineListModel);
        onlineList.setBackground(BG_DARK);
        onlineList.setForeground(ACCENT_GREEN);
        onlineList.setFont(new Font("SansSerif", Font.BOLD, 13));
        onlineList.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane onlineScroll = new JScrollPane(onlineList);
        onlineScroll.setBorder(new LineBorder(BORDER_COLOR, 1));
        onlineCard.add(onlineScroll, BorderLayout.CENTER);

        // Announcements card (Multicast)
        JPanel annCard = new JPanel(new BorderLayout(0, 6));
        annCard.setBackground(BG_PANEL);
        annCard.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(10, 10, 10, 10)
        ));

        JLabel annHeading = new JLabel("Announcements (Multicast)");
        annHeading.setForeground(ACCENT_AMBER);
        annHeading.setFont(new Font("SansSerif", Font.BOLD, 13));
        annCard.add(annHeading, BorderLayout.NORTH);

        announcementListModel = new DefaultListModel<>();
        JList<String> annList = new JList<>(announcementListModel);
        annList.setBackground(BG_DARK);
        annList.setForeground(new Color(253, 230, 138));
        annList.setFont(new Font("SansSerif", Font.PLAIN, 12));
        annList.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane annScroll = new JScrollPane(annList);
        annScroll.setBorder(new LineBorder(BORDER_COLOR, 1));
        annCard.add(annScroll, BorderLayout.CENTER);

        sidebar.add(onlineCard);
        sidebar.add(annCard);
        return sidebar;
    }

    private void wireChatCallbacks() {
        chatClient.setOnMessageReceived(msg -> SwingUtilities.invokeLater(() -> {
            String time = LocalTime.now().format(TIME_FMT);
            boolean isSelf = currentUsername != null && msg.startsWith("[" + currentUsername + "]:");
            appendStyled("[" + time + "] ", TEXT_MUTED, false, false);
            appendStyled(msg + "\n", isSelf ? ACCENT_BLUE : TEXT_PRIMARY, isSelf, false);
        }));

        chatClient.setOnSystemNotification(notification -> SwingUtilities.invokeLater(() -> {
            String time = LocalTime.now().format(TIME_FMT);
            appendStyled("[" + time + "] " + notification + "\n", TEXT_MUTED, false, true);
        }));

        chatClient.setOnDisconnected(() -> SwingUtilities.invokeLater(() -> {
            if (currentUsername != null) {
                appendStyled("[System] Disconnected from Chat Server.\n", ACCENT_RED, false, true);
            }
            resetLoggedOutUi();
        }));
    }

    private void startBackgroundListeners() {
        // Member 2: UDP Status Listener
        try {
            statusListener = new StatusListener();
            statusListener.setOnStatusChange((user, isOnline) -> SwingUtilities.invokeLater(() -> {
                if (isOnline) {
                    onlineUsers.add(user);
                    appendStyled("[UDP Status] " + user + " is now online\n", ACCENT_GREEN, false, true);
                } else {
                    onlineUsers.remove(user);
                    appendStyled("[UDP Status] " + user + " went offline\n", ACCENT_RED, false, true);
                }
                refreshOnlineList();
            }));
            statusListener.start();
            localUdpPort = statusListener.getPort();
            udpBadge.setText("UDP :" + localUdpPort);
            setBadgeActive(udpBadge, true);
        } catch (SocketException e) {
            localUdpPort = -1;
            appendStyled("[UDP] Could not start StatusListener: " + e.getMessage() + "\n", ACCENT_RED, false, true);
        }

        // Member 5: Multicast Announcement Listener
        announcementListener = new AnnouncementListener(text -> SwingUtilities.invokeLater(() -> {
            String time = LocalTime.now().format(TIME_FMT);
            announcementBannerLabel.setText("ANNOUNCEMENT (" + time + "):  " + text);
            announcementBanner.setVisible(true);
            announcementListModel.add(0, "[" + time + "] " + text);
            appendStyled("[" + time + "] [ANNOUNCEMENT]: " + text + "\n", ACCENT_AMBER, true, false);
        }));
        Thread annThread = new Thread(announcementListener, "gui-multicast-listener");
        annThread.setDaemon(true);
        annThread.start();
        setBadgeActive(multicastBadge, true);
    }

    private void performLogin() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword()).trim();

        if (username.isEmpty() || password.isEmpty()) {
            loginStatusLabel.setText("Enter both username and password.");
            loginStatusLabel.setForeground(ACCENT_AMBER);
            return;
        }

        loginButton.setEnabled(false);
        usernameField.setEnabled(false);
        passwordField.setEnabled(false);
        loginStatusLabel.setText("Authenticating over TLS...");
        loginStatusLabel.setForeground(ACCENT_BLUE);

        new Thread(() -> {
            String token;
            try {
                // Member 4: TLS Login
                token = AuthClient.login(username, password);
            } catch (IOException ex) {
                SwingUtilities.invokeLater(() -> {
                    loginStatusLabel.setText("TLS Error: " + ex.getMessage());
                    loginStatusLabel.setForeground(ACCENT_RED);
                    enableLoginInputs(true);
                    appendStyled("[TLS] Authentication error: " + ex.getMessage()
                            + " (Make sure Main server is running)\n", ACCENT_RED, false, true);
                });
                return;
            }

            if (token == null) {
                SwingUtilities.invokeLater(() -> {
                    loginStatusLabel.setText("Invalid username or password.");
                    loginStatusLabel.setForeground(ACCENT_RED);
                    enableLoginInputs(true);
                    appendStyled("[TLS] Login rejected for '" + username + "'.\n", ACCENT_RED, false, true);
                });
                return;
            }

            // Member 1: TCP Chat connect (sending TLS token + Member 2 UDP port)
            boolean connected = chatClient.connect(token, localUdpPort);
            SwingUtilities.invokeLater(() -> {
                if (connected) {
                    currentUsername = username;
                    setTitle("Campus Collaboration Hub — " + username);
                    setBadgeActive(tlsBadge, true);
                    setBadgeActive(tcpBadge, true);
                    logoutButton.setEnabled(true);
                    messageField.setEnabled(true);
                    sendButton.setEnabled(true);
                    passwordField.setText("");
                    loginStatusLabel.setText("Signed in as " + username + " (TLSv1.3)");
                    loginStatusLabel.setForeground(ACCENT_GREEN);

                    onlineUsers.add(username);
                    refreshOnlineList();

                    appendStyled("[TLS + TCP] Logged in as '" + username + "'. Ready to chat!\n",
                            ACCENT_GREEN, true, false);
                    messageField.requestFocusInWindow();
                } else {
                    loginStatusLabel.setText("TCP connection failed.");
                    loginStatusLabel.setForeground(ACCENT_RED);
                    enableLoginInputs(true);
                }
            });
        }, "gui-login-worker").start();
    }

    private void performLogout() {
        logoutButton.setEnabled(false);
        new Thread(() -> {
            chatClient.disconnect();
            SwingUtilities.invokeLater(() -> {
                appendStyled("[System] Logged out.\n", TEXT_MUTED, false, true);
                resetLoggedOutUi();
            });
        }, "gui-logout-worker").start();
    }

    private void resetLoggedOutUi() {
        currentUsername = null;
        setTitle("Campus Collaboration Hub");
        setBadgeActive(tlsBadge, false);
        setBadgeActive(tcpBadge, false);
        enableLoginInputs(true);
        logoutButton.setEnabled(false);
        messageField.setEnabled(false);
        sendButton.setEnabled(false);
        loginStatusLabel.setText("Disconnected");
        loginStatusLabel.setForeground(TEXT_MUTED);
        onlineUsers.clear();
        refreshOnlineList();
    }

    private void enableLoginInputs(boolean enabled) {
        loginButton.setEnabled(enabled);
        usernameField.setEnabled(enabled);
        passwordField.setEnabled(enabled);
    }

    private void sendCurrentMessage() {
        String text = messageField.getText().trim();
        if (text.isEmpty() || !chatClient.isConnected()) {
            return;
        }
        messageField.setText("");
        new Thread(() -> chatClient.sendMessage(text), "gui-send-worker").start();
    }

    /**
     * Fetches message history over HTTP (Member 3) and displays formatted + raw JSON views.
     */
    private void openHistoryDialog() {
        JDialog dialog = new JDialog(this, "Message History — HTTP GET " + HistoryClient.defaultMessagesUrl(), false);
        dialog.setSize(640, 440);
        dialog.setLocationRelativeTo(this);
        dialog.getContentPane().setBackground(BG_DARK);
        dialog.setLayout(new BorderLayout(8, 8));

        JTextArea formattedArea = new JTextArea("Fetching message history over HTTP...");
        formattedArea.setEditable(false);
        formattedArea.setBackground(BG_DARK);
        formattedArea.setForeground(TEXT_PRIMARY);
        formattedArea.setFont(new Font("Monospaced", Font.PLAIN, 13));
        formattedArea.setBorder(new EmptyBorder(10, 10, 10, 10));

        JTextArea rawJsonArea = new JTextArea("Loading...");
        rawJsonArea.setEditable(false);
        rawJsonArea.setLineWrap(true);
        rawJsonArea.setWrapStyleWord(true);
        rawJsonArea.setBackground(BG_DARK);
        rawJsonArea.setForeground(ACCENT_BLUE);
        rawJsonArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        rawJsonArea.setBorder(new EmptyBorder(10, 10, 10, 10));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Formatted Messages", new JScrollPane(formattedArea));
        tabs.addTab("Raw JSON (HTTP Response)", new JScrollPane(rawJsonArea));

        JPanel bottomBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
        bottomBar.setBackground(BG_PANEL);

        JButton refreshBtn = createButton("Refresh (GET /messages)", ACCENT_BLUE_BTN, Color.WHITE);
        JButton closeBtn = createButton("Close", BG_INPUT, TEXT_PRIMARY);
        closeBtn.addActionListener(e -> dialog.dispose());

        Runnable loadHistory = () -> {
            refreshBtn.setEnabled(false);
            formattedArea.setText("Loading from " + HistoryClient.defaultMessagesUrl() + " ...");
            new Thread(() -> {
                try {
                    String json = new HistoryClient().fetchHistory();
                    String formatted = formatHistoryJson(json);
                    SwingUtilities.invokeLater(() -> {
                        formattedArea.setText(formatted);
                        rawJsonArea.setText(json);
                        refreshBtn.setEnabled(true);
                    });
                } catch (Exception ex) {
                    SwingUtilities.invokeLater(() -> {
                        formattedArea.setText("Failed to load HTTP history:\n" + ex.getMessage()
                                + "\n\nMake sure Main server (HistoryServer on port "
                                + Config.REST_HTTP_PORT + ") is running.");
                        rawJsonArea.setText("Error: " + ex.getMessage());
                        refreshBtn.setEnabled(true);
                    });
                }
            }, "gui-http-history-worker").start();
        };

        refreshBtn.addActionListener(e -> loadHistory.run());
        bottomBar.add(refreshBtn);
        bottomBar.add(closeBtn);

        dialog.add(tabs, BorderLayout.CENTER);
        dialog.add(bottomBar, BorderLayout.SOUTH);
        dialog.setVisible(true);
        loadHistory.run();
    }

    private String formatHistoryJson(String json) {
        List<String> lines = new ArrayList<>();
        Matcher matcher = JSON_MSG_PATTERN.matcher(json);
        while (matcher.find()) {
            String sender = unescapeJson(matcher.group(1));
            String text = unescapeJson(matcher.group(2));
            String timestamp = unescapeJson(matcher.group(3));
            lines.add("[" + timestamp + "] " + sender + ": " + text);
        }
        if (lines.isEmpty()) {
            return "(No chat messages stored yet.)";
        }
        return String.join("\n", lines);
    }

    private String unescapeJson(String s) {
        return s.replace("\\\"", "\"")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t")
                .replace("\\\\", "\\");
    }

    private void refreshOnlineList() {
        onlineListModel.clear();
        for (String user : onlineUsers) {
            String suffix = user.equalsIgnoreCase(currentUsername) ? " (you)" : "";
            onlineListModel.addElement("●  " + user + suffix);
        }
    }

    private void appendStyled(String text, Color color, boolean bold, boolean italic) {
        Style style = chatPane.addStyle("msgStyle", null);
        StyleConstants.setForeground(style, color);
        StyleConstants.setBold(style, bold);
        StyleConstants.setItalic(style, italic);
        try {
            chatDoc.insertString(chatDoc.getLength(), text, style);
            chatPane.setCaretPosition(chatDoc.getLength());
        } catch (BadLocationException ignored) {
        }
    }

    private void setupWindowLifecycle() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cleanup();
                dispose();
                System.exit(0);
            }
        });
    }

    private void cleanup() {
        chatClient.disconnect();
        if (statusListener != null) {
            statusListener.stop();
        }
        if (announcementListener != null) {
            announcementListener.close();
        }
    }

    private JLabel createBadge(String text, boolean active) {
        JLabel badge = new JLabel(text);
        badge.setOpaque(true);
        badge.setFont(new Font("SansSerif", Font.BOLD, 11));
        badge.setBorder(new EmptyBorder(3, 8, 3, 8));
        setBadgeActive(badge, active);
        return badge;
    }

    private void setBadgeActive(JLabel badge, boolean active) {
        if (active) {
            badge.setBackground(new Color(20, 83, 45));
            badge.setForeground(new Color(134, 239, 172));
        } else {
            badge.setBackground(BG_INPUT);
            badge.setForeground(TEXT_MUTED);
        }
    }

    private JTextField createTextField(int columns) {
        JTextField field = new JTextField(columns);
        styleInput(field);
        return field;
    }

    private void styleInput(JTextField field) {
        field.setBackground(BG_INPUT);
        field.setForeground(TEXT_PRIMARY);
        field.setCaretColor(TEXT_PRIMARY);
        field.setFont(new Font("SansSerif", Font.PLAIN, 13));
        field.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(5, 8, 5, 8)
        ));
    }

    private JButton createButton(String label, Color bg, Color fg) {
        JButton btn = new JButton(label);
        btn.setBackground(bg);
        btn.setForeground(fg);
        btn.setFocusPainted(false);
        btn.setFont(new Font("SansSerif", Font.BOLD, 12));
        btn.setBorder(new EmptyBorder(6, 12, 6, 12));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            GuiClient client = new GuiClient();
            client.setVisible(true);
        });
    }
}
