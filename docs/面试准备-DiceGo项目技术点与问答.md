# DiceGo 线上桌游对战平台 · 实习面试准备

> 基于当前代码库实测整理（2026-11-25）。所有技术点、数字、类名都与代码一致，可放心讲。  
> 使用建议：先背「一、30 秒介绍」和「三、5 个核心亮点」，再熟悉「四、问答」的答题套路。

---

## 一、30 秒项目介绍（开场用，背下来）

> 「我做的这个项目叫 **DiceGo，一个线上桌游对战平台**。它基于 RuoYi-Vue-Plus 6.0 脚手架二次开发，后端是 **Spring Boot 4.1 + JDK 21**，用 MyBatis-Plus + MySQL 做持久化，Sa-Token + Redis 做认证会话，前端是 Vue 3 + TypeScript + Vite。
>
> 项目最大的特点是**把每款桌游做成独立的 Maven 模块**：公共层统一封装房间生命周期、WebSocket 连接管理和对局落库，具体游戏只实现纯规则引擎。目前收录 11 款游戏，其中 6 款可以实时开房对战，包括宝石商人、德国心脏病、胡闹运动会、印加宝藏、茂林源记和象棋。我重点参与的是**游戏模块化架构、实时对战协议和隐藏信息广播**这部分。」

**要点**：30 秒版只讲「是什么 + 技术栈 + 一个最亮的架构点 + 我的角色」，别堆细节。面试官追问时再展开。

**2 分钟版**：在上面基础上，按下面「三、5 个核心亮点」挑 3 个讲，每个讲「问题 → 设计 → 效果」，40 秒一个。

---

## 二、技术栈速查（面试官一定会问，别答错）

| 层       | 技术                        | 版本                      | 备注                                         |
| ------- | ------------------------- | ----------------------- | ------------------------------------------ |
| 后端框架    | Spring Boot               | **4.1.1**               | 不是 3.x                                     |
| JDK     | Java                      | **21**                  | 用了 record、文本块、switch 表达式                   |
| Web 容器  | **Jetty**                 | 随 Boot                  | 排除了 Tomcat，别说是 Tomcat                      |
| 脚手架     | RuoYi-Vue-Plus            | 6.0.1                   | 明确说"基于开源脚手架二开"，不要说全自研                      |
| ORM     | MyBatis-Plus              | 3.5.17                  | dynamic-datasource 4.5.0、mybatis-plus-join |
| 数据源     | **HikariCP**              | 随 Boot                  | **项目没有 Druid！** 别照搬别的作业说 Druid             |
| 认证      | Sa-Token + JWT            | 1.46.0                  | 会话落 Redis                                  |
| 缓存/锁    | Redisson                  | 4.7.0                   | 框架层用了；游戏对局状态是内存态                           |
| API 文档  | springdoc-openapi         | 3.1.1                   | 不是 Knife4j                                 |
| 实时通信    | Spring WebSocket          | —                       | 原生 `WebSocketConfigurer`，非 STOMP/SockJS    |
| 前端      | Vue 3 / Vite / TypeScript | 3.5.13 / 5.4.11 / 5.7.2 | `<script setup lang="ts">`                 |
| 状态管理    | Pinia                     | 2.3.0                   | 只有 1 个业务 store                             |
| UI / 样式 | Element Plus / Sass       | 2.9.1 / 1.83.0          | 支持深浅主题                                     |
| 测试      | Vitest / @vue/test-utils  | 2.1.8 / 2.4.6           | 前端 46 文件 / 337 用例                          |
| 后端测试    | JUnit + Surefire          | —                       | 游戏模块 43 类 / 280 `@Test`                    |

**诚实边界（被问到就这么答，别硬吹）**：

- 游戏房间状态是**单 JVM 内存态**（`ConcurrentHashMap`），没有 Redis 共享，多实例部署同一房间的玩家会被路由到不同节点导致状态不一致。
- **没有真正的回放器**，只有 `random_seed + game_action_log` 的复盘数据基础。
- 对局表**没有 DB 乐观锁 / `@Version`**，一致性靠房间级 `synchronized` + 唯一键。
- 游戏 WS 端点**无握手鉴权**，身份靠 URL 参数 `roomId + playerName`。

---

## 三、5 个核心亮点（重点准备，每个都要能展开 2 分钟）

