package dev.aether.fabric.account;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.net.ssl.HttpsURLConnection;

/** Public desktop client shared by Fabric and the launcher's private Java subprocess. */
public final class MicrosoftLogin {
    private static final String AUTH = "https://login.microsoftonline.com/consumers/oauth2/v2.0/";
    private static final String MC = "https://api.minecraftservices.com/";
    private static final String SCOPE = "XboxLive.signin";
    private static final String CLIENT_ID = "b1355fa3-d79e-4560-a3ec-aec0b7e862be";
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final class Profile {
        public final String name, id, token;
        public final long expires;
        Profile(String name, String id, String token, long expires) {
            this.name = name;
            this.id = id;
            this.token = token;
            this.expires = expires;
        }
    }

    public static final class Failure extends IOException {
        Failure(String message) { super(message); }
    }

    private MicrosoftLogin() {}

    // Only invoked by the Tauri backend with stdout captured in a private pipe.
    public static void main(String[] args) {
        if (args.length != 3 || !"--launcher-pipe".equals(args[0])) return;
        try {
            if (args[1].startsWith("forget:")) {
                vault(new File(".")).forget(args[1].substring(7));
                System.out.println("null");
                return;
            }
            Profile p = login(new File("."), args[1], Boolean.parseBoolean(args[2]), message -> {
                System.out.println(message);
                System.out.flush();
            });
            System.out.println(new com.google.gson.Gson().toJson(p));
        } catch (Failure e) {
            System.out.println(e.getMessage());
            System.exit(1);
        } catch (Exception | LinkageError e) {
            System.out.println("Sign-in unavailable");
            System.exit(1);
        }
    }

    public static Profile login(File root) throws Exception {
        return login(root, "browser", false, null);
    }

    public static AccountVault vault(File root) throws IOException {
        return new AccountVault(root, clientId(root));
    }

