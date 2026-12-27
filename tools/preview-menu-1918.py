#!/usr/bin/env python3
"""MuseLEHA 1.9.18 Menu preview mock: real Inter fonts, layout
constants mirrored from Ui.java (subtext 9sp Light #8A93A6,
dual token additional bold / weekly pale). NOT a device shot."""
import os
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FONT = os.path.join(ROOT, "android/res/font")
def F(name, size): return ImageFont.truetype(os.path.join(FONT, name), size)
REG, MED, SEMI, BOLD, LIGHT = ("inter_regular.ttf", "inter_medium.ttf",
    "inter_semibold.ttf", "inter_bold.ttf", "inter_light.ttf")
S = 1.5                      # px per dp
def dp(v): return int(round(v * S))
BG, CARD, INK = (246,247,250), (255,255,255), (16,22,38)
MUT, SUB, LINE = (107,116,136), (138,147,166), (228,232,240)
BLUE, TILE = (0,71,214), (238,240,245)
W, H = 1240, 1520
im = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(im)

def rr(box, rad, **kw): d.rounded_rectangle(box, rad, **kw)
def text(x, y, s, font, color, anchor="la"):
    d.text((x, y), s, font=font, fill=color, anchor=anchor)
def rich(x, y, parts, anchor="la"):
    """parts: [(s, font, color)]; returns end x."""
    total = sum(d.textlength(s, font=f) for s, f, c in parts)
    if anchor == "ma": x -= total / 2
    if anchor == "ra": x -= total
    for s, f, c in parts:
        d.text((x, y), s, font=f, fill=c, anchor="la")
        x += d.textlength(s, font=f)
    return x

# ---------- strip ----------
rr((24, 24, W-24, 216), 24, fill=CARD, outline=LINE, width=2)
text(48, 44, "STRIP — ô chọn không khối Blue", F(SEMI, 30), (10,26,84))
strip = [("Main", (198,40,40), (124,58,237), "76%", "69%", "2", False),
         ("6", BLUE, (22,163,74), "100%", "100%", None, True),
         ("2", (124,58,237), (22,163,74), None, "71%", "1", False)]
x = 90
for name, ring, pill_bg, add, week, badge, sel in strip:
    rr((x, 96, x+62, 158), 14, outline=ring, width=5 if sel else 3)
    text(x+31, 108, "M", F(BOLD, 34), BLUE, "ma")
    parts = []
    if add: parts.append((add, F(BOLD, 19), (255,255,255)))
    if add and week: parts.append(("·", F(LIGHT, 19), (210,215,225)))
    if week:
        parts.append((week, F(BOLD if not add else LIGHT, 19),
                      (255,255,255) if not add else (205,212,224)))
    tw = sum(d.textlength(s, font=f) for s, f, c in parts) + 18
    rr((x+31-tw/2, 140, x+31+tw/2, 172), 16, fill=pill_bg)
    rich(x+31, 145, parts, "ma")
    if badge:
        d.ellipse((x+44, 82, x+76, 114), fill=(229,72,77))
        text(x+60, 88, badge, F(SEMI, 20), (255,255,255), "ma")
    text(x+31, 178, name, F(SEMI if sel else MED, 22),
         BLUE if sel else MUT, "ma")
    if sel: rr((x+16, 208, x+46, 214), 3, fill=BLUE)
    x += 190
text(680, 104, "Token đôi: phụ ĐẬM · tuần nhạt", F(SEMI, 25), INK)
text(680, 142, "Một số thì giữ đậm. Không cắt %.", F(LIGHT, 23), SUB)
text(680, 176, "Chữ phụ 9sp Inter Light, xám nhạt.", F(LIGHT, 23), SUB)

# ---------- menu phone ----------
px, py, pw = 70, 252, dp(360)
rr((px, py, px+pw, py+1210), 30, fill=CARD, outline=LINE, width=2)
text(px+dp(16), py+dp(14), "Menu", F(SEMI, dp(17)), INK)
text(px+pw-dp(16), py+dp(18), "MuseLEHA", F(SEMI, dp(12)), (10,26,84), "ra")
y = py + dp(48)
def card(y, h):
    rr((px+dp(12), y, px+pw-dp(12), y+dp(h)), dp(16),
       fill=CARD, outline=LINE, width=1)
def row(y, title, sub_parts):
    d.ellipse((px+dp(24), y+dp(11), px+dp(54), y+dp(41)), fill=TILE)
    text(px+dp(62), y+dp(7), title, F(MED, dp(13.5)), INK)
    rich(px+dp(62), y+dp(27), sub_parts)
    text(px+pw-dp(24), y+dp(15), "›", F(REG, dp(16)), MUT, "ra")
    return y + dp(52)
