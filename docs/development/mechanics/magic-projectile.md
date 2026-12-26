# 魔法弹射物

手投和[权杖发射](sceptre.md#发射与冷却)共用 [MagicProjectileItem.launch](../../../src/main/java/sceptre/MagicProjectileItem.java)。手投由物品的 `use` 消耗堆栈并使用物品自身的冷却。权杖构造临时弹射物堆栈，从装填规则读取能力并单独处理冷却。

## 外形、特性与存档

- `sceptre:appearance` 保存外形物品。[AppearanceModel](../../../src/main/java/sceptre/client/AppearanceModel.java)用它绘制物品栏图标。[MagicProjectile](../../../src/main/java/sceptre/MagicProjectile.java) 创建时把外形交给原版投掷物实体，客户端由 `ThrownItemRenderer` 绘制。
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

## 命中与药效

力量通过 `baseDamage` 改变命中伤害，下限为 0。[冲击处理](../../../src/main/java/sceptre/mixin/ProjectileKnockbackMixin.java)在原版实际施加击退时调用 `adjustKnockback`，沿用原版方向、抗性和受击条件。负冲击只削减这次命中引起的速度变化，保留目标原有的运动。

发射时读取 `minecraft:potion_contents` 和 `minecraft:potion_duration_scale`。手投物品的默认倍率为 1/8。服务端在 `hurtServer` 返回成功且目标为生物时，按保存的倍率施加效果。服务端从药水内容取色，客户端根据同步的粒子配置绘制轨迹。[提示处理](../../../src/main/java/sceptre/mixin/ProjectileTooltipMixin.java)保留原版药水说明，缺少药效时隐藏该段。

## 验证要点

用玩家指南中的[外形命令](../../player/items/magic-projectile.md#更换外形)、[特性命令](../../player/mechanics/projectile-traits.md)和[药效命令](../../player/mechanics/projectile-effects.md)分别检查图标、飞行实体和命中结果。对比零级、正负等级和多种特性组合。测初速时站定，测击退时区分目标是否着地、有无击退抗性。改动存档逻辑后，检查重新进入世界时手持物和飞行实体的数据。

[开发文档索引](../README.md)