    private static String clientId(File root) throws IOException {
        File config = new File(root, "config/aether-microsoft-client-id.txt");
        String client = System.getenv("AETHER_MICROSOFT_CLIENT_ID");
        if (client == null && config.isFile()) {
            client = new String(Files.readAllBytes(config.toPath()), StandardCharsets.UTF_8).trim();
        }
        if (client == null) client = CLIENT_ID;
        if (!client.matches("(?i)[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            throw new Failure("App ID not configured");
        return client;
    }

    public static Profile login(File root, String method, boolean remember, java.util.function.Consumer<String> progress)
            throws Exception {
        String client = clientId(root);
        AccountVault vault = new AccountVault(root, client);
        String scope = escape(SCOPE + (remember ? " offline_access" : ""));
        JsonObject ms;
        String previous = null;
        if (AccountVault.validId(method)) {
            previous = vault.read(method);
            ms = request(AUTH + "token", "client_id=" + client + "&grant_type=refresh_token&refresh_token="
                + escape(previous), null, "Refresh");
            remember = true;
        } else if ("device".equals(method)) {
            ms = device(client, scope, progress);
        } else if ("browser".equals(method)) {
            ms = browser(client, scope, progress);
        } else throw new Failure("Invalid account");

        Profile p = exchange(ms);
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (previous != null && !method.equalsIgnoreCase(p.id)) throw new Failure("Account mismatch");
        if (remember) {
            String refresh = ms.has("refresh_token") ? ms.get("refresh_token").getAsString() : previous;
            if (refresh == null) throw new Failure("Refresh unavailable");
            vault.rotate(p.id, p.name, previous, refresh);
        }
        return p;
    }

    static int nextInterval(String error, int current) throws Failure {
        if ("authorization_pending".equals(error)) return current;
        if ("slow_down".equals(error)) return current + 5;
        if ("authorization_declined".equals(error) || "access_denied".equals(error)) throw new Failure("Sign-in declined");
        if ("expired_token".equals(error)) throw new Failure("Sign-in timed out");
        throw new Failure("Device flow unavailable");
    }

    private static JsonObject device(String client, String scope, java.util.function.Consumer<String> progress)
            throws Exception {
        JsonObject challenge = request(AUTH + "devicecode", "client_id=" + client + "&scope=" + scope, null, "Device");
        String code = challenge.get("user_code").getAsString();
        if (!code.matches("[A-Z0-9-]{4,20}")) throw new Failure("Invalid device code");
        progress.accept("DEVICE " + code);
        int interval = challenge.has("interval") ? Math.max(1, challenge.get("interval").getAsInt()) : 5;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.min(900, challenge.get("expires_in").getAsInt()));
        String body = "client_id=" + client + "&grant_type=urn:ietf:params:oauth:grant-type:device_code&device_code="
            + escape(challenge.get("device_code").getAsString());
        while (System.nanoTime() + TimeUnit.SECONDS.toNanos(interval) < deadline) {
            TimeUnit.SECONDS.sleep(interval);
            JsonObject result = request(AUTH + "token", body, null, "Device poll");
            if (!result.has("error")) return result;
            interval = nextInterval(result.get("error").getAsString(), interval);
        }
        throw new Failure("Sign-in timed out");
    }

    private static JsonObject browser(String client, String scope, java.util.function.Consumer<String> progress)
            throws Exception {
        String verifier = nonce();
        String challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        String state = nonce();
        try (ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
            server.setSoTimeout(300000);
            String redirect = "http://localhost:" + server.getLocalPort() + "/";
            String url = AUTH + "authorize?response_type=code&prompt=select_account&code_challenge_method=S256"
                + "&client_id=" + client + "&redirect_uri=" + escape(redirect) + "&scope=" + scope
                + "&state=" + state + "&code_challenge=" + challenge;
            if (progress != null) {
                progress.accept(url);
            } else {
                openSystemBrowser(url);
            }
            String code = null;
            long deadline = System.currentTimeMillis() + 300_000L;
            while (code == null) {
                long remaining = deadline - System.currentTimeMillis();
                if (remaining <= 0L) throw new Failure("Sign-in timed out");
                server.setSoTimeout((int) Math.min(Integer.MAX_VALUE, remaining));
                try (Socket sock = server.accept()) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII));
                    String reqLine = in.readLine();
                    String pathAndQuery = "";
                    if (reqLine != null) {
                        String[] parts = reqLine.split(" ");
                        if ("GET".equals(parts[0]) && parts.length >= 2) {
                            pathAndQuery = parts[1];
                        }
                    }
                    String parsed = null;
                    int qIdx = pathAndQuery.indexOf('?');
                    String path = qIdx >= 0 ? pathAndQuery.substring(0, qIdx) : pathAndQuery;
                    String rawQuery = qIdx >= 0 ? pathAndQuery.substring(qIdx + 1) : null;
                    if ("/".equals(path)) {
                        parsed = callback(rawQuery, state);
                    }
                    String body = "<!doctype html><title>Aether Client</title><script>history.replaceState(null,'','/')</script>"
                        + (parsed == null ? "Invalid request." : "Return to Aether to check your sign-in.");
                    byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
                    String headers = (parsed == null ? "HTTP/1.1 400 Bad Request\r\n" : "HTTP/1.1 200 OK\r\n")
                        + "Content-Type: text/html; charset=utf-8\r\n"
                        + "Cache-Control: no-store\r\n"
                        + "Referrer-Policy: no-referrer\r\n"
                        + "Connection: close\r\n"
                        + "Content-Length: " + bodyBytes.length + "\r\n\r\n";
                    OutputStream out = sock.getOutputStream();
                    out.write(headers.getBytes(StandardCharsets.US_ASCII));
                    out.write(bodyBytes);
                    out.flush();
                    if (parsed != null) code = parsed;
                } catch (SocketTimeoutException e) {
                    throw new Failure("Sign-in timed out");
                }
            }
            if (code.isEmpty()) throw new Failure("Sign-in declined");
            return request(AUTH + "token", "client_id=" + client + "&grant_type=authorization_code&code="
                + escape(code) + "&redirect_uri=" + escape(redirect) + "&code_verifier=" + verifier, null, "Microsoft");
        }
    }

    private static Profile exchange(JsonObject ms) throws IOException {
        JsonObject user = request("https://user.auth.xboxlive.com/user/authenticate",
            "{\"Properties\":{\"AuthMethod\":\"RPS\",\"SiteName\":\"user.auth.xboxlive.com\",\"RpsTicket\":"
            + quote("d=" + ms.get("access_token").getAsString())
            + "},\"RelyingParty\":\"http://auth.xboxlive.com\",\"TokenType\":\"JWT\"}", null, "Xbox Live");
        JsonObject xsts = request("https://xsts.auth.xboxlive.com/xsts/authorize",
            "{\"Properties\":{\"SandboxId\":\"RETAIL\",\"UserTokens\":[" + quote(user.get("Token").getAsString())
            + "]},\"RelyingParty\":\"rp://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}", null, "Xbox XSTS");
        String hash = xsts.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0)
            .getAsJsonObject().get("uhs").getAsString();
        JsonObject mc = request(MC + "authentication/login_with_xbox",
            "{\"identityToken\":" + quote("XBL3.0 x=" + hash + ";" + xsts.get("Token").getAsString()) + "}", null, "Minecraft");
        String token = mc.get("access_token").getAsString();
        JsonObject licenses = request(MC + "entitlements/mcstore", null, token, "Ownership");
        if (!ownsJava(licenses)) throw new Failure("No Java entitlement");
        JsonObject profile = request(MC + "minecraft/profile", null, token, "Java profile");
        String name = profile.get("name").getAsString();
        String id = profile.get("id").getAsString().toLowerCase(java.util.Locale.ROOT);
        if (!name.matches("[A-Za-z0-9_]{1,16}") || !id.matches("(?i)[0-9a-f]{32}") || token.isEmpty())
            throw new Failure("Invalid Java profile");
        return new Profile(name, id, token, System.currentTimeMillis() / 1000 + mc.get("expires_in").getAsLong());
    }

    static boolean ownsJava(JsonObject licenses) {
        if (!licenses.has("items") || !licenses.get("items").isJsonArray()) return false;
        for (com.google.gson.JsonElement item : licenses.getAsJsonArray("items")) {
            if (!item.isJsonObject() || !item.getAsJsonObject().has("name")) continue;
            String name = item.getAsJsonObject().get("name").getAsString();
            if ("game_minecraft".equals(name) || "product_minecraft".equals(name)) return true;
        }
        return false;
    }

    static String callback(String query, String state) throws IOException {
        if (query == null) return null;
        Map<String,String> params = new HashMap<>();
        try {
            for (String pair : query.split("&")) {
                int i = pair.indexOf('=');
                if (i > 0 && params.put(pair.substring(0, i), URLDecoder.decode(pair.substring(i + 1), "UTF-8")) != null)
                    return null;
            }
        } catch (IllegalArgumentException malformed) {
            return null;
        }
        if (!state.equals(params.get("state"))) return null;
        return params.containsKey("error") ? "" : params.get("code");
    }

    public static void openDevicePage() throws InterruptedException {
        try {
            openSystemBrowser("https://microsoft.com/devicelogin");
        } catch (IOException ignored) {
            // The menu also displays the address for manual entry.
        }
    }

    private static void openSystemBrowser(String url) throws IOException, InterruptedException {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
                if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
                    desktop.browse(URI.create(url));
                    return;
                }
            }
        } catch (Throwable ignored) {
            // Fall through to OS-specific browser openers.
        }
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        ProcessBuilder pb;
        if (os.contains("win")) {
            pb = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
        } else if (os.contains("mac")) {
            pb = new ProcessBuilder("open", url);
        } else {
            pb = new ProcessBuilder("xdg-open", url);
        }
        Process browser = pb.start();
        if (browser.waitFor(2, TimeUnit.SECONDS) && browser.exitValue() != 0) {
            throw new Failure("Browser open exited with " + browser.exitValue());
        }
    }

    private static JsonObject request(String url, String body, String token, String stage) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("Accept", "application/json");
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", body.startsWith("{") ? "application/json" : "application/x-www-form-urlencoded");
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int status = c.getResponseCode();
            if (status == 401 && stage.equals("Device")) throw new Failure("Device login disabled");
            if (status == 403 && "Minecraft".equals(stage)) throw new Failure("App access denied 403");
            if (status == 400 && "Device poll".equals(stage)) {
                try (Reader reader = new InputStreamReader(c.getErrorStream(), StandardCharsets.UTF_8)) {
                    return new JsonParser().parse(reader).getAsJsonObject();
                }
            }
            if (status == 400 && "Refresh".equals(stage)) throw new Failure("Sign in again");
            if (status != 200) throw new Failure(stage + " error " + status);
            try (Reader reader = new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8)) {
                return new JsonParser().parse(reader).getAsJsonObject();
            }
        } finally {
            c.disconnect();
        }
    }

    private static String escape(String value) throws IOException {
        return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
    }
    private static String quote(String value) { return new com.google.gson.JsonPrimitive(value).toString(); }
    private static String encode(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private static String nonce() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return encode(bytes);
    }
}
