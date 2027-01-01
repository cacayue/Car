# 花路 Car · 50 关离线试玩

点整列让队首驶入最靠左的空车位。汽车只接同色、从外部能接触到的格子，单车坐满就离开，箭头双车一起停靠、两辆都满才一起离开。50 关全部五列五位，每列开局至少四辆，最后三辆到队首才揭开迷雾。首关紫顶小屋，横屏左棋盘右车队，竖屏上棋盘下车队。玩法以[规则 v4](docs/02-rules.md)为准，另见[开发手册](docs/README.md)与[协作规则](AGENTS.md)。

## 0.9 · Android 8.0 及以上

当前提供五章共 50 关的候选源码。同一安装包在支持 Vulkan 1.1 时尝试原生精灵层，失败后使用 Canvas。首页可分别选择画质和刷新率。真机操作与高刷性能尚未验收，本次试玩也未达到正式版的万关要求。见[内容 v11 手机路线](docs/routes-v11.md)；[旧版独立验收记录](artifacts/v09/bdd.md)针对内容 v5。

通关需要五位，但不必每关开场先停四辆。五章各十关，按 01–50 顺序解锁，每关固定一套车队。每章按以下节奏展开：第 1–2 关留位开路；第 3–4 关可以从两列开局，混走则会堵车；第 5–7 关连续拆开外沿与内层；第 8–10 关先看哪一片花瓣能让车坐满，再决定最后一位给谁。选关五星只表示最少需要五个车位。

## 从源码构建

安装 JDK 17、Gradle 8.14.3 、Android SDK 36、NDK 27.1.12297006 和 CMake 3.22.1，设置 JAVA_HOME 和 ANDROID_HOME。首次构建需要联网获取依赖。在仓库根目录执行：

```sh
gradle :generator:installDist :app:assembleDebug
```

统一安装包位于 `app/build/outputs/apk/debug/app-debug.apk`，沿用包名 com.cacayue.car。打包前检查 50 关准入。

## 关卡工厂

执行上述 installDist 后，在根目录运行：

```sh
generator/preview factory plan 2 1 128 | generator/preview factory build | generator/preview factory replay
```

[设计与批量生产](designs/README.md)使用独立的 v6 候选格式。候选不能直接覆盖手机 v11 包；手机内容仍由下方生成与准入命令处理。

## 作者预览

完成 installDist 后，在仓库根目录运行：

```sh
sh generator/preview difficulty
for scene in B01 B02 B03 B04; do sh generator/preview "$scene"; done
sh generator/preview 1 1 2 3 4 1
sh generator/preview admit
```

[作者场景](features/rules.feature)的默认路径如下。也可用关号或场景号后接空格分隔的列号替换路径。列、车位、行列坐标和列内车号均从 **0** 起；手机显示从 1 起。预览逐步打印入场、接格、离场及稳定局面，无效输入不记步。

|入口|列号|观察点|
|---|---|---|
|B01|0|斜角不通，蓝余 1，红 21|
|B02|0 1 2 0 3|先到的 1 号位蓝车接走 (1,1)|
|B03|0 0|红 (0,0)、红 (0,1)、蓝 (1,1)，最后仅剩绿|
|B04|1 1 0|第二次右列无效，改点左列后第 2 步堵车|

B01、B02 是作者微型局，不进 APK。B03、B04 使用旧版两列作者样例。`admit` 解码 [清单](content/packs/manifest.json)、[第一章](content/packs/chapter-001.json)及 linked、route-2 至 route-4 的全部布局和[外置证书](content/certificates/chapter-001.json)，由 engine 逐手回放；版本、容量、路径或清场不符会中止打包。此为试玩内容入库检查，不是 Lean 证明或 BDD 签收。

单关车位求解：`sh generator/preview solve 50 5 20000`，参数为关号、可用车位、搜索节点预算。预算为 0 时返回未知，未穷尽不判无解。

只读生产预览：`sh generator/preview generate -` 将相同生成器产出的十一份文件以 JSON（路径映射到文件原文）输出至标准输出，不写目录。
