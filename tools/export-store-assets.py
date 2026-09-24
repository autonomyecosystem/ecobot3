#!/usr/bin/env python3
"""Export the app's geometric robot mark and store banner; requires Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parent.parent / 'store' / 'graphics'
INK, GREEN, MUTED = '#070d12', '#00f5a0', '#9bb4c3'
FONT = '/usr/share/fonts/TTF/DejaVuSans.ttf'
if not Path(FONT).exists():
    FONT = '/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf'

def robot(draw, x, y, size):
    scale = size / 108
    for color, boxes in [(GREEN, [(50,24,58,36),(32,36,76,72),(24,44,30,64),(78,44,84,64),(36,76,48,84),(60,76,72,84)]),
                         (INK, [(38,44,50,54),(58,44,70,54),(40,62,68,66)])]:
        for x0,y0,x1,y1 in boxes:
            draw.rectangle((x+x0*scale,y+y0*scale,x+x1*scale,y+y1*scale), fill=color)

def export():
    OUT.mkdir(parents=True, exist_ok=True)
    icon = Image.new('RGB',(1024,1024),INK)
    robot(ImageDraw.Draw(icon),0,0,1024)
    icon.resize((512,512),Image.Resampling.LANCZOS).save(OUT/'icon-512.png')
    banner = Image.new('RGB',(2048,1000),INK)
    draw = ImageDraw.Draw(banner)
    for y in (160,330,670,840):
        draw.line([(50,y),(340,y),(420,y+55)], fill='#183b38', width=3)
    robot(draw,50,160,650)
    draw.line((740,200,740,800),fill='#21463e',width=3)
    draw.text((825,230),'ECOBOT-3',font=ImageFont.truetype(FONT,136),fill=GREEN)
    draw.text((835,430),'Il tuo robot, dal telefono.',font=ImageFont.truetype(FONT,55),fill='#e8f5f0')
    draw.text((835,585),'Installa via USB. Guida via Wi-Fi.',font=ImageFont.truetype(FONT,43),fill=MUTED)
    draw.text((835,670),'Anche senza Internet.',font=ImageFont.truetype(FONT,43),fill=MUTED)
    banner.resize((1024,500),Image.Resampling.LANCZOS).save(OUT/'feature-1024x500.png')
    print(OUT)

if __name__ == '__main__':
    export()
