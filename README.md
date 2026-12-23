# 星云音乐 Nebula Music ✨

一款纯原生 **Kotlin + Jetpack Compose + AGSL Shader + Media3** 打造的高技术力炫技向 Android 音乐播放器，**内置 `weapi` / `eapi` 加密协议直连网易云音乐**（无需自建后端中转服务器，安装即用）。

> **直接下载安装包（Android 8.0+，已签名，2.5 MB）**：[**点击下载 `NebulaMusic-v1.0.0-release.apk`**](https://github.com/UID000000001/NebulaMusic/raw/main/release/NebulaMusic-v1.0.0-release.apk)

---

## 核心技术与炫技亮点

### 1. Apple Music 级动态流体着色器 (`FluidBackground.kt`)
- 基于 Android 13+ **AGSL `RuntimeShader`** 编写的 Domain-Warped fBm（分形布朗运动域扭曲）流体着色器，1/4 离屏渲染 + GPU 双线性放大柔化。
- 从当前播放歌曲封面实时提取多维色彩（`Palette` 动态调色板平滑过渡），且流体扭曲强度随实时低频重低音（Bass Energy）呼吸律动。
- Android 12 及以下自动降级为多光源 `BlendMode.Screen` 动态流体画布。

### 2. 零权限实时 PCM 音频 FFT 频谱与节拍引擎 (`SpectrumAnalyzer.kt` + `Spectrum.kt`)
- 直接通过 Media3 `TeeAudioProcessor` 挂载至 ExoPlayer 解码音频管线，**无需申请麦克风 `RECORD_AUDIO` 权限**，不受系统音量大小影响。
- 实时 2048 点 Radix-2 Cooley-Tukey FFT + Hann 窗 + 64 对数频段映射 + Spectral-Flux 谱通量节拍检测器（Beat Detector）。
- 内置三种可一键切换的 60/120fps 零重组（Draw-phase vsync）可视化特效：
  - **星环粒子 (`CircularSpectrum` + `ParticleField`)**：环绕黑胶的镜像放射频谱 + 每次鼓点触发的漩涡粒子爆发。
  - **霓虹矩阵 (`BarSpectrum`)**：带快攻慢释物理弹道与峰值悬浮帽的对称霓虹均衡器。
  - **示波丝带 (`WaveRibbon`)**：实时时域声波发光丝带。

### 3. 双面 3D 舞台：拟真黑胶唱机 ⇄ 陀螺仪全息视差封面 (`VinylCoverStage.kt`)
- **轻触 180° 3D 透视翻转**切换正反双形态：
  - **A 面 · 拟真黑胶唱机**：精细微纹唱片、世界坐标固定各向异性金属高光锥、随播放状态平滑落针/抬针的金属机械唱臂，支持**手指拖拽搓盘（Scratch）**。
  - **B 面 · 3D 全息视差封面**：融合设备陀螺仪旋转矢量传感器（`TYPE_GAME_ROTATION_VECTOR`）与手指拖拽，呈现随倾角流动的彩虹全息镭射膜（Iridescent Foil）与高光点。

### 4. 逐字卡拉 OK 弹簧景深歌词 (`LyricsView.kt`)
- 支持网易云 `yrc` 原生逐字时间轴歌词、`lrc` 智能字符分词权重合成逐字动画以及双语翻译歌词对齐。
- **波浪错位弹簧滚动（Staggered Wave Spring）** + **景深模糊（Depth-of-Field RenderEffect Blur）**：远离当前演唱行的歌词按距离递增高斯模糊与缩放衰减。
- 软边缘渐变遮罩（`BlendMode.DstOut`）实现丝滑逐字扫光染色，长间奏自动浮现呼吸节拍点，任意拖拽浏览 3 秒后自动归位，点击任意歌词行瞬时跳转。

### 5. 连续手势几何变形播放器 (`ExpandablePlayerSheet.kt`)
- 悬浮毛玻璃迷你播放条支持**任意垂直拖拽手势连续变形**至全屏播放器，速度感知弹簧物理吸附。
- 封面图在迷你缩略图与全屏中心舞台之间进行像素级连续坐标/圆角插值（Shared-Element Morphing），主界面同步产生 3D 景深后退缩放。

### 6. 原生直连网易云音乐 & 四大登录模式 (`NeteaseCrypto.kt` / `NeteaseApi.kt` / `LoginSheet.kt`)
- 纯客户端实现 `weapi`（双重 AES-128-CBC + 模幂 RSA）与 `eapi`（AES-128-ECB + MD5 签名）协议。
- 支持 **APP 扫码登录（推荐，实时显示扫码头像确认状态）**、**手机号 + 短信验证码**、**手机号 / 163 邮箱 + 密码** 以及 **免登录游客畅听模式**。
- 支持串流音质自由切换：`标准 128k` / `较高 192k` / `极高 HQ 320k` / `无损 FLAC` / `Hi-Res 24bit`，配合 1GB LRU 磁盘音频缓存与过期直链懒解析（`ResolvingDataSource`）。

---

## 本地构建

环境要求：JDK 17+，Android SDK 35。

```bash
./gradlew assembleRelease
```

生成的安装包位于 `app/build/outputs/apk/release/app-release.apk`（默认已配置安装包签名，可直接安装到 Android 8.0+ 手机）。
