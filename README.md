# 智行课程表

一款对标 WakeUp 课表的本地 Android 课表应用，登录广西职业师范学院正方教务系统后自动解析并同步个人课表。

- 技术栈：Kotlin + Jetpack Compose(Material3) + Room + OkHttp + Jsoup + 协程/Flow
- 最低版本：Android 8.0（API 26）
- 权限：`INTERNET`、`REQUEST_INSTALL_PACKAGES`（用于应用内更新安装）
- 包名：`com.zhixing.timetable`
- 当前版本：**1.0.3**（versionCode 4）

## 功能

| 模块 | 说明 |
| --- | --- |
| 教务登录 | 自动读取登录页 `csrftoken`、获取 RSA 公钥、加密密码后登录，维持 JSESSIONID 会话 |
| 多账号 | 多个教务账号同时登录着，各自课上缓存按学号分开存；首页右上角头像点开菜单即可切换账号课表，不用退出再登录 |
| 课表抓取 | 登录后读取课表查询页的当前学年学期，POST `xskbcx_cxXsKb.html` 获取 JSON 课表，Jsoup 兜底解析 HTML 表格 |
| 课表主页 | 周一至周日 × 11 节网格，课程卡片显示课程名/教室/教师，支持上一周/下一周、周次下拉、回到本周 |
| 下拉刷新 | 携带已保存账号重新登录并拉取课表 |
| 本地缓存 | 课程写入 Room，无网络时直接展示缓存；侧边栏可手动清空 |
| 侧边设置 | 学生信息、课程数/当前周/上次同步、开学第一周日期、主题切换、清除缓存、关于、退出登录 |
| 主题 | 浅色 / 深色 / 跟随系统，卡片为 WakeUp 风格浅色圆角卡片 |
| 远程更新 | 启动静默检查 OSS 上的更新清单，发现新版本弹窗提示；下载 ZIP 后自动改名为 APK 并拉起系统安装器 |

## 远程更新

App 启动后（已登录状态）会静默请求一次更新清单，侧边栏「检查更新」可手动触发。

清单地址（构建时可用 `-PupdateUrl=...` 覆盖，便于本地联调）：

```
https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/%E6%9B%B4%E6%96%B0.txt
```

清单是 UTF-8 纯文本，格式约定：

```
<1.0.2>                            ← 第 1 行：版本号（尖括号可有可无）
https://…/智行课程表-v1.0.2.zip     ← 含 http(s) 的行：安装包地址（zip 实为改过后缀的 APK）
1. 新增远程检查更新…                ← 其余行：更新说明，原样显示在弹窗
```

流程：

1. 版本号按点号逐段数字比较（1.0.10 > 1.0.2），大于本地 `versionName` 才提示；
2. 下载 ZIP 到 `cacheDir/update/update_package.zip`，边下边更新进度百分比；
3. 校验包内是否有 `AndroidManifest.xml`：有则直接改名为 `update.apk`，若是压缩包则解出内部 APK；
4. 通过 `FileProvider`（`${applicationId}.fileprovider`）以 `application/vnd.android.package-archive` 拉起系统安装器，用户确认后覆盖安装。

细节：

- 未授予「安装未知应用」时，先跳系统的该权限设置页，授权后回到 App 再点「立即更新」。
- 明文 HTTP 仅对 `10.0.2.2 / 127.0.0.1 / localhost` 放通（见 `res/xml/network_security_config.xml`），正式地址必须 HTTPS。
- 版本号按 1.0.1 → 1.0.2 → 1.0.3 递增；每次发版需同步更新 OSS 上的 `更新.txt`，并把 `versionCode` 加 1。

## 多账号与顶部切换

多个教务账号可以**同时处于登录状态**，课表缓存按学号分开存，切换不再需要退出重登：

- 账号存在 `SharedPreferences` 的 `accounts_json`（`SavedAccount(studentId, password, name, className, lastUsed)`），按 `lastUsed` 倒序；
- 课表表 `courses` 有 `ownerId` 字段（学号）+ 索引，每个账号只看自己那份缓存；数据库 v2 迁移把旧版本无主的行认领给当前账号，升级不丢课表；
- 首页顶栏右侧是当前账号头像（姓名首字），点开是账号菜单：头像 + 姓名 + `学号 · 班级`，当前账号打勾，底部「添加其他账号」；
- 点另一个账号 → `switchAccount()`：先把该账号缓存课表显示出来（有缓存瞬时切换），再后台静默刷新；没有缓存的账号走一次可见同步，失败会明确提示；
- 切换会取消上一个账号还在跑的同步任务，避免旧结果写回新账号界面；
- 「添加其他账号」进入登录页（标题变「切换账号」，左上角「返回课表」），登录成功即多一个账号并切过去；
- 「移除」只删本地记录，不影响教务系统；
- 老版本只存过单账号的，首次读取时自动迁移成 1 条记录（姓名/班级取同步时落库的值）。

## 学期与作息

教务接口只返回课程与周次，不提供「当前教学周」，所以 App 用「开学第一周」推算。默认值取自学校校历：

