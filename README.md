# 智行课程表

一款对标 WakeUp 课表的本地 Android 课表应用，登录广西职业师范学院正方教务系统后自动解析并同步个人课表。

- 技术栈：Kotlin + Jetpack Compose(Material3) + Room + OkHttp + Jsoup + 协程/Flow
- 最低版本：Android 8.0（API 26）
- 权限：`INTERNET`、`REQUEST_INSTALL_PACKAGES`（用于应用内更新安装）
- 包名：`com.zhixing.timetable`
- 当前版本：**1.0.10**（versionCode 11）

## 功能

| 模块 | 说明 |
| --- | --- |
| 教务登录 | 自动读取登录页 `csrftoken`、获取 RSA 公钥、加密密码后登录，维持 JSESSIONID 会话 |
| 多账号 | 多个教务账号同时登录着，各自课上缓存按学号分开存；首页右上角头像点开菜单即可切换账号课表，不用退出再登录 |
| 课表抓取 | 登录后读取课表查询页的当前学年学期，POST `xskbcx_cxXsKb.html` 获取 JSON 课表，Jsoup 兜底解析 HTML 表格 |
| 课表主页 | 周一至周日 × 11 节网格，课程卡片显示课程名/教室/教师，支持上一周/下一周、周次下拉、回到本周 |
| 下拉刷新 | 携带已保存账号重新登录并拉取课表 |
| 本地缓存 | 课程写入 Room，无网络时直接展示缓存；设置页可手动清空 |
| 设置页 | 独立全屏页面：实时课表预览、课表外观（主题）、课表显示（周六/周日/非本周课程）、学期（开学第一周 / 当前学期）、数据（清缓存 / 检查更新 / 关于），右上角退出登录 |
| 侧边抽屉 | 学生信息、课程数/当前周/上次同步，以及「课表外观与显示」「开学第一周」两个入口（都跳设置页）、检查更新、退出登录 |
| 主题 | 浅色 / 深色 / 跟随系统，卡片为 WakeUp 风格浅色圆角卡片 |

| 非本周课程 | 打开后其他周的课以浅色（ghost）卡片铺在本周课程下层，带描边和「浅色卡片 = 其他周的课程」图例 |
| 显示周六 / 周日 | 关掉即从网格里去掉该列（7 天 → 6 天 → 5 天），列自动变宽 |
| 屏幕适配 | 竖屏、横屏（含右侧手势条安全区）、平板大宽度都可用；设置页内容居中最大 600dp，横屏不拉成一条 |
| 远程更新 | 启动静默检查 OSS 上的更新清单，发现新版本弹窗提示；下载 ZIP 后自动改名为 APK 并拉起系统安装器 |

## 设置与外观（1.0.5 新增）

设置不再是抽屉里的一堆零散条目，而是一个独立的全屏页面 `ui/SettingsScreen.kt`：顶部固定顶栏（返回 / 「设置 · 课表外观与显示」/ 退出登录），内容区可滚动并居中限制 600dp，横屏、平板都不会被拉成长条。

| 分组 | 设置项 | 说明 |
| --- | --- | --- |
| 预览 | 这样看 | 实时预览卡：按当前设置画出「N 天 × 11 节」的迷你课表，含棋盘格、实色本周课程卡与浅色 ghost 卡，底部文案随「显示非本周课程」切换 |
| 课表外观 | 主题 | 跟随系统 / 浅色 / 深色 三段式控件 |
| 课表外观 | 字体大小 | 标准 1.0 / 大 1.1（默认）/ 特大 1.25；只放大界面文字，课表格子字号固定 |
| 课表时间 | 上课时间 | 进入 `SectionTimesScreen`，逐节改开始/结束时间（24 小时制选择器），可一键恢复默认作息 |

| 课表外观 | 主题 | 跟随系统 / 浅色 / 深色；课表空白格保持纯白底 + 网格线 |
| 课表显示 | 显示周六 | 默认开；副标题会统计本学期周六有几门课，并提示关掉后看不到它 |
| 课表显示 | 显示周日 | 默认开；同上，两列都关掉时课表为 5 天，列宽自动变宽 |
| 课表显示 | 显示非本周课程 | 默认关；打开后其他周的课以浅色 ghost 卡片画出 |
| 学期 | 开学第一周 | DatePicker 修改学期第一周周一的日期，用于换算「第 N 周」 |
| 学期 | 当前学期 | 只读展示学期名与「第 N 周」 |
| 数据 | 清除课表缓存 / 检查更新 / 关于 | 清缓存带确认弹窗；更新与关于沿用原有逻辑 |

存储：`AppPrefs` 新增 4 个布尔项 `show_saturday`、`show_sunday`、`show_other_week`、`light_grid`（默认 `true / true / false / false`）；`TimetableUiState` 增加对应字段和 `visibleDays`（按设置过滤出 1..7 的可见天，至少 5 天）。

非本周课程（ghost）渲染：

