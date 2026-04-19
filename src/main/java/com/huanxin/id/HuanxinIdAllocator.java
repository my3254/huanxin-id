package com.huanxin.id;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

public class HuanxinIdAllocator implements InitializingBean {

    private final StringRedisTemplate stringRedisTemplate;
    private final Environment environment;
    private final HuanxinIdProperties properties;

    private volatile HuanxinIdAssignment assignment;

    public HuanxinIdAllocator(StringRedisTemplate stringRedisTemplate,
                              Environment environment,
                              HuanxinIdProperties properties) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.environment = environment;
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        String serviceName = environment.getProperty("spring.application.name");
        if (!StringUtils.hasText(serviceName)) {
            throw new IllegalStateException("spring.application.name must not be blank");
        }
        String instanceId = buildInstanceId();
        long datacenterId = resolveDatacenterId(serviceName);
        long workerId = resolveWorkerId(datacenterId, instanceId);
        this.assignment = new HuanxinIdAssignment(serviceName, instanceId, datacenterId, workerId);
    }

    public HuanxinIdAssignment currentAssignment() {
        HuanxinIdAssignment current = assignment;
        if (current == null) {
            throw new IllegalStateException("ID assignment has not been initialized");
        }
        return current;
    }

    public String serviceNameKey(String serviceName) {
        return properties.getRedisKeyPrefix() + ":service:name:" + serviceName;
    }

    public String serviceIdKey(long datacenterId) {
        return properties.getRedisKeyPrefix() + ":service:id:" + datacenterId;
    }

    public String nodeWorkerKey(long datacenterId, long workerId) {
        return properties.getRedisKeyPrefix() + ":node:" + datacenterId + ":" + workerId;
    }

    public String nodeInstanceKey(long datacenterId, String instanceId) {
        return properties.getRedisKeyPrefix() + ":node:instance:" + datacenterId + ":" + instanceId;
    }

    public String serviceCounterKey() {
        return properties.getRedisKeyPrefix() + ":service:counter";
    }

    private long resolveDatacenterId(String serviceName) {
        String serviceNameKey = serviceNameKey(serviceName);
        String existing = stringRedisTemplate.opsForValue().get(serviceNameKey);
        if (StringUtils.hasText(existing)) {
            return Long.parseLong(existing);
        }
        return stringRedisTemplate.execute((RedisCallback<Long>) connection -> {
            byte[] serviceNameKeyBytes = serviceNameKey.getBytes(StandardCharsets.UTF_8);
            byte[] existingValue = connection.stringCommands().get(serviceNameKeyBytes);
            if (existingValue != null) {
                return Long.parseLong(new String(existingValue, StandardCharsets.UTF_8));
            }

            Long next = connection.stringCommands().incr(serviceCounterKey().getBytes(StandardCharsets.UTF_8));
            if (next == null) {
                throw new IllegalStateException("Failed to allocate datacenterId for service " + serviceName);
            }
            long candidate = next - 1;
            if (candidate > HuanxinIdSequence.maxDatacenterId()) {
                throw new IllegalStateException("No available datacenterId for service " + serviceName);
            }

            byte[] candidateBytes = Long.toString(candidate).getBytes(StandardCharsets.UTF_8);
            Boolean bound = connection.stringCommands().setNX(serviceNameKeyBytes, candidateBytes);
            if (Boolean.TRUE.equals(bound)) {
                connection.stringCommands().set(
                    serviceIdKey(candidate).getBytes(StandardCharsets.UTF_8),
                    serviceName.getBytes(StandardCharsets.UTF_8)
                );
                return candidate;
            }

            byte[] currentValue = connection.stringCommands().get(serviceNameKeyBytes);
            if (currentValue == null) {
                throw new IllegalStateException("Failed to read datacenterId for service " + serviceName);
            }
            return Long.parseLong(new String(currentValue, StandardCharsets.UTF_8));
        });
    }

    private long resolveWorkerId(long datacenterId, String instanceId) {
        String instanceKey = nodeInstanceKey(datacenterId, instanceId);
        String existing = stringRedisTemplate.opsForValue().get(instanceKey);
        if (StringUtils.hasText(existing)) {
            return Long.parseLong(existing);
        }

        byte[] allocated = stringRedisTemplate.execute((RedisCallback<byte[]>) connection -> {
            byte[] instanceKeyBytes = instanceKey.getBytes(StandardCharsets.UTF_8);
            byte[] existingValue = connection.stringCommands().get(instanceKeyBytes);
            if (existingValue != null) {
                return existingValue;
            }

            byte[] instanceBytes = instanceId.getBytes(StandardCharsets.UTF_8);
            for (long workerId = 0; workerId <= HuanxinIdSequence.maxWorkerId(); workerId++) {
                byte[] workerKeyBytes = nodeWorkerKey(datacenterId, workerId).getBytes(StandardCharsets.UTF_8);
                Boolean success = connection.stringCommands().setNX(workerKeyBytes, instanceBytes);
                if (Boolean.TRUE.equals(success)) {
                    connection.stringCommands().set(
                        instanceKeyBytes,
                        Long.toString(workerId).getBytes(StandardCharsets.UTF_8)
                    );
                    return Long.toString(workerId).getBytes(StandardCharsets.UTF_8);
                }

                byte[] owner = connection.stringCommands().get(workerKeyBytes);
                if (owner != null && instanceId.equals(new String(owner, StandardCharsets.UTF_8))) {
                    connection.stringCommands().set(
                        instanceKeyBytes,
                        Long.toString(workerId).getBytes(StandardCharsets.UTF_8)
                    );
                    return Long.toString(workerId).getBytes(StandardCharsets.UTF_8);
                }
            }

            throw new IllegalStateException(
                "No available workerId for instance " + instanceId + " under datacenterId " + datacenterId
            );
        });

        if (allocated == null) {
            throw new IllegalStateException("Failed to allocate workerId for instance " + instanceId);
        }
        return Long.parseLong(new String(allocated, StandardCharsets.UTF_8));
    }

    private String buildInstanceId() {
        String ip = resolveLocalIp();
        String port = environment.getProperty("server.port", "8080");
        return ip + ":" + port;
    }

    private String resolveLocalIp() {
        try {
            return InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            throw new IllegalStateException("Unable to resolve local host address", e);
        }
    }
}