### 亮点 1：可插拔的游戏模块化架构（最该讲）

**问题**：6 款桌游如果写在一个工程里，房间管理、WebSocket 连接、聊天、对局落库这些代码会重复 6 遍。

**设计**：

- `dicego-game-common` 公共层沉淀泛型基类：`GameRoomManager<T extends GameRoom>`（房间生命周期）、`AbstractGameWebSocketHandler<T extends GameRoom>`（连接管理，模板方法模式）、`GameMessage<T>` record（统一消息信封）。
- 每款游戏一个独立 Maven 模块，**只实现纯规则引擎**（`XxxEngine`）和自己的 Room/Handler 子类。
- 新增游戏（如印加宝藏）时**没有改动任何公共层行为**。

**效果**：新增一款游戏 = 实现引擎 + 注册一个房间工厂，公共能力零改动。

**加分细节**：

- 工厂用 `Function<String,T>` 按次工厂，支持每房不同参数（如宝石商人容量 2-4）。
- 关房用 `BiConsumer` 回调解耦房间管理器与 WS 层。
- 前端也有对应的 `gameAdapters.ts` 适配器表，新增游戏前端只注册一行 —— **前后端都有"注册表式扩展"的思想**。

### 亮点 2：隐藏信息的按人定制广播（最能体现深度）

**问题**：桌游里手牌、预留卡是私有信息，不能群发同一份状态。比如宝石商人里 A 预留的卡，B 不能看到；茂林源记里手牌只给本人看。

**设计**：

- 引擎快照方法带 `viewerName` 参数：`SplendorBoard.snapshotFor(viewerName)`、`RootEngine.snapshot(viewerName, ...)`，只填当前观看者的私有字段，他人字段置 null。
- 公共层提供 `broadcastPersonalized(roomId, Function<String, GameMessage<?>>)`，按收件人名字生成不同 payload。
- 消息信封 `GameMessage` 用 `of(Enum<?>)` 把各游戏的消息枚举统一转成 `name()` 字符串上线，兼容各游戏自建协议。

**效果**：一份权威状态，按视角裁剪后下发，客户端拿不到不属于自己的信息。

**加分细节**：`MessageTypeParser` 解析时强制 `toUpperCase(Locale.ROOT)`，规避土耳其语 locale 下小写 `i → İ` 导致 `DISCARD_GEMS` 解析失败的经典坑 —— **面试官很吃这种细节**。

### 亮点 3：实时抢铃的服务端仲裁（最能讲清"网络延迟下的公平"）

**问题**：德国心脏病是反应类游戏，谁先按铃必须服务端说了算，客户端时间戳不可信，慢网络下还会误触。

**设计**：

- 抢铃无轮次，任意玩家任意时刻可抢，**胜负只由服务端进入 `synchronized` 方法的顺序决定**。
- 三道防误触：200ms 防抖（同人连点判 `DEBOUNCED`）、800ms 迟到窗口（抢铃成功后 800ms 内到达的 RING 静默丢弃，不回错误）、必须同种水果恰好 5 个（6 个或跨水果相加都不算）。
- 结果用 Java record 表达：`RingOutcome(CORRECT/WRONG/LATE/DEBOUNCED/REJECTED)`，只有 CORRECT/WRONG 才落库。

**效果**：根治"桌面清空后被误判抢错赔牌"，网络延迟下规则定义清晰。

### 亮点 4：并发边界收敛 + 多级定时清理（工程权衡）

**设计**：

- 引擎是**纯函数、无锁、无 IO**（`SplendorEngine` 全 static、`RootEngine`/`HalliGalliBoard` 无 Spring 依赖），把并发边界收敛到 Room 的一个 `synchronized` 方法里。校验 → 结算 → 落库 → 终局全在一把锁内完成。
- `AtomicInteger stateVersion` 每次成功行动 +1，`RootEngine.eventSeq` 只在增长时广播，终局用 `announcedGameOver` 去重，避免重复播报。
- **三级定时清理**（自建单线程守护 `ScheduledExecutorService`，不依赖全局 `@EnableScheduling`）：房间管理器 15s 扫空闲房（绝对寿命 1h / 全员 AFK / 按状态 WAITING 30s、PLAYING 120s、FINISHED 60s）、对局清理 5min、超时代翻 500ms。
- DB 落库失败用 try/catch 兜住，**不影响对局进行**。

