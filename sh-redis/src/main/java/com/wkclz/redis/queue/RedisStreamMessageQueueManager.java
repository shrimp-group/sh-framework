package com.wkclz.redis.queue;

import com.wkclz.redis.config.RedisConfig;
import com.wkclz.redis.serializer.Fastjson2JsonRedisSerializer;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.data.redis.stream.Subscription;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Redis Stream 消息队列管理器（消费组模型）
 *
 * <p>消费成功自动 XACK；失败或超时未 ACK 的消息进入 PEL，由兜底任务按 min-idle-time 认领重投，
 * 投递次数达到 max-delivery 后写入死信 stream {@code {key}:dead}。消息语义为 at-least-once。</p>
 */
@Slf4j
@Component
public class RedisStreamMessageQueueManager {

    /** 消费组名称，单组竞争消费 */
    public static final String GROUP_NAME = "sh-queue-group";
    /** Stream key 前缀（与 List 队列的 queue: 前缀隔离，同名队列互不冲突） */
    public static final String STREAM_KEY_PREFIX = "stream:";
    /** 消息体承载字段 */
    static final String PAYLOAD_FIELD = "payload";
    /** 死信 stream 后缀 */
    static final String DEAD_KEY_SUFFIX = ":dead";
    /** 死信消息中记录原始消息 id 的字段 */
    static final String DEAD_ORIGIN_FIELD = "originId";

    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private RedisConfig redisConfig;
    @Resource
    private StreamMessageListenerContainer<String, MapRecord<String, String, String>> streamMessageListenerContainer;

    /** 兜底重投扫描间隔（秒） */
    @Value("${sh.redis.queue.auto-claim-interval-seconds:30}")
    private long autoClaimIntervalSeconds;
    /** PEL 消息最短闲置时长（秒），超过才允许认领重投 */
    @Value("${sh.redis.queue.min-idle-seconds:60}")
    private long minIdleSeconds;
    /** 最大投递次数，达到后进入死信 */
    @Value("${sh.redis.queue.max-delivery:5}")
    private int maxDelivery;
    /** 单轮 PEL 检查的消息条数上限 */
    @Value("${sh.redis.queue.claim-batch:64}")
    private int claimBatch;
    @Value("${spring.application.name:sh-redis}")
    private String appName;

    /** 消息序列化器，AutoType 白名单与 RedisHelper 保持一致 */
    private Fastjson2JsonRedisSerializer<Object> payloadSerializer;
    /** 本实例消费者名称，实例内唯一 */
    private String consumerName;

    // 队列名称 -> 订阅句柄
    private final Map<String, Subscription> subscriptionMap = new ConcurrentHashMap<>();
    // 队列名称 -> 消息监听器
    private final Map<String, MessageListener<?>> listenerMap = new ConcurrentHashMap<>();

