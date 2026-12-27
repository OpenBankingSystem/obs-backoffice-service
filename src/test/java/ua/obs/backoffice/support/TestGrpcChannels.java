package ua.obs.backoffice.support;

import java.util.List;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.grpc.client.ClientInterceptorsConfigurer;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.NettyGrpcChannelFactory;
import ua.obs.backoffice.infrastructure.config.AuthDependencyProperties;
import ua.obs.backoffice.infrastructure.config.BusinessServicesProperties;
import ua.obs.backoffice.infrastructure.grpc.client.MtlsChannelCredentials;

/** Spring gRPC's Netty channel factory with the production mTLS credentials, outside an application context. */
public final class TestGrpcChannels implements AutoCloseable {
    private final MtlsChannelCredentials credentials;
    private final NettyGrpcChannelFactory factory;

    public TestGrpcChannels(BusinessServicesProperties business) {
        this(new AuthDependencyProperties(null, null, null, null, null, null), business);
    }

    public TestGrpcChannels(AuthDependencyProperties auth, BusinessServicesProperties business) {
        credentials = new MtlsChannelCredentials(auth, business);
        var context = new GenericApplicationContext();
        context.refresh();
        var interceptors = new ClientInterceptorsConfigurer(context);
        interceptors.afterPropertiesSet();
        factory = new NettyGrpcChannelFactory(List.of(), interceptors);
        factory.setCredentialsProvider(credentials);
        // As GrpcClientProperties resolves an unnamed host:port or resolver URI target: unchanged.
        factory.setVirtualTargets(target -> target);
    }

    public GrpcChannelFactory factory() {
        return factory;
    }

    @Override
    public void close() {
        factory.destroy();
        credentials.destroy();
    }
}
