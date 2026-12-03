# 开发流程

本项目面向 Minecraft Java Edition 26.3 和 Fabric Loader 0.20.1。Mod 的目标是让玩家在权杖上装入不同方块并获得对应效果。当前版本提供可装卸普通石头的权杖，以及可单独投掷的魔法弹射物。

## 工程布局

根目录是 Gradle / Fabric Loom 工程。[SceptreMod.java](../../src/main/java/sceptre/SceptreMod.java) 在通用入口注册物品。[客户端物品定义](../../src/main/resources/assets/sceptre/items/sceptre.json) 指向[游戏模型](../../src/main/resources/assets/sceptre/models/item/sceptre.json)。修改造型或展示变换时，在 [Blockbench 源模型](../../models/sceptre/sceptre.bbmodel) 中编辑，再将 Java 模型导出到游戏模型的位置。构建会将源模型同目录的 PNG 打包到物品纹理目录。

## 获取权杖

创造模式的“战斗用品”通过 Fabric 的标签页事件把一根空权杖插入重锤之后，创造搜索也可找到它。其他模组可以继续调整该页顺序。权杖使用与三叉戟相同的稀有度 `RARE`。

在工作台任意一列自上而下放置下界之星、木棍、木棍，其余格子留空，可合成一根空权杖。[合成配方](../../src/main/resources/data/sceptre/recipe/sceptre.json) 使用标准有序合成，[配方解锁进度](../../src/main/resources/data/sceptre/advancement/recipes/combat/sceptre.json) 在玩家获得下界之星时将它加入配方书。

## 石头装卸

主手持空杖，副手拿普通石头，按使用键装入一个。箱子、村民等先按原版顺序处理交互；对空气使用最容易测试。副手拿其他方块时，轮到空杖处理的使用动作会安静结束。石头装入后显示在杖头，物品提示显示装填物的名称，包含玩家起的名字。在游戏世界中，一只手拿已装填的权杖、另一只手腾空，按已绑定的换手键即可卸下到空手。如果副手还有剩余石头，两手都有物品，按键会正常交换。

[SceptreItem.java](../../src/main/java/sceptre/SceptreItem.java) 在服务端转移物品，以组件 `sceptre:socket` 保存一个带原物品数据的石头。[换手处理](../../src/main/java/sceptre/mixin/SwapHandMixin.java) 复用原版换手动作。客户端物品定义根据同一组件决定是否叠加[石头模型](../../src/main/resources/assets/sceptre/models/item/socket_stone.json)。石头模型继承杖体的展示变换，改变握姿时两个部分一起移动。

## 主手战斗属性

空杖的主手面板与石镐一致，攻击伤害为 3，攻击速度为 1.2。装入普通石头后，攻击伤害变为 6，攻击速度仍为 1.2。卸下后恢复空杖数值，放在副手时不提供这两项加成。

[SceptreItem.java](../../src/main/java/sceptre/SceptreItem.java) 根据当前权杖保存的石头选择属性。装备计算和物品提示使用同一组主手修饰符，旧权杖读取已有装填状态即可得到对应数值。

## 魔法弹射物

在创造模式“战斗用品”中从风弹后面取出魔法弹射物。默认外形为石头，普通稀有度，每叠最多 16 个。物品栏和手持模型带有附魔光效，投出后显示外形物品本身。使用键投出一个，初速、散布和重力与雪球相同。无属性时命中造成 1 点基础伤害，碰撞后消失。投掷后的白色冷却遮罩持续 10 游戏刻（通常为 0.5 秒），不同外形共用这项冷却。

每一叠物品通过组件 `sceptre:appearance` 保存外形物品。[投掷物品](../../src/main/java/sceptre/MagicProjectileItem.java)在使用时把外形交给[实体](../../src/main/java/sceptre/MagicProjectile.java)，[物品模型](../../src/main/java/sceptre/client/AppearanceModel.java)读取同一组件绘制图标。在允许命令的世界中，运行以下命令可取得四个苹果外形的弹射物。

```mcfunction
/give @s sceptre:magic_projectile[sceptre:appearance={id:"minecraft:apple"}] 4
```

### 力量与属性等级

每叠弹射物的 `sceptre:traits` 组件保存属性等级。下面的命令给予默认石头外形的力量 5 弹射物。

```mcfunction
/give @s sceptre:magic_projectile[sceptre:traits={power:5}]
```

“力量”每级增减 0.5 点基础伤害，最低为 0。力量 5 为 3.5 点，力量 -1 为 0.5 点，力量 -2 及以下为 0 点，仍可触发普通受击击退。创造页的默认物品没有属性。外形行下方按十进制显示非零等级。有利效果沿用附魔书的灰色，不利效果用诅咒的红色。飞行实体保存投掷时的属性。

添加属性时，在[属性定义](../../src/main/java/sceptre/ProjectileTraits.java)中指定名称及正等级是否有利，并补齐语言资源。击退机制及原版冲击 I 的对照数值见[26.3 实测记录](../research/2026-12-03-projectile-knockback.md)。

## 调整第三人称握姿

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

1. **确定起点。** 查看 `git status --short --branch`，识别已有改动。把用户要求转成可观察的验收条件。涉及 Minecraft 或 Fabric 接口时，先从[调研目录](../research/)找对应版本的记录，再对照目标版本的资源、类或官方接口。
2. **划分阶段。** 可以一次验证的小改动直接完成。大型改动从 `main` 创建任务分支，先用 Superpowers 的规格和计划写清验收条件，再按可独立验证的结果分阶段实现。例如“能拿到空权杖”和“装入方块后保存并显示”可以分别运行和提交。规格和计划的归档位置见[文档入口](../README.md)。
3. **逐阶段验证并提交。** 运行下表中与本阶段相关的检查。行为、资源约定或操作步骤发生变化时，同步更新负责解释它的开发指南。按路径暂存本次改动，检查 `git diff --cached` 和 `git diff --cached --check` 后自行提交。标题使用 Conventional Commits，例如 `feat(item): 支持装入方块`、`fix(render): 修正副手中的杖头朝向` 或 `docs: 更新模型导出步骤`。
4. **完成集成。** 任务分支上的各阶段通过验证后，自行合并到 `main`。在合并结果上复核整体验收条件。用 `git branch --merged main` 确认任务分支已并入，再用 `git branch -d <分支名>` 删除已用完的本地分支。交付时说明实际检查的结果、提交和仍待验证的部分。

## 选择与改动相符的验证

| 改动 | 验证方法与通过条件 |
| --- | --- |
| 文档或目录 | 从文档入口沿相对链接找到目标。对照实际文件或命令核实说明。改动本机配置约定时，用 `git check-ignore -v docs/local.md .tmp/probe` 确认忽略规则。 |
| 杖体或贴图 | 用 Blockbench 打开 [sceptre.bbmodel](../../models/sceptre/sceptre.bbmodel)，旋转检查杖头开口、金箍与贴图，再导出 Minecraft Java 模型。核对导出模型引用的纹理和同目录 PNG。装入物的中心取自源模型的 `block_socket` 分组，当前预留空间能容纳边长 6 个模型单位的方块。 |
| 游戏代码或打包资源 | 构建 Mod，确认产出的 JAR 含本次变更，在目标版本的开发实例或独立测试存档中通过玩家实际入口验证。物品注册检查能否取得物品，渲染改动检查物品栏与手持视图；涉及装入、取出或持久化时，实际操作并重新进入世界核对状态。记录测试版本、操作和结果。 |
