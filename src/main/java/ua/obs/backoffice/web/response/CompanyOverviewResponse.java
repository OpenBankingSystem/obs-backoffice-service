package ua.obs.backoffice.web.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import ua.obs.backoffice.web.model.CardModels;
import ua.obs.backoffice.web.model.PayrollModels;

/** Token-based previews retain owner cursors; Payroll previews use the separate page/size list route. */
public record CompanyOverviewResponse(CompanyResponse company, Instant observedAt,
        Section<AccountPageResponse> accounts, Section<AccountPolicyResponse> accountPolicy,
        Section<MembershipPageResponse> memberships, Section<CorporateRolePageResponse> roles,
        Section<PaymentPageResponse> payments, Section<CardModels.Page> cards,
        Section<List<PayrollModels.RecordView<PayrollModels.Project>>> payrollProjects) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Section<T>(String status, T data, String code) {
        public static <T> Section<T> ready(T data) { return new Section<>("AVAILABLE", data, null); }
        public static <T> Section<T> denied() { return new Section<>("FORBIDDEN", null, "ACCESS_DENIED"); }
        public static <T> Section<T> failed(String code) { return new Section<>("UNAVAILABLE", null, code); }
    }
}
