import common.Config;
import common.MessageStore;
import common.SessionStore;
import http.HistoryServer;
import tcp.ChatServer;
import tls.AuthServer;
import udp.StatusNotifier;

import java.io.IOException;
import java.net.SocketException;

/**
 * Server entry point for Campus Collaboration Hub.
 * Starts and orchestrates all server components across the five networking
 * protocols:
 *
 * 1. TLS Auth Server - Port 5443 (Member 4 - Kaveen)
 * 2. TCP Chat Server - Port 5000 (Member 1 - Thiranjaya)
 * 3. UDP Status Notifier - Port 5001 (Member 2 - Asanka)
 * 4. HTTP REST API Server - Port 8080 (Member 3 - Pasindu)
 * 5. Multicast Announcer - Port 5002 (Member 5 - Vihanga, standalone admin sender)
 *
 * Maintained primarily by Member 1 (Thiranjaya) during integration.
 */
public class Main {

    private static AuthServer authServer;
    private static ChatServer chatServer;
    private static StatusNotifier statusNotifier;
    private static HistoryServer historyServer;

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("      Campus Collaboration Hub - Server Host      ");
        System.out.println("==================================================");
        System.out.println("Configuration:");
        System.out.println(" - Auth TLS Port        : " + Config.AUTH_TLS_PORT);
        System.out.println(" - Chat TCP Port        : " + Config.CHAT_TCP_PORT);
        System.out.println(" - Status UDP Port      : " + Config.STATUS_UDP_PORT);
        System.out.println(" - REST HTTP Port       : " + Config.REST_HTTP_PORT);
        System.out.println(" - Multicast Port       : " + Config.ANNOUNCEMENT_MULTICAST_PORT);
        System.out.println(" - Multicast Address    : " + Config.MULTICAST_GROUP_ADDRESS);
        System.out.println("--------------------------------------------------");

        // Initialize shared in-memory stores
        SessionStore sessionStore = SessionStore.getInstance();
        MessageStore messageStore = MessageStore.getInstance();
        System.out.println("[Main] Shared SessionStore and MessageStore initialized.");

        // -----------------------------------------------------------------
        // Component 1: TLS Auth Server (Member 4 - Kaveen)
        // -----------------------------------------------------------------
        try {
            authServer = new AuthServer(Config.AUTH_TLS_PORT);
            authServer.startAsync();
        } catch (IOException e) {
            System.err.println("[Main] Failed to start TLS Auth Server: " + e.getMessage());
        }

        // -----------------------------------------------------------------
        // Component 2 & 3: TCP Chat Server (Member 1) + UDP Status Notifier (Member 2)
        // -----------------------------------------------------------------
        chatServer = new ChatServer(Config.CHAT_TCP_PORT);

        try {
            statusNotifier = new StatusNotifier();
            chatServer.setOnUserOnlineListener(statusNotifier::notifyOnline);
            chatServer.setOnUserOfflineListener(statusNotifier::notifyOffline);
        } catch (SocketException e) {
            System.err.println("[Main] Failed to start UDP Status Notifier: " + e.getMessage());
        }

        Thread chatServerThread = new Thread(chatServer, "TCP-ChatServer-Thread");
        chatServerThread.start();
        System.out.println("[Main] TCP Chat Server thread launched on port " + Config.CHAT_TCP_PORT);

        // -----------------------------------------------------------------
        // Component 4: HTTP REST API Server (Member 3 - Pasindu)
        // -----------------------------------------------------------------
        try {
            historyServer = new HistoryServer();
            historyServer.start();
        } catch (IOException e) {
            System.err.println("[Main] Failed to start HTTP History Server: " + e.getMessage());
        }

        // -----------------------------------------------------------------
        // Component 5: Multicast Announcements (Member 5 - Vihanga)
        // Admin announcements are sent via: java -cp out multicast.AnnouncementSender
        // Connected ConsoleClients receive them on AnnouncementListener.
        // -----------------------------------------------------------------

        // Graceful shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[Main] Shutdown signal received. Stopping servers...");
            if (authServer != null) {
                authServer.stop();
            }
            if (chatServer != null) {
                chatServer.stop();
            }
            if (statusNotifier != null) {
                statusNotifier.close();
            }
            if (historyServer != null) {
                historyServer.stop();
            }
            System.out.println("[Main] All servers stopped cleanly.");
        }));

        System.out.println("==================================================");
        System.out.println("[Main] Server host running. Press Ctrl+C to terminate.");
        System.out.println("==================================================");

        try {
            // Keep the main thread alive waiting on the chat server
            chatServerThread.join();
        } catch (InterruptedException e) {
            System.out.println("[Main] Server host interrupted.");
        }
    }

    public static AuthServer getAuthServer() {
        return authServer;
    }

    public static ChatServer getChatServer() {
        return chatServer;
    }

    public static StatusNotifier getStatusNotifier() {
        return statusNotifier;
    }

    public static HistoryServer getHistoryServer() {
        return historyServer;
    }
}
