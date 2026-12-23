package com.wkclz.web.helper;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 告警邮件风暴抑制器
 *
 * <p>指纹（应用名 + 异常类名）在抑制窗口期内只允许发送首封邮件，窗口期内被抑制的次数累计，
 * 窗口过期后的首封邮件携带上一窗口的总次数（供邮件内容体现"窗口期内共 N 次"）。
 * 消息含动态参数不进指纹，异常消息仍完整出现在邮件内容中。
 *
 * @author shrimp
 */
@Slf4j
@Component
public class AlarmEmailSuppressor {

    /** 告警发送决策：send=false 时抑制；send=true 时 prevWindowTotal 为上一窗口总次数（首窗为 0） */
    public record Decision(boolean send, long prevWindowTotal) {
        static Decision suppress() {
            return new Decision(false, 0);
        }
    }

    /** 指纹 → 窗口状态 */
    private final Map<String, WindowState> windows = new ConcurrentHashMap<>();

    /** 抑制窗口时长（毫秒） */
    private final long windowMillis;

    public AlarmEmailSuppressor(long windowSeconds) {
        this.windowMillis = windowSeconds * 1000;
    }

    /**
     * 告警发送决策：窗口内首封返回 send=true 并携带上一窗口总次数，其余返回 send=false
     *
     * @param fingerprint 告警指纹（应用名 + 异常类名）
     * @return 发送决策
     */
    public Decision tryAcquire(String fingerprint) {
        long now = System.currentTimeMillis();
        WindowState state = windows.compute(fingerprint, (k, old) -> {
            if (old == null || now - old.windowStart >= windowMillis) {
                return new WindowState(now, old == null ? 0 : old.count.get());
            }
            return old;
        });
        long count = state.count.incrementAndGet();
        return count == 1 ? new Decision(true, state.prevTotal) : Decision.suppress();
    }

    /** 窗口状态：起始时间 + 窗口内累计异常次数 + 上一窗口总次数 */
    private static class WindowState {
        final long windowStart;
        final long prevTotal;
        final AtomicLong count = new AtomicLong(0);

        WindowState(long windowStart, long prevTotal) {
            this.windowStart = windowStart;
            this.prevTotal = prevTotal;
        }
    }

}
