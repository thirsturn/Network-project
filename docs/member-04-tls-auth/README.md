# Member 4 — SSL/TLS secure login

Campus Collaboration Hub · Network Programming Assignment 02

## Scope

This module implements the real TLS authentication service and client using only Java 17+ standard APIs. It follows the existing shared Config and SessionStore. No existing repository files have been modified; Member 1 retains ownership of Main, ConsoleClient and TCP code. The demo launchers live in the TLS test package, not in the shared entry points.

## Files

- `src/main/java/tls/AuthServer.java` — SSLServerSocket, bounded worker pool, credential validation, session token issuing, shutdown.
- `src/main/java/tls/AuthClient.java` — SSLSocket, TLS handshake, certificate/hostname verification, encrypted login request and token response.
- `src/main/java/tls/TlsContext.java` — loads the shared keystore and trust material using JSSE.
- `src/main/java/tls/LoginProtocol.java` — line framing, field validation, TLS versions and timeout constants.
- `src/test/java/tls/AuthIntegrationTest.java` — automated checks of TLS, shared sessions, TCP and HTTP.
- `src/test/java/tls/AuthDemoServer.java` / `AuthDemoClient.java` — separate launchers for an end-to-end demo without changing teammates' code.

## How it works

1. AuthServer listens on TCP port 5443 using SSLServerSocket.
2. AuthClient connects with SSLSocket and validates the trusted server certificate and hostname (`localhost`). The peers negotiate TLS 1.3 or TLS 1.2.
3. After the handshake, the client sends `LOGIN|username|password` followed by a newline, protected by TLS.
4. The server checks its assignment-only credential map. Invalid input receives `ERROR|reason`. On success it calls `SessionStore.getInstance().createSession(username)` and replies `OK|token` inside TLS.
5. AuthClient returns that token to the caller. The existing TCP ChatClient sends `AUTH|token|udpPort` to the existing ChatServer, which looks up the token in SessionStore. Both server components must run in the same JVM, because SessionStore is in memory.
6. Chat and HTTP history use the existing teammate implementations, unchanged.

## Demo accounts

| Username | Password |
|---|---|
| kaveen | test123 |
| alice | password123 |
| bob | password123 |

These are chosen test accounts, not real university credentials. Never use real passwords for this assignment demo.

## Build and run on macOS / Linux

Run every command from the repository root (where `keystore.jks` is located). Stop the earlier Main and ConsoleClient processes before starting the demo, and make sure port 5000 is available (macOS AirPlay Receiver may occupy it).

```bash
mkdir -p out
javac --release 17 -d out $(find src/main/java src/test/java/tls -name '*.java')
java -cp out tls.AuthIntegrationTest
```

The test uses a dynamically assigned TLS port and HTTP port, plus the existing TCP port 5000. It should end with `ALL 19 CHECKS PASSED`.

### Test only TLS

Terminal 1:

```bash
java -cp out tls.AuthServer
```

Terminal 2:

```bash
java -cp out tls.AuthClient
```

Enter `kaveen` and `test123`. Repeat with a wrong password to show rejection. The CLI does not print the token. Quit the auth server with Ctrl+C before switching to the integration demo.

### Test TLS + chat + history together

Terminal 1:

```bash
java -cp out tls.AuthDemoServer
```

Terminal 2:

```bash
java -cp out tls.AuthDemoClient
```

Enter `/login kaveen wrong` (expect rejection), then `/login kaveen test123`, then `Hello from TLS`, and `/history`. Open another client terminal and log in as `alice` with `password123` to demonstrate chat between clients. Exit each client using `/quit` before stopping the server with Ctrl+C.

If port 8080 is busy, use `java -cp out tls.AuthDemoServer 18080` and `java -cp out tls.AuthDemoClient 18080` in every client terminal. Ports 5443 and 5000 must be free.

The original `java -cp out Main` and `java -cp out ConsoleClient` commands remain unchanged and still use the original project's placeholder login. Do not run the standalone AuthServer in another JVM alongside Main and expect tokens to be shared.

## Certificate configuration

By default both TLS classes use `common.Config.KEYSTORE_PATH` and `KEYSTORE_PASSWORD`. The existing `keystore.jks` is actually PKCS12, despite its filename; Java detects its type. The server loads key material; the client loads trust material and does not supply a client certificate. The existing certificate has CN=localhost, so use localhost for this assignment. Alternative certificate paths/passwords can be supplied with the standard `-Djavax.net.ssl.keyStore`, `-Djavax.net.ssl.keyStorePassword`, `-Djavax.net.ssl.trustStore`, and `-Djavax.net.ssl.trustStorePassword` options before `-cp`. No trust-all manager or disabled hostname verification is used.

## Integration handoff to Member 1 (not applied)

- `Main`: create one `tls.AuthServer`, call `startAsync()` before accepting chat clients, and call `stop()` from the shared shutdown hook. `startAsync()` binds synchronously and throws IOException if startup fails. `start()` is the blocking alternative.
- `ConsoleClient`: require a username AND password. Replace the `DEV_` token construction with the following logic, keeping the existing TCP connection call below it:

```java
String token;
try {
    token = tls.AuthClient.login(username, password);
} catch (java.io.IOException e) {
    System.err.println("TLS login failed: " + e.getMessage());
    return;
}
if (token == null) {
    System.err.println("Invalid username or password.");
    return;
}
```

- `tcp/ClientHandler.java`: remove the `DEV_` bypass after coordinating with Member 1 and updating older developer-token tests. Only SessionStore-issued tokens should be accepted in the final integrated workflow.
- Coordinate any changes to shared session lifecycle with Member 1. The existing SessionStore is deliberately unchanged.

## Wireshark demonstration (perform on your Mac)

1. Stop any existing demo processes. Open Wireshark and capture on the loopback interface (`lo0`).
2. Start `tls.AuthServer` and run `tls.AuthClient`, or use both demo launchers.
3. Use display filter `tcp.port == 5443` (or `tcp.port == 5443 && tls` for TLS packets). If necessary, use Decode As → TLS.
4. Show Client Hello, Server Hello and encrypted Application Data. TLS 1.3 encrypts much of the handshake after Server Hello. Show the negotiated protocol in the server terminal.
5. Explain that LOGIN and the password are not readable as plaintext in these TLS application records. Wrong credentials still receive a protected error response.
6. Save your own capture and screenshots as evidence. No Wireshark capture is claimed or included in this deliverable.

## Viva reminders

- TLS provides confidentiality, integrity and server authentication over TCP. SSL is the older predecessor; the implementation uses TLS only.
- A self-signed certificate is explicitly trusted for this local demo. An untrusted certificate or hostname mismatch fails the handshake.
- A session token is a random UUID issued through the existing SessionStore; chat validates the token rather than sending the password again.
- The server uses a bounded four-worker pool, handles malformed input and limits login line length. Socket/read timeouts avoid many stalled requests. This is not a hardened internet-facing authentication service.

## Known assignment limitations

The existing test keystore contains the private key and has a publicly known password; share only for the local course demo, not production. A production system would distribute a public-certificate-only truststore to clients and protect server private keys. Demo passwords are stored in memory, not hashed. The existing shared SessionStore does not automatically expire/revoke tokens. The original TCP chat can still accept developer tokens and transmits bearer tokens/messages in plaintext; HTTP history is also plaintext and unauthenticated. Only the login connection is TLS protected. UDP and multicast were not changed or tested here. Do not claim the entire app is secure. The final integrated Main/ConsoleClient changes and removal of the bypass require Member 1's agreement.
