package ua.obs.backoffice.web.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.protobuf.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import ua.obs.access.api.v1.AccessMembership;
import ua.obs.access.api.v1.MemberVacation;

class MembershipMapperTest {
    @Test void exposesVacationIntervalWhichTemporarilySuspendsMemberAccess() {
        Instant from = Instant.parse("2026-10-01T00:00:00Z");
        Instant until = Instant.parse("2026-10-20T00:00:00Z");
        var membership = AccessMembership.newBuilder().setVacation(MemberVacation.newBuilder()
                .setFrom(Timestamp.newBuilder().setSeconds(from.getEpochSecond()))
                .setUntil(Timestamp.newBuilder().setSeconds(until.getEpochSecond()))).build();
        var response = MembershipMapper.toResponse(membership);
        assertThat(response.vacation().from()).isEqualTo(from);
        assertThat(response.vacation().until()).isEqualTo(until);
        assertThat(JsonMapper.builder().build().writeValueAsString(response))
                .contains("\"vacation\":{\"from\":\"2026-10-01T00:00:00Z\",\"until\":\"2026-10-20T00:00:00Z\"}");
    }

    @Test void omitsVacationWhenNoneIsScheduled() {
        var response = MembershipMapper.toResponse(AccessMembership.getDefaultInstance());
        assertThat(response.vacation()).isNull();
        assertThat(JsonMapper.builder().build().writeValueAsString(response)).doesNotContain("vacation");
    }
}
