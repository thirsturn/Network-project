package tls;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;

/** Shared UTF-8, newline-delimited login framing. */
final class LoginProtocol {
    static final int TIMEOUT_MS = 5000;
    static final int MAX_FIELD = 256;
    static final int MAX_LINE = 1024;
    static final String[] TLS_VERSIONS = {"TLSv1.3", "TLSv1.2"};

    private LoginProtocol() { }

    static boolean validField(String value) {
        return value != null && !value.isBlank() && value.length() <= MAX_FIELD
                && value.chars().noneMatch(c -> c == '|' || Character.isISOControl(c));
    }

    /** Read at most MAX_LINE characters and enforce an overall line-reading deadline. */
    static String readLine(Reader reader, Socket socket) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(TIMEOUT_MS);
        StringBuilder line = new StringBuilder();
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new SocketTimeoutException("Login line timed out");
            socket.setSoTimeout((int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
            int ch = reader.read();
            if (ch == -1) return null; // A complete request must end in a newline.
            if (ch == '\n') {
                int last = line.length() - 1;
                if (last >= 0 && line.charAt(last) == '\r') line.setLength(last);
                return line.toString();
            }
            if (line.length() >= MAX_LINE) throw new IOException("Login line too long");
            line.append((char) ch);
        }
    }

    static void writeLine(Writer writer, String line) throws IOException {
        writer.write(line + "\n");
        writer.flush();
    }
}
