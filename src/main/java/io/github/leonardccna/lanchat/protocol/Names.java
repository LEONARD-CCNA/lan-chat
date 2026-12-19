package io.github.leonardccna.lanchat.protocol;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Rules for nicknames and room names. Both are compared without regard to case, so "Amani" and "amani" can't be two
 * different people.
 */
public final class Names {
    private static final Pattern NICK = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{1,15}");
    private static final Pattern ROOM = Pattern.compile("#[a-z0-9][a-z0-9-]{0,19}");

    private Names() {
    }

    public static String checkNick(String nick) throws ProtocolException {
        if (!NICK.matcher(nick).matches()) {
            throw new ProtocolException(ErrorCode.BAD_NAME,
                    "A nickname is 2 to 16 letters, digits, - or _, starting with a letter.");
        }
        return nick;
    }

    /** Room names are stored in lower case, so #Sales and #sales are the same room. */
    public static String checkRoom(String room) throws ProtocolException {
        String lower = room.toLowerCase(Locale.ROOT);
        if (!ROOM.matcher(lower).matches()) {
            throw new ProtocolException(ErrorCode.BAD_NAME,
                    "A room name starts with # and has up to 20 letters, digits or -, like #general.");
        }
        return lower;
    }

    public static String key(String nick) {
        return nick.toLowerCase(Locale.ROOT);
    }
}
