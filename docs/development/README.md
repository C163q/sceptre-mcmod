# 开发文档

权杖 Mod 是一个 Gradle / Fabric Loom 工程。装入杖头的方块决定近战和使用键能力，部分能力与可直接投掷的魔法弹射物共用实现。玩家操作与数值见[玩家指南](../player/guide.md)。

## 按任务查阅

| 任务 | 对应指南 |
| --- | --- |
| 划分任务、验证、提交与合并 | [开发流程](workflow.md) |
| 确认目标版本、构建 JAR、安装试用 | [工程环境与构建](setup.md) |
| 验证施法者和旁观者的同步表现 | [本地多人实机验证](multiplayer.md) |
| 修改杖体、贴图、装填位置或休闲握姿 | [权杖模型与握姿](modelling/sceptre.md) |
| 添加装填物、调整近战属性或冷却 | [权杖装填与能力分配](mechanics/sceptre.md) |
| 添加弹射物特性、修改轨迹、击退或药效 | [魔法弹射物](mechanics/magic-projectile.md) |
| 修改激光命中、同步、渲染或施法动作 | [激光判定与显示](mechanics/laser.md) |
| 修改瞄准余量和蓄力速度 | [凝神蓄力](mechanics/focus.md) |
| 修改组合方块的碰撞、破坏和落地 | [组合下落方块](mechanics/falling-groups.md) |
| 修改光束供电、邻居更新或信号撤销 | [红石激光供电](mechanics/redstone.md) |
| 编写游戏内名称、物品提示或交互反馈 | [玩家可见文本](user-facing-text.md) |
| 编写、移动或归档文档 | [文档规范](documentation.md) |

## 工程入口

- [模组清单](../../src/main/resources/fabric.mod.json)声明加载入口和依赖。[SceptreMod](../../src/main/java/sceptre/SceptreMod.java) 注册通用内容和网络载荷，[SceptreClient](../../src/main/java/sceptre/client/SceptreClient.java) 注册客户端模型和渲染器。
- [Mixin 配置](../../src/main/resources/sceptre.mixins.json)分别列出通用和客户端注入。调整原版交互、属性或显示时，从这里定位对应的[注入类](../../src/main/java/sceptre/mixin/)。
- [客户端资源](../../src/main/resources/assets/sceptre/)包含语言文件、物品定义、模型和贴图。[数据资源](../../src/main/resources/data/)包含配方、进度、伤害类型和标签。杖体源文件和贴图在[模型目录](../../models/sceptre/)。

调研、任务资料和本机记录的位置见[文档入口](../README.md)。
