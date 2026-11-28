import MapKit
import SwiftUI

/// iOS 地图选点：全屏自适应的导航页，搜索或点击地图，选好后回填。
/// 不复用 macOS 的 `LocationPickerSheet`（它固定 580×720，在手机上会溢出屏幕）。
struct IOSLocationPicker: View {
    @Environment(\.dismiss) private var dismiss
    let onPick: (PickedLocation) -> Void
    @State private var query: String
    @State private var name: String
    @State private var pin: CLLocationCoordinate2D?
    @State private var position: MapCameraPosition
    @State private var results: [MKMapItem] = []
    @State private var searching = false
    @State private var searchError: String?
    @FocusState private var searchFocused: Bool

    init(initialName: String, initial: CLLocationCoordinate2D?, onPick: @escaping (PickedLocation) -> Void) {
        self.onPick = onPick
        _query = State(initialValue: initialName)
        _name = State(initialValue: initialName)
        _pin = State(initialValue: initial)
        _position = State(initialValue: .region(GeoText.initialRegion(initial)))
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                searchBar
                if let searchError {
                    Text(searchError).font(.footnote).foregroundStyle(.red)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, 16).padding(.bottom, 6)
                }
                ZStack(alignment: .top) {
                    MapReader { proxy in
                        Map(position: $position) {
                            if let pin { Marker(name.isEmpty ? "选定位置" : name, coordinate: pin) }
                        }
                        .onTapGesture { point in
                            searchFocused = false
                            if let c = proxy.convert(point, from: .local) { pin = c; results = [] }
                        }
                    }
                    if !results.isEmpty { resultList }
                }
                bottomPanel
            }
            .navigationTitle("在地图上选点")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("使用") {
                        guard let pin else { return }
                        onPick(PickedLocation(name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                                              latitude: pin.latitude, longitude: pin.longitude))
                        dismiss()
                    }
                    .disabled(pin == nil)
                }
            }
        }
        .task {
            // 已有地点名但没有坐标时，自动搜索一次，直接把地点落到地图上。
            if pin == nil, !query.trimmingCharacters(in: .whitespaces).isEmpty { search() }
        }
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
            TextField("搜索地点，例如：芙蓉湖、上海虹桥站", text: $query)
                .focused($searchFocused)
                .submitLabel(.search)
                .onSubmit { search() }
            if searching { ProgressView().controlSize(.small) }
            if !query.isEmpty {
                Button { query = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary) }
            }
        }
        .padding(10)
        .background(.thinMaterial, in: RoundedRectangle(cornerRadius: 12))
        .padding(.horizontal, 16).padding(.vertical, 8)
    }

    private var resultList: some View {
        ScrollView {
            VStack(spacing: 0) {
                ForEach(Array(results.enumerated()), id: \.offset) { _, item in
                    Button { choose(item) } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(item.name ?? "未命名地点").font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
                            Text(item.placemark.title ?? "").font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal, 14).padding(.vertical, 9)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    Divider()
                }
            }
        }
        .frame(maxHeight: 260)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 12))
        .padding(.horizontal, 16).padding(.top, 4)
    }

    private var bottomPanel: some View {
        VStack(alignment: .leading, spacing: 8) {
            TextField("地点名称（可留空）", text: $name).textFieldStyle(.roundedBorder)
            Text(pin.map { "坐标 " + GeoText.format($0.latitude) + ", " + GeoText.format($0.longitude) } ?? "点击地图或搜索来选点")
                .font(.footnote.monospacedDigit()).foregroundStyle(.secondary)
            Text("中国大陆的 Apple 地图使用 GCJ-02 坐标，与便单一致，坐标原样保存。")
                .font(.caption2).foregroundStyle(.secondary)
        }
        .padding(16)
        .background(.bar)
    }

    private func choose(_ item: MKMapItem) {
        let c = item.placemark.coordinate
        pin = c
        if let title = item.name, !title.isEmpty { name = title }
        position = .region(GeoText.initialRegion(c))
        results = []
        searchFocused = false
    }

    private func search() {
        let text = query.trimmingCharacters(in: .whitespaces)
        guard !text.isEmpty, !searching else { return }
        searching = true; searchError = nil; searchFocused = false
        let request = MKLocalSearch.Request()
        request.naturalLanguageQuery = text
        request.region = GeoText.initialRegion(pin)
        Task {
            do {
                let response = try await MKLocalSearch(request: request).start()
                results = Array(response.mapItems.prefix(8))
                if results.isEmpty { searchError = "没有找到「\(text)」，可以直接点击地图选点。" }
                else if results.count == 1 { choose(results[0]) }
            } catch {
                results = []
                searchError = "搜索失败：\(error.localizedDescription)"
            }
            searching = false
        }
    }
}
