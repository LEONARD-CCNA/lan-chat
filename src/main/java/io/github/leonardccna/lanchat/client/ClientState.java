package io.github.leonardccna.lanchat.client;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What the terminal client knows: who you are, which rooms you're in, and where plain typing goes. */
public final class ClientState {
    private String nick;
    private final Set<String> rooms = new LinkedHashSet<>();
    private String current;

    public synchronized String nick() {
        return nick;
    }

    synchronized void setNick(String nick) {
        this.nick = nick;
    }

    public synchronized String currentRoom() {
        return current;
    }

    public synchronized List<String> rooms() {
        return new ArrayList<>(rooms);
    }

    synchronized boolean isMe(String who) {
        return nick != null && nick.equalsIgnoreCase(who);
    }

    synchronized void joined(String room) {
        rooms.add(room);
        current = room;
    }

    synchronized void left(String room) {
        rooms.remove(room);
        if (room.equals(current)) {
            current = rooms.isEmpty() ? null : rooms.iterator().next();
        }
    }

    /** Switches where plain typing goes, if you're in that room. */
    synchronized boolean switchTo(String room) {
        String lower = room.toLowerCase(Locale.ROOT);
        if (rooms.contains(lower)) {
            current = lower;
            return true;
        }
        return false;
    }
}
