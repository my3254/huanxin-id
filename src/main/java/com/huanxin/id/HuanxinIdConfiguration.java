package com.huanxin.id;

import com.baomidou.mybatisplus.core.incrementer.IdentifierGenerator;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
@ConditionalOnClass({IdWorker.class, StringRedisTemplate.class, RedisConnectionFactory.class})
@ConditionalOnBean(RedisConnectionFactory.class)
@EnableConfigurationProperties(HuanxinIdProperties.class)
public class HuanxinIdConfiguration {

    @Bean
    @ConditionalOnMissingBean(StringRedisTemplate.class)
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory redisConnectionFactory) {
        StringRedisTemplate template = new StringRedisTemplate();
        StringRedisSerializer serializer = StringRedisSerializer.UTF_8;
        template.setConnectionFactory(redisConnectionFactory);
        template.setKeySerializer(serializer);
        template.setValueSerializer(serializer);
        template.setHashKeySerializer(serializer);
        template.setHashValueSerializer(serializer);
        template.afterPropertiesSet();
        return template;
    }

    @Bean
    @ConditionalOnMissingBean
    public HuanxinIdAllocator huanxinIdAllocator(StringRedisTemplate stringRedisTemplate,
                                                 Environment environment,
                                                 HuanxinIdProperties properties) {
        return new HuanxinIdAllocator(stringRedisTemplate, environment, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(HuanxinIdAllocator.class)
    public HuanxinIdRegistry huanxinIdRegistry(StringRedisTemplate stringRedisTemplate,
                                               HuanxinIdAllocator allocator) {
        return new HuanxinIdRegistry(stringRedisTemplate, allocator);
    }

    @Bean
    @ConditionalOnMissingBean(IdentifierGenerator.class)
    @ConditionalOnBean(HuanxinIdAllocator.class)
    public IdentifierGenerator huanxinIdentifierGenerator(HuanxinIdAllocator allocator) {
        HuanxinIdAssignment assignment = allocator.currentAssignment();
        IdentifierGenerator generator = new HuanxinIdentifierGenerator(
            new HuanxinIdSequence(assignment.workerId(), assignment.datacenterId())
        );
        IdWorker.setIdentifierGenerator(generator);
        return generator;
    }
}
