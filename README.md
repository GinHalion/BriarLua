# BriarLua

Android 端 Lua IDE + 独立 APK 打包器。在手机上写
Lua、搭界面、一键把项目打包成可分发的独立 APK。

## 最新更新（v1.1.4.6）

**luajava 桥接修复 + 调试模式重做**

-   修复把 Lua 数字传给 `Object` 形参（如 `view.setTag(id)`）时，同一个方法从
    第二次调用起被传成 nil 的问题。
-   Java 对象的 Lua 句柄改按对象身份复用；冒号调用 `obj:method(args)` 在常规
    解析失败时按冒号语义重试，点号调用行为不变。
-   调试模式（项目 `init.lua` 设 `debugmode=true`）重做：有界日志缓冲、可拖动的
    悬浮角标、日志窗口（级别筛选 / 搜索 / 复制 / 导出）、变量窗口（全局变量逐层
    展开）；记录 print、异步任务输出、Lua 错误与 `activity.debugLog(msg, level)`。
    未开启调试模式的项目没有额外开销。
-   修复页面销毁后晚到的 `activity.call` / `activity.set` 导致的崩溃、`onError`
    自身出错时的无限递归、`obj.xxx = {…}` 赋给不存在的成员时 LuaState 的锁不释放、
    列表行移除后仍把 -1 当作下标回调、`LuaTable` 多步栈操作没有整体加锁、
    `activity.get` 在 Lua 栈上留值、`luajava.loadLib` 因 JNI 描述符写错而必然失败
    等问题；libluajava.so 按源码重新编译。
-   新增 JVM 单元测试与主机版 libluajava 编译脚本
    （`native/host/build_host_luajava.sh`，设置 `BRIARLUA_HOST_NATIVE` 后运行
    `./gradlew :app:testDebugUnitTest`）。

## 最新更新（v1.1.4.5）

**文件树优化 + 侧边栏搜索 + LuaAsyncTask 崩溃修复**

-   优化文件树，新增文件树搜索。
-   打包 APK 后页面销毁再触发进度回调的崩溃（LuaState is closed
    于 onProgressUpdate）修复：回调进 Lua 前检查 isClosed 并拦截
    IllegalStateException，update() 源头止损。

**深色模式冷启动闪白修复 + 欢迎页背景跟随深色模式修复（welcome.xml）**

-   根因：全局 night mode 此前只在 Lua 侧 mod.lua setStatus()（页面
    已按默认浅色渲染之后）才 setDefaultNightMode，冷启动先浅后深闪
    一下；欢迎页是 ComponentActivity，不消费 AppCompatDelegate；
-   LuaApplication.onCreate() 现在在进程最早时点按设置恢复全局
    night mode（system / light / dark），主界面首帧即深色；
-   SplashWelcome 在 attachBaseContext 按已保存设置覆盖 uiMode（仅当
    显式浅/深且与系统不一致时包装），欢迎页首帧也是深色；其状态栏
    图标原写死浅色，深色模式下看不清，改为随夜模式取浅/深。
-   欢迎页背景 drawable（res/drawable/welcome.xml）底色原为
    ?attr/windowBackgroundColor——应用属性再指到
    ?android:attr/colorBackground 的两层主题引用，窗口背景 drawable
    解析不可靠，深色模式下不跟随；改为直接引用框架属性
    ?android:attr/colorBackground（单层，随当前生效主题即浅即深），
    配合（八）的 uiMode 覆盖，欢迎页首帧即深色。
    详见 `docs/changes/CHANGES-20261222-v1194-welcome-darkfix.md`。

**PublicClasses.lua 全量重扫（滤除匿名/合成类）**

-   补全此前漏扫的 androidx / app 依赖库 / kotlinx 等有意义的类

## 历史更新（v1.1.4.4）

**文件树刷新修复：删除/重命名/编译单Lua文件只刷新父目录**

**Http 表单 Content-Type 修复**：

带体请求在「用户未显式指定 Content-Type 且请求体自身无类型」时自动补 application/x-www-form-urlencoded——与旧行为对齐，显式传 JSON 头的用户不受影响

## 历史更新（v1.1.4.3）

**com.androlua.Http 内核 OkHttp 重构（versionCode 21→22）**

`com.androlua.Http` 单文件原地重写：HttpURLConnection 旧内核迁移到
OkHttp 4 单例客户端（连接池复用 / HTTP/2 / SNI / 透明 gzip / 失败重连）。
**get / post / put / delete / download 全部旧重载签名逐字保留**，回调
四元组（状态码、响应体、Set-Cookie 串、响应头表）、`HttpTask.cancel()`
「取消后无回调」语义与 trust-all 证书策略均与旧版一致，存量脚本零改动：

