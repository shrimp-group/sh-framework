package com.wkclz.web.helper;

import com.wkclz.web.config.ShWebConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 告警邮件风暴抑制器测试
 *
 * @author shrimp
 */
@DisplayName("AlarmEmailSuppressor 测试")
class AlarmEmailSuppressorTest {

    private AlarmEmailSuppressor newSuppressor(long windowSeconds) {
        ShWebConfig config = new ShWebConfig();
        config.setWindowSeconds(windowSeconds);
        AlarmEmailSuppressor suppressor = new AlarmEmailSuppressor();
        ReflectionTestUtils.setField(suppressor, "shWebConfig", config);
        return suppressor;
    }

    @Test
    @DisplayName("窗口内首封发送，重复指纹抑制，不同指纹互不影响")
    void firstSendThenSuppress() {
        AlarmEmailSuppressor suppressor = newSuppressor(60);
        String fpA = "app:ExA";
        String fpB = "app:ExB";

        AlarmEmailSuppressor.Decision first = suppressor.tryAcquire(fpA);
        assertTrue(first.send());
        assertEquals(0, first.prevWindowTotal());

        assertFalse(suppressor.tryAcquire(fpA).send());
        assertFalse(suppressor.tryAcquire(fpA).send());

        // 不同异常类指纹独立
        assertTrue(suppressor.tryAcquire(fpB).send());
        assertFalse(suppressor.tryAcquire(fpB).send());
    }

    @Test
    @DisplayName("窗口过期后重发，并携带上一窗口总次数")
    void windowExpireResendWithAggregate() throws InterruptedException {
        AlarmEmailSuppressor suppressor = newSuppressor(1);
        String fp = "app:ExA";

        assertTrue(suppressor.tryAcquire(fp).send());
        assertFalse(suppressor.tryAcquire(fp).send());
        assertFalse(suppressor.tryAcquire(fp).send());

        // 窗口 1s，等待过期
        Thread.sleep(1100);

        AlarmEmailSuppressor.Decision resend = suppressor.tryAcquire(fp);
        assertTrue(resend.send());
        // 上一窗口总次数 = 首封 1 + 抑制 2 = 3
        assertEquals(3, resend.prevWindowTotal());

        // 新窗口内再次抑制
        assertFalse(suppressor.tryAcquire(fp).send());
    }

}
