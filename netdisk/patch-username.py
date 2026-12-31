#!/usr/bin/env python3
# 虎啸网盘服务端合并用户名登录：原地补丁，保留临时上传等现行功能
# 用法: python3 patch-username.py /opt/netdisk/public/index.php
import sys, shutil, pathlib
p = pathlib.Path(sys.argv[1] if len(sys.argv)>1 else "/opt/netdisk/public/index.php")
s = p.read_text()
if "ADMIN_USER" in s:
    print("已合并过，跳过"); sys.exit(0)
shutil.copy(p, str(p)+".bak-username")
# 1. 用户名配置（默认 admin，存 user.name）
s = s.replace("$HASH_FILE = $BASE . '/pass.hash';",
"$HASH_FILE = $BASE . '/pass.hash';\n$USER_FILE = $BASE . '/user.name';\n$ADMIN_USER = trim(@file_get_contents($USER_FILE)) ?: 'admin';",1)
# 2. 登录校验加用户名（api + 网页，两处 password_verify 登录判断）
s = s.replace("if ($PASS_HASH && password_verify($_POST['password'] ?? '', $PASS_HASH))",
"if ($PASS_HASH && hash_equals($ADMIN_USER, trim($_POST['username'] ?? 'admin')) && password_verify($_POST['password'] ?? '', $PASS_HASH))")
# 3. 修改用户名接口（插在修改密码前）
if "chguser" not in s and "// 修改密码" in s:
    s = s.replace("    // 修改密码", """    // 修改用户名（需当前密码）
    if (isset($_POST['chguser'])) {
        $cur = $_POST['cur'] ?? ''; $nu = trim($_POST['newuser'] ?? '');
        if (!password_verify($cur, $PASS_HASH)) $msg = '当前密码错误';
        elseif (!preg_match('/^[A-Za-z0-9_.-]{3,32}$/', $nu)) $msg = '用户名需3-32位字母数字_.-';
        elseif (file_put_contents($USER_FILE, $nu) !== false) { $ADMIN_USER = $nu; $msg = '用户名已修改，下次登录用新用户名'; }
        else $msg = '保存失败';
    }
    // 修改密码""",1)
# 4. 网页登录表单加用户名框
s = s.replace('<input type="password" name="password"',
'<input type="text" name="username" placeholder="用户名" value="admin" autocomplete="username" style="width:100%;padding:14px 18px;border-radius:999px;border:1px solid var(--border);background:transparent;color:var(--text);font-size:16px;outline:none;margin:14px 0 0"><input type="password" name="password"',1)
p.write_text(s)
print("合并完成，备份:", str(p)+".bak-username")
print("ADMIN_USER引用:", s.count("ADMIN_USER"), "chguser:", s.count("chguser"))
