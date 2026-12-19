package org.radud.tls;

import javax.net.ssl.HandshakeCompletedEvent;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicReference;

public class PqPgSslSocketFactory extends SSLSocketFactory {

    private static final AtomicReference<String> LAST_HANDSHAKE = new AtomicReference<>("(no handshake yet)");

    private final SSLSocketFactory delegate;

    public PqPgSslSocketFactory(Properties info) {
        String rootCert = info.getProperty("sslrootcert");
        if (rootCert == null) {
            throw new IllegalArgumentException("sslrootcert must point to the PostgreSQL CA certificate");
        }
        this.delegate = PqTls.sslContextTrusting(Path.of(rootCert)).getSocketFactory();
    }

    public static String lastHandshake() {
        return LAST_HANDSHAKE.get();
    }

    private Socket configure(Socket socket) {
        if (socket instanceof SSLSocket ssl) {
            ssl.setEnabledProtocols(new String[]{PqTls.TLS_PROTOCOL});
            ssl.addHandshakeCompletedListener(PqPgSslSocketFactory::record);
        }
        return socket;
    }

    private static void record(HandshakeCompletedEvent e) {
        LAST_HANDSHAKE.set(e.getSession().getProtocol() + " / " + e.getCipherSuite());
    }

    @Override
    public String[] getDefaultCipherSuites() {
        return delegate.getDefaultCipherSuites();
    }

    @Override
    public String[] getSupportedCipherSuites() {
        return delegate.getSupportedCipherSuites();
    }

    @Override
    public Socket createSocket(Socket s, String host, int port, boolean autoClose) throws IOException {
        return configure(delegate.createSocket(s, host, port, autoClose));
    }

    @Override
    public Socket createSocket(Socket s, InputStream consumed, boolean autoClose) throws IOException {
        return configure(delegate.createSocket(s, consumed, autoClose));
    }

    @Override
    public Socket createSocket() throws IOException {
        return configure(delegate.createSocket());
    }

    @Override
    public Socket createSocket(String host, int port) throws IOException {
        return configure(delegate.createSocket(host, port));
    }

    @Override
    public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
        return configure(delegate.createSocket(host, port, localHost, localPort));
    }

    @Override
    public Socket createSocket(InetAddress host, int port) throws IOException {
        return configure(delegate.createSocket(host, port));
    }

    @Override
    public Socket createSocket(InetAddress address, int port, InetAddress localAddress, int localPort) throws IOException {
        return configure(delegate.createSocket(address, port, localAddress, localPort));
    }
}
