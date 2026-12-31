from pathlib import Path
import json,os
os.chdir(Path(__file__).resolve().parent)
red,green,orange,blue,gray='#D9383A','#22C55E','#F59E0B','#2563EB','#6B7280'
paths=dict(
back='M20 12H4m7-7-7 7 7 7',arrow='M4 12h16m-7-7 7 7-7 7',next='M9 5l7 7-7 7',down='M6 9l6 6 6-6',plus='M5 12h14M12 5v14',check='M5 12l4.6 4.6L19 7',
today='M5 5h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V7q0-2 2-2M8 3v4m8-4v4M3 10h18M8 15l3 3 5-5',
line='M8 5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M5.5 8v8M8 19a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M12 4h9m-9 4h6m-6 9h9m-9 4h6',
ai='M12 2c1.2 6.6 3 8.6 9 10-6 1.4-7.8 3.4-9 10-1.2-6.6-3-8.6-9-10 6-1.4 7.8-3.4 9-10M20 2v5m-2.5-2.5h5M4 18v4m-2-2h4',
me='M16 7a4 4 0 1 1-8 0 4 4 0 1 1 8 0M4 21v-2a8 6 0 0 1 16 0v2Z',
box='M3 7l9-5 9 5v10l-9 5-9-5ZM3 7l9 5 9-5M12 12v10M7.5 4.5l9 5',
clock='M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0M12 7v5l3 2',warn='M10 4q2-3 4 0l8 14q1 3-2 3H4q-3 0-2-3ZM12 9v5m0 3v.2',
cam='M3 7h4l2-3h6l2 3h4q1 0 1 2v10q0 1-2 1H4q-2 0-2-2V9q0-2 1-2M16 13a4 4 0 1 1-8 0 4 4 0 1 1 8 0',
edit='M4 16 17 3l4 4L8 20l-5 1Zm10-10 4 4',copy='M10 8h9q2 0 2 2v9q0 2-2 2h-9q-2 0-2-2v-9q0-2 2-2M15 5V3H3v12h2',
cloud='M6 19a5 5 0 0 1 0-10A7 7 0 0 1 19 10a4.5 4.5 0 0 1-1 9Zm3-6 2 2 4-4',
server='M3 4h18v6H3ZM3 14h18v6H3ZM6 7h1m-1 10h1',bell='M4 17h16l-2-4V9a6 6 0 0 0-12 0v4ZM10 20q2 3 4 0M12 2v1',
update='M20 10a8.5 8.5 0 1 0 0 5M20 4v6h-6M12 7v9m-3-3 3 3 3-3',
switch='M3 8h17l-4-4m5 12H4l4 4',export='M12 2v13m-5-5 5 5 5-5M4 15v6h16v-6',
send='M12 20V4m-7 7 7-7 7 7',mic='M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0ZM5 11a7 7 0 1 0 14 0M12 18v4',
doc='M8 4H4v17h16V4h-4M8 2h8v5H8ZM8 11h8m-8 5h5',pill='M4 12l8-8a5.66 5.66 0 0 1 8 8l-8 8a5.66 5.66 0 0 1-8-8Zm4-4 8 8',
heart='M12 21 3 12C-2 4 8 0 12 7c4-7 14-3 9 5ZM3 12h5l2-3 3 6 2-3h6',
logout='M10 4H4v16h6M9 12h12l-4-4m4 4-4 4',more='M5 12h.5m6 0h.5m6 0h.5')
def svg(s,w=24,h=None,v='0 0 24 24'):
 return f'<svg width="{w}" height="{h or w}" viewBox="{v}" xmlns="http://www.w3.org/2000/svg">{s}</svg>'
def i(k,w=20,c='currentColor'):
 return svg(f'<path d="{paths[k]}" fill="none" stroke="{c}" stroke-width="{3 if k in ("check","more") else 1.9}" stroke-linecap="round" stroke-linejoin="round"/>',w)