- 2026—2027 学年第 1 学期共 19 周，第 1 周周一为 **2026-08-31**（2026-11-16 即为第 12 周）
- 第 2 学期共 19 周；校历来源：<https://www.gxvnu.edu.cn/info/1321/16327.htm>

左侧节次栏使用学校作息时间表（共 11 节）：

| 节次 | 时间 | 节次 | 时间 |
| --- | --- | --- | --- |
| 1 | 08:00–08:40 | 7 | 15:20–16:00 |
| 2 | 08:50–09:30 | 8 | 16:10–16:50 |
| 3 | 09:40–10:20 | 9 | 17:00–17:40 |
| 4 | 10:30–11:10 | 10 | 19:30–20:10 |
| 5 | 11:20–12:00 | 11 | 20:20–21:00 |
| 6 | 14:30–15:10 | | |

## 截图

截图保存在本地 `docs/screenshots/`（`login`、`timetable-light`、`timetable-dark`、`settings` 四张 PNG），仓库里只放源码，二进制图片未上传。

## 解析字段

课程名 `kcmc`、教室 `cdmc`、教师 `xm`、星期 `xqj`、开始/结束节次 `jcs`、周次 `zcd`（支持 `1-16周`、`第8周`、`1-5周,7-16周`、`1-3周(单)`、`4-6周(双)` 等写法）。

## 目录结构

```
智行课程表/
├─ app/src/main/java/com/zhixing/timetable/
│  ├─ MainActivity.kt          登录页 / 课表页切换
│  ├─ ZhiXingApp.kt            应用入口（Prefs、Room、Repository 单例）
│  ├─ AppPrefs.kt              账号、学期、主题等本地配置
│  ├─ TimetableRepository.kt   登录 → 抓课表 → 入库 → 记住账号
│  ├─ data/                    Room 实体、DAO、数据库
│  ├─ network/                 JwglxtClient、RSA 加密、课表解析器、UpdateChecker（更新清单）
│  ├─ update/UpdateInstaller.kt 下载更新包 → 改名为 APK → 拉起系统安装器
│  ├─ util/WeekUtils.kt        周次解析、周数计算、开学日期估算
│  ├─ vm/TimetableViewModel.kt 界面状态与所有业务动作
│  └─ ui/                      登录页、课表页、侧边设置、课程详情、关于
├─ app/src/test/               周次解析与真实课表 JSON 解析的单元测试
├─ app/build.gradle.kts        compileSdk 34 / minSdk 26 / 正式签名配置
└─ local.properties            Android SDK 路径（本机）
```

## 构建

环境：JDK 17、Android SDK（platform android-34、build-tools 34.0.0）。

```bash
# Windows 命令行（或直接用 Android Studio 打开本目录）
gradlew.bat assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

安装包使用 `D:\KEDF\APK签名密钥\xfen.jks`（别名 `xfen`）进行 v2/v3 签名，签名配置见 `app/build.gradle.kts` 的 `signingConfigs`。

> 签名口令不在源码里：项目根目录新建 `keystore.properties`（已 gitignore），内容为
> `storePassword=… / keyAlias=xfen / keyPassword=…`；也可用环境变量
> `XZD_STORE_PASSWORD`、`XZD_KEY_PASSWORD` 代替。

- 交付包：`D:\zm\课程表\智行课程表-v1.0.3.apk`（包名 `com.zhixing.timetable`，versionName 1.0.3 / versionCode 4）
- 签名证书 SHA-256：`80fb79f6f3325fea0bc1b04fab44306e0199dde02f062c791146a69cc381979f`（RSA 2048，DN=C=cn）

> 项目路径含中文，已在 `gradle.properties` 打开 `android.overridePathCheck=true`；若移动到纯英文路径可去掉该项。

## 使用说明

1. 首次启动输入学号与教务密码，点击「登录并同步课表」。
2. 想加第二个账号：首页右上角头像 → 「添加其他账号」，在登录页输入另一套学号密码，登录成功自动切过去，原来那账号仍然在册。
3. 日常换账号：直接点右上角头像，菜单里选另一个账号即可，有缓存的课表立刻出来，不用退出重登。
4. 同步成功后进入周课表，左右箭头切换周次，点「第 X 周」可直接选周，「今天」回到当前周。
5. 侧边栏可设置「开学第一周」（用于换算当前周数，默认按学期估算，如 2026-2027 第 1 学期为 2026 年 8 月 31 日）、切换主题、清除缓存、退出登录。
6. 无网络或教务不可用时，仍显示上一次缓存的课表。

## 单元测试

```bash
gradlew.bat testReleaseUnitTest
```

包含 9 个周次解析用例与基于真实教务返回（`app/src/test/resources/kb_sample.json`）的课表解析校验。

> 注意：Windows 下 Gradle 测试进程对含中文的项目路径存在编码限制（编译打包不受影响），
> 运行单元测试时请把工程复制到纯英文路径（如 `C:\ZXBuild\zhixing`）再执行，
> 已在该路径验证全部 11 个用例通过。

## 说明

- 账号密码仅保存在本机 SharedPreferences，仅用于登录教务系统，不做任何上传。
- 无广告、无埋点、无第三方统计 SDK。
- 课表数据版权归学校教务系统所有，本应用仅作个人课表查看用途。
