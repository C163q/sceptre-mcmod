# 本地多人实机验证

[运行器](../../tools/multiplayer/run.py)启动独立 Fabric 服务端、施法者 Caster 和旁观者 Viewer。三端加载同一次构建的权杖 JAR 和 Fabric API。两个客户端另加载[测试模块](../../tools/multiplayer/java/)，通过原版物品使用入口触发施法，记录客户端渲染状态并截图。测试代码位于正式 Mod 源码目录之外。

## 准备

- 按[工程环境与构建](setup.md)构建 Mod。运行器使用 POSIX 进程组管理三个游戏进程，已在 Linux 验证。需要 JDK、Python 3.11 及以上版本、已解析的 Fabric 客户端版本 JSON、同名客户端 JAR、客户端资源和依赖库。默认从 Gradle 用户目录的 Loom 缓存读取 26.3 的 `minecraft-extracted_server.jar`，从实例的 `mods/` 读取 Fabric API。其他路径用 `--server`、`--api` 和 `--mod` 指定。
- 启动独立服务端前阅读 [Minecraft EULA](https://aka.ms/MinecraftEULA)。同意后在本机创建 `.tmp/multiplayer/` 目录，在其中的 `eula.txt` 写一行 `eula=true`。运行器只读取已有确认。此文件和测试存档不提交。
- 服务端只绑定 `127.0.0.1` 的临时端口，白名单只列出两个离线测试身份。在可信的本机环境运行，避免端口转发。测试不使用个人账号、存档和客户端设置。

## 运行

下面以 Linux 上由 HMCL 安装的 Fabric 实例为例。在仓库根目录执行，按本机安装位置替换路径。

```sh
./gradlew build
python3 tools/multiplayer/run.py "$HOME/.config/hmcl/.minecraft/versions/26.3-Sceptre/26.3-Sceptre.json" --virtual
```

`--virtual` 使用 `dbus-run-session` 和 `kwin_wayland` 分别创建两个虚拟桌面。省略它会在当前图形会话中打开两个游戏窗口。运行期间不要操作测试窗口。

运行器先打印 `.tmp/multiplayer/run-*/` 路径。每次使用新世界。成功时打印 `PASS` 并写入 `passed`。失败时根据报错的阶段查阅 `server/`、`Caster/` 和 `Viewer/` 下的 `console.log`。客户端目录的 `frames.jsonl` 按渲染帧记录，`tick` 是本地世界时间，`beam` 是实际绘制光束对应的服务端使用刻数。检查两端同名截图时允许网络和渲染产生时间差。

## 场景与验收

[场景脚本](../../tools/multiplayer/scenarios.py)用服务端控制台准备平地、目标墙和后续场景的装备。第一根权杖由 Caster 用副手中的信标实际装入，卸下发送原版换手动作。施法调用客户端的 `startUseItem`，持续使用和松手由使用键状态控制。

- 两端都应显示主手信标激光、星点与副手红石激光、红石粉。分别在眼睛与杖头之间、杖头前方近处放置方块，两端均应停火、停止发射粒子并压暗装填物。后一种情况下旁观者能看清杖头，用于截图。移除方块后恢复发射。
- 石头发射魔法弹射物时检查碎屑与实体，TNT 分别验证提前松手和蓄满发射。双方应看到相同编号的实体沿瞄准方向前进。引雷时检查短光束和放电是否同帧出现。
- 保持信标施法，让 Viewer 离开追踪范围再返回，并断开连接重新进服。两次都应恢复光束、施法动作和星点。Caster 切换到空槽后，双方的施法动作和光束都应消失。

在命令末尾加 `--delay-ms 75` 可让两个客户端经本机转发，分别为上行和下行增加约 75 毫秒固定延迟。重新执行同一套场景。转发只作用于测试连接，不改变系统网络设置，不模拟丢包和抖动。

[报告脚本](../../tools/multiplayer/report.py)核对记录中的施法姿态、光束服务端样本、实体编号和位置变化。成功后在本次运行目录打开 `index.html`，左右对照施法者与旁观者的画面。按事件配对的截图可能落在不同的使用刻。记录中的 `fx` 表示提交给渲染器的粒子效果，`start` 和 `end` 是所绘光束对应的服务端坐标。杖头对齐、手臂穿模、视野遮挡和画面连贯性仍需目视检查。
