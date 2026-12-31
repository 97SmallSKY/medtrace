# 私人医生 · MedTrace

Android 应用，支持记录就诊经历、设置服药提醒、管理药品库存和整理问诊时间线。

[下载最新签名 APK](https://github.com/97SmallSKY/medtrace/releases/latest) · [查看界面设计稿](ui_mockups/private_doctor/png/00_overview_grid.png)

支持 Android 7.0 及以上版本。首次启动会生成示例档案。使用外部 AI 服务前，请在设置中配置服务，并核实准备发送的健康信息。

## 本地构建

本次构建使用 JDK 21、Android SDK 37.0 和项目自带的 Gradle 9.3.1 启动脚本。请设置 `ANDROID_HOME` 指向 Android SDK 目录。

调试构建使用项目根目录的 `debug.keystore`。已有 Android 默认调试密钥时，可在项目根目录执行以下命令。

```sh
cp -n ~/.android/debug.keystore ./debug.keystore
./gradlew :app:assembleDebug
```

发布构建需要设置三个环境变量。将 `KEYSTORE_PATH` 指向密钥库绝对路径，使用别名 `upload`。通过 `STORE_PASSWORD` 和 `KEY_PASSWORD` 分别传入密钥库密码和私钥密码。

```sh
./gradlew :app:assembleRelease :app:test --no-configuration-cache
```

安装包位于 `app/build/outputs/apk/release/app-release.apk`。覆盖安装需要沿用原签名。仓库不提供签名密钥、服务密钥或 `google-services.json`。
