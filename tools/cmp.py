import sys, os
from PIL import Image
d = sys.argv[1]
for n in sys.argv[2:]:
    im = Image.open(os.path.join(d, n + '.png')).convert('RGB'); px = im.load(); w, h = im.size
    print(n, 'sky pixels', sum(1 for y in range(300, h) for x in range(w) if px[x, y] == (0x9C, 0xC4, 0xE8)))
ims = [Image.open(os.path.join(d, n + '.png')).crop((700, 300, 1100, 520)) for n in sys.argv[2:]]
out = Image.new('RGB', (410 * len(ims), 220), 'white')
for k, im in enumerate(ims): out.paste(im, (k * 410, 0))
out.resize((out.width * 2, 440), Image.NEAREST).save(os.path.join(d, 'cmp.png'))
