# 凝神蓄力

[FocusCharge](../../../src/main/java/sceptre/FocusCharge.java) 用世界空间的单位方向向量保存外圈圆心，半径以度为单位。技能配置给出最大半径、最小半径和最短蓄力刻数。内圈始终以视线方向为中心。视野角只影响屏幕投影。

## 每刻更新

两个圆心的球面夹角加上内圈半径，是保持外圈圆心不动时所需的最小半径。

- 如果所需半径超过当前值，本刻扩圈到所需半径，最多扩到上限。
- 否则按固定速度收缩。每刻收缩量为半径上下限之差除以最短蓄力刻数。
- 扩到上限仍无法包含内圈，或收缩会使内圈越界时，外圈圆心沿最短大圆弧移到两圈内切。这样偏转后重新瞄稳也能收拢。两圈重合即完成。

核对算法时，检查静止完成时间、越界扩圈、转向超过上限后重新瞄稳，以及水平角跨过 ±180°、接近垂直和反向转身时的包含关系。

## 使用与同步

[权杖装填规则](sceptre.md)为每种蓄力技能指定 [FocusedCast](../../../src/main/java/sceptre/FocusedCast.java)。服务端按玩家保存外圈状态，逐刻推进。技能在起手和蓄力时通过 `ready` 检查发射条件。蓄满时 `fire` 按当前视角重新检查并执行技能，成功后才启动权杖共享冷却。松手或中断后再次使用，从最大半径开始。

[避雷针](../../player/blocks/lightning-rod.md)按完全举起的杖头检查[激光瞄准条件](laser.md#瞄准与碰撞)。蓄满时 [SceptreLaser.strike](../../../src/main/java/sceptre/SceptreLaser.java) 沿实际光路取最近的生物、挡光方块或射程端点，在该位置生成带施法者归属的原版闪电。短光束从客户端首次绘制起显示 3 游戏刻，只显示这次落点，不执行持续激光的伤害循环。

[TNT](../../player/blocks/tnt.md)通过 [TntLaunch](../../../src/main/java/sceptre/TntLaunch.java) 检查眼睛到杖头的碰撞和原版 TNT 实体所占空间，普通玻璃也会阻挡。服务端在完全举起的杖头位置生成以玩家为点燃者的 `PrimedTnt`，保留原版引信和爆炸威力。发射方向在以视线为轴的圆锥内按立体角均匀取样，速度大小固定。

[LaserBeamPayload](../../../src/main/java/sceptre/LaserBeamPayload.java) 的 `focus` 携带外圈方向和半径，蓄力期间保持举杖。避雷针蓄满时 `firing` 为真，TNT 蓄满时只同步收圈，不绘制光束。[FocusHud](../../../src/main/java/sceptre/client/FocusHud.java) 在原版准星之前绘制两圈，按渲染帧插值服务端采样，用当前视线补足两圈的包含关系。屏幕投影使用相机实际视野角。客户端不决定何时完成蓄力。

TNT 与魔法弹射物共用 [ProjectileShotPayload](../../../src/main/java/sceptre/ProjectileShotPayload.java) 标记发射者和实体编号。[LaunchedTntMixin](../../../src/main/java/sceptre/mixin/client/LaunchedTntMixin.java) 只在发射者第一人称下将刚射出的 TNT 从原尺寸的 25% 放大到正常大小，过渡持续 3 游戏刻。实体位置和碰撞箱始终按原版处理。

## 实机验证

装入 TNT 后检查平射、仰射和转向延迟。对照主副手及第三人称，核对出杖时的模型大小。检查发射后装填物保留、引信到期爆炸以及玻璃阻挡、提前松手和关闭 `tnt_explodes` 时不生成实体、不消耗冷却。

用方块标签 `#minecraft:lightning_rods` 中各氧化阶段的避雷针及其涂蜡变体实际装填，核对主手属性、杖头外观和引雷效果。卸下后检查物品是否与装入时一致。

对照不同视野角下静止蓄满和大幅转向后重新瞄稳的时间。检查提前松手、近距离目标和中途出现的遮挡能否取消蓄力。分别朝生物、方块和空中引雷，检查短光束末端和闪电坐标一致，每次只生成一个闪电实体。再检查主副手动画、冷却遮罩和持续激光的回归表现。

[开发文档索引](../README.md)