**效果**：并发问题集中在一个点，引擎可脱离 Spring 单测（游戏模块 280 个 `@Test`）。

### 亮点 5：数据库设计（多人对战场景的建模）

- **9 张业务表**：7 张平台公共层 + 2 张游戏专属层（splendor_card / splendor_noble）。
- **雪花 bigint 主键**，`ASSIGN_ID`，且 `IdentifierGenerator` 用 `NetUtil.getLocalhost()` **按网卡绑定 workerId** 防多实例碰撞。
- **`del_flag` 逻辑删除**（有真实演进故事：三张对局表原来物理删除，后来改为逻辑删除以保留历史可追溯）。
- **复盘设计**：`game_match.random_seed` 重放初始牌局 + `game_action_log` 按 `round_no`/`state_version` 顺序回放 `action_params`；唯一键 `uk_match_action(match_id, action_id)` 做行动幂等。
- **统计设计**：`game_player_stat` 预聚合表，用 `setSql("total_matches = total_matches + 1")` 做**数据库端原子累加**，避免并发 read-modify-write 丢失更新。
- **刻意冗余**：`room_no`（房间会删）、`nick_name`（免联表）、`seat_order`（回放免联表）都是有意的空间换时间。
- **全库逻辑关联、无物理外键、无租户隔离**。

---

## 四、面试官可能问的问题（按出现概率排序）

### A. 项目认知类

**Q1：你在项目里具体做了什么？**

> 按真实情况答，建议这么说：「我主要负责游戏模块化和实时对战这一块：把房间管理、WS 连接、消息协议抽象成公共层；实现了若干款游戏的引擎和快照；还做了对局落库和清理任务。框架本身的登录、权限那些是 RuoYi 提供的，我没有重复造轮子。」  
> 面试官考的是**你能不能说清自己的边界**，别把脚手架的功能说成自己写的。

**Q2：为什么做这个平台？难点在哪？**

> 「课程/兴趣驱动想做一个能多人实时对战的桌游平台。难点有三个：一是不同桌游规则差异大但要复用同一套连接和房间管理；二是隐藏信息怎么按人下发还不被其他玩家拿到；三是反应类游戏的抢铃在网络延迟下怎么判定公平。」

**Q3：11 款游戏只有 6 款能玩，其余是什么？**

> 「其余 5 款是目录占位，标了 playable=0，属于'敬请期待'，数据库 `game_definition` 表里用 playable 字段控制。这是为了让大厅目录完整，同时不做无用开发。」

### B. 架构设计类

**Q4：为什么拆成 Maven 多模块？**

> 「三个原因：一是公共能力复用，房间/WS/落库只写一次；二是模块解耦，每款游戏独立编译和测试，改一款不影响其他；三是按需依赖，启动模块只聚合需要的游戏。」

**Q5：现在要加第 7 款游戏，你要改哪些地方？**

> 标准答案（能体现架构理解）：
>
> 1. 新建 Maven 模块，依赖 `dicego-game-common`；
> 2. 写纯规则引擎 `XxxEngine`（seed 驱动、返回 ActionResult）；
> 3. 写 `XxxRoom extends GameRoom`（座位、开局、行动入口）；
> 4. 写 `XxxWebSocketHandler extends AbstractGameWebSocketHandler`，只覆盖 4 个钩子；
> 5. 注册 WS 端点和 Sa-Token 白名单；
> 6. 写 Recorder 落库；
> 7. 前端在 `gameAdapters.ts` 注册一行适配器、`catalog.ts` 加目录项。  
>    **公共层零改动**是关键卖点。

**Q6：为什么要做 game-common 公共层？没它会怎样？**

> 「不做的话，房间管理、断线重连、心跳、聊天、对局落库这些代码每款游戏都要写一遍，而且容易各写各的、行为不一致。抽象成泛型基类后，公共行为统一，新游戏只关心规则。」

### C. WebSocket / 实时通信类

**Q7：为什么用 WebSocket 不用 HTTP 轮询？**

> 「桌游是服务端权威的多人实时交互，行动要立刻推给所有人，轮询有延迟还浪费请求；WebSocket 全双工、一次建连持续通信，适合这个场景。」

**Q8：断线了怎么办？重连后状态还在吗？**

