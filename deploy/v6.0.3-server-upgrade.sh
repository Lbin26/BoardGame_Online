#!/usr/bin/env bash
# ============================================================
# DiceGo v6.0.3 服务器一键升级（阿里云 ECS 115.29.184.122，root 执行）
#
#   mkdir -p /tmp/dicego-v6.0.3
#   tar -xzf /tmp/dicego-v6.0.3-release.tar.gz -C /tmp/dicego-v6.0.3
#   bash /tmp/dicego-v6.0.3/upgrade.sh
#
# 只替换已构建产物，绝不在 2 核 2G 机器上现场 Maven 编译（会 OOM）。
# 执行前自动备份旧 jar 与 www，失败可回滚。
# ============================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/dicego}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STAMP="$(date +%Y%m%d%H%M%S)"
SQL_FILE="2026-12-02-v6.0.3-upgrade.sql"

log() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
die() { printf '\n\033[1;31m[ERROR] %s\033[0m\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 root 运行"
[ -f "$SCRIPT_DIR/dicego.jar" ] || die "缺少 dicego.jar（请先解压完整发布包）"
[ -f "$SCRIPT_DIR/www/index.html" ] || die "缺少 www/index.html"
[ -f "$SCRIPT_DIR/sql/$SQL_FILE" ] || die "缺少数据库升级脚本 $SQL_FILE"
[ -f "$APP_DIR/server/dicego.jar" ] || die "找不到现有 $APP_DIR/server/dicego.jar"
command -v mysql >/dev/null 2>&1 || die "缺少 mysql 客户端"

log "1/7 确定数据库凭据"
DB_USER="${DB_USER:-root}"
if [ -z "${MYSQL_PWD:-}" ] && mysql -u "$DB_USER" -e "SELECT 1" >/dev/null 2>&1; then
  echo "使用 $DB_USER 的本地免密认证（socket / 空密码）"
else
  read -rsp "MySQL ${DB_USER} 密码: " DB_PASS; echo
  export MYSQL_PWD="$DB_PASS"
fi
mysql -u "$DB_USER" -e "USE boardgame_online" 2>/dev/null \
  || die "数据库连接失败或找不到 boardgame_online 库"

log "2/7 备份数据库"
mysqldump -u "$DB_USER" boardgame_online > "/tmp/boardgame_online.pre-v${STAMP}.sql"
ls -lh "/tmp/boardgame_online.pre-v${STAMP}.sql"

log "3/7 执行 v6.0.3 数据库升级（幂等）"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_FILE"

log "4/7 备份现有产物"
mkdir -p "$APP_DIR/backup"
cp -f "$APP_DIR/server/dicego.jar" "$APP_DIR/server/dicego.jar.bak.$STAMP"
tar -czf "$APP_DIR/backup/www.bak.$STAMP.tar.gz" -C "$APP_DIR" www
echo "备份：dicego.jar.bak.$STAMP / www.bak.$STAMP.tar.gz"

log "5/7 替换后端 jar 与前端 www"
cp -f "$SCRIPT_DIR/dicego.jar" "$APP_DIR/server/dicego.jar"
chown dicego:dicego "$APP_DIR/server/dicego.jar" 2>/dev/null || true
rm -rf "$APP_DIR/www"
mkdir -p "$APP_DIR/www"
cp -r "$SCRIPT_DIR/www/." "$APP_DIR/www/"
chown -R dicego:dicego "$APP_DIR/www" 2>/dev/null || true
echo "www 文件数：$(find "$APP_DIR/www" -type f | wc -l)"

log "6/7 重启服务与 Nginx"
systemctl restart dicego
nginx -t && systemctl reload nginx

log "7/7 等待就绪并验证"
READY=0
for _ in $(seq 1 45); do
  CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 http://127.0.0.1:8080/api/dicego/games || true)"
  if [ "$CODE" = "200" ]; then READY=1; break; fi
  sleep 3
done
systemctl is-active --quiet dicego || die "服务未启动：journalctl -u dicego -n 100"
[ "$READY" -eq 1 ] || echo "[WARN] 健康检查未返回 200，请手动确认"

echo "--- 游戏目录（ludo / uno 应为可玩，root 施工中）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT game_code,playable,description FROM game_definition WHERE game_code IN ('root','ludo','uno') ORDER BY id;"
echo "--- 最新版本通知（应为 v6.0.3）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT message FROM sys_message WHERE source='version' ORDER BY message_id DESC LIMIT 2;"

echo ""
echo "完成：v6.0.3 已上线。"
echo "回滚：cp $APP_DIR/server/dicego.jar.bak.$STAMP $APP_DIR/server/dicego.jar && systemctl restart dicego"
