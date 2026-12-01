package tls;

import common.Config;
import common.SessionStore;
import common.MessageStore;
import http.HistoryServer;
import http.HistoryClient;
import tcp.ChatServer;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.*;

/** Executable integration checks; no Maven or external test dependencies. */
public final class AuthIntegrationTest {
    private static int passed;
    public static void main(String[] args) throws Exception {
        SessionStore.getInstance().clear();
        MessageStore.getInstance().clear();
        ChatServer chat = new ChatServer(Config.CHAT_TCP_PORT);
        Thread chatThread = new Thread(chat, "test-chat");
        HistoryServer history = new HistoryServer(0); // avoids unrelated HTTP port conflicts
        try (AuthServer auth = new AuthServer(0)) {
            Thread authThread = auth.startAsync();
            int port = auth.getPort();
            check(auth.isRunning(), "TLS server bound successfully");
            String token = AuthClient.login("localhost", port, "kaveen", "test123");
            check(token != null && "kaveen".equals(SessionStore.getInstance().getUsername(token)), "valid credentials create shared session");
            String second = AuthClient.login("localhost", port, "kaveen", "test123");
            check(second != null && !token.equals(second), "unique session tokens");
            check(AuthClient.login("localhost", port, "kaveen", "wrong") == null, "invalid password rejected");
            check(AuthClient.login("localhost", port, "unknown", "test123") == null, "unknown username rejected");
            check(AuthClient.login("localhost", port, "kaveen", "") == null, "empty password rejected");
            check(AuthClient.login("localhost", port, "kaveen|alice", "test123") == null, "delimiter injection rejected");
            check(rawLogin(port, "BAD|request", "TLSv1.3").startsWith("ERROR|"), "malformed request rejected over TLS 1.3");
            check(rawLogin(port, "LOGIN|alice|password123", "TLSv1.2").startsWith("OK|"), "TLS 1.2 supported");
            check(rawLogin(port, "LOGIN|kaveen|", "TLSv1.3").startsWith("ERROR|"), "server rejects missing password");
            expectIo(() -> AuthClient.login("127.0.0.1", port, "kaveen", "test123"), "certificate hostname mismatch rejected");
            KeyStore empty = KeyStore.getInstance(KeyStore.getDefaultType());
            empty.load(null, null);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(empty);
            SSLContext untrusted = SSLContext.getInstance("TLS");
            untrusted.init(null, tmf.getTrustManagers(), null);
            expectIo(() -> {
                try (SSLSocket socket = (SSLSocket) untrusted.getSocketFactory().createSocket("localhost", port)) {
                    socket.setSoTimeout(5000); socket.startHandshake();
                }
            }, "untrusted certificate rejected");
            try (Socket plain = new Socket("localhost", port)) {
                plain.setSoTimeout(5000);
                plain.getOutputStream().write("LOGIN|kaveen|test123\n".getBytes(StandardCharsets.UTF_8));
                plain.getOutputStream().flush();
                try {
                    byte[] response = plain.getInputStream().readNBytes(16);
                    check(!new String(response, StandardCharsets.UTF_8).contains("OK|"), "plaintext login is not accepted");
                } catch (SocketException e) { check(true, "plaintext login connection closed"); }
            }
            ExecutorService executor = Executors.newFixedThreadPool(4);
            try {
                List<Future<String>> futures = new ArrayList<>();
                for (int i = 0; i < 8; i++) futures.add(executor.submit(() -> AuthClient.login("localhost", port, "alice", "password123")));
                Set<String> tokens = new HashSet<>();
                for (Future<String> future : futures) {
                    String result = future.get(15, TimeUnit.SECONDS);
                    if (result == null || !"alice".equals(SessionStore.getInstance().getUsername(result))) throw new AssertionError("Concurrent login failed");
                    tokens.add(result);
                }
                check(tokens.size() == 8, "eight concurrent logins issue unique valid tokens");
            } finally { executor.shutdownNow(); }
            history.start();
            chatThread.start();
            waitForChat();
            try (Socket client = new Socket("localhost", Config.CHAT_TCP_PORT)) {
                client.setSoTimeout(5000);
                PrintWriter out = writer(client);
                BufferedReader in = reader(client);
                out.println("AUTH|invalid-token|5001");
                check(in.readLine().startsWith("ERROR|"), "TCP rejects invalid non-developer token");
            }
            try (Socket client = new Socket("localhost", Config.CHAT_TCP_PORT)) {
                client.setSoTimeout(5000);
                PrintWriter out = writer(client);
                BufferedReader in = reader(client);
                out.println("AUTH|" + token + "|5001");
                check("OK|Authenticated as kaveen".equals(in.readLine()), "TCP accepts TLS-issued token in shared JVM");
                out.println("MSG|Hello from secure login");
                check("MSG|kaveen|Hello from secure login".equals(in.readLine()), "authenticated user can send and receive chat");
                String json = new HistoryClient(history.getBaseUrl() + "/messages").fetchHistory();
                check(json.contains("Hello from secure login") && json.contains("kaveen"), "HTTP history contains authenticated user's message");
                out.println("QUIT");
            }
            auth.stop();
            authThread.join(6000);
            check(!auth.isRunning() && !authThread.isAlive(), "TLS server stops cleanly");
            System.out.println("ALL " + passed + " CHECKS PASSED");
        } finally {
            chat.stop(); history.stop();
            chatThread.join(6000);
        }
    }

    private static String rawLogin(int port, String request, String protocol) throws IOException {
        try (SSLSocket socket = (SSLSocket) TlsContext.client().getSocketFactory().createSocket("localhost", port)) {
            socket.setEnabledProtocols(new String[]{protocol});
            socket.setSoTimeout(5000);
            SSLParameters parameters = socket.getSSLParameters();
            parameters.setEndpointIdentificationAlgorithm("HTTPS"); socket.setSSLParameters(parameters);
            socket.startHandshake();
            writer(socket).println(request);
            System.out.println("Negotiated protocol: " + socket.getSession().getProtocol());
            return reader(socket).readLine();
        }
    }
    private static void waitForChat() throws Exception {
        for (int i = 0; i < 100; i++) {
            try (Socket probe = new Socket("localhost", Config.CHAT_TCP_PORT)) { return; }
            catch (IOException e) { if (i == 99) throw e; Thread.sleep(50); }
        }
    }
    private static PrintWriter writer(Socket socket) throws IOException {
        return new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
    }
    private static BufferedReader reader(Socket socket) throws IOException {
        return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
    }
    private interface IoAction { void run() throws IOException; }
    private static void expectIo(IoAction action, String name) throws IOException {
        try { action.run(); } catch (IOException e) { check(true, name); return; }
        throw new AssertionError(name);
    }
    private static void check(boolean success, String name) {
        if (!success) throw new AssertionError(name);
        passed++; System.out.println("PASS: " + name);
    }
}
