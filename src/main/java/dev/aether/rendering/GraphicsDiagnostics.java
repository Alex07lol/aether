package dev.aether.rendering;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

/**
 * The renderer's own record of what happened to it.
 * <p>
 * A failed backend switch has to leave evidence: the player needs a sentence they can act on, and a
 * bug report needs the exact stage that failed. The diagnostics object collects ordered notes with a
 * severity and a stable code, writes them into the client folder, and tells the caller whether
 * anything went wrong badly enough to fall back.
 * <p>
 * Nothing here throws: a diagnostics failure must never be the reason a client cannot start.
 */
public final class GraphicsDiagnostics {

    /** How bad a note is. */
    public enum Severity {
        INFO,
        WARNING,
        ERROR
    }

    /** One recorded event. */
    public static final class Note {
        private final Severity severity;
        private final String code;
        private final String message;
        private final String detail;

        Note(Severity severity, String code, String message, String detail) {
            this.severity = severity;
            this.code = code;
            this.message = message == null ? "" : message;
            this.detail = detail == null ? "" : detail;
        }

        public Severity severity() {
            return severity;
        }

        public String code() {
            return code;
        }

        public String message() {
            return message;
        }

        public String detail() {
            return detail;
        }

        @Override
        public String toString() {
            return "[" + severity + "] " + code + ": " + message + (detail.isEmpty() ? "" : " - " + detail);
        }
    }

    private final List<Note> notes = new ArrayList<Note>();

    public void info(String code, String message) {
        add(Severity.INFO, code, message, "");
    }

    public void warn(String code, String message, String detail) {
        add(Severity.WARNING, code, message, detail);
    }

    public void error(String code, String message, String detail) {
        add(Severity.ERROR, code, message, detail);
    }

    public void add(Severity severity, String code, String message, String detail) {
        notes.add(new Note(severity == null ? Severity.INFO : severity,
            code == null ? "GENERAL" : code, message, detail));
    }

    public List<Note> notes() {
        return Collections.unmodifiableList(notes);
    }

    public int size() {
        return notes.size();
    }

    public boolean hasErrors() {
        for (Note note : notes) {
            if (note.severity() == Severity.ERROR) {
                return true;
            }
        }
        return false;
    }

    /** @return the first error's message, or "" when nothing failed. */
    public String firstError() {
        for (Note note : notes) {
            if (note.severity() == Severity.ERROR) {
                return note.message();
            }
        }
        return "";
    }

    /** The block a crash report or the diagnostics screen shows. */
    public String report() {
        StringBuilder out = new StringBuilder();
        out.append("Aether graphics diagnostics\n");
        for (Note note : notes) {
            out.append("  ").append(note).append('\n');
        }
        if (notes.isEmpty()) {
            out.append("  (nothing recorded)\n");
        }
        return out.toString();
    }

    /**
     * Writes the report next to the config so it survives the session.
     *
     * @return true when the file was written; a failure here is reported, never thrown
     */
    public boolean writeTo(Path file) {
        if (file == null) {
            return false;
        }
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            StringBuilder out = new StringBuilder();
            out.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date())).append('\n');
            out.append(report());
            Files.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException failed) {
            return false;
        }
    }

    public void clear() {
        notes.clear();
    }
}
