package io.github.leonardccna.lanchat.protocol;

/** Cleans free text before the server passes it on to other people. */
public final class Text {
    /** Kept, because emoji such as family groups are built with it. Other invisible format characters, like the
     * right-to-left override used to disguise file names and links, are removed. */
    private static final int ZERO_WIDTH_JOINER = 0x200D;

    private Text() {
    }

    /**
     * Removes control characters, so nobody can send terminal escape codes that change another person's screen, or a
     * newline that would forge a second protocol line. Tabs become spaces.
     */
    public static String clean(String text) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            if (cp == '\t') {
                out.append(' ');
            } else if (!Character.isISOControl(cp) && (Character.getType(cp) != Character.FORMAT || cp == ZERO_WIDTH_JOINER)) {
                out.appendCodePoint(cp);
            }
        });
        return out.toString().strip();
    }
}
