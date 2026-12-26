#!/usr/bin/env python3
"""MuseLEHA logo (1.9.15): smaller M mark, bold legible 'LeHa',
safe padding so launcher masks never crop the wordmark.
Generated programmatically with PIL; measurements printed and
written to docs/logo-measurements.txt with a contact sheet."""
import json, pathlib
from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
FONT = ROOT / 'android/res/font/inter_bold.ttf'
NAVY = (10, 37, 96)
BLUE = (0, 102, 204)
CYAN = (0, 183, 235)
BG = (248, 250, 252, 255)

def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))

def draw_mark(size, transparent=False):
    """Content bbox target: x 19%..81%, y 16%..84% of canvas."""
    S = size * 4  # supersample
    img = Image.new('RGBA', (S, S), (0, 0, 0, 0) if transparent else BG)
    d = ImageDraw.Draw(img)
    if not transparent:
        # subtle border so the white tile reads on white launchers
        d.rounded_rectangle([S*0.012, S*0.012, S*0.988, S*0.988],
                            radius=S*0.20, outline=(226, 232, 240, 255),
                            width=max(2, S//256))
    # M polyline: x 24%..76%, y 18%..56%
    pts = [(0.255, 0.545), (0.345, 0.205), (0.455, 0.475),
           (0.565, 0.205), (0.655, 0.475), (0.745, 0.345)]
    pts = [(x*S, y*S) for x, y in pts]
    width = int(S * 0.082)
    total = sum(((pts[i+1][0]-pts[i][0])**2 +
                 (pts[i+1][1]-pts[i][1])**2) ** 0.5
                for i in range(len(pts)-1))
    done = 0.0
    for i in range(len(pts)-1):
        seg = ((pts[i+1][0]-pts[i][0])**2 +
               (pts[i+1][1]-pts[i][1])**2) ** 0.5
        steps = max(8, int(seg / (S*0.01)))
        for k in range(steps):
            t = k / steps
            x = pts[i][0] + (pts[i+1][0]-pts[i][0]) * t
            y = pts[i][1] + (pts[i+1][1]-pts[i][1]) * t
            col = lerp(NAVY, CYAN, (done + seg*t) / total) + (255,)
            d.ellipse([x-width/2, y-width/2, x+width/2, y+width/2],
                      fill=col)
        done += seg
    # Wordmark 'LeHa': bold, width ~52% of canvas, baseline ~82%
    text = 'LeHa'
    target_w = S * 0.52
    lo, hi = 10, S
    while lo < hi:
        mid = (lo + hi + 1) // 2
        f = ImageFont.truetype(str(FONT), mid)
        if d.textlength(text, font=f) <= target_w:
            lo = mid
        else:
            hi = mid - 1
    font = ImageFont.truetype(str(FONT), lo)
    tw = d.textlength(text, font=font)
    bbox = d.textbbox((0, 0), text, font=font)
    th = bbox[3] - bbox[1]
    x = (S - tw) / 2 - bbox[0]
    y = S * 0.82 - th - bbox[1]
    d.text((x, y), text, font=font, fill=NAVY + (255,))
    return img.resize((size, size), Image.LANCZOS)

def content_bbox(img):
    # bbox of pixels differing from corner/background
    px = img.convert('RGBA')
    w, h = px.size
    bg = px.getpixel((2, 2))
    mask = Image.new('L', (w, h), 0)
    mp = mask.load(); pp = px.load()
    for yy in range(h):
        for xx in range(w):
            r, g, b, a = pp[xx, yy]
            if a > 10 and (abs(r-bg[0]) + abs(g-bg[1]) +
                           abs(b-bg[2]) > 90 or bg[3] < 10):
                mp[xx, yy] = 255
    return mask.getbbox()

def main():
    master = draw_mark(1024)
    fg = draw_mark(1024, transparent=True)
    targets = {
        'android/res/drawable-nodpi/logo_final.png': 512,
        'desktop/assets/icon.png': 512,
        'desktop/app/icon.png': 512,
        'desktop/app/logo.png': 512,
    }
    for rel, size in targets.items():
        master.resize((size, size), Image.LANCZOS).save(ROOT / rel)
    fg.resize((512, 512), Image.LANCZOS).save(
        ROOT / 'android/res/drawable-nodpi/logo_foreground.png')
    for name, size in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96),
                       ('xxhdpi', 144), ('xxxhdpi', 192)]:
        d = ROOT / f'android/res/mipmap-{name}'
        d.mkdir(parents=True, exist_ok=True)
        icon = master.resize((size, size), Image.LANCZOS)
        icon.save(d / 'ic_launcher.png')
        # round variant: circular mask
        mask = Image.new('L', (size*4, size*4), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, size*4, size*4], fill=255)
        mask = mask.resize((size, size), Image.LANCZOS)
        rnd = icon.copy(); rnd.putalpha(mask)
        rnd.save(d / 'ic_launcher_round.png')
    ico_sizes = [(16,16),(24,24),(32,32),(48,48),(64,64),
                 (128,128),(256,256)]
    master.save(ROOT / 'desktop/assets/icon.ico', sizes=ico_sizes)
    # Contact sheet 48/72/96/192 on light+dark
    sheet = Image.new('RGBA', (980, 320), (255, 255, 255, 255))
    sd = ImageDraw.Draw(sheet)
    sd.rectangle([490, 0, 980, 320], fill=(15, 17, 23, 255))
    font = ImageFont.truetype(str(FONT), 20)
    measurements = {}
    x = 20
    for size in (48, 72, 96, 192):
        icon = master.resize((size, size), Image.LANCZOS)
        sheet.alpha_composite(icon, (x, 30))
        sheet.alpha_composite(icon, (x + 490, 30))
        sd.text((x, 250), f'{size}px', font=font, fill=(20, 26, 36, 255))
        sd.text((x + 490, 250), f'{size}px', font=font,
                fill=(242, 245, 250, 255))
        bb = content_bbox(icon)
        measurements[size] = {
            'bbox': bb,
            'pad_left_pct': round(bb[0]/size*100, 1),
            'pad_right_pct': round((size-bb[2])/size*100, 1),
            'pad_top_pct': round(bb[1]/size*100, 1),
            'pad_bottom_pct': round((size-bb[3])/size*100, 1),
            'content_w_pct': round((bb[2]-bb[0])/size*100, 1),
        }
        x += size + 24 if size < 192 else 0
    sheet.convert('RGB').save(ROOT / 'docs/logo-contact-sheet.png')
    lines = ['MuseLEHA logo 1.9.15 measurements (PIL, tools/make-logo.py)',
             'Mark: smaller M + bold LeHa wordmark, safe padding.']
    for size, m in measurements.items():
        lines.append(f"{size}px bbox={m['bbox']} "
                     f"pad L{m['pad_left_pct']}% R{m['pad_right_pct']}% "
                     f"T{m['pad_top_pct']}% B{m['pad_bottom_pct']}% "
                     f"contentW={m['content_w_pct']}%")
    (ROOT / 'docs/logo-measurements.txt').write_text(
        '\n'.join(lines) + '\n')
    print('\n'.join(lines))
    print(json.dumps(measurements))

if __name__ == '__main__':
    main()
