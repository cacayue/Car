#!/usr/bin/env python3
"""将 car specimens 的 JSONL 转成无需联网的反转工作台。"""
import json
import sys


def read_samples(lines):
    rows = []
    for n, line in enumerate(lines, 1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
            if row["schema"] != 1 or len(row["layouts"]) != 2:
                raise ValueError("需要基础和绑定两套布局")
            for layout in row["layouts"]:
                if len(layout["sides"]) != 2:
                    raise ValueError("需要 A、B 两侧")
                for side in layout["sides"]:
                    level = side["draft"]["level"]
                    if (level["rulesVersion"] != 2 or level["parkingCount"] != 5
                            or len(level["lanes"]) != 5
                            or len(level["cells"]) != level["width"] * level["height"]):
                        raise ValueError("棋盘或规则版本不符")
                    side.pop("proof", None)  # 预览只用逐列查询证据
            rows.append(row)
        except (KeyError, TypeError, ValueError) as error:
            sys.exit(f"第 {n} 行样板无效：{error}")
    if not rows:
        sys.exit("没有样板，请输入 car specimens 输出的 JSONL")
    return rows


STYLE = r"""*{box-sizing:border-box}
body{margin:0;background:#f4f3ea;color:#193e3a;font:15px/1.5 system-ui,sans-serif}
main{max-width:1050px;margin:auto;padding:20px}
header,.row,.group,.tools{display:flex;gap:8px;align-items:center}
header,.row{justify-content:space-between}
header{margin-bottom:16px;flex-wrap:wrap}
h1,h2,p{margin:0}h1{font-size:23px;letter-spacing:1px}h2{font-size:19px}
button,select{font:inherit;color:inherit;background:white;border:1px solid #c9d6cc;border-radius:11px;padding:9px 13px;cursor:pointer;touch-action:manipulation}
button:hover:enabled{border-color:#158577}
button:active:enabled{transform:translateY(1px)}
button:disabled{cursor:default;color:#778884;background:#f4f6f2}
button[aria-pressed=true],.primary{background:#116658;color:white;border-color:#116658}
select{max-width:100%}
.layout{display:grid;grid-template-columns:1.22fr 1fr;gap:22px}
article,aside{min-width:0}
article,section{padding:18px;background:#fffefa;border:1px solid #dce2d8;border-radius:21px}
article{background:#e4eee4;align-self:start}
aside{display:grid;gap:12px;align-content:start}
#board{display:grid;gap:1px;margin:10px auto;width:min(100%,42vh,390px);background:#d5e6d8;border-radius:12px;overflow:hidden}
.cell{border-radius:22%;box-shadow:inset 0 -2px #16273c29,inset 0 2px #ffffff45}
.five{display:grid;grid-template-columns:repeat(5,minmax(0,1fr));gap:7px;text-align:center}
#bays{padding:8px 0 12px;border-bottom:2px dashed #acc5b4;margin-bottom:10px}
.bay{border:1px dashed #88a99a;border-radius:11px;display:grid;place-items:center;min-height:50px;color:#55766c}
.bus{display:flex;align-items:center;justify-content:center;position:relative;gap:3px;border-radius:10px;width:100%;height:47px;font-size:13px;font-weight:650;box-shadow:inset 0 -4px #0002;padding-top:6px}
.bus:before{content:"";position:absolute;top:4px;left:19%;right:19%;height:5px;background:#fffc;border-radius:5px}
.bus b{font-size:18px}.lane{padding:4px;min-height:96px;display:grid;gap:4px;align-content:start}
.lane:enabled{box-shadow:0 3px #bfd2c3}.lane:disabled .bus{opacity:.65}
small,.muted{font-size:13px;color:#55716b}
.lane small{font-size:12px}.lane strong{font-size:14px}
.tools{margin-top:12px}.tools>*{flex:1;padding:9px 3px}
#status{font-weight:700}#status[data-end=JAM],.bad{color:#ae4026}
#status[data-end=WIN],.good{color:#08735a}
#note{margin:10px 0 0;font-size:14px}
.group{gap:4px}.group button{padding:7px 12px}
#clue{margin:12px 0;background:#fff1cb;padding:10px;border-radius:10px;color:#704715}
#compare{display:grid;grid-template-columns:38px repeat(5,1fr);gap:4px;align-items:center;text-align:center;font-size:13px}
#compare span{padding:6px 0;border-radius:6px;background:#f0f3ed}
#compare .changed{background:#ffe3a1;color:#693807;font-weight:bold}
#compare b{font-size:13px}
details{margin-top:12px}summary{cursor:pointer;font-weight:650}
#proof{font-size:14px;margin-top:10px}table{width:100%;text-align:left;border-collapse:collapse}
td,th{padding:5px 0;border-bottom:1px solid #e3e8e1}
#path{overflow-wrap:anywhere;max-height:120px;overflow:auto;font:14px/1.8 monospace}
#verdict:not(:empty){background:#ffe0d9;padding:10px;margin-top:10px}
@media(max-width:760px){
main{max-width:550px;padding:10px}header{margin-bottom:10px}h1{font-size:19px}
.layout{display:flex;flex-direction:column;gap:10px}article,section{width:100%;padding:12px}
aside{display:contents}#switch{order:-1}#board{width:min(100%,34vh);margin:6px auto}
.group button{padding:7px 10px}.five{gap:4px}.bus{font-size:11px;gap:1px;height:40px}
.bus b{font-size:15px}.lane{padding:2px;min-height:85px}.bay{min-height:43px}
#bays{padding:4px 0 8px;margin-bottom:7px}#clue{margin:8px 0 0;padding:6px 8px;font-size:14px}
.tools{margin-top:8px}select{font-size:14px;padding:7px}#note{margin-top:6px}
}
@media(max-width:380px){
.lane small{font-size:11px;letter-spacing:-.35px;white-space:nowrap}
.tools button{font-size:14px}
}
"""

GAME = r"""const colors={"深蓝":"#304765","黄":"#ffce54","粉":"#ee82a1","叶绿":"#4c9764","米白":"#fff9df","紫":"#926ccc","蓝":"#529ce8","棕":"#995d3a","绿":"#52955d","红":"#d45342"};
const color=i=>colors[level.palette[i]]||"hsl("+i*137+" 55% 62%)";
const text=(el,value)=>{el.textContent=value;return el};
function node(tag,cls="",value=""){
  const el=document.createElement(tag);el.className=cls;return text(el,value);
}
function initial(l){
  return {cells:l.cells.slice(),queues:l.lanes.map(q=>q.slice()),bays:Array(5).fill(null),moves:[]};
}
const free=s=>s.bays.filter(c=>!c).length;
function legal(s,i){
  const c=s.queues[i]?.[0];
  if(!c)return false;
  return c[2]==null?free(s)>0:free(s)>=2 && s.queues[c[2]][0]?.[2]===i;
}
function result(s){
  if(s.queues.some((_,i)=>legal(s,i)))return "PLAY";
  return free(s)===5 && s.cells.every(c=>c<0) && s.queues.every(q=>!q.length)?"WIN":"JAM";
}
// 从棋盘外沿遍历空格，按格号取每种颜色的第一个可接位置。
function exposed(cells,w,rim){
  const seen=new Uint8Array(cells.length), flood=[], first=[];
  function visit(i){
    if(seen[i])return;
    seen[i]=1;
    if(cells[i]<0)flood.push(i);
    else {rim?.add(i);if(!(cells[i] in first)||first[cells[i]]>i)first[cells[i]]=i;}
  }
  for(let i=0;i<cells.length;i++)if(i<w||i>=cells.length-w||i%w===0||i%w===w-1)visit(i);
  for(const i of flood){
    if(i>=w)visit(i-w);
    if(i+w<cells.length)visit(i+w);
    if(i%w)visit(i-1);
    if(i%w<w-1)visit(i+1);
  }
  return first;
}
function step(s,i){
  if(!legal(s,i))throw Error("第 "+(s.moves.length+1)+" 手不可出车");
  const j=s.queues[i][0][2]??i;
  let order=s.moves.length*2, picked=0, left=0;
  for(let k=Math.min(i,j);k<=Math.max(i,j);k++){
    const [color,seats]=s.queues[k].shift();
    s.bays[s.bays.indexOf(null)]={color,seats,order:++order};
  }
  s.moves.push(i);
  while(true){
    const first=exposed(s.cells,level.width);
    const car=s.bays.filter(c=>c && c.color in first).sort((a,b)=>a.order-b.order)[0];
    if(!car)break;
    s.cells[first[car.color]]=-1;picked++;
    if(!--car.seats){s.bays[s.bays.indexOf(car)]=null;left++}
  }
  return "第 "+(i+1)+" 列"+(i===j?"":"双车")+"出发，接客 "+picked+" 人，离场 "+left+" 辆。";
}
function replay(l,moves){
  const s=initial(l);
  for(const i of moves)step(s,i);
  return s;
}
"""

BUS = r"""function bus(c,n){
  const el=node("span","bus",level.palette[c]);
  el.style.background=color(c);
  el.style.color=["深蓝","棕","紫","叶绿","绿","红"].includes(level.palette[c])?"white":"#192c3c";
  el.append(node("b","",n));
  return el;
}
"""

PAGE = r"""<!doctype html>
<html lang="zh-CN"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>花路 · 反转试车场</title>
<style>
""" + STYLE + r"""</style>
<main>
<header><h1>✿ 花路 · 反转试车场</h1><select id="sample" aria-label="选择样板"></select></header>
<div class="layout">
<article>
<div class="row"><span id="status" role="status"></span><small id="count"></small></div>
<div id="board" role="img" aria-label="乘客棋盘"></div>
<div class="row"><b>停车区</b><small id="free"></small></div>
<div class="five" id="bays"></div>
<div id="lanes" class="five"></div>
<div class="tools"><button id="undo">撤销</button><button id="reset">从头玩</button><button id="jump" class="primary">关键分支</button></div>
<p id="note" aria-live="polite"></p>
</article>
<aside>
<section id="switch">
<div class="row"><div class="group" id="modes"><button>基础局</button><button>绑定局</button></div>
<div class="group" id="sides"><button>A 侧</button><button>B 侧</button></div></div>
<p id="clue"></p><p class="bad" id="verdict" role="alert"></p>
</section>
<section id="review">
<div class="row"><h2 id="key"></h2><small>两侧队首对照</small></div>
<div id="compare"></div>
<div class="tools"><button id="next">胜路下一手</button><button id="finish" class="primary">回放至清场</button></div>
<div class="tools"><button id="wrong">试走对侧正确列</button></div>
<details id="detail"><summary>查看分支证据与胜路</summary><div id="proof"></div><p id="path"></p></details>
</section>
<section><p id="source" class="muted"></p><p class="muted">点列头出车，数字为余座。↔ 标出搭档列，两车齐头且有两个空位时才能一起出发。先入场者优先接客。切换侧别会返回共同分支。</p></section>
</aside></div></main>
<script>
"use strict";
const rows=__SAMPLES__;
const $=id=>document.getElementById(id);
const same=(a,b)=>JSON.stringify(a)===JSON.stringify(b);
const names={S03:"双窗",S04:"分叉汇合",S08:"多区接力"};
""" + GAME + r"""let mode=0,side=0,layout,item,level,state,at,route,prefix,timer,warning;
function inspectPair(){
  const [a,b]=layout.sides;
  if(!same(a.draft.moves.slice(0,a.step-1),b.draft.moves.slice(0,b.step-1))||
     !same(at[0].cells,at[1].cells)||!same(at[0].bays,at[1].bays))return "两侧前缀不一致";
  const {lanes:la,...restA}=a.draft.level,{lanes:lb,...restB}=b.draft.level;
  if(!same(restA,restB))return "棋盘条件不同";
  const [qa,qb]=at.map(s=>s.queues.map(q=>q.slice()));
  const from=qa.findIndex((q,i)=>q.length===qb[i].length+1);
  const to=qb.findIndex((q,i)=>q.length===qa[i].length+1);
  if(from<0||to<0||!same(qa[from].shift(),qb[to].shift())||!same(qa,qb))return "不止一处队首移车";
  if(a.good===b.good||a.bad!==b.good||b.bad!==a.good)return "两侧没有反转";
  for(const [i,x] of layout.sides.entries()){
    const actions=at[i].queues.map((_,k)=>k).filter(k=>legal(at[i],k));
    if(!actions.includes(x.good)||!actions.includes(x.bad))return "分支不可操作";
    for(const k of actions){
      const status=x.branches[k]?.status;
      if(!["PASS","FAIL"].includes(status))return "分支未决";
      if((status==="PASS")!==(k===x.good))return "胜列不唯一或证据不符";
    }
    if(x.draft.moves[x.step-1]!==x.good||result(replay(x.draft.level,x.draft.moves))!=="WIN")return "胜路未清场";
    if(!same(x.wrong,[...prefix,x.bad])||result(replay(x.draft.level,x.wrong))!==x.result)return "反例不符";
  }
  return "";
}
""" + BUS + r"""function compare(){
  const grid=$("compare");
  grid.replaceChildren(node("b"));
  for(let i=1;i<=5;i++)grid.append(node("small","",i+" 列"));
  at.forEach((s,j)=>{
    grid.append(node("b","",j?"B":"A"));
    s.queues.forEach((q,k)=>{
      const c=q[0],changed=!same(c,at[1-j].queues[k][0]);
      grid.append(node("span",changed?"changed":"",c?level.palette[c[0]]+c[1]:"—"));
    });
  });
  const table=node("table"),head=table.insertRow();
  for(const v of ["列","出车后","胜路查询","节点"])head.append(node("th","",v));
  for(const [k,b] of Object.entries(item.branches)){
    const row=table.insertRow(),s=replay(level,[...prefix,+k]);
    const status={PASS:"可赢",FAIL:"无解",UNKNOWN:"未决"}[b.status]||"未决";
    for(const v of [+k+1,{WIN:"清场",PLAY:"仍可操作",JAM:"堵车"}[result(s)],status,b.evidence.nodes]){
      text(row.insertCell(),v);
    }
    row.className=b.status==="PASS"?"good":b.status==="FAIL"?"bad":"";
  }
  $("proof").replaceChildren(table,node("p","muted","分支查询来自样板；清场和堵车由本页重放。"));
  text($("path"),"证书胜路 · "+route.map(k=>k+1).join(" → "));
}
function render(message){
  const n=state.moves.length,end=result(state),onPath=same(state.moves,route.slice(0,n));
  $("status").dataset.end=end;
  text($("status"),end==="WIN"?"清场成功":end==="JAM"?"堵车 · 可撤销":same(state.moves,prefix)?"关键分支 · 请选择一列":"已走 "+n+" 手");
  text($("count"),"余 "+state.cells.filter(c=>c>=0).length+" 格 · "+n+" 手");
  text($("free"),"空位 "+free(state)+" / 5");
  const board=$("board");
  board.style.gridTemplateColumns="repeat("+level.width+",1fr)";
  board.style.aspectRatio=level.width+"/"+level.height;
  board.replaceChildren(...state.cells.map(c=>{
    const cell=node("div",c<0?"":"cell");
    if(c>=0){cell.style.background=color(c);cell.title=level.palette[c]}
    return cell;
  }));
  $("bays").replaceChildren(...state.bays.map((c,i)=>{
    const bay=node("div","bay");
    if(c)bay.append(bus(c.color,c.seats));else text(bay,"空 "+(i+1));
    return bay;
  }));
  $("lanes").replaceChildren(...state.queues.map((q,i)=>{
    const btn=node("button","lane"),c=q[0];
    btn.disabled=!legal(state,i)||!!timer;
    btn.append(node("strong","",(i+1)+" 列"));
    if(c){
      btn.append(bus(c[0],c[1]));
      const next=q[1];
      btn.append(node("small","",c[2]!=null?"↔ "+(c[2]+1)+" 列":next?"下 "+level.palette[next[0]]+next[1]:"末车"));
      btn.title=q.map(x=>level.palette[x[0]]+x[1]).join(" → ");
    }else btn.append(node("small","","已空"));
    btn.onclick=()=>play(i);
    return btn;
  }));
  $("undo").disabled=!n;
  $("next").disabled=!!warning||!!timer||!onPath||n>=route.length;
  $("finish").disabled=!!warning||end==="WIN";
  text($("finish"),timer?"暂停":onPath?"回放至清场":"重走证书胜路");
  $("wrong").disabled=!!warning;
  text($("note"),message);
}
function stop(){clearInterval(timer);timer=null}
function showBoard(){
  if(matchMedia("(max-width:760px)").matches)$("status").scrollIntoView({block:"start"});
}
function jump(){stop();state=replay(level,prefix);render("已走共同前缀 "+prefix.length+" 手。比较两侧队首，再试着出车。")}
function play(i){
  const branch=same(state.moves,prefix);
  let note=step(state,i);
  if(branch && item.branches[i]?.status==="FAIL" && result(state)==="PLAY")note+=" 仍能出车，但该分支已穷尽无解。";
  if(result(state)!=="PLAY")stop();
  render(note);
}
function load(){
  stop();
  const row=rows[$("sample").selectedIndex];
  layout=row.layouts[mode];item=layout.sides[side];level=item.draft.level;
  route=item.draft.moves;prefix=route.slice(0,item.step-1);
  for(const [id,index] of [["modes",mode],["sides",side]]){
    Array.from($(id).children).forEach((b,i)=>b.setAttribute("aria-pressed",i===index));
  }
  text($("source"),row.skeleton+" · "+row.goal+"　关号 "+row.id+"　种子 "+item.draft.spec.seed+"　尝试 "+row.attempt);
  text($("key"),"第 "+item.step+" 手");
  text($("clue"),"A → B："+layout.clue);
  $("detail").open=false;
  try{
    at=layout.sides.map(x=>replay(x.draft.level,prefix));
    warning=inspectPair();
    compare();
    jump();
  }catch(e){
    warning=e.message;
    $("compare").replaceChildren();$("proof").replaceChildren();$("path").replaceChildren();
    state=initial(level);render("无法重放，请检查原始样板。");
  }
  text($("verdict"),warning?"退回重构："+warning:"");
}
rows.forEach((r,i)=>$("sample").add(new Option((i+1)+"/"+rows.length+"　"+names[r.skeleton]+" · "+({M01:"借位",M07:"连锁"}[r.goal]||r.goal)+"　#"+r.id)));
$("sample").onchange=()=>{side=0;load()};
Array.from($("modes").children).forEach((b,i)=>b.onclick=()=>{mode=i;load()});
Array.from($("sides").children).forEach((b,i)=>b.onclick=()=>{side=i;load()});
$("undo").onclick=()=>{stop();state=replay(level,state.moves.slice(0,-1));render("已撤销一手。")};
$("reset").onclick=()=>{stop();state=initial(level);render("从初态开始，点任一可用列。")};
$("jump").onclick=jump;
$("wrong").onclick=()=>{jump();play(item.bad);$("detail").open=true;showBoard()};
$("next").onclick=()=>play(route[state.moves.length]);
$("finish").onclick=()=>{
  if(timer){stop();render("已暂停，可继续回放或自行出车。");return}
  if(!same(state.moves,route.slice(0,state.moves.length)))state=initial(level);
  timer=setInterval(()=>play(route[state.moves.length]),230);
  render("沿证书胜路逐手出车。");
  showBoard();
};
load();
</script></html>"""


if __name__ == "__main__":
    samples = json.dumps(read_samples(sys.stdin), ensure_ascii=False, separators=(",", ":"))
    print(PAGE.replace("__SAMPLES__", samples.replace("<", r"\u003c")))
