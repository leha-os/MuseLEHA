#!/usr/bin/env python3
"""MuseLEHA 1.9.16 UI preview mock: real Inter font files
from android/res/font + real vector icons from android/res/drawable,
layout constants mirrored from Ui.java. NOT a device screenshot."""
import math, os, re
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "android/res/font")
DRAW = os.path.join(ROOT, "android/res/drawable")
def F(name, size): return ImageFont.truetype(os.path.join(FONT, name), size)
REG="inter_regular.ttf"; MED="inter_medium.ttf"
SEMI="inter_semibold.ttf"; BOLD="inter_bold.ttf"; LIGHT="inter_light.ttf"

S = 2  # supersample, dp -> px
def dp(v): return int(round(v * S))

# ---------- vector icon renderer (stroke paths, 24 viewport) ----------
def parse_path(d):
    toks = re.findall(r"[MLHVCQSAZmlhvcqsaz]|-?\d*\.?\d+(?:e-?\d+)?", d)
    pts, i, cmd, cur, start, prev_c = [], 0, None, (0,0), (0,0), None
    def num():
        nonlocal i; v=float(toks[i]); i+=1; return v
    def line(p):
        pts.append(p)
    while i < len(toks):
        if re.match(r"[A-Za-z]", toks[i]):
            cmd = toks[i]; i += 1
            if cmd in "Zz":
                line(start); cur = start; continue
        rel = cmd.islower(); c = cmd.upper()
        if c == "M":
            x,y = num(),num()
            if rel: x,y = cur[0]+x, cur[1]+y
            cur = start = (x,y); pts.append(None); pts.append(cur)
            cmd = "l" if rel else "L"
        elif c == "L":
            x,y = num(),num()
            if rel: x,y = cur[0]+x, cur[1]+y
            cur=(x,y); line(cur)
        elif c == "H":
            x = num(); cur = (cur[0]+x if rel else x, cur[1]); line(cur)
        elif c == "V":
            y = num(); cur = (cur[0], cur[1]+y if rel else y); line(cur)
        elif c in "CQ":
            if c == "C":
                x1,y1,x2,y2,x,y = [num() for _ in range(6)]
                if rel:
                    x1,y1 = cur[0]+x1,cur[1]+y1; x2,y2 = cur[0]+x2,cur[1]+y2; x,y = cur[0]+x,cur[1]+y
                p0=cur
                for t in [k/24 for k in range(1,25)]:
                    mt=1-t
                    line((mt**3*p0[0]+3*mt*mt*t*x1+3*mt*t*t*x2+t**3*x,
                          mt**3*p0[1]+3*mt*mt*t*y1+3*mt*t*t*y2+t**3*y))
                prev_c=(x2,y2); cur=(x,y)
            else:
                x1,y1,x,y = [num() for _ in range(4)]
                if rel:
                    x1,y1 = cur[0]+x1,cur[1]+y1; x,y = cur[0]+x,cur[1]+y
                p0=cur
                for t in [k/24 for k in range(1,25)]:
                    mt=1-t
                    line((mt*mt*p0[0]+2*mt*t*x1+t*t*x,
                          mt*mt*p0[1]+2*mt*t*y1+t*t*y))
                cur=(x,y)
        elif c == "S":
            x2,y2,x,y = [num() for _ in range(4)]
            if rel:
                x2,y2 = cur[0]+x2,cur[1]+y2; x,y = cur[0]+x,cur[1]+y
            x1,y1 = (2*cur[0]-prev_c[0], 2*cur[1]-prev_c[1]) if prev_c else cur
            p0=cur
            for t in [k/24 for k in range(1,25)]:
                mt=1-t
                line((mt**3*p0[0]+3*mt*mt*t*x1+3*mt*t*t*x2+t**3*x,
                      mt**3*p0[1]+3*mt*mt*t*y1+3*mt*t*t*y2+t**3*y))
            prev_c=(x2,y2); cur=(x,y)
        elif c == "A":
            rx,ry,rot,laf,sf,x,y = [num() for _ in range(7)]
            if rel: x,y = cur[0]+x, cur[1]+y
            # endpoint -> centre (no rotation in these icons)
            x0,y0 = cur
            dx,dy = (x0-x)/2,(y0-y)/2
            lam = dx*dx/(rx*rx)+dy*dy/(ry*ry)
            if lam > 1:
                rx*=math.sqrt(lam); ry*=math.sqrt(lam)
            num_ = rx*rx*ry*ry-rx*rx*dy*dy-ry*ry*dx*dx
            den = rx*rx*dy*dy+ry*ry*dx*dx
            co = math.sqrt(max(0,num_/den)) if den else 0
            if laf == sf: co = -co
            cx = co*rx*dy/ry+(x0+x)/2; cy = -co*ry*dx/rx+(y0+y)/2
            a0 = math.atan2((y0-cy)/ry,(x0-cx)/rx)
            a1 = math.atan2((y-cy)/ry,(x-cx)/rx)
            da = a1-a0
            if sf and da < 0: da += 2*math.pi
            if not sf and da > 0: da -= 2*math.pi
            for k in range(1,33):
                a = a0+da*k/32
                line((cx+rx*math.cos(a), cy+ry*math.sin(a)))
            cur=(x,y)
        else:
            break
        if c not in "CS": prev_c=None
    return pts

