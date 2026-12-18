package com.wkclz.spring.config;

import com.wkclz.core.exception.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ConfigCryptoHelper 单元测试
 * 覆盖加解密往返、密文随机化、错误口令、ENC() 包裹识别、透传与空值场景
 *
 * @author shrimp
 */
@DisplayName("ConfigCryptoHelper 配置加解密测试")
class ConfigCryptoHelperTest {

    private static final String PASSWORD = "unit-test-password";

    @Test
    @DisplayName("加解密往返：含中文与特殊字符")
    void testRoundTrip() {
        String[] plains = {
                "plain-password",
                "中文密码测试",
                "p@ssw0rd!#$%^&*()_+|~`",
                "line1\nline2\ttab",
                "x".repeat(1000)
        };
        for (String plain : plains) {
            String enc = ConfigCryptoHelper.encrypt(plain, PASSWORD);
            assertTrue(ConfigCryptoHelper.isEncrypted(enc), "加密结果应为 ENC(...) 格式: " + plain);
            assertEquals(plain, ConfigCryptoHelper.decrypt(enc, PASSWORD), "往返应还原原文");
        }
    }

    @Test
    @DisplayName("同一明文两次加密密文不同且均可解回")
    void testRandomizedCiphertext() {
        String plain = "same-plain";
        String enc1 = ConfigCryptoHelper.encrypt(plain, PASSWORD);
        String enc2 = ConfigCryptoHelper.encrypt(plain, PASSWORD);
        assertNotEquals(enc1, enc2, "随机 salt/IV 应使两次密文不同");
        assertEquals(plain, ConfigCryptoHelper.decrypt(enc1, PASSWORD));
        assertEquals(plain, ConfigCryptoHelper.decrypt(enc2, PASSWORD));
    }

    @Test
    @DisplayName("错误口令抛 SystemException")
    void testWrongPassword() {
        String enc = ConfigCryptoHelper.encrypt("secret", PASSWORD);
        SystemException e = assertThrows(SystemException.class,
                () -> ConfigCryptoHelper.decrypt(enc, "wrong-password"),
                "口令错误应抛 SystemException");
        assertTrue(e.getMessage().contains("配置值解密失败"), "消息应包含失败原因");
    }

    @Test
    @DisplayName("口令未配置抛 SystemException")
    void testPasswordMissing() {
        String enc = ConfigCryptoHelper.encrypt("secret", PASSWORD);
        assertThrows(SystemException.class, () -> ConfigCryptoHelper.decrypt(enc, null), "口令为 null 应 fail-fast");
        assertThrows(SystemException.class, () -> ConfigCryptoHelper.decrypt(enc, ""), "口令为空应 fail-fast");
        assertThrows(SystemException.class, () -> ConfigCryptoHelper.encrypt("secret", null), "加密同样需要口令");
    }

    @Test
    @DisplayName("ENC() 包裹识别与剥壳")
    void testEncShellRecognition() {
        assertTrue(ConfigCryptoHelper.isEncrypted("ENC(abc123)"));
        assertFalse(ConfigCryptoHelper.isEncrypted("ENC(abc123"), "缺少右括号不识别");
        assertFalse(ConfigCryptoHelper.isEncrypted("abc123)"), "缺少前缀不识别");
        assertFalse(ConfigCryptoHelper.isEncrypted("abc123"));
        assertFalse(ConfigCryptoHelper.isEncrypted(null));
        assertEquals("ENC(abc123", ConfigCryptoHelper.decrypt("ENC(abc123", PASSWORD), "格式不完整应原样透传");
    }

    @Test
    @DisplayName("损坏密文抛 SystemException")
    void testCorruptedCiphertext() {
        String enc = ConfigCryptoHelper.encrypt("secret", PASSWORD);
        String content = enc.substring(ConfigCryptoHelper.ENC_PREFIX.length(), enc.length() - 1);
        // 截断密文（保留 Base64 可解码长度）
        SystemException e = assertThrows(SystemException.class,
                () -> ConfigCryptoHelper.decrypt(ConfigCryptoHelper.ENC_PREFIX + content.substring(0, 20) + ")", PASSWORD));
        assertTrue(e.getMessage().contains("配置值解密失败"));
    }

    @Test
    @DisplayName("非 ENC 值透传，null/空原样返回")
    void testPassthroughAndEmpty() {
        assertEquals("plain-value", ConfigCryptoHelper.decrypt("plain-value", PASSWORD));
        assertNull(ConfigCryptoHelper.encrypt(null, PASSWORD));
        assertEquals("", ConfigCryptoHelper.encrypt("", PASSWORD));
        assertNull(ConfigCryptoHelper.decrypt(null, PASSWORD));
        assertEquals("", ConfigCryptoHelper.decrypt("", PASSWORD));
    }
}