-   **新增进度监听**：`HttpTask.setProgressCallback(func)`——
    `function(current, total)`（字节累计，total 未知为 -1），150ms 节流、
    收尾必发末条，主线程进 Lua；下载逐块汇报，上传（含 multipart 文件体）
    经转发 Sink 逐块汇报。配套三个尾参 progress 重载：
    `download(url, path, header, cb, progress)`、
    `post(url, data, header, cb, progress)`、
    `post(url, dataMap, fileMap, header, cb, progress)`。
-   **新增全局配置**：`setTimeout(connectMs, readMs)`（默认连接 30s、读写
    不超时，与旧版一致）；`setProxy(host, port[, "HTTP"|"SOCKS"])`（host
    传 nil 恢复直连）；`setProxyAuth(user, pass)`（Basic 认证）。
-   **multipart 升级**：文件体由 OkHttp 流式写出（旧版整包读进内存再发送），
    字段值仍按 charset 编码；上传文件名取 basename（旧版误用完整路径）。
-   **新增 upload 上传族**：multipart/form-data 文件上传专用入口，九个公开
    重载——单文件 `upload(url, path, cb[, progress])`（默认字段名 "file"）、
    多文件 `upload(url, fileMap, cb[, progress])`、带表单字段与请求头
    `upload(url, dataMap, fileMap, header, cb, progress)`，另有 cookie /
    charset 全参形式；上传回调契约与 post 一致：
    `{code, body, cookie, headers}`。
-   **稳定性加固**：响应必关闭、连接归池；下载 4xx/5xx 走错误回调
    （旧版 FileNotFoundException → `{-1, msg}`，语义相同信息更准）；失败
    与取消不再残留半截文件；相对路径下载不再 NPE。

### 文档

-   **Doc.html**：「网络请求」章节新增「方式三：com.androlua.Http 全局类」
    完整文档（GET/POST/上传/下载+进度/取消/全局配置示例与契约说明）。

## 历史更新（v1.1.4.2）

**LuaDownloader 下载/上传器 + LuaRecyclerAdapter 删除错位修复 + 沉浸式系统栏适配（versionCode 20→21）**

### 新增 com.briarlua.utils.LuaDownloader —— OkHttp 下载 / 上传器

一个实例即一个传输任务，`LuaDownloader.download(url)` / `upload(url, filePath)`
静态工厂创建，链式配置后 `start()`，之后可随时 `pause()` / `resume()` / `cancel()`：

-   **下载**：进度监听（current / total / speed 三参回调，150ms 节流可调）、
    暂停 / 恢复 / 取消、网络错误自动重试、**断点续传**——按本地已有大小携带
    `Range`/`If-Range`，206 续传追加、200 整体重下；重试与应用重启后对同一路径
    重新建任务同样从断点接着下，本地文件已完整时（HTTP 416）直接判完成。
-   **上传**：`multipart/form-data`（`addFormField` 加任意表单字段即切换）或
    原始文件体（`setContentType` / `setMethod("PUT")`），进度监听与自动重试
    同下载。HTTP 对任意服务器没有通用上传续传机制，恢复 = 整体重传。
-   **自定义头部 / 代理**：`addHeader(name, value)`；`setProxy(host, port[, "HTTP"|"SOCKS"])`
    与 `setProxyAuth(user, pass)`（Basic 认证），按任务生效、共享连接池。
-   **Lua 监听**：`LuaDownloader.Listener{ onStart=…, onRetry=…, onProgress=…,
    onComplete=…, onError=…, onPause=…, onResume=…, onCancel=… }`，八回调
    **全部可选**（未实现的方法安全吞掉），全部在主线程进入 Lua；不设
    Listener 也可用 `getCurrentBytes()` / `getTotalBytes()` / `getState()` 轮询。

### 修复与适配（1.1.4.1_fixed 落账）

1.  **LuaRecyclerAdapter 删除/插入错位**：`notifyItemRemoved`/`notifyItemInserted`
    只平移视图、不重绑条目，`AdapterInterface` 闭包里捕获的 `position` 过期——
    删除第一项后点“移除第二项”实际删到第三项。现补发
    `notifyItemRangeChanged`（从变动位置到表尾）强制受影响条目重绑，闭包拿到
    新序号；追加 / 过滤等既有路径零改动。
2.  **沉浸式系统栏适配（UiUtil）**：Android 15 强制沉浸式下脚本布局被底部
    导航栏遮挡。新增 `applySystemBarInsets` / `applyNavigationBarInsets` /
    `applyStatusBarInsets` 系列（`view` / `activity` 双入口 + 手动指定两边
    重载）。智能版会探测子树中 `fitsSystemWindows=true` 的容器
    （AppBarLayout / DrawerLayout 等）并让位——顶部交给该容器自行沉浸
    （`liftOnScroll` 变色状态栏跟随不受影响），无此类容器才加顶部 padding；
    底部导航栏始终避让。

