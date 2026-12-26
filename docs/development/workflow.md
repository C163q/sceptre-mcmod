# 开发流程

开始任务时查看 `git status --short --branch`，识别已有改动。根据本次任务从[开发文档索引](README.md)查阅相关实现和验证方法。

## 从任务到提交

1. **确定验收条件**　把需求转成可观察的结果。涉及 Minecraft 或 Fabric 接口时，查阅[调研目录](../research/)中已有的相关记录，并对照目标版本的资源、类或官方接口核实。
2. **划分阶段**　可以一次验证的小改动直接完成。大型改动从 `main` 创建任务分支，按可独立验证的结果分阶段实现和提交。Superpowers 可按需使用。需要单独记录规格或计划时，存放位置见[文档入口](../README.md)。
3. **同步文档**　每个阶段提交前，核对受影响的持续维护文档。玩家可见的操作、数值和命令写入[玩家指南](../player/guide.md)，实现约定、资源位置和开发步骤写入对应的[开发指南](README.md)。按[文档规范](documentation.md)检查入口与引用。
4. **验证并提交**　按下表选择相关检查，按路径暂存本次改动，检查 `git diff --cached` 和 `git diff --cached --check` 后自行提交。提交标题和正文均使用英文，标题遵循 Conventional Commits，例如 `feat(item): support loading blocks`、`fix(render): correct the offhand sceptre orientation` 或 `docs: update model export instructions`。
5. **收尾与集成**　按[文档的生命周期](documentation.md#文档的生命周期)归档已结束的阶段性文档并提交相关变更。任务分支上的各阶段通过验证后，自行合并到 `main`。在合并结果上复核整体验收条件。用 `git branch --merged main` 确认任务分支已并入，再用 `git branch -d <分支名>` 删除已用完的本地分支。交付时说明实际检查的结果、提交和仍待验证的部分。

## 选择与改动相符的验证

| 改动 | 验证方法与通过条件 |
| --- | --- |
| 文档或目录 | 从文档入口沿相对链接找到目标。对照实际文件或命令核实说明。改动本机配置约定时，用 `git check-ignore -v docs/local.md .tmp/probe` 确认忽略规则。 |
| 杖体或贴图 | 按[模型检查步骤](modelling/sceptre.md#检查效果)核对导出资源、装填位置和左右手展示。 |
| 游戏代码或打包资源 | [构建并试用](setup.md)，确认产出的 JAR 含本次变更，在目标版本的开发实例或独立测试存档中通过玩家实际入口验证。物品注册检查能否取得物品，渲染改动检查物品栏与手持视图；涉及装入、取出或持久化时，实际操作并重新进入世界核对状态。记录测试版本、操作和结果。 |
