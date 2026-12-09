# AtollUI（环礁岛）

面向 **Android 9+（重点适配 Android 11 / ColorOS 11 / 低配机型）** 的完全开源、零无障碍权限、零后台保活灵动岛项目：

- **设置前端（Miuix Compose HyperOS 风格）**：使用 [`miuix-android 0.8.8`](https://github.com/compose-miuix-ui/miuix) 构建 4 标签设置面板，只负责配置与实时预览，**关闭或划掉后台不影响灵动岛运行**。
- **底层执行模块（LSPosed 注入 `com.android.systemui`）**：全部渲染、通知/媒体/系统状态/实时活动模块运行在 `SystemUI` 内核进程中，**无需无障碍权限、无需通知读取权、无需 App 保活服务**，无额外常驻进程；息屏与物理弹簧静止后自动停止 `Choreographer` 帧循环，功耗与内存占用极低。
- **物理弹簧动效（Apple Fluid Design）**：内置纯框架实现的 `SpringFloat` 可中断阻尼弹簧、滑动速度交接与橡胶橡皮筋手势拖拽。

---

## 模块能力

1. **消息通知胶囊**：从 `SystemUI` 内部拦截通知，支持包名黑/白名单、锁屏隐藏详情、点击直达与操作按钮；前台应用自身的通知不再弹出，下拉通知栏时自动隐藏，白名单应用的通知可直接展开正文；
2. **音乐媒体胶囊**：通过 `MediaSessionManager` 获取封面与控制播放/暂停，支持动态取色频谱波形、展开进度条，紧凑行可直接切上一首/下一首；
3. **系统状态胶囊**：事件驱动监听充电接入/充满、蓝牙耳机连接与电量、响铃/振动/静音切换与勿扰状态；充电时从 sysfs 读取电压电流，在岛上显示实时功率（W / V / A）；
4. **实时活动胶囊**：支持通话状态与计时、倒计时/秒表、录音指示与下载百分比进度；
5. **外观与挖孔微调**：支持左上（ColorOS）/居中/右上挖孔预设，**紧凑胶囊与展开卡片各自独立**的 X/Y 偏移与宽高调节，3 种物理弹簧手感、纯黑曜石/微透高光质感；调参过程中状态栏实时预览，并可在紧凑/展开两种状态间切换查看。

---

## 更新日志

### v2.0.0

- **展开态独立几何**：展开卡片可单独设置水平/垂直偏移与宽高增量，不再与紧凑胶囊共用一套参数；设置页新增「展开后位置与尺寸」分区，支持实时预览展开状态。
- **充电实时功率**：充电时读取 sysfs 电压与电流，显示 `实时功率 xx.xW · x.xxV · x.xxA`。
- **图标体系重绘**：矢量图标统一改为描边绘制，补齐勿扰、充放电等状态图标，各倍率下更清晰。
- **对齐预览增强**：预览描边支持紧凑/展开两种边界，离开外观页自动退出预览。

### v1.0.5

- 前台应用通知不再弹出；下拉通知栏自动隐藏；指定应用通知自动展开；勿扰开关提示；应用选择面板支持搜索多选；媒体上一首/下一首。

### v1.0.4

- 位置改为跟随挖孔锚点常驻对齐，窗口统一 `updateViewLayout` 更新；左/中/右三向摄像头避让；尺寸与偏移支持 1dp 精确步进；设置项图标复用共享动画。

---

## LSPosed 安装与启用步骤

1. 确保手机已开启 **Zygisk（Magisk 30.x）** 并安装 **Zygisk-LSPosed**；
2. 安装本 APK 后，打开 **LSPosed -> 模块 -> AtollUI -> 开启开关**，确保勾选作用域 **`系统界面 (com.android.systemui)`**；
3. ⚠️ **不要**将 `AtollUI` 或 `com.android.systemui` 加入 Magisk Zygisk 排除列表（DenyList）；
4. **重启手机**，解锁后打开 AtollUI 首页点击「检测」，显示 `SystemUI 内核已激活` 即配置成功。此后可随时划掉 AtollUI 设置 App。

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
