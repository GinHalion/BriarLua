# BriarLua

Android 端 Lua IDE + 独立 APK 打包器。在手机上写
Lua、搭界面、一键把项目打包成可分发的独立 APK。

## 最近更新（v1.1.4.2）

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

## 历史更新（v1.1.4.1）

新增
`com.briarlua.LuaViewPager2Adapter`——RecyclerView.Adapter 实现的
ViewPager2 适配器：页面就是现成 View 的列表，add/insert/remove/clear
即时生效；标题随页存入（`getTitle` 供 TabLayoutMediator 读取）。
布局表 `pages` / `pagesWithTitle` 自动识别 ViewPager2 并挂接新适配器，
经典 ViewPager 一代路径不变。随代码审查修复 4 处缺陷：

### LuaViewPager2Adapter 4 处缺陷（1 处后台调用必崩级）

1.  **数据操作无主线程归一（后台线程调用必崩）**：add/insert/remove/
    clear/setTitle 直呼 notifyItemXxx，而 RecyclerView 的通知一律要求
    主线程——后台线程调用即
    `Cannot call this method while RecyclerView is computing a layout`
    或数据/通知错位崩溃。现全部归一主线程执行（与 LuaRecyclerAdapter
    同一套 runOnMain 纪律；主线程直呼异常原样抛回 Lua 可 pcall）。
2.  **onBindViewHolder 无越界守卫**：通知与数据错位时
    `views.get(position)` 直接抛 IndexOutOfBoundsException 崩进程。
    现越界留空页 + 记日志，交下一轮布局纠正。
3.  **setTitle 整项重绑闪屏**：notifyItemChanged 触发页面 View 摘挂
    重放。改 payload("title") 通知，纯标题变化页面纹丝不动。
4.  **回收容器残留附着**：ViewHolder 回收后旧页面仍留在容器内。补
    onViewRecycled 即摘挂，杜绝同一 View 双父边角。

### 集成补齐

-   **loadlayout.lua**：`pages` / `pagesWithTitle` 自动识别 ViewPager2
    （挂 com.briarlua.LuaViewPager2Adapter），经典 ViewPager 走原
    PagerAdapter override 路径不变；新增 `add(View)` 单参重载，
    Lua `adapter.add(页)` 即用。
-   **PublicClasses.lua**：类目录补入 LuaViewPager2Adapter 及内部类
    $VH（14079 → 14081），编辑器补全 / API 阅览器可检索。
-   **Doc.html**：容器表补 ViewPager2 行、pages/pagesWithTitle 属性
    行更新为双通道说明。

## 历史更新（v1.1.4）

**Lua 库回归修复（versionCode 18→19）**

### Lua 库修复

-   **loadbitmap.lua 必现崩溃**：换用经典版后 `context.loader.getImagePath`
    依赖 AndroLua X 的 `loader` 字段，但 BriarLua 的 LuaContext/LuaActivity
    并没有它——反射字段访问直接抛
    `LuaActivityloader is not a field or mothod`，**相对路径图片（菜单
    图标、布局背景图）全部无法加载**。改走 `LuaBitmap.getBitmap` 单一
    入口（http/https→磁盘缓存下载、相对→以脚本目录解析、绝对→直读，
    自带 WeakReference 缓存）；`context` 改为每次调用惰性求值，模块跨
    页面不再持有首个 activity 的陈旧引用。
-   **loadmenu.lua**：`setIconTintList` 需 API 26+，minSdk 23 的低版本
    设备反射调用抛 NoSuchMethodError。已与 setIcon 一致 pcall 兜底
    （着色失败仅图标不着色，不致命）。
-   **loadlayout.lua**：优化，修复部分 bug

## 历史更新（v1.1.3）

**全量源码审计：7 处高危 + 12 处中危 + 低危批次修复（versionCode 17→18）**

对页面 Lua、工具 Lua、壳 Lua 库、Java 核心层、Java 工具层、native C 层做六路
全量审计，确认 121 处缺陷后逐项修复，全部经 Lua 5.3 语法全检（64 文件 0 失败）
与 Java 结构校验。

### 高危（7 处）

1.  **编辑器删除数据复活**：`removeTab` 同步选中相邻标签触发 `onTabSelected`
    里的 `saveCurrentFile`，已删文件被写盘重建。现先清空指向已删文件的
    编辑器状态再移除标签（EditorTool.lua）。
