"""从批次检查点、证书和计时汇总设计指标；不以报告替代准入。"""
import collections
import json
import sys
from pathlib import Path

def summary(folder):
    metrics = json.loads((folder / "metrics.json").read_text())
    counts = metrics["attemptsById"]
    stages = collections.defaultdict(list)
    reasons = collections.Counter()
    skeletons = collections.Counter()
    mechanisms = collections.Counter()
    nodes = unknown = duplicate = 0
    for i, count in enumerate(counts, 1):
        history = json.loads((folder / f"{i}.json").read_text())
        if len(history) != count or history[-1]["status"] != "PASS":
            raise ValueError(f"第{i}关检查点不完整")
        for attempt in history:
            nodes += attempt["nodes"]
            unknown += attempt["status"] == "UNKNOWN"
            if attempt["status"] != "PASS":
                reasons[attempt["reason"]] += 1
                duplicate += attempt["reason"].startswith("结构重复")
            for stage, elapsed in attempt["nanos"].items():
                stages[stage].append(elapsed)
        pair = history[-1]["rows"]
        skeletons[pair[0]["spec"]["skeleton"]] += 1
        mechanisms["/".join(x["spec"]["mechanism"] for x in pair)] += 1
    total = sum(counts)
    return dict(schema=1, levels=len(counts), attempts=total, maxAttempts=max(counts),
                success=len(counts)/total, proofNodes=nodes, unknown=unknown,
                unknownRate=unknown/total, duplicateRate=duplicate/total,
                skeletons=skeletons, targets=mechanisms, rejected=reasons,
                stages={k:dict(seconds=sum(v)/1e9,p95ms=sorted(v)[(95*len(v)-1)//100]/1e6)
                        for k,v in stages.items()})

for name in sys.argv[1:]:
    print(json.dumps(summary(Path(name)),ensure_ascii=False))