> 「断线只清在线标记，**不清座位、不清牌局**。所有状态都在内存 Room/Board 里，重连后拿 `selfSyncPayload` 全量快照恢复视角。前端最多重试 5 次、间隔 2s。还有 25s 心跳和 60s AFK 检测，识别半开连接。」

**Q9：多标签页用同一昵称登录会怎样？**

> 「会被互踢。session key 是 `roomId:playerName`，同名新连接会把旧连接打 `replaced` 标记后关闭，旧连接的 onclose 因为标记直接返回，不会误清新连接的在线态。前端收到 `replaced` 会提示而不是无限重连。」

**Q10：心跳为什么是 25s？AFK 为什么 60s？**

> 「25s 是为了小于 Nginx/NAT 通常 60s 的空闲超时，避免连接被中间设备掐断；60s 无真实操作才报 AFK，而且**心跳不算用户操作**，否则挂机也会被当成活跃。」

**Q11：怎么防止玩家看到别人的手牌？**

> 答亮点 2 的按人快照设计。

**Q12：WebSocket 没有鉴权，安全问题怎么考虑？**

> 「目前身份靠 URL 参数 `roomId + playerName`，因为游戏对局不需要操作真实资产，REST 建房/选座仍然走 Bearer token。这是课程项目的简化；如果要上生产，应该改成握手阶段校验 token，并把玩家身份从 token 解析而不是信 URL 参数。」——**承认局限 + 给出方案**是加分答法。

### D. 并发 / 一致性类

**Q13：两个人同时操作同一局会怎样？**

> 「所有'校验→结算→落库→终局'都在 Room 的 `synchronized` 方法里串行执行，引擎本身是无锁纯函数，所以并发边界收敛到一个点。」

**Q14：为什么不用 Redis 分布式锁 / 乐观锁？**

> 「因为当前是单 JVM 内存房间，一把 JVM 锁就够，引入分布式锁只会增加复杂度。DB 层也没有 `@Version`，一致性靠 `synchronized` + `uk_match_action(match_id, action_id)` 唯一键挡重复行动。如果以后要水平扩展，房间状态得迁移到 Redis，那时候才需要分布式锁。」

**Q15：行动幂等怎么保证？**

> 「客户端每次行动带 `actionId`，落库时 `(match_id, action_id)` 唯一键做兜底。**但要诚实**：服务端目前没有内存去重表，重复 actionId 主要靠日志唯一键约束，严格幂等还需要补一层。」——被追问时这样答最稳。

**Q16：如果服务器重启，正在进行的对局怎么办？**

> 「当前会丢。房间状态是内存的，没有持久化恢复。这是明确的局限；改进方向是把 Room/Engine 状态快照存 Redis，启动时按 matchId 恢复。」（别硬说能恢复）

### E. 数据库 / MyBatis-Plus 类

**Q17：为什么用雪花算法主键？有什么坑？**

> 「bigint 雪花 ID 趋势递增、全局唯一、不依赖数据库自增，适合分表；而且趋势递增本身近似时间顺序，最近对局直接 `orderByDesc(id)` 就不用额外的 create_time 索引。坑是时钟回拨，还有多实例 workerId 冲突 —— 我们用本机网卡信息绑定 workerId 来规避。」

**Q18：为什么用逻辑删除？**

> 「对局记录删了就没法追溯历史，物理删除也区分不了'已清理'和'从未存在'。所以统一 `del_flag`，并且改造时给三张对局表补了 `idx_*_del` 索引，因为逻辑删除后所有查询都隐含 `del_flag=0` 条件。」

**Q19：怎么做对局复盘？**

> 「存 `random_seed` 而不是整副牌，重放时能还原初始局面；`game_action_log` 只追加，记 `round_no`、`action_params`、`state_version`，按顺序回放就能重现整局。目前实现到数据基础这一层，还没有在线回放界面。」

**Q20：战绩统计在并发下怎么保证准确？**

> 「用 `setSql('total_matches = total_matches + 1')` 在数据库端原子累加，不做 Java 端 read-modify-write，避免并发丢失更新。游客用负数 user_id 哨兵，不写统计表。」

**Q21：为什么没有外键？**

> 「多游戏场景下表会被清理和迁移，物理外键会让删表和归档变麻烦；关系靠业务编码 `game_code` 和唯一键在应用层维护。代价是没有数据库级的参照完整性保证。」

### F. 前端类

**Q22：为什么房间列表不放 Pinia？**

