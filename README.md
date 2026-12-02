# 智行课程表

广西职业师范学院（正方教务 `jwglxt`）课表客户端：登录一次把本学期课表抓到本地，之后没网也能看。顺带把学工系统（`xgxt`）的常用功能也做成了原生页面。Kotlin + Jetpack Compose，无广告、无埋点。

- 包名 `com.zhixing.timetable`
- 当前版本 **1.2.0**（versionCode 118）
- 最低 Android 8.0（API 26）；`compileSdk 36` / `targetSdk 34`
- 下载：[Releases](https://github.com/Fungers/fungers-kecheng/releases) 里每个版本都带 APK，直接覆盖安装即可
- 开发交接：[安卓 app 开发提示词](安卓app开发提示词.md)

![课表首页](docs/previews/1.0.66-home-light.png)

| 小屏深色 |
| --- |
| ![小屏深色](docs/previews/1.0.66-home-small-dark.png) |

## 功能

### 课表

| 模块 | 说明 |
| --- | --- |
| 教务登录 | 读登录页 `csrftoken`、取 RSA 公钥、加密密码后登录，自己维护 `JSESSIONID` 会话（OkHttp + CookieJar） |
| 课表同步 | 先读课表页拿到当前学年学期，再 POST `xskbcx_cxXsKb.html` 取 JSON 课表；教务返回 HTML 时用 Jsoup 兜底解析 |
| 左右滑切周 | 课表用 `HorizontalPager`：拖动跟手、松手按速度吸附；顶栏「第 N 周 + 日期」 |
| 回到本周 | 右下角悬浮按钮，只在翻到别的周时出现，点了直接定位本周，不跨周滚动 |
| 周次换算 | 按「开学第一周」的周一日期推当前周，跨学期自动处理 |
| 本地缓存 | 课程写进 Room，没网或教务挂了照常显示；下拉刷新绕缓存重新同步 |
| 多账号 | 多个账号同时在线，缓存按学号隔离；侧边栏点头像切号，切过去先显示本地缓存，再后台静默刷新 |
| 非本周课程与冲突 | 开关打开后其他周的课以半透明 ghost 卡垫在本周课下面（细描边、文字压淡）；同一时段只显示一门，本周优先、其次之后最近的周次；本周同节次存在冲突时右上角显示 `+N` 角标，点开详情可直接切换查看 |
| 课程详情 | 点课程从底部弹出详情卡：精确周次（保留单双周与跳周）、节次与时间、教室、教师，每行都能点击复制 |
| 手动课程 / 日程 | 点课表空白格就能加自己的课，也能改成「日程待办」（只要名称和地点）。星期、节次、周次都能改，还能单独设起止时间；详情里能原位编辑或删除，教务同步不会冲掉手动内容 |
| 滚动回弹 | 全站纵向列表到顶/到底后继续拖会跟手给阻尼，松手弹回原位 |
| 屏幕适配 | 竖屏、横屏、平板都可用；横屏避开右侧手势条安全区，设置页内容居中最大 600dp。节次高度按可用高度均分，屏幕够高时 11 节铺满，小屏保留 56dp 最小高度和滚动 |
| 校历 | 侧栏「校历」先选学年，再看这个学年两个学期的每周起止日期和寒暑假；打开默认当前学年并定位本周，本周高亮标「本周」，学期标题吸顶 |

### 提醒与同步

| 模块 | 说明 |
| --- | --- |
| 上课提醒 | 支持 10 / 15 / 20 / 30 分钟提前提醒与 5 / 1 / 0 分钟精确闹钟；前台服务持有通知、看门狗闹钟互相续排；精确闹钟权限被撤销时降级，另外挂持久化补救任务，服务没起来也能补发。设置页能看「后台提醒」状态 |
| 流体云 | Android 16（API 36）Live Updates：`BigTextStyle` + promoted ongoing；支持在设置里切换「倒计时」或「上下课时间」两套文案，内容没变会跳过重发，由精确闹钟、前台服务和看门狗兜住 |
| 每日自动同步 | 每天 7 点按手机本地时间后台更新当前账号课表；7 点后打开应用会补做当天没做的；另外保留「距上次成功同步满 6 小时」的静默刷新 |
| 教务变更提醒 | 同步后对比同账号同学期的旧课表，把调课、停课或移除、教室/校区变更、新增课次合并成一条可展开通知 |
| 课表更新记录 | 每次同步检测到的变更按时间记进侧边栏，一次有多条也逐条列出；按账号分开保存，最多保留最近 60 次 |
| 成绩提醒 | 自动同步同时查成绩，出现新增出分或分数、学分、绩点变化时发独立通知；首次同步只建基线 |
| 同步汇总 | 每天 7 点任务结束后发一条课表 + 成绩汇总通知，标出有变化 / 无变化 / 首次记录 / 失败，每账号每天一次 |
| 应用内更新 | 启动静默查 OSS 清单，手动「检查更新」随时可查；下载后校验包内 `versionName` / `versionCode` 和 `Content-Length`，装完自动删包，弹窗每天最多一次 |
| 维护时段 | 教务每天 0:00–6:00 关服务器，这个点直接提示查不了，不让人干等超时 |

### 成绩

| 模块 | 说明 |
| --- | --- |
| 成绩查询 | 侧边栏进成绩页，用当前账号走独立教务会话，不打断课表同步。可按全部 / 学年 / 学期、出分状态筛选，支持按成绩或学期排序 |
| 未出分课程 | 刷新时一并读当前学期课表，把还没出分的课补进来，和已出分分开统计 |
| 本地缓存 | 结果按账号缓存，刷新失败仍显示旧记录，换账号即隔离，移除账号时一起删掉 |

### 学工系统

| 模块 | 说明 |
| --- | --- |
| 登录 | 学工和教务是两套账号。首次进入自行登录，走学工自己的协议（先 SHA-1 再用 RSA 加密、Base64 提交），验证成功后只记在本机 |
| 服务大厅 | 按学校当前账号权限下发入口，一行四项，图标 + 名称 |
| 综合素质 | 按学年批次切换，显示总分、平均绩点、专业排名等 |
| 申请记录 | 我发起 / 待我处理 / 我办理过三种角色，支持关键词搜索、状态筛选和分页；详情分「表单信息 / 流程信息 / 流转记录」多标签，流转记录用时间线卡片 |
| 原生申请表单 | 学生请假、班级活动申请可在 App 内填写并正式提交：自动带出本人信息、班级联动学院专业校区、请假天数向上取整、附件最多 30MB、草稿本机保存、提交前核对版本与审批人 |
| 选人名单 | 打开即加载预设名单，班级活动默认当前班级同学，可切全校学生 / 教师，支持全选当前名单 |
| 附件与公告 | 附件用学工会话下载，图片 App 内预览支持双指缩放，其他文件交给系统应用；公告支持原生正文和正文图片 |
| 学校网页入口 | 「在学校网页继续办理」统一成标题栏右上角地球图标，App 内 WebView 打开并同步已登录的学工会话，支持返回、刷新、文件上传和站内跳转 |

## 版本与下载

所有版本都发在 [Releases](https://github.com/Fungers/fungers-kecheng/releases)，每个 Release 带更新说明和 APK 附件（`zhixing-timetable-v<版本>.apk`）。

| 版本 | 主要内容 |
| --- | --- |
| [1.1.15](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.15) | 流体云改回倒计时文案（还有 N 分钟上课 / N分下课） |
| [1.1.14](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.14) | 流体云恢复绝对时间文案（08:00 上课 / 09:40 下课） |
| [1.1.13](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.13) | 流体云只显示「即将上课 / 上课中 / 课间休息 / 已下课」 |
| [1.1.12](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.12) | 流体云改用绝对时间文案，只在状态切换时更新，不再每分钟展开 |
| [1.1.11](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.11) | 恢复稳定版流体云刷新，修复上课、下课后通知不更新 |
| [1.1.10](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.10) | 减少流体云自动展开，课中改用系统倒计时 |
| [1.1.9](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.9) | 修复同步时按错学期查询导致查不到课 |
| [1.1.8](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.8) | 侧栏新增校历，按学年查看每周起止日期和寒暑假 |
| [1.1.7](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.7) | 课表左右滑更跟手；更新记录页去掉解释性小字 |
| [1.1.6](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.6) | 侧边栏新增课表更新记录，一次同步的多条变更逐条列出 |
| [1.1.5](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.5) | 学工三个页面只留一个地球图标，侧栏与课表读同一偏移量逐帧贴合 |
| [1.1.4](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.4) | 侧栏改直角，修课表底部空白，节次按可用高度均分铺满 |
| [1.1.3](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.3) | 侧栏宽度统一 86%，主界面跟随推屏；学工请假单自动带出档案信息 |
| [1.1.2](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.2) | 打开侧栏/成绩/学工时课表右移，教务密码支持失效识别与更新 |
| [1.1.1](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.1) | 申请详情拆成表单信息 / 流程信息 / 流转记录多标签 |
| [1.1.0](https://github.com/Fungers/fungers-kecheng/releases/tag/v1.1.0) | 附件支持从相册选择，可多选图片和视频 |

- 从 1.0.5 到 1.1.15 共 107 个版本：1.0.6、1.0.8 早期跳号没出独立包，1.0.26、1.0.28 的功能分别被 1.0.27、1.0.29 顶掉。
- 1.0.80 当时因为要合并改动从 OSS 撤下，本地仍保留安装包存档，应用内更新提示以 1.0.81 为准。
- 1.0.83 起移除了桌面小组件；1.1.3 与 1.1.4 的 versionCode 都是 106，之后由 1.1.5（107）、1.1.6（108）、1.1.7（109）、1.1.8（110）、1.1.9（111）、1.1.10（112）、1.1.11（113）、1.1.12（114）、1.1.13（115）、1.1.14（116）、1.1.15（117）接续。
- 完整的逐版本更新记录见 [docs/更新日志.md](docs/更新日志.md)；教务变更提醒的判定细节见 [docs/timetable-change-reminders.md](docs/timetable-change-reminders.md)。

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

课表读课程名 `kcmc`、教室 `cdmc`、教师 `xm`、星期 `xqj`、起止节次 `jcs`、周次 `zcd`（支持 `1-16周`、`第8周`、`1-5周,7-16周`、`1-3周(单)`、`4-6周(双)` 等写法）。成绩页读 `items` 分页，全部取完再按学期筛选。学工接口全部是 POST + JSON，返回 `{"code":0,"data":...}`，字段说明见 [docs/学工系统接口说明.md](docs/学工系统接口说明.md)。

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
│  ├─ network/XgxtClient.kt      学工系统接口：登录、门户菜单、流程、公告、申请、附件
│  ├─ notification/              上课提醒、流体云前台服务、闹钟与看门狗、变更与汇总通知
│  ├─ update/UpdateInstaller.kt  下载更新包 → 校验 → 拉起系统安装器
│  ├─ util/                      周次计算、作息时间、教务维护时段、校历
│  ├─ vm/TimetableViewModel.kt   界面状态与业务动作
│  └─ ui/                        登录页、课表页、设置页、成绩页、学工页与申请表单、添加/编辑表单、抽屉、主题
├─ app/src/test/                 课表解析、周次、提醒时间、成绩缓存、学工字段与申请校验等单元测试
├─ docs/                         截图、预览图、逐版更新日志、学工接口说明
├─ app/build.gradle.kts          compileSdk 36 / minSdk 26 / 正式签名
└─ local.properties              Android SDK 路径（本机，已 gitignore）
```

## 构建与签名

环境：JDK 17、Android SDK（platform android-36、build-tools 36.0.0）。

```bash
gradlew.bat assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

签名用 `D:\KEDF\APK签名密钥\xfen.jks`（别名 `xfen`），正式包使用 v2/v3 签名；最低支持 Android 8.0，不需要 v1，配置在 `app/build.gradle.kts` 的 `signingConfigs`。

> 口令不进源码：项目根目录放 `keystore.properties`（已 gitignore），内容为
> `storePassword=… / keyAlias=xfen / keyPassword=…`；也可以用环境变量
> `XZD_STORE_PASSWORD`、`XZD_KEY_PASSWORD`。

- 签名证书 SHA-256：`80fb79f6f3325fea0bc1b04fab44306e0199dde02f062c791146a69cc381979f`（RSA 2048，DN=C=cn）
- 换过签名就装不上，覆盖安装提示「签名不一致」就是这个原因

> 项目路径含中文，`gradle.properties` 里开了 `android.overridePathCheck=true`；挪到纯英文路径可以去掉。

## 单元测试

```bash
gradlew.bat testReleaseUnitTest
```

当前 173 项用例，覆盖周次解析、真实教务课表 JSON、学期选择与回退、提醒时间计算、成绩缓存与排序、学工字段映射与申请校验、课表更新记录编解码与上限、校历周次换算。

> Windows 下 Gradle 测试进程对含中文的项目路径有编码限制（编译打包不受影响），
> 跑测试时把工程放到 ASCII 路径（如 `X:\`）更稳。

## 使用说明

1. 首次启动输入学号与教务密码，点「登录并同步课表」。
2. 加第二个账号：侧边栏头像 →「添加其他账号」，登录成功自动切过去，原账号仍在。
3. 日常换账号直接点侧边栏头像选人，不用退出重登。
4. 课表页左右滑就是翻周，顶栏「第 N 周」可以直接跳周，右下角按钮回到本周。
5. 点课表里的空白格可以加自己的课或日程待办，详情里能编辑、删除；教务同步不会冲掉。
6. 侧栏可进入成绩查询、学工系统与设置，账号管理和更新入口集中在设置页。
7. 第一次进学工系统要单独登录一次学工账号（和教务不是同一个），之后自动登录。
8. 没网或教务维护时，照常看上次缓存的课表；每天 7 点会尝试自动同步一次。

## 说明

- 账号密码只存在本机 `SharedPreferences`，只用来登录教务和学工系统，不上传任何地方。
- 无广告、无埋点、无第三方统计 SDK；成绩按账号缓存在应用私有目录，换账号即隔离，移除账号时一起删掉。
- 课表、成绩与学工数据版权归学校相关系统，本应用仅作个人查看与办理用途。