def row(a,b='',cl='',s=''):return f'<div class="row {cl}" style="{s}">{a}{b}</div>'
def stack(a,b):return f'<div><b>{a}</b><small>{b}</small></div>'
def tag(t,cl=''):return f'<span class="tag {cl}">{t}</span>'
def card(t,cl='',s=''):return f'<section class="{cl}" style="{s}">{t}</section>'
def btn(t,cl=''):return f'<div class="btn {cl}">{t}</div>'
def toggle():return '<span class="toggle"></span>'
def seg(t,n=0):return row(''.join(f'<div class="{"chosen" if j==n else ""}">{a}</div>' for j,a in enumerate(t.split('|'))),cl='seg')
def art(k,w=44):
 a={
 'pill':f'<g transform="rotate(40 32 32)"><rect x="20" y="6" width="24" height="52" rx="12" fill="white" stroke="{red}" stroke-width="3"/><path fill="{red}" d="M20 32V18a12 12 0 0 1 24 0v14Z"/><path stroke="#ffaaaa" stroke-width="4" stroke-linecap="round" d="M26 21v-4l2-4"/><path fill="#ffd6d6" d="M40 34v11q0 10-11 10l7-6V34Z"/></g>',
 'tab':'<ellipse cx="32" cy="36" rx="23" ry="19" fill="#e87979"/><ellipse cx="32" cy="30" rx="23" ry="19" fill="#ffa7a2"/><path d="M16 44 47 16" stroke="#fff" stroke-width="4"/>',
 'doc':'<rect x="11" y="9" width="42" height="50" rx="7" fill="#52b79d"/><rect x="16" y="15" width="32" height="38" rx="3" fill="white"/><rect x="23" y="5" width="18" height="14" rx="5" fill="#237e73"/><path d="M22 29h20m-20 7h13" stroke="#90d4c5" stroke-width="4"/><path d="M32 46l6 6 15-16" stroke="#24977f" fill="none" stroke-width="5"/>',
 'test':'<path d="M23 8v20L8 50q-4 8 5 8h38q9 0 5-8L41 28V8" fill="#b6d4ff"/><path d="M21 38 12 51q-2 4 3 4h34q5 0 3-4l-9-13Z" fill="#397af0"/><rect x="17" y="5" width="30" height="7" rx="3" fill="#397af0"/><g fill="white"><circle cx="31" cy="47" r="4"/><circle cx="37" cy="34" r="3"/></g>',
 'cam':'<path d="M15 18l7-10h19l7 10" fill="#b62232"/><rect x="3" y="16" width="58" height="39" rx="9" fill="#f25959"/><circle cx="32" cy="36" r="15" fill="white"/><circle cx="32" cy="36" r="10" fill="#344157"/><circle cx="35" cy="32" r="3" fill="#93bfff"/><rect x="48" y="21" width="8" height="4" rx="2" fill="white"/>',
 'box':'<rect x="15" y="14" width="34" height="45" rx="9" fill="#ffb3ad"/><rect x="14" y="5" width="36" height="12" rx="4" fill="#dc4143"/><path d="M15 25h34v24H15Z" fill="white"/><path d="M32 29v16m-8-8h16" stroke="#dc4143" stroke-width="6"/>',
 'edit':'<rect x="9" y="6" width="40" height="52" rx="6" fill="#ffda96"/><path d="M16 18h24M16 27h19m-19 9h11" stroke="white" stroke-width="4"/><path d="M26 46 51 13l9 7-25 33-13 6Z" fill="#ef942c"/><path d="m26 46 9 7-13 6Z" fill="#634834"/>'
 }
 return svg(a[k],w,v='0 0 64 64')
def tile(k,c='pink',w=30):return f'<span class="tile {c}">{art(k,w)}</span>'
status=row('<b>7:36</b>',svg('<path d="M1 5Q9-1 17 5L9 15ZM20 14 33 2v12Z" fill="#111827"/><rect x="39" y="3" rx="2" width="21" height="11" fill="none" stroke="#111827"/><path d="M62 6v5" stroke="#111827" stroke-width="2"/><rect x="41" y="5" width="16" height="7" rx="1"/>',63,16,'0 0 64 16'),'status')
def bar(t,n=-1,r=''):
 return row((i('back',24) if n<0 else '')+f'<h1>{t}</h1>',r,'bar '+('sub' if n<0 else ''))
def nav(n):
 return '<footer>'+''.join(f'<div class="{"active" if j==n else ""}"><span>{i(k,23)}</span>{t}</div>' for j,(k,t) in enumerate(zip(['today','line','ai','me'],['今日','时间线','AI问诊','我的'])))+'</footer>'
pages=[]
def save(name,title,body,n=-1,actions=''):
 pages.append((name,title))
 Path('html/'+name+'.html').write_text(f'<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>私人医生 · {title}</title><style>{Path("style.css").read_text()}</style><body>{status}<main>{body}</main>{actions}{nav(n) if n>=0 else ""}<div class="gesture"></div></body></html>')
