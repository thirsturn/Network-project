package tls;

import common.Config;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Scanner;
import java.util.UUID;

/** Member 4: sends credentials through TLS and returns an authenticated session token. */
public final class AuthClient {
    private AuthClient() { }

    /** Returns a token on success, null for rejected credentials, or IOException on transport failure. */
    public static String login(String username, String password) throws IOException {
        return login(Config.DEFAULT_HOST, Config.AUTH_TLS_PORT, username, password);
    }

    public static String login(String host, int port, String username, String password) throws IOException {
        if (!LoginProtocol.validField(username) || !LoginProtocol.validField(password)) return null;
        // Layer TLS over a connected TCP socket, explicitly preserving the host for certificate checks.
        try (Socket transport = new Socket()) {
            transport.connect(new InetSocketAddress(host, port), LoginProtocol.TIMEOUT_MS);
            try (SSLSocket socket = (SSLSocket) TlsContext.client().getSocketFactory()
                    .createSocket(transport, host, port, true)) {
                socket.setSoTimeout(LoginProtocol.TIMEOUT_MS);
                SSLParameters params = socket.getSSLParameters();
                params.setProtocols(LoginProtocol.TLS_VERSIONS);
                params.setEndpointIdentificationAlgorithm("HTTPS"); // Validate certificate hostname.
                socket.setSSLParameters(params);
                socket.startHandshake();
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                LoginProtocol.writeLine(out, "LOGIN|" + username + "|" + password);
                String response = LoginProtocol.readLine(in, socket);
                if (response != null && response.startsWith("ERROR|")) return null;
                if (response != null && response.startsWith("OK|")) {
                    String token = response.substring(3);
                    try {
                        if (UUID.fromString(token).toString().equals(token)) return token;
                    } catch (IllegalArgumentException ignored) { }
                }
                throw new IOException("Invalid authentication server response");
            }
        }
    }

    public static void main(String[] args) {
        Console console = System.console();
        String username;
        String password;
        if (console != null) {
            username = console.readLine("Username: ");
            char[] secret = console.readPassword("Password: ");
            if (username == null || secret == null) return;
            password = new String(secret);
            Arrays.fill(secret, '\0');
        } else {
            Scanner scanner = new Scanner(System.in);
            System.out.print("Username: ");
            if (!scanner.hasNextLine()) return;
            username = scanner.nextLine();
            System.out.print("Password: ");
            if (!scanner.hasNextLine()) return;
            password = scanner.nextLine();
        }
        try {
            String token = login(username, password);
            System.out.println(token == null ? "Login failed." : "Login successful. Session token received over TLS.");
        } catch (IOException e) {
            System.err.println("TLS login failed: " + e.getMessage());
        }
    }
}
