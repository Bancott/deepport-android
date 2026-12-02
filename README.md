# DeepPort · 第三方 DeepSeek 客户端（Android）

[![Release](https://img.shields.io/github/v/release/Bancott/deepport-android?label=release)](https://github.com/Bancott/deepport-android/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/Bancott/deepport-android/android.yml?label=build)](https://github.com/Bancott/deepport-android/actions)
[![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/Bancott/deepport-android/releases)
[![License](https://img.shields.io/badge/license-MIT-blue)](LICENSE)
[![Stars](https://img.shields.io/github/stars/Bancott/deepport-android?style=flat)](https://github.com/Bancott/deepport-android/stargazers)

> **本项目为第三方开发者作品，基于 DeepSeek 开放 API 构建，并非 DeepSeek 官方产品，也不代表官方立场。**
> 应用本身免费，但调用模型需要你自备 API Key（由服务商按量计费）。请认准官网 deepseek.com，不要在其他网站输入密钥或付款。

DeepPort（深渡）是一个轻量的第三方 DeepSeek Android 客户端：Kotlin + Jetpack Compose + Material 3，单 Activity，聊天消息由 WebView 渲染 Markdown / 代码块 / 表格 / 公式。

包名：`io.github.bancott.deepport`
视觉与交互基线：官方 DeepSeek 2.8.0 (297) 安卓版（小米 14 / 1200×2670 / 3.0x）。

## 功能

- **对话**：流式输出、思考过程折叠、深度思考、智能搜索、分支对话、重新生成、继续生成
- **输入**：文字 / 图片 / 文件，附件卡片按类型配色；语音输入、语音朗读
- **文件**：PDF、Word、Excel、PPT、文本、压缩包等附件随消息发送；PDF 按真实页数计
- **用量**：每条回答可查看本轮 token 用量、缓存命中、峰谷价估算、OCR 用量与上下文占用
- **会话**：历史会话置顶 / 重命名 / 多选 / 删除，长按菜单与官方一致
- **个性化**：角色定义、温度、思考强度、上下文窗口、字体大小、深浅色主题、多语言
- **网页**：应用内登录、账号信息、充值入口，`target=_blank` 页面在应用内以覆盖层打开

## 下载

从 [Releases](https://github.com/Bancott/deepport-android/releases) 下载最新的 `DeepPort-X.Y.Z.apk` 安装。

- 支持 Android 8.0（API 26）及以上；
- 升级安装需要与已安装版本签名一致，请不要混用不同来源的安装包。

## 从源码构建

需要 JDK 17、Android SDK 35。

```bash
./gradlew :app:assembleDebug     # 调试包
./gradlew :app:assembleRelease   # 发布包（需签名配置）
```

签名：在仓库根目录创建 `keystore.properties`（已在 `.gitignore` 中）：

```properties
storeFile=/path/to/deepport-release.jks
storePassword=***
keyAlias=deepport
keyPassword=***
```

没有该文件时 `assembleRelease` 会回退为 debug 签名，仅用于本地验证，不能覆盖正式安装包。

## 项目结构

```
app/src/main/java/io/github/bancott/deepport/
├── data/          API、数据库、会话/设置/附件存储
├── ui/chat/       会话页、输入栏、消息 WebView、用量面板
├── ui/settings/   设置、个性化、模型、关于
├── ui/common/     顶栏、图标、主题
└── ui/theme/      颜色与排版
app/src/main/assets/web/   消息渲染（list.js / list.css / render.bundle.js）
```

## 版本规范

- `versionName`：SemVer `MAJOR.MINOR.PATCH`，预发布加 `-beta.N` / `-rc.N`；
- `versionCode`：从 1 开始的流水号，每发一版 +1；
- Git tag 与 `versionName` 一致（如 `1.2.1`，不带 `v` 前缀）；
- 设置页显示 `versionName(versionCode)`，例如 `1.2.1(4)`。

## 发布

GitHub Actions 工作流 `.github/workflows/android.yml`：

- 推送任意 tag（`1.2.1`、`v1.2.1` 均可）或手动触发；
- Tag 触发时构建正式签名 APK，自动附加到对应 Release；
- 需要在仓库 Secrets 配置：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。

## 许可

- 本项目代码以 [MIT](LICENSE) 发布，© 2026 Bancott：可自由使用、修改、分发与商用，需保留版权与许可声明；
- MIT **不涵盖** DeepSeek 的名称、商标、图标及官方资源，这些权利归杭州深度求索人工智能基础技术研究有限公司所有；本项目为非官方第三方客户端，与官方无隶属关系；
- 第三方组件均为 Apache-2.0：Jetpack Compose / AndroidX、Room、Lottie for Android、AndroidX Browser。
