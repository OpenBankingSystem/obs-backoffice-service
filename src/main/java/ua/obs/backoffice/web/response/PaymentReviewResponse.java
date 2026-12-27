package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** A held payment for analysts: every rule that fired, beneficiary hints only, and the resolution once made. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PaymentReviewResponse(String assessmentId, String clientId, String userId, String paymentId,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) long paymentRevision,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) long amountMinor, String currency, String paymentType,
                                    FraudBlockResponse.CounterpartyHint beneficiaryAccount, FraudBlockResponse.CounterpartyHint beneficiaryTaxId,
                                    boolean newBeneficiary, List<String> signals, Instant assessedAt, Instant reviewDeadline, String status,
                                    String outcome, String label, String resolvedByEmployeeId, Instant resolvedAt, String caseReference) { }
