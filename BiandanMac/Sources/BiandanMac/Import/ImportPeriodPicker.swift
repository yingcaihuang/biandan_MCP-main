import SwiftUI
// MARK: - 同步周期选择（添加来源与编辑来源共用）
struct ImportPeriodPicker: View {
    @Binding var period: ImportSyncPeriod
    var title = "同步周期"
    var body: some View {
        SettingRow(title, caption: period.caption) {
            Picker("", selection: $period) {
                ForEach(ImportSyncPeriod.choices, id: \.self) { choice in
                    Text(verbatim: choice.title).tag(choice)
                }
            }
            .labelsHidden()
            .pickerStyle(.menu)
            .fixedSize()
        }
    }
}
