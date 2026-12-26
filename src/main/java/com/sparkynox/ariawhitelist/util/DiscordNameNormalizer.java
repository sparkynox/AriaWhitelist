package com.sparkynox.ariawhitelist.util;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Converts stylized Discord display names (bold/italic/script/small-caps Unicode fonts)
 * into clean, normal plain text suitable for Minecraft server chat.
 */
public final class DiscordNameNormalizer {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern CONTROL_OR_FORMAT = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Cs}\\p{Co}]+");
    private static final Pattern ALLOWED_CHARS = Pattern.compile("[^A-Za-z0-9 _.\\-]");
    private static final Pattern MULTI_SPACE = Pattern.compile("\\s+");
    private static final Pattern ALNUM = Pattern.compile("[A-Za-z0-9]");

    private static final Map<Integer, Character> EXTRA_FONT_MAP = new HashMap<>();

    static {
        // Small caps commonly used in Discord display names (not folded by NFKC)
        mapChar('ᴀ', 'a');
        mapChar('ʙ', 'b');
        mapChar('ᴄ', 'c');
        mapChar('ᴅ', 'd');
        mapChar('ᴇ', 'e');
        mapChar('ғ', 'f');
        mapChar('ꜰ', 'f');
        mapChar('ɢ', 'g');
        mapChar('ʜ', 'h');
        mapChar('ɪ', 'i');
        mapChar('ᴊ', 'j');
        mapChar('ᴋ', 'k');
        mapChar('ʟ', 'l');
        mapChar('ᴍ', 'm');
        mapChar('ɴ', 'n');
        mapChar('ᴏ', 'o');
        mapChar('ᴘ', 'p');
        mapChar('ǫ', 'q');
        mapChar('ꞯ', 'q');
        mapChar('ʀ', 'r');
        mapChar('ꜱ', 's');
        mapChar('s', 's');
        mapChar('ᴛ', 't');
        mapChar('ᴜ', 'u');
        mapChar('ᴠ', 'v');
        mapChar('ᴡ', 'w');
        mapChar('x', 'x');
        mapChar('ʏ', 'y');
        mapChar('ᴢ', 'z');

        // Common lookalike Cyrillic / Greek letters used as aesthetic fonts
        mapChar('А', 'A'); mapChar('а', 'a');
        mapChar('В', 'B'); mapChar('в', 'b');
        mapChar('С', 'C'); mapChar('с', 'c');
        mapChar('Е', 'E'); mapChar('е', 'e');
        mapChar('Н', 'H'); mapChar('н', 'h');
        mapChar('І', 'I'); mapChar('і', 'i');
        mapChar('К', 'K'); mapChar('к', 'k');
        mapChar('М', 'M'); mapChar('м', 'm');
        mapChar('О', 'O'); mapChar('о', 'o');
        mapChar('Р', 'P'); mapChar('р', 'p');
        mapChar('Т', 'T'); mapChar('т', 't');
        mapChar('Х', 'X'); mapChar('х', 'x');
        mapChar('у', 'y'); mapChar('У', 'Y');
        mapChar('α', 'a'); mapChar('Α', 'A');
        mapChar('β', 'b'); mapChar('Β', 'B');
        mapChar('ε', 'e'); mapChar('Ε', 'E');
        mapChar('η', 'n');
        mapChar('ι', 'i');
        mapChar('κ', 'k');
        mapChar('ν', 'v');
        mapChar('ο', 'o');
        mapChar('ρ', 'p');
        mapChar('τ', 't');
        mapChar('υ', 'u');
        mapChar('ω', 'w');
        mapChar('×', 'x');

        // Inverted / decorative latin variants occasionally used
        mapChar('ℓ', 'l');
        mapChar('ℕ', 'N');
        mapChar('ℙ', 'P');
        mapChar('ℚ', 'Q');
        mapChar('ℝ', 'R');
        mapChar('ℤ', 'Z');
        mapChar('ℂ', 'C');
        mapChar('ℍ', 'H');
        mapChar('℮', 'e');
        mapChar('ℎ', 'h');
        mapChar('ı', 'i');
        mapChar('ſ', 's');
        mapChar('ß', 's');
    }

    private DiscordNameNormalizer() {
    }

    private static void mapChar(char from, char to) {
        EXTRA_FONT_MAP.put((int) from, to);
    }

    /**
     * Normalizes a Discord display name into plain normal font, falling back to the
     * raw Discord username if the normalized result is blank or contains no alphanumeric characters.
     */
    public static String normalize(String displayName, String username, boolean useUsernameOnly) {
        String fallback = cleanUsername(username);
        if (useUsernameOnly || displayName == null || displayName.isBlank()) {
            return fallback;
        }

        // First fold mathematical bold/italic/script/fullwidth/circled letters via NFKC
        String nfkc = Normalizer.normalize(displayName, Normalizer.Form.NFKC);

        // Strip combining marks (Zalgo/accents) and map non-NFKC small-caps / lookalikes
        String decomposed = Normalizer.normalize(nfkc, Normalizer.Form.NFD);
        String withoutMarks = COMBINING_MARKS.matcher(decomposed).replaceAll("");

        StringBuilder sb = new StringBuilder(withoutMarks.length());
        withoutMarks.codePoints().forEach(cp -> {
            Character mapped = EXTRA_FONT_MAP.get(cp);
            if (mapped != null) {
                sb.append(mapped);
            } else {
                sb.appendCodePoint(cp);
            }
        });

        String cleaned = CONTROL_OR_FORMAT.matcher(sb.toString()).replaceAll("");
        cleaned = ALLOWED_CHARS.matcher(cleaned).replaceAll("");
        cleaned = MULTI_SPACE.matcher(cleaned).replaceAll(" ").trim();

        if (cleaned.isEmpty() || !ALNUM.matcher(cleaned).find()) {
            return fallback;
        }

        // Keep chat tidy if someone has a very long nickname
        if (cleaned.length() > 32) {
            cleaned = cleaned.substring(0, 32).trim();
        }
        return cleaned;
    }

    private static String cleanUsername(String username) {
        if (username == null || username.isBlank()) {
            return "Unknown";
        }
        String cleaned = ALLOWED_CHARS.matcher(username).replaceAll("").trim();
        return cleaned.isEmpty() ? "Unknown" : cleaned;
    }
}
