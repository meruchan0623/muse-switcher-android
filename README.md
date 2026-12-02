# Muse Switcher Android

Muse Switcher 的 Android 客户端实现，基于 Kotlin 与 Jetpack Compose 构建。

> **项目来源**：本项目源自并参考自桌面端原项目 [lucaisgrowing/muse-switcher](https://github.com/lucaisgrowing/muse-switcher)，感谢原作者的开源工作。

## 主要功能

- **多账号工作台**：通过独立 WebView 会话管理多个 Muse 账号，支持账号置顶、排序、标签、备注、自定义代理与时区、Cookie 导入导出、额度刷新，以及一键切换至剩余额度最优账号继续对话。
- **多 Agent 群聊**：支持将多个 Muse 账号与外部 OpenAI 兼容 API Agent 编入同一群聊，提供并行（Parallel）、评审（Review）与 A2A 接力（A2A Relay）协作模式，支持共享上下文、成员角色设定与回合结论置顶。
- **技能与插件**：支持全局、单聊与群聊作用域的 Skill 管理（支持 Markdown 导入/导出）、快捷提示词栏，以及插件管理（自定义 CSS、JSON 导入/导出、Webhook 调用）。
- **备份与同步**：支持口令加密的本地备份导入/导出、旧版 Chrome 导出导入、WebDAV 云端加密同步、站点适配器覆盖配置与深浅色主题切换。

## 技术栈与环境要求

- **Android 版本**：Android 8.0+（`minSdk 26` / `targetSdk 35` / `compileSdk 35`）
- **开发语言与框架**：Kotlin 2.0.21、Jetpack Compose（Material 3）、AndroidX WebKit、OkHttp、Kotlinx Serialization / Coroutines
- **构建工具**：JDK 17、Gradle 8.9（Wrapper）

## 本地构建

### 1. 构建调试版 APK

```bash
./gradlew assembleDebug
```

输出路径：`app/build/outputs/apk/debug/app-debug.apk`

### 2. 运行单元测试

```bash
./gradlew testDebugUnitTest
```

### 3. 构建签名发布版 APK（可选）

在项目根目录创建 `keystore.properties`（已被 `.gitignore` 忽略，切勿提交到仓库）：

```properties
storeFile=../keystore/your-release.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

随后执行：

```bash
./gradlew assembleRelease
```

输出路径：`app/build/outputs/apk/release/app-release.apk`

## CI 自动构建（GitHub Actions）

工作流定义位于 [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml)。

- **触发时机**：每次推送到 `main` 分支，或在 GitHub Actions 页面手动触发（`workflow_dispatch`）。
- **构建流程**：自动运行单元测试（`testDebugUnitTest`）并构建可直接安装的 APK，同时生成 `SHA256SUMS.txt` 校验文件。
- **产物获取**：
  - GitHub Actions 对应运行记录的 **Artifacts** 中下载 `muse-switcher-android-apk`；
  - 仓库 **Releases** 页面中直接下载自动更新的 `latest` 预发布版本。
- **可选 Release 签名**：默认情况下 CI 会构建可直接安装的 Debug APK；如需在 CI 中同时构建已签名的 Release APK，可在仓库 `Settings -> Secrets and variables -> Actions` 中配置以下 4 个 Secrets：
  - `ANDROID_KEYSTORE_BASE64`（Release `.jks` 文件的 Base64 编码）
  - `ANDROID_STORE_PASSWORD`
  - `ANDROID_KEY_ALIAS`
  - `ANDROID_KEY_PASSWORD`

## 致谢

- 上游原项目：[https://github.com/lucaisgrowing/muse-switcher](https://github.com/lucaisgrowing/muse-switcher)