_icon_cache={}
def icon(name, color, size_dp):
    key=(name,color,size_dp)
    if key in _icon_cache: return _icon_cache[key]
    xml=open(os.path.join(DRAW,name+".xml")).read()
    px=dp(size_dp)*2
    im=Image.new("RGBA",(px,px),(0,0,0,0)); d=ImageDraw.Draw(im)
    scale=px/24.0; w=max(2,int(2*scale))
    for m in re.finditer(r'android:pathData="([^"]+)"',xml):
        pts=parse_path(m.group(1))
        seg=[]
        for p in pts+[None]:
            if p is None:
                if len(seg)>1:
                    d.line(seg,fill=color+(255,),width=w,joint="curve")
                    for q in (seg[0],seg[-1]):
                        d.ellipse((q[0]-w/2,q[1]-w/2,q[0]+w/2,q[1]+w/2),fill=color+(255,))
                seg=[]
            else:
                seg.append((p[0]*scale,p[1]*scale))
    im=im.resize((dp(size_dp),dp(size_dp)),Image.LANCZOS)
    _icon_cache[key]=im; return im

# ---------- palette (Ui.java) ----------
def pal(dark):
    return dict(bg=(13,17,28) if dark else (246,247,250),
        card=(24,30,46) if dark else (255,255,255),
        text=(240,244,250) if dark else (16,22,38),
        mut=(163,173,192) if dark else (107,116,136),
        line=(42,50,70) if dark else (228,232,240),
        accent=(91,155,255) if dark else (0,71,214),
        soft=(26,38,80) if dark else (232,240,255),
        tile=(31,39,57) if dark else (238,240,245),
        danger=(255,138,128) if dark else (198,40,40))

PW, PH = 360, 800
def rr(d,box,rad,**kw): d.rounded_rectangle(box,rad,**kw)

