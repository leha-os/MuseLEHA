#!/usr/bin/env python3
"""MuseLEHA brand + UI kit boards, from original logo colours/mark."""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os

OUT = os.path.dirname(os.path.abspath(__file__))
ORIG = "/home/hatch/workspace/museleha-1.9.10/work-1.9.10/android/res/drawable-nodpi/logo_final.png"
F = "/usr/share/fonts/truetype/noto/"
def font(name, size): return ImageFont.truetype(F + name, size)
LIGHT="NotoSansDisplay-Light.ttf"; REG="NotoSans-Regular.ttf"; MED="NotoSans-Medium.ttf"
SEMI="NotoSans-SemiBold.ttf"; BOLD="NotoSans-Bold.ttf"; DREG="NotoSansDisplay-Regular.ttf"; DMED="NotoSansDisplay-Medium.ttf"

NAVY=(10,26,84); BLUE=(0,71,214); CYAN=(0,178,235); INK=(16,22,38); MUT=(100,112,132)
BG=(246,247,250); CARD=(255,255,255); LINE=(228,232,240); DARK=(13,17,28); DCARD=(24,30,46); DLIN=(42,50,70)

# --- extract original script-M mark, white -> transparent ---
orig = Image.open(ORIG).convert("RGB")
mark_src = orig.crop((55, 80, 490, 420))          # M only, no text
px = mark_src.load(); w,h = mark_src.size
mark = Image.new("RGBA",(w,h))
mp = mark.load()
for y in range(h):
    for x in range(w):
        r,g,b = px[x,y]
        d = 255 - min(r,g,b)                       # distance from white
        a = 0 if d<28 else max(0, min(255, int((d-28)*2.2)))
        mp[x,y] = (r,g,b,a)
bbox = mark.getbbox(); mark = mark.crop(bbox)

