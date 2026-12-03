#!/usr/bin/env python3
"""صفحة حاجب VPN السرية: مفاتيح الدخول، واستهلاك كل مفتاح، وسطر Outline Manager."""
import html, json, re, ssl, subprocess, sys, urllib.request
from http.server import BaseHTTPRequestHandler, HTTPServer

TOKEN = sys.argv[1]
CFG = dict(l.strip().split(":", 1) for l in open("/opt/outline/access.txt") if ":" in l)
API = CFG["apiUrl"]
# الخادم لا يصل إلى عنوانه العام من داخله، فنسأل Outline محليًا
LOCAL = re.sub(r"^https://[^/]+", "https://127.0.0.1:8443", API)
CTX = ssl._create_unverified_context()
PREFIX = "&prefix=%16%03%01%00%C2%A8%01%01"

def get(path):
    return json.load(urllib.request.urlopen(LOCAL + path, context=CTX, timeout=10))

def qr(text):
    try:
        svg = subprocess.run(["qrencode", "-t", "SVG", "-o", "-", text], capture_output=True, text=True).stdout
    except Exception:
        return ""
    return svg.split("\n", 1)[1] if "\n" in svg else ""

def gb(b):
    return f"{b / 1e9:.2f} GB" if b >= 1e8 else f"{b / 1e6:.0f} MB"

CSS = """body{font-family:system-ui;background:#f6f7f5;color:#1d2622;margin:0;padding:18px}
h1{background:linear-gradient(135deg,#173a2b,#24553f);color:#fff;margin:-18px -18px 18px;padding:22px 18px;font-size:22px}
.c{background:#fff;border:1px solid #e3e8e5;border-radius:18px;padding:16px;margin-bottom:14px;text-align:center}
.u{display:inline-block;background:#e9f1ec;color:#24553f;border-radius:99px;padding:4px 14px;font-weight:700}
a.b{display:block;background:#c8963e;color:#fff;text-decoration:none;border-radius:99px;padding:13px;font-weight:700;margin:10px 0}
code{display:block;direction:ltr;word-break:break-all;font-size:11px;background:#e9f1ec;padding:8px;border-radius:10px;user-select:all;text-align:left}
svg{width:190px;height:190px}"""

def page():
    keys = get("/access-keys")["accessKeys"]
    try:
        used = get("/metrics/transfer")["bytesTransferredByUserId"]
    except Exception:
        used = {}
    out = [f'<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">'
           f'<title>مفاتيح حاجب VPN</title><style>{CSS}</style><h1>مفاتيح حاجب VPN</h1>'
           '<p>ثبّت تطبيق <b>Outline</b>، ثم اضغط زر المفتاح، أو امسح الرمز من جهاز آخر.</p>']
    total = 0
    for k in keys:
        url = k["accessUrl"] + PREFIX
        b = used.get(k["id"], 0); total += b
        out.append(f'<div class=c><h2>{html.escape(k["name"] or "مفتاح " + k["id"])}</h2>'
                   f'<span class=u>الاستهلاك: {gb(b)}</span>{qr(url)}'
                   f'<a class=b href="{html.escape(url)}">افتح في Outline</a><code>{html.escape(url)}</code></div>')
    mgr = json.dumps({"apiUrl": API, "certSha256": CFG.get("certSha256", "")})
    out.append(f'<div class=c><h2>المجموع: {gb(total)}</h2><p>من 10 تيرابايت مجانية شهريًا</p></div>'
               '<div class=c><h3>إدارة الخادم من Outline Manager</h3>'
               '<p>على الماك: Outline Manager ← Add server ← الصق السطر:</p>'
               f'<code>{html.escape(mgr)}</code></div>'
               "<p style='font-size:13px;color:#66736c'>لا تشارك هذه الصفحة. كل مفتاح لشخص واحد.</p></html>")
    return "".join(out)

class H(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path.rstrip("/") != "/" + TOKEN:
            self.send_response(404); self.end_headers(); return
        try:
            body = page().encode(); code = 200
        except Exception as e:
            body = f"خطأ مؤقت: {type(e).__name__} {e}".encode(); code = 503
        self.send_response(code)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.end_headers(); self.wfile.write(body)
    def log_message(self, *a): pass

HTTPServer(("", 80), H).serve_forever()
