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
                return r.read().decode("utf-8", "replace")
        except Exception as e:
            err = e; time.sleep(2)
    raise err

def clean(s):
    s = re.sub(r"<[^>]+>", " ", s)
    return re.sub(r"\s+", " ", html.unescape(s)).strip()

def main():
    try:
        root = get(BASE)
    except Exception as e:
        print("Synaxarium site not reachable, keeping the old file:", e); return
    months = sorted(set(re.findall(r'href="(?:https?://st-takla\.org)?/?(?:Full-Free-Coptic-Books/Synaxarium-or-Synaxarion/)?((?:0[1-9]|1[0-3])-[A-Za-z-]+)/?"', root)))
    if not months:
        months = sorted(set(m for m in re.findall(r'Synaxarium-or-Synaxarion/((?:0[1-9]|1[0-3])-[A-Za-z-]+)/', root)))
    print("months:", months)
    out = {}
    for m in months:
        mi = int(m[:2])
        try:
            page = get(BASE + m + "/")
        except Exception as e:
            print("skip", m, e); continue
        # each day's page: NN-Name.html inside the month folder, with the commemorations as link text in its row
        for row in re.findall(r"<tr[^>]*>(.*?)</tr>", page, re.S | re.I):
            links = re.findall(r'href="([^"]*?(\d{2})-[A-Za-z-]+\.html)"[^>]*>(.*?)</a>', row, re.S | re.I)
            if not links: continue
            href, day, _ = links[0]
            d = int(day)
            url = href if href.startswith("http") else BASE + m + "/" + href.split("/")[-1]
            names = []
            for _, _, t in links:
                t = clean(t)
                if t and not re.fullmatch(r"[\d\s\-/]+", t) and re.search(r"[\u0600-\u06FF]", t) and t not in names: names.append(t)
            key = "%d-%d" % (mi, d)
            e = out.setdefault(key, {"url": url, "names": []})
            for n in names:
                if n not in e["names"]: e["names"].append(n)
        # days with no table row: the day's page by its usual name
        for d in range(1, 31 if mi < 13 else 7):
            out.setdefault("%d-%d" % (mi, d), {"url": BASE + m + "/%02d-%s.html" % (d, m[3:]), "names": []})
    if len(out) < 300:
        print("Too few days found (%d), keeping the old file" % len(out)); return
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, separators=(",", ":"))
    named = sum(1 for v in out.values() if v["names"])
    print("Synaxarium days:", len(out), "with names:", named, "example 4-10:", out.get("4-10"))

if __name__ == "__main__":
    main()
