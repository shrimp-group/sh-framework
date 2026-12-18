package com.wkclz.spring.config;

import com.wkclz.core.exception.SystemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * 配置值加解密工具与命令行工具（AES-GCM 认证加密）。
 *
 * <p>密文格式：{@code ENC(Base64(salt ‖ IV ‖ ciphertext+tag))}，每次加密随机 salt（16 字节）与 IV（12 字节），
 * 口令经 PBKDF2WithHmacSHA512（迭代 1000 次，256 位）派生，GCM tag 128 位，跨 JVM 解密结果一致。</p>
 *
 * <p>实测结论（JDK 25.0.2 SunJCE）：算法名 PBEWithHmacSHA512AndAES_256 的实现为 PBES2 + AES-256-CBC
 * （加密方案 OID 2.16.840.1.101.3.4.1.42，IV 16 字节，迭代固定 4096），并非 GCM 认证加密，不满足
 * 敏感配置的完整性校验要求。故本工具采用等价实现：PBKDF2WithHmacSHA512（PBEKeySpec）派生密钥 +
 * AES/GCM/NoPadding，口令派生与 PKCS#5 PBES2 规范一致，认证能力更强。</p>
 *
 * <p>CLI：{@code java ConfigCryptoHelper encrypt <明文> [口令]} / {@code java ConfigCryptoHelper decrypt <ENC密文> [口令]}，
 * 口令优先从环境变量 {@link #PASSWORD_ENV} 读取。</p>
 */
public final class ConfigCryptoHelper {

    public static final String ENC_PREFIX = "ENC(";
    public static final String ENC_SUFFIX = ")";
    /** 解密口令唯一来源：环境变量 */
    public static final String PASSWORD_ENV = "SH_CONFIG_DECRYPT_PASSWORD";

    private static final Logger log = LoggerFactory.getLogger(ConfigCryptoHelper.class);

    private static final String CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final String KEY_ALGORITHM = "PBKDF2WithHmacSHA512";
    private static final int ITERATIONS = 1000;
    private static final int KEY_SIZE_BITS = 256;
    private static final int SALT_LENGTH = 16;
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private ConfigCryptoHelper() {
    }

    /** 值是否为 ENC(...) 加密格式 */
    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(ENC_PREFIX) && value.endsWith(ENC_SUFFIX);
    }

    /**
     * 加密：null/空明文原样返回，否则返回 ENC(Base64(salt ‖ IV ‖ ciphertext+tag))
     */
    public static String encrypt(String plain, String password) {
        log.info("encrypt, plain length={}, password configured={}", plain == null ? 0 : plain.length(),
                password != null && !password.isEmpty());
        if (plain == null || plain.isEmpty()) {
            return plain;
        }
        checkPassword(password);
        byte[] salt = random(SALT_LENGTH);
        byte[] iv = random(IV_LENGTH);
        byte[] ciphertext = doCipher(Cipher.ENCRYPT_MODE, plain.getBytes(StandardCharsets.UTF_8), salt, iv, password);
        byte[] blob = concat(salt, iv, ciphertext);
        return ENC_PREFIX + Base64.getEncoder().encodeToString(blob) + ENC_SUFFIX;
    }

    /**
     * 解密：null/空与非 ENC(...) 值原样返回；ENC(...) 剥壳解密，口令缺失或密文不可解抛 SystemException
     */
    public static String decrypt(String value, String password) {
        log.info("decrypt, value configured={}, password configured={}", value != null && !value.isEmpty(),
                password != null && !password.isEmpty());
        if (value == null || value.isEmpty()) {
            return value;
        }
        if (!isEncrypted(value)) {
            return value;
        }
        checkPassword(password);
        String content = value.substring(ENC_PREFIX.length(), value.length() - ENC_SUFFIX.length());
        byte[] blob = decodeBase64(content);
        if (blob.length <= SALT_LENGTH + IV_LENGTH) {
            log.error("配置值解密失败: {}", "密文长度不足");
            throw SystemException.of("配置值解密失败: {}", "密文长度不足");
        }
        byte[] salt = Arrays.copyOf(blob, SALT_LENGTH);
        byte[] iv = Arrays.copyOfRange(blob, SALT_LENGTH, SALT_LENGTH + IV_LENGTH);
        byte[] ciphertext = Arrays.copyOfRange(blob, SALT_LENGTH + IV_LENGTH, blob.length);
        byte[] plain = doCipher(Cipher.DECRYPT_MODE, ciphertext, salt, iv, password);
        return new String(plain, StandardCharsets.UTF_8);
    }

    private static void checkPassword(String password) {
        if (password == null || password.isEmpty()) {
            log.error("解密口令未配置");
            throw SystemException.of("解密口令未配置，请配置环境变量 {}", PASSWORD_ENV);
        }
    }

    private static byte[] decodeBase64(String content) {
        try {
            return Base64.getDecoder().decode(content);
        } catch (IllegalArgumentException e) {
            log.error("配置值解密失败: {}", e.getMessage(), e);
            throw SystemException.of("配置值解密失败: {}", e.getMessage());
        }
    }

    private static byte[] doCipher(int opmode, byte[] input, byte[] salt, byte[] iv, String password) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_SIZE_BITS);
            byte[] keyBytes = SecretKeyFactory.getInstance(KEY_ALGORITHM).generateSecret(spec).getEncoded();
            Cipher cipher = Cipher.getInstance(CIPHER_ALGORITHM);
            cipher.init(opmode, new SecretKeySpec(keyBytes, "AES"), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            log.error("配置值解密失败: {}", e.getMessage(), e);
            throw SystemException.of("配置值解密失败: {}", e.getMessage());
        }
    }

    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        SECURE_RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static byte[] concat(byte[] salt, byte[] iv, byte[] ciphertext) {
        byte[] blob = new byte[salt.length + iv.length + ciphertext.length];
        System.arraycopy(salt, 0, blob, 0, salt.length);
        System.arraycopy(iv, 0, blob, salt.length, iv.length);
        System.arraycopy(ciphertext, 0, blob, salt.length + iv.length, ciphertext.length);
        return blob;
    }

    /**
     * CLI 入口：encrypt <明文> / decrypt <ENC密文>，口令取环境变量或第二个可选参数
     */
    public static void main(String[] args) {
        if (args.length < 2 || args.length > 3) {
            System.err.println("用法: java " + ConfigCryptoHelper.class.getName() + " encrypt <明文> [口令]");
            System.err.println("      java " + ConfigCryptoHelper.class.getName() + " decrypt <ENC密文> [口令]");
            System.err.println("口令优先从环境变量 " + PASSWORD_ENV + " 读取，也可作为第二个可选参数显式传入");
            System.exit(1);
        }
        String password = args.length == 3 ? args[2] : System.getenv(PASSWORD_ENV);
        try {
            String result = switch (args[0]) {
                case "encrypt" -> encrypt(args[1], password);
                case "decrypt" -> decrypt(args[1], password);
                default -> throw SystemException.of("未知子命令: {}", args[0]);
            };
            System.out.println(result);
        } catch (SystemException e) {
            System.err.println("错误: " + e.getMessage());
            System.exit(1);
        }
    }
}
