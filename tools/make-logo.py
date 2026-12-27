#!/usr/bin/env python3
"""MuseLEHA logo 1.9.16: ORIGINAL script-M mark + original colours
(Navy #0A1A54 / Blue #0047D6 / Cyan #00B2EB), restored per Ha
27/12/2026. Mark extracted verbatim from published 1.9.10
logo_final.png (docs/brand/mark-original.png) — not redrawn, not
recoloured, not the 1.9.15 geometric LeHa mark. Boards:
docs/brand/board-1-nhan-dien.png, board-2-giao-dien.png."""
import pathlib
from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
MARK = Image.open(ROOT / 'docs/brand/mark-original.png').convert('RGBA')
FONT = ROOT / 'android/res/font/inter_bold.ttf'
FONT_LIGHT = ROOT / 'android/res/font/inter_light.ttf'
NAVY, BLUE, CYAN = (10, 26, 84), (0, 71, 214), (0, 178, 235)
WHITE = (255, 255, 255, 255)
LINE = (228, 232, 240, 255)


def paste_mark(img, box):
    x, y, bw, bh = box
    s = min(bw / MARK.width, bh / MARK.height)
    m = MARK.resize((max(1, int(MARK.width * s)),
                     max(1, int(MARK.height * s))), Image.LANCZOS)
    img.alpha_composite(m, (int(x + (bw - m.width) / 2),
                            int(y + (bh - m.height) / 2)))


def icon(size, transparent=False):
    img = Image.new('RGBA', (size, size),
                    (0, 0, 0, 0) if transparent else WHITE)
    if not transparent:
        d = ImageDraw.Draw(img)
        m = max(1, int(size * .012))
        d.rounded_rectangle([m, m, size - m - 1, size - m - 1],
                            radius=int(size * .20), outline=LINE,
                            width=max(1, size // 256))
    paste_mark(img, (size * .14, size * .22, size * .72, size * .56))
    return img


def final(size=512):
    img = Image.new('RGBA', (size, size), WHITE)
    paste_mark(img, (size * .17, size * .13, size * .66, size * .48))
    d = ImageDraw.Draw(img)
    # Board v4: Muse main, LEHA ~half size, baseline aligned.
    f = ImageFont.truetype(str(FONT), int(size * .15))
    fs = ImageFont.truetype(str(FONT_LIGHT), int(size * .075))
    wa, wb = d.textlength('Muse', font=f), d.textlength('LEHA', font=fs)
    x, base = (size - wa - wb) / 2, size * .82
    d.text((x, base), 'Muse', font=f, fill=NAVY, anchor='ls')
    d.text((x + wa, base + size * .02), 'LEHA', font=fs, fill=BLUE, anchor='ls')
    return img


def main():
    res = ROOT / 'android/res'
    icon(512, transparent=True).save(res / 'drawable-nodpi/logo_foreground.png')
    fin = final(512)
    fin.save(res / 'drawable-nodpi/logo_final.png')
    fin.save(ROOT / 'desktop/app/logo.png')
    for name, size in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96),
                       ('xxhdpi', 144), ('xxxhdpi', 192)]:
        ic = icon(size)
        ic.save(res / f'mipmap-{name}/ic_launcher.png')
        ic.save(res / f'mipmap-{name}/ic_launcher_round.png')
    sheet = Image.new('RGBA', (1024, 560), (246, 247, 250, 255))
    for i, size in enumerate([192, 144, 96, 72, 48]):
        sheet.alpha_composite(icon(size), (40 + i * 200, 40))
    sheet.alpha_composite(fin.resize((320, 320), Image.LANCZOS), (40, 220))
    dark = Image.new('RGBA', (560, 320), (13, 17, 28, 255))
    paste_mark(dark, (30, 80, 240, 160))
    d = ImageDraw.Draw(dark)
    f = ImageFont.truetype(str(FONT), 54)
    fs = ImageFont.truetype(str(FONT_LIGHT), 27)
    d.text((300, 185), 'Muse', font=f, fill=(255, 255, 255), anchor='ls')
    d.text((300 + d.textlength('Muse', font=f), 195), 'LEHA',
           font=fs, fill=CYAN, anchor='ls')
    sheet.alpha_composite(dark, (420, 220))
    sheet.convert('RGB').save(ROOT / 'docs/logo-contact-sheet.png')
    lines = ['MuseLEHA logo 1.9.16 (tools/make-logo.py)',
             'Original script-M (1.9.10), Navy #0A1A54 Blue #0047D6 Cyan #00B2EB.']
    for size in [48, 72, 96, 192]:
        bbox = icon(size, transparent=True).getbbox()
        lines.append(f'{size}px bbox={bbox} contentW={(bbox[2]-bbox[0])/size:.1%}')
    (ROOT / 'docs/logo-measurements.txt').write_text('\n'.join(lines) + '\n')
    print('\n'.join(lines))


if __name__ == '__main__':
    main()
