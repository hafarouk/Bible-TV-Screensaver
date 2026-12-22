"""2.6: takes the plant off the sill and moves the mug into its place, on both sill pictures.
Run once on the 2.5 pictures: python3 tools/make_sill.py app/src/main/assets/"""
import sys, numpy as np, cv2
from PIL import Image
sys.path.insert(0, __file__.rsplit("/", 1)[0])
from scene_edit import PLANT, MUG, DX, clone, match_light

LEDGE = 388                   # sill rows below this are wood (the window ledge and the plank)

def mug_mask(img):
    x0, x1 = MUG
    a = img[..., 3].astype(np.float32) / 255
    rgb = img[..., :3].astype(np.float32)
    hsv = cv2.cvtColor(img[..., :3], cv2.COLOR_RGB2HSV).astype(np.float32)
    m = np.zeros(a.shape, np.uint8)
    blk = slice(150, 472), slice(x0, x1)
    above = np.zeros(a.shape, bool); above[150:LEDGE, x0:x1] = True
    light = (rgb.mean(2) > 105) & (hsv[..., 1] < 110)
    m[above & (a > .5)] = 255
    region = np.zeros(a.shape, bool); region[LEDGE - 20:466, x0:x1] = True
    m[region & light] = 255
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8))
    # fill the inside (the coffee) so the cup is whole
    ff = m.copy(); h, w = m.shape
    cv2.floodFill(ff, np.zeros((h + 2, w + 2), np.uint8), (0, 0), 255)
    m = m | (~ff & 255)
    keep = np.zeros_like(m); keep[blk] = m[blk]
    # keep the biggest piece (the mug)
    n, lab, st, _ = cv2.connectedComponentsWithStats(keep)
    if n > 1:
        big = 1 + np.argmax(st[1:, cv2.CC_STAT_AREA]); keep = np.where(lab == big, 255, 0).astype(np.uint8)
    return cv2.GaussianBlur(keep, (0, 0), 1.2)

def edit(path):
    img = np.asarray(Image.open(path).convert("RGBA")).copy()
    orig = img.copy()
    # one band of bare wood from the clean stretch between the Bible and the mug, laid twice (the second mirrored)
    # over everything from the mug to the end of the sill
    L, R, y0, y1 = 1004, 1612, LEDGE - 8, 480
    clean = orig[y0:y1, 662:990].copy()
    band = np.concatenate([clean, clean[:, ::-1], clean], 1)[:, :R - L]
    img[:y0, L:R, 3] = 0                                          # the glass above the ledge: clear
    full = img.copy(); full[y0:y1, L:R] = band
    w = R - L; m = np.ones(w, np.float32); ramp = np.linspace(0, 1, 30); m[:30] = ramp; m[-30:] = ramp[::-1]
    img[y0:y1, L:R] = (img[y0:y1, L:R] * (1 - m[None, :, None]) + full[y0:y1, L:R] * m[None, :, None]).astype(np.uint8)
    match_light(img, L, R, y0, y1, y1, y1 + 24)
    # the mug: what differs between the original and the bare wood, plus its part above the ledge
    x0, x1 = MUG
    d = np.abs(orig[..., :3].astype(np.int16) - img[..., :3].astype(np.int16)).max(2)
    m = np.zeros(d.shape, np.uint8)
    # the cup's width from its part above the ledge; its foot is the last row that is mostly lighter than the wood
    up = orig[150:LEDGE, x0:x1, 3] > 128
    cols = np.where(up.any(0))[0]; cl, cr = x0 + cols.min(), x0 + cols.max() + 1
    lighter = orig[..., :3].astype(np.int16).mean(2) - img[..., :3].astype(np.int16).mean(2)
    body = slice(cl + 10, cr - 40)                                # the body, without the handle
    foot = max(r for r in range(LEDGE, 472) if (lighter[r, body] > 8).mean() > .45) + 2
    m[150:foot - 16, cl:cr][d[150:foot - 16, cl:cr] > 30] = 255
    # the rounded foot: the body only, narrowing a little to the bottom
    bl, br = cl + 3, cr - 46
    for r in range(foot - 16, foot + 9):
        t = (r - (foot - 16)) / 25.0
        inset = int(round(10 * t * t))
        m[r, bl + inset:br - inset] = 255
    m[150:LEDGE, x0:x1][orig[150:LEDGE, x0:x1, 3] > 128] = 255
    m = cv2.morphologyEx(m, cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, np.ones((11, 11), np.uint8))
    ff = m.copy(); h, w = m.shape
    cv2.floodFill(ff, np.zeros((h + 2, w + 2), np.uint8), (0, 0), 255)
    m = m | (~ff & 255)
    n, lab, st, _ = cv2.connectedComponentsWithStats(m)
    if n > 1:
        big = 1 + np.argmax(st[1:, cv2.CC_STAT_AREA]); m = np.where(lab == big, 255, 0).astype(np.uint8)
    mm = cv2.GaussianBlur(m, (0, 0), 1.0).astype(np.float32) / 255
    y_base = int(np.where(mm.max(1) > .5)[0].max())
    cx = int(np.where(mm.max(0) > .5)[0].mean()) + DX
    # a soft shadow where the mug now stands, then the mug itself
    sh = np.zeros(img.shape[:2], np.float32)
    cv2.ellipse(sh, (cx - 8, y_base - 3), (88, 12), 0, 0, 360, 1, -1)
    sh = cv2.GaussianBlur(sh, (0, 0), 8) * .5
    img[..., :3] = (img[..., :3] * (1 - sh[..., None])).astype(np.uint8)
    moved = np.zeros_like(mm); moved[:, DX:] = mm[:, :-DX]
    src = np.zeros_like(orig); src[:, DX:] = orig[:, :-DX]
    a = moved[..., None]
    img[..., :3] = (src[..., :3] * a + img[..., :3] * (1 - a)).astype(np.uint8)
    img[..., 3] = np.maximum(img[..., 3], (moved * 255).astype(np.uint8))
    Image.fromarray(img).save(path)
    return cx, y_base

if __name__ == "__main__":
    out = sys.argv[1]
    for n in ("sill_lit.png", "sill_day.png"):
        print(n, "mug now centred at x, base y:", edit(out + n))
