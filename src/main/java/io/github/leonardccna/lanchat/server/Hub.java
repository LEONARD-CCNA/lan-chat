package io.github.leonardccna.lanchat.server;

import io.github.leonardccna.lanchat.protocol.Command;
import io.github.leonardccna.lanchat.protocol.ErrorCode;
import io.github.leonardccna.lanchat.protocol.Names;
import io.github.leonardccna.lanchat.protocol.ProtocolException;
import io.github.leonardccna.lanchat.protocol.Text;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Everyone who is connected, every room and its recent history. All of it is guarded by this object's lock: a chat
 * server's state changes are tiny, so one lock keeps it simple and correct, while the slow part, writing to sockets,
 * happens outside it on each session's own writer thread.
 */
final class Hub {
    static final int MAX_ROOMS = 100;

    record Line(Instant time, String nick, String text) {
    }

    private static final class Room {
        final String name;
        final Set<Session> members = new LinkedHashSet<>();
        final Deque<Line> history = new ArrayDeque<>();

        Room(String name) {
            this.name = name;
        }
    }

    private final ServerConfig config;
    private final Set<Session> sessions = new LinkedHashSet<>();
    private final Map<String, Session> byNick = new HashMap<>();
    private final Map<String, Room> rooms = new TreeMap<>();
    private final Map<Session, Set<Room>> joined = new HashMap<>();

    Hub(ServerConfig config) {
        this.config = config;
    }

    synchronized boolean admit(Session session) {
        if (sessions.size() >= config.maxClients()) {
            return false;
        }
        sessions.add(session);
        joined.put(session, new LinkedHashSet<>());
        return true;
    }

    synchronized int clientCount() {
        return sessions.size();
    }

    synchronized List<Session> allSessions() {
        return new ArrayList<>(sessions);
    }

    /** Carries out one command. Replies and broadcasts are queued on the sessions' outboxes, not written here. */
    synchronized void handle(Session from, Command c) throws ProtocolException {
        if (from.nick() == null && c.verb() != Command.Verb.NICK && c.verb() != Command.Verb.PING
                && c.verb() != Command.Verb.QUIT) {
            throw new ProtocolException(ErrorCode.NICK_REQUIRED, "Choose a nickname first, with NICK yourname.");
        }
        switch (c.verb()) {
            case NICK -> nick(from, c.target());
            case JOIN -> join(from, c.target());
            case PART -> part(from, room(from, c.target()));
            case MSG -> say(from, room(from, c.target()), c.text());
            case PM -> privateMessage(from, c.target(), c.text());
            case WHO -> from.send(names(room(from, c.target())));
            case ROOMS -> from.send(roomList());
            case PING -> from.send(c.text().isEmpty() ? "PONG" : "PONG " + Text.clean(c.text()).replace(' ', '_'));
            case QUIT -> {
                // The session closes itself after this returns; leave() then tells everyone.
            }
        }
    }

    private void nick(Session from, String wanted) throws ProtocolException {
        String nick = Names.checkNick(wanted);
        Session holder = byNick.get(Names.key(nick));
        if (holder != null && holder != from) {
            throw new ProtocolException(ErrorCode.NICK_TAKEN, nick + " is already in use.");
        }
        String old = from.nick();
        if (old != null) {
            byNick.remove(Names.key(old));
        }
        byNick.put(Names.key(nick), from);
        from.setNick(nick);
        if (old == null) {
            from.send("OK NICK " + nick);
        } else {
            for (Session s : neighbours(from, true)) {
                s.send("NICK " + old + " " + nick);
            }
        }
    }

    private void join(Session from, String name) throws ProtocolException {
        String roomName = Names.checkRoom(name);
        Room room = rooms.get(roomName);
        if (room == null) {
            if (rooms.size() >= MAX_ROOMS && !forgetQuietestEmptyRoom()) {
                throw new ProtocolException(ErrorCode.SERVER_FULL, "This server already has " + MAX_ROOMS + " rooms with people in them.");
            }
            room = new Room(roomName);
            rooms.put(roomName, room);
        }
        if (room.members.contains(from)) {
            from.send(names(room));
            return;
        }
        room.members.add(from);
        joined.get(from).add(room);
        for (Session s : room.members) {
            s.send("JOIN " + room.name + " " + from.nick());
        }
        for (Line line : room.history) {
            from.send("HIST " + room.name + " " + line.time() + " " + line.nick() + " " + line.text());
        }
        from.send(names(room));
    }

