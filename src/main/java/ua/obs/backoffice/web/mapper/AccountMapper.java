package ua.obs.backoffice.web.mapper;

import static ua.obs.backoffice.web.mapper.ProtoValues.each;
import static ua.obs.backoffice.web.mapper.ProtoValues.instant;
import static ua.obs.backoffice.web.mapper.ProtoValues.set;

import ua.obs.account.api.v1.Account;
import ua.obs.account.api.v1.AccountDetails;
import ua.obs.account.api.v1.AccountPage;
import ua.obs.account.api.v1.ClientAccountPolicy;
import ua.obs.account.api.v1.PaymentLimit;
import ua.obs.account.api.v1.PolicyDefinition;
import ua.obs.account.api.v1.UserAccountPolicy;
import ua.obs.backoffice.web.model.AccountPolicyDefinition;
import ua.obs.backoffice.web.response.AccountPageResponse;
import ua.obs.backoffice.web.response.AccountPolicyResponse;
import ua.obs.backoffice.web.response.AccountResponse;
import ua.obs.backoffice.web.response.UserAccountPolicyResponse;

/** Translates between the Backoffice account API and Account's {@code account.proto}. */
public final class AccountMapper {
    private AccountMapper() {
    }

    public static PolicyDefinition toProto(AccountPolicyDefinition definition) {
        var proto = PolicyDefinition.newBuilder();
        each(definition.limits(), limit -> proto.addLimits(toProto(limit)));
        return proto.build();
    }

    public static AccountPolicyResponse toResponse(ClientAccountPolicy policy) {
        return new AccountPolicyResponse(policy.getClientId(), policy.getRevision(),
                policy.hasDefinition() ? toModel(policy.getDefinition()) : null,
                instant(policy.hasUpdatedAt(), policy.getUpdatedAt()));
    }

    public static UserAccountPolicyResponse toResponse(UserAccountPolicy policy) {
        return new UserAccountPolicyResponse(policy.getClientId(), policy.getUserId(), policy.getRevision(),
                policy.hasDefinition() ? toModel(policy.getDefinition()) : null,
                instant(policy.hasUpdatedAt(), policy.getUpdatedAt()));
    }

    public static AccountPageResponse toResponse(AccountPage page) {
        return new AccountPageResponse(page.getAccountsList().stream().map(AccountMapper::toResponse).toList(),
                page.getNextPageToken());
    }

    private static AccountResponse toResponse(Account account) {
        return new AccountResponse(account.getId(), account.hasData() ? toResponse(account.getData()) : null,
                account.getRevision(), instant(account.hasCreatedAt(), account.getCreatedAt()),
                instant(account.hasUpdatedAt(), account.getUpdatedAt()));
    }

    private static AccountResponse.Details toResponse(AccountDetails data) {
        return new AccountResponse.Details(data.getClientId(), data.getProviderCode(), data.getBankAccountId(),
                data.getCompanyName(), data.getAccountName(), data.hasBankClientId() ? data.getBankClientId() : null,
                data.getAccountNumber(), data.hasBalanceAccountCode() ? data.getBalanceAccountCode() : null,
                data.getCurrencyCode(), data.hasCurrencyNumericCode() ? data.getCurrencyNumericCode() : null,
                data.getStatus().name(), data.hasAccountTypeName() ? data.getAccountTypeName() : null,
                data.getBankAccountType().name(), data.hasBranchName() ? data.getBranchName() : null,
                data.hasBalance() ? data.getBalance() : null,
                data.hasBlockedAmount() ? data.getBlockedAmount() : null,
                data.hasOverdraftLimit() ? data.getOverdraftLimit() : null,
                data.hasBalanceBeginDay() ? data.getBalanceBeginDay() : null,
                data.hasTurnoverDebit() ? data.getTurnoverDebit() : null,
                data.hasTurnoverCredit() ? data.getTurnoverCredit() : null,
                instant(data.hasOpenedDate(), data.getOpenedDate()),
                instant(data.hasDateLastMove(), data.getDateLastMove()),
                instant(data.hasDateFirstMove(), data.getDateFirstMove()),
                instant(data.hasLastSyncedAt(), data.getLastSyncedAt()),
                data.hasMainAccount() ? data.getMainAccount() : null,
                instant(data.hasClosedDate(), data.getClosedDate()));
    }

    private static AccountPolicyDefinition toModel(PolicyDefinition definition) {
        return new AccountPolicyDefinition(definition.getLimitsList().stream().map(AccountMapper::toModel).toList());
    }

    private static PaymentLimit toProto(AccountPolicyDefinition.PaymentLimit limit) {
        var proto = PaymentLimit.newBuilder();
        set(limit.userId(), proto::setUserId);
        set(limit.accountId(), proto::setAccountId);
        set(limit.currencyCode(), proto::setCurrencyCode);
        set(limit.maxAmountMinor(), proto::setMaxAmountMinor);
        set(limit.enabled(), proto::setEnabled);
        return proto.build();
    }

    private static AccountPolicyDefinition.PaymentLimit toModel(PaymentLimit limit) {
        return new AccountPolicyDefinition.PaymentLimit(limit.hasUserId() ? limit.getUserId() : null,
                limit.hasAccountId() ? limit.getAccountId() : null, limit.getCurrencyCode(),
                limit.hasMaxAmountMinor() ? limit.getMaxAmountMinor() : null,
                limit.hasEnabled() ? limit.getEnabled() : null);
    }
}
