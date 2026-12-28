# 权杖装填与能力分配

[权杖](../../player/items/sceptre.md)的装填状态由物品堆栈上的 `sceptre:socket` 保存。[SceptreItem](../../../src/main/java/sceptre/SceptreItem.java) 的 `loadoutFor` 根据装入的物品选择 `Loadout`。能否装填、主手属性、命中药效和使用键能力都从这里查找。

## 注册与获取

[SceptreMod](../../../src/main/java/sceptre/SceptreMod.java) 注册数据组件、物品和实体，通过 Fabric 创造标签页事件把权杖插在重锤后、魔法弹射物插在风弹后。其他模组也能调整同一标签页的顺序。生存模式使用[有序合成配方](../../../src/main/resources/data/sceptre/recipe/sceptre.json)，[解锁进度](../../../src/main/resources/data/sceptre/advancement/recipes/combat/sceptre.json)在玩家获得下界之星时将配方加入配方书。

## 装填、卸下与显示

1. 空杖在主手时，`use` 检查副手物品。服务端用 `ItemStackTemplate` 保存一件物品及其组件，再从副手扣除一件。对不支持的方块返回 `CONSUME`，防止副手继续执行放置操作。箱子等目标的原版交互优先。
2. 客户端从同一组件读取物品提示和[杖头模型](../../../src/main/java/sceptre/client/SocketModel.java)。方块按默认状态绘制，位置和缩放见[权杖模型与握姿](../modelling/sceptre.md)。
3. [换手处理](../../../src/main/java/sceptre/mixin/SwapHandMixin.java)收到交换主副手操作时，调用 `unloadIntoEmptyHand`。只有成功把装填物还原到空手时才取消原版换手，同时停止持续使用。

## 主手属性与近战

[属性处理](../../../src/main/java/sceptre/mixin/SceptreAttributeMixin.java)覆盖 `ItemStack.forEachModifier` 的两个重载，分别影响装备属性和物品提示。`modifiersFor` 只在原修饰符与空杖默认值相同时套用装填规则。配置 `combatAttributes` 时传入面板总值，方法内部会扣除玩家的基础值。

普通近战通过 `hurtEnemy` 施加命中效果。[草方块触碰](../../../src/main/java/sceptre/mixin/HealingTouchMixin.java)在原版接受攻击目标后、创建伤害来源前调用 `tryHealingTouch`，给予生命恢复并取消后续攻击。使用草方块技能时，服务端将模板的物品换为泥土，保留数量和组件补丁。后续查询立即按泥土选取能力。

## 随身工作台

`openCraftingTable` 在服务端打开原版 `CraftingMenu`，客户端沿用工作台界面和配方书。菜单需要通过 `ContainerLevelAccess.create` 提供服务端世界，才能更新合成结果、关闭时清空合成格并处理剩余材料。

菜单只重写 `stillValid`。玩家必须存活，打开界面时的 `ItemStack` 必须仍在任一只手里且仍装着工作台。原版界面内的主副手交换会保留该对象，因此换手能继续合成，换成另一根相同的杖则会关闭界面。验证时在合成格放入材料，分别检查换手、移出双手和正常关闭时材料的去向。

## 发射与冷却

弹射类装填物用实际装入的物品类型设置外形，把特性和命中药效交给[魔法弹射物](magic-projectile.md)。木板类使用 `ProjectileTraits.EMPTY`，沿用基础弹道和伤害。权杖配置的是实际药效时长，发射时将时长倍率设为 1。

发射后，`use` 用权杖和该装填物的 `cooldownTicks` 启动原版冷却。同一玩家的权杖共享倒计时，换杖、换装填物或卸下都保留已启动的冷却。长按由原版客户端重复使用，实际发射间隔还受原版输入节奏影响。持续照射的起止条件见[激光](laser.md)。避雷针、TNT、黑曜石和基岩的共享冷却由[凝神蓄力](focus.md)在成功发动技能时启动。

### 发射动作

弹射类权杖使用成功时返回 `CONSUME`，由[客户端使用处理](../../../src/main/java/sceptre/mixin/client/LaserUseStartMixin.java)跳过原版持物高度重置，立即触发本地动作。[ProjectileCasting](../../../src/main/java/sceptre/client/ProjectileCasting.java) 按渲染帧分别计算举杖进度和每发后坐，通过与激光共用的 [CastingPose](../../../src/main/java/sceptre/client/CastingPose.java) 调整持杖手。另一只手保留原版姿势。

按住使用键时，本地在两发之间维持举杖。服务端用 [ProjectileShotPayload](../../../src/main/java/sceptre/ProjectileShotPayload.java) 通知施法者和追踪者本次发射的手臂与弹射物实体编号。旁观者根据每次发射和冷却估计持杖时间，本地收到通知时不重复播放后坐。魔法弹射物的[杖头出弹](magic-projectile.md#杖头出弹)直接使用初始实体数据，独立于该通知。动画不启动持续使用，也不驱动发射。

### 杖头粒子

[SocketParticles](../../../src/main/java/sceptre/client/SocketParticles.java) 使用手持模型完成举杖、后坐和左右手变换后的装填位置。第一、第三人称共用粒子轨迹，按渲染帧采样。固定每次施法的随机种子，避免不同帧率改变粒子数量或造成闪烁。粒子设置为“少量”时数量减半，设为“最少”时跳过绘制。

每次发射魔法弹射物时，从杖头方块模型的粒子贴图中取样碎屑，向外散开并下落。只用本地或追踪到的发射动作计时，收到本地发射的服务端确认时不重复播放。弹射物实体自身的药效粒子仍随弹道移动。

持续技能复用 [LaserRenderer](../../../src/main/java/sceptre/client/LaserRenderer.java) 收到的施法状态。在手持物绘制时从原版粒子图集取样，按杖头的位置和缩放绘制朝向相机的粒子。激光只有在发射时才生成粒子，受阻变暗时停止。红石粉的红色通道取两个独立随机数分别映射到 [0.8, 1] 和 [0.6, 1] 后的乘积。[凝神蓄力](focus.md#杖头粒子)按外圈收缩进度调整粒子，自己使用本地预测值，旁观者使用同步值。

草方块自疗成功后，服务端通过 [GrassUsePayload](../../../src/main/java/sceptre/GrassUsePayload.java) 同步施法者和持杖侧。[HealingParticles](../../../src/main/java/sceptre/client/HealingParticles.java) 随原版使用动作短暂显示绿色星点。装入泥土或从其他物品换到泥土杖不会触发自疗反馈。施法通知统一经 [SceptreMod.sendToViewers](../../../src/main/java/sceptre/SceptreMod.java) 发送给支持对应消息的施法者和追踪者。

## 新增装填物与验证

- 在 `loadoutFor` 中匹配物品或方块标签。单个方块有独立能力时，把它放在可能覆盖它的标签判断之前。检查 `use` 的分支，当前普通装填物默认发射弹射物。
- 按[玩家指南的主题划分](../documentation.md#玩家指南的主题划分)更新首页、[装填物图鉴](../../player/blocks/README.md)和详情，核对提示与实际近战属性。测试可装填与不可装填的方块、另一只手被占用时的换手，以及改名方块重进存档后卸下的名称和数量。
- 发射后立即换杖或卸下，检查冷却遮罩。涉及转化时，再核对转化后的面板、技能和卸下物品。

[开发文档索引](../README.md)
