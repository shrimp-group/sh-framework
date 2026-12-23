package com.wkclz.redis.helper;

import jakarta.annotation.Resource;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Redis 工具类
 *
 * <p>异常语义：所有方法不捕获异常，Redis 操作异常（连接失败、序列化失败等）直接向上抛出，
 * 由调用方显式处理；需要容错降级的业务请自行 try-catch 定义降级值。
 *
 * @author wkclz
 */
@Component
public class RedisHelper {

    @Resource
    private RedisTemplate<String, Object> redisTemplate;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 自增并首次设置过期的 Lua 脚本：INCR 后结果为 1（首次）时 PEXPIRE，
     * 单脚本原子执行，EXPIRE 失败不会遗留无 TTL 的永生 key
     */
    private static final DefaultRedisScript<Long> INCR_WITH_EXPIRE_SCRIPT = new DefaultRedisScript<>(
        "local v = redis.call('INCR', KEYS[1]) " +
        "if v == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end " +
        "return v", Long.class);

    // ============================ 对象存储 ============================

    /**
     * 保存对象
     *
     * @param key   键
     * @param value 值
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean set(String key, Object value) {
        redisTemplate.opsForValue().set(key, value);
        return true;
    }

    /**
     * 保存对象并设置过期时间
     *
     * @param key      键
     * @param value    值
     * @param timeout  过期时间
     * @param timeUnit 时间单位
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean set(String key, Object value, long timeout, TimeUnit timeUnit) {
        redisTemplate.opsForValue().set(key, value, timeout, timeUnit);
        return true;
    }

    /**
     * 保存对象并设置过期时间（如果键不存在）
     * 原子操作，相当于SETNX + EXPIRE
     *
     * @param key      键
     * @param value    值
     * @param timeout  过期时间
     * @param timeUnit 时间单位
     * @return 键不存在且写入成功时 true；键已存在时 false
     */
    public boolean setIfAbsent(String key, Object value, long timeout, TimeUnit timeUnit) {
        Boolean result = redisTemplate.opsForValue().setIfAbsent(key, value, timeout, timeUnit);
        return result != null && result;
    }

    /**
     * 获取对象
     *
     * @param key 键
     * @return 值，键不存在时返回 null
     */
    public Object get(String key) {
        return key == null ? null : redisTemplate.opsForValue().get(key);
    }

    // ============================ 字符串/数字存储 ============================

    /**
     * 保存纯字符串
     *
     * @param key   键
     * @param value 值
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean setString(String key, String value) {
        stringRedisTemplate.opsForValue().set(key, value);
        return true;
    }

    /**
     * 保存纯字符串并设置过期时间
     *
     * @param key      键
     * @param value    值
     * @param timeout  过期时间
     * @param timeUnit 时间单位
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean setString(String key, String value, long timeout, TimeUnit timeUnit) {
        stringRedisTemplate.opsForValue().set(key, value, timeout, timeUnit);
        return true;
    }

    /**
     * 保存数字
     *
     * @param key   键
     * @param value 值
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean setNumber(String key, Number value) {
        stringRedisTemplate.opsForValue().set(key, String.valueOf(value));
        return true;
    }

    /**
     * 保存数字并设置过期时间
     *
     * @param key      键
     * @param value    值
     * @param timeout  过期时间
     * @param timeUnit 时间单位
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean setNumber(String key, Number value, long timeout, TimeUnit timeUnit) {
        stringRedisTemplate.opsForValue().set(key, String.valueOf(value), timeout, timeUnit);
        return true;
    }

    /**
     * 获取纯字符串
     *
     * @param key 键
     * @return 值，键不存在时返回 null
     */
    public String getString(String key) {
        return key == null ? null : stringRedisTemplate.opsForValue().get(key);
    }

    /**
     * 自增
     *
     * @param key 键
     * @return 自增后的值
     */
    public Long increment(String key) {
        return stringRedisTemplate.opsForValue().increment(key);
    }

    /**
     * 自增并设置过期时间（仅首次自增时设置），INCR 与 PEXPIRE 经单个 Lua 脚本原子执行
     *
     * @param key      键
     * @param timeout  过期时间
     * @param timeUnit 时间单位
     * @return 自增后的值
     */
    public Long increment(String key, long timeout, TimeUnit timeUnit) {
        String to = String.valueOf(timeUnit.toMillis(timeout));
        return stringRedisTemplate.execute(INCR_WITH_EXPIRE_SCRIPT, List.of(key), to);
    }

    /**
     * 删除键
     *
     * @param key 键
     * @return 键存在且删除成功时 true；键不存在时 false
     */
    public boolean delete(String key) {
        Boolean result = redisTemplate.delete(key);
        return result != null && result;
    }

    /**
     * 批量删除键
     *
     * @param keys 键集合
     * @return 删除的数量
     */
    public long delete(Set<String> keys) {
        Long result = redisTemplate.delete(keys);
        return result != null ? result : 0;
    }

