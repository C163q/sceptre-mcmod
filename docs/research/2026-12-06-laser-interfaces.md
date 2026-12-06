# Minecraft 26.3 的光束相关接口

核对 Minecraft 26.3 游戏 JAR 和 Fabric API 0.167.0+26.3。

- `BlockGetter.clip(ClipContext)` 使用 `ClipContext.getBlockShape` 返回的 `VoxelShape` 求交。先按 `COLLIDER` 获取当前状态的碰撞形状，再给允许透射的玻璃返回空形状。使用 `Fluid.NONE` 跳过流体求交。
- `LivingEntity.startUsingItem` 同步使用中的手和物品。激活期间原版调用 `ItemStack.onUseTick`，松开使用键会同步释放。卸下方块仍通过权杖既有的换手处理停止使用。
- `LivingEntity.hurtServer` 成功受伤后将 `damageCooldownTime` 设为 20。剩余冷却大于 10 时，同等或较弱的普通伤害被忽略，较强的普通伤害只应用差额。光束可每刻尝试伤害，保持这种共享的受伤保护。
- `BaseFireBlock.fireIgnite` 在负计时期间每次接触增加 1 刻；计时非负时，服务端玩家每次接触增加随机的 1～2 刻。该方法点燃时还会把计时补足到 160 刻。激光自行设置 40 刻的点燃下限并应用玩家的正计时增长率。`Entity.baseTick` 自行递减剩余火焰；`Entity.save` 把该值保存为有符号短整数。
- Fabric API 提供 `LevelExtractionEvents.END_EXTRACTION` 和 `LevelRenderEvents.COLLECT_SUBMITS`，后者能向原版 `SubmitNodeCollector` 提交自定义四边形。光束可以沿用原版信标半透明材质的发光与深度行为。自定义渲染管线的直接绘制另见[世界渲染文档](https://docs.fabricmc.net/develop/rendering/world)。
