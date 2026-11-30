#!/usr/bin/env bash
# ============================================================
# DiceGo v6.0.2 服务器一键升级（在阿里云 ECS 115.29.184.122 以 root 执行）
#
# 前置：把 dicego-v6.0.2-release.tar.gz 上传到服务器并解压，例如
#   mkdir -p /tmp/dicego-v6.0.2 && tar -xzf /tmp/dicego-v6.0.2-release.tar.gz -C /tmp/dicego-v6.0.2
#   bash /tmp/dicego-v6.0.2/upgrade.sh
#
# 本脚本只做「替换已构建产物」，不在 2 核 2G 的机器上现场编译（现场 Maven 构建会 OOM）。
# 执行前会备份旧 jar 与 www，失败可直接回滚。
# ============================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/dicego}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STAMP="$(date +%Y%m%d%H%M%S)"

log() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
die() { printf '\n\033[1;31m[ERROR] %s\033[0m\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 root 或 sudo 运行"
[ -f "$SCRIPT_DIR/dicego.jar" ] || die "缺少 $SCRIPT_DIR/dicego.jar（请先解压完整发布包）"
[ -f "$SCRIPT_DIR/www/index.html" ] || die "缺少 $SCRIPT_DIR/www/index.html"
[ -f "$SCRIPT_DIR/sql/2026-11-30-v6.0.2-upgrade.sql" ] || die "缺少数据库升级脚本"
[ -f "$APP_DIR/server/dicego.jar" ] || die "找不到现有 $APP_DIR/server/dicego.jar，请确认 APP_DIR"
command -v mysql >/dev/null 2>&1 || die "缺少 mysql 客户端"

log "1/7 输入数据库凭据（只输一次，后续复用）"
read -rsp "MySQL 用户名 [root]: " DB_USER; echo
DB_USER="${DB_USER:-root}"
read -rsp "MySQL ${DB_USER} 密码: " DB_PASS; echo
export MYSQL_PWD="$DB_PASS"
mysql -u "$DB_USER" -e "SELECT 1" >/dev/null 2>&1 || die "数据库连接失败，请检查用户名/密码"
mysql -u "$DB_USER" -e "USE boardgame_online" 2>/dev/null || die "找不到 boardgame_online 库"

log "2/7 执行 v6.0.2 数据库升级（幂等，可重复执行）"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/2026-11-30-v6.0.2-upgrade.sql"

log "3/7 备份现有产物到 $APP_DIR/backup"
mkdir -p "$APP_DIR/backup"
cp -f "$APP_DIR/server/dicego.jar" "$APP_DIR/server/dicego.jar.bak.$STAMP"
tar -czf "$APP_DIR/backup/www.bak.$STAMP.tar.gz" -C "$APP_DIR" www
echo "备份：dicego.jar.bak.$STAMP / www.bak.$STAMP.tar.gz"

log "4/7 替换后端 jar（服务实际读取 $APP_DIR/server/dicego.jar）"
cp -f "$SCRIPT_DIR/dicego.jar" "$APP_DIR/server/dicego.jar"
chown dicego:dicego "$APP_DIR/server/dicego.jar" 2>/dev/null || true

log "5/7 替换前端 www"
rm -rf "$APP_DIR/www"
mkdir -p "$APP_DIR/www"
cp -r "$SCRIPT_DIR/www/." "$APP_DIR/www/"
chown -R dicego:dicego "$APP_DIR/www" 2>/dev/null || true

log "6/7 重启服务与 Nginx"
systemctl restart dicego
nginx -t && systemctl reload nginx

log "7/7 等待就绪并验证"
READY=0
for _ in $(seq 1 30); do
  CODE="$(curl -s -o /dev/null -w '%{http_code}' -u "${MONITOR_USER:-ruoyi}:${MONITOR_PASS:-123456}" http://127.0.0.1:8080/actuator/health || true)"
  if [ "$CODE" = "200" ]; then READY=1; break; fi
  sleep 2
done
systemctl is-active --quiet dicego || die "服务未启动，请查看：journalctl -u dicego -n 100"
[ "$READY" -eq 1 ] || echo "[WARN] 健康检查未返回 200，请手动确认：curl -u ruoyi:123456 http://127.0.0.1:8080/actuator/health"

echo "--- /api/dicego/games（确认 root / dice_throne 可玩）---"
curl -s http://127.0.0.1:8080/api/dicego/games | head -c 600 || true
echo ""
echo "--- sys_message 最近版本通知（应出现 v6.0.2）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT message_id, message FROM sys_message WHERE source='version' ORDER BY message_id DESC LIMIT 3;" 2>/dev/null || true
echo ""
echo "完成：dicego 服务 active，v6.0.2 已上线。"
echo "回滚：cp $APP_DIR/server/dicego.jar.bak.$STAMP $APP_DIR/server/dicego.jar && systemctl restart dicego"