    // 兜底重投调度线程（daemon）
    private final ScheduledExecutorService recoveryScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "redis-stream-queue-recovery");
        thread.setDaemon(true);
        return thread;
    });

    @PostConstruct
    public void init() {
        payloadSerializer = new Fastjson2JsonRedisSerializer<>(Object.class, redisConfig.getAutoTypeWhitelist());
        consumerName = appName + "-" + UUID.randomUUID().toString().substring(0, 8);
        recoveryScheduler.scheduleWithFixedDelay(this::recoverAllQueues, autoClaimIntervalSeconds, autoClaimIntervalSeconds, TimeUnit.SECONDS);
        log.info("RedisStreamMessageQueueManager init: consumerName={}, autoClaimInterval={}s, minIdle={}s, maxDelivery={}, claimBatch={}",
            consumerName, autoClaimIntervalSeconds, minIdleSeconds, maxDelivery, claimBatch);
    }

    @PreDestroy
    public void destroy() {
        recoveryScheduler.shutdownNow();
        log.info("RedisStreamMessageQueueManager destroy");
    }

    /**
     * 发送消息到 Stream 队列
     *
     * @param queueName 队列名称
     * @param message 消息内容
     * @return 是否发送成功
     */
    public boolean send(String queueName, Object message) {
        log.info("Stream send queue: {}", queueName);
        if (queueName == null || queueName.isEmpty() || message == null) {
            return false;
        }
        try {
            String json = new String(payloadSerializer.serialize(message), StandardCharsets.UTF_8);
            stringRedisTemplate.opsForStream().add(MapRecord.create(streamKey(queueName), Map.of(PAYLOAD_FIELD, json)));
            return true;
        } catch (Exception e) {
            log.error("Stream send error for queue {}: ", queueName, e);
            return false;
        }
    }

    /**
     * 订阅 Stream 队列（幂等创建消费组，成功消费自动 ACK）
     *
     * @param queueName 队列名称
     * @param listener 消息监听器
     * @param <T> 消息类型
     * @return 是否订阅成功
     */
    public <T> boolean subscribe(String queueName, MessageListener<T> listener) {
        log.info("Stream subscribe queue: {}", queueName);
        if (queueName == null || queueName.isEmpty() || listener == null) {
            return false;
        }
        if (listenerMap.putIfAbsent(queueName, listener) != null) {
            log.warn("Stream queue {} is already subscribed", queueName);
            return false;
        }

        String key = streamKey(queueName);
        ensureGroup(key);
        Subscription subscription = streamMessageListenerContainer.receive(
            Consumer.from(GROUP_NAME, consumerName),
            StreamOffset.create(key, ReadOffset.lastConsumed()),
            record -> dispatch(queueName, key, record, listener));
        subscriptionMap.put(queueName, subscription);
        return true;
    }

    /**
     * 取消订阅（立即取消容器订阅任务）
     *
     * @param queueName 队列名称
     * @return 是否取消订阅成功
     */
    public boolean unsubscribe(String queueName) {
        log.info("Stream unsubscribe queue: {}", queueName);
        Subscription subscription = subscriptionMap.remove(queueName);
        listenerMap.remove(queueName);
        if (subscription == null) {
            return false;
        }
        subscription.cancel();
        return true;
    }

    /**
     * 获取队列消息数量（XLEN）
     *
     * @param queueName 队列名称
     * @return 消息数量
     */
    public long size(String queueName) {
        if (queueName == null || queueName.isEmpty()) {
            return 0;
        }
        try {
            return stringRedisTemplate.opsForStream().size(streamKey(queueName));
        } catch (Exception e) {
            log.error("Stream size error for queue {}: ", queueName, e);
            return 0;
        }
    }

    /**
     * 清空队列：删除 stream 与死信 stream，连同消费组一起清除
     *
     * @param queueName 队列名称
     */
    public void clear(String queueName) {
        log.info("Stream clear queue: {}", queueName);
        if (queueName == null || queueName.isEmpty()) {
            return;
        }
        try {
            stringRedisTemplate.delete(List.of(streamKey(queueName), deadKey(queueName)));
        } catch (Exception e) {
            log.error("Stream clear error for queue {}: ", queueName, e);
        }
    }

    /**
     * 兜底重投：认领闲置超时的 PEL 消息，投递超限的转入死信
     */
    private void recoverAllQueues() {
        for (String queueName : List.copyOf(subscriptionMap.keySet())) {
            recoverQueue(queueName);
        }
    }

    private void recoverQueue(String queueName) {
        String key = streamKey(queueName);
        try {
            PendingMessages pendings = streamOps().pending(key, GROUP_NAME, Range.unbounded(), claimBatch, Duration.ofSeconds(minIdleSeconds));
            for (PendingMessage pending : pendings) {
                if (pending.getTotalDeliveryCount() >= maxDelivery) {
                    moveToDeadLetter(key, pending);
                    continue;
                }
                MessageListener<?> listener = listenerMap.get(queueName);
                if (listener == null) {
                    return;
                }
                List<MapRecord<String, String, String>> claimed = streamOps().claim(key, GROUP_NAME, consumerName, Duration.ofSeconds(minIdleSeconds), pending.getId());
                for (MapRecord<String, String, String> record : claimed) {
                    dispatch(queueName, key, record, listener);
                }
            }
        } catch (Exception e) {
            log.error("Stream pending recovery error for queue {}: ", queueName, e);
        }
    }

    /**
     * 死信转移：认领原消息并写入死信 stream，随后 ACK 移出 PEL
     */
    private void moveToDeadLetter(String key, PendingMessage pending) {
        try {
            List<MapRecord<String, String, String>> claimed = streamOps().claim(key, GROUP_NAME, consumerName, Duration.ZERO, pending.getId());
            for (MapRecord<String, String, String> record : claimed) {
                Map<String, String> deadBody = new HashMap<>(record.getValue());
                deadBody.put(DEAD_ORIGIN_FIELD, record.getId().getValue());
                streamOps().add(MapRecord.create(deadKey(key), deadBody));
            }
            streamOps().acknowledge(key, GROUP_NAME, pending.getId());
            log.error("Stream message dead-letter for key {} id {}: deliveryCount={} reached max {}",
                key, pending.getIdAsString(), pending.getTotalDeliveryCount(), maxDelivery);
        } catch (Exception e) {
            log.error("Stream dead-letter transfer error for key {} id {}: ", key, pending.getIdAsString(), e);
        }
    }

    /**
     * 消息分发：成功后 ACK；任何异常不 ACK，消息留在 PEL 由兜底任务重投
     */
    private void dispatch(String queueName, String key, MapRecord<String, String, String> record, MessageListener<?> listener) {
        try {
            String json = record.getValue().get(PAYLOAD_FIELD);
            if (json == null) {
                throw new IllegalStateException("payload field missing, recordId=" + record.getId());
            }
            Object message = payloadSerializer.deserialize(json.getBytes(StandardCharsets.UTF_8));
            onMessage(listener, message);
            streamOps().acknowledge(key, GROUP_NAME, record.getId());
        } catch (Exception e) {
            log.error("Stream message consume error for queue {} id {}: ", queueName, record.getId(), e);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void onMessage(MessageListener<?> listener, Object message) {
        ((MessageListener) listener).onMessage(((MessageListener) listener).getMessageType().cast(message));
    }

    /**
     * 幂等创建消费组：MKSTREAM 使 stream 不存在时先创建空 stream；已存在时忽略 BUSYGROUP
     */
    private void ensureGroup(String key) {
        try {
            stringRedisTemplate.execute((RedisCallback<String>) connection ->
                connection.streamCommands().xGroupCreate(key.getBytes(StandardCharsets.UTF_8), GROUP_NAME, ReadOffset.from("0"), true));
        } catch (RuntimeException e) {
            if (String.valueOf(e.getMessage()).contains("BUSYGROUP")) {
                return;
            }
            throw e;
        }
    }

    private StreamOperations<String, String, String> streamOps() {
        return stringRedisTemplate.opsForStream();
    }

    private String streamKey(String queueName) {
        return STREAM_KEY_PREFIX + queueName;
    }

    private String deadKey(String key) {
        return key + DEAD_KEY_SUFFIX;
    }
}
