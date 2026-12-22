#!/usr/bin/env python3
"""Build a copyright-safe offline bilingual collection (Arabic SVD 1865, English KJV 1769).
Source: https://github.com/midvash/bible-data (both public domain).
Exactly paired OSIS references; verify >= 300 distinct verses so 15s rotation can last > 1 hour.
"""
import json,urllib.request,pathlib
BOOKS=["Ps","Prov","Matt","Mark","Luke","John","Rom","Phil","Isa","1John","Eph"]
BASE="https://raw.githubusercontent.com/midvash/bible-data/main/versions"
def load(lang,version,book):
 url=f"{BASE}/{lang}/{version}/books/{book}.json"
 req=urllib.request.Request(url,headers={"User-Agent":"VelthonBibleTV/1.4 public-domain-data"})
 with urllib.request.urlopen(req,timeout=45) as f:return json.load(f)
def flatten(book):
 return {(chapter["chapter"],v["number"]):v["text"] for chapter in book["chapters"] for v in chapter["verses"]}
# "Read me when..." moods: 100 hand-picked verses for each feeling (scripts/moods.py)
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from moods import MOODS as _M
MOODS = {m: [r.strip() for r in t.replace("\n", " ").split(";") if r.strip()] for m, t in _M.items()}
import re
def whole(en,ar):
 """A complete thought on its own: ends a sentence in both languages and does not carry on a story."""
 en=en.strip(); ar=ar.strip()
 if not re.search(r'[.!?][\'")\]]*$',en): return False
 if not re.search(r'[.!؟?»][\'")»]*$',ar): return False
 if re.match(r'(And|Then|Now|So|But when|And when|Wherefore|Therefore|After|When|Also|Moreover|Furthermore)\b',en): return False
 # a screensaver verse should lift the heart: about God, love, peace, hope... and not about enemies, curses or a story's details
 return bool(GOOD.search(en)) and not BAD.search(en)
# every verse gets the feeling it speaks to, so its words take that mood's colour (the hand-picked 72 keep theirs)
FEEL=[('angry',r'\b(anger|angry|wrath|forgiv\w*|patien\w*|longsuffering|slow to|soft answer|meek\w*|gentle\w*|peacemakers?|strife|bear with|revenge|avenge)\b'),
 ('sad',r'\b(comfort\w*|tears?|weep\w*|mourn\w*|broken\w*|sorrow\w*|heal\w*|wipe|cast down|heavy|afflict\w*|grie\w+|distress\w*)\b'),
 ('lonely',r'\b(with thee|with you|with me|forsake\w*|leave thee|alone|nigh|abide\w*|friends?|never leave|beside|dwell\w* in)\b'),
 ('anxious',r'\b(fear\w*|afraid|peace\w*|trust\w*|careful|anxious|rest|refuge|fortress|shield|strength|keep\w*|safe\w*|deliver\w*|help\w*|hope)\b'),
 ('happy',r'\b(joy\w*|rejoic\w*|glad\w*|merry|delight\w*|happy|laugh\w*|blessed|good|light|life|faith\w*)\b'),
 ('thankful',r'\b(thank\w*|prais\w*|glor\w+|bless\w*|magnif\w*|sing\w*|exalt\w*|worship\w*|great\w*|merc\w+|grace|love\w*|kind\w*)\b')]
def feeling(en):
 for k,r in FEEL:
  if re.search(r,en,re.I): return k
 return ""
GOOD=re.compile(r'\b(God|Lord|LORD|love\w*|peace|joy\w*|faith\w*|hope|grace|merc\w+|prais\w+|bless\w*|light|heart|soul|strength|trust\w*|salvation|rejoic\w+|comfort\w*|thank\w*|good\w*|shepherd|rest|refuge|truth|life|Father|spirit|Spirit|help|kind\w*)\b')
BAD=re.compile(r'\b(wicked\w*|evil\w*|enem\w+|destroy\w*|destruction|slay|slain|slew|wrath|curse\w*|abomination\w*|harlot\w*|whore\w*|fool\w*|churl\w*|hate\w*|hatred|vengeance|kill\w*|die|died|dead|death|perish\w*|adversar\w*|blood\w*|sword\w*|ungodly|transgressor\w*|scorner\w*|sluggard|devour\w*|burn\w*|fire|smite|smote|vomit|iniquit\w*|woe|severity|cut off|cast us off|armies|requite|none to|lie|ashes|deceived|spoil|oxen|ox|horse|unclean|answered|said unto|saith unto him|disciples|Pharisees|Jews|Jerusalem|Israel|Judah|Babylon|Egypt|Assyria\w*|daughter of|silver|gold|rooted up|sacrifice\w*|thundereth|melteth|fatherless|Moab\\w*|Edom|Zion|concerning|Ephraim|Jacob|tribes?|nations|heathen|kings?)\b',re.I)
def main():
 result=[]
 mood_of={r:m for m,refs in MOODS.items() for r in refs}
 texts={}
 books=list(BOOKS)+sorted({r.rsplit(" ",1)[0] for r in mood_of} - set(BOOKS))
 for book in books:
  a=flatten(load("ar","svd",book));e=flatten(load("en","kjv",book))
  general=book in BOOKS
  for (ch,num),ar in a.items():
   en=e.get((ch,num)); ref=f"{book} {ch}:{num}"
   if not en: continue
   if ref in mood_of: texts[ref]=(ar.strip(),en.strip()); continue
   if general and 28<=len(ar)<=240 and 22<=len(en)<=250 and whole(en,ar):
    v={"ar":ar.strip(),"en":en.strip(),"ref":ref}
    f=feeling(v["en"])
    if f: v["mood"]=f
    result.append(v)
 # each mood: its verses in the order they were chosen, the first 100 that exist in both Bibles
 picked={}
 for m,refs in MOODS.items():
  got=[r for r in refs if r in texts][:100]
  picked[m]=len(got)
  for r in got: result.append({"ar":texts[r][0],"en":texts[r][1],"ref":r,"mood":m,"pick":1})
 print("mood verses:",picked,"not in the Bible data:",[r for r in mood_of if r not in texts])
 # "All verses" shows the same 600 hand-picked verses, so every verse on screen was chosen by hand
 result=[v for v in result if v.get("pick")]
 short=[m for m,n in picked.items() if n<100]
 if short: raise RuntimeError("Fewer than 100 verses for: "+", ".join(short))
 target=pathlib.Path("app/src/main/assets/bible_verses.json")
 target.parent.mkdir(parents=True,exist_ok=True)
 target.write_text(json.dumps(result,ensure_ascii=False),encoding="utf-8")
 print("Bundled",len(result),"paired public-domain Bible verses, bytes:",target.stat().st_size)
if __name__=="__main__":main()
