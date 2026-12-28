# 激光判定与显示

[权杖物品](../../../src/main/java/sceptre/SceptreItem.java)通过原版持续使用机制启动激光。`onUseTick` 在服务端调用 [SceptreLaser.cast](../../../src/main/java/sceptre/SceptreLaser.java)，逐刻计算命中和效果。客户端根据同步结果逐帧绘制。

## 从举杖到停火

下表适用于信标和红石块。避雷针的蓄力、中断和单次发射见[凝神蓄力](focus.md)。

[LaserBeamPayload](../../../src/main/java/sceptre/LaserBeamPayload.java) 将施法者、持杖侧、使用时长、起止点、颜色、直径、发射状态和可选的蓄力外圈发给使用者及附近追踪者。

| 状态 | 判定 | 效果 |
| --- | --- | --- |
| 举杖 | `raising()`，即使用时长小于 4 游戏刻 | 同步姿势，杖头保持正常亮度，松手可取消 |
| 照射 | `firing` 为真，最早从第 5 个使用刻开始 | 绘制光束，服务端处理命中。此时 `blocked` 表示光束末端碰到了挡光方块 |
| 受阻停火 | 举杖完成且 `firing` 为假 | 保持举杖，停止光束、伤害、点燃和供电，只压暗[装填方块层](../../../src/main/java/sceptre/client/SocketModel.java) |

松开使用键或卸下方块会结束持续使用，客户端收回权杖。修改同步字段时，同时核对 `STREAM_CODEC`、服务端发包和客户端读取逻辑。

旁观者在施法中途进入追踪范围时，原版可能先同步使用状态，再同步装备。此时远端玩家的 `getUseItem()` 可能一直为空。[LaserRenderer](../../../src/main/java/sceptre/client/LaserRenderer.java) 对远端玩家检查使用标记和对应手当前的物品，配合服务端同步的持杖侧和光束样本恢复显示。本地玩家仍按原版正在使用的物品判断。可用[本地多人实机验证](../multiplayer.md)复查。

## 瞄准与碰撞

1. [LaserAim.pose](../../../src/main/java/sceptre/LaserAim.java) 根据朝向、体型、潜行状态、持杖侧和举杖进度计算杖头相对眼睛的偏移。服务端将偏移加到眼睛位置，先检查眼睛到杖头的短段，防止杖头越过薄墙发射。
2. `closestHit` 沿准星方向选最近的可命中生物或挡光方块。瞄空时使用视线端点。`focused` 在视线与发射方向的夹角超过 35° 时停火，恢复照射要求夹角回到 30° 以内，避免临界位置闪烁。瞄点与杖头重合时也会停火。
3. 从杖头朝瞄点发射，射程从杖头起算。两条射线都用 `LaserAim.clip` 按碰撞形状截断，忽略流体和允许透射的玻璃。掩体能挡住准星看得到的目标。生物参与选点，光束仍会继续检查其后方的命中。

## 伤害与附加效果

服务端对实际光路上的生物逐刻调用 `hurtServer`，由原版处理受伤保护。红石激光单独维护点燃计时，首次照射至少留下 40 游戏刻，持续照射按原版玩家接触火焰时的正计时增速延长燃烧时间。同一目标每刻只增加一次，遵守 PvP 和灭火规则。[红石供电](redstone.md)复用同一段光路。

## 施法姿势与显示

[LaserRenderer](../../../src/main/java/sceptre/client/LaserRenderer.java) 按施法者保存采样，在相邻游戏刻间插值并按方块形状裁剪显示光路。两种视角都从服务端首个发射状态开始显示光束，起手时在 1 游戏刻内展开。只有发射时才叠加颤振。

- **第一人称**　[起手处理](../../../src/main/java/sceptre/mixin/client/LaserUseStartMixin.java)只在激光权杖成功进入持续使用时跳过 `LocalPlayer.itemUsed` 引起的持物高度重置。[手部选择](../../../src/main/java/sceptre/mixin/client/LaserHandSelectionMixin.java)在副手施法期间隐藏主手，包括受阻停火时。
- **投影与握姿**　[CastingPose](../../../src/main/java/sceptre/client/CastingPose.java) 从实际休闲握姿开始，在约 4 游戏刻内插值握点、角度和缩放。世界与持物使用不同的投影，[LaserStaffPose](../../../src/main/java/sceptre/client/LaserStaffPose.java) 按当帧投影对齐杖头，并根据光束方向调整侧梁避让。第三人称将持杖手对到握点，另一只手空着时托住杖柄。静态模型和装填中心见[权杖模型与握姿](../modelling/sceptre.md)。

## 新增激光与验证

在 `SceptreLaser` 中创建 `Profile`，指定射程、伤害、颜色、直径、点燃和供电开关，再从[装填规则](sceptre.md#新增装填物与验证)选用该配置。新增命中效果时，沿用实际光路和停火判断。需要蓄满后单次触发的技能见[凝神蓄力](focus.md)。

- 短按取消、持续照射、贴墙停火、后退恢复、松手与卸下时，对照光束显示和目标受击时机。
- 用半砖空隙、普通玻璃、染色玻璃和遮光玻璃检查碰撞。让掩体只遮住杖头一侧，确认伤害终点与光束一致。
- 在 70° 和 100° 视野角下检查左右手出光、转向和起收动作。第三人称检查另一手空着与持物两种姿势，确认光束避开侧梁。

[开发文档索引](../README.md)
