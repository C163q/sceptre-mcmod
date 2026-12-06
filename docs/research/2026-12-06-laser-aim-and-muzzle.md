# 连续激光的准星与杖头对齐调研

核对权杖提交 `565fab3`、Minecraft Java 版 26.3、TaCZ 官方 Forge 1.20.1 分支提交 `bb7ab95aa9d1b5822a55abe15e928b5465fc568c`，以及 MrCrayfish’s Gun Mod 的 `1.19.X` 分支。外部模组结论来自源码检查。

## 当前权杖为什么会错位

`SceptreLaser.cast` 从眼睛沿注视方向做方块和生物判定。画面则用向持杖手一侧偏移的起点连到判定终点。从眼睛到偏移起点的射线只用于决定显示起点是否退回眼睛。贴柱子、墙角或者从半砖缝隙照射时，眼睛射线和画出的光束可能经过不同的方块或生物。摆正杖头能改善出光位置，实际走哪条命中线由服务端的起点和方向决定。 [现有判定](../../src/main/java/sceptre/SceptreLaser.java#L44) · [现有渲染](../../src/main/java/sceptre/client/LaserRenderer.java#L66)

## 射击游戏和 Minecraft 模组的做法

| 做法 | 特性 |
| --- | --- |
| 视线判定，枪口只负责特效 | 视角中心的判定直接，枪口闪光和曳光可以另外摆放。短暂效果能掩盖路径差异，贴墙时持续可见的光束会暴露这种差异。 |
| 枪口沿与视线平行的方向发射 | 碰撞和画面走同一条线，和准星之间存在可预测的偏差，近距离更明显。 |
| 眼睛射线选瞄点，枪口再朝瞄点发射 | 空旷时从枪口出发并经过所瞄目标，枪口侧的掩体仍能提前拦下。极近的瞄点和视线掠过前后景交界时，需要处理折转和瞄点跳变。 |

Adam Hunter 对比了这些方法，特意指出持续激光比短暂曳光更容易暴露近处偏差，也讨论了通过抬高或移近武器出口来缩小偏差。 [《Ready, Aim, Fire!》，Game Developer，2008 年 8 月，印刷页 15–17](https://media.gdcvault.com/GD_Mag_Archives/GDM_August_2008.pdf#page=17)

### Timeless and Classics Guns Zero

- **服务器弹道。** 普通枪械在服务器创建 `EntityKineticBullet`，以射手的俯仰和偏航计算发射方向，再应用散布。构造函数最终把弹体放在射手上一刻与当前位置的中点，再加上眼高；每刻从弹体当前坐标到下一坐标检测方块和实体。 [开火入口](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/item/ModernKineticGunScriptAPI.java#L189-L204) · [出生位置](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/entity/EntityKineticBullet.java#L217-L224) · [逐刻碰撞](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/entity/EntityKineticBullet.java#L294-L330)
- **第一人称曳光。** `GunItemRendererWrapper` 沿枪口节点的模型变换取位置，补偿手部与世界的视野角差异。弹体的渲染器首次绘制本机第一人称曳光时缓存该偏移和相机朝向，随后按弹体离眼睛的距离衰减偏移，50 格时归零。服务器弹体的位置与碰撞继续沿自己的轨迹计算。 [枪口位置与投影补偿](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/client/renderer/item/GunItemRendererWrapper.java#L283-L305) · [曳光偏移](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/client/renderer/entity/EntityBulletRenderer.java#L76-L128)
- **第三人称枪口。** 客户端从动画后的枪口节点取得矩阵，再转换到世界空间交给枪口粒子。上面的第一人称曳光偏移仅应用于本机玩家第一视角。 [第三人称枪口矩阵](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/client/renderer/item/GunItemRendererWrapper.java#L385-L413) · [粒子锚点](https://github.com/MCModderAnchor/TACZ/blob/bb7ab95aa9d1b5822a55abe15e928b5465fc568c/src/main/java/com/tacz/guns/client/particle/ThirdPersonMuzzleParticleManager.java#L78-L125)

### MrCrayfish’s Gun Mod

`1.19.X` 分支的 `ProjectileEntity` 也以射手的位置插值加眼高作为弹体起点。首尾位置的碰撞在服务器计算。枪口火光在客户端根据武器模型的原点和火光位置绘制，左右手与第一、第三人称均有对应的显示路径。 [弹体与碰撞](https://github.com/MrCrayfish/MrCrayfishGunMod/blob/1.19.X/src/main/java/com/mrcrayfish/guns/entity/ProjectileEntity.java#L101-L125) · [枪口火光](https://github.com/MrCrayfish/MrCrayfishGunMod/blob/1.19.X/src/main/java/com/mrcrayfish/guns/client/handler/GunRenderingHandler.java#L664-L688)

## 建议用于权杖的方案

1. **服务端先选瞄点。** 从玩家视点沿注视方向找射程内最近的可命中生物或挡光方块，瞄空时用视线的射程端点。选点使用现有的透射和碰撞规则。把近处生物也用于选点，可以避免光束从偏置的杖头射向远墙时错过准星下的生物。
2. **从杖头走实际光路。** 用玩家位置、眼高、俯仰、偏航和当前持杖手确定一个权威出光点。用从出光点朝瞄点的方向做第二次碰撞，光束的 16 格或 32 格上限从出光点计算。生物用于确定方向；可穿过的生物后方仍继续判定。若视线能看见目标、杖头一侧却有柱子，光束就在柱子上截断。先检查角色到出光点的短段，避免出光点落入实心部分或移到薄墙另一侧。瞄点已在出光点后面时也按贴脸遮挡处理，避免倒射。同步并绘制这次判定的起止点。
3. **两套施法姿势对齐同一个出光点。** 第一人称把杖头放到准星旁略偏下并向前伸，左手时镜像。世界光束与第一人称持物使用不同投影，需让出光点和模型节点在屏幕上重合。26.3 的 `GameRenderer.render3dHud` 使用独立的 `hudFov`，第一人称持物变换入口是 `FirstPersonHandsAndItemsRenderer.submitArmWithItem`。第三人称由 `AvatarRenderer.getArmPose` 选择手臂姿势，持物在 `ItemInHandLayer.submitArmWithItem` 以手为锚点提交。让施法动作把模型节点移到相同的世界位置，沿用玩家的瞄准方向。权杖模型已有 `block_socket` 定位点，可以从它定义独立的出光点。 [杖体源模型](../../models/sceptre/sceptre.bbmodel#L1612)

原型优先比较近距离与远距离准星命中、墙角单侧遮挡、半砖缝及贴脸实心块，再检查不同视野角、左右手和第三人称观察者所见的杖头衔接。以上为后续设计，尚未在权杖中实现或实测。