drug='苯磺酸氨氯地平片'
met='二甲双胍缓释片'
stat='阿托伐他汀钙片'
today=bar('今日',0,row('<span class="muted">12月18日 · 周五</span>',f'<span class="alert">{i("box",25)}</span>', 'join','gap:18px'))
today+=card(''.join(f'<div class="day {"now" if j==6 else ""}">{t}<div class="dot">{i("check",16) if j<6 else "18"}</div></div>' for j,t in enumerate(['六','日','一','二','三','四','今天'])),'row week')
def task(k,t,d,left='',c='pink'):
 return row(tile(k,c)+stack(t+(tag('余 '+left+' 片','pink' if left=='6' else 'mint') if left else ''),d),'<div class="circle"></div>','task')
def group(time,items):
 return row(i('clock',19)+f'<b>{time}</b>',cl='time red join')+card(items+row(i('check',17)+'确认所有',cl='red all border'),'group')
today+=group('08:00',task('pill',drug,'5 mg · 1 片 · 口服','6')+task('doc','测量晨间血压','医嘱 · 静坐 5 分钟后测量',c='mint'))+group('12:30',task('test','复查血常规','市人民医院 · 门诊楼 2 层检验科',c='sky'))+group('20:00',task('tab',met,'0.5 g · 1 片 · 随晚餐服用','32')+task('pill',stat,'10 mg · 1 片 · 口服','24'))
save('01_today_feed','今日待办',today,0,f'<div class="fab">{i("plus",31)}</div>')
opts=[('cam','拍照识别病历','拍摄门诊病历或处方，自动提取信息','pink'),('edit','手动补录就诊 / 服药','补记就诊经过、用药时间和剂量','gold'),('doc','快捷记医嘱','记录医生建议，设置执行提醒','mint'),('test','新建检查 / 体检计划','安排复查时间、地点和检查项目','sky'),('box','新增药品与库存','录入药品规格、余量和补货阈值','pink')]
sheet='<div class="scrim"></div><div class="sheet"><div class="handle"></div>'+bar('快捷录入',-1,'<span class="muted">取消</span>')+''.join(card(tile(k,c,46)+stack(t,d)+(f'<span class="dot" style="background:{red}">{i("check",17)}</span>' if j==0 else '<div class="circle" style="border-color:#d7dce3"></div>'),'row option') for j,(k,t,d,c) in enumerate(opts))+btn(i('cam')+'打开相机')+'</div>'
save('02_quick_record','快捷录入',today,actions=sheet)
def kv(k,v):return row("<span>"+k+"</span>",v,"kv")
def blister():
 pills=''
 for j in range(20):
  x,y=20+j%10*34,21+j//10*33
  pills+=f'<circle cx="{x}" cy="{y}" r="13" fill="#d9dee5" stroke="white" stroke-width="2"/>'
  if j<6:pills+=f'<circle cx="{x}" cy="{y}" r="11" fill="#c6353a"/><circle cx="{x}" cy="{y-2}" r="10.6" fill="#f46261"/><path d="M{x-7} {y+5}l14-14" stroke="#ffbdbc" stroke-width="2"/>'
 return svg('<rect width="348" height="76" rx="13" fill="#edf0f4"/>'+pills,348,76,'0 0 348 76')
inv=bar('药品库存',-1,i('plus',24))+card(i('warn',21)+'<b>1 种药品余量不足，建议 3 天内续方补药</b>','pink row join','font-size:14px;padding:14px')
inv+=card(blister()+'<div class="track"><div style="background:var(--r);width:30%"></div></div>'+row(f'<b class="lead">{drug}　5 mg</b>',tag('余量不足','pink'),s='margin:15px 0 6px')+kv('当前剩余','<b><span class="red">6 片</span>（预计可用 6 天）</b>')+kv('低库存提醒阈值','<b>低于 10 片</b>')+kv('每日用量','<b>1 片</b>')+kv('补货提醒',toggle())+'<div style="height:10px"></div>'+btn(i('plus')+'补货入库'))
inv+=row('<b>其他在服药品</b>','<span class="muted">共 2 种</span>','heading')
for k,name,d,n in [('tab',met,'0.5 g',32),('pill',stat,'10 mg',24)]:
 inv+=card(row(tile(k)+stack(name,d+f' / 片　·　剩余 {n} 片'),tag(i('plus',15)+'1 盒','pink'),'','gap:12px')+f'<div class="track"><div style="width:{n*2}%"></div></div>',s='padding:16px')