def paste_mark(base, box, tint=None):
    x,y,bw,bh = box
    m = mark.copy()
    s = min(bw/m.width, bh/m.height)
    m = m.resize((int(m.width*s), int(m.height*s)), Image.LANCZOS)
    if tint:
        solid = Image.new("RGBA", m.size, tint+(255,))
        solid.putalpha(m.split()[3]); m = solid
    base.alpha_composite(m, (x+(bw-m.width)//2, y+(bh-m.height)//2))
    return m.size

def rr(d, box, rad, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, rad, fill=fill, outline=outline, width=width)

def text_w(d, s, f): return d.textlength(s, font=f)

def wordmark(d, cx, y, size, dark=False):
    """Muse (navy/white) + LEHA (blue), centred at cx. Returns height."""
    f = font(LIGHT, size)
    a,b = "Muse","LEHA"
    wa, wb = text_w(d,a,f), text_w(d,b,f)
    x = cx-(wa+wb)/2
    d.text((x,y), a, font=f, fill=(255,255,255) if dark else NAVY)
    d.text((x+wa,y), b, font=f, fill=CYAN if dark else BLUE)
    return size

def label(d, x, y, s, dark=False):
    d.text((x,y), s.upper(), font=font(SEMI,25), fill=(150,160,180) if dark else MUT)

# ================= BOARD 1: BRAND =================
W,H = 1800, 2250
im = Image.new("RGBA",(W,H),BG+(255,)); d = ImageDraw.Draw(im)
d.text((90,70),"MuseLEHA",font=font(DMED,64),fill=INK)
d.text((90,150),"Bộ nhận diện — màu gốc, chữ ký M nguyên bản, trình bày lại chuyên nghiệp",font=font(REG,32),fill=MUT)

# primary logo card
rr(d,(90,230,880,900),36,fill=CARD,outline=LINE,width=2)
label(d,140,280,"Logo chính")
paste_mark(im,(240,350,540,360))
wordmark(d,485,740,92)
# app icon card
rr(d,(920,230,1710,900),36,fill=CARD,outline=LINE,width=2)
label(d,970,280,"Icon app")
for (cx,cy,sz,rad) in [(1150,520,300,68),(1450,470,190,44),(1450,700,120,28),(1150,790,72,18)]:
    rr(d,(cx-sz//2,cy-sz//2,cx+sz//2,cy+sz//2),rad,fill=(255,255,255),outline=LINE,width=2)
    paste_mark(im,(cx-int(sz*.38),cy-int(sz*.30),int(sz*.76),int(sz*.60)))
# horizontal + dark
rr(d,(90,940,880,1330),36,fill=CARD,outline=LINE,width=2)
label(d,140,990,"Logo ngang")
paste_mark(im,(140,1080,270,200))
f=font(LIGHT,72); x=440
d.text((x,1115),"Muse",font=f,fill=NAVY); d.text((x+text_w(d,"Muse",f),1115),"LEHA",font=f,fill=BLUE)
rr(d,(920,940,1710,1330),36,fill=DARK)
label(d,970,990,"Trên nền tối",dark=True)
paste_mark(im,(970,1080,270,200))
d.text((1270,1115),"Muse",font=f,fill=(255,255,255)); d.text((1270+text_w(d,"Muse",f),1115),"LEHA",font=f,fill=CYAN)
# mono versions
rr(d,(90,1370,880,1690),36,fill=CARD,outline=LINE,width=2)
label(d,140,1420,"Bản đơn sắc")
paste_mark(im,(170,1490,260,160),tint=NAVY)
paste_mark(im,(520,1490,260,160),tint=(120,130,150))
# palette
rr(d,(920,1370,1710,1690),36,fill=CARD,outline=LINE,width=2)
label(d,970,1420,"Màu gốc")
cols=[("Navy","#0A1A54",NAVY),("Blue","#0047D6",BLUE),("Cyan","#00B2EB",CYAN),("Ink","#101626",INK),("Nền","#F6F7FA",BG)]
x=970
for name,hexv,c in cols:
    rr(d,(x,1490,x+128,1618),20,fill=c,outline=LINE,width=2)
    d.text((x,1632),name,font=font(MED,26),fill=INK)
    d.text((x,1662),hexv,font=font(REG,23),fill=MUT)
    x+=148
# typography
rr(d,(90,1730,1710,2160),36,fill=CARD,outline=LINE,width=2)
label(d,140,1780,"Chữ — Be Vietnam Pro (mẫu bằng Noto Sans)")
d.text((140,1840),"Tiêu đề màn hình 17 Semibold",font=font(SEMI,48),fill=INK)
d.text((140,1915),"Tiêu đề hàng 14.5 Medium · chữ phụ 12 Regular màu muted, đủ dấu tiếng Việt: ă â đ ê ô ơ ư",font=font(REG,36),fill=INK)
d.text((140,1975),"Số token 82% · 1.240 · 07:00 — số đều cột, không nhảy layout",font=font(MED,36),fill=MUT)
d.text((140,2045),"NHÃN MỤC 11 VIẾT HOA GIÃN CHỮ",font=font(SEMI,30),fill=MUT)
im.convert("RGB").save(f"{OUT}/board-1-nhan-dien.png")

# ================= BOARD 2: UI KIT =================
W,H = 1800, 2250
im = Image.new("RGBA",(W,H),BG+(255,)); d = ImageDraw.Draw(im)
d.text((90,70),"Bộ giao diện phone",font=font(DMED,64),fill=INK)
d.text((90,150),"Một hệ duy nhất: gọn 1 trang, logic theo tần suất dùng, không cắt chữ",font=font(REG,32),fill=MUT)

def phone(x0, dark=False):
    bg = DARK if dark else BG; card = DCARD if dark else CARD; ln = DLIN if dark else LINE
    ink = (240,244,250) if dark else INK; mut=(150,160,180) if dark else MUT
    rr(d,(x0,250,x0+760,2050),56,fill=bg,outline=ln,width=3)
    # header
    paste_mark(im,(x0+44,292,86,58))
    d.text((x0+146,292),"Muse",font=font(LIGHT,44),fill=ink)
    d.text((x0+146+text_w(d,"Muse",font(LIGHT,44)),292),"LEHA",font=font(LIGHT,44),fill=CYAN if dark else BLUE)
    d.text((x0+44,368),"Menu",font=font(SEMI,40),fill=ink)
    # account strip
    rr(d,(x0+36,440,x0+724,640),28,fill=card,outline=ln,width=2)
    for i,(nm,sub,sel) in enumerate([("Ha","82% · 64%",True),("Lê Hà","41%",False),("Team","Ngủ đông",False)]):
        cx=x0+140+i*240
        if sel:
            rr(d,(cx-108,452,cx+108,632),24,fill=BLUE)
            d.ellipse((cx-46,470,cx+46,562),fill=(255,255,255))
            d.text((cx,516),nm[0],font=font(SEMI,44),fill=BLUE,anchor="mm")
            d.text((cx,584),nm,font=font(SEMI,32),fill=(255,255,255),anchor="mm")
            d.text((cx,612),sub,font=font(MED,24),fill=(190,230,255),anchor="mm")
        else:
            d.ellipse((cx-42,478,cx+42,562),fill=(90,100,120))
            d.text((cx,520),nm[0],font=font(SEMI,40),fill=(255,255,255),anchor="mm")
            d.text((cx,592),nm,font=font(MED,30),fill=ink,anchor="mm")
            d.text((cx,622),sub,font=font(REG,24),fill=mut,anchor="mm")
    # rows
    rows=[("Tài khoản","3 tài khoản · thêm, ngủ đông",None),
          ("Trạng thái token","Phụ 82% · tuần 64%",None),
          ("Tải xuống","1 chạm, thông báo thanh trạng thái",None),
          ("Đội Muse","6 Muse · điều phối theo token",None),
          ("Cài đặt","Chung · bảo mật · sao lưu",None),
          ("Giới thiệu","MuseLEHA 1.9.16",None)]
    y=680
    for t,s,_ in rows:
        rr(d,(x0+36,y,x0+724,y+118),24,fill=card,outline=ln,width=2)
        d.ellipse((x0+66,y+29,x0+126,y+89),fill=(26,38,80) if dark else (232,240,255))
        d.text((x0+96,y+59),"›",font=font(MED,44),fill=CYAN if dark else BLUE,anchor="mm")
        d.text((x0+152,y+22),t,font=font(MED,36),fill=ink)
        d.text((x0+152,y+68),s,font=font(REG,28),fill=mut)
        y+=138
    # primary button + note
    rr(d,(x0+36,y+6,x0+724,y+106),26,fill=BLUE)
    d.text((x0+380,y+56),"Thêm tài khoản",font=font(SEMI,36),fill=(255,255,255),anchor="mm")
    d.text((x0+380,y+150),"Menu vừa 1 trang — không cuộn",font=font(REG,27),fill=mut,anchor="mm")
    label(d,x0+36,2085,"Sáng" if not dark else "Tối",dark=False)

phone(90, dark=False)
phone(950, dark=True)
im.convert("RGB").save(f"{OUT}/board-2-giao-dien.png")
print("ok", os.listdir(OUT))
