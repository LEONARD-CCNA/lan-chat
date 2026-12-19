package io.github.leonardccna.lanchat.client;

import io.github.leonardccna.lanchat.protocol.LineReader;
import io.github.leonardccna.lanchat.protocol.ProtocolException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** The terminal client: one thread prints what the server sends, the main thread sends what you type. */
public final class ChatClient {
    private final String host;
    private final int port;
    private final String nick;
    private final String firstRoom;

    public ChatClient(String host, int port, String nick, String firstRoom) {
        this.host = host;
        this.port = port;
        this.nick = nick;
        this.firstRoom = firstRoom;
    }

    public void run(BufferedReader keyboard, PrintStream screen) throws IOException {
        ClientState state = new ClientState();
        Display display = new Display(state, ZoneId.systemDefault());
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 5000);
            Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            Object writeLock = new Object();
            Sender send = line -> {
                synchronized (writeLock) {
                    out.write(line + "\n");
                    out.flush();
                }
            };

            AtomicBoolean quitting = new AtomicBoolean();
            Thread reader = Thread.ofVirtual().start(() -> {
                LineReader in;
                try {
                    in = new LineReader(socket.getInputStream(), 64 * 1024);
                    String line;
                    while ((line = in.readLine()) != null) {
                        String shown = display.format(line);
                        if (shown != null) {
                            screen.println(shown);
                        }
                    }
                } catch (IOException | ProtocolException e) {
                    // Connection ended.
                }
                if (!quitting.get()) {
                    screen.println("Disconnected from the server. Press Enter to exit.");
                }
            });

            // Stay connected while idle; the server drops clients it hasn't heard from in five minutes.
            ScheduledExecutorService pinger = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
            pinger.scheduleAtFixedRate(() -> {
                try {
                    send.line("PING");
                } catch (IOException ignored) {
                    // The reader will report the disconnect.
                }
            }, 60, 60, TimeUnit.SECONDS);

            try {
                send.line("NICK " + nick);
                if (firstRoom != null) {
                    send.line("JOIN " + firstRoom);
                }
                String typed;
                while (reader.isAlive() && (typed = keyboard.readLine()) != null) {
                    Input.Action action = Input.parse(typed, state);
                    switch (action) {
                        case Input.Send s -> send.line(s.line());
                        case Input.Show s -> {
                            if (!s.text().isEmpty()) {
                                screen.println(s.text());
                            }
                        }
                        case Input.Quit q -> {
                            quitting.set(true);
                            send.line(q.line());
                            reader.join(2000);
                            return;
                        }
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                pinger.shutdownNow();
            }
        }
    }

    @FunctionalInterface
    private interface Sender {
        void line(String line) throws IOException;
    }
}
