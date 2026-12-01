package tls;

import common.Config;
import common.SessionStore;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;

/** Member 4: authenticate users over TLS and issue tokens into the shared SessionStore. */
public final class AuthServer implements Runnable, AutoCloseable {
    // Assignment-only credentials. Do not use real accounts or passwords here.
    private static final Map<String, String> USERS = Map.of(
            "kaveen", "test123", "alice", "password123", "bob", "password123");
    private final int port;
    private final ExecutorService workers = new ThreadPoolExecutor(4, 4, 0L,
            TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(16));
    private final Set<SSLSocket> clients = ConcurrentHashMap.newKeySet();
    private volatile SSLServerSocket listener;
    private volatile boolean running;
    private volatile boolean stopped;

    public AuthServer() { this(Config.AUTH_TLS_PORT); }
    public AuthServer(int port) { this.port = port; }

    /** Bind synchronously, then launch the blocking accept loop in a background thread. */
    public synchronized Thread startAsync() throws IOException {
        bind();
        Thread thread = new Thread(this::acceptLoop, "TLS-AuthServer-Thread");
        thread.start();
        return thread;
    }

    /** Blocking server start, suitable for a dedicated thread or standalone program. */
    public void start() throws IOException {
        synchronized (this) { bind(); }
        acceptLoop();
    }

    private void bind() throws IOException {
        if (running || stopped) throw new IllegalStateException("AuthServer instances can be started only once");
        SSLServerSocket socket = (SSLServerSocket) TlsContext.server().getServerSocketFactory().createServerSocket(port);
        socket.setEnabledProtocols(LoginProtocol.TLS_VERSIONS);
        listener = socket;
        running = true;
        System.out.println("[AuthServer] TLS listening on port " + socket.getLocalPort());
    }

    private void acceptLoop() {
        try {
            while (running) {
                SSLSocket client = (SSLSocket) listener.accept();
                synchronized (this) {
                    if (!running) { closeSocket(client); break; }
                    clients.add(client);
                    try {
                        workers.execute(() -> handle(client));
                    } catch (RejectedExecutionException e) {
                        clients.remove(client);
                        closeSocket(client);
                    }
                }
            }
        } catch (IOException e) {
            if (running) System.err.println("[AuthServer] Accept failed: " + e.getMessage());
        } finally { stop(); }
    }

    private void handle(SSLSocket socket) {
        try (SSLSocket client = socket) {
            client.setSoTimeout(LoginProtocol.TIMEOUT_MS);
            client.startHandshake();
            BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));
            String line = LoginProtocol.readLine(in, client);
            if (line == null) return;
            String[] fields = line.split("\\|", -1);
            if (fields.length != 3 || !"LOGIN".equals(fields[0])
                    || !LoginProtocol.validField(fields[1]) || !LoginProtocol.validField(fields[2])) {
                LoginProtocol.writeLine(out, "ERROR|Malformed login request");
            } else if (!fields[2].equals(USERS.get(fields[1]))) {
                LoginProtocol.writeLine(out, "ERROR|Invalid username or password");
            } else {
                String token = SessionStore.getInstance().createSession(fields[1]);
                try {
                    LoginProtocol.writeLine(out, "OK|" + token);
                } catch (IOException e) {
                    SessionStore.getInstance().removeSession(token);
                    throw e;
                }
                // Never print the password or bearer token.
                System.out.println("[AuthServer] Authenticated " + fields[1] + " using " + client.getSession().getProtocol());
            }
        } catch (IOException e) {
            if (running) System.err.println("[AuthServer] Connection ended: " + e.getClass().getSimpleName());
        } finally { clients.remove(socket); }
    }

    @Override public void run() {
        try { start(); }
        catch (IOException e) { System.err.println("[AuthServer] Startup failed: " + e.getMessage()); }
    }

    public boolean isRunning() { return running; }
    public int getPort() { return listener == null ? port : listener.getLocalPort(); }

    public synchronized void stop() {
        if (stopped) return;
        stopped = true;
        running = false;
        if (listener != null) {
            try { listener.close(); } catch (IOException ignored) { }
        }
        for (SSLSocket client : clients) closeSocket(client);
        clients.clear();
        workers.shutdownNow();
    }

    private static void closeSocket(SSLSocket socket) {
        try { socket.close(); } catch (IOException ignored) { }
    }

    @Override public void close() { stop(); }

    public static void main(String[] args) throws IOException {
        try (AuthServer server = new AuthServer()) {
            Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
            server.start();
        }
    }
}
