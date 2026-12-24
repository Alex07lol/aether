package dev.aether.fabric.cosmetic;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.spec.*;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

/** One signing key per offline profile, outside the redistributable game directory. */
final class OfflineCapeKey {
    private OfflineCapeKey() {}

    static UUID uuid(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8));
    }

    private static PrivateKey load(String id) throws Exception {
        Path dir=Paths.get(System.getProperty("user.home"),".aether","offline-capes");
        Files.createDirectories(dir);
        Path file=dir.resolve(id+".pk8");
        if (!Files.exists(file)) {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            byte[] encoded=generator.generateKeyPair().getPrivate().getEncoded();
            Path temp=Files.createTempFile(dir,"new-",".tmp");
            try {
                Files.write(temp,encoded);
                try { Files.move(temp,file); }
                catch (FileAlreadyExistsException concurrent) { /* Another instance saved first. */ }
            } finally {
                Arrays.fill(encoded,(byte)0);
                Files.deleteIfExists(temp);
            }
        }
        if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>4096)
            throw new IOException("Invalid offline cape key");
        byte[] bytes=Files.readAllBytes(file);
        try {
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
        } finally { Arrays.fill(bytes,(byte)0); }
    }

    static JsonObject request(String name,String cape) throws Exception {
        String id=CapeRegistry.id(uuid(name));
        RSAPrivateCrtKey secret=(RSAPrivateCrtKey)load(id);
        PublicKey key=KeyFactory.getInstance("RSA").generatePublic(
            new RSAPublicKeySpec(secret.getModulus(),secret.getPublicExponent()));
        long time=System.currentTimeMillis();
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(secret);
        signer.update(("aether-offline-v1\n"+id+"\n"+time+"\n"+cape).getBytes(StandardCharsets.UTF_8));
        JsonObject body=new JsonObject();
        body.addProperty("id",id);
        body.addProperty("name",name);
        body.addProperty("time",time);
        body.addProperty("cape",cape);
        body.addProperty("key",Base64.getEncoder().encodeToString(key.getEncoded()));
        body.addProperty("signature",Base64.getEncoder().encodeToString(signer.sign()));
        return body;
    }
}
