package com.wkclz.redis.queue;

import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Redis 消息队列管理器（List + BLPOP 模型）
 *
 * <p>每个订阅独占一个虚拟线程，消费循环有界阻塞 + Redis 异常指数退避。
 * 需要可靠性保障（ACK / 重投 / 死信）的场景请使用 {@link RedisStreamMessageQueueManager}；
 * 本组件消费路径存在弹出后回调前的丢失窗口，属于 List 模型已知局限。</p>
 */
@Slf4j
@Component
public class RedisMessageQueueManager {

    /** Redis 异常重试退避起点（秒） */
    static final long BACKOFF_BASE_SECONDS = 5;
    /** Redis 异常重试退避封顶（秒） */
    static final long BACKOFF_MAX_SECONDS = 30;

    @Resource
    private RedisTemplate<String, Object> redisTemplate;

    /** 消费循环单轮阻塞时长（秒），unsubscribe 最迟一个周期生效 */
    @Value("${sh.redis.queue.pop-timeout-seconds:5}")
    private long popTimeoutSeconds;

    // 队列映射（队列名称 -> 消息队列实例）
    private final Map<String, RedisMessageQueue<?>> messageQueueMap = new ConcurrentHashMap<>();

    // 消息监听器映射（队列名称 -> 消息监听器实例）
    private final Map<String, MessageListener<?>> messageListenerMap = new ConcurrentHashMap<>();

    // 每订阅一个虚拟线程（daemon，随 JVM 退出，无线程泄漏）
    private final ExecutorService executorService = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * 获取或创建消息队列
     *
     * @param queueName 队列名称
     * @param messageType 消息类型
     * @param <T> 消息类型
     * @return 消息队列实例
     */
    @SuppressWarnings("unchecked")
    public <T> RedisMessageQueue<T> getQueue(String queueName, Class<T> messageType) {
        if (queueName == null || queueName.isEmpty() || messageType == null) {
            throw new IllegalArgumentException("Queue name and message type cannot be null or empty");
        }

        RedisMessageQueue<?> queue = messageQueueMap.get(queueName);
        if (queue == null) {
            RedisMessageQueueImpl<T> newQueue = new RedisMessageQueueImpl<>(queueName, messageType);
            RedisMessageQueue<?> existing = messageQueueMap.putIfAbsent(queueName, newQueue);
            queue = (existing != null) ? existing : newQueue;
        }
        return (RedisMessageQueue<T>) queue;
    }

    /**
     * 订阅消息队列
     *
     * @param queueName 队列名称
     * @param listener 消息监听器
     * @param <T> 消息类型
     * @return 是否订阅成功
     */
    public <T> boolean subscribe(String queueName, MessageListener<T> listener) {
        log.info("Subscribe queue: {}", queueName);
        if (queueName == null || queueName.isEmpty() || listener == null) {
            return false;
        }

        if (messageListenerMap.putIfAbsent(queueName, listener) != null) {
            log.warn("Queue {} is already subscribed", queueName);
            return false;
        }

        getQueue(queueName, listener.getMessageType());
        executorService.submit(() -> consumeLoop(queueName, listener));
        return true;
    }

    /**
     * 取消订阅消息队列
     *
     * @param queueName 队列名称
     * @return 是否取消订阅成功
     */
    public boolean unsubscribe(String queueName) {
        log.info("Unsubscribe queue: {}", queueName);
        if (queueName == null || queueName.isEmpty()) {
            return false;
        }
        return messageListenerMap.remove(queueName) != null;
    }

    /**
     * 发送消息到指定队列
     *
     * @param queueName 队列名称
     * @param message 消息内容
     * @param <T> 消息类型
     * @return 是否发送成功
     */
    @SuppressWarnings("unchecked")
    public <T> boolean sendMessage(String queueName, T message) {
        if (queueName == null || queueName.isEmpty() || message == null) {
            return false;
        }

        RedisMessageQueue<T> queue = getQueue(queueName, (Class<T>) message.getClass());
        return queue.sendMessage(message);
    }

    /**
     * 应用关闭时中断全部消费循环，虚拟线程随中断在单个阻塞周期内退出
     */
    @PreDestroy
    public void shutdown() {
        executorService.shutdownNow();
        log.info("RedisMessageQueueManager shutdown");
    }

    /**
     * 消费循环：有界阻塞弹出 + 异常退避，每轮检查订阅标志决定是否继续
     */
    private <T> void consumeLoop(String queueName, MessageListener<T> listener) {
        log.info("Start consuming messages from queue: {}", queueName);
        String key = RedisMessageQueueImpl.QUEUE_KEY_PREFIX + queueName;
        long backoffSeconds = BACKOFF_BASE_SECONDS;
        try {
            while (messageListenerMap.containsKey(queueName)) {
                Object messageObj;
                try {
                    messageObj = redisTemplate.opsForList().leftPop(key, popTimeoutSeconds, TimeUnit.SECONDS);
                    backoffSeconds = BACKOFF_BASE_SECONDS;
                } catch (Exception e) {
                    log.error("Redis consume error for queue {}: ", queueName, e);
                    TimeUnit.SECONDS.sleep(backoffSeconds);
                    backoffSeconds = Math.min(backoffSeconds * 2, BACKOFF_MAX_SECONDS);
                    continue;
                }
                if (messageObj == null) {
                    continue;
                }
                dispatch(queueName, listener, messageObj);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.info("Stop consuming messages from queue: {}", queueName);
    }

    /**
     * 消息分发：类型不匹配或监听器异常仅记日志，不中断消费循环
     */
    private <T> void dispatch(String queueName, MessageListener<T> listener, Object messageObj) {
        try {
            T message = listener.getMessageType().cast(messageObj);
            listener.onMessage(message);
        } catch (Exception e) {
            log.error("Message listener error for queue {}: ", queueName, e);
        }
    }
}
