"""Makes the window views for each kind of weather from the original view (v1.71 window_clear.jpg).
Run once: python3 tools/make_skies.py <window_clear.jpg> app/src/main/assets/"""
import sys, numpy as np, cv2
from PIL import Image, ImageDraw, ImageFilter
src, out = sys.argv[1], sys.argv[2]
v = np.asarray(Image.open(src).convert('RGB')).copy(); H, W = v.shape[:2]
L, R = 51, W - 52                                    # no frame: the view runs edge to edge
v[:, :L] = v[:, L:2*L][:, ::-1]; v[:, R:] = v[:, 2*R-W:R][:, ::-1]
# the blurred leaf at the top-left edge of the glass: covered with the sky beside it, feathered
blk = v[:340, 150:300][:, ::-1].astype(np.float32); a = np.clip((np.arange(150) - 110) / 40, 0, 1)[None, :, None]
fy = np.clip((340 - np.arange(340)) / 60, 0, 1)[:, None, None]
v[:340, :150] = (v[:340, :150] * np.maximum(a, 1 - fy) + blk * (1 - np.maximum(a, 1 - fy))).astype(np.uint8)
# 2.6: the plant and the mug's old place are now open glass on the sill picture, so the view behind them is
# painted in: the same rows from the open stretch between the Bible and the mug, laid across, only where they stood
fg = np.asarray(Image.open(src.replace("window_clear.jpg", "window_foreground.png")).convert("RGBA"))
obj = np.zeros(v.shape[:2], np.uint8)
oy = H - fg.shape[0]
obj[oy:, :][fg[..., 3] > 20] = 255
obj[:, :1004] = 0; obj[:, 1612:] = 0; obj[oy + 404:, :] = 0
obj = cv2.dilate(obj, np.ones((25, 25), np.uint8))
tile = v[:, 662:990]
band = np.concatenate([tile, tile[:, ::-1], tile], 1)[:, :608]
fill = v.copy(); fill[:, 1004:1612] = band
k = cv2.GaussianBlur(obj, (0, 0), 8).astype(np.float32)[..., None] / 255
v = (v * (1 - k) + fill * k).astype(np.uint8)
# the sun hidden behind cloud for grey weather
sunless = cv2.inpaint(v, (cv2.cvtColor(v, cv2.COLOR_RGB2GRAY) > 228).astype(np.uint8) * 255, 9, cv2.INPAINT_TELEA)
f = v.astype(np.float32)
y = np.linspace(0, 1, H)[:, None, None]
land = np.clip((np.arange(H)[:, None, None] - H*.47) / (H*.08), 0, 1)   # 0 sky, 1 hills and trees
g = f.mean(2, keepdims=True)
fs = cv2.GaussianBlur(sunless, (0, 0), 1).astype(np.float32); gs = fs.mean(2, keepdims=True)
def save(name, a, q=86):
    Image.fromarray(np.clip(a, 0, 255).astype(np.uint8)).save(out + 'sky_' + name + '.jpg', quality=q)
# the original golden-hour view: partly cloudy
save('partly', f)
# clear day: blue sky, the clouds thinned, brighter land
blue = np.array([88, 150, 222]) * (1 - y) + np.array([196, 222, 246]) * y
cloud = np.clip((g - 70) / 120, 0, 1) * .45
sky = blue * (1 - cloud) + 250 * cloud
save('sunny', sky * (1 - land) + np.clip(f * 1.18 + 14, 0, 255) * land)
# overcast
save('cloudy', (g * .75 + f * .25) * .92 + 18)
# rain and storm: grey, darker, cool
rain = (gs * .8 + fs * .2) * .55; rain[..., 2] += 14
save('rain', rain); save('storm', rain * .72)
# snow: pale and soft, white land
snow = gs * .35 + fs * .12 + 175 * .5; snow[..., 2] += 8
snow = snow * (1 - land * .35) + 232 * land * .35
save('snow', snow)
# fog: haze over the hills
fog = fs * .45 + 168 * .55; fog = fog * (1 - land * .4) + (gs * .4 + 150) * land * .4
save('fog', cv2.GaussianBlur(fog, (0, 0), 2.2))
# clear night: deep sky with a moon, dark hills; the stars twinkle in the app
nsky = np.array([8, 12, 30]) * (1 - y) + np.array([30, 40, 72]) * y
nland = f * .2 * np.array([.6, .7, 1.0])
night = nsky * (1 - land) + nland * land
im = Image.fromarray(np.clip(night, 0, 255).astype(np.uint8))
glow = Image.new('L', im.size, 0); ImageDraw.Draw(glow).ellipse([1130, 196, 1230, 296], fill=120)
glow = glow.filter(ImageFilter.GaussianBlur(28))
im = Image.composite(Image.new('RGB', im.size, (120, 130, 160)), im, glow)
ImageDraw.Draw(im).ellipse([1158, 224, 1202, 268], fill=(246, 240, 222))
im.save(out + 'sky_night.jpg', quality=86)
# cloudy night: clouds lit faintly by the town
cn = (gs * .3 + 6) * np.array([.75, .82, 1.0]); cn = cn * (1 - land) + nland * land
save('night_cloudy', cn)
