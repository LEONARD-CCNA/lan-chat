package io.github.leonardccna.lanchat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.fail;

/** A raw protocol client for tests: send lines, wait for the line you expect. */
final class TestClient implements AutoCloseable {
    final Socket socket;
    private final BufferedReader in;
    private final OutputStream out;
    final List<String> seen = new ArrayList<>();

    TestClient(int port) throws IOException {
        socket = new Socket("127.0.0.1", port);
        socket.setSoTimeout(3000);
        in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        out = socket.getOutputStream();
    }

    static TestClient as(int port, String nick) throws IOException {
        TestClient c = new TestClient(port);
        c.expectStart("HELLO ");
        c.send("NICK " + nick);
        c.expect("OK NICK " + nick);
        return c;
    }

    TestClient send(String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
        return this;
    }

    void sendRaw(byte[] bytes) throws IOException {
        out.write(bytes);
        out.flush();
    }

    /** Next line, or null if the server closed the connection. */
    String next() throws IOException {
        String line = in.readLine();
        if (line != null) {
            seen.add(line);
        }
        return line;
    }

    /** Reads until the exact line arrives; fails if the connection closes or goes quiet first. */
    String expect(String wanted) throws IOException {
        return expectMatching(wanted, false);
    }

    String expectStart(String prefix) throws IOException {
        return expectMatching(prefix, true);
    }

    private String expectMatching(String wanted, boolean prefix) throws IOException {
        List<String> skipped = new ArrayList<>();
        try {
            while (true) {
                String line = next();
                if (line == null) {
                    fail("Connection closed waiting for '" + wanted + "'. Got: " + skipped);
                }
                if (prefix ? line.startsWith(wanted) : line.equals(wanted)) {
                    return line;
                }
                skipped.add(line);
            }
        } catch (SocketTimeoutException e) {
            fail("Timed out waiting for '" + wanted + "'. Got: " + skipped);
            return null;
        }
    }

    /** True if the server closes the connection within the read timeout. */
    boolean closedByServer() throws IOException {
        try {
            while (next() != null) {
                // Drain until the end.
            }
            return true;
        } catch (SocketTimeoutException e) {
            return false;
        } catch (IOException e) {
            return true; // A reset also means it's closed.
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
