package tls;

import http.HistoryClient;
import tcp.ChatClient;
import java.io.IOException;
import java.util.Scanner;

/** Member 4 integration demo using the existing TCP and HTTP clients without editing ConsoleClient. */
public final class AuthDemoClient {
    public static void main(String[] args) {
        ChatClient chat = new ChatClient();
        HistoryClient history = args.length == 0 ? new HistoryClient() : new HistoryClient("http://localhost:" + args[0] + "/messages");
        System.out.println("TLS demo: /login <user> <password>, /history, /quit, or chat text");
        try (Scanner scanner = new Scanner(System.in)) {
            while (scanner.hasNextLine()) {
                String line = scanner.nextLine().trim();
                if (line.equals("/quit")) break;
                if (line.startsWith("/login")) {
                    String[] parts = line.split("\\s+", 3);
                    if (parts.length != 3 || !parts[0].equals("/login")) {
                        System.out.println("Usage: /login <user> <password>"); continue;
                    }
                    if (chat.isConnected()) { System.out.println("Already logged in; /quit to exit."); continue; }
                    try {
                        String token = AuthClient.login(parts[1], parts[2]);
                        if (token == null) { System.out.println("Login rejected."); continue; }
                        System.out.println("Secure TLS login successful. Connecting to TCP chat...");
                        if (!chat.connect(token, -1)) System.out.println("TCP chat connection failed.");
                    } catch (IOException e) { System.err.println("TLS login failed: " + e.getMessage()); }
                } else if (line.equals("/history")) {
                    history.printHistory();
                } else if (chat.isConnected()) {
                    chat.sendMessage(line);
                } else {
                    System.out.println("Log in first.");
                }
            }
        } finally { chat.disconnect(); }
    }
}
