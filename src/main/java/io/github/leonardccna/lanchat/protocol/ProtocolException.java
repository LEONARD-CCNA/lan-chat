package io.github.leonardccna.lanchat.protocol;

import java.io.Serial;

/** A request the server refuses. The code is sent to the client so programs can react to it; the text is for people. */
public final class ProtocolException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public ProtocolException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
