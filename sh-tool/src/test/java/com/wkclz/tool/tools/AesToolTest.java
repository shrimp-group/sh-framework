package com.wkclz.tool.tools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * AES 加解密测试
 *
 * @author shrimp
 */
@DisplayName("AesTool 测试")
class AesToolTest {

    @Test
    @DisplayName("encrypt/decrypt 使用 KEY_256 加解密回环一致")
    void encryptDecryptRoundTripWith256() {
        String plaintext = "admin";
        String key = "keykeykeykey";

        String encrypt = AesTool.encrypt(plaintext, key, AesTool.KEY_256);
        String decrypt = AesTool.decrypt(encrypt, key, AesTool.KEY_256);

        assertEquals(plaintext, decrypt);
    }

    @Test
    @DisplayName("encrypt/decrypt 默认 KEY_128 加解密回环一致")
    void encryptDecryptRoundTripWithDefault() {
        String plaintext = "admin";
        String key = "keykeykeykey";

        String encrypt = AesTool.encrypt(plaintext, key);
        String decrypt = AesTool.decrypt(encrypt, key);

        assertEquals(plaintext, decrypt);
    }

    @Test
    @DisplayName("空串原样返回，不参与加解密")
    void emptyStringReturnsAsIs() {
        assertEquals("", AesTool.encrypt("", "key"));
        assertEquals("", AesTool.decrypt("", "key"));
        assertNull(AesTool.encrypt(null, "key"));
        assertNull(AesTool.decrypt(null, "key"));
    }

    @Test
    @DisplayName("key 为空时抛异常")
    void blankKeyThrows() {
        assertThrows(RuntimeException.class, () -> AesTool.encrypt("admin", ""));
        assertThrows(RuntimeException.class, () -> AesTool.decrypt("xxxx", " "));
    }
}