    /**
     * Makes space by dropping the empty room whose last message is oldest. Empty rooms keep their history so people
     * can catch up, but without this a hundred abandoned rooms would stop anyone opening a new one until a restart.
     */
    private boolean forgetQuietestEmptyRoom() {
        Room quietest = null;
        for (Room room : rooms.values()) {
            if (room.members.isEmpty() && (quietest == null
                    || room.history.getLast().time().isBefore(quietest.history.getLast().time()))) {
                quietest = room; // An empty room always has history; dropIfEmpty() removes the others.
            }
        }
        return quietest != null && rooms.remove(quietest.name) != null;
    }

    private void part(Session from, Room room) {
        for (Session s : room.members) {
            s.send("PART " + room.name + " " + from.nick());
        }
        room.members.remove(from);
        joined.get(from).remove(room);
        dropIfEmpty(room);
    }

    private void say(Session from, Room room, String raw) throws ProtocolException {
        String text = Text.clean(raw);
        if (text.isEmpty()) {
            throw new ProtocolException(ErrorCode.BAD_ARGUMENTS, "That message has nothing in it to show.");
        }
        room.history.addLast(new Line(config.clock().instant(), from.nick(), text));
        while (room.history.size() > config.historySize()) {
            room.history.removeFirst();
        }
        for (Session s : room.members) {
            s.send("MSG " + room.name + " " + from.nick() + " " + text);
        }
    }

    private void privateMessage(Session from, String to, String raw) throws ProtocolException {
        Session target = byNick.get(Names.key(to));
        if (target == null) {
            throw new ProtocolException(ErrorCode.NO_SUCH_USER, "Nobody called " + to + " is connected.");
        }
        String text = Text.clean(raw);
        if (text.isEmpty()) {
            throw new ProtocolException(ErrorCode.BAD_ARGUMENTS, "That message has nothing in it to show.");
        }
        String line = "PM " + from.nick() + " " + target.nick() + " " + text;
        target.send(line);
        if (target != from) {
            from.send(line);
        }
    }

    private Room room(Session from, String name) throws ProtocolException {
        Room room = rooms.get(Names.checkRoom(name));
        if (room == null || !room.members.contains(from)) {
            throw new ProtocolException(ErrorCode.NOT_IN_ROOM, "You're not in " + name + ". JOIN it first.");
        }
        return room;
    }

    private String names(Room room) {
        StringBuilder sb = new StringBuilder("NAMES ").append(room.name);
        for (Session s : room.members) {
            sb.append(' ').append(s.nick());
        }
        return sb.toString();
    }

    private String roomList() {
        StringBuilder sb = new StringBuilder("ROOMS");
        for (Room room : rooms.values()) {
            sb.append(' ').append(room.name).append(':').append(room.members.size());
        }
        return sb.toString();
    }

    /** Everyone who shares at least one room with {@code session}, each once. */
    private Set<Session> neighbours(Session session, boolean includeSelf) {
        Set<Session> out = new LinkedHashSet<>();
        for (Room room : joined.getOrDefault(session, Set.of())) {
            out.addAll(room.members);
        }
        if (includeSelf) {
            out.add(session);
        } else {
            out.remove(session);
        }
        return out;
    }

    /** Called once when a connection ends, however it ends. */
    synchronized void leave(Session session, String reason) {
        if (!sessions.remove(session)) {
            return;
        }
        Set<Room> rooms = joined.remove(session);
        if (session.nick() != null) {
            byNick.remove(Names.key(session.nick()), session);
            Set<Session> told = new LinkedHashSet<>();
            for (Room room : rooms) {
                room.members.remove(session);
                told.addAll(room.members);
                dropIfEmpty(room);
            }
            for (Session s : told) {
                s.send("QUIT " + session.nick() + (reason.isEmpty() ? "" : " " + reason));
            }
        }
    }

    /** Empty rooms with no history are forgotten; rooms with history are kept so people can catch up. */
    private void dropIfEmpty(Room room) {
        if (room.members.isEmpty() && room.history.isEmpty()) {
            rooms.remove(room.name);
        }
    }
}
