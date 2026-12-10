<div align="center">

<h1>AtollUI</h1>

<p><b>官方灵动岛只给新机型。老手机，我们自己长一个。</b></p>

<p>Android 9 起就能用 · 左置 / 右置 / 居中挖孔都适配 · 不刷 ROM、不换系统、不加无障碍权限</p>

<p>
  <a href="https://github.com/qddwqdw/AtollUI/actions/workflows/build.yml"><img src="https://github.com/qddwqdw/AtollUI/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <img src="https://img.shields.io/badge/Android-9.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 9+">
  <img src="https://img.shields.io/badge/LSPosed-SystemUI%20Hook-7B61FF" alt="LSPosed">
  <img src="https://img.shields.io/badge/version-2.0.1-F5A623" alt="version">
  <img src="https://img.shields.io/badge/License-MIT-4C8BF5" alt="MIT">
</p>

</div>

---

国内厂商的灵动岛，基本只随新系统和新旗舰一起发。两年前的机器等不到系统更新，中低端机出厂就没有；第三方岛 App 又要无障碍、又要悬浮窗、还得挂个前台服务保活，掉帧、错层、被系统盖住，划掉后台就没了。

AtollUI 走的是另一条路：LSPosed 把岛注入 `com.android.systemui`，和状态栏、控制中心同进程、同层级、同套绘制。它不是贴在屏幕上的一个窗口，而是像系统自己长出来的一部分——所以它才顺、才不闪、才不额外耗电。

|  | 常见第三方灵动岛 App | AtollUI |
| --- | --- | --- |
| 老系统 | 常限定 Android 12+ / 新机型 | Android 9 起，老 ROM 也能用 |
| 权限 | 无障碍 + 通知读取 + 悬浮窗 | 只需 LSPosed 注入，没有授权弹窗 |
| 进程 | 常驻前台服务，划掉即失效 | 无额外进程，跑在 SystemUI 内 |
| 绘制 | 悬浮窗叠加，容易错层、闪跳 | 与系统面板同层，窗口 `updateViewLayout` 复用 |
| 耗电 | 常驻帧循环 | 息屏与弹簧静止后自动停止 `Choreographer` |
| 网络 | 多数带统计或广告 | APK 不申请 `INTERNET` 权限 |

---

## 手感，是它和别的岛最大的区别

**非线性动画，随时能打断。** 不是固定时长的线性补间，而是纯框架实现的 `SpringFloat` 阻尼弹簧：跟手、可中断、带速度交接。手指甩到一半改了主意，岛会接着你当下的速度走，而不是傻等上一段动画播完。3 档弹簧手感可调，软硬随你。

**真的可以用手拽。** 橡皮筋拖拽、左右滑动切卡、展开态进度条按住就能拖到任意位置。交互参照 iOS 的 Fluid 设计，不用看说明书。

**铺满整屏的触摸区域。** 窗口整屏附着，用 `OnComputeInternalInsetsListener` 声明确切的可触摸区——不会出现"看得到、点不到"。

---

## 老机型、怪挖孔，都算进去了

国内机器的挖孔位置五花八门：ColorOS 在左上角，有些机型在右上，还有居中的。新系统自带的岛只认自家那一种，装到别处就是歪的。

AtollUI 内置 **左上 / 居中 / 右上** 三向挖孔预设，紧凑胶囊左侧留白按摄像头避让宽度**实时计算**，文字出现或隐藏都不会压到孔。紧凑胶囊和展开卡片各有独立的 X / Y 偏移与宽高增量，支持 1dp 步进，调参时状态栏实时预览，可在两种状态间来回切换看。

不求人、不改主题、不装一堆 Xposed 辅助——一个模块，从 Android 9 到 Android 15 都按你屏幕长。

---

## 界面一览

下面每组都是「状态栏里的紧凑态」+「拉开的展开态」，同一时刻同一块屏幕。

**音乐** — 圆形专辑封面 + 随封面取色的频谱；拉开是完整播放器，进度条按住可拖。

