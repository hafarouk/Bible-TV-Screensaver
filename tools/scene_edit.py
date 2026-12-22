"""Shared edits for the window scene (2.6): the plant is taken away and the mug moves into its place.
Coordinates are in the 1672-wide scene; the sill picture is the scene's bottom 561 rows (sill y = scene y - 380)."""
import numpy as np, cv2

PLANT = (1258, 1585)          # x range of the plant and its pot
MUG = (1040, 1232)            # x range of the mug with its handle
DX = 302                      # the mug moves right by this much, to stand where the pot stood
SILL_TOP = 380                # scene row where the sill picture starts

def clone(img, x0, x1, y0, y1, dx, feather=26):
    """Covers columns x0..x1 (rows y0..y1) with the same rows taken dx to the left, blended in at the edges."""
    src = img[y0:y1, x0 - dx:x1 - dx].astype(np.float32)
    dst = img[y0:y1, x0:x1].astype(np.float32)
    w = x1 - x0
    m = np.ones(w, np.float32)
    ramp = np.linspace(0, 1, feather)
    m[:feather] = ramp; m[-feather:] = ramp[::-1]
    m = m[None, :, None] if img.ndim == 3 else m[None, :]
    img[y0:y1, x0:x1] = (dst * (1 - m) + src * m).astype(img.dtype)

def match_light(img, x0, x1, y0, y1, ref_y0, ref_y1):
    """Evens out the light of a cloned block to the columns just below it (the lantern lights the sill unevenly)."""
    blk = img[y0:y1, x0:x1, :3].astype(np.float32)
    want = img[ref_y0:ref_y1, x0:x1, :3].astype(np.float32).mean((0, 2))
    have = blk[-12:].mean((0, 2)) + 1
    g = cv2.GaussianBlur((want / have)[None, :].astype(np.float32), (0, 0), 12)[0]
    img[y0:y1, x0:x1, :3] = np.clip(blk * g[None, :, None], 0, 255).astype(np.uint8)
