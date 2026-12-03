#!/bin/bash
# خادم «حاجب VPN» — يثبّت Outline (Shadowsocks) ويعرض مفاتيح الدخول في صفحة سرية.
# يُشغَّل عند أول إقلاع الخادم: curl -fsSL .../vpn/setup.sh | TOKEN=xxxx bash
set -u
exec >> /var/log/hajib-vpn.log 2>&1
TOKEN="${TOKEN:?TOKEN missing}"
export DEBIAN_FRONTEND=noninteractive

# جدار أوبونتو في Oracle يغلق كل المنافذ؛ نفتح ما نحتاجه فقط.
for p in 80 443; do
  iptables -I INPUT -p tcp --dport $p -j ACCEPT
done
iptables -I INPUT -p udp --dport 443 -j ACCEPT
iptables -I INPUT -p tcp -s 127.0.0.1 --dport 8443 -j ACCEPT
command -v netfilter-persistent >/dev/null && netfilter-persistent save

# ذاكرة إضافية للخادم الصغير (1GB)
if [ ! -f /swapfile ]; then fallocate -l 1G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile && echo '/swapfile none swap sw 0 0' >> /etc/fstab; fi

apt-get update -y && apt-get install -y curl qrencode python3
command -v docker >/dev/null || curl -fsSL https://get.docker.com | sh

curl -fsSL https://raw.githubusercontent.com/Jigsaw-Code/outline-apps/master/server_manager/install_scripts/install_server.sh -o /tmp/outline.sh
bash /tmp/outline.sh --api-port 8443 --keys-port 443 < /dev/null

API=$(grep '^apiUrl:' /opt/outline/access.txt | cut -d: -f2-)
# مفتاحان آخران (للأهل)، وتسمية الأول
rename(){ curl -sk -X PUT -H 'Content-Type: application/json' -d "{\"name\":\"$2\"}" "$API/access-keys/$1/name" >/dev/null; }
rename 0 محمد
for n in الأهل١ الأهل٢; do
  id=$(curl -sk -X POST "$API/access-keys" | python3 -c 'import json,sys;print(json.load(sys.stdin)["id"])')
  rename "$id" "$n"
done

# تمويه بادئة TLS يصعّب كشف الاتصال في البلدان التي تحجب
PREFIX='&prefix=%16%03%01%00%C2%A8%01%01'
mkdir -p /opt/page/$TOKEN
echo '<!doctype html><title>.</title>' > /opt/page/index.html  # يمنع عرض المجلدات
curl -sk "$API/access-keys" | python3 -c '
import json,sys
for k in json.load(sys.stdin)["accessKeys"]:
    print(k["name"]+"\t"+k["accessUrl"])' > /opt/keys.tsv

{
cat <<H
<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>مفاتيح حاجب VPN</title><style>body{font-family:system-ui;background:#f6f7f5;color:#1d2622;margin:0;padding:18px}
h1{background:linear-gradient(135deg,#173a2b,#24553f);color:#fff;margin:-18px -18px 18px;padding:22px 18px;font-size:22px}
.c{background:#fff;border:1px solid #e3e8e5;border-radius:18px;padding:16px;margin-bottom:14px;text-align:center}
a.b{display:block;background:#c8963e;color:#fff;text-decoration:none;border-radius:99px;padding:13px;font-weight:700;margin:10px 0}
code{display:block;direction:ltr;word-break:break-all;font-size:11px;background:#e9f1ec;padding:8px;border-radius:10px;user-select:all}
svg{width:200px;height:200px}</style><h1>مفاتيح حاجب VPN</h1>
<p>ثبّت تطبيق <b>Outline</b> من المتجر، ثم اضغط زر المفتاح، أو امسح الرمز من جهاز آخر.</p>
H
while IFS=$'\t' read -r name url; do
  full="${url}${PREFIX}"
  echo "<div class=c><h2>$name</h2>$(qrencode -t SVG -o - "$full" | sed 1d)<a class=b href=\"$full\">افتح في Outline</a><code>$full</code></div>"
done < /opt/keys.tsv
echo "<p style='font-size:13px;color:#66736c'>لا تشارك هذه الصفحة. كل مفتاح لشخص واحد.</p></html>"
} > /opt/page/$TOKEN/index.html

cat > /etc/systemd/system/hajib-page.service <<S
[Unit]
Description=Hajib VPN keys page
After=network.target
[Service]
ExecStart=/usr/bin/python3 -m http.server 80 --directory /opt/page
Restart=always
[Install]
WantedBy=multi-user.target
S
systemctl daemon-reload && systemctl enable --now hajib-page
echo DONE
