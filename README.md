# 合影 · GroupPhoto

Minecraft Forge 1.7.10 的纯客户端摄影模组。按 F4 可以把镜头与角色分离，并调整到合适位置。按住 `~` +滚动鼠标滚轮可以缩放画面，按 F7 拍照。

[下载最新版本](https://github.com/YunoSeng/GroupPhoto/releases/latest) · [反馈问题](https://github.com/YunoSeng/GroupPhoto/issues)

| 默认操作 | 效果 |
| --- | --- |
| 按住 `~`，滚动滚轮 | 向上放大，向下拉远。松开恢复视野。 |
| F4 | 进入或退出自由相机。用鼠标转向，移动键平移，跳跃和潜行键升降，疾跑键加速。 |
| F7 | 将高清 PNG 保存到当前游戏实例的 `screenshots` 目录。 |

在游戏内设置「选项 → 控制 → 合影」可改热键。在「Mods → 合影 → Config」里调整缩放和截图参数，配置保存在 `config/groupphoto.cfg`。

## 拍照须知

- 截图默认隐藏快捷栏和计分板，保留玩家名字。想隐藏名字，请开启 `screenshot.hideNameTags`。
- 默认宽、高各为窗口的 4 倍。以 1920 × 1080 为例，目标为 7680 × 4320。最终尺寸受显卡、可用 Java 堆和配置上限影响。禁用帧缓冲时按窗口大小保存。
- 上一张 PNG 写入期间再次按 F7 会收到提示。若拍照停顿明显，可以把 `screenshot.scale` 调到 2。
- 自由相机会接管移动输入并屏蔽攻击和使用。人物仍在世界中，会受重力、受击和服务器传送影响。请先站稳，再移动镜头。

## 许可

本项目原创代码采用 [MIT 许可证](LICENSE)，作者为 Yuno。Gradle Wrapper 由 Gradle 项目提供，遵循 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)。Minecraft、Forge 以及其他依赖各自适用其许可。