2.  **目录重命名数据分裂**：重命名目录不迁移其下已打开文件路径，保存静默写
    旧路径。现按前缀整体迁移标签与历史，并同步 `currentFilePath`/
    `currentDirPath`（EditorTool.lua）。
3.  **路径未转义进 Lua 模式**：含括号/`+`/`%` 等魔法字符的文件名使
    `find("^"..path.."/")` 报错或错配。改纯字节前缀比较
    （`pathUnder`/`pathUnderOrEqual`）。
4.  **打包 solibs 必败**：`customSolibs` 闭包引用词法不可见的 `zos`
    （解析为 nil 全局）。改为参数传入（Project.lua）。
5.  **json.lua 三处**：截断 JSON 死循环（ANR）与残缺输入崩溃（子解码无
    进展即终止）；`\uXXXX` 中文转义按 JSON 规范解码为 UTF-8（含代理对，
    孤立代理替换 U+FFFD）。
6.  **cglib 代理缺 isClosed 守卫**：`LuaMethodInterceptor`/
    `LuaAbstractMethodInterceptor` 在 LuaState 关闭（页面退出晚到回调）后继续
    call 崩进程。现安全返回按类型默认值（与 LuaInvocationHandler 同防线）。
7.  **FileTreeView refresh() 通知缺失**：节点重建后无
    `notifyDataSetChanged`，RecyclerView 按旧条目数布局抛
    IndexOutOfBoundsException。

### native 层

-   **luac 字节码对称性**：dump 无条件加密却写 0x1b 头，外部 luac 产物经
    0x1b 路径加载字符串全乱码。dump 现写 0x1a 标记（ldo.c 按 0x1a/0x1c
    分发解密路径，0x1b 保留给标准明文字节码）。
-   **lcrypt.c hex 奇偶判断写反**：`sz&2` 误拒合法偶长（2,6,10…）、放过
    奇长导致越界读。改 `sz&1`；另修 `des_key` 条件表达式指针类型混用。
-   **crashhandler.c 信号安全**：信号处理器内 snprintf/dprintf/strsignal
    非 async-signal-safe。改 write + 手工十/十六进制格式化 + 信号名静态表，
    日志路径手工拼接，仅保留安全调用。

### 中危（Java 层）

-   **ZipManager 3 方法必败**：unzip 每文件后连 zin 一起关（只能解出第一个
    文件）；另两方法构造即关流，100% 失败。
-   **ApkSignerV2/ZipAligner CEN 漏 clen**：遍历中央目录少加条目注释长度，
    带注释的三方模板包被误判“中央目录记录损坏”。
-   **ApkEditor onError 双触发**：create() 内外各回调一次。
-   **Http.java 404 流泄漏**：`getInputStream()` 抛 FileNotFoundException
    时 FileOutputStream 永不关闭（FD 泄漏），残留空文件一并清理。
-   **无 Looper 线程 new Handler()（5 类）**：LuaAdapter/LuaArrayAdapter/
    LuaBitmapDrawable/LuaMultiAdapter/Ticker 绑定主线程 Looper。
-   **LuaJavaAPI 静态缓存并发损坏**：8 个进程级 HashMap 缓存改
    ConcurrentHashMap，嵌套缓存写入整体加锁；`__len` 分派改先判定
    isArray 再进分支（非数组对象给出带类型的明确错误）。
-   **ProgressMaterialAlertDialog show() 三重错误**：Builder.show() 返回
    void 被赋 nil 后连环对 nil 取值；窗口参数应设在 AlertDialog 上。
-   **Permission.lua 未校验 requestCode**：他方权限结果误入本回调；并保留
    页面已有同名全局回调转发，避免相互覆盖丢事件。

### 低危批次

-   ftp.lua `math.mod`（Lua 5.3 已移除，改 `%`）；socket/tp.lua 误用未定义
    全局 `c`（改 `self.c`）；check.lua `unreg` 缺 env 形参；http.lua 头部
    折叠行漏接 err（断连时 `string.find(nil)` 崩）；OkHttp.lua 两次链式
    `dispatcher()` 互相覆盖且 void 返回值不可链式。

## 历史更新（v1.1.2）

### 新增代码加密功能（私有版）

### luajava 代理返回值 ClassCastException 根治

## 一、现象