- 本周课与其他周课**分开算泳道**（各自 `layoutCourses()`），ghost 先画、本周课压在上面，互不挤占位置；
- 卡片为浅色填充 + 用 `lerp(卡片色, onSurfaceVariant, 0.45f)` 生成的深一档描边（浅色主题 alpha 0.85、深色 0.75，1dp），文字改用 `onSurfaceVariant`；
- 打开时 `DayHeader` 下方出现图例「浅色卡片 = 其他周的课程」。

界面适配：

- 表头与网格按 `visibleDays.size` 均分宽度（`(maxWidth - 时间列) / 天数`），7/6/5 天都能撑满且文字不变形；
- 顶栏、设置页内容、课表内容都做了 `WindowInsets.safeDrawing` 的水平安全区，横屏时右侧手势条/导航条不会压住「今天」「刷新」按钮或「退出登录」；
- 设置页内容 `widthIn(max = 600.dp)` 居中，平板（800dp 宽）下卡片不会横跨整屏。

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
2. 下载 ZIP 到 `filesDir/update/update-v<版本>.apk`（放 files 目录，系统不会自动清理），边下边更新进度百分比；
3. 校验包内是否有 `AndroidManifest.xml`：有则直接改名为 `.apk`，若是压缩包则解出内部 APK；
4. 通过 `FileProvider`（`${applicationId}.fileprovider`）以 `application/vnd.android.package-archive` 拉起系统安装器，用户确认后覆盖安装。

细节：

- 未授予「安装未知应用」时，先跳系统的该权限设置页，授权后回到 App 再点「立即更新」。
- 明文 HTTP 仅对 `10.0.2.2 / 127.0.0.1 / localhost` 放通（见 `res/xml/network_security_config.xml`），正式地址必须 HTTPS。
- 版本号按 1.0.1 → 1.0.2 → 1.0.3 递增；每次发版需同步更新 OSS 上的 `更新.txt`，并把 `versionCode` 加 1。

### 1.0.5：安装链路的三道闸门

之前出现过「装完还是旧版、开一次又提示更新」的死循环，根因是下载到的包内容比已装版本还旧（OSS 同名包被覆盖后仍取到旧内容）。现在加了：

1. **绕缓存**：请求带 `Cache-Control: no-cache`，下载地址追加 `t=<时间戳>`（含 `OSSAccessKeyId`/`Signature` 的签名地址保持原样，否则签名失效）；
2. **校验包内版本**：下载后用 `PackageManager.getPackageArchiveInfo` 读包里的 `versionName`/`versionCode`，和清单不一致就删包并提示「下载到的是 vX，不是清单上的 vY」；`versionCode` 不比当前大也拒绝安装；
3. **完整性校验**：按 `Content-Length` 比对，没下完整就删文件重来。

另外每次新版本用**新的包名**（`智行课程表-v1.0.5.zip`），避免同名覆盖踩缓存。

### 安装完成后自动删除安装包

`ZhiXingApp.onCreate()` 里比较 `BuildConfig.VERSION_NAME` 和本地记录的 `last_version_name`：只有版本号变了（说明刚更新完重启）才清掉 `filesDir/update` 和 `cacheDir/update`，避免安装器还在读文件时误删。全新安装同样会清一次，无副作用。

### 1.0.7：顶部栏与网格精简

- 顶栏去掉了「2026-2027 第1学期 · 11.16 - 11.22」这行副标题，只保留「第 N 周」和今天/账号/刷新，整条更矮；
- 星期表头的「星期」和「日期」两行贴紧（去掉中间 2dp 间隙，行高也压到 13sp/10sp），表头更紧凑；
- 删掉「浅色方格」开关和棋盘格底纹，课表空白格统一纯白底 + 网格线，深色主题下用 `surface` 色。

### 1.0.9：上课时间可改、字号可调、去掉整列高亮

**上课时间（逐节改）**

- 新增 `util/SectionTimes.kt`：`data class SectionTime(start, end)`、`SectionTimes.DEFAULT`（11 节、每节 40 分钟，与学校作息表一致）、`decode/encode`（存成 `08:00-08:40;…`）、`isValid`（24 小时制正则）、`rangeLabel`。
- 设置页「课表时间」分区新增一行「上课时间」，点开进入 `ui/SectionTimesScreen.kt`：11 行「第 N 节 + 开始时间 + – + 结束时间」，点时间胶囊弹出 Material3 `TimePicker`（24 小时制），右上角「保存」校验后写回，底部还有「恢复默认作息（每节 40 分钟）」。
- 课表左侧时间列改成「节次号 / 开始 / 结束」三行，时间列宽 34dp → 38dp；课程格子按节次定位不变，所以改时间只影响左列显示。
- 选择器用**页面内弹层**（`Box` scrim + `Surface` + `TimePicker`）而不是 `Dialog`：模拟器上 `Dialog` + `TimePicker` 的点击事件会被吞，换成页面内弹层后点击正常。

**去掉「今天」整列高亮**

