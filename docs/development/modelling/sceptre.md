# 权杖模型与握姿

## 模型与贴图

在 Blockbench 中打开[权杖源模型](../../../models/sceptre/sceptre.bbmodel)，修改造型或展示变换后，保存源模型并将 Java 版模型导出到[杖体模型](../../../src/main/resources/assets/sceptre/models/item/sceptre.json)。[构建脚本](../../../build.gradle)将源模型旁的 [sceptre.png](../../../models/sceptre/sceptre.png) 打包到 `assets/sceptre/textures/item/`，游戏模型通过 `sceptre:item/sceptre` 引用这张贴图。

[物品定义](../../../src/main/resources/assets/sceptre/items/sceptre.json)将杖体和动态装填物组合显示。源模型的 `block_socket` 分组标记装填物中心 `(8, 19, 8)`，预留空间的边长为 6 个模型单位。客户端的 [SocketModel](../../../src/main/java/sceptre/client/SocketModel.java) 将方块默认状态的模型放在这个位置，沿用杖体的展示变换。

调整杖头开口时，一并核对 `SocketModel.bake` 的缩放与平移、[LaserAim](../../../src/main/java/sceptre/LaserAim.java) 的 `SOCKET_Y` 和 [LaserStaffPose](../../../src/main/java/sceptre/client/LaserStaffPose.java) 的侧梁避让。游戏中的装填位置和出光点由这些代码计算。

## 调整第三人称休闲握姿

以握点为原点，+X 沿手臂从肩指向手，+Y 垂直于手臂表面并指向铁剑剑尖所在的一侧，+Z 从身体指向持杖手外侧。坐标随手臂运动。右手持杖时这三个方向构成右手系，左手持杖时按身体左右镜像。

在仓库根目录用 Python 3 运行[握姿调整脚本](../../../tools/set_grip.py)，同时更新 Blockbench 源模型和游戏模型。当前姿态可以用下面的命令重现。

```sh
python3 tools/set_grip.py --tilt 30 --twist 15 --shift-x 1
```

- `--tilt` 是杖柄在 xOy 平面内从 +Y 向 −X 的倾角。设为 0 时杖柄指向 +Y，正值让杖头偏向肩，负值让它偏向手指。
- `--twist` 是杖头绕杖柄的转角。设为 0 时，弯框的侧梁在 +Z 一侧。正值使侧梁从外侧转向 −X，负值转向 +X。改变这个角度时握点与杖柄方向固定。
- `--shift-x` 以掌心为零点，沿手臂的 X 轴平移整根杖。正值移向指尖，负值移向肩。单位是模型单位（1/16 格），可用小数。省略时取 0。

两个角度都要传入，范围为 −180° 到 180°。试姿态时可先固定一个参数，只把另一个改动 5°。

## 检查效果

在 Blockbench 中旋转空杖，检查杖头开口、金箍和贴图。[重新构建并试用](../setup.md)后，从侧面看杖柄倾角，从前方看弯框朝向。换手检查镜像，再装入原木，核对物品栏和两种持杖视角下方块的侧面、端面和居中位置。

持续施法时的握姿与出光点对齐见[施法姿势与显示](../mechanics/laser.md#施法姿势与显示)。
