"""Builds assets/synaxarium_ar.json: for each Coptic day, the Arabic Synaxarium page on St-Takla.org and the
names of that day's commemorations (as St-Takla lists them). The app shows the names in Arabic and a QR code to
the page, so the full story is read on the site itself; no story text is copied into the app.

Runs in CI (it needs the internet). If the site cannot be reached, it keeps the file already in the repo."""
import json, os, re, sys, time, urllib.request, html

BASE = "https://st-takla.org/Full-Free-Coptic-Books/Synaxarium-or-Synaxarion/"
OUT = "app/src/main/assets/synaxarium_ar.json"
UA = {"User-Agent": "Mozilla/5.0 (VelthonBibleTV synaxarium index)"}

def get(url):
    for i in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=30) as r:
                raw = r.read()
                cs = re.search(rb'charset=["\']?([A-Za-z0-9_-]+)', raw[:3000])
                enc = cs.group(1).decode().lower() if cs else (r.headers.get_content_charset() or "")
                for e in ([enc] if enc else []) + ["utf-8", "cp1256"]:
                    try: return raw.decode(e)
                    except Exception: pass
                return raw.decode("cp1256", "replace")      # St-Takla's Arabic pages are windows-1256
        except Exception as e:
            err = e; time.sleep(2)
    raise err

def clean(s):
    s = re.sub(r"<[^>]+>", " ", s)
    return re.sub(r"\s+", " ", html.unescape(s)).strip()

def names_on_day(url, debug=False):
    """The commemorations of one day, from its page: the links to each saint's own page, else the numbered lines."""
    page = get(url)
    stem = url.rsplit("/", 1)[-1][:-5]          # e.g. 10-Keyahk
    found = []
    for href, text in re.findall(r'href="([^"]*?)"[^>]*>(.*?)</a>', page, re.S | re.I):
        f = href.rsplit("/", 1)[-1]
        if f.startswith(stem) and f != stem + ".html" and f.endswith(".html"):
            t = clean(text)
            if re.search(r"[\u0600-\u06FF]", t) and 6 < len(t) < 160 and t not in found: found.append(t)
    if not found:
        body = clean(re.sub(r"(?is)<(script|style)[^>]*>.*?</\1>", " ", page))
        for m in re.finditer(r"(?:^|\s)(\d{1,2})\s*[-–.]\s*([\u0600-\u06FF][^0-9]{6,140}?)(?=\s+\d{1,2}\s*[-–.]\s|\s{2}|$)", body):
            t = m.group(2).strip(" .،")
            if t not in found: found.append(t)
            if len(found) >= 6: break
    if debug:
        print("DEBUG", url, "found:", found[:6])
        print("DEBUG body:", clean(page)[:1500])
    return found[:6]

def main():
    if os.path.exists(OUT) and not os.environ.get("SYNAX_FORCE"):
        try:
            old = json.load(open(OUT, encoding="utf-8"))
            if sum(1 for v in old.values() if v.get("names")) > 200:
                print("Synaxarium index already in the repo:", len(old), "days"); return
        except Exception: pass
    try:
        root = get(BASE)
    except Exception as e:
        print("Synaxarium site not reachable, keeping the old file:", e); return
    # the month pages: El-Seneksar-or-Sanaksar-01-Tout.html ... and the Kiahk folder index 04-Keyahk/
    pages = set(re.findall(r'(El-Seneksar-or-Sanaksar-(?:0[1-9]|1[0-3])-[A-Za-z]+\.html)', root))
    pages |= set(re.findall(r'Synaxarium-or-Synaxarion/((?:0[1-9]|1[0-3])-[A-Za-z]+/)', root))
    if not pages: pages = {"04-Keyahk/"}
    print("month pages:", sorted(pages))
    out = {}
    seen = set()
    todo = sorted(pages)
    while todo:
        pg = todo.pop(0)
        if pg in seen: continue
        seen.add(pg)
        try:
            page = get(BASE + pg)
        except Exception as e:
            print("skip", pg, e); continue
        # other month pages linked from this one (each page lists all thirteen)
        for more in re.findall(r'(El-Seneksar-or-Sanaksar-(?:0[1-9]|1[0-3])-[A-Za-z]+\.html)', page):
            if more not in seen: todo.append(more)
        # each day: a link into the month's folder, NN-Name/DD-Name.html, whose text names the commemorations
        for href, mm, dd, text in re.findall(r'href="([^"]*?((?:0[1-9]|1[0-3]))-[A-Za-z]+/(\d{2})-[A-Za-z-]+\.html)"[^>]*>(.*?)</a>', page, re.S | re.I):
            mi, d = int(mm), int(dd)
            if not (1 <= d <= 30): continue
            url = href if href.startswith("http") else BASE + href.split("Synaxarium-or-Synaxarion/")[-1].lstrip("/")
            key = "%d-%d" % (mi, d)
            e = out.setdefault(key, {"url": url, "names": []})
            t = clean(text)
            # the link text may hold several numbered feasts: "27- ... 28- ..."
            for part in re.split(r"\s*\d+\s*[-–.]\s*", t):
                part = part.strip(" -–.")
                if part and re.search(r"[\u0600-\u06FF]", part) and part not in e["names"]: e["names"].append(part)
    print("days found:", len(out))
    # the names of each day's saints, from the day's own page
    for i, (key, e) in enumerate(sorted(out.items())):
        if e["names"]: continue
        try:
            e["names"] = names_on_day(e["url"], debug=(key == "4-10"))
        except Exception as ex:
            if i < 3: print("day page failed", key, ex)
    if len(out) < 300:
        print("Too few days found (%d), keeping the old file" % len(out)); return
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    named = sum(1 for v in out.values() if v["names"])
    print("Synaxarium days:", len(out), "with names:", named, "example 4-10:", out.get("4-10"))

if __name__ == "__main__":
    main()