<img src="docs/assets/scenes/01-music-compact.png" width="100%">
<img src="docs/assets/scenes/01-music-expanded.png" width="100%">

**通知** — 应用图标 + 三点气泡，展开后是标题、正文和两个操作按钮，点击直达应用。

<img src="docs/assets/scenes/02-notify-compact.png" width="100%">
<img src="docs/assets/scenes/02-notify-expanded.png" width="100%">

**充电** — 环形进度跟着电流涨，右侧百分比；拉开看实时功率。

<img src="docs/assets/scenes/03-charge-compact.png" width="100%">
<img src="docs/assets/scenes/03-charge-expanded.png" width="100%">

**通话** — 绿色听筒 + 等宽计时，展开是 92dp 的矮卡片，扬声器与挂断分列两端。

<img src="docs/assets/scenes/04-call-compact.png" width="100%">
<img src="docs/assets/scenes/04-call-expanded.png" width="100%">

**倒计时** — 琥珀色计时器与剩余时间，展开可暂停或取消。

<img src="docs/assets/scenes/05-timer-compact.png" width="100%">
<img src="docs/assets/scenes/05-timer-expanded.png" width="100%">

**蓝牙 / 下载** — 耳机连上显示电量与蓝牙符文；下载则是一条蓝色环形进度，展开看速度和百分比。

<img src="docs/assets/scenes/06-bt-compact.png" width="100%">
<img src="docs/assets/scenes/06-download-expanded.png" width="100%">

不可展开的纯状态胶囊，一屏放下六种：静音、振动、响铃、勿扰、对齐高亮，以及双活动时主胶囊旁边 8dp 距离的 36×36dp 副气泡。

<img src="docs/assets/scenes/07-status-row.png" width="100%">

---

## 功能

**通知** — 在 SystemUI 内直接拦截。包名黑 / 白名单、锁屏隐藏详情、点击直达、操作按钮；前台应用自己的通知不再弹，下拉通知栏时自动隐藏。

**音乐** — 封面、标题、进度、上下曲全在岛上，频谱随封面动态取色；展开态进度条可点击、可拖动直接 seek。

**系统状态** — 充电接入与充满、蓝牙耳机电量与连接、响铃 / 振动 / 静音、勿扰。充电时从 sysfs 读电压电流，展开显示实时功率（W · V · A）。

**实时活动** — 通话计时、倒计时与秒表、录音指示、下载百分比环形进度。

**外观** — 纯黑曜石与微透高光两种质感，矢量图标统一描边、无底色无边框，各倍率下不糊边。

---

## 图标视觉规范

胶囊内图标统一为**无底色、无边框**的纯矢量线条绘制，充电与电量全部改为环形进度，静音铃铛用斜杠重构，避免小尺寸下与响铃混淆。

![AtollUI 统一图标视觉方案 v2.1](docs/assets/icon-spec-v2.1.png)

配色按语义分组：绿（充电 / 接听 / 对齐）、蓝（蓝牙 / 通知 / 下载）、红（低电量 / 静音 / 挂断 / 录音）、黄（振动 / 计时）、紫（勿扰 / 媒体）、白（电量 / 响铃 / 波形 / 播放控制）。

---

## 一分钟装上

前提：手机已开启 **Magisk Zygisk** 并装好 **Zygisk-LSPosed**（Magisk 30.x）。

1. 下载 Release 里的 `app-release.apk` 安装（**签名与旧版不同，装机前先卸载旧版**）；
2. 打开 **LSPosed → 模块 → AtollUI** 启用开关，作用域勾选 **`系统界面 (com.android.systemui)`**；
3. ⚠️ **不要**把 `AtollUI` 或 `com.android.systemui` 加进 Magisk 的 Zygisk 排除列表（DenyList）；
4. **重启手机**，解锁后打开 AtollUI 首页点「检测」，显示 `SystemUI 内核已激活` 即生效。

