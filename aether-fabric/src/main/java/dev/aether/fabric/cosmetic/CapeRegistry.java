package dev.aether.fabric.cosmetic;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import net.minecraft.util.Session;

/** Only cape pixels or a catalog ID cross the wire. Minecraft issues the profile certificate directly. */
final class CapeRegistry {
    private static final String BASE = "https://aether-capes.aakashgalex07.workers.dev/v1/";
    private static final Gson JSON = new Gson();

    private CapeRegistry() {}

    static String id(UUID uuid) {
        return uuid.toString().replace("-", "");
    }

    static JsonObject read(List<String> ids) throws IOException {
        return post("read", JSON.toJson(ids));
    }

    private static String der(String pem) {
        return pem.replaceAll("-----[A-Z ]+-----","").replaceAll("\\s","");
    }

    static final class ClaimConflict extends IOException {}

    static boolean offline(Session session) {
        return "0".equals(session.getToken()) || session.getToken()==null || session.getToken().isEmpty();
    }

    static void publishOffline(String name, String cape, String media) throws Exception {
        JsonObject request = OfflineCapeKey.request(name, cape);
        if (media != null) request.addProperty("media", media);
        if (!post("offline", request.toString()).get("ok").getAsBoolean()) throw new IOException();
    }

    static void publish(Session session, String cape, String media) throws Exception {
        if (offline(session)) {
            publishOffline(session.getUsername(), cape, media);
            return;
        }
        String uuid = id(session.getProfile().getId());
        HttpURLConnection auth = (HttpURLConnection)new URL("https://api.minecraftservices.com/player/certificates").openConnection();
        JsonObject certificate;
        try {
            auth.setInstanceFollowRedirects(false);
            auth.setConnectTimeout(5000);
            auth.setReadTimeout(9000);
            auth.setRequestMethod("POST");
            auth.setRequestProperty("Authorization","Bearer "+session.getToken());
            auth.setRequestProperty("Content-Type","application/json");
            auth.setDoOutput(true);
            auth.setFixedLengthStreamingMode(0);
            auth.getOutputStream().close();
            if (auth.getResponseCode()!=200) throw new IOException("Minecraft certificate unavailable");
            try (InputStream in=auth.getInputStream()) {
                certificate=new JsonParser().parse(new java.io.InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
            }
        } finally { auth.disconnect(); }
        JsonObject pair=certificate.getAsJsonObject("keyPair");
        byte[] pkcs8=Base64.getDecoder().decode(der(pair.remove("privateKey").getAsString()));
        PrivateKey privateKey;
        try {
            privateKey=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } finally { java.util.Arrays.fill(pkcs8,(byte)0); }
        long time=System.currentTimeMillis();
        String message = "aether-cape-v2\n" + uuid + "\n" + time + "\n" + cape;
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(message.getBytes(StandardCharsets.UTF_8));
        JsonObject request = new JsonObject();
        request.addProperty("id",uuid);
        request.addProperty("time",time);
        request.addProperty("cape",cape);
        request.addProperty("expires",Instant.parse(certificate.get("expiresAt").getAsString()).toEpochMilli());
        request.addProperty("key",der(pair.get("publicKey").getAsString()));
        request.addProperty("certificate",certificate.get("publicKeySignatureV2").getAsString());
        request.addProperty("signature",Base64.getEncoder().encodeToString(signer.sign()));
        if (media!=null) request.addProperty("media",media);
        if (!post("share",request.toString()).get("ok").getAsBoolean()) throw new IOException();
    }

    private static JsonObject post(String path,String json) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)new URL(BASE + path).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4500);
            connection.setReadTimeout(20000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type","application/json");
            connection.setDoOutput(true);
            byte[] data=json.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(data.length);
            try (OutputStream out=connection.getOutputStream()) { out.write(data); }
            if (connection.getResponseCode()==409 && "offline".equals(path)) throw new ClaimConflict();
            if (connection.getResponseCode()!=200) throw new IOException("Registry HTTP "+connection.getResponseCode());
            try (InputStream in=connection.getInputStream()) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] block=new byte[4096];
                for (int count; (count=in.read(block))!=-1;) {
                    if (bytes.size()+count>("media".equals(path) ? 5600100 : 360000)) throw new IOException("Oversized cape response");
                    bytes.write(block,0,count);
                }
                return new JsonParser().parse(bytes.toString("UTF-8")).getAsJsonObject();
            }
        } finally {
            connection.disconnect();
        }
    }

    static String mediaId(String media) throws IOException {
        try {
            byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(media.getBytes(StandardCharsets.US_ASCII));
            StringBuilder value=new StringBuilder("hd:");
            for(byte b:hash) value.append(String.format("%02x",b&255));
            return value.toString();
        } catch (java.security.NoSuchAlgorithmException error) { throw new IOException(error); }
    }

    static CapeFrames fetch(String id,String value) throws IOException {
        if (!value.startsWith("hd:")) {
            BufferedImage image=decode(value);
            return image==null ? null : new CapeFrames(image);
        }
        JsonObject request=new JsonObject();
        request.addProperty("id",id);
        request.addProperty("cape",value);
        String media=post("media",request.toString()).get("media").getAsString();
        if (!value.equals(mediaId(media))) throw new IOException("Cape data changed");
        return CapeFrames.decode(media);
    }

    private static BufferedImage decode(String value) {
        if (value.startsWith("raw:") && value.length()==10928) {
            byte[] pixels=Base64.getDecoder().decode(value.substring(4));
            if (pixels.length!=8192) return null;
            int[] colors=new int[2048];
            java.nio.ByteBuffer.wrap(pixels).asIntBuffer().get(colors);
            BufferedImage image=new BufferedImage(64,32,BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0,0,64,32,colors,0,64);
            return image;
        }
        return value.matches("midnight|crimson|void|frost|aurora|relic|pixel") ? CapePatterns.atlas(value) : null;
    }
}
