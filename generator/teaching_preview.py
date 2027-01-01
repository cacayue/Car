"""把实验 Draft 与同批 study 记录组合为自包含的教学对照页。"""
import json
import sys
from pathlib import Path
from preview import STYLE, GAME, BUS


def dataset(folder):
    rows = {}
    for name, source, analysis in (
        ("原版", folder.parent / "phase2/ten-check/input.jsonl", folder / "old.jsonl"),
        ("实验", folder / "new.jsonl", folder / "study.jsonl"),
    ):
        with source.open() as drafts, analysis.open() as studies:
            for line, report in zip(drafts, studies, strict=True):
                draft, study = json.loads(line), json.loads(report)
                spec = draft["spec"]
                key = f'{name}-{spec["id"]}-{int(spec["linked"])}'
                if (key in rows or spec != study["spec"] or draft["moves"] != study["certificate"]["moves"]
                        or draft["level"]["rulesVersion"] != 2 or study["kind"] != "study"):
                    raise ValueError(f"输入与分析不匹配：{key}")
                rows[key] = dict(level=draft["level"], study=study)
    return json.dumps(rows, ensure_ascii=False, separators=(",", ":")).replace("<", r"\u003c")


PAGE = r"""<!doctype html><html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>花路 · 小屋试车场</title><style>""" + STYLE + r"""
[hidden]{display:none!important}.group{flex-wrap:wrap}#board{background:none;overflow:visible}
.cell.rim{outline:1px solid white;outline-offset:-2px}
#log{min-height:44px;margin-top:8px}#stats{margin:8px 0}#stats td,#stats th{font-size:14px}
#feedback{line-height:1.9}.layout{grid-template-columns:1.05fr 1fr}
@media(max-width:760px){.layout{display:flex}header{gap:6px}}
</style><main><header><h1>花路 · 小屋试车场</h1>
<div class="group"><select id="id" aria-label="关卡"></select>
<select id="version" aria-label="版本"><option>实验</option><option>原版</option></select>
<select id="variant" aria-label="布局"><option>基础局</option><option>绑定局</option></select>
<button id="mode" aria-pressed="false">设计者分析</button></div></header>
<div class="layout"><article><div class="row"><b id="status"></b><span id="rim"></span></div>
<div id="board"></div><div id="bays" class="five"></div><div id="lanes" class="five"></div>
</article><aside><section><h2 id="title"></h2><p id="log" aria-live="polite"></p>
<div class="tools"><button id="undo">撤销</button><button id="reset">重新开始</button></div></section>
<section id="design" hidden><div class="row"><h2>路线诊断</h2><select id="route" aria-label="路线"></select></div>
<table id="stats"></table><p id="feedback"></p><p id="verdict"></p>
<div class="tools"><button id="next" class="primary">胜路下一手</button><button id="finish">播放至清场</button></div>
<div class="tools"><button id="critical">关键决策</button><button id="wrong">演示错误</button><button id="rescue">试走补救</button></div>
<p class="muted" id="foot"></p></section>
<section><b>怎样派车</b><p>点列头派车。白边表示外部可接的格，车上的数字是余座。先到的车先接客，坐满便腾位。↔ 标出需同时出发的搭档。</p>
<p class="muted">这是逐手复盘工具。自动收尾也拆开播放，便于观察。实验版仅有首关，尚未准入。</p></section>
</aside></div></main><script>
"use strict";
const data=__DATA__, $=id=>document.getElementById(id);
const same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
""" + GAME + BUS + r"""
let level,state,study,route,path,timer,designer=false;
const key=v=>v+"-"+$("id").value+"-"+$("variant").selectedIndex;
const routes=s=>[s.certificate,s.hint,...s.alternatives];
function stop(){clearInterval(timer);timer=null;text($("finish"),"播放至清场")}
function load(){
 stop();
 $("version").options[0].disabled=!data[key("实验")];
 if(!data[key($("version").value)])$("version").value="原版";
 ({level,study}=data[key($("version").value)]);
 $("route").replaceChildren(...routes(study).map((r,i)=>new Option(i<2?["证书","提示"][i]:"替代 · 首列 "+(r.moves[0]+1),i)));
 reset()
}
function reset(){stop();route=routes(study)[$("route").selectedIndex];path=route.moves;state=initial(level);draw("点选下方任一列开始。")}
function play(i){
 const before=free(state),msg=step(state,i);
 draw(msg+" 空位 "+before+" → "+free(state)+"。")
}
function draw(msg){
 text($("verdict"),"");
 const n=state.moves.length, end=result(state), rim=new Set();
 exposed(state.cells,level.width,rim);
 text($("rim"),"暴露 "+rim.size+" 格");
 text($("title"),"第 "+level.id+" 关 · "+$("version").value+" · "+$("variant").value);
 text($("status"),"第 "+n+" 手 · "+({WIN:"清场成功",JAM:"堵车",PLAY:"空位 "+free(state)+"/5"})[end]);
 $("status").dataset.end=end;text($("log"),msg);
 $("board").style.gridTemplateColumns="repeat("+level.width+",1fr)";
 $("board").style.aspectRatio=level.width+"/"+level.height;
 $("board").replaceChildren(...state.cells.map((c,i)=>{
   const el=node("div");if(c>=0){el.className="cell"+(rim.has(i)?" rim":"");el.style.background=color(c);el.title=level.palette[c]}return el
 }));
 $("bays").replaceChildren(...state.bays.map(c=>c?bus(c.color,c.seats):node("div","bay","空")));
 $("lanes").replaceChildren(...state.queues.map((q,i)=>{
   const b=node("button","lane");b.disabled=!legal(state,i);
   b.append(node("strong","",i+1+" 列"+(q[0]?.[2]!=null?" ↔"+(q[0][2]+1):"")));
   for(const c of q.slice(0,3))b.append(bus(c[0],c[1]));
   b.onclick=()=>{stop();play(i)};return b
 }));
 $("undo").disabled=!n;
 if(end!=="PLAY"||n===path.length)stop();
 $("design").hidden=!designer;if(!designer)return;
 $("stats").replaceChildren();
 const tr=$("stats").insertRow();for(const t of ["路线","段数","后半段","延迟","尾长"])tr.append(node("th","",t));
 for(const v of ["原版","实验"]){
   const s=data[key(v)]?.study;if(!s)continue;
   const r=routes(s)[$("route").selectedIndex];if(!r||($("route").selectedIndex>1&&s!==study))continue;
   const row=$("stats").insertRow();for(const t of [v,r.segments,r.late,r.delayed?.length,r.tail])row.append(node("td","",t??"未决"))
 }
 const on=same(state.moves,route.moves.slice(0,n)), f=on&&route.frames[n];
 const labels={JAM:"立即堵车",FAIL:"延迟失败",PASS:"可赢",UNKNOWN:"未决"};
 text($("feedback"),f?((Object.values(f.columns).includes("PASS")&&Object.values(f.columns).some(v=>["FAIL","JAM"].includes(v))?"关键决策 · ":"")+Object.entries(f.columns).map(([i,s])=>i+"列 "+(f.feedback?.[i].cost?"可补救（少 "+f.feedback[i].cost+" 位）":labels[s])).join("　")):on?"手动诊断结束":"已离开这条路线，未套用原分支结论。");
 $("next").disabled=!same(state.moves,path.slice(0,n))||n>=path.length;
 $("critical").disabled=!route.frames.some(isKey);
 $("wrong").disabled=!route.frames.some(f=>Object.values(f.columns).some(v=>["FAIL","JAM"].includes(v)));
 $("rescue").disabled=!route.frames.some(f=>Object.values(f.feedback||{}).some(v=>v.rescue));
 text($("foot"),"手动 "+route.manual+" 手 · "+route.status+"。只评价所选路线。"+($("version").value==="实验"?" 左扫、贪心可通关，原准入失败。":""));
}
function isKey(f){const a=Object.values(f.columns);return a.includes("PASS")&&a.some(v=>["FAIL","JAM"].includes(v))}
function jump(f){stop();path=route.moves;state=replay(level,path.slice(0,f.step-1));draw("已回到第 "+f.step+" 手之前。")}
$("critical").onclick=()=>jump(route.frames.find(isKey));
$("wrong").onclick=()=>{
 const f=route.frames.find(f=>Object.values(f.columns).some(v=>["FAIL","JAM"].includes(v)));
 const [i,v]=Object.entries(f.columns).find(([,v])=>["FAIL","JAM"].includes(v));
 jump(f);play(i-1);text($("verdict"),v==="JAM"?"立即堵车":"延迟失败：仍可操作，但已穷尽无胜路。")
};
$("rescue").onclick=()=>{
 const f=route.frames.find(f=>Object.values(f.feedback||{}).some(v=>v.rescue));
 const a=Object.values(f.feedback).find(v=>v.rescue);jump(f);path=a.rescue;play(path[f.step-1]);
 text($("log"),$("log").textContent+" 比最佳空位少 "+a.cost+" 位。可继续播放补救路线。")
};
$("next").onclick=()=>{stop();play(path[state.moves.length])};
$("finish").onclick=()=>{
 if(timer){stop();return}
 if(!same(state.moves,path.slice(0,state.moves.length))||state.moves.length===path.length)state=initial(level);
 text($("finish"),"暂停");timer=setInterval(()=>play(path[state.moves.length]),240)
};
$("undo").onclick=()=>{stop();state=replay(level,state.moves.slice(0,-1));draw("已撤销一手。")};
$("mode").onclick=()=>{stop();designer=!designer;$("mode").setAttribute("aria-pressed",designer);draw("已切换视图。")};
$("reset").onclick=reset;$("route").onchange=reset;
for(let i=1;i<=10;i++)$("id").add(new Option("第 "+i+" 关",i));
for(const k of ["id","variant","version"])$(k).onchange=load;
load()
</script></html>"""

if __name__ == "__main__":
    print(PAGE.replace("__DATA__", dataset(Path(sys.argv[1]))))
