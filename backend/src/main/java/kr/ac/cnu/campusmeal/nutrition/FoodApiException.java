package kr.ac.cnu.campusmeal.nutrition;

final class FoodApiException extends RuntimeException {
    enum Reason { KEY_MISSING, ACCESS_DENIED, RATE_LIMITED, HTTP_ERROR, CONNECTION_ERROR, INVALID_RESPONSE, PROVIDER_ERROR }

    private final Reason reason;
    private Diagnostic diagnostic;

    record Diagnostic(int upstreamStatus, String contentType, boolean bodyEmpty, String stage) {}

    FoodApiException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    boolean keyMissing() {
        return reason == Reason.KEY_MISSING;
    }

    Reason reason() {
        return reason;
    }

    FoodApiException withDiagnostic(Diagnostic value) {
        diagnostic = value;
        return this;
    }

    Diagnostic diagnostic() {
        return diagnostic;
    }
}