save('03_medication_inventory','药品库存',inv)
def paper(w,h):
 text='<rect width="250" height="176" fill="#fffefa"/><g fill="#343638" font-family="Noto Serif CJK SC"><text x="125" y="23" text-anchor="middle" font-size="14" font-weight="bold">市人民医院　门诊病历</text>'
 for j,t in enumerate(['姓名：林晓宁　　性别：女　　年龄：46 岁','心血管内科　　　　　2026 年 12 月 16 日','主诉：高血压随访，偶有头晕。','查体：血压 132/82 mmHg，心率 72 次/分。','诊断：原发性高血压、2 型糖尿病。','处理：继续服用氨氯地平片 5 mg，每日一次。','　　　记录晨间血压，复查血常规。','　　　　　　　　　　　　　医师：陈明']):
  text+=f'<text x="13" y="{42+16*j}" font-size="9.3">{t}</text>'
 text+='</g><path d="M11 29h228M11 64h228M11 145h228" stroke="#757575" stroke-width=".6"/><g transform="translate(210 128) rotate(-20)" opacity=".6"><circle r="22" stroke="#d84b4b" stroke-width="2" fill="none"/><text text-anchor="middle" y="4" font-size="10" fill="#d84b4b">门诊部</text></g>'
 return f'<div class="paper" style="width:{w}px;height:{h}px">'+svg(text,h*1.18,h*.83,'0 0 250 176')+'</div>'
def ring():
 return svg('<circle cx="37" cy="37" r="32" stroke="#e6f6ec" fill="none" stroke-width="7"/><circle cx="37" cy="37" r="32" stroke="#22c55e" stroke-dasharray="189 202" stroke-linecap="round" transform="rotate(-90 37 37)" fill="none" stroke-width="7"/><text x="37" y="44" text-anchor="middle" font-size="20" font-weight="bold" fill="#111827">94%</text>',74,v='0 0 74 74')
timeline=bar('时间线',1,i('more',26))+card(ring()+stack('近 30 天服药依从率','11月18日 — 12月17日')+row('查看完整报告',i('next',16),'red join','font-size:13px;gap:2px'),'row')
timeline+=row(''.join(f'<b style="background:{red if j==0 else "white"};color:{"white" if j==0 else "#555e6d"};padding:8px 0;text-align:center;border-radius:22px;flex:1;font-size:14px">{t}</b>' for j,t in enumerate(['全部','就诊','服药','医嘱','检查'])))+'<div class="rail">'
def event(d,c,body):return f'<div class="event" style="color:{c}"><span>{d}</span></div>'+card(body)
timeline+=event('12月16日　周三 · 09:30',red,row(tag('就诊','pink')+'<b>市人民医院 · 心血管内科</b>',i('next',17,gray))+row('<div>'+tag(i('ai',14)+'AI 诊断','sky')+'<div style="font-size:14px;margin-top:5px">原发性高血压、2 型糖尿病</div><small>继续用药，监测晨间血压</small></div>',paper(85,67),s='margin-top:12px'))
timeline+=event('12月10日　周四 · 14:20',orange,row(tag('服药','gold')+'<b>用药调整</b>',i('next',17,gray))+row(tile('pill')+stack(drug,'遵医嘱从 2.5 mg 调至 5 mg，每日 1 次'),cl='join',s='margin-top:10px;font-size:14px'))
timeline+=event('12月05日　周六 · 10:00',blue,row(tag('检查','sky')+'<b>年度健康体检</b>',tag('待完成','gold'))+'<small style="margin-top:9px">预约 12月22日 08:30 · 市人民医院体检中心</small>')+'</div>'
save('04_medical_timeline','医疗事件时间线',timeline,1,card('<span style="font-size:14px">已选近 30 天 <b>12</b> 条事件</span>'+btn(i('ai',18)+'发起 AI 问诊'+i('arrow',16)),'row float'))
def dock(t):return f'<div class="row dock">{t}</div>'
ocr=bar('核对病历信息')+card(paper(348,200)+row(row(i('cloud',19)+'原图已保存至自建服务器',cl='green join',s='gap:5px;font-size:13px'),row(i('cam',18)+'重新拍摄',cl='red join',s='gap:5px;font-size:13px'),s='margin-top:12px'))
ocr+=row(i('ai',21,blue)+'<b class="lead">AI 识别结果</b>','<span class="muted">请核对后归档</span>','heading')
ocr+=card(''.join(row(stack('<small>'+k+'</small>','').replace('<small></small>',f'<b>{v}</b>'),i(icon,18,gray),'field') for k,v,icon in [('就诊时间','2026年12月16日　09:30','today'),('医院与科室','市人民医院 · 心血管内科','edit'),('诊断结果','原发性高血压、2 型糖尿病','edit'),('医嘱与用药建议','继续服用氨氯地平片 5 mg，每日 1 次。<br>记录晨间血压，复查血常规。','edit')])+row(stack('关联复查提醒','12月18日 12:30 · 复查血常规'),toggle(),'field'),s='padding:6px 16px')
save('05_ocr_visit_detail','病历识别核对',ocr,actions=dock(btn(i('check')+'确认归档到时间线')))
def dot(j,x,y,r=4.6):
 c=orange if j in [8,50] else '#c3cad4' if j==65 else 'white' if j in [15,89] else green
 return f'<circle cx="{x}" cy="{y}" r="{r}" fill="{c}" stroke="{red if c=="white" else "none"}" stroke-width="1.7"/>'
