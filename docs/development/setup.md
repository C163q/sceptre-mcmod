# 工程环境、构建与试用

## 运行环境

项目面向 Minecraft Java 版 26.3，使用 Fabric Loader 0.20.1 和 Fabric API 0.167.0+26.3。用支持 Java 25 编译目标的 JDK 构建，游戏运行环境需要 Java 25 或更高版本。构建依赖及 Fabric Loom 版本见 [build.gradle](../../build.gradle)，游戏加载时检查的依赖条件见 [fabric.mod.json](../../src/main/resources/fabric.mod.json)。

## 构建

在仓库根目录运行随项目提供的 Gradle Wrapper。首次构建需要联网下载 Gradle 和依赖。

在 Linux 或 macOS 的终端中运行

```sh
./gradlew build
```

在 Windows 命令提示符中运行

```bat
gradlew.bat build
```

构建成功后，在 `build/libs/` 中找到 `sceptre-<版本>.jar`。检查打包问题时，确认 JAR 根目录有 `fabric.mod.json`，再按改动核对其中的类、模型、贴图或数据文件。

## 在游戏中试用

1. 确认测试实例的游戏版本、Fabric Loader 版本和实际游戏目录。工作区有 `docs/local.md` 时可查阅其中的本机记录，也可以从启动器或开发环境的运行配置确认。
2. 将本次构建的 Mod JAR 和对应版本的 Fabric API 放入该实例的 `mods/` 目录。更新已有实例时，替换旧版权杖 JAR，重新启动游戏。
3. 进入允许命令的测试存档，执行 `/give @s sceptre:sceptre`。简体中文下物品名为“权杖”。选中权杖，切换第一、第三人称检查握持效果。
4. 按[玩家指南](../player/guide.md)操作本次改动的功能，对照[开发流程的验证要求](workflow.md#选择与改动相符的验证)记录结果。
