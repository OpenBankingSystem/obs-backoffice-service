package ua.obs.backoffice.infrastructure.grpc.gateway;

import java.util.UUID;
import org.springframework.stereotype.Service;
import ua.obs.backoffice.domain.exception.BackofficeProblem;
import ua.obs.backoffice.infrastructure.grpc.client.BusinessGrpcClients;
import ua.obs.signature.admin.v1.MatrixStatus;
import ua.obs.signature.admin.v1.ReadMatrixStatusRequest;
import ua.obs.signature.admin.v1.ResetMatrixRequest;
import ua.obs.signature.admin.v1.SignatureMatrixAdministrationServiceGrpc;

/** The bank sees whether a company can sign and may reset its matrix, but never chooses the signers. */
@Service
public class SignatureMatrixGateway {
    private final BusinessGrpcClients clients;

    public SignatureMatrixGateway(BusinessGrpcClients clients) { this.clients = clients; }

    public MatrixStatus status(UUID companyId) {
        CorporateManagement.requireClientId(companyId);
        var request = ReadMatrixStatusRequest.newBuilder().setClientId(companyId.toString()).build();
        return clients.invoke("matrix", channel -> SignatureMatrixAdministrationServiceGrpc.newBlockingStub(channel).readMatrixStatus(request));
    }

    public MatrixStatus reset(String companyId, long expectedRevision, String key) {
        var request = request(companyId, expectedRevision, key);
        return clients.invoke("matrix", channel -> SignatureMatrixAdministrationServiceGrpc.newBlockingStub(channel).resetMatrix(request));
    }

    public static ResetMatrixRequest request(String companyId, long expectedRevision, String key) {
        CorporateManagement.requireClientId(UUID.fromString(companyId));
        if (expectedRevision < 1) throw new BackofficeProblem(400, "INVALID_REVISION");
        return ResetMatrixRequest.newBuilder().setClientId(companyId).setExpectedRevision(expectedRevision)
                .setIdempotencyKey(CorporateManagement.scopedKey(key)).build();
    }
}