### 文档与类目录

-   **Doc.html**：新增 LuaDownloader 完整章节（下载 / 上传 / 代理 / 监听示例）；
    UiUtil 章节补沉浸式避让 API 说明。
-   **PublicClasses.lua**：补 `LuaDownloader`、`$Listener`、`$ProgressRequestBody`、
    `$CountingSink` 四条目（14081 → 14085）。

## 功能概览

### IDE

-   **主页**：项目管理，支持新建、导入 `.alp`、重命名、删除、备份。
-   **编辑器**：文件树侧边栏、Lua
    语法高亮、行号、自动缩进、输入法光标同步（含中文符号 / emoji
    边界处理）、可自定义符号栏、Material 3
    风格搜索替换栏、选区浮动菜单（自动避让选区手柄）、全项目代码搜索。
-   **API 浏览器**：全量类索引（含 BriarLua
    分类），同名类均可选择，并支持复制导入语句。
-   **开发文档**：内置文档页面，跟随全局主题。
-   **日志**：运行日志查看，重 IO 操作异步化。
-   **主题**：7 个主题色 + Material You 动态取色，支持夜间模式。

### 打包器（核心能力）

-   将项目 Lua 源码编译为 LuaAppX 双层编码字节码，并连同资源重新压入宿主
    APK，产出**可直接安装、分发的独立应用**。
-   可配置应用名、包名、版本、图标、`targetSdk` 和权限。
-   支持 v1 + v2 + v3 全签名方案（AOSP apksig）。
-   **防无效包三重保险**：`arsc` 条目对齐、构建门禁、产物完整性校验。
-   后台使用独立 LuaState 执行，不阻塞 UI，并提供实时进度。

### Lua 运行环境

-   **Lua 5.3.3**（定制版本，兼容 LuaAppX 编码字节码）。
-   **luajava 桥**（自研重编 `libluajava.so`）：支持
    `import`、`bindClass`、`luajava.override`（动态子类生成）等官方 18
    个重载。
-   **内置扩展类**：`com.briarlua.LuaRecyclerAdapter`（FusionApp
    同款列表适配器，支持 `setDefaultData` / 动画 / 过滤 /
    `viewHolder.tag` / 图片请求头）、PhotoView、AsyncFile /
    AsyncShell、JsonUtil / UiUtil、CacheCleaner、LuaMaterialDialog
    等。具体用法详见应用内「开发文档」。
-   **21
    个原生库**：luajava、cjson、socket、luv（libuv）、xml、md5、canvas、crypt、bson、regex、sensor、zip
    等。
-   **壳 Lua 库**：`loadlayout` 布局引擎、`json.lua`、cjson 纯 Lua
    兜底层。
-   **`Http` 全局类**：支持 GET / POST / 下载 / cookie，异步回调进入
    Lua。
-   **纯 Java 调试面板**：在 `init.lua` 中设置 `debugmode=true`
    即可自动挂载，拦截 `print` 与错误，并查看全局变量。
-   **CrashManager + ErrorActivity**：提供崩溃堆栈可视化。

## 系统要求

  项目       要求
  ---------- -----------------------------------------
  最低支持   Android 6.0（minSdk 23）
  目标平台   Android 15（targetSdk / compileSdk 35）
  CPU 架构   armeabi-v7a + arm64-v8a
  原生库     16KB 页对齐（16KB 页设备可运行）

## 构建

构建方式详见 [BUILD.md](BUILD.md)。

``` bash
./gradlew :app:assembleRelease
```

## 目录结构

``` text
BriarLua/
├── app/                    # 主模块
│   └── src/main/
│       ├── assets/         # IDE 页面(page/)、布局(layout/)、lua(env/mod/utils)
│       ├── jniLibs/        # 21 个 so(13 自研 + 8 遗留)
│       ├── java/           # com.androlua.*、com.briarlua.*、com.zzzmode.apkeditor
│       └── resources/lua/  # 壳 Lua 库
├── lemon-material-ui/      # Material 组件库(Kotlin)
├── native/                 # 13 个自研模块 C 源码(luajava/lua/cjson/...)
├── BUILD.md                # 构建文档
└── THIRD-PARTY-NOTICES.md  # 第三方组件与许可
```

## 致谢与许可

本项目基于 [AndroLua+](https://github.com/nirenr/AndroLua) / LuaAppX Pro
二次开发。项目包含 Lua、luajava、libuv、libzip、LuaSocket、Lua CJSON
等第三方组件，完整清单与许可信息见
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)。
