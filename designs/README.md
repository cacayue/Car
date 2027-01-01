# 关卡设计：区域图与预设骨架
JSONL 每行一项任务，内嵌版本化 prototype 与 variation，避免依赖外部可变引用。prototype 的 id、version、events（证书上末位有立即堵车对照的机制）、required（不可绕过的机制子集）定义原型。任务给 schema、id、seed。variation 给 id、version、depth 和空间定义。depth 是第一辆外沿车前的计划等待车数 1–3（绑定齐出可能跨过1）。schema 2 用 space 定义区域图，schema 1 用 shape 选择 S01–S08，不能混写。保留原生产机制、难度和固定关要求，固定小屋不接受改图。M05 通道固定深度3。设计版本不能覆盖同批检查点。

## 直接写区域之间的关系


[space.jsonl](space.jsonl) 用同一个借位原型比较两种空间。第一题从 gate 分成 west、east，两支都能到 pool；第二题有 north、south 两个入口，两路各自延伸，互不接触。把下面的对象放在 variation.space，不输入坐标、格阵或车序。

```json
{
  "areas": {"gate":4,"west":4,"east":4,"pool":4,"turn":4,"end":4},
  "green": ["gate","pool","end"],
  "entries": ["gate"],
  "expose": {"gate":["west","east"],"west":["pool"],"east":["pool"],"pool":["turn"],"turn":["end"]},
  "isolate": [["west","east"]]
}
```

- **先写入口与路径。** entries 列出全部入口，expose 从外向内列全接触边。每个区都要从入口可达；每条边深入一个最短距离层级，且两端异色。分叉写多个目标，汇合让多条边指向同一区，任一支打开即可。接触可反向通过。
- **再核对隔离与面积。** isolate 声明不得直接接触的区对，不能和 expose 冲突。未列出的接触也禁止；要防止绕行，还要检查经其他区的路径。areas 定义 4–8 个四连通区，每区 1–6 格；green 列绿区，其余为白区，绿白各占 12 格。另有 24 格护壁。
- **读回真实格阵。** 编译后 skeleton 为 GRAPH。检查生成结果 intent.space 的 rows 和 legend，再看 states 的 removed、visible：移除 gate 后应看到 west 和 east，再只移除其中一支就应看到 pool。双入口方案只开 north 时，应看到 path 和 south，不能提前看到 ridge。这是撤去外围、保留护壁、整区移除时的可见性；实战车辆会逐格收取，也能移除护壁。必需机制仍须单独查询。

## 从一个反例改题

在仓库根目录执行 `gradle :generator:installDist`，以下示例使用 Bash 函数 `car() { generator/preview factory "$@"; }`。

```sh
set -o pipefail
head -1 designs/space.jsonl | car compile-design | car generate | car prove
car compile-design < designs/pair.jsonl | car generate | car prove
car compile-design < designs/combo.jsonl | car generate | car query avoid - 20000 M03
car compile-design < designs/required.jsonl | car generate | car decisions
```

- space 两条记录都是第 2 关。把 head -1 换成 tail -1 即可试制双入口方案。两者不能同时放入同一批次。
- pair 的两个独立方案只换 S03 双窗与 S04 分叉汇合。它们竞争同一关号，不可作为两关封包。
- combo 要求证书同时有借位和小车腾位，但只有借位不可绕过。原型版本 2 的两套都能绕过小车选择。required 把 M03 加入 required，原型版本升为 3；仅改变规格，不动程序。
- events 支持 M01、M03、M05、M07、M08，全部要在接管前出现，且同一前缀仅余一位、另有一列立即堵车。M03 还要求同色大车当手堵车，派小车后仅该车离场。required 检查所有完整胜路中该事件是否必然出现，范围包含自动段，不等于特定前缀或特定心理判断不可绕过。位置、容量和路线由程序确定，设计中不能指定答案。
- 编译结果是带来源的模板5基础任务，attempt=0。generate 是单项试制，逐项最多100次，成功连续输出两条 Draft，intent 中 prefix、good、jam 都是零基列号，配对点击归并；失败记录写 stderr。坏规格退出1，试制耗尽退出2。若编译中断，丢弃本次不完整流。不同试制不可拼成正式检查点。
- 自定义区域图仍受 8×6 花心和原课表最低要求约束，不能指定任意参数表达式或替换指定机制。几何搜索耗尽时保留 UNKNOWN，不回退到预设骨架。M03 以真实证书中的收格组为前窗，调整格色和车列后重新回放，不修改引擎。构造失败不是无解证明。

## 正式批次

```sh
head -1 designs/pair.jsonl | car compile-design | car batch build/design-run 10 128 2 1 --designs
head -1 designs/pair.jsonl | car compile-design | car batch build/design-run 10 128 2 --designs
```

--designs 从标准输入读取编译后的稀疏清单，每关至多一个设计，编号在批内且种子相同，其余非小屋位置由默认原型编译为模板5。检查点绑定完整清单。停止后用相同清单恢复，不得以换目录绕过正式上限。生成、审核、封包沿用原合同，设计仅进入作者证书和报告。旧检查点仅用原发行目录恢复。

完整清单例：

```sh
car compile-design < designs/chapter.jsonl > build/catalog.jsonl
car batch build/catalog-run 10 128 2 --catalog < build/catalog.jsonl > build/catalog-levels.jsonl
```

检查编译退出码后再生产。该清单逐一指定第 2–10 关，第 1 关引用固定资产 house-v1。缺项、重复、种子不符均拒绝。默认方案与该例采用相同的等待深度分配：M01 一层，M05 三层，其余两层。深度控制开门时机，不代表玩家难度。

诊断时可用 car prove [节点预算] 限制每项全局反例查询至 0–20000。提示仍为2000。未决写 stderr 并拒绝该行；正式 generate、batch、select、pack、audit 不接受预算覆盖，重做原预算审核。

## 双窗车队与第二次选择（schema 3）

[gate](gate.jsonl) 和 [control](control.jsonl) 均沿用区域图。原型 visible-window 的线索是黄粉窗的外内顺序、两个异列队首的颜色和余位。反例是任一共同可赢动作。variation.vehicles 中 windows 按黄、粉的角色顺序命名，capacity 是两车各自容量，collect 是可接格数闭区间。现支持借位开门 M01、两车各四座、四格等宽窗。after=gate 指外围开门动作，不是花心同名区域；first 引用黄或粉窗。free=1、visible=true、lanes=different 是此原型的前提。输入不指定列号或胜路。一次对照只改 first 和变化标识，不允许另改车队或花心。

[chain](chain.jsonl) 分别要求黄窗允许晚释放、粉窗只许一个第二步胜列。先检查直接方案是否释放至 release 个空位，再查所有其他动作；witness 要有完整延后释放胜路，exclusive 要在当前前缀排除其他胜列。这两条附加要求不同，不能当作单变量对照送入 contrast。用 gate 验反转，用 chain 验各自的资源条件。
[独立设计初稿](guest-first.jsonl) 将分叉移到中枢后，depth=3；[修订](guest-v3.jsonl) 按真实反例修正黄窗要求。设计材料不进入手机包。

[十关试排](trial-ten.jsonl) 以 chapter.jsonl 为底稿，仅第6、9关改用接力约束。仅供独立试排目录，不进入手机包。
