# ☁️ 虎啸网盘 huxiao-netdisk

虎啸网盘全套源代码：PHP 后端 + Android / iOS 客户端 + 一键安装脚本。

## 目录结构

- `netdisk/` — PHP 后端与 Web 端（`netdisk.php`、`index.php`、`config.php`、用户系统等）及一键安装脚本 `install-netdisk.sh`
- `netdisk-app/` — Android 客户端源代码
- `netdisk-ios/` — iOS 客户端源代码
- `huxiao-netdisk-final-src.zip` — 全套源代码压缩包

## 一键安装（Debian / Ubuntu VPS，root 执行）

```bash
bash <(curl -fsSL https://raw.githubusercontent.com/zsl670324/huxiao-netdisk/main/netdisk/install-netdisk.sh)
```

安装脚本自动配置 PHP + Nginx + HTTPS（Let's Encrypt），支持分片断点续传、文件分享、在线预览、管理员用户系统与多端同步。

## 说明

本仓库由原 `hy2` 仓库中的网盘文件迁移独立而来，hy2 仓库只保留 Hysteria2 相关内容。
