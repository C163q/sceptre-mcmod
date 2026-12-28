# 魔法弹射物

手投和[权杖发射](sceptre.md#发射与冷却)共用 [MagicProjectileItem.launch](../../../src/main/java/sceptre/MagicProjectileItem.java)。手投由物品的 `use` 消耗堆栈并使用物品自身的冷却。权杖构造临时弹射物堆栈，从装填规则读取能力并单独处理冷却。

## 外形、特性与存档

- `sceptre:appearance` 保存外形物品。[AppearanceModel](../../../src/main/java/sceptre/client/AppearanceModel.java)用它绘制物品栏图标。[MagicProjectile](../../../src/main/java/sceptre/MagicProjectile.java) 创建时把外形交给原版投掷物实体，客户端由继承原版 `ThrownItemRenderer` 的 [ProjectileRenderer](../../../src/main/java/sceptre/client/ProjectileRenderer.java) 绘制。
- `sceptre:traits` 保存特性等级。投出时实体读取特性快照，并单独保存特性、药效和时长倍率。重新加载实体时还要根据药效恢复粒子。
- 新增特性时，在 [ProjectileTraits.Trait](../../../src/main/java/sceptre/ProjectileTraits.java) 定义序列化名称和正等级是否有利，补齐[语言资源](../../../src/main/resources/assets/sceptre/lang/)。缺省等级按 0 处理，零级提示省略。已有存档和命令依赖序列化名称。

## 初速与散布

`ProjectileTraits` 计算传给原版投掷入口的参数。动力等级记为 L，精准等级记为 P。

| 参数 | 计算方式 |
| --- | --- |
| 基础初速（格/游戏刻） | `5 / (1 + (7/3)^(1 − L/5))` |
| 散布系数，P ≥ 0 | `2^(−P/5)` |
| 散布系数，P < 0 | `1 + 55 × (1 − exp(P/64))` |

原版 `Projectile.getMovementToShoot` 按轴加入三角分布偏移，再乘以初速。负精准时，弹射物先用单位速度取样，将偏移后的方向归一化再乘以动力初速，避免大幅散布改变速度大小。`shootFromRotation` 最后叠加投掷者的水平速度，离地时还叠加竖直速度。

## 杖头出弹

[权杖](../../../src/main/java/sceptre/SceptreItem.java)在创建弹射物时传入实际持杖侧。服务端在实体加入世界前设置 `MagicProjectile.LAUNCH_ARM`，手投时保持默认空值。发射者由原版投掷物生成包提供。持杖侧只在起飞时有效，服务端在实体第一刻清除，不写入存档，避免中途进入追踪范围时重播。

在 26.3 中，`ServerEntity.addPairing` 将生成包和初始实体数据放进同一个 `ClientboundBundlePacket`。客户端先加载实体，再应用同步数据。[ProjectileRenderer](../../../src/main/java/sceptre/client/ProjectileRenderer.java) 在 `ENTITY_LOAD` 中注册一次性回调，等 `onSyncedDataUpdated` 收到持杖侧时，在实体第 0 刻读取对应手上一帧的杖头位置。[施法动作通知](sceptre.md#发射动作)可以晚到，不参与偏移计算。

第一人称要把持物投影中的装填方块中心换回世界空间，第三人称直接使用手中模型的变换。客户端在飞行前 2 游戏刻逐帧消除显示偏移，并校正飞行物模型自身的中心偏移。药效粒子也从偏移后的弹射物附近产生。

服务端仍从原版投掷位置生成实体。客户端检查眼睛到杖头的遮挡和装填方块所占空间，并沿初速度估计前 2 游戏刻内的碰撞。如果预计会立即命中、杖头或出弹路径被挡，或找不到对应的杖头，就保留原版显示。这里按弹射物碰撞检查，普通玻璃也会挡住弹射物。手投不发送权杖发射通知，沿用原版显示。

## 命中与药效

力量通过 `baseDamage` 改变命中伤害，下限为 0。[冲击处理](../../../src/main/java/sceptre/mixin/ProjectileKnockbackMixin.java)在原版实际施加击退时调用 `adjustKnockback`，沿用原版方向、抗性和受击条件。负冲击只削减这次命中引起的速度变化，保留目标原有的运动。

发射时读取 `minecraft:potion_contents` 和 `minecraft:potion_duration_scale`。手投物品的默认倍率为 1/8。服务端在 `hurtServer` 返回成功且目标为生物时，按保存的倍率施加效果。服务端从药水内容取色，客户端根据同步的粒子配置绘制轨迹。[提示处理](../../../src/main/java/sceptre/mixin/ProjectileTooltipMixin.java)保留原版药水说明，缺少药效时隐藏该段。

## 验证要点

用玩家指南中的[外形命令](../../player/items/magic-projectile.md#更换外形)、[特性命令](../../player/mechanics/projectile-traits.md)和[药效命令](../../player/mechanics/projectile-effects.md)分别检查图标、飞行实体和命中结果。对比零级、正负等级和多种特性组合。测初速时站定，测击退时区分目标是否着地、有无击退抗性。改动存档逻辑后，检查重新进入世界时手持物和飞行实体的数据。

分别点按石头权杖和长按泥土权杖，检查起手、连发后坐和松手回位。在不同视野角下对照左右手和第三人称，检查弹射物离开杖头、药效粒子和接近目标时的显示。用贴脸生物、贴墙和手投作对照，核对命中与实体真实位置。

[开发文档索引](../README.md)
