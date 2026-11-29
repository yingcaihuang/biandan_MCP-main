import SwiftUI
/// iPhone/iPad「打卡」页：每个习惯一张卡片，显示连续天数、近 14 天打卡点和今日打卡按钮。
struct IOSHabitPage: View {
    @Environment(AppModel.self) private var model
    var onMenu: () -> Void = {}
    var onAI: () -> Void = {}
    var onAvatar: () -> Void = {}
    var showsHeader = true
    var body: some View {
        let habits = model.habitSummaries
        let today = model.today
        VStack(spacing: 10) {
            if showsHeader { IOSHeaderBar(title: "打卡", onMenu: onMenu, onAI: onAI, onAvatar: onAvatar) }
            if habits.isEmpty {
                Spacer()
                ContentUnavailableView("还没有习惯", systemImage: "checkmark.seal",
                                       description: Text("新建重复待办并设为习惯后，会出现在这里。"))
                Spacer()
            } else {
                ScrollView {
                    LazyVStack(spacing: 12) {
                        ForEach(habits) { habit in card(habit, today: today) }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 16)
                }
            }
        }
        .iosPadReadingWidth()
    }
    private func card(_ habit: HabitSummary, today: LocalDate) -> some View {
        let tint = model.snapshot.lists.first { String($0.id) == habit.task.id3 }?.swatch ?? IOSColors.selectedOrange
        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .center, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(habit.task.taskTitle)
                        .font(.system(size: 17, weight: .semibold)).foregroundStyle(Theme.text).lineLimit(2)
                    Text("\(habit.streakTitle) \(habit.streak) · 最长 \(habit.best) · 共 \(habit.total) 次")
                        .font(.system(size: 13)).foregroundStyle(Theme.subtext)
                }
                Spacer(minLength: 0)
                checkButton(habit, tint: tint)
            }
            HStack(spacing: 0) {
                ForEach((0..<14).reversed(), id: \.self) { offset in
                    let day = today.adding(days: -offset)
                    let checked = habit.checkedDays.contains(day)
                    Circle()
                        .fill(checked ? tint : tint.opacity(0.15))
                        .frame(width: 14, height: 14)
                        .overlay { if offset == 0 { Circle().strokeBorder(tint, lineWidth: 1.5).frame(width: 18, height: 18) } }
                        .frame(maxWidth: .infinity)
                        .accessibilityLabel(IOSDateFormat.monthDay(day) + (checked ? "已打卡" : "未打卡"))
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .iosGlassCard()
    }
    @ViewBuilder private func checkButton(_ habit: HabitSummary, tint: Color) -> some View {
        if let current = habit.current {
            Button {
                Task { await model.toggleCompletion(current) }
            } label: {
                Image(systemName: habit.checkedToday ? "checkmark.circle.fill" : "circle")
                    .font(.system(size: 30)).foregroundStyle(tint)
            }
            .accessibilityLabel(habit.checkedToday ? "撤销今日打卡" : "今日打卡")
        } else {
            Text("今日无需打卡").font(.system(size: 12)).foregroundStyle(Theme.subtext)
        }
    }
}
