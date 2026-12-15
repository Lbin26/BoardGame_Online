#!/usr/bin/env bash
# ============================================================
# DiceGo v6.0.5 服务器一键升级（阿里云 ECS 115.29.184.122，root 执行）
#
#   mkdir -p /tmp/dicego-v6.0.5
#   tar -xzf /tmp/dicego-v6.0.5-release.tar.gz -C /tmp/dicego-v6.0.5
#   bash /tmp/dicego-v6.0.5/upgrade.sh
#
# 只替换已构建产物，绝不在 2 核 2G 机器上现场 Maven 编译（会 OOM）。
# 执行前自动备份旧 jar / www / 设计服务，失败可回滚。
#
# 与 v6.0.4 相比的新增：
#   1. 大富翁（monopoly）与爆炸猫（exploding_kittens）从占位推到可玩上线，
#      含大厅分区卡片、联机后端模块与对局页；
#   2. 两款游戏的 create_time 刷新到今天，大厅分区显示 NEW 标；
#   3. 大富翁对局页多轮 UI 打磨（口字环绕棋盘、资产面板、主题跟随等），
#      爆炸猫结算弹窗去掉生硬黑边。
# ============================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/dicego}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STAMP="$(date +%Y%m%d%H%M%S)"
SQL_DESIGNER="2026-12-14-designer-role.sql"
SQL_FEEDBACK="2026-12-14-feedback.sql"
SQL_ROOT_UNLOCK="2026-12-06-root-unlock.sql"
SQL_PLACEHOLDERS="2026-12-15-lobby-placeholder-games.sql"
SQL_MONOPOLY="2026-12-15-monopoly-online.sql"
SQL_EK="2026-12-15-exploding-kittens-online.sql"
SQL_NEW="2026-12-15-mark-new-games.sql"

log() { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m[WARN] %s\033[0m\n' "$*"; }
die() { printf '\n\033[1;31m[ERROR] %s\033[0m\n' "$*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 root 运行"
[ -f "$SCRIPT_DIR/dicego.jar" ] || die "缺少 dicego.jar（请先解压完整发布包）"
[ -f "$SCRIPT_DIR/www/index.html" ] || die "缺少 www/index.html"
[ -f "$SCRIPT_DIR/design-server/dist/design-server/src/main.js" ] || die "缺少设计服务产物 design-server/dist/..."
[ -f "$SCRIPT_DIR/sql/$SQL_DESIGNER" ] || die "缺少数据库升级脚本 $SQL_DESIGNER"
[ -f "$SCRIPT_DIR/sql/$SQL_FEEDBACK" ] || die "缺少数据库升级脚本 $SQL_FEEDBACK"
[ -f "$SCRIPT_DIR/sql/$SQL_ROOT_UNLOCK" ] || die "缺少数据库脚本 $SQL_ROOT_UNLOCK"
[ -f "$SCRIPT_DIR/sql/$SQL_PLACEHOLDERS" ] || die "缺少数据库脚本 $SQL_PLACEHOLDERS"
[ -f "$SCRIPT_DIR/sql/$SQL_MONOPOLY" ] || die "缺少数据库脚本 $SQL_MONOPOLY"
[ -f "$SCRIPT_DIR/sql/$SQL_EK" ] || die "缺少数据库脚本 $SQL_EK"
[ -f "$SCRIPT_DIR/sql/$SQL_NEW" ] || die "缺少数据库脚本 $SQL_NEW"
[ -f "$APP_DIR/server/dicego.jar" ] || die "找不到现有 $APP_DIR/server/dicego.jar"
command -v mysql >/dev/null 2>&1 || die "缺少 mysql 客户端"
command -v node >/dev/null 2>&1 || die "缺少 node（设计工作台需要 Node.js 18+）"

log "0/8 环境预检"
NODE_MAJOR="$(node -p 'process.versions.node.split(".")[0]')"
[ "$NODE_MAJOR" -ge 18 ] || die "Node.js 版本过低（当前 $(node -v)），设计工作台需要 18+"
AVAIL_MB="$(awk '/MemAvailable/{printf "%d", $2/1024}' /proc/meminfo)"
echo "Node $(node -v) / 可用内存 ${AVAIL_MB}MB / 磁盘 $(df -h "$APP_DIR" | awk 'NR==2{print $4}') 可用"
if [ "$AVAIL_MB" -lt 300 ]; then
  warn "可用内存不足 300MB，升级过程中可能出现内存压力（有 swap 兜底）"
fi

log "1/8 确定数据库凭据"
DB_USER="${DB_USER:-root}"
if [ -z "${MYSQL_PWD:-}" ] && mysql -u "$DB_USER" -e "SELECT 1" >/dev/null 2>&1; then
  echo "使用 $DB_USER 的本地免密认证（socket / 空密码）"
else
  read -rsp "MySQL ${DB_USER} 密码: " DB_PASS; echo
  export MYSQL_PWD="$DB_PASS"
fi
mysql -u "$DB_USER" -e "USE boardgame_online" 2>/dev/null \
  || die "数据库连接失败或找不到 boardgame_online 库"

log "2/8 备份数据库"
mysqldump -u "$DB_USER" --single-transaction --quick boardgame_online \
  > "/tmp/boardgame_online.pre-v${STAMP}.sql"
ls -lh "/tmp/boardgame_online.pre-v${STAMP}.sql"

log "3/8 执行 v6.0.5 数据库升级（幂等）"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_DESIGNER"
echo "  ✓ $SQL_DESIGNER"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_FEEDBACK"
echo "  ✓ $SQL_FEEDBACK"
# root 解锁：库里仍是 playable=0，前端/后端已放开，此处把定义改回可玩
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_ROOT_UNLOCK" >/dev/null
echo "  ✓ $SQL_ROOT_UNLOCK"
# 大厅分区占位（12 款，幂等 INSERT），再把大富翁/爆炸猫推到可玩
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_PLACEHOLDERS" >/dev/null
echo "  ✓ $SQL_PLACEHOLDERS"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_MONOPOLY" >/dev/null
echo "  ✓ $SQL_MONOPOLY"
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_EK" >/dev/null
echo "  ✓ $SQL_EK"
# 最后刷新这两款的 create_time，触发大厅 NEW 标（必须放在上线脚本之后）
mysql -u "$DB_USER" boardgame_online < "$SCRIPT_DIR/sql/$SQL_NEW" >/dev/null
echo "  ✓ $SQL_NEW"

log "4/8 备份现有产物"
mkdir -p "$APP_DIR/backup"
cp -f "$APP_DIR/server/dicego.jar" "$APP_DIR/server/dicego.jar.bak.$STAMP"
tar -czf "$APP_DIR/backup/www.bak.$STAMP.tar.gz" -C "$APP_DIR" www
if [ -d "$APP_DIR/tools/design-server" ]; then
  tar -czf "$APP_DIR/backup/design-server.bak.$STAMP.tar.gz" -C "$APP_DIR" tools/design-server
  echo "备份：dicego.jar.bak.$STAMP / www.bak.$STAMP.tar.gz / design-server.bak.$STAMP.tar.gz"
else
  echo "备份：dicego.jar.bak.$STAMP / www.bak.$STAMP.tar.gz（设计服务首次部署，无需备份）"
fi
# 只保留最近 3 份备份，2G 机器的盘也不宽裕
ls -1t "$APP_DIR"/backup/*.tar.gz 2>/dev/null | tail -n +4 | xargs -r rm -f || true
ls -1t "$APP_DIR"/server/dicego.jar.bak.* 2>/dev/null | tail -n +4 | xargs -r rm -f || true

log "5/8 停止服务并释放内存"
# 先停再换包：旧 JVM 退出后 RSS 立刻归还，新进程启动不必和旧进程抢内存
systemctl stop dicego || true
for _ in $(seq 1 20); do
  systemctl is-active --quiet dicego || break
  sleep 1
done
sync
echo "当前可用内存：$(awk '/MemAvailable/{printf "%d", $2/1024}' /proc/meminfo)MB"

log "6/8 替换后端 jar 与前端 www"
cp -f "$SCRIPT_DIR/dicego.jar" "$APP_DIR/server/dicego.jar"
chown dicego:dicego "$APP_DIR/server/dicego.jar" 2>/dev/null || true
rm -rf "$APP_DIR/www"
mkdir -p "$APP_DIR/www"
cp -r "$SCRIPT_DIR/www/." "$APP_DIR/www/"
chown -R dicego:dicego "$APP_DIR/www" 2>/dev/null || true
echo "www 文件数：$(find "$APP_DIR/www" -type f | wc -l)"

log "6b/8 部署设计工作台运行时（Node 服务 + 样本 + 机制表）"
rm -rf "$APP_DIR/tools/design-server.new"
mkdir -p "$APP_DIR/tools"
cp -r "$SCRIPT_DIR/design-server" "$APP_DIR/tools/design-server.new"
rm -rf "$APP_DIR/tools/design-server"
mv "$APP_DIR/tools/design-server.new" "$APP_DIR/tools/design-server"

mkdir -p "$APP_DIR/design/samples"
cp -f "$SCRIPT_DIR/design/samples/"*.yaml "$APP_DIR/design/samples/"

mkdir -p "$APP_DIR/.claude/skills/design-boardgame/references"
cp -f "$SCRIPT_DIR/skills/mechanisms.md" "$APP_DIR/.claude/skills/design-boardgame/references/mechanisms.md"

chown -R dicego:dicego "$APP_DIR/tools" "$APP_DIR/design" "$APP_DIR/.claude" 2>/dev/null || true
echo "样本数：$(ls -1 "$APP_DIR/design/samples/"*.yaml 2>/dev/null | wc -l)（应为 11）"

log "7/8 安装 systemd 服务与 Nginx 站点"
cp -f "$SCRIPT_DIR/dicego.service" /etc/systemd/system/dicego.service
cp -f "$SCRIPT_DIR/nginx-dicego.conf" /etc/nginx/conf.d/dicego.conf
systemctl daemon-reload
systemctl enable dicego >/dev/null 2>&1 || true
nginx -t || die "nginx 配置校验失败"
systemctl start dicego
systemctl reload nginx

log "8/8 等待就绪并验证"
READY=0
for _ in $(seq 1 60); do
  CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 3 http://127.0.0.1:8080/api/dicego/games || true)"
  if [ "$CODE" = "200" ]; then READY=1; break; fi
  sleep 3
done
systemctl is-active --quiet dicego || die "服务未启动：journalctl -u dicego -n 100"
[ "$READY" -eq 1 ] || warn "健康检查未返回 200，请手动确认：journalctl -u dicego -n 100"

echo ""
echo "--- 内存占用 ---"
free -m | awk 'NR<=2'
ps -o pid,rss,args -C java --no-headers 2>/dev/null | awk '{printf "java   pid=%s rss=%dMB\n", $1, $2/1024}' || true
ps -o pid,rss,args -C node --no-headers 2>/dev/null | awk '{printf "node   pid=%s rss=%dMB %s %s %s\n", $1, $2/1024, $5, $6, $7}' || true

echo "--- 设计工作台接口 ---"
for path in health samples mechanisms; do
  CODE="$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "http://127.0.0.1:8080/design-api/$path" || true)"
  echo "  /design-api/$path → $CODE"
  [ "$CODE" = "200" ] || warn "设计接口 $path 未返回 200，检查 $APP_DIR/server/logs/design-server.log"
done

echo "--- 游戏目录（root / ludo / uno / monopoly / exploding_kittens 均应为可玩）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT game_code,playable,description FROM game_definition WHERE game_code IN ('root','ludo','uno','monopoly','exploding_kittens') ORDER BY id;"

echo "--- NEW 标（monopoly / exploding_kittens 的 create_time 应为今天）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT game_code,create_time FROM game_definition WHERE game_code IN ('monopoly','exploding_kittens') ORDER BY id;"

echo "--- 版本通知（应出现 v6.0.5）---"
mysql -u "$DB_USER" boardgame_online -e \
  "SELECT message FROM sys_message WHERE source='version' ORDER BY message_id DESC LIMIT 3;"

echo ""
echo "完成：v6.0.5 已上线。"
echo "回滚："
echo "  cp $APP_DIR/server/dicego.jar.bak.$STAMP $APP_DIR/server/dicego.jar"
echo "  tar -xzf $APP_DIR/backup/www.bak.$STAMP.tar.gz -C $APP_DIR"
echo "  mysql -u $DB_USER boardgame_online < /tmp/boardgame_online.pre-v${STAMP}.sql   # 需要时"
echo "  systemctl restart dicego"
