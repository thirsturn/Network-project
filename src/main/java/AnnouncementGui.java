import common.Config;
import multicast.AnnouncementSender;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.io.IOException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Campus Collaboration Hub - Admin Multicast Announcement GUI (Member 5 demo companion).
 *
 * Sends real UDP Multicast packets ("ANNOUNCE|<text>") to 230.0.0.1:5002 via
 * multicast.AnnouncementSender. Can be launched standalone (`java -cp out AnnouncementGui`)
 * or opened from GuiClient's "Admin Announce" button.
 */
public class AnnouncementGui extends JFrame {

    private static final Color BG_DARK = new Color(15, 23, 42);
    private static final Color BG_PANEL = new Color(30, 41, 59);
    private static final Color BG_INPUT = new Color(51, 65, 85);
    private static final Color BORDER_COLOR = new Color(71, 85, 105);
    private static final Color TEXT_PRIMARY = new Color(248, 250, 252);
    private static final Color TEXT_MUTED = new Color(148, 163, 184);
    private static final Color ACCENT_AMBER = new Color(245, 158, 11);
    private static final Color ACCENT_GREEN = new Color(34, 197, 94);
    private static final Color ACCENT_RED = new Color(239, 68, 68);

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final JTextField messageField;
    private final JButton sendButton;
    private final JLabel statusLabel;
    private final DefaultListModel<String> sentLogModel;

    public AnnouncementGui(boolean exitOnClose) {
        super("Admin Announcements — Multicast " + Config.MULTICAST_GROUP_ADDRESS
                + ":" + Config.ANNOUNCEMENT_MULTICAST_PORT);

        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }

        setDefaultCloseOperation(exitOnClose ? JFrame.EXIT_ON_CLOSE : JFrame.DISPOSE_ON_CLOSE);
        setSize(520, 360);
        setMinimumSize(new Dimension(420, 300));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG_DARK);
        setLayout(new BorderLayout(10, 10));

        // Header
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(BG_PANEL);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER_COLOR),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JLabel title = new JLabel("Campus Admin — Multicast Announcer");
        title.setForeground(ACCENT_AMBER);
        title.setFont(new Font("SansSerif", Font.BOLD, 15));

        JLabel target = new JLabel(Config.MULTICAST_GROUP_ADDRESS + ":" + Config.ANNOUNCEMENT_MULTICAST_PORT);
        target.setForeground(TEXT_MUTED);
        target.setFont(new Font("Monospaced", Font.PLAIN, 12));

        header.add(title, BorderLayout.WEST);
        header.add(target, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // Sent log list
        JPanel center = new JPanel(new BorderLayout(0, 8));
        center.setBackground(BG_DARK);
        center.setBorder(new EmptyBorder(4, 14, 4, 14));

        JLabel logLabel = new JLabel("Sent Announcements");
        logLabel.setForeground(TEXT_MUTED);
        logLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        center.add(logLabel, BorderLayout.NORTH);

        sentLogModel = new DefaultListModel<>();
        JList<String> sentList = new JList<>(sentLogModel);
        sentList.setBackground(BG_PANEL);
        sentList.setForeground(TEXT_PRIMARY);
        sentList.setFont(new Font("SansSerif", Font.PLAIN, 13));
        sentList.setBorder(new EmptyBorder(6, 8, 6, 8));

        JScrollPane scroll = new JScrollPane(sentList);
        scroll.setBorder(new LineBorder(BORDER_COLOR, 1));
        center.add(scroll, BorderLayout.CENTER);
        add(center, BorderLayout.CENTER);

        // Bottom input + status
        JPanel bottom = new JPanel(new BorderLayout(0, 6));
        bottom.setBackground(BG_PANEL);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, BORDER_COLOR),
                new EmptyBorder(10, 14, 10, 14)
        ));

        JPanel inputRow = new JPanel(new BorderLayout(8, 0));
        inputRow.setOpaque(false);

        messageField = new JTextField();
        messageField.setBackground(BG_INPUT);
        messageField.setForeground(TEXT_PRIMARY);
        messageField.setCaretColor(TEXT_PRIMARY);
        messageField.setFont(new Font("SansSerif", Font.PLAIN, 13));
        messageField.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(BORDER_COLOR, 1, true),
                new EmptyBorder(6, 8, 6, 8)
        ));

        sendButton = new JButton("Broadcast");
        sendButton.setBackground(new Color(180, 83, 9));
        sendButton.setForeground(Color.WHITE);
        sendButton.setFocusPainted(false);
        sendButton.setFont(new Font("SansSerif", Font.BOLD, 12));
        sendButton.setBorder(new EmptyBorder(6, 14, 6, 14));
        sendButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        inputRow.add(messageField, BorderLayout.CENTER);
        inputRow.add(sendButton, BorderLayout.EAST);

        statusLabel = new JLabel("Ready to broadcast to all joined clients.");
        statusLabel.setForeground(TEXT_MUTED);
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        bottom.add(inputRow, BorderLayout.CENTER);
        bottom.add(statusLabel, BorderLayout.SOUTH);
        add(bottom, BorderLayout.SOUTH);

        sendButton.addActionListener(e -> sendAnnouncement());
        messageField.addActionListener(e -> sendAnnouncement());
    }

    private void sendAnnouncement() {
        String text = messageField.getText().trim();
        if (text.isEmpty()) {
            return;
        }
        sendButton.setEnabled(false);
        messageField.setText("");

        new Thread(() -> {
            try {
                AnnouncementSender.send(text);
                String time = LocalTime.now().format(TIME_FMT);
                SwingUtilities.invokeLater(() -> {
                    sentLogModel.add(0, "[" + time + "] " + text);
                    statusLabel.setText("Broadcast sent at " + time + " to "
                            + Config.MULTICAST_GROUP_ADDRESS + ":" + Config.ANNOUNCEMENT_MULTICAST_PORT);
                    statusLabel.setForeground(ACCENT_GREEN);
                    sendButton.setEnabled(true);
                    messageField.requestFocusInWindow();
                });
            } catch (IOException ex) {
                SwingUtilities.invokeLater(() -> {
                    statusLabel.setText("Failed to send: " + ex.getMessage());
                    statusLabel.setForeground(ACCENT_RED);
                    sendButton.setEnabled(true);
                });
            }
        }, "gui-multicast-sender").start();
    }

    public static void openWindow(Component parent) {
        SwingUtilities.invokeLater(() -> {
            AnnouncementGui gui = new AnnouncementGui(false);
            if (parent != null) {
                gui.setLocationRelativeTo(parent);
            }
            gui.setVisible(true);
        });
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            AnnouncementGui gui = new AnnouncementGui(true);
            gui.setVisible(true);
        });
    }
}
