import Foundation
import SwiftUI

@MainActor
final class SessionStore: ObservableObject {
    @AppStorage("custvnik_host") var host: String = "https://ms-edu.tatar.ru"
    @AppStorage("custvnik_token") var token: String = ""
    @AppStorage("custvnik_cookie") var cookieHeader: String = ""
    @AppStorage("custvnik_student_id") var studentId: String = ""
    @AppStorage("custvnik_student_name") var studentName: String = ""

    @Published var isLoggedIn: Bool = false

    init() {
        isLoggedIn = !token.isEmpty || !cookieHeader.isEmpty
    }

    func saveSession(host: String, token: String, cookie: String) {
        self.host = host
        self.token = token
        self.cookieHeader = cookie
        self.isLoggedIn = !token.isEmpty || !cookie.isEmpty
    }

    func logout() {
        token = ""
        cookieHeader = ""
        studentId = ""
        studentName = ""
        isLoggedIn = false
    }
}
