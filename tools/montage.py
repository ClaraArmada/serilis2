import sys, glob, os
from PIL import Image
fs = sorted(glob.glob(os.path.join(sys.argv[1], '*.png')))
ims = [Image.open(f) for f in fs]
W = sum(i.width for i in ims) + 10 * len(ims); H = max(i.height for i in ims)
out = Image.new('RGB', (W, H), 'white'); x = 0
for i in ims:
    out.paste(i, (x, 0)); x += i.width + 10
out.save(sys.argv[2]); print([os.path.basename(f) for f in fs])
