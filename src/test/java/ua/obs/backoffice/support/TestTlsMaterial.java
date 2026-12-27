package ua.obs.backoffice.support;

import io.grpc.ManagedChannel;
import io.grpc.netty.GrpcSslContexts;
import io.grpc.netty.NettyChannelBuilder;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Comparator;
import java.util.Date;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.openssl.jcajce.JcaPEMWriter;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.util.io.pem.PemObject;

/** Temporary CA and peers for real TLS transport and workload authorization tests. */
public final class TestTlsMaterial implements AutoCloseable {
    public static final String CLIENT_IDENTITY = "spiffe://obs.local/backoffice-service";
    public static final String DENIED_CLIENT_IDENTITY = "spiffe://obs.local/denied-service";

    private final Path directory;
    private final Path ca;
    private final Path serverCertificate;
    private final Path serverPrivateKey;
    private final Path clientCertificate;
    private final Path clientPrivateKey;
    private final Path deniedClientCertificate;
    private final Path deniedClientPrivateKey;
    private final X500Name issuer = new X500Name("CN=Backoffice integration test authority");
    private final KeyPair authorityKey;

    public TestTlsMaterial() throws Exception {
        directory = Files.createTempDirectory("backoffice-test-tls-");
        ca = directory.resolve("ca.crt");
        serverCertificate = directory.resolve("server.crt");
        serverPrivateKey = directory.resolve("server.key");
        clientCertificate = directory.resolve("client.crt");
        clientPrivateKey = directory.resolve("client.key");
        deniedClientCertificate = directory.resolve("denied-client.crt");
        deniedClientPrivateKey = directory.resolve("denied-client.key");
        try {
            authorityKey = generateKeyPair();
            var authority = certificateBuilder(issuer, authorityKey);
            authority.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
            authority.addExtension(Extension.keyUsage, true,
                    new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
            savePem(ca, authority.build(signer()));
            credentials("server", serverCertificate, serverPrivateKey, KeyPurposeId.id_kp_serverAuth,
                    new GeneralName(GeneralName.dNSName, "localhost"),
                    new GeneralName(GeneralName.iPAddress, "127.0.0.1"));
            credentials("client", clientCertificate, clientPrivateKey, KeyPurposeId.id_kp_clientAuth,
                    new GeneralName(GeneralName.uniformResourceIdentifier, CLIENT_IDENTITY));
            credentials("denied-client", deniedClientCertificate, deniedClientPrivateKey,
                    KeyPurposeId.id_kp_clientAuth,
                    new GeneralName(GeneralName.uniformResourceIdentifier, DENIED_CLIENT_IDENTITY));
        } catch (Exception failure) {
            try {
                close();
            } catch (Exception cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    public Path directory() { return directory; }
    public Path ca() { return ca; }
    public Path serverCertificate() { return serverCertificate; }
    public Path serverPrivateKey() { return serverPrivateKey; }
    public Path clientCertificate() { return clientCertificate; }
    public Path clientPrivateKey() { return clientPrivateKey; }
    public Path deniedClientCertificate() { return deniedClientCertificate; }
    public Path deniedClientPrivateKey() { return deniedClientPrivateKey; }

    /** The caller owns and must shut down the returned channel. */
    public ManagedChannel authenticatedChannel(String target) throws Exception {
        return channel(target, clientCertificate, clientPrivateKey);
    }

    /** Uses a trusted certificate whose workload URI has no permission. */
    public ManagedChannel deniedChannel(String target) throws Exception {
        return channel(target, deniedClientCertificate, deniedClientPrivateKey);
    }

    /** Trusts the server CA while sending no client certificate. */
    public ManagedChannel noClientChannel(String target) throws Exception {
        return NettyChannelBuilder.forTarget(target)
                .sslContext(GrpcSslContexts.forClient().trustManager(ca.toFile()).build())
                .maxInboundMessageSize(64 * 1024)
                .build();
    }

    private ManagedChannel channel(String target, Path certificate, Path privateKey) throws Exception {
        return NettyChannelBuilder.forTarget(target)
                .sslContext(GrpcSslContexts.forClient().trustManager(ca.toFile())
                        .keyManager(certificate.toFile(), privateKey.toFile()).build())
                .maxInboundMessageSize(64 * 1024)
                .build();
    }

    private void credentials(String commonName, Path certificate, Path privateKey,
            KeyPurposeId purpose, GeneralName... alternatives) throws Exception {
        var keyPair = generateKeyPair();
        var builder = certificateBuilder(new X500Name("CN=" + commonName), keyPair);
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
        builder.addExtension(Extension.keyUsage, true,
                new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
        builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(purpose));
        builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(alternatives));
        savePem(certificate, builder.build(signer()));
        savePem(privateKey, new PemObject("PRIVATE KEY", keyPair.getPrivate().getEncoded()));
    }

    private JcaX509v3CertificateBuilder certificateBuilder(X500Name subject, KeyPair keyPair) {
        Instant now = Instant.now();
        BigInteger serial = new BigInteger(159, new SecureRandom()).add(BigInteger.ONE);
        return new JcaX509v3CertificateBuilder(issuer, serial, Date.from(now.minusSeconds(60)),
                Date.from(now.plusSeconds(24 * 60 * 60)), subject, keyPair.getPublic());
    }

    private ContentSigner signer() throws Exception {
        return new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider(new BouncyCastleProvider()).build(authorityKey.getPrivate());
    }

    private static KeyPair generateKeyPair() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static void savePem(Path path, Object value) throws Exception {
        try (var writer = new JcaPEMWriter(Files.newBufferedWriter(path))) {
            writer.writeObject(value);
        }
    }

    @Override
    public void close() throws Exception {
        if (!Files.exists(directory)) return;
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }
}