Lua 脚本里 `luajava.override` 给 Java
接口/抽象类生成动态代理，代理方法声明返回 `int`/`float` 等数值类型（如
`PagerAdapter.getCount()`），Lua 函数返回 Lua 整数（如
`#pageViews`、字面量 `3`）时真机抛：

``` text
java.lang.ClassCastException: java.lang.Long cannot be cast to java.lang.Integer
```

Lua 侧必须写 `#pageViews + 0.0`（Lua 浮点）才能绕过。前版本已实证根因在
Java 层拦截器，当时只并入了 Lua 层 `+0.0` 规避方案。

## 二、根因链（源码逐环节）

1.  Lua 5.3 整数是 64 位 `lua_Integer`。`LuaState.toJavaObject()` 对 Lua
    整数走 `toInteger(idx)`（返回 Java `long`）→ 自动装箱
    **`java.lang.Long`**；Lua 浮点走 `toNumber(idx)`（返回 `double`）→
    装箱 **`java.lang.Double`**。
2.  `LuaObject.call()` → `call_aux()` → `L.toJavaObject(-1)`，即 Lua
    函数的返回值到达拦截器时数值只会是 Long 或 Double。
3.  三个拦截器（`LuaMethodInterceptor` / `LuaAbstractMethodInterceptor`
    / `LuaInvocationHandler`）都只有 `ret instanceof Double` 才调
    `LuaState.convertLuaNumber`------**Long 直接跳过转换**。
4.  `LuaState.convertLuaNumber` 其实一直提供 `Long` 重载（完整覆盖
    `int`/`long`/`float`/`double`/`byte`/`short`），但从未被拦截器调用------上游
    AndroLua 的半成品功能。
5.  Long 逃逸到 cglib `Enhancer`（dex
    生成）代理方法的返回处理：基本类型目标先
    `code.cast(retPackLocal, retObjLocal)` 强转包装类再
    `xxxValue()`，引用类型目标直接
    `code.cast(retLocal, retObjLocal)`。`getCount()` 声明返回 `int` →
    `(Integer)` 强转一个 `Long` → **CCE**。
6.  `+ 0.0` 能绕过的原因：Lua 浮点装箱 Double，走拦截器已有的 Double →
    int 转换分支，产出 Integer，强转成功。

对照：方法**调用**方向（Lua → Java 传参）在 `LuaJavaAPI`
有完整转换（`isInteger → convertLuaNumber(Long, parameter)`），所以传参一直正常；只有代理**返回值**方向缺转换。

## 三、修复方案

### 3.1 三个拦截器：Double 分支后补 Long 与其余 Number 分支

`retType` 来自 `methodProxy.getOriginalMethod().getReturnType()` /
`method.getReturnType()`（`java.lang.reflect.Method`），即被代理方法的声明返回类型。Double
分支保持原样（含其无守卫的历史语义），其后新增两个带守卫分支：

``` java
if (ret != null && ret instanceof Double) {
    ret = LuaState.convertLuaNumber((Double) ret, retType);
} else if (ret instanceof Long
        && (retType.isPrimitive() || Number.class.isAssignableFrom(retType))) {
    ret = LuaState.convertLuaNumber((Long) ret, retType);
} else if (ret instanceof Number
        && (retType.isPrimitive() || Number.class.isAssignableFrom(retType))) {
    ret = LuaState.convertLuaNumber((Number) ret, retType);
}
```

守卫的必要性：目标为
`Object`/`String`/`Boolean`/自定义类等非数值类型时，Long/装箱对象**原样透传**（旧行为如此------如
Object 返回类型 + Lua 整数本来就返回 Long
对象）。若不加守卫，`convertLuaNumber` 对非数值目标返回
null，会把原本能透传的值变成 null（行为回归）。Boolean/String
等返回值本身不是 Number，不进任何新分支，行为零变化。

### 3.2 LuaState.convertLuaNumber：修复 Long 重载的 Double 目标缺陷

旧代码 `convertLuaNumber(Long, Double.class 目标)` 分支
`return lg;`------把 Long 原样返回给 Double
目标，必然类型错配（此前无调用方，缺陷未暴露；拦截器接通后必须修正）：

``` java
} else if (retType.isAssignableFrom(Double.class)) {
    return new Double(lg.doubleValue());   // 旧: return lg;
}
```

### 3.3 LuaState 新增 convertLuaNumber(Number) 统一入口

