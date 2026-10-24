"""미리보기 녹화(DevPreview skinsrec 의 run/screenshots/rec_<장면>_####.png)를 움직이는 그림으로 잇는다.
GIF(어디서나 보임)와 WebP(같은 화질에 훨씬 작음) 둘 다. 0.1초마다 한 장이라 한 장 100ms.
python tools/weaponskins/record.py <출력 폴더> [장면 ...]   (장면 기본: swords bows gui)"""
import glob, os, sys
from PIL import Image

SHOTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'run', 'screenshots')
CROP = {
    # 장면별로 볼 곳만 — 가로 16:9 를 유지
    'swords': None,
    'bows': None,
    'gui': (0.25, 0.22, 0.95, 0.72),
}


def frames(clip, width):
    files = sorted(glob.glob(os.path.join(SHOTS, f'rec_{clip}_*.png')))
    out = []
    for f in files:
        im = Image.open(f).convert('RGB')
        box = CROP.get(clip)
        if box:
            w, h = im.size
            im = im.crop((int(box[0] * w), int(box[1] * h), int(box[2] * w), int(box[3] * h)))
        scale = width / im.width
        out.append(im.resize((width, int(im.height * scale)), Image.LANCZOS))
    return out


if __name__ == '__main__':
    dst = sys.argv[1]
    clips = sys.argv[2:] or ['swords', 'bows', 'gui']
    os.makedirs(dst, exist_ok=True)
    for clip in clips:
        fr = frames(clip, 800)
        if not fr:
            print(clip, '프레임 없음')
            continue
        webp = os.path.join(dst, f'{clip}.webp')
        fr[0].save(webp, save_all=True, append_images=fr[1:], duration=100, loop=0, quality=80, method=4)
        gif = os.path.join(dst, f'{clip}.gif')
        small = [f.resize((640, int(f.height * 640 / f.width)), Image.LANCZOS).quantize(colors=128, method=Image.Quantize.MEDIANCUT)
                 for f in fr]
        small[0].save(gif, save_all=True, append_images=small[1:], duration=100, loop=0, optimize=True, disposal=1)
        print(clip, len(fr), '장', os.path.getsize(webp) // 1024, 'KB(webp)', os.path.getsize(gif) // 1024, 'KB(gif)')
