<div align="center">

<h1>AtollUI</h1>

<p><b>让你的 Android 手机，长出一颗原生级灵动岛。</b></p>

<p>不申请无障碍权限，不申请网络权限，不常驻后台服务，也不额外耗电——<br>
因为它不是浮在屏幕上的窗口，而是直接跑在 <code>SystemUI</code> 进程里的模块。</p>

<p>
  <a href="https://github.com/qddwqdw/AtollUI/actions/workflows/build.yml"><img src="https://github.com/qddwqdw/AtollUI/actions/workflows/build.yml/badge.svg" alt="Build"></a>
  <img src="https://img.shields.io/badge/Android-9.0%2B-3DDC84?logo=android&logoColor=white" alt="Android 9+">
  <img src="https://img.shields.io/badge/LSPosed-SystemUI%20Hook-7B61FF" alt="LSPosed">
  <img src="https://img.shields.io/badge/version-2.0.1-F5A623" alt="version">
  <img src="https://img.shields.io/badge/License-MIT-4C8BF5" alt="MIT">
</p>

</div>

---

大多数“灵动岛”App 的做法是：申请无障碍，开一个悬浮窗，再挂个前台服务保活。层级叠在系统之上，动画跟不上系统，划掉后台就没了，还常驻一个进程耗电。

AtollUI 换了条路。整个岛由 LSPosed 注入 `com.android.systemui`，和状态栏、控制中心同处一个进程、同一套绘制层级：

|  | 常见第三方灵动岛 App | AtollUI |
| --- | --- | --- |
| 权限 | 无障碍 / 通知读取 | 只需 LSPosed 注入，没有授权弹窗 |
| 进程 | 常驻前台服务，划掉即失效 | 无额外进程，跑在 SystemUI 内 |
| 绘制 | 悬浮窗叠加，容易错层、闪跳、被系统盖住 | 与系统面板同层，窗口走 `updateViewLayout` 复用 |
| 耗电 | 常驻帧循环 | 息屏与弹簧静止后自动停止 `Choreographer` |
| 网络 | 多数带统计或广告 | APK 不申请 `INTERNET` 权限 |

---

## 功能一眼看完

**通知胶囊** — 直接在 SystemUI 内拦截通知。支持包名黑 / 白名单、锁屏隐藏详情、点击直达、操作按钮；前台应用自己的通知不再弹，下拉通知栏时自动隐藏，白名单应用的通知可直接展开正文。

**音乐胶囊** — 从 `MediaSessionManager` 拿封面与播放状态，频谱随封面动态取色。展开态进度条可点击拖动直接 seek，紧凑态一行切上一首 / 下一首。

**系统状态** — 事件驱动监听充电接入与充满、蓝牙耳机连接与电量、响铃 / 振动 / 静音切换、勿扰状态。充电时从 sysfs 读电压电流，在岛上显示实时功率（W · V · A）。

**实时活动** — 通话计时、倒计时与秒表、录音指示、下载百分比环形进度，一个岛轮流显示。

**为挖孔屏调的几何** — 内置左上（ColorOS）/ 居中 / 右上挖孔预设，紧凑胶囊与展开卡片各有**独立的** X/Y 偏移与宽高增量，支持 1dp 精确步进。调参时状态栏实时预览，可在紧凑 / 展开两种状态间切换查看。

**手感** — 纯框架实现的 `SpringFloat` 阻尼弹簧，可中断、带滑动速度交接，配橡胶橡皮筋手势拖拽；不用等动画播完才响应下一次操作。

**外观** — 纯黑曜石与微透高光两种质感，3 档弹簧手感，矢量图标统一描边，各倍率下不糊边。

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

之后设置 App 随手划掉就行，岛照常运行——它本来就不靠这个 App 活着。

## 兼容性

| 项目 | 说明 |
| --- | --- |
| 系统版本 | Android 9 及以上（minSdk 28），targetSdk 35 |
| 重点适配 | Android 11 / ColorOS 11 / HyperOS / 低配机型 |
| 运行环境 | Magisk Zygisk + Zygisk-LSPosed |
| 屏幕形态 | 挖孔屏（左 / 中 / 右），非挖孔机型用居中预设 |

## 常见问题

**会不会掉帧、耗电？** 岛的帧循环只在该动的时候跑：息屏、弹簧静止后自动停 `Choreographer`，没有常驻渲染。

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

如果它让你的手机顺手了一点，给个 Star 就是最大的支持。
