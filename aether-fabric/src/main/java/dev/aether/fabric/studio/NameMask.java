package dev.aether.fabric.studio;

import java.util.Set;

final class NameMask {
    private NameMask() {}

    static String apply(String text, Set<String> names) {
        if (text == null || text.isEmpty() || names.isEmpty()) return text;
        StringBuilder out = null;
        for (int i = 0; i < text.length();) {
            if (text.charAt(i) == '§') { i += 2; continue; }
            if (!word(text.charAt(i))) { i++; continue; }
            int start = i;
            StringBuilder plain = null;
            while (i < text.length()) {
                char ch = text.charAt(i);
                if (ch == '§' && i + 1 < text.length()) {
                    if (plain == null) plain = new StringBuilder(text.substring(start, i));
                    i += 2;
                } else if (word(ch)) {
                    if (plain != null) plain.append(ch);
                    i++;
                } else break;
            }
            if (!names.contains(plain == null ? text.substring(start, i) : plain.toString())) continue;
            if (out == null) out = new StringBuilder(text);
            for (int j = start; j < i; j++) {
                if (text.charAt(j) == '§') j++;
                else out.setCharAt(j, '*');
            }
        }
        return out == null ? text : out.toString();
    }

    private static boolean word(char c) {
        return c == '_' || c >= '0' && c <= '9' || c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }
}
