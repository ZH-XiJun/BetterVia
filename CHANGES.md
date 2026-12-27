# 本 fork 的改动记录

fork 自 [JiGuroLGC/BetterVia](https://github.com/JiGuroLGC/BetterVia)，维护者 ZH-XiJun。
本文件只记录本 fork 相对上游的改动；上游 README 保持原样未作修改。

## 构建 / CI

- 新增 `.github/workflows/android.yml`（复制自 huaweihealthier，分支名改为 `main`）：
  在 push / PR 到 main 时用 JDK 17 + Gradle 构建 `:app:assembleDebug`，并上传 app-debug.apk。
- 修 CI 环境：上游仓库提交了 `local.properties`，里面是 Windows 的
  `sdk.dir=F:\\Android\\ANDROID_SDK`，导致 GitHub Actions 上找不到 SDK。
  已从 git 索引删除该文件并加入 `.gitignore`。
- 新增 testkey 签名：`app/testkey.jks` + `keystore.properties`（取自
  ZH-XiJun/fakelauncher 的 testkey），`app/build.gradle` 增加 `signingConfigs.debug`
  并绑定到 debug buildType，保证 CI 产物可直接安装。

## 依赖

- `app/build.gradle` 增加 `implementation 'org.luckypray:dexkit:2.3.0'`。
  目的：后续用 DexKit 按特征定位 Via 的混淆类/方法，替代当前按 versionCode
  硬编码混淆名映射表（`mapping/ViaClassMapping.java` 的 `VERSION_MAPPINGS`）。
  目前仅加依赖，未改任何业务代码。

## 源码修复

- 补全 `app/src/main/java/features/privacy/SecurePasswordStorage.java`。
  上游仓库里该文件只有一行占位注释 `// 此处代码省略...`，导致编译报 67 个
  `cannot find symbol`（涉及 PasswordManager / PrivacyLockManager）。
  实现取自 [6I0IM77/BetterVia](https://github.com/6I0IM77/BetterVia) 的补全版。

## 已知遗留

- `app/src/main/java/app/SignatureVerifier.java` 在上游同样是占位注释，
  但当前没有任何代码引用它，不影响编译（6I0IM77 的 fork 里也仍是占位）。
