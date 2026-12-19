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
# "Read me when..." moods (v2.0): each verse belongs to one feeling; the texts come from the same public-domain Bibles
MOODS={
 "happy":["Ps 118:24","Ps 16:11","Phil 4:4","Ps 126:3","Prov 17:22","Isa 61:10","John 15:11","Rom 15:13","Ps 32:11","Ps 37:4","Prov 15:13","Ps 5:11"],
 "thankful":["Ps 107:1","Ps 100:4","Ps 136:1","Eph 5:20","Ps 9:1","Ps 28:7","Ps 95:2","Ps 103:2","Ps 118:29","Ps 92:1","Ps 106:1","Ps 69:30"],
 "angry":["Prov 15:1","Eph 4:26","Eph 4:31","Eph 4:32","Prov 14:29","Prov 16:32","Prov 29:11","Ps 37:8","Matt 5:44","Rom 12:19","Prov 19:11","Rom 12:21"],
 "anxious":["Phil 4:6","Phil 4:7","Matt 6:34","Isa 41:10","Ps 55:22","Matt 11:28","John 14:27","Ps 94:19","Isa 26:3","Ps 56:3","Matt 6:33","Ps 4:8"],
 "lonely":["Ps 27:10","Ps 68:6","Matt 28:20","John 14:18","Isa 43:2","Ps 23:4","Rom 8:38","Rom 8:39","Ps 139:7","Isa 49:15","Ps 46:1","Ps 73:23"],
 "sad":["Ps 34:18","Ps 147:3","Matt 5:4","John 16:22","Ps 30:5","Isa 61:3","Ps 42:11","John 16:33","Rom 8:28","Ps 126:5","Isa 40:31","Ps 119:50"],
}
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
 for book in BOOKS:
  a=flatten(load("ar","svd",book));e=flatten(load("en","kjv",book))
  for (ch,num),ar in a.items():
   en=e.get((ch,num)); ref=f"{book} {ch}:{num}"
   if en and (ref in mood_of or (28<=len(ar)<=240 and 22<=len(en)<=250 and whole(en,ar))):
    v={"ar":ar.strip(),"en":en.strip(),"ref":ref}
    if ref in mood_of: v["mood"]=mood_of[ref]
    else:
     m=feeling(v["en"])
     if m: v["mood"]=m
    result.append(v)
 if len(result)<300:raise RuntimeError("Not enough distinct verified verses: "+str(len(result)))
 got={v["ref"] for v in result if "mood" in v}
 missing=[r for r in mood_of if r not in got]
 if missing: raise RuntimeError("Mood verses missing from the Bible data: "+", ".join(missing))
 target=pathlib.Path("app/src/main/assets/bible_verses.json")
 target.parent.mkdir(parents=True,exist_ok=True)
 target.write_text(json.dumps(result,ensure_ascii=False),encoding="utf-8")
 print("Bundled",len(result),"paired public-domain Bible verses, bytes:",target.stat().st_size)
if __name__=="__main__":main()
