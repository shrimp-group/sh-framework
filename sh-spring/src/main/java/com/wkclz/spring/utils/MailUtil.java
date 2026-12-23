package com.wkclz.spring.utils;


import com.wkclz.core.exception.SystemException;
import jakarta.mail.MessagingException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.io.File;
import java.util.Map;
import java.util.Properties;

/**
 * 邮件发送工具（JavaMailSender 底座）
 *
 * <p>异常语义：参数校验失败与发送失败均抛 SystemException，由调用方显式处理；
 * 需要容错的调用（如告警链路）自行 try-catch。
 *
 * @author shrimp
 */
public class MailUtil {

    /** SMTP 连接/读取超时（毫秒），防服务器无响应时线程无限挂起 */
    private static final int SMTP_TIMEOUT_MILLIS = 10_000;

    // 发件人邮箱服务器
    private String emailHost;

    // 发件人邮箱
    private String emailFrom;

    // 发件人密码
    private String emailPassword;

    // 收件人邮箱，多个邮箱以“;”分隔
    private String toEmails;

    // 邮件主题
    private String subject;

    //邮件内容
    private String content;

    // 邮件中的图片，为空时无图片。map中的key为图片ID，value为图片地址
    private Map<String, String> pictures;

    // 邮件中的附件，为空时无附件。map中的key为附件ID，value为附件地址
    private Map<String, String> attachments;


    public String getEmailHost() {
        return emailHost;
    }

    public void setEmailHost(String emailHost) {
        this.emailHost = emailHost;
    }

    public String getEmailFrom() {
        return emailFrom;
    }

    public void setEmailFrom(String emailFrom) {
        this.emailFrom = emailFrom;
    }

    public String getEmailPassword() {
        return emailPassword;
    }

    public void setEmailPassword(String emailPassword) {
        this.emailPassword = emailPassword;
    }

    public String getToEmails() {
        return toEmails;
    }

    public void setToEmails(String toEmails) {
        this.toEmails = toEmails;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Map<String, String> getPictures() {
        return pictures;
    }

    public void setPictures(Map<String, String> pictures) {
        this.pictures = pictures;
    }

    public Map<String, String> getAttachments() {
        return attachments;
    }

    public void setAttachments(Map<String, String> attachments) {
        this.attachments = attachments;
    }

    @Override
    public String toString() {
        return "MailUtil{" +
            "emailHost='" + emailHost + '\'' +
            ", emailFrom='" + emailFrom + '\'' +
            ", emailPassword='******'" +
            ", toEmails='" + toEmails + '\'' +
            ", subject='" + subject + '\'' +
            ", content='" + content + '\'' +
            ", pictures=" + pictures +
            ", attachments=" + attachments +
            '}';
    }

    public void sendEmail() {
        checkParams();

        // 独立构建 JavaMailSenderImpl，不用 Session.getDefaultInstance 全局单例，避免多 host/凭据串配置
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(emailHost);
        sender.setUsername(emailFrom);
        sender.setPassword(emailPassword);
        sender.setDefaultEncoding("UTF-8");
        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.ssl.enable", "true");
        props.put("mail.smtp.connectiontimeout", String.valueOf(SMTP_TIMEOUT_MILLIS));
        props.put("mail.smtp.readtimeout", String.valueOf(SMTP_TIMEOUT_MILLIS));
        props.put("mail.smtp.writetimeout", String.valueOf(SMTP_TIMEOUT_MILLIS));

        try {
            var mimeMessage = sender.createMimeMessage();
            MimeMessageHelper messageHelper = new MimeMessageHelper(mimeMessage, true, "UTF-8");
            messageHelper.setFrom(emailFrom);
            messageHelper.setTo(toEmails.split("[,，;；|]"));
            messageHelper.setSubject(subject);
            // true 表示启动HTML格式的邮件
            messageHelper.setText(content, true);

            addPictures(messageHelper);
            addAttachments(messageHelper);

            sender.send(mimeMessage);
        } catch (MessagingException | MailException e) {
            throw SystemException.of("send email failed: {}", e.getMessage(), e);
        }
    }

    /**
     * 参数校验：发件人信息、收件人必填
     */
    private void checkParams() {
        if (isBlank(emailHost) || isBlank(emailFrom) || isBlank(emailPassword)) {
            throw SystemException.of("发件人信息不完全，请确认发件人信息！");
        }
        if (isBlank(toEmails)) {
            throw SystemException.of("收件人不能为空！");
        }
    }

    /**
     * 添加内嵌图片
     */
    private void addPictures(MimeMessageHelper messageHelper) throws MessagingException {
        if (pictures == null) {
            return;
        }
        for (Map.Entry<String, String> entry : pictures.entrySet()) {
            String cid = entry.getKey();
            String filePath = entry.getValue();
            if (cid == null || filePath == null) {
                throw SystemException.of("请确认每张图片的ID和图片地址是否齐全！");
            }
            File file = new File(filePath);
            if (!file.exists()) {
                throw SystemException.of("图片{}不存在！", filePath);
            }
            messageHelper.addInline(cid, new FileSystemResource(file));
        }
    }

    /**
     * 添加附件
     */
    private void addAttachments(MimeMessageHelper messageHelper) throws MessagingException {
        if (attachments == null) {
            return;
        }
        for (Map.Entry<String, String> entry : attachments.entrySet()) {
            String cid = entry.getKey();
            String filePath = entry.getValue();
            if (cid == null || filePath == null) {
                throw SystemException.of("请确认每个附件的ID和地址是否齐全！");
            }
            File file = new File(filePath);
            if (!file.exists()) {
                throw SystemException.of("附件{}不存在！", filePath);
            }
            messageHelper.addAttachment(cid, new FileSystemResource(file));
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

}
