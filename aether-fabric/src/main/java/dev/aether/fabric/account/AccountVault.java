package dev.aether.fabric.account;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Profile labels on disk, refresh credentials in this Windows user's vault. */
public final class AccountVault {
    private static final int GENERIC = 1;
    private static final int LOCAL_MACHINE = 2;
    private static final int MAX_BYTES = 2560;
    private static final boolean IS_WINDOWS = System.getProperty("os.name", "")
        .toLowerCase(Locale.ROOT).contains("win");
    private final Path directory;
    private final String prefix;
    private final String clientId;

    AccountVault(File root, String client) {
        directory = new File(root, "config/aether-microsoft").toPath();
        clientId = client;
        prefix = "AetherClient/" + client + "/";
    }

    public interface WinCred extends StdCallLibrary {
        WinCred API = (WinCred) Native.loadLibrary("Advapi32", WinCred.class);
        boolean CredWriteW(Credential value, int flags);
        boolean CredReadW(WString target, int type, int flags, PointerByReference value);
        boolean CredDeleteW(WString target, int type, int flags);
        void CredFree(Pointer value);
    }

    public static final class Credential extends Structure {
        public int flags, type;
        public WString target, comment;
        public long written;
        public int size;
        public Pointer blob;
        public int persist, count;
        public Pointer attributes, alias;
        public WString username;
        public Credential() {}
        Credential(Pointer p) { super(p); read(); }
        @Override protected List<String> getFieldOrder() {
            return Arrays.asList("flags", "type", "target", "comment", "written", "size",
                "blob", "persist", "count", "attributes", "alias", "username");
        }
    }

    public static boolean validId(String id) {
        return id != null && id.matches("[a-f0-9]{32}");
    }

    private WString target(String id) throws IOException {
        if (!validId(id)) throw new MicrosoftLogin.Failure("Invalid account");
        return new WString(prefix + id);
    }

    public static Map<String,String> list(File root) {
        Map<String,String> names = new TreeMap<>();
        File[] files = new File(root, "config/aether-microsoft").listFiles();
        if (files != null) for (File file : files) {
            if (!validId(file.getName()) || file.length() > 16) continue;
            try {
                String name = new String(Files.readAllBytes(file.toPath()), StandardCharsets.US_ASCII);
                if (name.matches("[A-Za-z0-9_]{1,16}")) names.put(file.getName(), name);
            } catch (IOException ignored) {
                // A concurrent forget can remove a label between enumeration and read.
            }
        }
        return names;
    }

    synchronized void save(String id, String name, String token) throws IOException {
        WString key = target(id);
        if (!name.matches("[A-Za-z0-9_]{1,16}")) throw new MicrosoftLogin.Failure("Invalid account");
        Files.createDirectories(directory);
        byte[] data = token.getBytes(StandardCharsets.UTF_8);
        if (data.length == 0 || data.length > MAX_BYTES) throw new MicrosoftLogin.Failure("Invalid refresh token");
        if (!IS_WINDOWS) {
            saveLinuxKeyring(id, name, token);
            return;
        }
        Memory memory = new Memory(data.length);
        Path temp = Files.createTempFile(directory, "profile-", ".tmp");
        try {
            Files.write(temp, name.getBytes(StandardCharsets.US_ASCII));
            memory.write(0, data, 0, data.length);
            Credential value = new Credential();
            value.target = key;
            value.type = GENERIC;
            value.persist = LOCAL_MACHINE;
            value.size = data.length;
            value.blob = memory;
            value.username = new WString(name);
            if (!WinCred.API.CredWriteW(value, 0)) throw new MicrosoftLogin.Failure("Cannot save account");
            Files.move(temp, directory.resolve(id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            memory.clear();
            Arrays.fill(data, (byte) 0);
            Files.deleteIfExists(temp);
        }
    }

    private void saveLinuxKeyring(String id, String name, String token) throws IOException {
        Path temp = Files.createTempFile(directory, "profile-", ".tmp");
        try {
            Files.write(temp, name.getBytes(StandardCharsets.US_ASCII));
            Process p = new ProcessBuilder("secret-tool", "store",
                "--label=Aether Account " + name,
                "service", "AetherClient", "client", clientId, "account", id).start();
            try (OutputStream out = p.getOutputStream()) {
                out.write(token.getBytes(StandardCharsets.UTF_8));
            }
            if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0) {
                throw new MicrosoftLogin.Failure("Linux keyring (secret-tool) unavailable");
            }
            Files.move(temp, directory.resolve(id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MicrosoftLogin.Failure("Keyring interrupted");
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    String read(String id) throws IOException {
        WString key = target(id);
        if (!Files.isRegularFile(directory.resolve(id))) throw new MicrosoftLogin.Failure("Sign in again");
        if (!IS_WINDOWS) {
            return readLinuxKeyring(id);
        }
        PointerByReference result = new PointerByReference();
        if (!WinCred.API.CredReadW(key, GENERIC, 0, result))
            throw new MicrosoftLogin.Failure("Sign in again");
        try {
            Credential value = new Credential(result.getValue());
            if (value.size < 1 || value.size > MAX_BYTES) throw new MicrosoftLogin.Failure("Sign in again");
            byte[] data = value.blob.getByteArray(0, value.size);
            try {
                return new String(data, StandardCharsets.UTF_8);
            } finally {
                Arrays.fill(data, (byte) 0);
            }
        } finally {
            WinCred.API.CredFree(result.getValue());
        }
    }

    private String readLinuxKeyring(String id) throws IOException {
        try {
            Process p = new ProcessBuilder("secret-tool", "lookup",
                "service", "AetherClient", "client", clientId, "account", id).start();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream in = p.getInputStream()) {
                byte[] buf = new byte[512];
                int n;
                while ((n = in.read(buf)) != -1) baos.write(buf, 0, n);
            }
            if (!p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) || p.exitValue() != 0 || baos.size() == 0) {
                throw new MicrosoftLogin.Failure("Sign in again");
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MicrosoftLogin.Failure("Sign in again");
        }
    }

    void rotate(String id, String name, String previous, String token) throws IOException {
        target(id);
        Files.createDirectories(directory);
        try (java.nio.channels.FileChannel file = java.nio.channels.FileChannel.open(directory.resolve("accounts.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             java.nio.channels.FileLock lock = file.lock()) {
            if (previous == null || previous.equals(read(id))) save(id, name, token);
        }
    }

    public void forget(String id) throws IOException {
        target(id);
        Files.createDirectories(directory);
        try (java.nio.channels.FileChannel file = java.nio.channels.FileChannel.open(directory.resolve("accounts.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             java.nio.channels.FileLock lock = file.lock()) {
            remove(id);
        }
    }

    private void remove(String id) throws IOException {
        if (IS_WINDOWS) {
            if (!WinCred.API.CredDeleteW(target(id), GENERIC, 0) && Native.getLastError() != 1168)
                throw new MicrosoftLogin.Failure("Cannot forget account");
        } else {
            try {
                Process p = new ProcessBuilder("secret-tool", "clear",
                    "service", "AetherClient", "client", clientId, "account", id).start();
                p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        Files.deleteIfExists(directory.resolve(id));
    }
}
