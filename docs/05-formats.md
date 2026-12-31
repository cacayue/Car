# 关卡与存档协议 v2
以[样关](examples/tutorial.json)和[外置证书](examples/certificate.json)为例。行优先 cells 长度等于宽×高，-1 为空，其余为 palette 的零基下标。色名映射到发布调色板的颜色和纹样。lanes 每列从队首至队尾，车为 [色号,容量]，双车另附第三项搭档列号，两侧互指，ID 由初始列号、列内位置确定。moves 是零基列号，证书以内容版本、规则版本、关号关联。seed 为无符号 32 位数，仅供追溯，手机不重新生成。

生产关为偶数边长 12–48、五列五位、容量 4–12；campaignVersion 6 首关为 20×20 紫顶小屋；4×3 样例仅用于作者回放。生成器版本 5。十关均已换题。v1–v5 存档保留解锁与完成记录，备份原局后从对应新关零步开始；v6 存档由 linked 标明是否读取 linked.json，继续原局。拒绝未知版本、越界、空棋盘、无效容量、重复 ID 和逐色不守恒，报告章节与关号。

## 传输
v2 使用 UTF-8 JSON：manifest.json 列出 campaignVersion、rulesVersion、formatVersion、generatorVersion、章节文件名及关号范围。chapter-001.json 等为按 id 排序的关卡数组；章节 k 包含 100(k−1)+1 至 100k，试玩尾章可不足 100。清单与记录版本一致。解码后再验解，不以生成前内存状态替代。若有包体压力，另立 formatVersion 2 设计二进制，禁止同版本改变编码。

## 恢复
DataStore 保存偏好；进度文件含 saveVersion、campaignVersion、rulesVersion、id、moves、最高解锁关、已完成集合。写临时文件后原子替换，失败保留旧副本。按原版内容回放；升级先备份，兼容时保留历史，规则或关卡变化时按显式映射迁移已完成关并保留原局，不能静默套用新棋盘。无法恢复则说明原因并允许用户选择重开。