class Phone:
    def __init__(self, im, x, y, dark=False):
        self.im=im; self.d=ImageDraw.Draw(im); self.x=x; self.y=y
        self.p=pal(dark); self.dark=dark
        rr(self.d,(x,y,x+dp(PW),y+dp(PH)),dp(28),fill=self.p["bg"],
           outline=self.p["line"],width=2)
    def X(self,v): return self.x+dp(v)
    def Y(self,v): return self.y+dp(v)
    def text(self,x,y,s,font,color,anchor="la"):
        self.d.text((self.X(x),self.Y(y)),s,font=font,fill=color,anchor=anchor)
    def brand(self,y=14):
        mark=Image.open(os.path.join(ROOT,"docs/brand/mark-original.png")).convert("RGBA")
        mw,mh=dp(52),dp(36); mark.thumbnail((mw,mh),Image.LANCZOS)
        self.im.alpha_composite(mark,(self.X(12)+(mw-mark.width)//2,
                                      self.Y(y)+(mh-mark.height)//2))
        self.text(72,y+4,"Muse",F(BOLD,dp(20)),(255,255,255) if self.dark else (10,26,84))
        w=self.d.textlength("Muse",font=F(BOLD,dp(20)))
        self.d.text((self.X(72)+w+dp(2),self.Y(y+16)),"LEHA",
                    font=F(LIGHT,dp(10)),fill=(0,178,235) if self.dark else (0,71,214))
        return y+44
    def header(self,title,y=14):
        self.text(12,y,title,F(SEMI,dp(16)),self.p["text"])
        self.text(12,y+22,"MuseLEHA · 1.9.16",F(REG,dp(10.5)),self.p["mut"])
        return y+52
    def section(self,label,y):
        self.text(12,y+8,label.upper(),F(SEMI,dp(10.5)),self.p["mut"])
        return y+24
    def card(self,y,h):
        rr(self.d,(self.X(12),self.Y(y),self.X(PW-12),self.Y(y+h)),dp(16),
           fill=self.p["card"],outline=self.p["line"],width=1)
    def row(self,y,ic,title,sub=None,trail=None,danger=False,h=52):
        p=self.p
        rr(self.d,(self.X(24),self.Y(y+(h-30)//2),self.X(54),self.Y(y+(h+30)//2)),
           dp(10),fill=(51,32,42) if danger and self.dark else
           (252,232,233) if danger else p["tile"])
        self.im.alpha_composite(icon(ic,p["danger"] if danger else p["mut"],17),
            (self.X(30),self.Y(y+(h-17)//2)))
        self.text(62,y+(10 if sub else (h-16)//2),title,F(MED,dp(13.5)),
                  p["danger"] if danger else p["text"])
        if sub: self.text(62,y+31,sub,F(LIGHT,dp(10)),p["mut"])
        if trail=="chev":
            self.im.alpha_composite(icon("ic_chevron_right",p["mut"],13),
                (self.X(PW-36),self.Y(y+(h-13)//2)))
        elif trail in ("on","off"):
            tx=self.X(PW-62); ty=self.Y(y+(h-24)//2)
            rr(self.d,(tx,ty,tx+dp(44),ty+dp(24)),dp(12),
               fill=p["accent"] if trail=="on" else (85,96,110))
            kx=tx+dp(24) if trail=="on" else tx+dp(4)
            self.d.ellipse((kx,ty+dp(4),kx+dp(16),ty+dp(20)),fill=(255,255,255))
        elif trail:
            self.text(PW-24,y+(h-14)//2,trail,F(MED,dp(12)),p["mut"],anchor="ra")
        return y+h
    def divider(self,y):
        self.d.line((self.X(62),self.Y(y),self.X(PW-24),self.Y(y)),
                    fill=self.p["line"],width=1)
    def grid(self,y,items):
        """2-col menu cells, 52dp rows."""
        rows=(len(items)+1)//2; h=rows*52
        self.card(y,h)
        cw=(PW-24)/2
        for i,item in enumerate(items):
            ic,label=item[0],item[1]; sub=item[2] if len(item)>2 else None
            cx=12+(i%2)*cw; cy=y+(i//2)*52
            rr(self.d,(self.X(cx+12),self.Y(cy+11),self.X(cx+42),self.Y(cy+41)),
               dp(10),fill=self.p["tile"])
            self.im.alpha_composite(icon(ic,self.p["mut"],17),
                (self.X(cx+18),self.Y(cy+17)))
            # wrap label max 2 lines
            words=label.split(); lines=[""]
            for wd in words:
                t=(lines[-1]+" "+wd).strip()
                if self.d.textlength(t,font=F(MED,dp(13.5)))>dp(cw-62) and lines[-1]:
                    lines.append(wd)
                else: lines[-1]=t
            for li,ln in enumerate(lines[:2]):
                self.text(cx+50,cy+(8 if sub else 14 if len(lines)>1 else 19)+li*16,ln,
                          F(MED,dp(13.5)),self.p["text"])
            if sub:
                # small pale secondary, wrapped to cell width
                words=sub.split(); slines=[""]
                for wd in words:
                    t=(slines[-1]+" "+wd).strip()
                    if self.d.textlength(t,font=F(LIGHT,dp(9)))>dp(cw-62) and slines[-1]:
                        slines.append(wd)
                    else: slines[-1]=t
                for li,ln in enumerate(slines[:2]):
                    self.text(cx+50,cy+26+li*12,ln,F(LIGHT,dp(9)),self.p["mut"])
        return y+h

def strip(ph,y):
    """Account strip: selected solid Blue, small combined token
    pill (additional·weekly), red unread badge top-end."""
    p=ph.p
    data=[("Ha",True,"82%·64%","1"),("Lê Hà Nguyễn",False,"80%·62%","2"),
          ("Team",False,"40%","99+")]
    x=12
    for name,sel,tok,unread in data:
        w=104
        if sel: rr(ph.d,(ph.X(x),ph.Y(y),ph.X(x+w),ph.Y(y+86)),dp(14),fill=(0,71,214))
        # avatar
        cx,cy=x+w//2,y+26
        if sel: ph.d.ellipse((ph.X(cx-18),ph.Y(cy-18),ph.X(cx+18),ph.Y(cy+18)),fill=(255,255,255))
        ph.d.ellipse((ph.X(cx-15),ph.Y(cy-15),ph.X(cx+15),ph.Y(cy+15)),
                     fill=(255,255,255) if sel else p["soft"],
                     outline=p["line"],width=1)
        ph.text(cx,cy-8,name[0],F(SEMI,dp(13)),(0,71,214) if sel else p["mut"],anchor="ma")
        # red badge top-end of avatar
        bw=max(18,10+len(unread)*7)
        rr(ph.d,(ph.X(cx+8),ph.Y(cy-24),ph.X(cx+8+bw),ph.Y(cy-6)),dp(9),
           fill=(229,72,77),outline=(255,255,255),width=2)
        ph.text(cx+8+bw/2,cy-21,unread,F(SEMI,dp(9)),(255,255,255),anchor="ma")
        # token pill small, below avatar
        tw=ph.d.textlength(tok,font=F(BOLD,dp(8)))/S+10
        rr(ph.d,(ph.X(cx-tw/2),ph.Y(y+44),ph.X(cx+tw/2),ph.Y(y+59)),dp(8),
           fill=(255,255,255) if sel else (0,178,235))
        ph.text(cx,y+46,tok,F(BOLD,dp(8)),(0,71,214) if sel else (255,255,255),anchor="ma")
        # name (ellipsis, never over token)
        nm=name
        while ph.d.textlength(nm,font=F(SEMI if sel else MED,dp(10)))>dp(w-8) and len(nm)>2:
            nm=nm[:-2]
        if nm!=name: nm=nm.rstrip()+"…"
        ph.text(cx,y+64,nm,F(SEMI if sel else MED,dp(10)),
                (255,255,255) if sel else p["mut"],anchor="ma")
        x+=w+8
    return y+94


def menu(im,x,y,dark):
    ph=Phone(im,x,y,dark); p=ph.p
    yy=strip(ph,12)
    yy=ph.brand(yy)
    ph.card(yy,52); ph.row(yy,"ic_battery","Ha","Token: bổ sung 80% · tuần 62% · chạm để đọc lại","chev"); yy+=52
    yy=ph.section("Thường dùng",yy)
    yy=ph.grid(yy,[("ic_users","Đội Muse"),("ic_check_circle","Trạng thái token"),
                   ("ic_download","Tải xuống"),("ic_calendar","Lịch gửi việc")])
    yy=ph.section("Tài khoản",yy)
    yy=ph.grid(yy,[("ic_users","Quản lý tài khoản"),("ic_user_plus","Thêm tài khoản"),
                   ("ic_user","Cài đặt tài khoản")])
    yy=ph.section("Trang hiện tại",yy)
    yy=ph.grid(yy,[("ic_home","Trang chủ"),("ic_copy","Sao chép liên kết"),
                   ("ic_external","Mở bằng trình duyệt")])
    yy=ph.section("Hệ thống",yy)
    yy=ph.grid(yy,[("ic_settings","Cài đặt chung"),("ic_archive","Sao lưu & khôi phục"),
                   ("ic_link","Kết nối chung","Đăng nhập một chỗ · các Muse dùng chung"),
                   ("ic_info","Giới thiệu")])
    ph.text(PW/2,PH-30,"Menu 1 trang · không cuộn",F(REG,dp(10.5)),p["mut"],anchor="ma")

def settings(im,x,y):
    ph=Phone(im,x,y); yy=ph.header("Cài đặt chung")
    groups=[("Hiển thị",[("ic_moon","Giao diện tối","Đang tắt","off"),
                          ("ic_star","Kiểu giao diện","Mono · Warm · Midnight","Hệ thống")]),
      ("Tài khoản & hiệu năng",[("ic_layers","Giữ sẵn khi chuyển",None,"3"),
                          ("ic_zap","Chế độ mượt","Đang bật","on")]),
      ("Tự động hoá",[("ic_send","Enter = Gửi","Shift+Enter = xuống hàng","on")]),
      ("Bảo mật",[("ic_lock","Khoá ứng dụng","PIN, tuỳ chọn vân tay","off"),
                          ("ic_lock","Khoá app bằng PIN","Đang bật · PIN/sinh trắc","chev"),
                          ("ic_shield","WireGuard","Đã lưu mã hoá · chưa kết nối","chev")]),
      ("Sao lưu & khôi phục",[("ic_save","Sao lưu",None,"chev"),
                          ("ic_restore","Khôi phục",None,"chev")]),
      ("Vùng nguy hiểm",[("ic_trash","Xoá bộ nhớ đệm",None,"chev"),
                          ("ic_power","Đóng tất cả","Đóng mọi tài khoản đang mở","chev")])]
    for name,rows in groups:
        yy=ph.section(name,yy); ph.card(yy,len(rows)*44)
        for i,(ic,t,sub,tr) in enumerate(rows):
            if i: ph.divider(yy)
            yy=ph.row(yy,ic,t,sub,tr,danger=(name=="Vùng nguy hiểm"),h=44)
        yy+=4

def accounts(im,x,y):
    ph=Phone(im,x,y); yy=ph.header("Quản lý tài khoản")
    ph.card(yy,4*52)
    data=[("Ha","Sandbox riêng","Đang dùng"),("Lê Hà","Sandbox riêng",None),
          ("Team","Sandbox riêng · ngủ đông xám",None)]
    for i,(t,sub,tr) in enumerate(data):
        if i: ph.divider(yy)
        yy=ph.row(yy,"ic_user",t,sub,tr)
    ph.divider(yy); yy=ph.row(yy,"ic_user_plus","Thêm tài khoản","Tối đa 15 tài khoản","chev")

def status(im,x,y):
    ph=Phone(im,x,y); yy=ph.header("Trạng thái token")
    ph.card(yy,3*52)
    data=[("Ha","Bổ sung 80% · tuần 62% · có đăng nhập"),
          ("Lê Hà","Tuần 40% · có đăng nhập · chạy nền"),
          ("Team","Ngủ đông xám · tuần 0%")]
    for i,(t,sub) in enumerate(data):
        if i: ph.divider(yy)
        yy=ph.row(yy,"ic_battery",t,sub,None)

def team(im,x,y):
    ph=Phone(im,x,y); yy=ph.header("Đội Muse")
    yy=ph.section("Quy trình",yy); ph.card(yy,3*52)
    data=[("Brief một lượt tới final","Làm · Kiểm chéo · Chốt"),
          ("Điều phối theo token","Bổ sung trước · tuần sau"),
          ("Ảnh lỗi thành brief sửa","Chạm để chạy")]
    for i,(t,sub) in enumerate(data):
        if i: ph.divider(yy)
        yy=ph.row(yy,"ic_users",t,sub,"chev")

def downloads(im,x,y):
    ph=Phone(im,x,y); yy=ph.header("Tải xuống")
    ph.card(yy,3*52)
    data=[("bao-cao.pdf","27/12 07:40"),("MuseLEHA-1.9.16.apk","27/12 07:35"),
          ("du-lieu.xlsx","26/12 21:10")]
    for i,(t,sub) in enumerate(data):
        if i: ph.divider(yy)
        yy=ph.row(yy,"ic_file",t,sub,None)
    yy=ph.section("Thư mục tải về",yy+4); ph.card(yy,52)
    ph.row(yy,"ic_refresh","Sửa đuôi .bin của tệp đã tải",None,"chev")
    ph.text(12,yy+64,"Tệp nằm trong Downloads/MuseLEHA/Ha/",F(REG,dp(10.5)),ph.p["mut"])

def chat(im,x,y):
    ph=Phone(im,x,y); p=ph.p; yy=ph.header("Chat — vuốt để trả lời")
    # incoming bubble, swiped right with reply icon
    rr(ph.d,(ph.X(14),ph.Y(yy+30),ph.X(50),ph.Y(yy+66)),dp(18),fill=(0,71,214))
    ph.d.line((ph.X(24),ph.Y(yy+48),ph.X(40),ph.Y(yy+48)),fill=(255,255,255),width=3)
    ph.d.line((ph.X(24),ph.Y(yy+48),ph.X(32),ph.Y(yy+40)),fill=(255,255,255),width=3)
    ph.d.line((ph.X(24),ph.Y(yy+48),ph.X(32),ph.Y(yy+56)),fill=(255,255,255),width=3)
    rr(ph.d,(ph.X(92),ph.Y(yy+16),ph.X(340),ph.Y(yy+92)),dp(18),fill=p["card"],outline=p["line"],width=1)
    ph.text(108,yy+30,"Bản 1.9.16 xong chưa em?",F(REG,dp(13.5)),p["text"])
    ph.text(108,yy+54,"Vuốt ngang tin này → trả lời ngay",F(LIGHT,dp(10)),p["mut"])
    ph.text(180,yy+108,"— thả tay qua ngưỡng —",F(LIGHT,dp(10)),p["mut"],anchor="ma")
    # own bubble
    rr(ph.d,(ph.X(120),ph.Y(yy+140),ph.X(340),ph.Y(yy+196)),dp(18),fill=(0,71,214))
    ph.text(136,yy+150,"Xong rồi chị, em gửi",F(REG,dp(13.5)),(255,255,255))
    ph.text(136,yy+170,"Main up luôn.",F(REG,dp(13.5)),(255,255,255))
    # composer with quote
    cy=PH-170
    rr(ph.d,(ph.X(12),ph.Y(cy),ph.X(PW-12),ph.Y(cy+140)),dp(20),fill=p["card"],outline=p["line"],width=1)
    ph.text(28,cy+16,"> Bản 1.9.16 xong chưa em?",F(LIGHT,dp(11)),p["mut"])
    ph.d.line((ph.X(28),ph.Y(cy+44),ph.X(PW-28),ph.Y(cy+44)),fill=p["line"],width=1)
    ph.text(28,cy+58,"Soạn trả lời…",F(REG,dp(13.5)),p["mut"])
    rr(ph.d,(ph.X(PW-64),ph.Y(cy+92),ph.X(PW-28),ph.Y(cy+128)),dp(18),fill=(0,71,214))
    ph.d.line((ph.X(PW-46),ph.Y(cy+120),ph.X(PW-46),ph.Y(cy+102)),fill=(255,255,255),width=3)
    ph.d.line((ph.X(PW-46),ph.Y(cy+100),ph.X(PW-54),ph.Y(cy+108)),fill=(255,255,255),width=3)
    ph.d.line((ph.X(PW-46),ph.Y(cy+100),ph.X(PW-38),ph.Y(cy+108)),fill=(255,255,255),width=3)

def main(out):
    cols,rows=4,2
    W=cols*dp(PW)+(cols+1)*dp(24); H=rows*dp(PH)+(rows+1)*dp(24)+dp(56)
    im=Image.new("RGBA",(W,H),(246,247,250,255)); d=ImageDraw.Draw(im)
    d.text((dp(24),dp(16)),"MuseLEHA 1.9.16 — preview MOCK từ hằng số code, font Inter + icon thật, không phải ảnh chụp máy thật",
           font=F(SEMI,dp(15)),fill=(16,22,38))
    screens=[(lambda i,x,y:menu(i,x,y,False),None),(lambda i,x,y:menu(i,x,y,True),None),(settings,None),
             (accounts,None),(status,None),(team,None),(downloads,None),(chat,None)]
    labels=["Menu (sáng)","Menu (tối)","Cài đặt chung","Quản lý tài khoản",
            "Trạng thái token","Đội Muse","Tải xuống","Vuốt trả lời"]
    for idx,((fn,_),label) in enumerate(zip(screens,labels)):
        cx=dp(24)+(idx%cols)*(dp(PW)+dp(24))
        cy=dp(80)+(idx//cols)*(dp(PH)+dp(48))
        d.text((cx,cy-dp(24)),label,font=F(SEMI,dp(13)),fill=(16,22,38))
        fn(im,cx,cy)
    im.convert("RGB").save(out)
    print(out, im.size)

if __name__=="__main__":
    import sys
    main(sys.argv[1] if len(sys.argv)>1 else "preview-1.9.16-contact-sheet.png")
