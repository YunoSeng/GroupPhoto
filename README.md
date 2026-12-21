# 合影 · GroupPhoto

Minecraft Forge 1.7.10 的客户端摄影模组。按 F4 把镜头移到队伍前面，转身对准自己和队友。按住 `~` 向下滚动可以把更多人收进画面，按 F7 拍照。再次按 F4 回到人物视角。

[下载最新版本](https://github.com/YunoSeng/GroupPhoto/releases/latest) · [反馈问题](https://github.com/YunoSeng/GroupPhoto/issues)

## 安装

使用 Java 8 和 Forge 10.13.4.1614。将 Release 里的 `groupphoto-*.jar` 放入客户端实例的 `mods` 文件夹，升级时移走旧版 JAR。服务器无需安装。联机前请确认服务器允许使用自由相机。

| 默认操作 | 效果 |
| --- | --- |
| 按住 `~`，滚动滚轮 | 向上放大，向下拉远。松开恢复视野。 |
| F4 | 进入或退出自由相机。用鼠标转向，移动键平移，跳跃和潜行键升降，疾跑键加速。 |
| F7 | 将 PNG 保存到当前游戏实例的 `screenshots` 目录。 |

在「选项 → 控制 → 合影」里改键。在「Mods → 合影 → Config」里调整缩放和截图参数，配置保存在 `config/groupphoto.cfg`。

## 拍照须知

- 截图默认隐藏快捷栏和计分板，保留玩家名字。想隐藏名字，请开启 `screenshot.hideNameTags`。
- 默认宽、高各为窗口的 4 倍。以 1920 × 1080 为例，目标为 7680 × 4320。最终尺寸受显卡、可用 Java 堆和配置上限影响。禁用帧缓冲时按窗口大小保存。
- 上一张 PNG 写入期间再次按 F7 会收到提示。若拍照停顿明显，可以把 `screenshot.scale` 调到 2。
- 自由相机会接管移动输入并屏蔽攻击和使用。人物仍在世界中，会受重力、受击和服务器传送影响。请先站稳，再移动镜头。

## 从源码构建

将 `JAVA_HOME` 指向完整的 JDK 8，在项目根目录运行以下命令。

```powershell
.\gradlew.bat --no-daemon build
```

Linux 和 macOS 下使用 `./gradlew --no-daemon build`。首次构建需联网获取 Gradle、Forge 和 Minecraft 依赖。构建会执行单元测试与重混淆，校验通过的安装包位于 `build/release/`。开发客户端使用 `runClient` 任务，工作目录是 `eclipse/`。运行开发客户端会重建 `build/libs/` 内的文件，发布时请使用 `build/release/` 下的成品。

## 许可

本项目原创代码采用 [MIT 许可证](LICENSE)，作者为 Yuno。Gradle Wrapper 由 Gradle 项目提供，遵循 [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0)。Minecraft、Forge 以及其他依赖各自适用其许可。
