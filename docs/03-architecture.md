# 工程边界与运行过程
建议 Gradle 多模块，根 settings.gradle.kts 注册 app、engine、generator，gradle/libs.versions.toml 集中锁版。包前缀 com.cacayue.car。formal 独立使用 Lake。以下目录为开发目标。

|目录|职责与边界|
|---|---|
|engine/src/main/kotlin|model 定义 Level、State；rules 负责暴露与结算；core 提供 start、step、availableActions；replay 按列号重放；format 读写章节。纯 Kotlin，不访问磁盘、时钟、Android|
|app/src/main/kotlin|feature 按首页、选关、游戏、设置组织；data 管理章节与存档；render、animation、feedback 消费事件；只依赖 engine|
|generator/src/main/kotlin|cli、pattern、geometry、puzzle、solver、quality、pipeline、preview、export；只依赖 engine，独立 JVM 进程|
|formal/Car|Model、Rules、Proofs、Checker 独立定义关系和检查证书|
|content|palettes、patterns、campaigns 为源资料；packs 为批准的不可变章节；certificates 留在电脑|

## 一次操作
Compose 传递 Dispatch(lane) 给 ViewModel。GameSession 串行调用 step(state,action)，返回 Rejected 或 Accepted(nextState,events)。事件依次为入场、逐格接走、离场和可选终局，携带车 ID、格索引或车位。快照拥有独立数组，旧状态不可被下一手修改。先原子提交列号历史，再以旧画面播放事件；失败则保留旧状态并提示重试。撤销截去最后一手再回放，不能重复发放解锁。

手机从批准的 packs 加载，修改界面不触发关卡生产。生成器调用同一 step，不能私设一套更宽松的结算。手机提示只需验证已知后缀或有限预算下的可赢路线；可复用的路径检查放 engine，不从 app 引入 generator。

## 0.6 · 规则串行，表现并行
Session 每次只提交一个 step。选择绑定已提交 State 实例和队首 Car，预选不进 Save。Timeline 持有本步显示用的格、车位和颜色余量；按发射和到达游标推进，不从显示状态计算规则。最后一次到达触发复核，旧时间线只绘制星光、离场；离场 200 ms 短于新入位 220 ms，倍速在轨道结束前不可切换。暂停等中断清空轨道并回到已提交快照。

GameScreen 只在绘制层读取连续时间；状态栏、车位和棋盘按离散变化刷新。Drawing 按关卡和尺寸缓存图案，遮盖已移除格。GameSound 按帧合并过密的落点声。存档仍在主线程按临时文件、同步、原子替换顺序写入，失败保留上一步与显式重试。
