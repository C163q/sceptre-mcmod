# 玩家指南拆分实施计划

> 当前状态：已完成 3/3 项。13 个玩家页面均可从首页到达，图鉴和详情的 6 组面板一致，6 条命令与迁移前逐字相同。无遗留事项。

按[设计规格](../specs/2026-12-26-player-handbook.md)迁移现有 Markdown，使用相对链接和[玩家可见文本规范](../../development/user-facing-text.md)。以提交 `0dde37b` 的指南为迁移基线。

- [x] 在 `docs/player/` 将 `guide.md` 改为首页，建立 `items/{sceptre,magic-projectile}.md`、`blocks/README.md`、`blocks/{stone,logs,dirt,grass-block,beacon,redstone-block}.md` 和 `mechanics/{laser,projectile-traits,projectile-effects}.md`。对照物品与光束实现检查面板、技能、冷却、转化和停火条件。
- [x] 在 `docs/README.md`、`docs/development/documentation.md` 与 `docs/development/workflow.md` 说明入口和更新位置。核对图鉴与详情的数据、方块与机制的双向链接以及草方块到泥土的路径。
- [x] 从首页遍历 13 个玩家页面，检查相对链接及标题锚点。用 `git show 0dde37b:docs/player/guide.md` 比对全部 6 条命令，确认无遗漏或重复。检查暂存差异并提交。
