# Checklist

- [x] 拍点调度以采样帧为基准（无 delay/Handler 累积计时），单元测试覆盖长时间无漂移、变速无缝、切拍号重置
- [x] `AudioTrack` 使用低延迟模式、48kHz 16bit，重拍/弱拍音色可区分
- [x] UI 节拍高亮由 `playbackHeadPosition` 驱动，与声音对齐
- [x] 高亮保持时长自适应（40–70ms），过渡时长自适应（35–70ms），240 BPM 下不拖尾
- [x] BPM 范围 40–240，滑块、±、TAP（最近 6 次均值，>2s 重置）均可用
- [x] 界面与原型一致：顶部仅右上拍号按钮；「选择拍号」底部面板含 8 个拍号且当前项高亮、点即选中关闭；节拍圆点在圆盘上方；圆盘内仅 BPM 数字与单位；无速度术语、无左上角应用名；中文文案
- [x] 重拍圆点绿色、弱拍白色
- [x] `./gradlew testDebugUnitTest` 与 `./gradlew assembleDebug` 均通过
