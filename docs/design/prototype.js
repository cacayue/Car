/* 设计原型。只路由固定画面和教学分镜；不是规则引擎、正式关卡或存档实现。 */
const app = document.querySelector('#app');
const phone = document.querySelector('#phone');
document.body.classList.toggle('phone-only', new URLSearchParams(location.search).has('phone'));

const iconPaths = {
  back:'M19 12H5m6-6-6 6 6 6', onward:'M5 12h14m-6-6 6 6-6 6',
  play:'M8 5v14l12-7z', grid:'M4 4h6v6H4zm10 0h6v6h-6zM4 14h6v6H4zm10 0h6v6h-6z',
  settings:'M12 8.8a3.2 3.2 0 1 0 0 6.4 3.2 3.2 0 0 0 0-6.4zM10 3h4l.7 2.7 2 .9 2.5-1.3 2 3.4-1.9 2v2.6l1.9 2-2 3.4-2.5-1.3-2 .9L14 21h-4l-.7-2.7-2-.9-2.5 1.3-2-3.4 1.9-2v-2.6l-1.9-2 2-3.4 2.5 1.3 2-.9z',
  check:'m5 12 4 4L19 6', lock:'M6 10h12v10H6zm2 0V7a4 4 0 0 1 8 0v3m-4 4v2',
  undo:'M9 5 4 10l5 5m-5-5h10a5 5 0 0 1 0 10h-3',
  pause:'M9 5H6v14h3zm9 0h-3v14h3z', restart:'M20 5v6h-6m6 0a8 8 0 1 0-1.6 6.2',
  info:'M12 11v5m0-8h.01M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z',
  warn:'M10.2 5.3 3.8 17a1.4 1.4 0 0 0 1.2 2h14a1.4 1.4 0 0 0 1.2-2L13.8 5.3a2 2 0 0 0-3.6 0zM12 9v4m0 3h.01',
  bloom:'M12 12c-5.8 0-6.4-7.6 0-7.6 6.4 0 5.8 7.6 0 7.6zm0 0c0-5.8 7.6-6.4 7.6 0 0 6.4-7.6 5.8-7.6 0zm0 0c5.8 0 6.4 7.6 0 7.6-6.4 0-5.8-7.6 0-7.6zm0 0c0 5.8-7.6 6.4-7.6 0 0-6.4 7.6-5.8 7.6 0z',
  file:'M6 3h8l4 4v14H6zM14 3v5h4M9 12h6m-6 4h6'
};
const ico = name => `<svg class="icon" viewBox="0 0 24 24" aria-hidden="true"><path d="${iconPaths[name]}"/></svg>`;
const marks = [
  ['深蓝','菱形','M5 .5 9.5 5 5 9.5.5 5z'],
  ['黄','太阳','M5 .4 6.3 3.6 9.6 5 6.3 6.4 5 9.6 3.7 6.4.4 5 3.7 3.6z'],
  ['粉','方形','M1 1h8v8H1z'],
  ['叶绿','叶形','M1 9C.4 4.3 3.1 1.1 9 1 8.9 6.9 5.7 9.6 1 9z'],
  ['米白','环形','M5 .7a4.3 4.3 0 1 0 0 8.6A4.3 4.3 0 0 0 5 .7zm0 2a2.3 2.3 0 1 1 0 4.6 2.3 2.3 0 0 1 0-4.6z'],
  ['蓝','三角','M5 .6 9.7 9H.3z'],
  ['红','圆点','M5 .8a4.2 4.2 0 1 0 0 8.4A4.2 4.2 0 0 0 5 .8z'],
  ['绿','十字','M3.4 .7h3.2v2.7h2.7v3.2H6.6v2.7H3.4V6.6H.7V3.4h2.7z']
];
const mark = c => `<svg viewBox="0 0 10 10" aria-hidden="true"><path fill-rule="evenodd" d="${marks[c][2]}"/></svg>`;
const chip = c => `<span class="color-mark b${c}">${mark(c)}</span>`;
const item = (color, seats) => ({color,seats});
const shortName = ['等一等','山茶花窗'];
const sequenceView = {
  '':             {queue:[[item(5,1),item(6,10)],[item(7,1)]],slots:[null,null],left:12,next:[6,5,7],hint:'试试左列的蓝车。被围住的格子要等外圈打开。'},
  'L':            {queue:[[item(6,10)],[item(7,1)]],slots:[item(5,1),null],left:12,next:[6,5,7],hint:'蓝格还被围着。让红车先打开外圈。'},
  'R':            {queue:[[item(5,1),item(6,10)],[]],slots:[item(7,1),null],left:12,next:[6,5,7],hint:'绿格还在里面：没有露出来的格要继续等。'},
  'LL':           {queue:[[],[item(7,1)]],slots:[null,null],left:1,next:[7],hint:'红车清出一条路，只剩右列能接的绿格。'},
  'LR':           {queue:[[item(6,10)],[]],slots:[item(5,1),item(7,1)],left:12,next:[6,5,7],hint:'红车仍在队首，两个车位都被占住。'},
  'RL':           {queue:[[item(6,10)],[]],slots:[item(7,1),item(5,1)],left:12,next:[6,5,7],hint:'红车仍在队首，两个车位都被占住。'},
  'LLR':          {queue:[[],[]],slots:[null,null],left:0,next:[],hint:'所有格子已经接走。'}
};
const tutorialCells = [6,6,6,6,6,5,7,6,6,6,6,6];