Long/Double 走既有重载；Integer/Float/Short/Byte 等其余 Number 子类（经
userdata 中转的 Java 装箱对象，如 `luajava.new(java.lang.Float, 1.5)`
的返回值）分别经 `longValue()`/`doubleValue()`
归一后复用同一套转换。**不引入反射**，纯 `instanceof` 分派，开销可忽略。

### 3.4 LuaState 新增 defaultNumberValue：数值零值兜底

拦截器旧代码在 Lua 函数未被实现（`func.isNil()`）或返回 nil/Lua
报错时对数值返回类型统一 `return 0`（装箱
Integer）------long/double/float/short/byte
返回类型的代理方法直接被生成代码的 `(Long)`/`(Double)`
强转杀死。现按类型返回零值（int/Integer 仍返回 Integer 0，行为不变）：

``` java
return LuaState.defaultNumberValue(retType);   // 旧: return 0;
```

`LuaInvocationHandler` 原有的 `defaultReturnValue`
已按类型处理，未改动。

### 3.5 不需要改 Enhancer 生成代码

修复后拦截器产出的对象与目标类型严格一致，生成代码的强转必然成功。参数打包、`invokeSuper`、`SuperCall`
等其余生成逻辑均不受影响。

## 四、影响面

-   **`luajava.override`**（类/抽象类 → `LuaMethodInterceptor` /
    `LuaAbstractMethodInterceptor`）：`PagerAdapter.getCount()` /
    `getItemPosition()`、`getPageWidth()`（float）、`View.getAccessibilityViewId()`
    等一切数值返回方法，以及任何用户自定义接口的
    int/long/short/byte/float/double/Integer/Long/Float/Double/Number
    返回方法。
-   **接口代理**（`luajava.createProxy` / `LuaObject.createProxy` →
    `LuaInvocationHandler`）：`Runnable.run`（void，不受影响）、`Comparator.compare`（int）等接口同样受益。
-   **不变**：Double/Float/Boolean/String/对象类型返回值的行为；`+0.0`
    写法（含 `loadlayout.lua` v2.1.4 的
    `LuaPagerAdapter`）；`pushObjectValue` 拆箱逻辑；`LuaJavaAPI`
    参数方向转换；所有 Lua 脚本。

## 五、验证

1.  **纯 JVM 模拟链路测试（复刻 `toJavaObject` 装箱 → 旧/新拦截器 →
    生成代码强转语义）：55/55 通过**
    -   旧逻辑负向对照：Long → int/Integer/float 方法复现 CCE。
    -   新逻辑全矩阵：Long/Double/Integer/Float 返回 × 13
        种数值目标全部正确。
    -   `+0.0`（Double）→ int = 3（验收 1/2）。
    -   对象类型透传新旧一致（Long/Integer/Float/String/Boolean +
        Object）。
    -   nil 兜底：long → 0L、double → 0.0、int → 0（与旧一致）、boolean
        → false、Object → null。
    -   边界值：Long 溢出 int 窄化回绕（与旧 Double
        语义一致）、负数、浮点截断。
2.  **Gradle `assembleRelease` 构建通过。**
3.  **`javap -c` 反汇编产物确认**三个拦截器均含
    `convertLuaNumber(Long, Class)` / `convertLuaNumber(Number, Class)`
    分支调用。
4.  **真机回归脚本**：不加 `+0.0` 的
    `getCount = function(super) return 3 end` 输出 3 不崩；`+0.0`
    版本不变；自定义接口 long/float/double 返回值正确。

## 调整补全

### Doc.html 开发文档补全，Java Api 阅览器补全

-   **「事件与回调」**：新增 `luajava.override`（类/抽象类代理、super
    回调父类）用法，以及数值返回类型直返 Lua 数字的说明，标注 `+ 0.0`
    已退役。
-   **「核心 API」**：补 `luajava.override(class, overrides)` 条目。
-   **「列表适配器」**：补 `setChildLayout`
    子布局机制（v1.0.8）用法与示例，并补齐图片请求头三级说明（v1.0.7，与私有版文档对齐）。
-   **私有版 Java API 阅览器**：补全代码加密等相关 Java 类。

## 历史更新（v1.0.9）

**JNI 全局引用溢出崩溃修复 + ErrorActivity 显示修复**

修复用户报告的编辑器触摸崩溃（SIGABRT，"global reference table overflow
(max=51200)"，tombstone 中 24041×LuaEditor + 23953×MotionEvent
同一实例全部存活）：

