package io.github.leonardccna.lanchat.protocol;

import java.util.Locale;

/**
 * One line a client sends, split into a verb and its arguments. The last argument of MSG, PM and QUIT is free text
 * and may contain spaces; every other argument is a single word.
 *
 * <pre>
 * NICK amani            choose a nickname (required before anything else)
 * JOIN #general         join a room, creating it if needed
 * PART #general         leave a room
 * MSG #general hello    say something in a room you're in
 * PM brian hi there     a private message to one person
 * WHO #general          who is in a room
 * ROOMS                 list rooms and how many people are in each
 * PING [token]          keep the connection alive; the server answers PONG
 * QUIT [goodbye text]   leave
 * </pre>
 */
public record Command(Verb verb, String target, String text) {

    public enum Verb {
        NICK(1, false), JOIN(1, false), PART(1, false), MSG(1, true), PM(1, true), WHO(1, false),
        ROOMS(0, false), PING(0, true), QUIT(0, true);

        final int words;
        final boolean takesText;

        Verb(int words, boolean takesText) {
            this.words = words;
            this.takesText = takesText;
        }
    }

    public static Command parse(String line) throws ProtocolException {
        String trimmed = line.strip();
        if (trimmed.isEmpty()) {
            throw new ProtocolException(ErrorCode.UNKNOWN_COMMAND, "Empty line.");
        }
        int space = trimmed.indexOf(' ');
        String word = space < 0 ? trimmed : trimmed.substring(0, space);
        String rest = space < 0 ? "" : trimmed.substring(space + 1).strip();

        Verb verb;
        try {
            verb = Verb.valueOf(word.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ProtocolException(ErrorCode.UNKNOWN_COMMAND, "Unknown command " + word + ".");
        }

        String target = null;
        if (verb.words == 1) {
            if (rest.isEmpty()) {
                throw new ProtocolException(ErrorCode.BAD_ARGUMENTS, verb + " needs a name after it.");
            }
            int next = rest.indexOf(' ');
            target = next < 0 ? rest : rest.substring(0, next);
            rest = next < 0 ? "" : rest.substring(next + 1).strip();
        }

        String text = null;
        if (verb.takesText) {
            text = rest;
            boolean required = verb == Verb.MSG || verb == Verb.PM;
            if (required && text.isEmpty()) {
                throw new ProtocolException(ErrorCode.BAD_ARGUMENTS, verb + " needs a message.");
            }
        } else if (!rest.isEmpty()) {
            throw new ProtocolException(ErrorCode.BAD_ARGUMENTS, "Too many words after " + verb + ".");
        }
        return new Command(verb, target, text);
    }
}
