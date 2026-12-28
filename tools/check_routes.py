"""Checks routes/scenic.json before it goes live. Run: python3 tools/check_routes.py [--online]"""
import json, math, sys, time, urllib.parse, urllib.request

KINDS = {"SCENIC", "WINE"}
def km(a, b):
    r = math.radians; d = math.sin(r(b[0]-a[0])/2)**2 + math.cos(r(a[0]))*math.cos(r(b[0]))*math.sin(r(b[1]-a[1])/2)**2
    return 12742 * math.asin(math.sqrt(d))

def check(d):
    bad = []
    if not isinstance(d.get("version"), int) or d["version"] < 1: bad.append("version must be a whole number from 1")
    ids = set()
    for r in d.get("routes", []):
        rid = r.get("id", "?")
        if rid in ids: bad.append(f"{rid}: the id is used twice")
        ids.add(rid)
        for k in ("name", "region", "about", "season"):
            if not str(r.get(k, "")).strip(): bad.append(f"{rid}: '{k}' is missing")
        if r.get("kind") not in KINDS: bad.append(f"{rid}: kind must be SCENIC or WINE")
        if not isinstance(r.get("days"), int) or not 1 <= r["days"] <= 14: bad.append(f"{rid}: days must be 1 to 14")
        st = r.get("stops", [])
        if len(st) < 2: bad.append(f"{rid}: needs at least two stops")
        for i, s in enumerate(st):
            n = s.get("name", f"stop {i+1}")
            if not str(s.get("name", "")).strip(): bad.append(f"{rid}: stop {i+1} has no name")
            lat, lng = s.get("lat"), s.get("lng")
            if not isinstance(lat, (int, float)) or not isinstance(lng, (int, float)): bad.append(f"{rid}/{n}: lat and lng must be numbers"); continue
            if not (-35.5 <= lat <= -21.5 and 16 <= lng <= 33.5): bad.append(f"{rid}/{n}: {lat}, {lng} is outside South Africa (lat and lng swapped?)")
            if not isinstance(s.get("visit", 0), int) or not 0 <= s.get("visit", 0) <= 600: bad.append(f"{rid}/{n}: visit must be 0 to 600 minutes")
            if i and isinstance(st[i-1].get("lat"), (int, float)) and km((st[i-1]["lat"], st[i-1]["lng"]), (lat, lng)) > 400: bad.append(f"{rid}/{n}: more than 400 km from the stop before")
        if r.get("days", 1) > 1 and sum(1 for s in st[1:] if s.get("night")) < r["days"] - 1: bad.append(f"{rid}: needs at least {r['days']-1} stops marked night for {r['days']} days")
    return bad

def online(d):
    for r in d["routes"]:
        for s in r["stops"]:
            q = urllib.parse.urlencode({"q": s["name"] + ", " + r["region"], "format": "json", "limit": 1, "countrycodes": "za"})
            req = urllib.request.Request("https://nominatim.openstreetmap.org/search?" + q, headers={"User-Agent": "RoutMeShort route check (info@houtenhuiz.co.za)"})
            try: h = json.load(urllib.request.urlopen(req, timeout=20))
            except Exception as e: h = []; print("  error", e)
            if h:
                p = (float(h[0]["lat"]), float(h[0]["lon"])); off = km((s["lat"], s["lng"]), p)
                print(f"{'!!' if off > 3 else 'ok'} {off:7.1f} km  {r['id']}/{s['name']}  found {p[0]:.4f}, {p[1]:.4f}  {h[0]['display_name'][:70]}")
            else: print(f"?? not found  {r['id']}/{s['name']}")
            time.sleep(1.2)

if __name__ == "__main__":
    d = json.load(open("routes/scenic.json", encoding="utf-8"))
    bad = check(d)
    for b in bad: print("PROBLEM:", b)
    print(f"{len(d['routes'])} routes, {sum(len(r['stops']) for r in d['routes'])} stops, {len(bad)} problems")
    if "--online" in sys.argv: online(d)
    sys.exit(1 if bad else 0)
