package ua.obs.backoffice.web.response;

/** {@code configured}: documents can be signed, and a change needs the signatures of the current signers. */
public record SignatureMatrixStatusResponse(String companyId, String revision, boolean configured, int groups, boolean changePending) {
}
