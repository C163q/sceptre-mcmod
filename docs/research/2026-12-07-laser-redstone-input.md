# 红石激光为方块供电

核对 Minecraft Java 版 26.3、Fabric Loader 0.20.1、Fabric API 0.167.0+26.3，以及权杖提交 `139feff`。本文调研向激光实际击中的方块输入强度 15 的红石信号。

## 原版信号

社区说的“强充能”可以用原版中继器来观察。中继器向输出端提供强度 15 的直接信号。石头等红石导体收到直接信号后，毗邻红石线可以读到 15，连续铺设的下一格线降为 14。单块上半砖或下半砖不具备红石导体的行为，同种半砖合成的双层半砖可以传导。15 是中继器的满输出，也是红石线的上限。 [中文 Minecraft Wiki · 红石中继器](https://zh.minecraft.wiki/w/%E7%BA%A2%E7%9F%B3%E4%B8%AD%E7%BB%A7%E5%99%A8) · [红石电路的充能与激活](https://zh.minecraft.wiki/w/%E7%BA%A2%E7%9F%B3%E7%94%B5%E8%B7%AF/%E5%85%85%E8%83%BD%E4%B8%8E%E6%BF%80%E6%B4%BB)

- `SignalGetter.getDirectSignalTo(pos)` 取六个邻居提供的直接信号的最大值。`getSignal(pos, direction)` 先取方块自身的输出，再由 `BlockState.isRedstoneConductor` 决定是否把收到的直接信号纳入结果。相邻的第二块石头不会继续传递第一块石头的强充能。 [26.3 的 SignalGetter 反编译](https://mc-packet-reference.netlify.app/26.x/source/net/minecraft/world/level/signalgetter/)
- 红石灯通过 `hasNeighborSignal` 读取输入，取得信号时亮起，失去信号时安排 4 游戏刻后的检查。红石线的 `RedstoneWireBlock.getBlockSignal` 在临时抑制红石线自身输出时调用 `getBestNeighborSignal`，默认和实验计算器都经过这个入口。红石线可以把额外的 15 视作新的外部输入，由原版处理后续衰减及清零。
- 定向元件按自己的输入规则工作。例如中继器的后侧输入经 `DiodeBlock.getInputSignal` 查询 `getSignal`。中继器锁存和比较器的边侧输入还会在 `getControlInputSignal` 检查实际邻居的方块类型。若需要让激光模拟这类边侧输入，应单独设计及验证。

## 接入权杖的方案

1. **收集实际光路上的方块命中。** 先按现有遮挡规则，从杖头确定照射线段及第一个挡光方块。终点若有挡光方块，用 `BlockHitResult` 记录其坐标和命中面。用 `BlockGetter.traverseBlocks` 枚举照射线段经过的格子，对方块选取形状逐一求交，收集沿途实际碰到的方块和命中面。红石线可被照到并供电，光束继续前进。空气、洞穴空气和虚空空气由 `BlockState.isAir` 跳过，流体形状不参与求交，含水方块仍按自身形状检查。掠过半砖空隙时跳过该半砖，挡光方块后方不收集。 [服务端光束判定](../../src/main/java/sceptre/SceptreLaser.java) · [共用遮挡形状](../../src/main/java/sceptre/LaserAim.java) · [26.3 的 BlockGetter](https://mc-packet-reference.netlify.app/26.x/source/net/minecraft/world/level/blockgetter/)
2. **从命中面提供 15 级输入。** 在服务端的 `SignalGetter.getDirectSignal` 和 `getSignal` 合并原版信号与激光输入，取最大值。按这两个方法的方向约定，接收方位于 `source.relative(direction.getOpposite())`。用接收方坐标与命中面查找激光输入，可让一次命中只向那个方块的该面送电。导体传输、灯亮、红石线衰减均由原版计算。世界里无需放置占位电源。
3. **按世界刻维护输入。** 每个服务端世界汇总该刻仍在发射并命中的位置与面，合并所有玩家的照射。命中变更时先提交新输入，再通知受影响的目标和导体邻居重新读取。释放、停火或移开时撤销不再被照射的输入，重叠照射持续供电。红石灯的熄灭仍经过原版延时。
4. **沿用原版邻居更新。** 26.3 的 `DiodeBlock.updateNeighborsInFront` 对输出端的方块调用 `neighborChanged`，再通知其邻居。激光可以用同样的两个入口通知目标及其能传导到的邻居。启用红石实验时由 `ExperimentalRedstoneUtils.initialOrientation` 构造更新方向，竖直命中需要与主方向正交的参考方向。Fabric API 用于接入服务端世界刻，信号查询本身需要 Mixin。

## 26.3 实机验证

在两个独立存档中运行相同的临时电路探针，一个使用默认规则，一个启用原版红石实验。先用真实的中继器测石头和下半砖，再由探针向固定坐标注入信号。探针通过两个信号查询入口返回虚拟输入，方块状态和邻居更新由原版电路处理。

| 测试 | 两个存档的结果 |
| --- | --- |
| 中继器输出到石头或下半砖 | 石头旁两格红石线依次为 15、14。下半砖旁为 0。 |
| 向石头、上半砖或双层半砖注入 15 | 石头与双层半砖能给相邻红石线供电。上半砖的直接输入为 15，相邻红石线为 0。 |
| 向红石灯注入 15 | 灯亮，相邻红石线为 15。撤销输入后灯熄灭，信号归零。 |
| 从上方向红石线注入 15 | 命中的线为 15，下一格为 14。撤销输入后恢复为 0。 |
| 用同一条射线向下瞄准红石线 | 当前激光碰撞查询命中线下的支撑块，选取形状查询命中红石线。 |
| 输入旁放置无关线路 | 虚拟输入的来源坐标没有从其他面供电，第二块相邻石头也没有继续传导第一块石头的输入。 |

探针验证了原版元件响应及查询入口。激光接入时需验证同一束光穿过红石线并照到后方导体、掠过半砖空隙、在遮挡处终止，以及多人同时照射和移开后的撤销。
