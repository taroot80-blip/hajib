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

API=$(grep '^apiUrl:' /opt/outline/access.txt | cut -d: -f2- | sed -E 's#^https://[^/]+#https://127.0.0.1:8443#')
# مفتاحان آخران (للأهل)، وتسمية الأول
rename(){ curl -sk -X PUT -H 'Content-Type: application/json' -d "{\"name\":\"$2\"}" "$API/access-keys/$1/name" >/dev/null; }
rename 0 محمد
for n in الأهل١ الأهل٢; do
  id=$(curl -sk -X POST "$API/access-keys" | python3 -c 'import json,sys;print(json.load(sys.stdin)["id"])')
  rename "$id" "$n"
done

# صفحة سرية حيّة: المفاتيح + استهلاك كل مفتاح + سطر Outline Manager
curl -fsSL https://raw.githubusercontent.com/taroot80-blip/hajib/main/vpn/page.py -o /opt/hajib-page.py
cat > /etc/systemd/system/hajib-page.service <<S
[Unit]
Description=Hajib VPN keys page
After=network.target docker.service
[Service]
ExecStart=/usr/bin/python3 /opt/hajib-page.py $TOKEN
Restart=always
RestartSec=5
[Install]
WantedBy=multi-user.target
S
cat > /etc/systemd/system/hajib-update.service <<S
[Service]
Type=oneshot
ExecStart=/bin/sh -c 'curl -fsSL https://raw.githubusercontent.com/taroot80-blip/hajib/main/vpn/page.py -o /tmp/p.py && python3 -m py_compile /tmp/p.py && ! cmp -s /tmp/p.py /opt/hajib-page.py && mv /tmp/p.py /opt/hajib-page.py && systemctl restart hajib-page || true'
S
cat > /etc/systemd/system/hajib-update.timer <<S
[Timer]
OnBootSec=2min
OnUnitActiveSec=30min
[Install]
WantedBy=timers.target
S
systemctl daemon-reload && systemctl enable --now hajib-page hajib-update.timer
echo DONE
