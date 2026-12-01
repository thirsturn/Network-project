package tls;

import common.Config;
import http.HistoryServer;
import tcp.ChatServer;
import java.util.concurrent.CountDownLatch;

/** Member 4 integration demo: all three services share one JVM without editing Main. */
public final class AuthDemoServer {
    public static void main(String[] args) throws Exception {
        AuthServer auth = new AuthServer();
        ChatServer chat = new ChatServer(Config.CHAT_TCP_PORT);
        HistoryServer history = new HistoryServer(args.length == 0 ? Config.REST_HTTP_PORT : Integer.parseInt(args[0]));
        Runnable stop = () -> { auth.stop(); chat.stop(); history.stop(); };
        Runtime.getRuntime().addShutdownHook(new Thread(stop));
        try {
            auth.startAsync();
            history.start();
            new Thread(chat, "TLS-demo-chat").start();
            System.out.println("[TLS Demo] Start tls.AuthDemoClient in another terminal. Quit clients before stopping server.");
            new CountDownLatch(1).await();
        } finally { stop.run(); }
    }
}
