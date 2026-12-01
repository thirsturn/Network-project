import common.Config;
import http.HistoryClient;
import multicast.AnnouncementListener;
import tcp.ChatClient;
import tls.AuthClient;
import udp.StatusListener;

import java.io.IOException;
import java.net.SocketException;
import java.util.Scanner;

/**
 * Campus Collaboration Hub - Unified Console Client.
 *
 * Demonstrates the client-side integration of networking protocols:
 * 1. TLS Login             (/login <user> <pass>) -> Member 4 (Kaveen)
 * 2. TCP Real-Time Chat    (send/receive chat)    -> Member 1 (Thiranjaya)
 * 3. UDP Presence Listener (online notifications) -> Member 2 (Asanka)
 * 4. HTTP REST History     (/history)             -> Member 3 (Pasindu)
 * 5. Multicast Listener    (announcements)        -> Member 5 (Vihanga)
 *
 * Maintained primarily by Member 1 (Thiranjaya) during integration.
 */
public class ConsoleClient {

    private final ChatClient chatClient;
    private final Scanner scanner;
    private StatusListener statusListener;
    private AnnouncementListener announcementListener;
    private boolean isRunning = true;
    private String currentUsername = null;
    private int localUdpPort = -1;

    public ConsoleClient() {
        this.chatClient = new ChatClient(Config.DEFAULT_HOST, Config.CHAT_TCP_PORT);
        this.scanner = new Scanner(System.in);

        // Configure callbacks for incoming messages
        chatClient.setOnMessageReceived(message -> {
            System.out.println(message);
            printPrompt();
        });

        chatClient.setOnSystemNotification(notification -> {
            System.out.println(notification);
            printPrompt();
        });

        chatClient.setOnDisconnected(() -> {
            System.out.println("\n[ConsoleClient] Disconnected from Chat Server.");
            currentUsername = null;
            printPrompt();
        });
    }

    public void start() {
        printBanner();
        startBackgroundListeners();

        while (isRunning) {
            printPrompt();
            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            handleUserInput(input);
        }

        cleanup();
    }

    /**
     * Starts client-side UDP presence listener (Member 2) and Multicast announcement listener (Member 5).
     */
    private void startBackgroundListeners() {
        try {
            statusListener = new StatusListener();
            statusListener.start();
            localUdpPort = statusListener.getPort();
        } catch (SocketException e) {
            System.err.println("[ConsoleClient] Failed to start UDP Status Listener: " + e.getMessage());
            localUdpPort = -1;
        }

        announcementListener = new AnnouncementListener();
        Thread announcementThread = new Thread(announcementListener, "multicast-announcement-listener");
        announcementThread.setDaemon(true);
        announcementThread.start();
        System.out.println("[Multicast] Listening for announcements on "
                + Config.MULTICAST_GROUP_ADDRESS + ":" + Config.ANNOUNCEMENT_MULTICAST_PORT);
    }

    private void handleUserInput(String input) {
        if (input.startsWith("/")) {
            String[] parts = input.split("\\s+", 3);
            String command = parts[0].toLowerCase();

            switch (command) {
                case "/login":
                    handleLoginCommand(parts);
                    break;

                case "/history":
                    handleHistoryCommand();
                    break;

                case "/quit":
                case "/exit":
                    handleQuitCommand();
                    break;

                case "/help":
                    printHelp();
                    break;

                default:
                    System.out.println("[ConsoleClient] Unknown command: " + command + ". Type /help for available commands.");
                    break;
            }
        } else {
            // Regular chat message to be sent over TCP
            if (!chatClient.isConnected()) {
                System.out.println("[ConsoleClient] You are not logged in. Please log in first: /login <username> <password>");
            } else {
                chatClient.sendMessage(input);
            }
        }
    }

    /**
     * Handles /login <username> <password>
     * Authenticates over TLS (Member 4) and connects to TCP Chat Server (Member 1) with UDP port (Member 2).
     */
    private void handleLoginCommand(String[] parts) {
        if (parts.length < 3) {
            System.out.println("[ConsoleClient] Usage: /login <username> <password>");
            return;
        }

        String username = parts[1].trim();
        String password = parts[2].trim();

        if (chatClient.isConnected()) {
            System.out.println("[ConsoleClient] Already connected as '" + currentUsername + "'. Type /quit first to switch accounts.");
            return;
        }

        System.out.println("[ConsoleClient] Authenticating as '" + username + "' over TLS...");

        String token;
        try {
            token = AuthClient.login(username, password);
        } catch (IOException e) {
            System.err.println("[ConsoleClient] TLS authentication failed: " + e.getMessage());
            System.err.println("[ConsoleClient] Make sure the Server is running (java -cp out Main) and keystore.jks is accessible.");
            return;
        }

        if (token == null) {
            System.err.println("[ConsoleClient] Login rejected: invalid username or password.");
            return;
        }

        boolean success = chatClient.connect(token, localUdpPort);
        if (success) {
            this.currentUsername = username;
            System.out.println("[ConsoleClient] Login successful! You can now type messages to chat.");
        } else {
            System.err.println("[ConsoleClient] Could not connect to TCP Chat Server. Make sure the Server is running.");
        }
    }

    /**
     * Handles /history
     * Retrieves chat history via HTTP REST API (Member 3).
     */
    private void handleHistoryCommand() {
        new HistoryClient().printHistory();
    }

    private void handleQuitCommand() {
        System.out.println("[ConsoleClient] Quitting application...");
        if (chatClient.isConnected()) {
            chatClient.disconnect();
        }
        isRunning = false;
    }

    private void printPrompt() {
        if (chatClient.isConnected()) {
            System.out.print("[" + currentUsername + "] > ");
        } else {
            System.out.print("[Guest] > ");
        }
    }

    private void printBanner() {
        System.out.println("==================================================");
        System.out.println("       Campus Collaboration Hub - Console Client  ");
        System.out.println("==================================================");
        printHelp();
        System.out.println("==================================================");
    }

    private void printHelp() {
        System.out.println("Commands:");
        System.out.println("  /login <user> <pass>  : Log in via TLS and connect to chat");
        System.out.println("  /history              : View message history via HTTP");
        System.out.println("  /quit                 : Disconnect and exit");
        System.out.println("  /help                 : Show this help guide");
        System.out.println("  <text>                : Send as real-time chat message");
    }

    private void cleanup() {
        chatClient.disconnect();
        if (statusListener != null) {
            statusListener.stop();
        }
        if (announcementListener != null) {
            announcementListener.close();
        }
        System.out.println("[ConsoleClient] Goodbye!");
    }

    public static void main(String[] args) {
        ConsoleClient client = new ConsoleClient();
        client.start();
    }
}
