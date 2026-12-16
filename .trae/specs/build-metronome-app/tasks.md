# Tasks

- [x] Task 1: 实现节拍时钟与音频引擎
  - [x] SubTask 1.1: 新建 `audio/BeatScheduler.kt`：纯 Kotlin 拍点调度器，以采样帧为基准，支持设置 BPM、每小节拍数、重置；提供 `nextBeatFrame()` / 拍序号；变速时以「上一拍位置 + 新间隔」续接
  - [x] SubTask 1.2: 新建 `audio/ClickSynth.kt`：合成重拍/弱拍点击 PCM（短促衰减正弦/噪声，重拍更高更响），48kHz 16bit
  - [x] SubTask 1.3: 新建 `audio/MetronomeEngine.kt`：`AudioTrack` 低延迟连续渲染线程；按采样位置混入点击音；用 `playbackHeadPosition` 判断拍点到达并回调 `(beatIndex)`；支持 start/stop/setBpm/setBeatsPerBar
- [x] Task 2: 为 `BeatScheduler` 写单元测试
  - [x] SubTask 2.1: 测试长时间（如 10 分钟）拍点位置误差 ≤ 1 帧
  - [x] SubTask 2.2: 测试中途变速后无累积误差、拍计数连续
  - [x] SubTask 2.3: 测试切换每小节拍数后下一拍从第 1 拍开始
- [x] Task 3: 实现状态层 `MetronomeViewModel`
  - [x] SubTask 3.1: 暴露 `StateFlow`：bpm（40–240）、拍号/每小节拍数、当前拍（-1 表示未播放）、播放中、拍号面板开关
  - [x] SubTask 3.2: 封装播放/暂停、调速、切拍号、TAP 测速（`SystemClock.elapsedRealtimeNanos`，最近 6 次平均，超 2s 重置）
  - [x] SubTask 3.3: 引擎拍点回调切回主线程更新当前拍
- [x] Task 4: 实现 Compose 界面（对齐原型）
  - [x] SubTask 4.1: 更新主题配色为深色方案（背景 #0B0C0F、面板 #15171C、强调 #3DDC97、文字 #F3F4F6 / 次要 #8A909B）
  - [x] SubTask 4.2: 编写 `ui/MetronomeScreen.kt`：右上拍号按钮 → 底部面板（选择和切换拍号）；拍号下方为节拍圆点；200dp 圆盘（BPM + BPM 单位）；− 滑块 +；TAP 与播放/暂停按钮
  - [x] SubTask 4.3: 圆盘脉冲与圆点高亮动效，时长按 BPM 自适应（保持 40–70ms，过渡 35–70ms）；重拍绿色、弱拍白色
  - [x] SubTask 4.4: 替换 `MainActivity` 模板内容并接入 ViewModel；处理播放生命周期（Activity 销毁时停止引擎）
- [x] Task 5: 构建与验证
  - [x] SubTask 5.1: 运行 `./gradlew testDebugUnitTest` 全部通过
  - [x] SubTask 5.2: 运行 `./gradlew assembleDebug` 构建成功

# Task Dependencies
- [Task 2] depends on [Task 1]
- [Task 3] depends on [Task 1]
- [Task 4] depends on [Task 3]
- [Task 5] depends on [Task 2], [Task 4]
