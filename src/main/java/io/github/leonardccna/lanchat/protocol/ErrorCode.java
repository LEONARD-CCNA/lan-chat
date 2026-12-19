package io.github.leonardccna.lanchat.protocol;

/** Every error the server can send, as {@code ERR <CODE> <explanation>}. */
public enum ErrorCode {
    UNKNOWN_COMMAND,
    BAD_ARGUMENTS,
    BAD_NAME,
    NICK_REQUIRED,
    NICK_TAKEN,
    NOT_IN_ROOM,
    NO_SUCH_USER,
    LINE_TOO_LONG,
    SLOW_DOWN,
    SERVER_FULL,
    TIMEOUT
}
