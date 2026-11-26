# 智行课程表

广西职业师范学院（正方教务 `jwglxt`）课表客户端：登录一次把本学期课表抓到本地，之后没网也能看。Kotlin + Jetpack Compose 原生应用，无广告、无埋点。

- 包名 `com.zhixing.timetable`
- 当前版本 **1.0.81**（versionCode 83）
- 最低 Android 8.0（API 26）；`compileSdk 36` / `targetSdk 34`
- 下载：[Releases](https://github.com/Fungers/fungers-kecheng/releases) 里每个版本都带 APK，直接覆盖安装即可

![课表首页](docs/previews/1.0.66-home-light.png)

| 小屏深色 |
| --- |
| ![小屏深色](docs/previews/1.0.66-home-small-dark.png) |

## 功能

| 模块 | 说明 |
| --- | --- |
| 教务登录 | 读登录页 `csrftoken`、取 RSA 公钥、加密密码后登录，自己维护 `JSESSIONID` 会话（OkHttp + CookieJar） |
| 课表同步 | 先读课表页拿到当前学年学期，再 POST `xskbcx_cxXsKb.html` 取 JSON 课表；教务返回 HTML 时用 Jsoup 兜底解析 |
| 左右滑切周 | 课表用 `HorizontalPager`：拖动跟手、松手按速度吸附；顶栏「第 N 周 + 日期」，翻到别的周才出现「今天」按钮 |
| 周次换算 | 按「开学第一周」的周一日期推当前周，跨学期自动处理 |
| 本地缓存 | 课程写进 Room，没网或教务挂了照常显示；下拉刷新绕缓存重新同步 |
| 多账号 | 多个账号同时在线，缓存按学号隔离；侧边栏点头像切号，切过去先显示本地缓存，再后台静默刷新 |
| 非本周课程 | 开关打开后其他周的课以半透明 ghost 卡垫在本周课下面（细描边、文字压淡）；同一时段只显示一门，本周优先、其次之后最近的周次 |
| 课程详情 | 点课程从底部弹出详情卡：周次、节次与时间、教室、教师，每行都能长按复制 |
| 手动课程 / 日程 | 点课表空白格就能加自己的课，也能改成「日程待办」（只要名称和地点）。星期、节次、周次都能改，还能单独设起止时间；详情里能原位编辑或删除，教务同步不会冲掉手动内容 |
| 自动同步 | 每天 7 点按手机本地时间后台更新当前账号课表，7 点后打开应用会补做当天没做的；另外保留「距上次成功同步满 6 小时」的静默刷新 |
| 教务变更提醒 | 同步成功后对比同账号同学期的旧课表，把调课、停课或移除、教室/校区变更、新增课次合并成一条可展开通知，点开直接进课表 |
| 成绩查询 | 侧边栏进成绩页，用当前账号走独立教务会话查询，不打断课表同步。可按全部/学年/学期、出分状态筛选，支持按成绩或学期排序；刷新时会把当前学期课表里还没出分的课程一起补进来。结果按账号缓存在本地，刷新失败仍显示旧记录，换账号即隔离 |
| 上课提醒 | 课前提醒 + 课中胶囊：前台服务持有通知、看门狗闹钟互相续排；精确闹钟权限被撤销时降级，另外挂持久化补救任务，服务没起来也能补发通知。设置页能看「后台提醒」状态 |
| 流体云 | Android 16（API 36）Live Updates：`BigTextStyle` + 申请 promoted ongoing，系统 chronometer 走秒；课前胶囊显示教室，上课后显示「X分下课」 |
| 桌面小组件 | 4x2 长条「今日X，还有 N 门课要上」+ 当天课块；2x2 方块紧凑版。字号按卡片实际宽度换算成 px 下发 |
| 设置页 | 主题（跟随系统/浅/深）、字体大小（1.0/1.1/1.25，课表格子字号固定不跟着放）、显示周六/周日/非本周、开学第一周、当前学期、逐节改作息、清缓存、检查更新、关于 |
| 应用内更新 | 启动静默查 OSS 清单，手动「检查更新」随时可查；下载后校验包内 `versionName`/`versionCode` 和 `Content-Length`，装完自动删包，弹窗每天最多一次 |
| 维护时段 | 教务每天 0:00–6:00 关服务器，这个点直接提示查不了，不让人干等超时 |
| 返回手势 | `enableOnBackInvokedCallback`，侧滑返回跟手（predictive back） |
| 滚动回弹 | 全站纵向列表到顶/到底后继续拖会跟手给阻尼，松手弹回原位，不是硬卡在边界 |
| 屏幕适配 | 竖屏、横屏、平板都可用；横屏避开右侧手势条安全区，设置页内容居中最大 600dp |

## 版本与下载

所有版本都发在 [Releases](https://github.com/Fungers/fungers-kecheng/releases)，每个 Release 带更新说明和 APK 附件（`zhixing-timetable-v<版本>.apk`）。

| 版本 | 主要内容 |
| --- | --- |
| [1.0.81](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.81) | 新增教务变更提醒（调课、停课、教室变更、新增课次），合并教务错误提示优化 |
| [1.0.80](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.80) | 教务故障提示改成能看懂的中文，区分 5xx/维护页/超时/断网（该版曾从 OSS 撤下，内容并入 1.0.81） |
| [1.0.79](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.79) | 添加表单按课程/日程简化，记住上次选的类型 |
| [1.0.78](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.78) | 手动课程与日程支持原位编辑，保存后提醒和桌面卡一起刷新 |
| [1.0.77](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.77) | 新增「日程待办」，日程按整段计时走流体云，与课程重叠时课程优先 |
| [1.0.76](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.0.76) | 添加课程可独立设起止时间，周次默认当前查看周，键盘优先返回 |

- 从 1.0.5 到 1.0.81 共 73 个版本：1.0.6、1.0.8 早期跳号没出独立包，1.0.26、1.0.28 的功能分别被 1.0.27、1.0.29 顶掉。
- 1.0.80 当时因为要合并改动从 OSS 撤下，这里仍保留安装包存档，应用内更新提示以 1.0.81 为准。
- 更早的版本（1.0.5 起）Release 里也都能翻到，更新说明按当时的改动原样保留。

## 截图

图片放在 `docs/`，不跟源码混着放：

| 文件 | 内容 |
| --- | --- |
| `docs/previews/1.0.66-home-light.png` | 课表首页（浅色） |
| `docs/previews/1.0.66-home-small-dark.png` | 小屏 + 深色 + 大字号 |
| `docs/previews/1.0.71-grades-light.png` | 成绩页，四列筛选 + 紧凑卡片 |
| `docs/previews/1.0.71-grades-small-dark.png` | 成绩页小屏深色 |
| `docs/previews/1.0.76-add-course.png` | 点空白格添加课程的表单 |
| `docs/screenshots/*` | 早期版本的登录、设置、横屏、平板、6 天/5 天等截图 |

## 解析字段

课程名 `kcmc`、教室 `cdmc`、教师 `xm`、星期 `xqj`、起止节次 `jcs`、周次 `zcd`（支持 `1-16周`、`第8周`、`1-5周,7-16周`、`1-3周(单)`、`4-6周(双)` 等写法）。成绩页读 `items` 分页，全部取完再交给页面按学期筛选。

## 目录结构

```
智行课程表/
├─ app/src/main/java/com/zhixing/timetable/
│  ├─ MainActivity.kt            登录页 / 课表页切换
│  ├─ ZhiXingApp.kt              应用入口（Prefs、Room、Repository 单例）
│  ├─ AppPrefs.kt                账号、学期、主题、显示开关等本地配置
│  ├─ TimetableRepository.kt     登录 → 抓课表 → 入库 → 记住账号
│  ├─ data/                      Room 实体、DAO、数据库（含手动课标记与日程类型）
│  ├─ network/                   JwglxtClient、RSA 加密、课表/成绩解析、更新清单、教务变更对比
│  ├─ notification/              上课提醒、流体云前台服务、闹钟与看门狗、变更通知
│  ├─ widget/                    4x2 与 2x2 桌面小组件
│  ├─ update/UpdateInstaller.kt  下载更新包 → 校验 → 拉起系统安装器
│  ├─ util/                      周次计算、作息时间、教务维护时段
│  ├─ vm/TimetableViewModel.kt   界面状态与业务动作
│  └─ ui/                        登录页、课表页、设置页、上课时间页、成绩页、添加/编辑表单、抽屉、主题
├─ app/src/test/                 周次解析与真实课表 JSON 解析的单元测试
├─ docs/                         截图、版本预览图、每版更新说明
├─ app/build.gradle.kts          compileSdk 36 / minSdk 26 / 正式签名
└─ local.properties              Android SDK 路径（本机，已 gitignore）
```

## 构建与签名

环境：JDK 17、Android SDK（platform android-36、build-tools 36.0.0）。

```bash
gradlew.bat assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

签名用 `D:\KEDF\APK签名密钥\xfen.jks`（别名 `xfen`），v1/v2/v3 都开，配置在 `app/build.gradle.kts` 的 `signingConfigs`。

> 口令不进源码：项目根目录放 `keystore.properties`（已 gitignore），内容为
> `storePassword=… / keyAlias=xfen / keyPassword=…`；也可以用环境变量
> `XZD_STORE_PASSWORD`、`XZD_KEY_PASSWORD`。

- 签名证书 SHA-256：`80fb79f6f3325fea0bc1b04fab44306e0199dde02f062c791146a69cc381979f`（RSA 2048，DN=C=cn）
- 换过签名就装不上，覆盖安装时提示「签名不一致」就是这个原因

> 项目路径含中文，`gradle.properties` 里开了 `android.overridePathCheck=true`；挪到纯英文路径可以去掉。

## 单元测试

```bash
gradlew.bat testReleaseUnitTest
```

覆盖周次解析（单双周、多段区间等）与真实教务返回（`app/src/test/resources/kb_sample.json`）的课表解析，另有提醒时间计算的用例。

## 使用说明

1. 首次启动输入学号与教务密码，点「登录并同步课表」。
2. 加第二个账号：侧边栏头像 →「添加其他账号」，登录成功自动切过去，原账号仍在。
3. 日常换账号直接点侧边栏头像选人，不用退出重登。
4. 课表页左右滑就是翻周，顶栏「第 N 周」可以直接跳周。
5. 点课表里的空白格可以加自己的课或日程待办，详情里能编辑、删除；教务同步不会冲掉。
6. 侧边栏「设置」里改主题、字号、显示哪些天、开学第一周和逐节课作息。
7. 桌面长按小组件入口：设置页里有「添加 4x2 长条卡片」「添加 2x2 小方块」。
8. 没网或教务维护时，照常看上次缓存的课表；每天 7 点会尝试自动同步一次。

## 说明

- 账号密码只存在本机 `SharedPreferences`，只用来登录教务系统，不上传任何地方。
- 无广告、无埋点、无第三方统计 SDK；成绩按账号缓存在应用私有目录，换账号即隔离，移除账号时一起删掉。
- 课表与成绩数据版权归学校教务系统，本应用仅作个人查看用途。


### 1.0.81：教务变更提醒（2026-11-25）

同步成功后对比同账号、同学期的旧课表，检测调课、停课或移除、教室/校区变更及新增课次，合并为独立系统通知。首次同步、换学期、手动课程和日程不参与提醒。详情见 [教务变更提醒](docs/timetable-change-reminders.md)。已发布到OSS，安装包与更新清单均已回读验证。
