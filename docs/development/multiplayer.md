# 本地多人实机验证

[运行器](../../tools/multiplayer/run.py)启动独立 Fabric 服务端、施法者 Caster 和旁观者 Viewer。三端加载同一次构建的权杖 JAR 和 Fabric API。两个客户端另加载[测试模块](../../tools/multiplayer/java/)，通过原版物品使用入口触发施法，记录客户端渲染状态并截图。测试代码位于正式 Mod 源码目录之外。

## 准备

- 按[工程环境与构建](setup.md)构建 Mod。需要 JDK、Python 3.11 及以上版本、已解析的 Fabric 客户端版本 JSON、同名客户端 JAR、客户端资源和依赖库。默认从 Gradle 用户目录的 Loom 缓存读取 26.3 的 `minecraft-extracted_server.jar`，从实例的 `mods/` 读取 Fabric API。其他路径用 `--server`、`--api` 和 `--mod` 指定。
- 启动独立服务端前阅读 [Minecraft EULA](https://aka.ms/MinecraftEULA)。同意后在本机的 `.tmp/multiplayer/eula.txt` 写一行 `eula=true`。运行器只读取已有确认。此文件和测试存档不提交。
- 服务端只绑定 `127.0.0.1` 的临时端口，使用两个离线测试身份。在可信的本机环境运行，避免端口转发。测试不使用个人账号、存档和客户端设置。

## 运行

下面以 Linux 上由 HMCL 安装的 Fabric 实例为例。在仓库根目录执行，按本机安装位置替换路径。

```sh
./gradlew build
python3 tools/multiplayer/run.py "$HOME/.config/hmcl/.minecraft/versions/26.3-Sceptre/26.3-Sceptre.json" --virtual
```

`--virtual` 使用 `dbus-run-session` 和 `kwin_wayland` 分别创建两个虚拟桌面。省略它会在当前图形会话中打开两个游戏窗口。运行期间不要操作测试窗口。

运行器先打印 `.tmp/multiplayer/run-*/` 路径。每次使用新世界。成功时打印 `PASS` 并写入 `passed`。失败时根据报错的阶段查阅 `server/`、`Caster/` 和 `Viewer/` 下的 `console.log`。客户端目录的 `frames.jsonl` 按渲染帧记录，`tick` 是本地世界时间，`beam` 是实际绘制光束对应的服务端使用刻数。检查两端同名截图时允许网络和渲染产生时间差。
