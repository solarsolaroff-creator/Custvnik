import SwiftUI

extension View {
    @ViewBuilder
    func custvnikCard() -> some View {
        if #available(iOS 26.0, *) {
            self
                .padding(16)
                .glassEffect(.regular, in: .rect(cornerRadius: 24))
        } else {
            self
                .padding(16)
                .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 20, style: .continuous)
                        .stroke(Color.white.opacity(0.25), lineWidth: 1)
                )
        }
    }

    @ViewBuilder
    func custvnikBackground() -> some View {
        if #available(iOS 26.0, *) {
            self.background {
                LinearGradient(
                    colors: [Color(red: 0.92, green: 0.95, blue: 1.0), Color(red: 0.96, green: 0.94, blue: 1.0)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                .ignoresSafeArea()
            }
        } else {
            self.background {
                LinearGradient(
                    colors: [Color(red: 0.95, green: 0.96, blue: 0.99), Color(red: 0.98, green: 0.96, blue: 1.0)],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
                .ignoresSafeArea()
            }
        }
    }
}