-   **luajava 桥三层修复**：
    1.  native 方法缓存表弱值化------旧实现的缓存闭包以 userdata 本体为
        upvalue 挂在共享元表（registry 根）上，任何被 Lua 调用过方法的
        Java 对象都被永久锚定、`__gc` 永不执行、GlobalRef 只增不减。
    2.  同一 Java 对象复用同一 userdata（Java WeakHashMap → token + Lua
        registry 弱值缓存表，onTouch 每次推送同一编辑器/事件对象不再重复
        NewGlobalRef）。
    3.  JavaObject 存活配额 120000 → 45000（原值高于 ART 51200
        硬上限，安全阀永远晚于 abort 生效，现改为先行触发可捕获异常 +
        强制 GC），另每 4096 个新建 userdata 附带一次增量 Lua GC。
-   **修复崩溃后 ErrorActivity 不显示（双根因）**：CrashManager 此前从未
    install（Java 异常走系统默认处理）；native abort 更是绕过一切 Java
    处理器。现 Application.onCreate 最先安装
    CrashManager；`libluajava.so` 新增 `crashhandler.c`------捕获
    SIGABRT、落盘崩溃报告（信号/PC/arm64 帧链）→ fork 子进程 `am start`
    **立即拉起 ErrorActivity** → 父进程恢复 debuggerd
    处理器重触信号（tombstone
    不受影响）；若立即拉起被后台启动限制拦截，下次启动时读取遗留日志兜底展示。

## 历史更新（v1.0.8）

**LuaRecyclerAdapter 新增子布局机制（setChildLayout）**

### 一、新 API

``` lua
-- 注册：条目布局里 id 为 talk_reply_box 的 ViewGroup 作为子容器
adapter.setChildLayout("talk_reply_box", "layout.item.talkreply")

-- 行数据：容器键的值为数组表，每个元素是一行子数据
adapter.add({
  talk_name = "张三",
  talk_content = "留言正文",
  talk_reply_box = {
    {
      reply_name = "李四",
      reply_time = "3分钟前",
      reply_content = "回复内容",
      reply_avatar = "https://..."
    },
  },
})

-- 清除注册（恢复旧行为）
adapter.setChildLayout("talk_reply_box", nil)
```

### 二、如何使用

-   **注册**：调用 `setChildLayout(容器id, 子布局名)`
    一次即可，之后所有条目行共用该注册。
-   **绑定规则**：子数据行与主行完全一致------字段名与子布局控件 id
    同名即自动绑定（TextView → `setText`，ImageView → Glide
    全类型）；不匹配任何控件 id 的键自动跳过（可放元数据）。
-   **多行子数据**：容器键的值为数组表，每个元素是一行子数据，按顺序渲染进容器。
-   **空态**：行数据无容器键或为空表 → 容器清空并 `GONE`；非空 →
    `VISIBLE`，杜绝复用残留。
-   **补绑回调**：`bindChildren` 在 `AdapterInterface` 回调之前执行，Lua
    回调可直接对已装载子视图挂监听。
-   **降级**：注册校验失败抛带原因的 `LuaException`，Lua 端可用 `pcall`
    拦截并回退旧方案。

### 三、实现要点（LuaRecyclerAdapter.java）

  --------------------------------------------------------------------------------------------------------------------
  项目                                说明
  ----------------------------------- --------------------------------------------------------------------------------
  注册即校验                          `setChildLayout` 当场试装载：先以 `ViewGroup.class` 装载条目布局（与主条目
                                      `onCreateViewHolder` 路径一致），取出容器并校验 id 存在且为
                                      `ViewGroup`，再以容器实际类型 `container.getClass()` 作为 `parentViewClass`
                                      试装载子布局。与绑定期 `bindChildren`
                                      使用完全相同的装载路径，因此注册期通过的子布局在绑定期必然可装载（含
                                      margin、padding 等全部布局语义）。

  装载路径                            使用 `loadlayout(childLayout, childViews, container.getClass())`
                                      三参形式，`parentViewClass` 传入容器实际类型，保证子根布局的 margin 等
                                      `LayoutParams` 语义与 XML 嵌套一致。

  子视图复用                          容器内已有子视图复用并重新绑定（使用 `WeakHashMap` 持有各子视图的 `views`
                                      表）；不足时才新建，多余项从尾部移除。滚动复用时零新建，与主列表采用相同策略。

  错误策略                            装载失败时仅调用一次 `sendError`，随后安全跳过，不崩溃、不刷屏。

  主行绑定                            将原 `onBindViewHolder` 内联绑定循环提取为私有方法
                                      `bindRow(row, views, skipKey)`，主行和子行共用。主行调用时 `skipKey`
                                      为容器键；未注册子布局时 `skipKey` 为 `null`，行为与旧版等价。

  `extractRowHeaders`                 签名由 `(row, holder)` 调整为
                                      `(row, views)`，支持子行级图片请求头判断，语义不变。

  `release()`                         同步清空子布局注册与子视图缓存。
  --------------------------------------------------------------------------------------------------------------------

