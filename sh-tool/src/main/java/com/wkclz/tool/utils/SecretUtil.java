package com.wkclz.tool.utils;

import com.wkclz.tool.tools.Md5Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.security.SecureRandom;
import java.util.UUID;

/**
 * Created: wangkaicun @ 2017-10-23 上午12:28
 * @author shrimp
 */
public class SecretUtil {

    private static final Logger logger = LoggerFactory.getLogger(SecretUtil.class);

    private static final SecureRandom RANDOM = new SecureRandom();


    // 32个字符，用来表示32进制
    private static final char[] DIGITS = {
        '0' , '1' , '2' , '3' , '4' , '5' ,
        '6' , '7' , '8' , '9' , 'a' , 'b' ,
        'c' , 'd' , 'e' , 'f' , 'g' , 'h' ,
        'j' , 'k' , 'm' , 'n' , 'p' , 'q' ,
        'r' , 's' , 't' , 'u' , 'v' , 'w' ,
        'x' , 'y'
    };



    /**
     * MORE
     */

    /**
     * 获取 6 位随机数
     */
    public static String getCapchaCode() {
        int i = RANDOM.nextInt(999_999);
        if (i < 100_000) {
            i = i + 100_000;
        }
        return i + "";
    }


    /**
     * BASE
     */


    public static String getJavaUuid() {
        UUID uuid = UUID.randomUUID();
        String s = uuid.toString();
        return s.replace("-", "").toLowerCase();
    }

    /**
     * getKey for 盐值/密钥生成
     *
     * @return
     */
    public static String getKey() {
        String javaUuid = getJavaUuid();
        long l = System.currentTimeMillis();
        return Md5Tool.md5(javaUuid + l);
    }



    /**
     * 数字转32进制
     * @param val
     * @return
     */
    public static String digits32(long val) {
        // 32=2^5=二进制100000
        int shift = 5;
        int mag = Long.SIZE - Long.numberOfLeadingZeros(val);
        int len = Math.max(((mag + (shift - 1)) / shift), 1);
        char[] buf = new char[len];
        do {
            // &31相当于%32
            buf[--len] = DIGITS[((int) val) & 31];
            val >>>= shift;
        } while (val != 0 && len > 0);
        return new String(buf);
    }

}
