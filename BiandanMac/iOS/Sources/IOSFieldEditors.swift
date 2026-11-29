import SwiftUI

/// 详情 / 新建共用的字段编辑块：时间提醒、纬度经度、完成目标。只读写 `IOSTaskDraft`，保存仍走 `IOSTaskWriting`。

// MARK: - 时间提醒

/// 「时间提醒」开关 + 提醒日期 / 时刻。快捷预设（准时、提前 N 分钟…）仍在顶部的铃铛菜单里；
/// 预设会跟随开始时间重新换算，手动改过日期或时刻后变成固定的绝对提醒。
struct IOSReminderEditor: View {
    @Binding var draft: IOSTaskDraft
    let today: LocalDate
    var onChange: () -> Void = {}

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Toggle("时间提醒", isOn: Binding(get: { draft.remindEnabled }, set: { draft.remindEnabled = $0; onChange() }))
                .tint(IOSColors.selectedOrange)
                .disabled(draft.startDate == nil && !draft.remindEnabled)
            if draft.startDate == nil && !draft.remindEnabled {
                Text("先打开「指定日期」，才能设置时间提醒。").font(.footnote).foregroundStyle(.secondary)
            }
            if draft.remindEnabled, let date = draft.reminderDate, let time = draft.reminderClock {
                IOSDateRow(title: "提醒于", day: date, today: today,
                           selection: IOSFormTime.dateBinding(Binding(get: { date },
                                                                      set: { draft.setReminder(date: $0); onChange() })))
                DatePicker("提醒时刻", selection: Binding(get: { IOSFormTime.date(time) },
                                                          set: { draft.setReminder(time: IOSFormTime.time($0)); onChange() }),
                           displayedComponents: .hourAndMinute)
                Text("当前：" + draft.reminder.summary(date: date, time: time, today: today))
                    .font(.footnote).foregroundStyle(.secondary)
            }
        }
        .font(.system(size: 16))
        .iosChineseDatePicker()
    }
}

extension IOSReminderOffset {
    /// 「提前 15 分钟（11月24日 周二 09:45）」这样的一句话，偏移预设带上换算后的绝对时刻。
    func summary(date: LocalDate, time: LocalTime, today: LocalDate) -> String {
        let absolute = IOSDateFormat.dateTime(date, time, today: today)
        if case .absolute = self { return absolute }
        return title + "（" + absolute + "）"
    }
}

// MARK: - 纬度 / 经度

/// 手动输入坐标（GCJ-02，与地图选点一致）。只填一个或不是数字时给出提示，并阻止保存。
struct IOSCoordinateEditor: View {
    @Binding var draft: IOSTaskDraft
    var onChange: () -> Void = {}

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            field("纬度", text: $draft.latitudeText, prompt: "GCJ-02")
            field("经度", text: $draft.longitudeText, prompt: "GCJ-02")
            if let error = draft.coordinateError {
                Text(error).font(.footnote).foregroundStyle(.red)
            } else {
                Text("坐标为 GCJ-02；两个都留空表示没有坐标。").font(.footnote).foregroundStyle(.secondary)
            }
        }
        .font(.system(size: 16))
    }

    private func field(_ title: String, text: Binding<String>, prompt: String) -> some View {
        HStack {
            Text(title)
            Spacer(minLength: 8)
            TextField(prompt, text: text.changed(onChange))
                .keyboardType(.numbersAndPunctuation)
                .multilineTextAlignment(.trailing)
                .autocorrectionDisabled()
                .frame(maxWidth: 180)
        }
    }
}

private extension Binding {
    func changed(_ action: @escaping () -> Void) -> Binding<Value> {
        Binding(get: { wrappedValue }, set: { wrappedValue = $0; action() })
    }
}

// MARK: - 完成目标

/// 完成目标：按次数（每次次数 1–99）或子任务清单。清单内容由调用方给（详情里可以勾选进度）。
struct IOSGoalEditor<Checklist: View>: View {
    @Binding var draft: IOSTaskDraft
    @ViewBuilder var checklist: () -> Checklist

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Picker("方式", selection: $draft.goalMode) {
                Text("按次数").tag(IOSGoalMode.count)
                Text("子任务").tag(IOSGoalMode.checklist)
            }
            .pickerStyle(.segmented)
            if draft.goalMode == .count {
                Stepper(value: $draft.targetCount, in: 1...99) {
                    Text(verbatim: "每次需完成 \(draft.targetCount) 次")
                }
            } else {
                checklist()
            }
        }
        .font(.system(size: 16))
    }

    /// 行右侧的摘要，例如「3 次」「2 个子任务」。
    static func summary(_ draft: IOSTaskDraft) -> String? {
        switch draft.goalMode {
        case .count: return draft.goalCount > 1 ? "\(draft.goalCount) 次" : nil
        case .checklist: return draft.cleanSubtasks.isEmpty ? nil : "\(draft.cleanSubtasks.count) 个子任务"
        }
    }
}
