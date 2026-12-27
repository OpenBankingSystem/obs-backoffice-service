package ua.obs.backoffice.infrastructure.grpc.client;

import io.grpc.ChannelCredentials;
import io.grpc.TlsChannelCredentials;
import io.grpc.util.AdvancedTlsX509KeyManager;
import io.grpc.util.AdvancedTlsX509TrustManager;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.grpc.client.ChannelCredentialsProvider;
import org.springframework.stereotype.Component;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;

/**
 * Client mTLS identity for every configured gRPC target; replaces Spring gRPC's static SSL bundles.
 * Certificate, PKCS#8 key and CA files are re-read periodically, so rotated credentials apply to new
 * TLS handshakes without a restart. Unreadable files keep the previous credentials. A target without
 * configured material never falls back to plaintext.
 */
@Component
public class MtlsChannelCredentials implements ChannelCredentialsProvider, DisposableBean {
    private static final Logger log = LoggerFactory.getLogger(MtlsChannelCredentials.class);
    private static final Duration REFRESH = Duration.ofMinutes(1);

    private final Map<String, ChannelCredentials> targets = new HashMap<>();
    private final List<Material> materials = new ArrayList<>();
    private final ScheduledExecutorService reloader;

    @Autowired
    public MtlsChannelCredentials(AuthDependencyProperties auth, BusinessServicesProperties business) {
        this(auth, business, REFRESH);
    }

    MtlsChannelCredentials(AuthDependencyProperties auth, BusinessServicesProperties business, Duration refresh) {
        if (configured(auth.endpoint())) {
            targets.put(auth.endpoint(),
                    load("Invalid Auth mTLS configuration", auth.certificate(), auth.privateKey(), auth.ca()).credentials());
        }
        var endpoints = business.endpoints().values().stream().filter(MtlsChannelCredentials::configured).distinct().toList();
        if (!endpoints.isEmpty()) {
            var credentials = load("Invalid business service mTLS configuration",
                    business.certificate(), business.privateKey(), business.ca()).credentials();
            for (var endpoint : endpoints) {
                // One target cannot present two workload identities.
                if (targets.putIfAbsent(endpoint, credentials) != null)
                    throw new IllegalStateException("Auth and business services must use different endpoints");
            }
        }
        if (materials.isEmpty()) {
            reloader = null;
        } else {
            reloader = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("grpc-mtls-reload").daemon().factory());
            reloader.scheduleWithFixedDelay(this::reload, refresh.toMillis(), refresh.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public ChannelCredentials getChannelCredentials(String target) {
        var credentials = targets.get(target);
        if (credentials == null) throw new IllegalStateException("No mTLS identity is configured for gRPC target " + target);
        return credentials;
    }

    @Override
    public void destroy() {
        if (reloader != null) reloader.shutdownNow();
    }

    private Material load(String failure, String certificate, String privateKey, String ca) {
        var material = new Material(new File(certificate), new File(privateKey), new File(ca), new AdvancedTlsX509KeyManager(),
                newTrustManager());
        try {
            material.reload();
        } catch (IOException | GeneralSecurityException exception) {
            throw new IllegalStateException(failure, exception);
        }
        materials.add(material);
        return material;
    }

    private void reload() {
        for (var material : materials) {
            try {
                material.reload();
            } catch (IOException | GeneralSecurityException | RuntimeException failure) {
                log.warn("Keeping previous mTLS credentials: cannot reload {}, {} or {}",
                        material.certificate(), material.privateKey(), material.ca(), failure);
            }
        }
    }

    private static AdvancedTlsX509TrustManager newTrustManager() {
        try {
            return AdvancedTlsX509TrustManager.newBuilder()
                    .setVerification(AdvancedTlsX509TrustManager.Verification.CERTIFICATE_AND_HOST_NAME_VERIFICATION).build();
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static boolean configured(String endpoint) {
        return endpoint != null && !endpoint.isBlank();
    }

    private record Material(File certificate, File privateKey, File ca, AdvancedTlsX509KeyManager identity,
            AdvancedTlsX509TrustManager trust) {
        void reload() throws IOException, GeneralSecurityException {
            identity.updateIdentityCredentials(certificate, privateKey);
            trust.updateTrustCredentials(ca);
        }

        ChannelCredentials credentials() {
            return TlsChannelCredentials.newBuilder().keyManager(identity).trustManager(trust).build();
        }
    }
}
