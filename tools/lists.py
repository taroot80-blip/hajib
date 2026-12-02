"""يجمع قوائم الحجب في ملف واحد: نطاق في كل سطر (مطابق لـ Lists.parse في أندرويد)."""
import re, sys, urllib.request
URLS = ["https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
        "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt"]
ok = re.compile(r"^[a-z0-9._-]+$")
out = set()
for u in URLS:
    for l in urllib.request.urlopen(u, timeout=60).read().decode("utf-8", "ignore").splitlines():
        l = l.strip()
        if not l or l[0] in "#!" or l.startswith("@@"): continue
        if l.startswith("||"):
            if not l.endswith("^"): continue
            d = l[2:-1]
        elif l.startswith(("0.0.0.0 ", "127.0.0.1 ")):
            d = l.split(None, 1)[1].split("#")[0].strip()
        else: continue
        d = d.lower()
        if "." in d and d != "0.0.0.0" and ok.match(d): out.add(d)
assert len(out) > 1000
open(sys.argv[1], "w").write("\n".join(sorted(out)) + "\n")
print(len(out), "domains")
