# 使用文档

## 1. 引入依赖

在业务项目中加入依赖：

```xml
<dependency>
    <groupId>com.huanxin</groupId>
    <artifactId>huanxin-id-spring-boot-starter</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

如果项目还没有 Redis 相关配置，需要补充 `spring.data.redis`。

## 2. 开启功能

在启动类上添加注解：

```java
import com.huanxin.id.EnableHuanxinId;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@EnableHuanxinId
@SpringBootApplication
public class DemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(DemoApplication.class, args);
    }
}
```

## 3. 配置项

### 必要配置

应用必须有：

```yaml
spring:
  application:
    name: auth-biz
```

组件会自动读取这个服务名，并据此在 Redis 中分配 `datacenterId`。

### Redis 配置

示例：

```yaml
spring:
  data:
    redis:
      host: 127.0.0.1
      port: 6379
```

### 可选配置

```yaml
huanxin:
  id:
    redis-key-prefix: idgen
```

默认前缀是 `idgen`。

## 4. 生成 ID

启用后，业务代码可以继续使用 MyBatis-Plus 的 `IdWorker`：

```java
import com.baomidou.mybatisplus.core.toolkit.IdWorker;

long id = IdWorker.getId();
```

如果项目里使用的是 MyBatis-Plus 的主键生成器，也会自动复用这套 `IdentifierGenerator`。

## 5. 解析 ID

```java
import com.huanxin.id.HuanxinIdInfo;
import com.huanxin.id.HuanxinIdParser;

long id = IdWorker.getId();
HuanxinIdInfo info = HuanxinIdParser.parse(id);

System.out.println(info.datacenterId());
System.out.println(info.workerId());
System.out.println(info.timestamp());
```

## 6. 反查服务和节点

注入 `HuanxinIdRegistry`：

```java
import com.huanxin.id.HuanxinIdRegistry;
import org.springframework.stereotype.Service;

@Service
public class DemoService {

    private final HuanxinIdRegistry registry;

    public DemoService(HuanxinIdRegistry registry) {
        this.registry = registry;
    }

    public void print(long id) {
        HuanxinIdInfo info = HuanxinIdParser.parse(id);
        String serviceName = registry.findServiceName(info.datacenterId());
        String instanceId = registry.findInstanceId(info.datacenterId(), info.workerId());
        System.out.println(serviceName);
        System.out.println(instanceId);
    }
}
```

## 7. Redis 中会写入哪些 Key

默认前缀下会产生这些 key：

```text
idgen:service:counter
idgen:service:name:{serviceName}
idgen:service:id:{datacenterId}
idgen:node:{datacenterId}:{workerId}
idgen:node:instance:{datacenterId}:{instanceId}
```

## 8. 节点标识规则

当前节点标识默认是：

```text
ip:port
```

例如：

```text
192.168.1.20:8082
```

组件会自动读取：

- 本机 IP
- `server.port`

## 9. 常见问题

### 1. 为什么必须配置 `spring.application.name`

因为服务名会被用于分配和查找 `datacenterId`。

### 2. 为什么一个服务最多只能有 8 个节点

因为当前位分配中 `workerId` 使用的是 3 bit，范围是 `0~7`。

### 3. 为什么最多支持 128 个服务

因为当前位分配中 `datacenterId` 使用的是 7 bit，范围是 `0~127`。

### 4. 什么时候会分配失败

可能的原因有：

1. Redis 不可用
2. 当前服务数超过 128
3. 某个服务的节点数超过 8
4. 应用没有配置 `spring.application.name`

## 10. 建议

建议在接入时：

1. 所有服务统一配置 `spring.application.name`
2. 所有应用统一接入同一个 Redis
3. 通过日志打印当前分配到的 `datacenterId` 和 `workerId`
4. 在生产环境先确认单服务节点数不会超过 8
