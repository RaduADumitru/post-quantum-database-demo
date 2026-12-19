package org.radud.tls;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collection;

public final class PqTls {

    public static final String TLS_PROTOCOL = "TLSv1.3";

    private PqTls() {
    }

    // An SSLContext that trusts only the certificate(s) in the given PEM file.
    public static SSLContext sslContextTrusting(Path pemFile) {
        try {
            KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
            trustStore.load(null, null);
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            try (InputStream in = Files.newInputStream(pemFile)) {
                Collection<? extends Certificate> certs = cf.generateCertificates(in);
                if (certs.isEmpty()) {
                    throw new IllegalStateException("No certificate found in " + pemFile);
                }
                int i = 0;
                for (Certificate cert : certs) {
                    trustStore.setCertificateEntry("trusted-" + i++, cert);
                }
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(trustStore);
            SSLContext ctx = SSLContext.getInstance(TLS_PROTOCOL);
            ctx.init(null, tmf.getTrustManagers(), null);
            return ctx;
        } catch (Exception e) {
            throw new IllegalStateException("Cannot build SSLContext from " + pemFile, e);
        }
    }
}
