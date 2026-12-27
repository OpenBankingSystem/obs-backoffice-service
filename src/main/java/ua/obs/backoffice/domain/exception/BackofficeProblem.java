package ua.obs.backoffice.domain.exception;

public class BackofficeProblem extends RuntimeException {
    private final int httpStatus;
    private final String code;

    public BackofficeProblem(int httpStatus, String code) {
        super(code);
        this.httpStatus = httpStatus;
        this.code = code;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String code() {
        return code;
    }
}
