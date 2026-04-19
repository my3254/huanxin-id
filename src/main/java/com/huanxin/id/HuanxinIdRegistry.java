package com.huanxin.id;

import org.springframework.data.redis.core.StringRedisTemplate;

public class HuanxinIdRegistry {

    private final StringRedisTemplate stringRedisTemplate;
    private final HuanxinIdAllocator allocator;

    public HuanxinIdRegistry(StringRedisTemplate stringRedisTemplate, HuanxinIdAllocator allocator) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.allocator = allocator;
    }

    public String findServiceName(long datacenterId) {
        return stringRedisTemplate.opsForValue().get(allocator.serviceIdKey(datacenterId));
    }

    public String findInstanceId(long datacenterId, long workerId) {
        return stringRedisTemplate.opsForValue().get(allocator.nodeWorkerKey(datacenterId, workerId));
    }
}
