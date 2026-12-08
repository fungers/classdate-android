# 智行课程表

广西职业师范学院教务系统（正方 `jwglxt`）的 Android 客户端。登录一次即可将本学期课表缓存到本地，离线也能查看；同时集成学工系统（`xgxt`）的常用功能。

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF)
![Compose](https://img.shields.io/badge/Compose-Material%203-4285F4)
![Version](https://img.shields.io/badge/version-1.2.4-blue)
![License](https://img.shields.io/badge/license-MIT-green)

| 项目 | 信息 |
| --- | --- |
| 当前版本 | `1.2.4`（versionCode `122`） |
| 应用包名 | `com.zhixing.timetable` |
| 系统要求 | Android 8.0（API 26）及以上 |
| 编译配置 | `compileSdk 36` / `targetSdk 34` |

> 本项目仅用于个人学习与日常查看。

## 目录

- [项目简介](#项目简介)
- [功能特性](#功能特性)
- [应用截图](#应用截图)
- [下载与安装](#下载与安装)
- [技术栈](#技术栈)
- [Agent 辅助开发](#agent-辅助开发)
- [项目结构](#项目结构)
- [构建与测试](#构建与测试)
- [使用说明](#使用说明)
- [数据与隐私](#数据与隐私)
- [版本记录](#版本记录)
- [相关文档](#相关文档)
- [许可证](#许可证)
- [免责声明](#免责声明)

## 项目简介

智行课程表面向广西职业师范学院学生，让课表查询和日常提醒更简单：

- 登录教务系统后自动抓取并缓存本学期课表，断网时仍可查看。
- 支持多账号、周次切换、非本周课程、手动课程与日程。
- 提供上课提醒、每日自动同步、成绩查询和教务变更通知。
- 集成学工系统的请假、活动申请、公告、附件等常用功能。
- 使用 Kotlin + Jetpack Compose 开发，无广告、无埋点、无第三方统计 SDK。

## 功能特性

### 课表

| 模块 | 说明 |
| --- | --- |
| 教务登录 | 读取登录页 `csrftoken`，获取 RSA 公钥并加密密码，自行维护 `JSESSIONID` 会话（OkHttp + CookieJar）。 |
| 课表同步 | 先读取课表页获取当前学年学期，再请求课表 JSON；教务返回 HTML 时使用 Jsoup 兜底解析。 |
| 左右滑动切周 | 使用 `HorizontalPager` 实现跟手滑动与速度吸附，顶栏显示当前周次和日期。 |
| 回到本周 | 翻到其他周时显示悬浮按钮，点击后直接回到本周。 |
| 周次换算 | 按开学第一周的周一日期推算当前周，自动处理跨学期。 |
| 本地缓存 | 课程写入 Room，无网络或教务不可用时照常显示；下拉刷新可绕过缓存重新同步。 |
| 多账号 | 多个账号同时在线，缓存按学号隔离；侧边栏头像切换账号，先显示缓存再后台刷新。 |
| 非本周课程与冲突 | 可显示其他周的半透明课程卡片；同一时段优先显示本周课程，冲突时显示 `+N` 角标。 |
| 课程详情 | 底部详情卡展示精确周次、节次、时间、教室和教师，每行均可点击复制。 |
| 手动课程 / 日程 | 点击课表空白格添加课程或日程待办，支持编辑、删除，教务同步不会覆盖。 |
| 滚动回弹 | 纵向列表到顶或到底后继续拖动会提供阻尼，松手后回弹。 |
| 屏幕适配 | 支持竖屏、横屏和平板；节次高度按可用空间均分，小屏保留最小高度和滚动。 |
| 校历 | 按学年查看两个学期的每周起止日期和寒暑假，默认定位当前周。 |

### 提醒与同步

| 模块 | 说明 |
| --- | --- |
| 上课提醒 | 支持 10 / 15 / 20 / 30 分钟提前提醒，以及 5 / 1 / 0 分钟精确闹钟；精确闹钟权限失效时自动降级。 |
| 流体云 | 使用 Android Live Updates 展示上课状态，支持倒计时和上下课时间两种文案。 |
| 每日自动同步 | 每天 7 点按手机本地时间后台更新当前账号课表；当天错过时会补做。 |
| 教务变更提醒 | 同步后对比旧课表，将调课、停课、教室或校区变更、新增课次合并为一条通知。 |
| 课表更新记录 | 每次同步检测到的变更按时间记录，按账号分开保存，最多保留最近 60 次。 |
| 成绩提醒 | 自动同步时检查成绩，出现新增出分或分数、学分、绩点变化时发送通知。 |
| 同步汇总 | 每天 7 点任务结束后发送课表与成绩汇总通知，每个账号每天一次。 |
| 应用内更新 | 启动时静默检查更新清单，下载后校验版本号和文件大小，安装完成后自动删除安装包。 |
| 维护时段 | 教务系统每天 0:00–6:00 维护时直接提示，避免长时间等待超时。 |

### 成绩

| 模块 | 说明 |
| --- | --- |
| 成绩查询 | 使用当前账号的独立教务会话，支持按学年、学期和出分状态筛选，可按成绩或学期排序。 |
| 未出分课程 | 刷新时读取当前学期课表，补全尚未出分的课程并单独统计。 |
| 本地缓存 | 结果按账号缓存，刷新失败时显示旧记录，移除账号时一并删除。 |

### 学工系统

| 模块 | 说明 |
| --- | --- |
| 登录 | 学工与教务使用两套账号，首次进入需单独登录，验证成功后仅保存在本机。 |
| 服务大厅 | 按学校当前账号权限展示入口，一行四项，包含图标和名称。 |
| 综合素质 | 按学年批次切换，展示总分、平均绩点、专业排名等信息。 |
| 申请记录 | 支持我发起、待我处理、我办理过三种角色，提供搜索、状态筛选和分页。 |
| 原生申请表单 | 学生请假、班级活动申请可在 App 内填写并提交，支持草稿、附件和审批人核对。 |
| 选人名单 | 打开即加载预设名单，班级活动默认当前班级，可切换全校学生或教师。 |
| 附件与公告 | 附件使用学工会话下载，图片支持应用内预览，公告支持原生正文和图片。 |
| 学校网页入口 | 使用 App 内 WebView 打开学校网页，并同步已登录的学工会话。 |

## 应用截图

| 课表首页（浅色） | 课表首页（小屏深色） |
| --- | --- |
| ![课表首页](docs/previews/1.0.66-home-light.png) | ![小屏深色](docs/previews/1.0.66-home-small-dark.png) |

| 成绩页 | 添加课程 |
| --- | --- |
| ![成绩页](docs/previews/1.0.71-grades-light.png) | ![添加课程](docs/previews/1.0.76-add-course.png) |

更多截图和预览图位于 [`docs/`](docs/)，不放入源码目录。

## 下载与安装

- 下载地址：[GitHub Releases](https://github.com/fungers/classdate-android/releases)
- 每个 Release 附带对应版本的 APK 和更新说明。
- 直接覆盖安装即可升级；如果提示「签名不一致」，说明安装包与已安装版本使用了不同签名。
- 首次启动需要能够访问学校教务系统，并准备有效的教务账号。

## 技术栈

| 分类 | 技术 |
| --- | --- |
| 语言 | Kotlin |
| UI | Jetpack Compose、Material 3 |
| 架构 | MVVM（ViewModel + Repository） |
| 本地存储 | Room、SharedPreferences |
| 网络 | OkHttp、Jsoup |
| 异步 | Kotlin Coroutines |
| 构建 | Gradle Kotlin DSL、KSP、JDK 17 |
| 测试 | JUnit 4 |

## Agent 辅助开发

本项目在开发过程中使用 AI 编程 Agent（Codex）辅助完成需求拆解、代码编写、问题排查、测试补充和文档整理。

- Agent 负责把需求拆成可验证的小任务，并给出实现方案。
- Kotlin、Compose 页面、数据层和单元测试由 Agent 协助编写。
- 重要改动在合并或发布前经过人工审查，并通过本地构建和单元测试验证。
- README、更新日志和发布说明由 Agent 协助维护。

> Agent 生成的代码不直接视为最终结果，仍需人工确认业务逻辑、权限、隐私和发布配置。

## 项目结构

```text
智行课程表/
├─ app/src/main/java/com/zhixing/timetable/
│  ├─ MainActivity.kt            登录页与课表页切换
│  ├─ ZhiXingApp.kt              应用入口（Prefs、Room、Repository 单例）
│  ├─ AppPrefs.kt                账号、学期、主题、显示开关等本地配置
│  ├─ TimetableRepository.kt     登录、抓取课表、入库、记住账号
│  ├─ data/                      Room 实体、DAO、数据库
│  ├─ network/                   教务客户端、RSA 加密、课表与成绩解析
│  ├─ network/XgxtClient.kt      学工系统接口
│  ├─ notification/              提醒、前台服务、闹钟与通知
│  ├─ update/UpdateInstaller.kt  下载、校验并安装更新
│  ├─ util/                      周次、作息时间、维护时段、校历
│  ├─ vm/TimetableViewModel.kt   界面状态与业务动作
│  └─ ui/                        页面、组件、表单、抽屉与主题
├─ app/src/test/                 单元测试
├─ docs/                         截图、预览图、更新日志和接口说明
├─ app/build.gradle.kts          编译、签名与依赖配置
└─ local.properties              Android SDK 路径（本机配置，已 gitignore）
```

## 构建与测试

### 环境要求

- JDK 17
- Android SDK Platform 36
- Android SDK Build-Tools 36.0.0

### 构建

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
```

Release 产物位于 `app/build/outputs/apk/release/app-release.apk`。

### 签名配置

在项目根目录创建 `keystore.properties`（该文件已加入 `.gitignore`）：

```properties
storePassword=你的签名口令
keyAlias=你的密钥别名
keyPassword=你的密钥口令
```

也可以通过环境变量 `XZD_STORE_PASSWORD`、`XZD_KEY_PASSWORD` 提供口令（云构建还支持 `XZD_KEYSTORE_FILE` 与 `XZD_KEY_ALIAS`）。

### GitHub Actions 云构建与发版

仓库已内置自动发版工作流（`.github/workflows/release.yml`）：推送代码到 `main` 分支（或推送 `v*` 标签 / 在 Actions 页面手动运行）时，云端会自动运行 Release 单元测试、使用正式签名构建 APK、`apksigner` 验签、提取更新日志并发布到 GitHub Releases，随后自动把安装包与 `更新.txt` 同步上传到备用 OSS。

配置仓库 **Settings → Secrets and variables → Actions** 后即可启用正式云签名打包：

| Secret 名称 | 说明 |
| --- | --- |
| `XZD_KEYSTORE_BASE64` | 签名证书（如 `xfen.jks`）的 Base64 编码全文 |
| `XZD_STORE_PASSWORD` | Keystore 密码 |
| `XZD_KEY_ALIAS` | 密钥别名（留空默认 `xfen`） |
| `XZD_KEY_PASSWORD` | 密钥密码 |
| `OSS_ACCESS_KEY_ID` | 阿里云 OSS Access Key ID（用于自动同步备用安装包与更新清单） |
| `OSS_ACCESS_KEY_SECRET` | 阿里云 OSS Access Key Secret |

### 远程更新与日志展示

- **远程更新主备双通道**：应用内「检查更新」与「设置 → 关于」优先请求 **GitHub Releases** 获取最新正式版与安装包；若 GitHub 暂不可达或未附带安装包，自动回退到原本的阿里云 **OSS 更新清单（备用更新源）**。
- **更新日志规范**：每版说明可单独放在 `docs/releases/<版本号>.md` 或记录在 `docs/更新日志.md`（以 `# <版本号>` 开头），`release.yml` 发版时会自动截取对应内容写入 GitHub Release 说明并在应用内展示。

### 单元测试

```powershell
.\gradlew.bat testReleaseUnitTest
```

测试覆盖周次解析、课表 JSON、学期选择与回退、提醒时间计算、成绩缓存与排序、学工字段映射、申请校验和校历周次换算等逻辑。

> Windows 下 Gradle 测试进程对包含中文的项目路径存在编码限制。如果测试无法启动，可将工程放到纯英文路径后重试。

## 使用说明

1. 首次启动输入学号和教务密码，点击「登录并同步课表」。
2. 添加其他账号：侧边栏头像 →「添加其他账号」，登录成功后自动切换。
3. 日常切换账号直接点击侧边栏头像，无需退出重新登录。
4. 课表页左右滑动切换周次，顶栏可直接跳周，右下角按钮回到本周。
5. 点击课表空白格可添加课程或日程，详情页支持编辑和删除。
6. 侧边栏可进入成绩查询、学工系统和设置页。
7. 首次进入学工系统需要单独登录学工账号，之后会自动登录。
8. 无网络或教务维护时，仍可查看上次缓存的课表；每天 7 点会尝试自动同步。

## 数据与隐私

- 教务和学工账号密码仅保存在本机 `SharedPreferences`，不会上传到任何服务器。
- 无广告、无埋点、无第三方统计 SDK。
- 成绩和课表按账号缓存，切换账号时相互隔离，移除账号时一并删除。
- 课表、成绩与学工数据版权归学校相关系统所有，本项目仅用于个人查看和办理。

## 版本记录

| 版本 | 主要内容 |
| --- | --- |
| 1.2.4 | 自动刷新改为早/中/晚三时段首次打开触发；远程更新与日志展示接入 GitHub Releases 主通道（失败自动回退 OSS）；推送 `main` 自动云端签名构建并发布 Release。 |
| 1.2.3 | 移除非上课时间及凌晨 00:10 后台唤醒；每日课表与成绩自动刷新改为每天首次打开应用时触发，降低后台耗电。 |
| 1.2.2 | 「设置-关于」改为独立页面，新增 GitHub 仓库入口与 Release 版本/发布时间/更新说明展示及当前版本对比。 |
| 1.2.1 | 修复双流体云残留；新增默认关闭的自动检测更新开关；启用无混淆轻微瘦身。 |
| 1.2.0 | 修复 5 项问题；优化校历、学工缓存和早 7 点登录；新增本周冲突切换、成绩汇总与提前提醒配置。 |
| 1.1.15 | 流体云恢复倒计时文案。 |
| 1.1.14 | 流体云恢复绝对时间文案。 |
| 1.1.13 | 流体云只显示状态文案。 |
| 1.1.12 | 流体云改为绝对时间文案，仅在状态切换时更新。 |

完整版本记录见 [`docs/更新日志.md`](docs/更新日志.md)，历史安装包和更新说明见 [Releases](https://github.com/fungers/classdate-android/releases)。

## 相关文档

| 文档 | 内容 |
| --- | --- |
| [`docs/更新日志.md`](docs/更新日志.md) | 逐版本更新记录 |
| [`docs/学工系统接口说明.md`](docs/学工系统接口说明.md) | 学工系统接口与字段说明 |
| [`docs/timetable-change-reminders.md`](docs/timetable-change-reminders.md) | 教务变更提醒判定规则 |
| [`docs/previews/`](docs/previews/) | 应用预览图 |

## 许可证

本项目采用 [MIT License](LICENSE) 开源。

## 免责声明

本项目为非官方客户端，与学校及教务、学工系统开发方无关。使用本项目产生的数据风险和账号安全风险由使用者自行承担。
