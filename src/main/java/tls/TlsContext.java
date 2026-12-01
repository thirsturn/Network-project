package tls;

import common.Config;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;

/** Loads the repository's test certificate without changing JVM-wide SSL settings. */
final class TlsContext {
    private TlsContext() { }

    static SSLContext server() throws IOException {
        char[] password = System.getProperty("javax.net.ssl.keyStorePassword", Config.KEYSTORE_PASSWORD).toCharArray();
        try {
            KeyStore keys = KeyStore.getInstance(new File(System.getProperty(
                    "javax.net.ssl.keyStore", Config.KEYSTORE_PATH)), password);
            KeyManagerFactory factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(keys, password);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(factory.getKeyManagers(), null, null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Cannot initialize TLS server keys", e);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    static SSLContext client() throws IOException {
        char[] password = System.getProperty("javax.net.ssl.trustStorePassword", Config.KEYSTORE_PASSWORD).toCharArray();
        try {
            KeyStore trust = KeyStore.getInstance(new File(System.getProperty(
                    "javax.net.ssl.trustStore", Config.KEYSTORE_PATH)), password);
            TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            factory.init(trust);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, factory.getTrustManagers(), null);
            return context;
        } catch (GeneralSecurityException e) {
            throw new IOException("Cannot initialize TLS client trust", e);
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