/* 原创花窗图形：8 瓣遮罩、浅色高光和外饰。只服务画面审查。 */
function flowerArtwork(){
  const n=28;
  const field = (x,y) => {
    const u=x-13.5, v=y-13.5, r=Math.hypot(u,v), theta=Math.atan2(v,u);
    const lobe=Math.cos(8*theta);
    const edge=10.55+2.37*lobe+.28*Math.cos(16*theta);
    if (r > edge) return -1;
    if (r < 2.65) return r<1.1?1:4;
    if (r < 4.35) return 3;
    if (r < 5.2) return 0;
    if (r<5.95 && lobe<-.15) return 3;
    if (r<7.2 && lobe<-.72) return 0;
    const axial = Math.cos(4*theta)>0;
    if (r>8.4 && r<10.75 && lobe>.66) return 4;
    return axial?1:2;
  };
  return Array.from({length:n*n},(_,i)=>{
    const x=i%n,y=Math.floor(i/n), c=field(x,y);
    if (c>=0 && [[1,0],[-1,0],[0,1],[0,-1]].some(([dx,dy])=>field(x+dx,y+dy)<0)) return 0;
    const a=Math.abs(x-13.5),b=Math.abs(y-13.5);
    if(c<0 && ((a===10.5&&b===10.5)||(a===11.5&&b===10.5)||(a===10.5&&b===11.5))) return 1;
    if(c<0 && a===11.5 && b===11.5) return 0;
    return c;
  });
}
const flowerCells = flowerArtwork();
const flowerTotal = flowerCells.filter(c=>c>=0).length;
const flowerQueues = [
  [item(1,8),item(2,7)],[item(2,10),item(4,12)],[item(0,12),item(1,8)],[item(3,4),item(0,9)],[item(4,8),item(3,6)]
];