> 「房间列表是页面级、随轮询生命周期销毁的临时状态，放全局 store 会跨页面残留、无效刷新。所以封装成 composable，内部用 ref + 可注入的 `listRooms` 函数，天然可测试。」

**Q23：后端接口挂了前端会怎样？**

> 「分级降级：游戏目录接口失败就回退到静态 `catalog.ts` 兜底，NEW 标清空；在线人数失败静默保留旧值；localStorage 在隐私模式下静默降级，功能仍在本次会话可用。」

**Q24：测试怎么做的？**

> 「前端 46 个测试文件、337 个用例，重心在纯函数、composable 和页面集成。还解决过一个非平凡问题：Vitest 把 Element Plus 外部化后，CJS interop 不认 `__esModule`，导致表单校验在测试里静默放行，通过在 vite 配置里 inline element-plus 并 alias async-validator 修复。」

### G. 开放 / 追问类（最能拉开差距）

**Q25：项目有什么不足？如果让你改进？**

> 从这 4 个真实局限里挑，每个配方案（这是最能体现思考深度的题）：
>
> 1. **单 JVM 内存房间** → 房间状态迁 Redis，加一致性哈希按 roomId 路由，或者用 Redis Pub/Sub 做跨节点广播；
> 2. **无真正回放器** → 基于 seed + action_log 实现状态重放引擎，前端加观战/回放模式；
> 3. **WS 无握手鉴权** → 握手阶段解析 token，身份从 token 取而非 URL 参数；
> 4. **行动幂等不完整** → 服务端加内存去重表（actionId → result），短时间窗口内重复直接返回缓存结果。

**Q26：如果要支持 10 万人同时在线？**

> 「先做水平扩展：房间状态外置 Redis、按 roomId 做一致性哈希分片、WS 连接用网关做 sticky session；消息广播用 Redis Pub/Sub 或消息队列跨节点分发；对局落库异步化。瓶颈主要在 WS 连接数和房间内存状态。」

**Q27：你从这个项目里学到什么？**

> 「一个是架构要有边界感 —— 公共层收口、规则引擎保持纯净，改一款游戏不影响其他；另一个是并发问题不要到处加锁，要把边界收敛到一个点；还有就是要诚实面对局限，知道哪些是简化、哪些能上生产。」

---

## 五、临场技巧

1. **先给结论，再展开**：面试官问什么，第一句先答"是什么/为什么"，再说细节。
2. **用数字撑信心**：11 款游戏 / 6 款可玩 / 9 张业务表 / 6 个 WS 端点 / 后端 ~280 测试 / 前端 337 用例。
3. **不会就承认 + 给方案**：被问到单 JVM、回放器、鉴权这些，直接说"这是当前简化，改进方案是……"，比硬编强得多。
4. **主动引导**：讲完亮点 1（模块化）后可以说"这个设计也带来了一个隐藏信息的处理问题，我是这样解决的……"，把话题引到你准备充分的点。
5. **别说的**：不说 Druid（实际 HikariCP）、不说 Knife4j（实际 springdoc）、不说全自研（基于 RuoYi-Vue-Plus）、不说 Redis 缓存了游戏状态（游戏是内存态）。

---

## 六、一页速记（面试前 5 分钟看这个）

- **定位**：RuoYi-Vue-Plus 6.0 二开的线上桌游对战平台，Spring Boot 4.1 + JDK 21 + Jetty + HikariCP。
- **核心架构**：game-common 公共层（泛型房间管理器 + WS 基类 + 消息信封）+ 每游戏独立 Maven 模块只做纯规则引擎。
- **隐藏信息**：`snapshotFor(viewerName)` + `broadcastPersonalized`，按人下发。
- **抢铃公平**：服务端到达顺序 + 200ms 防抖 + 800ms 迟到静默窗口。
- **并发**：引擎纯函数无锁，`synchronized` 收敛到 Room，stateVersion/eventSeq 控广播。
- **数据库**：9 表、雪花 ID（网卡绑 workerId）、逻辑删除、seed + action_log 复盘、预聚合统计。
- **前端**：Vue3 + TS + Pinia(仅 1 store) + 适配器表 + API 降级兜底 + 46 测试文件。
- **局限**：单 JVM 内存房间、无真回放器、无 DB 乐观锁、WS 无握手鉴权 —— 都配好改进方案。
