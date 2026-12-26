# 开发流程

本项目面向 Minecraft Java Edition 26.3 和 Fabric Loader 0.20.1。Mod 的目标是让玩家在权杖上装入不同方块并获得对应效果。当前版本提供可装卸方块的权杖，以及可单独投掷的魔法弹射物。

## 工程布局

根目录是 Gradle / Fabric Loom 工程。[SceptreMod.java](../../src/main/java/sceptre/SceptreMod.java) 在通用入口注册物品。[客户端物品定义](../../src/main/resources/assets/sceptre/items/sceptre.json) 指向[游戏模型](../../src/main/resources/assets/sceptre/models/item/sceptre.json)。修改造型或展示变换时，在 [Blockbench 源模型](../../models/sceptre/sceptre.bbmodel) 中编辑，再将 Java 模型导出到游戏模型的位置。构建会将源模型同目录的 PNG 打包到物品纹理目录。

## 权杖与魔法弹射物

从[玩家指南](../player/guide.md)进入物品、装填物和游戏机制各页。新增装填物时，按[主题划分](documentation.md#玩家指南的主题划分)更新首页、[装填物图鉴](../player/blocks/README.md)和对应详情。改动已有能力时，同步核对受影响的面板、机制说明和示例命令。

- **获取与注册。** [通用入口](../../src/main/java/sceptre/SceptreMod.java)注册数据组件、物品与实体，并通过 Fabric 创造标签页事件指定两件物品的插入位置。其他模组可以继续调整顺序。权杖采用[有序合成配方](../../src/main/resources/data/sceptre/recipe/sceptre.json)，[解锁进度](../../src/main/resources/data/sceptre/advancement/recipes/combat/sceptre.json)在获得下界之星时将配方加入配方书。
- **装卸与近战。** [SceptreItem.java](../../src/main/java/sceptre/SceptreItem.java) 的 `loadoutFor` 按物品或方块标签选择近战修饰符、弹射物特性、技能冷却及两种攻击的命中药效。造成伤害的近战在原版物品的 `hurtEnemy` 回调中施加效果。[草方块触碰](../../src/main/java/sceptre/mixin/HealingTouchMixin.java)在原版通过目标检查后、创建伤害来源前替换攻击，服务端施加生命恢复。草方块转成泥土时保留 `ItemStackTemplate` 的数量和组件补丁。装填、主手面板和发射共用此规则。服务端将装入的一件物品及其组件保存在 `sceptre:socket` 中，[换手处理](../../src/main/java/sceptre/mixin/SwapHandMixin.java)从中还原物品。客户端的[杖头模型](../../src/main/java/sceptre/client/SocketModel.java)将装入方块的默认状态模型缩放到杖头开口，并沿用杖体的展示变换。
- **权杖发射与冷却。** 发射时用实际装填物的物品类型设置外形，沿用魔法弹射物的投掷路径。有命中药效的装填规则按实际生效刻数配置，发射时将药水时长倍率设为 1。原版按玩家和权杖物品标识同步冷却。新增技能可在装填规则中指定自己的冷却刻数。换杖、换装填物和卸下均沿用已启动的倒计时。长按使用由原版客户端处理。
- **投掷与显示。** [投掷物品](../../src/main/java/sceptre/MagicProjectileItem.java)将组件 `sceptre:appearance` 保存的外形交给[飞行实体](../../src/main/java/sceptre/MagicProjectile.java)。[物品模型](../../src/main/java/sceptre/client/AppearanceModel.java)用同一外形绘制图标。动力与精准分别决定传给原版投掷入口的速度和散布参数。动力等级为 L 时，基础初速为 `5 / (1 + (7/3)^(1 − L/5))`。精准等级为 P 时，非负等级的散布为 `2^(−P/5)`，负等级为 `1 + 55 × (1 − exp(P/64))`。原版 `Projectile.getMovementToShoot` 按轴加入三角分布偏移，再乘以初速。负精准时先用单位速度取样，将偏移后的方向归一化再乘以动力初速，避免大幅散布改变速度大小。`shootFromRotation` 最后叠加投掷者的水平速度，离地时还叠加竖直速度。
- **弹射物特性。** 在[特性定义](../../src/main/java/sceptre/ProjectileTraits.java)中指定名称及正等级是否有利，并补齐语言资源。`sceptre:traits` 随物品保存，实体在投出时读取并保存快照。力量参与命中伤害计算。[冲击处理](../../src/main/java/sceptre/mixin/ProjectileKnockbackMixin.java)在原版实际施加击退时调整速度，沿用其方向、击退抗性和受击条件。负冲击只削减本次命中引起的速度变化，保留目标原有的运动。
- **命中药效。** [魔法弹射物实体](../../src/main/java/sceptre/MagicProjectile.java)在发射时读取原版组件 `minecraft:potion_contents` 和 `minecraft:potion_duration_scale`，与实体一起存档。命中生物时用同一倍率展开效果。服务端从药水内容取色，客户端按同步的粒子配置绘制轨迹。物品提示由原版药水组件生成，[提示处理](../../src/main/java/sceptre/mixin/ProjectileTooltipMixin.java)在魔法弹射物没有实际效果时隐藏该组件。

### 激光判定与显示

- **使用与命中。** [权杖物品](../../src/main/java/sceptre/SceptreItem.java)沿用原版持续使用的生命周期。前 4 游戏刻只同步举杖姿势，从第 5 个使用刻开始照射。[服务端光束判定](../../src/main/java/sceptre/SceptreLaser.java)从眼睛沿准星选瞄点，再从杖头朝瞄点计算实际光路。射程从杖头算起，掩体可以挡住准星看得到的目标。[共用几何](../../src/main/java/sceptre/LaserAim.java)从握姿推导出光点，用不同的停火和恢复角度防止临界位置闪烁。遮挡按方块碰撞形状判定，忽略流体和允许透光的玻璃。
- **伤害与点燃。** 服务端向使用者和附近追踪者同步持杖手、出光点、终点和发射状态，逐刻对实际光路上的生物调用 `hurtServer`，由原版处理受伤保护。红石激光单独维护点燃计时，按原版玩家接触火焰时的正计时增速延长燃烧时间，遵守 PvP 和灭火规则。
- **姿势与插值。** [激光渲染](../../src/main/java/sceptre/client/LaserRenderer.java)逐帧插值服务端光束采样，按方块碰撞形状裁剪显示光路。两种视角从首个发射状态开始绘制光束，在 1 游戏刻内展开。第一人称的世界与持物投影不同，[施法姿势](../../src/main/java/sceptre/client/LaserCastingPose.java)按当帧投影对齐杖头，用实际休闲握姿的握点、角度和缩放插值约 4 游戏刻。第三人称将持杖手和托杖手对到杖柄上的握点。停火时只调暗[装填方块层](../../src/main/java/sceptre/client/SocketModel.java)。
- **第一人称持物。** [手部选择](../../src/main/java/sceptre/mixin/client/LaserHandSelectionMixin.java)在副手施法时隐藏主手。[起手处理](../../src/main/java/sceptre/mixin/client/LaserUseStartMixin.java)只在激光权杖成功进入持续使用时跳过 `LocalPlayer.itemUsed` 引起的持物高度重置，让休闲握姿直接衔接施法动作。

### 红石激光供电

[红石输入管理](../../src/main/java/sceptre/LaserRedstone.java)按实际光路与沿途方块的选取形状求交，另行记录截断光束的末端方块。红石线可以被照到并获得信号，同时允许光束继续前进。服务端在 `END_LEVEL_TICK` 合并同一世界所有光束的命中面，先发布本刻的全部输入，再通知输入变化的目标和导体邻居，避免重叠照射产生短暂断电。

[信号查询](../../src/main/java/sceptre/mixin/LaserRedstoneSignalMixin.java)在 `SignalGetter.getSignal` 和 `getDirectSignal` 中合并原版信号与命中面收到的 15 级输入。查询方向从接收方指向信号源，因此接收方位置为 `source.relative(face.getOpposite())`。由原版判断导体传播、红石线衰减和元件延时。中继器锁定和比较器侧面输入还会检查实际相邻方块的类型。

## 调整第三人称休闲握姿

以握点为原点，+X 沿手臂从肩指向手，+Y 垂直于手臂表面并指向铁剑剑尖所在的一侧，+Z 从身体指向持杖手外侧。坐标随手臂运动。右手持杖时这三个方向构成右手系，左手持杖时按身体左右镜像。

在仓库根目录用 Python 3 运行[握姿调整脚本](../../tools/set_grip.py)，同时更新 Blockbench 源模型和游戏模型。当前姿态可以用下面的命令重现。

```sh
python3 tools/set_grip.py --tilt 30 --twist 15 --shift-x 1
```

- `--tilt` 是杖柄在 xOy 平面内从 +Y 向 −X 的倾角。设为 0 时杖柄指向 +Y，正值让杖头偏向肩，负值让它偏向手指。
- `--twist` 是杖头绕杖柄的转角。设为 0 时，弯框的侧梁在 +Z 一侧。正值使侧梁从外侧转向 −X，负值转向 +X。改变这个角度时握点与杖柄方向固定。
- `--shift-x` 以掌心为零点，沿手臂的 X 轴平移整根杖。正值移向指尖，负值移向肩。单位是模型单位（1/16 格），可用小数。省略时取 0。

每次传入两个角度，单位为度。试姿态时可先固定一个参数，只把另一个改动 5°。按下节重新构建，用新 JAR 替换实例里的权杖 Mod，重启后从侧面看杖柄倾角，从前方看弯框朝向。

## 构建和试用

使用支持 Java 25 编译目标的 JDK，从仓库根目录运行 Gradle Wrapper。以 Linux 或 macOS 的终端为例：

```sh
./gradlew build
```

Windows 使用 `gradlew.bat build`。首次构建需要联网下载 Gradle 和依赖。构建产物位于 `build/libs/`。依赖版本见 [build.gradle](../../build.gradle)。

将 Mod JAR 和对应 Minecraft 版本的 Fabric API 安装到目标 Fabric 实例的 `mods/` 目录。启动游戏，进入允许命令的世界，执行 `/give @s sceptre:sceptre`，选中权杖并切换视角检查握持效果。简体中文下物品名为“权杖”。

## 从任务到提交

1. **确定起点。** 查看 `git status --short --branch`，识别已有改动。把用户要求转成可观察的验收条件。涉及 Minecraft 或 Fabric 接口时，查阅[调研目录](../research/)中已有的相关记录，并对照目标版本的资源、类或官方接口核实。
2. **划分阶段。** 可以一次验证的小改动直接完成。大型改动从 `main` 创建任务分支，按可独立验证的结果分阶段实现和提交。例如“能拿到空权杖”和“装入方块后保存并显示”可以分别验证。Superpowers 可按需使用。需要单独记录规格或计划时，存放位置见[文档入口](../README.md)。
3. **随实现更新文档。** 每个阶段提交前，对照验收条件核对受影响的持续维护文档。玩家能看到或操作的行为、数值和命令变更写入[玩家指南](../player/guide.md)，开发入口、资源约定或操作步骤变更写入对应开发指南。新增或移动文档时按[文档规范](documentation.md)核对入口和引用。
4. **逐阶段验证并提交。** 运行下表中与本阶段相关的检查，对照实现核实文档中的示例和链接。按路径暂存本次改动，检查 `git diff --cached` 和 `git diff --cached --check` 后自行提交。标题使用 Conventional Commits，例如 `feat(item): 支持装入方块`、`fix(render): 修正副手中的杖头朝向` 或 `docs: 更新模型导出步骤`。
5. **收尾与集成。** 按[文档的生命周期](documentation.md#文档的生命周期)归档已结束的阶段性文档并提交相关变更。任务分支上的各阶段通过验证后，自行合并到 `main`。在合并结果上复核整体验收条件。用 `git branch --merged main` 确认任务分支已并入，再用 `git branch -d <分支名>` 删除已用完的本地分支。交付时说明实际检查的结果、提交和仍待验证的部分。

## 选择与改动相符的验证

| 改动 | 验证方法与通过条件 |
| --- | --- |
| 文档或目录 | 从文档入口沿相对链接找到目标。对照实际文件或命令核实说明。改动本机配置约定时，用 `git check-ignore -v docs/local.md .tmp/probe` 确认忽略规则。 |
| 杖体或贴图 | 用 Blockbench 打开 [sceptre.bbmodel](../../models/sceptre/sceptre.bbmodel)，旋转检查杖头开口、金箍与贴图，再导出 Minecraft Java 模型。核对导出模型引用的纹理和同目录 PNG。装入物的中心取自源模型的 `block_socket` 分组，当前预留空间能容纳边长 6 个模型单位的方块。 |
| 游戏代码或打包资源 | 构建 Mod，确认产出的 JAR 含本次变更，在目标版本的开发实例或独立测试存档中通过玩家实际入口验证。物品注册检查能否取得物品，渲染改动检查物品栏与手持视图；涉及装入、取出或持久化时，实际操作并重新进入世界核对状态。记录测试版本、操作和结果。 |
