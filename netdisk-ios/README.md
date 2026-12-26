# 虎啸网盘 iOS 版

SwiftUI 复刻：文件列表、搜索、图片页、设置（自定义服务器+密码登录）、删除、下拉刷新。

## 临时证书安装（免费 Apple ID，7 天有效）

iOS App 必须用 Apple 证书签名，无法像安卓 APK 直接安装。免费方式：

### 方法一：AltStore / SideStore（推荐，无需 Mac）
1. iPhone 安装 AltStore（altstore.io）或 SideStore，电脑装 AltServer
2. 用自己的 Apple ID 登录（免费账号即可）
3. 需要先把源码编译成 IPA：有 Mac 用 Xcode 打开工程，选自己的 Team 签名，Archive 导出 IPA
4. 在 AltStore 里导入 IPA 安装，每 7 天自动续签（需电脑在同一 WiFi）

### 方法二：Xcode 直装（有 Mac）
1. Xcode 打开本工程，Signing & Capabilities 选 Personal Team
2. iPhone 连电脑，选设备运行，7 天有效，到期重新运行

### 说明
- 免费 Apple ID 签名有效期 7 天，最多同时装 3 个自签 App
- 付费开发者账号（$99/年）有效期 1 年
- 本源码未在真机编译验证（构建环境无 macOS/Xcode）
