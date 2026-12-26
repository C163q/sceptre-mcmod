# 弹射物药水效果

[魔法弹射物](../items/magic-projectile.md)默认没有药效。带药效的弹射物在飞行时留下彩色粒子，成功命中生物时施加效果。粒子颜色与相同药效的药水箭一致，多种效果可以混色。药效可以与力量、冲击等[特性](projectile-traits.md)同时使用。

[泥土类方块](../blocks/dirt.md)装入权杖后，发射的泥土弹自带缓慢效果。

## 查看药效

物品提示沿用药水箭的等级、时长、文字颜色和属性说明。例如，“迅捷 II（00:11）”下方会显示“当生效后：”和“+40% 速度”。瞬间治疗只列出效果名称。没有药效时省略这一段。

## 添加药效

在允许命令的世界里，下面两条命令分别给出带“迅捷 II”和“瞬间治疗”的弹射物。

```mcfunction
/give @s sceptre:magic_projectile[minecraft:potion_contents={potion:"minecraft:strong_swiftness"}]
/give @s sceptre:magic_projectile[minecraft:potion_contents={potion:"minecraft:healing"}]
```

## 调整时长

手投弹射物的药效持续时间默认与药水箭相同，为原药水时长的八分之一。上例的“迅捷 II”持续约11秒。

可以用 `minecraft:potion_duration_scale` 调整时长倍率。下面的命令把两种效果的时长都设为原来的一半，命中时给予1分30秒的迅捷和10秒的缓慢 II。

```mcfunction
/give @s sceptre:magic_projectile[minecraft:potion_contents={potion:"minecraft:swiftness",custom_effects:[{id:"minecraft:slowness",amplifier:1,duration:400}]},minecraft:potion_duration_scale=0.5]
```

[返回玩家指南](../guide.md)
