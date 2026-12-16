#!/bin/bash
set -e

echo "== 1. 解压前端 =="
rm -rf /www/wwwroot/campus-order/*
unzip -o /tmp/campus-order-web.zip -d /www/wwwroot/campus-order >/dev/null
rm -f /tmp/campus-order-web.zip
chown -R www:www /www/wwwroot/campus-order
ls /www/wwwroot/campus-order | head

echo "== 2. 安装并启动后端服务 =="
cp /tmp/campus-order.service /etc/systemd/system/campus-order.service
chmod 644 /etc/systemd/system/campus-order.service
chown -R www:www /www/wwwroot/campus-order-api
systemctl daemon-reload
systemctl enable --now campus-order

echo "== 3. 安装 Nginx 站点 =="
cp /tmp/nginx-campus-order.conf /etc/nginx/conf.d/campus-order.conf
nginx -t
systemctl enable --now nginx
systemctl reload nginx

echo "== 4. 系统状态 =="
getenforce 2>/dev/null || true
echo "java=$(readlink -f $(which java))"
sleep 18
systemctl is-active campus-order || true
systemctl is-active nginx || true
echo "--- 后端接口 ---"
curl -s http://127.0.0.1:8080/api/dishes | head -c 200; echo
echo "--- 本机前端 ---"
curl -s -o /dev/null -w "front=%{http_code}\n" http://127.0.0.1/
echo "--- 本机接口（经 Nginx） ---"
curl -s -o /dev/null -w "api=%{http_code}\n" http://127.0.0.1/api/dishes