- 之前今天那一列会铺一层 `primary.copy(alpha = 0.035f)` 的淡蓝底，碰上星期二整列发蓝，跟其他列不一致。该整列底色已移除，全周格子底色统一；今天仍由表头下方那条蓝色短线和蓝色日期标出。

**字体大小（默认调大 + 可调）**

- `AppPrefs` 新增 `fontScale`（key `font_scale`），`FONT_SCALE_DEFAULT = 1.1`，可选 `1.0 / 1.1 / 1.25`；`MainActivity` 在 `Surface` 内用 `CompositionLocalProvider(LocalDensity provides Density(density, fontScale * 设置倍率))` 统一放缩 `sp`，`dp` 布局不受影响。
- 设置页「课表外观」卡片下新增「字体大小」三段式（标准 / 大 / 特大，默认「大」）。
- 课表格子没有跟着放大：每列只有约 53dp，字号一变大课程名就折行（试过 1.15 倍，「高等数学」直接断成两行）。所以 `TimetableGrid` 内部把 `fontScale` 拉回 1.0，网格字号保持原样，界面文字（顶栏、设置、抽屉、弹窗）照常放大。

### 1.0.10：时间列紧凑、第 11 节错位、更新弹窗每天一次

- **时间列三行压紧**：节次号 `lineHeight 12sp`、开始/结束两行都用 7.5sp / `lineHeight 8.5sp`，起止时间挨着排；结束时间原来 6.5sp 太小，也统一到 7.5sp。
- **修第 11 节错位**：时间列每节后面多画了一条 `HorizontalDivider`（0.6dp），11 节累加后比 `SECTION_HEIGHT × 11` 的网格高，底部被裁，第 10 节的 `20:10` 挤进了第 11 节的位置。改成在每格内部 `align(BottomCenter)` 画线，不占高度，时间列与课程列严格对齐。
- **设置页去掉「这样看」预览卡**：`TimetablePreview` / `PreviewBlock` 一并删除，设置页现在直接从「课表外观」开始。
- **更新弹窗每天只弹一次**：新增 `AppPrefs.updatePromptDate`（`update_prompt_date`，`yyyy-MM-dd`）。点「稍后」即写入当天日期，之后启动的静默检查直接跳过；手动「检查更新」不受影响，照常查询。
- **当前周不显示「今天」**：`state.selectedWeek == state.currentWeek` 时该按钮不渲染，翻到别的周才出现。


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

这张表是默认值（`SectionTimes.DEFAULT`，每节 40 分钟），实际可以在「设置 → 课表时间 → 上课时间」里逐节改；改完课表左列马上跟着变，课程格子位置不动。

## 截图

截图保存在本地 `docs/screenshots/`，仓库里只放源码，二进制图片未上传：

| 文件 | 内容 |
| --- | --- |
| `login.png` | 登录页 |
| `timetable-light.png` | 竖屏 7 天（默认态：纯底色、只看本周） |
| `timetable-ghost.png` | 打开「显示非本周课程」后的 ghost 卡片与图例 |
| `timetable-6days.png` / `timetable-5days.png` | 关掉周六 / 再关掉周日后的 6 天、5 天 |

| `timetable-dark.png` | 深色主题 |
| `settings.png` / `settings-bottom.png` | 设置页上半（预览 + 外观 + 显示）与下半（学期 + 数据） |
| `landscape-timetable.png` / `landscape-settings.png` | 横屏课表与横屏设置页 |
| `tablet-timetable.png` / `tablet-settings.png` | 平板宽度（800dp）下的课表与设置页 |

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
│  ├─ util/SectionTimes.kt     各节课起止时间的默认值、编解码与校验
│  ├─ vm/TimetableViewModel.kt 界面状态与所有业务动作
│  └─ ui/                      登录页、课表页、设置页（SettingsScreen）、上课时间页（SectionTimesScreen）、课程详情、主题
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

- 交付包：`D:\zm\课程表\智行课程表-v1.0.10.apk`（包名 `com.zhixing.timetable`，versionName 1.0.10 / versionCode 11）
- 签名证书 SHA-256：`80fb79f6f3325fea0bc1b04fab44306e0199dde02f062c791146a69cc381979f`（RSA 2048，DN=C=cn）

> 项目路径含中文，已在 `gradle.properties` 打开 `android.overridePathCheck=true`；若移动到纯英文路径可去掉该项。

## 使用说明

1. 首次启动输入学号与教务密码，点击「登录并同步课表」。
2. 想加第二个账号：首页右上角头像 → 「添加其他账号」，在登录页输入另一套学号密码，登录成功自动切过去，原来那账号仍然在册。
3. 日常换账号：直接点右上角头像，菜单里选另一个账号即可，有缓存的课表立刻出来，不用退出重登。
4. 同步成功后进入周课表，左右箭头切换周次，点「第 X 周」可直接选周，「今天」回到当前周。
5. 侧边栏「课表外观与显示」进入设置页：在这里切主题、开关周六/周日/非本周课程、改开学第一周、清缓存、检查更新；抽屉只保留入口和退出登录。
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