def matrix():
 s=''
 for half in range(2):
  y=half*104
  for j in range(15):
   d=half*15+j
   x=84+j*18.3
   s+=f'<text x="{x}" y="{y+16}" text-anchor="middle" fill="{gray}" font-size="11">{(17+d)%30+1}</text>'
  for a,t in enumerate(['氨氯地平','二甲双胍','阿托伐他汀']):
   h=y+35+a*24
   s+=f'<text y="{h+4}" font-size="12" fill="#414b59">{t}</text>'
   for j in range(15):s+=dot(a*30+half*15+j,84+j*18.3,h)
 return svg(s,348,208,'0 0 348 208')
def trend():
 s=''
 for j,l in enumerate([140,130,120]):
  y=12+j*28
  s+=f'<text x="0" y="{y+4}" font-size="11" fill="{gray}">{l}</text><path d="M29 {y}h315" stroke="#dde3ee" stroke-dasharray="4 4"/>'
 vals=[139,136,137,135,132,134,136,131,133,132,130,131,129,132,133,129,128,130,128,126,129,127,130,127,126,128,125,124,126,124]
 p=' '.join(f'{31+10.55*j},{12+2.8*(140-v)}' for j,v in enumerate(vals))
 s+=f'<defs><linearGradient id="fade" x2="0" y2="1"><stop stop-color="#2563eb" stop-opacity=".19"/><stop offset="1" stop-color="#2563eb" stop-opacity=".01"/></linearGradient></defs><polygon points="{p} 337,69 31,69" fill="url(#fade)"/><polyline points="{p}" stroke="#2563eb" fill="none" stroke-width="2.4" stroke-linejoin="round"/><circle cx="337" cy="57" r="4" fill="#2563eb"/>'
 return svg(s,348,76,'0 0 348 76')
