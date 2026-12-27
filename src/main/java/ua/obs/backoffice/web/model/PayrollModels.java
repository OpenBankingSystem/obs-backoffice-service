package ua.obs.backoffice.web.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Explicit Payroll HTTP contracts; the owner retains calculation, tax validation and payment delivery. */
public final class PayrollModels {
    private PayrollModels() { }
    public enum CompensationType { FIXED, HOURLY }
    public enum ContributionCategory { STANDARD, DISABILITY }
    public enum ReportBasis { DAILY, MONTHLY }
    public enum RunState { CALCULATED, FINALIZED }

    public record Payee(@NotBlank @Size(max=140) String name, @NotNull @Pattern(regexp="[0-9]{8}|[0-9]{10}") String taxId,
            @NotNull @Pattern(regexp="UA[0-9]{27}") String iban, @NotBlank @Size(max=140) String bankName,
            @Pattern(regexp="[0-9]{8}") String budgetCode) { }
    public record Project(@NotBlank @Size(max=140) String legalName, @NotNull @Pattern(regexp="[0-9]{8}|[0-9]{10}") String legalTaxId,
            @NotNull @Pattern(regexp="[A-Z0-9_-]{1,32}") String providerCode, @Size(max=128) String bankProjectReference,
            @NotBlank @Size(max=64) String contractNumber, @NotNull LocalDate contractDate,
            @NotNull UUID sourceAccountId, UUID commissionAccountId, @Pattern(regexp="UA[0-9]{27}") String transitIban,
            @NotNull @Valid Payee incomeTaxRecipient, @NotNull @Valid Payee militaryLevyRecipient,
            @NotNull @Valid Payee contributionRecipient) { }
    public record Compensation(@NotNull CompensationType type,
            @Positive @JsonFormat(shape=JsonFormat.Shape.STRING) long rateMinor) { }
    public record SocialTaxBenefit(@Positive @JsonFormat(shape=JsonFormat.Shape.STRING) long benefitMinor,
            @Positive @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeThresholdMinor,
            @NotBlank String evidenceReference) { }
    public record EmployeeTaxProfile(@NotNull ContributionCategory contributionCategory, boolean primaryEmployment,
            boolean fullMonthOrAllScheduledDays, boolean minimumContributionEligible,
            String supportingDocumentReference, @Valid SocialTaxBenefit socialTaxBenefit) { }
    public record Employee(@NotBlank @Size(max=128) String externalReference, UUID userId,
            @NotBlank @Size(max=64) String employeeNumber, @NotBlank @Size(max=140) String fullName,
            @NotNull @Pattern(regexp="[0-9]{10}") String taxId, LocalDate birthDate, @NotNull LocalDate hiredDate,
            LocalDate terminatedDate, @Size(max=128) String department, @Size(max=128) String position,
            @NotNull @Pattern(regexp="UA[0-9]{27}") String recipientIban, @NotBlank @Size(max=140) String bankName,
            @Size(max=128) String bankEmployeeReference, UUID cardId, UUID storedCardToken,
            @NotNull @Valid Compensation compensation, @NotNull @Valid EmployeeTaxProfile taxProfile, boolean active) { }
    public record TimeEntry(@NotNull LocalDate date,
            @Min(0) @Max(1440) @JsonFormat(shape=JsonFormat.Shape.STRING) long workedMinutes,
            @Min(0) @Max(1440) @JsonFormat(shape=JsonFormat.Shape.STRING) long plannedMinutes,
            @NotBlank @Size(max=128) String externalReference, @Size(max=256) String note) { }
    public record WorkSummary(@PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long workedMinutes,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long plannedMinutes,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long bonusMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long adjustmentsMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long advancesPaidMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long claimedGrossMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long claimedNetMinor) { }
    public record AlreadyPaidTaxes(@PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyMinor,
            @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) long contributionMinor) { }
    public record MonthlyReport(@NotNull YearMonth period, @NotNull ReportBasis basis,
            @NotNull @Valid Compensation appliedCompensation, @NotNull @Valid WorkSummary work,
            @Valid AlreadyPaidTaxes alreadyPaidTaxes, @Size(max=32) List<@NotNull UUID> supportingDocuments,
            @NotBlank @Size(max=128) String externalReference, @Valid EmployeeTaxProfile appliedTaxProfile) { }
    public record Edit<T>(@NotNull @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long expectedRevision,
            @NotNull @Valid T details) { }
    public record ReportItem(@NotNull UUID employeeId,
            @NotNull @PositiveOrZero @JsonFormat(shape=JsonFormat.Shape.STRING) Long expectedRevision,
            @NotNull @Valid MonthlyReport details) { }
    public record Reports(@NotNull @Size(min=1,max=500) List<@NotNull @Valid ReportItem> reports) { }
    public record Calculate(@NotNull YearMonth period, @NotNull LocalDate paymentDate,
            @NotBlank @Size(max=64) String documentNumber, @Size(max=500) List<@NotNull UUID> employeeIds) { }
    public record Finalize(@NotNull @Positive @JsonFormat(shape=JsonFormat.Shape.STRING) Long expectedRevision) { }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RecordView<T>(UUID id, UUID projectId, UUID employeeId, String kind,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long revision, T details, Instant createdAt, Instant updatedAt) { }
    public record TaxPolicy(UUID id, String version, LocalDate effectiveFrom, LocalDate effectiveTo,
            BigDecimal incomeTaxRate, BigDecimal militaryLevyRate, BigDecimal employerContributionRate,
            BigDecimal disabilityContributionRate, @JsonFormat(shape=JsonFormat.Shape.STRING) long minimumWageMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long maximumContributionBaseMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long standardBenefitMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long standardBenefitIncomeThresholdMinor, String source) { }
    public record Calculation(@JsonFormat(shape=JsonFormat.Shape.STRING) long grossBaseMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long bonusMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long adjustmentsMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long grossMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long benefitAppliedMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxBaseMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyBaseMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long employerContributionBaseMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long employerContributionMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long netMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long advancesPaidMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long payableNetMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long employerCostMinor, UUID policyId,
            String policyVersion, String policySource) { }
    public record Line(UUID id, UUID employeeId, @JsonFormat(shape=JsonFormat.Shape.STRING) long employeeRevision,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long reportRevision, Employee employee, MonthlyReport report,
            Calculation calculation, @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxPayableMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyPayableMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long contributionPayableMinor) { }
    public record Totals(@JsonFormat(shape=JsonFormat.Shape.STRING) long grossMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long contributionMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long netMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long payableNetMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long employerCostMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long incomeTaxPayableMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long militaryLevyPayableMinor,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long contributionPayableMinor) { }
    public record Run(YearMonth period, LocalDate paymentDate, String documentNumber, RunState state,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long projectRevision, Project project, TaxPolicy taxPolicy,
            List<Line> lines, Totals totals, UUID registerDocumentId) { }
    public record Payment(UUID id, UUID runId, UUID lineId, String kind,
            @JsonFormat(shape=JsonFormat.Shape.STRING) long amountMinor, UUID paymentId,
            @JsonFormat(shape=JsonFormat.Shape.STRING) Long paymentRevision, String paymentState,
            String deliveryState, int attempts, String lastError, Instant nextAttemptAt) { }
}