    // ============================ Hash ============================

    /**
     * 保存哈希
     *
     * @param key     键
     * @param hashKey 哈希键
     * @param value   值
     * @return 保存成功返回 true（失败时异常上抛）
     */
    public boolean hSet(String key, String hashKey, Object value) {
        redisTemplate.opsForHash().put(key, hashKey, value);
        return true;
    }

    /**
     * 获取哈希值
     *
     * @param key     键
     * @param hashKey 哈希键
     * @return 值，键不存在时返回 null
     */
    public Object hGet(String key, String hashKey) {
        return redisTemplate.opsForHash().get(key, hashKey);
    }

    /**
     * 获取所有哈希值
     *
     * @param key 键
     * @return 哈希映射，键不存在时返回空 Map
     */
    public Map<Object, Object> hGetAll(String key) {
        return redisTemplate.opsForHash().entries(key);
    }

    // ============================ List ============================

    /**
     * 从列表左侧添加元素
     *
     * @param key   键
     * @param value 值
     * @return 添加后的列表长度
     */
    public long lPush(String key, Object value) {
        return redisTemplate.opsForList().leftPush(key, value);
    }

    /**
     * 从列表右侧弹出元素
     *
     * @param key 键
     * @return 弹出的元素，列表为空时返回 null
     */
    public Object rPop(String key) {
        return redisTemplate.opsForList().rightPop(key);
    }

    /**
     * 从列表左侧弹出元素
     *
     * @param key 键
     * @return 弹出的元素，列表为空时返回 null
     */
    public Object lPop(String key) {
        return redisTemplate.opsForList().leftPop(key);
    }

    /**
     * 从列表左侧弹出元素（阻塞式）
     *
     * @param key      键
     * @param timeout  超时时间
     * @param timeUnit 时间单位
     * @return 弹出的元素，超时未弹出返回 null
     */
    public Object bLPop(String key, long timeout, TimeUnit timeUnit) {
        return redisTemplate.opsForList().leftPop(key, timeout, timeUnit);
    }

    /**
     * 获取列表的长度
     *
     * @param key 键
     * @return 列表长度
     */
    public long lLen(String key) {
        return redisTemplate.opsForList().size(key);
    }

    /**
     * 获取列表范围内的元素
     *
     * @param key   键
     * @param start 开始索引
     * @param end   结束索引
     * @return 元素列表
     */
    public List<Object> lRange(String key, long start, long end) {
        return redisTemplate.opsForList().range(key, start, end);
    }

    // ============================ Set ============================

    /**
     * 添加集合元素
     *
     * @param key    键
     * @param values 值数组
     * @return 添加的数量
     */
    public long sAdd(String key, Object... values) {
        return redisTemplate.opsForSet().add(key, values);
    }

    /**
     * 获取集合所有元素
     *
     * @param key 键
     * @return 元素集合，键不存在时返回空 Set
     */
    public Set<Object> sMembers(String key) {
        return redisTemplate.opsForSet().members(key);
    }

    // ============================ ZSet ============================

    /**
     * 添加有序集合元素
     *
     * @param key   键
     * @param value 值
     * @param score 分数
     * @return 元素为新增时 true；元素已存在（仅更新分数）时 false
     */
    public boolean zAdd(String key, Object value, double score) {
        return redisTemplate.opsForZSet().add(key, value, score);
    }

    /**
     * 获取有序集合范围内的元素
     *
     * @param key    键
     * @param start  开始索引
     * @param end    结束索引
     * @param isDesc 是否降序
     * @return 元素集合
     */
    public Set<Object> zRange(String key, long start, long end, boolean isDesc) {
        if (isDesc) {
            return redisTemplate.opsForZSet().reverseRange(key, start, end);
        } else {
            return redisTemplate.opsForZSet().range(key, start, end);
        }
    }

    // ============================ Common ============================

    /**
     * 设置键的过期时间
     *
     * @param key     键
     * @param timeout 过期时间
     * @param unit    时间单位
     * @return 键存在且设置成功时 true；键不存在时 false
     */
    public boolean expire(String key, long timeout, TimeUnit unit) {
        Boolean result = redisTemplate.expire(key, timeout, unit);
        return result != null && result;
    }

    /**
     * 获取键的剩余过期时间
     *
     * @param key  键
     * @param unit 时间单位
     * @return 剩余过期时间，键不存在时返回 -2，键存在但无 TTL 时返回 -1
     */
    public long getExpire(String key, TimeUnit unit) {
        Long result = redisTemplate.getExpire(key, unit);
        return result != null ? result : 0;
    }

    /**
     * 检查键是否存在
     *
     * @param key 键
     * @return 是否存在
     */
    public boolean hasKey(String key) {
        Boolean result = redisTemplate.hasKey(key);
        return result != null && result;
    }

}
