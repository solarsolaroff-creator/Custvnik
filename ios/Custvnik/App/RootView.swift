import SwiftUI

struct RootView: View {
    @EnvironmentObject var session: SessionStore

    var body: some View {
        Group {
            if session.isLoggedIn {
                MainTabsView()
            } else {
                LoginView()
            }
        }
    }
}

struct LoginView: View {
    @EnvironmentObject var session: SessionStore
    @State private var host = "https://ms-edu.tatar.ru"
    @State private var showWeb = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 20) {
                Spacer()
                Text("Custvnik")
                    .font(.system(size: 40, weight: .bold, design: .rounded))
                Text("Электронный дневник Татарстана")
                    .foregroundStyle(.secondary)

                VStack(alignment: .leading, spacing: 12) {
                    Text("Хост")
                        .font(.headline)
                    TextField("https://ms-edu.tatar.ru", text: $host)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(12)
                        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12))
                    Button {
                        showWeb = true
                    } label: {
                        Text("Войти через Госуслуги")
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(.borderedProminent)
                }
                .custvnikCard()

                Spacer()
                Text("Сессия хранится только на устройстве")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            .padding()
            .custvnikBackground()
            .sheet(isPresented: $showWeb) {
                NavigationStack {
                    LoginWebView(url: URL(string: host + "/esia/16") ?? URL(string: "https://ms-edu.tatar.ru/esia/16")!) { h, t, c in
                        session.saveSession(host: h, token: t, cookie: c)
                        showWeb = false
                    }
                    .navigationTitle("Вход")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar {
                        ToolbarItem(placement: .topBarLeading) {
                            Button("Закрыть") { showWeb = false }
                        }
                    }
                }
            }
        }
    }
}