const groups = [
  ['入口',[['home','01','首次首页'],['resume','02','继续首页'],['levels','03','十关列表']]],
  ['出车',[['tutorial','04','教学开局'],['wait','05','蓝车等待'],['linked','06','连锁清场'],['flower','07','五列花纹']]],
  ['局面与结算',[['pause','08','暂停'],['restart','09','重开确认'],['loss','10','堵车'],['win','11','第 1 关胜利'],['final','12','第 10 关完成']]],
  ['恢复',[['restored','13','恢复到稳定局面'],['save','14','保存失败'],['bad','15','异常存档']]]
];
const notes = {
  home:'首次玩家从教学关开始；设置入口内可阅读玩法说明。', resume:'有进行中的快照时，主按钮显示关名；选关仍可直接进入。',
  levels:'十张卡片；文字与图标区分已完成、可玩、未解锁。', tutorial:'可按左、左、右体验连锁胜利；按右、左可体验堵车和撤销。',
  wait:'蓝车占一个车位，棋盘仍有 12 格。现在左列队首是红 10。', linked:'红车打开外圈，先前等待的蓝车也离场。只剩右列绿 1。',
  flower:'28 × 28 原创花窗。车位与车道从左对齐；以 0 步、五个空位开始；点第 4 列可看叶绿车等待。',
  pause:'面板开启时，背景不可操作。关闭后回到同一个稳定局面。',
  restart:'明确提示只重开本关，已完成和最高解锁进度保留。',
  loss:'确认结算后才展示堵车。主操作撤销一手，保留原棋盘。',
  win:'第 1 关完成并解锁第 2 关；也可直接返回选关。', final:'试玩最后一关只显示返回选关；列表止于第 10 关。',
  restored:'恢复后显示 11 / 12，右列绿车仍在。可点右列完成。',
  save:'保留 0 / 12、蓝车与原队首。点击重试固定演示存储恢复后只提交一次。',
  bad:'继续时无法回放存档。说明原因；只有主动确认重开才开启新一局。'
};
const stages = Object.fromEntries(groups.flatMap(([,entries])=>entries.map(([id,,label])=>[id,label])));
const nav = document.querySelector('#scenario-nav');
nav.innerHTML = groups.map(([label,entries])=>`<div class="scenario-group"><h3>${label}</h3><div class="scenario-list">${entries.map(([id,n,name])=>`<a href="#${id}"><span>${n}</span>${name}</a>`).join('')}</div></div>`).join('');

let screen, level, path, phase, panel, modalFrom, restoreFlag, playing, timer, noticeTimer, session, finished;
function boot(id){
  window.clearTimeout(timer);
  window.clearTimeout(noticeTimer);
  screen='game'; level=1; path=''; phase=0; panel=null; modalFrom='game'; restoreFlag=false; playing=null; session=null;
  finished=new Set();
  if(['resume','levels','flower','restart','bad'].includes(id)) finished.add(1);
  if(id==='home'||id==='resume'||id==='bad') screen='home';
  if(id==='levels') screen='levels';
  if(id==='resume') session={level:2,path:'',phase:1};
  if(id==='bad') {session={level:1,invalid:true}; panel='bad';}
  if(id==='flower'||id==='restart') {level=2;phase=id==='restart'?1:0;}
  if(['wait','pause','save'].includes(id)) path='L';
  if(id==='linked'||id==='restored') path='LL';
  if(id==='restored') restoreFlag=true;
  if(id==='pause'||id==='restart'||id==='save') panel=id;
  if(id==='loss') {path='RL';panel='loss';}
  if(id==='win') {path='LLR';finished.add(1);panel='win';}
  if(id==='final') {level=10;phase=4;finished=new Set(Array.from({length:10},(_,i)=>i+1));panel='win';}
  nav.querySelectorAll('a').forEach(a=>{if(a.hash==='#'+id) a.setAttribute('aria-current','page');else a.removeAttribute('aria-current');});
  document.querySelector('#scene-title').textContent=stages[id];
  document.querySelector('#scene-note').textContent=notes[id];
  document.querySelector('#screen-link').href='?phone#'+id;
  render(Boolean(panel));
}
const route = () => boot(Object.hasOwn(stages,location.hash.slice(1))?location.hash.slice(1):(document.body.classList.contains('phone-only')?'home':'flower'));
window.addEventListener('hashchange',route);

