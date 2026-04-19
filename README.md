# huanxin-id-spring-boot-starter

## 项目简介

`huanxin-id-spring-boot-starter` 是一个基于 `MyBatis-Plus IdWorker + Redis` 的分布式 ID 组件，适合在微服务场景下统一生成全局唯一 Long 型 ID。

它解决的核心问题有两个：

1. 不同服务之间如何自动分配 `datacenterId`
2. 同一个服务的不同节点之间如何自动分配 `workerId`

业务系统引入这个 starter 后，只需要提供 Redis 和常规 Spring Boot 配置，并在启动类上显式添加 `@EnableHuanxinId`，就可以使用这套能力。

## 技术目标

本组件的目标是：

1. 保持和 MyBatis-Plus `IdWorker` 的使用方式兼容
2. 将服务编号和节点编号的分配交给 Redis 统一管理
3. 支持从生成后的 ID 中反解析出 `datacenterId` 和 `workerId`
4. 支持根据反解析结果从 Redis 中查回服务名和节点实例

## 位分配方案

本组件采用 Snowflake 变体，位分配如下：

- 时间戳：41 bit
- `datacenterId`：7 bit
- `workerId`：3 bit
- 序列号：12 bit

对应容量：

- 最多 128 个服务
- 每个服务最多 8 个节点
- 每个节点每毫秒最多生成 4096 个 ID

生成公式：

```text
id = ((timestamp - twepoch) << 22)
   | (datacenterId << 15)
   | (workerId << 12)
   | sequence
```

## Redis 设计

### 服务映射

用于建立服务名和 `datacenterId` 的双向映射：

- `idgen:service:counter`
- `idgen:service:name:{serviceName}`
- `idgen:service:id:{datacenterId}`

示例：

```text
idgen:service:name:auth-biz -> 3
idgen:service:id:3 -> auth-biz
```

### 节点映射

用于建立实例和 `workerId` 的双向映射：

- `idgen:node:{datacenterId}:{workerId}`
- `idgen:node:instance:{datacenterId}:{instanceId}`

其中 `instanceId` 默认使用 `ip:port`。

示例：

```text
idgen:node:3:2 -> 192.168.1.10:8082
idgen:node:instance:3:192.168.1.10:8082 -> 2
```

## 编号分配流程

### 1. 服务编号分配

启动时自动读取：

- `spring.application.name`

组件先从 Redis 查询：

```text
idgen:service:name:{serviceName}
```

如果已存在，则直接复用已有 `datacenterId`。  
如果不存在，则通过 Redis 自增计数器分配新的 `datacenterId`，并建立双向映射。

### 2. 节点编号分配

组件自动获取当前实例标识：

```text
ip:port
```

然后先查：

```text
idgen:node:instance:{datacenterId}:{instanceId}
```

如果已存在，则直接复用已有 `workerId`。  
如果不存在，则在当前 `datacenterId` 下从 `0~7` 顺序尝试占位，并建立双向映射。

## 对外能力

### 1. 自动接管 `IdWorker`

启用后会自动注册 `IdentifierGenerator`，并调用：

```java
IdWorker.setIdentifierGenerator(generator);
```

这样业务层仍然可以继续使用：

```java
long id = IdWorker.getId();
```

### 2. 解析 ID

可以通过工具类解析：

```java
HuanxinIdInfo info = HuanxinIdParser.parse(id);
```

得到：

- `timestamp`
- `datacenterId`
- `workerId`
- `sequence`

### 3. 反查服务和节点

组件提供 `HuanxinIdRegistry`：

- `findServiceName(datacenterId)`
- `findInstanceId(datacenterId, workerId)`

适合做排查、审计、日志定位。

## 启用方式

本组件不通过配置开关自动启用，而是通过注解显式启用：

```java
@EnableHuanxinId
```

这样可以避免应用只因为引入依赖就自动接管 `IdWorker`。

## 适用场景

适合下面几类系统：

1. 需要统一 Long 型分布式 ID
2. 已经使用 MyBatis-Plus `IdWorker`
3. 服务数量较多，但单服务节点数不大
4. 希望后续能从 ID 中定位服务和节点

## 当前边界

当前版本的边界如下：

1. 每个服务最多 8 个节点
2. 依赖 Redis 可用
3. 节点标识默认基于 `ip:port`
4. 目前未引入租约续期和自动释放机制，适合稳定节点编号场景

如果后续服务节点数需要超过 8，或者希望支持实例临时扩缩容，可以继续在此基础上扩展位宽方案或引入租约机制。