def sub(s): return [(s, F(LIGHT, dp(9)), SUB)]
def section(y, label):
    text(px+dp(12), y+dp(6), label.upper(), F(SEMI, dp(10.5)), MUT)
    return y + dp(24)
def divider(y):
    d.line((px+dp(62), y, px+pw-dp(24), y), fill=LINE, width=1)

card(y, 52)
y = row(y, "6", [("Token: bổ sung ", F(LIGHT, dp(9)), SUB),
                 ("100%", F(BOLD, dp(9)), INK),
                 (" · tuần ", F(LIGHT, dp(9)), SUB),
                 ("100%", F(LIGHT, dp(9)), SUB),
                 (" · chạm xem mọi Muse", F(LIGHT, dp(9)), SUB)])
groups = [("Thường dùng", [("Đội Muse", "Giao việc chung · kiểm chéo"),
                           ("Lịch gửi việc", "Hẹn giờ gửi · có file đính kèm"),
                           ("Tải xuống", "File Muse đã tạo")]),
          ("Tài khoản", [("Tất cả tài khoản", "Chuyển · thêm · xoá · đánh thức"),
                         ("Cài đặt tài khoản này", "Tên · màu · sandbox · tự động"),
                         ("Ngủ đông & dữ liệu", "Ngủ đông · cửa sổ riêng · xoá dữ liệu")])]
for name, rows in groups:
    y = section(y, name); card(y, 52*len(rows))
    for i, (t, s) in enumerate(rows):
        if i: divider(y)
        y = row(y, t, sub(s))
y = section(y, "Trang hiện tại"); card(y, 64)
for i, t in enumerate(["Trang chủ", "Sao chép link", "Trình duyệt"]):
    cx = px + dp(12) + (pw-dp(24))*(i*2+1)//6
    d.ellipse((cx-dp(11), y+dp(8), cx+dp(11), y+dp(30)), outline=BLUE, width=3)
    text(cx, y+dp(36), t, F(REG, dp(10.5)), INK, "ma")
y += dp(64)
y = section(y, "Hệ thống"); card(y, 52*3)
for i, (t, s) in enumerate([("Cài đặt chung", "Giao diện · bảo mật · tự động hoá"),
                            ("Sao lưu & khôi phục", "Mã hoá · khôi phục không đăng nhập lại"),
                            ("Kết nối chung", "Đăng nhập một chỗ · các Muse dùng chung")]):
    if i: divider(y)
    y = row(y, t, sub(s))
text(px+pw/2, y+dp(12), "MuseLEHA 1.9.18 · Giới thiệu",
     F(LIGHT, dp(9)), SUB, "ma")

# ---------- notes ----------
nx = 680
text(nx, 292, "CẤU TRÚC — tối đa 2 lớp", F(SEMI, 32), (10,26,84))
lines = [("Menu 1 trang, 1 cột, 10 mục", MED, INK),
         ("Thường dùng · Tài khoản ·", REG, INK),
         ("Trang hiện tại · Hệ thống", REG, INK),
         ("", REG, INK),
         ("Chữ phụ: 9sp Inter Light", SEMI, INK),
         ("xám nhạt #8A93A6, tiêu đề nổi.", LIGHT, SUB),
         ("Áp mọi màn Android, không cắt chữ,", LIGHT, SUB),
         ("Menu vẫn 1 trang.", LIGHT, SUB),
         ("", REG, INK),
         ("Token đôi đậm / nhạt:", SEMI, INK),
         ("phụ trước ĐẬM, tuần sau nhạt", REG, INK),
         ("ở strip, đầu Menu, danh sách", LIGHT, SUB),
         ("tài khoản, Desktop rail.", LIGHT, SUB),
         ("", REG, INK),
         ("Màu = điểm nhấn nhỏ, không", REG, INK),
         ("khối màu to tốn diện tích.", REG, INK)]
yy = 348
for s, f, c in lines:
    if s: text(nx, yy, s, F(f, 26), c)
    yy += 42
text(nx, yy+16, "Preview MOCK từ hằng số code,", F(LIGHT, 21), SUB)
text(nx, yy+48, "font Inter thật — chưa phải ảnh máy thật.", F(LIGHT, 21), SUB)

import sys
out = sys.argv[1] if len(sys.argv) > 1 else "preview-1.9.18-menu.png"
im.save(out); print(out, im.size)
