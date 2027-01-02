#!/usr/bin/env bash
# 虎啸网盘一键安装脚本（nginx + php-fpm）
# 用法:
#   bash install-netdisk.sh [--port 8080] [--dir /opt/netdisk] [--username admin] [--password 你的密码]
# 说明: 需要 root 运行；支持 Debian/Ubuntu(apt)、CentOS/RHEL(dnf/yum)、Alpine(apk)
set -euo pipefail

PORT=8080
DIR=/opt/netdisk
PASSWORD=""
USERNAME="admin"
while [ $# -gt 0 ]; do
  case "$1" in
    --port) PORT="$2"; shift 2 ;;
    --dir) DIR="$2"; shift 2 ;;
    --password) PASSWORD="$2"; shift 2 ;;
    --username) USERNAME="$2"; shift 2 ;;
    *) echo "未知参数: $1"; exit 1 ;;
  esac
done

if [ "$(id -u)" -ne 0 ]; then
  echo "请用 root 运行: sudo bash install-netdisk.sh"; exit 1
fi

echo "== 虎啸网盘安装（nginx + php-fpm）=="
echo "目录: $DIR  端口: $PORT"

# 1. 安装 nginx + php-fpm + php-cli
need_install=0
command -v nginx >/dev/null 2>&1 || need_install=1
command -v php >/dev/null 2>&1 || need_install=1
ls /usr/sbin/php-fpm* >/dev/null 2>&1 || command -v php-fpm >/dev/null 2>&1 || need_install=1
if [ "$need_install" -eq 1 ]; then
  echo "安装 nginx + php-fpm ..."
  if command -v apt-get >/dev/null 2>&1; then
    apt-get update -qq
    DEBIAN_FRONTEND=noninteractive apt-get install -y -qq nginx php-fpm php-cli curl openssl
  elif command -v dnf >/dev/null 2>&1; then
    dnf install -y nginx php-fpm php-cli curl openssl
  elif command -v yum >/dev/null 2>&1; then
    yum install -y nginx php-fpm php-cli curl openssl
  elif command -v apk >/dev/null 2>&1; then
    apk add --no-cache nginx php-fpm php curl openssl
  else
    echo "无法自动安装，请先手动安装 nginx、php-fpm、php-cli 后重试"; exit 1
  fi
fi
nginx -v 2>&1 | head -1
php -v | head -1

# php-fpm 运行用户（Debian/Ubuntu: www-data，CentOS/Alpine: nginx）
if id www-data >/dev/null 2>&1; then WEB_USER=www-data
elif id nginx >/dev/null 2>&1; then WEB_USER=nginx
else WEB_USER=nobody; fi

# 2. 下载网盘程序
mkdir -p "$DIR/public" "$DIR/files" "$DIR/chunks" "$DIR/tempfiles"
curl -fsSL "https://raw.githubusercontent.com/zsl670324/huxiao-netdisk/main/netdisk/index.php" \
  -o "$DIR/public/index.php"
echo "程序已下载: $DIR/public/index.php"

# 3. 设置用户名（已存在则保留，安装后也可在后台修改）
if [ -f "$DIR/user.name" ]; then
  echo "已存在用户名: $(cat "$DIR/user.name")，保持不变"
else
  printf '%s' "$USERNAME" > "$DIR/user.name"
  echo "网盘用户名: $USERNAME"
fi

# 4. 设置密码（已存在且未指定新密码则保留）
if [ -f "$DIR/pass.hash" ] && [ -z "$PASSWORD" ]; then
  echo "已存在密码，保持不变"
else
  if [ -z "$PASSWORD" ]; then
    PASSWORD="$(openssl rand -base64 12 | tr -d '/+=' | head -c 14)"
  fi
  php -r 'echo password_hash($argv[1], PASSWORD_DEFAULT);' "$PASSWORD" > "$DIR/pass.hash"
  echo "网盘密码: $PASSWORD"
fi

# 5. 权限：php-fpm 用户需读写数据目录与账号文件
chown -R "$WEB_USER" "$DIR"
chmod 600 "$DIR/user.name" "$DIR/pass.hash"

# 6. 启动 php-fpm 并探测 socket
FPM_SERVICE=""
for s in php-fpm $(ls /lib/systemd/system/php*-fpm.service /usr/lib/systemd/system/php*-fpm.service 2>/dev/null | xargs -r -n1 basename | sed 's/\.service$//'); do
  FPM_SERVICE="$s"; break
done
start_service() {
  if command -v systemctl >/dev/null 2>&1 && [ -d /run/systemd/system ]; then
    systemctl enable "$1" >/dev/null 2>&1 || true
    systemctl restart "$1"
  elif command -v rc-service >/dev/null 2>&1; then
    rc-update add "$1" default >/dev/null 2>&1 || true
    rc-service "$1" restart
  elif command -v service >/dev/null 2>&1; then
    service "$1" restart
  else
    echo "无法启动服务 $1，请手动启动"; exit 1
  fi
}
if [ -n "$FPM_SERVICE" ]; then
  start_service "$FPM_SERVICE"
elif command -v php-fpm >/dev/null 2>&1; then
  php-fpm || true
else
  ls /usr/sbin/php-fpm* | head -1 | xargs -r -I{} {} || true
fi
sleep 1

FPM_SOCK=""
for sock in /run/php/php*-fpm.sock /var/run/php/php*-fpm.sock \
            /run/php-fpm/www.sock /var/run/php-fpm/www.sock /run/php-fpm.sock; do
  if [ -S "$sock" ]; then FPM_SOCK="$sock"; break; fi
done
if [ -n "$FPM_SOCK" ]; then
  FPM_PASS="unix:$FPM_SOCK"
else
  FPM_PASS="127.0.0.1:9000"
fi
echo "php-fpm: $FPM_PASS"

# 7. 写 nginx 站点（临时上传上限 200MB）
mkdir -p /etc/nginx/conf.d
cat > /etc/nginx/conf.d/huxiao-netdisk.conf <<EOF
server {
    listen $PORT;
    server_name _;
    root $DIR/public;
    index index.php;

    client_max_body_size 201m;

    location / {
        try_files \$uri \$uri/ /index.php?\$query_string;
    }

    location ~ \.php\$ {
        include fastcgi_params;
        fastcgi_pass $FPM_PASS;
        fastcgi_index index.php;
        fastcgi_param SCRIPT_FILENAME \$document_root\$fastcgi_script_name;
        fastcgi_param PHP_VALUE "upload_max_filesize=200M
post_max_size=201M
memory_limit=512M";
        fastcgi_read_timeout 600s;
    }

    location ~ /\. { deny all; }
}
EOF

# 端口 80 时移除默认站点，避免冲突
if [ "$PORT" = "80" ]; then
  rm -f /etc/nginx/sites-enabled/default
fi

# 8. 停旧 php 内置服务器，启动/重载 nginx
pkill -f "php .* -S 0.0.0.0:$PORT" 2>/dev/null || true
nginx -t
start_service nginx
sleep 1

# 9. 验证
if curl -fsS "http://127.0.0.1:$PORT/" | grep -q "虎啸网盘"; then
  echo "安装成功: http://服务器IP:$PORT/"
  echo "安卓 App 登录页点「修改后台网址」填入上面的地址即可"
else
  echo "启动验证失败，请查看日志: nginx error log / php-fpm log"
  tail -5 /var/log/nginx/error.log 2>/dev/null || true
  exit 1
fi