report=bar('服药依从性报告')+seg('近 7 天|近 30 天|本月',1)
report+=card(row('<div><b style="font-size:42px;letter-spacing:-1.6px">94.4<span style="font-size:25px">%</span></b>　按时服药率</div>','<span class="muted">11月18日 — 12月17日</span>')+row(''.join(stack(f'<span style="color:{c}">{n}</span> <span style="font-size:12px">次</span>',t) for n,c,t in [(85,green,'按时服药'),(2,orange,'推迟'),(1,gray,'跳过')]),cl='stats',s='margin-top:8px'),s='padding:10px 16px 14px')
report+=card(row('<b class="lead">每日服药记录</b>','<span class="muted">90 次计划 · <b class="red">漏服 2 次</b></span>',s='margin-bottom:6px')+matrix()+row(''.join(f'<span>{svg(dot(j,6,6),12,v="0 0 12 12")}{t}</span>' for j,t in [(0,'已服'),(8,'推迟'),(65,'跳过'),(15,'漏服')]),cl='legend border join'))
report+=card(row('<b class="lead">血压趋势</b>','<span class="muted">收缩压 · mmHg</span>',s='margin-bottom:6px')+trend()+row('11/18<span>11/28</span><span>12/08</span>12/17',cl='muted join',s='justify-content:space-between;padding-left:22px;font-size:11px'))
save('06_adherence_report','服药依从性报告',report,actions=dock(btn(i('export',18)+'导出复诊 PDF','white')+btn(i('ai',18)+'带此报告问 AI')))
ai=bar('AI 问诊',2,i('more',26))+seg('自建服务器 AI|网页 AI 快捷复制').replace('chosen','chosen" style="color:#2563eb;flex:1.35;font-size:13px').replace('服务器 AI','服务器 AI · Codex/Gemini')
ai+=card(row(i('line',19,blue)+'<b>已按时间顺序注入病历</b>',row('调整范围',i('down',16),'blue join','gap:3px;font-size:13px'))+'<div style="font-size:13px;color:#445e89;margin-top:6px">2026-11 至 2026-12 · 12 条事件 + 近 30 天依从性报告</div>',s='background:#e9f1ff;padding:13px 14px')
ai+='<div style="text-align:center;font-size:12px;color:#868e99;margin:10px 0 10px">今天　07:36</div>'+card('昨晚忘了吃阿托伐他汀钙片，今天早上需要补吃吗？会影响降压药吗？',s='margin-left:69px;background:#2563eb;color:white;line-height:1.65;border-bottom-right-radius:4px;padding:12px 15px')
ai+=row(i('ai',22,blue)+'<b>私人医生</b>'+tag('Gemini','sky'),cl='join',s='margin:11px 0 8px')
ai+=card('''<b>先别加倍补服。</b>今早的降压药照常服用。
<p><b class="blue">今天怎么吃</b><br>① 阿托伐他汀钙片今晚 20:00 照常服 1 片，请核对药品说明书。<br>② 氨氯地平片仍按医嘱在 08:00 服用 5 mg，无需调整。</p>
<b class="blue">结合你的记录</b><br>12 月 16 日复诊记录提示高血压、2 型糖尿病。近 30 天按时服药率为 94.4%，可开启晚间二次提醒。'''+row(i('copy',16)+'复制完整时间线 Prompt',cl='blue join border',s='margin-top:12px;padding-top:11px;font-weight:bold;font-size:13px'),'bubble')
ai+='<div style="text-align:center;font-size:12px;color:#6b7280">AI 建议仅供参考，用药有疑问请咨询医生或药师</div>'
save('07_ai_consultation','AI 问诊',ai,2,card(i('mic',22,gray)+'<span class="muted">继续提问…</span><span class="dot" style="background:#2563eb;width:36px;height:36px">'+i('send')+'</span>','row float','border-radius:30px;bottom:104px'))
avatar=svg('<circle cx="32" cy="32" r="32" fill="#ffdfcd"/><path d="M11 56Q5 7 31 8Q55 5 54 56" fill="#393543"/><path d="M8 53Q30 33 56 53Q34 76 8 53" fill="#db5357"/><rect x="26" y="34" width="12" height="16" rx="6" fill="#efa78b"/><ellipse cx="32" cy="29" rx="14" ry="15" fill="#ffc5a4"/><path d="M16 29Q17 10 31 12Q48 9 48 28Q35 24 33 18Q30 25 16 29" fill="#393543"/><circle cx="26" cy="30" r="1.5"/><circle cx="38" cy="30" r="1.5"/><path d="M29 36q3 3 6 0" fill="none" stroke="#bc5054" stroke-width="1.6"/>',58,v='0 0 64 64')
profile=bar('我的',3)+card(row(avatar+stack('林晓宁　'+tag('Google 账号','sky'),'xiaoning.lin@example.com'),i('switch',22,gray))+row(row(i('cloud',19)+'云端已同步',cl='green join',s='gap:5px'),'<span>切换账号　｜　退出登录</span>','border muted',s='margin-top:12px;padding-top:10px'))
def setting(k,t,items,extra=''):
 return card(row(i(k,19)+f'<b class="lead">{t}</b>',cl='kv join')+''.join(kv(a,row(b+(i('next',14,'#a5aebb') if '<' not in b else ''),cl='muted join')) for a,b in items)+extra,'setting')
ok=tag(i('check',14)+'已开启','mint')
profile+=setting('ai','AI 接口配置',[('服务器 Base URL','https://ai.example.com'),('Token 状态',tag(i('check',14)+'已配置','mint')),('当前模型','Gemini 2.5 Pro'),('网页 AI 默认目标','ChatGPT')])
profile+=setting('server','病历图片存储',[('自建服务器','https://img.example.com')])+setting('bell','提醒权限',[('精确闹钟',ok),('通知权限',ok)])+setting('update','自动更新',[('GitHub 仓库','97SmallSKY/medtrace'),('当前版本','v1.0.2')],row(i('update',17)+'<b>发现 v1.1.0 APK，点击更新</b>',i('next',16),'pink','padding:10px 12px;border-radius:11px;margin:3px 0 9px;font-size:13px'))
save('08_profile_settings','我的与系统设置',profile,3)
Path('pages.json').write_text(json.dumps(pages,ensure_ascii=False,indent=2))