之后设置 App 随手划掉就行，岛照常运行——它本来就不靠这个 App 活着。装好后先去「外观」里把挖孔位置对一下，左上 / 居中 / 右上选一个，再按需要微调偏移。

## 兼容性

| 项目 | 说明 |
| --- | --- |
| 系统版本 | Android 9 及以上（minSdk 28），targetSdk 35 |
| 重点适配 | Android 11 / ColorOS 11 / HyperOS / 低配机型 |
| 挖孔位置 | 左上（ColorOS）/ 居中 / 右上，各带独立预设与避让计算 |
| 运行环境 | Magisk Zygisk + Zygisk-LSPosed |

## 常见问题

**我的手机没有挖孔，能用吗？** 能，用居中预设，胶囊就停在状态栏正中。

**会不会掉帧、耗电？** 帧循环只在该动的时候跑：息屏、弹簧静止后自动停 `Choreographer`，没有常驻渲染。

**要联网吗？** APK 不申请 `INTERNET` 权限，没有统计、没有广告、没有云端。

**会动系统文件吗？** 纯运行时 hook，不替换 system 分区文件，关掉模块重启即恢复原状。

**通知不弹怎么办？** 先确认作用域勾了「系统界面」，再检查包名黑 / 白名单与「前台应用通知抑制」开关。

---

## 从源码构建

环境要求：JDK 17+、Android SDK（API 36 + build-tools 35）。

```sh
git clone https://github.com/qddwqdw/AtollUI.git AtollUI
cd AtollUI
echo "sdk.dir=/path/to/android-sdk" > local.properties

# 运行单元测试
./gradlew testDebugUnitTest

# 构建 Release APK
./gradlew assembleRelease
# 输出：app/build/outputs/apk/release/app-release.apk
```

也可以直接取 GitHub Actions 的产物：push 到 `main` 自动编译，打 `v*` tag 时自动挂到 Release。

设置前端用 [`miuix-android 0.8.8`](https://github.com/compose-miuix-ui/miuix) 构建 HyperOS 风格面板，只负责配置与预览，不参与岛本身运行。

## 更新日志

### v2.0.1

- **手势与触摸区域重做** —— 窗口改为整屏附着，通过 `OnComputeInternalInsetsListener` 声明可触摸区域，滑动切卡与展开态点击命中更稳，不再"看得到点不到"。
- **紧凑态左侧避让动态计算** —— 左侧留白按摄像头避让宽度实时计算，文字显示 / 隐藏时都不会压到挖孔。
- **媒体进度可跳转** —— 展开态进度条支持点击与拖动定位，按毫秒换算直接 seek。
- **展开卡片居中定位** —— 展开位置以屏幕中线为基准并做四边钳制，换机型或改分辨率后不会跑出屏幕。
- **对齐预览优先级提升** —— 调整参数时对齐预览不会被其他通知挤掉。

### v2.0.0

- **展开态独立几何**：展开卡片的水平 / 垂直偏移与宽高增量可单独设置，不再与紧凑胶囊共用参数。
- **充电实时功率**：读取 sysfs 电压电流，显示 `实时功率 xx.xW · x.xxV · x.xxA`。
- **图标体系重绘**：矢量图标统一描边，补齐勿扰、充放电等状态。

<details>
<summary>更早的版本</summary>

### v1.0.5

前台应用通知不再弹出；下拉通知栏自动隐藏；指定应用通知自动展开；勿扰开关提示；应用选择面板支持搜索多选；媒体上一首 / 下一首。

### v1.0.4

位置改为跟随挖孔锚点常驻对齐，窗口统一 `updateViewLayout` 更新；左 / 中 / 右三向摄像头避让；尺寸与偏移支持 1dp 精确步进；设置项图标复用共享动画。

</details>

---

## License

[MIT](LICENSE) · 全源码开源，无遥测、无广告、无付费墙。

如果它让你的老手机顺手了一点，给个 Star 就是最大的支持。
