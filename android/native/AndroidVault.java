package app.aerimusic.android;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class AndroidVault {
    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "aeri.vault.v1";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private static synchronized SecretKey key(boolean create)
            throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        SecretKey current = (SecretKey) store.getKey(ALIAS, null);
        if (current != null) return current;
        if (!create) throw new GeneralSecurityException("Key unavailable");
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }

    static byte[] transform(String name, byte[] data, boolean encrypt)
            throws GeneralSecurityException, IOException {
        try {
            return transform(key(encrypt), name, data, encrypt);
        } finally {
            if (encrypt) Arrays.fill(data, (byte) 0);
        }
    }

    // The file name binds each record to its purpose. The provider generates each IV.
    static byte[] transform(SecretKey key, String name, byte[] data, boolean encrypt)
            throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] context = (ALIAS + "/" + name).getBytes(StandardCharsets.UTF_8);
        if (encrypt) {
            cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(context);
            byte[] iv = cipher.getIV();
            if (iv.length != IV_BYTES) throw new GeneralSecurityException("Invalid IV length");
            byte[] body = cipher.doFinal(data);
            return ByteBuffer.allocate(iv.length + body.length).put(iv).put(body).array();
        }
        if (data.length < IV_BYTES + TAG_BITS / 8) throw new GeneralSecurityException("Invalid record");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, data, 0, IV_BYTES));
        cipher.updateAAD(context);
        return cipher.doFinal(data, IV_BYTES, data.length - IV_BYTES);
    }
}