### 四、兼容性

-   **纯增量**：不调用 `setChildLayout`
    时，全部代码路径与此前版本行为等价。唯一改动是绑定循环提取为私有方法，以及
    `extractRowHeaders` 调整参数，均为内部实现；既有脚本无需修改。
-   **构造器与公开方法**：构造器及全部原有公开方法签名一字未改。
-   **`AdapterInterface`**：仍为 2
    参数（`viewHolder, position`），旧回调写法直接可用。
-   **旧版适配器兼容**：旧版适配器不存在 `setChildLayout`，Lua 端可用
    `pcall` 探测失败后回退旧方案，框架与脚本升级顺序不受限制。
-   **改动范围**：单文件改动，无新增依赖、无新增权限、无 API level
    变化（`WeakHashMap` 支持 API 1+）。
-   **回归清单**：既有 `LuaRecyclerAdapter`
    页面中的构造、`add`、`clear`、点击、过滤、动画、图片请求头等行为保持不变。
-   **运行环境**：`com.briarlua` v1.0.8（`versionCode 13`）。

## 历史更新（v1.0.7）

**LuaRecyclerAdapter Fusion 兼容 + 图片请求头 + 清除缓存**

-   **Fusion 兼容 `viewHolder.tag`**：ViewHolder 新增公有 `tag` 字段（与
    `views` 指向同一控件表），Fusion 系脚本
    `myAdapter.setAdapterInterface(...)` 中通过 `viewHolder.tag.image`
    获取控件的写法无需修改。
-   **Glide 图片请求头**：网络图片支持携带 HTTP Header。可在
    `Adapter.add` 行数据中直接设置
    `header = { Referer = ... }`；另提供适配器级 `setImageHeaders`
    和属性表级 `{ src = ..., header = ... }` 两级按键覆盖。未指定 UA
    时自动附带默认 UA；缓存键包含请求头，避免相同 URL、不同 Header
    的图片串图。
-   **设置页新增「清除缓存」**：清除图片缓存与其他临时缓存（Glide
    内存/磁盘缓存、`cacheDir`、代理
    dex），不影响工程与设置，清除后软件可正常运行。
-   **新增内置扩展类**：`com.briarlua.utils.CacheCleaner`，提供缓存统计与清空功能。

## 历史更新（v1.0.6）

**更新 FusionApp 同款 LuaRecyclerAdapter**

-   新增 `com.briarlua.LuaRecyclerAdapter` 高性能列表适配器，用法与
    FusionApp / AndroLua
    系一致：`LuaRecyclerAdapter(activity, data, itemLayout)`，支持
    `clickViewId`、`onItemClick`、`add`、`clear`、`getData`
    等接口；同时进行全面加固：条目动画缓存弱引用化（修复内存泄漏）、数据操作统一在主线程执行（后台线程调用安全）、Glide
    全类型图片加载（URL / 本地路径 / URI / 资源
    id），并增强空数据与异常处理。
-   **API 精简（使用方式不变，均可通过属性赋值）**：`setStyle` 更名为
    `setDefaultData`，移除冗余的 `setAnimationUtil`。
-   **编辑器修复**：修复编辑器选择菜单翻转至选区下方时遮挡选区手柄的问题（下方翻转时自动避让手柄下垂区域）。
-   **API 浏览器完善**：API 浏览器新增 **BriarLua** 分类
    Tab，`com.briarlua.*`
    内置类可集中查阅；类加载失败时改为页面内错误状态展示，不再出现点击后无响应的问题。
-   **开发文档重构**：新增「Material You
    控件」「代码编辑器与选择菜单」「基础控件速查」「内置扩展类」章节；导航按「界面开发
    / 扩展与工具 / 系统能力 / 工程发布」重新组织。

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