function btn(label,action,kind='primary',glyph=''){
  return `<button class="btn ${kind}" data-action="${action}">${glyph?ico(glyph):''}${label}</button>`;
}
const iconButton = (label,action,glyph) => `<button class="icon-button" data-action="${action}" aria-label="${label}">${ico(glyph)}</button>`;
const mainHeading = title => `<header class="simple-head">${iconButton('返回首页','home','back')}<h2>${title}</h2><span></span></header>`;
const titleFor = n => shortName[n-1] || `第 ${n} 关`;
const no = n => String(n).padStart(2,'0');
function home(){
  const playText=session?'继续游戏':'开始游戏';
  const sub=session?`第 ${no(session.level)} 关 · ${titleFor(session.level)}`:finished.size===10?'从选关重玩已完成关卡':finished.size?'从当前可玩关开始':'第 01 关 · 等一等';
  return `<div class="page home">
   <header class="home-top"><div class="wordmark"><b>✳</b>CAR</div>${iconButton('设置','settings','settings')}</header>
   <section class="home-main"><h2>花路<span>.</span></h2><p class="home-tagline">一条车道，一朵格子花。</p>
   <img class="home-art" src="home-illustration.svg" alt="小车沿金色弯道驶过原创八瓣花纹"></section>
   <div class="home-entry"><button class="btn primary" data-action="start"><span>${playText}<small>${sub}</small></span>${ico('onward')}</button>
   ${btn('选关','levels','secondary','grid')}</div>
   <p class="home-credit"><span>十关试玩 · 可离线游玩</span><strong>CAR / 01–10</strong></p>
  </div>`;
}
function levelCards(){
  const playable=Math.min(10,Math.max(0,...finished)+1);
  return `<div class="page select-page">${mainHeading('选关')}
   <section class="chapter"><picture aria-hidden="true">${boardSvg(flowerCells,28,28,'小型花窗',false)}</picture><p>十关试玩</p><h3>花路车队</h3>
   <div class="chapter-track"><span>${finished.size} / 10 已完成</span><div class="progress-track" aria-hidden="true"><i style="--progress:${finished.size*10}%"></i></div></div></section>
   <div class="select-guide" aria-hidden="true"><span>${ico('check')}已完成</span><span>${ico('play')}可玩</span><span>${ico('lock')}未解锁</span></div>
   <div class="level-list">
    ${Array.from({length:10},(_,j)=>{
      const n=j+1;
      const done=finished.has(n), open=n<=playable;
      const state=done?'已完成':open?'可玩':'未解锁';
      const text=shortName[j]||`第 ${n} 关`;
      return `<button class="level-card ${done?'done':open?'active':'locked'}" data-action="enter:${n}" aria-label="第 ${n} 关${shortName[j]?'，'+text:''}，${state}" ${open?'':'disabled'}><span class="num">${no(n)}</span><span class="card-copy"><strong>${text}</strong><small>${state}</small></span>${ico(done?'check':open?'play':'lock')}</button>`;
    }).join('')}
   </div><p class="select-tail">${finished.size===10?'十关已完成，可重玩任意一关。':'完成当前关，即可解锁下一关。'}</p></div>`;
}
function settings(){
  return `<div class="page">${mainHeading('设置')}<section class="settings-body"><h3>玩法说明</h3><p>让对的车先出发，把棋盘上的格子接走。</p><ol><li>点车道，队首车辆驶入第一个空车位。</li><li>汽车只接同色、从外侧能碰到的格子。座位坐满就会离开。</li><li>堵车时可以撤销上一手，或重开本关。</li></ol></section></div>`;
}
function boardSvg(cells,w,h,label,detail=true){
  const unit=10;
  const isBig=w===28, id=detail?'grid':'grid-mini';
  const shape=cells.map((c,i)=>{
    if(c<0) return '';
    const x=(i%w)*unit, y=Math.floor(i/w)*unit;
    const etched = isBig && detail;
    const tile=`<rect class="b${c}" style="fill:var(--tile)" ${isBig&&c===0?'stroke="#8ea098" stroke-width=".51"':''} x="${x+.44}" y="${y+.44}" width="9.12" height="9.12" rx="${isBig?.85:1.4}"/>`;
    const texture = etched ?
      `<g class="b${c}" style="fill:var(--glyph);opacity:${c===0?.42:.30}" transform="translate(${x+3.5} ${y+3.5}) scale(.30)"><path fill-rule="evenodd" d="${marks[c][2]}"/></g>` :
      (!isBig&&c>=5?`<g class="b${c}" style="fill:var(--glyph);opacity:.82" transform="translate(${x+3.1} ${y+3.1}) scale(.38)"><path d="${marks[c][2]}"/></g>`:'');
    return tile+texture;
  }).join('');
  return `<svg class="board-svg" viewBox="0 0 ${w*unit} ${h*unit}" role="img" aria-label="${label}">
    <defs><pattern id="${id}" width="10" height="10" patternUnits="userSpaceOnUse"><rect x=".45" y=".45" width="9.1" height="9.1" rx="1" fill="${isBig?'#2a483d':'#3b594b'}" stroke="${isBig?'#3b584b':'#62745e'}" stroke-width=".35"/></pattern></defs>
    <rect width="100%" height="100%" fill="url(#${id})"/>${shape}</svg>`;
}
function car({color:c,seats:n}, parked=false){
  return `<span class="car b${c} ${parked?'is-parked':''}" aria-hidden="true">
    <svg class="car-shape" viewBox="0 0 64 34">
      <path d="M3 16q1-4 8-4L19 4h19q6 0 10 6l3 4 8 3q3 1 3 5v6H3z" fill="currentColor" stroke="#1d3028" stroke-width="1.7" stroke-linejoin="round"/>
      <path class="car-window" d="m14 13 6-6h10v6zm19-6h4q6 0 10 6H33z" fill="#fcf0d4" stroke="#29372e" stroke-width="1.05" stroke-linejoin="round"/>
      <path class="car-line" d="M6 19h13m35-1h3" stroke="#ffedcb" stroke-opacity=".88" stroke-width="1.2" stroke-linecap="round"/>
      <circle cx="15" cy="28" r="4.8" fill="#203028"/><circle cx="52" cy="28" r="4.8" fill="#203028"/>
      <circle cx="15" cy="28" r="1.55" fill="#f0dfb9"/><circle cx="52" cy="28" r="1.55" fill="#f0dfb9"/>
    </svg><span class="car-symbol">${mark(c)}</span><b class="car-meta">${n}</b></span>`;
}
function sceneData(){
  if(level===1){
    const f=sequenceView[path];
    const cells=f.left===12?tutorialCells:f.left===1?tutorialCells.map(c=>c===7?7:-1):tutorialCells.map(()=>-1);
    return {...f,cells,w:4,h:3,total:12,turn:path.length};
  }
  const empty=phase===4;
  const cells=empty?flowerCells.map(()=>-1):flowerCells;
  const slots=[phase===1?item(3,4):null,null,null,null,null];
  const queue=empty?Array.from({length:5},()=>[]):flowerQueues.map((q,i)=>phase===1&&i===3?q.slice(1):q);
  const left=cells.filter(c=>c>=0).length;
  return {queue,slots,left,total:flowerTotal,cells,w:28,h:28,turn:phase===4?41:phase,next:[0,1,2,3,4]};
}
function game(){
  const f=sceneData(), tiny=level===1, occupied=f.slots.filter(Boolean).length, collected=f.total-f.left;
  const mode=tiny?'tutorial-board':'flower-board';
  const name=level===10?'花路终点':titleFor(level);
  const colorRows=f.next.map(c=>{
    const count=f.cells.filter(v=>v===c).length;
    return `<span class="chip" aria-label="${marks[c][0]}，剩余 ${count} 格">${chip(c)}<strong>${count}</strong></span>`;
  }).join('');
  return `<div class="page game">
   <header class="game-head">
    <div class="game-heading">${iconButton('返回（暂停）','pause','back')}
     <div><p class="level-kicker">第 ${no(level)} 关</p><h2>${name}</h2></div>
     <span class="step-count"><b>${no(f.turn)}</b>出车步</span>
    </div>
    <div class="progress-label"><span>已收集</span><span class="ratio">${collected} / ${f.total}</span></div>
    <div class="progress-track" role="progressbar" aria-label="已收集格数" aria-valuenow="${collected}" aria-valuemax="${f.total}"><i style="--progress:${100*collected/f.total}%"></i></div>
   </header>
   <div class="game-flow">
    <div class="board-frame ${mode}">${boardSvg(f.cells,f.w,f.h,`棋盘，${f.w} 列 ${f.h} 行，剩余 ${f.left} 格`)}</div>
    <div class="palette" aria-label="颜色余量">${colorRows||'<span class="chip">棋盘已清空</span>'}</div>
    ${tiny?`<p class="tutorial-callout" aria-live="polite">${ico(restoreFlag?'check':'info')}${restoreFlag?'已恢复上次进度。只剩 1 格，右列可出车。':f.hint}</p>`:''}
    <section class="parking-section" aria-label="停车位">
      <div class="group-head"><strong>停车位</strong><span class="parking-count">${occupied} / ${f.slots.length} 已停靠</span></div>
      <div class="align-grid ${tiny?'two':''}">${f.slots.map((v,i)=>`<div class="slot ${v?'occupied':''}" aria-label="${i+1} 号车位，${v?marks[v.color][0]+'车，余 '+v.seats+' 座':'空位'}"><span class="slot-index">${i+1}</span>${v?car(v,true):'<span class="slot-empty-mark" aria-hidden="true"></span>'}</div>`).join('')}</div>
    </section>
    <section class="lanes-section" aria-label="车道">
     <div class="group-head"><strong>车道</strong><span>${playing!==null?'出车中…':'点击整列出车'}</span></div>
     <div class="align-grid ${tiny?'two':''}">${f.queue.map(([front,next],i)=>{
       const laneName=tiny?(i===0?'左列':'右列'):`第 ${i+1} 列`;
       const desc=front?`${laneName}，${marks[front.color][0]}车，余 ${front.seats} 座，${next?'下一辆 '+marks[next.color][0]+'车 '+next.seats+' 座':'无下一辆'}`:`${laneName}，空列`;
       return `<button class="lane ${playing===i?'is-playing':''} ${tiny&&((i===0&&(path===''||path==='L'))||(i===1&&path==='LL'))?'suggested':''}" data-action="lane:${i}" aria-label="${desc}" ${!front||playing!==null||panel?'disabled':''}>
        <span class="lane-id">${tiny?laneName:no(i+1)}</span>
        ${front?car(front):'<span class="lane-empty">空列</span>'}
        ${front?`<span class="lane-next">${next?`<span class="next-arrow" aria-hidden="true">↳</span>${chip(next.color)}${next.seats}`:'—'}</span>`:''}
       </button>`;
     }).join('')}</div>
    </section>
   </div>
   <nav class="game-toolbar" aria-label="游戏操作">
    <button class="tool" data-action="undo" ${f.turn===0||playing!==null||panel?'disabled':''}>${ico('undo')}撤销</button>
    <button class="tool" data-action="pause">${ico('pause')}暂停</button>
    <button class="tool" data-action="restart" ${playing!==null||panel?'disabled':''}>${ico('restart')}重开</button>
   </nav>
  </div>`;
}
const sheetCopy={
  pause:()=>({title:'已暂停',sub:`第 ${no(level)} 关 · ${titleFor(level)}`,glyph:'pause',body:'这一手已结算。继续时，从现在的棋盘接着玩。',buttons:[['继续游戏','close','primary','play'],['重开本关','restart','secondary'],['回首页','leave','text-btn']]}),
  restart:()=>({title:'重开本关？',sub:`第 ${no(level)} 关 · ${titleFor(level)}`,glyph:'restart',body:'车队和棋盘回到开局。已完成关卡与解锁进度会保留。',buttons:[['保留本局','cancelReset','primary'],['确认重开','reset','secondary']]}),
  loss:()=>({title:'堵车了',sub:`第 ${no(level)} 关 · ${sceneData().slots.length} 个车位已满`,glyph:'warn',tone:'warning',body:'车位已满，没有车能继续接客。撤销上一手，再换一列试试。',buttons:[['撤销一步','undo','primary','undo'],['重开本关','restart','secondary'],['回首页','leave','text-btn']]}),
  win:()=>level===10?
    ({title:'本版完成',sub:'第 10 关 · 花路终点',glyph:'bloom',tone:'success',body:'十关试玩到站。已完成关卡可以从选关重玩。',buttons:[['返回选关','levels','primary','grid']]}):
    ({title:'通关了！',sub:`第 ${no(level)} 关 · ${titleFor(level)}`,glyph:'bloom',tone:'success',body:`棋盘已清空。第 ${no(level+1)} 关可玩。`,buttons:[['下一关','next','primary','onward'],['返回选关','levels','secondary']]}),
  save:()=>({title:'这一步未保存',sub:'存储空间不足',glyph:'file',tone:'warning',body:'棋盘和车队仍是出车前的样子。释放空间后，重试这一步。',buttons:[['重试','retry','primary','restart'],['暂不重试','close','secondary']]}),
  bad:()=>({title:'无法恢复这一局',sub:'存档异常 · 第 01 关',glyph:'warn',tone:'warning',body:'存档中有不存在的车道，原存档已保留。你可以重新开始本关。',buttons:[['重开本关','badconfirm','primary'],['回首页','close','secondary']]}),
  badconfirm:()=>({title:'重新开始第 01 关？',sub:'存档异常',glyph:'restart',body:'从 12 格和两个空车位重新开始。已完成关卡保持不变。',buttons:[['确认重开','badreset','primary'],['返回','backBad','secondary']]})
};
function sheet(){
  const f=sheetCopy[panel]();
  const floating=panel==='pause'||panel==='save';
  return `<div class="sheet-wrap ${floating?'float-wrap':''}"><section class="sheet ${f.tone||''}" role="dialog" tabindex="-1" aria-modal="true" aria-labelledby="sheet-title" aria-describedby="sheet-body">
   <header class="sheet-head"><div class="sheet-stamp">${ico(f.glyph)}</div>
   <div><div class="sheet-kicker">${f.sub}</div><h2 id="sheet-title">${f.title}</h2></div></header>
   <p id="sheet-body">${f.body}</p><div class="sheet-actions">${f.buttons.map(args=>btn(...args)).join('')}</div></section></div>`;
}
function render(focusDialog=false,focusKey=null){
  const flowPosition=app.querySelector('.game-flow')?.scrollTop||0;
  const page=screen==='home'?home():screen==='levels'?levelCards():screen==='settings'?settings():game();
  app.innerHTML=`<div class="app" ${panel?'inert':''}>${page}</div>${panel?sheet():''}`;
  phone.classList.toggle('is-modal',Boolean(panel)&&panel!=='pause'&&panel!=='save');
  if(flowPosition && screen==='game') app.querySelector('.game-flow').scrollTop=flowPosition;
  if(focusDialog) app.querySelector('.sheet')?.focus({preventScroll:true});
  if(focusKey) [...app.querySelectorAll('button')].find(el=>el.dataset.action===focusKey&&!el.disabled)?.focus({preventScroll:true});
  document.querySelector('#studio-actions').innerHTML=screen==='game' && !panel && !document.body.classList.contains('phone-only')?
    '<button data-studio="exit">模拟离开并重开应用</button>':'';
}
function openLevel(n){
  const prior=session?.level===n&&!session.invalid?session:null;
  screen='game'; level=n; path=prior?.path||''; phase=prior?.phase||0; panel=null; playing=null;restoreFlag=false;
  if(n!==1&&n!==2&&n!==10) announceAfterRender(`第 ${n} 关以五列样图代示，正式内容由关卡包提供。`);
  else render();
}
function start(){
  if(session?.invalid){panel='bad';render(true);return;}
  if(session){
    const prior=session;openLevel(prior.level);
    restoreFlag=prior.level===1 && path==='LL';
    render();return;
  }
  if(finished.size===10){screen='levels';panel=null;render();return;}
  openLevel(Math.min(10,Math.max(0,...finished)+1));
}
function commitTransition(target){
  if(level===1){
    path=target;
    if(path==='LLR'){finished.add(1);session=null;panel='win';}
    if(path==='LR'||path==='RL') panel='loss';
  }else phase=target;
}
function settle(){
  if(playing===null) return;
  window.clearTimeout(timer);
  playing=null;
}
function dispatch(i){
  const f=sceneData();
  if(playing!==null||panel||!f.queue[i]?.length) return;
  let target;
  if(level===1) {
    target=path+(i===0?'L':'R');
    if(!Object.hasOwn(sequenceView,target)) return;
  } else {
    if(i!==3||phase!==0){announceAfterRender(phase===0?'五列样图：点第 4 列可预览叶绿车等待。':'五列样图：撤销后可重看第 4 列出车。');return;}
    target=1;
  }
  restoreFlag=false;
  playing=i;
  commitTransition(target);
  const terminal=panel;
  if(terminal) panel=null;
  // 上屏前保持上一张固定分镜。审查用短过渡，不作为实际动画时长证据。
  const shown=level===1?target.slice(0,-1):0;
  const committed={path,phase};
  if(level===1) path=shown;else phase=shown;
  const finish=()=>{
    path=committed.path;phase=committed.phase;playing=null;panel=terminal;
    render(Boolean(panel));
  };
  pendingFinish=finish;
  render();
  timer=window.setTimeout(finish,window.matchMedia('(prefers-reduced-motion: reduce)').matches?0:420);
}
let pendingFinish=null;
function advanceToCommitted(){
  if(playing===null) return;
  settle();
  pendingFinish?.();
  pendingFinish=null;
}
function remember(){
  if(level===1&&path==='LLR'||phase===4){session=null;return;}
  session={level,path,phase};
}
function leave(){
  advanceToCommitted();
  remember();screen='home';panel=null;render();
}
function announceAfterRender(message){
  window.clearTimeout(noticeTimer);
  render();
  const notice=document.createElement('p');notice.className='status-toast';notice.setAttribute('role','status');notice.textContent=message;app.append(notice);
  noticeTimer=window.setTimeout(()=>notice.remove(),3000);
}
function handle(action){
  if(action.startsWith('enter:')){openLevel(Number(action.split(':')[1]));return;}
  if(action.startsWith('lane:')){dispatch(Number(action.split(':')[1]));return;}
  switch(action){
    case 'home': screen='home';panel=null;render();break;
    case 'levels': screen='levels';panel=null;render();break;
    case 'start': start();break;
    case 'settings': screen='settings';render();break;
    case 'close': panel=null;render(false,screen==='home'?'start':'pause');break;
    case 'pause': advanceToCommitted();if(!panel){panel='pause';render(true);}break;
    case 'restart': modalFrom=panel||'game';panel='restart';render(true);break;
    case 'cancelReset': panel=modalFrom==='game'?null:modalFrom;render(Boolean(panel),panel?null:'restart');break;
    case 'reset': panel=null;path='';phase=0;restoreFlag=false;remember();render();break;
    case 'undo': if(playing===null) {panel=null;path=path.slice(0,-1);phase=0;restoreFlag=false;render();}break;
    case 'next': openLevel(level+1);break;
    case 'leave': leave();break;
    case 'retry': panel=null;dispatch(0);break;
    case 'badconfirm': panel='badconfirm';render(true);break;
    case 'backBad': panel='bad';render(true);break;
    case 'badreset': session=null;openLevel(1);break;
  }
}
app.addEventListener('click',event=>{
  const button=event.target.closest('[data-action]');
  if(!button||button.disabled||button.closest('[inert]')) return;
  handle(button.dataset.action);
});
document.querySelector('#studio-actions').addEventListener('click',event=>{if(event.target.closest('[data-studio="exit"]')) leave();});
window.addEventListener('keydown',event=>{
  if(event.key==='Tab'&&panel){
    const buttons=[...app.querySelectorAll('.sheet button')];
    if(event.shiftKey&&(document.activeElement===buttons[0]||!buttons.includes(document.activeElement))){event.preventDefault();buttons.at(-1)?.focus();}
    if(!event.shiftKey&&(document.activeElement===buttons.at(-1)||!buttons.includes(document.activeElement))){event.preventDefault();buttons[0]?.focus();}
  }
  if(event.key!=='Escape') return;
  if(panel==='pause'||panel==='save'||panel==='bad') handle('close');
  else if(panel==='restart') handle('cancelReset');
  else if(panel==='badconfirm') handle('backBad');
  else if(!panel&&screen==='game') handle('pause');
});
route();
