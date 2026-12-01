import SwiftUI

/// iOS / iPadOS 设置里的「动画」卡片。和 Mac 的「设置 → 高级 → 动画」是同一份设置（`MotionSettings.shared`），
/// iPhone 设置页（IOSSettingsView）和 iPad 全屏设置的「外观与显示」页（IOSSettingsPad）共用。
struct IOSMotionSettingsCard: View {
    private func spec(_ capability: IOSSettingsCapability) -> IOSSettingsRowSpec {
        IOSSettingsCatalog.allRows.first { $0.capability == capability }!
    }

    var body: some View {
        @Bindable var motion = MotionSettings.shared
        let level = motion.effectiveLevel
        IOSSettingsCard(title: "动画") {
            IOSSettingsRow(spec: spec(.motionLevel)) {
                Picker("", selection: $motion.level) {
                    ForEach(MotionLevel.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented).frame(width: 170).labelsHidden()
            }
            IOSSettingsDivider()
            IOSSettingsRow(spec: spec(.motionCardSpring), detail: level == .full ? nil : "仅「完整」档") {
                Toggle("", isOn: $motion.cardSpring).labelsHidden()
            }
            .disabled(level != .full).opacity(level == .full ? 1 : 0.5)
            IOSSettingsDivider()
            IOSSettingsRow(spec: spec(.motionCelebrate)) { Toggle("", isOn: $motion.celebrate).labelsHidden() }
                .disabled(level == .off).opacity(level == .off ? 0.5 : 1)
            IOSSettingsDivider()
            IOSSettingsRow(spec: spec(.motionLiquidRing)) { Toggle("", isOn: $motion.liquidRing).labelsHidden() }
                .disabled(level == .off).opacity(level == .off ? 0.5 : 1)
            IOSSettingsDivider()
            IOSSettingsRow(spec: spec(.motionPixelCat)) { Toggle("", isOn: $motion.pixelCat).labelsHidden() }
                .disabled(level == .off).opacity(level == .off ? 0.5 : 1)
            IOSSettingsDivider()
            IOSSettingsRow(spec: spec(.pomodoroStyle)) {
                Picker("", selection: $motion.pomodoroDialStyle) {
                    ForEach(PomodoroDialStyle.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented).frame(width: 170).labelsHidden()
            }
            Text(footnote(motion))
                .font(.footnote).foregroundStyle(Theme.subtext)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 14).padding(.bottom, 10)
        }
    }

    private func footnote(_ motion: MotionSettings) -> String {
        var lines: [String] = []
        if motion.isLimitedBySystem {
            lines.append("系统开启了「减弱动态效果」，现在按「\(motion.effectiveLevel.title)」显示。")
        }
        switch motion.effectiveLevel {
        case .full:
            lines.append("卡片弹簧手感：按完成圆圈时回弹。庆祝效果：点完成圆圈时圆点弹开、冒一圈小光点并轻震，停一下再完成。")
        case .reduced:
            lines.append("「精简」只保留很短的淡入淡出，不回弹、不循环；液面和小猫保持静止。")
        case .off:
            lines.append("「关闭」后展开、切换、提示都立即完成；倒计时和时钟照常刷新。")
        }
        lines.append("倒计时样式：「液体」是圆圈里的水随剩余时间慢慢流走，「星点」是一圈星点越亮越少；顶栏、待办上的番茄钟标记和番茄钟大圆环都会跟着变，「完整」档时大圆环会动。")
        lines.append("完成率液面在时光轴卡片的圆环里；小猫住在「番茄钟」页和顶栏倒计时弹出的面板里。庆祝效果在点完成圆圈、打卡按钮时播放，任务详情里从「…」菜单完成时只轻震一下；批量、撤销、同步带来的变化不播放。")
        return lines.joined(separator: "\n")
    }
}
