# 节拍器 App 实现 Spec

## Why
把已确认的深色极简 UI 原型（HTML 可交互预览）落地为真实的 Android 节拍器应用，核心诉求是**时间准确**：音频节拍必须由单调时钟/音频采样时钟精确驱动，UI 高亮与声音保持同步，不能出现累积漂移。

## What Changes
- 新增音频引擎：基于 `AudioTrack`（低延迟模式）的连续 PCM 渲染线程，代码合成重拍/弱拍点击音，无需音频资源文件
- 新增纯逻辑 `BeatScheduler`：以采样帧为时间基准计算拍点位置，保证长时间运行零漂移、变速不跳拍
- 新增 `MetronomeViewModel`：持有 BPM / 拍号 / 播放状态，封装 TAP 测速（单调时钟测量）
- 用 Jetpack Compose 实现与原型一致的界面：深色主题、右上角拍号选择底部面板、节拍圆点（在圆盘上方）、BPM 圆盘、−/滑块/+、TAP、播放/暂停
- UI 节拍高亮由音频时钟驱动，高亮保持时长与过渡时长随 BPM 自适应（拍间隔的 15%，钳制 40–70ms；过渡 35–70ms）
- 替换模板 `MainActivity` 的 Hello 内容；主题改为原型配色（背景 `#0B0C0F`、强调色 `#3DDC97`）
- **不含**：后台/息屏播放（前台服务）、节拍细分、音色选择、震动；这些留作后续

## Impact
- Affected specs: 无（首个 spec）
- Affected code:
  - `app/src/main/java/com/example/metronome/MainActivity.kt`
  - `app/src/main/java/com/example/metronome/ui/theme/*`
  - 新增 `audio/BeatScheduler.kt`、`audio/ClickSynth.kt`、`audio/MetronomeEngine.kt`
  - 新增 `MetronomeViewModel.kt`、`ui/MetronomeScreen.kt`
  - 新增单元测试 `app/src/test/java/com/example/metronome/BeatSchedulerTest.kt`

## ADDED Requirements

### Requirement: 精确节拍时钟
系统 SHALL 以音频采样时钟（`AudioTrack` 写入帧数）为唯一时间基准调度拍点，拍间隔以采样帧累加计算（第 n 拍位置 = anchor + round(n × intervalSeconds × sampleRate)），不得依赖 `delay`/`Handler` 累积计时。

#### Scenario: 长时间运行无漂移
- **WHEN** 以 120 BPM 连续播放 10 分钟
- **THEN** 第 1200 拍的瞬时位置与理论位置偏差不超过 1 个采样帧

#### Scenario: 播放中变速
- **WHEN** 播放中把 BPM 从 120 调到 180
- **THEN** 下一次拍点从上一拍位置加新间隔计算，不重置拍号计数、不产生累积误差

#### Scenario: 播放中切换拍号
- **WHEN** 播放中把 4/4 切到 3/4
- **THEN** 圆点数量立刻变为 3，下一拍从第 1 拍重新开始计拍

### Requirement: 低延迟音频输出
系统 SHALL 使用 `AudioTrack` 流模式、`PERFORMANCE_MODE_LOW_LATENCY`、48kHz PCM 16bit 输出，重拍与弱拍音高/音色不同（重拍更响更高）。

#### Scenario: 播放与暂停
- **WHEN** 用户点击播放按钮
- **THEN** 立即听到第一拍（重拍），按钮变为暂停图标；再次点击停止发声并清除高亮

### Requirement: UI 与音频同步
系统 SHALL 依据 `AudioTrack.playbackHeadPosition`（播放头），在播放头经过拍点采样位置时通知 UI 点亮对应圆点并触发圆盘脉冲，使视觉高亮与可听声音对齐。

#### Scenario: 节拍高亮相位同步
- **WHEN** 播放中每拍到达
- **THEN** 对应圆点点亮、圆盘短暂高亮；重拍圆点为绿色，弱拍为白色

### Requirement: 自适应节奏动效
系统 SHALL 让节奏相关动效时长随 BPM 变化：高亮保持时长 = clamp(拍间隔 × 15%, 40ms, 70ms)，颜色/缩放过渡时长 = clamp(保持时长 × 80%, 35ms, 70ms)。

#### Scenario: 高速节拍
- **WHEN** BPM = 240
- **THEN** 高亮保持约 40ms，不出现拖尾糊成一片

### Requirement: 速度控制与 TAP 测速
系统 SHALL 支持 BPM 范围 40–240：滑块拖动、± 按钮步进 1、TAP 按最近 6 次点击间隔平均值设定 BPM（间隔超过 2 秒重置）。

#### Scenario: TAP 测速
- **WHEN** 用户以约 500ms 间隔连点 TAP 两次以上
- **THEN** BPM 变为约 120（钳制在 40–240）

### Requirement: 界面布局与中文文案
系统 SHALL 按已确认原型呈现：顶部仅右上角拍号按钮（无标题文字）；拍号按钮点击弹出标题为「选择拍号」的底部面板，选项为 2/4、3/4、4/4、5/4、6/4、6/8、7/8、9/8，当前项高亮，点击即选中并关闭；不显示速度术语（如 Allegro/Vivace）；圆盘内为 BPM 数字（32sp 左右）与 BPM 单位；无左上角应用名。

#### Scenario: 切换拍号
- **WHEN** 点右上角「4/4」后点「3/4」
- **THEN** 底部面板收起，按钮显示 3/4，节拍圆点变为 3 个
