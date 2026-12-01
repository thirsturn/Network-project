# Actual automated test output

Environment: OpenJDK 21.0.12.1, compiled with javac --release 17. Tests run on Linux, not the user’s Mac.
HTTP test used an OS-assigned port; demo used 18080 because 8080 was occupied in this environment.

```text
[AuthServer] TLS listening on port 44931
PASS: TLS server bound successfully
[AuthServer] Authenticated kaveen using TLSv1.3
PASS: valid credentials create shared session
[AuthServer] Authenticated kaveen using TLSv1.3
PASS: unique session tokens
PASS: invalid password rejected
PASS: unknown username rejected
PASS: empty password rejected
PASS: delimiter injection rejected
Negotiated protocol: TLSv1.3
PASS: malformed request rejected over TLS 1.3
Negotiated protocol: TLSv1.2
[AuthServer] Authenticated alice using TLSv1.2
PASS: TLS 1.2 supported
Negotiated protocol: TLSv1.3
PASS: server rejects missing password
PASS: certificate hostname mismatch rejected
PASS: untrusted certificate rejected
PASS: plaintext login is not accepted
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
[AuthServer] Authenticated alice using TLSv1.3
PASS: eight concurrent logins issue unique valid tokens
[HTTP] History REST API started: http://localhost:44699/messages
==================================================
[ChatServer] TCP Chat Server started on port: 5000
[ChatServer] Thread Pool initialized. Awaiting clients...
==================================================
[ChatServer] New TCP connection accepted from /127.0.0.1:58986
[ChatServer] New TCP connection accepted from /127.0.0.1:58992
PASS: TCP rejects invalid non-developer token
[ChatServer] Rejected unauthenticated connection from /127.0.0.1:58992
[ChatServer] New TCP connection accepted from /127.0.0.1:58994
[ChatServer] Active clients count: 1
PASS: TCP accepts TLS-issued token in shared JVM
[ChatServer] User 'kaveen' connected from /127.0.0.1:58994 (UDP Port: 5001)
[ChatServer] [kaveen]: Hello from secure login
PASS: authenticated user can send and receive chat
PASS: HTTP history contains authenticated user's message
[ChatServer] User 'kaveen' disconnected.
PASS: TLS server stops cleanly
ALL 19 CHECKS PASSED
[ChatServer] Stopping TCP Chat Server...
[ChatServer] TCP Chat Server stopped.
[HTTP] History REST API stopped
```

## Separate interactive demo smoke test
```text
TLS demo: /login <user> <password>, /history, /quit, or chat text
Login rejected.
Secure TLS login successful. Connecting to TCP chat...
[ChatClient] OK|Authenticated as kaveen
[kaveen]: Hello from TLS demo
---- Message History ----
GET http://localhost:18080/messages
[{"sender":"kaveen","text":"Hello from TLS demo","timestamp":"2026-12-01 13:24:47"}]
```
