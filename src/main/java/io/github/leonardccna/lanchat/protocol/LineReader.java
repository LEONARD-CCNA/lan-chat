package io.github.leonardccna.lanchat.protocol;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Reads UTF-8 lines with a hard limit on their length. A plain BufferedReader keeps reading until it finds a newline,
 * so one client sending a gigabyte with no newline would use a gigabyte of the server's memory.
 */
public final class LineReader {
    private final InputStream in;
    private final int maxBytes;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();

    public LineReader(InputStream in, int maxBytes) {
        this.in = in;
        this.maxBytes = maxBytes;
    }

    /** Returns the next line without its line ending, or null at end of stream. */
    public String readLine() throws IOException, ProtocolException {
        buffer.reset();
        boolean tooLong = false;
        while (true) {
            int b = in.read();
            if (b == -1) {
                return buffer.size() == 0 && !tooLong ? null : finish(tooLong);
            }
            if (b == '\n') {
                return finish(tooLong);
            }
            if (tooLong) {
                continue; // Skip the rest of an over-long line so the next one starts cleanly.
            }
            if (buffer.size() >= maxBytes) {
                tooLong = true;
                continue;
            }
            buffer.write(b);
        }
    }

    private String finish(boolean tooLong) throws ProtocolException {
        if (tooLong) {
            throw new ProtocolException(ErrorCode.LINE_TOO_LONG, "Lines can be at most " + maxBytes + " bytes.");
        }
        String line = buffer.toString(StandardCharsets.UTF_8);
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }
}
