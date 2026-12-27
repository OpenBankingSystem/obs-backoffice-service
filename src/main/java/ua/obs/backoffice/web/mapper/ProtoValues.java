package ua.obs.backoffice.web.mapper;

import com.google.protobuf.ProtocolMessageEnum;
import com.google.protobuf.Timestamp;
import com.google.protobuf.util.Timestamps;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import ua.obs.backoffice.domain.exception.BackofficeProblem;

/** Value conversions shared by the explicit API ↔ protobuf mappings. */
final class ProtoValues {
    private ProtoValues() {
    }

    /** An absent (null) API value leaves the protobuf field unset, which keeps optional presence. */
    static <T> void set(T value, Consumer<T> setter) {
        if (value != null) setter.accept(value);
    }

    /** A null element is malformed input, as in canonical protobuf JSON. */
    static <T> void each(List<T> values, Consumer<T> adder) {
        if (values == null) return;
        for (var value : values) {
            if (value == null) throw invalid();
            adder.accept(value);
        }
    }

    /** Accepts only full protobuf enum names, for example {@code CLIENT_KIND_LIMITED_LIABILITY}. */
    static <E extends Enum<E> & ProtocolMessageEnum> E enumValue(Class<E> type, String name) {
        try {
            var value = Enum.valueOf(type, name);
            if ("UNRECOGNIZED".equals(value.name())) throw invalid();
            return value;
        } catch (IllegalArgumentException unknown) {
            throw invalid();
        }
    }

    static Instant instant(boolean present, Timestamp value) {
        return present ? Instant.ofEpochSecond(value.getSeconds(), value.getNanos()) : null;
    }

    static Timestamp timestamp(Instant value) {
        var result = Timestamp.newBuilder().setSeconds(value.getEpochSecond()).setNanos(value.getNano()).build();
        if (!Timestamps.isValid(result)) throw invalid();
        return result;
    }

    static BackofficeProblem invalid() {
        return new BackofficeProblem(400, "INVALID_REQUEST");
    }
}
