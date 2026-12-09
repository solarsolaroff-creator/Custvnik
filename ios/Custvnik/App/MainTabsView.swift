import SwiftUI

struct MainTabsView: View {
    @EnvironmentObject var session: SessionStore
    @State private var showEaster = false

    var body: some View {
        TabView {
            DiaryPlaceholderView(title: "Расписание", systemImage: "calendar")
                .tabItem { Label("Расписание", systemImage: "calendar") }
            DiaryPlaceholderView(title: "Домашка", systemImage: "book")
                .tabItem { Label("Домашка", systemImage: "book") }
            DiaryPlaceholderView(title: "Оценки", systemImage: "chart.bar")
                .tabItem { Label("Оценки", systemImage: "chart.bar") }
            ProfileView(showEaster: $showEaster)
                .tabItem { Label("Профиль", systemImage: "person.crop.circle") }
        }
        .sheet(isPresented: $showEaster) {
            if let ui = UIImage(named: "easter_egg") {
                Image(uiImage: ui)
                    .resizable()
                    .scaledToFit()
                    .padding()
                    .presentationDetents([.medium, .large])
            } else {
                Text("Custvnik")
                    .padding()
            }
        }
    }
}

struct DiaryPlaceholderView: View {
    let title: String
    let systemImage: String
    @EnvironmentObject var session: SessionStore

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(title)
                            .font(.largeTitle.bold())
                        Text("Данные загружаются из \(session.host)")
                            .foregroundStyle(.secondary)
                        Text("Сессия: \(session.token.isEmpty ? "cookie" : "token")")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                    .custvnikCard()

                    VStack(alignment: .leading, spacing: 8) {
                        Label("Подключено к дневнику", systemImage: "checkmark.seal.fill")
                            .foregroundStyle(.green)
                        Text("Этот экран — основа iOS-версии. Логику загрузки расписания/ДЗ/оценок сюда можно переносить из Android-версии по тем же API.")
                            .foregroundStyle(.secondary)
                            .font(.subheadline)
                    }
                    .custvnikCard()
                }
                .padding()
            }
            .custvnikBackground()
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Выйти") { session.logout() }
                }
            }
        }
    }
}

struct ProfileView: View {
    @EnvironmentObject var session: SessionStore
    @Binding var showEaster: Bool

    var body: some View {
        NavigationStack {
            List {
                Section("Аккаунт") {
                    Text(session.studentName.isEmpty ? "Ученик" : session.studentName)
                    Text(session.host)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                Section("О приложении") {
                    HStack {
                        Text("Версия")
                        Spacer()
                        Text(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0")
                            .foregroundStyle(.secondary)
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { showEaster = true }
                    .onLongPressGesture {
                        // reserved for diagnostics
                    }
                }
                Section {
                    Button("Выйти", role: .destructive) { session.logout() }
                }
            }
            .navigationTitle("Профиль")
        }
    }
}
