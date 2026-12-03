# Minecraft 26.3 的手持弹射物初速与散布

核对目标版本游戏 JAR 的 `SnowballItem.use`、`Projectile.shootFromRotation`、`Projectile.getMovementToShoot` 和 `RandomSource.triangle`，以及 Mod 的 [MagicProjectileItem.use](../../src/main/java/sceptre/MagicProjectileItem.java)。两种物品传给原版投掷入口的俯仰偏移、速度和散布参数依次为 0、1.5、1。

原版先把瞄准方向归一化，在 X、Y、Z 三个分量上独立加上三角分布偏移，再把整个向量乘以速度。每轴方向偏移为 `0.0172275 × 散布参数 × (U₁ − U₂)`，其中两个随机数独立且均匀分布于 [0, 1)。在本版本的默认参数下，每轴初速度偏移的绝对值小于 0.02584125 格/游戏刻。中间值出现概率高，扰动后不会再次归一化，因此实际初速的大小也会略有变化。

最后叠加投掷者的水平速度，离地时也叠加其竖直速度。以上数值描述刚抛出的一刻，后续飞行由雪球共用的运动逻辑处理。
