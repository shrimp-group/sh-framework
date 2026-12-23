package com.wkclz.spring.utils;

import com.wkclz.core.exception.SystemException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * MailUtil 参数校验测试（校验均发生在 SMTP 连接前，无需真实邮件服务器）
 *
 * @author shrimp
 */
@DisplayName("MailUtil 测试")
class MailUtilTest {

    private static final String HOST = "smtp.exmail.qq.com";
    private static final String FROM = "alarm@wkclz.com";
    private static final String PASSWORD = "password";

    @Test
    @DisplayName("发件人信息不全抛 SystemException")
    void incompleteSenderInfoThrows() {
        MailUtil mu = new MailUtil();
        mu.setEmailFrom(FROM);
        mu.setEmailPassword(PASSWORD);
        mu.setToEmails("to@wkclz.com");
        // 缺 host
        assertThrows(SystemException.class, mu::sendEmail);

        mu.setEmailHost(HOST);
        mu.setEmailPassword(null);
        // 缺 password
        assertThrows(SystemException.class, mu::sendEmail);
    }

    @Test
    @DisplayName("收件人为空抛 SystemException")
    void emptyToEmailsThrows() {
        MailUtil mu = new MailUtil();
        mu.setEmailHost(HOST);
        mu.setEmailFrom(FROM);
        mu.setEmailPassword(PASSWORD);
        assertThrows(SystemException.class, mu::sendEmail);
    }

    @Test
    @DisplayName("图片文件不存在抛 SystemException")
    void missingPictureThrows() {
        MailUtil mu = baseUtil();
        mu.setPictures(Map.of("pic1", "D:/not/exist/pic.jpg"));
        assertThrows(SystemException.class, mu::sendEmail);
    }

    @Test
    @DisplayName("附件文件不存在抛 SystemException")
    void missingAttachmentThrows() {
        MailUtil mu = baseUtil();
        mu.setAttachments(Map.of("file1", "D:/not/exist/file.jar"));
        assertThrows(SystemException.class, mu::sendEmail);
    }

    private MailUtil baseUtil() {
        MailUtil mu = new MailUtil();
        mu.setEmailHost(HOST);
        mu.setEmailFrom(FROM);
        mu.setEmailPassword(PASSWORD);
        mu.setToEmails("to@wkclz.com");
        mu.setSubject("unit test");
        mu.setContent("<html><body>content</body></html>");
        return mu;
    }

}
