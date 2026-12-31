from playwright.sync_api import sync_playwright
from PIL import Image,ImageDraw,ImageFont
from pathlib import Path
import json,os
os.chdir(Path(__file__).resolve().parent)
pages=json.loads(Path('pages.json').read_text())
assert len(pages)==8
out=Path('png')
out.mkdir(exist_ok=True)
issues=[]
canvas=Image.new('RGB',(3648,4000),'#E5E9F0')
draw=ImageDraw.Draw(canvas)
font=ImageFont.truetype('/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc',44,index=2)
with sync_playwright() as pw:
 browser=pw.chromium.launch(executable_path='/usr/bin/chromium',args=['--no-sandbox'])
 page=browser.new_page(viewport=dict(width=412,height=915),device_scale_factor=2,locale='zh-CN',offline=True)
 for j,(name,title) in enumerate(pages):
  page.set_content(Path('html',name+'.html').read_text())
  page.evaluate('document.fonts.ready')
  result=page.evaluate("""()=>{
  let errors=[], rect=e=>e.getBoundingClientRect(), last=rect(document.querySelector('main')).bottom;
  const end=document.querySelector('.float,.dock,footer,.gesture');
  if(document.documentElement.scrollWidth>412||document.documentElement.scrollHeight>915)errors.push('scroll');
  if(last>rect(end).top)errors.push('bottom');
  for(const el of document.querySelectorAll('body *:not(svg):not(svg *)')){
    let r=rect(el);
    if(el.scrollWidth>el.clientWidth+1&&el.clientWidth||el.scrollHeight>el.clientHeight+1&&el.clientHeight)errors.push(el.className+' overflow '+el.innerText.slice(0,15));
    for(const node of el.childNodes)if(node.nodeType==3&&node.textContent.trim()){
     const range=new Range();range.selectNodeContents(node);
     for(let b of range.getClientRects()){
       const box=rect(el.closest('section,footer,.dock,.sheet,main,body'));
       if(b.left<box.left-1||b.right>box.right+1||b.top<box.top-2||b.bottom>box.bottom+2)errors.push(node.textContent);
       const fab=document.querySelector('.fab');
       if(fab&&b.top<rect(fab).bottom&&b.bottom>rect(fab).top&&b.right>rect(fab).left)errors.push('fab '+node.textContent);
     }
    }
  }
  return [last,rect(end).top,errors]}""")
  print(name,result)
  if result[2]:issues.append(name)
  f=out/(name+'.png')
  page.screenshot(path=str(f))
  assert f.stat().st_size>0
  im=Image.open(f)
  assert im.size==(824,1830)
  x=68+j%4*896;y=24+j//4*1980
  draw.text((x,y+14),name[:2],font=font,fill='#D9383A')
  draw.text((x+82,y+14),title,font=font,fill='#111827')
  canvas.paste(im,(x,y+104))
 browser.close()
grid=out/'00_overview_grid.png'
canvas.save(grid)
assert grid.stat().st_size and Image.open(grid).size==canvas.size
canvas.resize((1459,1600),Image.Resampling.LANCZOS).save('/tmp/check.png')
assert not issues,issues
